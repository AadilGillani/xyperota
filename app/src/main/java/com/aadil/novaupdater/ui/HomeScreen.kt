package com.aadil.novaupdater.ui

import androidx.compose.ui.res.stringResource
import com.aadil.novaupdater.R

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upcoming
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.RomBuild
import com.aadil.novaupdater.data.INSTALL_ENABLED
import com.aadil.novaupdater.data.MainViewModel

@Composable
fun HomeScreen(vm: MainViewModel, onOpenTab: (Tab) -> Unit, onPickFile: () -> Unit = {}, onOpenTool: (ToolPage) -> Unit = {}) {
    if (Nova.Hyper) HyperHome(vm, onOpenTab, onPickFile, onOpenTool) else ClassicHome(vm, onOpenTab, onPickFile, onOpenTool)
}

/**
 * Overview in the HyperOS style, laid out like HyperOS's own Updater: the version as a large number,
 * the update status under it, one main button, then grouped rows like HyperOS Settings.
 */
@Composable
private fun HyperHome(vm: MainViewModel, onOpenTab: (Tab) -> Unit, onPickFile: () -> Unit, onOpenTool: (ToolPage) -> Unit) {
    val d = vm.device
    val system by vm.system.collectAsState()
    val apps by vm.apps.collectAsState()
    val all by vm.all.collectAsState()
    val changes by vm.changes.collectAsState()
    val life by vm.lifecycle.collectAsState()
    val context = LocalContext.current
    var showBuildCheck by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.loadLifecycle() }
    if (showBuildCheck) BuildCheckDialog(vm) { showBuildCheck = false }
    if (showBackup) BackupChecklist(onClose = { showBackup = false }) { showBackup = false; openSystemUpdater(context) }

    val fw = system.firmware
    val latest = fw?.latestForMyBranch
    val newest = fw?.newestAnywhere
    val updateAvailable = fw?.updateAvailable == true
    val name = d.marketName.takeUnless { it.equals(d.codename, true) || it.isBlank() } ?: fw?.deviceName ?: d.model

    Box(Modifier.fillMaxSize()) {
    // A soft blue glow at the top, like HyperOS's About phone page.
    Box(Modifier.fillMaxWidth().height(380.dp).background(Brush.verticalGradient(listOf(Nova.Accent.copy(alpha = if (Nova.Light) 0.16f else 0.32f), Color.Transparent))))
    LazyColumn(state = androidx.compose.foundation.lazy.rememberLazyListState(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.refreshAll() }) { Icon(Icons.Filled.Refresh, "Refresh everything", tint = Nova.Text) }
            }
        }
        item {
            // Like the top of HyperOS's About phone page, with XyperOTA's own wordmark.
            Column(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Wordmark(44)
                Spacer(Modifier.height(10.dp))
                Text(d.fullVersion.removePrefix("OS").ifEmpty { d.osLabel }, color = Nova.TextDim, fontSize = 14.sp)
            }
        }
        item {
            SettingsGroup {
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenTool(ToolPage.SPECS) }.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(width = 54.dp, height = 72.dp).clip(RoundedCornerShape(12.dp)).background(Nova.CardHigh), contentAlignment = Alignment.Center) {
                        val photo = life?.photo
                        if (photo != null) RemoteImage(photo, { vm.screenshotBytes(it) }, Modifier.fillMaxSize().padding(4.dp), androidx.compose.ui.layout.ContentScale.Fit)
                        else Icon(Icons.Filled.PhoneAndroid, null, tint = Nova.TextFaint, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.device_name), color = Nova.TextDim, fontSize = 13.sp)
                        Text(name, color = Nova.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2)
                        Text("${d.codename} · ${d.model}", color = Nova.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = Nova.TextFaint)
                }
                val storage = remember { storageText() }
                if (storage != null) AboutRow(stringResource(R.string.storage), storage)
                AboutRow("OS version", d.fullVersion.removePrefix("OS").ifEmpty { "Unknown" })
                AboutRow("Android version", listOf(d.androidRelease, d.buildId).filter { it.isNotBlank() }.joinToString(" "))
                AboutRow("Android security update", d.securityPatch.ifEmpty { "Unknown" })
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val (title, sub, color) = when {
                    system.loading -> Triple(stringResource(R.string.checking_updates), "Reading the latest builds for your phone", Nova.Accent)
                    system.error != null -> Triple("Couldn't check", system.error ?: "", Nova.Amber)
                    updateAvailable -> Triple(stringResource(R.string.new_version), "${latest?.osLabel} · ${latest?.raw}", Nova.Accent)
                    latest != null -> Triple(stringResource(R.string.up_to_date), "No newer ${d.romBuild.regionName} stable build yet", Nova.Green)
                    else -> Triple("No matching stable build", "Check All builds for ${d.firmwareCodename} · ${d.romBuild.regionName}", Nova.Amber)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (system.loading) CircularProgressIndicator(color = color, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    else Icon(if (updateAvailable) Icons.Filled.SystemUpdate else Icons.Filled.CheckCircle, null, tint = color, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(title, color = Nova.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
                Text(sub, color = Nova.TextDim, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(top = 2.dp, start = 16.dp, end = 16.dp))
            }
        }
        item {
            if (updateAvailable) {
                GradientButton(stringResource(R.string.open_updater), modifier = Modifier.fillMaxWidth()) { showBackup = true }
                Spacer(Modifier.height(10.dp))
                OutlineButton(stringResource(R.string.check_again), modifier = Modifier.fillMaxWidth()) { vm.checkSystem(force = true) }
            } else {
                GradientButton(if (system.loading) stringResource(R.string.checking) else stringResource(R.string.check_updates), modifier = Modifier.fillMaxWidth(), enabled = !system.loading) { vm.checkSystem(force = true) }
            }
        }

        val romAndroid = d.romBuild.androidVersion
        val running = d.androidRelease.substringBefore('.').toIntOrNull()
        if (romAndroid != null && running != null && romAndroid != running) {
            item {
                Spacer(Modifier.height(12.dp))
                WarningBox("Your build name says Android $romAndroid but the phone runs Android $running. Update checks for your branch may be inaccurate.", Nova.Amber)
            }
        }

        item {
            SectionHeader(stringResource(R.string.system_updates))
            SettingsGroup {
                SettingRow(Icons.Filled.Language, Color(0xFF3482FF), if (d.romBuild.isValid) "Latest for ${d.romBuild.regionName}" else "Latest for your branch",
                    latest?.raw ?: "Not known yet", value = latest?.osLabel?.removePrefix("HyperOS ")?.let { "HyperOS $it" },
                    onClick = { onOpenTool(ToolPage.ROMS) })
                if (newest != null && newest.raw != latest?.raw) {
                    SettingRow(Icons.Filled.Upcoming, Color(0xFF8A5CF6), "Newest anywhere", "${newest.raw} · ${newest.regionName}",
                        value = newest.osLabel, onClick = { onOpenTool(ToolPage.ROMS) })
                }
                SettingRow(Icons.Filled.SystemUpdate, Color(0xFF1DB26B), stringResource(R.string.open_updater), "Backup checklist first, then Xiaomi's updater", onClick = { showBackup = true })
                SettingRow(Icons.Filled.Search, Color(0xFF14A9E0), "Check a build number", "See if a build is newer, older or for another region", onClick = { showBuildCheck = true })
                if (INSTALL_ENABLED) SettingRow(Icons.Filled.FileOpen, Color(0xFF7D8694), stringResource(R.string.install_file), stringResource(R.string.check_file), onClick = onPickFile)
            }
        }

        item { NextUpdateCard(vm) }

        item {
            SectionHeader(stringResource(R.string.your_phone))
            SettingsGroup {
                SettingRow(Icons.Filled.Memory, Color(0xFF3482FF), "Spec sheet", "Display, chip, cameras, battery and more", onClick = { onOpenTool(ToolPage.SPECS) })
                SettingRow(Icons.Filled.Shield, Color(0xFF1DB26B), "Support and end of life", "Security patch ${d.securityPatch}",
                    value = timeLeft(life?.eolDate)?.first, onClick = { onOpenTool(ToolPage.SUPPORT) })
                SettingRow(Icons.Filled.Newspaper, Color(0xFFFF8A00), "News", "New builds for your phone and XyperOTA news", onClick = { onOpenTool(ToolPage.NEWS) })
            }
        }

        item {
            SectionHeader(stringResource(R.string.app_updates))
            SettingsGroup {
                SettingRow(Icons.Filled.Widgets, Color(0xFF3482FF), stringResource(R.string.system_apps), "Xiaomi and Google apps on your phone",
                    value = if (apps.updates.isEmpty()) "Up to date" else "${apps.updates.size} updates", onClick = { onOpenTab(Tab.SYSTEM) })
                SettingRow(Icons.Filled.Apps, Color(0xFF8A5CF6), stringResource(R.string.all_apps), "Apps you installed",
                    value = if (all.updates.isEmpty()) "Up to date" else "${all.updates.size} updates", onClick = { onOpenTab(Tab.ALL) })
                SettingRow(Icons.Filled.History, Color(0xFF7D8694), stringResource(R.string.app_changes), "What each update changed inside the app",
                    value = "${changes.records.size}", onClick = { onOpenTool(ToolPage.CHANGES) })
            }
        }

        item {
            SectionHeader(stringResource(R.string.rom_detail))
            GlassCard {
                InfoRow(stringResource(R.string.build), d.romBuild.raw.ifEmpty { "Unknown" })
                InfoRow(stringResource(R.string.system), d.osLabel)
                InfoRow(stringResource(R.string.branch), if (d.romBuild.isValid) d.romBuild.regionName + if (d.romBuild.isStable) " Stable" else " (beta/special)" else "Unknown")
                InfoRow("Android", "${d.androidRelease} (API ${d.sdkInt})")
                InfoRow(stringResource(R.string.patch), d.securityPatch)
                InfoRow(stringResource(R.string.codename), d.codename)
                if (d.romBuild.deviceCode.isNotEmpty()) InfoRow(stringResource(R.string.device_code), d.romBuild.deviceCode)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "ROM data from MobileOS Updates, a fan-made site. System updates install through Xiaomi's own updater; XyperOTA never flashes anything. " + com.aadil.novaupdater.core.Legal.NOTICE,
                color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
    }
}

/** XyperOTA's wordmark: our own name and colours, not Xiaomi's logotype. */
@Composable
fun Wordmark(sizeSp: Int) {
    val accent = Nova.Accent
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(color = Nova.Text)) { append("Xyper") }
            withStyle(androidx.compose.ui.text.SpanStyle(brush = Brush.linearGradient(listOf(accent, Color(0xFF7FB2FF))))) { append("OTA") }
        },
        fontSize = sizeSp.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, maxLines = 1,
    )
}

/** One label and value line, like HyperOS's About phone page. */
@Composable
private fun AboutRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Nova.Text, fontSize = 16.sp, modifier = Modifier.padding(end = 12.dp))
        Text(value, color = Nova.TextDim, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 2, modifier = Modifier.weight(1f))
        if (onClick != null) Icon(Icons.Filled.ChevronRight, null, tint = Nova.TextFaint)
    }
}

/** Used and total internal storage, like "203.9 GB / 256 GB". */
private fun storageText(): String? = runCatching {
    val st = android.os.StatFs(android.os.Environment.getDataDirectory().path)
    val total = st.totalBytes.toDouble(); val used = total - st.availableBytes
    // Phones sell as 128, 256, 512 GB, so round the total up to that size.
    val sizes = listOf(16, 32, 64, 128, 256, 512, 1024, 2048)
    val totalGb = sizes.firstOrNull { it * 1e9 >= total } ?: (total / 1e9).toInt()
    "%.1f GB / %d GB".format(used / 1e9, totalGb)
}.getOrNull()

/** The version as a large soft-blue number with a glow behind it: XyperOTA's own artwork, not Xiaomi's logo. */
@Composable
private fun VersionArt(number: String) {
    val accent = Nova.Accent
    Box(Modifier.size(width = 240.dp, height = 132.dp), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(200.dp, 132.dp)) {
            drawOval(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.18f), Color.Transparent), center = center, radius = size.width * 0.55f),
            )
        }
        Text(
            number, fontSize = 92.sp, fontWeight = FontWeight.Medium, letterSpacing = (-3).sp, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(
                brush = Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.45f))),
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
            ),
        )
    }
}

/** Overview in XyperOTA's own style. */
@Composable
private fun ClassicHome(vm: MainViewModel, onOpenTab: (Tab) -> Unit, onPickFile: () -> Unit, onOpenTool: (ToolPage) -> Unit) {
    val d = vm.device
    val system by vm.system.collectAsState()
    val apps by vm.apps.collectAsState()
    val all by vm.all.collectAsState()
    val changes by vm.changes.collectAsState()
    val context = LocalContext.current
    var showBranches by remember { mutableStateOf(false) }
    var showBuildCheck by remember { mutableStateOf(false) }
    var showRoms by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    val life by vm.lifecycle.collectAsState()
    LaunchedEffect(Unit) { vm.loadLifecycle() }
    if (showBuildCheck) BuildCheckDialog(vm) { showBuildCheck = false }
    if (showRoms) FullPage(stringResource(R.string.system_updates), { showRoms = false }) { RomBrowser(vm) }
    if (showBackup) BackupChecklist(onClose = { showBackup = false }) { showBackup = false; openSystemUpdater(context) }

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 32.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                LogoMark(40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("XyperOTA", color = Nova.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(com.aadil.novaupdater.core.Legal.TAGLINE, color = Nova.TextDim, fontSize = 13.sp)
                }
                IconButton(onClick = { vm.refreshAll() }) {
                    Icon(Icons.Filled.Refresh, "Refresh everything", tint = Nova.Text)
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // Device card: a version ring instead of a phone picture.
        item {
            GlassCard(brush = Nova.heroGradient) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("THIS PHONE", color = Nova.TextDim, fontSize = 11.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        val name = d.marketName.takeUnless { it.equals(d.codename, true) || it.isBlank() }
                            ?: system.firmware?.deviceName ?: d.model
                        Text(name, color = Nova.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                        Text("${d.codename}  ·  ${d.model}", color = Nova.TextDim, fontSize = 13.sp, fontFamily = Nova.Mono, maxLines = 1)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusChip("Android ${d.androidRelease}", Nova.Green)
                            if (d.romBuild.isValid) StatusChip(d.romBuild.regionName, Nova.Accent2)
                        }
                    }
                    ScanRing(92.dp, active = system.loading) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                d.osLabel.substringAfterLast(' ').ifEmpty { "?" },
                                color = Nova.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            )
                            Text(d.osLabel.substringBeforeLast(' '), color = Nova.TextDim, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        // System update card
        item {
            Spacer(Modifier.height(14.dp))
            SystemUpdateCard(
                loading = system.loading,
                current = d.romBuild,
                latest = system.firmware?.latestForMyBranch,
                newest = system.firmware?.newestAnywhere,
                updateAvailable = system.firmware?.updateAvailable == true,
                error = system.error,
            )
            Spacer(Modifier.height(14.dp))
            GradientButton(
                stringResource(R.string.check_system),
                icon = Icons.Filled.Refresh,
                modifier = Modifier.fillMaxWidth(),
                enabled = !system.loading,
            ) { vm.checkSystem(force = true) }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction(Modifier.weight(1f), Icons.Filled.SystemUpdate, stringResource(R.string.system_updater)) { showBackup = true }
                QuickAction(Modifier.weight(1f), Icons.Filled.Search, stringResource(R.string.check_build)) { showBuildCheck = true }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction(Modifier.weight(1f), Icons.Filled.Language, "All builds") { showRoms = true }
                if (INSTALL_ENABLED) {
                    QuickAction(Modifier.weight(1f), Icons.Filled.FileOpen, "Install a file", onClick = onPickFile)
                } else {
                    QuickAction(Modifier.weight(1f), Icons.Filled.Widgets, stringResource(R.string.system_apps)) { onOpenTab(Tab.SYSTEM) }
                }
            }
        }

        // Android base mismatch: update checks can be wrong when the build's Android letter
        // doesn't match the Android version the phone runs.
        val romAndroid = d.romBuild.androidVersion
        val running = d.androidRelease.substringBefore('.').toIntOrNull()
        if (romAndroid != null && running != null && romAndroid != running) {
            item {
                Spacer(Modifier.height(12.dp))
                WarningBox(
                    "Your build name says Android $romAndroid but the phone runs Android $running. " +
                        "Update checks for your branch may be inaccurate.",
                    Nova.Amber,
                )
            }
        }

        // Support and end of life
        item {
            SectionHeader("Support", color = Nova.Accent2)
            SupportCard(life?.eolDate, life?.isAer, d.securityPatch)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAction(Modifier.weight(1f), Icons.Filled.PhoneAndroid, "Spec sheet") { onOpenTool(ToolPage.SPECS) }
                QuickAction(Modifier.weight(1f), Icons.Filled.Newspaper, "News") { onOpenTool(ToolPage.NEWS) }
            }
        }

        // Estimates for the next update, patch and HyperOS version
        item { NextUpdateCard(vm) }

        // Quick stats
        item {
            SectionHeader(stringResource(R.string.updates))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    Modifier.weight(1f), Icons.Filled.Widgets, stringResource(R.string.system_apps),
                    "${apps.updates.size}", "updates", Nova.Accent,
                ) { onOpenTab(Tab.SYSTEM) }
                StatTile(
                    Modifier.weight(1f), Icons.Filled.Apps, stringResource(R.string.all_apps),
                    "${all.updates.size}", "updates", Nova.Accent2,
                ) { onOpenTab(Tab.ALL) }
                StatTile(
                    Modifier.weight(1f), Icons.Filled.History, stringResource(R.string.app_changes),
                    "${changes.records.size}", "recorded", Nova.Green,
                ) { onOpenTool(ToolPage.CHANGES) }
            }
        }

        // ROM details
        item {
            SectionHeader(stringResource(R.string.rom_detail))
            GlassCard {
                InfoRow(stringResource(R.string.build), d.romBuild.raw.ifEmpty { "Unknown" })
                InfoRow(stringResource(R.string.system), d.osLabel)
                InfoRow(stringResource(R.string.branch), if (d.romBuild.isValid) d.romBuild.regionName + if (d.romBuild.isStable) " Stable" else " (beta/special)" else "Unknown")
                InfoRow("Android", "${d.androidRelease} (API ${d.sdkInt})")
                InfoRow(stringResource(R.string.patch), d.securityPatch)
                InfoRow(stringResource(R.string.codename), d.codename)
                if (d.romBuild.deviceCode.isNotEmpty()) InfoRow(stringResource(R.string.device_code), d.romBuild.deviceCode)
                InfoRow("Manufacturer", d.manufacturer)
            }
        }

        // All branches
        val builds = system.firmware?.builds.orEmpty()
        if (builds.isNotEmpty()) {
            item {
                SectionHeader("All builds for ${d.codename}", builds.size, Nova.Cyan)
                GlassCard(onClick = { showBranches = !showBranches }) {
                    val shown = if (showBranches) builds else builds.take(4)
                    shown.forEach { b ->
                        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(b.raw, color = Nova.Text, fontFamily = Nova.Mono, fontSize = 13.sp)
                                Text(
                                    "${b.osLabel} · ${b.regionName}" + (b.androidVersion?.let { " · Android $it" } ?: "") +
                                        if (!b.isStable) " · beta" else "",
                                    color = Nova.TextDim, fontSize = 12.sp,
                                )
                            }
                            if (b.raw == d.romBuild.raw) StatusChip("Installed", Nova.Green)
                        }
                    }
                    if (builds.size > 4) {
                        Text(
                            if (showBranches) "Show less" else "Show all ${builds.size}",
                            color = Nova.Accent, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(14.dp))
            Text(
                "ROM data from MobileOS Updates, a fan-made site. System updates install through Xiaomi's own updater; XyperOTA never flashes anything. " + com.aadil.novaupdater.core.Legal.NOTICE,
                color = Nova.TextFaint, fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun SystemUpdateCard(
    loading: Boolean,
    current: RomBuild,
    latest: RomBuild?,
    newest: RomBuild?,
    updateAvailable: Boolean,
    error: String?,
) {
    val (title, subtitle, color) = when {
        loading -> Triple("Checking for updates…", "Reading the latest builds for your phone", Nova.Accent)
        error != null -> Triple("Couldn't check", error, Nova.Amber)
        updateAvailable -> Triple("System update available", "${latest?.raw} for your ${current.regionName} branch", Nova.Accent)
        latest != null -> Triple("Your system is up to date", "No newer ${current.regionName} stable build yet", Nova.Green)
        else -> Triple("No matching stable build", "Check the device and region in All builds", Nova.Amber)
    }
    GlassCard(brush = if (updateAvailable) Nova.heroGradient else if (error == null && !loading) Nova.greenGradient else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(color),
                contentAlignment = Alignment.Center,
            ) {
                if (loading) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(26.dp))
                } else {
                    Icon(
                        if (updateAvailable) Icons.Filled.SystemUpdate else Icons.Filled.CheckCircle,
                        null, tint = Color.White, modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, color = Nova.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Nova.TextDim, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        Timeline(
            listOf(
                Triple("Current", current.osLabel, current.numbers.joinToString(".").ifEmpty { "?" }),
                Triple("Latest here", latest?.osLabel ?: "–", latest?.numbers?.joinToString(".") ?: "–"),
                Triple("Newest seen", newest?.osLabel ?: "–", newest?.regionName ?: "–"),
            ),
            color,
        )
    }
}

@Composable
private fun Timeline(points: List<Triple<String, String, String>>, color: Color) {
    Row(Modifier.fillMaxWidth()) {
        points.forEachIndexed { i, p ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(3.dp)
                            .background(if (i == 0) Color.Transparent else color.copy(alpha = 0.6f)),
                    )
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(color),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.CheckCircle, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(3.dp)
                            .background(if (i == points.lastIndex) Color.Transparent else color.copy(alpha = 0.6f)),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(p.first, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(p.second, color = Nova.TextDim, fontSize = 12.sp)
                Text(p.third, color = Nova.TextFaint, fontSize = 11.sp, fontFamily = Nova.Mono)
            }
        }
    }
}

/** Icon on top, label underneath (up to two lines), so long labels and large font sizes still fit. */
@Composable
private fun QuickAction(modifier: Modifier, icon: ImageVector, label: String, onClick: () -> Unit) {
    GlassCard(modifier = modifier, padding = PaddingValues(14.dp), onClick = onClick) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Nova.Accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = Nova.Accent, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.height(10.dp))
        Text(
            label, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp,
        )
    }
}

/** The app's mark: a rounded square with a soft gradient and a lightning arrow. */
@Composable
fun LogoMark(size: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Brush.linearGradient(listOf(Nova.Accent, Nova.Accent2))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Bolt, null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
    }
}

@Composable
private fun StatTile(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    value: String,
    unit: String,
    color: Color,
    onClick: () -> Unit,
) {
    GlassCard(modifier = modifier, padding = PaddingValues(14.dp), onClick = onClick) {
        Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(10.dp))
        Text(value, color = Nova.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(unit, color = Nova.TextDim, fontSize = 12.sp)
        Text(title, color = Nova.TextFaint, fontSize = 12.sp)
    }
}

fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun openSystemUpdater(context: Context) {
    val pm = context.packageManager
    val intent = pm.getLaunchIntentForPackage("com.android.updater")
        ?: Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
