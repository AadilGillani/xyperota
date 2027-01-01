package com.aadil.novaupdater.ui

import android.provider.DocumentsContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
internal fun WorkspacePaneCard(
    modifier: Modifier,
    side: WorkspaceSide,
    pane: WorkspacePane,
    active: WorkspaceSide,
    busy: Boolean,
    onActivate: () -> Unit,
    onHome: () -> Unit,
    onMirror: () -> Unit,
    onPick: () -> Unit,
    onOpen: (WorkspaceFolder) -> Unit,
    onUp: () -> Unit,
    onRefresh: () -> Unit,
    onSelect: (AuditedDocument?) -> Unit,
    onBatch: (Set<String>) -> Unit,
    onBookmark: () -> Unit,
) {
    var batchMode by remember(pane.current) { mutableStateOf(false) }
    var query by remember(pane.current) { mutableStateOf("") }
    var sort by remember { mutableStateOf(DocumentSort.NAME) }
    var foldersOnly by remember { mutableStateOf(false) }
    var limit by remember(pane.current, query, sort, foldersOnly) { mutableIntStateOf(15) }
    val list = remember(pane.listing, query, sort, foldersOnly) {
        DocumentAudit.filter(pane.listing?.files.orEmpty(), query, sort, foldersOnly)
    }
    GlassCard(modifier = modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${side.label} pane${if (side == active) " · Active" else ""}", color = Nova.Text, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            if (active != side) TextButton(onClick = onActivate, enabled = !busy) { Text("Use pane") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick = onHome, enabled = !busy) { Text("Internal storage") }
            TextButton(onClick = onMirror, enabled = !busy) { Text("Show in other pane") }
            TextButton(onClick = onPick, enabled = !busy) { Text("Change folder") }
        }
        val current = pane.current
        if (current == null) {
            Text("Internal storage", color = Nova.TextDim, fontSize = 12.sp)
        } else {
            Text(pane.path.joinToString(" / ") { it.name }, color = Nova.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(if (WorkspaceDocuments.canCreate(pane.folderDetail)) "Provider reports create access" else "Create access unavailable",
                color = Nova.TextDim, fontSize = 11.sp)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onUp, enabled = !busy && pane.path.size > 1) { Text("Up") }
                TextButton(onClick = onRefresh, enabled = !busy) { Text("Refresh") }
                TextButton(onClick = onBookmark, enabled = !busy && pane.listing != null) { Text("Bookmark") }
            }
            if (pane.listing == null) Text("Listing unavailable. Refresh to continue.", color = Nova.TextDim, fontSize = 12.sp)
            else {
                OutlinedTextField(query, { query = it.take(200) }, singleLine = true, label = { Text("Search name / type") },
                    modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    DocumentSort.entries.forEach { choice ->
                        FilterChip(selected = sort == choice, onClick = { sort = choice }, label = { Text(choice.label) })
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Folders only", color = Nova.Text, modifier = Modifier.weight(1f), fontSize = 12.sp)
                    NovaSwitch(foldersOnly, { foldersOnly = it })
                }
                Text("${list.size} matching / ${pane.listing.files.size} entries${if (pane.listing.truncated) " · partial listing" else ""}",
                    color = Nova.TextDim, fontSize = 11.sp)
                val visible = list.take(limit).filter { !it.directory }
                val visibleIds = visible.mapNotNull { it.id }
                val sameExt = pane.selected?.takeUnless { it.directory }?.let { WorkspaceBatch.extension(it.name) }
                    ?: visible.firstOrNull { it.id?.let { id -> id in pane.batchSelected } == true }?.let { WorkspaceBatch.extension(it.name) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${pane.batchSelected.size}/${WorkspaceBatch.MAX_FILES} queued", color = Nova.Text, modifier = Modifier.weight(1f), fontSize = 11.sp)
                    TextButton(enabled = !busy, onClick = { batchMode = !batchMode }) { Text(if (batchMode) "Exit batch selection" else "Batch select") }
                }
                if (batchMode) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        TextButton(enabled = !busy && visibleIds.isNotEmpty(), onClick = { onBatch(WorkspaceBatch.selectVisible(pane.batchSelected, visibleIds, false)) }) { Text("Select shown") }
                        TextButton(enabled = !busy && visibleIds.isNotEmpty(), onClick = { onBatch(WorkspaceBatch.selectVisible(pane.batchSelected, visibleIds, true)) }) { Text("Invert shown") }
                        TextButton(enabled = !busy && sameExt != null, onClick = {
                            onBatch(WorkspaceBatch.selectVisible(pane.batchSelected, visible.filter { WorkspaceBatch.extension(it.name) == sameExt }.mapNotNull { it.id }, false))
                        }) { Text("Same extension") }
                        TextButton(enabled = !busy && pane.batchSelected.isNotEmpty(), onClick = { onBatch(emptySet()) }) { Text("Clear batch") }
                    }
                    Text("Bulk selection replaces the queue using currently shown regular files only. Maximum 20.", color = Nova.TextDim, fontSize = 11.sp)
                }
                list.take(limit).forEach { file ->
                    val isSelected = file.id != null && file.id == pane.selected?.id
                    val isBatch = file.id?.let { it in pane.batchSelected } == true
                    val toggleBatch: () -> Unit = {
                        file.id?.let { id ->
                            if (isBatch) onBatch(pane.batchSelected - id)
                            else if (pane.batchSelected.size < WorkspaceBatch.MAX_FILES) onBatch(pane.batchSelected + id)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable(enabled = !busy) {
                            if (file.directory) file.id?.let { onOpen(WorkspaceFolder(current.tree, it, file.name)) }
                            else if (batchMode) toggleBatch() else onSelect(file)
                        }.padding(vertical = 6.dp)) {
                            Text("${if (isBatch) "☑ " else if (isSelected) "✓ " else ""}${if (file.directory) "Folder: " else ""}${file.name}", color = Nova.Text,
                                fontSize = 13.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
                            if (!file.directory) Text(listOfNotNull(file.mime, file.bytes?.let(InspectorLogic::formatBytes)).joinToString(" · ").ifBlank { "Unknown metadata" },
                                color = Nova.TextDim, fontSize = 11.sp)
                        }
                        if (batchMode && !file.directory) {
                            TextButton(enabled = !busy && file.id != null && (isBatch || pane.batchSelected.size < WorkspaceBatch.MAX_FILES), onClick = toggleBatch) {
                                Text(if (isBatch) "Remove" else "Add", fontSize = 11.sp)
                            }
                        } else TextButton(enabled = !busy, onClick = { onSelect(if (isSelected) null else file) }) {
                            Text(if (isSelected) "Clear" else "Select", fontSize = 11.sp)
                        }
                    }
                    ThinDivider()
                }
                if (list.size > limit) OutlineButton("Show next 15", Modifier.fillMaxWidth()) { limit += 15 }
                pane.selected?.let { file ->
                    Spacer(Modifier.height(6.dp))
                    Text("Selected: ${file.name}", color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    InfoRow("Provider MIME", file.mime ?: "Unknown")
                    InfoRow("Size", file.bytes?.let(InspectorLogic::formatBytes) ?: "Unknown")
                    file.modifiedAt?.let { InfoRow("Modified", DateFormat.getDateTimeInstance().format(Date(it))) }
                    InfoRow("Rename flag", if (file.flags == null) "Unknown" else if (WorkspaceDocuments.canRename(file)) "Yes" else "No")
                    InfoRow("Delete flag", if (file.flags == null) "Unknown" else if (WorkspaceDocuments.canDelete(file)) "Yes" else "No")
                    InfoRow("Write flag", if (file.flags == null) "Unknown" else if (WorkspaceDocuments.hasFlag(file, DocumentsContract.Document.FLAG_SUPPORTS_WRITE)) "Yes" else "No")
                }
            }
        }
    }
}

@Composable
internal fun WorkspaceEditorCard(editor: WorkspaceEditor, busy: Boolean, destinationName: String?, canSave: Boolean,
                                 onEdit: (String) -> Unit, onUndo: () -> Unit, onRevert: () -> Unit,
                                 onClose: () -> Unit, onSave: () -> Unit) {
    var query by remember(editor.sourceName) { mutableStateOf("") }
    val byteCount = remember(editor.draft) { editor.draft.toByteArray(Charsets.UTF_8).size }
    val valid = byteCount <= WorkspaceSafety.MAX_TEXT_BYTES && editor.draft.none { it == '\u0000' }
    val matches = remember(editor.draft, query) { WorkspaceTextReview.search(editor.draft, query) }
    GlassCard {
        Text(editor.sourceName, color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("UTF-8 text working copy. No writes until you review and confirm a new filename. Original file remains unchanged.",
            color = Nova.TextDim, fontSize = 12.sp)
        OutlinedTextField(value = editor.draft, onValueChange = { onEdit(it.take(WorkspaceSafety.MAX_TEXT_BYTES)) },
            modifier = Modifier.fillMaxWidth().height(220.dp), label = { Text("Edit copy") }, textStyle = LocalTextStyle.current.copy(fontFamily = Nova.Mono),
            enabled = !busy)
        Text("$byteCount / ${WorkspaceSafety.MAX_TEXT_BYTES} UTF-8 bytes${if (!valid) " · too large or binary" else ""}",
            color = Nova.TextDim, fontSize = 12.sp)
        OutlinedTextField(query, { query = it.take(200) }, label = { Text("Find text (case-insensitive)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        if (query.isNotBlank()) {
            Text("${matches.matches} matching lines · first ${matches.linesShown.size} shown", color = Nova.TextDim, fontSize = 12.sp)
            SelectionContainer {
                Column {
                    matches.linesShown.forEach { (line, value) -> Text("$line: $value", color = Nova.Text, fontFamily = Nova.Mono, fontSize = 11.sp) }
                }
            }
        }
        if (!busy) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onUndo, enabled = editor.previous != null) { Text("Undo last edit") }
                TextButton(onClick = onRevert, enabled = editor.draft != editor.original) { Text("Revert original") }
            }
            if (valid && canSave && destinationName != null) OutlineButton("Review changes and save new copy to $destinationName", Modifier.fillMaxWidth(), onClick = onSave)
            else Text("Activate a writable folder to save a valid new text copy.", color = Nova.TextDim, fontSize = 12.sp)
            OutlineButton("Close editor / discard draft", Modifier.fillMaxWidth(), onClick = onClose)
        }
    }
}

@Composable
internal fun WorkspaceArchiveCard(archive: WorkspaceZipSelection, busy: Boolean, leftName: String?, rightName: String?,
                                  leftWritable: Boolean, rightWritable: Boolean, onClose: () -> Unit,
                                  onReport: (ArchiveIndexReport, WorkspaceSide) -> Unit,
                                  onExtract: (ApkArchiveEntry, WorkspaceSide) -> Unit) {
    var query by remember(archive) { mutableStateOf("") }
    var limit by remember(archive, query) { mutableIntStateOf(15) }
    var selected by remember(archive) { mutableStateOf<ApkArchiveEntry?>(null) }
    val entries = remember(archive, query) { archive.snapshot.inventory.search(query) }
    GlassCard {
        Text(archive.label, color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("Archive SHA-256: ${archive.snapshot.sha256}", color = Nova.TextDim, fontSize = 11.sp, fontFamily = Nova.Mono)
        Text("Browse metadata only. Selected extraction checks the archive again, verifies path and CRC, caps size and compression ratio, then verifies the new destination file. No overwrite or full-tree extraction.",
            color = Nova.TextDim, fontSize = 12.sp)
        Text("${archive.snapshot.inventory.entries.size} indexed entries${if (archive.snapshot.inventory.truncated) " · partial, extraction unavailable" else ""}", color = Nova.TextDim, fontSize = 12.sp)
        OutlinedTextField(query, { query = it.take(200) }, label = { Text("Search archive path") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        entries.take(limit).forEach { entry ->
            Column(Modifier.fillMaxWidth().clickable(enabled = !busy && !entry.directory) { selected = entry }.padding(vertical = 6.dp)) {
                Text("${if (selected?.ordinal == entry.ordinal) "✓ " else ""}${entry.name}", color = Nova.Text, fontFamily = Nova.Mono, fontSize = 12.sp)
                Text(if (entry.directory) "Folder" else "${entry.uncompressedBytes?.let(InspectorLogic::formatBytes) ?: "Unknown"} uncompressed",
                    color = Nova.TextDim, fontSize = 11.sp)
            }
        }
        if (entries.size > limit) OutlineButton("Show next 15", Modifier.fillMaxWidth()) { limit += 15 }
        val entry = selected
        if (!busy && !archive.snapshot.inventory.truncated && entry != null &&
            (entry.uncompressedBytes ?: -1L) in 0L..WorkspaceArchives.MAX_EXTRACT_BYTES) {
            if (leftWritable && leftName != null) OutlineButton("Review extraction to Left · $leftName", Modifier.fillMaxWidth()) { onExtract(entry, WorkspaceSide.LEFT) }
            if (rightWritable && rightName != null) OutlineButton("Review extraction to Right · $rightName", Modifier.fillMaxWidth()) { onExtract(entry, WorkspaceSide.RIGHT) }
        }
        if (!busy && entries.isNotEmpty()) {
            Text("Export the matching metadata snapshot as a new text report; max 500 entries and 60 KiB of index rows. Archive contents are not exported.", color = Nova.TextDim, fontSize = 11.sp)
            if (leftWritable && leftName != null) OutlineButton("Review index report to Left", Modifier.fillMaxWidth()) {
                onReport(WorkspaceArchives.indexReport(archive.snapshot, entries), WorkspaceSide.LEFT)
            }
            if (rightWritable && rightName != null) OutlineButton("Review index report to Right", Modifier.fillMaxWidth()) {
                onReport(WorkspaceArchives.indexReport(archive.snapshot, entries), WorkspaceSide.RIGHT)
            }
        }
        if (!busy) OutlineButton("Close archive", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

@Composable
internal fun WorkspaceSearchCard(state: WorkspaceSearchState, onClose: () -> Unit) {
    var query by remember(state) { mutableStateOf("") }
    var mime by remember(state) { mutableStateOf("") }
    var days by remember(state) { mutableIntStateOf(0) }
    var limit by remember(state, query, mime, days) { mutableIntStateOf(30) }
    val threshold = remember(days) { if (days <= 0) null else System.currentTimeMillis() - days * 86_400_000L }
    val rows = remember(state, query, mime, days) { WorkspaceTreeScan.search(state.snapshot, query, mime, threshold) }
    GlassCard {
        Text("${state.side.label}: ${state.name}", color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("Bounded search of selected tree: max 4 nested folder levels, 40 folders and 3,000 entries. No device-wide indexing.",
            color = Nova.TextDim, fontSize = 12.sp)
        if (state.snapshot.partial) Text("Partial scan: some folders may be unavailable or beyond the limits.", color = Nova.Text, fontSize = 12.sp)
        OutlinedTextField(query, { query = it.take(200) }, label = { Text("Name / relative path") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(mime, { mime = it.take(100) }, label = { Text("MIME type filter") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf(0, 1, 7, 30).forEach { d ->
                FilterChip(days == d, onClick = { days = d }, label = { Text(if (d == 0) "Any date" else "$d days") })
            }
        }
        Text("${rows.size} matches from ${state.snapshot.entries.size} indexed entries", color = Nova.TextDim, fontSize = 12.sp)
        SelectionContainer {
            Column {
                rows.take(limit).forEach { entry ->
                    Text(entry.relativePath, color = Nova.Text, fontSize = 12.sp, fontFamily = Nova.Mono, modifier = Modifier.padding(vertical = 3.dp))
                }
            }
        }
        if (rows.size > limit) OutlineButton("Show next 30", Modifier.fillMaxWidth()) { limit += 30 }
        OutlineButton("Close search results", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

@Composable
internal fun WorkspaceCompareCard(state: WorkspaceCompareState, onClose: () -> Unit) {
    var onlyDifferences by remember(state) { mutableStateOf(true) }
    var limit by remember(state, onlyDifferences) { mutableIntStateOf(30) }
    val rows = remember(state, onlyDifferences) {
        if (onlyDifferences) state.rows.filter { it.status != WorkspaceDifference.METADATA_MATCH } else state.rows
    }
    GlassCard {
        Text("Left: ${state.leftName} / Right: ${state.rightName}", color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("Exact relative display paths and provider size/modified metadata. A matching metadata row does not prove identical content; compare selected file hashes separately.",
            color = Nova.TextDim, fontSize = 12.sp)
        if (state.partial) Text("One or both scans were partial. Absence in a partial scan is unknown, not declared missing.", color = Nova.Text, fontSize = 12.sp)
        state.rows.groupingBy { it.status }.eachCount().entries.sortedBy { it.key.ordinal }.forEach { (kind, count) ->
            InfoRow(kind.label, count.toString())
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Differences and unknowns only", color = Nova.Text, modifier = Modifier.weight(1f))
            NovaSwitch(onlyDifferences, { onlyDifferences = it })
        }
        SelectionContainer {
            Column {
                rows.take(limit).forEach { row ->
                    Text(row.path, color = Nova.Text, fontFamily = Nova.Mono, fontSize = 12.sp)
                    Text(row.status.label, color = Nova.TextDim, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
        }
        if (rows.size > limit) OutlineButton("Show next 30", Modifier.fillMaxWidth()) { limit += 30 }
        OutlineButton("Close folder comparison", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

@Composable
internal fun WorkspaceHashComparisonCard(state: WorkspaceHashComparison, onClose: () -> Unit) {
    val match = state.a.bytes == state.b.bytes && state.a.sha256 == state.b.sha256 && state.a.sha512 == state.b.sha512
    GlassCard {
        Text(if (match) "Same size and cryptographic digests" else "Selected file bytes differ", color = Nova.Text, fontWeight = FontWeight.Bold)
        SelectionContainer {
            Column {
                listOf(state.left to state.a, state.right to state.b).forEach { (name, hashes) ->
                    Text(name, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("${hashes.bytes} bytes", color = Nova.TextDim, fontSize = 12.sp)
                    Text("SHA-256: ${hashes.sha256}", color = Nova.Text, fontFamily = Nova.Mono, fontSize = 12.sp)
                    Text("SHA-512: ${hashes.sha512}", color = Nova.Text, fontFamily = Nova.Mono, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        Text("A digest match compares the observed bytes, not safety or provenance.", color = Nova.TextDim, fontSize = 12.sp)
        OutlineButton("Clear comparison", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

@Composable
internal fun WorkspaceHexCard(state: WorkspaceHexState, onClose: () -> Unit) {
    var page by remember(state) { mutableIntStateOf(0) }
    val totalPages = maxOf(1, (state.snapshot.bytes.size + WorkspaceReadOnly.HEX_PAGE_BYTES - 1) / WorkspaceReadOnly.HEX_PAGE_BYTES)
    val rows = remember(state, page) { WorkspaceReadOnly.hexPage(state.snapshot, page) }
    var patternText by remember(state) { mutableStateOf("") }
    var requested by remember(state) { mutableStateOf<String?>(null) }
    var results by remember(state) { mutableStateOf<HexMatches?>(null) }
    var finding by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state, requested) {
        val bytes = requested?.let { WorkspaceReadOnly.pattern(it) }
        if (bytes == null) { results = null; finding = false }
        else {
            finding = true
            try {
                results = withContext(Dispatchers.Default) {
                    val job = currentCoroutineContext()
                    WorkspaceReadOnly.findHex(state.snapshot, bytes) { job.ensureActive() }
                }
            } finally { finding = false }
        }
    }
    GlassCard {
        Text(state.name, color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("${state.snapshot.bytes.size} bytes sampled · ${if (state.snapshot.truncated) "prefix only; document is larger" else "complete file"} · read-only.",
            color = Nova.TextDim, fontSize = 12.sp)
        Text("Page ${page + 1}/$totalPages", color = Nova.Text, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TextButton(enabled = page > 0, onClick = { page = 0 }) { Text("First") }
            TextButton(enabled = page > 0, onClick = { page-- }) { Text("Previous") }
            TextButton(enabled = page + 1 < totalPages, onClick = { page++ }) { Text("Next") }
            TextButton(enabled = page + 1 < totalPages, onClick = { page = totalPages - 1 }) { Text("Last") }
        }
        SelectionContainer {
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                rows.forEach { row ->
                    Text("%08X  %s  |%s|".format(row.offset, row.hex.padEnd(47), row.ascii), color = Nova.Text,
                        fontSize = 11.sp, fontFamily = Nova.Mono)
                }
            }
        }
        OutlinedTextField(patternText, { patternText = it.take(128); requested = null; results = null },
            label = { Text("Exact hex bytes (e.g. 41 42)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Only sampled bytes searched. Max 32-byte pattern; first 128 matching offsets shown. No regex or patching.", color = Nova.TextDim, fontSize = 11.sp)
        if (finding) TextButton(onClick = { requested = null }) { Text("Cancel search") }
        else TextButton(enabled = WorkspaceReadOnly.pattern(patternText) != null,
            onClick = { if (requested != patternText) { results = null; requested = patternText } }) { Text("Find exact bytes") }
        results?.let { found ->
            Text("${found.total} exact matches in sampled bytes", color = Nova.Text, fontSize = 12.sp)
            var offsetPage by remember(found) { mutableIntStateOf(0) }
            val pages = maxOf(1, (found.offsets.size + 15) / 16)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = offsetPage > 0, onClick = { offsetPage-- }) { Text("Previous matches") }
                Text("${offsetPage + 1}/$pages", color = Nova.Text, fontSize = 11.sp)
                TextButton(enabled = offsetPage + 1 < pages, onClick = { offsetPage++ }) { Text("Next") }
            }
            found.offsets.drop(offsetPage * 16).take(16).forEach { offset ->
                TextButton(onClick = { page = offset / WorkspaceReadOnly.HEX_PAGE_BYTES }) { Text("Go to 0x%08X".format(offset)) }
            }
        }
        OutlineButton("Close hex viewer", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

@Composable
internal fun WorkspaceDiffCard(state: WorkspaceDiffState, onClose: () -> Unit) {
    var page by remember(state) { mutableIntStateOf(0) }
    val result = state.result
    val pageSize = 20
    val totalPages = maxOf(1, (result.rows.size + pageSize - 1) / pageSize)
    GlassCard {
        Text("Left: ${state.left} · ${result.leftBytes} bytes / ${result.leftLines} lines", color = Nova.Text, fontSize = 12.sp)
        Text("Right: ${state.right} · ${result.rightBytes} bytes / ${result.rightLines} lines", color = Nova.Text, fontSize = 12.sp)
        Text(if (result.sameBytes) "Identical complete SHA-256 and byte counts" else "Different complete SHA-256 or byte counts", color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("${result.removed} removed / ${result.added} added lines", color = Nova.Text, fontSize = 12.sp)
        Text(if (result.exactLineAlignment) "Bounded line alignment; line endings are included in comparison."
            else "Large text: only unchanged prefix/suffix aligned; middle displayed as replaced, not an exact edit distance.",
            color = Nova.TextDim, fontSize = 11.sp)
        if (result.rowsOmitted > 0) Text("${result.rowsOmitted} further changed rows omitted by preview limit.", color = Nova.TextDim, fontSize = 11.sp)
        Text("Page ${page+1}/$totalPages · each excerpt limited to 400 characters. Files remain unchanged.", color = Nova.TextDim, fontSize = 11.sp)
        Row {
            TextButton(enabled = page > 0, onClick = { page-- }) { Text("Previous") }
            TextButton(enabled = page + 1 < totalPages, onClick = { page++ }) { Text("Next") }
        }
        SelectionContainer {
            Column {
                result.rows.drop(page * pageSize).take(pageSize).forEach { row ->
                    Text("${row.kind.mark} ${row.leftLine?.let { "L$it" } ?: row.rightLine?.let { "R$it" }} · ${row.ending}", color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                    Text(row.text, color = Nova.Text, fontSize = 11.sp, fontFamily = Nova.Mono)
                    ThinDivider()
                }
            }
        }
        OutlineButton("Close text comparison", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

@Composable
internal fun WorkspaceSqliteCard(state: WorkspaceSqliteState, busy: Boolean, onClose: () -> Unit, onTable: (String) -> Unit) {
    var query by remember(state.catalog.sha256) { mutableStateOf("") }
    var tableLimit by remember(state.catalog.sha256, query) { mutableIntStateOf(12) }
    val tables = remember(state.catalog, query) { state.catalog.tables.filter { it.name.contains(query, true) } }
    GlassCard {
        Text(state.name, color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("${state.catalog.bytes} bytes · ${state.catalog.tables.size} ordinary tables${if (state.catalog.truncated) " · partial catalog" else ""}", color = Nova.Text, fontSize = 12.sp)
        SelectionContainer { Text("SHA-256: ${state.catalog.sha256}", color = Nova.TextDim, fontSize = 11.sp, fontFamily = Nova.Mono) }
        Text("Only selected tables, ordinary stored columns, and bounded local row previews. Virtual/shadow tables, views, SQL execution and updates are unavailable.", color = Nova.TextDim, fontSize = 11.sp)
        OutlinedTextField(query, { query = it.take(200) }, label = { Text("Filter table names") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        tables.take(tableLimit).forEach { table ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(table.name, color = Nova.Text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(enabled = !busy, onClick = { onTable(table.name) }) { Text("Preview rows") }
            }
        }
        if (tables.size > tableLimit) OutlineButton("Show next 12 tables", Modifier.fillMaxWidth()) { tableLimit += 12 }
        state.preview?.let { preview ->
            var page by remember(preview) { mutableIntStateOf(0) }
            val pageSize = 5
            val total = maxOf(1, (preview.rows.size + pageSize - 1) / pageSize)
            ThinDivider()
            Text(preview.table, color = Nova.Text, fontWeight = FontWeight.Bold)
            Text("${preview.columns.size} stored columns${if (preview.moreColumns) " · more columns not shown" else ""}; ${preview.rows.size} rows${if (preview.moreRows) " · more rows not shown" else ""}. Values capped; BLOB content never shown.", color = Nova.TextDim, fontSize = 11.sp)
            preview.columns.forEach { column ->
                Text("${column.name} · ${column.type.ifBlank { "unspecified type" }}", color = Nova.Text, fontSize = 11.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = page > 0, onClick = { page-- }) { Text("Previous") }
                Text("Page ${page+1}/$total", color = Nova.Text, fontSize = 12.sp)
                TextButton(enabled = page + 1 < total, onClick = { page++ }) { Text("Next") }
            }
            // No clipboard/export control; this is local on-screen data from explicitly selected file/table.
            preview.rows.drop(page * pageSize).take(pageSize).forEachIndexed { index, row ->
                ThinDivider()
                Text("Preview row ${page * pageSize + index + 1}", color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                row.forEachIndexed { i, value ->
                    Text("${preview.columns[i].name}: $value", color = Nova.Text, fontSize = 11.sp)
                }
            }
        }
        if (!busy) OutlineButton("Close SQLite browser / clear preview", Modifier.fillMaxWidth(), onClick = onClose)
    }
}
