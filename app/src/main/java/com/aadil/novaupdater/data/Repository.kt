package com.aadil.novaupdater.data

import android.content.Context
import com.aadil.novaupdater.core.FirmwareRules
import com.aadil.novaupdater.core.AppScanner
import com.aadil.novaupdater.core.FeedItem
import com.aadil.novaupdater.core.Http
import com.aadil.novaupdater.core.InstalledApp
import com.aadil.novaupdater.core.Parsers
import com.aadil.novaupdater.core.Region
import com.aadil.novaupdater.core.RemoteRelease
import com.aadil.novaupdater.core.RomBuild
import com.aadil.novaupdater.core.compareNumbers
import com.aadil.novaupdater.core.majorOf
import com.aadil.novaupdater.core.versionNumbers
import java.io.File

enum class Channel(val label: String, val query: String) { GLOBAL("Global", "gl"), CHINA("China", "cn") }

data class AppStatus(
    val app: InstalledApp,
    /** Listed on MobileOS Updates. */
    val tracked: Boolean,
    /** Newest release in the same major version line as the installed app. */
    val latest: RemoteRelease?,
    /** Newest release overall for the chosen channel (may be a newer major line). */
    val newestOverall: RemoteRelease?,
    val error: String? = null,
    /** Why the newest release can't go on this phone, if we know. */
    val blockedReason: String? = null,
    /** Preloaded APKMirror data (from its feed), so the app sheet opens instantly. */
    val apkMirrorPath: String? = null,
    val apkMirror: FeedItem? = null,
) {
    /** A newer release exists in the same version line. */
    val newer: Boolean get() = latest != null && latest.versionCode > app.versionCode
    /** Offered as an update: newer and not known to be incompatible. */
    val hasUpdate: Boolean get() = newer && blockedReason == null
    val isBlocked: Boolean get() = newer && blockedReason != null
    val newerLineAvailable: Boolean
        get() = newestOverall != null && newestOverall.versionCode > app.versionCode &&
            newestOverall.versionCode != latest?.versionCode
    val sourcePage: String get() = "${Parsers.MOBILEOS_BASE}/apps/${app.packageName}/"
}

/** One page of an app's MobileOS Updates listing: releases, screenshots, and whether more pages exist. */
data class AppPageData(
    val releases: List<RemoteRelease>,
    val screenshots: List<String>,
    val page: Int,
    val hasMore: Boolean,
    val pageUrl: String,
)

/** Support dates for the phone. eolDate is when it stops getting updates (MobileOS Updates' "EOL Status"). */
data class Lifecycle(val eolDate: String?, val photo: String?, val aerDevices: List<String>, val isAer: Boolean?)

/** Whether an upcoming update list names this phone, and the newest published build of it. */
data class Eligibility(val label: String, val listed: Boolean?, val publishedBuild: RomBuild?, val source: String? = null, val installed: Boolean = false)

data class BuildCheckResult(
    val pageUrl: String,
    val totalBuilds: Int,
    val matches: List<RomBuild>,
    val newestInBranch: RomBuild?,
    val branchCount: Int,
)

data class FirmwareStatus(
    val current: RomBuild,
    val latestForMyBranch: RomBuild?,
    val newestAnywhere: RomBuild?,
    val builds: List<RomBuild>,
    val pageUrl: String,
    val deviceName: String? = null,
    /** False when no valid row identifies this device. Do not alert or clear history from it. */
    val evidenceComplete: Boolean = true,
) {
    val updateAvailable: Boolean
        get() = evidenceComplete && latestForMyBranch != null && latestForMyBranch in builds &&
            latestForMyBranch.isNewerThan(current)
}

data class ApkMirrorStatus(
    val app: InstalledApp,
    val appPath: String?,
    val latest: FeedItem?,
    val notFound: Boolean = false,
    val error: String? = null,
) {
    val latestVersion: String? get() = latest?.versionName
    val hasUpdate: Boolean
        get() {
            if (!AppCoverage.compared(this)) return false
            val v = latestVersion ?: return false
            return compareNumbers(versionNumbers(v), versionNumbers(app.versionName)) > 0
        }
}

/** Releases known not to install on this phone (learned when a downloaded file fails the checks). */
class CompatStore(private val file: File) {
    private val props = java.util.Properties().apply {
        if (file.exists()) runCatching { file.inputStream().use { load(it) } }
    }

    fun blockedReason(pkg: String, versionCode: Long): String? = props.getProperty("$pkg@$versionCode")

    fun markBlocked(pkg: String, versionCode: Long, reason: String) {
        props.setProperty("$pkg@$versionCode", reason)
        runCatching { file.outputStream().use { props.store(it, "incompatible releases") } }
    }
}

/** The site refused automatic access (HTTP 403/429). We stop asking instead of retrying. */
class SourceRefused : java.io.IOException("APKMirror refused the request")

class Repository(context: Context) {

    private val app = context.applicationContext
    private val http = Http(File(app.cacheDir, "net"))

    fun clearCache() = http.clear()

    companion object {
        const val AER_URL = "https://www.mi.com/global/support/android-enterprise-recommended/"
        const val EOL_LIST_URL = "https://mobileosupdates.com/eol"
        private const val DAY = 24 * 60 * 60 * 1000L
        private const val APKMIRROR = "https://www.apkmirror.com"
        private const val FEED_MAX_AGE = 6 * 60 * 60 * 1000L
    }

    /** Package names MobileOS Updates tracks. */
    fun trackedPackages(force: Boolean): Set<String> {
        val html = http.get("${Parsers.MOBILEOS_BASE}/apps/", maxAgeMs = 12 * 60 * 60 * 1000L, force = force)
        return Parsers.parseAppIndex(html)
    }

    fun installedSystemApps(): List<InstalledApp> = AppScanner.systemApps(app.packageManager)

    fun checkApp(installed: InstalledApp, channel: Channel, force: Boolean): AppStatus {
        val url = "${Parsers.MOBILEOS_BASE}/apps/${installed.packageName}/?reg=${channel.query}"
        val html = http.get(url, force = force)
        val releases = Parsers.parseAppReleases(html, installed.packageName)
            .filter { channelMatches(it, channel) }
        val newest = releases.maxByOrNull { it.versionCode }
        val myMajor = majorOf(installed.versionName)
        // Only the same major line counts as an update. A newer major line is often built for a
        // newer HyperOS/Android and may not install, so it's shown separately.
        val sameLine = releases
            .filter { myMajor == null || majorOf(it.versionName) == null || majorOf(it.versionName) == myMajor }
            .maxByOrNull { it.versionCode }
        val blocked = sameLine?.let { compat.blockedReason(installed.packageName, it.versionCode) }
        val mirrorPath = apkMirrorPathFor(installed.packageName)
        val mirror = mirrorPath?.let { runCatching { apkMirrorStatus(installed, includeBetas = false, force = false).latest }.getOrNull() }
        return AppStatus(
            installed, tracked = true, latest = sameLine, newestOverall = newest,
            blockedReason = blocked, apkMirrorPath = mirrorPath, apkMirror = mirror,
        )
    }

    /** Remembers releases that turned out not to fit this phone, so they aren't offered again. */
    val compat = CompatStore(File(app.filesDir, "incompatible.properties"))

    private fun channelMatches(r: RemoteRelease, channel: Channel): Boolean = when (channel) {
        // The site already filters by ?reg=, so only drop releases that are clearly the other region.
        Channel.GLOBAL -> r.region != Region.CHINA
        Channel.CHINA -> r.region != Region.GLOBAL
    }

    fun checkFirmware(codename: String, current: RomBuild, force: Boolean): FirmwareStatus {
        val page = "${Parsers.MOBILEOS_BASE}/hyperos/$codename"
        // A failed network read cannot confirm that this phone has the latest build.
        val html = http.get(page, force = force, allowStale = false)
        // Device pages also list builds of related phones; keep only this phone's device code.
        val listing = FirmwareRules.listing(html, codename)
        val all = listing.builds
        val builds = if (current.isValid && current.deviceCode.isNotEmpty()) {
            all.filter { it.deviceCode == current.deviceCode }
        } else all
        val latestMine = FirmwareRules.latest(builds, current, regional = true)
        val newestAny = FirmwareRules.latest(builds, current, regional = false)
        return FirmwareStatus(current, latestMine, newestAny, builds.sortedWith(FirmwareRules.order.reversed()), page,
            if (listing.deviceScoped) FirmwareRules.usableName(Parsers.parseDeviceName(html)) else null,
            evidenceComplete = listing.deviceScoped)
    }

    /** A published device build, a tracker entry and an unavailable source are different states. */
    fun eligibility(codename: String, builds: List<RomBuild>, current: RomBuild, force: Boolean = false): List<Eligibility> {
        fun entry(label: String, path: String?, matches: (RomBuild) -> Boolean): Eligibility {
            val published = builds.filter { it.isStable && matches(it) }.maxWithOrNull(FirmwareRules.order)
            val url = path?.let { "${Parsers.MOBILEOS_BASE}/$it" }
            val listed = if (published != null || url == null) null else runCatching {
                val revision = when (path) {
                    "hyperos-4-devices" -> "4.0"
                    "hyperos-4-1-devices" -> "4.1"
                    else -> null
                }
                val endpoint = if (revision == null) url else
                    "${Parsers.MOBILEOS_BASE}/wp-content/themes/hos2025/api_hyperos_devices.php?version=$revision"
                val page = http.get(endpoint, maxAgeMs = 12 * 60 * 60 * 1000L, force = force, allowStale = false)
                if (revision != null) FirmwareRules.rolloutListing(page, codename) else FirmwareRules.listed(page, codename)
            }.getOrNull()
            return Eligibility(label, listed, published, url, current.isValid && matches(current))
        }
        return listOf(
            entry("HyperOS 3", null) { it.isHyperOs && it.numbers.firstOrNull() == 3 },
            entry("HyperOS 4.0", "hyperos-4-devices") { it.isHyperOs && it.numbers.take(2) == listOf(4, 0) },
            entry("HyperOS 4.1", "hyperos-4-1-devices") { it.isHyperOs && it.numbers.take(2) == listOf(4, 1) },
            entry("Android 16", null) { it.androidVersion == 16 },
            entry("Android 17", "android17-devices") { it.androidVersion == 17 },
        )
    }

    /** Every phone on MobileOS Updates' device list: codename to name. */
    fun deviceList(): List<Pair<String, String>> =
        Parsers.parseDeviceList(http.get("${Parsers.MOBILEOS_BASE}/devices", maxAgeMs = 3 * DAY))

    /** One page of an app's releases on MobileOS Updates, plus its screenshots. */
    fun appPage(pkg: String, channel: Channel, page: Int): AppPageData {
        val url = "${Parsers.MOBILEOS_BASE}/apps/$pkg/?reg=${channel.query}" + if (page > 1) "&page=$page" else ""
        val html = http.get(url)
        val releases = Parsers.parseAppReleases(html, pkg).filter { channelMatches(it, channel) }
        val shots = if (page == 1) Parsers.parseScreenshots(html, pkg, url) else emptyList()
        return AppPageData(releases, shots, page, Parsers.hasNextPage(html, page), "${Parsers.MOBILEOS_BASE}/apps/$pkg/")
    }

    fun screenshot(url: String): ByteArray = http.getBytes(url)

    /** Every build listed on the phone's MobileOS Updates page, with region and date where shown. */
    /** A build's changelog and files, from its public tracker page. */
    fun buildDetails(pageUrl: String): com.aadil.novaupdater.core.BuildDetails {
        val html = http.get(pageUrl, maxAgeMs = 6 * 60 * 60 * 1000L)
        val files = com.aadil.novaupdater.core.BuildPage.files(html)
        val cl = com.aadil.novaupdater.core.BuildPage.changelogUrl(html)
        val (lines, pending) = if (cl != null) com.aadil.novaupdater.core.BuildPage.fetchChangelog(cl, com.aadil.novaupdater.core.Http.USER_AGENT) else (emptyList<String>() to false)
        return com.aadil.novaupdater.core.BuildDetails(lines, pending, files, com.aadil.novaupdater.core.BuildPage.built(html))
    }

    fun romRows(codename: String, force: Boolean, current: RomBuild? = null): List<com.aadil.novaupdater.core.RomRow> {
        val html = http.get("${Parsers.MOBILEOS_BASE}/hyperos/${codename.lowercase()}", force = force)
        return Parsers.parseRomRows(html, codename).filter {
            current == null || !current.isValid || !it.rom.isValid || it.rom.deviceCode == current.deviceCode
        }.sortedWith { a, b -> FirmwareRules.order.compare(b.rom, a.rom) }
    }

    /** End-of-support date and photo from the phone's MobileOS Updates page, plus Xiaomi's AER list. */
    fun lifecycle(codename: String, names: List<String>): Lifecycle {
        val html = runCatching { http.get("${Parsers.MOBILEOS_BASE}/hyperos/${codename.lowercase()}") }.getOrNull()
        val aer = runCatching { Parsers.parseAerDevices(http.get(AER_URL, maxAgeMs = 7 * 24 * 60 * 60 * 1000L)) }.getOrNull()
        val norm = { x: String -> x.lowercase().replace(Regex("[^a-z0-9+]"), "") }
        val mine = names.map(norm).filter { it.length > 3 }
        val isAer = aer?.let { list -> list.any { d -> norm(d) in mine } }
        return Lifecycle(
            eolDate = html?.let { Parsers.parseEolDate(it) },
            photo = html?.let { Parsers.parseDevicePhoto(it) },
            aerDevices = aer.orEmpty(),
            isAer = isAer,
        )
    }


    /**
     * "Check this build": looks for a build on the phone's public MobileOS Updates page.
     * Reads published data only; it never asks Xiaomi's servers or guesses download links.
     */
    fun findBuild(codename: String, version: String, android: Int?, region: String): BuildCheckResult {
        val page = "${Parsers.MOBILEOS_BASE}/hyperos/${codename.trim().lowercase()}"
        val builds = FirmwareRules.listing(http.get(page), codename.trim().lowercase()).builds
        val wanted = versionNumbers(version)
        val reg = region.trim().uppercase()
        val androidLetter = android?.let { a -> RomBuild.ANDROID_LETTERS.entries.firstOrNull { it.value == a }?.key }
        val inBranch = builds.filter { b ->
            (reg.isEmpty() || b.regionCode == reg) && (androidLetter == null || b.androidLetter == androidLetter)
        }
        val exact = inBranch.filter { wanted.isNotEmpty() && compareNumbers(it.numbers, wanted) == 0 }
        val newest = inBranch.filter { it.isStable }.maxWithOrNull(FirmwareRules.order)
        return BuildCheckResult(page, builds.size, exact, newest, inBranch.size)
    }

    /**
     * Reads APKMirror's public RSS feed for this app (only for apps we know the APKMirror page of)
     * and returns the newest release that's newer than the installed one, if any.
     */
    fun apkMirrorNewer(installed: InstalledApp): FeedItem? {
        val slug = ApkMirrorSlugs.map[installed.packageName] ?: return null
        val xml = http.get("https://www.apkmirror.com/apk/xiaomi-inc/$slug/feed/", maxAgeMs = FEED_MAX_AGE)
        val mine = versionNumbers(installed.versionName)
        val myMajor = mine.firstOrNull()
        val myRegion = Region.fromVersionName(installed.versionName)
        return Parsers.parseRss(xml).firstOrNull { item ->
            val v = item.versionName ?: return@firstOrNull false
            val nums = versionNumbers(v)
            val regionOk = myRegion == Region.UNKNOWN || Region.fromVersionName(v) == myRegion ||
                Region.fromVersionName(v) == Region.UNKNOWN
            regionOk && (myMajor == null || nums.firstOrNull() == myMajor) && compareNumbers(nums, mine) > 0
        }
    }

    // ---------- All apps (APKMirror) ----------

    private val mapFile = File(app.filesDir, "apkmirror_map.properties")
    private val map = java.util.Properties().apply {
        if (mapFile.exists()) runCatching { mapFile.inputStream().use { load(it) } }
    }

    private fun saveMap() = runCatching { mapFile.outputStream().use { map.store(it, "pkg=appPath|time") } }

    fun allApps(includeSystem: Boolean, report: (Int, Int) -> Unit = { _, _ -> }): List<InstalledApp> =
        AppScanner.allApps(app.packageManager, includeSystem, app.packageName, report)

    /**
     * The APKMirror app page for a package, if known: built-in for some Xiaomi apps, or linked by
     * you (paste the app's APKMirror link). XyperOTA never searches APKMirror automatically.
     */
    fun apkMirrorPathFor(pkg: String): String? {
        if (disabled(pkg)) return null
        map.getProperty(pkg)?.substringBefore('|')?.takeIf { it.startsWith("/apk/") }?.let { return it }
        return ApkMirrorSlugs.map[pkg]?.let { "/apk/xiaomi-inc/$it/" }
    }

    private fun disabled(pkg: String) = map.getProperty(pkg) == "off"

    internal fun paths(apps: List<InstalledApp>, extended: Boolean) =
        AppCoverage.plan(apps.filterNot { disabled(it.packageName) }, extended, ::apkMirrorPathFor)

    /** Saves the APKMirror app page you linked for a package. Returns the saved path, or null if the link isn't an APKMirror app link. */
    fun linkApkMirror(pkg: String, url: String): String? {
        val path = AppCoverage.userLink(url) ?: return null
        map.setProperty(pkg, path + "|" + System.currentTimeMillis())
        saveMap()
        return path
    }

    fun unlinkApkMirror(pkg: String) {
        map.setProperty(pkg, "off")
        saveMap()
    }

    /** Reads the app's public APKMirror feed (cached 6 hours; never more often). */
    fun apkMirrorStatus(installed: InstalledApp, includeBetas: Boolean, @Suppress("UNUSED_PARAMETER") force: Boolean,
                        extras: Boolean = false): ApkMirrorStatus {
        val path = apkMirrorPathFor(installed.packageName)
            ?: (if (extras && !disabled(installed.packageName)) AppCoverage.suggested[installed.packageName] else null)
            ?: return ApkMirrorStatus(installed, null, null, notFound = true)
        val xml = try {
            http.get("$APKMIRROR${path}feed/", maxAgeMs = FEED_MAX_AGE, allowStale = false)
        } catch (e: java.io.IOException) {
            if (e.message?.contains("HTTP 403") == true || e.message?.contains("HTTP 429") == true) throw SourceRefused()
            throw e
        }
        val items = Parsers.parseRss(xml)
            .filter { AppCoverage.feedLink(path, it.link) }
            .filter { includeBetas || !Parsers.isPreRelease(it.title) }
        return ApkMirrorStatus(installed, path, items.firstOrNull())
    }

    fun apkMirrorAppUrl(path: String) = APKMIRROR + path

    fun apkMirrorSearchUrl(pkg: String): String =
        "https://www.apkmirror.com/?post_type=app_release&searchtype=apk&s=" + java.net.URLEncoder.encode(pkg, "UTF-8")
}

/** APKMirror page names for Xiaomi apps whose package we're confident about. */
object ApkMirrorSlugs {
    val map = mapOf(
        "com.miui.gallery" to "miui-gallery",
        "com.miui.securitycenter" to "miui-security",
        "com.miui.calculator" to "miui-calculator",
        "com.miui.notes" to "miui-notes",
        "com.miui.screenrecorder" to "miui-screen-recorder",
        "com.xiaomi.mipicks" to "getapps",
        "com.android.updater" to "mi-updater",
        "com.miui.packageinstaller" to "globalpackageinstaller",
        "com.mi.android.globalminusscreen" to "xiaomi-app-vault",
        "com.miui.cleaner" to "miui-cleaner",
        "com.miui.miwallpaper" to "wallpaper",
        "com.miui.mediaeditor" to "gallery-editor",
    )
}
