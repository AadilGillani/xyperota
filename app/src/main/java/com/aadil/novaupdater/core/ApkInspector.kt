package com.aadil.novaupdater.core

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.aadil.novaupdater.tools.PermissionAudit
import java.io.File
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
    /** True when Android gave us no signing evidence at all; the UI must say "unknown". */
    val unknown: Boolean,
)

/** One APK file that makes up the inspected app (base or a split). */
data class ApkFilePart(val name: String, val bytes: Long)

data class InspectorReport(
    val analysis: AppAnalysis,
    val sourceLabel: String,
    val parts: List<ApkFilePart>,
    val totalBytes: Long,
    val permissionRisks: List<PermissionRisk>,
    val trackerMatches: List<TrackerMatch>,
    val certificates: CertificateReport,
    /** Plain-words signer comparison against the installed copy, or "unknown" wording. */
    val signerComparison: String,
    val installedVersionName: String?,
)

/** Pure, unit-testable inspector logic. No Android calls in here. */
object InspectorLogic {

    /** Picked files larger than this are refused before copying, to bound I/O and cache use. */
    const val MAX_APK_BYTES: Long = 600L * 1024 * 1024

    fun isOversized(bytes: Long): Boolean = bytes > MAX_APK_BYTES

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
    /**
     * #53 tracker detector summary. Empty or unreadable component list is "unknown", and no
     * hits is never reported as tracker-free: component names are only hints.
     */
    fun trackerSummary(componentNames: Collection<String>?, matches: List<TrackerMatch>): String = when {
        componentNames.isNullOrEmpty() ->
            "Unknown — the component list could not be read, so no tracker check was possible."
        matches.isEmpty() ->
            "No known tracker hints in the component names. This does not prove the app is tracker-free."
        else -> {
            val labels = matches.map { it.label }.distinct().sorted()
            "${labels.size} known tracker SDK hint(s): ${labels.joinToString(", ")}."
        }
    }

    fun trackerMatches(componentNames: Collection<String>): List<TrackerMatch> =
        Trackers.detectDetailed(componentNames)

    /** Sensitive-permission explanation, or null when the permission is not sensitive. */
    fun explainPermission(permission: String): Pair<String, String>? =
        PermissionAudit.explain(permission)

    /**
     * Compare two complete signer sets. Returns plain wording; "unknown" whenever either
     * side has no evidence, so we never claim a match or mismatch we cannot prove.
     */
    fun compareSigners(inspected: Set<String>, installed: Set<String>?): String = when {
        inspected.isEmpty() || installed.isNullOrEmpty() ->
            "Unknown — not enough signing evidence to compare."
        inspected == installed ->
            "Same signer set as the installed app."
        inspected.intersect(installed).isNotEmpty() ->
            "Shares a signer with the installed app, but the signer sets are not identical."
        else ->
            "Different signer from the installed app. Android would refuse this as an update."
    }

    /**
     * #54 signature verifier: compare an inspected APK's signer set against the official
     * signer digests on record for its package. Unknown whenever the record or the evidence
     * is missing, so a copy is never called official without proof.
     */
    fun verifyOfficial(inspected: Set<String>, officialForPackage: Set<String>?): String = when {
        inspected.isEmpty() ->
            "Unknown — this APK has no readable signing evidence."
        officialForPackage.isNullOrEmpty() ->
            "Unknown — no official signer is on record for this package."
        inspected == officialForPackage ->
            "Matches the official signer on record."
        else ->
            "Does not match the official signer on record. Treat this copy as unverified."
    }
}

/**
 * Official signer SHA-256 digests per package. Public values only. Empty until the owner
 * adds verified digests from a trusted APK; an empty record always reads as "unknown".
 */
object KnownSigners {
    val official: Map<String, Set<String>> = emptyMap()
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
        val temp = File(context.cacheDir, "inspect-${System.nanoTime()}.apk")
        try {
            copyBounded(uri, temp)
            val analysis = AppAnalyzer.analyzeArchive(pm, listOf(temp), temp)
                ?: throw IllegalArgumentException("That file is not a readable APK.")
            val archiveInfo = packageArchiveInfo(temp)
            val installed = AppScanner.installed(pm, analysis.packageName, withSignatures = true)
            buildReport(
                analysis = analysis,
                sourceLabel = displayName,
                parts = listOf(ApkFilePart(displayName, temp.length())),
                packageInfo = archiveInfo,
                grantedFlags = null, // A picked file has no grants; requests only.
                installed = installed,
            )
        } finally {
            temp.delete()
        }
    }

    /** Inspect a visible installed app, including its split APKs. */
    suspend fun inspectInstalled(packageName: String): InspectorReport = withContext(Dispatchers.IO) {
        val analysis = AppAnalyzer.analyzeInstalled(pm, packageName)
            ?: throw IllegalArgumentException("That app is not visible to XyperOTA on this phone.")
        val pi = packageInfo(packageName)
        val ai = pi?.applicationInfo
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
            installed = pi,
        )
    }

    /** Visible installed apps for the picker list. Play visibility limits are preserved. */
    suspend fun visibleApps(includeSystem: Boolean): List<InstalledApp> = withContext(Dispatchers.IO) {
        AppScanner.allApps(pm, includeSystem, context.packageName)
    }

    private suspend fun copyBounded(uri: Uri, dest: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Could not open that file.")
        input.use { stream ->
            dest.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = stream.read(buffer)
                    if (read < 0) break
                    total += read
                    if (InspectorLogic.isOversized(total)) {
                        throw IllegalArgumentException(
                            "That file is larger than ${InspectorLogic.formatBytes(InspectorLogic.MAX_APK_BYTES)}, " +
                                "so XyperOTA will not copy it for inspection."
                        )
                    }
                    out.write(buffer, 0, read)
                }
                if (total == 0L) throw IllegalArgumentException("That file is empty.")
            }
        }
    }

    private fun buildReport(
        analysis: AppAnalysis,
        sourceLabel: String,
        parts: List<ApkFilePart>,
        packageInfo: PackageInfo?,
        grantedFlags: Map<String, Boolean>?,
        installed: PackageInfo?,
    ): InspectorReport {
        val components = analysis.activities + analysis.services + analysis.receivers + analysis.providers
        val risks = analysis.permissions.mapNotNull { perm ->
            val (title, explanation) = InspectorLogic.explainPermission(perm) ?: return@mapNotNull null
            PermissionRisk(perm, title, explanation, grantedFlags?.get(perm))
        }.sortedBy { it.title }
        val certificates = certificateReport(packageInfo)
        val installedSigners = installed?.let { AppScanner.signerDigests(it) }
        return InspectorReport(
            analysis = analysis,
            sourceLabel = sourceLabel,
            parts = parts,
            totalBytes = parts.sumOf { it.bytes },
            permissionRisks = risks,
            trackerMatches = InspectorLogic.trackerMatches(components),
            certificates = certificates,
            signerComparison = InspectorLogic.compareSigners(certificates.currentSigners.toSet(), installedSigners),
            installedVersionName = installed?.versionName,
        )
    }

    private fun certificateReport(pi: PackageInfo?): CertificateReport {
        val info = pi?.signingInfo
            ?: return CertificateReport(emptyList(), emptyList(), multipleSigners = false, unknown = true)
        val current = info.apkContentsSigners?.map { AppScanner.sha256(it.toByteArray()) } ?: emptyList()
        val history = if (info.hasMultipleSigners()) {
            emptyList()
        } else {
            // Single signer: history is the rotation chain, oldest first, current last.
            info.signingCertificateHistory?.map { AppScanner.sha256(it.toByteArray()) } ?: emptyList()
        }
        return CertificateReport(
            currentSigners = current,
            rotationHistory = history,
            multipleSigners = info.hasMultipleSigners(),
            unknown = current.isEmpty() && history.isEmpty(),
        )
    }

    private fun grantedMap(pi: PackageInfo?): Map<String, Boolean>? {
        val requested = pi?.requestedPermissions ?: return null
        val flags = pi.requestedPermissionsFlags ?: return null
        return requested.indices.associate { i ->
            requested[i] to ((flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0)
        }
    }

    private fun packageInfo(pkg: String): PackageInfo? {
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
        return try {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, flags)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun packageArchiveInfo(file: File): PackageInfo? {
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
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
