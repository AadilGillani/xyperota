package com.aadil.novaupdater.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.RomRow
import com.aadil.novaupdater.core.compareNumbers
import com.aadil.novaupdater.data.MainViewModel

private const val ROLLOUT = "Rollout"

/** Every published build for this phone, one tab per region, plus a rollout overview. */
@Composable
fun RomBrowser(vm: MainViewModel) {
    val st by vm.roms.collectAsState()
    val d = vm.device
    LaunchedEffect(Unit) { if (st.rows.isEmpty()) vm.loadRoms() }
    val byRegion = st.rows.groupBy { it.region }
    val myRegion = d.romBuild.takeIf { it.isValid }?.regionName
    val regions = listOf(ROLLOUT) + byRegion.keys.sortedWith(
        compareBy<String>({ it != myRegion }, { it != "Global" }, { it == "Unknown" }, { it }),
    )
    var tab by rememberSaveable { mutableStateOf(myRegion ?: ROLLOUT) }
    var detail by remember { mutableStateOf<RomRow?>(null) }
    detail?.let { r -> BuildDetail(vm, r) { detail = null } }

    Column {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            regions.forEach { r ->
                val on = r == tab
                Text(
                    r, color = if (on) Color.White else Nova.TextDim, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Nova.Accent else Nova.Card)
                        .clickable { tab = r }.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 32.dp)) {
            if (st.loading) item { Text("Loading builds…", color = Nova.TextDim) }
            st.error?.let { item { NoteBox("Couldn't load builds: $it", Nova.Amber) } }
            if (tab == ROLLOUT) {
                item {
                    Text("The newest build in each region. A newer HyperOS often reaches China first, then Global and the rest.",
                        color = Nova.TextDim, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                }
                val newestMajor = st.rows.maxOfOrNull { it.rom.numbers.take(2).let { n -> n.getOrElse(0) { 0 } * 100 + n.getOrElse(1) { 0 } } } ?: 0
                val latest = byRegion.mapNotNull { (reg, rows) -> rows.filter { !it.beta }.ifEmpty { rows }.maxWithOrNull { a, b -> compareNumbers(a.rom.numbers, b.rom.numbers) }?.let { reg to it } }
                    .sortedByDescending { it.second.rom.numbers.take(3).fold(0) { acc, n -> acc * 1000 + n } }
                items(latest, key = { "r_" + it.first }) { (reg, row) ->
                    val major = row.rom.numbers.let { it.getOrElse(0) { 0 } * 100 + it.getOrElse(1) { 0 } }
                    val got = major >= newestMajor
                    GlassCard(modifier = Modifier.padding(vertical = 4.dp), padding = PaddingValues(14.dp), onClick = { detail = row }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(reg, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                                Text(row.build, color = Nova.TextDim, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                            }
                            StatusChip(if (got) "Has ${row.rom.osLabel}" else "Waiting", if (got) Nova.Green else Nova.Amber)
                        }
                    }
                }
            } else {
                val rows = byRegion[tab].orEmpty().sortedWith { a, b -> compareNumbers(b.rom.numbers, a.rom.numbers) }
                val latestStable = rows.firstOrNull { !it.beta }
                items(rows, key = { it.build }) { r -> BuildCard(r, r == latestStable, r.build == d.romBuild.raw) { detail = r } }
                if (rows.isEmpty() && !st.loading) item { Text("No builds listed for $tab.", color = Nova.TextDim) }
            }
            item {
                Spacer(Modifier.height(10.dp))
                Text("Build list from MobileOS Updates. Changelogs open inside the app from the build's page.",
                    color = Nova.TextFaint, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun BuildCard(r: RomRow, latest: Boolean, installed: Boolean, onClick: () -> Unit) {
    GlassCard(modifier = Modifier.padding(vertical = 5.dp), padding = PaddingValues(16.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.build, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ChevronRight, null, tint = Nova.TextFaint)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            if (latest) StatusChip("Latest", Nova.Red)
            if (installed) StatusChip("Installed", Nova.Green)
            StatusChip(r.rom.osLabel, Nova.Accent)
            r.rom.androidVersion?.let { StatusChip("Android $it", Nova.Green) }
            if (r.beta) StatusChip("Beta", Nova.Amber)
            r.date?.let { StatusChip(it, Nova.TextDim) }
        }
    }
}

@Composable
private fun BuildDetail(vm: MainViewModel, r: RomRow, onClose: () -> Unit) {
    val context = LocalContext.current
    var showPage by remember { mutableStateOf(false) }
    if (showPage) InAppPage(r.build, r.pageUrl, "mobileosupdates.com") { showPage = false }
    FullPage("${vm.device.codename} · ${r.region}", onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            GlassCard(brush = Nova.heroGradient) {
                Text(r.build, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.height(10.dp))
                InfoRow("System", r.rom.osLabel)
                InfoRow("Android", r.rom.androidVersion?.toString() ?: "?")
                InfoRow("Region", r.region)
                InfoRow("Type", if (r.beta) "Beta or special build" else "Stable")
                r.date?.let { InfoRow("Security patch / date", it) }
                if (r.build == vm.device.romBuild.raw) InfoRow("On your phone", "Installed", Nova.Green)
            }
            Spacer(Modifier.height(12.dp))
            GradientButton("Changelog, files and downloads", Modifier.fillMaxWidth(), Icons.Rounded.Description) { showPage = true }
            Spacer(Modifier.height(8.dp))
            OutlineButton("Copy build number", Modifier.fillMaxWidth(), Icons.Rounded.ContentCopy) {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("build", r.build))
                vm.toast("Copied ${r.build}")
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "System updates install through Xiaomi's own updater. Flashing a ROM by hand can wipe your phone, so " +
                    "Turbo Enhancer only shows the build page and never flashes anything.",
                color = Nova.TextFaint, fontSize = 12.sp,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
