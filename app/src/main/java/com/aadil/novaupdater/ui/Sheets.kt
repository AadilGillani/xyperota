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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.res.stringResource
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.ApkCheck
import com.aadil.novaupdater.core.XyperUpgrade
import com.aadil.novaupdater.core.xyperUpgrade
import com.aadil.novaupdater.core.AppAnalysis
import com.aadil.novaupdater.core.AppDiff
import com.aadil.novaupdater.core.InstallState
import com.aadil.novaupdater.core.InspectorLogic
import com.aadil.novaupdater.core.InspectorReport
import com.aadil.novaupdater.core.SignerReference
import com.aadil.novaupdater.core.TestApkIndex
import com.aadil.novaupdater.core.VersionComparison
import com.aadil.novaupdater.data.AppStatus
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
    onDownloadInstall: (AppStatus) -> Unit,
    onPickApk: (String) -> Unit,
    onReport: () -> Unit,
    onLinkApkMirror: () -> Unit,
    onUnlinkApkMirror: () -> Unit,
    installEnabled: Boolean,
    onDismiss: () -> Unit,
    loadImage: suspend (String) -> ByteArray? = { null },
    onInstallVersion: (com.aadil.novaupdater.core.RemoteRelease) -> Unit = {},
    onLoadMore: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val st = d.system
    // Preloaded during the update check, so this opens instantly.
    val mirrorItem = d.apkMirror ?: st?.apkMirror
    val mirrorPath = d.apkMirrorPath ?: st?.apkMirrorPath
    FullPage(d.app.label, onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(d.app.packageName, 60.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.app.label, color = Nova.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(d.app.packageName, color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono)
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VersionChip("Installed", d.app.versionName, Nova.TextDim)
                if (st != null && st.newer && st.latest != null) VersionChip("New", st.latest.versionName, Nova.Accent)
            }

            d.reports?.let { r ->
                if (r.shouldWarn) {
                    Spacer(Modifier.height(14.dp))
                    NoteBox("${r.problems} people had problems with this version. You might want to wait.", Nova.Amber)
                }
            }

            // Main action
            if (st != null && st.latest != null) {
                Spacer(Modifier.height(16.dp))
                when {
                    st.isBlocked -> NoteBox(st.blockedReason ?: "This version doesn't fit your phone.", Nova.Amber)
                    st.hasUpdate && installEnabled -> GradientButton(
                        "Download and install ${st.latest.versionName}",
                        Modifier.fillMaxWidth(), Icons.Rounded.Download,
                    ) { onDownloadInstall(st) }
                    st.hasUpdate -> OutlineButton("Open download page", Modifier.fillMaxWidth(), Icons.Rounded.OpenInBrowser) {
                        openUrl(context, st.latest.pageUrl)
                    }
                    else -> NoteBox("You're on the newest version for your phone.", Nova.Green)
                }
                if (st.newerLineAvailable) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "A newer major version (${st.newestOverall?.versionName}) exists, made for newer HyperOS or Android. " +
                            "It isn't offered here because it may not install on your phone.",
                        color = Nova.TextFaint, fontSize = 12.sp,
                    )
                }
            }

            // About
            val about = com.aadil.novaupdater.core.AppInfoText.about(d.app.packageName)
            SectionHeader("About this app", color = Nova.Accent2)
            GlassCard {
                Text(about?.what ?: if (d.app.isSystem) "A system app on your phone." else "An app you installed.", color = Nova.Text)
                about?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("If it's turned off", color = Nova.TextDim, fontSize = 12.sp)
                    Text(it.ifOff, color = Nova.TextDim, fontSize = 13.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text("What's new: Xiaomi doesn't publish notes for most system app updates. After you download an update, XyperOTA shows exactly what changed inside it.",
                    color = Nova.TextFaint, fontSize = 12.sp)
            }

            PermissionHistoryCard(d.app.packageName)

            // Screenshots
            if (d.screenshots.isNotEmpty()) {
                SectionHeader("Screenshots", d.screenshots.size, Nova.Cyan)
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(d.screenshots.size) { i ->
                        RemoteImage(d.screenshots[i], loadImage,
                            Modifier.width(150.dp).height(300.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)))
                    }
                }
                Text("Screenshots from MobileOS Updates.", color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }

            // Version history
            SectionHeader("Version history", d.releases.size.takeIf { it > 0 }, Nova.Accent)
            GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                when {
                    d.releases.isEmpty() && d.pageLoading -> Text("Loading versions…", color = Nova.TextDim, modifier = Modifier.padding(vertical = 10.dp))
                    d.releases.isEmpty() -> Text(d.pageError ?: "No versions listed.", color = Nova.TextDim, modifier = Modifier.padding(vertical = 10.dp))
                }
                d.releases.forEachIndexed { i, r ->
                    if (i > 0) ThinDivider()
                    val newer = r.versionCode > d.app.versionCode
                    val same = r.versionCode == d.app.versionCode
                    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.versionName, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2)
                            Text(listOfNotNull(r.date, r.size, r.region.label.takeIf { r.region != com.aadil.novaupdater.core.Region.UNKNOWN }).joinToString("  ·  "),
                                color = Nova.TextDim, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        when {
                            same -> StatusChip("Installed", Nova.Green)
                            newer && installEnabled -> Text("Install", color = Nova.Accent, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onInstallVersion(r) }.padding(8.dp))
                            newer -> Text("Page", color = Nova.Accent, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { openUrl(context, r.pageUrl) }.padding(8.dp))
                            else -> Text("Older", color = Nova.TextFaint, fontSize = 12.sp,
                                modifier = Modifier.clickable { openUrl(context, r.pageUrl) }.padding(8.dp))
                        }
                    }
                }
                d.nextPage?.let { p ->
                    Text(if (d.pageLoading) "Loading…" else "Show older versions", color = Nova.Accent, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().clickable(enabled = !d.pageLoading) { onLoadMore(p) }.padding(vertical = 12.dp))
                }
            }
            Text(
                "Older versions can't be installed over a newer one: Android blocks downgrades unless you first remove the update in the app's settings (Uninstall updates), which goes back to the factory version.",
                color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp),
            )

            // Sources
            SectionHeader("Sources")
            GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                if (st != null && st.latest != null) {
                    SourceRow(
                        title = "MobileOS Updates",
                        subtitle = listOfNotNull(st.latest.versionName, st.latest.date, st.latest.size).joinToString("  ·  "),
                        action = "Version page",
                    ) { openUrl(context, st.latest.pageUrl) }
                    ThinDivider()
                }
                when {
                    mirrorItem != null -> SourceRow(
                        title = "APKMirror",
                        subtitle = (mirrorItem.versionName ?: mirrorItem.title) + "  ·  opens in your browser",
                        action = "Version page",
                    ) { openUrl(context, mirrorItem.link) }
                    mirrorPath != null -> SourceRow(
                        title = "APKMirror",
                        subtitle = "Linked  ·  no newer stable release in its feed",
                        action = "Open",
                    ) { openUrl(context, apkMirrorUrl(mirrorPath)) }
                    else -> SourceRow(
                        title = "APKMirror",
                        subtitle = "Not linked. Search it, copy the app's link, then tap Link.",
                        action = "Search",
                    ) { openUrl(context, apkMirrorSearchUrl(d.app.packageName)) }
                }
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (mirrorPath == null) {
                        Text("Link APKMirror page", color = Nova.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(onClick = onLinkApkMirror))
                    } else {
                        Text("Unlink APKMirror", color = Nova.TextFaint, fontSize = 13.sp,
                            modifier = Modifier.clickable(onClick = onUnlinkApkMirror))
                    }
                    if (installEnabled) {
                        Text("Install a file I downloaded", color = Nova.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { onPickApk(d.app.packageName) })
                    }
                }
            }
            Text(
                "APKMirror asks apps to send you to its website for downloads, so that source opens in your browser.",
                color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp),
            )

            // Reports
            SectionHeader("Community", color = Nova.Amber)
            GlassCard {
                if (!reportsEnabled) {
                    Text("Community reports aren't switched on in this build yet.", color = Nova.TextDim, fontSize = 13.sp)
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
                Text("Reading the app…", color = Nova.TextDim)
            } else {
                AnalysisView(a)
            }
        }
    }
}

@Composable
private fun SourceRow(title: String, subtitle: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, color = Nova.TextDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Text(action, color = Nova.Accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
fun VersionChip(label: String, value: String, color: Color) {
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = Nova.Text, fontSize = 13.sp, fontFamily = Nova.Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A calm, friendly information box (used instead of alarming warnings for normal situations). */
@Composable
fun NoteBox(text: String, color: Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Info, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Nova.Text, fontSize = 13.sp)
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
fun AnalysisView(a: AppAnalysis, report: InspectorReport? = null) {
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
    // The offline inspector has its own evidence-aware tracker section below.
    if (report == null) {
        Spacer(Modifier.height(10.dp))
        GlassCard {
            Text(
                if (a.trackers.isEmpty()) "No component matches. Other SDKs may be present." else "${a.trackers.size} SDK hints",
                color = if (a.trackers.isEmpty()) Nova.Green else Nova.Amber,
                fontWeight = FontWeight.Bold,
            )
            a.trackers.sorted().forEach { Text("• $it", color = Nova.Text, fontSize = 13.sp) }
        }
    }
    Spacer(Modifier.height(10.dp))
    ExpandList("Activities", a.activities)
    ExpandList("Services", a.services)
    ExpandList("Receivers", a.receivers)
    ExpandList("Providers", a.providers)
    ExpandList("Permissions", a.permissions)
    ExpandList("Native libraries", a.nativeLibs)
    if (report != null) {
        Spacer(Modifier.height(10.dp))
        InspectorExtrasView(report)
    }
}

/**
 * Batch 1 inspector extras shown under the normal analysis: file parts and bytes,
 * permission risk (requests vs grants), tracker hints with their rules, and signing
 * certificates. Unknown evidence is labelled unknown, never guessed.
 */
@Composable
fun InspectorReportView(report: InspectorReport) {
    val a = report.analysis
    GlassCard {
        Text(report.sourceLabel, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(a.packageName, color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono)
        Spacer(Modifier.height(8.dp))
        InfoRow("Version", a.versionName.ifBlank { "Unknown" })
        InfoRow("Version code", a.versionCode.toString())
        InfoRow("Total size", InspectorLogic.formatBytes(report.totalBytes))
        val picked = report.picked
        if (picked == null) {
            report.parts.forEach { part ->
                InfoRow(part.name, InspectorLogic.formatBytes(part.bytes))
            }
        } else {
            InfoRow("Exact bytes", report.totalBytes.toString())
            Text("APK file SHA-256", color = Nova.TextDim, fontSize = 12.sp)
            Fingerprint(picked.fileSha256)
            TestApkIndex.identify(report)?.let { TestDownloadNote(it) }
            Spacer(Modifier.height(10.dp))
            Text("Installed copy", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            picked.installed?.let { installed ->
                InfoRow("Version", installed.versionName?.takeIf { it.isNotBlank() } ?: "Unknown")
                InfoRow("Version code", installed.versionCode.toString())
            }
            val comparison = InspectorLogic.compareVersions(a.versionCode, picked.installed?.versionCode)
            Text(
                comparison.message,
                color = if (comparison == VersionComparison.OLDER) Nova.Amber else Nova.TextDim,
                fontSize = 13.sp,
            )
            report.xyperUpgrade?.let { UpgradeNote(it) }
        }
    }
    Spacer(Modifier.height(10.dp))
    AnalysisView(a, report)
}

@Composable
private fun Fingerprint(value: String) {
    SelectionContainer {
        Text(value, color = Nova.Text, fontSize = 12.sp, fontFamily = Nova.Mono)
    }
}

@Composable
private fun InspectorExtrasView(report: InspectorReport) {
    PrivacyReviewCard(report)
    Spacer(Modifier.height(10.dp))
    // Permission Risk Report
    GlassCard {
        Text("Permission risk", color = Nova.Text, fontWeight = FontWeight.Bold)
        if (report.permissionRisks.isEmpty()) {
            Text(stringResource(R.string.pr_empty), color = Nova.TextDim, fontSize = 13.sp)
        } else {
            report.permissionRisks.forEach { risk ->
                Spacer(Modifier.height(8.dp))
                Text(risk.title, color = Nova.Amber, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(risk.explanation, color = Nova.TextDim, fontSize = 12.sp)
                Text(
                    stringResource(when {
                        report.picked != null -> R.string.pr_declared
                        risk.granted == null -> R.string.pr_unavailable
                        risk.granted -> R.string.pr_flag_yes
                        else -> R.string.pr_flag_no
                    }),
                    color = Nova.TextFaint, fontSize = 11.sp,
                )
                Text(risk.permission, color = Nova.TextFaint, fontSize = 11.sp, fontFamily = Nova.Mono)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    // Tracker Detector (F53)
    GlassCard {
        Text("Tracker SDK hints", color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("Declared components", color = Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(report.trackerSummary, color = Nova.TextDim, fontSize = 13.sp)
        if (report.trackerMatches.isNotEmpty()) {
            report.trackerMatches.forEach { match ->
                Spacer(Modifier.height(8.dp))
                Text(match.label, color = Nova.Amber, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text("Component: ${match.component}", color = Nova.TextDim, fontSize = 11.sp, fontFamily = Nova.Mono)
                Text("XyperOTA rule: ${match.rule}", color = Nova.TextFaint, fontSize = 11.sp, fontFamily = Nova.Mono)
            }
        }
        report.picked?.dexScan?.let { scan ->
            Spacer(Modifier.height(12.dp))
            Text("Classes in this APK", color = Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(scan.summary, color = if (scan.scanned < scan.found) Nova.Amber else Nova.TextDim, fontSize = 13.sp)
            var expanded by remember(scan) { mutableStateOf(false) }
            val preview = 3
            val visible = if (expanded) scan.matches else scan.matches.take(preview)
            visible.forEach { match ->
                Spacer(Modifier.height(8.dp))
                Text(match.label, color = Nova.Amber, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text("${match.dexName} · ${match.className}", color = Nova.TextDim, fontSize = 11.sp, fontFamily = Nova.Mono)
                Text("XyperOTA rule: ${match.rule}", color = Nova.TextFaint, fontSize = 11.sp, fontFamily = Nova.Mono)
            }
            if (scan.matches.size > preview) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Show fewer" else "Show all ${scan.matches.size} rules")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Name matches do not show whether an SDK is active. Renamed or dynamically loaded code can be missed.",
            color = Nova.TextFaint, fontSize = 11.sp,
        )
    }
    Spacer(Modifier.height(10.dp))
    // Certificate Viewer
    GlassCard {
        Text("Signing certificates", color = Nova.Text, fontWeight = FontWeight.Bold)
        val certs = report.certificates
        if (certs.unknown) {
            Text("Unknown — Android gave no signing evidence for this package.", color = Nova.TextDim, fontSize = 13.sp)
        } else {
            if (certs.multipleSigners) {
                Text("Multiple signers.", color = Nova.TextDim, fontSize = 12.sp)
            }
            val label = if (report.picked == null) "Installed signer SHA-256" else "APK signer SHA-256"
            Text(label, color = Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            certs.currentSigners.forEach { Fingerprint(it) }
            if (certs.rotationHistory.size > 1) {
                Spacer(Modifier.height(6.dp))
                Text("Rotation history (oldest first)", color = Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                certs.rotationHistory.forEach {
                    Text(it, color = Nova.TextFaint, fontSize = 11.sp, fontFamily = Nova.Mono)
                }
            }
        }
        report.signerComparison?.let { comparison ->
            Spacer(Modifier.height(8.dp))
            val installed = report.picked?.installed?.certificates
            if (installed != null && !installed.unknown) {
                Text("Installed signer SHA-256", color = Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                installed.currentSigners.forEach { Fingerprint(it) }
            }
            Text(comparison, color = Nova.TextDim, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text("Certificate reference", color = Nova.Text, fontWeight = FontWeight.SemiBold)
        val reference = SignerReference.compare(report.analysis.packageName, certs)
        val warning = reference == SignerReference.Result.TEST || reference == SignerReference.Result.DIFFERENT
        Text(reference.message, color = if (warning) Nova.Amber else Nova.TextDim, fontSize = 13.sp)
        Text("This compares certificate details only. It cannot verify the APK contents.", color = Nova.TextFaint, fontSize = 11.sp)
    }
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
                Text(it, color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono, modifier = Modifier.padding(vertical = 2.dp))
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
private fun TestDownloadNote(result: TestApkIndex.Result) {
    // Keep GitHub run numbers in source order when the surrounding text is RTL.
    val runs = "\u2066${result.runs}\u2069"
    Spacer(Modifier.height(6.dp))
    when (result.evidence) {
        TestApkIndex.Evidence.ARCHIVED_TEST -> NoteBox(stringResource(R.string.test_apk_archived), Nova.Amber)
        TestApkIndex.Evidence.ARCHIVED_SANDBOX -> NoteBox(stringResource(R.string.test_apk_separate), Nova.Amber)
        TestApkIndex.Evidence.ARCHIVED_UNSIGNED -> WarningBox(stringResource(R.string.test_apk_unsigned), Nova.Red)
        TestApkIndex.Evidence.SANDBOX -> NoteBox(stringResource(R.string.test_apk_sandbox, runs), Nova.Amber)
        TestApkIndex.Evidence.MANIFEST -> NoteBox(stringResource(R.string.test_apk_match, runs), Nova.Amber)
        TestApkIndex.Evidence.UPLOAD_ONLY -> NoteBox(stringResource(R.string.test_apk_log, runs), Nova.Amber)
        TestApkIndex.Evidence.CONFLICT -> WarningBox(stringResource(R.string.test_apk_conflict), Nova.Red)
        TestApkIndex.Evidence.UNLISTED -> NoteBox(stringResource(R.string.test_apk_unknown), Nova.TextDim)
    }
    if (result.listings > 1) {
        Text(stringResource(R.string.test_apk_listings, result.listings), color = Nova.TextDim, fontSize = 12.sp)
    }
}

@Composable
private fun UpgradeNote(result: XyperUpgrade) {
    val message = when (result) {
        XyperUpgrade.NO_BASELINE -> R.string.local_upgrade_baseline
        XyperUpgrade.NEED_SINGLE_APK -> R.string.local_upgrade_single
        XyperUpgrade.UNKNOWN_SIGNER -> R.string.local_upgrade_unknown
        XyperUpgrade.CHANGED_SIGNER -> R.string.local_upgrade_changed
        XyperUpgrade.NOT_NEWER -> R.string.local_upgrade_code
        XyperUpgrade.MATCH -> R.string.local_upgrade_match
    }
    Spacer(Modifier.height(6.dp))
    if (result == XyperUpgrade.MATCH) {
        NoteBox(stringResource(message), Nova.TextDim)
    } else {
        WarningBox(stringResource(message), Nova.Red)
    }
}

@Composable
fun ApkCheckDialog(
    check: ApkCheck,
    reports: ReportSummary?,
    viaFileManager: Boolean,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmedWarning by remember(check.review, reports?.shouldWarn) { mutableStateOf(false) }
    val needsExtraConfirm = check.publicTestSigner || reports?.shouldWarn == true || check.diff?.addedTrackers?.isNotEmpty() == true
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Nova.BgBottom,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (icon, tint, title) = when (check.prompt) {
                    ApkCheck.Prompt.BLOCKED -> Triple(Icons.Filled.Error, Nova.Red, R.string.apk_blocked)
                    ApkCheck.Prompt.CHECK_SIGNERS -> Triple(Icons.Filled.Warning, Nova.Amber, R.string.apk_check_signers)
                    ApkCheck.Prompt.REVIEW -> Triple(Icons.Rounded.Info, Nova.Accent, R.string.apk_review)
                }
                Icon(icon, contentDescription = null, tint = tint)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(title), color = Nova.Text)
            }
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(check.label, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(check.packageName, color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono)
                Spacer(Modifier.height(10.dp))
                InfoRow("Installed", check.installedVersionName?.let { "$it (${check.installedVersionCode})" } ?: "Not installed")
                InfoRow("This file", "${check.newVersionName} (${check.newVersionCode})", Nova.Accent)
                Text(
                    check.signerRelation.message,
                    color = if (check.prompt == ApkCheck.Prompt.CHECK_SIGNERS) Nova.Amber else Nova.TextDim,
                    fontSize = 13.sp,
                )
                check.xyperUpgrade?.let { UpgradeNote(it) }
                if (check.publicTestSigner) {
                    Spacer(Modifier.height(6.dp))
                    WarningBox(stringResource(R.string.apk_public_test), Nova.Amber)
                }
                InfoRow("Installs with", if (viaFileManager) "File Manager (HyperOS system app)" else "Android package installer")
                if (viaFileManager && check.prompt == ApkCheck.Prompt.REVIEW) {
                    Spacer(Modifier.height(6.dp))
                    NoteBox(
                        "On HyperOS, system apps update through File Manager. Tap Open in File Manager, then Install.",
                        Nova.Accent,
                    )
                }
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
                    stringResource(R.string.apk_review_note),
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
            ) { Text(if (viaFileManager) "Open in File Manager" else "Install", fontWeight = FontWeight.Bold) }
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
                s.added.forEach { Text("+ $it", color = Nova.Green, fontSize = 12.sp, fontFamily = Nova.Mono) }
                s.removed.forEach { Text("− $it", color = Nova.Red, fontSize = 12.sp, fontFamily = Nova.Mono) }
            }
        }
    }
}

// ---------------------------------------------------------------- Install progress

@Composable
fun InstallStateDialog(state: InstallState, onFileManager: () -> Unit, onDismiss: () -> Unit) {
    if (state is InstallState.Idle) return
    AlertDialog(
        onDismissRequest = { if (state !is InstallState.Working) onDismiss() },
        containerColor = Nova.BgBottom,
        title = {
            Text(
                when (state) {
                    is InstallState.Working -> "Installing"
                    is InstallState.Done -> "Updated"
                    is InstallState.Failed -> if (state.useFileManager) "One more step" else "Not installed"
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
            if (state is InstallState.Failed && state.useFileManager) {
                TextButton(onClick = onFileManager) { Text("Open in File Manager", fontWeight = FontWeight.Bold) }
            } else if (state !is InstallState.Working) {
                TextButton(onClick = onDismiss) { Text("OK") }
            }
        },
        dismissButton = {
            if (state is InstallState.Failed && state.useFileManager) TextButton(onClick = onDismiss) { Text("Not now") }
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
