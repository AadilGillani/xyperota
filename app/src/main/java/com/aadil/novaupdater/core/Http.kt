package com.aadil.novaupdater.core

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Small HTTP client with a disk cache, so repeated checks don't hit the sites again.
 * Requests to the same host are spaced out to stay polite (APKMirror asks for 3 s).
 */
class Http(private val cacheDir: File) {

    private val lastHit = HashMap<String, Long>()

    @Throws(IOException::class)
    fun get(url: String, maxAgeMs: Long = DEFAULT_MAX_AGE, force: Boolean = false, allowStale: Boolean = true): String {
        val file = File(cacheDir, "http_" + sha1(url))
        if (!force && file.exists() && System.currentTimeMillis() - file.lastModified() < maxAgeMs) {
            return file.readText()
        }
        val host = URL(url).host
        politeWait(host)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        }
        try {
            val code = conn.responseCode
            val networkBody = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
            val cached = if (file.exists()) runCatching { file.readText() }.getOrNull() else null
            // A forced refresh that fails must not look like a successful check.
            val decision = FirmwareRules.confirmedRead(code, networkBody, cached, allowStale && !force)
            if (decision.body == null) throw IOException("HTTP $code for $url")
            if (!decision.fresh) return decision.body
            cacheDir.mkdirs()
            file.writeText(decision.body)
            return decision.body
        } finally {
            conn.disconnect()
            synchronized(lastHit) { lastHit[host] = System.currentTimeMillis() }
        }
    }

    /** Binary download with a long-lived disk cache, used for screenshots. */
    @Throws(IOException::class)
    fun getBytes(url: String, maxAgeMs: Long = 7 * 24 * 60 * 60 * 1000L): ByteArray {
        val file = File(cacheDir, "img_" + sha1(url))
        if (file.exists() && System.currentTimeMillis() - file.lastModified() < maxAgeMs) return file.readBytes()
        val host = URL(url).host
        politeWait(host)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (conn.responseCode !in 200..299) {
                if (file.exists()) return file.readBytes()
                throw IOException("HTTP ${conn.responseCode} for $url")
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            cacheDir.mkdirs()
            file.writeBytes(bytes)
            return bytes
        } finally {
            conn.disconnect()
            synchronized(lastHit) { lastHit[host] = System.currentTimeMillis() }
        }
    }

    private fun politeWait(host: String) {
        val gap = if (host.contains("apkmirror")) 3_000L else 400L
        val last = synchronized(lastHit) { lastHit[host] } ?: return
        val wait = last + gap - System.currentTimeMillis()
        if (wait > 0) Thread.sleep(wait)
    }

    fun clear() {
        cacheDir.listFiles()?.filter { it.name.startsWith("http_") || it.name.startsWith("img_") }?.forEach { it.delete() }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        const val DEFAULT_MAX_AGE = 3 * 60 * 60 * 1000L // 3 hours
        const val USER_AGENT = "XyperOTA/0.8 (Android; personal update checker)"
    }
}
