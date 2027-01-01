package com.aadil.novaupdater.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.R
import com.aadil.novaupdater.community.*

@Composable
internal fun DirectoryRoomPage(id: String, cvm: CommunityViewModel, nav: CNav) {
    val context = LocalContext.current
    val directory by cvm.directory.collectAsState()
    val active by cvm.signedIn.collectAsState()
    val data = directory as? Directory.Browse
    val room = data?.rows?.singleOrNull { it.id == id } ?: CommunityCatalog.curated.singleOrNull { it.id == id }
    val isLocal = id.startsWith("local/")
    var refresh by remember(id) { mutableStateOf(0) }
    var query by rememberSaveable(id) { mutableStateOf("") }
    val user = if (active) Supa.session?.userId else null
    var result by remember(id, data, user, refresh) { mutableStateOf<RoomRead>(RoomRead.Loading) }
    var mediaVerified by remember(id, data, user, refresh) { mutableStateOf(false) }
    LaunchedEffect(id, data, user, refresh, result) {
        if (result == RoomRead.Loading) {
            kotlinx.coroutines.delay(12_000)
            if (result == RoomRead.Loading) result = RoomRead.Unavailable
        }
    }
    LaunchedEffect(id, data, user, refresh) {
        val loadedResult = if (isLocal && room != null) RoomRead.Local else if (data != null && room != null) {
            mediaVerified = UuidRoomPublisher.available(data, id)
            val loaded = loadRoom(data, id, verifiedMedia = mediaVerified)
            if (mediaVerified && loaded in setOf(RoomRead.Unavailable, RoomRead.SchemaMismatch)) {
                mediaVerified = false
                loadRoom(data, id)
            } else loaded
        } else RoomRead.Unavailable
        if (result == RoomRead.Loading) result = loadedResult
    }
    val posts = (result as? RoomRead.Ready)?.posts.orEmpty()
    var oldest by rememberSaveable(id) { mutableStateOf(false) }
    val visible = (if (oldest) posts.asReversed() else posts).filter { query.isBlank() || it.title.contains(query, true) || it.body.contains(query, true) }
    val canSignIn = SignInOptions.google || SignInOptions.apple || SignInOptions.email || SignInOptions.phone || SignInOptions.usernameOnly
    FullPage(room?.name ?: stringResource(R.string.communities), { nav.back() }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (room != null) item {
                GlassCard(brush = Nova.heroGradient, padding = PaddingValues(18.dp)) {
                    Text(room.name, color = Nova.Text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(room.codename ?: room.slug, fontFamily = Nova.Mono, color = Nova.TextDim)
                    Spacer(Modifier.height(8.dp))
                    Text(if (isLocal) "Catalog preview · no confirmed server room" else "Server room · publishing capability checked in composer",
                        color = Nova.Text, fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                room.description?.take(1000)?.let { Text(it, color = Nova.TextDim, fontSize = 13.sp) }
                if (room.phone) {
                    val support = CommunityCatalog.support(room)
                    Text(when (support.state) {
                        SupportState.ACTIVE -> "Listed security support through ${support.until}"
                        SupportState.EOL -> "Vendor-declared end-of-life"
                        SupportState.UNKNOWN -> "Security support unverified"
                    }, color = if (support.state == SupportState.ACTIVE) Nova.Green else Nova.Amber, fontSize = 13.sp)
                    support.source?.let { source ->
                        TextButton(onClick = { openUrl(context, source) }) { Text("Official evidence · checked ${support.checked}") }
                    }
                }
                Button(onClick = { nav.open(CPage.DirectoryDraft(id, room.name)) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(6.dp)); Text(if (isLocal) "New post · private draft" else "New post")
                }
                Text("The composer checks your account and the room’s publishing capability. Without a confirmed write path, drafts remain local.", color = Nova.TextDim, fontSize = 12.sp)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(stringResource(R.string.room_recent), color = Nova.Text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(enabled = result != RoomRead.Loading, onClick = {
                        if (room == null || isLocal) { nav.back(); cvm.refresh() } else refresh++
                    }) { Icon(Icons.Rounded.Refresh, "Refresh room", tint = Nova.Accent) }
                }
                Text(stringResource(when (val state = result) {
                    RoomRead.Loading -> R.string.loading
                    RoomRead.Local -> R.string.room_local
                    RoomRead.Unavailable -> R.string.room_unavailable
                    RoomRead.SchemaMismatch -> R.string.room_schema_mismatch
                    RoomRead.Denied -> R.string.room_denied
                    is RoomRead.Ready -> if (state.posts.isEmpty()) R.string.room_empty else R.string.room_readonly
                }), color = Nova.TextDim)
                if (!active && canSignIn && result == RoomRead.Denied) TextButton(onClick = { nav.open(CPage.SignIn) }) { Text(stringResource(R.string.sign_in)) }
                if (posts.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(query, { query = it.take(100) }, label = { Text("Search loaded posts") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("${visible.size} of ${posts.size} recent posts", color = Nova.TextDim, fontSize = 12.sp)
                    TextButton(onClick = { oldest = !oldest }) { Text(if (oldest) "Oldest first" else "Newest first") }
                }
            }
            items(visible, key = { it.id }) { post ->
                var expanded by rememberSaveable(post.id) { mutableStateOf(false) }
                GlassCard(onClick = { expanded = !expanded }) {
                    Text(post.date, color = Nova.TextDim, fontSize = 12.sp)
                    Text(post.title, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                    if (post.body.isNotBlank()) Text(post.body, color = Nova.TextDim,
                        maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                    if (post.body.isNotBlank()) TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Read post") }
                    if (mediaVerified && post.imagePaths.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            post.imagePaths.take(4).forEach { path ->
                                val url = Supa.publicImage(path)
                                RemoteImage(url, { CommunityImages.load(context, it) }, Modifier.weight(1f).height(88.dp).clickable { nav.open(CPage.Image(url)) })
                            }
                        }
                    }
                }
            }
        }
    }
}
