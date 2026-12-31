package com.aadil.novaupdater.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.BuildConfig
import com.aadil.novaupdater.core.InspectorLogic
import com.aadil.novaupdater.core.ManagedApp
import com.aadil.novaupdater.core.ManagedAppLogic
import com.aadil.novaupdater.core.ManagedAppsRepository
import com.aadil.novaupdater.core.ManagedDetail
import com.aadil.novaupdater.core.ManagedFilter
import com.aadil.novaupdater.core.ManagedSort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** App Manager-style local workspace. Scope, destructive-operation limits and export policy remain explicit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManagedAppsPage() {
    val context = LocalContext.current
    val repo = remember(context.applicationContext) { ManagedAppsRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(ManagedFilter.ALL) }
    var sort by remember { mutableStateOf(ManagedSort.LABEL) }
    var generation by remember { mutableStateOf(0) }
    var inventory by remember { mutableStateOf<List<ManagedApp>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var opened by remember { mutableStateOf<ManagedApp?>(null) }
    var detail by remember { mutableStateOf<ManagedDetail?>(null) }
    var detailError by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var verifying by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var pendingMetadata by remember { mutableStateOf<List<ManagedApp>?>(null) }
    var pendingBackup by remember { mutableStateOf<List<ManagedApp>?>(null) }
    val full = BuildConfig.INSTALL_ENABLED

    LaunchedEffect(generation) {
        loading = true
        loadError = false
        detail = null
        detailError = false
        opened = null
        selection = emptySet()
        try { inventory = repo.inventory() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { inventory = null; loadError = true }
        finally { loading = false }
    }

    LaunchedEffect(opened) {
        detail = null
        detailError = false
        val item = opened ?: return@LaunchedEffect
        try { detail = repo.details(item) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { detailError = true }
    }

    val createJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val snapshot = pendingMetadata
        pendingMetadata = null
        if (uri == null || snapshot == null) return@rememberLauncherForActivityResult
        writing = true
        scope.launch {
            try {
                val count = repo.exportMetadata(snapshot) { context.contentResolver.openOutputStream(uri, "wt") }
                feedback = "Saved metadata for $count selected apps to your document."
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { feedback = "Metadata could not be saved. The chosen destination may be incomplete." }
            finally { writing = false }
        }
    }

    val createZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val snapshot = pendingBackup
        pendingBackup = null
        if (uri == null || snapshot == null || !full) return@rememberLauncherForActivityResult
        writing = true
        scope.launch {
            try {
                val saved = repo.exportApks(snapshot) { context.contentResolver.openOutputStream(uri, "wt") }
                feedback = "Verified local archive: ${saved.appCount} apps, ${saved.parts} original APK files, ${InspectorLogic.formatBytes(saved.archiveBytes)}. SHA-256: ${saved.sha256}. No app data or automatic restore."
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { feedback = "Backup not verified. A selected app may have changed, be unreadable, exceed the size limit, or the destination failed. Refresh and select fewer apps. Do not use an incomplete destination." }
            finally { writing = false }
        }
    }

    val list = inventory.orEmpty()
    val displayed = remember(list, filter, sort, query) { ManagedAppLogic.filterAndSort(list, filter, sort, query) }
    val selectedRows = remember(list, selection) { ManagedAppLogic.selection(list, selection) }
    val busy = loading || writing || verifying || pendingMetadata != null || pendingBackup != null
    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("App manager", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Nova.Text)
            Text(if (full) "Apps visible to Android in the Full edition. Work only with selected packages."
                 else "Play edition shows only apps Android permits XyperOTA to see; the count is not a complete device inventory.",
                color = Nova.TextDim, fontSize = 13.sp)
            Text("Local only. Opening an app or its system settings is your choice. No private app data, silent install or package changes.",
                color = Nova.TextDim, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (loading) "Reading visible packages…" else if (loadError) "Inventory unavailable" else "${displayed.size} visible matches of ${list.size}", color = Nova.Text)
                TextButton(enabled = !busy, onClick = { generation++ }) { Text("Refresh") }
            }
            SearchBox(query) { query = it.take(160) }
            Spacer(Modifier.height(6.dp))
            Text("Filter", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ManagedFilter.entries.forEach {
                    FilterChip(selected = filter == it, onClick = { filter = it },
                        label = { Text(it.title) }, enabled = !busy)
                }
            }
            Text("Sort by", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ManagedSort.entries.forEach {
                    FilterChip(selected = sort == it, onClick = { sort = it },
                        label = { Text(it.title) }, enabled = !busy)
                }
            }
            GlassCard {
                Text("${selectedRows.size} selected (including selections hidden by filters)", color = Nova.Text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(enabled = !busy && displayed.isNotEmpty(),
                        onClick = { selection = selection + displayed.map { it.pkg } }) { Text("Select matches") }
                    TextButton(enabled = !busy && selection.isNotEmpty(), onClick = { selection = emptySet() }) { Text("Clear") }
                }
                TextButton(enabled = !busy && selectedRows.isNotEmpty(), onClick = {
                    feedback = null
                    pendingMetadata = selectedRows.toList()
                    try { createJson.launch("XyperOTA-selected-apps.json") }
                    catch (_: Exception) { pendingMetadata = null; feedback = "Document picker unavailable." }
                }) { Text("Export selected metadata") }
                if (full) {
                    Text("APK backup copies original base and split APK files; up to 20 apps and 512 MiB combined. Includes manifest and SHA-256 checks. No app data, install or restore.",
                        fontSize = 12.sp, color = Nova.TextDim)
                    TextButton(enabled = !busy && ManagedAppLogic.shouldBackup(selectedRows, full), onClick = {
                        feedback = null
                        pendingBackup = selectedRows.toList()
                        try { createZip.launch("XyperOTA-apk-backup.zip") }
                        catch (_: Exception) { pendingBackup = null; feedback = "Document picker unavailable." }
                    }) { Text("Create verified APK backup") }
                } else {
                    Text("APK-file backup is Full edition only. You can export metadata for visible apps here.",
                        color = Nova.TextDim, fontSize = 12.sp)
                }
                ManagedBatchReviewCard(selectedRows, enabled = !busy)
                if (writing) Text("Preparing selected export locally…", color = Nova.TextDim)
                feedback?.let { Text(it, color = Nova.Text, fontSize = 13.sp) }
            }
            GlassCard {
                ManagedBackupVerifierCard(enabled = !busy, onBusy = { verifying = it })
            }
        }
        if (!loading && displayed.isEmpty()) {
            item { Text(if (loadError) "Try Refresh. Android may have denied the package query."
                else "No matching visible packages. Try another filter.", color = Nova.TextDim) }
        }
        items(displayed, key = { it.pkg }) { row ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = row.pkg in selection, enabled = !busy,
                        onCheckedChange = { checked -> selection = if (checked) selection + row.pkg else selection - row.pkg })
                    AppIcon(row.pkg, 40.dp)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(row.label, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text(row.pkg, color = Nova.TextDim, fontSize = 12.sp)
                        Text("${row.versionName ?: "Unknown version"} · ${if (row.system || row.updatedSystem) "System" else "User"} · ${if (row.enabled) "Enabled" else "Disabled"}",
                            color = Nova.TextDim, fontSize = 12.sp)
                    }
                }
                TextButton(enabled = !busy, onClick = { opened = if (opened?.pkg == row.pkg) null else row }) {
                    Text(if (opened?.pkg == row.pkg) "Hide details" else "Details")
                }
                if (opened?.pkg == row.pkg) {
                    when {
                        detailError -> Text("Details unavailable; refresh this inventory.", color = Nova.TextDim)
                        detail?.app?.pkg != row.pkg -> Text("Reading selected app…", color = Nova.TextDim)
                        else -> detail?.let { data ->
                            val openAppInfo = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", row.pkg, null)))
                                } catch (_: RuntimeException) { feedback = "App settings unavailable." }
                            }
                            ManagedDetailCard(data)
                            ManagedAppEvidencePanel(row)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (data.launchable) {
                                    TextButton(enabled = !busy, onClick = {
                                        try {
                                            val launch = context.packageManager.getLaunchIntentForPackage(row.pkg)
                                            if (launch?.component?.packageName == row.pkg) context.startActivity(launch)
                                            else feedback = "No public launcher is currently available."
                                        } catch (_: RuntimeException) { feedback = "This app could not be launched." }
                                    }) { Text("Launch") }
                                }
                                TextButton(enabled = !busy, onClick = openAppInfo) { Text("App info") }
                                TextButton(enabled = !busy, onClick = {
                                    try { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, row.pkg)) }
                                    catch (_: RuntimeException) { openAppInfo() }
                                }) { Text("Notifications") }
                                if (Build.VERSION.SDK_INT >= 31) {
                                    TextButton(enabled = !busy, onClick = {
                                        try {
                                            context.startActivity(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS)
                                                .setData(Uri.fromParts("package", row.pkg, null)))
                                        } catch (_: RuntimeException) { openAppInfo() }
                                    }) { Text("Open links") }
                                }
                            }
                            feedback?.let { Text(it, color = Nova.TextDim, fontSize = 12.sp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManagedDetailCard(data: ManagedDetail) {
    fun date(value: Long?): String = value?.let {
        java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))
    } ?: "Unknown"
    var components by remember(data.app.pkg) { mutableStateOf(false) }
    var permissions by remember(data.app.pkg) { mutableStateOf(false) }
    ThinDivider()
    Text("Package details", color = Nova.Text, fontWeight = FontWeight.Bold)
    InfoRow("Version code", data.app.versionCode.toString())
    InfoRow("Min / target SDK", "${data.app.minSdk ?: "Unknown"} / ${data.app.targetSdk ?: "Unknown"}")
    InfoRow("First installed", date(data.app.firstInstalled))
    InfoRow("Last updated", date(data.app.lastUpdated))
    InfoRow("System update", if (data.app.updatedSystem) "Yes" else "No")
    InfoRow("Installer", data.installer ?: "Unknown / not visible")
    InfoRow("Initiating installer", data.initiatingInstaller ?: "Unknown / not visible")
    InfoRow("OS source code", data.source?.toString() ?: "Unknown")
    InfoRow("Base revision", data.baseRevision.toString())
    InfoRow("Split revisions", data.splitRevisions?.size?.toString() ?: "Unknown")
    data.splitRevisions?.entries?.take(20)?.forEach { InfoRow(it.key, it.value.toString()) }
    if ((data.splitRevisions?.size ?: 0) > 20) Text("First 20 split revisions shown.", fontSize = 12.sp, color = Nova.TextDim)
    if (BuildConfig.INSTALL_ENABLED) {
        InfoRow("Readable APK parts", data.readableApkParts?.toString() ?: "Unknown / unavailable")
        InfoRow("APK bytes", data.apkBytes?.let { InspectorLogic.formatBytes(it) } ?: "Unknown")
        Text("Backup readiness is an observation, not a guarantee of restore or signing compatibility.",
            fontSize = 12.sp, color = Nova.TextDim)
    }
    Text("Observed current signing certificates", color = Nova.Text, fontWeight = FontWeight.SemiBold)
    if (!data.signatureKnown) {
        Text("Unknown / incomplete signing evidence.", color = Nova.TextDim)
    } else {
        data.signatures.forEach { Text(it, color = Nova.Text, fontSize = 11.sp, fontFamily = Nova.Mono) }
    }
    Text("A fingerprint is identity evidence, not a guarantee of app safety.", color = Nova.TextDim, fontSize = 12.sp)
    TextButton(onClick = { components = !components }) {
        Text("Components: ${data.components.size} declared/visible (${data.components.count { it.exported }} exported)")
    }
    if (components) {
        data.components.take(120).forEach { item ->
            Text("${item.type}: ${item.name}", color = Nova.Text, fontSize = 12.sp)
            Text("${if (item.exported) "Exported" else "Not exported"} · ${if (item.enabled) "Enabled" else "Disabled"} · ${item.requiredPermission ?: "No component permission reported"}",
                color = Nova.TextDim, fontSize = 12.sp)
        }
        if (data.components.size > 120) Text("First 120 shown. See Inspect APK for full metadata.", color = Nova.TextDim, fontSize = 12.sp)
        Text("Declared exported components alone do not establish a vulnerability.", color = Nova.TextDim, fontSize = 12.sp)
    }
    TextButton(onClick = { permissions = !permissions }) {
        Text("Permissions: ${data.permissions.size} requested")
    }
    if (permissions) {
        data.permissions.take(120).forEach { permission ->
            Text(permission.name, color = Nova.Text, fontSize = 12.sp)
            Text(when (permission.granted) { true -> "Granted"; false -> "Not granted"; null -> "Unknown" },
                color = Nova.TextDim, fontSize = 12.sp)
        }
        if (data.permissions.size > 120) Text("First 120 permissions shown.", color = Nova.TextDim, fontSize = 12.sp)
    }
}
