package com.aadil.novaupdater.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.aadil.novaupdater.BuildConfig
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Independent, local-only App Manager-inspired inventory. No package writes or network. */
data class ManagedApp(
    val pkg: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val system: Boolean,
    val updatedSystem: Boolean,
    val enabled: Boolean,
    val minSdk: Int?,
    val targetSdk: Int?,
    val firstInstalled: Long?,
    val lastUpdated: Long?,
    val splitCount: Int,
)

enum class ManagedFilter(val title: String) {
    ALL("All"), USER("User"), SYSTEM("System"), DISABLED("Disabled"), SPLIT("Split APKs")
}
enum class ManagedSort(val title: String) {
    LABEL("Name"), PACKAGE("Package"), UPDATED("Last updated"), INSTALLED("First installed"), SDK("Target SDK"), SPLITS("Split count")
}

data class ManagedComponent(
    val name: String,
    val type: String,
    val exported: Boolean,
    val enabled: Boolean,
    val requiredPermission: String?,
)
data class ManagedPermission(val name: String, val granted: Boolean?)
data class ManagedDetail(
    val app: ManagedApp,
    val installer: String?,
    val initiatingInstaller: String?,
    val source: Int?,
    val signatures: List<String>,
    val signatureKnown: Boolean,
    val components: List<ManagedComponent>,
    val permissions: List<ManagedPermission>,
    val launchable: Boolean,
    val readableApkParts: Int?,
    val apkBytes: Long?,
    val baseRevision: Int,
    val splitRevisions: Map<String, Int>?,
)

object ManagedAppLogic {
    const val MAX_EXPORT_APPS = 20
    const val MAX_BACKUP_BYTES = 512L * 1024 * 1024
    const val MAX_APK_PARTS = 128

    fun filterAndSort(apps: List<ManagedApp>, filter: ManagedFilter, sort: ManagedSort, query: String): List<ManagedApp> {
        val term = query.trim()
        val byLabel = compareBy<ManagedApp> { it.label.lowercase(Locale.ROOT) }.thenBy { it.pkg }
        val comparator = when (sort) {
            ManagedSort.LABEL -> byLabel
            ManagedSort.PACKAGE -> compareBy<ManagedApp> { it.pkg }.thenComparing(byLabel)
            ManagedSort.UPDATED -> compareByDescending<ManagedApp> { it.lastUpdated ?: Long.MIN_VALUE }.thenComparing(byLabel)
            ManagedSort.INSTALLED -> compareByDescending<ManagedApp> { it.firstInstalled ?: Long.MIN_VALUE }.thenComparing(byLabel)
            ManagedSort.SDK -> compareByDescending<ManagedApp> { it.targetSdk ?: -1 }.thenComparing(byLabel)
            ManagedSort.SPLITS -> compareByDescending<ManagedApp> { it.splitCount }.thenComparing(byLabel)
        }
        return apps.filter {
            val system = it.system || it.updatedSystem
            val matches = when (filter) {
                ManagedFilter.ALL -> true
                ManagedFilter.USER -> !system
                ManagedFilter.SYSTEM -> system
                ManagedFilter.DISABLED -> !it.enabled
                ManagedFilter.SPLIT -> it.splitCount > 0
            }
            matches && (term.isEmpty() || it.pkg.contains(term, ignoreCase = true) ||
                it.label.contains(term, ignoreCase = true) || (it.versionName?.contains(term, ignoreCase = true) == true))
        }.sortedWith(comparator)
    }

    fun selection(apps: List<ManagedApp>, selected: Set<String>): List<ManagedApp> =
        apps.filter { it.pkg in selected }.distinctBy { it.pkg }

    fun permissions(names: Array<String>?, flags: IntArray?, grantedMask: Int): List<ManagedPermission> =
        names.orEmpty().mapIndexed { i, name -> ManagedPermission(name, flags?.takeIf { it.size == names?.size }?.get(i)?.let { it and grantedMask != 0 }) }
            .sortedBy { it.name }

    fun shouldBackup(apps: List<ManagedApp>, fullEdition: Boolean): Boolean =
        fullEdition && apps.size in 1..MAX_EXPORT_APPS &&
            apps.map { it.pkg }.distinct().size == apps.size

    /** No original path, split label or package name is interpolated into an archive entry. */
    fun entryName(appIndex: Int, partIndex: Int): String {
        require(appIndex in 0 until MAX_EXPORT_APPS && partIndex in 0 until MAX_APK_PARTS)
        val file = if (partIndex == 0) "base.apk" else "split-${partIndex.toString().padStart(3, '0')}.apk"
        return "apps/app-${appIndex.toString().padStart(3, '0')}/$file"
    }

    fun checkedSize(sum: Long, length: Long, limit: Long = MAX_BACKUP_BYTES): Long {
        require(sum >= 0 && length > 0 && limit > 0 && sum <= limit && length <= limit - sum) {
            "Selected APK files exceed the backup limit or have invalid sizes."
        }
        return sum + length
    }

    fun row(app: ManagedApp) = JSONObject()
        .put("package", app.pkg).put("label", app.label).put("versionName", app.versionName ?: JSONObject.NULL)
        .put("versionCode", app.versionCode).put("system", app.system).put("updatedSystem", app.updatedSystem)
        .put("enabled", app.enabled).put("minSdk", app.minSdk ?: JSONObject.NULL)
        .put("targetSdk", app.targetSdk ?: JSONObject.NULL).put("firstInstalledMs", app.firstInstalled ?: JSONObject.NULL)
        .put("lastUpdatedMs", app.lastUpdated ?: JSONObject.NULL).put("splitCount", app.splitCount)

    fun metadata(apps: List<ManagedApp>): String =
        JSONObject().put("format", "xyperota-visible-apps-v1").put("count", apps.size)
            .put("scope", "User-selected snapshot of currently visible packages; not an all-device inventory.")
            .put("apps", JSONArray().also { array -> apps.forEach { array.put(row(it)) } }).toString(2)
}

data class BackupDigest(val bytes: Long, val sha256: String)
data class ManagedBackupResult(val appCount: Int, val parts: Int, val apkBytes: Long, val archiveBytes: Long, val sha256: String)

internal fun streamDigest(input: InputStream, output: OutputStream?, limit: Long, active: () -> Unit): BackupDigest {
    require(limit > 0)
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var bytes = 0L
    while (true) {
        active()
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0) throw IOException("Input stream made no progress.")
        require(read.toLong() <= limit - bytes) { "APK file exceeded the allowed size." }
        output?.write(buffer, 0, read)
        digest.update(buffer, 0, read)
        bytes += read
    }
    val hex = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    return BackupDigest(bytes, hex)
}

internal fun verifyArchive(file: File, expected: Map<String, BackupDigest>, manifestText: String, active: () -> Unit) {
    ZipFile(file).use { zip ->
        val all = zip.entries().asSequence().map { it.name }.toList()
        require(all.size == expected.size + 1 && all.toSet() == expected.keys + "manifest.json") {
            "Unexpected or duplicate backup entries."
        }
        expected.forEach { (name, digest) ->
            val entry = requireNotNull(zip.getEntry(name))
            require(entry.size == digest.bytes && !entry.isDirectory)
            val actual = zip.getInputStream(entry).use { streamDigest(it, null, digest.bytes, active) }
            require(actual == digest) { "Backup APK checksum verification failed." }
        }
        val manifest = requireNotNull(zip.getEntry("manifest.json"))
        val bytes = manifestText.toByteArray(Charsets.UTF_8)
        require(manifest.size == bytes.size.toLong() && !manifest.isDirectory)
        require(zip.getInputStream(manifest).use { it.readBytes().contentEquals(bytes) }) { "Backup manifest verification failed." }
    }
}

/** Accesses only package data Android exposes to this app. No usages/hidden API/root/ADB requests. */
class ManagedAppsRepository(context: Context) {
    private val app = context.applicationContext
    private val pm get() = app.packageManager

    @Suppress("DEPRECATION")
    private fun packageInfo(pkg: String, flags: Int): PackageInfo? = try {
        if (Build.VERSION.SDK_INT >= 33) pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
        else pm.getPackageInfo(pkg, flags)
    } catch (_: PackageManager.NameNotFoundException) { null }

    @Suppress("DEPRECATION")
    private fun visiblePackages(): List<PackageInfo> =
        if (Build.VERSION.SDK_INT >= 33) pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
        else pm.getInstalledPackages(0)

    private fun summarize(pi: PackageInfo): ManagedApp? {
        val ai = pi.applicationInfo ?: return null
        if (pi.packageName == app.packageName) return null
        return ManagedApp(
            pi.packageName,
            runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pi.packageName).ifBlank { pi.packageName },
            pi.versionName, AppScanner.longVersionCode(pi),
            ai.flags and ApplicationInfo.FLAG_SYSTEM != 0, ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0,
            ai.enabled,
            ai.minSdkVersion.takeIf { it > 0 }, ai.targetSdkVersion.takeIf { it > 0 },
            pi.firstInstallTime.takeIf { it > 0 }, pi.lastUpdateTime.takeIf { it > 0 },
            ai.splitSourceDirs?.size ?: 0,
        )
    }

    suspend fun inventory(): List<ManagedApp> = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()
        visiblePackages().mapNotNull {
            job.ensureActive()
            summarize(it)
        }.distinctBy { it.pkg }
    }

    private data class Part(val file: File, val bytes: Long, val modified: Long, val splitName: String?, val revision: Int)
    private data class BackupInput(val app: ManagedApp, val signers: List<String>, val history: List<String>,
                                   val parts: List<Part>, val layout: InstalledApks)

    /** Require a complete and consistent installed layout before offering a package-file backup. */
    private fun backupInput(pkg: String): BackupInput {
        val pi = packageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES) ?: throw IOException("An app is no longer visible.")
        val row = summarize(pi) ?: throw IOException("The selected package cannot be backed up.")
        val ai = requireNotNull(pi.applicationInfo)
        val signers = certificateReport(pi)
        require(!signers.unknown && signers.currentSigners.isNotEmpty()) { "Signing evidence is unavailable." }
        val layout = InstalledApks.snapshot(ai.sourceDir, pi.baseRevisionCode, ai.splitNames, ai.splitSourceDirs, pi.splitNames, pi.splitRevisionCodes)
        val paths = listOf(ai.sourceDir) + ai.splitSourceDirs.orEmpty()
        require(paths.size in 1..ManagedAppLogic.MAX_APK_PARTS && paths.size == row.splitCount + 1)
        val revisionByName = pi.splitNames.orEmpty().let { names ->
            names.indices.associate { names[it] to requireNotNull(pi.splitRevisionCodes)[it] }
        }
        val parts = paths.mapIndexed { index, path ->
            val f = File(path)
            require(f.isFile && f.canRead() && f.length() > 0L) { "An installed APK part cannot be read." }
            val splitName = if (index == 0) null else requireNotNull(ai.splitNames)[index - 1]
            val revision = if (index == 0) pi.baseRevisionCode else requireNotNull(revisionByName[requireNotNull(splitName)])
            Part(f, f.length(), f.lastModified(), splitName, revision)
        }
        return BackupInput(row, signers.currentSigners, signers.rotationHistory, parts, layout)
    }

    suspend fun details(row: ManagedApp): ManagedDetail = withContext(Dispatchers.IO) {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_SERVICES or
            PackageManager.GET_PROVIDERS or PackageManager.MATCH_DISABLED_COMPONENTS
        val pi = packageInfo(row.pkg, flags) ?: throw IOException("This package is no longer visible.")
        val latest = summarize(pi) ?: throw IOException("This package is no longer available.")
        require(latest.versionCode == row.versionCode && latest.lastUpdated == row.lastUpdated) { "Package changed; refresh inventory." }
        val components = buildList {
            fun addInfo(info: ComponentInfo, kind: String, permission: String?) {
                add(ManagedComponent(info.name, kind, info.exported, info.isEnabled(), permission))
            }
            pi.activities.orEmpty().forEach { addInfo(it, "Activity", it.permission) }
            pi.services.orEmpty().forEach { addInfo(it, "Service", it.permission) }
            pi.receivers.orEmpty().forEach { addInfo(it, "Receiver", it.permission) }
            pi.providers.orEmpty().forEach { addInfo(it, "Provider", listOfNotNull(it.readPermission, it.writePermission).distinct().joinToString(" / ").ifBlank { null }) }
        }.sortedWith(compareBy<ManagedComponent> { it.type }.thenBy { it.name })
        val source = if (Build.VERSION.SDK_INT >= 30) runCatching { pm.getInstallSourceInfo(row.pkg) }.getOrNull() else null
        val cert = certificateReport(pi)
        val backup = if (BuildConfig.INSTALL_ENABLED) runCatching { backupInput(row.pkg) }.getOrNull()?.takeIf {
            it.app.versionCode == latest.versionCode && it.app.lastUpdated == latest.lastUpdated
        } else null
        val names = pi.splitNames.orEmpty()
        val revisions = pi.splitRevisionCodes ?: intArrayOf()
        val revMap = if (names.size == revisions.size && names.toSet().size == names.size)
            names.indices.associate { names[it] to revisions[it] } else null
        ManagedDetail(latest, source?.installingPackageName, source?.initiatingPackageName,
            if (Build.VERSION.SDK_INT >= 33) source?.packageSource else null,
            cert.currentSigners, !cert.unknown,
            components, ManagedAppLogic.permissions(pi.requestedPermissions, pi.requestedPermissionsFlags, PackageInfo.REQUESTED_PERMISSION_GRANTED),
            runCatching { pm.getLaunchIntentForPackage(row.pkg)?.component?.packageName == row.pkg }.getOrDefault(false),
            backup?.parts?.size, backup?.parts?.sumOf { it.bytes }, pi.baseRevisionCode, revMap)
    }

    suspend fun exportMetadata(rows: List<ManagedApp>, open: () -> OutputStream?): Int = withContext(Dispatchers.IO) {
        require(rows.isNotEmpty() && rows.size <= 5000)
        val job = currentCoroutineContext()
        val content = ManagedAppLogic.metadata(rows).toByteArray(Charsets.UTF_8)
        job.ensureActive()
        val stream = open() ?: throw IOException("No document stream")
        stream.use { it.write(content) }
        rows.size
    }

    /**
     * Full only. Copy, hash and re-read installed base/splits from a stable snapshot; verify all
     * entries before opening user's destination. Backup is APK files only, never private app data.
     */
    suspend fun exportApks(rows: List<ManagedApp>, open: () -> OutputStream?): ManagedBackupResult = withContext(Dispatchers.IO) {
        require(ManagedAppLogic.shouldBackup(rows, BuildConfig.INSTALL_ENABLED)) { "APK file export is limited to the Full edition and 20 selected packages." }
        val job = currentCoroutineContext()
        val active = { job.ensureActive() }
        val inputs = rows.map { row ->
            active()
            val current = backupInput(row.pkg)
            require(current.app.versionCode == row.versionCode && current.app.lastUpdated == row.lastUpdated) { "An app changed; refresh before backing up." }
            current
        }
        var total = 0L
        inputs.flatMap { it.parts }.forEach { total = ManagedAppLogic.checkedSize(total, it.bytes) }
        require(app.cacheDir.usableSpace > total + 32L * 1024 * 1024) { "Not enough temporary space for a verified backup." }
        val temp = File.createTempFile("managed-app-backup-", ".zip", app.cacheDir)
        try {
            val expected = linkedMapOf<String, BackupDigest>()
            val manifestRows = JSONArray()
            val manifest = JSONObject().put("format", "xyperota-apk-backup-v1")
                .put("notice", "Original installed package files only. No app data. Hash verification is not install eligibility.")
                .put("deviceSdk", Build.VERSION.SDK_INT)
            var manifestText = ""
            ZipOutputStream(temp.outputStream().buffered()).use { zip ->
                inputs.forEachIndexed { index, input ->
                    val entries = JSONArray()
                    input.parts.forEachIndexed { partIndex, part ->
                        val name = ManagedAppLogic.entryName(index, partIndex)
                        zip.putNextEntry(ZipEntry(name))
                        val digest = part.file.inputStream().use { streamDigest(it, zip, part.bytes, active) }
                        zip.closeEntry()
                        require(digest.bytes == part.bytes) { "An APK file changed while copying." }
                        expected[name] = digest
                        entries.put(JSONObject().put("entry", name).put("sha256", digest.sha256).put("bytes", digest.bytes)
                            .put("split", part.splitName ?: JSONObject.NULL).put("revision", part.revision))
                    }
                    val after = backupInput(input.app.pkg)
                    require(after == input) { "An app changed during export; refresh and retry." }
                    manifestRows.put(ManagedAppLogic.row(input.app)
                        .put("signers", JSONArray(input.signers)).put("signingHistory", JSONArray(input.history))
                        .put("parts", entries))
                }
                manifestText = manifest.put("apps", manifestRows).toString(2)
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifestText.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            verifyArchive(temp, expected, manifestText, active)
            val archiveLimit = total + 32L * 1024 * 1024
            require(temp.length() in 1..archiveLimit) { "Backup archive exceeded expected limits." }
            val validated = temp.inputStream().use { streamDigest(it, null, archiveLimit, active) }
            active()
            val stream = open() ?: throw IOException("No document stream")
            val written = stream.use { output -> temp.inputStream().use { streamDigest(it, output, archiveLimit, active) } }
            require(written == validated) { "Backup copy verification failed." }
            ManagedBackupResult(inputs.size, expected.size, total, written.bytes, written.sha256)
        } finally { temp.delete() }
    }
}
