package com.aadil.novaupdater.core

import java.io.IOException
import java.io.OutputStream
import java.io.Writer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Local, user-requested export of the visible app list. No package changes or network calls. */
object AppListExport {
    private fun row(app: InstalledApp) = JSONObject()
        .put("packageName", app.packageName)
        .put("label", app.label)
        .put("versionName", app.versionName)
        .put("versionCode", app.versionCode)
        .put("isSystem", app.isSystem)
        .put("isUpdatedSystem", app.isUpdatedSystem)

    private fun writeJson(apps: List<InstalledApp>, out: Writer, checkActive: () -> Unit) {
        out.write("{\"count\":" + apps.size + ",\"apps\":[")
        apps.forEachIndexed { index, app ->
            checkActive()
            if (index != 0) out.write(",")
            out.write(row(app).toString())
        }
        out.write("]}")
    }

    fun toJson(apps: List<InstalledApp>): String =
        java.io.StringWriter().also { writeJson(apps, it) {} }.toString()

    /** Do the package query and file I/O off the UI thread. Return only after a successful close. */
    suspend fun save(load: () -> List<InstalledApp>, open: () -> OutputStream?): Int =
        withContext(Dispatchers.IO) {
            val job = currentCoroutineContext()
            val apps = load()
            job.ensureActive()
            val stream = open() ?: throw IOException("No document stream")
            stream.bufferedWriter(Charsets.UTF_8).use { out ->
                writeJson(apps, out) { job.ensureActive() }
            }
            apps.size
        }
}
