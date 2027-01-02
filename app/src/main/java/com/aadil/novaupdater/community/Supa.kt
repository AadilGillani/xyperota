package com.aadil.novaupdater.community

import android.content.Context
import com.aadil.novaupdater.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.net.URLEncoder

/** The project's publishable key is not a bearer token. Legacy anon keys are JWTs. */
internal fun URLConnection.setCommunityAuthHeaders(apiKey: String, accessToken: String?) {
    setRequestProperty("apikey", apiKey)
    val bearer = accessToken?.takeIf { it.isNotBlank() && it != apiKey }
        ?: apiKey.takeIf { it.startsWith("eyJ") }
    if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
}

/**
 * A small client for the Communities backend (Supabase), using its plain web API so the app needs
 * no extra libraries. Only the public "anon" key is in the app: what each person may read or change
 * is decided by the database's row level security, never by the app.
 */
object Supa {

    val url: String get() = BuildConfig.COMMUNITY_URL.trimEnd('/')
    private val key: String get() = BuildConfig.COMMUNITY_KEY

    /** False until the backend's address and public key are filled in (see docs/COMMUNITIES_SETUP.md). */
    val configured: Boolean get() = url.startsWith("https://") && key.isNotBlank()

    class ApiError(val status: Int, message: String, val authCode: String? = null) : IOException(message)

    data class Session(
        val accessToken: String,
        val refreshToken: String,
        val expiresAt: Long,
        val userId: String,
        val email: String?,
        val anonymous: Boolean,
    )

    private lateinit var appContext: Context
    private val sessions = SessionRefresh(::persist)
    val session: Session? get() = sessions.current
    internal val signedIn get() = sessions.signedIn
    internal fun loginCheck() = sessions.loginCheck()

    @Synchronized fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        val p = prefs()
        val at = p.getString("at", null)
        val rt = p.getString("rt", null)
        val uid = p.getString("uid", null)
        if (at != null && rt != null && uid != null) {
            sessions.restore(Session(at, rt, p.getLong("exp", 0), uid, p.getString("email", null), p.getBoolean("anon", false)))
        }
    }

    private fun prefs() = appContext.getSharedPreferences("community_session", Context.MODE_PRIVATE)

    private fun decode(json: JSONObject): Session {
        val user = json.getJSONObject("user")
        if (json.isNull("access_token") || json.isNull("refresh_token") || user.isNull("id")) {
            throw IOException("Incomplete sign-in response. Please try again.")
        }
        return Session(
            accessToken = json.getString("access_token"),
            refreshToken = json.getString("refresh_token"),
            expiresAt = System.currentTimeMillis() / 1000 + json.optLong("expires_in", 3600),
            userId = user.getString("id"),
            email = user.optString("email").ifBlank { null },
            anonymous = user.optBoolean("is_anonymous", false),
        )
    }

    private fun persist(s: Session?) {
        if (s == null) {
            prefs().edit().clear().apply()
            return
        }
        prefs().edit()
            .putString("at", s.accessToken).putString("rt", s.refreshToken).putLong("exp", s.expiresAt)
            .putString("uid", s.userId).putString("email", s.email).putBoolean("anon", s.anonymous)
            .apply()
    }

    fun saveSession(json: JSONObject): Session = decode(json).also { sessions.replace(it) }

    fun clearSession() = sessions.replace(null)

    private suspend fun token(): String? = sessions.token({ System.currentTimeMillis() / 1000 }) { saved ->
        val res = raw("POST", "/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", saved.refreshToken).toString())
        decode(JSONObject(res))
    }

    // ----- Low level -----

    private fun raw(
        method: String,
        path: String,
        body: String? = null,
        bearer: String? = null,
        contentType: String = "application/json",
        bytes: ByteArray? = null,
        prefer: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): String {
        if (!configured) throw ApiError(0, "Communities aren't set up yet")
        val conn = (URL(url + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 25_000
            setCommunityAuthHeaders(key, bearer)
            setRequestProperty("Accept", "application/json")
            prefer?.let { setRequestProperty("Prefer", it) }
            extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            if (body != null || bytes != null) {
                doOutput = true
                setRequestProperty("Content-Type", contentType)
            }
        }
        try {
            when {
                bytes != null -> conn.outputStream.use { it.write(bytes) }
                body != null -> conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val error = runCatching { JSONObject(text) }.getOrNull()
                val reason = error?.let { it.optString("error_code").ifBlank { it.optString("code") } }
                throw ApiError(code, friendly(code, error), reason)
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    /** Turns a server error into a sentence a person can read. */
    private fun friendly(code: Int, j: JSONObject?): String {
        val msg = j?.let {
            it.optString("message").ifBlank { null }
                ?: it.optString("msg").ifBlank { null }
                ?: it.optString("error_description").ifBlank { null }
                ?: it.optString("error").ifBlank { null }
        }
        return when {
            msg == null -> "The server answered $code"
            msg.contains("row-level security") -> "You can't do that here. You may need to accept the rules, or you may be banned from this community."
            msg.contains("duplicate key") && msg.contains("reports") -> "You already reported this."
            msg.contains("duplicate key") && msg.contains("username") -> "That username is taken."
            msg.contains("duplicate key") -> "That's already done."
            msg.contains("JWT expired") -> "Your sign-in ran out. Please sign in again."
            else -> msg
        }
    }

    suspend fun call(
        method: String,
        path: String,
        body: String? = null,
        auth: Boolean = true,
        prefer: String? = null,
    ): String {
        val current = sessions.loginCheck()
        return withContext(Dispatchers.IO) {
            requestForLogin(current, { if (auth) token() else null }) { bearer ->
                raw(method, path, body, bearer = bearer, prefer = prefer)
            }
        }
    }

    // ----- Database (PostgREST) -----

    fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    suspend fun select(table: String, query: String): JSONArray =
        JSONArray(call("GET", "/rest/v1/$table?$query").ifBlank { "[]" })

    suspend fun insert(table: String, row: JSONObject, returning: Boolean = true): JSONArray {
        val res = call("POST", "/rest/v1/$table", row.toString(),
            prefer = if (returning) "return=representation" else "return=minimal")
        return if (returning && res.isNotBlank()) JSONArray(res) else JSONArray()
    }

    suspend fun upsert(table: String, row: JSONObject, onConflict: String) {
        call("POST", "/rest/v1/$table?on_conflict=$onConflict", row.toString(),
            prefer = "resolution=merge-duplicates,return=minimal")
    }

    suspend fun delete(table: String, filter: String) {
        call("DELETE", "/rest/v1/$table?$filter", prefer = "return=minimal")
    }

    suspend fun rpc(fn: String, args: JSONObject = JSONObject()): String =
        call("POST", "/rest/v1/rpc/$fn", args.toString())

    // ----- Pictures (Storage) -----

    const val BUCKET = "community"

    fun publicImage(path: String): String = "$url/storage/v1/object/public/$BUCKET/$path"

    suspend fun upload(path: String, jpeg: ByteArray) = withContext(Dispatchers.IO) {
        val t = token() ?: throw ApiError(401, "Please sign in first")
        raw("POST", "/storage/v1/object/$BUCKET/$path", bearer = t, contentType = "image/jpeg", bytes = jpeg,
            extraHeaders = mapOf("x-upsert" to "false", "cache-control" to "3600"))
    }

    /** Deletes every picture in your own folder (used before deleting the account). */
    suspend fun deleteMyImages() = withContext(Dispatchers.IO) {
        val s = session ?: return@withContext
        val t = token() ?: return@withContext
        val listed = raw("POST", "/storage/v1/object/list/$BUCKET",
            JSONObject().put("prefix", s.userId).put("limit", 1000).toString(), bearer = t)
        val names = JSONArray(listed)
        if (names.length() == 0) return@withContext
        val prefixes = JSONArray()
        for (i in 0 until names.length()) prefixes.put("${s.userId}/" + names.getJSONObject(i).getString("name"))
        raw("DELETE", "/storage/v1/object/$BUCKET", JSONObject().put("prefixes", prefixes).toString(), bearer = t)
    }

    // ----- Sign-in (Supabase Auth) -----

    suspend fun authPost(path: String, body: JSONObject, withUser: Boolean = false): String = withContext(Dispatchers.IO) {
        val bearer = if (withUser) token() else null
        raw("POST", "/auth/v1/$path", body.toString(), bearer = bearer)
    }

    suspend fun authPut(path: String, body: JSONObject): String = withContext(Dispatchers.IO) {
        val t = token() ?: throw ApiError(401, "Please sign in first")
        raw("PUT", "/auth/v1/$path", body.toString(), bearer = t)
    }

    suspend fun signOut() {
        val t = session?.accessToken
        clearSession()
        if (t != null) runCatching {
            withContext(Dispatchers.IO) { raw("POST", "/auth/v1/logout", "{}", bearer = t) }
        }
    }
}
