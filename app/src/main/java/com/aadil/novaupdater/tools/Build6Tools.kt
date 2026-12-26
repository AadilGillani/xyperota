package com.aadil.novaupdater.tools

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aadil.novaupdater.core.DeviceInfoReader
import com.aadil.novaupdater.data.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Reads system properties with the getprop command. Read-only; returns null when the phone hides a value. */
object Props {
    fun get(name: String): String? = runCatching {
        val p = ProcessBuilder("getprop", name).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().use { it.readText() }.trim()
        p.waitFor(2, TimeUnit.SECONDS)
        out.ifEmpty { null }
    }.getOrNull()
}

/** Anti-rollback and bootloader state, as far as the phone shares it with apps. */
data class RollbackState(
    val antiIndex: Int?,          // Xiaomi's ro.boot.anti, if the phone reports it
    val bootState: String?,       // green = locked, orange = unlocked, yellow = custom key
    val flashLocked: Boolean?,    // ro.boot.flash.locked
    val securityPatch: String,
) {
    val unlocked: Boolean? get() = when {
        bootState == "orange" -> true
        bootState == "green" -> false
        flashLocked != null -> !flashLocked
        else -> null
    }

    companion object {
        fun read() = RollbackState(
            antiIndex = Props.get("ro.boot.anti")?.toIntOrNull(),
            bootState = Props.get("ro.boot.verifiedbootstate"),
            flashLocked = Props.get("ro.boot.flash.locked")?.let { it == "1" },
            securityPatch = Build.VERSION.SECURITY_PATCH,
        )

        /** Reads CURRENT_ANTI_VER from a fastboot package's flash_all.bat or .sh. */
        fun indexFromScript(text: String): Int? =
            Regex("""CURRENT_ANTI_VER\s*=\s*(\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("""anti["']?\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.toIntOrNull()
    }
}

/** Hashes a file the user picked, reporting progress from 0 to 1. */
object FileHash {
    suspend fun md5(context: Context, uri: Uri, onProgress: (Float) -> Unit): Pair<String, String>? = withContext(Dispatchers.IO) {
        val total = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        }.getOrNull() ?: -1L
        val md5 = MessageDigest.getInstance("MD5")
        val sha = MessageDigest.getInstance("SHA-256")
        val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
        input.use { s ->
            val buf = ByteArray(1 shl 20)
            var read = 0L
            var lastReport = 0L
            while (isActive) {
                val n = s.read(buf)
                if (n < 0) break
                md5.update(buf, 0, n); sha.update(buf, 0, n)
                read += n
                if (total > 0 && read - lastReport > (8 shl 20)) { lastReport = read; onProgress(read.toFloat() / total) }
            }
        }
        onProgress(1f)
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        hex(md5.digest()) to hex(sha.digest())
    }
}

/** Published MD5 numbers from the shared data file (assets/roms.json, same as the website). */
object PublishedRoms {
    data class Entry(val version: String, val device: String, val region: String, val size: String?, val md5: String?, val changelog: List<String> = emptyList())

    fun load(context: Context): List<Entry> = runCatching {
        val o = org.json.JSONObject(context.assets.open("roms.json").bufferedReader().use { it.readText() })
        val arr = o.getJSONArray("releases")
        (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i)
            val cl = r.optJSONArray("changelog")
            Entry(r.optString("version"), r.optString("device"), r.optString("region"),
                r.optString("size").ifEmpty { null }, r.optString("md5").ifEmpty { null },
                if (cl == null) emptyList() else (0 until cl.length()).map { cl.optString(it) }.filter { it.isNotBlank() })
        }
    }.getOrDefault(emptyList())
}

/** One sample of the heat test. */
data class HeatSample(val second: Int, val score: Long, val batteryC: Float?, val thermal: Int)

/**
 * Heat and throttling test: keeps every CPU core busy with simple math and measures how much work gets done
 * every two seconds. A phone that throttles does less work as it heats up. Stops early if the battery passes 45 °C.
 */
object HeatTest {
    const val MAX_BATTERY_C = 45f

    fun batteryTemp(context: Context): Float? {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        return if (t == Int.MIN_VALUE) null else t / 10f
    }

    fun thermalStatus(context: Context): Int =
        if (Build.VERSION.SDK_INT >= 29) context.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: 0 else 0

    fun thermalLabel(s: Int) = when (s) {
        0 -> "Normal"; 1 -> "Light"; 2 -> "Moderate"; 3 -> "Severe"; 4 -> "Critical"; 5 -> "Emergency"; 6 -> "Shutdown"; else -> "Unknown"
    }

    suspend fun run(context: Context, seconds: Int, onSample: (HeatSample) -> Unit): String? = coroutineScope {
        val counter = AtomicLong(0)
        val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 12)
        var stopReason: String? = null
        val workers = (0 until cores).map {
            async(Dispatchers.Default) {
                var x = 1.0001
                while (isActive) {
                    for (k in 0 until 20_000) x = x * 1.0000001 + 0.0000001 / x
                    counter.addAndGet(1)
                }
                x
            }
        }
        var t = 0
        while (t < seconds) {
            kotlinx.coroutines.delay(2000)
            t += 2
            val score = counter.getAndSet(0)
            val temp = batteryTemp(context)
            onSample(HeatSample(t, score, temp, thermalStatus(context)))
            if (temp != null && temp >= MAX_BATTERY_C) { stopReason = "Stopped early: the battery reached ${"%.1f".format(temp)} °C."; break }
        }
        workers.forEach { it.cancel() }
        runCatching { workers.awaitAll() }
        stopReason
    }
}

/** Our own website's build pages. Used instead of other sites once xyperota.com is online. */
object SiteLinks {
    const val BASE = "https://xyperota.com"
    @Volatile private var live: Boolean? = null

    fun buildPage(build: String) = "$BASE/builds/$build/"

    /** False until the domain is confirmed as ours, so the app never opens a site someone else may own. */
    const val CLAIMED = false

    suspend fun isLive(): Boolean = if (!CLAIMED) false else live ?: withContext(Dispatchers.IO) {
        val ok = runCatching {
            val c = URL("$BASE/").openConnection() as HttpURLConnection
            c.requestMethod = "HEAD"; c.connectTimeout = 6000; c.readTimeout = 6000
            c.responseCode in 200..399
        }.getOrDefault(false)
        live = ok
        ok
    }

    suspend fun hasBuildPage(build: String): Boolean = isLive() && withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(buildPage(build)).openConnection() as HttpURLConnection
            c.requestMethod = "HEAD"; c.connectTimeout = 6000; c.readTimeout = 6000
            c.responseCode in 200..399
        }.getOrDefault(false)
    }
}

/**
 * Rollout alerts by region: every hour, reads this phone's public build list and notifies when a new build
 * appears in one of the regions you picked. Reads published pages only; never contacts Xiaomi's servers.
 */
class RolloutWatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val regions = prefs.getStringSet(KEY_REGIONS, emptySet()).orEmpty()
        if (regions.isEmpty()) return Result.success()
        val d = DeviceInfoReader.read()
        val rows = runCatching { Repository(applicationContext).romRows(d.codename, force = true) }.getOrElse { return Result.retry() }
        val current = rows.filter { it.region in regions }.map { "${it.region}|${it.build}" }.toSet()
        val seen = prefs.getStringSet(KEY_SEEN, null)
        prefs.edit().putStringSet(KEY_SEEN, current).apply()
        if (seen == null) return Result.success() // first run only records what exists
        val fresh = (current - seen).map { it.substringBefore('|') to it.substringAfter('|') }
        if (fresh.isNotEmpty()) {
            val (region, build) = fresh.first()
            val more = if (fresh.size > 1) " and ${fresh.size - 1} more" else ""
            BuildWatchWorker.notify(applicationContext, "New build in $region: $build$more")
        }
        return Result.success()
    }

    companion object {
        const val PREFS = "rollout_watch"
        const val KEY_REGIONS = "regions"
        const val KEY_SEEN = "seen"
        private const val NAME = "rollout_watch"

        fun regions(context: Context): Set<String> =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_REGIONS, emptySet()).orEmpty()

        fun setRegions(context: Context, regions: Set<String>) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putStringSet(KEY_REGIONS, regions).remove(KEY_SEEN).apply()
            val wm = WorkManager.getInstance(context)
            if (regions.isEmpty()) { wm.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<RolloutWatchWorker>(60, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
