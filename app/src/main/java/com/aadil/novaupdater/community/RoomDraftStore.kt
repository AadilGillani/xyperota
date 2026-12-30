package com.aadil.novaupdater.community

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Base64

internal data class RoomDraft(val title: String = "", val body: String = "", val images: List<ByteArray> = emptyList())

/** Private, local drafts are never sent to the backend or represented as published posts. */
internal object RoomDraftCodec {
    const val MAX_IMAGE_BYTES = 2_000_000
    const val MAX_FILE_BYTES = 12_000_000
    fun valid(draft: RoomDraft): Boolean = draft.title.length <= 300 && draft.body.length <= 10_000 &&
        draft.images.size <= 4 && draft.images.all { it.size in 3..MAX_IMAGE_BYTES &&
            it[0] == 0xff.toByte() && it[1] == 0xd8.toByte() }
    fun encode(data: RoomDraft): ByteArray {
        require(valid(data))
        return JSONObject().put("title", data.title).put("body", data.body)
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
            })
        require(valid(data))
        return data
    }
    fun key(room: String): String {
        require(room.isNotBlank() && room.length <= 160)
        return MessageDigest.getInstance("SHA-256").digest(room.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
internal class RoomDraftStore(context: Context) {
    private val dir = File(context.filesDir, "private_community_drafts")
    private fun at(room: String): AtomicFile = AtomicFile(File(dir, RoomDraftCodec.key(room) + ".json"))

    suspend fun load(room: String): RoomDraft = withContext(Dispatchers.IO) {
        val file = at(room)
        // AtomicFile.openRead recovers an interrupted previous write when possible.
        val input = try { file.openRead() } catch (_: java.io.FileNotFoundException) { return@withContext RoomDraft() }
        // Never allocate from an unexpectedly oversized local file.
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

    suspend fun save(room: String, draft: RoomDraft) = withContext(Dispatchers.IO) {
        val bytes = RoomDraftCodec.encode(draft)
        check(dir.isDirectory || dir.mkdirs())
        val file = at(room)
        val output = file.startWrite()
        try { output.write(bytes); file.finishWrite(output) }
        catch (e: Exception) { file.failWrite(output); throw e }
    }
    suspend fun delete(room: String) = withContext(Dispatchers.IO) { at(room).delete() }
}
