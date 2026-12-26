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
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HomeRepairService
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SystemSecurityUpdate
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HomeRepairService
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemSecurityUpdate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
    HOME("Overview", Icons.Outlined.Speed, Icons.Rounded.Speed),
    SYSTEM("Updates", Icons.Outlined.SystemSecurityUpdate, Icons.Rounded.SystemSecurityUpdate),
    ALL("Apps", Icons.Outlined.Apps, Icons.Rounded.Apps),
    COMMUNITY("Community", Icons.Outlined.Groups, Icons.Rounded.Groups),
    TOOLS("Tools", Icons.Outlined.HomeRepairService, Icons.Rounded.HomeRepairService),
    SETTINGS("Settings", Icons.Outlined.Settings, Icons.Rounded.Settings),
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
    val appContext = androidx.compose.ui.platform.LocalContext.current
    var showWhatsNew by remember { mutableStateOf(WhatsNew.shouldShow(appContext, com.aadil.novaupdater.BuildConfig.VERSION_NAME)) }
    if (showWhatsNew) FullPage("What's new in ${com.aadil.novaupdater.BuildConfig.VERSION_NAME}", { showWhatsNew = false }) { WhatsNewContent() }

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
                    Tab.COMMUNITY -> CommunityScreen()
                    Tab.TOOLS -> ToolsScreen(vm)
                    Tab.SETTINGS -> SettingsScreen(vm) {
                        expectedPackage = null
                        picker.launch(pickTypes)
                    }
                }
            }
            BottomBar(selected = tab, badge = apps.updates.size) { tab = it }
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
            loadImage = { vm.screenshotBytes(it) },
            onInstallVersion = { r -> vm.installVersion(d.app, r) },
            onLoadMore = { p -> vm.loadAppPage(d.app.packageName, p) },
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
        // A new page for every app, so Update all never shows the previous app's page.
        androidx.compose.runtime.key(dl.pageUrl) { DownloadPage(
            state = dl,
            onDownload = { url, ua, cookies -> vm.onWebDownload(url, ua, cookies) },
            onSkip = { vm.skipQueueItem() },
            onClose = { vm.cancelDownload() },
        ) }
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

/** Turbo Enhancer's own bottom bar: the selected tab gets a filled gradient tile. */
@Composable
private fun BottomBar(selected: Tab, badge: Int, onSelect: (Tab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Nova.Card)
            .navigationBarsPadding()
            .padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        Tab.entries.forEach { t ->
            val on = t == selected
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelect(t) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(width = 64.dp, height = 38.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(width = 52.dp, height = 32.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) Nova.accentGradient else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (on) t.selectedIcon else t.icon, t.label,
                            tint = if (on) Color.White else Nova.TextDim, modifier = Modifier.size(22.dp),
                        )
                    }
                    if (t == Tab.SYSTEM && badge > 0) {
                        // Fixed-size badge inside the tab's bounds, so it never gets cut and doesn't grow with large fonts.
                        val badgeText = if (badge > 99) "99+" else "$badge"
                        val small = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toSp() }
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .height(18.dp)
                                .widthIn(min = 18.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Nova.Red)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(badgeText, color = Color.White, fontSize = small, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    t.label, maxLines = 1, softWrap = false,
                    color = if (on) Nova.Text else Nova.TextDim, fontSize = 11.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}
