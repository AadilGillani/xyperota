package com.aadil.novaupdater.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.R
import com.aadil.novaupdater.tools.PermissionHistory
import com.aadil.novaupdater.tools.PermissionSample
import com.aadil.novaupdater.tools.observePermissions
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class HistoryAction { READ, SAVE, CLEAR }

@Composable
internal fun PermissionHistoryCard(pkg: String) = key(pkg) {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var samples by remember { mutableStateOf(emptyList<PermissionSample>()) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }

    suspend fun perform(action: HistoryAction) {
        busy = true
        try {
            samples = withContext(Dispatchers.IO) {
                val root = app.noBackupFilesDir
                when (action) {
                    HistoryAction.READ -> PermissionHistory.read(root, pkg)
                    HistoryAction.SAVE -> PermissionHistory.capture(root, pkg) {
                        observePermissions(app.packageManager, pkg)
                    }
                    HistoryAction.CLEAR -> {
                        PermissionHistory.clear(root, pkg)
                        emptyList()
                    }
                }
            }
            failed = false
            expanded = action == HistoryAction.SAVE
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            busy = false
        }
    }

    LaunchedEffect(pkg) { perform(HistoryAction.READ) }
    SectionHeader(stringResource(R.string.ph_title), samples.size.takeIf { it > 0 }, Nova.Accent2)
    GlassCard {
        Text(stringResource(R.string.ph_notice), color = Nova.TextDim, fontSize = 13.sp)
        if (failed) Text(stringResource(R.string.ph_error), color = Nova.Amber, fontSize = 13.sp)
        TextButton(enabled = !busy, onClick = { scope.launch { perform(HistoryAction.SAVE) } }) {
            Text(stringResource(if (busy) R.string.loading else R.string.ph_save), color = Nova.Accent)
        }
        if (samples.isNotEmpty()) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.ph_hide else R.string.ph_show), color = Nova.Accent)
            }
            if (expanded) samples.forEachIndexed { index, row ->
                SnapshotRow(row, samples.getOrNull(index + 1))
            }
        }
        if (samples.isNotEmpty() || failed) {
            TextButton(enabled = !busy, onClick = { confirm = true }) {
                Text(stringResource(R.string.ph_clear), color = Nova.Red)
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.ph_confirm)) },
        text = { Text(pkg) },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                scope.launch { perform(HistoryAction.CLEAR) }
            }) { Text(stringResource(R.string.ph_clear)) }
        },
        dismissButton = {
            TextButton(onClick = { confirm = false }) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun permissionValue(state: Boolean?) = stringResource(when (state) {
    true -> R.string.ph_granted
    false -> R.string.ph_not_granted
    null -> R.string.ph_not_listed
})

@Composable
private fun SnapshotRow(row: PermissionSample, older: PermissionSample?) {
    val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM).format(Date(row.observed))
    val comparable = row.comparableWith(older)
    val changes = row.changesFrom(older)
    ThinDivider()
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.ph_observed, date, row.versionCode.toString()), color = Nova.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    if (!comparable || changes.isEmpty()) {
        Text(stringResource(if (comparable) R.string.ph_unchanged else R.string.ph_baseline),
            color = Nova.TextDim, fontSize = 13.sp)
    }
    val permissions = if (comparable) changes else row.grants.keys.toList()
    if (!comparable && permissions.isEmpty()) {
        Text(stringResource(R.string.ph_empty), color = Nova.TextDim, fontSize = 13.sp)
    }
    permissions.forEach { name ->
        val current = permissionValue(row.grants[name])
        Text(name.removePrefix("android.permission."), color = Nova.Text, fontFamily = Nova.Mono, fontSize = 12.sp)
        Text(if (comparable) stringResource(R.string.ph_change, permissionValue(older?.grants?.get(name)), current)
             else current, color = Nova.TextDim, fontSize = 13.sp)
    }
    Spacer(Modifier.height(8.dp))
}
