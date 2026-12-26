package com.aadil.novaupdater.tools

import android.content.Context
import com.aadil.novaupdater.core.RomBuild
import com.aadil.novaupdater.core.RomRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// ---------------------------------------------------------------- Our website's addresses

/** Page addresses on turboenhancer.app, from assets/links.json (the same list the website publishes). */
object Site {
    private var pages: Map<String, String>? = null
    private var base = SiteLinks.BASE + "/"

    private fun load(context: Context): Map<String, String> = pages ?: runCatching {
        val o = JSONObject(context.assets.open("links.json").bufferedReader().use { it.readText() })
        base = o.optString("base", base)
        val p = o.getJSONObject("pages")
        p.keys().asSequence().associateWith { p.getString(it) }
    }.getOrDefault(emptyMap()).also { pages = it }

    /** Full address for a page key such as "build", with {build}, {codename}, {id} or {model} filled in. */
    fun url(context: Context, key: String, vararg params: Pair<String, String>): String? {
        var path = load(context)[key] ?: return null
        params.forEach { (k, v) -> path = path.replace("{$k}", v) }
        return base + path
    }

    fun absolute(context: Context, relative: String): String {
        load(context)
        return if (relative.startsWith("http")) relative else base + relative.trimStart('/')
    }
}

// ---------------------------------------------------------------- News

data class NewsItem(val date: String, val tag: String, val title: String, val body: String, val link: String?, val mine: Boolean = false)

/** News from the Turbo Enhancer website (live when online, otherwise the copy bundled with the app), plus builds for this phone. */
object News {
    private fun parse(text: String): List<NewsItem> = runCatching {
        val arr = JSONObject(text).getJSONArray("posts")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            NewsItem(o.optString("date"), o.optString("tag"), o.optString("title"), o.optString("body"), o.optString("link").ifEmpty { null },
                mine = o.optString("codename").isNotEmpty())
        }
    }.getOrDefault(emptyList())

    suspend fun posts(context: Context, codename: String): List<NewsItem> = withContext(Dispatchers.IO) {
        val live = if (SiteLinks.isLive()) runCatching { fetch(SiteLinks.BASE + "/data/news.json") }.getOrNull() else null
        val text = live ?: runCatching { context.assets.open("news.json").bufferedReader().use { it.readText() } }.getOrNull() ?: return@withContext emptyList()
        // Keep posts for everyone and posts for this phone; drop posts for other phones.
        val all = runCatching { JSONObject(text).getJSONArray("posts") }.getOrNull()
        parse(text).filterIndexed { i, _ ->
            val cn = all?.optJSONObject(i)?.optString("codename").orEmpty()
            cn.isEmpty() || cn.equals(codename, true)
        }
    }

    /** Builds for this phone as news items, newest first. */
    fun buildNews(rows: List<RomRow>, myRegion: String?): List<NewsItem> =
        rows.filter { it.date != null }.sortedByDescending { it.date }.take(12).map { r ->
            NewsItem(r.date!!, if (r.region == myRegion) "Your region" else r.region,
                "${r.rom.osLabel} ${r.build} for ${r.region}" + if (r.beta) " (beta)" else "",
                "Security patch ${r.date}. Android ${r.rom.androidVersion ?: "?"}.", null, mine = true)
        }

    private fun fetch(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        c.setRequestProperty("User-Agent", com.aadil.novaupdater.core.Http.USER_AGENT)
        return c.inputStream.bufferedReader().use { it.readText() }
    }
}

// ---------------------------------------------------------------- Next update estimate

data class Estimate(val title: String, val value: String, val basis: String, val sure: Boolean)

/**
 * Estimates when the next update, security patch and next HyperOS version may reach this phone, from the
 * dates in the public build list. These are guesses from past patterns, never promises.
 */
object NextUpdate {
    private fun d(s: String?) = runCatching { LocalDate.parse(s) }.getOrNull()
    private fun month(x: LocalDate) = "${x.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${x.year}"

    /**
     * Never shows a month that has already passed: a projected month before this one becomes "Any time now",
     * and the basis says what the pattern pointed to. [today] is a parameter for tests.
     */
    fun future(projected: LocalDate, today: LocalDate = LocalDate.now()): Pair<String, String?> {
        val thisMonth = today.withDayOfMonth(1)
        return if (projected.withDayOfMonth(1).isBefore(thisMonth)) "Any time now" to
            "The usual pattern pointed to ${month(projected)}, which has passed, so this one is running later than usual."
        else "Around ${month(projected)}" to null
    }

    fun estimate(rows: List<RomRow>, mine: RomBuild, myPatch: String): List<Estimate> {
        val out = ArrayList<Estimate>()
        val region = mine.regionCode
        val stable = rows.filter { !it.beta && it.date != null }
        val inRegion = stable.filter { it.rom.regionCode == region && it.rom.deviceCode == mine.deviceCode }
        val dates = inRegion.mapNotNull { d(it.date) }.distinct().sorted()
        val latest = dates.lastOrNull()
        val myDate = d(myPatch)
        // Gaps between the patch levels this region received.
        val gaps = dates.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }.filter { it in 14..200 }.takeLast(6)
        val gap = gaps.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
        val regionName = RomBuild.REGION_NAMES[region] ?: region
        when {
            latest != null && myDate != null && latest.isAfter(myDate) -> out += Estimate("Next update",
                "Already out for $regionName", "A build with the ${latest} security patch is listed for your region. Xiaomi sends updates in waves, so it can take days or weeks to reach every phone.", true)
            latest != null && gap != null -> {
                val (value, late) = future(latest.plusDays(gap))
                out += Estimate("Next update", value,
                    "Estimate: your region usually gets a new build about every $gap days (from ${gaps.size + 1} past builds; the newest has the $latest patch). " +
                        (late?.let { "$it " } ?: "") + "Not announced by Xiaomi.", false)
            }
            else -> out += Estimate("Next update", "Not enough history", "There aren't enough past builds for your region to estimate.", false)
        }
        // Security patch: Android patch levels are dated the 1st (or 5th) of a month.
        val newestPatch = stable.mapNotNull { d(it.date) }.maxOrNull()
        if (myDate != null) {
            val step = gap ?: 90
            val nextPatch = (latest ?: myDate).plusDays(step).withDayOfMonth(1)
            val (pv, late) = future(nextPatch)
            out += Estimate("Next security patch", if (late == null) "${month(nextPatch)} or later" else pv,
                "Estimate. Your phone has the $myPatch patch" + (newestPatch?.let { "; the newest for this phone in any region is $it" } ?: "") + "." +
                    (late?.let { " $it" } ?: ""), false)
        }
        // Next HyperOS version.
        val myMajor = mine.numbers.firstOrNull() ?: 0
        val nextMajor = myMajor + 1
        if (mine.isHyperOs) {
            val firstAnywhere = stable.filter { it.rom.isHyperOs && it.rom.numbers.firstOrNull() == nextMajor }.minByOrNull { it.date!! }
            val inMine = inRegion.any { it.rom.numbers.firstOrNull() == nextMajor }
            when {
                inMine -> out += Estimate("HyperOS $nextMajor", "Out for $regionName", "It's listed for your region. Check Xiaomi's updater.", true)
                firstAnywhere != null -> {
                    // Lag from the previous version: first build anywhere vs first in this region.
                    val prevAny = stable.filter { it.rom.isHyperOs && it.rom.numbers.firstOrNull() == myMajor }.mapNotNull { d(it.date) }.minOrNull()
                    val prevMine = inRegion.filter { it.rom.numbers.firstOrNull() == myMajor }.mapNotNull { d(it.date) }.minOrNull()
                    val lag = if (prevAny != null && prevMine != null) ChronoUnit.DAYS.between(prevAny, prevMine).coerceAtLeast(0) else null
                    val start = d(firstAnywhere.date)!!
                    val f = lag?.let { future(start.plusDays(it)) }
                    out += Estimate("HyperOS $nextMajor", f?.first ?: "Not estimated yet",
                        "Estimate. It first appeared for ${firstAnywhere.region} (patch ${firstAnywhere.date})." +
                            (lag?.let { " With HyperOS $myMajor, your region got it about $it days after the first region." } ?: "") +
                            (f?.second?.let { " $it" } ?: "") + " Xiaomi hasn't announced a date.", false)
                }
                else -> out += Estimate("HyperOS $nextMajor", "Not out anywhere yet", "No HyperOS $nextMajor build is listed for this phone in any region yet.", false)
            }
        }
        return out
    }
}

// ---------------------------------------------------------------- In-app updates

data class AppRelease(val version: String, val apkUrl: String, val name: String, val notes: String)

/** Checks the project's GitHub release for a newer Turbo Enhancer. Works while the release is public. */
object AppUpdater {
    const val RELEASE_API = "https://api.github.com/repos/AadilGillani/nova-updater/releases/tags/test-build"

    suspend fun latest(play: Boolean): Result<AppRelease> = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(RELEASE_API).openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 15000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", com.aadil.novaupdater.core.Http.USER_AGENT)
            check(c.responseCode == 200) { if (c.responseCode == 404) "The app's release page isn't public yet." else "GitHub answered ${c.responseCode}." }
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val assets = o.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .first { a -> val n = a.getString("name"); n.endsWith(".apk") && (n.contains("-play-") == play) }
            val name = apk.getString("name")
            val version = Regex("""TurboEnhancer-([0-9][0-9.]*)""").find(name)?.groupValues?.get(1) ?: error("Unknown version")
            AppRelease(version, apk.getString("browser_download_url"), name, o.optString("body"))
        }
    }

    /** True when [remote] is newer than [local] (dotted numbers). */
    fun newer(remote: String, local: String): Boolean {
        val a = remote.split('.').map { it.toIntOrNull() ?: 0 }
        val b = local.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}

// ---------------------------------------------------------------- Developer settings

/** Developer settings, unlocked by tapping the version in Settings 7 times. Testing tools only. */
object DevMode {
    private fun p(c: Context) = c.getSharedPreferences("dev_mode", Context.MODE_PRIVATE)
    fun unlocked(c: Context) = p(c).getBoolean("unlocked", false)
    fun setUnlocked(c: Context, on: Boolean) = p(c).edit().putBoolean("unlocked", on).apply()
    fun flag(c: Context, key: String) = p(c).getBoolean(key, false)
    fun setFlag(c: Context, key: String, on: Boolean) = p(c).edit().putBoolean(key, on).apply()

    /** Pre-release feature switches. These only change what this phone shows; nothing is secret or paid. */
    val FLAGS = listOf(
        "show_widget_build" to "Show work-in-progress screens",
        "verbose_errors" to "Show full error details",
        "fake_update" to "Pretend an app update is available (to test the update screen)",
        "no_cache" to "Ignore cached pages (always fetch fresh)",
    )
}

// ---------------------------------------------------------------- Download notification

/** A progress notification while the app downloads an update, so it's visible outside the app too. */
class DownloadNotice(private val context: Context, private val label: String) {
    private val id = 2000 + (label.hashCode() and 0xfff)
    private var last = -1

    private fun allowed() = android.os.Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun builder(): androidx.core.app.NotificationCompat.Builder {
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("downloads", "Downloads", android.app.NotificationManager.IMPORTANCE_LOW))
        return androidx.core.app.NotificationCompat.Builder(context, "downloads").setContentTitle(label).setOnlyAlertOnce(true)
    }

    fun progress(p: Float) {
        val pct = (p * 100).toInt()
        if (!allowed() || pct == last || (pct - last < 2 && pct != 100 && last >= 0)) return
        last = pct
        val n = builder().setSmallIcon(android.R.drawable.stat_sys_download).setContentText("Downloading… $pct%")
            .setProgress(100, pct, p <= 0f).setOngoing(true).build()
        runCatching { androidx.core.app.NotificationManagerCompat.from(context).notify(id, n) }
    }

    fun done(ok: Boolean) {
        if (!allowed()) return
        val n = builder().setSmallIcon(if (ok) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentText(if (ok) "Downloaded. Checking and installing in Turbo Enhancer." else "Download failed. Open Turbo Enhancer to try again.")
            .setAutoCancel(true).build()
        runCatching { androidx.core.app.NotificationManagerCompat.from(context).notify(id, n) }
    }
}
