package com.aadil.novaupdater.tools

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import com.aadil.novaupdater.core.DeviceInfoReader
import com.aadil.novaupdater.core.RootInstaller
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class CheckLevel { GOOD, INFO, WARN }

data class CheckItem(val title: String, val value: String, val level: CheckLevel, val note: String? = null)

/** Read-only phone checks. Nothing here changes any setting. */
object DeviceCheck {

    fun run(context: Context): List<CheckItem> {
        val out = mutableListOf<CheckItem>()

        val vb = DeviceInfoReader.sysProp("ro.boot.verifiedbootstate")
        val locked = DeviceInfoReader.sysProp("ro.boot.flash.locked")
        out += when {
            vb == "green" || locked == "1" -> CheckItem("Bootloader", "Locked", CheckLevel.GOOD)
            vb == "orange" || locked == "0" -> CheckItem("Bootloader", "Unlocked", CheckLevel.WARN, "Some banking apps and Google Wallet may not work.")
            else -> CheckItem("Bootloader", "Couldn't read", CheckLevel.INFO)
        }

        val su = RootInstaller.suPresent()
        out += CheckItem("Root", if (su) "Found" else "Not found", if (su) CheckLevel.WARN else CheckLevel.GOOD)

        val patch = Build.VERSION.SECURITY_PATCH
        val months = runCatching { ChronoUnit.MONTHS.between(LocalDate.parse(patch), LocalDate.now()) }.getOrNull()
        out += CheckItem(
            "Security patch", patch,
            when { months == null -> CheckLevel.INFO; months <= 3 -> CheckLevel.GOOD; else -> CheckLevel.WARN },
            months?.let { "$it months old" },
        )

        val dev = Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        val adb = Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        out += CheckItem("Developer options", if (dev) "On" else "Off", CheckLevel.INFO)
        out += CheckItem("USB debugging", if (adb) "On" else "Off", if (adb) CheckLevel.WARN else CheckLevel.GOOD,
            if (adb) "Turn it off when you're not using a computer." else null)

        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (battery != null) {
            val health = when (battery.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
                BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
                BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
                else -> "Unknown"
            }
            val temp = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            out += CheckItem("Battery health", health, if (health == "Good") CheckLevel.GOOD else CheckLevel.INFO, "Reported by the phone")
            out += CheckItem("Battery temperature", "%.1f °C".format(temp), if (temp < 40) CheckLevel.GOOD else CheckLevel.WARN)
            if (Build.VERSION.SDK_INT >= 34) {
                val cycles = battery.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
                if (cycles >= 0) out += CheckItem("Charge cycles", "$cycles", CheckLevel.INFO, "Reported by the phone")
            }
        }

        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        out += CheckItem("Memory", "%.1f GB free of %.1f GB".format(mem.availMem / 1e9, mem.totalMem / 1e9), CheckLevel.INFO)

        val fs = StatFs(Environment.getDataDirectory().path)
        val free = fs.availableBytes / 1e9
        out += CheckItem("Storage", "%.0f GB free of %.0f GB".format(free, fs.totalBytes / 1e9),
            if (free > 5) CheckLevel.GOOD else CheckLevel.WARN, if (free <= 5) "Updates need free space." else null)

        out += CheckItem("Processor", Build.SUPPORTED_ABIS.firstOrNull() ?: "?", CheckLevel.INFO, Build.HARDWARE)
        return out
    }

    /** Share of security items that pass, 0–100. */
    fun score(items: List<CheckItem>): Int {
        val rated = items.filter { it.level != CheckLevel.INFO }
        if (rated.isEmpty()) return 0
        return rated.count { it.level == CheckLevel.GOOD } * 100 / rated.size
    }
}
