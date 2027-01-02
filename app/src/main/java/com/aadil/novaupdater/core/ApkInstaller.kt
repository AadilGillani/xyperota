package com.aadil.novaupdater.core

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.aadil.novaupdater.R
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What we found when checking a downloaded APK (or APK bundle) against the installed app. */
data class ApkCheck(
    val files: List<File>,
    val packageName: String,
    val label: String,
    val newVersionName: String,
    val newVersionCode: Long,
    val installedVersionName: String?,
    val installedVersionCode: Long?,
    val signerRelation: SignerRelation,
    val publicTestSigner: Boolean,
    val minSdk: Int?,
    val problems: List<String>,
    val warnings: List<String>,
    /** What changes inside the app (components, permissions, trackers, libraries). */
    val diff: AppDiff? = null,
    val newAnalysis: AppAnalysis? = null,
    val review: UpdateReview? = null,
) {
    internal val xyperUpgrade: XyperUpgrade? get() = XyperUpgrade.assess(
        packageName, files.size, newVersionCode, installedVersionCode, signerRelation,
    )

    val canInstall: Boolean get() = problems.isEmpty() && when (xyperUpgrade) {
        null, XyperUpgrade.MATCH -> true
        else -> false
    }

    // The Android checks and version/signer comparison both precede the confirmation.
    enum class Prompt { BLOCKED, CHECK_SIGNERS, REVIEW }

    val prompt: Prompt get() = when {
        !canInstall -> Prompt.BLOCKED
        publicTestSigner || signerRelation != SignerRelation.SAME -> Prompt.CHECK_SIGNERS
        else -> Prompt.REVIEW
    }
}

sealed interface InstallState {
    data object Idle : InstallState
    data class Working(val message: String) : InstallState
    data class Done(val packageName: String) : InstallState
    data class Failed(val message: String, val retry: ApkCheck? = null) : InstallState {
        val useFileManager: Boolean get() = retry != null
    }
}

internal fun installedIdentity(info: PackageInfo?): UpdateReview.Installed? = info?.let {
    val certs = certificateReport(it)
    val layout = if (XyperUpgrade.needsLocalReview(it.packageName, installed = true)) {
        val app = it.applicationInfo
        InstalledApks.snapshot(app?.sourceDir, it.baseRevisionCode, app?.splitNames, app?.splitSourceDirs,
            it.splitNames, it.splitRevisionCodes)
    } else null
    UpdateReview.Installed(it.packageName, AppScanner.longVersionCode(it), it.firstInstallTime,
        it.lastUpdateTime, certs.currentSigners.toSet(), certs.rotationHistory.toList(), layout)
}

internal fun ApkCheck.installedNow(pm: PackageManager) =
    installedIdentity(AppScanner.installed(pm, packageName, withSignatures = true))

private class PendingInstall(context: Context) : InstallReceipt {
    private val prefs = context.applicationContext.getSharedPreferences("installer_callback", Context.MODE_PRIVATE)
    override fun read(): String? = prefs.getString("pending", null)
    override fun save(marker: String) = prefs.edit().putString("pending", marker).commit()
    override fun clear() { prefs.edit().remove("pending").apply() }
}

object ApkInstaller {
    internal val callbacks = InstallCallbacks<Intent>()
    val state = callbacks.state

    fun dismiss(shown: InstallState) = callbacks.dismiss(shown)

    internal fun present(activity: android.app.Activity, prompt: InstallCallbacks.Prompt<Intent>) {
        callbacks.present(prompt, PendingInstall(activity), activity.getString(R.string.install_no_confirmation)) {
            activity.startActivity(it)
        }
    }

    /**
     * Copies the picked file into app storage, unpacks it if it's a bundle (.apks/.apkm/.xapk),
     * and checks it against the installed app: same package, newer version, same signing key,
     * and supported Android version. Nothing is installed here.
     */
    @Synchronized
    fun inspect(context: Context, uri: Uri, expectedPackage: String?, ensureCurrent: () -> Unit = {}): ApkCheck {
        ensureCurrent()
        val work = File(context.cacheDir, "incoming").apply { deleteRecursively(); mkdirs() }
        val raw = File(work, "picked.bin")
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Couldn't open the file" }
            raw.outputStream().use { input.copyTo(it) }
        }
        return inspectFile(context, raw, work, expectedPackage)
    }

    /** Same checks for a file XyperOTA downloaded itself. */
    @Synchronized
    fun inspectDownloaded(context: Context, file: File, expectedPackage: String?, ensureCurrent: () -> Unit): ApkCheck {
        // Check inside the inspector lock, before replacing the bounded review workspace.
        ensureCurrent()
        val work = File(context.cacheDir, "incoming_download").apply { deleteRecursively(); mkdirs() }
        val raw = File(work, "picked.bin")
        file.copyTo(raw, overwrite = true)
        return inspectFile(context, raw, work, expectedPackage)
    }

    private fun inspectFile(context: Context, raw: File, work: File, expectedPackage: String?): ApkCheck {
        val pm = context.packageManager
        val apks = unpack(raw, work)
        require(apks.isNotEmpty()) { "This file doesn't contain an APK." }

        // The base APK is the one that isn't a split.
        val base: File = apks.firstOrNull { it.name.equals("base.apk", true) }
            ?: apks.firstOrNull { !it.name.startsWith("split_") && !it.name.contains("config.") }
            ?: apks.first()
        val info = archiveInfo(pm, base) ?: throw IllegalArgumentException("Android couldn't read this APK.")
        return checkedInspection(info.packageName, required = false,
            read = { readInspectionPackage(pm, info.packageName) },
            snapshot = ::inspectionState,
        ) { installed ->
            preview(pm, apks, base, info, installed, expectedPackage)
        }
    }

    /** Build version, signer and component comparisons from the same installed package. */
    private fun preview(
        pm: PackageManager, apks: List<File>, base: File, info: PackageInfo,
        installed: PackageInfo?, expectedPackage: String?,
    ): ApkCheck {
        val pkg = info.packageName
        val problems = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (expectedPackage != null && expectedPackage != pkg) {
            problems += "This file is for $pkg, not $expectedPackage."
        }

        val newDigests = AppScanner.signerDigests(info)
        val oldDigests = installed?.let { AppScanner.signerDigests(it) } ?: emptySet()
        val certMatch = installed != null && (
            newDigests.any { it in oldDigests } ||
                AppScanner.signerCerts(info).any { cert ->
                    pm.hasSigningCertificate(pkg, cert, PackageManager.CERT_INPUT_RAW_X509)
                }
            )

        val newCode = AppScanner.longVersionCode(info)
        val oldCode = installed?.let { AppScanner.longVersionCode(it) }
        if (installed == null) {
            warnings += "This app isn't installed. XyperOTA is meant for updating apps you already have."
        } else {
            if (!certMatch) {
                problems += "Could not confirm a compatible signing key for this update."
            }
            if (oldCode != null && newCode < oldCode) {
                problems += "This is an older version than the one installed. Android doesn't allow downgrading system apps without root."
            } else if (oldCode != null && newCode == oldCode) {
                warnings += "This is the same version you already have."
            }
        }
        val minSdk = info.applicationInfo?.minSdkVersion
        if (minSdk != null && minSdk > Build.VERSION.SDK_INT) {
            problems += "This version needs Android API $minSdk, and your phone has API ${Build.VERSION.SDK_INT}."
        }
        if (newDigests.isEmpty()) {
            problems += "Couldn't read the APK's signature."
        }
        if (apks.size > 1) warnings += "This is a bundle of ${apks.size} APK parts; all of them will be installed together."

        val label = info.applicationInfo?.let {
            it.sourceDir = base.absolutePath
            it.publicSourceDir = base.absolutePath
            it.loadLabel(pm).toString()
        } ?: pkg

        val newAnalysis = runCatching { AppAnalyzer.analyzeArchive(pm, apks, base) }.getOrNull()
        val oldAnalysis = if (installed != null) runCatching { AppAnalyzer.analyzeInstalled(installed) }.getOrNull() else null
        val diff = if (newAnalysis != null && oldAnalysis != null) AppAnalyzer.diff(oldAnalysis, newAnalysis) else null
        diff?.addedTrackers?.takeIf { it.isNotEmpty() }?.let {
            warnings += "This update adds tracker SDKs: ${it.joinToString()}."
        }

        val candidate = certificateReport(info)
        val result = ApkCheck(
            diff = diff,
            newAnalysis = newAnalysis,
            files = apks,
            packageName = pkg,
            label = label,
            newVersionName = info.versionName ?: newCode.toString(),
            newVersionCode = newCode,
            installedVersionName = installed?.versionName,
            installedVersionCode = oldCode,
            signerRelation = InspectorLogic.signerRelation(candidate, installed?.let(::certificateReport)),
            publicTestSigner = SignerReference.compare(pkg, candidate) == SignerReference.Result.TEST,
            minSdk = minSdk,
            problems = problems,
            warnings = warnings,
        )
        if (!result.canInstall) return result
        return result.copy(review = UpdateReview.capture(pkg, installedIdentity(installed), apks))
    }

    private fun archiveInfo(pm: PackageManager, f: File): PackageInfo? =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(
                f.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(f.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        }

    /** A plain APK has AndroidManifest.xml at its root; a bundle is a zip of .apk files. */
    private fun unpack(raw: File, dir: File): List<File> {
        val zip = try {
            ZipFile(raw)
        } catch (_: Exception) {
            return emptyList()
        }
        zip.use { z ->
            if (z.getEntry("AndroidManifest.xml") != null) {
                val apk = File(dir, "base.apk")
                require(raw.renameTo(apk)) { "Could not prepare the APK. Please try again." }
                return listOf(apk)
            }
            val out = mutableListOf<File>()
            for (e in z.entries()) {
                if (e.isDirectory || !e.name.endsWith(".apk", ignoreCase = true)) continue
                val name = e.name.substringAfterLast('/')
                // Ignore any path tricks inside the zip; keep only the plain file name.
                if (name.isBlank() || name.contains("..")) continue
                val f = File(dir, name)
                require(!f.exists()) { "Duplicate APK part. Choose another file." }
                z.getInputStream(e).use { input -> f.outputStream().use { input.copyTo(it) } }
                out += f
            }
            return out
        }
    }

    /**
     * Hands the checked APK(s) to Android's package installer. Android shows its own
     * confirmation screen, and the user must approve every install.
     */
    internal suspend fun install(context: Context, check: ApkCheck) {
        val receipt = PendingInstall(context)
        val ticket = callbacks.begin("Preparing ${check.label}...") ?: return
        var submitted = false
        try {
            withContext(Dispatchers.IO) {
                val review = check.requireReview()
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(check.packageName)
                    if (Build.VERSION.SDK_INT >= 31) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                    }
                }
                val sessionId = installer.createSession(params)
                finishPending(discard = {
                    installer.abandonSession(sessionId)
                }) {
                    installer.openSession(sessionId).use { session ->
                        review.stage(
                            current = { check.installedNow(context.packageManager) },
                            open = { i, size -> session.openWrite("part$i.apk", 0, size) },
                            sync = { session.fsync(it) },
                        )
                        val intent = Intent(context, InstallResultReceiver::class.java)
                            .putExtra(InstallResultReceiver.EXTRA_PKG, check.packageName)
                            .putExtra(InstallResultReceiver.EXTRA_REVIEW_ID, sessionId)
                        val flags = PendingIntent.FLAG_CANCEL_CURRENT or
                            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                        val pi = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                        callbacks.register(ticket, sessionId, check, receipt, context.getString(R.string.install_waiting))
                        session.commit(pi.intentSender)
                        submitted = true
                    }
                }
            }
        } catch (t: Exception) {
            // Leaving the Activity after commit must not discard a pending Android result.
            if (!submitted) callbacks.failed(ticket, receipt, t.message ?: "Install failed")
            if (t is kotlinx.coroutines.CancellationException) throw t
        }
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = InstallId.from(
            intent.getIntExtra(EXTRA_REVIEW_ID, -1),
            intent.getStringExtra(EXTRA_PKG),
            if (intent.hasExtra(PackageInstaller.EXTRA_SESSION_ID))
                intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) else null,
            intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME),
        ) ?: return
        val receipt = PendingInstall(context)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm: Intent? = try {
                if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
            } catch (_: RuntimeException) {
                null
            }
            ApkInstaller.callbacks.request(id, receipt, confirm, context.getString(R.string.install_waiting),
                context.getString(R.string.install_no_confirmation))
            return
        }
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        ApkInstaller.callbacks.complete(id, receipt) { retry -> installResult(id, status, message, retry) }
    }

    companion object {
        const val EXTRA_REVIEW_ID = "review_session"
        const val EXTRA_PKG = "pkg"
    }
}

internal fun installResult(id: InstallId, status: Int, msg: String?, retry: ApkCheck?): InstallState {
    if (status == PackageInstaller.STATUS_SUCCESS) return InstallState.Done(id.pkg)
    if (status == PackageInstaller.STATUS_FAILURE_ABORTED) return InstallState.Failed("Install cancelled.")
    if ((status == PackageInstaller.STATUS_FAILURE || status == PackageInstaller.STATUS_FAILURE_BLOCKED) &&
        PublicDownloads.isIsolationError(msg) && retry != null) {
        return InstallState.Failed(
            "On HyperOS, system apps update through File Manager. Tap Open in File Manager, then Install.",
            retry = retry,
        )
    }
    return InstallState.Failed(
        when (status) {
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "Android refused it: it conflicts with the installed app (usually a signing key mismatch)."
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "This APK isn't compatible with your phone."
            PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough storage."
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "Install was blocked by the system."
            else -> msg ?: "Install failed (code $status)."
        },
    )
}
