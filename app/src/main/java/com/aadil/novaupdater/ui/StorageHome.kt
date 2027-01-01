package com.aadil.novaupdater.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import java.io.File

internal data class HomeItem(val name: String, val folder: Boolean, val size: Long)
internal data class HomeDirectory(val entries: List<HomeItem>, val truncated: Boolean)

internal object StorageHome {
    fun resolve(root: File, parts: List<String>): File {
        var cursor = root.canonicalFile
        for (part in parts) {
            require(part.isNotEmpty() && part != "." && part != ".." && '/' !in part && '\\' !in part)
            val next = File(cursor, part)
            require(next.canonicalFile == next)
            cursor = next
        }
        return cursor
    }

    fun list(root: File, parts: List<String>): HomeDirectory? {
        val folder = resolve(root, parts)
        val entries = folder.listFiles() ?: return null
        val children = entries.asSequence().take(1500).filter { entry ->
            runCatching { entry.canonicalFile == entry && (entry.isDirectory || entry.isFile) }.getOrDefault(false)
        }.map { HomeItem(it.name, it.isDirectory, it.length()) }
            .sortedWith(compareByDescending<HomeItem> { it.folder }.thenBy { it.name.lowercase() }).toList()
        return HomeDirectory(children, entries.size > 1500)
    }
}

@Composable
internal fun StorageHomeCard(
    modifier: Modifier, side: WorkspaceSide, active: Boolean, busy: Boolean,
    root: File, parts: List<String>, move: (List<String>) -> Unit, mirror: () -> Unit, grant: () -> Unit,
) {
    var reload by remember { mutableIntStateOf(0) }
    var selected by remember(parts, reload) { mutableStateOf<HomeItem?>(null) }
    var loading by remember(parts, reload) { mutableStateOf(true) }
    var listing by remember(parts, reload) { mutableStateOf<HomeDirectory?>(null) }
    LaunchedEffect(root, parts, reload) {
        listing = withContext(Dispatchers.IO) { runCatching { StorageHome.list(root, parts) }.getOrNull() }
        loading = false
    }
    GlassCard(modifier, padding = PaddingValues(10.dp)) {
        Text("${side.label} · Internal storage", color = Nova.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) { move(parts) }.padding(vertical = 4.dp))
        HorizontalDivider(color = if (active) Nova.Accent else Nova.Stroke, thickness = 2.dp)
        Text((listOf(root.path) + parts).joinToString("/"), color = Nova.TextDim, fontSize = 12.sp,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            IconButton(onClick = { move(parts.dropLast(1)) }, enabled = !busy && parts.isNotEmpty()) { Icon(Icons.Rounded.ArrowUpward, "Parent folder") }
            IconButton(onClick = { move(emptyList()) }, enabled = !busy) { Icon(Icons.Rounded.Home, "Internal storage") }
            IconButton(onClick = { reload++ }, enabled = !busy) { Icon(Icons.Rounded.Refresh, "Refresh files") }
            IconButton(onClick = mirror, enabled = !busy) { Icon(Icons.Rounded.SwapHoriz, "Show in other pane") }
        }
        val folder = listing
        when {
            loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            folder == null -> Text("Android limits access here.", color = Nova.TextDim, fontSize = 13.sp)
            folder.entries.isEmpty() -> Text("No files visible here.", color = Nova.TextDim, fontSize = 13.sp)
            else -> {
                key(parts) {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = if (roomyText()) 210.dp else 310.dp)) {
                        items(folder.entries, key = { it.name }) { child ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .background(if (selected == child) Nova.CardHigh else Nova.Card)
                                .clickable(enabled = !busy) {
                                    if (child.folder) move(parts + child.name)
                                    else { move(parts); selected = child }
                                }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (child.folder) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                                    null, tint = if (child.folder) Nova.Accent else Nova.TextDim, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(child.name, color = Nova.Text, fontSize = 13.sp)
                            }
                        }
                    }
                }
                if (folder.truncated) Text("Showing the first 1,500 entries.", color = Nova.TextDim, fontSize = 12.sp)
                selected?.let { Text("${it.name} · ${it.size} bytes", color = Nova.TextDim, fontSize = 12.sp) }
            }
        }
        TextButton(onClick = grant, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Folder access", color = Nova.Text)
        }
    }
}
