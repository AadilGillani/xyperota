package com.aadil.novaupdater.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Difference
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.data.INSTALL_ENABLED
import com.aadil.novaupdater.data.MainViewModel

enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME("Overview", Icons.Outlined.SpaceDashboard, Icons.Rounded.SpaceDashboard),
    SYSTEM("System", Icons.Outlined.SystemUpdateAlt, Icons.Rounded.SystemUpdateAlt),
    ALL("Apps", Icons.Outlined.GridView, Icons.Rounded.GridView),
    CHANGES("Changes", Icons.Outlined.Difference, Icons.Rounded.Difference),
    SETTINGS("Settings", Icons.Outlined.Tune, Icons.Rounded.Tune),
}

@Composable
fun NovaApp(vm: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    val detail by vm.detail.collectAsState()
    val apkCheck by vm.apkCheck.collectAsState()
    val apkCheckReports by vm.apkCheckReports.collectAsState()
    val installState by vm.installState.collectAsState()
    val viaFileManager by vm.viaFileManager.collectAsState()
    val download by vm.download.collectAsState()
    val message by vm.message.collectAsState()
    val apps by vm.apps.collectAsState()
    var expectedPackage by remember { mutableStateOf<String?>(null) }
    var reportFor by remember { mutableStateOf(false) }
    var linkFor by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.inspectApk(uri, expectedPackage)
    }
    val pickTypes = arrayOf("application/vnd.android.package-archive", "application/octet-stream", "application/zip")

    Box(
        Modifier
            .fillMaxSize()
            .background(Nova.background),
    ) {
        Column(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "tab",
                modifier = Modifier
                    .weight(1f)
                    .statusBarsPadding(),
            ) { t ->
                when (t) {
                    Tab.HOME -> HomeScreen(vm, onOpenTab = { tab = it }, onPickFile = {
                        expectedPackage = null
                        picker.launch(pickTypes)
                    })
                    Tab.SYSTEM -> SystemAppsScreen(vm)
                    Tab.ALL -> AllAppsScreen(vm)
                    Tab.CHANGES -> ChangesScreen(vm)
                    Tab.SETTINGS -> SettingsScreen(vm) {
                        expectedPackage = null
                        picker.launch(pickTypes)
                    }
                }
            }
            NavigationBar(containerColor = Nova.Card, tonalElevation = 0.dp) {
                Tab.entries.forEach { t ->
                    val on = t == tab
                    NavigationBarItem(
                        selected = on,
                        onClick = { tab = t },
                        icon = {
                            val badge = if (t == Tab.SYSTEM) apps.updates.size else 0
                            BadgedBox(badge = { if (badge > 0) Badge(containerColor = Nova.Red) { Text("$badge") } }) {
                                Icon(if (on) t.selectedIcon else t.icon, t.label)
                            }
                        },
                        label = { Text(t.label, fontSize = 11.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Nova.Accent,
                            selectedTextColor = Nova.Text,
                            indicatorColor = Nova.Accent.copy(alpha = 0.16f),
                            unselectedIconColor = Nova.TextDim,
                            unselectedTextColor = Nova.TextDim,
                        ),
                    )
                }
            }
        }

        message?.let { m ->
            Snackbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
                containerColor = Nova.CardHigh,
                contentColor = Nova.Text,
                action = { TextButton(onClick = { vm.clearMessage() }) { Text("OK") } },
            ) { Text(m) }
        }
    }

    detail?.let { d ->
        AppDetailSheet(
            d = d,
            reportsEnabled = vm.reportsEnabled,
            apkMirrorUrl = { vm.apkMirrorAppUrl(it) },
            apkMirrorSearchUrl = { vm.apkMirrorSearchUrl(it) },
            onDownloadInstall = { st -> vm.startDownload(st) },
            onPickApk = { pkg ->
                expectedPackage = pkg
                picker.launch(pickTypes)
            },
            onReport = { reportFor = true },
            onLinkApkMirror = { linkFor = true },
            onUnlinkApkMirror = { vm.unlinkApkMirror(d.app) },
            installEnabled = INSTALL_ENABLED,
            onDismiss = { vm.closeDetail() },
        )
        if (linkFor) {
            LinkApkMirrorDialog(
                appLabel = d.app.label,
                onLink = { url ->
                    vm.linkApkMirror(d.app, url)
                    linkFor = false
                },
                onDismiss = { linkFor = false },
            )
        }
        if (reportFor) {
            val version = d.system?.latest?.versionName ?: d.app.versionName
            val code = d.system?.latest?.versionCode ?: d.app.versionCode
            ReportDialog(
                appLabel = d.app.label,
                versionName = version,
                onSend = { kind, msg ->
                    vm.submitReport(d.app, version, code, kind, msg)
                    reportFor = false
                },
                onDismiss = { reportFor = false },
            )
        }
    }

    download?.let { dl ->
        DownloadPage(
            state = dl,
            onDownload = { url, ua, cookies -> vm.onWebDownload(url, ua, cookies) },
            onSkip = { vm.skipQueueItem() },
            onClose = { vm.cancelDownload() },
        )
    }

    apkCheck?.let { c ->
        ApkCheckDialog(
            check = c,
            reports = apkCheckReports,
            viaFileManager = viaFileManager,
            onInstall = {
                vm.closeDetail()
                if (viaFileManager) vm.installWithFileManager(c) else vm.install(c)
            },
            onDismiss = { vm.dismissApkCheck() },
        )
    }

    InstallStateDialog(
        state = installState,
        onFileManager = { vm.retryWithFileManager() },
        onDismiss = { vm.clearInstallState() },
    )
}
