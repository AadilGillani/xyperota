package com.aadil.novaupdater.tools

import android.content.Context
import org.json.JSONObject

data class SecretCode(val code: String, val what: String, val detail: String, val sources: List<String>, val caution: Boolean, val danger: Boolean)
data class CodeGroup(val id: String, val title: String, val intro: String, val codes: List<SecretCode>)
data class SecretCodeData(val checked: String, val groups: List<CodeGroup>, val sources: Map<String, String>, val leftOut: List<String>, val otherBrands: List<Pair<String, String>>)

/**
 * Xiaomi dialer codes, from the same checked list as the Turbo Enhancer website (assets/secret_codes.json).
 * The app only shows and copies codes. It never dials one.
 */
object SecretCodes {
    fun load(context: Context): SecretCodeData? = runCatching {
        val o = JSONObject(context.assets.open("secret_codes.json").bufferedReader().use { it.readText() })
        val src = o.optJSONObject("sources")
        val sources = src?.keys()?.asSequence()?.associate { k -> k to (src.getJSONObject(k).optString("name") + ", " + src.getJSONObject(k).optString("date")) }.orEmpty()
        val groups = o.getJSONArray("groups").let { arr ->
            (0 until arr.length()).map { i ->
                val g = arr.getJSONObject(i)
                val codes = g.getJSONArray("codes").let { ca ->
                    (0 until ca.length()).map { j ->
                        val c = ca.getJSONObject(j)
                        val s = c.optJSONArray("sources")
                        SecretCode(
                            c.getString("code"), c.optString("what"), c.optString("detail"),
                            if (s == null) emptyList() else (0 until s.length()).map { s.getString(it) },
                            c.optBoolean("caution"), c.optBoolean("danger"),
                        )
                    }
                }
                CodeGroup(g.optString("id"), g.optString("title"), g.optString("intro"), codes)
            }
        }
        val left = o.optJSONArray("left_out")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        val other = o.optJSONArray("other_brands")?.let { a -> (0 until a.length()).map { a.getJSONArray(it).let { p -> p.getString(0) to p.getString(1) } } }.orEmpty()
        SecretCodeData(o.optString("checked"), groups, sources, left, other)
    }.getOrNull()
}

data class PhoneSpec(
    val id: String, val name: String, val brand: String, val code: String?, val launch: String?, val os: String?, val chip: String?,
    val antutu: Double?, val size: Double?, val panel: String?, val hz: Int?, val res: String?, val battery: Int?, val wired: Int?,
    val wireless: Int?, val main: String?, val tele: String?, val uw: String?, val upgrades: Int?, val security: Int?, val note: String?,
)

/** Phone spec sheets shared with the website (assets/phones.json). */
object Phones {
    fun load(context: Context): List<PhoneSpec> = runCatching {
        val arr = org.json.JSONArray(context.assets.open("phones.json").bufferedReader().use { it.readText() })
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            fun str(k: String) = if (o.isNull(k)) null else o.optString(k).ifEmpty { null }
            fun int(k: String) = if (o.isNull(k)) null else o.optInt(k)
            fun dbl(k: String) = if (o.isNull(k)) null else o.optDouble(k).takeIf { !it.isNaN() }
            PhoneSpec(o.optString("id"), o.optString("name"), o.optString("brand"), str("code"), str("launch"), str("os"), str("chip"),
                dbl("antutu"), dbl("size"), str("panel"), int("hz"), str("res"), int("battery"), int("wired"), int("wireless"),
                str("main"), str("tele"), str("uw"), int("upgrades"), int("security"), str("note"))
        }
    }.getOrDefault(emptyList())
}
