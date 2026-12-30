package com.aadil.novaupdater.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.community.BrowserSignIn
import com.aadil.novaupdater.community.Comment
import com.aadil.novaupdater.community.Community
import com.aadil.novaupdater.community.CommunityInboxWorker
import com.aadil.novaupdater.community.CommunityRepo
import com.aadil.novaupdater.community.CommunityViewModel
import com.aadil.novaupdater.community.FLAIRS
import com.aadil.novaupdater.community.Feed
import com.aadil.novaupdater.community.GoogleSignIn
import com.aadil.novaupdater.community.Notice
import com.aadil.novaupdater.community.Post
import com.aadil.novaupdater.community.Profile
import com.aadil.novaupdater.community.REPORT_REASONS
import com.aadil.novaupdater.community.Report
import com.aadil.novaupdater.community.SignInOptions
import com.aadil.novaupdater.community.Sort
import com.aadil.novaupdater.community.Supa
import com.aadil.novaupdater.community.ago
import com.aadil.novaupdater.community.threadOrder
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

/** The rules everyone accepts before posting (Google Play requires this for apps with posts from users). */
const val COMMUNITY_RULES = """1. Be kind. No harassment, bullying, threats, hate speech or slurs.
2. No sexual content, nudity, gore or anything that puts children at risk.
3. No spam, ads, referral links or selling.
4. No malware, cracked apps, stolen accounts or links that could harm someone's phone. Only share ROMs and files from official sources.
5. Don't post anyone's private information (phone numbers, addresses, IMEI, account details).
6. Stay on topic: keep posts in the community for that phone or topic, and say your phone and build number when you ask for help.
7. Warn people clearly before advice that can wipe data, void a warranty or brick a phone (unlocking, flashing, rooting).
8. No impersonating Xiaomi staff, moderators or other people.

Moderators can remove posts and comments that break these rules and can ban accounts. Posts that several people report are hidden until a moderator checks them. You can report any post, comment or account from its menu, and block anyone. You can delete your account and everything you posted at any time from your account page.

XyperOTA Communities is not made by or connected to Xiaomi."""

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = Nova.Red) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Report a post, comment or account, with a reason. */
@Composable
fun ReportDialog(type: String, targetId: String, cvm: CommunityViewModel, onDone: () -> Unit) {
    var reason by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Report ${if (type == "user") "account" else type}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("What's wrong? Moderators see your report, the person you report doesn't.", fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                REPORT_REASONS.forEach { (key, label) ->
                    Row(Modifier.fillMaxWidth().clickable { reason = key }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = reason == key, onClick = { reason = key })
                        Text(label, fontSize = 14.sp)
                    }
                }
                OutlinedTextField(details, { details = it.take(1000) }, label = { Text("More detail (optional)") }, minLines = 2)
            }
        },
        confirmButton = {
            TextButton(enabled = reason != null, onClick = {
                val r = reason ?: return@TextButton
                onDone()
                cvm.act(success = "Thanks. A moderator will look at it.") { CommunityRepo.report(type, targetId, r, details) }
            }) { Text("Send report") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------------------
// Post page with comments
// ---------------------------------------------------------------------------

@Composable
fun PostPage(id: Long, cvm: CommunityViewModel, nav: CNav) {
    val profile by cvm.profile.collectAsState()
    val members by cvm.members.collectAsState()
    val context = LocalContext.current
    var post by remember { mutableStateOf<Post?>(null) }
    var gone by remember { mutableStateOf(false) }
    val comments = remember { mutableStateListOf<Comment>() }
    var newestFirst by remember { mutableStateOf(false) }
    var replyTo by remember { mutableStateOf<Comment?>(null) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(id, reload) {
        try {
            post = CommunityRepo.post(id)
            gone = post == null
            comments.clear()
            comments.addAll(CommunityRepo.comments(id))
        } catch (e: Exception) {
            cvm.say(e.message)
        }
    }
    val p = post
    FullPage(p?.communityName ?: "Post", { nav.back() }) {
        if (p == null) {
            Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                if (gone) Text("This post was deleted or removed.", color = Nova.TextDim) else CircularProgressIndicator(color = Nova.Accent)
            }
            return@FullPage
        }
        val isMod = profile?.isAdmin == true || members[p.communityId]?.isMod == true
        val ordered = threadOrder(comments, newestFirst)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp)) {
            item {
                PostMeta(p, nav, showCommunity = true)
                Spacer(Modifier.height(8.dp))
                Text(p.title, color = Nova.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (p.removed) Text(p.removedReason ?: "Removed", color = Nova.Amber, fontSize = 13.sp)
                if (p.body.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(p.body, color = Nova.Text, fontSize = 15.sp)
                }
                p.images.forEach { path ->
                    val url = Supa.publicImage(path)
                    Spacer(Modifier.height(8.dp))
                    RemoteImage(url, { CommunityImages.load(context, it) },
                        Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(14.dp)).clickable { nav.open(CPage.Image(url)) })
                }
                Spacer(Modifier.height(10.dp))
                PostActions(p, cvm, nav) { updated -> if (updated == null) nav.back() else post = updated }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${comments.size} comments", color = Nova.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    SegmentedToggle(listOf(false, true), newestFirst, { if (it) "New" else "Best" }) { newestFirst = it }
                }
                if (p.locked) Text("Comments are locked by a moderator.", color = Nova.Amber, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(8.dp))
            }
            items(ordered, key = { it.id }) { c ->
                CommentRow(c, profile, isMod, cvm, nav,
                    onReply = { if (profile == null) nav.open(CPage.SignIn) else replyTo = it },
                    onChanged = { updated ->
                        val i = comments.indexOfFirst { it.id == c.id }
                        if (i >= 0) { if (updated == null) comments.removeAt(i) else comments[i] = updated }
                    })
            }
        }
        if (!p.locked || isMod) {
            Column(Modifier.fillMaxWidth().background(Nova.Card).imePadding().padding(10.dp)) {
                replyTo?.let { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Replying to u/${r.author}", color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { replyTo = null }, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.Close, "Cancel reply", tint = Nova.TextDim) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        draft, { draft = it.take(5000) },
                        placeholder = { Text(if (profile == null) "Sign in to comment" else "Add a comment") },
                        enabled = profile != null && !sending,
                        modifier = Modifier.weight(1f),
                        maxLines = 5,
                    )
                    IconButton(enabled = draft.isNotBlank() && !sending, onClick = {
                        if (initialAccount != null && profile?.id != initialAccount) {
                GlassCard { Text("Account changed. Reopen the composer before publishing; your prior saved draft remains private.", color = Nova.Amber) }
            } else if (profile == null) { nav.open(CPage.SignIn); return@IconButton }
                        if (profile?.acceptedRules != true) { nav.open(CPage.Rules); return@IconButton }
                        sending = true
                        scope.launch {
                            try {
                                CommunityRepo.addComment(p.id, replyTo?.id, draft)
                                draft = ""
                                replyTo = null
                                reload++
                            } catch (e: Exception) {
                                cvm.say(e.message)
                            } finally {
                                sending = false
                            }
                        }
                    }) { Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = Nova.Accent) }
                }
            }
        }
    }
}

@Composable
private fun CommentRow(
    c: Comment,
    me: Profile?,
    isMod: Boolean,
    cvm: CommunityViewModel,
    nav: CNav,
    onReply: (Comment) -> Unit,
    onChanged: (Comment?) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf(c.body) }
    var confirmBlock by remember { mutableStateOf(false) }
    val mine = me?.id == c.authorId
    val indent = (c.depth.coerceAtMost(6) * 12).dp

    fun vote(v: Int) {
        if (me == null) { nav.open(CPage.SignIn); return }
        val nv = if (c.myVote == v) 0 else v
        onChanged(c.copy(myVote = nv, score = c.score - c.myVote + nv))
        cvm.act { CommunityRepo.voteComment(c.id, nv) }
    }

    Row(Modifier.fillMaxWidth().padding(start = indent, bottom = 8.dp)) {
        if (c.depth > 0) Box(Modifier.width(2.dp).height(60.dp).background(Nova.Stroke))
        Column(Modifier.padding(start = if (c.depth > 0) 10.dp else 0.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("u/${c.author}", color = if (c.authorRole == "admin") Nova.Green else Nova.TextDim, fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { nav.open(CPage.OfUser(c.author)) })
                Text(" · ${ago(c.createdAt)}${if (c.edited) " · edited" else ""}", color = Nova.TextFaint, fontSize = 12.sp)
            }
            if (editing) {
                OutlinedTextField(editText, { editText = it.take(5000) }, modifier = Modifier.fillMaxWidth())
                Row {
                    TextButton(onClick = {
                        editing = false
                        onChanged(c.copy(body = editText, edited = true))
                        cvm.act { CommunityRepo.editComment(c.id, editText) }
                    }) { Text("Save") }
                    TextButton(onClick = { editing = false }) { Text("Cancel") }
                }
            } else {
                Text(c.body, color = if (c.removed) Nova.TextFaint else Nova.Text, fontSize = 14.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vote(1) }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.ArrowUpward, "Upvote", tint = if (c.myVote == 1) Nova.Accent else Nova.TextFaint, modifier = Modifier.size(16.dp))
                }
                Text("${c.score}", color = Nova.TextDim, fontSize = 12.sp)
                IconButton(onClick = { vote(-1) }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.ArrowDownward, "Downvote", tint = if (c.myVote == -1) Nova.Red else Nova.TextFaint, modifier = Modifier.size(16.dp))
                }
                TextButton(onClick = { onReply(c) }) { Text("Reply", color = Nova.TextDim, fontSize = 12.sp) }
                Box {
                    TextButton(onClick = { menu = true }) { Text("More", color = Nova.TextDim, fontSize = 12.sp) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (mine) {
                            DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; editing = true })
                            DropdownMenuItem(text = { Text("Delete") }, onClick = {
                                menu = false
                                cvm.act(success = "Comment deleted", then = { onChanged(null) }) { CommunityRepo.deleteComment(c.id) }
                            })
                        } else {
                            DropdownMenuItem(text = { Text("Report comment") }, onClick = { menu = false; if (me == null) nav.open(CPage.SignIn) else reporting = true })
                            DropdownMenuItem(text = { Text("Block u/${c.author}") }, onClick = { menu = false; if (me == null) nav.open(CPage.SignIn) else confirmBlock = true })
                        }
                        if (isMod) DropdownMenuItem(text = { Text(if (c.removed) "Mod: restore" else "Mod: remove") }, onClick = {
                            menu = false
                            cvm.act(success = if (c.removed) "Restored" else "Removed") { CommunityRepo.modComment(c.id, !c.removed, "Breaks the community rules") }
                            onChanged(c.copy(removed = !c.removed))
                        })
                    }
                }
            }
        }
    }
    if (reporting) ReportDialog("comment", c.id.toString(), cvm) { reporting = false }
    if (confirmBlock) ConfirmDialog("Block u/${c.author}?", "You won't see their posts or comments.", "Block", { confirmBlock = false }) {
        confirmBlock = false
        cvm.act(success = "Blocked u/${c.author}") { CommunityRepo.block(c.authorId) }
    }
}

// ---------------------------------------------------------------------------
// New post / edit post
// ---------------------------------------------------------------------------

@Composable
fun ComposePage(startCommunity: Long?, review: Boolean, editing: Post?, cvm: CommunityViewModel, nav: CNav) {
    val context = LocalContext.current
    val profile by cvm.profile.collectAsState()
    val members by cvm.members.collectAsState()
    val myPhone by cvm.myPhone.collectAsState()
    var communities by remember { mutableStateOf<List<Community>>(emptyList()) }
    var communityId by rememberSaveable { mutableStateOf(editing?.communityId ?: startCommunity ?: myPhone?.id) }
    var chosenCommunity by remember { mutableStateOf<Community?>(null) }
    var communitySearch by rememberSaveable { mutableStateOf("") }
    var retry by remember { mutableStateOf(0) }
    var directoryLoading by remember { mutableStateOf(true) }
    var directoryError by remember { mutableStateOf(false) }
    var isReview by rememberSaveable { mutableStateOf(review || editing?.kind == "update_review") }
    var flair by rememberSaveable { mutableStateOf(editing?.flair ?: if (review) "Update" else null) }
    var title by rememberSaveable { mutableStateOf(editing?.title ?: "") }
    var body by rememberSaveable { mutableStateOf(editing?.body ?: "") }
    var build by rememberSaveable { mutableStateOf(editing?.build ?: cvm.build) }
    var rating by rememberSaveable { mutableStateOf(editing?.rating ?: 0) }
    val images = remember { mutableStateListOf<Uri>() }
    val savedPictures = remember { mutableStateListOf<ByteArray>() }
    val localStore = remember { com.aadil.novaupdater.community.RoomDraftStore(context) }
    val draftKey = if (editing == null) profile?.id?.let { user -> communityId?.let { "legacy/$user/$it" } } else null
    var restoredKey by remember { mutableStateOf<String?>(null) }
    var initialAccount by rememberSaveable { mutableStateOf(profile?.id) }
    LaunchedEffect(profile?.id) { if (initialAccount == null) initialAccount = profile?.id }
    var autoStatus by remember { mutableStateOf<String?>(null) }
    var published by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var postError by rememberSaveable { mutableStateOf<String?>(null) }
    var pickCommunity by remember { mutableStateOf(false) }
    var pickFlair by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
        uris.forEach { if (images.size + savedPictures.size < 4 && it !in images) images.add(it) }
    }

    LaunchedEffect(retry, communitySearch) {
        directoryLoading = true
        directoryError = false
        kotlinx.coroutines.delay(250)
        try {
            communities = CommunityRepo.communities(communitySearch.takeIf { it.isNotBlank() })
                .sortedByDescending { it.id in members }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { communities = emptyList(); directoryError = true }
        finally { directoryLoading = false }
    }
    LaunchedEffect(communityId) {
        val id = communityId
        chosenCommunity = if (id == null) null else try { CommunityRepo.community(id) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
    }
    val chosen = communities.firstOrNull { it.id == communityId } ?: chosenCommunity?.takeIf { it.id == communityId }
    LaunchedEffect(draftKey) {
        val key = draftKey ?: return@LaunchedEffect
        if (restoredKey != key && initialAccount == profile?.id) {
            try {
                val draft = localStore.load(key)
                if (title.isBlank()) title = draft.title
                if (body.isBlank()) body = draft.body
                if (draft.flair != null && flair == null) flair = draft.flair
                if (images.isEmpty() && savedPictures.isEmpty()) savedPictures.addAll(draft.images)
                restoredKey = key
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { restoredKey = key; autoStatus = "Could not restore a local draft." }
        }
    }
    val savedSnapshot = savedPictures.toList()
    LaunchedEffect(draftKey, restoredKey, title, body, flair, savedSnapshot, busy, published) {
        val key = draftKey
        if (key != null && restoredKey == key && initialAccount == profile?.id && !published && busy == null &&
            (title.isNotBlank() || body.isNotBlank() || savedSnapshot.isNotEmpty())) {
            kotlinx.coroutines.delay(650)
            try {
                localStore.save(key, com.aadil.novaupdater.community.RoomDraft(title, body, savedSnapshot, flair), chosen?.name ?: "Community ${communityId}")
                autoStatus = "Private draft saved. New picker images require Save with pictures."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { autoStatus = "Automatic draft save unavailable." }
        }
    }
    val allowed = profile?.acceptedRules == true && profile?.id == Supa.session?.userId && initialAccount == profile?.id
    val ok = allowed && communityId != null && chosen != null && title.trim().length >= 3 && (!isReview || rating in 1..5) && busy == null

    FullPage(if (editing != null) "Edit post" else if (isReview) "Review an update" else "New post", { nav.back() }, actions = {
        TextButton(enabled = ok, onClick = {
            if (profile?.acceptedRules != true) { nav.open(CPage.Rules); return@TextButton }
            busy = "Posting"
            postError = null
            scope.launch {
                try {
                    if (editing != null) {
                        CommunityRepo.editPost(editing.id, title, body, flair)
                        cvm.say("Saved")
                        nav.back()
                    } else {
                        val newId = CommunityRepo.createPost(context, communityId!!, if (isReview) "update_review" else "post", flair,
                            title, body, build.ifBlank { null }, if (isReview) rating else null, images.toList(),
                            preparedImages = savedPictures.toList()) { busy = it }
                        published = true
                        draftKey?.let { key -> try { localStore.delete(key) } catch (_: Exception) { } }
                        nav.replaceTop(CPage.OfPost(newId))
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    postError = "Server did not confirm the post. Your text and pictures remain in the composer. Check the room before retrying. " + (e.message?.take(160) ?: "")
                } finally {
                    busy = null
                }
            }
        }) { Text(busy ?: if (editing != null) "Save" else "Post", color = if (ok) Nova.Accent else Nova.TextFaint, fontWeight = FontWeight.Bold) }
    }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
            if (profile == null) {
                GlassCard {
                    Text("Sign in to publish", color = Nova.Amber, fontWeight = FontWeight.Bold)
                    Text("Your current account cannot publish this post.", color = Nova.TextDim)
                    TextButton(onClick = { nav.open(CPage.SignIn) }) { Text("Sign in") }
                }
            } else if (profile?.acceptedRules != true) {
                GlassCard {
                    Text("Accept the community rules before posting", color = Nova.Amber, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { nav.open(CPage.Rules) }) { Text("Read and accept rules") }
                }
            }
            postError?.let { Text(it, color = Nova.Amber, fontSize = 13.sp) }
            // Search all server results rather than truncating to the first 60.
            SmallChip(chosen?.name ?: "Pick a community") { if (editing == null && busy == null) pickCommunity = true }
            if (pickCommunity) AlertDialog(
                onDismissRequest = { pickCommunity = false },
                title = { Text("Choose community") },
                text = {
                    Column {
                        OutlinedTextField(communitySearch, { communitySearch = it.take(100) },
                            label = { Text("Search by name or codename") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (directoryLoading) CircularProgressIndicator(Modifier.padding(12.dp))
                        else if (directoryError) TextButton(onClick = { retry++ }) { Text("Directory unavailable · Retry") }
                        else if (communities.isEmpty()) Text("No matching communities", color = Nova.TextDim)
                        LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            items(communities, key = { it.id }) { c ->
                                TextButton(onClick = { communityId = c.id; chosenCommunity = c; pickCommunity = false }) {
                                    Text(c.name + if (c.id in members) "  · Joined" else "", modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { pickCommunity = false }) { Text("Close") } }
            )
            Spacer(Modifier.height(10.dp))
            if (editing == null && chosen?.isDevice == true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NovaSwitch(checked = isReview, onCheckedChange = { isReview = it; if (it && flair == null) flair = "Update" })
                    Spacer(Modifier.width(10.dp))
                    Text("This is a review of an update", color = Nova.Text, fontSize = 14.sp)
                }
                Spacer(Modifier.height(8.dp))
            }
            if (isReview) {
                Text("How is this build on your phone?", color = Nova.TextDim, fontSize = 13.sp)
                Row {
                    (1..5).forEach { i ->
                        IconButton(onClick = { if (editing == null) rating = i }) {
                            Icon(if (i <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder, "$i stars", tint = Nova.Amber)
                        }
                    }
                }
            }
            Box {
                SmallChip(flair ?: "Add a tag") { pickFlair = true }
                DropdownMenu(expanded = pickFlair, onDismissRequest = { pickFlair = false }) {
                    DropdownMenuItem(text = { Text("No tag") }, onClick = { flair = null; pickFlair = false })
                    FLAIRS.forEach { f -> DropdownMenuItem(text = { Text(f) }, onClick = { flair = f; pickFlair = false }) }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (editing == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallChip("Bug report template") {
                        flair = "Bug"
                        if (body.isBlank()) body = "Device & build:\nWhat happened:\nSteps to reproduce:\nExpected behaviour:\n"
                    }
                    SmallChip("Update feedback") {
                        flair = "Update"
                        if (chosen?.isDevice == true) isReview = true
                        if (body.isBlank()) body = "Build:\nWhat's improved:\nBattery/performance:\nAny problems:\n"
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            OutlinedTextField(title, { title = it.take(300) }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(body, { body = it.take(10000) }, label = { Text("Text (optional)") }, minLines = 6, modifier = Modifier.fillMaxWidth())
            if (editing == null) {
                Spacer(Modifier.height(8.dp))
                TextButton(enabled = communityId != null && busy == null, onClick = {
                    val id = communityId ?: return@TextButton
                    busy = "Reading draft"
                    scope.launch {
                        try {
                            val draft = localStore.load(id.toString())
                            if (title.isBlank()) title = draft.title
                            if (body.isBlank()) body = draft.body
                            if (flair == null) flair = draft.flair
                            savedPictures.addAll(draft.images.take((4 - images.size - savedPictures.size).coerceAtLeast(0)))
                            postError = "Private draft loaded. Pictures will only be uploaded if you explicitly Post."
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { postError = "Could not read local draft." }
                        finally { busy = null }
                    }
                }) { Text("Load private room draft (optional)") }
                TextButton(enabled = draftKey != null && initialAccount == profile?.id && busy == null, onClick = {
                    val key = draftKey ?: return@TextButton
                    busy = "Saving draft"
                    scope.launch {
                        try {
                            val prepared = savedPictures.toList() + images.map { uri -> CommunityRepo.prepareImage(context, uri) }
                            val draft = com.aadil.novaupdater.community.RoomDraft(title, body, prepared, flair)
                            require(com.aadil.novaupdater.community.RoomDraftCodec.valid(draft)) { "A prepared picture exceeds the 2 MB local draft limit." }
                            localStore.save(key, draft, chosen?.name ?: "Community ${communityId}")
                            savedPictures.clear(); savedPictures.addAll(prepared); images.clear()
                            autoStatus = "Private draft and pictures saved locally."
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { postError = e.message ?: "Could not save pictures locally." }
                        finally { busy = null }
                    }
                }) { Text("Save private draft with pictures") }
                autoStatus?.let { Text(it, color = Nova.TextDim, fontSize = 12.sp) }
                OutlinedTextField(build, { build = it.take(60) }, label = { Text("Build number") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Filled in from this phone. Clear it if your post isn't about this build.") })
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    savedPictures.forEachIndexed { i, bytes ->
                        Box(Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)).background(Nova.CardHigh)) {
                            val bmp by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, bytes) {
                                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                    runCatching { android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                                        android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap() }.getOrNull()
                                }
                            }
                            bmp?.let { androidx.compose.foundation.Image(it, "Saved draft picture", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                            IconButton(onClick = { if (busy == null && i in savedPictures.indices) savedPictures.removeAt(i) },
                                modifier = Modifier.align(Alignment.TopEnd).size(28.dp)) {
                                Icon(Icons.Rounded.Close, "Remove saved picture", tint = Color.White)
                            }
                        }
                    }
                    images.forEach { uri ->
                        Box(Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)).background(Nova.CardHigh)) {
                            UriThumb(uri)
                            IconButton(onClick = { images.remove(uri) }, modifier = Modifier.align(Alignment.TopEnd).size(28.dp)) {
                                Icon(Icons.Rounded.Close, "Remove picture", tint = Color.White)
                            }
                        }
                    }
                    if (images.size + savedPictures.size < 4) {
                        Box(
                            Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)).background(Nova.Card)
                                .clickable { if (busy == null) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.AddPhotoAlternate, "Add pictures", tint = Nova.TextDim) }
                    }
                }
                Text("Up to 4 pictures. Crop or remove names, account IDs, serials and private notices before posting. Original EXIF is removed during preparation.", color = Nova.TextDim, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun UriThumb(uri: Uri) {
    val context = LocalContext.current
    val bmp by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, uri) {
        value = runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { s ->
                    val o = android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 }
                    android.graphics.BitmapFactory.decodeStream(s, null, o)
                }
            }?.asImageBitmap()
        }.getOrNull()
    }
    bmp?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
}

// ---------------------------------------------------------------------------
// Sign-in, username, rules
// ---------------------------------------------------------------------------

@Composable
fun SignInPage(cvm: CommunityViewModel, nav: CNav) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf("start") }   // start, email, phone
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val signedIn by cvm.signedIn.collectAsState()

    LaunchedEffect(signedIn) { if (signedIn) nav.back() }

    fun run(block: suspend () -> Unit) {
        busy = true
        scope.launch {
            try { block() } catch (e: Exception) { cvm.say(e.message) } finally { busy = false }
        }
    }

    FullPage("Sign in", { nav.back() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(20.dp)) {
            Text("Join the community for your phone", color = Nova.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("You can browse the directory without an account. Available posting and membership features depend on the server.",
                color = Nova.TextDim, fontSize = 14.sp)
            Spacer(Modifier.height(20.dp))
            when (mode) {
                "email" -> {
                    OutlinedTextField(email, { email = it.trim() }, label = { Text("Email") }, singleLine = true, enabled = !codeSent,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                    if (codeSent) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(code, { code = it.filter(Char::isDigit).take(8) }, label = { Text("Code from the email") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(12.dp))
                    GradientButton(if (codeSent) "Sign in" else "Email me a code", Modifier.fillMaxWidth(), enabled = !busy && email.contains("@")) {
                        run {
                            if (!codeSent) { CommunityRepo.sendEmailCode(email); codeSent = true }
                            else { CommunityRepo.verifyEmailCode(email, code); cvm.afterSignIn() }
                        }
                    }
                    TextButton(onClick = { mode = "start"; codeSent = false; code = "" }) { Text("Other ways to sign in") }
                }
                "phone" -> {
                    OutlinedTextField(phone, { phone = it }, label = { Text("Phone number with country code, like +92 300 1234567") }, singleLine = true,
                        enabled = !codeSent, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                    if (codeSent) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(code, { code = it.filter(Char::isDigit).take(8) }, label = { Text("Code from the text") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(12.dp))
                    val normalized = "+" + phone.filter(Char::isDigit)
                    GradientButton(if (codeSent) "Sign in" else "Text me a code", Modifier.fillMaxWidth(), enabled = !busy && normalized.length >= 9) {
                        run {
                            if (!codeSent) { CommunityRepo.sendPhoneCode(normalized); codeSent = true }
                            else { CommunityRepo.verifyPhoneCode(normalized, code); cvm.afterSignIn() }
                        }
                    }
                    TextButton(onClick = { mode = "start"; codeSent = false; code = "" }) { Text("Other ways to sign in") }
                }
                else -> {
                    if (SignInOptions.google) {
                        GradientButton("Continue with Google", Modifier.fillMaxWidth(), enabled = !busy) {
                            run {
                                GoogleSignIn.signIn(context.findActivity() ?: context)
                                cvm.afterSignIn()
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (SignInOptions.apple) {
                        OutlineButton("Continue with Apple", Modifier.fillMaxWidth()) { BrowserSignIn.start(context, "apple") }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (SignInOptions.email) {
                        OutlineButton("Continue with email", Modifier.fillMaxWidth(), icon = Icons.Rounded.Email) { mode = "email" }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (SignInOptions.phone) {
                        OutlineButton("Continue with phone number", Modifier.fillMaxWidth(), icon = Icons.Rounded.Phone) { mode = "phone" }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (SignInOptions.usernameOnly) {
                        TextButton(enabled = !busy, onClick = { run { CommunityRepo.signInAnonymously(); cvm.afterSignIn() } }) {
                            Text("Just pick a username", color = Nova.Accent)
                        }
                        Text("A username-only account lives on this phone. Add an email later in your account so you don't lose it.",
                            color = Nova.TextFaint, fontSize = 12.sp)
                    }
                    if (busy) CircularProgressIndicator(color = Nova.Accent, modifier = Modifier.padding(top = 12.dp).size(26.dp))
                    Spacer(Modifier.height(18.dp))
                    Text("By signing in you agree to the community rules.", color = Nova.TextFaint, fontSize = 12.sp,
                        modifier = Modifier.clickable { nav.open(CPage.Rules) })
                }
            }
        }
    }
}

/** First sign-in: pick a public username. */
@Composable
fun PickUsernameDialog(cvm: CommunityViewModel) {
    var name by remember { mutableStateOf("") }
    var available by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(name) {
        available = null
        if (name.length >= 3) {
            kotlinx.coroutines.delay(400)
            available = runCatching { CommunityRepo.usernameAvailable(name) }.getOrNull()
        }
    }
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Pick a username") },
        text = {
            Column {
                Text("This is the name people see on your posts. 3 to 20 letters, numbers or _. It can't be changed later.", fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(name, { name = it.filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(20) }, singleLine = true,
                    prefix = { Text("u/") },
                    supportingText = {
                        when (available) {
                            true -> Text("Available", color = Nova.Green)
                            false -> Text("Taken or not allowed", color = Nova.Red)
                            null -> {}
                        }
                    })
            }
        },
        confirmButton = { TextButton(enabled = available == true, onClick = { cvm.createProfile(name) {} }) { Text("Continue") } },
        dismissButton = { TextButton(onClick = { cvm.signOut() }) { Text("Cancel and sign out") } },
    )
}

@Composable
fun RulesPage(cvm: CommunityViewModel, nav: CNav) {
    val profile by cvm.profile.collectAsState()
    var agree by remember { mutableStateOf(false) }
    FullPage("Community rules", { nav.back() }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text(COMMUNITY_RULES, color = Nova.Text, fontSize = 15.sp, lineHeight = 22.sp)
            Spacer(Modifier.height(10.dp))
            Text("Full terms: xyperota.com/community/terms", color = Nova.TextDim, fontSize = 13.sp)
        }
        val p = profile
        if (p != null && !p.acceptedRules) {
            Column(Modifier.fillMaxWidth().background(Nova.Card).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { agree = !agree }) {
                    Checkbox(checked = agree, onCheckedChange = { agree = it })
                    Text("I've read the rules and will follow them", color = Nova.Text, fontSize = 14.sp)
                }
                GradientButton("Agree and continue", Modifier.fillMaxWidth(), enabled = agree) {
                    cvm.act(then = { cvm.refresh(); nav.back() }) {
                        CommunityRepo.acceptRules()
                        if (CommunityRepo.myProfile()?.acceptedRules != true) {
                            throw Supa.ApiError(0, "Could not confirm rules acceptance. Please retry.")
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// People
// ---------------------------------------------------------------------------

@Composable
fun UserPage(username: String, cvm: CommunityViewModel, nav: CNav) {
    val me by cvm.profile.collectAsState()
    var p by remember { mutableStateOf<Profile?>(null) }
    var following by remember { mutableStateOf(false) }
    var followers by remember { mutableStateOf(0) }
    var reporting by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    var banning by remember { mutableStateOf(false) }
    LaunchedEffect(username) {
        p = runCatching { CommunityRepo.profileByName(username) }.getOrNull()
        p?.let { u ->
            following = runCatching { CommunityRepo.isFollowing(u.id) }.getOrDefault(false)
            followers = runCatching { CommunityRepo.followerCount(u.id) }.getOrDefault(0)
        }
    }
    FullPage("u/$username", { nav.back() }) {
        val u = p
        if (u == null) {
            Text("Loading, or this account was deleted.", color = Nova.TextDim, modifier = Modifier.padding(20.dp))
            return@FullPage
        }
        Box(Modifier.weight(1f)) {
            PostList(cvm, nav, Feed.ByUser(u.id), Sort.NEW, 0, "No posts yet.", header = {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(u.username, 52)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(u.displayName ?: u.username, color = Nova.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("u/${u.username}${if (u.isAdmin) " · admin" else ""}", color = Nova.TextDim, fontSize = 13.sp)
                        }
                    }
                    u.bio?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Nova.Text, fontSize = 14.sp) }
                    Spacer(Modifier.height(8.dp))
                    Text(listOfNotNull(u.deviceName, "${u.karma} karma", "$followers followers", "joined ${ago(u.createdAt)} ago").joinToString(" · "),
                        color = Nova.TextDim, fontSize = 12.sp)
                    if (me != null && me?.id != u.id) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (following) OutlineButton("Following") {
                                following = false; followers--
                                cvm.act { CommunityRepo.setFollowing(u.id, false) }
                            } else PillButton("Follow") {
                                following = true; followers++
                                cvm.act { CommunityRepo.setFollowing(u.id, true) }
                            }
                            SmallChip("Report") { reporting = true }
                            SmallChip("Block") { confirmBlock = true }
                            if (me?.isAdmin == true) SmallChip("Ban") { banning = true }
                        }
                    }
                }
            })
        }
    }
    p?.let { u ->
        if (reporting) ReportDialog("user", u.id, cvm) { reporting = false }
        if (confirmBlock) ConfirmDialog("Block u/${u.username}?", "You won't see their posts or comments, and they can't follow you.", "Block", { confirmBlock = false }) {
            confirmBlock = false
            cvm.act(success = "Blocked u/${u.username}", then = { nav.back() }) { CommunityRepo.block(u.id) }
        }
        if (banning) BanDialog(u, null, cvm) { banning = false }
    }
}

@Composable
fun Avatar(name: String, size: Int) {
    val colors = listOf(Color(0xFF6C63FF), Color(0xFF00B894), Color(0xFFE17055), Color(0xFF0984E3), Color(0xFFD63031), Color(0xFFFDCB6E))
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(colors[(name.hashCode() and 0x7fffffff) % colors.size]),
        contentAlignment = Alignment.Center,
    ) { Text(name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size / 2.4).sp) }
}

@Composable
fun BanDialog(u: Profile, communityId: Long?, cvm: CommunityViewModel, onDone: () -> Unit) {
    var days by remember { mutableStateOf<Int?>(7) }
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (communityId == null) "Ban u/${u.username} everywhere" else "Ban u/${u.username} from this community") },
        text = {
            Column {
                listOf(1, 7, 30, null).forEach { d ->
                    Row(Modifier.fillMaxWidth().clickable { days = d }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = days == d, onClick = { days = d })
                        Text(if (d == null) "Permanently" else "$d days")
                    }
                }
                OutlinedTextField(reason, { reason = it.take(300) }, label = { Text("Reason (they see this)") })
            }
        },
        confirmButton = {
            TextButton(enabled = reason.isNotBlank(), onClick = {
                onDone()
                cvm.act(success = "Banned u/${u.username}") { CommunityRepo.ban(u.id, communityId, days, reason) }
            }) { Text("Ban", color = Nova.Red) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------------------
// Inbox and account
// ---------------------------------------------------------------------------

@Composable
fun InboxPage(cvm: CommunityViewModel, nav: CNav) {
    var items by remember { mutableStateOf<List<Notice>?>(null) }
    LaunchedEffect(Unit) {
        items = runCatching { CommunityRepo.notices() }.getOrDefault(emptyList())
        runCatching { CommunityRepo.markAllRead() }
        cvm.refreshUnread()
    }
    FullPage("Inbox", { nav.back() }) {
        val list = items
        if (list == null) { CircularProgressIndicator(color = Nova.Accent, modifier = Modifier.padding(30.dp)); return@FullPage }
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            if (list.isEmpty()) item { Text("Nothing yet. Replies to your posts and comments show up here.", color = Nova.TextDim) }
            items(list, key = { it.id }) { n ->
                GlassCard(padding = PaddingValues(14.dp), onClick = { n.postId?.let { nav.open(CPage.OfPost(it)) } ?: n.actor?.let { nav.open(CPage.OfUser(it)) } }) {
                    Text(n.text, color = if (n.read) Nova.TextDim else Nova.Text, fontSize = 14.sp, fontWeight = if (n.read) FontWeight.Normal else FontWeight.SemiBold,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(ago(n.createdAt), color = Nova.TextFaint, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
fun AccountPage(cvm: CommunityViewModel, nav: CNav) {
    val context = LocalContext.current
    val profile by cvm.profile.collectAsState()
    var tab by remember { mutableStateOf("Profile") }
    var displayName by remember(profile) { mutableStateOf(profile?.displayName.orEmpty()) }
    var bio by remember(profile) { mutableStateOf(profile?.bio.orEmpty()) }
    var blocked by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var notify by remember { mutableStateOf(CommunityInboxWorker.enabled(context)) }
    var deleteStep by remember { mutableStateOf(0) }
    var addEmail by remember { mutableStateOf("") }
    var emailCode by remember { mutableStateOf("") }
    var emailSent by remember { mutableStateOf(false) }
    LaunchedEffect(tab) { if (tab == "Settings") blocked = runCatching { CommunityRepo.blocked() }.getOrDefault(emptyList()) }

    val p = profile
    FullPage(p?.let { "u/${it.username}" } ?: "Your account", { nav.back() }) {
        if (p == null) { Text("Not signed in.", color = Nova.TextDim, modifier = Modifier.padding(20.dp)); return@FullPage }
        Column(Modifier.padding(horizontal = 16.dp)) {
            SegmentedToggle(listOf("Profile", "My posts", "Saved", "Settings"), tab, { it }) { tab = it }
            Spacer(Modifier.height(8.dp))
        }
        when (tab) {
            "My posts" -> Box(Modifier.weight(1f)) { PostList(cvm, nav, Feed.ByUser(p.id), Sort.NEW, 0, "You haven't posted yet.") }
            "Saved" -> Box(Modifier.weight(1f)) { PostList(cvm, nav, Feed.Saved, Sort.NEW, 0, "Posts you save show up here.") }
            "Settings" -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Notifications", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                            Text("Replies, follows and posts in communities where you turned the bell on. Checked about every 30 minutes.",
                                color = Nova.TextDim, fontSize = 12.sp)
                        }
                        NovaSwitch(checked = notify, onCheckedChange = { notify = it; CommunityInboxWorker.setEnabled(context, it) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (Supa.session?.anonymous == true) {
                    GlassCard {
                        Text("Keep this account", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text("Your account only lives on this phone. Add an email so you can sign in again after a reset.", color = Nova.TextDim, fontSize = 12.sp)
                        OutlinedTextField(addEmail, { addEmail = it.trim() }, label = { Text("Email") }, singleLine = true, enabled = !emailSent)
                        if (emailSent) OutlinedTextField(emailCode, { emailCode = it.filter(Char::isDigit).take(8) }, label = { Text("Code from the email") }, singleLine = true)
                        TextButton(onClick = {
                            if (!emailSent) cvm.act(success = "Check your email for a code", then = { emailSent = true }) { CommunityRepo.addEmailToAccount(addEmail) }
                            else cvm.act(success = "Email added", then = { cvm.refresh() }) { CommunityRepo.verifyEmailChange(addEmail, emailCode) }
                        }) { Text(if (emailSent) "Confirm" else "Send code") }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                GlassCard {
                    Text("Blocked accounts", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                    if (blocked.isEmpty()) Text("Nobody.", color = Nova.TextDim, fontSize = 13.sp)
                    blocked.forEach { (id, name) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("u/$name", color = Nova.Text, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                cvm.act(success = "Unblocked u/$name", then = { blocked = blocked.filter { it.first != id } }) { CommunityRepo.unblock(id) }
                            }) { Text("Unblock") }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                GlassCard {
                    Text("Signed in" + (Supa.session?.email?.let { " as $it" } ?: ""), color = Nova.TextDim, fontSize = 13.sp)
                    TextButton(onClick = { cvm.signOut(); nav.back() }) { Text("Sign out") }
                    TextButton(onClick = { nav.open(CPage.Rules) }) { Text("Community rules") }
                    TextButton(onClick = { deleteStep = 1 }) { Text("Delete my account", color = Nova.Red) }
                }
            }
            else -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.username, 52)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("u/${p.username}", color = Nova.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(listOfNotNull(p.deviceName, "${p.karma} karma").joinToString(" · "), color = Nova.TextDim, fontSize = 13.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(displayName, { displayName = it.take(40) }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(bio, { bio = it.take(300) }, label = { Text("About you") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Phone: ${cvm.phoneName.ifBlank { "unknown" }} (${cvm.codename.ifBlank { "?" }})", color = Nova.TextDim, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                GradientButton("Save", Modifier.fillMaxWidth()) {
                    cvm.act(success = "Saved", then = { cvm.refresh() }) {
                        CommunityRepo.updateProfile(displayName, bio, cvm.codename.ifBlank { null }, cvm.phoneName.ifBlank { null })
                    }
                }
            }
        }
    }
    if (deleteStep == 1) ConfirmDialog(
        "Delete your account?",
        "This deletes your account, your profile, every post, comment and picture you shared, your votes and your follows. It can't be undone.",
        "Continue", { deleteStep = 0 },
    ) { deleteStep = 2 }
    if (deleteStep == 2) ConfirmDialog("Are you sure?", "Your account and everything you posted will be deleted now.", "Delete everything", { deleteStep = 0 }) {
        deleteStep = 0
        cvm.deleteAccount { nav.back() }
    }
}

// ---------------------------------------------------------------------------
// Moderator and admin tools
// ---------------------------------------------------------------------------

@Composable
fun ModToolsPage(cvm: CommunityViewModel, nav: CNav) {
    val profile by cvm.profile.collectAsState()
    var tab by remember { mutableStateOf("Reports") }
    var reports by remember { mutableStateOf<List<Report>?>(null) }
    var log by remember { mutableStateOf<List<String>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(tab, reload) {
        when (tab) {
            "Reports" -> reports = runCatching { CommunityRepo.openReports() }.getOrDefault(emptyList())
            "Log" -> log = runCatching { CommunityRepo.modLog() }.getOrDefault(emptyList())
        }
    }
    val admin = profile?.isAdmin == true
    FullPage("Mod tools", { nav.back() }) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            SegmentedToggle(if (admin) listOf("Reports", "Log", "Admin") else listOf("Reports", "Log"), tab, { it }) { tab = it }
            Spacer(Modifier.height(8.dp))
        }
        when (tab) {
            "Log" -> LazyColumn(contentPadding = PaddingValues(16.dp)) {
                if (log.isEmpty()) item { Text("No moderator actions yet.", color = Nova.TextDim) }
                items(log) { line -> Text(line, color = Nova.TextDim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp)) }
            }
            "Admin" -> AdminPanel(cvm)
            else -> {
                val list = reports
                if (list == null) { CircularProgressIndicator(color = Nova.Accent, modifier = Modifier.padding(30.dp)); return@FullPage }
                // One card per reported thing, with how many reports it has.
                val grouped = list.groupBy { it.targetType to it.targetId }
                LazyColumn(contentPadding = PaddingValues(16.dp)) {
                    if (grouped.isEmpty()) item { Text("No open reports. Nice.", color = Nova.TextDim) }
                    items(grouped.entries.toList(), key = { "${it.key.first}:${it.key.second}" }) { (key, rs) ->
                        ReportCard(key.first, key.second, rs, cvm, nav, admin) { reload++ }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportCard(type: String, targetId: String, reports: List<Report>, cvm: CommunityViewModel, nav: CNav, admin: Boolean, onHandled: () -> Unit) {
    var preview by remember { mutableStateOf("Loading…") }
    var authorId by remember { mutableStateOf<String?>(null) }
    var author by remember { mutableStateOf<Profile?>(null) }
    var postId by remember { mutableStateOf<Long?>(null) }
    var communityId by remember { mutableStateOf<Long?>(null) }
    var banning by remember { mutableStateOf(false) }
    LaunchedEffect(type, targetId) { try {
        when (type) {
            "post" -> CommunityRepo.post(targetId.toLong())?.let { p ->
                preview = p.title + (if (p.body.isNotBlank()) "\n" + p.body.take(200) else "")
                authorId = p.authorId; postId = p.id; communityId = p.communityId
            } ?: run { preview = "(deleted)" }
            "comment" -> CommunityRepo.commentById(targetId.toLong())?.let { c ->
                preview = c.body.take(300); authorId = c.authorId; postId = c.postId
                communityId = CommunityRepo.post(c.postId)?.communityId
            } ?: run { preview = "(deleted)" }
            "user" -> { authorId = targetId }
        }
        authorId?.let { author = runCatching { CommunityRepo.profileById(it) }.getOrNull() }
        if (type == "user") preview = author?.let { "u/${it.username}" + (it.bio?.let { b -> "\n$b" } ?: "") } ?: "(deleted account)"
    } catch (e: Exception) { preview = e.message ?: "Couldn't load" } }
    GlassCard(padding = PaddingValues(14.dp), onClick = { postId?.let { nav.open(CPage.OfPost(it)) } }) {
        Text("${type.replaceFirstChar { it.uppercase() }} · ${reports.size} report${if (reports.size == 1) "" else "s"} · ${ago(reports.first().createdAt)}",
            color = Nova.Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(reports.map { r -> REPORT_REASONS.firstOrNull { it.first == r.reason }?.second ?: r.reason }.distinct().joinToString(" · "),
            color = Nova.TextDim, fontSize = 12.sp)
        reports.mapNotNull { it.details }.take(3).forEach { Text("“$it”", color = Nova.TextFaint, fontSize = 12.sp) }
        Spacer(Modifier.height(6.dp))
        Text(preview, color = Nova.Text, fontSize = 14.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
        author?.let { Text("by u/${it.username}", color = Nova.TextDim, fontSize = 12.sp) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (type != "user") TextButton(onClick = {
                cvm.act(success = "Removed", then = { onHandled() }) {
                    if (type == "post") CommunityRepo.modPost(targetId.toLong(), removed = true, reason = "Removed after reports")
                    else CommunityRepo.modComment(targetId.toLong(), true, "Removed after reports")
                }
            }) { Text("Remove", color = Nova.Red) }
            TextButton(onClick = { cvm.act(success = "Kept, reports closed", then = { onHandled() }) { CommunityRepo.dismiss(type, targetId) } }) { Text("Keep") }
            if (author != null) TextButton(onClick = { banning = true }) { Text("Ban author") }
        }
    }
    author?.let { a -> if (banning) BanDialog(a, if (admin && type == "user") null else communityId, cvm) { banning = false; onHandled() } }
}

@Composable
private fun AdminPanel(cvm: CommunityViewModel) {
    var communities by remember { mutableStateOf<List<Community>>(emptyList()) }
    var modName by remember { mutableStateOf("") }
    var modCommunity by remember { mutableStateOf<Community?>(null) }
    var pick by remember { mutableStateOf(false) }
    var slug by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var about by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { communities = runCatching { CommunityRepo.communities() }.getOrDefault(emptyList()) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        GlassCard {
            Text("Moderators", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            Text("Make someone a moderator of one community. They need an account.", color = Nova.TextDim, fontSize = 12.sp)
            OutlinedTextField(modName, { modName = it.trim() }, label = { Text("Username") }, singleLine = true, prefix = { Text("u/") })
            Box {
                SmallChip(modCommunity?.name ?: "Pick a community") { pick = true }
                DropdownMenu(expanded = pick, onDismissRequest = { pick = false }) {
                    communities.forEach { c -> DropdownMenuItem(text = { Text(c.name) }, onClick = { modCommunity = c; pick = false }) }
                }
            }
            Row {
                TextButton(enabled = modName.isNotBlank() && modCommunity != null, onClick = {
                    cvm.act(success = "u/$modName is now a moderator") { CommunityRepo.setModerator(modName, modCommunity!!.id, true) }
                }) { Text("Make moderator") }
                TextButton(enabled = modName.isNotBlank() && modCommunity != null, onClick = {
                    cvm.act(success = "Removed u/$modName as moderator") { CommunityRepo.setModerator(modName, modCommunity!!.id, false) }
                }) { Text("Remove", color = Nova.Red) }
            }
        }
        Spacer(Modifier.height(10.dp))
        GlassCard {
            Text("New topic community", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            Text("Phone communities start by themselves. Use this for topics like \"HyperOS 4 beta\".", color = Nova.TextDim, fontSize = 12.sp)
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name") }, singleLine = true)
            OutlinedTextField(slug, { slug = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '-' || ch == '_' }.take(32) },
                label = { Text("Short address, like hyperos4-beta") }, singleLine = true)
            OutlinedTextField(about, { about = it.take(1000) }, label = { Text("Description") }, minLines = 2)
            TextButton(enabled = slug.length >= 2 && name.length >= 2, onClick = {
                cvm.act(success = "Created $name", then = { communities = CommunityRepo.communities(); slug = ""; name = ""; about = "" }) {
                    CommunityRepo.createTopic(slug, name, about)
                }
            }) { Text("Create") }
        }
    }
}
