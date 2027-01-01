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

data class CheckItem(
    val title: String,
    val value: String,
    val level: CheckLevel,
    val note: String? = null,
    val category: String = "Security",
    /** 0..1 for items shown as a bar or ring, like storage used. */
    val fraction: Float? = null,
)

/** Read-only phone checks. Nothing here changes any setting. */
object DeviceCheck {

    internal fun biometricStatus(state: Int?) = when (state) {
        android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS -> "Enrolled"
        android.hardware.biometrics.BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "None enrolled"
        android.hardware.biometrics.BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Temporarily unavailable"
        android.hardware.biometrics.BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No supported sensor"
        else -> "Couldn’t verify"
    }

    fun run(context: Context): List<CheckItem> {
        val out = mutableListOf<CheckItem>()
        // Each check runs on its own, so one that the phone refuses shows "Couldn't read" instead of crashing.
        fun section(name: String, category: String, block: () -> Unit) {
            val before = out.size
            runCatching(block).onFailure {
                while (out.size > before) out.removeAt(out.size - 1)
                out += CheckItem(name, "Couldn't read", CheckLevel.INFO, it.javaClass.simpleName, category)
            }
        }
        section("Bootloader", "Security") {
        val vb = DeviceInfoReader.sysProp("ro.boot.verifiedbootstate")
        val locked = DeviceInfoReader.sysProp("ro.boot.flash.locked")
        out += when {
            vb == "green" || locked == "1" -> CheckItem("Bootloader", "Locked", CheckLevel.GOOD)
            vb == "orange" || locked == "0" -> CheckItem("Bootloader", "Unlocked", CheckLevel.WARN, "Some banking apps and Google Wallet may not work.")
            else -> CheckItem("Bootloader", "Couldn't read", CheckLevel.INFO)
        }
        }
        section("Root", "Security") {
        val su = RootInstaller.suPresent()
        out += CheckItem("Root", if (su) "Found" else "Not found", if (su) CheckLevel.WARN else CheckLevel.GOOD)
        }
        section("Security patch", "Security") {
        val patch = Build.VERSION.SECURITY_PATCH
        val months = runCatching { ChronoUnit.MONTHS.between(LocalDate.parse(patch), LocalDate.now()) }.getOrNull()
        out += CheckItem(
            "Security patch", patch,
            when { months == null -> CheckLevel.INFO; months <= 3 -> CheckLevel.GOOD; else -> CheckLevel.WARN },
            months?.let { "$it months old" },
        )
        }
        section("Developer options", "System") {
        val dev = Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        val adb = Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        out += CheckItem("Developer options", if (dev) "On" else "Off", CheckLevel.INFO, category = "System")
        out += CheckItem("USB debugging", if (adb) "On" else "Off", if (adb) CheckLevel.WARN else CheckLevel.GOOD,
            if (adb) "Turn it off when you're not using a computer." else null)
        }
        section("Battery", "Battery") {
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
            val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            out += CheckItem("Battery level", "$level%", CheckLevel.INFO, category = "Battery", fraction = level / 100f)
            out += CheckItem("Battery health", health, if (health == "Good") CheckLevel.GOOD else CheckLevel.WARN, "Reported by the phone", "Battery")
            out += CheckItem("Battery temperature", "%.1f °C".format(temp), if (temp < 40) CheckLevel.GOOD else CheckLevel.WARN,
                if (temp < 40) "Normal" else "Let it cool down", "Battery")
            if (Build.VERSION.SDK_INT >= 34) {
                val cycles = battery.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
                if (cycles >= 0) out += CheckItem("Charge cycles", "$cycles", CheckLevel.INFO, "Reported by the phone", "Battery")
            }
        }
        }
        section("Memory", "Storage & memory") {
        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        out += CheckItem("Memory", "%.1f GB free of %.1f GB".format(mem.availMem / 1e9, mem.totalMem / 1e9), CheckLevel.INFO,
            category = "Storage & memory", fraction = 1f - mem.availMem.toFloat() / mem.totalMem)
        }
        section("Storage", "Storage & memory") {
        val fs = StatFs(Environment.getDataDirectory().path)
        val free = fs.availableBytes / 1e9
        out += CheckItem("Storage", "%.0f GB free of %.0f GB".format(free, fs.totalBytes / 1e9),
            if (free > 5) CheckLevel.GOOD else CheckLevel.WARN, if (free <= 5) "Updates need free space." else "Enough room for updates",
            "Storage & memory", 1f - fs.availableBytes.toFloat() / fs.totalBytes)
        }
        section("Screen lock", "Security") {
        // More security features
        val km = context.getSystemService(android.app.KeyguardManager::class.java)
        val secure = km?.isDeviceSecure == true
        out += CheckItem("Screen lock", if (secure) "Set" else "None", if (secure) CheckLevel.GOOD else CheckLevel.WARN,
            if (secure) null else "Set a PIN, pattern or password.")
        }
        section("Fingerprint or face", "Security") {
            val state = if (Build.VERSION.SDK_INT >= 29) {
                val bm = context.getSystemService(android.hardware.biometrics.BiometricManager::class.java)
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT >= 30)
                    bm?.canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                else bm?.canAuthenticate()
            } else null
            out += CheckItem("Fingerprint or face", biometricStatus(state), CheckLevel.INFO)
        }
        section("Encryption", "Security") {
        val dpm = context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
        val enc = dpm?.storageEncryptionStatus
        val encrypted = enc == android.app.admin.DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE ||
            enc == android.app.admin.DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER
        out += CheckItem("Encryption", if (encrypted) "On" else "Off", if (encrypted) CheckLevel.GOOD else CheckLevel.WARN)
        }
        section("VPN", "Network") {
        // Network
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val vpn = caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) == true
        out += CheckItem("VPN", if (vpn) "Active" else "Off", CheckLevel.INFO, category = "Network")
        val dns = runCatching { Settings.Global.getString(context.contentResolver, "private_dns_mode") }.getOrNull()
        out += CheckItem("Private DNS", when (dns) { "hostname" -> "Custom"; "opportunistic" -> "Automatic"; "off" -> "Off"; else -> "Automatic" },
            CheckLevel.INFO, "Encrypts the names of sites you visit", "Network")
        val connection = when {
            caps == null -> "Offline"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            else -> "Other"
        }
        out += CheckItem("Connection", connection, CheckLevel.INFO, category = "Network")
        }
        section("Android version", "System") {
        out += CheckItem("Android version", "Android ${Build.VERSION.RELEASE}", CheckLevel.INFO, "API ${Build.VERSION.SDK_INT}", "System")
        out += CheckItem("Processor", Build.SUPPORTED_ABIS.firstOrNull() ?: "?", CheckLevel.INFO, Build.HARDWARE, "System")
        }
        return out
    }

    /** Share of security items that pass, 0–100. */
    fun score(items: List<CheckItem>): Int {
        val rated = items.filter { it.level != CheckLevel.INFO }
        if (rated.isEmpty()) return 0
        return rated.count { it.level == CheckLevel.GOOD } * 100 / rated.size
    }
}
