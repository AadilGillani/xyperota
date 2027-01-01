package com.aadil.novaupdater.core

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

data class InstalledApp(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val isSystem: Boolean,
    val isUpdatedSystem: Boolean,
)

object AppScanner {

    private val XIAOMI_PREFIXES = listOf(
        "com.miui.", "com.xiaomi.", "com.mi.", "com.android.", "com.milink.", "com.duokan.",
        "com.mfashiongallery.", "cn.wps.moffice_eng.xiaomi", "com.aios.",
    )

    /** System apps (preinstalled or updated preinstalled) that could be Xiaomi/HyperOS apps. */
    fun systemApps(pm: PackageManager): List<InstalledApp> {
        val pkgs: List<PackageInfo> = if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }
        return pkgs.mapNotNull { pi ->
            val ai = pi.applicationInfo ?: return@mapNotNull null
            val isSystem = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
            val updated = ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
            if (!isSystem && !updated) return@mapNotNull null
            if (XIAOMI_PREFIXES.none { pi.packageName.startsWith(it) }) return@mapNotNull null
            InstalledApp(
                packageName = pi.packageName,
                label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pi.packageName),
                versionName = pi.versionName ?: "",
                versionCode = longVersionCode(pi),
                isSystem = isSystem,
                isUpdatedSystem = updated,
            )
        }.sortedBy { it.label.lowercase() }
    }

    /** Every installed app for the All apps section. System apps only if asked. */
    fun allApps(pm: PackageManager, includeSystem: Boolean, selfPackage: String,
                onProgress: (Int, Int) -> Unit = { _, _ -> }): List<InstalledApp> {
        val pkgs: List<PackageInfo> = if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }
        val visible = pkgs.filter { p ->
            val flags = p.applicationInfo?.flags ?: return@filter false
            p.packageName != selfPackage && (includeSystem ||
                flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0)
        }.distinctBy { it.packageName }
        onProgress(0, visible.size)
        return visible.mapIndexed { index, pi ->
            val ai = requireNotNull(pi.applicationInfo)
            val isSystem = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
            val updated = ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
            val record = InstalledApp(
                packageName = pi.packageName,
                label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pi.packageName),
                versionName = pi.versionName ?: "",
                versionCode = longVersionCode(pi),
                isSystem = isSystem,
                isUpdatedSystem = updated,
            )
            if ((index + 1) % 8 == 0 || index + 1 == visible.size) onProgress(index + 1, visible.size)
            record
        }.sortedBy { it.label.lowercase() }
    }

    fun installed(pm: PackageManager, pkg: String, withSignatures: Boolean = false): PackageInfo? = try {
        val flags = if (withSignatures) PackageManager.GET_SIGNING_CERTIFICATES else 0
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, flags)
        }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    @Suppress("DEPRECATION")
    fun longVersionCode(pi: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()

    /** All available certificates, including rotation history. Never use for exact current-signer labels. */
    fun signerDigests(pi: PackageInfo): Set<String> {
        val si = pi.signingInfo ?: return emptySet()
        val sigs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        return sigs?.map { sha256(it.toByteArray()) }?.toSet() ?: emptySet()
    }

    /** Raw certificate bytes, for PackageManager.hasSigningCertificate. */
    fun signerCerts(pi: PackageInfo): List<ByteArray> {
        val si = pi.signingInfo ?: return emptyList()
        val sigs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        return sigs?.map { it.toByteArray() } ?: emptyList()
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(":") { "%02X".format(it) }
}
