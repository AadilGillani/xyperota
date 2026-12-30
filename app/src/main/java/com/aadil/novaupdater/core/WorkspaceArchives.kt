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
data class SafeArchiveEntry(val path: String, val outputName: String, val bytes: Long, val compressedBytes: Long, val crc32: Long)

/** Archive metadata and selected-entry extraction into a user-selected SAF destination only. */
object WorkspaceArchives {
    const val MAX_ARCHIVE_BYTES = 128L * 1024 * 1024
    const val MAX_EXTRACT_BYTES = 32L * 1024 * 1024
    private const val MAX_COMPRESSION_RATIO = 200L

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
