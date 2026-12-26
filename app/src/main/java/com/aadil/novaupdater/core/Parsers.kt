package com.aadil.novaupdater.core

/**
 * Pure-Kotlin parsers for the public pages and feeds Turbo Enhancer reads.
 * No Android imports here, so these can be unit-tested on a plain JVM.
 */

/** One release of a system app as listed on MobileOS Updates. */
data class RemoteRelease(
    val versionName: String,
    val versionCode: Long,
    val date: String?,
    val size: String?,
    val pageUrl: String,
) {
    val region: Region get() = Region.fromVersionName(versionName)
}

enum class Region(val label: String) {
    GLOBAL("Global"), CHINA("China"), UNKNOWN("Any");

    companion object {
        fun fromVersionName(v: String): Region {
            val s = v.lowercase()
            return when {
                Regex("""(^|[-_.])(cn|china)($|[-_.])""").containsMatchIn(s) -> CHINA
                Regex("""(^|[-_.])(gl|global|eea|eu|in|ru|id|tr|tw|jp|mi)($|[-_.])""").containsMatchIn(s) ||
                    s.startsWith("g-") -> GLOBAL
                else -> UNKNOWN
            }
        }
    }
}

/** One item from an APKMirror RSS feed. */
data class FeedItem(val title: String, val link: String, val pubDate: String?, val description: String? = null) {
    /** "Xiaomi Gallery 4.3.1.15-global by Xiaomi Inc." -> "4.3.1.15-global" */
    val versionName: String?
        get() {
            val noBy = title.substringBeforeLast(" by ").trim()
            return noBy.split(' ').lastOrNull { it.isNotEmpty() && it[0].isDigit() }
        }
}

/** A HyperOS / MIUI ROM build string, e.g. OS3.0.304.0.WNNMIXM or V14.0.6.0.TMOMIXM. */
data class RomBuild(val raw: String) {
    private val m = ROM_REGEX.matchEntire(raw.trim())
    val isValid: Boolean get() = m != null
    val isHyperOs: Boolean get() = m?.groupValues?.get(1) == "OS"
    val numbers: List<Int> get() = m?.groupValues?.get(2)?.split('.')?.mapNotNull { it.toIntOrNull() } ?: emptyList()
    val suffix: String get() = m?.groupValues?.get(3) ?: ""

    /** "HyperOS 3.0" or "MIUI 14" */
    val osLabel: String
        get() = when {
            !isValid -> raw
            isHyperOs -> "HyperOS ${numbers.getOrElse(0) { 0 }}.${numbers.getOrElse(1) { 0 }}"
            else -> "MIUI ${numbers.getOrElse(0) { 0 }}"
        }

    /** Letter that encodes the Android version, e.g. W = Android 16, X = Android 17. */
    val androidLetter: Char? get() = suffix.getOrNull(0)
    val androidVersion: Int? get() = androidLetter?.let { ANDROID_LETTERS[it] }
    val deviceCode: String get() = if (suffix.length >= 3) suffix.substring(1, 3) else ""
    val regionCode: String get() = if (suffix.length >= 5) suffix.substring(3, 5) else ""
    val regionName: String get() = REGION_NAMES[regionCode] ?: regionCode.ifEmpty { "Unknown" }

    /** Stable builds end with XM. Others (DC, etc.) are betas or special builds. */
    val isStable: Boolean get() = suffix.endsWith("XM")

    fun isNewerThan(other: RomBuild): Boolean = compareNumbers(numbers, other.numbers) > 0

    companion object {
        val ROM_REGEX = Regex("""(OS|V)(\d+(?:\.\d+){2,3})\.([A-Z]{7})""")
        val ANDROID_LETTERS = mapOf(
            'S' to 12, 'T' to 13, 'U' to 14, 'V' to 15, 'W' to 16, 'X' to 17, 'Y' to 18,
        )
        val REGION_NAMES = mapOf(
            "MI" to "Global", "EU" to "EEA", "IN" to "India", "CN" to "China",
            "RU" to "Russia", "ID" to "Indonesia", "TR" to "Turkey", "TW" to "Taiwan",
            "JP" to "Japan", "KR" to "Korea", "LM" to "Latin America", "TH" to "Thailand",
        )
    }
}

object Parsers {

    private val TAG = Regex("<[^>]+>")
    private val SPACE = Regex("""\s+""")

    fun stripTags(html: String): String =
        decodeEntities(html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ").replace(TAG, " "))
            .replace(SPACE, " ").trim()

    fun decodeEntities(s: String): String = s
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'")
        .replace("&nbsp;", " ").replace("&#8211;", "-").replace("&#8217;", "'")

    /** Package names linked from the MobileOS Updates /apps/ index. */
    fun parseAppIndex(html: String): Set<String> =
        Regex("""/apps/([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)/""")
            .findAll(html).map { it.groupValues[1] }.toSortedSet()

    private const val MONTHS =
        "January|February|March|April|May|June|July|August|September|October|November|December"

    /**
     * Releases listed on a MobileOS Updates app page (/apps/<pkg>/).
     * Each release shows "<version> <Month d, yyyy> <size> MB" followed by a
     * Download link to /apps/<pkg>/<versionCode>. We read the version codes from the
     * links and the names/dates/sizes from the visible text, and pair them in order.
     */
    fun parseAppReleases(html: String, pkg: String, baseUrl: String = MOBILEOS_BASE): List<RemoteRelease> {
        val linkRegex = Regex("""/apps/${Regex.escape(pkg)}/(\d{3,})""")
        val rowRegex = Regex(
            """([0-9A-Za-z][0-9A-Za-z.\-_]*\d[0-9A-Za-z.\-_]*)\s+((?:$MONTHS)\s+\d{1,2},\s+\d{4})\s+([\d.,]+\s*(?:KB|MB|GB))""",
        )
        val byCode = LinkedHashMap<Long, RemoteRelease>()
        var prevEnd = 0
        for (m in linkRegex.findAll(html)) {
            val code = m.groupValues[1].toLongOrNull()
            // Text between the previous download link and this one holds this release's row.
            val segment = stripTags(html.substring(prevEnd, m.range.first))
            prevEnd = m.range.last + 1
            if (code == null) continue
            val row = rowRegex.findAll(segment).lastOrNull()
            val existing = byCode[code]
            if (row == null) {
                if (existing == null) {
                    byCode[code] = RemoteRelease(code.toString(), code, null, null, "$baseUrl/apps/$pkg/$code")
                }
                continue
            }
            if (existing == null || existing.date == null) {
                byCode[code] = RemoteRelease(
                    versionName = row.groupValues[1],
                    versionCode = code,
                    date = row.groupValues[2],
                    size = row.groupValues[3],
                    pageUrl = "$baseUrl/apps/$pkg/$code",
                )
            }
        }
        return byCode.values.toList()
    }

    /** The phone's marketing name from a MobileOS Updates device page title, e.g. "Xiaomi 14T Pro". */
    fun parseDeviceName(html: String): String? {
        val title = Regex("(?is)<h1[^>]*>(.*?)</h1>").find(html)?.groupValues?.get(1)?.let { stripTags(it) }
            ?: Regex("(?is)<title>(.*?)</title>").find(html)?.groupValues?.get(1)?.let { decodeEntities(it) }
            ?: return null
        val cut = title.split(" - ", " | ", " – ", " HyperOS", " MIUI", " Firmware", " Update", " ROM", " (", " /")
            .first().trim()
        return cut.takeIf { it.length in 3..40 && it.any { ch -> ch.isLetter() } }
    }

    /** Every ROM build string on a MobileOS Updates device page, newest first per branch. */
    fun parseFirmware(html: String): List<RomBuild> =
        RomBuild.ROM_REGEX.findAll(html).map { RomBuild(it.value) }
            .filter { it.isValid }
            .distinctBy { it.raw }
            .toList()

    /** Minimal RSS 2.0 reader for APKMirror feeds. */
    fun parseRss(xml: String): List<FeedItem> {
        val items = Regex("(?is)<item>(.*?)</item>").findAll(xml)
        return items.mapNotNull { m ->
            val body = m.groupValues[1]
            fun tag(name: String): String? =
                Regex("(?is)<$name>(.*?)</$name>").find(body)?.groupValues?.get(1)
                    ?.replace(Regex("(?is)^<!\\[CDATA\\[(.*)]]>$"), "$1")
                    ?.let { decodeEntities(it).trim() }
            val title = tag("title") ?: return@mapNotNull null
            val link = tag("link") ?: return@mapNotNull null
            val desc = tag("description")?.let { stripTags(it) }
                ?.takeUnless { it.contains("appeared first on APKMirror", ignoreCase = true) }
                ?.take(1200)
            FeedItem(title, link, tag("pubDate"), desc)
        }.toList()
    }

    /** Distinct APKMirror app pages (/apk/<developer>/<app>/) linked from a search results page, in order. */
    fun apkMirrorAppPaths(html: String): List<String> =
        Regex("""/apk/([a-z0-9-]+)/([a-z0-9-]+)/[a-z0-9-]+-release/""")
            .findAll(html).map { "/apk/${it.groupValues[1]}/${it.groupValues[2]}/" }
            .distinct().toList()

    /** First release page link (/apk/<dev>/<app>/<release>/) for the given app path. */
    fun apkMirrorFirstRelease(html: String, appPath: String): String? =
        Regex(Regex.escape(appPath) + """[a-z0-9-]+-release/""").find(html)?.value

    /** True if the page mentions exactly this package name (not a longer one like com.x.y.beta). */
    fun mentionsPackage(html: String, pkg: String): Boolean {
        val r = Regex("(?<![A-Za-z0-9_.])" + Regex.escape(pkg))
        for (m in r.findAll(html)) {
            val rest = html.substring(m.range.last + 1, minOf(html.length, m.range.last + 12))
            if (rest.isEmpty()) return true
            val c = rest[0]
            if (c.isLetterOrDigit() || c == '_') continue
            if (c == '.') {
                val word = rest.drop(1).takeWhile { it.isLetterOrDigit() || it == '_' }
                if (word.isEmpty() || word.lowercase() in setOf("png", "webp", "jpg", "jpeg", "gif", "apk")) return true
                continue
            }
            return true
        }
        return false
    }

    fun isPreRelease(title: String): Boolean {
        val t = title.lowercase()
        return Regex("""\b(beta|alpha|preview|canary|nightly|dev)\b""").containsMatchIn(t)
    }

    const val MOBILEOS_BASE = "https://mobileosupdates.com"
}

/** Numeric, segment-by-segment comparison of two lists. */
fun compareNumbers(a: List<Int>, b: List<Int>): Int {
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x.compareTo(y)
    }
    return 0
}

/** Leading numeric parts of a version name: "G-17.0.3.19" -> [17,0,3,19], "V1-250221" -> [1,250221]. */
fun versionNumbers(name: String): List<Int> =
    Regex("""\d+""").findAll(name).take(6).mapNotNull { it.value.toIntOrNull() }.toList()

/** Major line of a version name, used so we don't suggest a jump to another app generation by default. */
fun majorOf(name: String): Int? = versionNumbers(name).firstOrNull()
