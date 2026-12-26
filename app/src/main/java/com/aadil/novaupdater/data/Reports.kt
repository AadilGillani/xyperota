package com.aadil.novaupdater.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Community issue reports, stored in a Supabase table you own (free tier is enough).
 * Fill in the two values below after creating the project; see docs/REPORTS_SETUP.md.
 * Until then the Reports features show "not set up" and send nothing.
 */
object ReportsConfig {
    const val SUPABASE_URL = "" // e.g. "https://abcd1234.supabase.co"
    const val SUPABASE_ANON_KEY = "" // the project's public anon key (safe to ship; RLS protects the table)

    val enabled: Boolean get() = SUPABASE_URL.isNotBlank() && SUPABASE_ANON_KEY.isNotBlank()
}

enum class ReportKind(val label: String) {
    WONT_INSTALL("Won't install"),
    CRASHES("Crashes or won't open"),
    BROKEN_FEATURE("A feature broke"),
    BATTERY("Battery or heat"),
    OTHER("Other problem"),
    WORKS_FINE("Works fine"),
}

data class IssueReport(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val kind: ReportKind,
    val message: String,
    val device: String,
    val rom: String,
    val createdAt: String? = null,
)

data class ReportSummary(val problems: Int, val worksFine: Int, val recent: List<IssueReport>) {
    val shouldWarn: Boolean get() = problems >= 3 && problems > worksFine
}

class ReportsClient {

    private fun base() = ReportsConfig.SUPABASE_URL.trimEnd('/') + "/rest/v1/reports"

    @Throws(IOException::class)
    fun submit(r: IssueReport) {
        check(ReportsConfig.enabled) { "Reports aren't set up yet." }
        val body = JSONObject()
            .put("package_name", r.packageName)
            .put("version_name", r.versionName.take(64))
            .put("version_code", r.versionCode)
            .put("kind", r.kind.name)
            .put("message", r.message.take(500))
            .put("device", r.device.take(64))
            .put("rom", r.rom.take(64))
        val conn = open(base(), "POST")
        conn.setRequestProperty("Prefer", "return=minimal")
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        conn.disconnect()
        if (code !in 200..299) throw IOException("Report not sent (HTTP $code)")
    }

    @Throws(IOException::class)
    fun summary(pkg: String, versionCode: Long): ReportSummary {
        if (!ReportsConfig.enabled) return ReportSummary(0, 0, emptyList())
        val url = base() + "?select=*&package_name=eq." + URLEncoder.encode(pkg, "UTF-8") +
            "&version_code=eq.$versionCode&order=created_at.desc&limit=50"
        val conn = open(url, "GET")
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val arr = JSONArray(text)
        val list = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            IssueReport(
                packageName = o.optString("package_name"),
                versionName = o.optString("version_name"),
                versionCode = o.optLong("version_code"),
                kind = runCatching { ReportKind.valueOf(o.optString("kind")) }.getOrDefault(ReportKind.OTHER),
                message = o.optString("message"),
                device = o.optString("device"),
                rom = o.optString("rom"),
                createdAt = o.optString("created_at"),
            )
        }
        val fine = list.count { it.kind == ReportKind.WORKS_FINE }
        return ReportSummary(problems = list.size - fine, worksFine = fine, recent = list.take(10))
    }

    private fun open(url: String, method: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("apikey", ReportsConfig.SUPABASE_ANON_KEY)
            setRequestProperty("Authorization", "Bearer ${ReportsConfig.SUPABASE_ANON_KEY}")
            setRequestProperty("Content-Type", "application/json")
        }
}
