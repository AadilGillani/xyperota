package com.aadil.novaupdater.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aadil.novaupdater.R
import com.aadil.novaupdater.community.*

@Composable
internal fun DirectoryRoomPage(id: String, cvm: CommunityViewModel, nav: CNav) {
    val directory by cvm.directory.collectAsState()
    val active by cvm.signedIn.collectAsState()
    val data = directory as? Directory.Browse
    val room = data?.rows?.singleOrNull { it.id == id }
    var refresh by remember(id) { mutableStateOf(0) }
    // Discard previous content before drawing a new account, room, or failed directory.
    val user = if (active) Supa.session?.userId else null
    var result by remember(id, data, user, refresh) { mutableStateOf<RoomRead>(RoomRead.Loading) }
    LaunchedEffect(id, data, user, refresh) {
        result = if (data != null && room != null) loadRoom(data, id) else RoomRead.Unavailable
    }
    FullPage(room?.name ?: stringResource(R.string.communities), { nav.back() }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (room != null) item {
                GlassCard {
                    Text(room.name, color = Nova.Text, style = MaterialTheme.typography.headlineSmall)
                    Text(room.codename ?: room.slug, fontFamily = Nova.Mono, color = Nova.Accent)
                    room.description?.let { Text(it, color = Nova.TextDim) }
                }
            }
            item {
                Text(stringResource(R.string.room_recent), color = Nova.Text, fontWeight = FontWeight.Bold)
                Text(stringResource(when (val state = result) {
                    RoomRead.Loading -> R.string.loading
                    RoomRead.Local -> R.string.room_local
                    RoomRead.Unavailable -> R.string.room_unavailable
                    RoomRead.Denied -> R.string.room_denied
                    is RoomRead.Ready -> if (state.posts.isEmpty()) R.string.room_empty else R.string.room_readonly
                }), color = Nova.TextDim)
                if (result != RoomRead.Loading) {
                    TextButton(onClick = {
                        if (room == null || result == RoomRead.Local) { nav.back(); cvm.refresh() }
                        else refresh++
                    }) { Text(stringResource(R.string.refresh), color = Nova.Accent) }
                }
                if (!active && SignInOptions.google && result == RoomRead.Denied) {
                    TextButton(onClick = { nav.open(CPage.SignIn) }) {
                        Text(stringResource(R.string.sign_in), color = Nova.Accent)
                    }
                }
            }
            items((result as? RoomRead.Ready)?.posts.orEmpty(), key = { it.id }) { post ->
                GlassCard {
                    Text(post.date, color = Nova.TextDim)
                    Text(post.title, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                    if (post.body.isNotBlank()) Text(post.body, color = Nova.Text)
                }
            }
        }
    }
}
