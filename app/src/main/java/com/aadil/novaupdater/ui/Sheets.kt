package com.aadil.novaupdater.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.ApkCheck
import com.aadil.novaupdater.core.AppAnalysis
import com.aadil.novaupdater.core.AppDiff
import com.aadil.novaupdater.core.InstallState
import com.aadil.novaupdater.data.DetailUiState
import com.aadil.novaupdater.data.ReportKind
import com.aadil.novaupdater.data.ReportSummary

// ---------------------------------------------------------------- App sheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailSheet(
    d: DetailUiState,
    reportsEnabled: Boolean,
    apkMirrorUrl: (String) -> String,
    apkMirrorSearchUrl: (String) -> String,
    onPickApk: (String) -> Unit,
    onReport: () -> Unit,
    onLinkApkMirror: () -> Unit,
    onUnlinkApkMirror: () -> Unit,
    installEnabled: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Nova.BgBottom) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(d.app.packageName, 64.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.app.label, color = Nova.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(d.app.packageName, color = Nova.TextDim, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    Text("Installed: ${d.app.versionName} (${d.app.versionCode})", color = Nova.TextFaint, fontSize = 12.sp)
                }
            }

            // Community reports warning comes first when it matters.
            d.reports?.let { r ->
                if (r.shouldWarn) {
                    Spacer(Modifier.height(14.dp))
                    WarningBox(
                        "${r.problems} people reported problems with this version. Read the reports before updating.",
                        Nova.Red,
                    )
                }
            }

            // MobileOS Updates (system apps)
            d.system?.let { st ->
                SectionHeader("MobileOS Updates")
                GlassCard {
                    val latest = st.latest
                    if (latest == null) {
                        Text(st.error ?: "No releases found for your region.", color = Nova.TextDim)
                    } else {
                        InfoRow("Newest for you", latest.versionName, if (st.hasUpdate) Nova.Accent else Nova.Green)
                        InfoRow("Version code", latest.versionCode.toString())
                        latest.date?.let { InfoRow("Released", it) }
                        latest.size?.let { InfoRow("Size", it) }
                        if (st.newerLineAvailable) {
                            InfoRow("Newer major version", st.newestOverall?.versionName ?: "", Nova.Amber)
                            Text(
                                "A newer major version exists. It may be made for a newer HyperOS than yours, so " +
                                    "check it suits your system before installing.",
                                color = Nova.TextDim, fontSize = 12.sp,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlineButton("Download page", Modifier.weight(1f), Icons.Filled.Language) {
                                openUrl(context, latest.pageUrl)
                            }
                            OutlineButton("All versions", Modifier.weight(1f), Icons.Filled.Search) {
                                openUrl(context, st.sourcePage)
                            }
                        }
                    }
                }
            }

            // APKMirror
            SectionHeader("APKMirror", color = Nova.Accent2)
            GlassCard {
                when {
                    d.apkMirrorLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Nova.Accent2, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Looking up this app on APKMirror…", color = Nova.TextDim)
                    }
                    d.apkMirror != null -> {
                        val item = d.apkMirror
                        InfoRow("Latest", item.versionName ?: item.title, Nova.Accent2)
                        item.pubDate?.let { InfoRow("Published", it.substringBeforeLast(":").take(22)) }
                        item.description?.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.height(6.dp))
                            Text("What's new (from APKMirror)", color = Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(it.take(600), color = Nova.Text, fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlineButton("Open release on APKMirror", Modifier.fillMaxWidth(), Icons.Filled.Language) {
                            openUrl(context, item.link)
                        }
                    }
                    d.apkMirrorPath != null -> {
                        Text("Linked to APKMirror, but its feed has no newer stable release right now.", color = Nova.TextDim)
                        Spacer(Modifier.height(10.dp))
                        OutlineButton("Open on APKMirror", Modifier.fillMaxWidth(), Icons.Filled.Language) {
                            openUrl(context, apkMirrorUrl(d.apkMirrorPath))
                        }
                    }
                    else -> {
                        Text(
                            "Not tracked on APKMirror yet. Search for it in your browser, copy the app's APKMirror link, " +
                                "then tap Link page. Nova Updater then checks its feed, at most every 6 hours.",
                            color = Nova.TextDim, fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlineButton("Search", Modifier.weight(1f), Icons.Filled.Search) {
                                openUrl(context, apkMirrorSearchUrl(d.app.packageName))
                            }
                            OutlineButton("Link page", Modifier.weight(1f), Icons.Filled.Language, onClick = onLinkApkMirror)
                        }
                    }
                }
                if (d.apkMirrorPath != null) {
                    Text(
                        "Unlink this APKMirror page",
                        color = Nova.TextFaint, fontSize = 12.sp,
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .clickable(onClick = onUnlinkApkMirror),
                    )
                }
            }

            // Install
            SectionHeader("Install an update", color = Nova.Green)
            if (!installEnabled) GlassCard {
                Text(
                    "This edition can't install apps. Download the update on the source page and install it there, " +
                        "or use the full edition from GitHub.",
                    color = Nova.TextDim, fontSize = 13.sp,
                )
            } else GlassCard {
                Text(
                    "1. Download the APK from one of the pages above.\n" +
                        "2. Tap below and pick the downloaded file.\n" +
                        "3. Nova Updater checks the package, version and signing key, and shows what changes inside the app.\n" +
                        "4. Android asks you to confirm the install.",
                    color = Nova.TextDim, fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))
                GradientButton("Choose downloaded APK", Modifier.fillMaxWidth(), Icons.Filled.FileOpen) {
                    onPickApk(d.app.packageName)
                }
            }

            // Reports
            SectionHeader("Community reports", color = Nova.Amber)
            GlassCard {
                if (!reportsEnabled) {
                    Text("Reports aren't switched on in this build yet (see the setup guide).", color = Nova.TextDim, fontSize = 13.sp)
                } else {
                    ReportsSummaryView(d.reports, d.reportsError)
                    Spacer(Modifier.height(10.dp))
                    OutlineButton("Report a problem", Modifier.fillMaxWidth(), Icons.Filled.BugReport, onClick = onReport)
                }
            }

            // Analysis
            SectionHeader("Inside this app", color = Nova.Cyan)
            val a = d.analysis
            if (a == null) {
                Text("Analysing…", color = Nova.TextDim)
            } else {
                AnalysisView(a)
            }
        }
    }
}

@Composable
private fun ReportsSummaryView(r: ReportSummary?, error: String?) {
    when {
        error != null -> Text("Couldn't load reports: $error", color = Nova.TextDim, fontSize = 13.sp)
        r == null -> Text("Loading reports…", color = Nova.TextDim, fontSize = 13.sp)
        r.problems == 0 && r.worksFine == 0 -> Text("No reports for this version yet.", color = Nova.TextDim, fontSize = 13.sp)
        else -> {
            InfoRow("Problems reported", r.problems.toString(), if (r.problems > 0) Nova.Red else Nova.Text)
            InfoRow("Works fine", r.worksFine.toString(), Nova.Green)
            r.recent.filter { it.message.isNotBlank() }.take(3).forEach {
                Text("• ${it.kind.label}: ${it.message}", color = Nova.TextDim, fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalysisView(a: AppAnalysis) {
    GlassCard {
        InfoRow("Target SDK", a.targetSdk?.let { "API $it" } ?: "?")
        InfoRow("Min SDK", a.minSdk?.let { "API $it" } ?: "?")
        InfoRow("ABIs", if (a.abis.isEmpty()) "None (no native code)" else a.abis.sorted().joinToString())
        if (a.frameworks.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                a.frameworks.sorted().forEach { StatusChip(it, Nova.Cyan) }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    GlassCard {
        Text(
            if (a.trackers.isEmpty()) "No known trackers found" else "${a.trackers.size} known trackers",
            color = if (a.trackers.isEmpty()) Nova.Green else Nova.Amber,
            fontWeight = FontWeight.Bold,
        )
        a.trackers.sorted().forEach { Text("• $it", color = Nova.Text, fontSize = 13.sp) }
    }
    Spacer(Modifier.height(10.dp))
    ExpandList("Activities", a.activities)
    ExpandList("Services", a.services)
    ExpandList("Receivers", a.receivers)
    ExpandList("Providers", a.providers)
    ExpandList("Permissions", a.permissions)
    ExpandList("Native libraries", a.nativeLibs)
}

@Composable
private fun ExpandList(title: String, items: Set<String>) {
    var open by remember { mutableStateOf(false) }
    GlassCard(
        modifier = Modifier.padding(vertical = 4.dp),
        padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        onClick = { open = !open },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Nova.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("${items.size}", color = Nova.Accent, fontWeight = FontWeight.Bold)
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            items.sorted().forEach {
                Text(it, color = Nova.TextDim, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

@Composable
fun WarningBox(text: String, color: Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Warning, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Nova.Text, fontSize = 13.sp)
    }
}

// ---------------------------------------------------------------- APK check (before install)

@Composable
fun ApkCheckDialog(
    check: ApkCheck,
    reports: ReportSummary?,
    installerLabel: String,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmedWarning by remember { mutableStateOf(false) }
    val needsExtraConfirm = reports?.shouldWarn == true || check.diff?.addedTrackers?.isNotEmpty() == true
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Nova.BgBottom,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (check.canInstall) Icons.Filled.CheckCircle else Icons.Filled.Error, null,
                    tint = if (check.canInstall) Nova.Green else Nova.Red,
                )
                Spacer(Modifier.width(10.dp))
                Text(if (check.canInstall) "Ready to install" else "Can't install this file", color = Nova.Text)
            }
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(check.label, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(check.packageName, color = Nova.TextDim, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.height(10.dp))
                InfoRow("Installed", check.installedVersionName?.let { "$it (${check.installedVersionCode})" } ?: "Not installed")
                InfoRow("This file", "${check.newVersionName} (${check.newVersionCode})", Nova.Accent)
                InfoRow(
                    "Signing key",
                    if (check.signatureMatches) "Matches installed app" else "Doesn't match",
                    if (check.signatureMatches) Nova.Green else Nova.Red,
                )
                InfoRow("Installer", installerLabel)
                check.problems.forEach { Spacer(Modifier.height(6.dp)); WarningBox(it, Nova.Red) }
                check.warnings.forEach { Spacer(Modifier.height(6.dp)); WarningBox(it, Nova.Amber) }
                reports?.let { r ->
                    if (r.problems > 0) {
                        Spacer(Modifier.height(6.dp))
                        WarningBox("${r.problems} community reports of problems with this version.", if (r.shouldWarn) Nova.Red else Nova.Amber)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("What changes inside the app", color = Nova.Text, fontWeight = FontWeight.Bold)
                DiffView(check.diff)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Only install APKs you trust. A modified or mismatched APK can break your phone or put your data at risk. " +
                        "Android will still ask you to confirm.",
                    color = Nova.TextFaint, fontSize = 11.sp,
                )
                if (check.canInstall && needsExtraConfirm) {
                    Spacer(Modifier.height(8.dp))
                    ToggleRow("I've read the warnings above", confirmedWarning) { confirmedWarning = it }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onInstall,
                enabled = check.canInstall && (!needsExtraConfirm || confirmedWarning),
            ) { Text("Install", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun DiffView(diff: AppDiff?) {
    if (diff == null) {
        Text("No comparison available (the app isn't installed or couldn't be read).", color = Nova.TextDim, fontSize = 13.sp)
        return
    }
    if (diff.isEmpty) {
        Text("No changes to components, permissions, trackers or libraries.", color = Nova.TextDim, fontSize = 13.sp)
        return
    }
    diff.sections.forEach { s ->
        var open by remember(s.title) { mutableStateOf(s.title == "Trackers" || s.title == "Permissions") }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Nova.Card)
                .clickable { open = !open }
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.title, color = Nova.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (s.added.isNotEmpty()) Text("+${s.added.size} ", color = Nova.Green, fontWeight = FontWeight.Bold)
                if (s.removed.isNotEmpty()) Text("−${s.removed.size}", color = Nova.Red, fontWeight = FontWeight.Bold)
            }
            if (open) {
                s.added.forEach { Text("+ $it", color = Nova.Green, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
                s.removed.forEach { Text("− $it", color = Nova.Red, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
            }
        }
    }
}

// ---------------------------------------------------------------- Install progress

@Composable
fun InstallStateDialog(state: InstallState, onDismiss: () -> Unit) {
    if (state is InstallState.Idle) return
    AlertDialog(
        onDismissRequest = { if (state !is InstallState.Working) onDismiss() },
        containerColor = Nova.BgBottom,
        title = {
            Text(
                when (state) {
                    is InstallState.Working -> "Installing"
                    is InstallState.Done -> "Updated"
                    is InstallState.Failed -> "Not installed"
                    InstallState.Idle -> ""
                },
                color = Nova.Text,
            )
        },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state is InstallState.Working) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = Nova.Accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    when (state) {
                        is InstallState.Working -> state.message
                        is InstallState.Done -> "The update was installed."
                        is InstallState.Failed -> state.message
                        InstallState.Idle -> ""
                    },
                    color = Nova.TextDim,
                )
            }
        },
        confirmButton = {
            if (state !is InstallState.Working) TextButton(onClick = onDismiss) { Text("OK") }
        },
    )
}

// ---------------------------------------------------------------- Report a problem

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportDialog(appLabel: String, versionName: String, onSend: (ReportKind, String) -> Unit, onDismiss: () -> Unit) {
    var kind by remember { mutableStateOf(ReportKind.WONT_INSTALL) }
    var msg by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Nova.BgBottom,
        title = { Text("Report: $appLabel $versionName", color = Nova.Text) },
        text = {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReportKind.entries.forEach { k ->
                        val on = k == kind
                        Text(
                            k.label,
                            color = if (on) Color.White else Nova.TextDim,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) Nova.Accent else Nova.Card)
                                .clickable { kind = k }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = msg, onValueChange = { if (it.length <= 500) msg = it },
                    placeholder = { Text("What happened? (optional)", color = Nova.TextFaint) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    keyboardOptions = KeyboardOptions.Default,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Nova.Text, unfocusedTextColor = Nova.Text,
                        focusedBorderColor = Nova.Accent, unfocusedBorderColor = Nova.Stroke,
                    ),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Sends: app, version, your phone's codename and ROM build, and your note. No account or personal data.",
                    color = Nova.TextFaint, fontSize = 11.sp,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSend(kind, msg.trim()) }) { Text("Send", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


// ---------------------------------------------------------------- Link an APKMirror page

@Composable
fun LinkApkMirrorDialog(appLabel: String, onLink: (String) -> Unit, onDismiss: () -> Unit) {
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Nova.BgBottom,
        title = { Text("Link $appLabel to APKMirror", color = Nova.Text) },
        text = {
            Column {
                Text(
                    "Paste the app's APKMirror link, for example https://www.apkmirror.com/apk/developer/app-name/",
                    color = Nova.TextDim, fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    singleLine = true,
                    placeholder = { Text("https://www.apkmirror.com/apk/…", color = Nova.TextFaint) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Nova.Text, unfocusedTextColor = Nova.Text,
                        focusedBorderColor = Nova.Accent, unfocusedBorderColor = Nova.Stroke,
                    ),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onLink(url) }, enabled = url.isNotBlank()) { Text("Link", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
