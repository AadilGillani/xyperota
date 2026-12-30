package com.aadil.novaupdater.community

import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import java.util.UUID

/** UUID writes are opt-in through a server-advertised reviewed contract. Absence means local draft only. */
internal object UuidRoomPublisher {
    private val uuid = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
    fun confirmedRoom(directory: Directory, id: String): Boolean =
        directory is Directory.Browse && directory.failure == null && uuid.matches(id) &&
            directory.rows.count { it.id == id } == 1 && !id.startsWith("local/")

    fun parseCapability(response: String, id: String): Boolean = runCatching {
        if (!uuid.matches(id)) return@runCatching false
        val o = JSONObject(response)
        o.get("version") == 1 && o.get("room") == id && o.get("can_post") == true && o.get("images") == true
    }.getOrDefault(false)

    fun validPublish(draft: RoomDraft): Boolean = RoomDraftCodec.valid(draft) && draft.title.trim().length in 3..300

    fun parseReceipt(response: String, room: String): String? = runCatching {
        val o = JSONObject(response)
        if (o.get("published") != true || o.get("room") != room) return@runCatching null
        val id = o.getString("post_id")
        if (uuid.matches(id) || numericCommunityId(id) != null) id else null
    }.getOrNull()

    internal suspend fun available(directory: Directory, id: String): Boolean {
        if (!confirmedRoom(directory, id) || Supa.session == null) return false
        return try {
            parseCapability(Supa.rpc("xyper_uuid_room_capability", JSONObject().put("p_room", id)), id)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { false }
    }

    /** Explicit user action only; verified server contract must exist and return a receipt. */
    suspend fun publish(directory: Directory, id: String, draft: RoomDraft, progress: (String) -> Unit = {}): String {
        val user = Supa.session?.userId ?: error("Sign in to publish")
        require(validPublish(draft)) { "A title of at least 3 characters and valid images are required." }
        require(available(directory, id)) { "The room has no verified publishing path. Keep the private draft." }
        fun sameUser() = check(Supa.session?.userId == user) { "Account changed. Keep the private draft." }
        val paths = ArrayList<String>()
        draft.images.forEachIndexed { i, bytes ->
            sameUser()
            progress("Uploading picture ${i + 1} of ${draft.images.size}")
            val path = "$user/${UUID.randomUUID()}.jpg"
            Supa.upload(path, bytes)
            paths += path
        }
        sameUser()
        progress("Publishing")
        val payload = JSONObject().put("p_room", id).put("p_title", draft.title.trim())
            .put("p_body", draft.body.trim()).put("p_paths", JSONArray(paths))
        val result = Supa.rpc("xyper_uuid_publish_post", payload)
        return parseReceipt(result, id) ?: error("Server did not confirm publication. Check the room before retrying.")
    }
}
