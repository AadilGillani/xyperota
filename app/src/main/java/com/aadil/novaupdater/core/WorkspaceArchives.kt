package com.aadil.novaupdater.core

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.zip.ZipFile

data class WorkspaceArchive(val sha256: String, val inventory: ApkArchiveInventory)
data class ArchiveIndexReport(val text: String, val shown: Int, val indexed: Int, val partial: Boolean)
data class SafeArchiveEntry(val path: String, val outputName: String, val bytes: Long, val compressedBytes: Long, val crc32: Long)

/** Archive metadata and selected-entry extraction into a user-selected SAF destination only. */
object WorkspaceArchives {
    const val MAX_ARCHIVE_BYTES = 128L * 1024 * 1024
    const val MAX_EXTRACT_BYTES = 32L * 1024 * 1024
    private const val MAX_COMPRESSION_RATIO = 200L

    const val MAX_REPORT_ENTRIES = 500
    private const val MAX_REPORT_BYTES = 60 * 1024

    private fun escapedPath(path: String): String = buildString {
        append('"')
        path.take(500).forEach { ch ->
            when {
                ch == '"' || ch == '\\' -> { append('\\'); append(ch) }
                ch.isISOControl() || Character.isSurrogate(ch) || ch in '\u202A'..'\u202E' || ch in '\u2066'..'\u2069' ->
                    append("\\u" + ch.code.toString(16).padStart(4, '0'))
                else -> append(ch)
            }
        }
        if (path.length > 500) append("… [path excerpt]")
        append('"')
    }

    /** Plain-text archive metadata only, not extracted content. Source never modified. */
    fun indexReport(snapshot: WorkspaceArchive, selected: List<ApkArchiveEntry>): ArchiveIndexReport {
        require(snapshot.sha256.length == 64 && snapshot.sha256.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' })
        val known = snapshot.inventory.entries.associateBy { it.ordinal }
        val rows = selected.filter { known[it.ordinal] == it }.distinctBy { it.ordinal }
        val body = StringBuilder()
        var bytes = 0
        var shown = 0
        for (entry in rows.take(MAX_REPORT_ENTRIES)) {
            val line = "#${entry.ordinal} ${if (entry.directory) "DIR" else "FILE"} ${escapedPath(entry.name)}" +
                " | uncompressed=${entry.uncompressedBytes ?: "unknown"} | compressed=${entry.compressedBytes ?: "unknown"}\n"
            val n = line.toByteArray(Charsets.UTF_8).size
            if (bytes + n > MAX_REPORT_BYTES) break
            body.append(line); bytes += n; shown++
        }
        val partial = snapshot.inventory.truncated || shown != selected.size || rows.size != snapshot.inventory.entries.size
        val head = "XyperOTA local archive metadata index\nSHA-256: ${snapshot.sha256}\n" +
            "Indexed: ${snapshot.inventory.entries.size}; requested: ${selected.size}; shown: $shown\n" +
            "Partial/filtered: $partial; path excerpts may be shortened. No file contents included.\n\n"
        val text = head + body
        require(text.toByteArray(Charsets.UTF_8).size <= WorkspaceSafety.MAX_TEXT_BYTES)
        return ArchiveIndexReport(text, shown, snapshot.inventory.entries.size, partial)
    }

    /** Explicit path safety even though only a basename is written, never the original archive path. */
    fun safeEntry(path: String, size: Long, compressed: Long, crc: Long, directory: Boolean): SafeArchiveEntry? {
        if (directory || path.isBlank() || path.length > 500 || path.startsWith("/") ||
            path.contains('\\') || path.contains(':') || path.any { it.isISOControl() || it == '\uFFFD' }) return null
        val parts = path.split('/')
        if (parts.any { it == "." || it == ".." || it.isBlank() }) return null
        val name = parts.last()
        if (!WorkspaceSafety.validName(name) || size !in 0..MAX_EXTRACT_BYTES || compressed < 0 ||
            crc !in 0..0xffffffffL) return null
        if (size > 0 && compressed == 0L) return null
        // Avoid multiplication overflow for a provider-supplied compressed length.
        if (size > 0 && compressed < (size + MAX_COMPRESSION_RATIO - 1) / MAX_COMPRESSION_RATIO) return null
        return SafeArchiveEntry(path, name, size, compressed, crc)
    }

    suspend fun inspect(context: Context, uri: Uri): WorkspaceArchive = withContext(Dispatchers.IO) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val job = currentCoroutineContext()
        withInspectionCopy(context.cacheDir, { context.contentResolver.openInputStream(uri) }, MAX_ARCHIVE_BYTES) { temp, sha ->
            val inventory = ApkArchiveReader.inventory(temp) { job.ensureActive() }
                ?: throw IllegalArgumentException("Not a readable ZIP archive")
            WorkspaceArchive(sha, inventory)
        }
    }

    /**
     * Re-read and hash archive before extraction, reject duplicate names, traversal, suspicious
     * compression ratio, unknown lengths/CRC and oversized content. Extract ONE regular entry,
     * using a user-reviewed plain filename and verified destination readback. No overwrite.
     */
    suspend fun extract(context: Context, uri: Uri, snapshot: WorkspaceArchive, ordinal: Int,
                        destination: WorkspaceFolder, filename: String): WorkspaceCopyResult = withContext(Dispatchers.IO) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT && !snapshot.inventory.truncated)
        require(WorkspaceSafety.validName(filename))
        val job = currentCoroutineContext()
        withInspectionCopy(context.cacheDir, { context.contentResolver.openInputStream(uri) }, MAX_ARCHIVE_BYTES) { temp, sha ->
            require(sha == snapshot.sha256) { "Archive has changed since preview" }
            ZipFile(temp).use { zip ->
                require(zip.size() <= ApkArchiveReader.MAX_ENTRIES)
                val all = zip.entries().toList()
                val entry = all.getOrNull(ordinal) ?: throw IllegalArgumentException("Entry missing")
                require(all.count { it.name == entry.name } == 1) { "Duplicate archive entry path" }
                val safe = safeEntry(entry.name, entry.size, entry.compressedSize, entry.crc, entry.isDirectory)
                    ?: throw IllegalArgumentException("Entry is unsafe for extraction")
                job.ensureActive()
                val (target, evidence) = WorkspaceDocuments.copyFromStream(context.contentResolver,
                    destination, filename, "application/octet-stream", { zip.getInputStream(entry) },
                    MAX_EXTRACT_BYTES, safe.bytes, safe.crc32,
                    protectedSource = WorkspaceDocuments.detail(context.contentResolver, uri)) { job.ensureActive() }
                WorkspaceCopyResult(evidence.bytes, evidence.sha256, target.name, false, "Selected entry extracted and verified.")
            }
        }
    }
}
