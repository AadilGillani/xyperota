package com.aadil.novaupdater.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.community.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DirectoryDraftPage(id: String, roomName: String, cvm: CommunityViewModel, nav: CNav) {
    val profile by cvm.profile.collectAsState()
    if (!canViewLocalDraft(id, profile?.id)) {
        FullPage("Private draft", { nav.back() }) {
            Text("This draft belongs to another account.", color = Nova.TextDim, modifier = Modifier.padding(16.dp))
        }
        return
    }
    val context = LocalContext.current
    val store = remember { RoomDraftStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var title by rememberSaveable(id) { mutableStateOf("") }
    var body by rememberSaveable(id) { mutableStateOf("") }
    val images = remember(id) { mutableStateListOf<ByteArray>() }
    var busy by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmPublish by remember { mutableStateOf(false) }
    val directory by cvm.directory.collectAsState()
    val active by cvm.signedIn.collectAsState()
    val user = if (active) Supa.session?.userId else null
    var liveAllowed by remember(id, directory, user) { mutableStateOf(false) }
    LaunchedEffect(id, directory, user) { liveAllowed = UuidRoomPublisher.available(directory, id) }
    var loaded by rememberSaveable(id) { mutableStateOf(false) }
    var autoStatus by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        try {
            val prior = store.load(id)
            if (!loaded) { title = prior.title; body = prior.body; loaded = true }
            images.clear(); images.addAll(prior.images)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { status = "Could not read the saved draft. You can create a new one." }
        finally { busy = false }
    }
    val snapshot = images.toList()
    LaunchedEffect(id, title, body, snapshot, busy, loaded) {
        if (!busy && loaded && (title.isNotBlank() || body.isNotBlank() || snapshot.isNotEmpty())) {
            kotlinx.coroutines.delay(550)
            try { store.save(id, RoomDraft(title, body, snapshot), roomName); autoStatus = "Saved privately on this device." }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { autoStatus = "Automatic draft save unavailable. Use Save private draft." }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
        if (uris.isNotEmpty() && !busy) {
            busy = true
            scope.launch {
                try {
                    var refused = 0
                    for (uri in uris.take(4 - images.size)) {
                        val jpeg = try { CommunityRepo.prepareImage(context, uri) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { null }
                        if (jpeg == null || !RoomDraftCodec.valid(RoomDraft(images = listOf(jpeg)))) refused++
                        else images.add(jpeg)
                    }
                    status = if (refused > 0) "Some images could not be prepared or exceeded the 2 MB draft limit." else "Images prepared locally. Nothing uploaded."
                } finally { busy = false }
            }
        }
    }
    FullPage(if (liveAllowed) "New post" else "New post · private draft", { nav.back() }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassCard {
                Text(roomName, color = Nova.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(if (liveAllowed) "Live publishing available · draft not submitted" else "Local draft only · not submitted",
                    color = if (liveAllowed) Nova.Green else Nova.Amber, fontWeight = FontWeight.SemiBold)
                Text(if (liveAllowed) "Save a local draft, or explicitly publish to this verified live room. Published text and pictures are visible under its server rules."
                     else "The current room or account does not have a verified publishing path. Text and pictures saved here stay in this app's private storage; they are not visible to other members.",
                     color = Nova.TextDim, fontSize = 13.sp)
            }
            OutlinedTextField(title, { title = it.take(300) }, label = { Text("Post title") }, modifier = Modifier.fillMaxWidth(), enabled = !busy,
                supportingText = { Text("${title.length}/300") })
            Text("Optional post templates", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DraftTemplate.entries.forEach { template ->
                    OutlinedButton(onClick = {
                        val next = template.addTo(body)
                        if (next != null) body = next else status = "Not enough space to add this template."
                    }, enabled = !busy) { Text(template.label) }
                }
            }
            Text("Device/build fields are optional and editable. No device identifiers are collected or inserted.", color = Nova.TextDim, fontSize = 12.sp)
            OutlinedTextField(body, { body = it.take(10000) }, label = { Text("Write your post") }, modifier = Modifier.fillMaxWidth(), minLines = 6, enabled = !busy,
                supportingText = { Text("${body.length}/10000") })
            Text("Pictures · ${images.size}/4", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                images.forEachIndexed { i, bytes ->
                    Box(Modifier.size(100.dp).clip(RoundedCornerShape(14.dp)).background(Nova.CardHigh)) {
                        val bitmap by produceState<ImageBitmap?>(null, bytes) {
                            value = withContext(Dispatchers.Default) {
                                runCatching {
                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                                        BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
                                }.getOrNull()
                            }
                        }
                        bitmap?.let { Image(it, "Local draft picture ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        IconButton(onClick = { if (!busy && i in images.indices) images.removeAt(i) },
                            modifier = Modifier.align(Alignment.TopEnd).size(30.dp)) {
                            Icon(Icons.Rounded.Close, "Remove picture ${i + 1}", tint = Nova.Text)
                        }
                    }
                }
                if (images.size < 4) {
                    OutlinedButton(enabled = !busy, onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.size(100.dp), contentPadding = PaddingValues(8.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.AddPhotoAlternate, null)
                            Text("Add image", fontSize = 10.sp)
                        }
                    }
                }
            }
            Text("Pictures are resized and re-encoded as JPEG without original EXIF metadata. Maximum four, 2 MB per prepared picture.", color = Nova.TextDim, fontSize = 12.sp)
            Button(enabled = !busy && (title.isNotBlank() || body.isNotBlank() || images.isNotEmpty()), onClick = {
                busy = true
                scope.launch {
                    try {
                        store.save(id, RoomDraft(title, body, images.toList()), roomName)
                        status = "Draft saved on this device. Nothing was published."
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = "Could not save draft. Please try again." }
                    finally { busy = false }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Working…" else "Save private draft") }
            if (liveAllowed) {
                Button(enabled = !busy && UuidRoomPublisher.validPublish(RoomDraft(title, body, images.toList())),
                    onClick = { confirmPublish = true }, modifier = Modifier.fillMaxWidth()) { Text("Publish to live community") }
            }
            if (confirmPublish) AlertDialog(onDismissRequest = { confirmPublish = false },
                title = { Text("Publish to $roomName?") },
                text = { Text("The title, text and ${images.size} prepared pictures will be submitted to the live community under your signed-in account.") },
                confirmButton = { TextButton(onClick = {
                    confirmPublish = false; busy = true; status = "Checking account and room"
                    scope.launch {
                        val draft = RoomDraft(title, body, images.toList())
                        try {
                            store.save(id, draft, roomName)
                            val post = UuidRoomPublisher.publish(directory, id, draft) { status = it }
                            // Receipt already confirmed. Cleanup failure must never invite another publish.
                            try { store.delete(id) } catch (_: Exception) { }
                            cvm.say("Published to this room · $post. Refresh to see your post.")
                            nav.back()
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { status = "The server did not confirm publication. Draft kept; check the room before retrying. " + (e.message?.take(140) ?: "") }
                        finally { busy = false }
                    }
                }) { Text("Publish") } }, dismissButton = { TextButton(onClick = { confirmPublish = false }) { Text("Cancel") } })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy && (title.isNotBlank() || body.isNotBlank()), onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("Community draft", listOf(title, body).filter { it.isNotBlank() }.joinToString("\n\n")))
                    status = "Draft text copied (pictures remain local)."
                }, modifier = Modifier.weight(1f)) { Text("Copy text") }
                OutlinedButton(enabled = !busy, onClick = { confirmClear = true }, modifier = Modifier.weight(1f)) { Text("Clear draft") }
            }
            status?.let { Text(it, color = Nova.TextDim, fontSize = 13.sp) }
            autoStatus?.let { Text(it, color = Nova.TextDim, fontSize = 12.sp) }
            if (confirmClear) AlertDialog(
                onDismissRequest = { confirmClear = false }, title = { Text("Delete this private draft?") },
                text = { Text("This removes the draft text and saved pictures for this room from this app.") },
                confirmButton = { TextButton(onClick = {
                    confirmClear = false; busy = true
                    scope.launch {
                        try { store.delete(id); title = ""; body = ""; images.clear(); autoStatus = null; status = "Draft deleted." }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { status = "Could not delete the draft." }
                        finally { busy = false }
                    }
                }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** Category-specific community proposal. Only the checked legacy admin RPC can create a live custom topic. */
@Composable
internal fun CreateGroupPage(sectionName: String, cvm: CommunityViewModel, nav: CNav) {
    val context = LocalContext.current
    val prefs = remember { context.applicationContext.getSharedPreferences("community_proposals", Context.MODE_PRIVATE) }
    val profile by cvm.profile.collectAsState()
    val directory by cvm.directory.collectAsState()
    val choices = listOf(HubSection.TOPICS, HubSection.ACTIVE, HubSection.EOL, HubSection.UNKNOWN, HubSection.ANDROID, HubSection.HYPEROS)
    var section by rememberSaveable { mutableStateOf(choices.firstOrNull { it.name == sectionName }?.name ?: HubSection.TOPICS.name) }
    var name by rememberSaveable { mutableStateOf("") }
    var slug by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(section) {
        name = prefs.getString("$section/name", "").orEmpty()
        slug = prefs.getString("$section/slug", "").orEmpty()
        description = prefs.getString("$section/description", "").orEmpty()
        result = if (name.isNotBlank()) "Saved proposal loaded from this device." else null
    }
    val adminCreate = directory == Directory.Standard && profile?.isAdmin == true && section == HubSection.TOPICS.name
    val valid = CommunityCatalog.validateProposal(slug, name, description)
    FullPage("Create a community", { nav.back() }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassCard {
                Text("Start a focused group", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Nova.Text)
                Text(if (adminCreate) "Admin · live public topic creation available through the existing server-checked RPC."
                    else "Private proposal only. Creating a live device, version or user community requires an approved server write contract and moderation.",
                    color = if (adminCreate) Nova.Green else Nova.Amber, fontSize = 13.sp)
            }
            Text("Choose its section", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                choices.forEach { choice -> FilterChip(selected = section == choice.name, onClick = { if (!busy) section = choice.name }, label = { Text(choice.label) }) }
            }
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("Display name") }, modifier = Modifier.fillMaxWidth(), enabled = !busy)
            OutlinedTextField(slug, { slug = it.lowercase().take(32) }, label = { Text("Custom group identifier") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy,
                supportingText = { Text("2–32 lowercase letters/numbers, hyphens or underscores. Official device and OS namespaces are reserved.") })
            OutlinedTextField(description, { description = it.take(1000) }, label = { Text("Purpose and description") }, modifier = Modifier.fillMaxWidth(), minLines = 4, enabled = !busy)
            if (!valid && (name.isNotBlank() || slug.isNotBlank())) Text("Use a valid, non-reserved identifier and display name.", color = Nova.Amber, fontSize = 12.sp)
            Button(enabled = valid && !busy, onClick = {
                if (adminCreate) {
                    busy = true
                    scope.launch {
                        try {
                            CommunityRepo.createTopic(slug, name.trim(), description.trim())
                            cvm.refresh()
                            cvm.say("Community created on server.")
                            nav.back()
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { result = "Server did not confirm creation. Check the directory before retrying." }
                        finally { busy = false }
                    }
                } else {
                    prefs.edit().putString("$section/name", name.trim()).putString("$section/slug", slug)
                        .putString("$section/description", description.trim()).apply()
                    result = "Proposal saved locally in ${choices.first { it.name == section }.label}. Not created on server."
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Working…" else if (adminCreate) "Create live public topic" else "Save private proposal") }
            result?.let { Text(it, color = Nova.TextDim, fontSize = 13.sp) }
        }
    }
}

@Composable
internal fun DraftCenterPage(cvm: CommunityViewModel, nav: CNav) {
    val context = LocalContext.current
    val store = remember { RoomDraftStore(context) }
    val scope = rememberCoroutineScope()
    val profile by cvm.profile.collectAsState()
    val directory by cvm.directory.collectAsState()
    var drafts by remember { mutableStateOf<List<LocalDraftSummary>>(emptyList()) }
    var query by rememberSaveable { mutableStateOf("") }
    var reload by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var deleting by remember { mutableStateOf<LocalDraftSummary?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val visible = nav.stack.lastOrNull() == CPage.Drafts
    LaunchedEffect(visible, reload) {
        if (visible) {
            loading = true
            error = null
            try { drafts = store.list() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Saved drafts could not be listed." }
            finally { loading = false }
        }
    }
    FullPage("Private drafts", { nav.back() }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                GlassCard {
                    Text("Your unsent work", color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                    Text("These drafts are stored only in this app's private device storage. They are never public unless a signed-in user explicitly publishes through a verified server path.", color = Nova.TextDim, fontSize = 13.sp)
                    TextButton(onClick = { reload++ }, enabled = !loading) { Text("Refresh drafts") }
                }
                OutlinedTextField(query, { query = it.take(100) }, label = { Text("Search draft or community") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (loading) CircularProgressIndicator(Modifier.padding(10.dp))
                error?.let { Text(it, color = Nova.Amber) }
            }
            val results = drafts.filter { canViewLocalDraft(it.roomId, profile?.id) && (it.title.contains(query, true) || it.roomName.contains(query, true)) }
            if (!loading && results.isEmpty()) item { Text("No matching saved drafts. Open a room and start a post.", color = Nova.TextDim) }
            items(results, key = { it.roomId }) { draft ->
                GlassCard {
                    Text(draft.title.ifBlank { "Untitled draft" }, fontWeight = FontWeight.SemiBold, color = Nova.Text)
                    Text(draft.roomName, color = Nova.Accent, fontSize = 13.sp)
                    Text("${draft.imageCount} saved pictures · " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(draft.updatedAt)), color = Nova.TextDim, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            val parts = draft.roomId.split('/')
                            val numeric = if (parts.size == 3 && parts[0] == "legacy" && profile?.id == parts[1] && directory == Directory.Standard)
                                numericCommunityId(parts[2]) else null
                            if (numeric != null) nav.open(CPage.Compose(numeric))
                            else if (canViewLocalDraft(draft.roomId, profile?.id)) nav.open(CPage.DirectoryDraft(draft.roomId, draft.roomName))
                        }) { Text("Open draft") }
                        TextButton(onClick = { deleting = draft }) { Text("Delete") }
                    }
                }
            }
        }
    }
    deleting?.takeIf { canViewLocalDraft(it.roomId, profile?.id) }?.let { target ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete this private draft?") },
            text = { Text(target.title.ifBlank { "Untitled draft" }) },
            confirmButton = { TextButton(onClick = {
                deleting = null
                scope.launch {
                    try { if (canViewLocalDraft(target.roomId, profile?.id)) { store.delete(target.roomId); reload++ } }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "Could not delete the draft." }
                }
            }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
}
