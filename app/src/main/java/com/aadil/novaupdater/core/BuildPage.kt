package com.aadil.novaupdater.core

import java.net.HttpURLConnection
import java.net.URL

/** One downloadable file for a build. [url] is null when the type exists but no official link is listed. */
data class RomFile(val type: String, val explain: String, val name: String?, val url: String?, val size: String?)

data class BuildDetails(val changelog: List<String>, val changelogPending: Boolean, val files: List<RomFile>, val built: String?)

/**
 * Reads a build's page on the public tracker: the changelog (which the page loads from its own changelog
 * address after you tap Read More) and the files. Only links on Xiaomi's own file servers are offered;
 * files that other sites host (root patches, firmware bundles) are not linked.
 */
object BuildPage {

    /** Hosts Xiaomi uses for official ROM downloads. */
    private val XIAOMI_HOST = Regex("""(^|\.)(miui\.com|xiaomi\.com|mi\.com|xiaomi\.net|miui-ota-update[a-z0-9-]*\.oss-[a-z0-9-]+\.aliyuncs\.com)$""")

    fun isXiaomiHost(url: String): Boolean = runCatching { XIAOMI_HOST.containsMatchIn(URL(url).host.lowercase()) || URL(url).host.lowercase().startsWith("bkt-sgp-miui-ota-update") }.getOrDefault(false)

    fun changelogUrl(html: String): String? =
        Regex("""data-generator-url="([^"]+t=changelog[^"]*)"""").find(html)?.groupValues?.get(1)?.replace("&amp;", "&")
            ?.takeIf { it.startsWith("https://mobileosupdates.com/") }

    /** Turns the changelog HTML into plain lines (headings and items). */
    fun changelogLines(html: String): List<String> {
        val text = html
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(p|li|h[1-6]|div|tr)>"), "\n")
            .replace(Regex("(?i)<li[^>]*>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#039;", "'").replace("&nbsp;", " ")
            .replace("&lt;", "<").replace("&gt;", ">")
        return text.lines().map { it.trim().trimStart('•', '-', '·', '*').trim() }
            .filter { it.isNotEmpty() && !Regex("(?i)^(complete changelog|changelog|close|read more|loading changelog\\.*)$").matches(it) }
            .filter { !it.contains("is being prepared", true) && !it.contains("not available right now", true) }
            .distinct()
    }

    /** Fetches the changelog; returns (lines, stillPreparing). The tracker answers 202 while it prepares one. */
    fun fetchChangelog(url: String, userAgent: String, tries: Int = 5): Pair<List<String>, Boolean> {
        repeat(tries) { attempt ->
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 20_000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "text/html,*/*")
            }
            try {
                val code = c.responseCode
                if (code == 200) {
                    val lines = changelogLines(c.inputStream.bufferedReader().use { it.readText() })
                    if (lines.isNotEmpty()) return lines to false
                }
                if (code != 202 && code != 200) return emptyList<String>() to false
            } finally { c.disconnect() }
            Thread.sleep(3_000L * (attempt + 1))
        }
        return emptyList<String>() to true
    }

    private fun sizeNear(html: String, from: Int): String? {
        val window = html.substring(from, minOf(html.length, from + 1500)).replace(Regex("<[^>]+>"), " ")
        return Regex("""(\d+(?:\.\d+)?)\s*(GB|MB)""", RegexOption.IGNORE_CASE).find(window)?.let { "${it.groupValues[1]} ${it.groupValues[2].uppercase()}" }
    }

    fun files(html: String): List<RomFile> {
        val links = Regex("""href="(https://[^"]+\.(zip|tgz))"""", RegexOption.IGNORE_CASE).findAll(html).toList()
        fun find(pred: (String) -> Boolean) = links.firstOrNull { pred(it.groupValues[1]) && isXiaomiHost(it.groupValues[1]) }
        val recovery = find { it.contains("ota_full", true) || (it.endsWith(".zip", true) && !it.contains("incremental", true)) }
        val incremental = find { it.contains("incremental", true) || Regex("""ota-[^/]*-[^/]*\.zip$""").containsMatchIn(it) && !it.contains("ota_full") }
        val fastboot = find { it.endsWith(".tgz", true) }
        fun file(m: MatchResult?) = m?.groupValues?.get(1)
        fun size(m: MatchResult?, full: Boolean): String? {
            val s = m?.let { sizeNear(html, it.range.first) } ?: return null
            // A full ROM is several GB; a small number next to it belongs to something else on the page.
            return if (full && s.endsWith("MB")) null else s
        }
        val firmwareListed = html.contains("firmware images", true)
        return listOf(
            RomFile("Recovery ROM (full OTA)", "Installs from the Updater app or Settings. Keeps your data.",
                file(recovery)?.substringAfterLast('/'), file(recovery), size(recovery, true)),
            RomFile("Incremental OTA", "A small update from the build before. Only works on that exact build.",
                file(incremental)?.substringAfterLast('/'), file(incremental), size(incremental, false)),
            RomFile("Fastboot ROM", "Flashed from a computer with Mi Flash. Needs an unlocked bootloader and usually wipes the phone.",
                file(fastboot)?.substringAfterLast('/'), file(fastboot), size(fastboot, true)),
            RomFile("Firmware images", if (firmwareListed) "Separate partition images. Only listed on other sites, so Turbo Enhancer doesn't link them." else "Separate partition images, for advanced flashing.",
                null, null, null),
        )
    }

    fun built(html: String): String? =
        Regex("""Build Date:?\s*(?:<[^>]+>\s*)*([0-9]{4}-[0-9]{2}-[0-9]{2}[^<]{0,12})""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.trim()
}
