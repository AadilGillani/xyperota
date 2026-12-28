package com.aadil.novaupdater.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.community.CommunityViewModel
import com.aadil.novaupdater.community.Directory
import com.aadil.novaupdater.community.SignInOptions

/** The deployed phone/topic API uses UUIDs and does not expose the numeric posting contract. */
@Composable
internal fun BrowseGroups(data: Directory.Browse, cvm: CommunityViewModel, nav: CNav) {
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val signedIn by cvm.signedIn.collectAsState()
    val loading by cvm.loading.collectAsState()
    val rows = remember(data.rows, query, tab, cvm.codename) {
        data.rows.filter { it.matches(query) && (tab == 0 || it.phone == (tab == 1)) }
            .sortedByDescending { it.phone && it.codename.equals(cvm.codename, ignoreCase = true) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ScreenHeader("Communities", "Find your phone or explore a topic")
            Spacer(Modifier.height(8.dp))
            Text(when (data.failure) {
                Directory.Failure.ACCESS -> "Directory access is restricted. Showing the bundled list."
                Directory.Failure.UNAVAILABLE -> "The server is unavailable. Showing the bundled list."
                null -> "Live directory. Posts and membership actions are unavailable on this server."
            }, color = Nova.TextDim, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { cvm.refresh() }, enabled = !loading) {
                    Text(if (loading) "Loading…" else "Refresh", color = Nova.Accent)
                }
                if (signedIn) {
                    TextButton(onClick = { cvm.signOut() }) { Text("Sign out", color = Nova.Accent) }
                } else if (SignInOptions.google && data.failure == null) {
                    TextButton(onClick = { nav.open(CPage.SignIn) }) { Text("Sign in", color = Nova.Accent) }
                }
            }
            OutlinedTextField(query, { query = it.take(100) }, label = { Text("Phone name or codename") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            val labels = listOf("All", "Phones", "Topics")
            SegmentedToggle(listOf(0, 1, 2), tab, { labels[it] }) { tab = it }
        }
        if (rows.isEmpty()) item {
            Text(if (data.rows.isEmpty()) "No public groups available." else "No matching groups.",
                color = Nova.TextDim)
        }
        items(rows, key = { it.id }) { group ->
            val detail = group.description
            val toggle: (() -> Unit)? = if (detail == null) null else {
                { expanded = if (expanded == group.id) null else group.id }
            }
            GlassCard(padding = PaddingValues(15.dp), onClick = toggle) {
                Text(group.name, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                Text(group.codename ?: group.slug, color = Nova.Accent, fontFamily = Nova.Mono, fontSize = 13.sp)
                if (detail != null && expanded == group.id) {
                    Spacer(Modifier.height(6.dp))
                    Text(detail, color = Nova.TextDim, fontSize = 14.sp)
                }
            }
        }
    }
}
