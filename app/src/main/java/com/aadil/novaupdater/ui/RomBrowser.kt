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
                                Text(row.build, color = Nova.TextDim, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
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
            Text(r.build, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, fontFamily = FontFamily.Monospace)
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
private data class BuildInfo(val changelog: List<String>, val recovery: String?, val recoveryLabel: String?, val size: String?, val built: String?, val loading: Boolean, val md5: String? = null)

private const val GRAB_JS = """
(function(){
 var out={};
 if(!window.__teClicked){var b=[].slice.call(document.querySelectorAll('a,button,span,div')).find(function(e){return /^\s*read more\s*$/i.test(e.innerText||'')});
   if(b){window.__teClicked=1;b.click();}}
 var c=[].slice.call(document.querySelectorAll('div,section,ul,ol')).filter(function(e){var t=e.innerText||'';return /complete changelog/i.test(t)&&t.length>80&&t.length<30000&&!/loading changelog/i.test(t)&&!/read more/i.test(t)&&!/comments/i.test(t)});
 c.sort(function(a,b){return a.innerText.length-b.innerText.length});
 out.changelog=c.length?c[0].innerText:'';
 out.loading=/loading changelog/i.test(document.body.innerText||'');
 var a=[].slice.call(document.querySelectorAll('a[href]')).find(function(x){return /\.zip(\?|$)/i.test(x.href)});
 out.recovery=a?a.href:''; out.recoveryLabel=a?(a.innerText||'').trim():'';
 var t=document.body.innerText||'';
 var m=t.match(/Archive Size:?\s*([\d.]+\s*[KMG]B)/i); out.size=m?m[1]:'';
 var z=t.match(/Recovery[^\n]{0,40}?([\d.]+\s*G(?:B)?)\b/i); if(z) out.romSize=z[1];
 var bd=t.match(/Build Date:?\s*([^\n]+)/i); out.built=bd?bd[1].trim():'';
 var md=t.match(/MD5[^\n]{0,20}?\b([a-f0-9]{32})\b/i); out.md5=md?md[1].toLowerCase():'';
 return JSON.stringify(out);
})()
"""

private fun cleanChangelog(raw: String): List<String> =
    raw.lines().map { it.trim().trimStart('•', '-', '·', '*').trim() }
        .filter { it.isNotEmpty() && !Regex("(?i)^(complete changelog|changelog|close|read more|see what's new.*)$").matches(it) }
        .distinct()

/** A short summary: how many changes, in which areas, and the first few items. */
private fun digest(lines: List<String>): Pair<String, List<String>> {
    val headings = lines.filter { it.length <= 32 && !it.endsWith(".") && it.first().isUpperCase() && it.split(' ').size <= 4 }
    val items = lines - headings.toSet()
    val summary = if (headings.isNotEmpty()) "${items.size} changes in ${headings.size} areas: ${headings.take(6).joinToString(", ")}"
    else "${items.size} changes"
    return summary to items.take(5)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BuildDetail(vm: MainViewModel, r: RomRow, onClose: () -> Unit) {
    val context = LocalContext.current
    var showPage by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(BuildInfo(emptyList(), null, null, null, null, true)) }
    var showAll by remember { mutableStateOf(false) }
    val sitePage by produceState(false, r.build) { value = runCatching { com.aadil.novaupdater.tools.SiteLinks.hasBuildPage(r.build) }.getOrDefault(false) }
    val published = remember(r.build) { com.aadil.novaupdater.tools.PublishedRoms.load(context).firstOrNull { it.version == r.build }?.md5 }
    if (showPage) {
        if (sitePage) InAppPage(r.build, com.aadil.novaupdater.tools.SiteLinks.buildPage(r.build), "turboenhancer.app") { showPage = false }
        else InAppPage(r.build, r.pageUrl, "mobileosupdates.com") { showPage = false }
    }
    FullPage("${vm.device.codename} · ${r.region}", onClose) {
        // Reads the build page in the background and shows its changelog and file details here.
        AndroidView(
            modifier = Modifier.size(1.dp),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.host?.endsWith("mobileosupdates.com") != true
                        override fun onPageFinished(view: WebView, url: String?) {
                            var tries = 0
                            fun poll() {
                                view.evaluateJavascript(GRAB_JS) { res ->
                                    val o = runCatching { org.json.JSONObject(org.json.JSONTokener(res).nextValue() as String) }.getOrNull()
                                    val lines = o?.optString("changelog")?.let(::cleanChangelog).orEmpty()
                                    tries++
                                    if (o != null) {
                                        info = BuildInfo(
                                            lines, o.optString("recovery").ifEmpty { null }, o.optString("recoveryLabel").ifEmpty { null },
                                            (o.optString("romSize").ifEmpty { null } ?: o.optString("size").ifEmpty { null }),
                                            o.optString("built").ifEmpty { null },
                                            loading = lines.isEmpty() && tries < 10,
                                            md5 = o.optString("md5").ifEmpty { null },
                                        )
                                    }
                                    if (lines.isEmpty() && tries < 10) view.postDelayed({ poll() }, 1500)
                                }
                            }
                            poll()
                        }
                    }
                    loadUrl(r.pageUrl)
                }
            },
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            GlassCard(brush = Nova.heroGradient) {
                Text(r.build, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.height(10.dp))
                InfoRow("System", r.rom.osLabel)
                InfoRow("Android", r.rom.androidVersion?.toString() ?: "?")
                InfoRow("Region", r.region)
                InfoRow("Type", if (r.beta) "Beta or special build" else "Stable")
                r.date?.let { InfoRow("Security patch", it) }
                info.built?.let { InfoRow("Built", it.take(24)) }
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

            SectionHeader("What's new", info.changelog.size.takeIf { it > 0 }, Nova.Accent)
            GlassCard {
                when {
                    info.changelog.isNotEmpty() -> {
                        val (summary, top) = digest(info.changelog)
                        Text("In short", color = Nova.TextDim, fontSize = 12.sp)
                        Text(summary, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        (if (showAll) info.changelog else top).forEach { line ->
                            Row(Modifier.padding(vertical = 3.dp)) {
                                Text("•", color = Nova.Accent, modifier = Modifier.width(14.dp))
                                Text(line, color = Nova.Text, fontSize = 14.sp)
                            }
                        }
                        if (info.changelog.size > top.size) {
                            Text(if (showAll) "Show less" else "Show the full changelog", color = Nova.Accent, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 8.dp).clickable { showAll = !showAll })
                        }
                    }
                    info.loading -> Text("Loading the changelog…", color = Nova.TextDim)
                    else -> Text("No changelog published for this build yet.", color = Nova.TextDim)
                }
            }

            SectionHeader("Files", color = Nova.Cyan)
            GlassCard {
                InfoRow("Recovery ROM", info.recovery?.substringAfterLast('/')?.take(40) ?: if (info.loading) "Loading…" else "Not listed")
                info.size?.let {
                    InfoRow("Size", it)
                    estimate(it)?.let { e -> Text(e, color = Nova.TextDim, fontSize = 12.sp) }
                }
                val md5 = info.md5 ?: published
                md5?.let { m ->
                    InfoRow("MD5", m.take(12) + "…")
                    Text("Tap to copy the full MD5, then check the file with Tools, ROM download verifier.", color = Nova.TextDim, fontSize = 12.sp,
                        modifier = Modifier.clickable {
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("MD5", m))
                            vm.toast("Copied the MD5")
                        })
                }
                Spacer(Modifier.height(10.dp))
                GradientButton("Download", Modifier.fillMaxWidth(), Icons.Rounded.Download, enabled = info.recovery != null) {
                    info.recovery?.let { openUrl(context, it) }
                }
                Text("Downloads come straight from the file host the build page lists. They open in your browser.",
                    color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(10.dp))
            OutlineButton("Copy build number", Modifier.fillMaxWidth(), Icons.Rounded.ContentCopy) {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("build", r.build))
                vm.toast("Copied ${r.build}")
            }
            Spacer(Modifier.height(8.dp))
            Text(if (sitePage) "Open on turboenhancer.app" else "Full page", color = if (sitePage) Nova.Accent else Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.clickable { showPage = true }.padding(vertical = 6.dp))
            Text(
                "System updates install through Xiaomi's own updater. Flashing a ROM by hand can wipe your phone, so " +
                    "Turbo Enhancer never flashes anything.",
                color = Nova.TextFaint, fontSize = 12.sp,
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
