package com.aadil.novaupdater.core

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupClaimPart(val entry: String, val bytes: Long, val sha256: String, val split: String?, val revision: Int)
data class BackupClaim(
    val pkg: String, val versionCode: Long, val signers: Set<String>, val parts: List<BackupClaimPart>,
    val signingHistory: List<String>? = null,
)
data class VerifiedBackupContent(val sourceSdk: Int, val apps: List<BackupClaim>, val totalBytes: Long)
enum class BackupMatch(val label: String) {
    MATCH("Observed base metadata matches the archive claim"),
    MISMATCH("Observed base metadata differs from the archive claim"),
    UNKNOWN("Base metadata or signing evidence unavailable")
}
enum class BackupVersion(val label: String) {
    OLDER("Backup is older than visible installed version"), SAME("Same version code"), NEWER("Backup is newer than visible installed version"),
    UNKNOWN("No visible installed package version to compare")
}
data class BackupReadiness(
    val claim: BackupClaim,
    val observed: BackupMatch,
    val observedPkg: String?,
    val observedVersion: Long?,
    val minimumSdk: Int?,
    val deviceCompatibleSdk: Boolean?,
    val installedVersion: BackupVersion,
    val signerRelation: String?,
)
data class BackupVerificationReport(
    val archiveSha256: String,
    val archiveBytes: Long,
    val apkBytes: Long,
    val sourceSdk: Int,
    val rows: List<BackupReadiness>,
)

object BackupReadinessLogic {
    const val MAX_ARCHIVE_BYTES = ManagedAppLogic.MAX_BACKUP_BYTES + 32L * 1024 * 1024
    private const val MAX_MANIFEST_BYTES = 2L * 1024 * 1024
    private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)*")
    private val compactHash = Regex("[0-9a-fA-F]{64}")
    private val colonHash = Regex("(?:[0-9a-fA-F]{2}:){31}[0-9a-fA-F]{2}")

    fun normalizedDigest(text: String): String? =
        if (compactHash.matches(text) || colonHash.matches(text)) text.replace(":", "").lowercase(Locale.ROOT) else null

    private fun strictString(objectValue: JSONObject, name: String): String =
        objectValue.get(name) as? String ?: throw IllegalArgumentException("Invalid backup manifest field.")
    private fun strictLong(objectValue: JSONObject, name: String): Long = when (val value = objectValue.get(name)) {
        is Int -> value.toLong()
        is Long -> value
        else -> throw IllegalArgumentException("Invalid backup manifest number.")
    }
    private fun strictNonnegativeInt(objectValue: JSONObject, name: String): Int {
        val n = strictLong(objectValue, name)
        require(n in 0..Int.MAX_VALUE.toLong())
        return n.toInt()
    }

    private fun manifestSigners(array: JSONArray): Set<String> {
        require(array.length() in 1..32)
        val result = (0 until array.length()).map { index ->
            val value = array.get(index) as? String ?: throw IllegalArgumentException("Invalid signing evidence.")
            requireNotNull(normalizedDigest(value))
        }.toSet()
        require(result.size == array.length())
        return result
    }

    // Older manifests can omit history. A present claim must describe the current signer set.
    private fun manifestHistory(row: JSONObject, signers: Set<String>): List<String>? {
        if (!row.has("signingHistory")) return null
        val array = row.get("signingHistory") as? JSONArray
            ?: throw IllegalArgumentException("Invalid signing history.")
        val history = (0 until array.length()).map { i ->
            array.get(i) as? String ?: throw IllegalArgumentException("Invalid signing history entry.")
        }
        val report = CertificateReport(signers.toList(), history, signers.size > 1, unknown = false)
        return requireNotNull(SignerReference.validated(report)) {
            "Signing history is inconsistent with the current signers."
        }.rotationHistory
    }

    /** Prevent recursive JSON parser exhaustion before constructing untrusted objects. */
    internal fun requireBoundedJson(text: String) {
        require(text.length <= MAX_MANIFEST_BYTES)
        val stack = CharArray(32)
        var depth = 0
        var inString = false
        var escaped = false
        for (ch in text) {
            if (inString) {
                if (escaped) escaped = false
                else if (ch == '\\') escaped = true
                else if (ch == '"') inString = false
                else require(ch.code >= 32)
            } else when (ch) {
                '"' -> inString = true
                '{', '[' -> {
                    require(depth < stack.size) { "Backup manifest nested too deeply." }
                    stack[depth++] = if (ch == '{') '}' else ']'
                }
                '}', ']' -> require(depth > 0 && stack[--depth] == ch)
                '\'', '/' -> throw IllegalArgumentException("Backup manifest must contain standard JSON.")
                else -> require(ch.code >= 32 || ch == '\n' || ch == '\r' || ch == '\t')
            }
        }
        require(!inString && !escaped && depth == 0)
    }

    /** Strictly validate the project's own exported backup schema. Ignore no unknown archive entry. */
    fun parseManifest(text: String): VerifiedBackupContent {
        requireBoundedJson(text)
        val root = JSONObject(text)
        require(strictString(root, "format") == "xyperota-apk-backup-v1")
        val sdk = strictNonnegativeInt(root, "deviceSdk")
        require(sdk > 0)
        val apps = root.getJSONArray("apps")
        require(apps.length() in 1..ManagedAppLogic.MAX_EXPORT_APPS)
        val packages = mutableSetOf<String>()
        var total = 0L
        val claims = (0 until apps.length()).map { index ->
            val row = apps.getJSONObject(index)
            val pkg = strictString(row, "package")
            require(pkg.length <= 255 && packagePattern.matches(pkg) && packages.add(pkg))
            val version = strictLong(row, "versionCode")
            require(version >= 0)
            val signers = manifestSigners(row.getJSONArray("signers"))
            val splitCount = strictNonnegativeInt(row, "splitCount")
            val parts = row.getJSONArray("parts")
            require(parts.length() in 1..ManagedAppLogic.MAX_APK_PARTS && parts.length() == splitCount + 1)
            val splitNames = mutableSetOf<String>()
            val entries = (0 until parts.length()).map { partIndex ->
                val part = parts.getJSONObject(partIndex)
                val path = strictString(part, "entry")
                require(path == ManagedAppLogic.entryName(index, partIndex))
                val size = strictLong(part, "bytes")
                total = ManagedAppLogic.checkedSize(total, size)
                val hash = strictString(part, "sha256")
                require(compactHash.matches(hash))
                // Exactly the expected base + unique reported splits; never use split text as a file path.
                require(part.has("split"))
                val split = if (part.isNull("split")) null else strictString(part, "split")
                if (partIndex == 0) require(split == null)
                else require(split != null && split.isNotBlank() && split.length <= 255 &&
                    !split.any { it.isISOControl() } && splitNames.add(split))
                BackupClaimPart(path, size, hash.lowercase(Locale.ROOT), split, strictNonnegativeInt(part, "revision"))
            }
            BackupClaim(pkg, version, signers, entries, manifestHistory(row, signers))
        }
        return VerifiedBackupContent(sdk, claims, total)
    }

    /**
     * Bound the central-directory count/bytes before ZipFile builds its native index.
     * Our exporter is a normal single-disk ZIP below 4 GiB, never ZIP64.
     */
    internal fun trailerEntries(file: File): Int {
        val length = file.length()
        require(file.isFile && length in 22..MAX_ARCHIVE_BYTES)
        val size = minOf(65_557L, length).toInt()
        val tail = ByteArray(size)
        java.io.RandomAccessFile(file, "r").use { input ->
            input.seek(length - size)
            input.readFully(tail)
        }
        fun u16(pos: Int) = (tail[pos].toInt() and 0xff) or ((tail[pos+1].toInt() and 0xff) shl 8)
        fun u32(pos: Int) = u16(pos).toLong() or (u16(pos+2).toLong() shl 16)
        val eocd = (tail.size - 22 downTo 0).firstOrNull { pos ->
            u32(pos) == 0x06054b50L && pos + 22 + u16(pos+20) == tail.size
        } ?: throw IllegalArgumentException("ZIP end record missing.")
        val disk = u16(eocd+4)
        val centralDisk = u16(eocd+6)
        val diskCount = u16(eocd+8)
        val count = u16(eocd+10)
        val bytes = u32(eocd+12)
        val offset = u32(eocd+16)
        require(disk == 0 && centralDisk == 0 && diskCount == count &&
            count in 2..ManagedAppLogic.MAX_EXPORT_APPS * ManagedAppLogic.MAX_APK_PARTS + 1)
        require(bytes in 1..8L * 1024 * 1024 && offset > 0 && offset + bytes == length - size + eocd)
        return count
    }

    /** Checks the untrusted ZIP's internal manifest and bytes; hashes are not a trusted external signature. */
    fun verifyZip(file: File, active: () -> Unit = {}): VerifiedBackupContent {
        val declaredCount = trailerEntries(file)
        ZipFile(file).use { zip ->
            require(zip.size() == declaredCount)
            val all = mutableSetOf<String>()
            val iterator = zip.entries()
            while (iterator.hasMoreElements()) {
                active()
                val entry = iterator.nextElement()
                require(all.size < ManagedAppLogic.MAX_EXPORT_APPS * ManagedAppLogic.MAX_APK_PARTS + 1 &&
                    !entry.isDirectory && all.add(entry.name)) { "Unexpected/duplicate ZIP entries." }
            }
            require(all.size == declaredCount)
            val manifest = zip.getEntry("manifest.json") ?: throw IOException("Backup manifest is missing.")
            require(manifest.size in 1..MAX_MANIFEST_BYTES)
            val bytes = zip.getInputStream(manifest).use { input ->
                java.io.ByteArrayOutputStream().use { out ->
                    val digest = streamDigest(input, out, manifest.size, active)
                    require(digest.bytes == manifest.size)
                    out.toByteArray()
                }
            }
            val manifestText = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
            val parsed = parseManifest(manifestText)
            val parts = parsed.apps.flatMap { it.parts }
            require(all == parts.map { it.entry }.toSet() + "manifest.json") { "ZIP contains unlisted or missing entries." }
            parts.forEach { part ->
                active()
                val entry = requireNotNull(zip.getEntry(part.entry))
                require(entry.size == part.bytes)
                val digest = zip.getInputStream(entry).use { streamDigest(it, null, part.bytes, active) }
                require(digest == BackupDigest(part.bytes, part.sha256)) { "An APK byte count or SHA-256 differs." }
            }
            return parsed
        }
    }

    fun matches(
        claim: BackupClaim, observedPkg: String?, observedVersion: Long?, observedSigners: List<String>?,
        observedHistory: List<String>? = null,
    ): BackupMatch {
        if (observedPkg != null && observedPkg != claim.pkg || observedVersion != null && observedVersion != claim.versionCode)
            return BackupMatch.MISMATCH
        if (observedPkg == null || observedVersion == null || observedSigners.isNullOrEmpty()) return BackupMatch.UNKNOWN
        val normalized = observedSigners.map { normalizedDigest(it) }
        if (normalized.any { it == null } || normalized.toSet().size != observedSigners.size) return BackupMatch.UNKNOWN
        if (normalized.filterNotNull().toSet() != claim.signers) return BackupMatch.MISMATCH
        val claimedHistory = claim.signingHistory ?: return BackupMatch.MATCH
        val report = CertificateReport(observedSigners, observedHistory ?: return BackupMatch.UNKNOWN,
            observedSigners.size > 1, unknown = false)
        val actual = SignerReference.validated(report) ?: return BackupMatch.UNKNOWN
        return if (actual.rotationHistory == claimedHistory) BackupMatch.MATCH else BackupMatch.MISMATCH
    }

    fun version(candidate: Long?, installed: Long?): BackupVersion = when {
        candidate == null || installed == null -> BackupVersion.UNKNOWN
        candidate < installed -> BackupVersion.OLDER
        candidate > installed -> BackupVersion.NEWER
        else -> BackupVersion.SAME
    }
}

/** Works from a single user-picked archive, never opens an installer or restores any file/data. */
class ManagedBackupVerificationRepository(context: Context) {
    private val app = context.applicationContext
    private val pm get() = app.packageManager

    @Suppress("DEPRECATION")
    private fun baseInfo(file: File): PackageInfo? = try {
        if (Build.VERSION.SDK_INT >= 33) pm.getPackageArchiveInfo(file.absolutePath,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        else pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
    } catch (_: RuntimeException) { null }

    suspend fun verify(uri: Uri): BackupVerificationReport = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()
        val active = { job.ensureActive() }
        val copyLimit = minOf(BackupReadinessLogic.MAX_ARCHIVE_BYTES, app.cacheDir.usableSpace - 32L * 1024 * 1024)
        require(copyLimit > 0) { "Not enough temporary space to verify this archive." }
        val local = File.createTempFile("xy-verification-", ".zip", app.cacheDir)
        try {
            val digest = (app.contentResolver.openInputStream(uri) ?: throw IOException("Document is not readable.")).use { input ->
                local.outputStream().buffered().use { out ->
                    streamDigest(input, out, copyLimit, active)
                }
            }
            val content = BackupReadinessLogic.verifyZip(local, active)
            val rows = ZipFile(local).use { zip ->
                content.apps.map { claim ->
                    active()
                    val base = claim.parts.first()
                    // Only copy the checked numeric base entry to a private temp file; no arbitrary unzip paths.
                    val observed = if (app.cacheDir.usableSpace > base.bytes + 8L * 1024 * 1024) {
                        val apk = File.createTempFile("xy-base-readonly-", ".apk", app.cacheDir)
                        try {
                            val copied = zip.getInputStream(requireNotNull(zip.getEntry(base.entry))).use { input ->
                                apk.outputStream().buffered().use { out -> streamDigest(input, out, base.bytes, active) }
                            }
                            require(copied == BackupDigest(base.bytes, base.sha256))
                            baseInfo(apk)
                        } finally { apk.delete() }
                    } else null
                    val observedVersion = observed?.let(AppScanner::longVersionCode)
                    val observedCert = certificateReport(observed)
                    val match = BackupReadinessLogic.matches(claim, observed?.packageName, observedVersion,
                        if (observedCert.unknown) null else observedCert.currentSigners, observedCert.rotationHistory)
                    val min = observed?.applicationInfo?.minSdkVersion?.takeIf { it > 0 }
                    // Compare installed package only if base metadata identified the actual claimed package.
                    val installed = if (observed?.packageName == claim.pkg) try {
                        AppScanner.installed(pm, claim.pkg, withSignatures = true)
                    } catch (_: SecurityException) { null } else null
                    val relation = if (installed != null && !observedCert.unknown)
                        InspectorLogic.compareSigners(observedCert, certificateReport(installed)) else null
                    BackupReadiness(claim, match, observed?.packageName, observedVersion, min,
                        min?.let { it <= Build.VERSION.SDK_INT },
                        BackupReadinessLogic.version(observedVersion, installed?.let(AppScanner::longVersionCode)), relation)
                }
            }
            BackupVerificationReport(digest.sha256, digest.bytes, content.totalBytes, content.sourceSdk, rows)
        } finally { local.delete() }
    }
}
