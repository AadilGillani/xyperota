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

    /** "Wi-Fi 7, 6E…" where Android reports it (Android 11+). */
    fun wifiStandards(context: Context): String = runCatching {
        val wm = context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
        if (Build.VERSION.SDK_INT < 30) return@runCatching if (wm != null) "Yes" else "No"
        val list = listOfNotNull(
            if (Build.VERSION.SDK_INT >= 33 && wm.isWifiStandardSupported(android.net.wifi.ScanResult.WIFI_STANDARD_11BE)) "Wi-Fi 7" else null,
            if (wm.isWifiStandardSupported(android.net.wifi.ScanResult.WIFI_STANDARD_11AX)) "Wi-Fi 6" + (if (Build.VERSION.SDK_INT >= 30 && wm.is6GHzBandSupported) "E" else "") else null,
            if (wm.isWifiStandardSupported(android.net.wifi.ScanResult.WIFI_STANDARD_11AC)) "Wi-Fi 5" else null,
            if (wm.isWifiStandardSupported(android.net.wifi.ScanResult.WIFI_STANDARD_11N)) "Wi-Fi 4" else null,
        )
        list.ifEmpty { listOf("Yes") }.joinToString(", ")
    }.getOrDefault("Yes")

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
            "Firmware family" to d.firmwareCodename,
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
            "Architecture" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "Unavailable"),
            "Kernel" to (System.getProperty("os.version") ?: "Unavailable"),
        ))

        val am = context.getSystemService(android.app.ActivityManager::class.java)
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val fs = StatFs(Environment.getDataDirectory().path)
        groups += SpecGroup("Memory", listOf(
            "RAM available to Android" to "%.1f GiB".format(mem.totalMem / 1073741824.0),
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
                val aperture = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull()
                val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                val sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                // 35mm-equivalent focal length from the sensor's diagonal.
                val eq = if (focal != null && sensor != null && sensor.width > 0) {
                    val diag = Math.sqrt((sensor.width * sensor.width + sensor.height * sensor.height).toDouble())
                    (focal * 43.27 / diag).toInt()
                } else null
                val kind = when { eq == null -> null; eq < 20 -> "ultrawide"; eq < 35 -> "wide"; eq < 60 -> "portrait"; else -> "telephoto" }
                val ois = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.any { it == CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON } == true
                val parts = listOfNotNull(
                    "%.0f MP".format(mp),
                    aperture?.let { "f/%.1f".format(it) },
                    eq?.let { "${it}mm" + (kind?.let { k -> " ($k)" } ?: "") },
                    if (ois) "OIS" else null,
                )
                "$facing $id" to parts.joinToString(", ")
            }
        }.getOrNull().orEmpty()
        groups += SpecGroup("Camera", cams.ifEmpty { listOf("Cameras" to "Not reported") })

        groups += SpecGroup("Connectivity", listOf(
            "Wi-Fi" to wifiStandards(context),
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
        }.getOrNull()?.takeIf { it in 1000..50000 }
        groups += SpecGroup("Battery", listOfNotNull(
            capacity?.let { "Capacity" to "$it mAh (as the phone reports it)" },
        ).ifEmpty { listOf("Capacity" to "Not reported by this phone") })
        return groups
    }
}
