package com.aadil.novaupdater.tools

import android.content.Context
import org.json.JSONObject

/** Themes Xiaomi often uses for codenames. Turbo Enhancer's own list, used to group and spot unused names. */
object Codenames {

    val THEMES: Map<String, List<String>> = mapOf(
        "Painters" to listOf("rothko", "rembrandt", "mondrian", "vermeer", "monet", "munch", "matisse", "picasso", "dali", "klimt",
            "renoir", "degas", "cezanne", "gauguin", "goya", "manet", "miro", "pollock", "raphael", "titian", "turner", "warhol"),
        "Gems & minerals" to listOf("ruby", "garnet", "topaz", "sapphire", "emerald", "diamond", "amethyst", "opal", "pearl",
            "jade", "onyx", "zircon", "beryl", "agate", "tanzanite", "peridot", "spinel", "malachite", "obsidian", "citrine",
            "aquamarine", "moonstone", "charoite", "tourmaline"),
        "Philosophers" to listOf("socrates", "plato", "aristotle", "pythagoras", "thales", "zeno", "diogenes", "epicurus", "seneca", "confucius"),
        "Gods & myths" to listOf("zeus", "apollo", "cupid", "thor", "odin", "venus", "mars", "ares", "athena", "hermes", "poseidon",
            "hades", "artemis", "nuwa", "fuxi", "ishtar", "aurora", "psyche", "lmi", "umi", "cmi", "cas"),
        "Flowers & plants" to listOf("lavender", "ginkgo", "begonia", "rose", "lily", "lotus", "tulip", "violet", "daisy", "jasmine", "camellia"),
        "Animals & birds" to listOf("cepheus", "phoenix", "raven", "eagle", "falcon", "swan", "dove", "crane", "peacock"),
    )

    fun themeOf(codename: String): String? = THEMES.entries.firstOrNull { codename.lowercase() in it.value }?.key

    /** Names in a theme that no phone in [used] has yet. */
    fun unused(theme: String, used: Set<String>): List<String> = THEMES[theme].orEmpty().filter { it !in used }

    /** Internal model codes Aadil collected, as a cross-check (code, codename, name). */
    val INTERNAL: List<Triple<String, String, String>> = listOf(
        Triple("M16", "ruby", "Redmi Note 12 Pro"), Triple("M16U", "rubypro", "Redmi Note 12 Pro+"),
        Triple("M16U-200W", "rubyplus", "Redmi Note 12 Discovery Edition"), Triple("M11", "socrates", "Redmi K60"),
        Triple("M11A", "mondrian", "Redmi K60 Pro"), Triple("M11R", "rembrandt", "Redmi K60E"),
        Triple("K11A", "alioth", "Redmi K40 / POCO F3"),
    )
}

/** One device code (the two letters after the Android letter in a build, like KH in V13.0.2.0.SKHMIXM). */
data class DeviceCode(val code: String, val phones: List<CodePhone>)
data class CodePhone(val codename: String, val name: String, val extra: String?)

/**
 * The AA–ZZ device code list. Loaded from the bundled device_codes.json (built from public sources),
 * plus anything this phone knows about itself.
 */
object DeviceCodes {

    /** model number -> (phone, codename, device code), and phone name -> codenames. */
    class Index(val byModel: Map<String, Triple<String, String, String>>, val byName: Map<String, String>)

    @Volatile private var index: Index? = null

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9+]"), "")

    fun index(context: Context): Index {
        index?.let { return it }
        val byModel = HashMap<String, Triple<String, String, String>>()
        val byName = HashMap<String, String>()
        runCatching {
            val root = JSONObject(context.assets.open("device_codes.json").bufferedReader().use { it.readText() })
            val arr = root.getJSONArray("codes")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val code = o.getString("code")
                val devs = o.optJSONArray("devices"); val cns = o.optJSONArray("codenames"); val models = o.optJSONArray("model_numbers")
                val phone = if (devs != null) (0 until devs.length()).joinToString(" / ") { devs.optString(it) } else ""
                val cn = if (cns != null) (0 until cns.length()).joinToString(", ") { cns.optString(it) } else ""
                if (models != null) for (j in 0 until models.length()) byModel[models.optString(j).uppercase()] = Triple(phone, cn, code)
                if (devs != null && cn.isNotEmpty()) for (j in 0 until devs.length()) byName[norm(devs.optString(j))] = cn
            }
        }
        return Index(byModel, byName).also { index = it }
    }

    fun codenameFor(context: Context, phoneName: String): String? {
        val idx = index(context)
        val n = norm(phoneName)
        return idx.byName[n] ?: idx.byName[n.removeSuffix("5g")] ?: idx.byName[n + "5g"]
    }

    fun allCodes(): List<String> = ('A'..'Z').flatMap { a -> ('A'..'Z').map { b -> "$a$b" } }

    fun load(context: Context): Map<String, DeviceCode> = runCatching {
        val text = context.assets.open("device_codes.json").bufferedReader().use { it.readText() }
        val root = JSONObject(text)
        val arr = root.optJSONArray("codes") ?: return@runCatching emptyMap()
        (0 until arr.length()).associate { i ->
            val o = arr.getJSONObject(i)
            val code = o.getString("code").uppercase()
            val ph = o.optJSONArray("devices")
            val names = o.optJSONArray("codenames")
            val first = o.optString("first_android"); val last = o.optString("latest_android")
            val build = o.optString("latest_build")
            val extra = listOfNotNull(
                if (first.isNotEmpty()) "Android $first" + (if (last.isNotEmpty() && last != first) " to $last" else "") else null,
                build.takeIf { it.isNotEmpty() }?.let { "latest $it" },
                o.optString("confidence").takeIf { it.isNotEmpty() }?.let { "confidence $it" },
            ).joinToString(" · ").ifEmpty { null }
            val phones = when {
                ph == null || ph.length() == 0 -> emptyList()
                ph.opt(0) is String -> listOf(CodePhone(
                    (0 until (names?.length() ?: 0)).joinToString(", ") { names!!.getString(it) },
                    (0 until ph.length()).joinToString(" / ") { ph.getString(it) },
                    extra,
                ))
                else -> (0 until ph.length()).map { j ->
                    val p = ph.getJSONObject(j)
                    CodePhone(p.optString("codename"), p.optString("name"), extra)
                }
            }
            code to DeviceCode(code, phones)
        }
    }.getOrDefault(emptyMap())
}
