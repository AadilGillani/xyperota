package com.aadil.novaupdater.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.aadil.novaupdater.data.INSTALL_ENABLED
import com.aadil.novaupdater.data.MainViewModel

// ---------------------------------------------------------------- System apps

@Composable
fun SystemAppsScreen(vm: MainViewModel) {
    val s by vm.apps.collectAsState()
    var query by remember { mutableStateOf("") }
    var showUntracked by remember { mutableStateOf(false) }
    fun match(a: InstalledApp) = query.isBlank() || a.label.contains(query, true) || a.packageName.contains(query, true)
    val blocked = s.statuses.filter { it.isBlocked }

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 32.dp)) {
        item {
            ScreenHeader("System apps", "HyperOS and MIUI apps on your phone")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Builds from", color = Nova.TextDim, fontSize = 14.sp, modifier = Modifier.weight(1f))
                SegmentedToggle(Channel.entries, s.channel, { it.label }) { vm.setChannel(it) }
            }
            Spacer(Modifier.height(14.dp))
            SummaryCard(
                count = s.updates.size,
                loading = s.loading,
                headline = when {
                    s.loading && s.updates.isEmpty() -> "Checking your apps"
                    s.updates.isEmpty() -> "Everything is up to date"
                    s.updates.size == 1 -> "1 update ready"
                    else -> "${s.updates.size} updates ready"
                },
                detail = if (s.loading) s.progressLabel else "${s.statuses.size} apps checked  ·  ${s.channel.label} builds",
                progress = if (s.loading) s.progress else null,
                actionLabel = if (s.updates.size > 1 && INSTALL_ENABLED && !s.loading) "Update all" else null,
                onAction = { vm.startUpdateAll() },
            )
            s.error?.let {
                Spacer(Modifier.height(10.dp))
                NoteBox(it, Nova.Amber)
            }
            if (s.updates.size > 1 && INSTALL_ENABLED) {
                Text(
                    "Update all goes through them one by one. You confirm each install, as Android requires.",
                    color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            SearchBox(query) { query = it }
        }

        appSection("Ready to update", s.updates.filter { match(it.app) }, accent = true) { st ->
            AppTile(st.app, from = st.app.versionName, to = st.latest?.versionName, state = TileState.UPDATE) {
                vm.openDetail(st.app, st)
            }
        }
        if (blocked.isNotEmpty()) {
            appSection("Not for this phone", blocked.filter { match(it.app) }, accent = false) { st ->
                AppTile(st.app, subtitle = st.blockedReason, state = TileState.BLOCKED) { vm.openDetail(st.app, st) }
            }
        }
        appSection("Up to date", s.upToDate.filter { match(it.app) && !it.isBlocked }, accent = false) { st ->
            AppTile(st.app, subtitle = st.app.versionName, state = TileState.OK) { vm.openDetail(st.app, st) }
        }
        if (s.failed.isNotEmpty()) {
            appSection("Couldn't check", s.failed.filter { match(it.app) }, accent = false) { st ->
                AppTile(st.app, subtitle = st.error ?: "", state = TileState.NEUTRAL) { vm.openDetail(st.app, st) }
            }
        }
        if (s.untracked.isNotEmpty()) {
            item {
                SectionHeader("Not listed on MobileOS Updates", s.untracked.size, Nova.TextFaint)
                ToggleRow("Show these apps", showUntracked) { showUntracked = it }
            }
            if (showUntracked) {
                items(s.untracked.filter { match(it) }, key = { "u_" + it.packageName }) { a ->
                    AppTile(a, subtitle = a.versionName, state = TileState.NEUTRAL) { vm.openDetail(a, null) }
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

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 32.dp)) {
        item {
            ScreenHeader("Apps", "Every app on your phone, tracked on APKMirror")
            SummaryCard(
                count = updates.size,
                loading = s.scanning,
                headline = when {
                    s.scanning -> "Checking linked apps"
                    checked.isEmpty() -> "Not checked yet"
                    updates.isEmpty() -> "Linked apps are up to date"
                    else -> "${updates.size} updates on APKMirror"
                },
                detail = if (s.scanning) s.progressLabel else
                    "Open an app and tap Link APKMirror page to track it. Feeds are read at most every 6 hours.",
                progress = if (s.scanning) s.progress else null,
                actionLabel = null,
                onAction = {},
            )
            s.notice?.let {
                Spacer(Modifier.height(10.dp))
                WarningBox(it, Nova.Amber)
            }
            Spacer(Modifier.height(12.dp))
            if (s.scanning) {
                OutlineButton("Stop scan", Modifier.fillMaxWidth(), Icons.Filled.Stop) { vm.stopAllScan() }
            } else {
                GradientButton("Check linked apps", Modifier.fillMaxWidth(), Icons.Filled.Search) { vm.scanAllApps(force = false) }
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
                AppTile(st.app, from = st.app.versionName, to = st.latestVersion, state = TileState.UPDATE) { vm.openDetail(st.app, null) }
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
            AppTile(a, subtitle = sub, state = if (st != null && !st.notFound && st.error == null) TileState.OK else TileState.NEUTRAL) {
                vm.openDetail(a, null)
            }
        }
    }
}

// ---------------------------------------------------------------- Shared pieces

@Composable
fun ScreenHeader(title: String, subtitle: String) {
    Column(Modifier.padding(top = 8.dp, bottom = 14.dp)) {
        Text(title, color = Nova.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Nova.TextDim, fontSize = 14.sp)
    }
}

@Composable
fun SummaryCard(
    count: Int,
    loading: Boolean,
    headline: String,
    detail: String,
    progress: Float?,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    GlassCard(brush = Nova.heroGradient, padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Nova.Accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                if (loading && count == 0) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(26.dp), color = Nova.Accent, strokeWidth = 3.dp)
                } else {
                    Text("$count", color = Nova.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(headline, color = Nova.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(detail, color = Nova.TextDim, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        if (progress != null) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                color = Nova.Accent, trackColor = Nova.CardHigh,
            )
        }
        if (actionLabel != null) {
            Spacer(Modifier.height(14.dp))
            GradientButton(actionLabel, Modifier.fillMaxWidth(), Icons.Rounded.Download, height = 48.dp, onClick = onAction)
        }
    }
}

enum class TileState { UPDATE, OK, BLOCKED, NEUTRAL }

/** One app in a list: status stripe, icon, versions and a round action. */
@Composable
fun AppTile(
    app: InstalledApp,
    from: String? = null,
    to: String? = null,
    subtitle: String? = null,
    state: TileState,
    onClick: () -> Unit,
) {
    val stripe = when (state) {
        TileState.UPDATE -> Nova.Accent
        TileState.OK -> Nova.Green
        TileState.BLOCKED -> Nova.Amber
        TileState.NEUTRAL -> Nova.Stroke
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Nova.Card)
            .clickable(onClick = onClick)
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(stripe),
        )
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.alpha(if (state == TileState.BLOCKED) 0.55f else 1f)) { AppIcon(app.packageName, 46.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, color = Nova.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                if (from != null && to != null) {
                    VersionLine(from, to)
                } else {
                    Text(subtitle ?: app.versionName, color = Nova.TextDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            when (state) {
                TileState.UPDATE -> Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Nova.accentGradient)
                        .clickable(onClick = onClick),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Download, "Update", tint = Color.White, modifier = Modifier.size(22.dp)) }
                TileState.OK -> Icon(Icons.Rounded.CheckCircle, "Up to date", tint = Nova.Green, modifier = Modifier.size(22.dp))
                TileState.BLOCKED -> Icon(Icons.Rounded.Block, "Not for this phone", tint = Nova.Amber, modifier = Modifier.size(22.dp))
                TileState.NEUTRAL -> Icon(Icons.Rounded.ChevronRight, null, tint = Nova.TextFaint, modifier = Modifier.size(22.dp))
            }
        }
    }
}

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
