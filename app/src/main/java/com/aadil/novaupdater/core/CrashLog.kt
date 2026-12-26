package com.aadil.novaupdater.core

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File

/** Saves the last crash to a file on the phone, so it can be shared from Settings. Nothing is sent automatically. */
object CrashLog {

    private fun file(context: Context) = File(context.filesDir, "last_crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val text = buildString {
                    appendLine("Turbo Enhancer ${com.aadil.novaupdater.BuildConfig.VERSION_NAME}")
                    appendLine("${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE}, ${Build.VERSION.INCREMENTAL}")
                    appendLine("Time: ${java.util.Date()}  Thread: ${t.name}")
                    appendLine()
                    append(e.stackTraceToString().take(12_000))
                }
                file(app).writeText(text)
            }
            previous?.uncaughtException(t, e)
        }
    }

    fun read(context: Context): String? = file(context).takeIf { it.exists() }?.readText()

    fun share(context: Context): Boolean {
        val text = read(context) ?: return false
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            .putExtra(Intent.EXTRA_SUBJECT, "Turbo Enhancer crash report")
        context.startActivity(Intent.createChooser(i, "Share crash report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    fun clear(context: Context) { file(context).delete() }
}
