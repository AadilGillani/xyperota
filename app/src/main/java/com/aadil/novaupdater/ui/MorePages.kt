package com.aadil.novaupdater.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.data.MainViewModel
import com.aadil.novaupdater.tools.BatteryEntry
import com.aadil.novaupdater.tools.BatteryLogWorker
import com.aadil.novaupdater.tools.BatteryStats
import com.aadil.novaupdater.tools.BatteryDiagnostics
import com.aadil.novaupdater.tools.BatteryLog
import com.aadil.novaupdater.tools.LiveBattery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import com.aadil.novaupdater.tools.PhoneSpec
import com.aadil.novaupdater.tools.Phones
import com.aadil.novaupdater.tools.SecretCode
import com.aadil.novaupdater.tools.SecretCodes
import com.aadil.novaupdater.tools.ShellBridge

// ---------------------------------------------------------------- Secret codes

@Composable
fun SecretCodesPage(vm: MainViewModel) {
    val context = LocalContext.current
    val data = remember { SecretCodes.load(context) }
    var confirm by remember { mutableStateOf<SecretCode?>(null) }
    fun copy(c: SecretCode) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("code", c.code))
        vm.toast("Copied ${c.code}. Paste it in Xiaomi's Phone app keypad.")
    }
    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null }, containerColor = Nova.BgBottom,
            icon = { Icon(Icons.Rounded.Warning, null, tint = Nova.Red) },
            title = { Text(if (c.danger) "This code can erase your phone" else "This code changes a setting", color = Nova.Text) },
            text = { Text(c.detail.ifEmpty { c.what } + if (c.danger) "\n\nBack up first. Use Settings to reset a phone instead, where you get a warning." else "", color = Nova.TextDim) },
            confirmButton = { TextButton(onClick = { copy(c); confirm = null }) { Text("Copy anyway", color = if (c.danger) Nova.Red else Nova.Accent) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            NoteBox("XyperOTA only shows and copies codes; it never dials them. Type a code in Xiaomi's own Phone app. Back up before trying codes, and note Xiaomi turns some off in updates.", Nova.Amber)
            Spacer(Modifier.height(6.dp))
        }
        if (data == null) item { Text("Couldn't load the code list.", color = Nova.TextDim) }
        data?.groups?.forEach { g ->
            item(key = g.id) {
                SectionHeader(g.title, g.codes.size, if (g.id == "danger") Nova.Red else if (g.id == "settings") Nova.Amber else Nova.Accent)
                Text(g.intro, color = Nova.TextDim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                g.codes.forEach { c ->
                    val border = when { c.danger -> Nova.Red; c.caution -> Nova.Amber; else -> Nova.Stroke }
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Nova.Card)
                            .border(if (c.danger) 2.dp else 1.dp, border, RoundedCornerShape(18.dp)).padding(14.dp),
                    ) {
                        if (c.danger) Text("Erases your phone", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Nova.Red).padding(horizontal = 8.dp, vertical = 3.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.code, color = if (c.danger) Nova.Red else Nova.Accent, fontFamily = Nova.Mono, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                Text(c.what, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                            }
                            Icon(Icons.Rounded.ContentCopy, "Copy", tint = Nova.TextDim,
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { if (c.danger || c.caution) confirm = c else copy(c) }.padding(10.dp))
                        }
                        if (c.detail.isNotEmpty()) Text(c.detail, color = Nova.TextDim, fontSize = 13.sp)
                        Text("Listed by ${c.sources.size} guides", color = Nova.TextFaint, fontSize = 11.sp)
                    }
                }
            }
        }
        data?.let { d ->
            item {
                SectionHeader("Left out on purpose", color = Nova.TextFaint)
                d.leftOut.forEach { Text("• $it", color = Nova.TextDim, fontSize = 13.sp) }
                Spacer(Modifier.height(6.dp))
                Text("Other brands' codes found in online charts don't work on Xiaomi:", color = Nova.TextDim, fontSize = 13.sp)
                d.otherBrands.forEach { (code, what) -> Text("• $code: $what", color = Nova.TextFaint, fontSize = 12.sp) }
                Spacer(Modifier.height(8.dp))
                Text("Checked ${d.checked}. Sources: " + d.sources.values.joinToString("; "), color = Nova.TextFaint, fontSize = 11.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- Phones, rankings and comparison

private enum class Rank(val label: String) { NEWEST("Newest"), PERFORMANCE("Performance"), BATTERY("Battery"), CHARGING("Charging"), SUPPORT("Updates"), SCREEN("Screen") }

@Composable
fun PhonesPage(vm: MainViewModel) {
    val context = LocalContext.current
    val phones = remember { Phones.load(context) }
    var rank by remember { mutableStateOf(Rank.NEWEST) }
    var open by remember { mutableStateOf<PhoneSpec?>(null) }
    var compare by remember { mutableStateOf<List<PhoneSpec>>(emptyList()) }
    var showCompare by remember { mutableStateOf(false) }
    open?.let { p -> FullPage(p.name, { open = null }) { PhoneSheet(p) } }
    if (showCompare && compare.size >= 2) FullPage("Compare", { showCompare = false }) { CompareSheet(compare) }
    val sorted = when (rank) {
        Rank.NEWEST -> phones.sortedByDescending { it.launch ?: "" }
        Rank.PERFORMANCE -> phones.filter { it.antutu != null }.sortedByDescending { it.antutu }
        Rank.BATTERY -> phones.sortedByDescending { it.battery ?: 0 }
        Rank.CHARGING -> phones.sortedByDescending { it.wired ?: 0 }
        Rank.SUPPORT -> phones.filter { it.upgrades != null }.sortedByDescending { (it.upgrades ?: 0) * 10 + (it.security ?: 0) }
        Rank.SCREEN -> phones.sortedByDescending { (it.hz ?: 0) * 100 + ((it.size ?: 0.0) * 10).toInt() }
    }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            Text("Spec sheets shared with the XyperOTA website, written from makers' pages. Rankings use only the numbers we have; phones with no number for a ranking are left out of it.",
                color = Nova.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            val up = remember { com.aadil.novaupdater.tools.DeviceCodes.upcoming(context) }
            var showUp by remember { mutableStateOf(false) }
            if (up != null && up.phones.isNotEmpty()) {
                GlassCard(padding = PaddingValues(14.dp), onClick = { showUp = !showUp }) {
                    Text("Coming soon: ${up.phones.size} phones", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                    Text(if (showUp) "Not on sale yet, from public leaks and certifications. Specs aren't known yet." else up.phones.take(3).joinToString(", ") { it.name } + "…",
                        color = Nova.TextDim, fontSize = 12.sp)
                    if (showUp) up.phones.forEach { u ->
                        Text(u.name, color = Nova.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                        Text(listOfNotNull(u.codename, "Expected: " + u.expected.substringBefore(" ("), "How sure: ${u.confidence}").joinToString(" · "), color = Nova.TextDim, fontSize = 12.sp)
                    }
                    if (showUp) Text("Model numbers and sources are in Tools, Device codes AA to ZZ.", color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                }
                Spacer(Modifier.height(8.dp))
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Rank.entries.toList()) { r ->
                    val on = r == rank
                    Text(r.label, color = if (on) Color.White else Nova.TextDim, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Nova.Accent else Nova.Card).clickable { rank = r }
                            .padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
            if (compare.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                GlassCard(padding = PaddingValues(12.dp)) {
                    Text("Compare: " + compare.joinToString(" vs ") { it.name }, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 6.dp)) {
                        if (compare.size >= 2) Text("Show", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { showCompare = true })
                        Text("Clear", color = Nova.TextFaint, modifier = Modifier.clickable { compare = emptyList() })
                    }
                    if (compare.size < 3) Text(if (compare.size == 1) "Tap + on a second phone. You can compare up to 3." else "Tap + to add a third phone.", color = Nova.TextDim, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        items(sorted.size) { i ->
            val p = sorted[i]
            val value = when (rank) {
                Rank.NEWEST -> p.launch ?: ""
                Rank.PERFORMANCE -> "${((p.antutu ?: 0.0) * 100).toInt()} / 100"
                Rank.BATTERY -> p.battery?.let { "$it mAh" } ?: "?"
                Rank.CHARGING -> p.wired?.let { "${it}W" } ?: "?"
                Rank.SUPPORT -> "${p.upgrades ?: "?"} OS · ${p.security ?: "?"} yr security"
                Rank.SCREEN -> "${p.hz ?: "?"} Hz · ${p.size ?: "?"}\""
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Nova.Card).clickable { open = p }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                    Text(listOfNotNull(p.code, p.chip).joinToString(" · "), color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono)
                }
                Text(value, color = Nova.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text(if (p in compare) "✓" else "+", color = Nova.Accent, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                        compare = if (p in compare) compare - p else (compare + p).takeLast(3)
                    }.padding(horizontal = 8.dp))
            }
        }
    }
}

private fun specGroups(p: PhoneSpec): List<Pair<String, List<Pair<String, String?>>>> = listOf(
    "Launch" to listOf("Announced" to p.launch, "Software" to p.os, "Codename" to p.code),
    "Platform" to listOf("Chipset" to p.chip, "Performance" to p.antutu?.let { "${(it * 100).toInt()} / 100 (relative)" }),
    "Display" to listOf("Size" to p.size?.let { "$it inches" }, "Panel" to p.panel, "Refresh rate" to p.hz?.let { "$it Hz" }, "Resolution" to p.res),
    "Camera" to listOf("Main" to p.main, "Telephoto" to p.tele, "Ultrawide" to p.uw),
    "Battery" to listOf("Capacity" to p.battery?.let { "$it mAh" }, "Wired" to p.wired?.let { "${it}W" }, "Wireless" to p.wireless?.let { if (it == 0) "No" else "${it}W" }),
    "Updates" to listOf("OS upgrades" to p.upgrades?.toString(), "Security updates" to p.security?.let { "$it years" }),
)

@Composable
private fun PhoneSheet(p: PhoneSpec) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        specGroups(p).forEach { (title, rows) ->
            val shown = rows.filter { it.second != null }
            if (shown.isEmpty()) return@forEach
            SectionHeader(title, color = Nova.Accent)
            GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                shown.forEachIndexed { i, (k, v) ->
                    if (i > 0) ThinDivider()
                    Row(Modifier.padding(vertical = 9.dp)) {
                        Text(k, color = Nova.TextDim, fontSize = 13.sp, modifier = Modifier.width(120.dp))
                        Text(v ?: "", color = Nova.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        p.note?.let { Text(it, color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp)) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CompareSheet(list: List<PhoneSpec>) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Row(Modifier.padding(vertical = 6.dp)) {
            Spacer(Modifier.width(80.dp))
            list.forEach { Text(it.name, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f)) }
        }
        val groups = list.map { specGroups(it) }
        groups[0].forEachIndexed { gi, (title, rows) ->
            SectionHeader(title, color = Nova.Accent)
            GlassCard(padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                rows.forEachIndexed { i, (k, _) ->
                    if (i > 0) ThinDivider()
                    Row(Modifier.padding(vertical = 8.dp)) {
                        Text(k, color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.width(72.dp))
                        groups.forEach { g -> Text(g[gi].second[i].second ?: "–", color = Nova.Text, fontSize = 12.sp, modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- GCam finder

@Composable
fun GcamPage(vm: MainViewModel) {
    val context = LocalContext.current
    val cams = remember {
        runCatching {
            val cm = context.getSystemService(CameraManager::class.java)
            cm.cameraIdList.map { id ->
                val c = cm.getCameraCharacteristics(id)
                val facing = when (c.get(CameraCharacteristics.LENS_FACING)) { CameraCharacteristics.LENS_FACING_FRONT -> "Front"; CameraCharacteristics.LENS_FACING_BACK -> "Back"; else -> "Other" }
                val level = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "Legacy"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "Limited"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "Full"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "Level 3"
                    else -> "External"
                }
                Triple("$facing camera $id", level, level == "Full" || level == "Level 3")
            }
        }.getOrDefault(emptyList())
    }
    val soc = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
    val mtk = soc.contains("mediatek", true) || soc.startsWith("MT", true)
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            GlassCard {
                Text("Your phone", color = Nova.TextDim, fontSize = 12.sp)
                Text(soc, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (mtk) "MediaTek chip: fewer GCam ports work well. Look for ports that list MediaTek or your exact phone, and expect some cameras or modes to be missing."
                    else "Snapdragon chip: most GCam ports support it. Start with a stable version and the config file made for your phone, if there is one.",
                    color = Nova.TextDim, fontSize = 13.sp,
                )
            }
            SectionHeader("Camera2 API support", color = Nova.Cyan)
            GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                if (cams.isEmpty()) Text("Couldn't read the cameras.", color = Nova.TextDim, modifier = Modifier.padding(vertical = 10.dp))
                cams.forEachIndexed { i, (name, level, good) ->
                    if (i > 0) ThinDivider()
                    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, color = Nova.Text, modifier = Modifier.weight(1f))
                        StatusChip(level, if (good) Nova.Green else Nova.Amber)
                    }
                }
            }
            Text("GCam needs Full or Level 3 on the back camera for the best results.", color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            GradientButton("Find GCam versions", Modifier.fillMaxWidth()) {
                openSite(context, vm, com.aadil.novaupdater.tools.Site.url(context, "camera_finder"), "https://www.celsoazevedo.com/files/android/google-camera/dev-suggested/")
            }
            Text("Opens the GCam Hub's stable list in your browser, where each port's developer is credited. XyperOTA doesn't host GCam files, because they're modified Google apps.",
                color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

// ---------------------------------------------------------------- Battery

@Composable
fun BatteryPage2(vm: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    val entries by produceState<List<BatteryEntry>>(emptyList(), refresh) {
        value = withContext(Dispatchers.IO) { vm.batteryLog() }
    }
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    val live by produceState<LiveBattery?>(null, refresh, lifecycle) {
        suspend fun update() {
            value = withContext(Dispatchers.IO) { BatteryDiagnostics.read(context) }
        }
        if (lifecycle == null) update() else lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                update()
                delay(5000)
            }
        }
    }
    val prefs = remember { context.getSharedPreferences("tools", Context.MODE_PRIVATE) }
    var logging by remember { mutableStateOf(prefs.getBoolean("battery_log", false)) }
    var confirmClear by remember { mutableStateOf(false) }
    val shizuku by vm.shizuku.collectAsState()
    val pm = remember { context.getSystemService(PowerManager::class.java) }
    var saver by remember { mutableStateOf(pm?.isPowerSaveMode == true) }
    LaunchedEffect(Unit) { vm.recordBattery(); refresh++; vm.refreshShizuku() }
    val health by produceState<Pair<Int, String>?>(null, shizuku, refresh) {
        value = withContext(Dispatchers.IO) { BatteryStats.healthPercent() }
            ?.let { it to "Full-charge capacity / design capacity from battery driver" }
            ?: BatteryStats.healthViaShell(context)
    }
    val n = "Not reported"
    val recent = entries.filter { it.time > System.currentTimeMillis() - 36 * 3600 * 1000L }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            GlassCard {
                Text("Battery now", color = Nova.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(live?.level?.let { "$it%" } ?: "—", color = Nova.Text, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                Text(live?.status ?: "Reading Android battery state…", color = Nova.TextDim, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                InfoRow("Capacity health", health?.first?.let { "$it%" } ?: n)
                health?.let {
                    Text(it.second + ". OEM Settings may report a different value.", color = Nova.TextDim, fontSize = 12.sp)
                }
                if (health == null) {
                    Text(if (ShellBridge.SUPPORTED) "Capacity health is not shared by Android's ordinary battery API. Connect Shizuku / wireless ADB below to try a read-only driver measurement." else
                        "Capacity health is not shared by Android's ordinary battery API. If your phone supports it, check Settings > Battery > Battery protection.",
                        color = Nova.TextDim, fontSize = 12.sp)
                }
                InfoRow("Battery condition", live?.condition ?: n)
                Text("Battery condition (e.g. Good or Overheating) is an Android status, not a capacity-health percentage.",
                    color = Nova.TextDim, fontSize = 11.sp)
                InfoRow("Temperature", live?.temperatureC?.let { "%.1f °C".format(it) } ?: n,
                    if ((live?.temperatureC ?: 0f) >= 40) Nova.Amber else Nova.Text)
                InfoRow("Cycle count", live?.cycleCount?.toString() ?: n)
                InfoRow("Observed charge starts today", if (entries.isEmpty()) "No history" else BatteryStats.chargesToday(entries).toString())
                Text("The count is based on recordings, not every physical charging session. Missing samples can miss charge starts.",
                    color = Nova.TextDim, fontSize = 11.sp)
                Spacer(Modifier.height(8.dp))
                OutlineButton("Refresh health and record sample", Modifier.fillMaxWidth()) {
                    scope.launch { vm.recordBattery(); vm.refreshShizuku(); refresh++ }
                }
            }
            if (ShellBridge.SUPPORTED && shizuku != 2) { Spacer(Modifier.height(10.dp)); ConnectionCard(vm) }
            BatteryLiveCard(live)
            SectionHeader("Battery level · recorded history", color = Nova.Green)
            GlassCard {
                BatteryChart(recent)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Text("● Battery use", color = Nova.Accent, fontSize = 12.sp)
                    Text("● Charging / full", color = Nova.Green, fontSize = 12.sp)
                }
                InfoRow("Samples in last 36 h", recent.size.toString())
                if (recent.isNotEmpty()) {
                    InfoRow("Lowest recorded level", "${recent.minOf { it.level }}%")
                    InfoRow("Highest recorded temperature", "%.1f °C".format(recent.maxOf { it.tempC }))
                    InfoRow("Temperature average", "%.1f °C".format(recent.map { it.tempC }.average()))
                }
                if (recent.size < 3) Text("The graph fills in as XyperOTA records your battery. Turn on recording below.", color = Nova.TextDim, fontSize = 12.sp)
            }
            Spacer(Modifier.height(10.dp))
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Record in the background", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text("About every 15 minutes (Android may delay it). Local history only.", color = Nova.TextDim, fontSize = 12.sp)
                    }
                    NovaSwitch(logging, { on -> logging = on; prefs.edit().putBoolean("battery_log", on).apply(); BatteryLogWorker.set(context, on) },
                        colors = SwitchDefaults.colors(checkedTrackColor = Nova.Green))
                }
                Spacer(Modifier.height(8.dp))
                OutlineButton("Clear local battery history", Modifier.fillMaxWidth()) { confirmClear = true }
            }
            BatteryBugreportCard()
            SectionHeader("Battery saver", color = Nova.Amber)
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Battery saver", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text(if (ShellBridge.SUPPORTED) "Switches Android's battery saver. Needs Shizuku or wireless ADB." else "Opens Battery settings.",
                            color = Nova.TextDim, fontSize = 12.sp)
                    }
                    NovaSwitch(saver, { on ->
                        if (ShellBridge.SUPPORTED && shizuku == 2) { vm.setBatterySaver(on); saver = on }
                        else runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }, colors = SwitchDefaults.colors(checkedTrackColor = Nova.Amber))
                }
                Spacer(Modifier.height(8.dp))
                OutlineButton("Ultra battery saver and battery settings", Modifier.fillMaxWidth()) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                Text("Ultra battery saver is Xiaomi's own mode; other apps can't switch it, so this opens Battery settings.",
                    color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear local battery history?") },
        text = { Text("Deletes XyperOTA's recorded battery samples only. Android's own battery stats are unchanged. New samples may be recorded if logging is on.") },
        confirmButton = { TextButton(onClick = {
            confirmClear = false
            scope.launch {
                val cleared = withContext(Dispatchers.IO) { BatteryLog.clear(context) }
                vm.toast(if (cleared) "Local history cleared." else "Could not clear local history.")
                refresh++
            }
        }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun BatteryChart(entries: List<BatteryEntry>) {
    val use = Nova.Accent; val chg = Nova.Green; val grid = Nova.Stroke
    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        for (i in 0..4) { val y = size.height * i / 4; drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f) }
        if (entries.size < 2) return@Canvas
        val t0 = entries.first().time; val duration = (entries.last().time - t0).coerceAtLeast(1L)
        fun pt(e: BatteryEntry) = Offset(((e.time - t0).toDouble() / duration).toFloat().coerceIn(0f, 1f) * size.width,
            size.height * (1 - e.level.coerceIn(0, 100) / 100f))
        for (i in 1 until entries.size) {
            val a = entries[i - 1]; val b = entries[i]
            drawLine(if (b.charging) chg else use, pt(a), pt(b), 5f)
        }
        val path = Path().apply {
            moveTo(pt(entries.first()).x, size.height)
            entries.forEach { lineTo(pt(it).x, pt(it).y) }
            lineTo(pt(entries.last()).x, size.height); close()
        }
        drawPath(path, use.copy(alpha = 0.12f))
        drawCircle(if (entries.last().charging) chg else use, 9f, pt(entries.last()), style = Stroke(4f))
    }
}
