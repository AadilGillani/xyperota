package com.aadil.novaupdater.community

import kotlinx.coroutines.CancellationException
import org.json.JSONArray

internal data class RoomPost(val id: String, val title: String, val body: String, val date: String)

internal sealed interface RoomRead {
    data object Loading : RoomRead
    data object Local : RoomRead
    data object Denied : RoomRead
    data object Unavailable : RoomRead
    data class Ready(val posts: List<RoomPost>) : RoomRead
}

private val uuid = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

/** Use the server session and its row policies. Do not convert UUIDs to legacy numeric IDs. */
internal suspend fun loadRoom(
    directory: Directory.Browse,
    id: String,
    read: suspend (String) -> JSONArray = { Supa.select("posts", it) },
): RoomRead {
    if (directory.failure != null || id.startsWith("local/")) return RoomRead.Local
    if (!uuid.matches(id) || directory.rows.singleOrNull { it.id == id } == null) return RoomRead.Unavailable
    return try {
        val json = read("select=id,community_id,title,body,created_at&community_id=eq.$id" +
            "&removed=eq.false&order=created_at.desc,id.desc&limit=30")
        require(json.length() <= 30)
        val posts = List(json.length()) { index ->
            val item = json.getJSONObject(index)
            require(item.get("community_id") == id)
            val postId = item.get("id")
            require(postId is String || postId is Int || postId is Long)
            require(postId.toString().isNotBlank())
            val title = item.get("title") as String
            val date = item.get("created_at") as String
            val body = if (item.isNull("body")) "" else item.get("body") as String
            require(title.isNotBlank() && title.length <= 600 && body.length <= 20000 && date.length <= 64)
            RoomPost(postId.toString(), title, body, date.take(10))
        }
        require(posts.distinctBy { it.id }.size == posts.size)
        RoomRead.Ready(posts)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e is Supa.ApiError && (e.status in setOf(401, 403) || e.endsSession())) RoomRead.Denied
        else RoomRead.Unavailable
    }
}
