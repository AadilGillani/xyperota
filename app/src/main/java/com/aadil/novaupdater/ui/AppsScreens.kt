package com.aadil.novaupdater.ui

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.InstalledApp
import com.aadil.novaupdater.data.AppStatus
import com.aadil.novaupdater.data.ApkMirrorStatus
import com.aadil.novaupdater.data.Channel
import com.aadil.novaupdater.data.MainViewModel

// ---------------------------------------------------------------- System apps

@Composable
fun SystemAppsScreen(vm: MainViewModel) {
    val s by vm.apps.collectAsState()
    var query by remember { mutableStateOf("") }
    var showUntracked by remember { mutableStateOf(false) }
    fun match(a: InstalledApp) = query.isBlank() || a.label.contains(query, true) || a.packageName.contains(query, true)

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 120.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("System apps", color = Nova.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                SegmentedToggle(Channel.entries, s.channel, { it.label }) { vm.setChannel(it) }
            }
            Spacer(Modifier.height(16.dp))
            HeroCount(
                count = s.updates.size,
                loading = s.loading,
                title = if (s.updates.size == 1) "update available" else "updates available",
                subtitle = if (s.loading) s.progressLabel else "Tap an app to see versions, analysis and download options",
                chips = listOf("${s.statuses.size} tracked apps", s.channel.label),
                icon = Icons.Filled.Widgets,
            )
            if (s.loading) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { s.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = Nova.Accent, trackColor = Nova.CardHigh,
                )
            }
            s.error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = Nova.Amber, fontSize = 13.sp)
            }
            Spacer(Modifier.height(14.dp))
            SearchBox(query) { query = it }
        }

        appSection("Available updates", s.updates.filter { match(it.app) }, accent = true) { st ->
            AppRow(st.app, oldVersion = st.app.versionName, newVersion = st.latest?.versionName, action = "Update") {
                vm.openDetail(st.app, st)
            }
        }
        appSection("Up to date", s.upToDate.filter { match(it.app) }, accent = false) { st ->
            AppRow(
                st.app, oldVersion = null, newVersion = null,
                subtitle = st.app.versionName + if (st.newerLineAvailable) "  ·  newer major version listed" else "",
                action = null,
            ) { vm.openDetail(st.app, st) }
        }
        if (s.failed.isNotEmpty()) {
            appSection("Couldn't check", s.failed.filter { match(it.app) }, accent = false) { st ->
                AppRow(st.app, null, null, subtitle = st.error ?: "", action = null) { vm.openDetail(st.app, st) }
            }
        }
        if (s.untracked.isNotEmpty()) {
            item {
                SectionHeader("Not listed on MobileOS Updates", s.untracked.size, Nova.TextFaint)
                ToggleRow("Show these apps", showUntracked) { showUntracked = it }
            }
            if (showUntracked) {
                items(s.untracked.filter { match(it) }, key = { "u_" + it.packageName }) { a ->
                    AppRow(a, null, null, subtitle = a.versionName, action = null) { vm.openDetail(a, null) }
                }
            }
        }
    }
}

private fun LazyListScope.appSection(
    title: String,
    list: List<AppStatus>,
    accent: Boolean,
    row: @Composable (AppStatus) -> Unit,
) {
    if (list.isEmpty()) return
    item(key = "h_$title") {
        SectionHeader(title, list.size, if (accent) Nova.Accent else Nova.Green)
    }
    items(list, key = { title + it.app.packageName }) { row(it) }
}

// ---------------------------------------------------------------- All apps

@Composable
fun AllAppsScreen(vm: MainViewModel) {
    val s by vm.all.collectAsState()
    var query by remember { mutableStateOf("") }
    fun match(a: InstalledApp) = query.isBlank() || a.label.contains(query, true) || a.packageName.contains(query, true)
    val checked = s.results
    val updates = s.updates.filter { match(it.app) }
    val rest = s.apps.filter { match(it) && checked[it.packageName]?.hasUpdate != true }

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 120.dp)) {
        item {
            Text("All apps", color = Nova.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Text("Every app on your phone, tracked on APKMirror", color = Nova.TextDim, fontSize = 14.sp)
            Spacer(Modifier.height(16.dp))
            HeroCount(
                count = updates.size,
                loading = s.scanning,
                title = if (checked.isEmpty()) "not scanned yet" else "updates on APKMirror",
                subtitle = if (s.scanning) s.progressLabel else
                    "Checks apps linked to their APKMirror page (open an app and tap Link page). Feeds are read at most every 6 hours.",
                chips = listOf("${s.apps.size} apps", "${checked.size} checked"),
                icon = Icons.Filled.Apps,
            )
            if (s.scanning) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { s.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = Nova.Accent2, trackColor = Nova.CardHigh,
                )
            }
            s.notice?.let {
                Spacer(Modifier.height(10.dp))
                WarningBox(it, Nova.Amber)
            }
            Spacer(Modifier.height(12.dp))
            if (s.scanning) {
                OutlineButton("Stop scan", Modifier.fillMaxWidth(), Icons.Filled.Stop) { vm.stopAllScan() }
            } else {
                GradientButton("Scan all apps", Modifier.fillMaxWidth(), Icons.Filled.Search) { vm.scanAllApps(force = false) }
            }
            Spacer(Modifier.height(10.dp))
            ToggleRow("Include system apps", s.includeSystem) { vm.setIncludeSystemInAll(it) }
            ToggleRow("Include beta versions", s.includeBetas) { vm.setIncludeBetas(it) }
            Spacer(Modifier.height(8.dp))
            SearchBox(query) { query = it }
        }
        if (updates.isNotEmpty()) {
            item { SectionHeader("Updates found", updates.size, Nova.Accent2) }
            items(updates, key = { "a_" + it.app.packageName }) { st ->
                AppRow(st.app, st.app.versionName, st.latestVersion, action = "Update") { vm.openDetail(st.app, null) }
            }
        }
        item { SectionHeader("Installed", rest.size, Nova.Green) }
        items(rest, key = { "r_" + it.packageName }) { a ->
            val st: ApkMirrorStatus? = checked[a.packageName]
            val sub = when {
                st == null -> a.versionName
                st.error != null -> "${a.versionName}  ·  couldn't check"
                st.notFound -> "${a.versionName}  ·  not linked to APKMirror"
                else -> "${a.versionName}  ·  up to date"
            }
            AppRow(a, null, null, subtitle = sub, action = null) { vm.openDetail(a, null) }
        }
    }
}

// ---------------------------------------------------------------- Shared pieces

@Composable
fun HeroCount(
    count: Int,
    loading: Boolean,
    title: String,
    subtitle: String,
    chips: List<String>,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    GlassCard(brush = Nova.heroGradient, padding = PaddingValues(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(if (loading && count == 0) "…" else "$count", color = Nova.Text, fontSize = 54.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Text(title, color = Nova.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
                }
                Text(subtitle, color = Nova.TextDim, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            ScanRing(84.dp, active = loading) {
                Icon(icon, null, tint = Nova.Text, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips.forEach { StatusChip(it, Nova.Accent) } }
    }
}

@Composable
fun AppRow(
    app: InstalledApp,
    oldVersion: String?,
    newVersion: String?,
    subtitle: String? = null,
    action: String?,
    onClick: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.padding(vertical = 4.dp),
        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app.packageName, 50.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, color = Nova.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                if (oldVersion != null && newVersion != null) {
                    VersionLine(oldVersion, newVersion)
                } else {
                    Text(
                        subtitle ?: app.versionName, color = Nova.TextDim, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (action != null) {
                Spacer(Modifier.width(10.dp))
                PillButton(action, onClick)
            }
        }
    }
}

@Composable
fun SearchBox(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text("Search apps", color = Nova.TextFaint) },
        leadingIcon = { Icon(Icons.Filled.Search, null, tint = Nova.TextDim) },
        singleLine = true,
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Nova.Accent,
            unfocusedBorderColor = Nova.Stroke,
            focusedContainerColor = Nova.Card,
            unfocusedContainerColor = Nova.Card,
            focusedTextColor = Nova.Text,
            unfocusedTextColor = Nova.Text,
            cursorColor = Nova.Accent,
        ),
    )
}

@Composable
fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Nova.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Nova.Accent, checkedThumbColor = androidx.compose.ui.graphics.Color.White),
        )
    }
}

@Composable
fun ThinDivider() = HorizontalDivider(color = Nova.Stroke, thickness = 1.dp)
