package com.aadil.novaupdater.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.*
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ManifestInspectorCard(report: InspectorReport) {
    val data = report.manifestDetails ?: return
    var kind by remember(data) { mutableStateOf<ManifestComponentKind?>(null) }
    var exportedOnly by remember(data) { mutableStateOf(false) }
    var query by remember(data) { mutableStateOf("") }
    var showComponents by remember(data) { mutableStateOf(false) }
    var limit by remember(data, kind, exportedOnly, query) { mutableIntStateOf(30) }
    GlassCard {
        Text("Manifest details · read-only", color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("Metadata reported by Android. Exported means potentially accessible subject to permissions and Android rules, not proof of a vulnerability.",
            color = Nova.TextDim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        data.packageEnabled?.let { InfoRow("Application enabled flag", if (it) "Yes" else "No") }
        data.applicationFlags.forEach { (name, value) -> InfoRow(name, if (value) "Yes" else "No") }
        Text("Flags do not establish actual backup eligibility, network policy or runtime component state.", color = Nova.TextDim, fontSize = 11.sp)
        if (report.picked == null) {
            InfoRow("Installer package", data.installer ?: "Not reported / no visible installer")
            data.firstInstalledAt?.let { InfoRow("First installed", DateFormat.getDateTimeInstance().format(Date(it))) }
            data.updatedAt?.let { InfoRow("Last updated", DateFormat.getDateTimeInstance().format(Date(it))) }
        }
        Spacer(Modifier.height(6.dp))
        InfoRow("Manifest components available", "${data.components.size} of ${data.componentTotal}")
        InfoRow("Exported in available list", data.components.count { it.exported }.toString())
        OutlineButton(if (showComponents) "Hide component details" else "Inspect declared components", Modifier.fillMaxWidth()) {
            showComponents = !showComponents
        }
        if (showComponents) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = kind == null, onClick = { kind = null }, label = { Text("All") })
                ManifestComponentKind.entries.forEach { choice ->
                    FilterChip(selected = kind == choice, onClick = { kind = choice }, label = { Text(choice.label) })
                }
            }
            OutlinedTextField(value = query, onValueChange = { query = it.take(200) }, label = { Text("Search component, permission or authority") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Show exported only", color = Nova.Text, modifier = Modifier.weight(1f))
                NovaSwitch(exportedOnly, { exportedOnly = it })
            }
            val matches = remember(data, kind, exportedOnly, query) { ManifestInspector.filter(data.components, kind, exportedOnly, query) }
            Text("${matches.size} matching · showing ${minOf(limit, matches.size)}", color = Nova.TextDim, fontSize = 12.sp)
            matches.take(limit).forEach { component ->
                Spacer(Modifier.height(8.dp))
                SelectionContainer {
                    Column {
                        Text(component.name, color = Nova.Text, fontSize = 12.sp, fontFamily = Nova.Mono)
                        Text("${component.kind.label} · ${if (component.exported) "Exported" else "Not exported"} · ${if (component.enabled) "Enabled flag" else "Disabled flag"}",
                            color = Nova.TextDim, fontSize = 12.sp)
                        component.processName?.let { Text("Process: $it", color = Nova.TextDim, fontSize = 12.sp) }
                        component.permission?.let { Text("Requires: $it", color = Nova.TextDim, fontSize = 12.sp) }
                        component.authority?.let { Text("Authority: $it", color = Nova.TextDim, fontSize = 12.sp) }
                        component.readPermission?.let { Text("Read permission: $it", color = Nova.TextDim, fontSize = 12.sp) }
                        component.writePermission?.let { Text("Write permission: $it", color = Nova.TextDim, fontSize = 12.sp) }
                        component.grantsUris?.let { Text("URI grant flag: ${if (it) "Yes" else "No"}", color = Nova.TextDim, fontSize = 12.sp) }
                    }
                }
            }
            if (matches.size > limit) OutlineButton("Show next 30", Modifier.fillMaxWidth()) { limit += 30 }
            if (data.components.size < data.componentTotal) Text("The component index is bounded; some entries were unavailable or omitted.", color = Nova.TextDim, fontSize = 12.sp)
        }
        ManifestDetailList("Requested hardware features", data.features.map { "${it.name} · ${if (it.required) "Required" else "Optional"}" })
        ManifestDetailList("Declared custom permissions", data.declaredPermissions.map { "${it.name} · ${it.protection}" })
        ManifestDetailList("Application metadata keys (values withheld)", data.metadataKeys)
        ManifestDetailList("Declared split names", data.splitNames)
    }
}

@Composable
private fun ManifestDetailList(title: String, items: List<String>) {
    var expanded by remember(title, items) { mutableStateOf(false) }
    var limit by remember(title, items) { mutableIntStateOf(30) }
    Spacer(Modifier.height(8.dp))
    OutlineButton("$title · ${items.size}", Modifier.fillMaxWidth()) { expanded = !expanded }
    if (expanded) {
        if (items.isEmpty()) Text("No entries reported by Android in this inspection.", color = Nova.TextDim, fontSize = 12.sp)
        SelectionContainer {
            Column {
                items.take(limit).forEach { Text(it, color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 3.dp)) }
            }
        }
        if (items.size > limit) OutlineButton("Show next 30", Modifier.fillMaxWidth()) { limit += 30 }
    }
}

@Composable
internal fun ApkArchiveInventoryCard(report: InspectorReport) {
    if (report.picked == null) return
    val data = report.archiveInventory
    GlassCard {
        Text("APK archive index", color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("List ZIP entry names and sizes without extracting, modifying or executing anything.", color = Nova.TextDim, fontSize = 12.sp)
        if (data == null) {
            Text("Archive metadata could not be read.", color = Nova.TextDim, fontSize = 12.sp)
        } else {
            var open by remember(data) { mutableStateOf(false) }
            var query by remember(data) { mutableStateOf("") }
            var limit by remember(data, query) { mutableIntStateOf(30) }
            Spacer(Modifier.height(8.dp))
            InfoRow("Indexed entries", "${data.entries.size}${if (data.truncated) " (partial)" else ""}")
            data.categoryCounts().toList().sortedBy { it.first }.forEach { (label, count) -> InfoRow(label, count.toString()) }
            OutlineButton(if (open) "Hide archive entries" else "Browse archive entries", Modifier.fillMaxWidth()) { open = !open }
            if (open) {
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = query, onValueChange = { query = it.take(200) }, singleLine = true,
                    label = { Text("Search file path") }, modifier = Modifier.fillMaxWidth())
                val matches = remember(data, query) { data.search(query) }
                Text("${matches.size} matches in the indexed entries", color = Nova.TextDim, fontSize = 12.sp)
                matches.take(limit).forEach { entry ->
                    Spacer(Modifier.height(7.dp))
                    SelectionContainer {
                        Column {
                            Text(entry.name, color = Nova.Text, fontSize = 12.sp, fontFamily = Nova.Mono)
                            if (entry.directory) Text("Folder entry", color = Nova.TextDim, fontSize = 11.sp)
                            else Text("Uncompressed: ${entry.uncompressedBytes?.let(InspectorLogic::formatBytes) ?: "unknown"} · compressed: ${entry.compressedBytes?.let(InspectorLogic::formatBytes) ?: "unknown"}",
                                color = Nova.TextDim, fontSize = 11.sp)
                        }
                    }
                }
                if (matches.size > limit) OutlineButton("Show next 30", Modifier.fillMaxWidth()) { limit += 30 }
            }
        }
    }
}
