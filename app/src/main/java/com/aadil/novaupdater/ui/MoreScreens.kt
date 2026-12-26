package com.aadil.novaupdater.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.border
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
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 120.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Changes", color = Nova.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text("What each app update changed inside the app", color = Nova.TextDim, fontSize = 14.sp)
                }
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
                        if (s.firstRun) "Nova Updater just took a snapshot of every app." else "No app changes recorded yet.",
                        color = Nova.Text, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "From now on, whenever an app updates, open Nova Updater and it will list the activities, services, " +
                            "receivers, permissions, trackers and libraries that were added or removed.",
                        color = Nova.TextDim, fontSize = 13.sp,
                    )
                }
            }
        }
        items(s.records, key = { "${it.time}_${it.packageName}" }) { r -> ChangeCard(r) }
    }
}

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
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                r.diff.sections.take(3).forEach { s ->
                    StatusChip("${s.title} +${s.added.size}/−${s.removed.size}", if (s.title == "Trackers" && s.added.isNotEmpty()) Nova.Amber else Nova.Accent)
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
    val installer by vm.installer.collectAsState()
    val apps by vm.apps.collectAsState()
    val all by vm.all.collectAsState()
    val context = LocalContext.current
    val canInstall = context.packageManager.canRequestPackageInstalls()

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 120.dp)) {
        item {
            Text("Settings", color = Nova.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            SectionHeader("Theme")
            ThemeMode.entries.forEach { m ->
                val disabled = m == ThemeMode.MATERIAL_YOU && Build.VERSION.SDK_INT < 31
                ChoiceCard(m.label, if (disabled) "Needs Android 12 or newer" else m.description, theme == m) {
                    if (!disabled) vm.setTheme(m)
                }
            }

            SectionHeader("System app region")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Show updates from", color = Nova.Text, modifier = Modifier.weight(1f))
                SegmentedToggle(Channel.entries, apps.channel, { it.label }) { vm.setChannel(it) }
            }
            Text(
                "China builds often arrive first but may only include English and Chinese. Global is the safe choice.",
                color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
            )

            SectionHeader("Installer")
            ChoiceCard(InstallerChoice.SYSTEM.label, InstallerChoice.SYSTEM.description, installer == InstallerChoice.SYSTEM) {
                vm.setInstaller(InstallerChoice.SYSTEM)
            }
            if (vm.suPresent) {
                ChoiceCard(InstallerChoice.ROOT.label, InstallerChoice.ROOT.description, installer == InstallerChoice.ROOT) {
                    vm.setInstaller(InstallerChoice.ROOT)
                }
            } else {
                Text("Root and Shizuku installers are planned for later versions.", color = Nova.TextFaint, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (canInstall) Icons.Filled.CheckCircle else Icons.Filled.Security, null,
                        tint = if (canInstall) Nova.Green else Nova.Amber,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (canInstall) "Allowed to install updates" else "Allow Nova Updater to install apps",
                        color = Nova.Text, modifier = Modifier.weight(1f),
                    )
                }
                if (!canInstall) {
                    Spacer(Modifier.height(10.dp))
                    OutlineButton("Open setting", Modifier.fillMaxWidth()) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + context.packageName),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                }
            }
            if (INSTALL_ENABLED) {
                Spacer(Modifier.height(10.dp))
                GradientButton("Install an APK file", Modifier.fillMaxWidth(), Icons.Filled.FileOpen, onClick = onPickAnyApk)
            }

            SectionHeader("All apps")
            ToggleRow("Include system apps", all.includeSystem) { vm.setIncludeSystemInAll(it) }
            ToggleRow("Include beta versions", all.includeBetas) { vm.setIncludeBetas(it) }
            Spacer(Modifier.height(6.dp))
            OutlineButton("Clear download cache", Modifier.fillMaxWidth(), Icons.Filled.DeleteSweep) { vm.clearCache() }

            SectionHeader("Community reports")
            Text(
                if (vm.reportsEnabled) "On. Reports are shared with other Nova Updater users."
                else "Off in this build. Add your free Supabase project's URL and key in ReportsConfig to switch them on.",
                color = Nova.TextDim, fontSize = 13.sp,
            )

            SectionHeader("About")
            GlassCard {
                Text("Nova Updater 0.1", color = Nova.Text, fontWeight = FontWeight.Bold)
                Text(
                    "Free, no ads. System app versions come from MobileOS Updates and APKMirror's public pages and feeds. " +
                        "Downloads open on those sites; Nova Updater checks every file before Android installs it. " +
                        "Not affiliated with Xiaomi, MobileOS Updates or APKMirror.",
                    color = Nova.TextDim, fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun ChoiceCard(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    GlassCard(
        modifier = Modifier
            .padding(vertical = 4.dp)
            .then(if (selected) Modifier.border(2.dp, Nova.Accent, RoundedCornerShape(26.dp)) else Modifier),
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Nova.TextDim, fontSize = 12.sp)
            }
            if (selected) Icon(Icons.Filled.CheckCircle, null, tint = Nova.Accent)
        }
    }
}
