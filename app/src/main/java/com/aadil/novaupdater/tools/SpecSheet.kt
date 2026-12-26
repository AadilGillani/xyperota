package com.aadil.novaupdater.tools

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.ConsumerIrManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.telephony.TelephonyManager
import android.view.WindowManager
import com.aadil.novaupdater.core.DeviceInfo
import java.io.File

data class SpecGroup(val title: String, val rows: List<Pair<String, String>>)

/** A spec sheet for this phone, read from the phone itself. Grouped the way spec sites group them. */
object SpecSheet {

    fun read(context: Context, d: DeviceInfo): List<SpecGroup> {
        val pm = context.packageManager
        val groups = mutableListOf<SpecGroup>()
        fun has(f: String) = pm.hasSystemFeature(f)
        fun yes(b: Boolean) = if (b) "Yes" else "No"

        val tm = context.getSystemService(TelephonyManager::class.java)
        val sims = runCatching { if (Build.VERSION.SDK_INT >= 30) tm.activeModemCount else @Suppress("DEPRECATION") tm.phoneCount }.getOrNull()
        groups += SpecGroup("Network", listOfNotNull(
            sims?.let { "SIM slots" to "$it" },
            "Mobile data" to yes(has(PackageManager.FEATURE_TELEPHONY)),
            "eSIM" to yes(Build.VERSION.SDK_INT >= 28 && has("android.hardware.telephony.euicc")),
        ))

        groups += SpecGroup("Launch & body", listOf(
            "Name" to d.marketName,
            "Model" to d.model,
            "Codename" to d.codename,
            "Maker" to d.manufacturer,
        ))

        val wm = context.getSystemService(WindowManager::class.java)
        val display = runCatching { context.display }.getOrNull() ?: @Suppress("DEPRECATION") wm.defaultDisplay
        val bounds = if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { "${it.width()} × ${it.height()}" } else null
        val rates = display?.supportedModes?.map { it.refreshRate.toInt() }?.distinct()?.sorted()
        val dm = context.resources.displayMetrics
        val inches = if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let {
            val w = it.width() / dm.xdpi; val h = it.height() / dm.ydpi
            Math.sqrt((w * w + h * h).toDouble())
        } else null
        val hdr = if (Build.VERSION.SDK_INT >= 24) display?.hdrCapabilities?.supportedHdrTypes?.map {
            when (it) { 1 -> "Dolby Vision"; 2 -> "HDR10"; 3 -> "HLG"; 4 -> "HDR10+"; else -> "HDR" }
        }?.distinct() else null
        groups += SpecGroup("Display", listOfNotNull(
            bounds?.let { "Resolution" to "$it pixels" },
            inches?.let { "Size" to "about %.2f inches".format(it) },
            "Density" to "${dm.densityDpi} dpi",
            rates?.takeIf { it.isNotEmpty() }?.let { "Refresh rates" to it.joinToString(", ") { r -> "$r Hz" } },
            hdr?.takeIf { it.isNotEmpty() }?.let { "HDR" to it.joinToString(", ") },
        ))

        val cores = Runtime.getRuntime().availableProcessors()
        val maxFreq = (0 until cores).mapNotNull {
            runCatching { File("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull()
        }.maxOrNull()
        groups += SpecGroup("Platform", listOfNotNull(
            "OS" to "Android ${d.androidRelease}, ${d.osLabel}",
            if (Build.VERSION.SDK_INT >= 31) "Chipset" to "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else "Hardware" to Build.HARDWARE,
            "CPU" to "$cores cores" + (maxFreq?.let { " up to %.2f GHz".format(it / 1e6) } ?: ""),
            "Architecture" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "?"),
            "Kernel" to (System.getProperty("os.version") ?: "?"),
        ))

        val am = context.getSystemService(android.app.ActivityManager::class.java)
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val fs = StatFs(Environment.getDataDirectory().path)
        groups += SpecGroup("Memory", listOf(
            "RAM" to "%.0f GB".format(Math.ceil(mem.totalMem / 1e9)),
            "Storage" to "%.0f GB usable".format(fs.totalBytes / 1e9),
        ))

        val cams = runCatching {
            val cm = context.getSystemService(CameraManager::class.java)
            cm.cameraIdList.mapNotNull { id ->
                val c = cm.getCameraCharacteristics(id)
                val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                    CameraCharacteristics.LENS_FACING_BACK -> "Back"
                    else -> "Other"
                }
                val px = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE) ?: return@mapNotNull null
                val mp = px.width.toLong() * px.height / 1_000_000.0
                "$facing camera $id" to "%.0f MP".format(mp)
            }
        }.getOrNull().orEmpty()
        groups += SpecGroup("Camera", cams.ifEmpty { listOf("Cameras" to "Not reported") })

        groups += SpecGroup("Connectivity", listOf(
            "Wi-Fi" to yes(has(PackageManager.FEATURE_WIFI)),
            "Wi-Fi Direct" to yes(has(PackageManager.FEATURE_WIFI_DIRECT)),
            "Bluetooth LE" to yes(has(PackageManager.FEATURE_BLUETOOTH_LE)),
            "NFC" to yes(has(PackageManager.FEATURE_NFC)),
            "Infrared" to yes(runCatching { context.getSystemService(ConsumerIrManager::class.java)?.hasIrEmitter() == true }.getOrDefault(false)),
            "USB host" to yes(has(PackageManager.FEATURE_USB_HOST)),
            "GPS" to yes(has(PackageManager.FEATURE_LOCATION_GPS)),
        ))

        val sm = context.getSystemService(SensorManager::class.java)
        val sensors = sm.getSensorList(Sensor.TYPE_ALL)
        groups += SpecGroup("Features", listOf(
            "Fingerprint" to yes(has(PackageManager.FEATURE_FINGERPRINT)),
            "Face unlock" to yes(has("android.hardware.biometrics.face")),
            "Sensors" to "${sensors.size} (${sensors.take(6).joinToString(", ") { it.name.substringBefore(" ").take(14) }}…)",
        ))

        val capacity = runCatching {
            val cls = Class.forName("com.android.internal.os.PowerProfile")
            val pp = cls.getConstructor(Context::class.java).newInstance(context)
            (cls.getMethod("getBatteryCapacity").invoke(pp) as Double).toInt()
        }.getOrNull()?.takeIf { it > 1000 }
        groups += SpecGroup("Battery", listOfNotNull(
            capacity?.let { "Capacity" to "$it mAh (as the phone reports it)" },
        ).ifEmpty { listOf("Capacity" to "Not reported by this phone") })
        return groups
    }
}
