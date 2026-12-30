package com.aadil.novaupdater.core

import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.FeatureInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PackageInstaller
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
    val directBootAware: Boolean? = null,
    val splitName: String? = null,
)

data class ManifestPermission(val name: String, val protection: String)
enum class DeviceFeatureSupport(val label: String) { REPORTED("Reported by device"), NOT_REPORTED("Not reported by device"), UNKNOWN("Unknown") }
data class ManifestFeature(
    val name: String,
    val required: Boolean,
    val requiredVersion: Int? = null,
    val deviceSupport: DeviceFeatureSupport = DeviceFeatureSupport.UNKNOWN,
)
data class ManifestSplitRevision(val name: String, val revision: Int?)
data class InstallSourceEvidence(val installer: String?, val initiator: String?, val originating: String?,
    val source: String?, val updateOwner: String?)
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
    val baseRevisionCode: Int? = null,
    val splitRevisions: List<ManifestSplitRevision> = emptyList(),
    val resolvedSharedLibraryNames: List<String> = emptyList(),
    val sourceEvidence: InstallSourceEvidence? = null,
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
                readPermission?.take(500), writePermission?.take(500), grantsUris, info.directBootAware, info.splitName?.take(500))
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
                "Extract native libraries flag" to (it.flags and ApplicationInfo.FLAG_EXTRACT_NATIVE_LIBS != 0),
            )
        }.orEmpty()
        val deviceGles = runCatching {
            pm.systemAvailableFeatures?.filter { it.name == null }?.maxOfOrNull { it.reqGlEsVersion }?.takeIf { it > 0 }
        }.getOrNull()
        val features = pi.reqFeatures?.take(MAX_FIELDS)?.mapNotNull {
            val required = it.flags and FeatureInfo.FLAG_REQUIRED != 0
            val name = it.name
            if (name != null) {
                val support = runCatching { pm.hasSystemFeature(name, it.version.coerceAtLeast(0)) }.getOrNull()
                ManifestFeature(name.take(500), required, it.version.takeIf { v -> v > 0 }, supportResult(support))
            } else if (it.reqGlEsVersion > 0) {
                ManifestFeature("OpenGL ES ${it.glEsVersion}", required, null, supportResult(deviceGles?.let { v -> v >= it.reqGlEsVersion }))
            } else null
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
        val sourceEvidence = if (installed) runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                val info = pm.getInstallSourceInfo(pi.packageName)
                val source = if (Build.VERSION.SDK_INT >= 33) packageSourceLabel(info.packageSource) else null
                InstallSourceEvidence(info.installingPackageName?.take(500), info.initiatingPackageName?.take(500),
                    info.originatingPackageName?.take(500), source,
                    if (Build.VERSION.SDK_INT >= 34) info.updateOwnerPackageName?.take(500) else null)
            } else {
                @Suppress("DEPRECATION")
                InstallSourceEvidence(pm.getInstallerPackageName(pi.packageName)?.take(500), null, null, null, null)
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
            installer = sourceEvidence?.installer,
            firstInstalledAt = if (installed) pi.firstInstallTime.takeIf { it > 0L } else null,
            updatedAt = if (installed) pi.lastUpdateTime.takeIf { it > 0L } else null,
            baseRevisionCode = pi.baseRevisionCode.takeIf { it >= 0 },
            splitRevisions = splitRevisionEvidence(pi.splitNames?.toList(), pi.splitRevisionCodes?.toList()),
            // PackageManager supplies resolved files, not a complete required/optional manifest declaration.
            resolvedSharedLibraryNames = ai?.sharedLibraryFiles?.take(MAX_FIELDS)?.map { File(it).name.take(500) }?.distinct()?.sorted().orEmpty(),
            sourceEvidence = sourceEvidence,
        )
    }

    internal fun supportResult(v: Boolean?): DeviceFeatureSupport = when (v) {
        true -> DeviceFeatureSupport.REPORTED
        false -> DeviceFeatureSupport.NOT_REPORTED
        null -> DeviceFeatureSupport.UNKNOWN
    }

    internal fun splitRevisionEvidence(names: List<String>?, revisions: List<Int>?): List<ManifestSplitRevision> {
        val valid = names != null && revisions != null && names.size == revisions.size
        return names.orEmpty().take(MAX_FIELDS).mapIndexed { i, name ->
            ManifestSplitRevision(name.take(500), if (valid) revisions?.get(i)?.takeIf { it >= 0 } else null)
        }
    }

    internal fun packageSourceLabel(source: Int): String = when (source) {
        PackageInstaller.PACKAGE_SOURCE_STORE -> "Store"
        PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE -> "Local file"
        PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE -> "Downloaded file"
        PackageInstaller.PACKAGE_SOURCE_OTHER -> "Other"
        else -> "Unspecified"
    }

    fun filter(items: List<ManifestComponent>, kind: ManifestComponentKind?, exportedOnly: Boolean, query: String,
               requiresPermissionOnly: Boolean = false): List<ManifestComponent> {
        val q = query.trim()
        return items.filter { c ->
            (kind == null || kind == c.kind) && (!exportedOnly || c.exported) &&
                (!requiresPermissionOnly || listOfNotNull(c.permission, c.readPermission, c.writePermission).any { it.isNotBlank() }) &&
                (q.isEmpty() || listOfNotNull(c.name, c.permission, c.processName, c.authority, c.readPermission, c.writePermission, c.splitName).any { it.contains(q, ignoreCase = true) })
        }
    }
}

/** Central-directory only: entry names, sizes and kind, no extraction or modification. */
data class ApkArchiveEntry(val name: String, val uncompressedBytes: Long?, val compressedBytes: Long?, val directory: Boolean,
    val ordinal: Int = 0)
data class ApkCategorySize(val count: Int, val uncompressedBytes: Long?, val compressedBytes: Long?)
data class ArchiveEntryHash(val path: String, val hashes: FileHashes)
data class ApkArchiveInventory(val entries: List<ApkArchiveEntry>, val truncated: Boolean) {
    private fun category(entry: ApkArchiveEntry): String {
        val name = entry.name
        return when {
            name == "AndroidManifest.xml" -> "Manifest"
            name == "resources.arsc" || name.startsWith("res/") -> "Resources"
            name.startsWith("assets/") -> "Assets"
            name.startsWith("lib/") -> "Native libraries"
            name.matches(Regex("classes[0-9]*\\.dex")) -> "DEX"
            name.startsWith("META-INF/") -> "Metadata"
            else -> "Other"
        }
    }
    fun categoryCounts(): Map<String, Int> = entries.filterNot { it.directory }.groupingBy(::category).eachCount()

    /** Metadata aggregation only; missing or overflowing lengths remain unknown. */
    fun categorySizes(): Map<String, ApkCategorySize> = entries.filterNot { it.directory }.groupBy(::category).mapValues { (_, group) ->
        ApkCategorySize(group.size, sumKnown(group.map { it.uncompressedBytes }), sumKnown(group.map { it.compressedBytes }))
    }

    private fun sumKnown(values: List<Long?>): Long? {
        var total = 0L
        for (value in values) {
            if (value == null || value < 0 || Long.MAX_VALUE - total < value) return null
            total += value
        }
        return total
    }
    fun search(query: String): List<ApkArchiveEntry> {
        val q = query.trim()
        return if (q.isEmpty()) entries else entries.filter { it.name.contains(q, ignoreCase = true) }
    }
}

object ApkArchiveReader {
    const val MAX_ENTRIES = 5000
    const val MAX_ENTRY_BYTES = 32L * 1024 * 1024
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
                    result += ApkArchiveEntry(safeName, e.size.takeIf { it >= 0 }, e.compressedSize.takeIf { it >= 0 }, e.isDirectory, result.size)
                }
                ApkArchiveInventory(result, source.hasMoreElements())
            }
        } catch (cancel: java.util.concurrent.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
    }
    /**
     * Hash exactly one unique entry; never extract. Do not hash from a truncated index or
     * ambiguous duplicate path because ZIP readers may resolve duplicates differently.
     */
    fun hashEntry(file: File, ordinal: Int, maxBytes: Long = MAX_ENTRY_BYTES, checkpoint: () -> Unit = {}): ArchiveEntryHash =
        hashMatching(file, maxBytes, checkpoint) { index, _ -> index == ordinal }

    fun hashNamedEntry(file: File, path: String, maxBytes: Long = MAX_ENTRY_BYTES, checkpoint: () -> Unit = {}): ArchiveEntryHash =
        hashMatching(file, maxBytes, checkpoint) { _, name -> name == path }

    private fun hashMatching(file: File, maxBytes: Long, checkpoint: () -> Unit,
                             match: (Int, String) -> Boolean): ArchiveEntryHash {
        require(maxBytes in 1..MAX_ENTRY_BYTES)
        return ZipFile(file).use { zip ->
            require(zip.size() <= MAX_ENTRIES) { "Archive is above the entry-hash limit" }
            val entries = zip.entries().toList()
            val entry = entries.withIndex().filter { (i, value) -> match(i, value.name) }.singleOrNull()?.value
                ?: throw IllegalArgumentException("Entry is missing or ambiguous")
            require(entries.count { it.name == entry.name } == 1) { "Duplicate entry path" }
            require(!entry.isDirectory && entry.name.length <= 500 && entry.name.none { it.isISOControl() }) {
                "Cannot hash this entry"
            }
            require(entry.size in 0..maxBytes) { "Entry size is unknown or above the hash limit" }
            checkpoint()
            val hashes = zip.getInputStream(entry).use { FileAuditLogic.hash(it, maxBytes, checkpoint) }
            require(hashes.bytes == entry.size) { "Entry length did not match ZIP metadata" }
            ArchiveEntryHash(entry.name, hashes)
        }
    }

}
