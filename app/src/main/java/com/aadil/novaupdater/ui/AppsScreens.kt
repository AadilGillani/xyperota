package com.aadil.novaupdater.ui

import androidx.compose.ui.res.stringResource
import com.aadil.novaupdater.R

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
import com.aadil.novaupdater.data.AppCoverage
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
    var openPkg by remember { mutableStateOf<String?>(null) }
    val queue by vm.updateAll.collectAsState()
    @Composable
    fun tile(st: AppStatus, state: TileState, subtitle: String?) {
        val pkg = st.app.packageName
        AppTile(
            st.app,
            from = if (state == TileState.UPDATE) st.app.versionName else null,
            to = if (state == TileState.UPDATE) st.latest?.versionName else null,
            subtitle = subtitle, state = state,
            expanded = openPkg == pkg,
            onExpand = { openPkg = if (openPkg == pkg) null else pkg },
            onAction = { if (INSTALL_ENABLED) vm.startDownload(st) else vm.openDetail(st.app, st) },
            details = { AppQuickInfo(st.app, st, INSTALL_ENABLED, { vm.startDownload(st) }) { vm.openDetail(st.app, st) } },
        ) { vm.openDetail(st.app, st) }
    }

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 32.dp)) {
        item {
            ScreenHeader(stringResource(R.string.system_apps), stringResource(R.string.apps_subtitle))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.builds_from), color = Nova.TextDim, fontSize = 14.sp, modifier = Modifier.weight(1f))
                SegmentedToggle(Channel.entries, s.channel, { it.label }) { vm.setChannel(it) }
            }
            Spacer(Modifier.height(14.dp))
            SummaryCard(
                count = s.updates.size,
                loading = s.loading,
                headline = when {
                    s.loading && s.updates.isEmpty() -> stringResource(R.string.checking_apps)
                    s.updates.isEmpty() -> stringResource(R.string.everything_current)
                    s.updates.size == 1 -> "1 update ready"
                    else -> "${s.updates.size} updates ready"
                },
                detail = if (s.loading) s.progressLabel else "${s.statuses.size} apps checked  ·  ${s.channel.label} builds",
                progress = if (s.loading) s.progress else null,
                actionLabel = if (s.updates.size > 1 && INSTALL_ENABLED && !s.loading) stringResource(R.string.update_all) else null,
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
            if (queue.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                UpdateAllCard(queue) { vm.clearUpdateAll() }
            }
            Spacer(Modifier.height(12.dp))
            SearchBox(query) { query = it }
        }

        appSection("Ready to update", s.updates.filter { match(it.app) }, accent = true) { st ->
            tile(st, TileState.UPDATE, null)
        }
        if (blocked.isNotEmpty()) {
            appSection("Not for this phone", blocked.filter { match(it.app) }, accent = false) { st ->
                tile(st, TileState.BLOCKED, st.blockedReason)
            }
        }
        appSection("Up to date", s.upToDate.filter { match(it.app) && !it.isBlocked }, accent = false) { st ->
            tile(st, TileState.OK, st.app.versionName)
        }
        if (s.failed.isNotEmpty()) {
            appSection("Couldn't check", s.failed.filter { match(it.app) }, accent = false) { st ->
                tile(st, TileState.NEUTRAL, st.error ?: "")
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
    val compared = checked.values.count { AppCoverage.compared(it) }
    val unavailable = checked.size - compared
    val missing = s.apps.size - s.sources.size
    var onlyMissing by remember(s.sources) { mutableStateOf(false) }
    val rest = s.apps.filter { match(it) && checked[it.packageName]?.hasUpdate != true &&
        (!onlyMissing || it.packageName !in s.sources) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var openPkg by remember { mutableStateOf<String?>(null) }

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 32.dp)) {
        item {
            ScreenHeader(stringResource(R.string.apps), stringResource(R.string.apps_summary))
            SummaryCard(
                count = s.updates.size,
                loading = s.scanning || s.inventoryLoading,
                headline = when {
                    s.inventoryLoading -> "Reading apps on this phone"
                    s.scanning -> "${s.apps.size} apps scanned locally"
                    s.sources.isEmpty() -> stringResource(R.string.no_feeds)
                    checked.isEmpty() -> stringResource(R.string.unchecked)
                    compared == 0 -> stringResource(R.string.scan_inconclusive)
                    s.updates.isEmpty() -> stringResource(R.string.linked_current)
                    else -> stringResource(R.string.scan_candidates, s.updates.size)
                },
                detail = when {
                    s.inventoryLoading && s.inventorySize == 0 -> "Getting the visible app list…"
                    s.inventoryLoading -> "${s.inventoryRead} of ${s.inventorySize} apps"
                    else -> stringResource(R.string.scan_totals, s.apps.size, s.sources.size, missing)
                },
                progress = if (s.inventoryLoading && s.inventorySize > 0) s.inventoryRead.toFloat() / s.inventorySize else null,
                actionLabel = null,
                onAction = {},
            )
            Spacer(Modifier.height(10.dp))
            GlassCard(padding = PaddingValues(14.dp)) {
                if (!s.inventoryLoading) {
                    Text("${s.apps.size} visible apps · ${s.apps.count { !it.isSystem && !it.isUpdatedSystem }} user apps",
                        color = Nova.Text, fontWeight = FontWeight.SemiBold)
                    Text(if (s.includeSystem) "Includes visible system packages" else "System packages excluded", color = Nova.TextDim, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text("Online sources · ${checked.size} of ${s.sources.size} checked", color = Nova.Text, fontWeight = FontWeight.Bold)
                if (s.scanning && !s.inventoryLoading && s.sources.isNotEmpty()) {
                    LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    Text(stringResource(R.string.linked_checking), color = Nova.TextDim, fontSize = 12.sp)
                    Text(stringResource(R.string.scan_progress, (s.attempted + 1).coerceAtMost(s.sources.size), s.sources.size, s.progressLabel), color = Nova.TextDim, fontSize = 13.sp)
                }
                Text(stringResource(R.string.scan_counts, compared, unavailable, (s.sources.size - checked.size).coerceAtLeast(0)),
                    color = Nova.Text, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.scan_coverage), color = Nova.TextDim, fontSize = 13.sp)
                if (missing > 0) androidx.compose.material3.TextButton(onClick = { onlyMissing = !onlyMissing }) {
                    Text(if (onlyMissing) stringResource(R.string.all) else stringResource(R.string.scan_missing, missing),
                        color = Nova.Accent)
                }
            }
            s.notice?.let {
                Spacer(Modifier.height(10.dp))
                WarningBox(it, Nova.Amber)
            }
            Spacer(Modifier.height(12.dp))
            if (s.scanning) {
                OutlineButton(stringResource(R.string.stop_scan), Modifier.fillMaxWidth(), Icons.Filled.Stop) { vm.stopAllScan() }
            } else {
                GradientButton(stringResource(R.string.scan_linked), Modifier.fillMaxWidth(), Icons.Filled.Search, enabled = !s.inventoryLoading) { vm.scanAllApps(force = false) }
            }
            Spacer(Modifier.height(10.dp))
            ToggleRow(stringResource(R.string.extra_feeds), s.extended) { vm.setExtendedSources(it) }
            Text(stringResource(R.string.extra_explain), color = Nova.TextDim, fontSize = 12.sp)
            ToggleRow("Include system apps", s.includeSystem) { vm.setIncludeSystemInAll(it) }
            ToggleRow("Include beta versions", s.includeBetas) { vm.setIncludeBetas(it) }
            Spacer(Modifier.height(8.dp))
            SearchBox(query) { query = it }
        }
        if (!onlyMissing && updates.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.scan_title), updates.size, Nova.Accent2) }
            items(updates, key = { "a_" + it.app.packageName }) { st ->
                val pkg = st.app.packageName
                AppTile(st.app, from = st.app.versionName, to = st.latestVersion, state = TileState.UPDATE,
                    expanded = openPkg == pkg, onExpand = { openPkg = if (openPkg == pkg) null else pkg },
                    details = { AppQuickInfo(st.app, null, false, null) { vm.openDetail(st.app, null) } }) { vm.openDetail(st.app, null) }
            }
        }
        item { SectionHeader(if (onlyMissing) stringResource(R.string.no_feeds) else stringResource(R.string.scan_other), rest.size, Nova.Green) }
        items(rest, key = { "r_" + it.packageName }) { a ->
            val st: ApkMirrorStatus? = checked[a.packageName]
            val note = when {
                a.packageName !in s.sources -> stringResource(R.string.no_feeds)
                st == null -> stringResource(R.string.unchecked)
                !AppCoverage.compared(st) -> stringResource(R.string.scan_inconclusive)
                else -> stringResource(R.string.linked_current)
            }
            AppTile(a, subtitle = listOf(a.versionName, note).filter { it.isNotBlank() }.joinToString(" · "),
                state = if (st != null && AppCoverage.compared(st)) TileState.OK else TileState.NEUTRAL,
                expanded = openPkg == a.packageName, onExpand = { openPkg = if (openPkg == a.packageName) null else a.packageName },
                details = {
                    AppQuickInfo(a, null, false, null) { vm.openDetail(a, null) }
                    androidx.compose.material3.TextButton(onClick = {
                        openUrl(context, "https://play.google.com/store/apps/details?id=" + android.net.Uri.encode(a.packageName))
                    }) { Text(stringResource(R.string.scan_store), color = Nova.Accent) }
                }) {
                vm.openDetail(a, null)
            }
        }
    }
}

// ---------------------------------------------------------------- Shared pieces

@Composable
fun ScreenHeader(title: String, subtitle: String) {
    if (Nova.Hyper) {
        // HyperOS large title, like the top of Settings.
        Column(Modifier.padding(start = 8.dp, top = 28.dp, bottom = 14.dp)) {
            Text(title, color = Nova.Text, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
        }
        return
    }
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
                Text(detail, color = Nova.TextDim, fontSize = 12.sp)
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
    expanded: Boolean = false,
    onExpand: (() -> Unit)? = null,
    onAction: (() -> Unit)? = null,
    details: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
  Column(
    Modifier
        .fillMaxWidth()
        .padding(vertical = 4.dp)
        .clip(RoundedCornerShape(20.dp))
        .background(Nova.Card),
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
            .clickable(onClick = onExpand ?: onClick)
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
                        .clickable(onClick = onAction ?: onClick),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Download, "Update", tint = Color.White, modifier = Modifier.size(22.dp)) }
                TileState.OK -> Icon(Icons.Rounded.CheckCircle, "Up to date", tint = Nova.Green, modifier = Modifier.size(22.dp))
                TileState.BLOCKED -> Icon(Icons.Rounded.Block, "Not for this phone", tint = Nova.Amber, modifier = Modifier.size(22.dp))
                TileState.NEUTRAL -> Icon(Icons.Rounded.ChevronRight, null, tint = Nova.TextFaint, modifier = Modifier.size(22.dp))
            }
        }
    }
    if (details != null) {
        androidx.compose.animation.AnimatedVisibility(expanded) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) { details() }
        }
    }
  }
}

/** What an expanded row shows: versions, what the app does, and buttons for the update and the app page. */
@Composable
fun AppQuickInfo(app: InstalledApp, st: AppStatus?, installEnabled: Boolean, onUpdate: (() -> Unit)?, onPage: () -> Unit) {
    val about = com.aadil.novaupdater.core.AppInfoText.about(app.packageName)
    ThinDivider()
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Fact("Installed", app.versionName, Modifier.weight(1f))
        st?.latest?.let { Fact(if (st.newer) "New" else "Latest", it.versionName, Modifier.weight(1f), if (st.newer) Nova.Accent else Nova.Text) }
    }
    st?.latest?.let { r ->
        val meta = listOfNotNull(r.date, r.size).joinToString("  ·  ")
        if (meta.isNotEmpty()) Text(meta, color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
    Spacer(Modifier.height(10.dp))
    Text("What it does", color = Nova.TextDim, fontSize = 12.sp)
    Text(about?.what ?: if (app.isSystem) "A system app on your phone." else "An app you installed.", color = Nova.Text, fontSize = 14.sp)
    Spacer(Modifier.height(6.dp))
    Text("What's new", color = Nova.TextDim, fontSize = 12.sp)
    Text(
        "Xiaomi doesn't publish notes for most app updates. The app page shows the version history, screenshots and what changed inside the app.",
        color = Nova.TextDim, fontSize = 13.sp,
    )
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onUpdate != null && st?.hasUpdate == true && installEnabled) {
            GradientButton("Update", Modifier.weight(1f), Icons.Rounded.Download, height = 44.dp, onClick = onUpdate)
        }
        OutlineButton("App page", Modifier.weight(1f), onClick = onPage)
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
        placeholder = { Text(stringResource(R.string.search_apps), color = Nova.TextFaint) },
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
        NovaSwitch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Nova.Accent, checkedThumbColor = androidx.compose.ui.graphics.Color.White),
        )
    }
}

@Composable
fun ThinDivider() { if (!Nova.Hyper) HorizontalDivider(color = Nova.Stroke, thickness = 1.dp) }


/** Progress of an Update all run: one line per app. */
@Composable
fun UpdateAllCard(items: List<com.aadil.novaupdater.data.QueueItem>, onClear: () -> Unit) {
    GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        val done = items.count { it.state == com.aadil.novaupdater.data.QueueState.DONE }
        val running = items.any { it.state == com.aadil.novaupdater.data.QueueState.ACTIVE || it.state == com.aadil.novaupdater.data.QueueState.WAITING }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Update all  ·  $done of ${items.size} done", color = Nova.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (!running) Text("Clear", color = Nova.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onClear))
        }
        items.forEach { q ->
            val (label, color) = when (q.state) {
                com.aadil.novaupdater.data.QueueState.WAITING -> "Waiting" to Nova.TextDim
                com.aadil.novaupdater.data.QueueState.ACTIVE -> (q.note ?: "Working") to Nova.Accent
                com.aadil.novaupdater.data.QueueState.DONE -> (q.note ?: "Done") to Nova.Green
                com.aadil.novaupdater.data.QueueState.SKIPPED -> (q.note ?: "Skipped") to Nova.TextFaint
                com.aadil.novaupdater.data.QueueState.FAILED -> (q.note ?: "Failed") to Nova.Red
            }
            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(q.pkg, 26.dp)
                Spacer(Modifier.width(10.dp))
                Text(q.label, color = Nova.Text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(label, color = color, fontSize = 12.sp, maxLines = 2, modifier = Modifier.width(150.dp))
            }
        }
    }
}
