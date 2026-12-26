package com.aadil.novaupdater.data

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aadil.novaupdater.core.ApkCheck
import com.aadil.novaupdater.core.ApkInstaller
import com.aadil.novaupdater.core.AppAnalysis
import com.aadil.novaupdater.core.AppAnalyzer
import com.aadil.novaupdater.core.ChangeRecord
import com.aadil.novaupdater.core.DeviceInfo
import com.aadil.novaupdater.core.DeviceInfoReader
import com.aadil.novaupdater.core.FeedItem
import com.aadil.novaupdater.core.InstallState
import com.aadil.novaupdater.core.InstalledApp
import com.aadil.novaupdater.core.RootInstaller
import com.aadil.novaupdater.core.SnapshotStore
import com.aadil.novaupdater.ui.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppsUiState(
    val loading: Boolean = false,
    val progress: Float = 0f,
    val progressLabel: String = "",
    val channel: Channel = Channel.GLOBAL,
    val statuses: List<AppStatus> = emptyList(),
    val untracked: List<InstalledApp> = emptyList(),
    val error: String? = null,
    val lastChecked: Long? = null,
) {
    val updates: List<AppStatus> get() = statuses.filter { it.hasUpdate }
    val upToDate: List<AppStatus> get() = statuses.filter { !it.hasUpdate && it.error == null }
    val failed: List<AppStatus> get() = statuses.filter { it.error != null }
}

data class AllAppsUiState(
    val scanning: Boolean = false,
    val progress: Float = 0f,
    val progressLabel: String = "",
    val apps: List<InstalledApp> = emptyList(),
    val results: Map<String, ApkMirrorStatus> = emptyMap(),
    val includeSystem: Boolean = false,
    val includeBetas: Boolean = false,
    val notice: String? = null,
) {
    val updates: List<ApkMirrorStatus> get() = results.values.filter { it.hasUpdate }.sortedBy { it.app.label.lowercase() }
}

data class SystemUiState(
    val loading: Boolean = false,
    val firmware: FirmwareStatus? = null,
    val error: String? = null,
)

/** The app sheet shared by the System apps and All apps sections. */
data class DetailUiState(
    val app: InstalledApp,
    val system: AppStatus? = null,
    val apkMirrorLoading: Boolean = false,
    val apkMirror: FeedItem? = null,
    val apkMirrorPath: String? = null,
    val apkMirrorChecked: Boolean = false,
    val analysis: AppAnalysis? = null,
    val reports: ReportSummary? = null,
    val reportsError: String? = null,
)

data class ChangesUiState(
    val scanning: Boolean = false,
    val progressLabel: String = "",
    val records: List<ChangeRecord> = emptyList(),
    val firstRun: Boolean = false,
)

/** Root installs are planned for v1.5; off in this build. */
const val ROOT_INSTALLER_ENABLED = false

/** False in the Play build, which can't install apps. */
val INSTALL_ENABLED: Boolean get() = com.aadil.novaupdater.BuildConfig.INSTALL_ENABLED

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = Repository(application)
    private val settings = Settings(application)
    private val snapshots = SnapshotStore(application)
    private val reports = ReportsClient()

    val device: DeviceInfo = DeviceInfoReader.read()

    private val _theme = MutableStateFlow(settings.theme)
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    private val _installer = MutableStateFlow(if (ROOT_INSTALLER_ENABLED) settings.installer else InstallerChoice.SYSTEM)
    val installer: StateFlow<InstallerChoice> = _installer.asStateFlow()

    /** Only set after a root check succeeds. */
    private val _rootAvailable = MutableStateFlow(false)
    val rootAvailable: StateFlow<Boolean> = _rootAvailable.asStateFlow()
    val suPresent: Boolean = ROOT_INSTALLER_ENABLED && RootInstaller.suPresent()

    private val _apps = MutableStateFlow(AppsUiState(channel = settings.channel))
    val apps: StateFlow<AppsUiState> = _apps.asStateFlow()

    private val _all = MutableStateFlow(
        AllAppsUiState(includeSystem = settings.allAppsIncludeSystem, includeBetas = settings.includeBetas),
    )
    val all: StateFlow<AllAppsUiState> = _all.asStateFlow()

    private val _system = MutableStateFlow(SystemUiState())
    val system: StateFlow<SystemUiState> = _system.asStateFlow()

    private val _changes = MutableStateFlow(ChangesUiState())
    val changes: StateFlow<ChangesUiState> = _changes.asStateFlow()

    private val _detail = MutableStateFlow<DetailUiState?>(null)
    val detail: StateFlow<DetailUiState?> = _detail.asStateFlow()

    private val _apkCheck = MutableStateFlow<ApkCheck?>(null)
    val apkCheck: StateFlow<ApkCheck?> = _apkCheck.asStateFlow()

    private val _apkCheckReports = MutableStateFlow<ReportSummary?>(null)
    val apkCheckReports: StateFlow<ReportSummary?> = _apkCheckReports.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val installState = ApkInstaller.state

    private var scanJob: Job? = null
    private var allJob: Job? = null

    init {
        checkSystem(force = false)
        scanApps(force = false)
        loadAllApps()
        scanChanges()
    }

    // ---------- Settings ----------

    fun setTheme(mode: ThemeMode) {
        settings.theme = mode
        _theme.value = mode
    }

    fun setInstaller(choice: InstallerChoice) {
        if (choice == InstallerChoice.ROOT && !ROOT_INSTALLER_ENABLED) {
            _message.value = "The root installer arrives in a later version."
            return
        }
        if (choice == InstallerChoice.ROOT) {
            viewModelScope.launch {
                val ok = withContext(Dispatchers.IO) { RootInstaller.hasRoot() }
                _rootAvailable.value = ok
                if (ok) {
                    settings.installer = choice
                    _installer.value = choice
                } else {
                    _message.value = "Root access wasn't granted, so the Android package installer stays on."
                }
            }
        } else {
            settings.installer = choice
            _installer.value = choice
        }
    }

    fun setChannel(channel: Channel) {
        if (channel == _apps.value.channel) return
        settings.channel = channel
        _apps.update { it.copy(channel = channel) }
        scanApps(force = false)
    }

    fun setIncludeSystemInAll(v: Boolean) {
        settings.allAppsIncludeSystem = v
        _all.update { it.copy(includeSystem = v) }
        loadAllApps()
    }

    fun setIncludeBetas(v: Boolean) {
        settings.includeBetas = v
        _all.update { it.copy(includeBetas = v, results = emptyMap()) }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) { repo.clearCache() }
        _message.value = "Cache cleared."
    }

    // ---------- Home: system update ----------

    fun refreshAll() {
        checkSystem(force = true)
        scanApps(force = true)
    }

    fun checkSystem(force: Boolean) {
        if (!device.romBuild.isValid && !device.isXiaomiFamily) {
            _system.value = SystemUiState(error = "This doesn't look like a Xiaomi, Redmi or POCO phone.")
            return
        }
        _system.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { repo.checkFirmware(device.codename, device.romBuild, force) }
            }
            _system.value = result.fold(
                onSuccess = { SystemUiState(firmware = it) },
                onFailure = { SystemUiState(error = "Couldn't reach MobileOS Updates: ${it.message}") },
            )
        }
    }

    private val _buildCheck = MutableStateFlow<Pair<Boolean, Result<BuildCheckResult>?>>(false to null)
    /** first = loading, second = last result */
    val buildCheck: StateFlow<Pair<Boolean, Result<BuildCheckResult>?>> = _buildCheck.asStateFlow()

    fun checkBuild(codename: String, version: String, android: Int?, region: String) {
        _buildCheck.value = true to null
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { repo.findBuild(codename, version, android, region) } }
            _buildCheck.value = false to r
        }
    }

    fun clearBuildCheck() {
        _buildCheck.value = false to null
    }

    // ---------- System apps ----------

    fun scanApps(force: Boolean) {
        scanJob?.cancel()
        val channel = _apps.value.channel
        _apps.update { it.copy(loading = true, progress = 0f, progressLabel = "Reading your system apps...", error = null) }
        scanJob = viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) { repo.installedSystemApps() }
            val tracked = withContext(Dispatchers.IO) { runCatching { repo.trackedPackages(force) } }
            if (tracked.isFailure) {
                _apps.update {
                    it.copy(
                        loading = false,
                        untracked = installed,
                        error = "Couldn't reach MobileOS Updates. Check your connection and try again.",
                    )
                }
                return@launch
            }
            val trackedSet = tracked.getOrThrow()
            val toCheck = installed.filter { it.packageName in trackedSet }
            val untracked = installed.filter { it.packageName !in trackedSet }
            val results = ArrayList<AppStatus>()
            toCheck.forEachIndexed { i, app ->
                _apps.update {
                    it.copy(
                        progress = i / toCheck.size.coerceAtLeast(1).toFloat(),
                        progressLabel = "Checking ${app.label} (${i + 1}/${toCheck.size})",
                    )
                }
                val status = withContext(Dispatchers.IO) {
                    runCatching { repo.checkApp(app, channel, force) }.getOrElse { e ->
                        AppStatus(app, true, null, null, error = e.message ?: "Error")
                    }
                }
                results += status
                _apps.update { it.copy(statuses = results.toList()) }
            }
            _apps.update {
                it.copy(
                    loading = false, progress = 1f, progressLabel = "",
                    statuses = results.sortedWith(
                        compareByDescending<AppStatus> { s -> s.hasUpdate }.thenBy { s -> s.app.label.lowercase() },
                    ),
                    untracked = untracked,
                    lastChecked = System.currentTimeMillis(),
                )
            }
        }
    }

    // ---------- All apps ----------

    fun loadAllApps() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { repo.allApps(_all.value.includeSystem) }
            _all.update { it.copy(apps = list) }
        }
    }

    fun scanAllApps(force: Boolean) {
        allJob?.cancel()
        val state = _all.value
        _all.update { it.copy(scanning = true, progress = 0f, notice = null) }
        allJob = viewModelScope.launch {
            // Only apps with a known APKMirror page are checked (feeds only, no searching).
            val apps = withContext(Dispatchers.IO) { state.apps.filter { repo.apkMirrorPathFor(it.packageName) != null } }
            val results = HashMap(state.results)
            apps.forEachIndexed { i, app ->
                _all.update {
                    it.copy(progress = i / apps.size.coerceAtLeast(1).toFloat(), progressLabel = "Checking ${app.label} (${i + 1}/${apps.size})")
                }
                val r = withContext(Dispatchers.IO) {
                    runCatching { repo.apkMirrorStatus(app, state.includeBetas, force) }
                }
                if (r.exceptionOrNull() is SourceRefused) {
                    _all.update {
                        it.copy(
                            scanning = false, progressLabel = "",
                            notice = "APKMirror refused the request, so the scan paused. Try again in a few hours.",
                        )
                    }
                    return@launch
                }
                results[app.packageName] = r.getOrElse { e -> ApkMirrorStatus(app, null, null, error = e.message ?: "Error") }
                _all.update { it.copy(results = HashMap(results)) }
            }
            _all.update { it.copy(scanning = false, progress = 1f, progressLabel = "") }
        }
    }

    fun linkApkMirror(app: InstalledApp, url: String) {
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) { repo.linkApkMirror(app.packageName, url) }
            if (path == null) {
                _message.value = "That isn't an APKMirror app link. Open the app's page on APKMirror and copy its link."
                return@launch
            }
            val st = withContext(Dispatchers.IO) { runCatching { repo.apkMirrorStatus(app, settings.includeBetas, false) }.getOrNull() }
            if (st != null) _all.update { it.copy(results = it.results + (app.packageName to st)) }
            _detail.update { d ->
                if (d?.app?.packageName == app.packageName) d.copy(apkMirror = st?.latest, apkMirrorPath = path, apkMirrorChecked = true) else d
            }
            _message.value = "Linked. Nova Updater will now track ${app.label} on APKMirror."
        }
    }

    fun unlinkApkMirror(app: InstalledApp) {
        viewModelScope.launch(Dispatchers.IO) { repo.unlinkApkMirror(app.packageName) }
        _all.update { it.copy(results = it.results - app.packageName) }
        _detail.update { d -> if (d?.app?.packageName == app.packageName) d.copy(apkMirror = null, apkMirrorPath = null) else d }
    }

    fun stopAllScan() {
        allJob?.cancel()
        _all.update { it.copy(scanning = false, progressLabel = "") }
    }

    // ---------- Changes ----------

    fun scanChanges() {
        _changes.update { it.copy(scanning = true, progressLabel = "Looking for app changes...") }
        viewModelScope.launch {
            val hadSnapshots = withContext(Dispatchers.IO) { snapshots.history(1).isNotEmpty() || snapshots.load(getApplication<Application>().packageName) != null }
            withContext(Dispatchers.IO) {
                snapshots.scan { i, n -> _changes.update { it.copy(progressLabel = "Indexing apps ($i/$n)") } }
            }
            val records = withContext(Dispatchers.IO) { snapshots.history() }
            _changes.value = ChangesUiState(scanning = false, records = records, firstRun = !hadSnapshots && records.isEmpty())
        }
    }

    // ---------- App sheet ----------

    fun openDetail(app: InstalledApp, system: AppStatus? = null) {
        _detail.value = DetailUiState(app = app, system = system, apkMirrorLoading = true)
        val pkg = app.packageName
        viewModelScope.launch {
            val analysis = withContext(Dispatchers.IO) {
                runCatching { AppAnalyzer.analyzeInstalled(getApplication<Application>().packageManager, pkg) }.getOrNull()
            }
            _detail.update { d -> if (d?.app?.packageName == pkg) d.copy(analysis = analysis) else d }
        }
        viewModelScope.launch {
            val cached = _all.value.results[pkg]
            val mirror = cached ?: withContext(Dispatchers.IO) {
                runCatching { repo.apkMirrorStatus(app, settings.includeBetas, false) }.getOrNull()
            }
            _detail.update { d ->
                if (d?.app?.packageName == pkg) {
                    d.copy(
                        apkMirrorLoading = false, apkMirrorChecked = true,
                        apkMirror = mirror?.latest, apkMirrorPath = mirror?.appPath,
                    )
                } else d
            }
        }
        val targetCode = system?.latest?.versionCode
        if (ReportsConfig.enabled) {
            viewModelScope.launch {
                val r = withContext(Dispatchers.IO) {
                    runCatching { reports.summary(pkg, targetCode ?: app.versionCode) }
                }
                _detail.update { d ->
                    if (d?.app?.packageName == pkg) d.copy(reports = r.getOrNull(), reportsError = r.exceptionOrNull()?.message) else d
                }
            }
        }
    }

    fun closeDetail() {
        _detail.value = null
    }

    fun apkMirrorSearchUrl(pkg: String) = repo.apkMirrorSearchUrl(pkg)
    fun apkMirrorAppUrl(path: String) = repo.apkMirrorAppUrl(path)

    // ---------- Reports ----------

    val reportsEnabled: Boolean get() = ReportsConfig.enabled

    fun submitReport(app: InstalledApp, versionName: String, versionCode: Long, kind: ReportKind, message: String) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    reports.submit(
                        IssueReport(
                            packageName = app.packageName,
                            versionName = versionName,
                            versionCode = versionCode,
                            kind = kind,
                            message = message,
                            device = device.codename,
                            rom = device.romBuild.raw,
                        ),
                    )
                }
            }
            _message.value = r.fold({ "Thanks, your report was sent." }, { "Report not sent: ${it.message}" })
        }
    }

    // ---------- Install ----------

    /** Check a downloaded APK picked by the user. [expectedPackage] is null for "install any file". */
    fun inspectApk(uri: Uri, expectedPackage: String?) {
        _message.value = null
        _apkCheckReports.value = null
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { ApkInstaller.inspect(getApplication(), uri, expectedPackage) }
            }
            r.onSuccess { check ->
                _apkCheck.value = check
                if (ReportsConfig.enabled) {
                    val s = withContext(Dispatchers.IO) {
                        runCatching { reports.summary(check.packageName, check.newVersionCode) }.getOrNull()
                    }
                    _apkCheckReports.value = s
                }
            }.onFailure { _message.value = it.message ?: "Couldn't read that file." }
        }
    }

    fun dismissApkCheck() {
        _apkCheck.value = null
        _apkCheckReports.value = null
    }

    fun install(check: ApkCheck) {
        _apkCheck.value = null
        if (ROOT_INSTALLER_ENABLED && _installer.value == InstallerChoice.ROOT && _rootAvailable.value) {
            ApkInstaller.reset()
            viewModelScope.launch {
                val r = withContext(Dispatchers.IO) { RootInstaller.install(check) }
                _message.value = r.fold({ "${check.label} updated with root." }, { "Root install failed: ${it.message}" })
                scanApps(force = false)
            }
        } else {
            viewModelScope.launch(Dispatchers.IO) { ApkInstaller.install(getApplication(), check) }
        }
    }

    fun clearInstallState() {
        val wasDone = ApkInstaller.state.value is InstallState.Done
        ApkInstaller.reset()
        if (wasDone) {
            scanApps(force = false)
            scanChanges()
        }
    }
}
