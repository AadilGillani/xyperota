package com.aadil.novaupdater.ui

import androidx.compose.ui.res.stringResource
import com.aadil.novaupdater.R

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
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HomeRepairService
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.SystemSecurityUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HomeRepairService
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.SystemSecurityUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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

/** Tabs shown: Community stays hidden until its server is set up. */
fun visibleTabs(): List<Tab> = Tab.entries.filter { it != Tab.COMMUNITY || com.aadil.novaupdater.community.Supa.configured }

enum class Tab(val labelRes: Int, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME(R.string.overview, Icons.Outlined.SpaceDashboard, Icons.Rounded.SpaceDashboard),
    SYSTEM(R.string.updates, Icons.Outlined.SystemUpdateAlt, Icons.Rounded.SystemUpdateAlt),
    ALL(R.string.apps, Icons.Outlined.Widgets, Icons.Rounded.Widgets),
    COMMUNITY(R.string.community, Icons.Outlined.Groups, Icons.Rounded.Groups),
    TOOLS(R.string.tools, Icons.Outlined.Construction, Icons.Rounded.Construction),
    SETTINGS(R.string.settings, Icons.Outlined.Tune, Icons.Rounded.Tune),
}

@Composable
fun NovaApp(vm: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    // A tool page opens over the current tab, so the list underneath keeps its scroll position.
    var toolPage by rememberSaveable { mutableStateOf<ToolPage?>(null) }
    // Each tab keeps its own saved state (scroll position, search text) while you visit other tabs.
    val tabStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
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
    // First launch: the legal notice, once.
    val notices = remember { appContext.getSharedPreferences("nova_settings", android.content.Context.MODE_PRIVATE) }
    var showNotice by remember { mutableStateOf(!notices.getBoolean("notice_seen", false)) }
    if (showNotice) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            containerColor = Nova.Card,
            title = { Text("Welcome to XyperOTA", color = Nova.Text) },
            text = {
                Text("A free, ad-free app and ROM update checker " + com.aadil.novaupdater.core.Legal.TAGLINE + ".\n\n" +
                    com.aadil.novaupdater.core.Legal.NOTICE, color = Nova.TextDim, modifier = Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = {
                TextButton(onClick = { notices.edit().putBoolean("notice_seen", true).apply(); showNotice = false }) { Text(stringResource(R.string.continue_action)) }
            },
        )
    }
    var showWhatsNew by remember { mutableStateOf(WhatsNew.shouldShow(appContext, com.aadil.novaupdater.BuildConfig.VERSION_NAME)) }
    if (showWhatsNew && !showNotice) FullPage("What's new in ${com.aadil.novaupdater.BuildConfig.VERSION_NAME}", { showWhatsNew = false }) { WhatsNewContent() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.inspectApk(uri, expectedPackage)
    }
    val pickTypes = arrayOf("application/vnd.android.package-archive", "application/octet-stream", "application/zip")

    Box(
        Modifier
            .fillMaxSize()
            .background(Nova.background),
    ) {
        val config = androidx.compose.ui.platform.LocalConfiguration.current
        val simpleMenu = roomyText() || config.screenHeightDp < 490
        val wide = config.screenWidthDp >= 600 && !simpleMenu
        Row(Modifier.fillMaxSize()) {
        if (wide) SideRail(selected = tab, badge = apps.updates.size) { tab = it }
        Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "tab",
                modifier = Modifier
                    .weight(1f)
                    .then(if (wide) Modifier.widthIn(max = 840.dp) else Modifier)
                    .statusBarsPadding(),
            ) { t ->
                tabStates.SaveableStateProvider(t.name) {
                when (t) {
                    Tab.HOME -> HomeScreen(vm, onOpenTab = { tab = it }, onPickFile = {
                        expectedPackage = null
                        picker.launch(pickTypes)
                    }, onOpenTool = { toolPage = it })
                    Tab.SYSTEM -> SystemAppsScreen(vm)
                    Tab.ALL -> AllAppsScreen(vm)
                    Tab.COMMUNITY -> CommunityScreen()
                    Tab.TOOLS -> ToolsScreen(vm) { toolPage = it }
                    Tab.SETTINGS -> SettingsScreen(vm) {
                        expectedPackage = null
                        picker.launch(pickTypes)
                    }
                }
                }
            }
            if (simpleMenu) ReadableNav(tab, apps.updates.size) { tab = it }
            else if (!wide) BottomBar(selected = tab, badge = apps.updates.size) { tab = it }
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

    toolPage?.let { p -> ToolHost(vm, p) { toolPage = null } }

    // Launch intro, once per launch, if it's switched on in Settings.
    var showIntro by rememberSaveable { mutableStateOf(notices.getBoolean("launch_intro", true) && notices.getBoolean("notice_seen", false)) }
    if (showIntro) LaunchIntro { showIntro = false }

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
            onUnsupported = { vm.onWebDownloadUnsupported() },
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

    val displayedInstall = installState
    InstallStateDialog(
        state = displayedInstall,
        onFileManager = { vm.retryWithFileManager(displayedInstall) },
        onDismiss = { vm.clearInstallState() },
    )
}

/** XyperOTA's own bottom bar: the selected tab gets a filled gradient tile. */
@Composable
private fun BottomBar(selected: Tab, badge: Int, onSelect: (Tab) -> Unit) {
    val hyper = Nova.Hyper
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (hyper) Nova.BgTop else Nova.Card)
            .navigationBarsPadding()
            .padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        visibleTabs().forEach { t ->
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
                            .background(if (on && !hyper) Nova.accentGradient else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (on) t.selectedIcon else t.icon, stringResource(t.labelRes),
                            tint = if (on) (if (hyper) Nova.Accent else Nova.OnAccent) else Nova.TextDim, modifier = Modifier.size(if (hyper) 25.dp else 22.dp),
                        )
                    }
                    if (t == Tab.SYSTEM && badge > 0) {
                        // Fixed-size badge inside the tab's bounds, so it never gets cut and doesn't grow with large fonts.
                        val badgeText = if (badge > 99) "99+" else "$badge"
                        val small = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toSp() }
                        Box(
                            Modifier
                                .align(Alignment.Center)
                                .offset(x = 13.dp, y = (-11).dp)
                                .height(18.dp)
                                .widthIn(min = 18.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Nova.Red)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(badgeText, color = Color.White, fontSize = small, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                style = androidx.compose.ui.text.TextStyle(
                                    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                                    lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                                        androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                                        androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                                    ),
                                ))
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(t.labelRes), maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    color = if (on) (if (hyper) Nova.Accent else Nova.Text) else Nova.TextDim, fontSize = 11.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}


/** Navigation on tablets, unfolded foldables and landscape: a rail on the left instead of the bottom bar. */
@Composable
private fun SideRail(selected: Tab, badge: Int, onSelect: (Tab) -> Unit) {
    val hyper = Nova.Hyper
    Column(
        Modifier
            .fillMaxHeight()
            .width(88.dp)
            .background(Nova.Card)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        visibleTabs().forEach { t ->
            val on = t == selected
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).clickable { onSelect(t) }.padding(vertical = 6.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(width = 56.dp, height = 32.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (on) (if (hyper) Brush.linearGradient(listOf(Nova.Accent.copy(alpha = 0.14f), Nova.Accent.copy(alpha = 0.14f))) else Nova.accentGradient) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))),
                        contentAlignment = Alignment.Center,
                    ) { Icon(if (on) t.selectedIcon else t.icon, stringResource(t.labelRes), tint = if (on) (if (hyper) Nova.Accent else Nova.OnAccent) else Nova.TextDim, modifier = Modifier.size(22.dp)) }
                    if (t == Tab.SYSTEM && badge > 0) {
                        Box(
                            Modifier.align(Alignment.Center).offset(x = 16.dp, y = (-12).dp).size(18.dp).clip(RoundedCornerShape(9.dp)).background(Nova.Red),
                            contentAlignment = Alignment.Center,
                        ) { Text(if (badge > 99) "99+" else "$badge", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    }
                }
                Text(stringResource(t.labelRes), maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = if (on) (if (hyper) Nova.Accent else Nova.Text) else Nova.TextDim, fontSize = 11.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
