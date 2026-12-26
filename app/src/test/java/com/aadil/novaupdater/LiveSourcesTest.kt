package com.aadil.novaupdater

import com.aadil.novaupdater.core.Parsers
import com.aadil.novaupdater.core.RomBuild
import org.junit.Assume
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks the parsers against the live sites. Runs only when LIVE=1 (in CI), and writes a
 * short summary to build/live-check.txt. It never fails the build because a site changed.
 */
class LiveSourcesTest {

    private fun get(url: String): String {
        Thread.sleep(3_000)
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "NovaUpdater/0.1 (CI parser check)")
        c.connectTimeout = 20_000; c.readTimeout = 30_000
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    @Test
    fun liveCheck() {
        Assume.assumeTrue(System.getenv("LIVE") == "1")
        val out = StringBuilder()
        fun log(s: String) { out.appendLine(s.replace('\n', ' ').take(400)) }
        runCatching {
            val idx = Parsers.parseAppIndex(get("https://mobileosupdates.com/apps/"))
            log("index: ${idx.size} packages, gallery=${"com.miui.gallery" in idx}")
        }.onFailure { log("index failed: $it") }
        runCatching {
            val rel = Parsers.parseAppReleases(get("https://mobileosupdates.com/apps/com.miui.gallery/?reg=gl"), "com.miui.gallery")
            log("gallery gl: ${rel.size} releases; " + rel.take(4).joinToString(" | ") { "${it.versionName} ${it.versionCode} ${it.date} ${it.size} ${it.region}" })
        }.onFailure { log("gallery failed: $it") }
        runCatching {
            val fw = Parsers.parseFirmware(get("https://mobileosupdates.com/hyperos/rothko"))
            val cur = RomBuild("OS3.0.304.0.WNNMIXM")
            val mine = fw.filter { it.isStable && it.regionCode == cur.regionCode && it.deviceCode == cur.deviceCode }
            log("rothko: ${fw.size} builds; mine=" + mine.take(3).joinToString { it.raw } + "; all=" + fw.take(8).joinToString { it.raw })
        }.onFailure { log("firmware failed: $it") }
        runCatching {
            val items = Parsers.parseRss(get("https://www.apkmirror.com/apk/xiaomi-inc/miui-gallery/feed/"))
            log("apkm feed: ${items.size} items; first=${items.firstOrNull()?.title} v=${items.firstOrNull()?.versionName} desc=${items.firstOrNull()?.description?.take(80)}")
        }.onFailure { log("apkm feed failed: $it") }
        runCatching {
            val html = get("https://www.apkmirror.com/?post_type=app_release&searchtype=apk&s=com.whatsapp")
            val paths = Parsers.apkMirrorAppPaths(html)
            val first = paths.firstOrNull()
            val rel = first?.let { Parsers.apkMirrorFirstRelease(html, it) }
            val ok = rel?.let { Parsers.mentionsPackage(get("https://www.apkmirror.com$it"), "com.whatsapp") }
            log("apkm search: paths=${paths.take(4)} release=$rel mentions=$ok")
        }.onFailure { log("apkm search failed: $it") }
        File("build").mkdirs()
        File("build/live-check.txt").writeText(out.toString())
        println(out)
    }
}
