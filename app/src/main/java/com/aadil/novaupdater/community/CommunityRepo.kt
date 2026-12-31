package com.aadil.novaupdater.community

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/** Only known plain-text tags can enter a PostgREST filter. */
internal fun flairFilter(value: String?): String? {
    require(value == null || value in FLAIRS) { "Unknown post flair" }
    return value
}

enum class Sort(val label: String) { HOT("Hot"), NEW("New"), TOP_WEEK("Top week"), TOP_ALL("Top all time") }

/** Where a list of posts comes from. */
sealed class Feed {
    data object Home : Feed()            // communities you joined
    data object Popular : Feed()         // every community
    data class InCommunity(val id: Long) : Feed()
    data class ByUser(val userId: String) : Feed()
    data object Saved : Feed()
    data class Search(val text: String, val communityId: Long? = null) : Feed()
    data class ForBuild(val communityId: Long, val build: String) : Feed()
}

/** Everything the Communities screens ask the backend for. */
object CommunityRepo {

    private const val FEED_SELECT = "*"
    const val PAGE = 25

    // ----- Sign-in -----

    suspend fun sendEmailCode(email: String) {
        Supa.authPost("otp", JSONObject().put("email", email.trim()).put("create_user", true))
    }

    suspend fun verifyEmailCode(email: String, code: String) {
        val res = Supa.authPost("verify", JSONObject().put("type", "email").put("email", email.trim()).put("token", code.trim()))
        Supa.saveSession(JSONObject(res))
    }

    suspend fun sendPhoneCode(phone: String) {
        Supa.authPost("otp", JSONObject().put("phone", phone.trim()).put("create_user", true))
    }

    suspend fun verifyPhoneCode(phone: String, code: String) {
        val res = Supa.authPost("verify", JSONObject().put("type", "sms").put("phone", phone.trim()).put("token", code.trim()))
        Supa.saveSession(JSONObject(res))
    }

    /** Google: the ID token comes from Android's Credential Manager (see GoogleSignIn.kt). */
    suspend fun signInWithGoogleToken(idToken: String, rawNonce: String) {
        val res = Supa.authPost("token?grant_type=id_token",
            JSONObject().put("provider", "google").put("id_token", idToken).put("nonce", rawNonce))
        Supa.saveSession(JSONObject(res))
    }

    /** Username only: an account that lives on this phone until you add an email to it. */
    suspend fun signInAnonymously() {
        val res = Supa.authPost("signup", JSONObject().put("data", JSONObject()))
        Supa.saveSession(JSONObject(res))
    }

    /** Adds an email to a username-only account (Supabase emails a code to confirm it). */
    suspend fun addEmailToAccount(email: String) {
        Supa.authPut("user", JSONObject().put("email", email.trim()))
    }

    suspend fun verifyEmailChange(email: String, code: String) {
        val res = Supa.authPost("verify", JSONObject().put("type", "email_change").put("email", email.trim()).put("token", code.trim()))
        runCatching { Supa.saveSession(JSONObject(res)) }
    }

    // Browser sign-in (Apple, and Google on phones without Google services), with PKCE.
    private var pkceVerifier: String? = null

    fun browserSignInUrl(provider: String, redirect: String): String {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        pkceVerifier = verifier
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
        return "${Supa.url}/auth/v1/authorize?provider=$provider&redirect_to=${Supa.enc(redirect)}" +
            "&code_challenge=$challenge&code_challenge_method=s256"
    }

    suspend fun finishBrowserSignIn(code: String) {
        val verifier = pkceVerifier ?: throw Supa.ApiError(0, "Start the sign-in again from the app")
        val res = Supa.authPost("token?grant_type=pkce", JSONObject().put("auth_code", code).put("code_verifier", verifier))
        pkceVerifier = null
        Supa.saveSession(JSONObject(res))
    }

    // ----- Profiles -----

    suspend fun myProfile(): Profile? {
        val s = Supa.session ?: return null
        val a = Supa.select("profiles", "id=eq.${s.userId}&select=$MY_PROFILE_FIELDS")
        return if (a.length() == 0) null else parseProfile(a.getJSONObject(0))
    }

    suspend fun profileByName(username: String): Profile? {
        val a = Supa.select("profiles", "username=eq.${Supa.enc(username)}&select=$PUBLIC_PROFILE_FIELDS")
        return if (a.length() == 0) null else parseProfile(a.getJSONObject(0))
    }

    suspend fun usernameAvailable(name: String): Boolean =
        Supa.rpc("username_available", JSONObject().put("p_username", name)).trim() == "true"

    suspend fun createProfile(username: String, codename: String?, deviceName: String?) {
        val s = Supa.session ?: throw Supa.ApiError(401, "Please sign in first")
        val row = JSONObject().put("id", s.userId).put("username", username)
        if (codename != null) row.put("device_codename", codename)
        if (deviceName != null) row.put("device_name", deviceName.take(60))
        Supa.insert("profiles", row, returning = false)
    }

    suspend fun updateProfile(displayName: String, bio: String, codename: String?, deviceName: String?) {
        Supa.rpc("update_profile", JSONObject().put("p_display_name", displayName).put("p_bio", bio)
            .put("p_device_codename", codename ?: JSONObject.NULL).put("p_device_name", deviceName ?: JSONObject.NULL))
    }

    suspend fun acceptRules() { Supa.rpc("accept_rules") }

    // ----- Communities -----

    suspend fun communities(search: String? = null): List<Community> {
        val q = StringBuilder("select=id,slug,kind,name,codename,description&order=name.asc,id.asc&limit=200")
        if (!search.isNullOrBlank()) {
            val t = Supa.enc("*${search.trim().replace(",", " ")}*")
            q.append("&or=(name.ilike.$t,codename.ilike.$t,slug.ilike.$t)")
        }
        val result = linkedMapOf<Long, Community>()
        for (offset in 0 until 2000 step 200) {
            val page = parseCommunities(Supa.select("communities", "$q&offset=$offset"))
            page.forEach { result[it.id] = it }
            if (page.size < 200) break
        }
        return result.values.toList()
    }

    suspend fun community(id: Long): Community? =
        parseCommunities(Supa.select("communities", "id=eq.$id&select=*")).firstOrNull()

    suspend fun communityBySlug(slug: String): Community? =
        parseCommunities(Supa.select("communities", "slug=eq.${Supa.enc(slug)}&select=*")).firstOrNull()

    /** The community for this phone; made on first use if nobody has started it yet. */
    suspend fun deviceCommunity(codename: String, name: String): Community? {
        val existing = parseCommunities(Supa.select("communities", "codename=eq.${Supa.enc(codename.lowercase())}&select=*")).firstOrNull()
        if (existing != null || Supa.session == null) return existing
        val value = Supa.rpc("ensure_device_community", JSONObject().put("p_codename", codename).put("p_name", name))
        return community(requireCommunityId(value.trim()))
    }

    suspend fun memberships(): Map<Long, Membership> {
        val s = Supa.session ?: return emptyMap()
        val a = Supa.select("community_members", "user_id=eq.${s.userId}&select=community_id,role,notify")
        return parseMemberships(a)
    }

    suspend fun join(communityId: Long, notify: Boolean = false) {
        val s = Supa.session ?: throw Supa.ApiError(401, "Please sign in first")
        submitMembership(communityId, s.userId, notify) { path, body, preference ->
            Supa.call("POST", path, body, prefer = preference)
        }
    }

    suspend fun leave(communityId: Long) {
        val s = Supa.session ?: return
        Supa.delete("community_members", "community_id=eq.$communityId&user_id=eq.${s.userId}")
    }

    suspend fun setBell(communityId: Long, on: Boolean) {
        Supa.rpc("set_community_bell", JSONObject().put("p_community", communityId).put("p_on", on))
    }

    suspend fun moderators(communityId: Long): List<String> {
        val a = Supa.select("community_members", "community_id=eq.$communityId&role=eq.moderator&select=profiles(username)")
        return (0 until a.length()).mapNotNull { a.getJSONObject(it).optJSONObject("profiles")?.optString("username") }
    }

    // ----- Posts -----

    suspend fun posts(feed: Feed, sort: Sort, offset: Int = 0, joined: Collection<Long> = emptyList(), flair: String? = null): List<Post> {
        val q = StringBuilder("select=$FEED_SELECT&limit=$PAGE&offset=$offset")
        flairFilter(flair)?.let { q.append("&flair=eq.${Supa.enc(it)}") }
        when (feed) {
            Feed.Home -> {
                if (joined.isEmpty()) return emptyList()
                q.append("&community_id=in.(${joined.joinToString(",")})")
            }
            Feed.Popular -> Unit
            is Feed.InCommunity -> q.append("&community_id=eq.${feed.id}")
            is Feed.ByUser -> q.append("&author_id=eq.${feed.userId}")
            Feed.Saved -> q.append("&saved=is.true")
            is Feed.Search -> {
                val t = Supa.enc("*${feed.text.trim().replace(",", " ")}*")
                q.append("&or=(title.ilike.$t,body.ilike.$t,build.ilike.$t)")
                feed.communityId?.let { q.append("&community_id=eq.$it") }
            }
            is Feed.ForBuild -> q.append("&community_id=eq.${feed.communityId}&build=eq.${Supa.enc(feed.build)}")
        }
        val pinnedFirst = feed is Feed.InCommunity
        when (sort) {
            Sort.HOT -> q.append(if (pinnedFirst) "&order=pinned.desc,hot.desc,id.desc" else "&order=hot.desc,id.desc")
            Sort.NEW -> q.append(if (pinnedFirst) "&order=pinned.desc,created_at.desc,id.desc" else "&order=created_at.desc,id.desc")
            Sort.TOP_WEEK -> {
                val since = java.time.OffsetDateTime.now().minusDays(7).toString()
                q.append("&created_at=gte.${Supa.enc(since)}&order=score.desc,id.desc")
            }
            Sort.TOP_ALL -> q.append("&order=score.desc")
        }
        return parsePosts(Supa.select("post_feed", q.toString()))
    }

    suspend fun post(id: Long): Post? = parsePosts(Supa.select("post_feed", "id=eq.$id&select=*")).firstOrNull()

    suspend fun createPost(
        context: Context,
        communityId: Long,
        kind: String,
        flair: String?,
        title: String,
        body: String,
        build: String?,
        rating: Int?,
        images: List<Uri>,
        preparedImages: List<ByteArray> = emptyList(),
        onProgress: (String) -> Unit = {},
    ): Long {
        val s = Supa.session ?: throw Supa.ApiError(401, "Please sign in first")
        require(communityId > 0 && kind in setOf("post", "question", "update_review"))
        require(title.trim().length in 3..300 && body.trim().length <= 10000)
        require(flair == null || flair in FLAIRS)
        require(build.orEmpty().length <= 60 && images.size + preparedImages.size <= 4)
        require(RoomDraftCodec.valid(RoomDraft(images = preparedImages))) { "Invalid prepared draft image" }
        require(kind != "update_review" || (rating != null && rating in 1..5))
        val current = myProfile()
        require(current != null && current.id == s.userId && current.acceptedRules) { "Sign in and accept the community rules first" }
        fun sameAccount() = check(Supa.session?.userId == s.userId) { "Your account changed. Please reopen the composer." }
        sameAccount()
        // Validate and resize all selected attachments before any upload; no partially prepared image set.
        val prepared = preparedImages + images.mapIndexed { i, uri ->
            onProgress("Preparing picture ${i + 1} of ${images.size}")
            prepareImage(context, uri).also { require(it.size in 1..4_500_000) { "A prepared image is too large." } }
        }
        val paths = ArrayList<String>()
        prepared.forEachIndexed { i, jpeg ->
            sameAccount()
            onProgress("Uploading picture ${i + 1} of ${prepared.size}")
            val path = "${s.userId}/${UUID.randomUUID()}.jpg"
            Supa.upload(path, jpeg)
            paths += path
        }
        sameAccount()
        onProgress("Posting")
        val row = JSONObject()
            .put("community_id", communityId).put("author_id", s.userId).put("kind", kind)
            .put("title", title.trim()).put("body", body.trim()).put("image_paths", JSONArray(paths))
        if (flair != null) row.put("flair", flair)
        if (!build.isNullOrBlank()) row.put("build", build.trim())
        if (rating != null && kind == "update_review") row.put("rating", rating)
        val a = Supa.insert("posts", row)
        return a.getJSONObject(0).getLong("id")
    }

    suspend fun editPost(id: Long, title: String, body: String, flair: String?) {
        Supa.rpc("edit_post", JSONObject().put("p_post", id).put("p_title", title.trim()).put("p_body", body.trim())
            .put("p_flair", flair ?: JSONObject.NULL))
    }

    suspend fun deletePost(id: Long) = Supa.delete("posts", "id=eq.$id")

    suspend fun votePost(id: Long, value: Int) {
        val s = Supa.session ?: throw Supa.ApiError(401, "Please sign in to vote")
        if (value == 0) Supa.delete("post_votes", "post_id=eq.$id&user_id=eq.${s.userId}")
        else Supa.upsert("post_votes", JSONObject().put("post_id", id).put("user_id", s.userId).put("value", value), "post_id,user_id")
    }

    suspend fun setSaved(id: Long, saved: Boolean) {
        val s = Supa.session ?: throw Supa.ApiError(401, "Please sign in to save posts")
        if (saved) Supa.upsert("saved_posts", JSONObject().put("post_id", id).put("user_id", s.userId), "user_id,post_id")
        else Supa.delete("saved_posts", "post_id=eq.$id&user_id=eq.${s.userId}")
    }

    suspend fun buildRatings(codename: String): List<BuildRating> {
        val a = Supa.select("build_ratings", "codename=eq.${Supa.enc(codename)}&select=*&order=last_review.desc&limit=20")
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            BuildRating(o.getString("build"), o.optInt("reviews"), o.optDouble("avg_rating"))
        }
    }

    // ----- Comments -----

    suspend fun comments(postId: Long): List<Comment> =
        parseComments(Supa.select("comment_feed", "post_id=eq.$postId&select=*&order=created_at.asc&limit=1000"))

    suspend fun addComment(postId: Long, parentId: Long?, body: String) {
        val s = Supa.session ?: throw Supa.ApiError(401, "Please sign in to comment")
        val row = JSONObject().put("post_id", postId).put("author_id", s.userId).put("body", body.trim())
        if (parentId != null) row.put("parent_id", parentId)
        Supa.insert("comments", row, returning = false)
    }

    suspend fun editComment(id: Long, body: String) =
        Supa.rpc("edit_comment", JSONObject().put("p_comment", id).put("p_body", body.trim()))

    suspend fun deleteComment(id: Long) = Supa.delete("comments", "id=eq.$id")

    suspend fun voteComment(id: Long, value: Int) {
        val s = Supa.session ?: throw Supa.ApiError(401, "Please sign in to vote")
        if (value == 0) Supa.delete("comment_votes", "comment_id=eq.$id&user_id=eq.${s.userId}")
        else Supa.upsert("comment_votes", JSONObject().put("comment_id", id).put("user_id", s.userId).put("value", value), "comment_id,user_id")
    }

    // ----- People -----

    suspend fun isFollowing(userId: String): Boolean {
        val s = Supa.session ?: return false
        return Supa.select("follows", "follower_id=eq.${s.userId}&followee_id=eq.$userId&select=follower_id").length() > 0
    }

    suspend fun followerCount(userId: String): Int =
        Supa.select("follows", "followee_id=eq.$userId&select=follower_id&limit=1000").length()

    suspend fun setFollowing(userId: String, on: Boolean) {
        val s = Supa.session ?: throw Supa.ApiError(401, "Please sign in first")
        if (on) Supa.upsert("follows", JSONObject().put("follower_id", s.userId).put("followee_id", userId), "follower_id,followee_id")
        else Supa.delete("follows", "follower_id=eq.${s.userId}&followee_id=eq.$userId")
    }

    suspend fun block(userId: String) {
        val s = Supa.session ?: throw Supa.ApiError(401, "Please sign in first")
        Supa.upsert("blocks", JSONObject().put("blocker_id", s.userId).put("blocked_id", userId), "blocker_id,blocked_id")
    }

    suspend fun unblock(userId: String) {
        val s = Supa.session ?: return
        Supa.delete("blocks", "blocker_id=eq.${s.userId}&blocked_id=eq.$userId")
    }

    /** People you blocked: (id, username). */
    suspend fun blocked(): List<Pair<String, String>> {
        val s = Supa.session ?: return emptyList()
        val a = Supa.select("blocks", "blocker_id=eq.${s.userId}&select=blocked_id,profiles!blocks_blocked_id_fkey(username)")
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            o.getString("blocked_id") to (o.optJSONObject("profiles")?.optString("username") ?: "deleted")
        }
    }

    suspend fun report(targetType: String, targetId: String, reason: String, details: String) {
        val s = Supa.session ?: throw Supa.ApiError(401, "Please sign in to report")
        val row = JSONObject().put("reporter_id", s.userId).put("target_type", targetType).put("target_id", targetId).put("reason", reason)
        if (details.isNotBlank()) row.put("details", details.trim().take(1000))
        Supa.insert("reports", row, returning = false)
    }

    // ----- Inbox -----

    suspend fun notices(limit: Int = 50): List<Notice> =
        parseNotices(Supa.select("notification_feed", "select=*&order=created_at.desc&limit=$limit"))

    suspend fun unreadCount(): Int =
        Supa.select("notifications", "read=is.false&select=id&limit=100").length()

    suspend fun markAllRead() { Supa.rpc("mark_notifications_read", JSONObject().put("p_ids", JSONObject.NULL)) }

    // ----- Moderation -----

    suspend fun openReports(): List<Report> =
        parseReports(Supa.select("reports", "status=eq.open&select=*&order=created_at.asc&limit=200"))

    suspend fun commentById(id: Long): Comment? {
        val a = Supa.select("comments", "id=eq.$id&select=*,profiles(username,role)")
        if (a.length() == 0) return null
        val o = a.getJSONObject(0)
        val p = o.optJSONObject("profiles")
        return Comment(o.getLong("id"), o.getLong("post_id"), o.lng("parent_id"), o.optInt("depth"), o.optString("author_id"),
            p?.optString("username") ?: "deleted", p?.optString("role") ?: "user", o.optString("body"), o.optInt("score"),
            o.optBoolean("removed"), o.optString("created_at"), !o.isNull("edited_at"), 0)
    }

    suspend fun profileById(id: String): Profile? {
        val a = Supa.select("profiles", "id=eq.$id&select=$PUBLIC_PROFILE_FIELDS")
        return if (a.length() == 0) null else parseProfile(a.getJSONObject(0))
    }

    suspend fun modPost(id: Long, removed: Boolean? = null, locked: Boolean? = null, pinned: Boolean? = null, reason: String? = null) {
        Supa.rpc("mod_post", JSONObject().put("p_post", id)
            .put("p_removed", removed ?: JSONObject.NULL).put("p_locked", locked ?: JSONObject.NULL)
            .put("p_pinned", pinned ?: JSONObject.NULL).put("p_reason", reason ?: JSONObject.NULL))
    }

    suspend fun modComment(id: Long, removed: Boolean, reason: String?) {
        Supa.rpc("mod_comment", JSONObject().put("p_comment", id).put("p_removed", removed).put("p_reason", reason ?: JSONObject.NULL))
    }

    suspend fun dismiss(targetType: String, targetId: String) {
        Supa.rpc("mod_dismiss", JSONObject().put("p_type", targetType).put("p_target", targetId))
    }

    /** days null = permanent; communityId null = every community (admin only). */
    suspend fun ban(userId: String, communityId: Long?, days: Int?, reason: String) {
        Supa.rpc("mod_ban", JSONObject().put("p_user", userId).put("p_community", communityId ?: JSONObject.NULL)
            .put("p_days", days ?: JSONObject.NULL).put("p_reason", reason))
    }

    suspend fun setModerator(username: String, communityId: Long, on: Boolean) {
        Supa.rpc("admin_set_moderator", JSONObject().put("p_username", username).put("p_community", communityId).put("p_moderator", on))
    }

    suspend fun editCommunity(id: Long, description: String, rules: String) {
        Supa.rpc("mod_edit_community", JSONObject().put("p_community", id).put("p_description", description).put("p_rules", rules))
    }

    suspend fun createTopic(slug: String, name: String, description: String) {
        Supa.rpc("admin_create_topic", JSONObject().put("p_slug", slug).put("p_name", name).put("p_description", description))
    }

    suspend fun modLog(): List<String> {
        val a = Supa.select("mod_log", "select=action,target_type,reason,created_at,profiles(username),communities(name)&order=created_at.desc&limit=100")
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            val who = o.optJSONObject("profiles")?.optString("username") ?: "?"
            val where = o.optJSONObject("communities")?.optString("name") ?: "All communities"
            "${ago(o.optString("created_at"))} · $who · ${o.optString("action")} ${o.str("target_type") ?: ""} · $where" +
                (o.str("reason")?.let { " · $it" } ?: "")
        }
    }

    // ----- Account -----

    /** Deletes your pictures, then your account and everything you posted. */
    suspend fun deleteAccount() {
        runCatching { Supa.deleteMyImages() }
        Supa.rpc("delete_my_account")
        Supa.clearSession()
    }

    // ----- Pictures -----

    /** Shrinks a picture to at most 1600 px and re-saves it as JPEG, which also drops its location and other EXIF data. */
    suspend fun prepareImage(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.Default) {
        val bmp: Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1f, 1600f / maxOf(w, h))
            decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try {
            var quality = 85
            var out: ByteArray
            do {
                val bos = ByteArrayOutputStream()
                check(bmp.compress(Bitmap.CompressFormat.JPEG, quality, bos)) { "Couldn't prepare this image" }
                out = bos.toByteArray()
                quality -= 10
            } while (out.size > 4_500_000 && quality > 40)
            require(out.size in 1..4_500_000) { "Couldn't reduce the image to the upload size limit" }
            out
        } finally { bmp.recycle() }
    }

    fun decode(bytes: ByteArray): Bitmap? = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
}
