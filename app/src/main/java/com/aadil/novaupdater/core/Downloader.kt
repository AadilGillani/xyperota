package com.aadil.novaupdater.core

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads an APK file to app storage with progress. Used only for sources that serve
 * the file directly on a public link (not APKMirror, which is opened in the browser).
 */
object Downloader {

    @Throws(IOException::class)
    fun download(url: String, dest: File, headers: Map<String, String> = emptyMap(), onProgress: (Float) -> Unit): File {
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
            var done = 0L
            conn.inputStream.use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
            if (done < 1024) throw IOException("The downloaded file is too small to be an APK")
            return dest
        } finally {
            conn.disconnect()
        }
    }
}
