package com.aadil.novaupdater.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.*
import kotlinx.coroutines.*

internal enum class WorkspaceSide(val label: String) { LEFT("Left"), RIGHT("Right");
    fun other() = if (this == LEFT) RIGHT else LEFT
}

internal data class WorkspacePane(
    val path: List<WorkspaceFolder> = emptyList(),
    val listing: DirectoryAudit? = null,
    val folderDetail: AuditedDocument? = null,
    val selected: AuditedDocument? = null,
) {
    val current get() = path.lastOrNull()
}
internal data class WorkspaceBookmark(val side: WorkspaceSide, val path: List<WorkspaceFolder>)
internal data class WorkspaceEditor(
    val sourceName: String, val original: String, val draft: String,
    val previous: String? = null,
)
internal data class WorkspaceZipSelection(val label: String, val uri: Uri, val snapshot: WorkspaceArchive)
internal data class WorkspaceSearchState(val side: WorkspaceSide, val name: String, val snapshot: WorkspaceTreeSnapshot)
internal data class WorkspaceCompareState(val leftName: String, val rightName: String, val partial: Boolean, val rows: List<WorkspaceDiffRow>)
internal data class WorkspaceHashComparison(val left: String, val right: String, val a: FileHashes, val b: FileHashes)

private enum class WriteKind(val title: String) {
    COPY("Copy file"), MOVE("Move file"), RENAME("Rename document"), DELETE("Delete document"),
    FOLDER("Create folder"), TEXT("Save new text copy"), EXTRACT("Extract selected archive entry")
}
private data class PendingWrite(
    val kind: WriteKind,
    val source: AuditedDocument? = null,
    val sourceParent: WorkspaceFolder? = null,
    val destination: WorkspaceFolder,
    val destinationSide: WorkspaceSide,
    val suggested: String = "",
    val editor: WorkspaceEditor? = null,
    val archive: WorkspaceZipSelection? = null,
    val entry: ApkArchiveEntry? = null,
)

/** Independent, scoped dual-pane file workspace inspired by common Android file managers. */
@Composable
internal fun FileWorkspacePage() {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var left by remember { mutableStateOf(WorkspacePane()) }
    var right by remember { mutableStateOf(WorkspacePane()) }
    var active by remember { mutableStateOf(WorkspaceSide.LEFT) }
    var bookmarks by remember { mutableStateOf<List<WorkspaceBookmark>>(emptyList()) }
    var editor by remember { mutableStateOf<WorkspaceEditor?>(null) }
    var archive by remember { mutableStateOf<WorkspaceZipSelection?>(null) }
    var treeSearch by remember { mutableStateOf<WorkspaceSearchState?>(null) }
    var compare by remember { mutableStateOf<WorkspaceCompareState?>(null) }
    var hashComparison by remember { mutableStateOf<WorkspaceHashComparison?>(null) }
    var pending by remember { mutableStateOf<PendingWrite?>(null) }
    var task by remember { mutableStateOf<Job?>(null) }
    var operation by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val busy = task != null

    fun pane(side: WorkspaceSide) = if (side == WorkspaceSide.LEFT) left else right
    fun setPane(side: WorkspaceSide, value: WorkspacePane) {
        if (side == WorkspaceSide.LEFT) left = value else right = value
    }
    suspend fun readPane(path: List<WorkspaceFolder>): WorkspacePane {
        val current = path.last()
        val job = currentCoroutineContext()
        return withContext(Dispatchers.IO) {
            val metadata = WorkspaceDocuments.detail(resolver, current.uri)
            require(metadata.directory)
            val named = current.copy(name = metadata.name.take(200).map { if (it.isISOControl()) '\uFFFD' else it }.joinToString(""))
            val listing = WorkspaceDocuments.list(resolver, named) { job.ensureActive() }
            WorkspacePane(path.dropLast(1) + named, listing, metadata, null)
        }
    }
    suspend fun refreshPanes() {
        // An unreadable or stale pane is cleared, not kept as a live write target.
        for (side in WorkspaceSide.entries) {
            val path = pane(side).path
            if (path.isEmpty()) continue
            try { setPane(side, readPane(path)) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) {
                setPane(side, WorkspacePane(path = path))
                message = (message ?: "") + " ${side.label} pane could not be refreshed."
            }
        }
    }
    fun start(label: String, block: suspend () -> Unit) {
        if (task != null) return
        operation = label
        message = null
        val next = scope.launch(start = CoroutineStart.LAZY) {
            try { block() }
            catch (cancel: CancellationException) {
                message = "Operation cancelled. Check both panes again; a newly verified copy may remain."
                throw cancel
            } catch (_: Exception) {
                // Provider exception text may contain URI/path/credentials. Never surface it.
                message = "Operation could not be completed. The provider may deny it, the selection may have changed, a name may conflict, or a safety limit was reached. Refresh panes before retrying. No overwrite or recursive delete was requested; a failed newly created target may remain if the provider refused cleanup."
            } finally { task = null; operation = "" }
        }
        task = next
        next.start()
    }
    fun browse(side: WorkspaceSide, path: List<WorkspaceFolder>) {
        if (path.isEmpty()) return
        active = side
        start("Reading ${side.label.lowercase()} folder") { setPane(side, readPane(path)) }
    }

    val openLeft = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && !busy) {
            val folder = runCatching { WorkspaceDocuments.root(uri) }.getOrNull()
            if (folder == null) message = "Cannot open that folder." else browse(WorkspaceSide.LEFT, listOf(folder))
        }
    }
    val openRight = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && !busy) {
            val folder = runCatching { WorkspaceDocuments.root(uri) }.getOrNull()
            if (folder == null) message = "Cannot open that folder." else browse(WorkspaceSide.RIGHT, listOf(folder))
        }
    }
    fun pick(side: WorkspaceSide) {
        try { if (side == WorkspaceSide.LEFT) openLeft.launch(null) else openRight.launch(null) }
        catch (_: RuntimeException) { message = "No compatible Android folder picker." }
    }
    fun addBookmark(side: WorkspaceSide) {
        val path = pane(side).path
        if (path.isEmpty() || pane(side).listing == null) return
        if (bookmarks.none { it.side == side && it.path == path }) {
            bookmarks = (bookmarks + WorkspaceBookmark(side, path)).takeLast(20)
            message = "Session bookmark added."
        } else message = "This folder is already bookmarked."
    }
    fun execute(action: PendingWrite, name: String) {
        pending = null
        start(action.kind.title) {
            val job = currentCoroutineContext()
            val check = { job.ensureActive() }
            message = when (action.kind) {
                WriteKind.COPY, WriteKind.MOVE -> withContext(Dispatchers.IO) {
                    val r = WorkspaceDocuments.copyFile(resolver, requireNotNull(action.sourceParent), requireNotNull(action.source),
                        action.destination, name, action.kind == WriteKind.MOVE, check)
                    "${r.note} ${r.bytes} bytes · SHA-256 ${r.sha256}"
                }
                WriteKind.RENAME -> withContext(Dispatchers.IO) {
                    val r = WorkspaceDocuments.rename(resolver, requireNotNull(action.sourceParent), requireNotNull(action.source), name, check)
                    if (r.name == name) "Renamed to ${r.name}." else "Provider returned a different name. Refresh and review."
                }
                WriteKind.DELETE -> withContext(Dispatchers.IO) {
                    if (WorkspaceDocuments.delete(resolver, requireNotNull(action.sourceParent), requireNotNull(action.source), check))
                        "Provider confirmed deletion." else "Provider did not confirm deletion."
                }
                WriteKind.FOLDER -> withContext(Dispatchers.IO) {
                    val r = WorkspaceDocuments.createFolder(resolver, action.destination, name, check)
                    "Folder created: ${r.name}"
                }
                WriteKind.TEXT -> withContext(Dispatchers.IO) {
                    val r = WorkspaceDocuments.saveTextCopy(resolver, action.destination, name, requireNotNull(action.editor).draft, check)
                    "${r.note} ${r.bytes} bytes. Original unchanged."
                }
                WriteKind.EXTRACT -> {
                    val zip = requireNotNull(action.archive)
                    val r = WorkspaceArchives.extract(context, zip.uri, zip.snapshot, requireNotNull(action.entry).ordinal, action.destination, name)
                    "${r.note} ${r.bytes} bytes · SHA-256 ${r.sha256}"
                }
            }
            refreshPanes()
        }
    }
    val currentPane = pane(active)
    val otherPane = pane(active.other())
    val current = currentPane.current
    val other = otherPane.current
    val selected = currentPane.selected
    val writable = WorkspaceDocuments.canCreate(currentPane.folderDetail)
    val otherWritable = WorkspaceDocuments.canCreate(otherPane.folderDetail)

    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp)) {
        item {
            GlassCard {
                Text("Dual-pane file workspace", color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Choose two folders using Android's document picker. The panes have independent navigation. All writes are confined to selected folders and explicitly confirmed. No broad storage permission or silent overwrite.",
                    color = Nova.TextDim, fontSize = 12.sp)
                Text("Bookmarks, grants used by this tool, editor drafts and results are session-only. No background synchronization.",
                    color = Nova.TextDim, fontSize = 11.sp)
                if (busy) {
                    Spacer(Modifier.height(8.dp))
                    CircularProgressIndicator(color = Nova.Accent)
                    Text(operation, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    OutlineButton("Cancel operation", Modifier.fillMaxWidth()) { task?.cancel() }
                }
                message?.let {
                    SelectionContainer { Text(it, color = Nova.Text, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            BoxWithConstraints {
                if (maxWidth >= 680.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WorkspacePaneCard(Modifier.weight(1f), WorkspaceSide.LEFT, left, active, busy,
                            onActivate = { active = WorkspaceSide.LEFT }, onPick = { pick(WorkspaceSide.LEFT) },
                            onOpen = { browse(WorkspaceSide.LEFT, left.path + it) },
                            onUp = { if (left.path.size > 1) browse(WorkspaceSide.LEFT, left.path.dropLast(1)) },
                            onRefresh = { browse(WorkspaceSide.LEFT, left.path) },
                            onSelect = { active = WorkspaceSide.LEFT; left = left.copy(selected = it) },
                            onBookmark = { addBookmark(WorkspaceSide.LEFT) })
                        WorkspacePaneCard(Modifier.weight(1f), WorkspaceSide.RIGHT, right, active, busy,
                            onActivate = { active = WorkspaceSide.RIGHT }, onPick = { pick(WorkspaceSide.RIGHT) },
                            onOpen = { browse(WorkspaceSide.RIGHT, right.path + it) },
                            onUp = { if (right.path.size > 1) browse(WorkspaceSide.RIGHT, right.path.dropLast(1)) },
                            onRefresh = { browse(WorkspaceSide.RIGHT, right.path) },
                            onSelect = { active = WorkspaceSide.RIGHT; right = right.copy(selected = it) },
                            onBookmark = { addBookmark(WorkspaceSide.RIGHT) })
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WorkspacePaneCard(Modifier.fillMaxWidth(), WorkspaceSide.LEFT, left, active, busy,
                            onActivate = { active = WorkspaceSide.LEFT }, onPick = { pick(WorkspaceSide.LEFT) },
                            onOpen = { browse(WorkspaceSide.LEFT, left.path + it) },
                            onUp = { if (left.path.size > 1) browse(WorkspaceSide.LEFT, left.path.dropLast(1)) },
                            onRefresh = { browse(WorkspaceSide.LEFT, left.path) },
                            onSelect = { active = WorkspaceSide.LEFT; left = left.copy(selected = it) },
                            onBookmark = { addBookmark(WorkspaceSide.LEFT) })
                        WorkspacePaneCard(Modifier.fillMaxWidth(), WorkspaceSide.RIGHT, right, active, busy,
                            onActivate = { active = WorkspaceSide.RIGHT }, onPick = { pick(WorkspaceSide.RIGHT) },
                            onOpen = { browse(WorkspaceSide.RIGHT, right.path + it) },
                            onUp = { if (right.path.size > 1) browse(WorkspaceSide.RIGHT, right.path.dropLast(1)) },
                            onRefresh = { browse(WorkspaceSide.RIGHT, right.path) },
                            onSelect = { active = WorkspaceSide.RIGHT; right = right.copy(selected = it) },
                            onBookmark = { addBookmark(WorkspaceSide.RIGHT) })
                    }
                }
            }
        }
        if (bookmarks.isNotEmpty()) item {
            SectionHeader("Session bookmarks", color = Nova.Accent)
            GlassCard {
                bookmarks.forEach { mark ->
                    Row(Modifier.fillMaxWidth()) {
                        Text("${mark.side.label}: ${mark.path.last().name}", color = Nova.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(enabled = !busy, onClick = { browse(mark.side, mark.path) }) { Text("Open") }
                        TextButton(enabled = !busy, onClick = { bookmarks = bookmarks - mark }) { Text("Remove") }
                    }
                }
                if (!busy) OutlineButton("Clear bookmarks", Modifier.fillMaxWidth()) { bookmarks = emptyList() }
            }
        }
        item {
            SectionHeader("Workspace actions · ${active.label}", color = Nova.Accent)
            GlassCard {
                Text("Active folder: ${current?.name ?: "Choose a folder"}", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                selected?.let { Text("Selected: ${it.name}", color = Nova.TextDim, fontSize = 13.sp) }
                if (!busy && current != null && currentPane.listing != null) {
                    if (writable) {
                        OutlineButton("New folder", Modifier.fillMaxWidth()) {
                            pending = PendingWrite(WriteKind.FOLDER, destination = current, destinationSide = active, suggested = "New folder")
                        }
                        if (editor == null) OutlineButton("New text document", Modifier.fillMaxWidth()) { editor = WorkspaceEditor("New document", "", "") }
                    } else Text("Provider has not reported create access for this folder.", color = Nova.TextDim, fontSize = 12.sp)
                    if (selected != null) {
                        if (WorkspaceDocuments.canRename(selected)) OutlineButton("Rename selected document", Modifier.fillMaxWidth()) {
                            pending = PendingWrite(WriteKind.RENAME, selected, current, current, active, selected.name)
                        }
                        if (!selected.directory && WorkspaceDocuments.canDelete(selected)) OutlineButton("Delete selected regular file", Modifier.fillMaxWidth()) {
                            pending = PendingWrite(WriteKind.DELETE, selected, current, current, active)
                        }
                        if (!selected.directory && other != null && otherWritable && otherPane.listing != null) {
                            OutlineButton("Copy selected file to ${active.other().label}", Modifier.fillMaxWidth()) {
                                pending = PendingWrite(WriteKind.COPY, selected, current, other, active.other(), selected.name)
                            }
                            if (WorkspaceDocuments.canDelete(selected)) OutlineButton("Move selected file to ${active.other().label}", Modifier.fillMaxWidth()) {
                                pending = PendingWrite(WriteKind.MOVE, selected, current, other, active.other(), selected.name)
                            }
                        }
                        if (editor == null && !selected.directory && FileAuditLogic.allowsTextPreview(selected.mime, selected.name)) {
                            OutlineButton("Open text editor", Modifier.fillMaxWidth()) {
                                start("Reading text document") {
                                    val job = currentCoroutineContext()
                                    val data = withContext(Dispatchers.IO) { WorkspaceDocuments.readEditor(resolver, selected) { job.ensureActive() } }
                                    editor = WorkspaceEditor(selected.name, data.text, data.text)
                                }
                            }
                        }
                        if (!selected.directory && (selected.name.endsWith(".zip", true) || selected.name.endsWith(".apk", true) ||
                                    selected.mime?.contains("zip", true) == true || selected.mime == "application/vnd.android.package-archive")) {
                            OutlineButton("Browse selected ZIP / APK", Modifier.fillMaxWidth()) {
                                start("Inspecting archive entries") {
                                    val snapshot = WorkspaceArchives.inspect(context, selected.uri)
                                    archive = WorkspaceZipSelection(selected.name, selected.uri, snapshot)
                                }
                            }
                        }
                    }
                    OutlineButton("Search within selected folder tree", Modifier.fillMaxWidth()) {
                        start("Scanning selected folder tree") {
                            val job = currentCoroutineContext()
                            val snap = withContext(Dispatchers.IO) { WorkspaceTreeScan.scan(resolver, current) { job.ensureActive() } }
                            treeSearch = WorkspaceSearchState(active, current.name, snap)
                        }
                    }
                }
                if (!busy && left.current != null && right.current != null && left.listing != null && right.listing != null) {
                    OutlineButton("Compare left and right folder metadata", Modifier.fillMaxWidth()) {
                        val a = requireNotNull(left.current)
                        val b = requireNotNull(right.current)
                        start("Comparing selected folder trees") {
                            val job = currentCoroutineContext()
                            compare = withContext(Dispatchers.IO) {
                                val l = WorkspaceTreeScan.scan(resolver, a) { job.ensureActive() }
                                val r = WorkspaceTreeScan.scan(resolver, b) { job.ensureActive() }
                                WorkspaceCompareState(a.name, b.name, l.partial || r.partial, WorkspaceTreeScan.compare(l, r))
                            }
                        }
                    }
                    val l = left.selected
                    val r = right.selected
                    if (l != null && r != null && !l.directory && !r.directory) OutlineButton("Compare the two selected files by hash", Modifier.fillMaxWidth()) {
                        start("Hashing both selected files") {
                            val job = currentCoroutineContext()
                            hashComparison = withContext(Dispatchers.IO) {
                                val a = WorkspaceDocuments.hashDocument(resolver, l) { job.ensureActive() }
                                val b = WorkspaceDocuments.hashDocument(resolver, r) { job.ensureActive() }
                                WorkspaceHashComparison(l.name, r.name, a, b)
                            }
                        }
                    }
                }
            }
        }
        editor?.let { edit -> item {
            SectionHeader("Local text editor", color = Nova.Accent)
            WorkspaceEditorCard(edit, busy, current?.name, writable,
                onEdit = { editor = edit.copy(draft = it, previous = edit.draft) },
                onUndo = { edit.previous?.let { editor = edit.copy(draft = it, previous = null) } },
                onRevert = { editor = edit.copy(draft = edit.original, previous = edit.draft) },
                onClose = { editor = null },
                onSave = {
                    if (current != null && writable) {
                        val basename = edit.sourceName.substringBeforeLast('.', edit.sourceName).take(100)
                        pending = PendingWrite(WriteKind.TEXT, destination = current, destinationSide = active,
                            suggested = if (edit.sourceName == "New document") "New document.txt" else "$basename-edited.txt", editor = edit)
                    }
                })
        } }
        archive?.let { zip -> item {
            SectionHeader("Archive workspace", color = Nova.Accent)
            WorkspaceArchiveCard(zip, busy, left.current?.name, right.current?.name,
                WorkspaceDocuments.canCreate(left.folderDetail), WorkspaceDocuments.canCreate(right.folderDetail),
                onClose = { archive = null },
                onExtract = { entry, side ->
                    val dest = pane(side).current
                    if (dest != null) pending = PendingWrite(WriteKind.EXTRACT, destination = dest, destinationSide = side,
                        suggested = entry.name.substringAfterLast('/'), archive = zip, entry = entry)
                })
        } }
        treeSearch?.let { s -> item { SectionHeader("Folder tree search", color = Nova.Accent); WorkspaceSearchCard(s) { treeSearch = null } } }
        compare?.let { c -> item { SectionHeader("Folder comparison", color = Nova.Accent); WorkspaceCompareCard(c) { compare = null } } }
        hashComparison?.let { h -> item { SectionHeader("File hash comparison", color = Nova.Accent); WorkspaceHashComparisonCard(h) { hashComparison = null } } }
    }
    pending?.let { action ->
        WorkspaceConfirmDialog(action, onCancel = { pending = null }, onConfirm = { name -> execute(action, name) })
    }
}

@Composable
private fun WorkspaceConfirmDialog(action: PendingWrite, onCancel: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember(action) { mutableStateOf(action.suggested) }
    val needsName = action.kind != WriteKind.DELETE
    val valid = !needsName || WorkspaceSafety.validName(name)
    val context = when (action.kind) {
        WriteKind.COPY -> "Copy the selected file to the chosen pane. The original remains."
        WriteKind.MOVE -> "Copy and independently verify bytes first. Delete the source only if its repeated digest and known size/modified metadata still match. If not, retain both."
        WriteKind.RENAME -> "Rename this selected document in its current folder. No existing name will be overwritten."
        WriteKind.DELETE -> "This may permanently delete the selected regular file. Folder deletion is not supported."
        WriteKind.FOLDER -> "Create one new folder here; refuse an existing name."
        WriteKind.TEXT -> "Save the reviewed text as a new file here. The original document will not be modified."
        WriteKind.EXTRACT -> "Extract only this one checked archive entry. The original archive will not be modified. Unsafe paths, suspicious compression, duplicate entries and checksum failures are refused."
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(action.kind.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(context, color = Nova.Text, fontSize = 13.sp)
                action.source?.let { Text("Selected: ${it.name}", color = Nova.TextDim, fontSize = 12.sp) }
                action.entry?.let { Text("Archive entry: ${it.name}", color = Nova.TextDim, fontSize = 12.sp) }
                Text("Folder: ${action.destinationSide.label} · ${action.destination.name}", color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                if (needsName) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(name, { name = it.take(255) }, label = { Text("New name (no overwrite)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), isError = !valid)
                    if (!valid) Text("Choose a plain nonempty name without path separators or reserved characters.", color = Nova.TextDim, fontSize = 11.sp)
                }
                action.editor?.let { edit ->
                    val review = remember(edit) { WorkspaceTextReview.review(edit.original, edit.draft) }
                    Text("Review: ${review.originalLines} → ${review.editedLines} lines; ${review.unchangedPrefix} unchanged at start, ${review.unchangedSuffix} at end.",
                        color = Nova.TextDim, fontSize = 12.sp)
                    Text("Before excerpt:", color = Nova.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    review.beforeExcerpt.forEach { Text("− $it", color = Nova.TextDim, fontFamily = Nova.Mono, fontSize = 11.sp) }
                    Text("After excerpt:", color = Nova.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    review.afterExcerpt.forEach { Text("+ $it", color = Nova.TextDim, fontFamily = Nova.Mono, fontSize = 11.sp) }
                    Text("UTF-8 bytes: ${edit.original.toByteArray().size} → ${edit.draft.toByteArray().size}. Excerpt is bounded; line-ending changes may not appear in this view. The full draft is saved only after confirmation.", color = Nova.TextDim, fontSize = 11.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = valid) {
            Text(when (action.kind) { WriteKind.DELETE -> "Delete"; WriteKind.MOVE -> "Verify copy, then move"; else -> "Confirm" })
        } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}
