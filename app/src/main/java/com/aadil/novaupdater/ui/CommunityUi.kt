package com.aadil.novaupdater.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aadil.novaupdater.community.Community
import com.aadil.novaupdater.community.Directory
import kotlinx.coroutines.CancellationException
import com.aadil.novaupdater.community.CommunityRepo
import com.aadil.novaupdater.community.CommunityViewModel
import com.aadil.novaupdater.community.FLAIRS
import com.aadil.novaupdater.community.HiddenPostPolicy
import com.aadil.novaupdater.community.Feed
import com.aadil.novaupdater.community.Post
import com.aadil.novaupdater.community.Sort
import com.aadil.novaupdater.community.Supa
import com.aadil.novaupdater.community.ago
import com.aadil.novaupdater.core.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Pages that open over the Communities tab. */
sealed class CPage {
    data class DirectoryRoom(val id: String) : CPage()
    data class DirectoryDraft(val id: String, val name: String) : CPage()
    data class CreateGroup(val section: String) : CPage()
    data class OfCommunity(val id: Long) : CPage()
    data class OfPost(val id: Long) : CPage()
    data class Compose(val communityId: Long?, val review: Boolean = false) : CPage()
    data class EditPost(val post: Post) : CPage()
    data class OfUser(val username: String) : CPage()
    data object SignIn : CPage()
    data object Inbox : CPage()
    data object Directory : CPage()
    data object Drafts : CPage()
    data object ReadFeed : CPage()
    data object Search : CPage()
    data object MyAccount : CPage()
    data object ModTools : CPage()
    data object Rules : CPage()
    data class Image(val url: String) : CPage()
}

/** Navigation for Communities: a stack of pages over the tab. */
class CNav {
    val stack = mutableStateListOf<CPage>()
    fun open(p: CPage) { stack.add(p) }
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    fun replaceTop(p: CPage) { back(); open(p) }
}

/** Loads post pictures through the app's own cache. */
object CommunityImages {
    @Volatile private var http: Http? = null
    suspend fun load(context: Context, url: String): ByteArray? = withContext(Dispatchers.IO) {
        val h = http ?: Http(File(context.cacheDir, "community")).also { http = it }
        runCatching { h.getBytes(url) }.getOrNull()
    }
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private enum class Scope(val label: String) { HOME("Joined"), MY_PHONE("My phone"), POPULAR("Popular") }

/** The Communities tab. */
@Composable
fun CommunityScreen(cvm: CommunityViewModel = viewModel()) {
    val nav = remember { CNav() }
    val message by cvm.message.collectAsState()

    Box(Modifier.fillMaxSize()) {
        val directory by cvm.directory.collectAsState()
        if (!Supa.configured) BrowseGroups(Directory.Browse(emptyList(), Directory.Failure.UNAVAILABLE), cvm, nav) else when (val data = directory) {
            Directory.Loading -> BrowseGroups(Directory.Browse(emptyList()), cvm, nav)
            Directory.Standard -> CommunityHome(cvm, nav)
            is Directory.Browse -> BrowseGroups(data, cvm, nav)
        }

        // Every open page, newest on top.
        nav.stack.forEach { page -> CommunityPageHost(page, cvm, nav) }

        message?.let { m ->
            Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                containerColor = Nova.CardHigh,
                contentColor = Nova.Text,
                action = { TextButton(onClick = { cvm.say(null) }) { Text("OK") } },
            ) { Text(m) }
        }
    }
}

@Composable
private fun NotSetUp() {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Communities", color = Nova.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        GlassCard {
            Icon(Icons.Rounded.Groups, null, tint = Nova.Accent, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(10.dp))
            Text("A place for every phone", color = Nova.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Talk with people who have the same phone about updates, problems, tips and new features. " +
                    "Communities open as soon as the server is connected.",
                color = Nova.TextDim, fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun CommunityHome(cvm: CommunityViewModel, nav: CNav) {
    val signedIn by cvm.signedIn.collectAsState()
    val profile by cvm.profile.collectAsState()
    val members by cvm.members.collectAsState()
    val myPhone by cvm.myPhone.collectAsState()
    val unread by cvm.unread.collectAsState()
    val needsUsername by cvm.needsUsername.collectAsState()
    var scope by rememberSaveable { mutableStateOf(if (members.isEmpty()) Scope.MY_PHONE else Scope.HOME) }
    var sort by rememberSaveable { mutableStateOf(Sort.HOT) }
    var flair by rememberSaveable { mutableStateOf<String?>(null) }
    var compact by rememberFeedDensity("home")
    var reload by remember { mutableStateOf(0) }

    if (needsUsername) PickUsernameDialog(cvm)

    val feed: Feed? = when (scope) {
        Scope.HOME -> Feed.Home
        Scope.POPULAR -> Feed.Popular
        Scope.MY_PHONE -> myPhone?.let { Feed.InCommunity(it.id) }
    }

    Box(Modifier.fillMaxSize()) {
        PostList(
            cvm = cvm,
            nav = nav,
            feed = feed,
            sort = sort,
            flair = flair,
            compact = compact,
            onFlairPick = { flair = it },
            reloadKey = reload + members.size,
            emptyText = when (scope) {
                Scope.HOME -> if (signedIn) "Join a community to see its posts here." else "Sign in to join communities. You can read without an account."
                Scope.MY_PHONE -> if (myPhone == null) "This phone's community starts when the first owner signs in." else "No posts yet. Be the first to post."
                Scope.POPULAR -> "No posts yet."
            },
            header = {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Communities", color = Nova.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { nav.open(CPage.Search) }) { Icon(Icons.Rounded.Search, "Search", tint = Nova.Text) }
                    if (signedIn) {
                        Box {
                            IconButton(onClick = { nav.open(CPage.Inbox) }) {
                                Icon(if (unread > 0) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone, "Inbox", tint = Nova.Text)
                            }
                            if (unread > 0) {
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp).clip(CircleShape).background(Nova.Red),
                                    contentAlignment = Alignment.Center,
                                ) { Text(if (unread > 9) "9+" else "$unread", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                    IconButton(onClick = { nav.open(if (profile != null) CPage.MyAccount else CPage.SignIn) }) {
                        Icon(Icons.Rounded.Person, if (profile != null) "Your account" else "Sign in", tint = Nova.Text)
                    }
                }
                myPhone?.let { c -> PhoneCard(c, joined = c.id in members, onOpen = { nav.open(CPage.OfCommunity(c.id)) }, onJoin = { cvm.toggleJoin(c) }) }
                if (myPhone == null && cvm.codename.isNotBlank()) {
                    GlassCard(onClick = { nav.open(if (signedIn) CPage.Directory else CPage.SignIn) }) {
                        Text("${cvm.phoneName.ifBlank { cvm.codename }} (${cvm.codename})", color = Nova.Text, fontWeight = FontWeight.Bold)
                        Text("No community for this phone yet. Sign in to start it.", color = Nova.TextDim, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    SegmentedToggle(Scope.entries, scope, { it.label }) { scope = it }
                    Spacer(Modifier.width(8.dp))
                    SortMenu(sort) { sort = it }
                    Spacer(Modifier.width(8.dp))
                    FlairMenu(flair) { flair = it }
                    Spacer(Modifier.width(8.dp))
                    SmallChip(if (compact) "Compact" else "Cards") { compact = !compact }
                }
                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallChip("All communities", Icons.Rounded.Groups) { nav.open(CPage.Directory) }
                    SmallChip("Private drafts", Icons.Rounded.BookmarkBorder) { nav.open(CPage.Drafts) }
                    if (profile?.isAdmin == true || members.values.any { it.isMod }) {
                        SmallChip("Mod tools", Icons.Rounded.Shield) { nav.open(CPage.ModTools) }
                    }
                    SmallChip("Rules", Icons.Rounded.Lock) { nav.open(CPage.Rules) }
                }
            },
        )

        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .size(58.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Nova.accentGradient)
                .clickable {
                    if (profile == null) {
                        val phone = myPhone
                        if (phone != null) nav.open(CPage.DirectoryDraft(phone.id.toString(), phone.name))
                        else nav.open(CPage.Directory)
                    } else nav.open(CPage.Compose(if (scope == Scope.MY_PHONE) myPhone?.id else null))
                },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Add, "New post", tint = Color.White, modifier = Modifier.size(28.dp)) }
    }
    LaunchedEffect(signedIn) { reload++ }
}

@Composable
fun SmallChip(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Nova.Card)
            .border(1.dp, Nova.Stroke, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Nova.TextDim, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = Nova.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun SortMenu(sort: Sort, onPick: (Sort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SmallChip(sort.label) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Sort.entries.forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = { onPick(s); open = false }) }
        }
    }
}

@Composable
private fun PhoneCard(c: Community, joined: Boolean, onOpen: () -> Unit, onJoin: () -> Unit) {
    GlassCard(brush = Nova.heroGradient, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PhoneAndroid, null, tint = Nova.Text, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Your phone", color = Nova.TextDim, fontSize = 12.sp)
                Text(c.name, color = Nova.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val counts = listOfNotNull(c.members?.let { "$it members" }, c.posts?.let { "$it posts" })
                if (counts.isNotEmpty()) Text(counts.joinToString(" · "), color = Nova.TextDim, fontSize = 12.sp)
            }
            if (!joined) PillButton("Join", onJoin)
        }
    }
}

/** A scrolling list of posts with "load more" at the end. */
@Composable
private fun rememberFeedDensity(surface: String): androidx.compose.runtime.MutableState<Boolean> {
    val context = LocalContext.current
    val prefs = remember { context.applicationContext.getSharedPreferences("community_feed", Context.MODE_PRIVATE) }
    val state = remember(surface) { mutableStateOf(prefs.getBoolean("compact/$surface", false)) }
    LaunchedEffect(surface, state.value) { prefs.edit().putBoolean("compact/$surface", state.value).apply() }
    return state
}

@Composable
fun FlairMenu(flair: String?, onPick: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        SmallChip(flair ?: "All flairs") { expanded = true }
        DropdownMenu(expanded, { expanded = false }) {
            DropdownMenuItem(text = { Text("All flairs") }, onClick = { expanded = false; onPick(null) })
            FLAIRS.forEach { tag -> DropdownMenuItem(text = { Text(tag) }, onClick = { expanded = false; onPick(tag) }) }
        }
    }
}

@Composable
fun PostList(
    cvm: CommunityViewModel,
    nav: CNav,
    feed: Feed?,
    sort: Sort,
    reloadKey: Int,
    emptyText: String,
    flair: String? = null,
    compact: Boolean = false,
    onFlairPick: ((String) -> Unit)? = null,
    header: @Composable () -> Unit = {},
) {
    val members by cvm.members.collectAsState()
    val profile by cvm.profile.collectAsState()
    val context = LocalContext.current
    val key = HiddenPostPolicy.key(profile?.id)
    val prefs = remember { context.applicationContext.getSharedPreferences("community_hidden_posts", Context.MODE_PRIVATE) }
    var hidden by remember(key) { mutableStateOf(HiddenPostPolicy.parse(prefs.getStringSet(key, emptySet()).orEmpty())) }
    var showHidden by remember(key) { mutableStateOf(false) }
    DisposableEffect(prefs, key) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key) hidden = HiddenPostPolicy.parse(prefs.getStringSet(key, emptySet()).orEmpty())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun setHidden(next: Set<Long>) {
        hidden = next
        prefs.edit().putStringSet(key, next.map { it.toString() }.toSet()).apply()
    }
    val posts = remember(feed, sort, flair, reloadKey, key) { mutableStateListOf<Post>() }
    var loading by remember(feed, sort, flair, reloadKey, key) { mutableStateOf(false) }
    var done by remember(feed, sort, flair, reloadKey, key) { mutableStateOf(false) }
    var error by remember(feed, sort, flair, reloadKey, key) { mutableStateOf<String?>(null) }
    var offset by remember(feed, sort, flair, reloadKey, key) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    suspend fun load(reset: Boolean) {
        if (loading) return
        error = null
        if (reset) { posts.clear(); offset = 0 }
        if (feed == null) { loading = false; done = true; return }
        loading = true
        try {
            val page = CommunityRepo.posts(feed, sort, offset, members.keys, flair)
            if (reset) posts.clear()
            posts.addAll(page.filter { p -> posts.none { it.id == p.id } })
            offset += page.size
            done = page.size < CommunityRepo.PAGE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Posts are currently unavailable. Tap to retry."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(feed, sort, flair, reloadKey, key) { load(reset = true) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 100.dp)) {
        item { header() }
        item {
            TextButton(enabled = !loading, onClick = { scope.launch { load(true) } }) { Text("Refresh feed") }
            if (hidden.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallChip(if (showHidden) "Hide hidden posts" else "Manage hidden posts (${hidden.size})") { showHidden = !showHidden }
                    if (showHidden) SmallChip("Unhide all") { setHidden(emptySet()); showHidden = false }
                }
                Text("Hidden only on this device and account. No moderation action.", color = Nova.TextDim, fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
        }
        items(posts.filter { it.id !in hidden || showHidden }, key = { it.id }) { p ->
            if (p.id in hidden) {
                GlassCard {
                    Text("A post is hidden from your local feed", color = Nova.TextDim)
                    TextButton(onClick = { setHidden(HiddenPostPolicy.restore(hidden, p.id)) }) { Text("Unhide") }
                }
            } else PostCard(p, cvm, nav, compact = compact, onFlairPick = onFlairPick, onHide = {
                val next = HiddenPostPolicy.hide(hidden, p.id)
                if (next != null) setHidden(next) else cvm.say("Hidden list full. Restore a post first.")
            }, onChanged = { updated ->
                val i = posts.indexOfFirst { it.id == p.id }
                if (i >= 0) { if (updated == null) posts.removeAt(i) else posts[i] = updated }
            })
            Spacer(Modifier.height(10.dp))
        }
        item {
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Nova.Accent, modifier = Modifier.size(28.dp))
                }
                error != null -> Text(error ?: "", color = Nova.Red, fontSize = 14.sp, modifier = Modifier.padding(12.dp).clickable { scope.launch { load(true) } })
                posts.isNotEmpty() && posts.all { it.id in hidden } && !showHidden && done -> Text("All loaded posts are hidden locally. Use Manage hidden posts to restore them.", color = Nova.TextDim, modifier = Modifier.padding(12.dp))
                posts.isEmpty() && done -> Text(if (flair != null) "No posts with ‘$flair’. Try All flairs." else emptyText, color = Nova.TextDim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 24.dp, horizontal = 8.dp))
                !done -> TextButton(onClick = { scope.launch { load(false) } }, modifier = Modifier.fillMaxWidth()) { Text("Load more", color = Nova.Accent) }
            }
        }
    }
}

/** One post in a list. */
@Composable
fun PostCard(p: Post, cvm: CommunityViewModel, nav: CNav, showCommunity: Boolean = true, compact: Boolean = false, onHide: (() -> Unit)? = null, onFlairPick: ((String) -> Unit)? = null, onChanged: (Post?) -> Unit) {
    val context = LocalContext.current
    GlassCard(padding = PaddingValues(if (compact) 10.dp else 14.dp), onClick = { nav.open(CPage.OfPost(p.id)) }) {
        PostMeta(p, nav, showCommunity, onFlairPick)
        Spacer(Modifier.height(6.dp))
        Text(p.title, color = Nova.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = if (compact) 2 else 3, overflow = TextOverflow.Ellipsis)
        if (p.removed) {
            Text(p.removedReason ?: "Removed", color = Nova.Amber, fontSize = 12.sp)
        }
        if (!compact && p.body.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(p.body, color = Nova.TextDim, fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (!compact && p.images.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                p.images.take(3).forEach { path ->
                    val url = Supa.publicImage(path)
                    RemoteImage(url, { CommunityImages.load(context, it) },
                        Modifier.weight(1f).height(110.dp).clip(RoundedCornerShape(12.dp)).clickable { nav.open(CPage.Image(url)) })
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        PostActions(p, cvm, nav, onHide, onChanged)
    }
}

@Composable
fun PostMeta(p: Post, nav: CNav, showCommunity: Boolean, onFlairPick: ((String) -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (p.pinned) { Icon(Icons.Rounded.PushPin, "Pinned", tint = Nova.Green, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
        if (p.locked) { Icon(Icons.Rounded.Lock, "Locked", tint = Nova.Amber, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
        if (showCommunity) {
            Text(p.communityName, color = Nova.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.clickable { nav.open(CPage.OfCommunity(p.communityId)) })
            Text(" · ", color = Nova.TextFaint, fontSize = 12.sp)
        }
        Text("u/${p.author}", color = if (p.authorRole == "admin") Nova.Green else Nova.TextDim, fontSize = 12.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).clickable { nav.open(CPage.OfUser(p.author)) })
        Text(" · ${ago(p.createdAt)}${if (p.edited) " · edited" else ""}", color = Nova.TextFaint, fontSize = 12.sp, maxLines = 1)
    }
    val tags = buildList {
        p.flair?.let { add(it) }
        if (p.kind == "update_review") add("Update review")
        p.build?.let { add(it) }
    }
    if (tags.isNotEmpty() || p.rating != null) {
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            tags.forEach { t ->
                Text(t, color = Nova.Cyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Nova.Cyan.copy(alpha = 0.14f))
                        .clickable(enabled = t == p.flair && t in FLAIRS && onFlairPick != null) { onFlairPick?.invoke(t) }
                        .padding(horizontal = 8.dp, vertical = 3.dp))
            }
            p.rating?.let { r -> Stars(r) }
        }
    }
}

@Composable
fun Stars(n: Int, size: Int = 14) {
    Row {
        (1..5).forEach { i -> Icon(Icons.Rounded.Star, null, tint = if (i <= n) Nova.Amber else Nova.TextFaint, modifier = Modifier.size(size.dp)) }
    }
}

/** Vote, comments, save and the ⋮ menu (report, block, edit, delete, moderate). */
@Composable
fun PostActions(p: Post, cvm: CommunityViewModel, nav: CNav, onHide: (() -> Unit)? = null, onChanged: (Post?) -> Unit) {
    val profile by cvm.profile.collectAsState()
    val members by cvm.members.collectAsState()
    val isMine = profile?.id == p.authorId
    val isMod = profile?.isAdmin == true || members[p.communityId]?.isMod == true
    var menu by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }

    fun vote(v: Int) {
        if (profile == null) { nav.open(CPage.SignIn); return }
        val newVote = if (p.myVote == v) 0 else v
        onChanged(p.copy(myVote = newVote, score = p.score - p.myVote + newVote))
        cvm.act { CommunityRepo.votePost(p.id, newVote) }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Nova.CardHigh),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vote(1) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.ArrowUpward, "Upvote", tint = if (p.myVote == 1) Nova.Accent else Nova.TextDim, modifier = Modifier.size(18.dp))
            }
            Text("${p.score}", color = Nova.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = { vote(-1) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.ArrowDownward, "Downvote", tint = if (p.myVote == -1) Nova.Red else Nova.TextDim, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Nova.CardHigh).clickable { nav.open(CPage.OfPost(p.id)) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Rounded.Comment, null, tint = Nova.TextDim, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("${p.comments}", color = Nova.Text, fontSize = 13.sp)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = {
            if (profile == null) { nav.open(CPage.SignIn); return@IconButton }
            onChanged(p.copy(saved = !p.saved))
            cvm.act(success = if (p.saved) "Removed from saved" else "Saved") { CommunityRepo.setSaved(p.id, !p.saved) }
        }) { Icon(if (p.saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, "Save", tint = Nova.TextDim) }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Nova.TextDim) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Share link") }, onClick = {
                    menu = false
                    sharePostLink(nav, p)
                })
                if (onHide != null) DropdownMenuItem(text = { Text("Hide from my local feed") }, onClick = { menu = false; onHide() })
                if (isMine) {
                    DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; nav.open(CPage.EditPost(p)) })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; confirmDelete = true })
                } else {
                    DropdownMenuItem(text = { Text("Report post") }, onClick = { menu = false; if (profile == null) nav.open(CPage.SignIn) else reporting = true })
                    DropdownMenuItem(text = { Text("Block u/${p.author}") }, onClick = { menu = false; if (profile == null) nav.open(CPage.SignIn) else confirmBlock = true })
                }
                if (isMod) {
                    DropdownMenuItem(text = { Text(if (p.removed) "Mod: restore" else "Mod: remove") }, onClick = {
                        menu = false
                        cvm.act(success = if (p.removed) "Restored" else "Removed") { CommunityRepo.modPost(p.id, removed = !p.removed, reason = "Breaks the community rules") }
                        onChanged(p.copy(removed = !p.removed))
                    })
                    DropdownMenuItem(text = { Text(if (p.locked) "Mod: unlock comments" else "Mod: lock comments") }, onClick = {
                        menu = false
                        cvm.act { CommunityRepo.modPost(p.id, locked = !p.locked) }
                        onChanged(p.copy(locked = !p.locked))
                    })
                    DropdownMenuItem(text = { Text(if (p.pinned) "Mod: unpin" else "Mod: pin to top") }, onClick = {
                        menu = false
                        cvm.act { CommunityRepo.modPost(p.id, pinned = !p.pinned) }
                        onChanged(p.copy(pinned = !p.pinned))
                    })
                }
            }
        }
    }

    if (reporting) ReportDialog("post", p.id.toString(), cvm) { reporting = false }
    if (confirmDelete) ConfirmDialog("Delete this post?", "It and its comments are gone for good.", "Delete", onDismiss = { confirmDelete = false }) {
        confirmDelete = false
        cvm.act(success = "Post deleted", then = { onChanged(null) }) { CommunityRepo.deletePost(p.id) }
    }
    if (confirmBlock) ConfirmDialog("Block u/${p.author}?", "You won't see their posts or comments, and they can't follow you. You can unblock them in your account.", "Block", onDismiss = { confirmBlock = false }) {
        confirmBlock = false
        cvm.act(success = "Blocked u/${p.author}", then = { onChanged(null) }) { CommunityRepo.block(p.authorId) }
    }
}

private fun sharePostLink(nav: CNav, p: Post) {
    shareRequest = "https://xyperota.com/community/?post=${p.id}\n${p.title}"
}

/** Set by the share menu item; read by [ShareHost]. */
internal var shareRequest by mutableStateOf<String?>(null)

@Composable
fun ShareHost() {
    val context = LocalContext.current
    val text = shareRequest ?: return
    LaunchedEffect(text) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, "Share post").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        shareRequest = null
    }
}

/** Shows the page on top of the stack. */
@Composable
private fun CommunityPageHost(page: CPage, cvm: CommunityViewModel, nav: CNav) {
    when (page) {
        is CPage.DirectoryRoom -> DirectoryRoomPage(page.id, cvm, nav)
        is CPage.DirectoryDraft -> DirectoryDraftPage(page.id, page.name, cvm, nav)
        is CPage.CreateGroup -> CreateGroupPage(page.section, cvm, nav)
        is CPage.OfCommunity -> CommunityPage(page.id, cvm, nav)
        is CPage.OfPost -> PostPage(page.id, cvm, nav)
        is CPage.Compose -> ComposePage(page.communityId, page.review, null, cvm, nav)
        is CPage.EditPost -> ComposePage(page.post.communityId, false, page.post, cvm, nav)
        is CPage.OfUser -> UserPage(page.username, cvm, nav)
        CPage.SignIn -> SignInPage(cvm, nav)
        CPage.Inbox -> InboxPage(cvm, nav)
        CPage.Directory -> DirectoryPage(cvm, nav)
        CPage.Drafts -> DraftCenterPage(cvm, nav)
        CPage.ReadFeed -> ReaderFeed(cvm, nav)
        CPage.Search -> SearchPage(cvm, nav)
        CPage.MyAccount -> AccountPage(cvm, nav)
        CPage.ModTools -> ModToolsPage(cvm, nav)
        CPage.Rules -> RulesPage(cvm, nav)
        is CPage.Image -> FullPage("Picture", { nav.back() }) {
            val context = LocalContext.current
            RemoteImage(page.url, { CommunityImages.load(context, it) }, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
    ShareHost()
}

/** A community's own page: about, rules, join, bell, posts. */
@Composable
fun CommunityPage(id: Long, cvm: CommunityViewModel, nav: CNav) {
    val members by cvm.members.collectAsState()
    val profile by cvm.profile.collectAsState()
    var c by remember { mutableStateOf<Community?>(null) }
    var mods by remember { mutableStateOf<List<String>>(emptyList()) }
    var sort by remember { mutableStateOf(Sort.HOT) }
    var flair by rememberSaveable { mutableStateOf<String?>(null) }
    var compact by rememberSaveable { mutableStateOf(false) }
    var ratings by remember { mutableStateOf<List<com.aadil.novaupdater.community.BuildRating>>(emptyList()) }
    var editing by remember { mutableStateOf(false) }
    var retry by remember(id) { mutableStateOf(0) }
    var failed by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id, retry) {
        failed = false
        c = try { CommunityRepo.community(id) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        if (c == null) { failed = true; return@LaunchedEffect }
        mods = runCatching { CommunityRepo.moderators(id) }.getOrDefault(emptyList())
        c?.codename?.let { code -> ratings = runCatching { CommunityRepo.buildRatings(code) }.getOrDefault(emptyList()) }
    }
    val m = members[id]
    val isMod = profile?.isAdmin == true || m?.isMod == true
    FullPage(c?.name ?: "Community", { nav.back() }, actions = {
        if (m != null) {
            c?.let { cc ->
                IconButton(onClick = { cvm.toggleBell(cc) }) {
                    Icon(if (m.notify) Icons.Rounded.Notifications else Icons.Rounded.NotificationsNone,
                        if (m.notify) "Stop new-post alerts" else "Alert me about new posts", tint = if (m.notify) Nova.Accent else Nova.Text)
                }
            }
        }
    }) {
        val cc = c
        if (cc == null) {
            Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                if (failed) TextButton(onClick = { retry++ }) { Text("Group unavailable. Retry") }
                else CircularProgressIndicator(color = Nova.Accent)
            }
            return@FullPage
        }
        Box(Modifier.weight(1f)) {
            PostList(cvm, nav, Feed.InCommunity(cc.id), sort, reloadKey = 0, emptyText = "No posts yet. Be the first to post.", flair = flair, compact = compact, onFlairPick = { flair = it }, header = {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(cc.name, color = Nova.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(
                                listOfNotNull(cc.codename, cc.members?.let { "$it members" }, cc.posts?.let { "$it posts" }).joinToString(" · "),
                                color = Nova.TextDim, fontSize = 13.sp,
                            )
                        }
                        if (m == null) PillButton("Join") { if (profile == null) nav.open(CPage.SignIn) else cvm.toggleJoin(cc) }
                        else OutlineButton("Joined") { cvm.toggleJoin(cc) }
                    }
                    cc.description?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Nova.TextDim, fontSize = 14.sp) }
                    if (mods.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Moderators: " + mods.joinToString { "u/$it" }, color = Nova.TextFaint, fontSize = 12.sp)
                    }
                    cc.rules?.let {
                        Spacer(Modifier.height(8.dp))
                        Text("Community rules", color = Nova.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(it, color = Nova.TextDim, fontSize = 13.sp)
                    }
                    if (isMod) TextButton(onClick = { editing = true }) { Text("Edit description and rules", color = Nova.Accent) }
                }
                if (ratings.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    GlassCard {
                        Text("How owners rate recent updates", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        ratings.take(5).forEach { r ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(r.build, color = Nova.TextDim, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Stars(Math.round(r.average).toInt(), 12)
                                Text("  ${"%.1f".format(r.average)} (${r.reviews})", color = Nova.TextFaint, fontSize = 12.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                GradientButton(if (profile == null) "New post · private draft" else "New post", Modifier.fillMaxWidth()) {
                    if (profile == null) nav.open(CPage.DirectoryDraft(cc.id.toString(), cc.name))
                    else nav.open(CPage.Compose(cc.id))
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SortMenu(sort) { sort = it }
                    FlairMenu(flair) { flair = it }
                    SmallChip(if (compact) "Compact" else "Cards") { compact = !compact }
                    if (cc.isDevice) SmallChip("Review an update", Icons.Rounded.Star) {
                        if (profile == null) nav.open(CPage.SignIn) else nav.open(CPage.Compose(cc.id, review = true))
                    }
                }
            })
            Box(
                Modifier.align(Alignment.BottomEnd).padding(18.dp).size(58.dp).clip(RoundedCornerShape(20.dp)).background(Nova.accentGradient)
                    .clickable { if (profile == null) nav.open(CPage.DirectoryDraft(cc.id.toString(), cc.name)) else nav.open(CPage.Compose(cc.id)) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Add, "New post", tint = Color.White, modifier = Modifier.size(28.dp)) }
        }
    }
    if (editing) c?.let { cc -> EditCommunityDialog(cc, cvm) { updated -> editing = false; if (updated != null) c = updated } }
}

@Composable
private fun EditCommunityDialog(c: Community, cvm: CommunityViewModel, onDone: (Community?) -> Unit) {
    var about by remember { mutableStateOf(c.description.orEmpty()) }
    var rules by remember { mutableStateOf(c.rules.orEmpty()) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text("Edit ${c.name}") },
        text = {
            Column {
                OutlinedTextField(about, { about = it.take(1000) }, label = { Text("Description") }, minLines = 2)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(rules, { rules = it.take(4000) }, label = { Text("Community rules (one per line)") }, minLines = 4)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                cvm.act(success = "Saved", then = { onDone(c.copy(description = about, rules = rules)) }) {
                    CommunityRepo.editCommunity(c.id, about, rules)
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel") } },
    )
}

/** Every live numeric community plus an explicitly local categorized catalog. */
@Composable
fun DirectoryPage(cvm: CommunityViewModel, nav: CNav) {
    var list by remember { mutableStateOf<List<com.aadil.novaupdater.community.DirectoryGroup>>(emptyList()) }
    var retry by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(retry) {
        loading = true
        error = null
        try {
            list = CommunityRepo.communities().map {
                com.aadil.novaupdater.community.DirectoryGroup(it.id.toString(), it.slug, it.name, it.isDevice, it.codename, it.description)
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { list = emptyList(); error = "Live directory unavailable · catalog preview only" }
        finally { loading = false }
    }
    FullPage("All communities", { nav.back() }) {
        HubDirectory(list, cvm, nav, error ?: "Live communities and offline catalog suggestions", loading, { retry++ }, standard = true)
    }
}

/** Search posts across every community. */
@Composable
fun SearchPage(cvm: CommunityViewModel, nav: CNav) {
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    FullPage("Search posts", { nav.back() }) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            OutlinedTextField(
                query, { query = it },
                placeholder = { Text("Words or a build number") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = { IconButton(onClick = { submitted = query }) { Icon(Icons.Rounded.Search, "Search") } },
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { submitted = query }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            )
        }
        if (submitted.length >= 2) {
            Box(Modifier.weight(1f)) {
                PostList(cvm, nav, Feed.Search(submitted), Sort.NEW, 0, "Nothing found for \"$submitted\".")
            }
        } else {
            Text("Type at least 2 letters.", color = Nova.TextDim, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
        }
    }
}
