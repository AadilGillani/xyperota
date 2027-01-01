package com.aadil.novaupdater.community

import kotlinx.coroutines.CancellationException
import org.json.JSONArray

/** Read the public fields both deployments support. Never synthesize numeric IDs for UUID groups. */
internal const val DIRECTORY_QUERY =
    "select=id,slug,kind,name,codename,description&order=name.asc,id.asc&limit=200"
internal const val PUBLIC_PROFILE_FIELDS =
    "id,username,display_name,bio,device_codename,device_name,role,karma,created_at"
internal const val MY_PROFILE_FIELDS = "$PUBLIC_PROFILE_FIELDS,accepted_rules_at,banned_until"

internal data class DirectoryGroup(
    val id: String,
    val slug: String,
    val name: String,
    val phone: Boolean,
    val codename: String?,
    val description: String?,
    val aliases: List<String> = emptyList(),
) {
    fun matches(text: String): Boolean = text.isBlank() || text.trim().split(Regex("\\s+")).all { term ->
        (listOfNotNull(name, codename, slug) + aliases).any { it.contains(term, ignoreCase = true) }
    }
}

internal sealed interface Directory {
    data object Loading : Directory
    data object Standard : Directory
    enum class AccountAction { SIGN_IN, SIGN_OUT, NONE }

    data class Browse(val rows: List<DirectoryGroup>, val failure: Failure? = null) : Directory {
        // A denied directory read doesn't establish whether login will succeed.
        // Offer the existing account screen only. This never enables membership or posting.
        fun accountAction(signedIn: Boolean, googleConfigured: Boolean): AccountAction = when {
            signedIn -> AccountAction.SIGN_OUT
            googleConfigured && failure != Failure.UNAVAILABLE -> AccountAction.SIGN_IN
            else -> AccountAction.NONE
        }
    }

    enum class Failure { ACCESS, UNAVAILABLE }
}

internal fun parseDirectory(data: JSONArray): Directory {
    val rows = (0 until data.length()).map { index ->
        val o = data.getJSONObject(index)
        val raw = o.get("id")
        require(raw is String || raw is Int || raw is Long)
        val id = raw.toString()
        require(id.isNotBlank())
        val kind = o.getString("kind")
        require(kind in setOf("topic", "phone", "device"))
        DirectoryGroup(id, o.getString("slug"), o.getString("name"), kind != "topic",
            o.str("codename"), o.str("description"))
    }
    require(rows.distinctBy { it.id }.size == rows.size)
    // Only the numeric contract supports the legacy membership, rules and moderation calls.
    if (rows.isNotEmpty() && rows.all { numericCommunityId(it.id) != null } &&
        (0 until data.length()).none { data.getJSONObject(it).getString("kind") == "phone" }) {
        return Directory.Standard
    }
    return Directory.Browse(rows)
}

/** Bounded page reads, no writes and no guessed IDs. Backend denial never invents rows. */
internal suspend fun readDirectoryPages(read: suspend (Int) -> JSONArray): JSONArray {
    val all = JSONArray()
    for (offset in 0 until 2000 step 200) {
        val page = read(offset)
        require(page.length() <= 200)
        for (i in 0 until page.length()) all.put(page.getJSONObject(i))
        if (page.length() < 200) break
    }
    return all
}

internal suspend fun loadDirectory(
    read: suspend () -> JSONArray = { readDirectoryPages { offset -> Supa.select("communities", "$DIRECTORY_QUERY&offset=$offset") } },
): Directory = try {
    parseDirectory(read())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    // A structured refresh rejection can also arrive with 400. An ordinary
    // schema error or a throttle is not evidence that a guest needs to sign in.
    val denied = e is Supa.ApiError && (e.status == 401 || e.status == 403 || e.endsSession())
    Directory.Browse(bundledGroups, if (denied) Directory.Failure.ACCESS else Directory.Failure.UNAVAILABLE)
}

/** Called only after reading memberships. Record success or a prior membership, never a failed join. */
internal suspend fun rememberPhoneMembership(
    done: Boolean,
    joined: Boolean,
    join: suspend () -> Unit,
    remember: () -> Unit,
) {
    if (done) return
    if (!joined) join()
    remember()
}

// Public directory from backend/supabase/schema.sql. Fallback entries have no server ID or actions.
internal val bundledGroups = listOf(
    DirectoryGroup("local/hyperos", "hyperos", "HyperOS", false, null, null),
    DirectoryGroup("local/help", "help", "Help desk", false, null, null),
    DirectoryGroup("local/updates", "updates", "Update news", false, null, null),
    DirectoryGroup("local/customisation", "customisation", "Themes and customisation", false, null, null),
    DirectoryGroup("local/turbo-enhancer", "turbo-enhancer", "XyperOTA app", false, null, null),
    DirectoryGroup("local/rothko", "rothko", "Xiaomi 14T Pro", true, "rothko", null),
    DirectoryGroup("local/degas", "degas", "Xiaomi 14T", true, "degas", null),
    DirectoryGroup("local/goya", "goya", "Xiaomi 15T", true, "goya", null),
    DirectoryGroup("local/dada", "dada", "Xiaomi 15", true, "dada", null),
    DirectoryGroup("local/xuanyuan", "xuanyuan", "Xiaomi 15 Ultra", true, "xuanyuan", null),
    DirectoryGroup("local/warhol", "warhol", "Xiaomi 17T Pro", true, "warhol", null),
    DirectoryGroup("local/chagall", "chagall", "Xiaomi 17T", true, "chagall", null),
    DirectoryGroup("local/miro", "miro", "POCO F7 Ultra", true, "miro", null),
    DirectoryGroup("local/zorn", "zorn", "POCO F7 Pro", true, "zorn", null),
    DirectoryGroup("local/rodin", "rodin", "POCO X7 Pro", true, "rodin", null),
    DirectoryGroup("local/peridot", "peridot", "POCO F6", true, "peridot", null),
    DirectoryGroup("local/amethyst", "amethyst", "Redmi Note 14 Pro+ 5G", true, "amethyst", null),
    DirectoryGroup("local/emerald", "emerald", "Redmi Note 13 Pro", true, "emerald", null),
).sortedBy { it.name.lowercase() }
