package com.aadil.novaupdater.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads an APK file to app storage with progress. Used only for sources that serve
 * the file directly on a public link (not APKMirror, which is opened in the browser).
 */
object Downloader {

    @Throws(IOException::class)
    fun download(url: String, dest: File, headers: Map<String, String> = emptyMap(), onProgress: (Float) -> Unit): File =
        downloadChecked(url, dest, headers, null, onProgress)

    internal fun downloadChecked(
        url: String, dest: File, headers: Map<String, String>, expected: ReleaseBytes?,
        onProgress: (Float) -> Unit,
    ): File {
        dest.parentFile?.mkdirs()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", Http.USER_AGENT)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("Download failed (HTTP $code)")
            val type = conn.contentType ?: ""
            if (type.startsWith("text/html")) throw IOException("The link opened a web page, not an APK file")
            val total = conn.contentLengthLong
            if (expected != null && code != 200) throw IOException("Expected a complete update.")
            expected?.checkLength(total)
            conn.inputStream.use { input ->
                dest.outputStream().use { out -> copy(input, out, total, expected, onProgress) }
            }
            return dest
        } finally {
            conn.disconnect()
        }
    }

    /** Count and hash the stream before passing a downloaded test build to Android for parsing. */
    internal fun copy(
        input: InputStream, out: OutputStream, total: Long, expected: ReleaseBytes?,
        onProgress: (Float) -> Unit,
    ) {
        val digest = expected?.let { MessageDigest.getInstance("SHA-256") }
        val limit = expected?.size ?: total
        val buf = ByteArray(64 * 1024)
        var done = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (expected != null && n > expected.size - done) throw IOException(CHANGED)
            out.write(buf, 0, n)
            digest?.update(buf, 0, n)
            done += n
            if (limit > 0) onProgress(done.toFloat() / limit)
        }
        if (expected != null && (done != expected.size || digest?.digest()?.toHex() != expected.sha256)) {
            throw IOException(CHANGED)
        }
        if (done < 1024) throw IOException("The downloaded file is too small to be an APK")
    }
}

private const val CHANGED = "The downloaded file differs from the release. Check for updates again."

internal data class ReleaseBytes(val size: Long, val sha256: String) {
    fun checkLength(length: Long) {
        if (length >= 0 && length != size) throw IOException(CHANGED)
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
