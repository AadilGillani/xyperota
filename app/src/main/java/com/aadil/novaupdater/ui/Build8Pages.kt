package com.aadil.novaupdater.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.R
import com.aadil.novaupdater.data.MainViewModel
import com.aadil.novaupdater.tools.AppRelease
import com.aadil.novaupdater.tools.AppUpdater
import com.aadil.novaupdater.tools.DevMode
import com.aadil.novaupdater.tools.Estimate
import com.aadil.novaupdater.tools.News
import com.aadil.novaupdater.tools.NewsItem
import com.aadil.novaupdater.tools.NextUpdate
import com.aadil.novaupdater.tools.Site
import com.aadil.novaupdater.tools.SiteLinks
import kotlinx.coroutines.launch

/** Opens a page on xyperota.com. Until the site is online it says so, or opens [fallback] if given. */
fun openSite(context: Context, vm: MainViewModel, url: String?, fallback: String? = null) {
    vm.launchIo {
        val live = SiteLinks.isLive()
        when {
            live && url != null -> vm.onMain { openUrl(context, url) }
            fallback != null -> vm.onMain { openUrl(context, fallback) }
            else -> vm.toast("xyperota.com isn't online yet. This page opens there once it is.")
        }
    }
}

// ---------------------------------------------------------------- News

@Composable
fun NewsPage(vm: MainViewModel) {
    val context = LocalContext.current
    val roms by vm.roms.collectAsState()
    LaunchedEffect(Unit) { vm.loadRoms() }
    val posts by produceState<List<NewsItem>?>(null) { value = News.posts(context, vm.device.codename) }
    val myRegion = vm.device.romBuild.regionName
    val builds = remember(roms.rows) { News.buildNews(roms.rows, myRegion) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        SectionHeader("For your ${vm.device.marketName}", builds.size.takeIf { it > 0 }, Nova.Accent)
        if (builds.isEmpty()) Text(if (roms.loading) "Loading builds…" else "No builds listed yet.", color = Nova.TextDim)
        builds.take(6).forEach { NewsCard(it, vm, context) }
        SectionHeader("XyperOTA news", posts?.size?.takeIf { it > 0 }, Nova.Cyan)
        val p = posts
        if (p == null) Text("Loading…", color = Nova.TextDim)
        else if (p.isEmpty()) Text("No news yet.", color = Nova.TextDim)
        else p.forEach { NewsCard(it, vm, context) }
        Text("News comes from xyperota.com. Until the site is online, you see the copy that came with this version.",
            color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun NewsCard(n: NewsItem, vm: MainViewModel, context: Context) {
    GlassCard(modifier = Modifier.padding(vertical = 4.dp), padding = PaddingValues(14.dp),
        onClick = n.link?.let { l -> { openSite(context, vm, Site.absolute(context, l)) } }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusChip(n.tag, if (n.mine) Nova.Green else Nova.Accent)
            Spacer(Modifier.width(8.dp))
            Text(n.date, color = Nova.TextFaint, fontSize = 12.sp)
        }
        Text(n.title, color = Nova.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        if (n.body.isNotEmpty()) Text(n.body, color = Nova.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

// ---------------------------------------------------------------- Next update

@Composable
fun NextUpdateCard(vm: MainViewModel) {
    val roms by vm.roms.collectAsState()
    LaunchedEffect(Unit) { vm.loadRoms() }
    val est = remember(roms.rows) {
        if (roms.rows.isEmpty()) null else NextUpdate.estimate(roms.rows, vm.device.romBuild, android.os.Build.VERSION.SECURITY_PATCH)
    }
    var open by remember { mutableStateOf<Estimate?>(null) }
    SectionHeader("What's next for your phone", color = Nova.Accent2)
    GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        if (est == null) Text(if (roms.loading) "Working it out…" else "Open System updates once to load your phone's builds.", color = Nova.TextDim, modifier = Modifier.padding(vertical = 8.dp))
        est?.forEachIndexed { i, e ->
            if (i > 0) ThinDivider()
            Column(Modifier.fillMaxWidth().clickable { open = if (open == e) null else e }.padding(vertical = 9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.title, color = Nova.TextDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    if (!e.sure) Text("Estimate", color = Nova.Amber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Nova.Amber.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp))
                }
                Text(e.value, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (open == e) Text(e.basis, color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
    Text("Tap a line to see what the estimate is based on. Xiaomi doesn't publish update dates.", color = Nova.TextFaint, fontSize = 11.sp,
        modifier = Modifier.padding(top = 4.dp, start = 4.dp))
}

// ---------------------------------------------------------------- App updates

@Composable
fun AppUpdateCard(vm: MainViewModel, installEnabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val local = com.aadil.novaupdater.BuildConfig.VERSION_NAME
    if (com.aadil.novaupdater.BuildConfig.DEBUG_SANDBOX) {
        GlassCard(padding = PaddingValues(16.dp)) {
            Text("Debug sandbox", color = Nova.Amber, fontWeight = FontWeight.SemiBold)
            Text(local, color = Nova.TextDim)
            Text("Production self-updates are disabled. Install a newer matching DEBUG APK from the test build instead. Google/Apple sign-in is disabled until these test package IDs are registered.", color = Nova.TextDim, fontSize = 13.sp)
        }
        return
    }
    val play = com.aadil.novaupdater.BuildConfig.FLAVOR == "play"
    var state by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<AppRelease?>(null) }
    var busy by remember { mutableStateOf(false) }
    GlassCard(padding = PaddingValues(16.dp)) {
        Text(context.getString(R.string.su_title), color = Nova.Text, fontWeight = FontWeight.SemiBold)
        Text(context.getString(R.string.su_local, local), color = Nova.TextDim, fontSize = 13.sp)
        state?.let { Text(it, color = Nova.Text, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
        Spacer(Modifier.height(10.dp))
        val f = found
        val inApp = installEnabled && !play
        if (f != null && inApp) {
            val label = if (busy) context.getString(R.string.su_download) else context.getString(R.string.su_update, f.version)
            GradientButton(label, Modifier.fillMaxWidth(), enabled = !busy, height = 48.dp) {
                busy = true
                vm.selfUpdate(f) {
                    busy = false
                    found = null
                    state = null
                }
            }
        } else if (f != null) {
            GradientButton(context.getString(R.string.su_browser, f.version), Modifier.fillMaxWidth(), height = 48.dp) {
                openUrl(context, f.apkUrl)
            }
        } else {
            OutlineButton(context.getString(if (busy) R.string.su_busy else R.string.su_check), Modifier.fillMaxWidth()) {
                if (busy) return@OutlineButton
                busy = true
                scope.launch {
                    val r = AppUpdater.latest(play)
                    busy = false
                    r.onSuccess { rel ->
                        state = when {
                            AppUpdater.newer(rel.version, local) -> {
                                found = rel
                                context.getString(R.string.su_found, rel.version)
                            }
                            DevMode.flag(context, "fake_update") -> context.getString(R.string.su_preview)
                            else -> context.getString(R.string.su_none)
                        }
                    }.onFailure { state = context.getString(R.string.su_fail, it.message.orEmpty()) }
                }
            }
        }
        Text(context.getString(if (inApp) R.string.su_internal else R.string.su_external),
            color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

// ---------------------------------------------------------------- Developer settings

@Composable
fun DeveloperPage(vm: MainViewModel, onLock: () -> Unit) {
    val context = LocalContext.current
    var flags by remember { mutableStateOf(DevMode.FLAGS.associate { it.first to DevMode.flag(context, it.first) }) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Text("Testing tools for XyperOTA. They only change what this phone shows, and can be turned off any time.",
            color = Nova.TextDim, fontSize = 13.sp)
        SectionHeader("Pre-release switches", color = Nova.Accent)
        GlassCard(padding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
            DevMode.FLAGS.forEachIndexed { i, (key, label) ->
                if (i > 0) ThinDivider()
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = Nova.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    NovaSwitch(flags[key] == true, { on -> DevMode.setFlag(context, key, on); flags = flags + (key to on) })
                }
            }
        }
        SectionHeader("Phone and app details", color = Nova.Cyan)
        GlassCard {
            InfoRow("App", "${com.aadil.novaupdater.BuildConfig.APPLICATION_ID} ${com.aadil.novaupdater.BuildConfig.VERSION_NAME} (${com.aadil.novaupdater.BuildConfig.VERSION_CODE})")
            InfoRow("Model", vm.device.model)
            InfoRow("Codename", vm.device.codename)
            InfoRow("Build", vm.device.romBuild.raw)
            InfoRow("Android", "${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})")
            InfoRow("Fingerprint", android.os.Build.FINGERPRINT)
            InfoRow("ABIs", android.os.Build.SUPPORTED_ABIS.joinToString(", "))
            InfoRow("Font scale", "${context.resources.configuration.fontScale}")
            InfoRow("Screen width", "${context.resources.configuration.screenWidthDp} dp")
        }
        SectionHeader("Screens the app opened", color = Nova.Accent2)
        GlassCard {
            val log = remember { com.aadil.novaupdater.tools.DeepLink.readLog(context) }
            Text(log.ifEmpty { "Nothing yet. Use Turn off ads, then come back: each line says which screen opened, and whether it was the exact one or a fallback." },
                color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono)
            if (log.isNotEmpty()) Text("Copy", color = Nova.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp).clickable {
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("XyperOTA screens", log))
                vm.toast("Copied.")
            })
        }
        SectionHeader("Tools", color = Nova.Amber)
        OutlineButton("Clear cached pages", Modifier.fillMaxWidth()) {
            java.io.File(context.cacheDir, "net").deleteRecursively(); vm.toast("Cached pages cleared.")
        }
        Spacer(Modifier.height(8.dp))
        OutlineButton("Show the What's new page again", Modifier.fillMaxWidth()) {
            context.getSharedPreferences("whats_new", Context.MODE_PRIVATE).edit().putString("seen", "0").apply()
            vm.toast("It opens next time you start the app.")
        }
        Spacer(Modifier.height(8.dp))
        OutlineButton("Share crash report", Modifier.fillMaxWidth()) {
            if (!com.aadil.novaupdater.core.CrashLog.share(context)) vm.toast("No crash recorded.")
        }
        Spacer(Modifier.height(8.dp))
        OutlineButton("Copy phone details", Modifier.fillMaxWidth()) {
            val text = "XyperOTA ${com.aadil.novaupdater.BuildConfig.VERSION_NAME}\n${vm.device.marketName} ${vm.device.model} ${vm.device.codename}\n${vm.device.romBuild.raw}\n${android.os.Build.FINGERPRINT}"
            context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("details", text))
            vm.toast("Copied.")
        }
        Spacer(Modifier.height(16.dp))
        Text("Hide developer settings", color = Nova.Red, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable { DevMode.setUnlocked(context, false); onLock() }.padding(vertical = 8.dp))
        Text("These switches are part of the app, so anyone who takes the app apart could turn them on. They hold no secrets or paid features.",
            color = Nova.TextFaint, fontSize = 11.sp)
        Spacer(Modifier.height(24.dp))
    }
}


// ---------------------------------------------------------------- EOL list

@Composable
fun EolListPage(vm: MainViewModel) {
    val context = LocalContext.current
    val life by vm.lifecycle.collectAsState()
    val phones = remember { com.aadil.novaupdater.tools.Phones.load(context) }
    val today = java.time.LocalDate.now()
    // End of security support = launch month + the years Xiaomi promised for that phone.
    val rows = remember(phones) {
        phones.mapNotNull { p ->
            val launch = runCatching { java.time.YearMonth.parse(p.launch) }.getOrNull() ?: return@mapNotNull null
            val years = p.security ?: return@mapNotNull null
            Triple(p, launch.plusYears(years.toLong()).atEndOfMonth(), years)
        }.sortedBy { it.second }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        GlassCard(brush = Nova.heroGradient) {
            Text("Your ${vm.device.marketName}", color = Nova.TextDim, fontSize = 13.sp)
            Text(life?.eolDate?.let { "Security updates until $it" } ?: "Loading your phone's date…", color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("From your phone's entry on the public build tracker.", color = Nova.TextDim, fontSize = 12.sp)
        }
        SectionHeader("End of security updates", rows.size, Nova.Accent)
        GlassCard(padding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
            rows.forEachIndexed { i, (p, end, years) ->
                if (i > 0) ThinDivider()
                val left = java.time.temporal.ChronoUnit.MONTHS.between(today, end)
                val (label, color) = when { left < 0 -> "Ended" to Nova.Red; left < 6 -> "Ends soon" to Nova.Amber; else -> "Supported" to Nova.Green }
                Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("${p.code ?: ""} · launched ${p.launch} · $years years promised", color = Nova.TextDim, fontSize = 11.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        StatusChip(label, color)
                        Text("${end.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)} ${end.year}", color = Nova.TextDim, fontSize = 12.sp)
                    }
                }
            }
        }
        Text("Worked out from each phone's launch month and the years of security updates Xiaomi promised. Xiaomi's own date can differ by a few months.",
            color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        OutlineButton("Open on xyperota.com", Modifier.fillMaxWidth()) { openSite(context, vm, Site.url(context, "enterprise_list")) }
        Spacer(Modifier.height(24.dp))
    }
}
