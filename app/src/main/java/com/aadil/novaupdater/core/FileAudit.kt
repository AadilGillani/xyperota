package com.aadil.novaupdater.core

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.InputStream
import java.security.MessageDigest
import java.nio.charset.StandardCharsets

/** User-selected SAF metadata only; no broad storage permission or persistent URI grants. */
data class AuditedDocument(
    val uri: Uri,
    val id: String?,
    val name: String,
    val mime: String?,
    val bytes: Long?,
    val modifiedAt: Long?,
    val flags: Int? = null,
) {
    val directory: Boolean get() = mime == DocumentsContract.Document.MIME_TYPE_DIR
}
data class DirectoryAudit(val files: List<AuditedDocument>, val truncated: Boolean)
enum class DocumentSort(val label: String) { NAME("Name"), SIZE("Size"), MODIFIED("Modified") }
data class FileHashes(val bytes: Long, val sha256: String, val sha512: String, val md5: String)
data class TextFilePreview(val text: String, val truncated: Boolean)

/** ContentResolver calls are performed on demand on the caller's I/O dispatcher. */
object DocumentAudit {
    const val MAX_CHILDREN = 1500
    private val columns = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        DocumentsContract.Document.COLUMN_FLAGS,
    )

    fun list(resolver: ContentResolver, tree: Uri, parentId: String, checkpoint: () -> Unit): DirectoryAudit {
        require(tree.scheme == ContentResolver.SCHEME_CONTENT && DocumentsContract.isTreeUri(tree))
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val rows = mutableListOf<AuditedDocument>()
        resolver.query(children, columns, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modifiedCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val flagsCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
            while (cursor.moveToNext()) {
                checkpoint()
                if (rows.size >= MAX_CHILDREN) return DirectoryAudit(rows, true)
                val id = if (idCol >= 0 && !cursor.isNull(idCol)) cursor.getString(idCol) else null
                if (id.isNullOrBlank()) continue
                val name = if (nameCol >= 0 && !cursor.isNull(nameCol)) cursor.getString(nameCol) else null
                val mime = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) cursor.getString(mimeCol) else null
                val bytes = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol).takeIf { it >= 0 } else null
                val modified = if (modifiedCol >= 0 && !cursor.isNull(modifiedCol)) cursor.getLong(modifiedCol).takeIf { it > 0 } else null
                val flags = if (flagsCol >= 0 && !cursor.isNull(flagsCol)) cursor.getInt(flagsCol) else null
                rows += AuditedDocument(DocumentsContract.buildDocumentUriUsingTree(tree, id), id,
                    cleanName(name ?: "Unnamed document"), mime?.take(200), bytes, modified, flags)
            }
            return DirectoryAudit(rows, false)
        } ?: throw IllegalArgumentException("Folder provider did not return a list")
    }

    fun details(resolver: ContentResolver, uri: Uri): AuditedDocument {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        var name = "Selected document"
        var bytes: Long? = null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameCol >= 0 && !cursor.isNull(nameCol)) name = cleanName(cursor.getString(nameCol))
                if (sizeCol >= 0 && !cursor.isNull(sizeCol)) bytes = cursor.getLong(sizeCol).takeIf { it >= 0 }
            }
        }
        return AuditedDocument(uri, null, name, resolver.getType(uri)?.take(200), bytes, null)
    }

    private fun cleanName(value: String): String =
        value.take(500).map { if (it.isISOControl()) '\uFFFD' else it }.joinToString("")

    fun filter(files: List<AuditedDocument>, query: String, sort: DocumentSort, foldersOnly: Boolean): List<AuditedDocument> {
        val q = query.trim()
        val selected = files.filter { (!foldersOnly || it.directory) &&
            (q.isEmpty() || it.name.contains(q, ignoreCase = true) || it.mime?.contains(q, ignoreCase = true) == true) }
        val detail = when (sort) {
            DocumentSort.NAME -> compareBy<AuditedDocument> { it.name.lowercase() }
            DocumentSort.SIZE -> compareByDescending<AuditedDocument> { it.bytes ?: Long.MIN_VALUE }.thenBy { it.name.lowercase() }
            DocumentSort.MODIFIED -> compareByDescending<AuditedDocument> { it.modifiedAt ?: Long.MIN_VALUE }.thenBy { it.name.lowercase() }
        }
        return selected.sortedWith(compareByDescending<AuditedDocument> { it.directory }.then(detail))
    }
}

/** Exact byte hashes and short UTF-8 text previews. Never executes or modifies a document. */
object FileAuditLogic {
    const val MAX_HASH_BYTES = 256L * 1024 * 1024
    const val MAX_PREVIEW_BYTES = 64 * 1024

    fun hash(input: InputStream, maxBytes: Long = MAX_HASH_BYTES, checkpoint: () -> Unit = {}): FileHashes {
        require(maxBytes in 1..MAX_HASH_BYTES)
        val sha256 = MessageDigest.getInstance("SHA-256")
        val sha512 = MessageDigest.getInstance("SHA-512")
        val md5 = MessageDigest.getInstance("MD5")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            checkpoint()
            val read = input.read(buffer)
            checkpoint()
            if (read < 0) break
            require(read > 0) { "Provider did not return data" }
            total += read
            require(total <= maxBytes) { "File exceeds the hash limit" }
            sha256.update(buffer, 0, read)
            sha512.update(buffer, 0, read)
            md5.update(buffer, 0, read)
        }
        fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
        return FileHashes(total, hex(sha256.digest()), hex(sha512.digest()), hex(md5.digest()))
    }

    fun allowsTextPreview(mime: String?, name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return mime?.startsWith("text/") == true || mime in setOf("application/json", "application/xml") ||
            ext in setOf("txt", "md", "json", "xml", "csv", "log", "ini", "cfg", "yaml", "yml", "html", "properties")
    }

    fun preview(input: InputStream, maxBytes: Int = MAX_PREVIEW_BYTES, checkpoint: () -> Unit = {}): TextFilePreview {
        require(maxBytes in 1..MAX_PREVIEW_BYTES)
        val data = ByteArray(maxBytes + 1)
        var count = 0
        while (count < data.size) {
            checkpoint()
            val read = input.read(data, count, data.size - count)
            checkpoint()
            if (read < 0) break
            require(read > 0) { "Provider did not return data" }
            count += read
        }
        val usable = minOf(count, maxBytes)
        require(data.take(usable).none { it == 0.toByte() }) { "Binary files cannot be previewed as text" }
        val text = String(data, 0, usable, StandardCharsets.UTF_8)
        return TextFilePreview(text, count > maxBytes)
    }

    /** Compare only digests of supported algorithms, not arbitrary substring matches. */
    fun compare(expected: String, hashes: FileHashes): Pair<String, Boolean>? {
        val value = expected.trim().lowercase()
        if (value.any { it !in "0123456789abcdef" }) return null
        return when (value.length) {
            32 -> "MD5" to (value == hashes.md5)
            64 -> "SHA-256" to (value == hashes.sha256)
            128 -> "SHA-512" to (value == hashes.sha512)
            else -> null
        }
    }
}
