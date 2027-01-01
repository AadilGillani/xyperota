package com.aadil.novaupdater.ui

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.aadil.novaupdater.core.DeviceInfo
import com.aadil.novaupdater.data.MainViewModel
import com.aadil.novaupdater.tools.*

internal fun capacityHighlight(maker: Int?, measured: String?, charge: Int?): Pair<String, String>? {
    maker?.takeIf { it > 0 }?.let { return "Rated battery" to "$it mAh" }
    measured?.substringBefore(" mAh")?.toIntOrNull()?.takeIf { it > 0 }?.let {
        return "Design capacity" to "$it mAh"
    }
    return charge?.takeIf { it in 0..100 }?.let { "Charge now" to "$it%" }
}

internal fun profileFor(d: DeviceInfo, list: List<PhoneSpec>): PhoneSpec? {
    if (!d.isXiaomiFamily) return null
    if (d.firmwareCodename == "moon" && !d.model.equals("2404ARN45A", true) &&
        !d.marketName.equals("Redmi 13", true)) return null
    return list.singleOrNull { it.code?.equals(d.firmwareCodename, true) == true }
}

private fun sections(read: List<SpecGroup>, profile: PhoneSpec?, end: String?): List<SpecGroup> {
    val groups = read.associate { it.title to it.rows }.toMutableMap()
    fun add(title: String, vararg pairs: Pair<String, String?>) {
        val extra = pairs.mapNotNull { (key, v) -> v?.let { "$key · Xiaomi" to it } }
        if (extra.isNotEmpty()) groups[title] = extra + groups[title].orEmpty().filterNot {
            title == "Battery" && it.second.startsWith("Not reported")
        }
    }
    profile?.let { p ->
        add("Launch & body", "Launch" to p.launch, "Original software" to p.os)
        add("Display", "Panel" to p.panel, "Diagonal" to p.size?.let { "$it inches" },
            "Resolution" to p.res, "Maximum refresh" to p.hz?.let { "$it Hz" })
        add("Platform", "Chipset" to p.chip)
        add("Camera", "Main sensor" to p.main, "Ultrawide" to p.uw, "Telephoto" to p.tele)
        add("Battery", "Typical capacity" to p.battery?.let { "$it mAh" }, "Wired" to p.wired?.let { "$it W" },
            "Wireless" to p.wireless?.let { if (it > 0) "$it W" else "No" })
        add("Updates", "OS upgrades" to p.upgrades?.toString(), "Security support" to p.security?.let { "$it years" })
    }
    if (end != null) groups["Updates"] = groups["Updates"].orEmpty() + ("Support end · tracker" to end)
    return listOf("Launch & body", "Display", "Camera", "Battery", "Platform", "Memory", "Network",
        "Connectivity", "Features", "Updates").mapNotNull { title -> groups[title]?.let { SpecGroup(title, it) } }
}

@Composable
internal fun SpecsPage(vm: MainViewModel) {
    val d = vm.device
    val context = LocalContext.current
    val life by vm.lifecycle.collectAsState()
    LaunchedEffect(Unit) { vm.loadLifecycle() }
    val read by produceState<List<SpecGroup>?>(null, d) { value = vm.specSheet() }
    val known = remember(d) { profileFor(d, Phones.load(context)) }
    val charge = remember {
        runCatching {
            val info = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val scale = info?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val level = info?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            if (scale > 0 && level in 0..scale) level * 100 / scale else null
        }.getOrNull()
    }
    val specs = remember(read, known, life?.eolDate) { sections(read.orEmpty(), known, life?.eolDate) }
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = specs.mapNotNull { g ->
        val rows = if (g.title.contains(query.trim(), true)) g.rows else g.rows.filter { (key, value) ->
            key.contains(query.trim(), true) || value.contains(query.trim(), true)
        }
        rows.takeIf { it.isNotEmpty() }?.let { SpecGroup(g.title, it) }
    }
    val flat = read.orEmpty().flatMap { it.rows }.toMap()
    val highlights = listOfNotNull(
        known?.size?.let { "Display" to "$it″" } ?: flat["Size"]?.let { "Display" to it.removePrefix("about ") },
        known?.main?.let { "Main sensor" to it.substringBefore(",") }
            ?: flat.entries.firstOrNull { it.key.startsWith("Back ") }?.let { "Camera output" to it.value.substringBefore(",") },
        flat["RAM available to Android"]?.let { "Android RAM" to it },
        capacityHighlight(known?.battery, flat["Capacity"], charge)
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            GlassCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!roomyText()) life?.photo?.let { url ->
                        RemoteImage(url, { vm.screenshotBytes(it) }, Modifier.width(62.dp).height(94.dp),
                            androidx.compose.ui.layout.ContentScale.Fit)
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(d.marketName, fontSize = 22.sp, color = Nova.Text, fontWeight = FontWeight.Bold)
                        Text("${d.model} · ${d.codename}", color = Nova.TextDim, fontSize = 13.sp)
                        SelectionContainer { Text(d.romBuild.raw, fontFamily = Nova.Mono, color = Nova.Text, fontSize = 13.sp) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                BoxWithConstraints {
                    val count = when { roomyText() || maxWidth < 260.dp -> 1; maxWidth >= 600.dp -> 4; else -> 2 }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        highlights.chunked(count).forEach { line ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                line.forEach { (title, value) ->
                                    val box = Modifier.weight(1f).clip(RoundedCornerShape(15.dp)).background(Nova.CardHigh).padding(12.dp)
                                    Column(box) {
                                        Text(title, color = Nova.TextDim, fontSize = 12.sp)
                                        Text(value, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                val link = when (known?.code) {
                    "moon" -> "https://www.mi.com/global/product/redmi-13/specs/"
                    "sapphire" -> "https://www.mi.com/pk/product/redmi-note-13/specs/"
                    "emerald" -> "https://www.mi.com/global/product/redmi-note-13-pro/specs/"
                    else -> null
                }
                if (link != null) TextButton(onClick = { openUrl(context, link) }) { Text("View Xiaomi specifications", color = Nova.Text) }
            }
        }
        item {
            OutlinedTextField(query, { query = it.take(80) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Rounded.Search, null) }, label = { Text("Find a specification") },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") } })
            Text("Xiaomi labels mark published specifications. Android reports the other hardware readings.",
                color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
        if (read == null) item { Text("Reading device details…", color = Nova.TextDim) }
        else if (filtered.isEmpty()) item { Text(if (query.isBlank()) "Device details unavailable" else "No matching specifications", color = Nova.Text) }
        items(filtered, key = { it.title }) { group ->
            var expanded by rememberSaveable(group.title) { mutableStateOf(true) }
            GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable { expanded = !expanded },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(group.title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Nova.Text)
                    Icon(if (expanded || query.isNotBlank()) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        if (expanded) "Collapse" else "Expand", tint = Nova.Accent)
                }
                if (expanded || query.isNotBlank()) group.rows.forEach { (key, value) ->
                    HorizontalDivider(color = Nova.Stroke)
                    SelectionContainer { InfoRow(key, value) }
                }
            }
        }
    }
}
