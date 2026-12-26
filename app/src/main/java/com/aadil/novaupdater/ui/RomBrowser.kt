package com.aadil.novaupdater.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Download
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
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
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
    // Builds with no region (factory or test builds such as OS1.0.24.10.25.EP.STDEE.N12) go to "Other".
    val byRegion = st.rows.groupBy { if (it.region == "Unknown" || !it.rom.isValid) "Other" else it.region }
    val myRegion = d.romBuild.takeIf { it.isValid }?.regionName
    val regions = listOf(ROLLOUT) + byRegion.keys.sortedWith(
        compareBy<String>({ it != myRegion }, { it != "Global" }, { it == "Other" }, { it }),
    )
    var tab by rememberSaveable { mutableStateOf(myRegion ?: ROLLOUT) }
    var detail by remember { mutableStateOf<RomRow?>(null) }
    val openGroups = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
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
                val newestLabel = st.rows.filter { it.rom.isValid }.maxWithOrNull { a, b -> compareNumbers(a.rom.numbers, b.rom.numbers) }?.rom?.osLabel
                items(latest.filter { it.first != "Other" }, key = { "r_" + it.first }) { (reg, row) ->
                    val major = row.rom.numbers.let { it.getOrElse(0) { 0 } * 100 + it.getOrElse(1) { 0 } }
                    val got = major >= newestMajor
                    GlassCard(modifier = Modifier.padding(vertical = 4.dp), padding = PaddingValues(14.dp), onClick = { detail = row }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(reg, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                                Text(row.build, color = Nova.TextDim, fontFamily = Nova.Mono, fontSize = 13.sp)
                                if (!got && newestLabel != null) {
                                    Text("$newestLabel isn't out here yet", color = Nova.Amber, fontSize = 12.sp)
                                }
                            }
                            StatusChip("On ${row.rom.osLabel}", if (got) Nova.Green else Nova.TextDim)
                        }
                    }
                }
            } else {
                val rows = byRegion[tab].orEmpty().sortedWith { a, b -> compareNumbers(b.rom.numbers, a.rom.numbers) }
                val latestStable = rows.firstOrNull { !it.beta }
                if (tab == "Other") item {
                    NoteBox("These builds have no region code. They're usually factory, test or carrier builds that a normal phone never gets, so you can ignore them.", Nova.Accent)
                    Spacer(Modifier.height(8.dp))
                }
                val groups = rows.groupBy { if (it.rom.isValid) it.rom.osLabel.substringBeforeLast('.').let { l -> if (it.rom.isHyperOs) l else it.rom.osLabel } else "Other" }
                groups.entries.forEachIndexed { gi, (label, list) ->
                    item(key = "g_$tab$label") {
                        val open = openGroups[tab + label] ?: (gi == 0)
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(16.dp)).background(Nova.Card)
                                .clickable { openGroups[tab + label] = !open }.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("$label builds", color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            Text("${list.size}", color = Nova.TextDim, modifier = Modifier.padding(end = 8.dp))
                            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Nova.TextDim)
                        }
                    }
                    if (openGroups[tab + label] ?: (gi == 0)) {
                        items(list, key = { it.build }) { r -> BuildCard(r, r == latestStable, r.build == d.romBuild.raw) { detail = r } }
                    }
                }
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
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(16.dp)).background(Nova.Card.copy(alpha = 0.6f))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.build, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, fontFamily = Nova.Mono)
            Text(
                listOfNotNull(r.rom.androidVersion?.let { "Android $it" }, r.date, if (r.beta) "Beta" else null).joinToString("  ·  "),
                color = Nova.TextDim, fontSize = 12.sp,
            )
        }
        when {
            installed -> StatusChip("Installed", Nova.Green)
            latest -> StatusChip("Latest", Nova.Accent)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Nova.TextFaint)
    }
}

/** What the build page shows, read inside the app. */
private fun cleanChangelog(raw: String): List<String> =
    raw.lines().map { it.trim().trimStart('•', '-', '·', '*').trim() }
        .filter { it.isNotEmpty() && !Regex("(?i)^(complete changelog|changelog|close|read more|see what's new.*)$").matches(it) }
        .distinct()

/** A section title in a changelog, like "Basic experience:". */
private fun isHeading(l: String) = l.endsWith(":") && l.length <= 48 ||
    (l.length <= 32 && !l.endsWith(".") && l.first().isUpperCase() && l.split(' ').size <= 4 && !l.contains(":"))

/** A short summary: how many changes, in which areas, and the first few items. */
private fun digest(lines: List<String>): Pair<String, List<String>> {
    val headings = lines.filter(::isHeading)
    val items = lines - headings.toSet()
    val names = headings.map { it.trimEnd(':').trim() }
    val summary = if (names.isNotEmpty()) "${items.size} changes in ${names.size} areas: ${names.take(6).joinToString(", ")}"
    else "${items.size} changes"
    return summary to items.take(5)
}

@Composable
private fun BuildDetail(vm: MainViewModel, r: RomRow, onClose: () -> Unit) {
    val context = LocalContext.current
    var showAll by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    val site by produceState(false, r.build) { value = runCatching { com.aadil.novaupdater.tools.SiteLinks.isLive() }.getOrDefault(false) }
    val published = remember(r.build) { com.aadil.novaupdater.tools.PublishedRoms.load(context).firstOrNull { it.version == r.build } }
    // null = loading; failure shows a message with Try again.
    val details by produceState<Result<com.aadil.novaupdater.core.BuildDetails>?>(null, r.build, reload) {
        value = null
        value = vm.buildDetails(r.pageUrl)
    }
    val d = details?.getOrNull()
    // Our own list (shared with the website) has the changelog for some builds even when the tracker doesn't.
    val changelog = d?.changelog?.takeIf { it.isNotEmpty() } ?: published?.changelog.orEmpty()
    FullPage("${vm.device.codename} · ${r.region}", onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            GlassCard(brush = Nova.heroGradient) {
                Text(r.build, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp, fontFamily = Nova.Mono)
                Spacer(Modifier.height(10.dp))
                InfoRow("System", r.rom.osLabel)
                InfoRow("Android", r.rom.androidVersion?.toString() ?: "?")
                InfoRow("Region", r.region)
                InfoRow("Type", if (r.beta) "Beta or special build" else "Stable")
                r.date?.let { InfoRow("Security patch", it) }
                d?.built?.let { InfoRow("Built", it.take(24)) }
                if (r.build == vm.device.romBuild.raw) InfoRow("On your phone", "Installed", Nova.Green)
            }
            val myPatch = android.os.Build.VERSION.SECURITY_PATCH
            if (r.date != null && Regex("""\d{4}-\d{2}-\d{2}""").matches(r.date) && r.date < myPatch) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "This build is older than the one on your phone (patch ${r.date}, yours is $myPatch). Going back needs a wipe and an unlocked bootloader, " +
                        "and anti-rollback can block it. Check with Tools, Anti-rollback check first.",
                    color = Nova.Amber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                )
            }

            SectionHeader("What's new", changelog.size.takeIf { it > 0 }, Nova.Accent)
            GlassCard {
                when {
                    changelog.isNotEmpty() -> {
                        val (summary, top) = digest(changelog)
                        Text("In short", color = Nova.TextDim, fontSize = 12.sp)
                        Text(summary, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        (if (showAll) changelog else top).forEach { line ->
                            if (showAll && isHeading(line)) {
                                Text(line.trimEnd(':'), color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                            } else Row(Modifier.padding(vertical = 3.dp)) {
                                Text("•", color = Nova.Accent, modifier = Modifier.width(14.dp))
                                Text(line, color = Nova.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            }
                        }
                        Text("Copy the changelog", color = Nova.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp).clickable {
                            val text = r.build + "\n\n" + changelog.joinToString("\n") { if (isHeading(it)) "\n" + it else "• $it" }.trim()
                            context.getSystemService(android.content.ClipboardManager::class.java)
                                ?.setPrimaryClip(android.content.ClipData.newPlainText("Changelog " + r.build, text))
                            vm.toast("Changelog copied.")
                        })
                        if (changelog.size > top.size) {
                            Text(if (showAll) "Show less" else "Show the full changelog", color = Nova.Accent, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 8.dp).clickable { showAll = !showAll })
                        }
                    }
                    details == null -> Text("Loading the changelog… The tracker can take up to a minute to prepare one.", color = Nova.TextDim)
                    details?.isFailure == true -> {
                        Text("Couldn't reach the build tracker. Check your connection.", color = Nova.TextDim)
                        Text("Try again", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp).clickable { reload++ })
                    }
                    d?.changelogPending == true -> {
                        Text("The tracker is still preparing this changelog.", color = Nova.TextDim)
                        Text("Try again", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp).clickable { reload++ })
                    }
                    else -> Text("No changelog published for this build yet.", color = Nova.TextDim)
                }
            }

            SectionHeader("Files", color = Nova.Cyan)
            if (d == null) GlassCard { Text(if (details == null) "Loading…" else "Couldn't load the files.", color = Nova.TextDim) }
            d?.files?.forEach { f ->
                val size = f.size ?: if (f.type.startsWith("Recovery")) published?.size else null
                GlassCard(modifier = Modifier.padding(vertical = 4.dp), padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(f.type, color = Nova.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        StatusChip(if (f.url != null) "Available" else "Not listed", if (f.url != null) Nova.Green else Nova.TextFaint)
                    }
                    Text(f.explain, color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    f.name?.let { Text(it, color = Nova.TextDim, fontSize = 11.sp, fontFamily = Nova.Mono, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
                    size?.let { s ->
                        Text("Size: $s", color = Nova.Text, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        estimate(s)?.let { e -> Text(e, color = Nova.TextDim, fontSize = 12.sp) }
                    }
                    if (f.type.startsWith("Recovery")) published?.md5?.let { m ->
                        Text("MD5 $m", color = Nova.TextDim, fontSize = 11.sp, fontFamily = Nova.Mono,
                            modifier = Modifier.padding(top = 4.dp).clickable {
                                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("MD5", m))
                                vm.toast("Copied the MD5. Check the file with Tools, ROM download verifier.")
                            })
                    }
                    f.url?.let { u ->
                        Spacer(Modifier.height(8.dp))
                        GradientButton("Download", Modifier.fillMaxWidth(), Icons.Rounded.Download, height = 46.dp) { openUrl(context, u) }
                    }
                }
            }
            Text("Downloads come from Xiaomi's own servers and open in your browser. Builds ending in .C05, .C06 or similar are Super OTA updates: small background updates to system parts.",
                color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(10.dp))
            OutlineButton("Copy build number", Modifier.fillMaxWidth(), Icons.Rounded.ContentCopy) {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("build", r.build))
                vm.toast("Copied ${r.build}")
            }
            if (site) {
                Spacer(Modifier.height(8.dp))
                OutlineButton("Open on xyperota.com", Modifier.fillMaxWidth()) { openUrl(context, com.aadil.novaupdater.tools.SiteLinks.buildPage(r.build)) }
            }
            Text(
                "System updates install through Xiaomi's own updater. Flashing a ROM by hand can wipe your phone, so XyperOTA never flashes anything.",
                color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Rough download time for a size like "6.1 GB". */
private fun estimate(size: String): String? {
    val m = Regex("""([\d.]+)\s*([KMG])""", RegexOption.IGNORE_CASE).find(size) ?: return null
    val n = m.groupValues[1].toDoubleOrNull() ?: return null
    val mb = when (m.groupValues[2].uppercase()) { "G" -> n * 1024; "M" -> n; else -> n / 1024 }
    val at20 = mb * 8 / 20 / 60 // minutes at 20 Mbps
    val at100 = mb * 8 / 100 / 60
    return "About %.0f min to download at 20 Mbit/s, %.0f min at 100 Mbit/s. Installing takes another 10 to 20 minutes.".format(at20.coerceAtLeast(1.0), at100.coerceAtLeast(1.0))
}
