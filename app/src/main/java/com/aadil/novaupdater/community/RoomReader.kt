package com.aadil.novaupdater.community

import kotlinx.coroutines.CancellationException
import org.json.JSONArray

internal data class RoomPost(val id: String, val title: String, val body: String, val date: String,
                             val imagePaths: List<String> = emptyList(), val timestamp: String = date)

internal sealed interface RoomRead {
    data object Loading : RoomRead
    data object Local : RoomRead
    data object Denied : RoomRead
    data object SchemaMismatch : RoomRead
    data object Unavailable : RoomRead
    data class Ready(val posts: List<RoomPost>) : RoomRead
}

private val uuid = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

/** Use the server session and its row policies. Do not convert UUIDs to legacy numeric IDs. */
internal suspend fun loadRoom(
    directory: Directory.Browse,
    id: String,
    verifiedMedia: Boolean = false,
    read: suspend (String) -> JSONArray = { Supa.select("posts", it) },
): RoomRead {
    if (directory.failure != null || id.startsWith("local/")) return RoomRead.Local
    if (!uuid.matches(id) || directory.rows.singleOrNull { it.id == id } == null) return RoomRead.Unavailable
    return try {
        val extra = if (verifiedMedia) ",image_paths" else ""
        // Numeric/legacy removed flag and the observed UUID is_deleted flag are distinct
        // contracts. Only retry the known undefined-column error, never an auth/policy failure.
        var deletionSchema = false
        val scope = "&community_id=eq.$id"
        val order = "&order=created_at.desc,id.desc&limit=30"
        val json = try {
            read("select=id,community_id,title,body,created_at$extra" + scope + "&removed=eq.false" + order)
        } catch (e: Supa.ApiError) {
            if (e.status != 400 || e.authCode != "42703" || e.endsSession()) throw e
            deletionSchema = true
            read("select=id,community_id,title,body,created_at,is_deleted$extra" + scope + "&is_deleted=eq.false" + order)
        }
        require(json.length() <= 30)
        val posts = List(json.length()) { index ->
            val item = json.getJSONObject(index)
            require(item.get("community_id") == id)
            // Explicit boolean false is required for the alternate schema; never display a
            // returned deleted/unknown row even if a server ignored the requested filter.
            if (deletionSchema) require(item.opt("is_deleted") == false)
            val postId = item.get("id")
            require(postId is String || postId is Int || postId is Long)
            require(postId.toString().isNotBlank())
            val title = item.get("title") as String
            val date = item.get("created_at") as String
            val body = if (item.isNull("body")) "" else item.get("body") as String
            require(title.isNotBlank() && title.length <= 600 && body.length <= 20000 && date.length <= 64)
            val imagePaths = if (verifiedMedia) {
                val paths = item.getJSONArray("image_paths")
                require(paths.length() <= 4)
                List(paths.length()) { i ->
                    val path = paths.getString(i)
                    val parts = path.split('/')
                    require(parts.size == 2 && uuid.matches(parts[0]) && parts[1].endsWith(".jpg") &&
                        uuid.matches(parts[1].removeSuffix(".jpg")))
                    path
                }.also { require(it.distinct().size == it.size) }
            } else emptyList()
            RoomPost(postId.toString(), title, body, date.take(10), imagePaths, date)
        }
        require(posts.distinctBy { it.id }.size == posts.size)
        RoomRead.Ready(posts)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e is Supa.ApiError && (e.status in setOf(401, 403) || e.endsSession())) RoomRead.Denied
        else if (e is Supa.ApiError && e.status == 400 && e.authCode == "42703") RoomRead.SchemaMismatch
        else RoomRead.Unavailable
    }
}
