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
    val osVersionName: String,
) {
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
        val market = sysProp("ro.product.marketname").ifEmpty {
            sysProp("ro.product.vendor.marketname")
        }.ifEmpty { "${Build.MANUFACTURER} ${Build.MODEL}" }

        return DeviceInfo(
            marketName = market,
            manufacturer = Build.MANUFACTURER ?: "",
            model = Build.MODEL ?: "",
            codename = cleanCodename(Build.DEVICE ?: ""),
            androidRelease = Build.VERSION.RELEASE ?: "",
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH ?: "",
            romBuild = RomBuild(incremental),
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
