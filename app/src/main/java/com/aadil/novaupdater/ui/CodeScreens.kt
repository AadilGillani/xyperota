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
                        Box(
                            Modifier.weight(1f).aspectRatio(1.3f).clip(RoundedCornerShape(12.dp))
                                .background(if (used1) Nova.Accent.copy(alpha = 0.22f) else Nova.Card)
                                .then(if (isMine) Modifier.border(2.dp, Nova.Green, RoundedCornerShape(12.dp)) else Modifier)
                                .clickable { picked = code },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(code, color = if (used1) Nova.Text else Nova.TextFaint, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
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
                    if (phones.isEmpty() && code != mine) Text("No phone known with this code yet.", color = Nova.TextDim)
                    phones.forEach { p ->
                        Spacer(Modifier.height(6.dp))
                        Text(p.name, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text(listOfNotNull(p.codename, p.extra).joinToString(" · "), color = Nova.TextDim, fontSize = 12.sp)
                    }
                }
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
                    Text(code + (Codenames.themeOf(code)?.let { "  ·  $it" } ?: ""), color = Nova.TextDim, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
                if (code == vm.device.codename) StatusChip("Yours", Nova.Green)
            }
            ThinDivider()
        }
        item {
            SectionHeader("Internal model codes", color = Nova.Cyan)
            Codenames.INTERNAL.forEach { (k, c, n) ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text(k, color = Nova.Accent, fontFamily = FontFamily.Monospace, modifier = Modifier.width(110.dp))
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
