package com.aadil.novaupdater.core

import android.content.Context
import android.content.ContentResolver
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.aadil.novaupdater.tools.PermissionAudit
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Batch 1 (v1.5) offline APK inspector: G63 APK Analyzer, F53 Tracker Detector,
 * Permission Risk Report and Certificate Viewer.
 *
 * Independent XyperOTA implementation. The feature idea was inspired by app-inspector
 * tools such as App Manager; no code, UI, resources or tracker data was copied from it.
 *
 * This flow never uploads, installs, roots or talks to Shizuku. It only reads the file
 * the user picked (or a visible installed app) on this phone.
 */

/** One tracker SDK hint: which component matched and which XyperOTA rule matched it. */
data class TrackerMatch(val label: String, val component: String, val rule: String)

/** A sensitive permission the package asks for, explained in plain words. */
data class PermissionRisk(
    val permission: String,
    val title: String,
    val explanation: String,
    /** true = granted now, false = requested but not granted, null = unknown (picked file). */
    val granted: Boolean?,
)

/** Signing certificates, current signers kept separate from rotation history. */
data class CertificateReport(
    val currentSigners: List<String>,
    val rotationHistory: List<String>,
    val multipleSigners: Boolean,
    /** Missing or inconsistent evidence must be shown as unknown. */
    val unknown: Boolean,
)

/** Compare only current signer sets. A relationship does not grant permission to install. */
enum class SignerRelation(val message: String) {
    UNKNOWN("Unknown — not enough signing evidence to compare."),
    SAME("Same signer set as the installed app."),
    PARTIAL("Shares a signer with the installed app, but the signer sets are not identical."),
    FORMER("Different signer. This APK uses a former signer of the installed app."),
    ROTATED("Different signer. The installed signer appears in this APK’s rotation history."),
    DIFFERENT("Different signer from the installed app. Android checks update eligibility separately."),
}

/** One APK file that makes up the inspected app (base or a split). */
data class ApkFilePart(val name: String, val bytes: Long)

/** Only a picked APK has a single file digest. The installed app may consist of several splits. */
data class PickedApkEvidence(
    val fileSha256: String,
    val installed: InstalledApkBaseline?,
    val dexScan: DexScan? = null,
)

data class InstalledApkBaseline(
    val versionName: String?,
    val versionCode: Long,
    val certificates: CertificateReport,
)

enum class VersionComparison(val message: String) {
    UNKNOWN("No installed version is visible for this package."),
    OLDER("Lower version code. This file would be a downgrade."),
    SAME("Same version code as the installed app."),
    NEWER("Higher version code. Android still checks whether the update is allowed."),
}

data class InspectorReport(
    val analysis: AppAnalysis,
    val sourceLabel: String,
    val parts: List<ApkFilePart>,
    val totalBytes: Long,
    val permissionRisks: List<PermissionRisk>,
    val trackerMatches: List<TrackerMatch>,
    val certificates: CertificateReport,
    val picked: PickedApkEvidence?,
    val trackerSummary: String,
    val manifestDetails: ManifestDetails? = null,
    val archiveInventory: ApkArchiveInventory? = null,
    val publicCertificates: List<PublicCertificateEvidence> = emptyList(),
) {
    // An installed-only inspection must never present a self-comparison as evidence.
    val signerComparison: String? get() = picked?.let {
        InspectorLogic.compareSigners(certificates, it.installed?.certificates)
    }
}

/** Pure, unit-testable inspector logic. No Android calls in here. */
object InspectorLogic {

    /** Limit bytes written to cache even when a picker cannot report the file size. */
    const val MAX_APK_BYTES: Long = 600L * 1024 * 1024

    fun isOversized(bytes: Long, limit: Long = MAX_APK_BYTES): Boolean = bytes > limit

    fun compareVersions(fileCode: Long, installedCode: Long?): VersionComparison = when {
        installedCode == null -> VersionComparison.UNKNOWN
        fileCode < installedCode -> VersionComparison.OLDER
        fileCode == installedCode -> VersionComparison.SAME
        else -> VersionComparison.NEWER
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
        else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    }

    /**
     * Match components against XyperOTA's own tracker rules. A rule only matches on a
     * package boundary, so "com.adjust.sdkx.Foo" does not match the "com.adjust.sdk" rule.
     * This is a hint from component names only: SDKs without declared components, or
     * obfuscated/renamed ones, are missed, so an empty result never proves "tracker-free".
     */
    fun trackerMatches(componentNames: Collection<String>): List<TrackerMatch> =
        Trackers.detectDetailed(componentNames)

    /** Empty component lists and readable lists with no rule hits carry different evidence. */
    fun trackerSummary(componentsAvailable: Boolean, matches: List<TrackerMatch>): String {
        if (!componentsAvailable) return "Unknown — no component names were available to check."
        val count = matches.map { it.label }.distinct().size
        return when (count) {
            0 -> "No component names matched. Hidden or renamed trackers can still be present."
            1 -> "Component names suggest one possible tracker SDK."
            else -> "Component names suggest $count possible tracker SDKs."
        }
    }

    /** Sensitive-permission explanation, or null when the permission is not sensitive. */
    fun explainPermission(permission: String): Pair<String, String>? =
        PermissionAudit.explain(permission)

    /**
     * Android returns one ordered lineage (oldest to current) or simultaneous signers.
     * Never treat an old certificate as a second current signer.
     */
    fun signingEvidence(multiple: Boolean, digests: List<String>?): CertificateReport {
        val evidence = digests.orEmpty().toList()
        val missing = CertificateReport(emptyList(), emptyList(), multiple, unknown = true)
        if (evidence.isEmpty()) return missing
        val report = if (multiple) {
            CertificateReport(evidence, emptyList(), multipleSigners = true, unknown = false)
        } else {
            CertificateReport(listOf(evidence.last()), evidence, multipleSigners = false, unknown = false)
        }
        return if (SignerReference.validated(report) == null) missing else report
    }

    /** Certificate metadata is informational. Android decides whether an update is allowed. */
    fun compareSigners(inspected: CertificateReport, installed: CertificateReport?): String =
        signerRelation(inspected, installed).message

    fun signerRelation(inspected: CertificateReport, installed: CertificateReport?): SignerRelation {
        val file = SignerReference.validated(inspected) ?: return SignerRelation.UNKNOWN
        val device = installed?.let(SignerReference::validated) ?: return SignerRelation.UNKNOWN
        val current = file.currentSigners.toSet()
        val existing = device.currentSigners.toSet()
        return when {
            current == existing ->
                SignerRelation.SAME
            current.any { it in existing } ->
                SignerRelation.PARTIAL
            !file.multipleSigners && !device.multipleSigners &&
                current.singleOrNull() in device.rotationHistory.dropLast(1) ->
                SignerRelation.FORMER
            !file.multipleSigners && !device.multipleSigners &&
                existing.singleOrNull() in file.rotationHistory.dropLast(1) ->
                SignerRelation.ROTATED
            else ->
                SignerRelation.DIFFERENT
        }
    }
}

/**
 * Repository for the inspector. Wraps [AppAnalyzer], [AppScanner], [Trackers] (through
 * [InspectorLogic]) and [PermissionAudit]. All work is on demand, cancellable and
 * size-bounded; temporary copies are deleted on every exit path.
 */
class ApkInspectorRepository(private val context: Context) {

    private val pm: PackageManager get() = context.packageManager

    /** Inspect a single APK the user picked with the system document picker. */
    suspend fun inspectPicked(uri: Uri, displayName: String): InspectorReport = withContext(Dispatchers.IO) {
        withInspectionCopy(context.cacheDir, { context.contentResolver.openInputStream(uri) }) { temp, sha256 ->
            val analysis = AppAnalyzer.analyzeArchive(pm, listOf(temp), temp)
                ?: throw IllegalArgumentException("That file is not a readable APK.")
            val archiveInfo = packageArchiveInfo(temp)
            val inspectionJob = currentCoroutineContext()
            val archiveInventory = ApkArchiveReader.inventory(temp) { inspectionJob.ensureActive() }
            val pkg = analysis.packageName
            stableInspection(pkg, required = false, read = {
                try {
                    AppScanner.installed(pm, pkg, withSignatures = true)
                } catch (_: SecurityException) {
                    null
                }
            }, snapshot = ::inspectionState) { installed ->
                buildReport(
                    analysis = analysis,
                    sourceLabel = displayName,
                    parts = listOf(ApkFilePart(displayName, temp.length())),
                    packageInfo = archiveInfo,
                    grantedFlags = null, // A picked file has no grants; requests only.
                    picked = PickedApkEvidence(
                        fileSha256 = sha256,
                        installed = installed?.let {
                            InstalledApkBaseline(it.versionName, AppScanner.longVersionCode(it), certificateReport(it))
                        },
                        dexScan = DexSdkHints.scan(temp),
                    ),
                    archiveInventory = archiveInventory,
                )
            }
        }
    }

    /** Inspect a visible installed app, including its split APKs. */
    suspend fun inspectInstalled(packageName: String): InspectorReport = withContext(Dispatchers.IO) {
        stableInspection(packageName, required = true, read = { packageInfo(packageName) },
            snapshot = ::inspectionState) { record ->
            val pi = requireNotNull(record)
            val analysis = AppAnalyzer.analyzeInstalled(pi)
            val ai = pi.applicationInfo
            val parts = buildList {
                ai?.sourceDir?.let { add(ApkFilePart(File(it).name, File(it).length())) }
                ai?.splitSourceDirs?.forEach { add(ApkFilePart(File(it).name, File(it).length())) }
            }
            buildReport(
                analysis = analysis,
                sourceLabel = ai?.loadLabel(pm)?.toString() ?: packageName,
                parts = parts,
                packageInfo = pi,
                grantedFlags = grantedMap(pi),
                picked = null,
            )
        }
    }

    /** Re-open the explicitly picked APK and confirm it is the same bytes as the inspected report before hashing. */
    suspend fun hashPickedEntry(uri: Uri, inspectedSha256: String, ordinal: Int): ArchiveEntryHash = withContext(Dispatchers.IO) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val job = currentCoroutineContext()
        withInspectionCopy(context.cacheDir, { context.contentResolver.openInputStream(uri) }) { temp, sha ->
            require(sha == inspectedSha256) { "The selected APK changed since inspection. Inspect it again." }
            ApkArchiveReader.hashEntry(temp, ordinal) { job.ensureActive() }
        }
    }

    /** Compare the same path in a second user-picked archive. No extraction or install. */
    suspend fun hashComparisonEntry(uri: Uri, path: String): ArchiveEntryHash = withContext(Dispatchers.IO) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val job = currentCoroutineContext()
        withInspectionCopy(context.cacheDir, { context.contentResolver.openInputStream(uri) }) { temp, _ ->
            ApkArchiveReader.hashNamedEntry(temp, path) { job.ensureActive() }
        }
    }

    /** Visible installed apps for the picker list. Play visibility limits are preserved. */
    suspend fun visibleApps(includeSystem: Boolean): List<InstalledApp> = withContext(Dispatchers.IO) {
        AppScanner.allApps(pm, includeSystem, context.packageName)
    }

    private fun buildReport(
        analysis: AppAnalysis,
        sourceLabel: String,
        parts: List<ApkFilePart>,
        packageInfo: PackageInfo?,
        grantedFlags: Map<String, Boolean>?,
        picked: PickedApkEvidence?,
        archiveInventory: ApkArchiveInventory? = null,
    ): InspectorReport {
        val components = analysis.activities + analysis.services + analysis.receivers + analysis.providers
        val risks = analysis.permissions.mapNotNull { perm ->
            val (title, explanation) = InspectorLogic.explainPermission(perm) ?: return@mapNotNull null
            PermissionRisk(perm, title, explanation, grantedFlags?.get(perm))
        }.sortedBy { it.title }
        val matches = InspectorLogic.trackerMatches(components)
        val signing = signingSnapshot(packageInfo)
        return InspectorReport(
            analysis = analysis,
            sourceLabel = sourceLabel,
            parts = parts,
            totalBytes = parts.sumOf { it.bytes },
            permissionRisks = risks,
            trackerMatches = matches,
            certificates = signing.report,
            picked = picked,
            trackerSummary = InspectorLogic.trackerSummary(components.isNotEmpty(), matches),
            manifestDetails = ManifestInspector.read(packageInfo, pm, installed = picked == null),
            archiveInventory = archiveInventory,
            publicCertificates = PublicCertificates.fromSnapshot(signing),
        )
    }

    private fun packageInfo(pkg: String): PackageInfo? = try {
        readInspectionPackage(pm, pkg)
    } catch (_: Exception) {
        null
    }

    private fun packageArchiveInfo(file: File): PackageInfo? {
        val flags = AppAnalyzer.COMPONENT_FLAGS or PackageManager.GET_SIGNING_CERTIFICATES or
            PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.GET_SHARED_LIBRARY_FILES
        return try {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.absolutePath, flags)
            }
        } catch (_: Exception) {
            null
        }
    }
}

internal fun inspectionState(pi: PackageInfo) = InspectionState(
    requireNotNull(installedIdentity(pi)), pi.versionName, grantedMap(pi),
)

private fun grantedMap(pi: PackageInfo?): Map<String, Boolean>? {
    val requested = pi?.requestedPermissions ?: return null
    val flags = pi.requestedPermissionsFlags ?: return null
    if (flags.size != requested.size) return null
    return requested.indices.associate { i ->
        requested[i] to ((flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0)
    }
}

internal fun readInspectionPackage(pm: PackageManager, pkg: String): PackageInfo? {
    val flags = AppAnalyzer.COMPONENT_FLAGS or PackageManager.GET_SIGNING_CERTIFICATES or
        PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.GET_SHARED_LIBRARY_FILES
    return try {
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, flags)
        }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
}

internal data class InspectionState(
    val identity: UpdateReview.Installed,
    val versionName: String?,
    val grants: Map<String, Boolean>?,
) {
    override fun toString() = "InspectionState(redacted)"
}

/**
 * Capture before reading APKs. A second query can invalidate the report but must
 * never supply fields for it. An invisible baseline is valid only for a picked file.
 */
internal suspend fun <T : Any, R> stableInspection(
    packageName: String,
    required: Boolean,
    read: () -> T?,
    snapshot: (T) -> InspectionState,
    inspect: suspend (T?) -> R,
): R {
    val context = currentCoroutineContext()
    return checkedInspection(packageName, required, read, snapshot, { context.ensureActive() }) { inspect(it) }
}

/** Both the synchronous installer preview and suspend inspector must discard stale results. */
internal inline fun <T : Any, R> checkedInspection(
    packageName: String,
    required: Boolean,
    read: () -> T?,
    snapshot: (T) -> InspectionState,
    checkpoint: () -> Unit = {},
    inspect: (T?) -> R,
): R {
    val changed = "The installed app changed during inspection. Check it again."
    checkpoint()
    val first = read()
    checkpoint()
    if (required && first == null) {
        throw IllegalArgumentException("That app is not visible to XyperOTA on this phone.")
    }
    val before = first?.let { snapshot(it) }
    check(before == null || before.identity.pkg == packageName) { changed }
    val report = inspect(first)
    checkpoint()
    val after = read()?.let { snapshot(it) }
    checkpoint()
    check(before == after) { changed }
    return report
}

/** The inspector and the public certificate export must describe the same Android record. */
internal class SigningSnapshot(multiple: Boolean, val encoded: List<ByteArray>) {
    val report = InspectorLogic.signingEvidence(multiple, encoded.map { AppScanner.sha256(it) })
}

internal fun signingSnapshot(pi: PackageInfo?): SigningSnapshot {
    val info = pi?.signingInfo ?: return SigningSnapshot(false, emptyList())
    val multiple = info.hasMultipleSigners()
    val signatures = if (multiple) info.apkContentsSigners else info.signingCertificateHistory
    return SigningSnapshot(multiple, signatures.orEmpty().map { it.toByteArray() })
}

internal fun certificateReport(pi: PackageInfo?): CertificateReport = signingSnapshot(pi).report

/** Own exactly one cache file. The provider can finish a blocking read after Cancel. */
internal suspend fun <T> withInspectionCopy(
    cacheDir: File,
    openStream: () -> InputStream?,
    limit: Long = InspectorLogic.MAX_APK_BYTES,
    inspect: suspend (File, String) -> T,
): T {
    val jobContext = currentCoroutineContext()
    jobContext.ensureActive()
    val temp = File.createTempFile("inspect-", ".apk", cacheDir)
    try {
        // Hash the same bytes we parse, in one bounded pass over the provider stream.
        val digest = MessageDigest.getInstance("SHA-256")
        val input = openStream() ?: throw IllegalArgumentException("Could not open that file.")
        input.use { stream ->
            temp.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    jobContext.ensureActive()
                    val read = stream.read(buffer)
                    jobContext.ensureActive()
                    if (read < 0) break
                    require(read > 0) { "Could not read that file." }
                    total += read
                    require(!InspectorLogic.isOversized(total, limit)) {
                        "That file is larger than ${InspectorLogic.formatBytes(limit)}, " +
                            "so XyperOTA will not copy it for inspection."
                    }
                    out.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                }
                require(total > 0L) { "That file is empty." }
            }
        }
        // Closing a provider can also block. Do not start package parsing for a stale pick.
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        jobContext.ensureActive()
        return inspect(temp, sha256).also { jobContext.ensureActive() }
    } catch (failure: Exception) {
        // A cancelled provider may throw IOException instead of CancellationException.
        jobContext.ensureActive()
        throw failure
    } finally {
        temp.delete()
    }
}
