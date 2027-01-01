package com.aadil.novaupdater.core

import android.annotation.SuppressLint
import android.os.Build

data class DeviceInfo(
    val marketName: String,
    val manufacturer: String,
    val model: String,
    val codename: String,
    val androidRelease: String,
    val sdkInt: Int,
    val securityPatch: String,
    val romBuild: RomBuild,
    /** The version as the phone's About page shows it, with any suffix such as .C07. */
    val fullVersion: String = "",
    val buildId: String = "",
    val osVersionName: String,
) {
    val firmwareCodename: String get() = FirmwareRules.lookupCode(codename, model, romBuild)

    val isXiaomiFamily: Boolean
        get() = manufacturer.equals("Xiaomi", true) || manufacturer.equals("Redmi", true) ||
            manufacturer.equals("POCO", true)

    /** "HyperOS 3.0", "MIUI 14", or the raw build if it isn't a Xiaomi build string. */
    val osLabel: String
        get() = when {
            osVersionName.startsWith("OS") -> "HyperOS " + osVersionName.removePrefix("OS")
            romBuild.isValid -> romBuild.osLabel
            else -> "Android $androidRelease"
        }
}

object DeviceInfoReader {

    fun read(): DeviceInfo {
        val incremental = sysProp("ro.mi.os.version.incremental").ifEmpty {
            sysProp("ro.build.version.incremental").ifEmpty { Build.VERSION.INCREMENTAL ?: "" }
        }
        val code = cleanCodename(Build.DEVICE ?: "")
        // Xiaomi keeps the marketing name in different properties per ROM; skip any that just repeat the codename.
        val market = listOf(
            "ro.product.marketname", "ro.product.vendor.marketname", "ro.product.odm.marketname",
            "ro.product.system.marketname", "ro.product.product.marketname", "ro.vendor.product.marketname",
        ).mapNotNull { FirmwareRules.usableName(sysProp(it)) }.firstOrNull { it.isNotBlank() && !it.equals(code, true) && !it.equals(Build.DEVICE, true) }
            ?: listOf(Build.MANUFACTURER, Build.MODEL).filter { !it.isNullOrBlank() }.joinToString(" ")

        return DeviceInfo(
            marketName = market,
            manufacturer = Build.MANUFACTURER ?: "",
            model = Build.MODEL ?: "",
            codename = cleanCodename(Build.DEVICE ?: ""),
            androidRelease = Build.VERSION.RELEASE ?: "",
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH ?: "",
            romBuild = RomBuild(incremental),
            fullVersion = listOf(
                sysProp("ro.mi.os.version.incremental"), sysProp("ro.build.version.incremental"),
                sysProp("ro.system.build.version.incremental"), sysProp("ro.product.build.version.incremental"),
                sysProp("ro.vendor.build.version.incremental"), Build.VERSION.INCREMENTAL ?: "",
            ).filter { it.isNotBlank() && (incremental.isEmpty() || it.startsWith(incremental)) }.maxByOrNull { it.length } ?: incremental,
            buildId = Build.ID ?: "",
            osVersionName = sysProp("ro.mi.os.version.name").ifEmpty {
                sysProp("ro.miui.ui.version.name")
            },
        )
    }

    /** Some Xiaomi builds report e.g. "garnet_global"; the sites use the bare codename. */
    private fun cleanCodename(device: String): String =
        device.lowercase().substringBefore("_global").substringBefore("_eea").substringBefore("_in")

    /**
     * Reads a system property. android.os.SystemProperties is not public API, so we try it by
     * reflection and fall back to the getprop command. Both are read-only.
     */
    @SuppressLint("PrivateApi")
    fun sysProp(key: String): String {
        try {
            val c = Class.forName("android.os.SystemProperties")
            val v = c.getMethod("get", String::class.java).invoke(null, key) as? String
            if (!v.isNullOrBlank()) return v.trim()
        } catch (_: Throwable) {
        }
        return try {
            val p = ProcessBuilder("getprop", key).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().use { it.readText() }.trim()
            p.waitFor()
            out
        } catch (_: Throwable) {
            ""
        }
    }
}
