package com.aadil.novaupdater.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Source
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.ChangeRecord
import com.aadil.novaupdater.data.Channel
import com.aadil.novaupdater.data.INSTALL_ENABLED
import com.aadil.novaupdater.data.InstallerChoice
import com.aadil.novaupdater.data.MainViewModel
import java.text.DateFormat
import java.util.Date

// ---------------------------------------------------------------- Changes

@Composable
fun ChangesScreen(vm: MainViewModel) {
    val s by vm.changes.collectAsState()
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 32.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) { ScreenHeader("Changes", "What each app update changed inside the app") }
                ScanRing(56.dp, active = s.scanning) {
                    Icon(Icons.Filled.History, null, tint = Nova.Text, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            if (s.scanning) Text(s.progressLabel, color = Nova.TextDim, fontSize = 13.sp)
            OutlineButton("Scan for changes now", Modifier.fillMaxWidth(), Icons.Filled.Refresh) { vm.scanChanges() }
            if (!s.scanning && s.records.isEmpty()) {
                Spacer(Modifier.height(14.dp))
                GlassCard {
                    Text(
                        if (s.firstRun) "Turbo Enhancer just took a snapshot of every app." else "No app changes recorded yet.",
                        color = Nova.Text, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "From now on, whenever an app updates, open Turbo Enhancer and it will list the activities, services, " +
                            "receivers, permissions, trackers and libraries that were added or removed.",
                        color = Nova.TextDim, fontSize = 13.sp,
                    )
                }
            }
        }
        items(s.records, key = { "${it.time}_${it.packageName}" }) { r -> ChangeCard(r) }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChangeCard(r: ChangeRecord) {
    var open by remember { mutableStateOf(false) }
    GlassCard(
        modifier = Modifier.padding(vertical = 5.dp),
        padding = PaddingValues(14.dp),
        onClick = { open = !open },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(r.packageName, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.label, color = Nova.Text, fontWeight = FontWeight.Bold)
                VersionLine(r.diff.from, r.diff.to)
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.time)),
                    color = Nova.TextFaint, fontSize = 11.sp,
                )
            }
        }
        if (r.diff.isEmpty) {
            Text("No component, permission or tracker changes.", color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        } else {
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                r.diff.sections.forEach { s ->
                    StatusChip(
                        "${s.title} +${s.added.size} −${s.removed.size}",
                        if (s.title == "Trackers" && s.added.isNotEmpty()) Nova.Amber else Nova.Accent,
                    )
                }
            }
            if (open) {
                Spacer(Modifier.height(8.dp))
                DiffView(r.diff)
            }
        }
    }
}

// ---------------------------------------------------------------- Settings

@Composable
fun SettingsScreen(vm: MainViewModel, onPickAnyApk: () -> Unit) {
    val theme by vm.theme.collectAsState()
    val accent by vm.accent.collectAsState()
    val apps by vm.apps.collectAsState()
    val all by vm.all.collectAsState()
    val context = LocalContext.current
    val canInstall = INSTALL_ENABLED && context.packageManager.canRequestPackageInstalls()
    var showWhatsNew by remember { mutableStateOf(false) }
    if (showWhatsNew) FullPage("What's new", { showWhatsNew = false }) { WhatsNewContent() }
    // Easter egg: tap the version row 7 times to unlock developer settings.
    var devUnlocked by remember { mutableStateOf(com.aadil.novaupdater.tools.DevMode.unlocked(context)) }
    var taps by remember { mutableStateOf(0) }
    var showDev by remember { mutableStateOf(false) }
    if (showDev) FullPage("Developer settings", { showDev = false }) { DeveloperPage(vm) { devUnlocked = false; showDev = false } }

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 32.dp)) {
        item {
            ScreenHeader("Settings", "Make Turbo Enhancer yours")

            GroupTitle("Appearance")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeMode.entries.forEach { m ->
                    val disabled = m == ThemeMode.MATERIAL_YOU && Build.VERSION.SDK_INT < 31
                    ThemePreview(Modifier.weight(1f), m, selected = theme == m, enabled = !disabled) { vm.setTheme(m) }
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingsGroup {
                Column(Modifier.padding(16.dp)) {
                    Text("Accent colour", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (theme == ThemeMode.MATERIAL_YOU) "Material You uses your wallpaper's colours" else accent.label,
                        color = Nova.TextDim, fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Accent.entries.forEach { a ->
                            val on = a == accent
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(a.primary, a.secondary)))
                                    .then(if (on) Modifier.border(3.dp, Nova.Text, CircleShape) else Modifier)
                                    .alpha(if (theme == ThemeMode.MATERIAL_YOU) 0.35f else 1f)
                                    .clickable(enabled = theme != ThemeMode.MATERIAL_YOU) { vm.setAccent(a) },
                                contentAlignment = Alignment.Center,
                            ) { if (on) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }

            GroupTitle("Updates")
            SettingsGroup {
                SettingRow(Icons.Rounded.Public, Nova.Accent, "Builds from", "Global is safest. China builds may only have English and Chinese.") {
                    SegmentedToggle(Channel.entries, apps.channel, { it.label }) { vm.setChannel(it) }
                }
                ThinDivider()
                SettingRow(Icons.Rounded.Science, Nova.Accent2, "Beta versions", "Show beta releases in Apps") {
                    Switch(all.includeBetas, { vm.setIncludeBetas(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Nova.Accent))
                }
                ThinDivider()
                SettingRow(Icons.Rounded.PhoneAndroid, Nova.Cyan, "System apps in Apps", "Also list preinstalled apps there") {
                    Switch(all.includeSystem, { vm.setIncludeSystemInAll(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Nova.Accent))
                }
            }

            GroupTitle("Installing")
            SettingsGroup {
                if (INSTALL_ENABLED) {
                    SettingRow(
                        if (canInstall) Icons.Rounded.VerifiedUser else Icons.Rounded.Security,
                        if (canInstall) Nova.Green else Nova.Amber,
                        if (canInstall) "Allowed to install updates" else "Allow installing updates",
                        if (canInstall) "Android asks you to confirm each one" else "Tap to open the setting",
                        onClick = if (canInstall) null else {
                            {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                            Uri.parse("package:" + context.packageName),
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            }
                        },
                    )
                    ThinDivider()
                    SettingRow(Icons.Rounded.FolderOpen, Nova.Accent, "HyperOS system apps", "Install through Xiaomi's File Manager, the way HyperOS allows")
                    ThinDivider()
                    SettingRow(Icons.Rounded.FileOpen, Nova.Accent2, "Install an APK file", "Check a file and see what changes first", onClick = onPickAnyApk)
                } else {
                    SettingRow(Icons.Rounded.Info, Nova.TextDim, "Installing isn't part of this edition", "Download pages open in your browser")
                }
            }

            GroupTitle("Storage")
            SettingsGroup {
                SettingRow(Icons.Rounded.CleaningServices, Nova.Cyan, "Clear saved pages", "Forces fresh checks next time", onClick = { vm.clearCache() })
            }

            GroupTitle("Help")
            SettingsGroup {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val crash = remember { com.aadil.novaupdater.core.CrashLog.read(ctx) }
                SettingRow(
                    Icons.Rounded.Info, if (crash != null) Nova.Amber else Nova.TextDim, "Share crash report",
                    if (crash != null) "The app closed unexpectedly before. Tap to share the details." else "No crash recorded",
                    onClick = { if (!com.aadil.novaupdater.core.CrashLog.share(ctx)) vm.toast("No crash recorded.") },
                )
            }

            GroupTitle("Community")
            SettingsGroup {
                SettingRow(
                    Icons.Rounded.Forum, Nova.Amber, "Problem reports",
                    if (vm.reportsEnabled) "On: see and share reports about updates" else "Not switched on in this build yet",
                )
            }

            GroupTitle("App updates")
            AppUpdateCard(vm, INSTALL_ENABLED)

            GroupTitle("About")
            SettingsGroup {
                SettingRow(Icons.Rounded.Bolt, Nova.Accent, "Turbo Enhancer ${com.aadil.novaupdater.BuildConfig.VERSION_NAME}", "Free and ad-free, for HyperOS & MIUI phones",
                    onClick = {
                        if (devUnlocked) { showDev = true } else {
                            taps++
                            when {
                                taps >= 7 -> { com.aadil.novaupdater.tools.DevMode.setUnlocked(context, true); devUnlocked = true; showDev = true; vm.toast("Developer settings unlocked.") }
                                taps >= 4 -> vm.toast("${7 - taps} more…")
                            }
                        }
                    })
                if (devUnlocked) {
                    ThinDivider()
                    SettingRow(Icons.Rounded.Science, Nova.Amber, "Developer settings", "Testing tools and pre-release switches", onClick = { showDev = true })
                }
                ThinDivider()
                SettingRow(Icons.Rounded.Info, Nova.Accent, "What's new", "What changed in each version", onClick = { showWhatsNew = true })
                ThinDivider()
                SettingRow(Icons.Rounded.Source, Nova.TextDim, "Data sources", "MobileOS Updates (fan-made site) and APKMirror's public feeds")
            }
            Text(
                "Not affiliated with or endorsed by Xiaomi. Xiaomi, HyperOS and MIUI are trademarks of Xiaomi Corporation.",
                color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp, start = 4.dp),
            )
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text.uppercase(), color = Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp,
        modifier = Modifier.padding(start = 6.dp, top = 22.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    GlassCard(padding = PaddingValues(0.dp), content = content)
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = Nova.TextDim, fontSize = 12.sp)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        } else if (onClick != null) {
            Icon(Icons.Rounded.ChevronRight, null, tint = Nova.TextFaint)
        }
    }
}

/** A small preview of each theme, so you can see it before picking. */
@Composable
private fun ThemePreview(modifier: Modifier, mode: ThemeMode, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val (bg, card, accentColor) = when (mode) {
        ThemeMode.NOVA -> Triple(NovaDarkPalette.bgBottom, NovaDarkPalette.cardHigh, NovaDarkPalette.accent)
        ThemeMode.AMOLED -> Triple(Color.Black, AmoledPalette.cardHigh, NovaDarkPalette.accent)
        ThemeMode.MATERIAL_YOU -> Triple(Color(0xFF1E1B24), Color(0xFF3A3346), Color(0xFFD0BCFF))
    }
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .border(if (selected) 2.dp else 1.dp, if (selected) Nova.Accent else Nova.Stroke, RoundedCornerShape(20.dp))
            .background(Nova.Card)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(10.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(70.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(bg)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.fillMaxWidth(0.7f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(card))
            Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(6.dp)).background(card))
            Box(Modifier.fillMaxWidth(0.45f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(accentColor))
        }
        Spacer(Modifier.height(8.dp))
        Text(mode.label, color = Nova.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
