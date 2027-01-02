package com.aadil.novaupdater.community

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.OffsetDateTime

data class Community(
    val id: Long,
    val slug: String,
    val kind: String,
    val name: String,
    val codename: String?,
    val description: String?,
    val rules: String?,
    val members: Int?,
    val posts: Int?,
) {
    val isDevice get() = kind == "device" || kind == "phone"
}

data class Membership(val communityId: Long, val role: String, val notify: Boolean) {
    val isMod get() = role == "moderator"
}

data class Profile(
    val id: String,
    val username: String,
    val displayName: String?,
    val bio: String?,
    val deviceCodename: String?,
    val deviceName: String?,
    val role: String,
    val karma: Int,
    val acceptedRules: Boolean,
    val bannedUntil: String?,
    val createdAt: String,
) {
    val isAdmin get() = role == "admin"
}

data class Post(
    val id: Long,
    val communityId: Long,
    val communitySlug: String,
    val communityName: String,
    val authorId: String,
    val author: String,
    val authorDevice: String?,
    val authorRole: String,
    val kind: String,
    val flair: String?,
    val title: String,
    val body: String,
    val build: String?,
    val rating: Int?,
    val images: List<String>,
    val score: Int,
    val comments: Int,
    val removed: Boolean,
    val removedReason: String?,
    val locked: Boolean,
    val pinned: Boolean,
    val createdAt: String,
    val edited: Boolean,
    val myVote: Int,
    val saved: Boolean,
)

data class Comment(
    val id: Long,
    val postId: Long,
    val parentId: Long?,
    val depth: Int,
    val authorId: String,
    val author: String,
    val authorRole: String,
    val body: String,
    val score: Int,
    val removed: Boolean,
    val createdAt: String,
    val edited: Boolean,
    val myVote: Int,
)

data class Notice(
    val id: Long,
    val kind: String,
    val read: Boolean,
    val createdAt: String,
    val message: String?,
    val postId: Long?,
    val actor: String?,
    val postTitle: String?,
    val communityName: String?,
) {
    val text: String
        get() = when (kind) {
            "reply_post" -> "${actor ?: "Someone"} commented on your post \"${postTitle ?: ""}\""
            "reply_comment" -> "${actor ?: "Someone"} replied to your comment on \"${postTitle ?: ""}\""
            "new_post" -> "New post in ${communityName ?: "a community"}: ${postTitle ?: ""}"
            "follow" -> "${actor ?: "Someone"} started following you"
            "mod" -> message ?: "A moderator acted on your post"
            else -> message ?: "Something new"
        }
}

data class Report(
    val id: Long,
    val targetType: String,
    val targetId: String,
    val communityId: Long?,
    val reason: String,
    val details: String?,
    val status: String,
    val createdAt: String,
)

data class BuildRating(val build: String, val reviews: Int, val average: Double)

/** Reasons a person can pick when reporting; the keys match the database. */
val REPORT_REASONS = listOf(
    "spam" to "Spam or advertising",
    "harassment" to "Harassment or bullying",
    "hate" to "Hate speech",
    "sexual" to "Sexual content",
    "violence" to "Violence or threats",
    "self_harm" to "Self-harm or suicide",
    "illegal" to "Illegal activity",
    "malware" to "Harmful file or link (malware, scam)",
    "misinformation" to "False or dangerous advice (could brick a phone)",
    "personal_info" to "Someone's private information",
    "other" to "Something else",
)

val FLAIRS = listOf("Discussion", "Question", "Bug", "Update", "Battery", "Camera", "Performance", "Tip", "Customisation", "Showcase", "News")

internal fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k).ifBlank { null }
internal fun JSONObject.lng(k: String): Long? = if (isNull(k) || !has(k)) null else optLong(k)

private fun <T> JSONArray.mapObj(f: (JSONObject) -> T): List<T> = (0 until length()).map { f(getJSONObject(it)) }

private const val INVALID_GROUP = "Cannot confirm the community ID. Refresh the directory."

// The numeric contract uses a positive bigint. Do not round through a floating-point
// value, coerce signed or zero-padded strings, or map an opaque ID to a numeric one.
internal fun numericCommunityId(value: Any?): Long? {
    if (value !is Int && value !is Long && value !is String) return null
    val text = value.toString()
    if (text.length !in 1..19) return null
    return text.toLongOrNull()?.takeIf { it > 0 && it.toString() == text }
}

internal fun requireCommunityId(value: Any?): Long =
    requireNotNull(numericCommunityId(value)) { INVALID_GROUP }

internal fun parseMemberships(rows: JSONArray): Map<Long, Membership> {
    val members = mutableMapOf<Long, Membership>()
    for (i in 0 until rows.length()) {
        val row = rows.getJSONObject(i)
        val id = requireCommunityId(row.opt("community_id"))
        require(id !in members) { INVALID_GROUP }
        members[id] = Membership(id, row.getString("role"), row.optBoolean("notify"))
    }
    return members
}

fun parseCommunities(a: JSONArray) = a.mapObj {
    val kind = it.getString("kind")
    require(kind == "device" || kind == "topic") { INVALID_GROUP }
    Community(
        requireCommunityId(it.opt("id")), it.getString("slug"), kind, it.getString("name"),
        it.str("codename"), it.str("description"), it.str("rules"), it.str("member_count")?.toIntOrNull(), it.str("post_count")?.toIntOrNull(),
    )
}.also { rows -> require(rows.distinctBy { it.id }.size == rows.size) { INVALID_GROUP } }

fun parseProfile(o: JSONObject) = Profile(
    o.getString("id"), o.getString("username"), o.str("display_name"), o.str("bio"), o.str("device_codename"),
    o.str("device_name"), o.optString("role", "user"), o.optInt("karma"), o.str("accepted_rules_at") != null,
    o.str("banned_until"), o.optString("created_at"),
)

fun parsePosts(a: JSONArray) = a.mapObj { o ->
    val imgs = o.optJSONArray("image_paths")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } } ?: emptyList()
    Post(
        id = o.getLong("id"), communityId = o.getLong("community_id"), communitySlug = o.optString("community_slug"),
        communityName = o.optString("community_name"), authorId = o.optString("author_id"),
        author = o.optString("author_username", "deleted"), authorDevice = o.str("author_device"),
        authorRole = o.optString("author_role", "user"), kind = o.optString("kind", "post"), flair = o.str("flair"),
        title = o.optString("title"), body = o.optString("body"), build = o.str("build"),
        rating = if (o.isNull("rating")) null else o.optInt("rating"), images = imgs, score = o.optInt("score"),
        comments = o.optInt("comment_count"), removed = o.optBoolean("removed"), removedReason = o.str("removed_reason"),
        locked = o.optBoolean("locked"), pinned = o.optBoolean("pinned"), createdAt = o.optString("created_at"),
        edited = !o.isNull("edited_at"), myVote = if (o.isNull("my_vote")) 0 else o.optInt("my_vote"),
        saved = o.optBoolean("saved"),
    )
}

fun parseComments(a: JSONArray) = a.mapObj { o ->
    Comment(
        o.getLong("id"), o.getLong("post_id"), o.lng("parent_id"), o.optInt("depth"), o.optString("author_id"),
        o.optString("author_username", "deleted"), o.optString("author_role", "user"), o.optString("body"),
        o.optInt("score"), o.optBoolean("removed"), o.optString("created_at"), !o.isNull("edited_at"),
        if (o.isNull("my_vote")) 0 else o.optInt("my_vote"),
    )
}

fun parseNotices(a: JSONArray) = a.mapObj { o ->
    Notice(
        o.getLong("id"), o.getString("kind"), o.optBoolean("read"), o.optString("created_at"), o.str("message"),
        o.lng("post_id"), o.str("actor_username"), o.str("post_title"), o.str("community_name"),
    )
}

fun parseReports(a: JSONArray) = a.mapObj { o ->
    Report(
        o.getLong("id"), o.getString("target_type"), o.getString("target_id"), o.lng("community_id"),
        o.getString("reason"), o.str("details"), o.getString("status"), o.optString("created_at"),
    )
}

/** Puts comments in thread order: each reply right under the comment it answers. */
fun threadOrder(all: List<Comment>, newestFirst: Boolean): List<Comment> {
    val byParent = all.groupBy { it.parentId }
    val known = all.map { it.id }.toSet()
    val out = ArrayList<Comment>(all.size)
    fun sortLevel(list: List<Comment>) =
        if (newestFirst) list.sortedByDescending { it.createdAt } else list.sortedWith(compareByDescending<Comment> { it.score }.thenBy { it.createdAt })
    fun walk(c: Comment) {
        out += c
        sortLevel(byParent[c.id].orEmpty()).forEach { walk(it) }
    }
    // Top level, plus replies whose parent was deleted.
    sortLevel(all.filter { it.parentId == null || it.parentId !in known }).forEach { walk(it) }
    return out
}

/** "5m", "3h", "2d" style age. */
fun ago(iso: String): String = runCatching {
    val d = Duration.between(OffsetDateTime.parse(iso), OffsetDateTime.now())
    when {
        d.toMinutes() < 1 -> "now"
        d.toMinutes() < 60 -> "${d.toMinutes()}m"
        d.toHours() < 24 -> "${d.toHours()}h"
        d.toDays() < 30 -> "${d.toDays()}d"
        d.toDays() < 365 -> "${d.toDays() / 30}mo"
        else -> "${d.toDays() / 365}y"
    }
}.getOrDefault("")
