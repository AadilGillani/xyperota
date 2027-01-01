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
    val inventoryLoading: Boolean = true,
    val inventoryRead: Int = 0,
    val inventorySize: Int = 0,
    val sources: Map<String, String> = emptyMap(),
    val extended: Boolean = false,
    val attempted: Int = 0,
    val scanning: Boolean = false,
    val progress: Float = 0f,
    val progressLabel: String = "",
    val apps: List<InstalledApp> = emptyList(),
    val results: Map<String, ApkMirrorStatus> = emptyMap(),
    val includeSystem: Boolean = false,
    val includeBetas: Boolean = false,
    val notice: String? = null,
) {
    val updates: List<ApkMirrorStatus> get() = results.values.filter { it.app.packageName in sources && it.hasUpdate }.sortedBy { it.app.label.lowercase() }
}

/** The in-app download page (MobileOS Updates) and the file download that follows. */
data class DownloadUiState(
    val app: InstalledApp,
    val pageUrl: String,
    val versionName: String,
    val versionCode: Long,
    val downloading: Boolean = false,
    val progress: Float = 0f,
    val error: String? = null,
    val queuePosition: Int = 0,
    val queueSize: Int = 0,
)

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
    val releases: List<com.aadil.novaupdater.core.RemoteRelease> = emptyList(),
    val screenshots: List<String> = emptyList(),
    val pageLoading: Boolean = false,
    val pageError: String? = null,
    val nextPage: Int? = null,
    val sourcePage: String? = null,
)

/** One app in an Update all run, with how it went. */
data class QueueItem(val pkg: String, val label: String, val version: String, val state: QueueState, val note: String? = null)
enum class QueueState { WAITING, ACTIVE, DONE, SKIPPED, FAILED }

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

    private val _easyReading = MutableStateFlow(settings.easyReading)
    val easyReading: StateFlow<Boolean> = _easyReading.asStateFlow()
    fun setEasyReading(value: Boolean) {
        settings.easyReading = value
        _easyReading.value = value
    }

    private val _theme = MutableStateFlow(settings.theme)
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    private val _style = MutableStateFlow(settings.style)
    val style: StateFlow<com.aadil.novaupdater.ui.UiStyle> = _style.asStateFlow()
    fun setStyle(s: com.aadil.novaupdater.ui.UiStyle) {
        settings.style = s
        _style.value = s
    }

    private val _recentTools = MutableStateFlow(settings.recentTools)
    val recentTools: StateFlow<List<String>> = _recentTools.asStateFlow()
    fun noteToolOpened(id: String) {
        val l = (listOf(id) + _recentTools.value.filter { it != id }).take(4)
        settings.recentTools = l
        _recentTools.value = l
    }

    private val _accent = MutableStateFlow(settings.accent)
    val accent: StateFlow<com.aadil.novaupdater.ui.Accent> = _accent.asStateFlow()

    fun setAccent(a: com.aadil.novaupdater.ui.Accent) {
        settings.accent = a
        _accent.value = a
    }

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

    private val _download = MutableStateFlow<DownloadUiState?>(null)
    val download: StateFlow<DownloadUiState?> = _download.asStateFlow()

    /** True when the checked APK should be handed to Xiaomi's File Manager (HyperOS system apps). */
    private val _viaFileManager = MutableStateFlow(false)
    val viaFileManager: StateFlow<Boolean> = _viaFileManager.asStateFlow()
    private var queue: List<AppStatus> = emptyList()
    private var queueIndex = -1
    private val _updateAll = MutableStateFlow<List<QueueItem>>(emptyList())
    val updateAll: StateFlow<List<QueueItem>> = _updateAll.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val installState = ApkInstaller.state

    private var systemJob: Job? = null
    private var scanJob: Job? = null
    private var allJob: Job? = null
    private var inventoryJob: Job? = null
    private var sourceJob: Job? = null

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
        _all.update { it.copy(includeSystem = v, apps = emptyList(), sources = emptyMap()) }
        loadAllApps()
    }

    fun setIncludeBetas(v: Boolean) {
        val wasLoading = _all.value.inventoryLoading
        stopAllScan()
        settings.includeBetas = v
        _all.update { it.copy(includeBetas = v, results = emptyMap(), notice = null) }
        // Changing a feed filter must not leave a first-time inventory empty.
        if (wasLoading) loadAllApps()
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

    private fun showFirmware(state: SystemUiState) {
        _system.value = state
        runCatching {
            val app = getApplication<Application>()
            val label = app.getString(state.verdict.titleRes)
            val build = if (state.verdict == FirmwareVerdict.UPDATE) state.firmware?.latestForMyBranch?.raw else null
            com.aadil.novaupdater.tools.StatusWidget.save(app, update = build?.let { "$label · $it" } ?: label)
        }
    }

    fun checkSystem(force: Boolean) {
        if (!force && systemJob?.isActive == true) return
        systemJob?.cancel()
        if (!device.romBuild.isValid && !device.isXiaomiFamily) {
            showFirmware(SystemUiState(error = "This doesn't look like a Xiaomi, Redmi or POCO phone."))
            return
        }
        // Revoke the previous action immediately. A cancelled IO result cannot replace a newer check.
        showFirmware(SystemUiState(loading = true))
        systemJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { repo.checkFirmware(device.firmwareCodename, device.romBuild, force) }
            }
            showFirmware(result.fold(
                onSuccess = { SystemUiState(firmware = it) },
                onFailure = { SystemUiState(error = "MobileOS Updates") },
            ))
        }
    }

    private var buildCheckJob: Job? = null
    private val _buildCheck = MutableStateFlow<Pair<Boolean, Result<BuildCheckResult>?>>(false to null)
    /** first = loading, second = last result */
    val buildCheck: StateFlow<Pair<Boolean, Result<BuildCheckResult>?>> = _buildCheck.asStateFlow()

    fun checkBuild(codename: String, version: String, android: Int?, region: String) {
        buildCheckJob?.cancel()
        _buildCheck.value = true to null
        buildCheckJob = viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { repo.findBuild(codename, version, android, region) } }
            _buildCheck.value = false to r
        }
    }

    fun clearBuildCheck() {
        buildCheckJob?.cancel()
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

    fun setExtendedSources(enabled: Boolean) {
        val wasLoading = _all.value.inventoryLoading
        stopAllScan()
        _all.update { it.copy(extended = enabled, results = emptyMap(), notice = null,
            sources = repo.paths(it.apps, enabled)) }
        if (wasLoading) loadAllApps()
    }

    fun loadAllApps() = inventory(false, false)

    fun scanAllApps(force: Boolean) = inventory(true, force)

    private fun inventory(scan: Boolean, force: Boolean) {
        stopAllScan()
        val state = _all.value
        _all.update { it.copy(inventoryLoading = true, scanning = scan, progress = 0f, inventoryRead = 0, inventorySize = 0,
            results = emptyMap(), attempted = 0, notice = null) }
        inventoryJob = viewModelScope.launch {
            val list = try {
                withContext(Dispatchers.IO) {
                    val task = coroutineContext[Job]!!
                    repo.allApps(state.includeSystem) { done, count ->
                        _all.update { if (!task.isActive) it else it.copy(inventoryRead = done, inventorySize = count) }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _all.update { it.copy(scanning = false, inventoryLoading = false,
                    notice = getApplication<Application>().getString(com.aadil.novaupdater.R.string.inventory_error)) }
                return@launch
            }
            val paths = repo.paths(list, _all.value.extended)
            _all.update { it.copy(apps = list, sources = paths, inventoryLoading = false, inventoryRead = list.size, inventorySize = list.size) }
            if (scan) checkSources(_all.value, force)
        }
    }

    private fun checkSources(state: AllAppsUiState, force: Boolean) {
        val apps = state.apps.filter { it.packageName in state.sources }
        allJob = viewModelScope.launch {
            apps.forEachIndexed { i, app ->
                _all.update { it.copy(progressLabel = app.label, attempted = i) }
                val result = try {
                    withContext(Dispatchers.IO) { repo.apkMirrorStatus(app, state.includeBetas, force, state.extended) }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: SourceRefused) {
                    _all.update { it.copy(scanning = false, progressLabel = "",
                        notice = getApplication<Application>().getString(com.aadil.novaupdater.R.string.sources_paused)) }
                    return@launch
                } catch (_: Exception) {
                    ApkMirrorStatus(app, state.sources[app.packageName], null, error = "Unavailable")
                }
                _all.update { it.copy(results = it.results + (app.packageName to result),
                    attempted = i + 1, progress = (i + 1) / apps.size.toFloat()) }
            }
            _all.update { it.copy(scanning = false, progress = 1f, progressLabel = "") }
        }
    }

    fun linkApkMirror(app: InstalledApp, url: String) {
        stopAllScan()
        sourceJob?.cancel()
        sourceJob = viewModelScope.launch {
            val path = withContext(Dispatchers.IO) { repo.linkApkMirror(app.packageName, url) }
            if (path == null) {
                _message.value = "That isn't an APKMirror app link. Open the app's page on APKMirror and copy its link."
                return@launch
            }
            _all.update { it.copy(sources = repo.paths(it.apps, it.extended),
                results = it.results - app.packageName) }
            val snapshot = _all.value
            val st = withContext(Dispatchers.IO) { runCatching { repo.apkMirrorStatus(app, snapshot.includeBetas, false) }.getOrNull() }
            if (st != null) _all.update {
                if (it.includeBetas == snapshot.includeBetas && !it.scanning && app.packageName in it.sources)
                    it.copy(results = it.results + (app.packageName to st)) else it
            }
            _detail.update { d ->
                if (d?.app?.packageName == app.packageName) d.copy(apkMirror = st?.latest, apkMirrorPath = path, apkMirrorChecked = true) else d
            }
            _message.value = "Linked. XyperOTA will now track ${app.label} on APKMirror."
        }
    }

    fun unlinkApkMirror(app: InstalledApp) {
        stopAllScan()
        sourceJob?.cancel()
        sourceJob = viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.unlinkApkMirror(app.packageName) }
            _all.update { it.copy(sources = repo.paths(it.apps, it.extended),
                results = it.results - app.packageName) }
        }
        _detail.update { d -> if (d?.app?.packageName == app.packageName) d.copy(apkMirror = null, apkMirrorPath = null) else d }
    }

    fun stopAllScan() {
        inventoryJob?.cancel()
        allJob?.cancel()
        _all.update { it.copy(scanning = false, inventoryLoading = false, progressLabel = "") }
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
                runCatching {
                    repo.apkMirrorStatus(app, settings.includeBetas, false, _all.value.extended)
                }.getOrNull()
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
        loadAppPage(pkg, 1)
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

    /** Loads a page of the app's versions (and its screenshots) from MobileOS Updates. */
    fun loadAppPage(pkg: String, page: Int) {
        _detail.update { d -> if (d?.app?.packageName == pkg) d.copy(pageLoading = true, pageError = null) else d }
        val channel = _apps.value.channel
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { repo.appPage(pkg, channel, page) } }
            _detail.update { d ->
                if (d?.app?.packageName != pkg) return@update d
                r.fold(
                    { p ->
                        d.copy(
                            pageLoading = false,
                            releases = (d.releases + p.releases).distinctBy { it.versionCode }.sortedByDescending { it.versionCode },
                            screenshots = if (page == 1) p.screenshots else d.screenshots,
                            nextPage = if (p.hasMore) page + 1 else null,
                            sourcePage = p.pageUrl,
                        )
                    },
                    { e ->
                        d.copy(
                            pageLoading = false,
                            pageError = if (e.message?.contains("404") == true) "MobileOS Updates doesn't list this app." else "Couldn't load versions: ${e.message}",
                        )
                    },
                )
            }
        }
    }

    suspend fun screenshotBytes(url: String): ByteArray? = withContext(Dispatchers.IO) { runCatching { repo.screenshot(url) }.getOrNull() }

    fun apkMirrorSearchUrl(pkg: String) = repo.apkMirrorSearchUrl(pkg)
    fun apkMirrorAppUrl(path: String) = repo.apkMirrorAppUrl(path)

    // ---------- In-app download (MobileOS Updates) ----------

    /** Opens the exact version's download page inside the app. */
    fun startDownload(status: AppStatus) {
        val rel = status.latest ?: return
        closeDetail()
        _download.value = DownloadUiState(
            app = status.app, pageUrl = rel.pageUrl, versionName = rel.versionName, versionCode = rel.versionCode,
            queuePosition = if (queueIndex >= 0) queueIndex + 1 else 0, queueSize = queue.size,
        )
    }

    /** Update all: walks through every compatible update one by one. Android or File Manager confirms each. */
    fun startUpdateAll() {
        queue = _apps.value.updates
        queueIndex = -1
        _updateAll.value = queue.map { QueueItem(it.app.packageName, it.app.label, it.latest?.versionName ?: "", QueueState.WAITING) }
        if (queue.isEmpty()) {
            _message.value = "There's nothing to update right now."
            return
        }
        advanceQueue(null)
    }

    private fun markQueue(state: QueueState, note: String?) {
        val i = queueIndex
        if (i < 0) return
        _updateAll.update { list -> list.mapIndexed { idx, q -> if (idx == i) q.copy(state = state, note = note) else q } }
    }

    /** Records how the current app went, then opens the next one. */
    private fun advanceQueue(outcome: QueueState? = QueueState.DONE, note: String? = null) {
        if (queue.isEmpty()) return
        if (outcome != null) markQueue(outcome, note)
        queueIndex++
        if (queueIndex >= queue.size) {
            val done = _updateAll.value.count { it.state == QueueState.DONE }
            _message.value = "Update all finished: $done of ${queue.size} handed to the installer."
            queue = emptyList(); queueIndex = -1
            scanApps(force = false)
            return
        }
        markQueue(QueueState.ACTIVE, "Opening the download page")
        startDownload(queue[queueIndex])
    }

    fun skipQueueItem() {
        _download.value = null
        advanceQueue(QueueState.SKIPPED, "Skipped")
    }

    fun cancelDownload() {
        _download.value = null
        if (queue.isNotEmpty()) {
            markQueue(QueueState.SKIPPED, "Stopped")
            _updateAll.update { l -> l.map { if (it.state == QueueState.WAITING) it.copy(state = QueueState.SKIPPED, note = "Stopped") else it } }
        }
        queue = emptyList(); queueIndex = -1
    }

    fun clearUpdateAll() {
        if (queue.isEmpty()) _updateAll.value = emptyList()
    }

    /** Opens the download page for one specific version from the app page's version history. */
    fun installVersion(app: InstalledApp, release: com.aadil.novaupdater.core.RemoteRelease) {
        closeDetail()
        _download.value = DownloadUiState(app = app, pageUrl = release.pageUrl, versionName = release.versionName, versionCode = release.versionCode)
    }

    fun onWebDownloadUnsupported() {
        _download.update { it?.copy(downloading = false, error = "The page made the file in a way the app can't receive. Tap the menu to open the page in your browser.") }
    }

    /** Called when you tap the site's own download button in the in-app page. */
    fun onWebDownload(url: String, userAgent: String?, cookies: String?) {
        val d = _download.value ?: return
        if (d.downloading) return
        _download.value = d.copy(downloading = true, progress = 0f, error = null)
        val notify = com.aadil.novaupdater.tools.DownloadNotice(getApplication(), d.app.label)
        if (queue.isNotEmpty()) markQueue(QueueState.ACTIVE, "Downloading")
        viewModelScope.launch {
            val app = getApplication<Application>()
            val dest = java.io.File(app.cacheDir, "dl/${d.app.packageName}-${d.versionCode}.apk")
            val headers = buildMap {
                userAgent?.let { put("User-Agent", it) }
                cookies?.let { put("Cookie", it) }
                put("Referer", d.pageUrl)
            }
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.aadil.novaupdater.core.Downloader.download(url, dest, headers) { p ->
                        _download.update { it?.copy(progress = p) }
                        notify.progress(p)
                    }
                    ApkInstaller.inspectDownloaded(app, dest, d.app.packageName)
                }
            }
            notify.done(r.isSuccess)
            r.onSuccess { check ->
                _download.value = null
                learnCompat(check)
                _viaFileManager.value = com.aadil.novaupdater.core.PublicDownloads.needsFileManager(device.isXiaomiFamily, d.app)
                _apkCheck.value = check
                if (ReportsConfig.enabled) {
                    _apkCheckReports.value = withContext(Dispatchers.IO) {
                        runCatching { reports.summary(check.packageName, check.newVersionCode) }.getOrNull()
                    }
                }
            }.onFailure { e ->
                if (queue.isNotEmpty()) markQueue(QueueState.ACTIVE, "Download failed. Try again or tap Skip.")
                _download.update { it?.copy(downloading = false, error = e.message ?: "Download failed") }
            }
        }
    }

    /** If a file needs a newer Android than this phone, remember it so it's not offered again. */
    private fun learnCompat(check: ApkCheck) {
        val min = check.minSdk ?: return
        if (min > android.os.Build.VERSION.SDK_INT) {
            repo.compat.markBlocked(
                check.packageName, check.newVersionCode,
                "Needs a newer Android (API $min); your phone has API ${android.os.Build.VERSION.SDK_INT}",
            )
            _apps.update { st ->
                st.copy(statuses = st.statuses.map {
                    if (it.app.packageName == check.packageName && it.latest?.versionCode == check.newVersionCode) {
                        it.copy(blockedReason = repo.compat.blockedReason(check.packageName, check.newVersionCode))
                    } else it
                })
            }
        }
    }

    /** Saves the checked APK to Downloads/XyperOTA and opens it in Xiaomi's File Manager. */
    fun installWithFileManager(check: ApkCheck) {
        if (!INSTALL_ENABLED || !check.canInstall) return
        _apkCheck.value = null
        ApkInstaller.reset()
        viewModelScope.launch {
            val app = getApplication<Application>()
            if (check.files.size != 1) {
                _message.value = "File Manager can only install single APK files, not bundles."
                advanceQueue(QueueState.FAILED, "Bundle: File Manager can't install it")
                return@launch
            }
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val name = "${check.label}-${check.newVersionName}.apk".replace(Regex("[^A-Za-z0-9._-]"), "_")
                    com.aadil.novaupdater.core.PublicDownloads.saveToDownloads(app, check, name)
                }
            }
            r.onSuccess { uri ->
                val opened = com.aadil.novaupdater.core.PublicDownloads.openInFileManager(app, uri)
                _message.value = if (opened) {
                    "Opened in File Manager. Tap Install there. The file is in Downloads/XyperOTA."
                } else {
                    "Saved to Downloads/XyperOTA. Open it in File Manager and tap Install."
                }
            }.onFailure { _message.value = "Couldn't save the file: ${it.message}" }
            advanceQueue(
                if (r.isSuccess) QueueState.DONE else QueueState.FAILED,
                if (r.isSuccess) "Opened in File Manager" else "Couldn't save the file",
            )
        }
    }

    // ---------- System update builds and support dates ----------

    data class RomUiState(
        val loading: Boolean = false,
        val rows: List<com.aadil.novaupdater.core.RomRow> = emptyList(),
        val error: String? = null,
        val checkedAt: Long? = null,
    )

    private val _roms = MutableStateFlow(RomUiState())
    val roms: StateFlow<RomUiState> = _roms.asStateFlow()

    fun loadRoms(force: Boolean = false) {
        if (_roms.value.loading) return
        _roms.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { repo.romRows(device.firmwareCodename, force, device.romBuild) } }
            _roms.value = r.fold(
                { RomUiState(rows = it, checkedAt = if (force && it.isNotEmpty()) System.currentTimeMillis() else null) },
                { RomUiState(error = it.message ?: "Couldn’t load builds") },
            )
        }
    }

    private val _lifecycle = MutableStateFlow<Lifecycle?>(null)
    val lifecycle: StateFlow<Lifecycle?> = _lifecycle.asStateFlow()

    fun loadLifecycle() {
        if (_lifecycle.value != null) return
        viewModelScope.launch {
            val names = listOfNotNull(_system.value.firmware?.deviceName, device.marketName)
            _lifecycle.value = withContext(Dispatchers.IO) { runCatching { repo.lifecycle(device.firmwareCodename, names) }.getOrNull() }
            _lifecycle.value?.eolDate?.let { runCatching { com.aadil.novaupdater.tools.StatusWidget.save(getApplication(), eol = it) } }
        }
    }

    // ---------- Tools ----------

    private val _checks = MutableStateFlow<List<com.aadil.novaupdater.tools.CheckItem>>(emptyList())
    val checks: StateFlow<List<com.aadil.novaupdater.tools.CheckItem>> = _checks.asStateFlow()

    fun runDeviceCheck() {
        viewModelScope.launch {
            _checks.value = withContext(Dispatchers.IO) {
                runCatching { com.aadil.novaupdater.tools.BatteryLog.record(getApplication()) }
                runCatching { com.aadil.novaupdater.tools.DeviceCheck.run(getApplication()) }.getOrElse {
                    listOf(com.aadil.novaupdater.tools.CheckItem("Device check", "Couldn't run", com.aadil.novaupdater.tools.CheckLevel.INFO, it.toString()))
                }
            }
        }
        loadLifecycle()
    }

    fun toast(msg: String) { _message.value = msg }

    suspend fun recordBattery() = withContext(Dispatchers.IO) { runCatching { com.aadil.novaupdater.tools.BatteryLog.record(getApplication()) } }

    fun setBatterySaver(on: Boolean) {
        viewModelScope.launch {
            val r = com.aadil.novaupdater.tools.ShellBridge.run(getApplication(), "cmd power set-mode " + if (on) "1" else "0")
            if (r.isSuccess) com.aadil.novaupdater.tools.TweakLog.add(getApplication(), if (on) "Battery saver on" else "Battery saver off", "cmd power set-mode " + if (on) "0" else "1")
            _message.value = r.fold({ if (on) "Battery saver on." else "Battery saver off." }, { "Couldn't switch battery saver: ${it.message}" })
        }
    }

    // ---------------------------------------------------------------- build 7

    /** Runs allow-listed commands for one change and records each one in the undo log. */
    suspend fun runLogged(title: String, steps: List<Pair<String, String?>>, note: String? = null): Boolean {
        var ok = true
        for ((cmd, undo) in steps) {
            val r = com.aadil.novaupdater.tools.ShellBridge.run(getApplication(), cmd)
            if (r.isSuccess) com.aadil.novaupdater.tools.TweakLog.add(getApplication(), title, undo, note)
            else { ok = false; _message.value = "Couldn't finish: ${r.exceptionOrNull()?.message}"; break }
        }
        return ok
    }

    fun fixNotifications(pkg: String, label: String, done: () -> Unit) {
        viewModelScope.launch {
            val ok = runLogged("Notification fix for $label", com.aadil.novaupdater.tools.NotificationFixer.fixCommands(pkg))
            if (ok) _message.value = "$label can now run in the background. Also check Autostart and lock it in Recents."
            done()
        }
    }

    fun rollbackSystemApp(pkg: String, label: String, done: () -> Unit) {
        viewModelScope.launch {
            val ok = runLogged("Rolled back $label to the ROM's version",
                listOf(com.aadil.novaupdater.tools.SystemAppRollback.command(pkg) to null),
                "To get the newer version again, update it from the Updates tab or the store.")
            if (ok) _message.value = "$label is back to the version that came with your system."
            done()
        }
    }

    /** Turns off every app in a profile that's on this phone, skipping protected apps. */
    fun applyProfile(p: com.aadil.novaupdater.tools.DebloatProfile, done: (Int, Int) -> Unit) {
        viewModelScope.launch {
            val pm = getApplication<Application>().packageManager
            var off = 0; var skipped = 0
            val set = (toolPrefs.getStringSet("disabled_by_us", emptySet()) ?: emptySet()).toMutableSet()
            for (pkg in p.packages) {
                val installed = runCatching { pm.getApplicationInfo(pkg, 0).enabled }.getOrNull()
                if (installed != true || pkg in com.aadil.novaupdater.tools.DebloatList.protected ||
                    com.aadil.novaupdater.tools.DebloatList.entries.any { it.pkg == pkg && it.safety == com.aadil.novaupdater.tools.Safety.UNSAFE }
                ) { skipped++; continue }
                val r = com.aadil.novaupdater.tools.ShellBridge.run(getApplication(), "pm disable-user --user 0 $pkg")
                if (r.isSuccess) {
                    off++; set.add(pkg)
                    com.aadil.novaupdater.tools.TweakLog.add(getApplication(), "Turned off $pkg (profile ${p.name})", "pm enable --user 0 $pkg")
                } else skipped++
            }
            toolPrefs.edit().putStringSet("disabled_by_us", set).apply()
            refreshDebloat()
            done(off, skipped)
        }
    }

    fun currentDebloatProfile(name: String) = com.aadil.novaupdater.tools.DebloatProfile(
        name, "${android.os.Build.MODEL} (${device.codename})",
        (toolPrefs.getStringSet("disabled_by_us", emptySet()) ?: emptySet()).sorted(),
    )

    fun grantWriteSecure(done: (Boolean) -> Unit) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val r = com.aadil.novaupdater.tools.ShellBridge.run(app, "pm grant ${app.packageName} android.permission.WRITE_SECURE_SETTINGS")
            _message.value = r.fold({ "Done. XyperOTA can now turn Wireless debugging on after a restart." }, { "Couldn't grant it: ${it.message}" })
            done(r.isSuccess)
        }
    }

    fun launchIo(block: suspend () -> Unit) { viewModelScope.launch(Dispatchers.IO) { block() } }
    suspend fun onMain(block: () -> Unit) = withContext(Dispatchers.Main) { block() }

    /** Downloads a newer XyperOTA from the release and hands it to the installer, which checks the signature. */
    fun selfUpdate(rel: com.aadil.novaupdater.tools.AppRelease, done: () -> Unit) {
        if (com.aadil.novaupdater.BuildConfig.DEBUG_SANDBOX) {
            _message.value = "Debug sandbox: install only a newer debug APK with the same test package ID."
            done()
            return
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val dest = java.io.File(app.cacheDir, "dl/self-${rel.sha256}.apk")
            val notify = com.aadil.novaupdater.tools.DownloadNotice(app, "XyperOTA ${rel.version}")
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    rel.requireFull(app.packageName, com.aadil.novaupdater.BuildConfig.INSTALL_ENABLED)
                    val expected = com.aadil.novaupdater.core.ReleaseBytes(rel.bytes, rel.sha256)
                    try {
                        com.aadil.novaupdater.core.Downloader.downloadChecked(rel.apkUrl, dest, emptyMap(), expected) {
                            notify.progress(it)
                        }
                        // The inspector makes its own private copy for review and staging.
                        ApkInstaller.inspectDownloaded(app, dest, app.packageName).also {
                            rel.verifyCandidate(it, app.packageName)
                        }
                    } finally {
                        dest.delete()
                    }
                }
            }
            notify.done(r.isSuccess)
            r.onSuccess { check ->
                _apkCheckReports.value = null
                _viaFileManager.value = false
                _apkCheck.value = check
            }
                .onFailure { _message.value = "Couldn't download the update: ${it.message}" }
            done()
        }
    }

    suspend fun buildDetails(pageUrl: String) = withContext(Dispatchers.IO) { runCatching { repo.buildDetails(pageUrl) } }

    suspend fun deviceList() = withContext(Dispatchers.IO) { runCatching { repo.deviceList() }.getOrDefault(emptyList()) }
    init {
        com.aadil.novaupdater.tools.Decoder.lookup = { m ->
            com.aadil.novaupdater.tools.DeviceCodes.index(getApplication()).byModel[m]
        }
    }

    fun codenameFor(name: String) = com.aadil.novaupdater.tools.DeviceCodes.codenameFor(getApplication(), name)

    suspend fun deviceCodes() = withContext(Dispatchers.IO) { com.aadil.novaupdater.tools.DeviceCodes.load(getApplication()) }

    fun batteryLog() = com.aadil.novaupdater.tools.BatteryLog.read(getApplication())

    suspend fun specSheet() = withContext(Dispatchers.IO) {
        runCatching { com.aadil.novaupdater.tools.SpecSheet.read(getApplication(), device) }
            .getOrDefault(emptyList())
    }

    suspend fun permissionAudit(includeSystem: Boolean) = withContext(Dispatchers.IO) {
        runCatching { com.aadil.novaupdater.tools.PermissionAudit.run(getApplication(), includeSystem) }.getOrDefault(emptyList())
    }

    // Favourite hidden settings
    private val _favourites = MutableStateFlow(
        application.getSharedPreferences("tools", android.content.Context.MODE_PRIVATE).getStringSet("fav_settings", emptySet()).orEmpty(),
    )
    val favourites: StateFlow<Set<String>> = _favourites.asStateFlow()

    fun toggleFavourite(id: String) {
        val next = _favourites.value.let { if (id in it) it - id else it + id }
        _favourites.value = next
        getApplication<Application>().getSharedPreferences("tools", android.content.Context.MODE_PRIVATE).edit().putStringSet("fav_settings", next).apply()
    }

    // Wireless ADB mode
    private val _adb = MutableStateFlow(false)
    val adb: StateFlow<Boolean> = _adb.asStateFlow()
    private val _adbBusy = MutableStateFlow(false)
    val adbBusy: StateFlow<Boolean> = _adbBusy.asStateFlow()

    fun adbPair(port: Int, code: String) {
        _adbBusy.value = true
        viewModelScope.launch {
            val sb = com.aadil.novaupdater.tools.ShellBridge
            val r = sb.adbPair(getApplication(), port, code)
            _message.value = r.fold({ "Paired. Now tap Connect." }, { "Pairing failed: ${it.message}" })
            _adbBusy.value = false
        }
    }

    fun adbConnect(port: Int?) {
        _adbBusy.value = true
        viewModelScope.launch {
            val sb = com.aadil.novaupdater.tools.ShellBridge
            val r = sb.adbConnect(getApplication(), port)
            _adb.value = sb.adbConnected(getApplication())
            _message.value = r.fold({ "ADB mode connected." }, { it.message ?: "Couldn't connect." })
            _adbBusy.value = false
            refreshShizuku()
        }
    }

    fun adbDisconnect() {
        com.aadil.novaupdater.tools.ShellBridge.adbDisconnect(getApplication())
        _adb.value = false
        refreshShizuku()
    }

    fun shortcuts() = com.aadil.novaupdater.tools.HiddenSettings.available(getApplication())

    private val _eligibility = MutableStateFlow<List<Eligibility>>(emptyList())
    val eligibility: StateFlow<List<Eligibility>> = _eligibility.asStateFlow()

    private var eligibilityJob: kotlinx.coroutines.Job? = null
    fun loadEligibility(force: Boolean = false) {
        if (eligibilityJob?.isActive == true) return
        eligibilityJob = viewModelScope.launch {
            val code = device.firmwareCodename
            val installed = device.romBuild
            _eligibility.value = emptyList()
            // Eligibility and Home share one device read. Never write a second, slower result to Home.
            if (force || _system.value.firmware == null) checkSystem(force)
            do {
                val pending = systemJob
                pending?.join()
            } while (pending !== systemJob)
            val fw = _system.value.confirmedFirmware
            _eligibility.value = withContext(Dispatchers.IO) {
                repo.eligibility(code, fw?.builds.orEmpty(), installed, force)
            }
        }
    }

    private val toolPrefs = application.getSharedPreferences("tools", android.content.Context.MODE_PRIVATE)
    private val _alerts = MutableStateFlow(toolPrefs.getBoolean("tracker_alerts", false))
    val alerts: StateFlow<Boolean> = _alerts.asStateFlow()

    fun setTrackerAlerts(on: Boolean) {
        toolPrefs.edit().putBoolean("tracker_alerts", on).apply()
        _alerts.value = on
        val app = getApplication<Application>()
        if (on) com.aadil.novaupdater.tools.BuildWatchWorker.enable(app) else com.aadil.novaupdater.tools.BuildWatchWorker.disable(app)
        _message.value = if (on) "Tracker alerts on. You'll get a notification when a new build is listed." else "Tracker alerts off."
    }

    data class DebloatRow(val entry: com.aadil.novaupdater.tools.DebloatEntry, val enabled: Boolean, val disabledByUs: Boolean)

    private val _debloat = MutableStateFlow<List<DebloatRow>>(emptyList())
    val debloat: StateFlow<List<DebloatRow>> = _debloat.asStateFlow()

    private val _shizuku = MutableStateFlow(0) // 0 not running, 1 running no permission, 2 ready
    val shizuku: StateFlow<Int> = _shizuku.asStateFlow()

    fun refreshShizuku() {
        val sb = com.aadil.novaupdater.tools.ShellBridge
        _adb.value = sb.adbConnected(getApplication())
        _shizuku.value = when { sb.hasPermission() || _adb.value -> 2; sb.isRunning() -> 1; else -> 0 }
    }

    fun requestShizuku() {
        com.aadil.novaupdater.tools.ShellBridge.requestPermission { refreshShizuku() }
    }

    fun refreshDebloat() {
        refreshShizuku()
        viewModelScope.launch {
            val pm = getApplication<Application>().packageManager
            val ours = toolPrefs.getStringSet("disabled_by_us", emptySet()) ?: emptySet()
            _debloat.value = withContext(Dispatchers.IO) {
                com.aadil.novaupdater.tools.DebloatList.entries.mapNotNull { e ->
                    val ai = runCatching {
                        if (android.os.Build.VERSION.SDK_INT >= 33) {
                            pm.getApplicationInfo(e.pkg, android.content.pm.PackageManager.ApplicationInfoFlags.of(
                                android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS.toLong()))
                        } else {
                            @Suppress("DEPRECATION")
                            pm.getApplicationInfo(e.pkg, android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS)
                        }
                    }.getOrNull() ?: return@mapNotNull null
                    DebloatRow(e, ai.enabled, e.pkg in ours)
                }
            }
        }
    }

    /** Turns an app off (disable, never uninstall) or back on, through Shizuku. Protected apps are refused. */
    fun setAppEnabled(row: DebloatRow, enable: Boolean) {
        val pkg = row.entry.pkg
        if (!enable && pkg in com.aadil.novaupdater.tools.DebloatList.protected) {
            _message.value = "${row.entry.name} is protected and can't be turned off."
            return
        }
        viewModelScope.launch {
            val cmd = if (enable) "pm enable --user 0 $pkg" else "pm disable-user --user 0 $pkg"
            val r = com.aadil.novaupdater.tools.ShellBridge.run(getApplication(), cmd)
            r.onSuccess {
                val set = (toolPrefs.getStringSet("disabled_by_us", emptySet()) ?: emptySet()).toMutableSet()
                if (enable) set.remove(pkg) else set.add(pkg)
                toolPrefs.edit().putStringSet("disabled_by_us", set).apply()
                com.aadil.novaupdater.tools.TweakLog.add(getApplication(),
                    (if (enable) "Turned on " else "Turned off ") + row.entry.name,
                    if (enable) "pm disable-user --user 0 $pkg" else "pm enable --user 0 $pkg")
                _message.value = if (enable) "${row.entry.name} is back on." else "${row.entry.name} is turned off. You can turn it back on here anytime."
            }.onFailure { _message.value = "Couldn't change ${row.entry.name}: ${it.message}" }
            refreshDebloat()
        }
    }

    /** Turns back on every app the debloater turned off. */
    fun restoreAllDebloated() {
        viewModelScope.launch {
            val set = toolPrefs.getStringSet("disabled_by_us", emptySet()) ?: emptySet()
            set.forEach { com.aadil.novaupdater.tools.ShellBridge.run(getApplication(), "pm enable --user 0 $it") }
            toolPrefs.edit().putStringSet("disabled_by_us", emptySet()).apply()
            _message.value = "Turned ${set.size} apps back on."
            refreshDebloat()
        }
    }

    fun currentDialer(): String? = runCatching {
        getApplication<Application>().getSystemService(android.telecom.TelecomManager::class.java).defaultDialerPackage
    }.getOrNull()

    /** Makes the given phone app the default dialer through Shizuku (undo by picking the other one). */
    fun setDialer(pkg: String) {
        viewModelScope.launch {
            val r = com.aadil.novaupdater.tools.ShellBridge.run(getApplication(), "cmd role add-role-holder --user 0 android.app.role.DIALER $pkg")
            _message.value = r.fold({ "Default phone app changed." }, { "Couldn't change it: ${it.message}" })
        }
    }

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
                learnCompat(check)
                val installed = _apps.value.statuses.firstOrNull { it.app.packageName == check.packageName }?.app
                    ?: _apps.value.untracked.firstOrNull { it.packageName == check.packageName }
                _viaFileManager.value = com.aadil.novaupdater.core.PublicDownloads.needsFileManager(device.isXiaomiFamily, installed)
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
        advanceQueue(QueueState.SKIPPED, "Not installed")
    }

    fun install(check: ApkCheck) {
        if (!INSTALL_ENABLED || !check.canInstall) return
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
        val st = ApkInstaller.state.value
        ApkInstaller.reset()
        if (st is InstallState.Done) {
            if (queue.isEmpty()) scanApps(force = false)
            scanChanges()
        }
        when (st) {
            is InstallState.Done -> advanceQueue(QueueState.DONE, "Installed")
            is InstallState.Failed -> advanceQueue(QueueState.FAILED, st.message)
            else -> advanceQueue(QueueState.SKIPPED, null)
        }
    }

    /** After HyperOS refused an install, hand the same file to File Manager. */
    fun retryWithFileManager(failure: InstallState) {
        if (failure !== ApkInstaller.state.value) return
        val reviewed = (failure as? InstallState.Failed)?.retry ?: return
        installWithFileManager(reviewed)
    }
}
