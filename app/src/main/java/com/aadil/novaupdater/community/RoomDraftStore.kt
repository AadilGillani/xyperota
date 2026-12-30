package com.aadil.novaupdater.community

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Base64

/** Legacy account drafts are not listed or opened by another account or signed-out viewer. */
internal fun canViewLocalDraft(room: String, accountId: String?): Boolean {
    if (!room.startsWith("legacy/")) return true
    val parts = room.split('/')
    return parts.size == 3 && !accountId.isNullOrBlank() && parts[1] == accountId && parts[2].toLongOrNull()?.let { it > 0 } == true
}

internal data class RoomDraft(val title: String = "", val body: String = "", val images: List<ByteArray> = emptyList(), val flair: String? = null)
internal data class LocalDraftSummary(
    val roomId: String, val roomName: String, val title: String, val imageCount: Int, val updatedAt: Long,
)

/** Private, local drafts are never sent to the backend or represented as published posts. */
internal object RoomDraftCodec {
    const val MAX_IMAGE_BYTES = 2_000_000
    const val MAX_FILE_BYTES = 12_000_000
    fun valid(draft: RoomDraft): Boolean = draft.title.length <= 300 && draft.body.length <= 10_000 &&
        (draft.flair == null || draft.flair in FLAIRS) && draft.images.size <= 4 && draft.images.all { it.size in 3..MAX_IMAGE_BYTES &&
            it[0] == 0xff.toByte() && it[1] == 0xd8.toByte() }
    fun encode(data: RoomDraft): ByteArray {
        require(valid(data))
        return JSONObject().put("title", data.title).put("body", data.body)
            .put("flair", data.flair ?: JSONObject.NULL)
            .put("images", JSONArray(data.images.map { Base64.getEncoder().encodeToString(it) }))
            .toString().toByteArray(Charsets.UTF_8).also { require(it.size <= MAX_FILE_BYTES) }
    }
    fun decode(bytes: ByteArray): RoomDraft {
        require(bytes.size <= MAX_FILE_BYTES)
        val o = JSONObject(bytes.toString(Charsets.UTF_8))
        val pictures = o.getJSONArray("images")
        require(pictures.length() <= 4)
        val data = RoomDraft(o.getString("title"), o.getString("body"),
            List(pictures.length()) { i ->
                val value = pictures.getString(i)
                require(value.length <= 4 * ((MAX_IMAGE_BYTES + 2) / 3))
                Base64.getDecoder().decode(value)
            }, if (o.has("flair") && !o.isNull("flair")) o.getString("flair") else null)
        require(valid(data))
        return data
    }
    fun key(room: String): String {
        require(room.isNotBlank() && room.length <= 160)
        return MessageDigest.getInstance("SHA-256").digest(room.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
internal object LocalDraftIndex {
    fun encode(data: LocalDraftSummary): String {
        require(data.roomName.length in 1..160 && data.title.length <= 300 && data.imageCount in 0..4 && data.updatedAt >= 0)
        RoomDraftCodec.key(data.roomId)
        return JSONObject().put("room", data.roomId).put("name", data.roomName).put("title", data.title)
            .put("count", data.imageCount).put("updated", data.updatedAt).toString()
    }
    fun decode(key: String, value: String): LocalDraftSummary? = runCatching {
        val o = JSONObject(value)
        val data = LocalDraftSummary(o.getString("room"), o.getString("name"), o.getString("title"),
            o.getInt("count"), o.getLong("updated"))
        require(RoomDraftCodec.key(data.roomId) == key)
        encode(data) // validate field bounds.
        data
    }.getOrNull()
}

internal class RoomDraftStore(context: Context) {
    private val app = context.applicationContext
    private val dir = File(app.filesDir, "private_community_drafts")
    private val index = app.getSharedPreferences("private_community_draft_index", Context.MODE_PRIVATE)
    private fun at(room: String): AtomicFile = AtomicFile(File(dir, RoomDraftCodec.key(room) + ".json"))
    companion object { private val lock = Mutex() }

    suspend fun load(room: String): RoomDraft = withContext(Dispatchers.IO) {
        lock.withLock {
            val file = at(room)
            val input = try { file.openRead() } catch (_: java.io.FileNotFoundException) { return@withLock RoomDraft() }
            input.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= RoomDraftCodec.MAX_FILE_BYTES)
                    out.write(buffer, 0, n)
                }
                RoomDraftCodec.decode(out.toByteArray())
            }
        }
    }

    suspend fun save(room: String, draft: RoomDraft, roomName: String = room) = withContext(Dispatchers.IO) {
        val bytes = RoomDraftCodec.encode(draft)
        val meta = LocalDraftIndex.encode(LocalDraftSummary(room, roomName.take(160), draft.title, draft.images.size, System.currentTimeMillis()))
        lock.withLock {
            check(dir.isDirectory || dir.mkdirs())
            val file = at(room)
            val output = file.startWrite()
            try { output.write(bytes); file.finishWrite(output) }
            catch (e: Exception) { file.failWrite(output); throw e }
            check(index.edit().putString(RoomDraftCodec.key(room), meta).commit()) { "Draft saved; index update failed" }
        }
    }

    suspend fun list(): List<LocalDraftSummary> = withContext(Dispatchers.IO) {
        lock.withLock {
            index.all.mapNotNull { (key, value) -> (value as? String)?.let { LocalDraftIndex.decode(key, it) } }
                .filter { at(it.roomId).baseFile.isFile }
                .sortedByDescending { it.updatedAt }
        }
    }

    suspend fun delete(room: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            at(room).delete()
            check(index.edit().remove(RoomDraftCodec.key(room)).commit())
        }
    }
}
