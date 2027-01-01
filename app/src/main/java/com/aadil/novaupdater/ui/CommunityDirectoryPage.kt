package com.aadil.novaupdater.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.aadil.novaupdater.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.BuildConfig
import com.aadil.novaupdater.community.*

/** UUID directory: public reads, with no unverified write contract. */
@Composable
internal fun BrowseGroups(data: Directory.Browse, cvm: CommunityViewModel, nav: CNav) {
    val loading by cvm.loading.collectAsState()
    val status = if (loading) "Syncing rooms · Browse the catalog now" else when (data.failure) {
        Directory.Failure.ACCESS -> stringResource(R.string.access)
        Directory.Failure.UNAVAILABLE -> stringResource(R.string.offline)
        null -> if (data.rows.isEmpty()) stringResource(R.string.no_groups) else stringResource(R.string.directory_live)
    }
    HubDirectory(data.rows, cvm, nav, status, loading, { cvm.refresh() }, standard = false)
}

@Composable
internal fun HubDirectory(
    rows: List<DirectoryGroup>, cvm: CommunityViewModel, nav: CNav, status: String,
    loading: Boolean, refresh: () -> Unit, standard: Boolean,
) {
    val context = LocalContext.current
    val prefs = remember { context.applicationContext.getSharedPreferences("community_hub_bookmarks", Context.MODE_PRIVATE) }
    var saved by remember { mutableStateOf(prefs.getStringSet("saved", emptySet()).orEmpty().toSet()) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(HubSection.ALL.name) }
    var brand by rememberSaveable { mutableStateOf("All") }
    var compact by rememberSaveable { mutableStateOf(prefs.getBoolean("compact", false)) }
    var composing by rememberSaveable { mutableStateOf(false) }
    val profile by cvm.profile.collectAsState()
    val signedIn by cvm.signedIn.collectAsState()
    val section = HubSection.entries.firstOrNull { it.name == selected } ?: HubSection.ALL
    val groups by produceState(initialValue = rows, key1 = rows) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { CommunityCatalog.merge(rows) }
    }
    var sort by rememberSaveable { mutableStateOf("For you") }
    var recent by remember { mutableStateOf(prefs.getString("recent", "").orEmpty().split("|").filter { it.isNotBlank() }) }
    var liveOnly by rememberSaveable { mutableStateOf(false) }
    val visible = remember(groups, section, query, saved, cvm.codename, brand, sort, recent, liveOnly) {
        CommunityCatalog.filter(groups, section, query, saved, cvm.codename)
            .filter { if (section in setOf(HubSection.ANDROID, HubSection.HYPEROS, HubSection.TOPICS)) true else CommunityCatalog.brandMatches(it, brand) }
            .filter { !liveOnly || !it.id.startsWith("local/") }
            .let { matches -> when (sort) {
                "A–Z" -> matches.sortedBy { it.name.lowercase() }
                "Recent" -> matches.filter { it.id in recent }.sortedBy { recent.indexOf(it.id) }
                else -> matches
            } }
    }
    val canSignIn = SignInOptions.google || SignInOptions.apple || SignInOptions.email || SignInOptions.phone || SignInOptions.usernameOnly
    fun open(group: DirectoryGroup, post: Boolean) {
        if ('|' !in group.id) {
            recent = (listOf(group.id) + recent.filterNot { it == group.id }).take(16)
            prefs.edit().putString("recent", recent.joinToString("|")).apply()
        }
        val numeric = if (standard) numericCommunityId(group.id) else null
        if (post) {
            if (numeric != null && profile != null) nav.open(CPage.Compose(numeric))
            else nav.open(CPage.DirectoryDraft(group.id, group.name))
            composing = false
        } else if (numeric != null) nav.open(CPage.OfCommunity(numeric))
        else nav.open(CPage.DirectoryRoom(group.id))
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Communities", color = Nova.Text, fontSize = if (roomyText()) 20.sp else 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = refresh, enabled = !loading) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh), tint = Nova.Accent) }
                IconButton(onClick = {
                    if (signedIn && standard) nav.open(CPage.MyAccount)
                    else if (signedIn) cvm.signOut()
                    else nav.open(if (canSignIn) CPage.SignIn else CPage.Rules)
                }) { Icon(Icons.Rounded.Person, if (signedIn && !standard) stringResource(R.string.sign_out) else if (signedIn) "Account" else "Account and rules", tint = Nova.Text) }
            }
            Text(status, color = Nova.TextDim, fontSize = 13.sp)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Nova.Accent)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(query, { query = it.take(100) }, placeholder = { Text(stringResource(R.string.phone_search)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } })
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!standard) Button(onClick = { nav.open(CPage.ReadFeed) }) {
                    Icon(Icons.Rounded.Forum, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Feed")
                }
                OutlinedButton(onClick = { composing = !composing }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Text(if (composing) "Cancel" else if (profile == null && !signedIn) "Draft" else "New post", color = Nova.Text)
                }
                TextButton(onClick = { nav.open(CPage.Drafts) }) { Text("My drafts", color = Nova.Text) }
                TextButton(onClick = { nav.open(CPage.CreateGroup(section.name)) }) { Text("Create group", color = Nova.Text) }
            }
            if (composing) Text("Select a room below. Publishing requires a verified account and room access.",
                color = Nova.Text, fontSize = 13.sp)
            if (BuildConfig.DEBUG_SANDBOX && !signedIn) Text("Guest mode · Drafts stay on this device.",
                color = Nova.TextDim, fontSize = 12.sp)
            val myRoom = groups.firstOrNull { it.phone && it.codename?.equals(cvm.codename, true) == true && cvm.codename.isNotBlank() }
            if (myRoom != null && section == HubSection.ALL && query.isBlank() && !liveOnly && sort == "For you") {
                GlassCard(modifier = Modifier.padding(vertical = 8.dp), onClick = { open(myRoom, composing) }, padding = PaddingValues(14.dp)) {
                    Text("Your phone", color = Nova.TextDim, fontSize = 12.sp)
                    Text(cvm.phoneName.ifBlank { myRoom.name }, color = Nova.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(if (myRoom.id.startsWith("local/")) "Device guide and drafts" else "Open discussion", color = Nova.TextDim)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("For you", "Recent", "A–Z").forEach { option ->
                    FilterChip(selected = sort == option, onClick = { sort = option }, label = { Text(option) })
                }
                FilterChip(selected = liveOnly, onClick = { liveOnly = !liveOnly }, label = { Text("Live rooms") })
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HubSection.entries.forEach { s ->
                    FilterChip(selected = s == section, onClick = { selected = s.name }, label = { Text(if (s == HubSection.TOPICS) stringResource(R.string.topics) else s.label) })
                }
            }
            if (section !in setOf(HubSection.ANDROID, HubSection.HYPEROS, HubSection.TOPICS)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("All", "Xiaomi", "Redmi", "POCO").forEach { b ->
                        FilterChip(selected = brand == b, onClick = { brand = b }, label = { Text(if (b == "All") "All brands" else b) })
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${visible.size} results · ${stringResource(R.string.phones)} ${visible.count { it.phone }}", color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { compact = !compact; prefs.edit().putBoolean("compact", compact).apply() }) {
                    Text(if (compact) "Comfortable" else "Compact")
                }
            }
            if (section in setOf(HubSection.ACTIVE, HubSection.EOL, HubSection.UNKNOWN)) {
                Text("Support is based on exact model matches in Xiaomi's published policy snapshot. Other models and regional variants remain unverified.",
                    color = Nova.TextDim, fontSize = 12.sp)
                TextButton(onClick = { openUrl(context, if (section == HubSection.EOL) CommunityCatalog.EOL_URL else CommunityCatalog.SUPPORT_URL) }) {
                    Text("Official support source")
                }
            }
        }
        if (visible.isEmpty()) item {
            GlassCard {
                Text(if (loading) "Loading communities…" else stringResource(R.string.no_matching), fontWeight = FontWeight.SemiBold, color = Nova.Text)
                Text(stringResource(R.string.explore), color = Nova.TextDim, fontSize = 13.sp)
                TextButton(onClick = { query = ""; sort = "For you"; liveOnly = false; brand = "All"; selected = HubSection.ALL.name }) { Text("Clear filters") }
            }
        }
        items(visible, key = { it.id }) { group ->
            val isLocal = group.id.startsWith("local/")
            val support = remember(group) { CommunityCatalog.support(group) }
            val badge = when {
                !group.phone -> CommunityCatalog.section(group).label
                support.state == SupportState.ACTIVE -> "Supported · through ${support.until}"
                support.state == SupportState.EOL -> "Vendor EOL"
                else -> "Support unverified"
            }
            val badgeColor = when (support.state) { SupportState.ACTIVE -> Nova.Green; SupportState.EOL -> Nova.Amber; SupportState.UNKNOWN -> Nova.TextDim }
            GlassCard(padding = PaddingValues(if (compact) 10.dp else 14.dp), onClick = { open(group, composing) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(if (compact) 34.dp else 44.dp).clip(RoundedCornerShape(14.dp))
                        .background(Nova.Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                        Icon(if (group.phone) Icons.Rounded.PhoneAndroid else Icons.Rounded.Groups, null, tint = Nova.Accent)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(group.name, color = Nova.Text, fontWeight = FontWeight.SemiBold, maxLines = if (roomyText()) Int.MAX_VALUE else if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
                        Text(group.codename ?: group.slug, color = Nova.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!compact) Text(badge, color = badgeColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    IconButton(onClick = {
                        saved = if (group.id in saved) saved - group.id else saved + group.id
                        prefs.edit().putStringSet("saved", saved).apply()
                    }) { Icon(if (group.id in saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        if (group.id in saved) "Remove saved community" else "Save community", tint = Nova.Accent) }
                }
                if (!compact) {
                    group.description?.take(160)?.let { Text(it, color = Nova.TextDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (isLocal) "Catalog preview" else "Server room", color = if (isLocal) Nova.TextDim else Nova.Green, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { open(group, composing) }) {
                            Text(if (composing) "Compose" else stringResource(R.string.room_open))
                            Icon(Icons.Rounded.ArrowForward, null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
