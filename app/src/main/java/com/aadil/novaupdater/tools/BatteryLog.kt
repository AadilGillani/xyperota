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

    fun record(context: Context) {
        val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / b.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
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
        // At most one entry every 20 minutes.
        if (last != null && System.currentTimeMillis() - last.time < 20 * 60 * 1000L) return
        f.appendText("${System.currentTimeMillis()},$level,$temp,${cycles ?: ""},$health,$charging\n")
        val lines = f.readLines()
        if (lines.size > 2000) f.writeText(lines.takeLast(1500).joinToString("\n", postfix = "\n"))
    }

    fun read(context: Context): List<BatteryEntry> = runCatching {
        file(context).takeIf { it.exists() }?.readLines().orEmpty().mapNotNull { l ->
            val p = l.split(',')
            if (p.size < 6) null else BatteryEntry(p[0].toLong(), p[1].toInt(), p[2].toFloat(), p[3].toIntOrNull(), p[4], p[5].toBoolean())
        }
    }.getOrDefault(emptyList())
}
