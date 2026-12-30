package com.aadil.novaupdater.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.*
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

@Composable
internal fun InspectorEvidencePanels(
    report: InspectorReport,
    hashEntry: suspend (Int) -> ArchiveEntryHash,
    compareEntry: suspend (Uri, String) -> ArchiveEntryHash,
) {
    PublicCertificateExportCard(report)
    Spacer(Modifier.height(10.dp))
    InspectorReportExportCard(report)
    if (report.picked != null && report.archiveInventory != null) {
        Spacer(Modifier.height(10.dp))
        ArchiveEntryEvidenceCard(report.archiveInventory, hashEntry, compareEntry)
    }
}

@Composable
private fun PublicCertificateExportCard(report: InspectorReport) {
    val certs = report.publicCertificates
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var exporting by remember(report) { mutableStateOf(false) }
    var message by remember(report) { mutableStateOf<String?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-pem-file")) { uri ->
        if (uri == null || exporting || certs.isEmpty()) return@rememberLauncherForActivityResult
        exporting = true
        message = null
        scope.launch {
            try {
                InspectorEvidenceExport.save({ PublicCertificates.pemBundle(certs) }) { resolver.openOutputStream(uri, "wt") }
                message = "Public certificate bundle saved."
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = "Could not save the certificate file." }
            finally { exporting = false }
        }
    }
    GlassCard {
        Text("Public X.509 certificate details", color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("Public certificates exposed by Android; subject/issuer and validity dates are descriptive metadata, not proof of trusted identity or signature scheme validity.",
            color = Nova.TextDim, fontSize = 12.sp)
        if (certs.isEmpty()) Text("No complete X.509 certificate metadata could be decoded.", color = Nova.TextDim, fontSize = 12.sp)
        else {
            certs.forEachIndexed { i, cert ->
                Spacer(Modifier.height(8.dp))
                Text("Certificate ${i + 1} · ${if (cert.role == CertificateRole.CURRENT) "Current" else "Historical"}", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                SelectionContainer {
                    Column {
                        Text("SHA-256 · ${cert.sha256}", color = Nova.Text, fontSize = 12.sp, fontFamily = Nova.Mono)
                        Text("Subject: ${cert.subject}", color = Nova.TextDim, fontSize = 12.sp)
                        Text("Issuer: ${cert.issuer}", color = Nova.TextDim, fontSize = 12.sp)
                        Text("Serial (hex): ${cert.serialHex}", color = Nova.TextDim, fontSize = 12.sp)
                        Text("Not before: ${DateFormat.getDateTimeInstance().format(Date(cert.notBeforeMillis))}", color = Nova.TextDim, fontSize = 12.sp)
                        Text("Not after: ${DateFormat.getDateTimeInstance().format(Date(cert.notAfterMillis))}", color = Nova.TextDim, fontSize = 12.sp)
                        Text("Public key: ${cert.publicKeyAlgorithm}${cert.publicKeyBits?.let { " · $it bits" } ?: ""}", color = Nova.TextDim, fontSize = 12.sp)
                        Text("Certificate signature algorithm: ${cert.signatureAlgorithm}", color = Nova.TextDim, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (exporting) CircularProgressIndicator(color = Nova.Accent)
            else OutlineButton("Save public certificate bundle (.pem)", Modifier.fillMaxWidth()) {
                try { create.launch("XyperOTA-public-certificates.pem") }
                catch (_: RuntimeException) { message = "No compatible document picker." }
            }
            Text("Only the public certificate(s), not private keys. Choose where to save; nothing is sent automatically.",
                color = Nova.TextDim, fontSize = 12.sp)
        }
        message?.let { Text(it, color = Nova.Text, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
    }
}

@Composable
private fun InspectorReportExportCard(report: InspectorReport) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var exporting by remember(report) { mutableStateOf(false) }
    var message by remember(report) { mutableStateOf<String?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null || exporting) return@rememberLauncherForActivityResult
        exporting = true
        message = null
        scope.launch {
            try {
                InspectorEvidenceExport.save({ InspectorEvidenceExport.toJson(report) }) { resolver.openOutputStream(uri, "wt") }
                message = "Inspection evidence report saved."
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = "Could not save the report." }
            finally { exporting = false }
        }
    }
    GlassCard {
        Text("Export app inspection evidence", color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("Save package/version, SDK, file digest (if picked), public certificate details, permissions, bounded manifest metadata and archive category sizes. This includes the inspected package/component names; review them before sharing.",
            color = Nova.TextDim, fontSize = 12.sp)
        Text("No device identifiers, document URIs, user file path, private keys, metadata values or extracted APK contents are included.",
            color = Nova.TextDim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        if (exporting) CircularProgressIndicator(color = Nova.Accent)
        else OutlineButton("Save inspection report (.json)", Modifier.fillMaxWidth()) {
            try { create.launch("XyperOTA-inspection.json") }
            catch (_: RuntimeException) { message = "No compatible document picker." }
        }
        message?.let { Text(it, color = Nova.Text, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
    }
}

@Composable
private fun ArchiveEntryEvidenceCard(
    inventory: ApkArchiveInventory,
    hashEntry: suspend (Int) -> ArchiveEntryHash,
    compareEntry: suspend (Uri, String) -> ArchiveEntryHash,
) {
    val scope = rememberCoroutineScope()
    var open by remember(inventory) { mutableStateOf(false) }
    var search by remember(inventory) { mutableStateOf("") }
    var limit by remember(inventory, search) { mutableIntStateOf(20) }
    var first by remember(inventory) { mutableStateOf<ArchiveEntryHash?>(null) }
    var second by remember(inventory) { mutableStateOf<ArchiveEntryHash?>(null) }
    var expected by remember(inventory) { mutableStateOf("") }
    var job by remember(inventory) { mutableStateOf<Job?>(null) }
    var message by remember(inventory) { mutableStateOf<String?>(null) }
    fun start(block: suspend () -> Unit) {
        if (job != null) return
        message = null
        val next = scope.launch(start = CoroutineStart.LAZY) {
            try { block() }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = "Entry could not be read (missing, changed, ambiguous, invalid or over limit). Re-inspect the APK if it changed." }
            finally { job = null }
        }
        job = next
        next.start()
    }
    val chooseSecond = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val previous = first
        if (uri != null && previous != null && job == null) {
            second = null
            start { second = compareEntry(uri, previous.path) }
        }
    }
    GlassCard {
        Text("Hash and compare one archive entry", color = Nova.Text, fontWeight = FontWeight.Bold)
        Text("Select one file inside the inspected APK. The source is re-read and its full APK SHA-256 is checked against this inspection before hashing. Compare the exact same path from another user-selected APK or ZIP. No extraction, editing or install.",
            color = Nova.TextDim, fontSize = 12.sp)
        if (inventory.truncated) Text("Archive entry hashing is unavailable for an incomplete index (over 5,000 entries).", color = Nova.TextDim, fontSize = 12.sp)
        else {
            Spacer(Modifier.height(8.dp))
            OutlineButton(if (open) "Hide entry chooser" else "Choose entry to hash", Modifier.fillMaxWidth()) { open = !open }
            if (open) {
                OutlinedTextField(value = search, onValueChange = { search = it.take(200) }, singleLine = true,
                    label = { Text("Search entry path") }, modifier = Modifier.fillMaxWidth())
                val matches = remember(inventory, search) {
                    inventory.search(search).filter { !it.directory && (it.uncompressedBytes ?: -1L) in 0L..ApkArchiveReader.MAX_ENTRY_BYTES }
                }
                Text("${matches.size} eligible entries (max 32 MiB each)", color = Nova.TextDim, fontSize = 12.sp)
                matches.take(limit).forEach { entry ->
                    Column(Modifier.fillMaxWidth().clickable(enabled = job == null) {
                        first = null; second = null; expected = ""
                        start { first = hashEntry(entry.ordinal) }
                    }.padding(vertical = 8.dp)) {
                        Text(entry.name, color = Nova.Text, fontSize = 12.sp, fontFamily = Nova.Mono)
                        Text("Hash entry · ${entry.uncompressedBytes?.let(InspectorLogic::formatBytes) ?: "Unknown"}",
                            color = Nova.TextDim, fontSize = 12.sp)
                    }
                }
                if (matches.size > limit) OutlineButton("Show next 20", Modifier.fillMaxWidth()) { limit += 20 }
            }
        }
        if (job != null) {
            CircularProgressIndicator(color = Nova.Accent)
            OutlineButton("Cancel", Modifier.fillMaxWidth()) { job?.cancel() }
        }
        first?.let { result ->
            Spacer(Modifier.height(8.dp))
            HashEvidence("First selected entry", result)
            OutlinedTextField(value = expected, onValueChange = { expected = it.take(160) }, singleLine = true,
                label = { Text("Compare expected digest") }, modifier = Modifier.fillMaxWidth())
            if (expected.isNotBlank()) {
                val match = FileAuditLogic.compare(expected, result.hashes)
                Text(if (match == null) "Enter a complete SHA-256, SHA-512 or legacy MD5 digest."
                    else "${match.first}: ${if (match.second) "Matches" else "Does not match"}",
                    color = Nova.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            if (job == null) {
                Spacer(Modifier.height(6.dp))
                OutlineButton("Choose second APK / ZIP to compare same path", Modifier.fillMaxWidth()) {
                    try { chooseSecond.launch(arrayOf("application/vnd.android.package-archive", "application/zip", "application/octet-stream", "*/*")) }
                    catch (_: RuntimeException) { message = "No compatible document picker." }
                }
            }
            second?.let { other ->
                Spacer(Modifier.height(8.dp))
                HashEvidence("Second selected entry", other)
                val match = result.hashes.bytes == other.hashes.bytes &&
                    result.hashes.sha256 == other.hashes.sha256 && result.hashes.sha512 == other.hashes.sha512
                Text(if (match) "Same size and cryptographic digests." else "Entry bytes differ.",
                    color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("This compares one entry, not the whole archive or its trustworthiness.", color = Nova.TextDim, fontSize = 12.sp)
            }
            if (job == null) OutlineButton("Clear entry evidence", Modifier.fillMaxWidth()) {
                first = null; second = null; expected = ""; message = null
            }
        }
        message?.let { Text(it, color = Nova.Text, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
    }
}

@Composable
private fun HashEvidence(label: String, entry: ArchiveEntryHash) {
    SelectionContainer {
        Column {
            Text(label, color = Nova.Text, fontWeight = FontWeight.SemiBold)
            Text(entry.path, color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono)
            Text("${entry.hashes.bytes} bytes", color = Nova.TextDim, fontSize = 12.sp)
            Text("SHA-256: ${entry.hashes.sha256}", color = Nova.Text, fontSize = 12.sp, fontFamily = Nova.Mono)
            Text("SHA-512: ${entry.hashes.sha512}", color = Nova.Text, fontSize = 12.sp, fontFamily = Nova.Mono)
            Text("MD5 (legacy): ${entry.hashes.md5}", color = Nova.Text, fontSize = 12.sp, fontFamily = Nova.Mono)
        }
    }
}
