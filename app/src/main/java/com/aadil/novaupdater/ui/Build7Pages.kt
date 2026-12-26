package com.aadil.novaupdater.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.aadil.novaupdater.data.MainViewModel
import com.aadil.novaupdater.tools.AdsWizard
import com.aadil.novaupdater.tools.AutoStart
import com.aadil.novaupdater.tools.DebloatProfile
import com.aadil.novaupdater.tools.DebloatProfiles
import com.aadil.novaupdater.tools.DebloatWatch
import com.aadil.novaupdater.tools.Diagnosis
import com.aadil.novaupdater.tools.NotificationFixer
import com.aadil.novaupdater.tools.ShellBridge
import com.aadil.novaupdater.tools.SystemAppRollback
import com.aadil.novaupdater.tools.TweakEntry
import com.aadil.novaupdater.tools.TweakLog
import com.aadil.novaupdater.tools.UpdateDoctor
import com.aadil.novaupdater.tools.UpdatedSystemApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
private fun Note(text: String, color: Color = Nova.TextDim, size: Int = 13) =
    Text(text, color = color, fontSize = size.sp, modifier = Modifier.padding(vertical = 3.dp))

@Composable
private fun NeedsShell(vm: MainViewModel) {
    if (!ShellBridge.SUPPORTED) Note("One-tap fixes need Shizuku or wireless ADB, which are in the GitHub edition. The buttons below open the right settings page instead.", Nova.Amber)
    else ConnectionCard(vm)
}

// ---------------------------------------------------------------- Notification fixer

private data class PickApp(val pkg: String, val label: String)

@Composable
fun NotificationFixerPage(vm: MainViewModel) {
    val context = LocalContext.current
    val shizuku by vm.shizuku.collectAsState()
    val prefs = remember { context.getSharedPreferences("notif_fixer", Context.MODE_PRIVATE) }
    var chosen by remember { mutableStateOf(prefs.getStringSet("apps", null) ?: emptySet()) }
    var picking by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    val apps by produceState<List<PickApp>>(emptyList()) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { PickApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
                .distinctBy { it.pkg }.filter { it.pkg != context.packageName }.sortedBy { it.label.lowercase() }
        }
    }
    LaunchedEffect(apps) {
        if (prefs.getStringSet("apps", null) == null && apps.isNotEmpty()) {
            chosen = apps.map { it.pkg }.filter { it in NotificationFixer.SUGGESTED }.toSet()
        }
    }
    fun save(s: Set<String>) { chosen = s; prefs.edit().putStringSet("apps", s).apply() }

    if (picking) {
        AlertDialog(onDismissRequest = { picking = false }, containerColor = Nova.BgBottom,
            title = { Text("Apps to check", color = Nova.Text) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    apps.forEach { a ->
                        Row(Modifier.fillMaxWidth().clickable { save(if (a.pkg in chosen) chosen - a.pkg else chosen + a.pkg) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(a.pkg in chosen, { save(if (it) chosen + a.pkg else chosen - a.pkg) }, colors = CheckboxDefaults.colors(checkedColor = Nova.Accent))
                            Text(a.label, color = Nova.Text)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ picking = false }) { Text("Done", fontWeight = FontWeight.Bold) } })
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Note("HyperOS closes apps in the background to save battery, so messages can arrive late. This checks the five settings that cause it for the apps you pick.")
        NeedsShell(vm)
        Spacer(Modifier.height(8.dp))
        OutlineButton("Choose apps (${chosen.size})", Modifier.fillMaxWidth()) { picking = true }
        val shown = apps.filter { it.pkg in chosen }
        if (shown.isEmpty()) Note(if (apps.isEmpty()) "Loading apps…" else "Pick the apps whose notifications matter to you, like WhatsApp or your bank.")
        shown.forEach { a ->
            val checks = remember(a.pkg, refresh) { NotificationFixer.checks(context, a.pkg) }
            var busy by remember { mutableStateOf(false) }
            GlassCard(modifier = Modifier.padding(vertical = 5.dp), padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(a.pkg, 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(a.label, color = Nova.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    val bad = checks.count { it.ok == false }
                    StatusChip(if (bad == 0) "Looks fine" else "$bad to fix", if (bad == 0) Nova.Green else Nova.Amber)
                }
                Spacer(Modifier.height(6.dp))
                checks.forEach { c ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text(when (c.ok) { true -> "✓"; false -> "!"; null -> "?" }, fontWeight = FontWeight.Bold,
                            color = when (c.ok) { true -> Nova.Green; false -> Nova.Amber; null -> Nova.TextFaint }, modifier = Modifier.width(18.dp))
                        Column {
                            Text(c.label, color = Nova.Text, fontSize = 14.sp)
                            Text(c.detail, color = Nova.TextDim, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (ShellBridge.SUPPORTED) {
                    GradientButton(if (busy) "Fixing…" else "Fix background limits", Modifier.fillMaxWidth(), enabled = shizuku == 2 && !busy, height = 46.dp) {
                        busy = true
                        vm.fixNotifications(a.pkg, a.label) { busy = false; refresh++ }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Battery", color = Nova.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { NotificationFixer.openBattery(context, a.pkg, a.label) })
                    Text("Autostart", color = Nova.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { NotificationFixer.openAutostart(context, a.pkg) })
                    Text("Notifications", color = Nova.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { NotificationFixer.openNotifications(context, a.pkg) })
                    Text("App info", color = Nova.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { NotificationFixer.openAppDetails(context, a.pkg) })
                }
            }
        }
        Note("Every fix goes in the Undo log, so you can put it back.", Nova.TextFaint, 12)
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Turn off ads

@Composable
fun AdsWizardPage(vm: MainViewModel) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ads_wizard", Context.MODE_PRIVATE) }
    val done = remember { mutableStateMapOf<String, Boolean>().apply { AdsWizard.places.forEach { put(it.id, prefs.getBoolean(it.id, false)) } } }
    val places = remember { AdsWizard.places.filter { AdsWizard.installed(context, it) } }
    val shizuku by vm.shizuku.collectAsState()
    val scope = rememberCoroutineScope()
    val picks = remember { mutableStateMapOf<String, String?>().apply { AdsWizard.places.forEach { put(it.id, com.aadil.novaupdater.tools.DeepLink.chosen(context, it.id)?.flattenToShortString()) } } }
    var pickFor by remember { mutableStateOf<com.aadil.novaupdater.tools.AdPlace?>(null) }
    pickFor?.let { pl ->
        FullPage("Pick the screen: ${pl.title}", { pickFor = null }) {
            ScreenPicker(pl, onPicked = { c ->
                com.aadil.novaupdater.tools.DeepLink.choose(context, pl.id, c)
                picks[pl.id] = c?.flattenToShortString()
                pickFor = null
                vm.toast(if (c == null) "Back to the default." else "Saved. Open now goes straight to that screen.")
            })
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Note("HyperOS shows ads in several system apps. Go through each one: tap Open, flip the switch described, then tick it off here.")
        val count = places.count { done[it.id] == true }
        GlassCard {
            Text("$count of ${places.size} done", color = Nova.Text, fontWeight = FontWeight.Bold)
            MiniBar(if (places.isEmpty()) 0f else count.toFloat() / places.size, Nova.Green, Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        if (ShellBridge.SUPPORTED) {
            Spacer(Modifier.height(8.dp))
            GlassCard(padding = PaddingValues(14.dp)) {
                Text("Quick option: turn off MSA", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                Note("MSA is the service that serves most system ads. Turning it off removes many ads in one step. It can be turned back on from the Undo log or the Debloater.")
                OutlineButton("Turn off MSA", Modifier.fillMaxWidth()) {
                    if (shizuku != 2) { vm.toast("Connect Shizuku or wireless ADB first, in the Debloater."); return@OutlineButton }
                    scope.launch {
                        val ok = vm.runLogged("Turned off MSA (system ads)", listOf("pm disable-user --user 0 com.miui.msa.global" to "pm enable --user 0 com.miui.msa.global"))
                        if (ok) vm.toast("MSA is off. Some ads may still show inside individual apps.")
                    }
                }
            }
        }
        places.forEach { p ->
            val on = done[p.id] == true
            GlassCard(modifier = Modifier.padding(vertical = 5.dp), padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { done[p.id] = it; prefs.edit().putBoolean(p.id, it).apply() }, colors = CheckboxDefaults.colors(checkedColor = Nova.Green))
                    Text(p.title, color = if (on) Nova.TextDim else Nova.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("Open", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                        val r = AdsWizard.open(context, p)
                        when {
                            !r.opened -> vm.toast("Couldn't open it. Find it by hand using the steps.")
                            !r.exact -> vm.toast("Your phone doesn't let other apps open that exact screen, so this opened the nearest place. Follow the steps from there.")
                        }
                    }.padding(8.dp))
                }
                Text(p.steps, color = Nova.TextDim, fontSize = 13.sp)
                val picked = picks[p.id]
                Text(if (picked != null) "Opens the screen you picked · Change" else "Wrong screen? Pick the right one",
                    color = Nova.Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 6.dp).clickable { pickFor = p })
            }
        }
        Note("Menu names change a little between HyperOS versions. If a switch isn't there, that app has no ads on your version.", Nova.TextFaint, 12)
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Update doctor

@Composable
fun UpdateDoctorPage(vm: MainViewModel) {
    val context = LocalContext.current
    val system by vm.system.collectAsState()
    val life by vm.lifecycle.collectAsState()
    LaunchedEffect(Unit) { vm.loadLifecycle(); if (system.firmware == null && !system.loading) vm.checkSystem(false) }
    val result by produceState<List<Diagnosis>?>(null, system.firmware, life) {
        value = withContext(Dispatchers.IO) {
            UpdateDoctor.run(context, vm.device.romBuild.raw, vm.device.model, life?.eolDate,
                system.firmware?.latestForMyBranch?.raw, system.firmware?.updateAvailable)
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Note("Answers \"why don't I have the update yet?\" from what your phone reports. It only reads; it changes nothing.")
        val r = result
        if (r == null) Note("Checking…") else {
            val worst = r.maxOfOrNull { if (it.status == 3) 0 else it.status } ?: 0
            GlassCard(brush = Nova.heroGradient) {
                Text(when (worst) { 2 -> "Found something that blocks updates"; 1 -> "Nothing blocks updates, but read the notes"; else -> "Nothing on your phone blocks updates" },
                    color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("${vm.device.romBuild.raw} · ${vm.device.model}", color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono)
            }
            Spacer(Modifier.height(8.dp))
            GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                r.forEachIndexed { i, d ->
                    if (i > 0) ThinDivider()
                    Row(Modifier.padding(vertical = 10.dp)) {
                        val c = when (d.status) { 0 -> Nova.Green; 1 -> Nova.Amber; 2 -> Nova.Red; else -> Nova.TextFaint }
                        Spacer(Modifier.padding(top = 6.dp).size(10.dp).clip(CircleShape).background(c))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(d.title, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                            Text(d.detail, color = Nova.TextDim, fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlineButton("Check in Xiaomi's updater", Modifier.fillMaxWidth()) { openSystemUpdater(context) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Undo a system app update

@Composable
fun RollbackPage(vm: MainViewModel) {
    val context = LocalContext.current
    val shizuku by vm.shizuku.collectAsState()
    var refresh by remember { mutableStateOf(0) }
    val apps by produceState<List<UpdatedSystemApp>?>(null, refresh) { value = withContext(Dispatchers.IO) { SystemAppRollback.list(context) } }
    var confirm by remember { mutableStateOf<UpdatedSystemApp?>(null) }
    confirm?.let { a ->
        AlertDialog(onDismissRequest = { confirm = null }, containerColor = Nova.BgBottom,
            title = { Text("Roll back ${a.label}?", color = Nova.Text) },
            text = { Text("This removes the update and puts back the version that came with your system. The app's data stays, but some settings inside it may reset.", color = Nova.TextDim) },
            confirmButton = { TextButton({ val x = a; confirm = null; vm.rollbackSystemApp(x.pkg, x.label) { refresh++ } }) { Text("Roll back", color = Nova.Red, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } })
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Note("If a system app update misbehaves, put back the version that came with your HyperOS build.")
        NeedsShell(vm)
        val list = apps
        when {
            list == null -> Note("Loading…")
            list.isEmpty() -> Note("No updated system apps found.")
            else -> {
                SectionHeader("Updated system apps", list.size, Nova.Accent)
                GlassCard(padding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                    list.forEachIndexed { i, a ->
                        if (i > 0) ThinDivider()
                        val locked = a.pkg in SystemAppRollback.PROTECTED
                        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(a.pkg, 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.label, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(a.version ?: a.pkg, color = Nova.TextDim, fontSize = 11.sp, fontFamily = Nova.Mono)
                            }
                            when {
                                locked -> Text("Protected", color = Nova.TextFaint, fontSize = 12.sp)
                                ShellBridge.SUPPORTED && shizuku == 2 -> Text("Roll back", color = Nova.Red, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { confirm = a }.padding(6.dp))
                                else -> Text("App info", color = Nova.Accent, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { NotificationFixer.openAppDetails(context, a.pkg) }.padding(6.dp))
                            }
                        }
                    }
                }
                Note("Without Shizuku: open App info, tap the three dots, then Uninstall updates. Protected apps like Google Play services and System UI can't be rolled back here, because that can break the phone.", Nova.TextFaint, 12)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Shizuku auto-start

@Composable
fun AutoStartPage(vm: MainViewModel) {
    val context = LocalContext.current
    val shizuku by vm.shizuku.collectAsState()
    var on by remember { mutableStateOf(AutoStart.enabled(context)) }
    var granted by remember { mutableStateOf(AutoStart.canWriteSecure(context)) }
    var trusted by remember { mutableStateOf(AutoStart.trusted(context)) }
    var wifi by remember { mutableStateOf(AutoStart.currentWifi(context)) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        wifi = AutoStart.currentWifi(context)
        if (!ok) vm.toast("Without location permission, Android hides the Wi-Fi name, so auto-start can't tell trusted networks apart.")
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        if (!ShellBridge.SUPPORTED) {
            Note("Auto-start is part of the GitHub edition, because it needs Shizuku or wireless ADB.", Nova.Amber)
            return@Column
        }
        Note("After a restart, Wireless debugging turns off, so Shizuku and XyperOTA's ADB mode stop working until you start them again. This turns Wireless debugging back on by itself, but only on Wi-Fi networks you trust.")
        ConnectionCard(vm)
        Spacer(Modifier.height(8.dp))
        GlassCard {
            Text("1. Allow it once", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            Note("XyperOTA needs permission to change Wireless debugging. It's granted through Shizuku or ADB, once.")
            if (granted) Text("Allowed", color = Nova.Green, fontWeight = FontWeight.Bold)
            else OutlineButton("Allow", Modifier.fillMaxWidth()) {
                if (shizuku != 2) vm.toast("Connect Shizuku or wireless ADB first.") else vm.grantWriteSecure { granted = it || AutoStart.canWriteSecure(context) }
            }
            Spacer(Modifier.height(10.dp))
            Text("2. Trusted Wi-Fi", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            val w = wifi
            if (w == null) {
                Note("Android shows the Wi-Fi name only with location permission and location turned on.")
                OutlineButton("Allow location to read the Wi-Fi name", Modifier.fillMaxWidth()) { askLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Connected to $w", color = Nova.Text, modifier = Modifier.weight(1f))
                    val t = w in trusted
                    Text(if (t) "Trusted" else "Trust it", color = if (t) Nova.Green else Nova.Accent, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { trusted = if (t) trusted - w else trusted + w; AutoStart.setTrusted(context, trusted) }.padding(6.dp))
                }
            }
            trusted.filter { it != w }.forEach { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n, color = Nova.TextDim, modifier = Modifier.weight(1f))
                    Text("Remove", color = Nova.TextFaint, modifier = Modifier.clickable { trusted = trusted - n; AutoStart.setTrusted(context, trusted) }.padding(6.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("3. Turn on after restart", color = Nova.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                NovaSwitch(on, { v ->
                    if (v && !granted) { vm.toast("Do step 1 first."); return@NovaSwitch }
                    if (v && trusted.isEmpty()) { vm.toast("Trust at least one Wi-Fi network first."); return@NovaSwitch }
                    on = v; AutoStart.setEnabled(context, v)
                })
            }
        }
        Spacer(Modifier.height(8.dp))
        Note("For Shizuku itself, also turn on Start on boot in the Shizuku app's settings. Wireless debugging lets paired computers control the phone, which is why it only turns on at trusted networks.", Nova.TextFaint, 12)
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Debloat profiles

@Composable
fun DebloatProfilesPage(vm: MainViewModel) {
    val context = LocalContext.current
    val shizuku by vm.shizuku.collectAsState()
    var refresh by remember { mutableStateOf(0) }
    val profiles = remember(refresh) { DebloatProfiles.list(context) }
    val back = remember(refresh) { DebloatWatch.turnedBackOn(context) }
    var name by remember { mutableStateOf("My list") }
    var imported by remember { mutableStateOf("") }
    var applying by remember { mutableStateOf<DebloatProfile?>(null) }
    applying?.let { p ->
        AlertDialog(onDismissRequest = { applying = null }, containerColor = Nova.BgBottom,
            title = { Text("Apply ${p.name}?", color = Nova.Text) },
            text = { Text("Turns off ${p.packages.size} apps if they're on this phone. Protected apps are skipped. Every app goes in the Undo log.", color = Nova.TextDim) },
            confirmButton = { TextButton({
                val x = p; applying = null
                vm.applyProfile(x) { off, skipped -> vm.toast("Turned off $off apps. Skipped $skipped (not on this phone, protected or already off)."); refresh++ }
            }) { Text("Apply", fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton({ applying = null }) { Text("Cancel") } })
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        if (!ShellBridge.SUPPORTED) { Note("Debloat profiles are part of the GitHub edition.", Nova.Amber); return@Column }
        if (back.isNotEmpty()) {
            GlassCard(padding = PaddingValues(14.dp)) {
                Text("${back.size} app${if (back.size == 1) "" else "s"} came back on", color = Nova.Amber, fontWeight = FontWeight.Bold)
                Note("A system update turned these back on: ${back.joinToString(", ")}")
                OutlineButton("Turn them off again", Modifier.fillMaxWidth()) {
                    if (shizuku != 2) vm.toast("Connect Shizuku or wireless ADB first.")
                    else vm.applyProfile(DebloatProfile("Turned back on", "", back)) { off, _ -> vm.toast("Turned $off apps off again."); refresh++ }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        GlassCard {
            Text("Save what you've turned off", color = Nova.Text, fontWeight = FontWeight.SemiBold)
            val current = vm.currentDebloatProfile(name)
            Note("${current.packages.size} apps turned off with XyperOTA.")
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlineButton("Save list", Modifier.fillMaxWidth()) {
                if (current.packages.isEmpty()) vm.toast("Nothing turned off yet.") else { DebloatProfiles.save(context, vm.currentDebloatProfile(name.ifBlank { "My list" })); refresh++ }
            }
        }
        SectionHeader("Saved lists", profiles.size, Nova.Accent)
        if (profiles.isEmpty()) Note("No saved lists yet.")
        profiles.forEach { p ->
            GlassCard(modifier = Modifier.padding(vertical = 4.dp), padding = PaddingValues(14.dp)) {
                Text(p.name, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                Text("${p.packages.size} apps" + (if (p.device.isNotEmpty()) " · ${p.device}" else ""), color = Nova.TextDim, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Text("Apply", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                        if (shizuku != 2) vm.toast("Connect Shizuku or wireless ADB first.") else applying = p })
                    Text("Share", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, p.toText())
                        runCatching { context.startActivity(Intent.createChooser(send, "Share debloat list").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    })
                    Text("Delete", color = Nova.TextFaint, modifier = Modifier.clickable { DebloatProfiles.delete(context, p.name); refresh++ })
                }
            }
        }
        SectionHeader("Use a friend's list", color = Nova.Cyan)
        GlassCard {
            Note("Paste a list someone shared from XyperOTA. Check it before applying: only use lists from people you trust, for the same phone.")
            OutlinedTextField(imported, { imported = it }, label = { Text("Shared list") }, modifier = Modifier.fillMaxWidth().height(120.dp))
            Spacer(Modifier.height(8.dp))
            OutlineButton("Add list", Modifier.fillMaxWidth()) {
                val p = DebloatProfile.fromText(imported)
                if (p == null) vm.toast("That isn't a XyperOTA debloat list.")
                else { DebloatProfiles.save(context, p); imported = ""; refresh++; vm.toast("Added ${p.name} with ${p.packages.size} apps.") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Undo log

@Composable
fun UndoLogPage(vm: MainViewModel) {
    val context = LocalContext.current
    val shizuku by vm.shizuku.collectAsState()
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    val entries = remember(refresh) { TweakLog.list(context).reversed() }
    var resetAsk by remember { mutableStateOf(false) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    if (resetAsk) {
        AlertDialog(onDismissRequest = { resetAsk = false }, containerColor = Nova.BgBottom,
            title = { Text("Undo every change?", color = Nova.Text) },
            text = { Text("Puts back ${entries.count { it.undo != null }} changes, newest first. Rollbacks of system apps can't be undone this way.", color = Nova.TextDim) },
            confirmButton = { TextButton({
                resetAsk = false
                scope.launch {
                    var ok = 0
                    entries.filter { it.undo != null }.forEach { if (TweakLog.undo(context, it) == null) ok++ }
                    vm.toast("Undid $ok changes."); refresh++
                }
            }) { Text("Reset all", color = Nova.Red, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton({ resetAsk = false }) { Text("Cancel") } })
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Note("Every change XyperOTA makes to your phone is listed here, newest first, with a way to put it back.")
        if (ShellBridge.SUPPORTED && shizuku != 2) Note("Connect Shizuku or wireless ADB to undo changes.", Nova.Amber)
        if (entries.isEmpty()) Note("No changes yet.")
        else {
            OutlineButton("Reset all", Modifier.fillMaxWidth()) { if (shizuku != 2) vm.toast("Connect Shizuku or wireless ADB first.") else resetAsk = true }
            Spacer(Modifier.height(8.dp))
            GlassCard(padding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                entries.forEachIndexed { i, e: TweakEntry ->
                    if (i > 0) ThinDivider()
                    Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.title, color = Nova.Text, fontSize = 14.sp)
                            Text(fmt.format(Date(e.time)), color = Nova.TextFaint, fontSize = 11.sp)
                            if (e.undo == null) e.note?.let { Text(it, color = Nova.TextDim, fontSize = 11.sp) }
                        }
                        if (e.undo != null) Text("Undo", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                            if (shizuku != 2) { vm.toast("Connect Shizuku or wireless ADB first."); return@clickable }
                            scope.launch { vm.toast(TweakLog.undo(context, e) ?: "Undone."); refresh++ }
                        }.padding(6.dp))
                        else Text("Remove", color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.clickable { TweakLog.remove(context, e.id); refresh++ }.padding(6.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Suppress("unused")
private fun copyText(context: Context, text: String) =
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("text", text))

/** Lists the screens this phone has for one ad step. Try each; when one is right, keep it. */
@Composable
private fun ScreenPicker(p: com.aadil.novaupdater.tools.AdPlace, onPicked: (android.content.ComponentName?) -> Unit) {
    val context = LocalContext.current
    val list = remember { com.aadil.novaupdater.tools.DeepLink.candidates(context, p) }
    var tried by remember { mutableStateOf<android.content.ComponentName?>(null) }
    androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            Note("These are the screens your phone lets other apps open for ${p.title}. Tap Try, look for the switch in the steps, then come back. If it was the right one, tap Use this.")
            Spacer(Modifier.height(8.dp))
            if (list.isEmpty()) Note("Your phone doesn't let other apps open any screen here, so Open starts from the app itself.", Nova.TextFaint, 12)
        }
        items(list.size) { i ->
            val c = list[i]
            GlassCard(modifier = Modifier.padding(vertical = 4.dp), padding = PaddingValues(14.dp)) {
                Text(c.className.substringAfterLast('.'), color = Nova.Text, fontWeight = FontWeight.SemiBold)
                Text(c.packageName, color = Nova.TextDim, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Text("Try", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                        if (com.aadil.novaupdater.tools.DeepLink.tryOpen(context, c)) tried = c
                    }.padding(vertical = 4.dp))
                    if (tried == c) Text("Use this", color = Nova.Green, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onPicked(c) }.padding(vertical = 4.dp))
                }
            }
        }
        item {
            Text("Go back to the default", color = Nova.TextDim, modifier = Modifier.padding(top = 12.dp).clickable { onPicked(null) }.padding(vertical = 6.dp))
        }
    }
}
