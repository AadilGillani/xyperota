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
        c.setRequestProperty("User-Agent", "TurboEnhancer/0.2 (CI parser check)")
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
            val rel = Parsers.parseAppReleases(get("https://mobileosupdates.com/apps/com.miui.home/?reg=gl"), "com.miui.home")
            log("launcher gl: " + rel.take(5).joinToString(" | ") { "${it.versionName} ${it.versionCode} ${it.date}" })
            val first = rel.firstOrNull()
            if (first != null) {
                val page = get(first.pageUrl)
                val text = Parsers.stripTags(page)
                log("dl page len=${page.length} text: " + text.take(380))
                log("dl page text2: " + text.drop(380).take(380))
                val hrefs = Regex("href=[\"']([^\"']+)[\"']").findAll(page).map { it.groupValues[1] }
                    .filter { it.contains(".apk", true) || it.contains("download", true) || it.contains("dl", true) }.distinct().take(12).toList()
                log("dl hrefs: " + hrefs.joinToString(" , "))
                val android = Regex("(?i)(android[^.<]{0,40})").findAll(text).map { it.value }.distinct().take(8).toList()
                log("dl android mentions: " + android.joinToString(" | "))
                val i = page.indexOf("download.mobileosupdates.com")
                if (i >= 0) log("dl host ctx: " + page.substring(maxOf(0, i - 300), minOf(page.length, i + 300)).replace(Regex("\\s+"), " "))
                val b = page.indexOf("<button")
                if (b >= 0) log("button ctx: " + page.substring(b, minOf(page.length, b + 600)).replace(Regex("\\s+"), " "))
                val sc = Regex("(?is)<script[^>]*>(.*?)</script>").findAll(page).map { it.groupValues[1] }
                    .filter { it.contains("download", true) }.map { it.replace(Regex("\\s+"), " ").take(380) }.take(3).toList()
                sc.forEachIndexed { k, t -> log("script$k: $t") }
                val btn = Regex("(?is)<(a|button)[^>]*(download|dl-btn|btn)[^>]*>").findAll(page).map { it.value.take(160) }.distinct().take(6).toList()
                log("dl buttons: " + btn.joinToString(" ## "))
            }
        }.onFailure { log("launcher failed: $it") }
        File("build").mkdirs()
        File("build/live-check.txt").writeText(out.toString())
        println(out)
    }
}
