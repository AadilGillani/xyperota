package com.aadil.novaupdater.core

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** One review, including all split files. A cache path alone does not identify the reviewed APK. */
class UpdateReview private constructor(
    private val pkg: String,
    private val installed: Installed?,
    private val parts: List<Part>,
) {
    internal data class Installed(
        val pkg: String,
        val code: Long,
        val firstInstall: Long,
        val lastUpdate: Long,
        val current: Set<String>,
        val history: List<String>,
        val layout: InstalledApks? = null,
    )

    private class Part(val file: File, val size: Long, val digest: ByteArray)

    internal fun matches(packageName: String, files: List<File>): Boolean =
        pkg == packageName && parts.map { it.file } == files

    /** Compare the original selection with the exact snapshot used again while staging. */
    internal fun matchesRelease(bytes: Long, sha256: String): Boolean {
        val part = parts.singleOrNull() ?: return false
        return part.size == bytes && part.digest.toHex() == sha256
    }

    /**
     * Only write to an uncommitted session or a pending Downloads row. A failure must
     * discard that destination. Hash the actual stream written, never a separate preflight.
     */
    internal fun stage(
        current: () -> Installed?,
        open: (Int, Long) -> OutputStream,
        sync: (OutputStream) -> Unit = {},
    ) {
        check(current() == installed) { APP_CHANGED }
        parts.forEachIndexed { index, part ->
            check(part.file.isFile && part.file.length() == part.size) { FILE_CHANGED }
            open(index, part.size).use { out ->
                val actual = part.file.inputStream().use { transfer(it, part.size, out) }
                check(MessageDigest.isEqual(part.digest, actual)) { FILE_CHANGED }
                sync(out)
            }
        }
        check(current() == installed) { APP_CHANGED }
    }

    companion object {
        private const val APP_CHANGED = "The installed app changed. Review the update again."
        private const val FILE_CHANGED = "The APK changed or is missing. Review the file again."

        internal fun capture(pkg: String, installed: Installed?, files: List<File>): UpdateReview {
            require(installed == null || installed.pkg == pkg) { APP_CHANGED }
            require(!XyperUpgrade.needsLocalReview(pkg, installed != null) || installed?.layout != null) {
                APP_CHANGED
            }
            require(files.isNotEmpty() && files.distinct().size == files.size) {
                "Missing or duplicate APK parts. Choose another file."
            }
            val parts = files.map { file ->
                val size = file.length()
                require(file.isFile && size > 0) { FILE_CHANGED }
                Part(file, size, file.inputStream().use { transfer(it, size, null) })
            }
            return UpdateReview(pkg, installed, parts)
        }

        private fun transfer(input: InputStream, size: Long, out: OutputStream?): ByteArray {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var remaining = size
            while (remaining > 0) {
                val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                check(count > 0) { FILE_CHANGED }
                digest.update(buffer, 0, count)
                out?.write(buffer, 0, count)
                remaining -= count
            }
            check(input.read() == -1) { FILE_CHANGED }
            return digest.digest()
        }
    }
}

internal fun ApkCheck.requireReview(): UpdateReview {
    check(canInstall) { "This APK did not pass the checks." }
    return checkNotNull(review?.takeIf { it.matches(packageName, files) }) {
        "The update review is missing. Check the file again."
    }
}

/** Only the most recent Android install may offer a single-use File Manager retry. */
internal class InstallRetry {
    private var pending: Pair<Int, ApkCheck>? = null

    @Synchronized fun remember(session: Int, check: ApkCheck) {
        pending = session to check
    }

    @Synchronized fun finish(session: Int, pkg: String): ApkCheck? {
        val (id, reviewed) = pending ?: return null
        if (session != id || pkg != reviewed.packageName) return null
        pending = null
        return reviewed.takeIf {
            it.canInstall && it.files.size == 1 && it.review?.matches(pkg, it.files) == true
        }
    }
}

/** Discard only the new pending row or session if staging fails. */
internal inline fun finishPending(discard: () -> Unit, writeAndFinish: () -> Unit) {
    try {
        writeAndFinish()
    } catch (failure: Throwable) {
        runCatching { discard() }.exceptionOrNull()?.let { failure.addSuppressed(it) }
        throw failure
    }
}
