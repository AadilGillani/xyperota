package com.aadil.novaupdater.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Upcoming
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.data.MainViewModel
import com.aadil.novaupdater.tools.CheckLevel
import com.aadil.novaupdater.tools.DeviceCheck
import com.aadil.novaupdater.tools.HiddenSettings
import com.aadil.novaupdater.tools.Safety
import com.aadil.novaupdater.tools.ShellBridge

private enum class ToolPage { CHECK, HIDDEN, UPCOMING, DEBLOAT, DIALER, CHANGES }

@Composable
fun ToolsScreen(vm: MainViewModel) {
    var page by rememberSaveable { mutableStateOf<ToolPage?>(null) }
    BackHandler(enabled = page != null) { page = null }
    when (page) {
        null -> ToolsHome(vm) { page = it }
        ToolPage.CHECK -> SubPage("Device check", { page = null }) { DeviceCheckPage(vm) }
        ToolPage.HIDDEN -> SubPage("Hidden settings", { page = null }) { HiddenPage() }
        ToolPage.UPCOMING -> SubPage("Upcoming updates", { page = null }) { UpcomingPage(vm) }
        ToolPage.DEBLOAT -> SubPage("Debloater", { page = null }) { DebloatPage(vm) }
        ToolPage.DIALER -> SubPage("Phone app", { page = null }) { DialerPage(vm) }
        ToolPage.CHANGES -> SubPage("App changes", { page = null }) { ChangesScreen(vm) }
    }
}

@Composable
private fun ToolsHome(vm: MainViewModel, open: (ToolPage) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 32.dp)) {
        item {
            ScreenHeader("Tools", "Extras for HyperOS & MIUI phones")
            ToolCard(Icons.Rounded.HealthAndSafety, Nova.Green, "Device check", "Bootloader, root, patch age, battery and storage") { open(ToolPage.CHECK) }
            ToolCard(Icons.Rounded.Upcoming, Nova.Accent, "Upcoming updates", "Which new HyperOS and Android versions list your phone, plus tracker alerts") { open(ToolPage.UPCOMING) }
            ToolCard(Icons.Rounded.VisibilityOff, Nova.Accent2, "Hidden settings", "Shortcuts to settings screens your phone has but hides") { open(ToolPage.HIDDEN) }
            ToolCard(Icons.Rounded.CleaningServices, Nova.Amber, "Debloater", if (ShellBridge.SUPPORTED) "Turn off preinstalled apps safely, with one-tap restore (needs Shizuku)" else "Available in the GitHub edition") { open(ToolPage.DEBLOAT) }
            ToolCard(Icons.Rounded.Call, Nova.Cyan, "Phone app", "Switch between the Xiaomi and Google phone apps") { open(ToolPage.DIALER) }
            ToolCard(Icons.Rounded.Difference, Nova.Accent, "App changes", "What each app update changed inside the app") { open(ToolPage.CHANGES) }
            ToolCard(Icons.Rounded.ViewCarousel, Nova.TextDim, "Recents style", "If your phone offers it, it's in Home screen settings under Hidden settings") { open(ToolPage.HIDDEN) }
        }
    }
}

@Composable
private fun ToolCard(icon: ImageVector, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    GlassCard(modifier = Modifier.padding(vertical = 5.dp), padding = PaddingValues(16.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(subtitle, color = Nova.TextDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = Nova.TextFaint)
        }
    }
}

@Composable
private fun SubPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Nova.Text) }
            Text(title, color = Nova.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

// ---------------------------------------------------------------- Device check

@Composable
private fun DeviceCheckPage(vm: MainViewModel) {
    val list by vm.checks.collectAsState()
    LaunchedEffect(Unit) { vm.runDeviceCheck() }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            val score = DeviceCheck.score(list)
            GlassCard(brush = Nova.heroGradient) {
                Text("$score", color = Nova.Text, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text("out of 100 on the security checks", color = Nova.TextDim, fontSize = 13.sp)
                Text("Read-only: nothing on your phone is changed.", color = Nova.TextFaint, fontSize = 11.sp)
            }
            Spacer(Modifier.height(10.dp))
        }
        items(list, key = { it.title }) { c ->
            val color = when (c.level) { CheckLevel.GOOD -> Nova.Green; CheckLevel.WARN -> Nova.Amber; CheckLevel.INFO -> Nova.Accent }
            GlassCard(modifier = Modifier.padding(vertical = 4.dp), padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.title, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        c.note?.let { Text(it, color = Nova.TextDim, fontSize = 12.sp) }
                    }
                    Text(c.value, color = color, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Hidden settings

@Composable
private fun HiddenPage() {
    val context = LocalContext.current
    val list = remember { HiddenSettings.available(context) }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            Text(
                "Only screens your phone lets other apps open are shown. They're your phone's own settings.",
                color = Nova.TextDim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp),
            )
            if (list.isEmpty()) NoteBox("No extra settings screens were found on this phone.", Nova.Accent)
        }
        items(list, key = { it.title }) { s ->
            ToolCard(Icons.Rounded.Search, Nova.Accent2, s.title, s.description) { HiddenSettings.open(context, s) }
        }
    }
}

// ---------------------------------------------------------------- Upcoming updates + tracker alerts

@Composable
private fun UpcomingPage(vm: MainViewModel) {
    val elig by vm.eligibility.collectAsState()
    val alerts by vm.alerts.collectAsState()
    val system by vm.system.collectAsState()
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setTrackerAlerts(granted)
    }
    LaunchedEffect(Unit) { vm.loadEligibility() }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            GlassCard {
                Text("Your phone (${vm.device.codename})", color = Nova.TextDim, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                if (elig.isEmpty()) Text("Checking the published lists…", color = Nova.TextDim)
                elig.forEach { (label, on) ->
                    InfoRow(
                        label,
                        when (on) { true -> "Listed"; false -> "Not listed yet"; null -> "Couldn't check" },
                        when (on) { true -> Nova.Green; false -> Nova.TextDim; null -> Nova.Amber },
                    )
                }
                system.firmware?.newestAnywhere?.let {
                    InfoRow("Newest build seen", "${it.osLabel} (${it.regionName})")
                }
            }
            Spacer(Modifier.height(12.dp))
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.NotificationsActive, null, tint = Nova.Accent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Tracker alerts", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Checks the public build tracker every 30 minutes and notifies you when a new build for your phone is listed, with its page.",
                            color = Nova.TextDim, fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = alerts,
                        onCheckedChange = { on ->
                            if (on && Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else vm.setTrackerAlerts(on)
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = Nova.Accent),
                    )
                }
            }
            Text(
                "Source: MobileOS Updates, a public, fan-made build tracker. Turbo Enhancer doesn't ask Xiaomi's servers about builds that aren't public.",
                color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- Debloater

@Composable
private fun DebloatPage(vm: MainViewModel) {
    val rows by vm.debloat.collectAsState()
    val shizuku by vm.shizuku.collectAsState()
    var filter by remember { mutableStateOf<Safety?>(null) }
    LaunchedEffect(Unit) { vm.refreshDebloat() }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            when {
                !ShellBridge.SUPPORTED -> NoteBox("The debloater is part of the GitHub edition, because it needs Shizuku.", Nova.Accent)
                shizuku == 0 -> NoteBox("Start Shizuku first (it's a free app that gives ADB-level access without root), then come back.", Nova.Amber)
                shizuku == 1 -> GradientButton("Allow Turbo Enhancer in Shizuku", Modifier.fillMaxWidth()) { vm.requestShizuku() }
                else -> NoteBox("Apps are turned off, not deleted. Turn any of them back on here, or restore them all at once.", Nova.Green)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterPill("All", filter == null) { filter = null }
                Safety.entries.filter { it != Safety.UNSAFE }.forEach { s -> FilterPill(s.label, filter == s) { filter = s } }
            }
            if (rows.any { it.disabledByUs }) {
                Spacer(Modifier.height(10.dp))
                OutlineButton("Restore everything I turned off", Modifier.fillMaxWidth()) { vm.restoreAllDebloated() }
            }
            Spacer(Modifier.height(6.dp))
        }
        items(rows.filter { filter == null || it.entry.safety == filter }, key = { it.entry.pkg }) { r ->
            val color = when (r.entry.safety) {
                Safety.RECOMMENDED -> Nova.Green
                Safety.ADVANCED -> Nova.Accent
                Safety.EXPERT -> Nova.Amber
                Safety.UNSAFE -> Nova.Red
            }
            GlassCard(modifier = Modifier.padding(vertical = 4.dp), padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(r.entry.pkg, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.entry.name, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text(r.entry.safety.label, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(r.entry.note, color = Nova.TextDim, fontSize = 12.sp)
                    }
                    if (r.entry.safety == Safety.UNSAFE) {
                        Text("Protected", color = Nova.TextFaint, fontSize = 12.sp)
                    } else {
                        Switch(
                            checked = r.enabled,
                            enabled = shizuku == 2,
                            onCheckedChange = { vm.setAppEnabled(r, it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Nova.Green),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label, maxLines = 1,
        color = if (on) Color.White else Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (on) Nova.Accent else Nova.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

// ---------------------------------------------------------------- Phone app

@Composable
private fun DialerPage(vm: MainViewModel) {
    val context = LocalContext.current
    val shizuku by vm.shizuku.collectAsState()
    var current by remember { mutableStateOf(vm.currentDialer()) }
    LaunchedEffect(Unit) { vm.refreshShizuku() }
    val pm = context.packageManager
    fun installed(p: String) = pm.getLaunchIntentForPackage(p) != null
    val xiaomi = "com.android.contacts"
    val google = "com.google.android.dialer"
    Column(Modifier.padding(horizontal = 18.dp)) {
        GlassCard {
            InfoRow("Current phone app", when (current) { xiaomi -> "Xiaomi"; google -> "Google"; null -> "Unknown"; else -> current ?: "" })
            InfoRow("Xiaomi phone app", if (installed(xiaomi)) "Installed" else "Not installed")
            InfoRow("Google phone app", if (installed(google)) "Installed" else "Not installed")
        }
        Spacer(Modifier.height(12.dp))
        if (ShellBridge.SUPPORTED && shizuku == 2) {
            if (installed(xiaomi)) GradientButton("Use the Xiaomi phone app", Modifier.fillMaxWidth()) {
                vm.setDialer(xiaomi); current = xiaomi
            }
            Spacer(Modifier.height(8.dp))
            if (installed(google)) OutlineButton("Use the Google phone app", Modifier.fillMaxWidth()) {
                vm.setDialer(google); current = google
            }
        } else {
            OutlineButton("Open default apps", Modifier.fillMaxWidth()) {
                HiddenSettings.available(context).firstOrNull { it.title == "Default apps" }?.let { HiddenSettings.open(context, it) }
            }
            Text(
                "Pick the phone app under Default apps. With Shizuku (GitHub edition), Turbo Enhancer can switch it in one tap.",
                color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (!installed(xiaomi)) {
            Text(
                "The Xiaomi phone app isn't on this phone. If MobileOS Updates lists it for your region, install it from System updates first.",
                color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}
