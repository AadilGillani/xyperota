package com.aadil.novaupdater.ui

import androidx.compose.ui.res.stringResource
import com.aadil.novaupdater.R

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
                        if (s.firstRun) "XyperOTA just took a snapshot of every app." else "No app changes recorded yet.",
                        color = Nova.Text, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "From now on, whenever an app updates, open XyperOTA and it will list the activities, services, " +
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
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun SettingsScreen(vm: MainViewModel, onPickAnyApk: () -> Unit) {
    val theme by vm.theme.collectAsState()
    val accent by vm.accent.collectAsState()
    val style by vm.style.collectAsState()
    val apps by vm.apps.collectAsState()
    val all by vm.all.collectAsState()
    val context = LocalContext.current
    val canInstall = INSTALL_ENABLED && context.packageManager.canRequestPackageInstalls()
    var showWhatsNew by remember { mutableStateOf(false) }
    if (showWhatsNew) FullPage(stringResource(R.string.new_features), { showWhatsNew = false }) { WhatsNewContent() }
    // Easter egg: tap the version row 7 times to unlock developer settings.
    var devUnlocked by remember { mutableStateOf(com.aadil.novaupdater.tools.DevMode.unlocked(context)) }
    var taps by remember { mutableStateOf(0) }
    var showDev by remember { mutableStateOf(false) }
    if (showDev) FullPage(stringResource(R.string.developer_settings), { showDev = false }) { DeveloperPage(vm) { devUnlocked = false; showDev = false } }

    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 32.dp)) {
        item {
            ScreenHeader(stringResource(R.string.settings), stringResource(R.string.customize))

            Spacer(Modifier.height(12.dp))
            LanguageSetting()
            GroupTitle(stringResource(R.string.appearance))
            val easy by vm.easyReading.collectAsState()
            SettingsGroup {
                ToggleRow("Easy reading", easy, vm::setEasyReading)
                Text("Larger type, stacked details and a simple navigation menu. Your phone’s larger text size is preserved.",
                    color = Nova.TextDim, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                UiStyle.entries.forEach { st ->
                    StylePreview(Modifier.weight(1f), st, selected = style == st) { vm.setStyle(st) }
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingsGroup {
                val prefs = remember { context.getSharedPreferences("nova_settings", android.content.Context.MODE_PRIVATE) }
                var intro by remember { mutableStateOf(prefs.getBoolean("launch_intro", true)) }
                SettingRow(null, Nova.Accent, stringResource(R.string.launch_animation), stringResource(R.string.intro),
                    trailing = { NovaSwitch(intro, { intro = it; prefs.edit().putBoolean("launch_intro", it).apply() }) })
            }
            Spacer(Modifier.height(10.dp))
            SettingsGroup {
                ThemeMode.entries.forEachIndexed { i, m ->
                    if (i > 0) ThinDivider()
                    SettingRow(
                        null, Nova.Accent,
                        when (m) {
                            ThemeMode.SYSTEM -> stringResource(R.string.system)
                            ThemeMode.LIGHT -> stringResource(R.string.light)
                            ThemeMode.DARK -> stringResource(R.string.dark)
                            ThemeMode.AMOLED -> m.label
                        },
                        stringResource(when (m) {
                            ThemeMode.SYSTEM -> R.string.theme_phone
                            ThemeMode.LIGHT -> R.string.always_light
                            ThemeMode.DARK -> R.string.always_dark
                            ThemeMode.AMOLED -> R.string.oled
                        }),
                        onClick = { vm.setTheme(m) },
                        trailing = { RadioMark(theme == m) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingsGroup {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                    val monetOk = Build.VERSION.SDK_INT >= 31
                    Text(stringResource(R.string.colour), color = Nova.Text, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                    Text(
                        when {
                            accent == Accent.MONET && monetOk -> "Monet: colours from your wallpaper (Material You)"
                            accent == Accent.MONET -> "Monet needs Android 12 or newer, so HyperOS blue is used"
                            else -> accent.label
                        },
                        color = Nova.TextDim, fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Accent.entries.forEach { a ->
                            val on = a == accent
                            val enabled = a != Accent.MONET || monetOk
                            val fill = if (a == Accent.MONET) Brush.sweepGradient(listOf(Color(0xFFFF6B6B), Color(0xFFFFC94D), Color(0xFF5BD98B), Color(0xFF4DA3FF), Color(0xFFB57BFF), Color(0xFFFF6B6B)))
                                else Brush.linearGradient(listOf(a.primary, if (style == UiStyle.HYPEROS) a.primary else a.secondary))
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(fill)
                                    .then(if (on) Modifier.border(3.dp, Nova.Text, CircleShape) else Modifier)
                                    .alpha(if (enabled) 1f else 0.35f)
                                    .clickable(enabled = enabled) { vm.setAccent(a) }
                                    .semantics { contentDescription = a.label },
                                contentAlignment = Alignment.Center,
                            ) { if (on) Icon(Icons.Rounded.Check, null, tint = if (a == Accent.XYPER) Color(0xFF0F2A44) else Color.White, modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }

            GroupTitle(stringResource(R.string.updates))
            SettingsGroup {
                SettingRow(Icons.Rounded.Public, Nova.Accent, stringResource(R.string.builds_from), stringResource(R.string.region_hint)) {
                    SegmentedToggle(Channel.entries, apps.channel, { it.label }) { vm.setChannel(it) }
                }
                ThinDivider()
                SettingRow(Icons.Rounded.Science, Nova.Accent2, stringResource(R.string.beta), stringResource(R.string.beta_hint)) {
                    NovaSwitch(all.includeBetas, { vm.setIncludeBetas(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Nova.Accent))
                }
                ThinDivider()
                SettingRow(Icons.Rounded.PhoneAndroid, Nova.Cyan, stringResource(R.string.system_apps_toggle), stringResource(R.string.preinstalled)) {
                    NovaSwitch(all.includeSystem, { vm.setIncludeSystemInAll(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Nova.Accent))
                }
            }

            GroupTitle(stringResource(R.string.installing))
            SettingsGroup {
                if (INSTALL_ENABLED) {
                    SettingRow(
                        if (canInstall) Icons.Rounded.VerifiedUser else Icons.Rounded.Security,
                        if (canInstall) Nova.Green else Nova.Amber,
                        if (canInstall) stringResource(R.string.allowed_updates) else stringResource(R.string.allow_updates),
                        if (canInstall) stringResource(R.string.android_confirms) else stringResource(R.string.open_setting),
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
                    SettingRow(Icons.Rounded.FolderOpen, Nova.Accent, stringResource(R.string.system_hyper), stringResource(R.string.file_manager))
                    ThinDivider()
                    SettingRow(Icons.Rounded.FileOpen, Nova.Accent2, stringResource(R.string.install_file), stringResource(R.string.check_file), onClick = onPickAnyApk)
                } else {
                    SettingRow(Icons.Rounded.Info, Nova.TextDim, stringResource(R.string.no_install), stringResource(R.string.browser))
                }
            }

            GroupTitle(stringResource(R.string.storage))
            SettingsGroup {
                SettingRow(Icons.Rounded.CleaningServices, Nova.Cyan, stringResource(R.string.clear_cache), stringResource(R.string.clear_hint), onClick = { vm.clearCache() })
            }

            GroupTitle(stringResource(R.string.help))
            SettingsGroup {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val crash = remember { com.aadil.novaupdater.core.CrashLog.read(ctx) }
                SettingRow(
                    Icons.Rounded.Info, if (crash != null) Nova.Amber else Nova.TextDim, stringResource(R.string.share_crash),
                    if (crash != null) stringResource(R.string.crash_hint) else stringResource(R.string.no_crash),
                    onClick = { if (!com.aadil.novaupdater.core.CrashLog.share(ctx)) vm.toast("No crash recorded.") },
                )
            }

            GroupTitle(stringResource(R.string.community))
            SettingsGroup {
                SettingRow(
                    Icons.Rounded.Forum, Nova.Amber, stringResource(R.string.problems),
                    if (vm.reportsEnabled) "On: see and share reports about updates" else stringResource(R.string.reports_off),
                )
            }

            GroupTitle(stringResource(R.string.app_updates))
            AppUpdateCard(vm, INSTALL_ENABLED)

            GroupTitle(stringResource(R.string.about))
            SettingsGroup {
                SettingRow(null, Nova.Accent, "XyperOTA ${com.aadil.novaupdater.BuildConfig.VERSION_NAME}",
                    "Free and ad-free, " + com.aadil.novaupdater.core.Legal.TAGLINE + "\nLogo by Mohamed (@mohaaraa099)",
                    leading = { LogoMark(if (Nova.Hyper) 32.dp else 38.dp) },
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
                    SettingRow(Icons.Rounded.Science, Nova.Amber, stringResource(R.string.developer_settings), "Testing tools and pre-release switches", onClick = { showDev = true })
                }
                ThinDivider()
                SettingRow(Icons.Rounded.Info, Nova.Accent, stringResource(R.string.new_features), stringResource(R.string.changes_each), onClick = { showWhatsNew = true })
                ThinDivider()
                SettingRow(Icons.Rounded.Info, Nova.TextDim, stringResource(R.string.terms), "On xyperota.com", onClick = {
                    openSite(context, vm, com.aadil.novaupdater.tools.Site.url(context, "terms"))
                })
                ThinDivider()
                SettingRow(Icons.Rounded.Info, Nova.TextDim, stringResource(R.string.legal), "Trademarks, copyright and how to reach us", onClick = {
                    openSite(context, vm, com.aadil.novaupdater.tools.Site.url(context, "legal"))
                })
                ThinDivider()
                SettingRow(Icons.Rounded.Source, Nova.TextDim, stringResource(R.string.sources), "MobileOS Updates (fan-made site) and APKMirror's public feeds")
            }
            Text(
                com.aadil.novaupdater.core.Legal.NOTICE,
                color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp, start = 4.dp),
            )
        }
    }
}

@Composable
fun GroupTitle(text: String) {
    if (Nova.Hyper) {
        Text(text, color = Nova.TextDim, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 12.dp, top = 22.dp, bottom = 8.dp))
        return
    }
    Text(
        text.uppercase(), color = Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp,
        modifier = Modifier.padding(start = 6.dp, top = 22.dp, bottom = 8.dp),
    )
}

@Composable
fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    GlassCard(padding = PaddingValues(0.dp), content = content)
}

@Composable
fun SettingRow(
    icon: ImageVector?,
    tint: Color,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    value: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val hyper = Nova.Hyper
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (hyper) 60.dp else 0.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = if (hyper) 18.dp else 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(if (hyper) 16.dp else 14.dp))
        } else if (icon != null) {
            if (hyper) {
                // HyperOS Settings: a small filled colour tile with a white icon.
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(tint),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = readableText(Color.White, listOf(tint), 3f), modifier = Modifier.size(19.dp)) }
                Spacer(Modifier.width(16.dp))
            } else {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tint.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) }
                Spacer(Modifier.width(14.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Nova.Text, fontWeight = if (hyper) FontWeight.Medium else FontWeight.SemiBold, fontSize = if (hyper) 16.sp else 15.sp)
            if (subtitle != null) Text(subtitle, color = Nova.TextDim, fontSize = if (hyper) 13.sp else 12.sp, lineHeight = 17.sp)
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(value, color = Nova.TextDim, fontSize = 14.sp, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.widthIn(max = 140.dp))
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        } else if (onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ChevronRight, null, tint = Nova.TextFaint)
        }
    }
}

/** A radio mark for single-choice rows. */
@Composable
fun RadioMark(on: Boolean) {
    Box(
        Modifier.size(22.dp).clip(CircleShape)
            .background(if (on) Nova.Accent else Color.Transparent)
            .border(2.dp, if (on) Nova.Accent else Nova.TextFaint, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(Icons.Rounded.Check, null, tint = Nova.OnAccent, modifier = Modifier.size(14.dp)) }
}

/** A small drawing of each look, so you can see it before picking. */
@Composable
private fun StylePreview(modifier: Modifier, style: UiStyle, selected: Boolean, onClick: () -> Unit) {
    val light = Nova.Light
    val p = when (style) {
        UiStyle.HYPEROS -> if (light) HyperLightPalette else HyperDarkPalette
        UiStyle.STANDARD -> if (light) NovaLightPalette else NovaDarkPalette
    }
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Nova.Accent else Nova.Stroke, shape)
            .background(Nova.Card)
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (style == UiStyle.HYPEROS) Brush.linearGradient(listOf(p.bgTop, p.bgTop)) else Brush.verticalGradient(listOf(p.bgTop, p.bgBottom)))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (style == UiStyle.HYPEROS) {
                Text("3.0", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterHorizontally))
                Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(5.dp)).background(p.card))
                Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(p.accent))
            } else {
                Box(Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(p.hero)).border(1.dp, p.stroke, RoundedCornerShape(8.dp)))
                Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Brush.horizontalGradient(listOf(p.accent, p.accent2))))
                Box(Modifier.fillMaxWidth(0.6f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(p.cardHigh))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(style.label, color = Nova.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(style.description, color = Nova.TextDim, fontSize = 11.sp, maxLines = 2, lineHeight = 14.sp)
    }
}
