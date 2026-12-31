package com.aadil.novaupdater.tools

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import java.io.File

data class BatteryEntry(val time: Long, val level: Int, val tempC: Float, val cycles: Int?, val health: String, val charging: Boolean)

/** A small local history of battery level, temperature and cycles. Stays on the phone. */
object BatteryLog {

    private fun file(context: Context) = File(context.filesDir, "battery_log.csv")

    @Synchronized
    fun record(context: Context) {
        val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = BatteryDiagnostics.level(
            b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            b.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
        ) ?: return
        val temp = BatteryDiagnostics.temperature(b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)) ?: return
        val cycles = if (Build.VERSION.SDK_INT >= 34) b.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1).takeIf { it >= 0 } else null
        val health = when (b.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            else -> "Unknown"
        }
        val status = b.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val f = file(context)
        val last = read(context).lastOrNull()
        // At most one entry every 10 minutes, unless charging started or stopped.
        if (last != null && System.currentTimeMillis() - last.time < 10 * 60 * 1000L && last.charging == charging) return
        f.appendText("${System.currentTimeMillis()},$level,$temp,${cycles ?: ""},$health,$charging\n")
        val lines = f.readLines()
        if (lines.size > 2000) f.writeText(lines.takeLast(1500).joinToString("\n", postfix = "\n"))
    }

    @Synchronized
    fun read(context: Context): List<BatteryEntry> = runCatching {
        file(context).takeIf { it.exists() }?.readLines().orEmpty().mapNotNull { l ->
            val p = l.split(',')
            if (p.size != 6) return@mapNotNull null
            val time = p[0].toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            val level = p[1].toIntOrNull()?.takeIf { it in 0..100 } ?: return@mapNotNull null
            val temp = p[2].toFloatOrNull()?.takeIf { it in -40f..120f } ?: return@mapNotNull null
            val charging = p[5].toBooleanStrictOrNull() ?: return@mapNotNull null
            BatteryEntry(time, level, temp, p[3].toIntOrNull()?.takeIf { it >= 0 }, p[4].take(40), charging)
        }
    }.getOrDefault(emptyList())

    /** Delete the local history only; no system statistics are reset. */
    @Synchronized
    fun clear(context: Context): Boolean = runCatching {
        val f = file(context)
        !f.exists() || f.delete()
    }.getOrDefault(false)
}


/** Health and today's numbers, worked out from the phone and the local log. */
object BatteryStats {
    /** Health as the phone's battery driver reports it (full charge now vs. new), if readable. */
    fun healthPercent(): Int? = runCatching {
        val dir = java.io.File("/sys/class/power_supply/battery")
        val full = java.io.File(dir, "charge_full").readText().trim().toDouble()
        val design = java.io.File(dir, "charge_full_design").readText().trim().toDouble()
        healthRatio(full, design)
    }.getOrNull()

    /**
     * Battery health read through Shizuku or the ADB mode, which can see figures apps can't:
     * the battery's own health value (soh), or its full charge against its design capacity.
     * Returns the percentage and how it was worked out.
     */
    suspend fun healthViaShell(context: android.content.Context): Pair<Int, String>? {
        if (!ShellBridge.SUPPORTED || !(ShellBridge.hasPermission() || ShellBridge.adbConnected(context))) return null
        suspend fun read(path: String): Double? =
            ShellBridge.run(context, "cat $path").getOrNull()?.trim()?.lines()?.firstOrNull()?.trim()?.toDoubleOrNull()
        for (dir in listOf("battery", "bms")) {
            read("/sys/class/power_supply/$dir/soh")?.toInt()?.takeIf { it in 1..120 }?.let { return it to "the battery's own health reading" }
        }
        for (dir in listOf("battery", "bms")) {
            val full = read("/sys/class/power_supply/$dir/charge_full") ?: continue
            val design = read("/sys/class/power_supply/$dir/charge_full_design") ?: continue
            healthRatio(full, design)
                ?.let { return it to "full charge ${(full / 1000).toInt()} mAh of ${(design / 1000).toInt()} mAh when new" }
        }
        return null
    }

    internal fun healthRatio(full: Double, design: Double): Int? {
        if (!full.isFinite() || !design.isFinite() || full <= 0 || design <= 0) return null
        val ratio = full / design * 100
        return ratio.takeIf { it in 1.0..120.0 }?.toInt()
    }

    /** How many times charging started today, from the log. */
    fun chargesToday(entries: List<BatteryEntry>): Int {
        val start = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        var count = 0
        var prev: Boolean? = null
        for (e in entries) {
            if (e.time >= start && e.charging && prev == false) count++
            prev = e.charging
        }
        return count
    }
}

class BatteryLogWorker(context: Context, params: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { BatteryLog.record(applicationContext) }
        return Result.success()
    }

    companion object {
        private const val NAME = "battery_log"
        fun set(context: Context, on: Boolean) {
            val wm = androidx.work.WorkManager.getInstance(context)
            if (on) {
                val req = androidx.work.PeriodicWorkRequestBuilder<BatteryLogWorker>(15, java.util.concurrent.TimeUnit.MINUTES).build()
                wm.enqueueUniquePeriodicWork(NAME, androidx.work.ExistingPeriodicWorkPolicy.KEEP, req)
            } else wm.cancelUniqueWork(NAME)
        }
    }
}
