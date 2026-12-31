package com.aadil.novaupdater.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore

/**
 * HyperOS only lets Xiaomi's own File Manager install updates to Xiaomi system apps
 * (other installers get INSTALL_FAILED_HYPEROS_ISOLATION_VIOLATION). So for those apps,
 * XyperOTA saves the checked APK in Downloads/XyperOTA and opens it in File Manager,
 * where you tap Install. This is the path HyperOS itself offers; nothing is bypassed.
 */
object PublicDownloads {

    const val FOLDER = "XyperOTA"
    private val FILE_MANAGERS = listOf("com.mi.android.globalFileexplorer", "com.android.fileexplorer")

    /** Xiaomi system apps on a Xiaomi phone go through File Manager. */
    fun needsFileManager(isXiaomiPhone: Boolean, app: InstalledApp?): Boolean =
        isXiaomiPhone && app != null && (app.isSystem || app.isUpdatedSystem)

    fun isIsolationError(message: String?): Boolean =
        message?.contains("ISOLATION_VIOLATION", ignoreCase = true) == true

    fun fileManagerPackage(context: Context): String? =
        FILE_MANAGERS.firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }

    /** Copies the APK into Downloads/XyperOTA and returns its content Uri. */
    fun saveToDownloads(context: Context, check: ApkCheck, displayName: String): Uri {
        val review = check.requireReview()
        require(check.files.size == 1) { "File Manager needs a single APK." }
        require(Build.VERSION.SDK_INT >= 29) { "Needs Android 10 or newer" }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Couldn't save to Downloads")
        finishPending(discard = { resolver.delete(uri, null, null) }) {
            review.stage(
                current = { check.installedNow(context.packageManager) },
                open = { _, _ -> requireNotNull(resolver.openOutputStream(uri)) { "Couldn't write to Downloads" } },
            )
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            require(resolver.update(uri, values, null, null) == 1) { "Couldn't finish saving the APK" }
        }
        return uri
    }

    /** Opens the saved APK in Xiaomi's File Manager, or File Manager itself if it can't open the file directly. */
    fun openInFileManager(context: Context, uri: Uri): Boolean {
        val fm = fileManagerPackage(context)
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (fm != null) {
            val direct = Intent(view).setPackage(fm)
            if (runCatching { context.startActivity(direct) }.isSuccess) return true
            val launch = context.packageManager.getLaunchIntentForPackage(fm)
            if (launch != null && runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) {
                return true
            }
        }
        return false
    }
}
