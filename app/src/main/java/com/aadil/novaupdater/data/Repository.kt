package com.aadil.novaupdater.data

import android.content.Context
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
) {
    val hasUpdate: Boolean get() = latest != null && latest.versionCode > app.versionCode
    val newerLineAvailable: Boolean
        get() = newestOverall != null && newestOverall.versionCode > app.versionCode &&
            newestOverall.versionCode != latest?.versionCode
    val sourcePage: String get() = "${Parsers.MOBILEOS_BASE}/apps/${app.packageName}/"
}

data class FirmwareStatus(
    val current: RomBuild,
    val latestForMyBranch: RomBuild?,
    val newestAnywhere: RomBuild?,
    val builds: List<RomBuild>,
    val pageUrl: String,
) {
    val updateAvailable: Boolean
        get() = latestForMyBranch != null && current.isValid && latestForMyBranch.isNewerThan(current)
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
            val v = latestVersion ?: return false
            return compareNumbers(versionNumbers(v), versionNumbers(app.versionName)) > 0
        }
}

/** The site refused automatic access (HTTP 403/429). We stop asking instead of retrying. */
class SourceRefused : java.io.IOException("APKMirror refused automatic search")

class Repository(context: Context) {

    private val app = context.applicationContext
    private val http = Http(File(app.cacheDir, "net"))

    fun clearCache() = http.clear()

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val APKMIRROR = "https://www.apkmirror.com"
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
        val sameLine = releases
            .filter { myMajor == null || majorOf(it.versionName) == null || majorOf(it.versionName) == myMajor }
            .maxByOrNull { it.versionCode }
        return AppStatus(installed, tracked = true, latest = sameLine ?: newest, newestOverall = newest)
    }

    private fun channelMatches(r: RemoteRelease, channel: Channel): Boolean = when (channel) {
        // The site already filters by ?reg=, so only drop releases that are clearly the other region.
        Channel.GLOBAL -> r.region != Region.CHINA
        Channel.CHINA -> r.region != Region.GLOBAL
    }

    fun checkFirmware(codename: String, current: RomBuild, force: Boolean): FirmwareStatus {
        val page = "${Parsers.MOBILEOS_BASE}/hyperos/$codename"
        val html = http.get(page, force = force)
        // Device pages also list builds of related phones; keep only this phone's device code.
        val all = Parsers.parseFirmware(html)
        val builds = if (current.isValid && current.deviceCode.isNotEmpty()) {
            all.filter { it.deviceCode == current.deviceCode }
        } else all
        val stable = builds.filter { it.isStable }
        val mine = stable.filter {
            current.isValid && it.regionCode == current.regionCode &&
                (current.deviceCode.isEmpty() || it.deviceCode == current.deviceCode)
        }
        val latestMine = mine.maxWithOrNull { a, b -> compareNumbers(a.numbers, b.numbers) }
        val newestAny = stable.maxWithOrNull { a, b -> compareNumbers(a.numbers, b.numbers) }
        return FirmwareStatus(current, latestMine, newestAny, builds, page)
    }

    /**
     * Reads APKMirror's public RSS feed for this app (only for apps we know the APKMirror page of)
     * and returns the newest release that's newer than the installed one, if any.
     */
    fun apkMirrorNewer(installed: InstalledApp): FeedItem? {
        val slug = ApkMirrorSlugs.map[installed.packageName] ?: return null
        val xml = http.get("https://www.apkmirror.com/apk/xiaomi-inc/$slug/feed/")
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

    fun allApps(includeSystem: Boolean): List<InstalledApp> =
        AppScanner.allApps(app.packageManager, includeSystem, app.packageName)

    /**
     * Finds the APKMirror app page for a package: search by package name, then confirm on a
     * release page that the package name really matches. Cached for 30 days ("not found" for 7).
     */
    fun findApkMirrorApp(pkg: String, force: Boolean): String? {
        val cached = map.getProperty(pkg)
        if (cached != null && !force) {
            val path = cached.substringBefore('|')
            val time = cached.substringAfter('|').toLongOrNull() ?: 0
            val age = System.currentTimeMillis() - time
            if (path == "-" && age < 7 * DAY) return null
            if (path != "-" && age < 30 * DAY) return path
        }
        ApkMirrorSlugs.map[pkg]?.let { slug -> return "/apk/xiaomi-inc/$slug/" }
        val html = try {
            http.get(apkMirrorSearchUrl(pkg), maxAgeMs = DAY)
        } catch (e: java.io.IOException) {
            if (e.message?.contains("HTTP 403") == true || e.message?.contains("HTTP 429") == true) throw SourceRefused()
            throw e
        }
        var found: String? = null
        for (path in Parsers.apkMirrorAppPaths(html).take(3)) {
            val release = Parsers.apkMirrorFirstRelease(html, path) ?: continue
            val page = http.get(APKMIRROR + release, maxAgeMs = 30 * DAY)
            if (Parsers.mentionsPackage(page, pkg)) {
                found = path
                break
            }
        }
        map.setProperty(pkg, (found ?: "-") + "|" + System.currentTimeMillis())
        saveMap()
        return found
    }

    fun apkMirrorStatus(installed: InstalledApp, includeBetas: Boolean, force: Boolean): ApkMirrorStatus {
        val path = findApkMirrorApp(installed.packageName, force)
            ?: return ApkMirrorStatus(installed, null, null, notFound = true)
        val items = Parsers.parseRss(http.get("$APKMIRROR${path}feed/", force = force))
            .filter { includeBetas || !Parsers.isPreRelease(it.title) }
        val latest = items.firstOrNull()
        return ApkMirrorStatus(installed, path, latest)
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
