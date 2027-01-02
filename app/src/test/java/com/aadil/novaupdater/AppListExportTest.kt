package com.aadil.novaupdater

import com.aadil.novaupdater.core.AppListExport
import com.aadil.novaupdater.core.InstalledApp
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Synthetic inventories only. Never query a device, storage provider or share target here. */
class AppListExportTest {
    private val app = InstalledApp("qa.example", "ٹیسٹ \"مثال\"\nहिन्दी • عربي", "1.0", 4294967298L, true, true)

    @Test fun emptyListHasAnExplicitZeroCount() {
        val doc = JSONObject(AppListExport.toJson(emptyList()))
        assertEquals(0, doc.getInt("count"))
        assertEquals(0, doc.getJSONArray("apps").length())
    }

    @Test fun onlyTheDocumentedFieldsAreExported() {
        val doc = JSONObject(AppListExport.toJson(listOf(app)))
        assertEquals(setOf("apps", "count"), doc.keys().asSequence().toSet())
        val row = doc.getJSONArray("apps").getJSONObject(0)
        assertEquals(setOf("packageName", "label", "versionName", "versionCode", "isSystem", "isUpdatedSystem"), row.keys().asSequence().toSet())
        assertEquals(app.label, row.getString("label"))
        assertEquals(app.versionCode, row.getLong("versionCode"))
        assertTrue(row.getBoolean("isUpdatedSystem"))
    }

    @Test fun largeExportRoundTripsInOrderAndClosesBeforeSuccess() = runBlocking {
        val apps = List(2000) { app.copy(packageName = "qa.app$it", isSystem = false, isUpdatedSystem = false) }
        var closed = false
        val out = object : ByteArrayOutputStream() {
            override fun close() { super.close(); closed = true }
        }
        assertEquals(2000, AppListExport.save({ apps }, { out }))
        assertTrue(closed)
        val doc = JSONObject(out.toString("UTF-8"))
        assertEquals(2000, doc.getInt("count"))
        val rows = doc.getJSONArray("apps")
        assertEquals(apps.size, rows.length())
        for (i in apps.indices) {
            val row = rows.getJSONObject(i)
            assertEquals(apps[i].packageName, row.getString("packageName"))
            assertEquals(app.label, row.getString("label"))
            assertFalse(row.getBoolean("isSystem"))
        }
    }

    @Test fun failedScanDoesNotOpenDestination() {
        assertThrows(SecurityException::class.java) {
            runBlocking { AppListExport.save({ throw SecurityException() }, { error("unexpected open") }) }
        }
    }

    @Test fun absentStreamWriteAndCloseFailuresDoNotReportSuccess() {
        for (stream in listOf(null, object : OutputStream() {
            override fun write(b: Int) { throw IOException("write") }
        }, object : ByteArrayOutputStream() {
            override fun close() { throw IOException("close") }
        })) {
            assertThrows(IOException::class.java) {
                runBlocking { AppListExport.save({ listOf(app) }, { stream }) }
            }
        }
    }

    @Test fun cancellationDuringScanSkipsTheWrite() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        var opened = false
        val job = launch {
            AppListExport.save({
                started.complete(Unit)
                runBlocking { resume.await() }
                listOf(app)
            }, { opened = true; ByteArrayOutputStream() })
        }
        started.await()
        job.cancel()
        resume.complete(Unit)
        job.cancelAndJoin()
        assertFalse(opened)
    }
}
