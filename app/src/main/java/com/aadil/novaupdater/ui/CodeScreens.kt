package com.aadil.novaupdater.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.data.MainViewModel
import com.aadil.novaupdater.tools.Codenames
import com.aadil.novaupdater.tools.DeviceCode
import com.aadil.novaupdater.tools.DeviceCodes

/** AA–ZZ grid of the two-letter device codes in Xiaomi build numbers: which are taken, and by which phones. */
@Composable
fun DeviceCodesPage(vm: MainViewModel) {
    val codes by produceState<Map<String, DeviceCode>?>(null) { value = vm.deviceCodes() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val upcoming = remember { com.aadil.novaupdater.tools.DeviceCodes.upcoming(ctx) }
    var openPhone by remember { mutableStateOf<String?>(null) }
    val mine = vm.device.romBuild.deviceCode
    var picked by remember { mutableStateOf<String?>(mine.ifEmpty { null }) }
    var letter by remember { mutableStateOf(mine.firstOrNull() ?: 'A') }
    val known = codes.orEmpty()
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            Text("Every Xiaomi build carries a two-letter device code, like KH in V13.0.2.0.SKHMIXM (POCO F3 / Redmi K40). " +
                "Your phone's code is ${mine.ifEmpty { "unknown" }}.", color = Nova.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            val used = known.values.count { it.phones.isNotEmpty() }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusChip("$used used", Nova.Accent)
                StatusChip("${676 - used} free or unknown", Nova.TextDim)
            }
            Spacer(Modifier.height(6.dp))
            Text("Orange squares are codes of phones not on sale yet. An orange outline marks a free code that's most likely to go to the next phones, which is an estimate.",
                color = Nova.TextFaint, fontSize = 12.sp)
            if (known.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                NoteBox("The full code list is still being put together from public sources. It arrives in the next build; your own code is shown now.", Nova.Accent)
            }
            Spacer(Modifier.height(10.dp))
            // First letter picker
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(('A'..'Z').toList()) { c ->
                    val on = c == letter
                    Text("$c", color = if (on) androidx.compose.ui.graphics.Color.White else Nova.TextDim, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) Nova.Accent else Nova.Card)
                            .clickable { letter = c }.padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            val row = ('A'..'Z').map { "$letter$it" }
            row.chunked(6).forEach { chunk ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 3.dp)) {
                    chunk.forEach { code ->
                        val used1 = known[code]?.phones?.isNotEmpty() == true || code == mine
                        val isMine = code == mine
                        val soon = known[code]?.upcoming?.isNotEmpty() == true
                        val likely = !used1 && known[code]?.estimate == "Most likely"
                        Box(
                            Modifier.weight(1f).aspectRatio(1.3f).clip(RoundedCornerShape(12.dp))
                                .background(when { soon -> Nova.Amber.copy(alpha = 0.25f); used1 -> Nova.Accent.copy(alpha = 0.22f); else -> Nova.Card })
                                .then(if (likely) Modifier.border(1.dp, Nova.Amber.copy(alpha = 0.6f), RoundedCornerShape(12.dp)) else Modifier)
                                .then(if (isMine) Modifier.border(2.dp, Nova.Green, RoundedCornerShape(12.dp)) else Modifier)
                                .clickable { picked = code },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(code, color = if (used1) Nova.Text else Nova.TextFaint, fontWeight = FontWeight.Bold, fontFamily = Nova.Mono)
                        }
                    }
                    repeat(6 - chunk.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(12.dp))
            picked?.let { code ->
                GlassCard {
                    Text("Code $code", color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    val phones = known[code]?.phones.orEmpty()
                    if (code == mine) Text("Your phone: ${vm.device.marketName} (${vm.device.codename})", color = Nova.Green)
                    val dc = known[code]
                    dc?.upcoming?.forEach { u -> Text("Coming: $u", color = Nova.Amber, fontWeight = FontWeight.SemiBold) }
                    if (phones.isEmpty() && code != mine) {
                        Text("No phone known with this code yet.", color = Nova.TextDim)
                        dc?.estimate?.let { e ->
                            Text("Chance it goes to an upcoming phone: $e. This is an estimate from how Xiaomi gave out recent codes, not a leak.",
                                color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    phones.forEach { p ->
                        Spacer(Modifier.height(6.dp))
                        Text(p.name, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text(listOfNotNull(p.codename, p.extra).joinToString(" · "), color = Nova.TextDim, fontSize = 12.sp)
                    }
                }
            }
        }
        upcoming?.let { up ->
            item {
                SectionHeader("Upcoming phones", up.phones.size, Nova.Amber)
                Text("Not on sale yet, or on sale only in China so far, as of ${up.built}. Every line comes from a named public source. " +
                    "A code shows as not public yet until a real build carries it; we never guess one.", color = Nova.TextDim, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
            }
            items(up.phones.size) { i ->
                val p = up.phones[i]
                val open = openPhone == p.name
                GlassCard(modifier = Modifier.padding(vertical = 4.dp), onClick = { openPhone = if (open) null else p.name }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(listOfNotNull(p.codename, p.expected.substringBefore(" (").takeIf { it.isNotBlank() }).joinToString(" · "),
                                color = Nova.TextDim, fontSize = 12.sp, maxLines = 2)
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusChip(p.deviceCode ?: "Not public yet", if (p.deviceCode != null) Nova.Accent else Nova.TextDim)
                    }
                    if (open) {
                        Spacer(Modifier.height(8.dp))
                        InfoRow("Device code", p.deviceCode ?: "Not public yet")
                        InfoRow("How sure", p.confidence)
                        InfoRow("Status", p.status)
                        InfoRow("Expected", p.expected)
                        if (p.models.isNotEmpty()) InfoRow("Model numbers", p.models.joinToString(", "))
                        if (p.regions.isNotEmpty()) InfoRow("Regions", p.regions.joinToString(", "))
                        if (p.specs.isNotBlank()) Text(p.specs, color = Nova.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        if (p.deviceCode == null && p.codeStatus.isNotBlank()) Text(p.codeStatus, color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        if (p.notes.isNotBlank()) Text(p.notes, color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        Text("Sources", color = Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                        p.sources.forEach { Text("• $it", color = Nova.TextFaint, fontSize = 12.sp) }
                    }
                }
            }
            if (up.cancelled.isNotEmpty()) item {
                SectionHeader("Reported cancelled or paused", up.cancelled.size, Nova.TextDim)
                GlassCard {
                    up.cancelled.forEach { c ->
                        Text(c.name, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text(c.status, color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Text("These aren't counted as coming.", color = Nova.TextFaint, fontSize = 11.sp)
                }
            }
            if (up.pattern.isNotBlank()) item {
                SectionHeader("Where the next codes may land")
                GlassCard { Text(up.pattern, color = Nova.TextDim, fontSize = 13.sp) }
            }
        }
    }
}

/** Phones by codename, with the naming theme and the names in each theme not used yet. */
@Composable
fun CodenameExplorer(vm: MainViewModel) {
    val list by produceState<List<Pair<String, String>>?>(null) { value = vm.deviceList() }
    var query by remember { mutableStateOf("") }
    var theme by remember { mutableStateOf<String?>(null) }
    val all = list.orEmpty()
    val used = all.map { it.first }.toSet()
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            Text("Codenames of Xiaomi, Redmi and POCO phones, from MobileOS Updates' device list. Themes are our own grouping.",
                color = Nova.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            SearchBox(query) { query = it }
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { Pill("All", theme == null) { theme = null } }
                items(Codenames.THEMES.keys.toList()) { t -> Pill(t, theme == t) { theme = t } }
            }
            theme?.let { t ->
                Spacer(Modifier.height(10.dp))
                GlassCard {
                    Text("Not used yet in $t", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                    Text(Codenames.unused(t, used).joinToString(", ").ifEmpty { "All used" }, color = Nova.TextDim, fontSize = 13.sp)
                    Text("From our own theme list, so it's a guess at what Xiaomi might use next.", color = Nova.TextFaint, fontSize = 11.sp)
                }
            }
            if (list == null) Text("Loading phones…", color = Nova.TextDim, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(8.dp))
        }
        val shown = all.filter { (c, n) ->
            (query.isBlank() || c.contains(query, true) || n.contains(query, true)) && (theme == null || Codenames.themeOf(c) == theme)
        }
        items(shown, key = { it.first }) { (code, name) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                    Text(code + (Codenames.themeOf(code)?.let { "  ·  $it" } ?: ""), color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono)
                }
                if (code == vm.device.codename) StatusChip("Yours", Nova.Green)
            }
            ThinDivider()
        }
        item {
            SectionHeader("Internal model codes", color = Nova.Cyan)
            Codenames.INTERNAL.forEach { (k, c, n) ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text(k, color = Nova.Accent, fontFamily = Nova.Mono, modifier = Modifier.width(110.dp))
                    Text("$c · $n", color = Nova.Text, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun Pill(label: String, on: Boolean, onClick: () -> Unit) {
    Text(label, maxLines = 1, color = if (on) androidx.compose.ui.graphics.Color.White else Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Nova.Accent else Nova.Card).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp))
}
