package com.aadil.novaupdater.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.aadil.novaupdater.community.*
import kotlinx.coroutines.*

internal data class FeedEntry(val group: DirectoryGroup, val post: RoomPost) {
    val key get() = "${group.id}/${post.id}"
}

internal fun readerEntries(items: List<FeedEntry>, pane: String, query: String,
                           saved: Set<String>, hidden: Set<String>, newest: Boolean): List<FeedEntry> {
    val filtered = items.distinctBy { it.key }.filter { row ->
        val post = row.post
        (if (pane == "Hidden") row.key in hidden else row.key !in hidden) &&
            (pane != "Saved posts" || row.key in saved) &&
            listOf(row.group.name, post.title, post.body).any { it.contains(query.trim(), ignoreCase = true) }
    }
    return if (newest) filtered.sortedByDescending { it.post.timestamp } else filtered.sortedBy { it.post.timestamp }
}

/** Read-only feed for real UUID rooms. Local preferences store IDs only, isolated by account. */
@Composable
internal fun ReaderFeed(cvm: CommunityViewModel, nav: CNav) {
    val directory by cvm.directory.collectAsState()
    val active by cvm.signedIn.collectAsState()
    val ctx = LocalContext.current
    val user = if (active) Supa.session?.userId ?: "guest" else "guest"
    val prefs = remember { ctx.getSharedPreferences("community_hub_bookmarks", Context.MODE_PRIVATE) }
    val rooms = (directory as? Directory.Browse)?.rows.orEmpty().filter { UuidRoomPublisher.confirmedRoom(directory, it.id) }
    val followed = prefs.getStringSet("saved", emptySet()).orEmpty()
    var pane by rememberSaveable(user) { mutableStateOf("Latest") }
    var saved by remember(user) { mutableStateOf(prefs.getStringSet("read_$user", emptySet()).orEmpty().toSet()) }
    var hidden by remember(user) { mutableStateOf(prefs.getStringSet("hidden_$user", emptySet()).orEmpty().toSet()) }
    var newest by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable(user) { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    val targets = rooms.filter { pane != "Following" || it.id in followed }
        .filter { r -> when (pane) {
            "Saved posts" -> saved.any { it.startsWith(r.id + "/") }
            "Hidden" -> hidden.any { it.startsWith(r.id + "/") }
            else -> true
        } }.sortedByDescending { it.id in followed }
    var posts by remember(user, directory, pane, refresh) { mutableStateOf(emptyList<FeedEntry>()) }
    var failures by remember(user, directory, pane, refresh) { mutableIntStateOf(0) }
    var offset by remember(user, directory, pane, refresh) { mutableIntStateOf(0) }
    var loading by remember(user, directory, pane, refresh) { mutableStateOf(false) }
    var page by remember(pane, refresh) { mutableIntStateOf(0) }
    LaunchedEffect(user, directory, refresh, pane, page) {
        val data = directory as? Directory.Browse ?: return@LaunchedEffect
        val batch = targets.drop(offset).take(4)
        if (batch.isEmpty()) return@LaunchedEffect
        loading = true
        try {
            for (part in batch.chunked(2)) {
                val results = part.map { room -> async {
                    room to (withTimeoutOrNull(12_000) { loadRoom(data, room.id) } ?: RoomRead.Unavailable)
                } }.awaitAll()
                for ((room, result) in results) {
                    if (result is RoomRead.Ready) posts = posts + result.posts.map { FeedEntry(room, it) }
                    else failures++
                    offset++
                }
            }
        } finally { loading = false }
    }
    val shown = remember(posts, pane, query, saved, hidden, newest) {
        readerEntries(posts, pane, query, saved, hidden, newest)
    }
    FullPage("Community feed", { nav.back() }, actions = {
        IconButton(onClick = { refresh++ }) { Icon(Icons.Rounded.Refresh, "Refresh posts") }
    }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Latest", "Following", "Saved posts", "Hidden").forEach { tab ->
                        FilterChip(pane == tab, { pane = tab }, { Text(tab) })
                    }
                }
                OutlinedTextField(query, { query = it.take(100) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Search loaded posts") }, singleLine = true)
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("${shown.size} posts · $offset/${targets.size} rooms", Modifier.weight(1f), color = Nova.TextDim, fontSize = 13.sp)
                    TextButton(onClick = { newest = !newest }) { Text(if (newest) "Newest first" else "Oldest first", color = Nova.Text) }
                }
                if (failures > 0) Text("$failures rooms unavailable. Refresh to retry.", color = Nova.TextDim)
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Nova.Accent)
            }
            if (shown.isEmpty() && !loading) item {
                GlassCard {
                    Text(when {
                        rooms.isEmpty() -> "No live rooms available. Browse devices or retry the directory."
                        pane == "Following" && targets.isEmpty() -> "Bookmark a live room to follow it here."
                        pane == "Saved posts" -> "Saved posts appear here while their rooms remain accessible."
                        pane == "Hidden" -> "No hidden posts in these rooms."
                        query.isNotBlank() -> "No results in the loaded posts."
                        else -> "No posts in the rooms checked so far."
                    }, color = Nova.Text)
                    TextButton(onClick = { nav.back() }) { Text("Browse communities", color = Nova.Text) }
                }
            }
            items(shown, key = { it.key }) { row ->
                var expanded by rememberSaveable(row.key, user) { mutableStateOf(false) }
                val post = row.post
                GlassCard(padding = PaddingValues(14.dp), onClick = { expanded = !expanded }) {
                    TextButton(onClick = { nav.open(CPage.DirectoryRoom(row.group.id)) }) { Text(row.group.name, color = Nova.Text) }
                    Text(post.date, fontSize = 12.sp, color = Nova.TextDim)
                    Text(post.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Nova.Text)
                    if (post.body.isNotBlank()) Text(post.body, color = Nova.TextDim,
                        maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = {
                            saved = if (row.key in saved) saved - row.key else saved + row.key
                            prefs.edit().putStringSet("read_$user", saved).apply()
                        }) { Text(if (row.key in saved) "Unsave" else "Save", color = Nova.Text) }
                        TextButton(onClick = {
                            val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, "${row.group.name}\n${post.title}\n\n${post.body}")
                            runCatching { ctx.startActivity(Intent.createChooser(intent, "Share post")) }
                                .onFailure { cvm.say("No sharing app available") }
                        }) { Text("Share", color = Nova.Text) }
                        TextButton(onClick = {
                            hidden = if (row.key in hidden) hidden - row.key else hidden + row.key
                            prefs.edit().putStringSet("hidden_$user", hidden).apply()
                        }) { Text(if (row.key in hidden) "Unhide" else "Hide", color = Nova.Text) }
                    }
                }
            }
            if (!loading && offset < targets.size) item {
                OutlineButton("Load more rooms", Modifier.fillMaxWidth()) { page++ }
            }
        }
    }
}
