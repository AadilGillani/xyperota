package com.aadil.novaupdater.core

import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.FeatureInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import java.io.File
import java.util.zip.ZipFile

enum class ManifestComponentKind(val label: String) {
    ACTIVITY("Activities"), SERVICE("Services"), RECEIVER("Receivers"), PROVIDER("Providers")
}

/** Declarative PackageManager snapshot, not an activity launcher or a runtime-reachability test. */
data class ManifestComponent(
    val name: String,
    val kind: ManifestComponentKind,
    val exported: Boolean,
    val enabled: Boolean,
    val processName: String?,
    val permission: String?,
    val authority: String? = null,
    val readPermission: String? = null,
    val writePermission: String? = null,
    val grantsUris: Boolean? = null,
)

data class ManifestPermission(val name: String, val protection: String)
data class ManifestFeature(val name: String, val required: Boolean)
data class ManifestDetails(
    val components: List<ManifestComponent>,
    val componentTotal: Int,
    val applicationFlags: List<Pair<String, Boolean>>,
    val packageEnabled: Boolean?,
    val features: List<ManifestFeature>,
    val declaredPermissions: List<ManifestPermission>,
    val metadataKeys: List<String>,
    val splitNames: List<String>,
    val installer: String?,
    val firstInstalledAt: Long?,
    val updatedAt: Long?,
)

object ManifestInspector {
    const val MAX_COMPONENTS = 3000
    const val MAX_FIELDS = 1000

    /** Local read-only view of metadata Android returns; archive has no current grants or runtime overrides. */
    fun read(pi: PackageInfo?, pm: PackageManager, installed: Boolean): ManifestDetails? {
        pi ?: return null
        val ai = pi.applicationInfo
        val total = listOf(pi.activities?.size ?: 0, pi.services?.size ?: 0,
            pi.receivers?.size ?: 0, pi.providers?.size ?: 0).sum()
        val components = mutableListOf<ManifestComponent>()
        fun add(info: ComponentInfo, kind: ManifestComponentKind, permission: String? = null,
                authority: String? = null, readPermission: String? = null, writePermission: String? = null, grantsUris: Boolean? = null) {
            if (components.size >= MAX_COMPONENTS) return
            val name = info.name?.take(500)?.takeIf { it.isNotBlank() } ?: return
            components += ManifestComponent(name, kind, info.exported, info.enabled,
                info.processName?.take(500), permission?.take(500), authority?.take(500),
                readPermission?.take(500), writePermission?.take(500), grantsUris)
        }
        pi.activities?.take(MAX_COMPONENTS)?.forEach { add(it, ManifestComponentKind.ACTIVITY, it.permission) }
        pi.services?.take(MAX_COMPONENTS)?.forEach { add(it, ManifestComponentKind.SERVICE, it.permission) }
        pi.receivers?.take(MAX_COMPONENTS)?.forEach { add(it, ManifestComponentKind.RECEIVER, it.permission) }
        pi.providers?.take(MAX_COMPONENTS)?.forEach {
            add(it, ManifestComponentKind.PROVIDER, authority = it.authority, readPermission = it.readPermission,
                writePermission = it.writePermission, grantsUris = it.grantUriPermissions)
        }
        val flags = ai?.let {
            listOf(
                "Debuggable" to (it.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0),
                "Test-only flag" to (it.flags and ApplicationInfo.FLAG_TEST_ONLY != 0),
                "Allows Android backup" to (it.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0),
                "Has code" to (it.flags and ApplicationInfo.FLAG_HAS_CODE != 0),
                "Uses cleartext traffic flag" to (it.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC != 0),
                "Supports RTL" to (it.flags and ApplicationInfo.FLAG_SUPPORTS_RTL != 0),
            )
        }.orEmpty()
        val features = pi.reqFeatures?.take(MAX_FIELDS)?.mapNotNull {
            val featureName = it.name?.take(500) ?: if (it.reqGlEsVersion != 0) "OpenGL ES ${it.glEsVersion}" else null
            featureName?.let { name -> ManifestFeature(name, it.flags and FeatureInfo.FLAG_REQUIRED != 0) }
        }.orEmpty()
        val declaredPermissions = pi.permissions?.take(MAX_FIELDS)?.mapNotNull {
            val name = it.name?.take(500) ?: return@mapNotNull null
            val base = when (it.protection) {
                PermissionInfo.PROTECTION_NORMAL -> "Normal"
                PermissionInfo.PROTECTION_DANGEROUS -> "Dangerous"
                PermissionInfo.PROTECTION_SIGNATURE -> "Signature"
                else -> "Other (${it.protection})"
            }
            val extras = it.protectionFlags
            ManifestPermission(name, if (extras != 0) "$base · flags 0x${extras.toString(16)}" else base)
        }.orEmpty()
        val installer = if (installed) runCatching {
            if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pi.packageName).installingPackageName
            else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pi.packageName)
            }
        }.getOrNull() else null
        return ManifestDetails(
            components = components.sortedWith(compareBy({ it.kind.ordinal }, { it.name })),
            componentTotal = total,
            applicationFlags = flags,
            packageEnabled = ai?.enabled,
            features = features.sortedBy { it.name },
            declaredPermissions = declaredPermissions.sortedBy { it.name },
            // Names only: do not display arbitrary metadata values (they may contain secrets).
            metadataKeys = runCatching { ai?.metaData?.keySet()?.take(MAX_FIELDS)?.map { it.take(500) }?.sorted() }.getOrNull().orEmpty(),
            splitNames = pi.splitNames?.take(MAX_FIELDS)?.map { it.take(500) }.orEmpty(),
            installer = installer?.take(500),
            firstInstalledAt = if (installed) pi.firstInstallTime.takeIf { it > 0L } else null,
            updatedAt = if (installed) pi.lastUpdateTime.takeIf { it > 0L } else null,
        )
    }

    fun filter(items: List<ManifestComponent>, kind: ManifestComponentKind?, exportedOnly: Boolean, query: String): List<ManifestComponent> {
        val q = query.trim()
        return items.filter { c ->
            (kind == null || kind == c.kind) && (!exportedOnly || c.exported) &&
                (q.isEmpty() || listOfNotNull(c.name, c.permission, c.processName, c.authority, c.readPermission, c.writePermission).any { it.contains(q, ignoreCase = true) })
        }
    }
}

/** Central-directory only: entry names, sizes and kind, no extraction or modification. */
data class ApkArchiveEntry(val name: String, val uncompressedBytes: Long?, val compressedBytes: Long?, val directory: Boolean)
data class ApkArchiveInventory(val entries: List<ApkArchiveEntry>, val truncated: Boolean) {
    fun categoryCounts(): Map<String, Int> = entries.filterNot { it.directory }.groupingBy { entry ->
        val name = entry.name
        when {
            name == "AndroidManifest.xml" -> "Manifest"
            name == "resources.arsc" || name.startsWith("res/") -> "Resources"
            name.startsWith("assets/") -> "Assets"
            name.startsWith("lib/") -> "Native libraries"
            name.matches(Regex("classes[0-9]*\\.dex")) -> "DEX"
            name.startsWith("META-INF/") -> "Metadata"
            else -> "Other"
        }
    }.eachCount()
    fun search(query: String): List<ApkArchiveEntry> {
        val q = query.trim()
        return if (q.isEmpty()) entries else entries.filter { it.name.contains(q, ignoreCase = true) }
    }
}

object ApkArchiveReader {
    const val MAX_ENTRIES = 5000
    fun inventory(file: File, maxEntries: Int = MAX_ENTRIES, checkpoint: () -> Unit = {}): ApkArchiveInventory? {
        require(maxEntries in 1..MAX_ENTRIES)
        return try {
            ZipFile(file).use { zip ->
                val result = mutableListOf<ApkArchiveEntry>()
                val source = zip.entries()
                while (source.hasMoreElements() && result.size < maxEntries) {
                    checkpoint()
                    val e = source.nextElement()
                    val safeName = e.name.take(500).map { if (it.isISOControl()) '\uFFFD' else it }.joinToString("")
                    result += ApkArchiveEntry(safeName, e.size.takeIf { it >= 0 }, e.compressedSize.takeIf { it >= 0 }, e.isDirectory)
                }
                ApkArchiveInventory(result, source.hasMoreElements())
            }
        } catch (cancel: java.util.concurrent.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
    }
}
