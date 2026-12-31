package com.aadil.novaupdater.core

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.File
import java.io.InputStream

data class SqliteTable(val name: String)
data class SqliteColumn(val name: String, val type: String)
data class SqliteCatalog(val sha256: String, val bytes: Long, val tables: List<SqliteTable>, val truncated: Boolean)
data class SqlitePreview(val table: String, val columns: List<SqliteColumn>, val rows: List<List<String>>, val moreRows: Boolean, val moreColumns: Boolean)

/** No user SQL. Only generated identifiers from an independently re-read ordinary table catalog. */
object WorkspaceSqlitePolicy {
    const val MAX_BYTES = 32L * 1024 * 1024
    const val MAX_TABLES = 200
    const val MAX_COLUMNS = 16
    const val MAX_ROWS = 50
    const val MAX_CELL = 200

    fun validHeader(header: ByteArray): Boolean {
        val magic = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        // No encrypted, journal/WAL companion, or active WAL-mode snapshots.
        return header.size >= 100 && magic.indices.all { header[it] == magic[it] } &&
            header[18] == 1.toByte() && header[19] == 1.toByte()
    }

    fun validIdentifier(name: String): Boolean =
        name.isNotBlank() && name.length <= 200 && name.none { it == '\u0000' || it.isISOControl() }

    fun identifier(name: String): String {
        require(validIdentifier(name))
        return "\"" + name.replace("\"", "\"\"") + "\""
    }

    fun ordinaryTable(name: String, rootpage: Int, schemaPrefix: String?): Boolean =
        validIdentifier(name) && !name.startsWith("sqlite_", true) && rootpage > 0 &&
            schemaPrefix?.trimStart()?.startsWith("CREATE TABLE", ignoreCase = true) == true

    /** Generate only capped values; no full BLOB/text materialization, user SQL, sort or join. */
    fun select(table: String, columns: List<String>): String {
        require(columns.size in 1..MAX_COLUMNS && columns.distinct().size == columns.size)
        val fields = columns.joinToString(", ") { name ->
            val c = identifier(name)
            "CASE WHEN $c IS NULL THEN '[NULL]' WHEN typeof($c)='blob' THEN '[BLOB ' || length($c) || ' bytes]' " +
                "ELSE substr(CAST($c AS TEXT),1,$MAX_CELL) || CASE WHEN length(CAST($c AS TEXT))>$MAX_CELL THEN ' …' ELSE '' END END"
        }
        return "SELECT $fields FROM main.${identifier(table)} LIMIT ${MAX_ROWS + 1}"
    }

    /** Create a uniquely owned private directory; clean temp DB and any sidecars after every read. */
    fun <T> withSnapshot(cache: File, input: InputStream, expectedBytes: Long?, checkpoint: () -> Unit,
                         action: (File, WorkspaceStreamEvidence) -> T): T {
        require(expectedBytes == null || expectedBytes in 100..MAX_BYTES)
        // createTempFile is atomic; use its unique path as an owned temp directory only after removal.
        val token = File.createTempFile("workspace-db-", ".tmp", cache)
        try {
            require(token.delete() && token.mkdir())
            val file = File(token, "snapshot.sqlite")
            val evidence = file.outputStream().use { WorkspaceSafety.copyBytes(input, it, MAX_BYTES, expectedBytes, null, checkpoint) }
            val header = ByteArray(100)
            val count = file.inputStream().use { stream ->
                var total = 0
                while (total < header.size) {
                    checkpoint()
                    val read = stream.read(header, total, header.size - total)
                    if (read <= 0) break
                    total += read
                }
                total
            }
            require(count == header.size && validHeader(header)) { "Not a standalone SQLite copy" }
            checkpoint()
            return action(file, evidence)
        } finally {
            // This path is an app-created private directory, never a provider path or source.
            token.deleteRecursively()
        }
    }
}

object WorkspaceSqlite {
    private fun immutableSource(context: Context, uri: Uri, expectedBytes: Long?, checkpoint: () -> Unit,
                                action: (SQLiteDatabase, WorkspaceStreamEvidence) -> Unit) {
        val resolver = context.contentResolver
        require(uri.scheme == "content")
        resolver.openInputStream(uri)?.use { input ->
            WorkspaceSqlitePolicy.withSnapshot(context.cacheDir, input, expectedBytes, checkpoint) { file, evidence ->
                // Corruption handler never deletes anything other than our own cleanup in finally.
                SQLiteDatabase.openDatabase(file.absolutePath, null,
                    SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS, DatabaseErrorHandler { }).use { db ->
                    require(db.isReadOnly)
                    // Refuse if this platform SQLite cannot verify its untrusted-schema mode.
                    db.execSQL("PRAGMA trusted_schema=OFF")
                    db.rawQuery("PRAGMA trusted_schema", null).use { cursor ->
                        require(cursor.moveToFirst() && cursor.getInt(0) == 0)
                    }
                    checkpoint()
                    action(db, evidence)
                }
            }
        } ?: throw IllegalArgumentException("Could not read source")
    }

    private fun catalog(db: SQLiteDatabase, checkpoint: () -> Unit): Pair<List<SqliteTable>, Boolean> {
        val ordinary = mutableSetOf<String>()
        // Refuse SQLite versions lacking reliable shadow/virtual-table classification.
        db.rawQuery("PRAGMA main.table_list", null).use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            val type = cursor.getColumnIndexOrThrow("type")
            var scanned = 0
            while (cursor.moveToNext()) {
                checkpoint()
                require(++scanned <= 2000) { "Schema exceeds inspection limit" }
                if (cursor.getString(type) == "table") ordinary += cursor.getString(name)
            }
        }
        val tables = mutableListOf<SqliteTable>()
        // sqlite_master is built-in; no user views, virtual-table modules, triggers or arbitrary SQL.
        val sql = "SELECT name, rootpage, substr(sql,1,80) FROM main.sqlite_master WHERE type='table' AND rootpage>0 LIMIT ${WorkspaceSqlitePolicy.MAX_TABLES + 1}"
        var scanned = 0
        db.rawQuery(sql, null).use { cursor ->
            while (cursor.moveToNext()) {
                checkpoint()
                scanned++
                if (scanned > WorkspaceSqlitePolicy.MAX_TABLES) break
                val name = cursor.getString(0)
                if (name in ordinary && WorkspaceSqlitePolicy.ordinaryTable(name, cursor.getInt(1), cursor.getString(2))) tables += SqliteTable(name)
            }
        }
        return tables to (scanned > WorkspaceSqlitePolicy.MAX_TABLES)
    }

    fun inspect(context: Context, uri: Uri, expectedBytes: Long?, checkpoint: () -> Unit): SqliteCatalog {
        var result: SqliteCatalog? = null
        immutableSource(context, uri, expectedBytes, checkpoint) { db, evidence ->
            val (tables, truncated) = catalog(db, checkpoint)
            result = SqliteCatalog(evidence.sha256, evidence.bytes, tables, truncated)
        }
        return requireNotNull(result)
    }

    fun preview(context: Context, uri: Uri, expectedBytes: Long?, expectedSha256: String, table: String,
                checkpoint: () -> Unit): SqlitePreview {
        var result: SqlitePreview? = null
        immutableSource(context, uri, expectedBytes, checkpoint) { db, evidence ->
            require(evidence.sha256 == expectedSha256) { "Selected source changed" }
            val (tables, _) = catalog(db, checkpoint)
            require(tables.any { it.name == table })
            val columns = mutableListOf<SqliteColumn>()
            var moreColumns = false
            // Only read ordinary stored columns; skip generated/hidden virtual columns.
            db.rawQuery("PRAGMA main.table_xinfo(${WorkspaceSqlitePolicy.identifier(table)})", null).use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                val typeIndex = cursor.getColumnIndexOrThrow("type")
                val hiddenIndex = cursor.getColumnIndexOrThrow("hidden")
                while (cursor.moveToNext()) {
                    checkpoint()
                    if (cursor.getInt(hiddenIndex) != 0) continue
                    val name = cursor.getString(nameIndex)
                    if (!WorkspaceSqlitePolicy.validIdentifier(name)) continue
                    if (columns.size >= WorkspaceSqlitePolicy.MAX_COLUMNS) { moreColumns = true; break }
                    columns += SqliteColumn(name, cursor.getString(typeIndex)?.take(80).orEmpty())
                }
            }
            val rows = mutableListOf<List<String>>()
            var moreRows = false
            if (columns.isNotEmpty()) db.rawQuery(WorkspaceSqlitePolicy.select(table, columns.map { it.name }), null).use { cursor ->
                while (cursor.moveToNext()) {
                    checkpoint()
                    if (rows.size >= WorkspaceSqlitePolicy.MAX_ROWS) { moreRows = true; break }
                    rows += columns.indices.map { i -> cursor.getString(i)?.take(WorkspaceSqlitePolicy.MAX_CELL + 24).orEmpty() }
                }
            }
            result = SqlitePreview(table, columns, rows, moreRows, moreColumns)
        }
        return requireNotNull(result)
    }
}
