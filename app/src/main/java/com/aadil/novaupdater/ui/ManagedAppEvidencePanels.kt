package com.aadil.novaupdater.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.aadil.novaupdater.BuildConfig
import com.aadil.novaupdater.core.BackupVerificationReport
import com.aadil.novaupdater.core.DomainEvidence
import com.aadil.novaupdater.core.InspectorLogic
import com.aadil.novaupdater.core.LinkEvidenceLogic
import com.aadil.novaupdater.core.LinkQueryEvidence
import com.aadil.novaupdater.core.ManagedApp
import com.aadil.novaupdater.core.ManagedAppEvidenceRepository
import com.aadil.novaupdater.core.ManagedBackupVerificationRepository
import com.aadil.novaupdater.core.UsageStorageReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun evidenceDate(ms: Long?): String = ms?.let {
    java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))
} ?: "Unknown"

private fun usageDuration(ms: Long?): String {
    if (ms == null) return "Unknown"
    val seconds = ms / 1000
    return "${seconds / 3600}h ${seconds % 3600 / 60}m ${seconds % 60}s"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManagedAppEvidencePanel(row: ManagedApp) {
    val context = LocalContext.current
    val repo = remember(context.applicationContext) { ManagedAppEvidenceRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var days by remember(row.pkg) { mutableStateOf(1) }
    var usage by remember(row.pkg) { mutableStateOf<UsageStorageReport?>(null) }
    var domain by remember(row.pkg) { mutableStateOf<DomainEvidence?>(null) }
    var query by remember(row.pkg) { mutableStateOf("") }
    var matches by remember(row.pkg) { mutableStateOf<LinkQueryEvidence?>(null) }
    var readingUsage by remember(row.pkg) { mutableStateOf(false) }
    var readingDomains by remember(row.pkg) { mutableStateOf(false) }
    var matching by remember(row.pkg) { mutableStateOf(false) }
    var message by remember(row.pkg) { mutableStateOf<String?>(null) }

    Text("Usage and storage evidence", color = Nova.Text, fontWeight = FontWeight.SemiBold)
    if (!BuildConfig.INSTALL_ENABLED) {
        Text("Full edition only. Play does not request Usage Access. The OS App info screen can still show system usage/storage settings.",
            color = Nova.TextDim, fontSize = 12.sp)
    } else {
        Text("Optional Android Usage Access. Read only after you choose this app and tap Read. The OS reports aggregated foreground time, not an exact screen-on timeline. Results stay in memory and are not exported or uploaded.",
            color = Nova.TextDim, fontSize = 12.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 7, 30).forEach { d ->
                FilterChip(selected = days == d, enabled = !readingUsage,
                    onClick = { days = d; usage = null },
                    label = { Text(if (d == 1) "Last 24 h" else "Last $d days") })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(enabled = !readingUsage, onClick = {
                usage = null
                try { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                catch (_: RuntimeException) { message = "Usage Access settings unavailable. Open Android Settings manually." }
            }) { Text("Usage Access settings") }
            TextButton(enabled = !readingUsage, onClick = {
                usage = null; readingUsage = true; message = null
                val window = days
                scope.launch {
                    try { usage = repo.usage(row, window) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { message = "Android could not provide the selected app's statistics." }
                    finally { readingUsage = false }
                }
            }) { Text(if (readingUsage) "Reading…" else "Read usage and storage") }
            if (usage != null) TextButton(onClick = { usage = null }) { Text("Clear result") }
        }
        usage?.let { r ->
            Text("Requested: ${evidenceDate(r.window.begin)} – ${evidenceDate(r.window.end)}", color = Nova.TextDim, fontSize = 12.sp)
            InfoRow("Foreground time", r.foreground.millis?.let { usageDuration(it) } ?: r.foreground.state.label)
            if (r.foreground.millis != null) {
                Text("Reported aggregation: ${evidenceDate(r.foreground.firstBucket)} – ${evidenceDate(r.foreground.lastBucket)}",
                    color = Nova.TextDim, fontSize = 12.sp)
                if (r.foreground.mayExtendWindow == true)
                    Text("Android returned whole buckets extending outside the requested period; this is not an exact requested-period total.",
                        color = Nova.Text, fontSize = 12.sp)
                InfoRow("Last used (reported)", evidenceDate(r.foreground.lastUsed))
            }
            Text("Storage now (not historical)", color = Nova.Text, fontWeight = FontWeight.Medium)
            if (r.storage.appBytes == null) Text(r.storage.state.label, color = Nova.TextDim, fontSize = 12.sp)
            else {
                InfoRow("App files", r.storage.appBytes?.let(InspectorLogic::formatBytes) ?: "Unknown")
                InfoRow("Data incl. cache", r.storage.dataBytes?.let(InspectorLogic::formatBytes) ?: "Unknown")
                InfoRow("Cache (part of data)", r.storage.cacheBytes?.let(InspectorLogic::formatBytes) ?: "Unknown")
                Text("OS figures may be aggregated for apps sharing a UID. Cache is not added twice and is not a guaranteed amount you can free.",
                    color = Nova.TextDim, fontSize = 12.sp)
            }
        }
    }

    Text("App links and public web handlers", color = Nova.Text, fontWeight = FontWeight.SemiBold)
    Text("Read Android-reported domain states when available. A typed URL is evaluated locally against this app's public handlers; never opened or contacted.",
        color = Nova.TextDim, fontSize = 12.sp)
    if (Build.VERSION.SDK_INT >= 31) {
        TextButton(enabled = !readingDomains, onClick = {
            domain = null; readingDomains = true; message = null
            scope.launch {
                try { domain = repo.domains(row) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { message = "Domain information unavailable." }
                finally { readingDomains = false }
            }
        }) { Text(if (readingDomains) "Reading…" else "Read domain states") }
        domain?.let { d ->
            if (!d.available) {
                Text("No accessible domain-state record. The app may declare no web domains, or Android may have withheld them.",
                    color = Nova.TextDim, fontSize = 12.sp)
            } else {
                InfoRow("Open links allowed", d.handlingAllowed?.let { if (it) "Yes" else "No" } ?: "Unknown")
                InfoRow("Reported host count", d.reportedHosts.toString())
                d.hosts.forEach { host ->
                    Text(host.host, color = Nova.Text, fontSize = 12.sp)
                    Text(host.state.label, color = Nova.TextDim, fontSize = 12.sp)
                }
                if (d.reportedHosts > d.hosts.size) Text("First ${d.hosts.size} hosts shown.", color = Nova.TextDim, fontSize = 12.sp)
            }
        }
    } else Text("System domain verification state requires Android 12 or newer.", color = Nova.TextDim, fontSize = 12.sp)
    OutlinedTextField(value = query, onValueChange = { query = it.take(2048); matches = null },
        label = { Text("Optional http(s) URL") }, singleLine = true, enabled = !matching,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Nova.Text, unfocusedTextColor = Nova.Text,
            focusedLabelColor = Nova.Text, unfocusedLabelColor = Nova.TextDim,
            focusedBorderColor = Nova.Accent, unfocusedBorderColor = Nova.Stroke))
    TextButton(enabled = !matching && LinkEvidenceLogic.validWebUrl(query) != null, onClick = {
        matches = null; matching = true; message = null
        val value = query
        scope.launch {
            try { matches = repo.matchWeb(row, value) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { message = "Public handler query unavailable." }
            finally { matching = false }
        }
    }) { Text(if (matching) "Checking…" else "Check public web handlers") }
    matches?.let { result ->
        if (!result.available) Text("Query unavailable.", color = Nova.TextDim)
        else {
            if (result.handlers.isEmpty()) Text("No visible public handler matched this local query.", color = Nova.TextDim)
            result.handlers.forEach {
                Text(it.name, color = Nova.Text, fontSize = 12.sp)
                Text(it.requiredPermission?.let { permission -> "Declared permission: $permission" }
                    ?: "No component permission reported", color = Nova.TextDim, fontSize = 12.sp)
            }
            if (result.truncated) Text("First 100 matches shown.", color = Nova.TextDim)
            Text("A match is not proof of default routing or permission to invoke the activity.", color = Nova.TextDim, fontSize = 12.sp)
        }
    }
    message?.let { Text(it, color = Nova.TextDim, fontSize = 12.sp) }
}

/** Review bounded explicit selection one package at a time. No bulk Settings launches or modifications. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManagedBatchReviewCard(rows: List<ManagedApp>, enabled: Boolean) {
    val context = LocalContext.current
    val scopeKey = rows.map { it.pkg to it.versionCode }
    var started by remember(scopeKey) { mutableStateOf(false) }
    var index by remember(scopeKey) { mutableStateOf(0) }
    var error by remember(scopeKey) { mutableStateOf<String?>(null) }
    val row = rows.getOrNull(index)
    TextButton(enabled = enabled && rows.isNotEmpty(), onClick = { started = !started; index = 0; error = null }) {
        Text(if (started) "End selected-app review" else "Review selected app settings")
    }
    if (!started || row == null) return
    Text("One app at a time • ${index + 1}/${rows.size}", color = Nova.TextDim, fontSize = 12.sp)
    Text("${row.label} · ${row.pkg}", color = Nova.Text)
    fun open(intent: Intent) {
        // Package visibility or uninstall changes may make the original item unavailable.
        try {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(row.pkg, 0)
            if (com.aadil.novaupdater.core.AppScanner.longVersionCode(info) != row.versionCode ||
                info.lastUpdateTime.takeIf { it > 0 } != row.lastUpdated) {
                error = "App changed; refresh the inventory."
                return
            }
            context.startActivity(intent); error = null
        } catch (_: RuntimeException) { error = "Settings unavailable for this package. Refresh and retry." }
        catch (_: Exception) { error = "App no longer visible. Refresh and retry." }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = enabled, onClick = {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", row.pkg, null)))
        }) { Text("Open App info") }
        TextButton(enabled = enabled, onClick = {
            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, row.pkg))
        }) { Text("Notifications") }
        if (Build.VERSION.SDK_INT >= 31) TextButton(enabled = enabled, onClick = {
            open(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.fromParts("package", row.pkg, null)))
        }) { Text("Open links") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = enabled && index > 0, onClick = { index--; error = null }) { Text("Previous") }
        TextButton(enabled = enabled && index < rows.lastIndex, onClick = { index++; error = null }) { Text("Next") }
    }
    Text("Each button opens only the displayed app's OS Settings page. No action is performed automatically.",
        color = Nova.TextDim, fontSize = 12.sp)
    error?.let { Text(it, color = Nova.TextDim, fontSize = 12.sp) }
}

@Composable
fun ManagedBackupVerifierCard(enabled: Boolean, onBusy: (Boolean) -> Unit) {
    val context = LocalContext.current
    val repository = remember(context.applicationContext) { ManagedBackupVerificationRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<BackupVerificationReport?>(null) }
    var error by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || checking) return@rememberLauncherForActivityResult
        result = null; error = false; checking = true; onBusy(true)
        scope.launch {
            try { result = repository.verify(uri) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error = true }
            finally { checking = false; onBusy(false) }
        }
    }
    Text("Verify an APK backup", color = Nova.Text, fontWeight = FontWeight.SemiBold)
    Text("Choose an XyperOTA APK backup ZIP. Verify manifest/file SHA-256 consistency and basic observed base APK metadata locally; no installation or restoration.",
        color = Nova.TextDim, fontSize = 12.sp)
    TextButton(enabled = enabled && !checking, onClick = {
        result = null; error = false
        try { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
        catch (_: RuntimeException) { error = true }
    }) { Text(if (checking) "Verifying…" else "Choose backup ZIP") }
    if (error) Text("Archive could not be verified. It may be unreadable, not a supported XyperOTA backup, malformed, missing entries or over the size limit.",
        color = Nova.Text, fontSize = 12.sp)
    result?.let { r ->
        Text("Archive internally consistent • ${r.rows.size} apps", color = Nova.Text, fontWeight = FontWeight.Medium)
        InfoRow("Archive bytes", InspectorLogic.formatBytes(r.archiveBytes))
        InfoRow("Original APK bytes", InspectorLogic.formatBytes(r.apkBytes))
        InfoRow("Source SDK (manifest claim)", r.sourceSdk.toString())
        Text("Archive SHA-256: ${r.archiveSha256}", color = Nova.Text, fontSize = 12.sp)
        Text("Hashes prove internal consistency only, not origin, APK-signature validity, split identity, official developer approval or restore eligibility.",
            color = Nova.TextDim, fontSize = 12.sp)
        r.rows.forEach { row ->
            ThinDivider()
            Text(row.claim.pkg, color = Nova.Text, fontWeight = FontWeight.Medium)
            Text("Claimed version ${row.claim.versionCode} · ${row.claim.parts.size} original APK files",
                color = Nova.TextDim, fontSize = 12.sp)
            Text(row.observed.label, color = Nova.Text)
            InfoRow("Observed base package", row.observedPkg ?: "Unknown")
            InfoRow("Observed base version", row.observedVersion?.toString() ?: "Unknown")
            InfoRow("Minimum SDK", row.minimumSdk?.toString() ?: "Unknown")
            InfoRow("Minimum SDK supported", row.deviceCompatibleSdk?.let { if (it) "Yes" else "No" } ?: "Unknown")
            Text(row.installedVersion.label, color = Nova.TextDim, fontSize = 12.sp)
            Text(row.signerRelation ?: "No accessible installed signer comparison.", color = Nova.TextDim, fontSize = 12.sp)
            Text("No restore/install action is available from this verifier.", color = Nova.TextDim, fontSize = 12.sp)
        }
        TextButton(onClick = { result = null; error = false }) { Text("Clear verification result") }
    }
}
