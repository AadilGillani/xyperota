package com.aadil.novaupdater.ui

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.RomBuild
import com.aadil.novaupdater.data.MainViewModel

@Composable
fun HomeScreen(vm: MainViewModel, onOpenTab: (Tab) -> Unit) {
    val d = vm.device
    val system by vm.system.collectAsState()
    val apps by vm.apps.collectAsState()
    val all by vm.all.collectAsState()
    val changes by vm.changes.collectAsState()
    val context = LocalContext.current
    var showBranches by remember { mutableStateOf(false) }
    var showBuildCheck by remember { mutableStateOf(false) }
    if (showBuildCheck) BuildCheckDialog(vm) { showBuildCheck = false }

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 120.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("v0.1", color = Nova.TextFaint, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
                    Text("Nova Updater", color = Nova.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = { vm.refreshAll() }) {
                    Icon(Icons.Filled.Refresh, "Refresh", tint = Nova.Text)
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        // Device card
        item {
            GlassCard(brush = Nova.heroGradient) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.marketName, color = Nova.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${d.codename}  ·  ${d.model}",
                            color = Nova.TextDim, fontSize = 14.sp, fontFamily = FontFamily.Monospace,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusChip(d.osLabel, Nova.Accent)
                            StatusChip("Android ${d.androidRelease}", Nova.Green)
                        }
                    }
                    ScanRing(86.dp, active = system.loading) {
                        Icon(Icons.Filled.PhoneAndroid, null, tint = Nova.Text, modifier = Modifier.size(30.dp))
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
                "Check for system update",
                icon = Icons.Filled.Refresh,
                modifier = Modifier.fillMaxWidth(),
                enabled = !system.loading,
            ) { vm.checkSystem(force = true) }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlineButton("System updater", Modifier.weight(1f), Icons.Filled.SystemUpdate) {
                    openSystemUpdater(context)
                }
                OutlineButton("ROM page", Modifier.weight(1f), Icons.Filled.Language) {
                    openUrl(context, system.firmware?.pageUrl ?: "https://mobileosupdates.com/hyperos/${d.codename}")
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlineButton("Check a build", Modifier.fillMaxWidth(), Icons.Filled.Search) { showBuildCheck = true }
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

        // Quick stats
        item {
            SectionHeader("At a glance")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    Modifier.weight(1f), Icons.Filled.Widgets, "System apps",
                    if (apps.loading) "…" else "${apps.updates.size}", "updates", Nova.Accent,
                ) { onOpenTab(Tab.SYSTEM) }
                StatTile(
                    Modifier.weight(1f), Icons.Filled.Apps, "All apps",
                    if (all.results.isEmpty()) "–" else "${all.updates.size}", "updates", Nova.Accent2,
                ) { onOpenTab(Tab.ALL) }
                StatTile(
                    Modifier.weight(1f), Icons.Filled.History, "Changes",
                    "${changes.records.size}", "tracked", Nova.Green,
                ) { onOpenTab(Tab.CHANGES) }
            }
        }

        // ROM details
        item {
            SectionHeader("Your ROM")
            GlassCard {
                InfoRow("Build", d.romBuild.raw.ifEmpty { "Unknown" })
                InfoRow("System", d.osLabel)
                InfoRow("Branch", if (d.romBuild.isValid) d.romBuild.regionName + if (d.romBuild.isStable) " Stable" else " (beta/special)" else "Unknown")
                InfoRow("Android", "${d.androidRelease} (API ${d.sdkInt})")
                InfoRow("Security patch", d.securityPatch)
                InfoRow("Codename", d.codename)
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
                                Text(b.raw, color = Nova.Text, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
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
                "ROM data from MobileOS Updates (fan-made, not Xiaomi). System updates install through " +
                    "Xiaomi's own updater; Nova Updater never flashes anything.",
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
        else -> Triple("No data for your branch", "Open the ROM page to look manually", Nova.Amber)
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
                Text(p.third, color = Nova.TextFaint, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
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
