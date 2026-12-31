package com.aadil.novaupdater.community

import java.time.YearMonth
import java.util.Locale

internal enum class HubSection(val label: String) {
    ALL("Discover"), ACTIVE("Supported devices"), EOL("End-of-life"), UNKNOWN("Unverified devices"),
    ANDROID("Android"), HYPEROS("HyperOS / MIUI"), TOPICS("Topics"), SAVED("Saved")
}

internal enum class SupportState { ACTIVE, EOL, UNKNOWN }

internal data class SupportEvidence(val state: SupportState, val until: String?, val source: String?, val checked: String?)

/** A deliberately conservative snapshot. An absent product or region variant is not evidence of support. */
internal object CommunityCatalog {
    const val SUPPORT_URL = "https://trust.mi.com/misrc/updates/phone"
    const val EOL_URL = "https://trust.mi.com/misrc/updates/phone?tab=eol"
    const val CHECKED = "2026-12-31"

    private fun normalize(s: String) = s.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    // Exact marketed model only, with official security support month. A month that has passed
    // is not automatically vendor-declared EOL: wait for the EOL list or show uncertainty.
    private val active = mapOf(
        "xiaomi 14t pro" to "2029-09", "xiaomi 13t pro" to "2028-07", "xiaomi 13t" to "2028-07",
        "xiaomi 15" to "2031-02", "xiaomi 15 ultra" to "2031-02", "xiaomi 15t" to "2031-09",
        "xiaomi 15t pro" to "2031-09", "xiaomi 17 ultra" to "2032-02",
        "redmi note 14 pro" to "2029-01", "redmi note 14 pro 5g" to "2029-01",
        "redmi note 14 pro+ 5g" to "2029-01", "redmi note 14" to "2031-01",
        "redmi note 14 5g" to "2029-01", "redmi note 13" to "2028-01",
        "redmi note 13 5g" to "2027-09", "redmi 13" to "2028-06", "redmi 12" to "2027-06",
        "redmi 12 5g" to "2027-12", "redmi 15" to "2029-10", "redmi 15 5g" to "2029-08"
    )
    private val eol = setOf("mi 1", "mi 2", "mi 3", "mi 4", "mi 5", "mi 5s", "mi 6", "mi 8",
        "mi 8 lite", "mi 8 se", "mi 8 pro", "mi 9", "mi 9 lite", "mi 9 se", "mi 9t pro",
        "mi 10t pro", "mi note 2", "mi note 3", "mi mix 2", "mi max 2", "mi max 3", "mi a1",
        "mi a2", "mi a2 lite", "mi a3 (android one)")
    // Xiaomi historically titles Mi MIX 2 as MIX 2 in its EOL list.
    private val eolAliases = mapOf("mix 2" to "mi mix 2")

    fun support(group: DirectoryGroup, asOf: YearMonth = YearMonth.now()): SupportEvidence {
        if (!group.phone) return SupportEvidence(SupportState.UNKNOWN, null, null, null)
        val model = normalize(group.name)
        val canonical = eolAliases[model] ?: model
        if (canonical in eol) return SupportEvidence(SupportState.EOL, null, EOL_URL, CHECKED)
        val date = active[model]
        if (date != null) {
            val state = if (asOf.isBefore(YearMonth.parse(date))) SupportState.ACTIVE else SupportState.UNKNOWN
            return SupportEvidence(state, date, SUPPORT_URL, CHECKED)
        }
        return SupportEvidence(SupportState.UNKNOWN, null, null, null)
    }

    private fun make(slug: String, title: String, phone: Boolean = false, description: String? = null) =
        DirectoryGroup("local/$slug", slug, title, phone, null, description)
    private fun device(name: String) = make("device-" + normalize(name).replace(Regex("[^a-z0-9]+"), "-").trim('-'), name, true,
        "A device discussion room in the offline catalog. A live server room may not exist yet.")
    private fun android(version: Int) = make("android-$version", "Android $version", description = "Discuss Android $version features, compatibility, apps and security. Device-specific eligibility varies.")
    private fun hyper(version: Int) = make("hyperos-$version", if (version == 4) "HyperOS 4 · phased rollout / beta" else "HyperOS $version",
        description = "Discuss HyperOS $version builds and experiences. This topic is not an update eligibility promise.")
    private val featured: List<DirectoryGroup> = (
        bundledGroups + listOf(
            device("Xiaomi 13T Pro"), device("Xiaomi 13T"), device("Xiaomi 17 Ultra"),
            device("Redmi Note 14 Pro"), device("Redmi Note 14 Pro 5G"), device("Redmi Note 14"),
            device("Redmi Note 14 5G"), device("Redmi Note 13"), device("Redmi Note 13 5G"),
            device("Redmi 13"), device("Redmi 12"), device("Redmi 12 5G"),
            device("Redmi 15"), device("Redmi 15 5G"),
            device("Mi 1"), device("Mi 2"), device("Mi 3"), device("Mi 4"), device("Mi 5"), device("Mi 5s"),
            device("Mi 6"), device("Mi 8"), device("Mi 8 Lite"), device("Mi 8 SE"), device("Mi 8 Pro"),
            device("Mi 9"), device("Mi 9 Lite"), device("Mi 9 SE"), device("Mi 9T Pro"), device("Mi 10T Pro"),
            device("Mi Note 2"), device("Mi Note 3"), device("Mi MIX 2"), device("Mi Max 2"), device("Mi Max 3"),
            device("Mi A1"), device("Mi A2"), device("Mi A2 Lite"), device("Mi A3 (Android One)"),
            make("miui-legacy", "MIUI legacy", description = "Older MIUI releases and device-specific experiences."),
            make("photography", "Photography & camera"), make("battery-health", "Battery & charging"),
            make("performance", "Performance"), make("security-privacy", "Security & privacy"),
            make("accessibility", "Accessibility"), make("developer-tools", "Developer tools"),
            make("feature-requests", "Feature requests"), make("app-updates", "Apps & updates")
        ) + (17 downTo 8).map(::android) + (4 downTo 1).map(::hyper)
    ).distinctBy { it.id }

    // Compare the original two lists. Newly added aliases must not influence later matches.
    private class Identity(row: DirectoryGroup) {
        val phone = row.phone
        val code = if (phone) row.codename?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } else null
        val slug = normalize(row.slug)
        val name = normalize(row.name)
        val aliases = row.aliases.mapTo(hashSetOf(), ::normalize)

        fun matches(other: Identity): Boolean {
            if (phone != other.phone) return false
            if (code != null && other.code != null) return code == other.code
            if ((slug.isNotEmpty() && slug == other.slug) || (name.isNotEmpty() && name == other.name)) return true
            return phone && (name.isNotEmpty() && name in other.aliases ||
                other.name.isNotEmpty() && other.name in aliases)
        }
    }

    private fun combine(existing: List<DirectoryGroup>, additions: List<DirectoryGroup>): List<DirectoryGroup> {
        val result = existing.distinctBy { it.id }.toMutableList()
        val original = result.map(::Identity)
        val incoming = additions.map(::Identity)
        val byCode = original.indices.filter { original[it].code != null }.groupBy { original[it].code }
        for ((position, candidate) in additions.withIndex()) {
            val key = incoming[position]
            val exact = key.code?.let { byCode[it] }.orEmpty()
            val index = when {
                // Hardware evidence takes precedence over a title-only match, in either server order.
                exact.isNotEmpty() -> exact.singleOrNull()
                !key.phone -> original.indexOfFirst(key::matches).takeIf { it >= 0 }
                // A name or slug may refer to several devices or several server rooms.
                // Only enrich a room if the match is unique in both directions.
                else -> original.indices.singleOrNull { key.matches(original[it]) }?.takeIf { target ->
                    incoming.count(original[target]::matches) == 1
                }
            }
            if (index == null) result += candidate
            else {
                val old = result[index]
                // Local hints enrich search but cannot replace a confirmed server's ID, slug or name.
                result[index] = old.copy(
                    codename = if (old.id.startsWith("local/")) old.codename ?: candidate.codename else old.codename,
                    aliases = (old.aliases + candidate.aliases + listOfNotNull(candidate.codename)).distinctBy(::normalize)
                )
            }
        }
        return result
    }
    val curated: List<DirectoryGroup> = combine(featured, CommunityDeviceRegistry.groups)
    /** Preserve verified server IDs. Add unmatched local catalog entries, never synthesize a server ID. */
    fun merge(live: List<DirectoryGroup>): List<DirectoryGroup> = combine(live, curated)

    fun brandMatches(group: DirectoryGroup, brand: String): Boolean {
        if (brand == "All") return true
        if (!group.phone) return false
        val terms = (listOf(group.name) + group.aliases).map(::normalize)
        val wanted = normalize(brand)
        return terms.any { model -> model.startsWith("$wanted ") ||
            (wanted == "xiaomi" && (model.startsWith("mi ") || model.startsWith("mix "))) }
    }

    fun section(group: DirectoryGroup, asOf: YearMonth = YearMonth.now()): HubSection {
        if (group.phone) return when (support(group, asOf).state) {
            SupportState.ACTIVE -> HubSection.ACTIVE
            SupportState.EOL -> HubSection.EOL
            SupportState.UNKNOWN -> HubSection.UNKNOWN
        }
        val name = normalize(group.name)
        val slug = normalize(group.slug)
        return when {
            name.startsWith("android ") || slug.startsWith("android-") -> HubSection.ANDROID
            name.startsWith("hyperos") || name.startsWith("miui") || slug.startsWith("hyperos-") || slug.startsWith("miui-") -> HubSection.HYPEROS
            else -> HubSection.TOPICS
        }
    }
    fun filter(rows: List<DirectoryGroup>, selection: HubSection, query: String, saved: Set<String>, ownCode: String,
               asOf: YearMonth = YearMonth.now()): List<DirectoryGroup> = rows
        .filter { it.matches(query) && when (selection) {
            HubSection.ALL -> true
            HubSection.SAVED -> it.id in saved
            else -> section(it, asOf) == selection
        } }
        .sortedWith(compareByDescending<DirectoryGroup> {
            ownCode.isNotBlank() && it.phone && it.codename.equals(ownCode, ignoreCase = true)
        }.thenBy { it.id.startsWith("local/") }.thenBy { normalize(it.name) })

    // User-proposed communities must not impersonate built-in device/version namespaces.
    fun validateProposal(slug: String, name: String, description: String): Boolean =
        slug.matches(Regex("[a-z0-9_-]{2,32}")) && !slug.startsWith("device-") &&
            !slug.startsWith("android-") && !slug.startsWith("hyperos-") && !slug.startsWith("miui-") &&
            curated.none { it.slug == slug } && name.trim().length in 2..60 && description.length <= 1000
}
