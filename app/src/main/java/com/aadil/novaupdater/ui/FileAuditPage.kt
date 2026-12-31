package com.aadil.novaupdater.ui

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.*
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

/** Read-only, session-only document inspector. User selects a file or folder with Android SAF. */
@Composable
internal fun FileAuditPage() {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var task by remember { mutableStateOf<Job?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var root by remember { mutableStateOf<Uri?>(null) }
    var path by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var listing by remember { mutableStateOf<DirectoryAudit?>(null) }
    var selected by remember { mutableStateOf<AuditedDocument?>(null) }
    var hashes by remember { mutableStateOf<FileHashes?>(null) }
    var preview by remember { mutableStateOf<TextFilePreview?>(null) }
    var expected by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(DocumentSort.NAME) }
    var foldersOnly by remember { mutableStateOf(false) }

    fun select(file: AuditedDocument?) {
        selected = file
        hashes = null
        preview = null
        expected = ""
        error = null
    }

    fun start(block: suspend () -> Unit) {
        if (task != null) return
        error = null
        val next = scope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                error = "Could not read this selection. It may be unavailable, exceed a limit, or use an unsupported format."
            } finally {
                task = null
            }
        }
        task = next
        next.start()
    }

    fun browse(tree: Uri, newPath: List<Pair<String, String>>) {
        select(null)
        start {
            val job = currentCoroutineContext()
            val result = withContext(Dispatchers.IO) { DocumentAudit.list(resolver, tree, newPath.last().first) { job.ensureActive() } }
            job.ensureActive()
            root = tree
            path = newPath
            listing = result
            search = ""
        }
    }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && task == null) {
            val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
            if (id == null) error = "Could not open this folder."
            else browse(uri, listOf(id to "Selected folder"))
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && task == null) {
            select(null)
            start {
                val result = withContext(Dispatchers.IO) { DocumentAudit.details(resolver, uri) }
                currentCoroutineContext().ensureActive()
                select(result)
            }
        }
    }
    val files = remember(listing, search, sort, foldersOnly) {
        DocumentAudit.filter(listing?.files.orEmpty(), search, sort, foldersOnly)
    }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 30.dp)) {
        item {
            GlassCard {
                Text("File & folder inspector", color = Nova.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Browse a folder or inspect a file you select. Read-only: no extraction, deletion, installation, editing, broad storage access or upload.",
                    color = Nova.TextDim, fontSize = 13.sp)
                if (task == null) {
                    Spacer(Modifier.height(8.dp))
                    GradientButton("Choose a folder", Modifier.fillMaxWidth()) {
                        try { pickFolder.launch(null) }
                        catch (_: android.content.ActivityNotFoundException) { error = "No document picker is available." }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlineButton("Choose a file", Modifier.fillMaxWidth()) {
                        try { pickFile.launch(arrayOf("*/*")) }
                        catch (_: android.content.ActivityNotFoundException) { error = "No document picker is available." }
                    }
                }
                if (task != null) {
                    Spacer(Modifier.height(8.dp))
                    CircularProgressIndicator(color = Nova.Accent)
                    OutlineButton("Cancel", Modifier.fillMaxWidth()) { task?.cancel() }
                }
                error?.let { Text(it, color = Nova.Text, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
        selected?.let { file ->
            item {
                SectionHeader("Selected document", color = Nova.Accent)
                GlassCard {
                    SelectionContainer {
                        Column {
                            Text(file.name, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            InfoRow("MIME", file.mime ?: "Unknown")
                            InfoRow("Size", file.bytes?.let(InspectorLogic::formatBytes) ?: "Unknown")
                            file.modifiedAt?.let { InfoRow("Modified", DateFormat.getDateTimeInstance().format(Date(it))) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (task == null) {
                        OutlineButton("Compute file hashes (max 256 MiB)", Modifier.fillMaxWidth()) {
                            if ((file.bytes ?: 0L) > FileAuditLogic.MAX_HASH_BYTES) {
                                error = "File exceeds the 256 MiB hash limit."
                            } else start {
                                val job = currentCoroutineContext()
                                val result = withContext(Dispatchers.IO) {
                                    resolver.openInputStream(file.uri)?.use { input -> FileAuditLogic.hash(input) { job.ensureActive() } }
                                        ?: throw IllegalArgumentException("Could not open file")
                                }
                                job.ensureActive()
                                hashes = result
                            }
                        }
                        if (FileAuditLogic.allowsTextPreview(file.mime, file.name)) {
                            Spacer(Modifier.height(6.dp))
                            OutlineButton("Preview UTF-8 text (up to 64 KiB)", Modifier.fillMaxWidth()) {
                                start {
                                    val job = currentCoroutineContext()
                                    val result = withContext(Dispatchers.IO) {
                                        resolver.openInputStream(file.uri)?.use { input -> FileAuditLogic.preview(input) { job.ensureActive() } }
                                            ?: throw IllegalArgumentException("Could not open file")
                                    }
                                    job.ensureActive()
                                    preview = result
                                }
                            }
                        }
                    }
                    hashes?.let { h ->
                        Spacer(Modifier.height(8.dp))
                        Text("Exact bytes hashed: ${h.bytes}", color = Nova.TextDim, fontSize = 12.sp)
                        SelectionContainer {
                            Column {
                                listOf("SHA-256" to h.sha256, "SHA-512" to h.sha512, "MD5 (legacy checksum only)" to h.md5).forEach { (label, value) ->
                                    Text(label, color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                                    Text(value, color = Nova.Text, fontFamily = Nova.Mono, fontSize = 12.sp)
                                }
                            }
                        }
                        OutlinedTextField(value = expected, onValueChange = { expected = it.take(160) },
                            singleLine = true, label = { Text("Compare known expected checksum") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        if (expected.isNotBlank()) {
                            val compared = FileAuditLogic.compare(expected, h)
                            Text(if (compared == null) "Enter a complete MD5, SHA-256 or SHA-512 digest."
                                else "${compared.first}: ${if (compared.second) "Matches" else "Does not match"}",
                                color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                        Text("A matching checksum does not establish the file is safe or trusted; verify the source separately.", color = Nova.TextDim, fontSize = 12.sp)
                    }
                    preview?.let { p ->
                        Spacer(Modifier.height(8.dp))
                        Text(if (p.truncated) "Text preview (partial)" else "Text preview", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        // Bound displayed text further for predictable Compose layout; the selected file is never stored.
                        val shown = p.text.take(12000)
                        SelectionContainer {
                            Text(shown, color = Nova.Text, fontSize = 12.sp, fontFamily = Nova.Mono)
                        }
                        if (p.text.length > shown.length) Text("Display limited to the first 12,000 characters.", color = Nova.TextDim, fontSize = 12.sp)
                        OutlineButton("Clear preview", Modifier.fillMaxWidth()) { preview = null }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (task == null) OutlineButton("Clear selection", Modifier.fillMaxWidth()) { select(null) }
                }
            }
        }
        listing?.let { directory ->
            item {
                SectionHeader("Folder · ${path.lastOrNull()?.second ?: "Selected folder"}", color = Nova.Accent)
                GlassCard {
                    if (path.size > 1 && task == null) OutlineButton("Up one folder", Modifier.fillMaxWidth()) {
                        root?.let { browse(it, path.dropLast(1)) }
                    }
                    OutlinedTextField(value = search, onValueChange = { search = it.take(200) }, singleLine = true,
                        label = { Text("Search name or MIME type") }, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DocumentSort.entries.forEach { choice ->
                            FilterChip(selected = sort == choice, onClick = { sort = choice }, label = { Text(choice.label) })
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Folders only", color = Nova.Text, modifier = Modifier.weight(1f))
                        NovaSwitch(foldersOnly, { foldersOnly = it })
                    }
                    Text("${files.size} of ${directory.files.size} items${if (directory.truncated) " · partial listing" else ""}", color = Nova.TextDim, fontSize = 12.sp)
                    if (directory.truncated) Text("The folder listing is limited to 1,500 entries.", color = Nova.TextDim, fontSize = 12.sp)
                }
            }
            itemsIndexed(files) { _, file ->
                Column(Modifier.fillMaxWidth().clickable(enabled = task == null) {
                    if (file.directory) {
                        val id = file.id
                        if (id != null) root?.let { browse(it, path + (id to file.name)) }
                    } else select(file)
                }.padding(vertical = 9.dp, horizontal = 8.dp)) {
                    Text(if (file.directory) "Folder · ${file.name}" else file.name, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    if (!file.directory) Text(listOfNotNull(file.mime, file.bytes?.let(InspectorLogic::formatBytes)).joinToString(" · ").ifBlank { "Metadata unknown" },
                        color = Nova.TextDim, fontSize = 12.sp)
                }
                ThinDivider()
            }
        }
    }
}
