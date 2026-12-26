package com.aadil.novaupdater.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.data.INSTALL_ENABLED
import com.aadil.novaupdater.data.InstallerChoice
import com.aadil.novaupdater.data.MainViewModel

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    SYSTEM("System", Icons.Filled.Widgets),
    ALL("All apps", Icons.Filled.Apps),
    CHANGES("Changes", Icons.Filled.History),
    SETTINGS("Settings", Icons.Filled.Settings),
}

@Composable
fun NovaApp(vm: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    val detail by vm.detail.collectAsState()
    val apkCheck by vm.apkCheck.collectAsState()
    val apkCheckReports by vm.apkCheckReports.collectAsState()
    val installState by vm.installState.collectAsState()
    val installer by vm.installer.collectAsState()
    val message by vm.message.collectAsState()
    val apps by vm.apps.collectAsState()
    var expectedPackage by remember { mutableStateOf<String?>(null) }
    var reportFor by remember { mutableStateOf(false) }
    var linkFor by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.inspectApk(uri, expectedPackage)
    }
    val pickTypes = arrayOf(
        "application/vnd.android.package-archive",
        "application/octet-stream",
        "application/zip",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Nova.background),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "tab",
                modifier = Modifier.weight(1f),
            ) { t ->
                when (t) {
                    Tab.HOME -> HomeScreen(vm) { tab = it }
                    Tab.SYSTEM -> SystemAppsScreen(vm)
                    Tab.ALL -> AllAppsScreen(vm)
                    Tab.CHANGES -> ChangesScreen(vm)
                    Tab.SETTINGS -> SettingsScreen(vm) {
                        expectedPackage = null
                        picker.launch(pickTypes)
                    }
                }
            }
        }

        BottomBar(
            selected = tab,
            badge = apps.updates.size,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) { tab = it }

        message?.let { m ->
            Snackbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 96.dp),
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

    apkCheck?.let { c ->
        ApkCheckDialog(
            check = c,
            reports = apkCheckReports,
            installerLabel = if (installer == InstallerChoice.ROOT) "Root" else "Android package installer",
            onInstall = {
                vm.closeDetail()
                vm.install(c)
            },
            onDismiss = { vm.dismissApkCheck() },
        )
    }

    InstallStateDialog(installState) { vm.clearInstallState() }
}

@Composable
private fun BottomBar(selected: Tab, badge: Int, modifier: Modifier, onSelect: (Tab) -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(Nova.Card.copy(alpha = 0.96f))
            .border(1.dp, Nova.Stroke, RoundedCornerShape(30.dp))
            .padding(vertical = 8.dp),
    ) {
        Tab.entries.forEach { t ->
            val on = t == selected
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onSelect(t) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (on) Nova.Accent.copy(alpha = 0.18f) else Color.Transparent)
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    ) {
                        Icon(t.icon, t.label, tint = if (on) Nova.Accent else Nova.TextDim, modifier = Modifier.size(24.dp))
                    }
                    if (t == Tab.SYSTEM && badge > 0) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Nova.Red),
                            contentAlignment = Alignment.Center,
                        ) { Text("$badge", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    t.label,
                    color = if (on) Nova.Text else Nova.TextDim,
                    fontSize = 11.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}
