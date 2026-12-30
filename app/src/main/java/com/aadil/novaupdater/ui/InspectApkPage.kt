package com.aadil.novaupdater.ui

import androidx.compose.ui.res.stringResource
import com.aadil.novaupdater.R

import android.app.Application
import android.content.Intent
import android.provider.Settings
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aadil.novaupdater.core.ApkInspectorRepository
import com.aadil.novaupdater.core.ArchiveEntryHash
import com.aadil.novaupdater.core.InstalledApp
import com.aadil.novaupdater.core.InspectorReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Batch 1 (v1.5) Tools -> Inspect APK. Offline only: pick one APK file, or choose a
 * visible installed app, and read what is inside it. Nothing is uploaded or installed.
 * Separate from MainViewModel.inspectApk(), which belongs to the installer flow.
 */
sealed interface InspectorUiState {
    data object Idle : InspectorUiState
    data class Working(val label: String) : InspectorUiState
    data class Done(val report: InspectorReport) : InspectorUiState
    data class Failed(val message: String) : InspectorUiState
}

class InspectorViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = ApkInspectorRepository(app)
    private var job: Job? = null
    // Session-only URI from Android's document picker; never persisted or sent in exports.
    private var pickedUri: Uri? = null

    private val _state = MutableStateFlow<InspectorUiState>(InspectorUiState.Idle)
    val state: StateFlow<InspectorUiState> = _state.asStateFlow()

    private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps: StateFlow<List<InstalledApp>> = _apps.asStateFlow()

    fun inspectPicked(uri: Uri, displayName: String) {
        job?.cancel()
        pickedUri = uri
        _state.value = InspectorUiState.Working(displayName)
        job = viewModelScope.launch {
            _state.value = try {
                InspectorUiState.Done(repository.inspectPicked(uri, displayName))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                InspectorUiState.Failed(e.message ?: "Could not inspect that file.")
            }
        }
    }

    fun inspectInstalled(app: InstalledApp) {
        job?.cancel()
        pickedUri = null
        _state.value = InspectorUiState.Working(app.label)
        job = viewModelScope.launch {
            _state.value = try {
                InspectorUiState.Done(repository.inspectInstalled(app.packageName))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                InspectorUiState.Failed(e.message ?: "Could not inspect that app.")
            }
        }
    }

    fun loadApps(includeSystem: Boolean) {
        viewModelScope.launch {
            _apps.value = runCatching { repository.visibleApps(includeSystem) }.getOrDefault(emptyList())
        }
    }

    suspend fun hashEntry(report: InspectorReport, ordinal: Int): ArchiveEntryHash {
        require((_state.value as? InspectorUiState.Done)?.report === report)
        val uri = requireNotNull(pickedUri)
        val sha = requireNotNull(report.picked?.fileSha256)
        val result = repository.hashPickedEntry(uri, sha, ordinal)
        require((_state.value as? InspectorUiState.Done)?.report === report)
        return result
    }

    suspend fun compareEntry(uri: Uri, path: String): ArchiveEntryHash = repository.hashComparisonEntry(uri, path)

    fun cancel() {
        job?.cancel()
        pickedUri = null
        _state.value = InspectorUiState.Idle
    }

    fun reset() {
        job?.cancel()
        pickedUri = null
        _state.value = InspectorUiState.Idle
    }
}

@Composable
fun InspectApkPage(vm: InspectorViewModel = viewModel()) {
    val context = LocalContext.current
    val state by vm.state.collectAsState()
    val apps by vm.apps.collectAsState()
    var showApps by remember { mutableStateOf(false) }
    var includeSystem by remember { mutableStateOf(false) }
    var appQuery by remember { mutableStateOf("") }
    val filteredApps = remember(apps, appQuery) {
        val q = appQuery.trim()
        if (q.isEmpty()) apps else apps.filter { it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: "Picked APK"
            vm.inspectPicked(uri, name)
        }
    }

    LazyColumn(Modifier.padding(horizontal = 16.dp)) {
        item {
            Text(
                "Look inside an APK file or an installed app: package, version, size, SDK levels, " +
                    "components, ABIs, native libraries, sensitive permissions, tracker SDK hints and " +
                    "signing certificates. Everything is read on this phone. Nothing is uploaded or installed.",
                color = Nova.TextDim, fontSize = 13.sp,
            )
            Spacer(Modifier.height(12.dp))
            GradientButton(stringResource(R.string.pick_apk), Modifier.fillMaxWidth()) {
                picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
            }
            Spacer(Modifier.height(10.dp))
            OutlineButton(
                if (showApps) stringResource(R.string.hide_apps) else stringResource(R.string.show_installed),
                Modifier.fillMaxWidth(),
            ) {
                showApps = !showApps
                if (showApps) vm.loadApps(includeSystem)
            }
            if (showApps) {
                Spacer(Modifier.height(8.dp))
                OutlineButton(
                    if (includeSystem) stringResource(R.string.showing_system) else stringResource(R.string.show_system),
                    Modifier.fillMaxWidth(),
                ) {
                    includeSystem = !includeSystem
                    vm.loadApps(includeSystem)
                }
                Text(
                    "Only apps Android lets XyperOTA see are listed. On the Play edition that list is shorter.",
                    color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = appQuery, onValueChange = { appQuery = it.take(200) }, singleLine = true,
                    label = { Text("Search visible apps or package names") }, modifier = Modifier.fillMaxWidth())
                Text("${filteredApps.size} of ${apps.size} visible apps", color = Nova.TextDim, fontSize = 12.sp)
            }
            Spacer(Modifier.height(16.dp))
        }

        if (showApps && state !is InspectorUiState.Done) {
            items(filteredApps, key = { it.packageName }) { app ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.inspectInstalled(app) }
                        .padding(vertical = 10.dp),
                ) {
                    Text(app.label, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(
                        "${app.packageName} · ${app.versionName}",
                        color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono,
                    )
                }
            }
        }

        item {
            when (val s = state) {
                InspectorUiState.Idle -> Unit
                is InspectorUiState.Working -> {
                    CircularProgressIndicator(color = Nova.Accent)
                    Spacer(Modifier.height(10.dp))
                    Text("Inspecting ${s.label}…", color = Nova.TextDim, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlineButton(stringResource(R.string.cancel), Modifier.fillMaxWidth()) { vm.cancel() }
                }
                is InspectorUiState.Failed -> {
                    WarningBox(s.message, Nova.Red)
                    Spacer(Modifier.height(10.dp))
                    OutlineButton(stringResource(R.string.retry), Modifier.fillMaxWidth()) { vm.reset() }
                }
                is InspectorUiState.Done -> {
                    InspectorReportView(s.report)
                    Spacer(Modifier.height(10.dp))
                    InspectorEvidencePanels(s.report,
                        hashEntry = { ordinal -> vm.hashEntry(s.report, ordinal) },
                        compareEntry = { uri, path -> vm.compareEntry(uri, path) })
                    if (s.report.picked == null) {
                        Spacer(Modifier.height(8.dp))
                        OutlineButton("Open Android app settings", Modifier.fillMaxWidth()) {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", s.report.analysis.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlineButton(stringResource(R.string.another), Modifier.fillMaxWidth()) { vm.reset() }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
