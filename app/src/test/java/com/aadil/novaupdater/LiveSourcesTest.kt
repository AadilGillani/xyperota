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
        c.setRequestProperty("User-Agent", "TurboEnhancer/0.4 (CI parser check)")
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
            val url = "https://mobileosupdates.com/apps/com.miui.home/?reg=gl"
            val page = get(url)
            val shots = Parsers.parseScreenshots(page, "com.miui.home", url)
            log("screens: ${shots.size} " + shots.take(2).joinToString(" , ") + " next=" + Parsers.hasNextPage(page, 1))
            if (shots.isEmpty()) {
                val i = page.indexOf("com.miui.home_1")
                if (i >= 0) log("shot ctx: " + page.substring(maxOf(0, i - 250), minOf(page.length, i + 80)).replace(Regex("\\s+"), " "))
            }
        }.onFailure { log("screens failed: $it") }
        runCatching {
            val html = get("https://mobileosupdates.com/hyperos/rothko/version/OS4.0.1.0.XNNEUXM")
            val files = com.aadil.novaupdater.core.BuildPage.files(html)
            log("buildpage files: " + files.joinToString(" | ") { "${it.type}=${it.url != null} ${it.size}" })
            val cl = com.aadil.novaupdater.core.BuildPage.changelogUrl(html)
            log("buildpage changelog url: $cl")
            if (cl != null) {
                val (lines, pending) = com.aadil.novaupdater.core.BuildPage.fetchChangelog(cl, "TurboEnhancer/0.8 (CI parser check)")
                log("buildpage changelog: ${lines.size} lines, pending=$pending; " + lines.take(4).joinToString(" / "))
            }
        }.onFailure { log("buildpage failed: $it") }
        runCatching {
            val page = get("https://mobileosupdates.com/hyperos/rothko")
            val rows = Parsers.parseRomRows(page, "rothko")
            log("romrows: ${rows.size}; " + rows.take(6).joinToString(" | ") { "${it.build} ${it.region} ${it.date} beta=${it.beta}" })
            log("regions: " + rows.groupBy { it.region }.mapValues { it.value.size })
            log("eol: ${Parsers.parseEolDate(page)} photo=${Parsers.parseDevicePhoto(page)}")
        }.onFailure { log("romrows failed: $it") }
        runCatching {
            val dl = Parsers.parseDeviceList(get("https://mobileosupdates.com/devices"))
            log("devices: ${dl.size}; " + dl.take(6).joinToString { "${it.first}=${it.second}" } + "; rothko=" + dl.firstOrNull { it.first == "rothko" }?.second)
        }.onFailure { log("devices failed: $it") }
        runCatching {
            val aer = Parsers.parseAerDevices(get("https://www.mi.com/global/support/android-enterprise-recommended/"))
            log("aer: ${aer.size}; 14T Pro=${aer.any { it.equals("Xiaomi 14T Pro", true) }}; " + aer.take(5).joinToString())
        }.onFailure { log("aer failed: $it") }
        runCatching {
            for (u in listOf("https://mobileosupdates.com/hyperos-4-devices", "https://mobileosupdates.com/android17-devices")) {
                val t = Parsers.stripTags(get(u))
                val i = t.indexOf("14T Pro")
                log("${u.substringAfterLast('/')}: rothko=${Regex("(?i)\\brothko\\b").containsMatchIn(t)} 14TPro=${i >= 0} " +
                    (if (i >= 0) t.substring(maxOf(0, i - 80), minOf(t.length, i + 80)).replace(Regex("\\s+"), " ") else ""))
            }
        }.onFailure { log("lists failed: $it") }
        File("build").mkdirs()
        File("build/live-check.txt").writeText(out.toString())
        println(out)
    }
}
