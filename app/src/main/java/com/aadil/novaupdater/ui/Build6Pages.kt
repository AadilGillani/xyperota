package com.aadil.novaupdater.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.aadil.novaupdater.R
import com.aadil.novaupdater.tools.BuildWatchWorker
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aadil.novaupdater.core.RomRow
import com.aadil.novaupdater.data.MainViewModel
import com.aadil.novaupdater.tools.FileHash
import com.aadil.novaupdater.tools.HeatSample
import com.aadil.novaupdater.tools.HeatTest
import com.aadil.novaupdater.tools.PublishedRoms
import com.aadil.novaupdater.tools.RollbackState
import com.aadil.novaupdater.tools.RolloutWatchWorker
import com.aadil.novaupdater.tools.RegionHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------- shared bits

@Composable
private fun Para(text: String, color: Color = Nova.TextDim, size: Int = 14) =
    Text(text, color = color, fontSize = size.sp, modifier = Modifier.padding(vertical = 3.dp))

@Composable
private fun Steps(lines: List<String>) {
    lines.forEachIndexed { i, t ->
        Row(Modifier.padding(vertical = 4.dp)) {
            Text("${i + 1}.", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
            Text(t, color = Nova.Text, fontSize = 14.sp)
        }
    }
}

@Composable
private fun WarningBox(title: String, text: String) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(18.dp))
            .border(2.dp, Nova.Red, RoundedCornerShape(18.dp)).padding(14.dp),
    ) {
        Text(title, color = Nova.Red, fontWeight = FontWeight.Bold)
        Text(text, color = Nova.Text, fontSize = 14.sp)
    }
}

@Composable
private fun Tags(vararg tags: Pair<String, Color>) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
        tags.forEach { (t, c) -> StatusChip(t, c) }
    }
}

private fun copy(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
}

// ---------------------------------------------------------------- Anti-rollback

@Composable
fun AntiRollbackPage(vm: MainViewModel) {
    val context = LocalContext.current
    val state by produceState<RollbackState?>(null) { value = withContext(Dispatchers.IO) { RollbackState.read() } }
    var romIndex by remember { mutableStateOf<Int?>(null) }
    var romNote by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText().take(200_000) } }.getOrNull()
        val idx = text?.let(RollbackState::indexFromScript)
        romIndex = idx
        romNote = if (idx == null) "That file has no anti-rollback number. Pick flash_all.bat or flash_all.sh from the unpacked fastboot package." else null
    }
    val s = state
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Para("Xiaomi phones refuse fastboot packages with a lower anti-rollback number than the phone has. Trying to force one can stop the phone from starting, so check before going back to an older build.")
        SectionHeader("Your phone", color = Nova.Accent)
        GlassCard {
            if (s == null) Text("Reading…", color = Nova.TextDim) else {
                InfoRow("Anti-rollback number", s.antiIndex?.toString() ?: "Not shared with apps")
                InfoRow("Bootloader", when (s.unlocked) { true -> "Unlocked"; false -> "Locked"; null -> "Couldn't read" },
                    if (s.unlocked == true) Nova.Amber else Nova.Text)
                InfoRow("Security patch", s.securityPatch)
                InfoRow("Installed build", vm.device.romBuild.raw)
                if (s.antiIndex == null) {
                    Spacer(Modifier.height(6.dp))
                    Text("This phone doesn't report its number to apps. On a computer, you can see it with the command fastboot getvar anti while the phone is in Fastboot.",
                        color = Nova.TextDim, fontSize = 12.sp)
                }
            }
        }
        SectionHeader("Check a fastboot package", color = Nova.Cyan)
        GlassCard {
            Text("Unpack the package on your phone or computer, then pick its flash_all.bat or flash_all.sh file. Or type the number from CURRENT_ANTI_VER in that file.",
                color = Nova.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            GradientButton("Pick flash_all file", Modifier.fillMaxWidth()) { pick.launch(arrayOf("*/*")) }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(typed, { typed = it.filter(Char::isDigit).take(3); romIndex = typed.toIntOrNull(); romNote = null },
                label = { Text("Package's anti-rollback number") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            romNote?.let { Text(it, color = Nova.Amber, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
            val phone = s?.antiIndex
            val rom = romIndex
            if (rom != null) {
                Spacer(Modifier.height(10.dp))
                val (text, color) = when {
                    phone == null -> "The package's number is $rom. Your phone doesn't share its number, so check it with fastboot getvar anti before flashing." to Nova.Amber
                    rom < phone -> "Don't flash this package. Its number ($rom) is lower than your phone's ($phone), so the phone will refuse it, and forcing it can stop the phone from starting." to Nova.Red
                    rom == phone -> "Same number ($rom) as your phone. The anti-rollback check allows it. It still wipes your phone unless you use the save user data script, which only works for the same region and a newer build." to Nova.Green
                    else -> "Higher number ($rom) than your phone ($phone). The check allows it, but after flashing, you can never go back to builds with $phone or lower." to Nova.Amber
                }
                Text(text, color = color, fontWeight = FontWeight.SemiBold)
            }
        }
        WarningBox("Other regions' builds",
            "Flashing another region's package needs an unlocked bootloader, wipes the phone, and can break features like NFC payments or carrier settings. Anti-rollback applies there too.")
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- MD5 verifier

@Composable
fun VerifyPage(vm: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val published = remember { PublishedRoms.load(context) }
    var expected by remember { mutableStateOf("") }
    var fileName by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var result by remember { mutableStateOf<Pair<String, String>?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        result = null; progress = 0f
        // Fill in the published MD5 when the file name matches a build we know.
        if (expected.isBlank()) published.firstOrNull { it.md5 != null && fileName!!.contains(it.version) }?.let { expected = it.md5!! }
        job = scope.launch {
            val r = runCatching { FileHash.md5(context, uri) { p -> progress = p } }.getOrNull()
            result = r; progress = null
            if (r == null) vm.toast("Couldn't read that file.")
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Para("Check that a ROM you downloaded is complete and unchanged before you install it. A different MD5 means the file is damaged or not the official one, so download it again.")
        GlassCard {
            OutlinedTextField(expected, { expected = it.trim().lowercase().take(64) }, label = { Text("Published MD5") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = androidx.compose.ui.text.TextStyle(fontFamily = Nova.Mono, fontSize = 13.sp))
            Text("Copy it from the build page. XyperOTA fills it in for builds in its own list.", color = Nova.TextFaint, fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(10.dp))
            GradientButton(if (progress != null) "Checking…" else "Pick the downloaded file", Modifier.fillMaxWidth(), enabled = progress == null) {
                pick.launch(arrayOf("*/*"))
            }
            progress?.let { p ->
                Spacer(Modifier.height(10.dp))
                MiniBar(p, Nova.Accent, Modifier.fillMaxWidth())
                Text("${(p * 100).toInt()}% of ${fileName ?: "file"}", color = Nova.TextDim, fontSize = 12.sp)
                Text("Cancel", color = Nova.TextFaint, modifier = Modifier.clickable { job?.cancel(); progress = null }.padding(vertical = 6.dp))
            }
        }
        result?.let { (md5, sha) ->
            val match = expected.length == 32 && expected == md5
            SectionHeader("Result", color = if (match) Nova.Green else Nova.Accent)
            GlassCard {
                Text(fileName ?: "", color = Nova.TextDim, fontSize = 12.sp)
                when {
                    expected.length != 32 -> Text("No published MD5 to compare with. Paste one above to check.", color = Nova.Amber, fontWeight = FontWeight.SemiBold)
                    match -> Text("Matches. The file is complete and unchanged.", color = Nova.Green, fontWeight = FontWeight.Bold)
                    else -> Text("Doesn't match. Don't install this file; download it again.", color = Nova.Red, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Text("MD5", color = Nova.TextDim, fontSize = 12.sp)
                Text(md5, color = Nova.Text, fontFamily = Nova.Mono, fontSize = 13.sp, modifier = Modifier.clickable { copy(context, "MD5", md5); vm.toast("Copied MD5") })
                Text("SHA-256", color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                Text(sha, color = Nova.Text, fontFamily = Nova.Mono, fontSize = 12.sp, modifier = Modifier.clickable { copy(context, "SHA-256", sha); vm.toast("Copied SHA-256") })
            }
        }
        if (published.isNotEmpty()) {
            SectionHeader("Published MD5 numbers", published.count { it.md5 != null }, Nova.Cyan)
            GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                published.filter { it.md5 != null }.forEachIndexed { i, e ->
                    if (i > 0) ThinDivider()
                    Column(Modifier.fillMaxWidth().clickable { expected = e.md5!! }.padding(vertical = 8.dp)) {
                        Text(e.version, color = Nova.Text, fontFamily = Nova.Mono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(listOfNotNull(e.device, e.region, e.size).joinToString(" · "), color = Nova.TextDim, fontSize = 12.sp)
                    }
                }
            }
            Text("Tap one to use its MD5. From the shared list on the XyperOTA website.", color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Bootloader unlock and flashing guides

@Composable
fun FlashingGuidesPage(vm: MainViewModel) {
    val state by produceState<RollbackState?>(null) { value = withContext(Dispatchers.IO) { RollbackState.read() } }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        WarningBox("Read this first",
            "Flashing the wrong file can wipe your phone or stop it starting. Back up your photos, chats and files first, keep the battery above 50%, and only use a package made for your exact phone and region.")
        GlassCard {
            InfoRow("Your bootloader", when (state?.unlocked) { true -> "Unlocked"; false -> "Locked"; null -> if (state == null) "Reading…" else "Couldn't read" })
            InfoRow("Your build", vm.device.romBuild.raw)
        }

        SectionHeader("1. Install an update package from Settings", color = Nova.Accent)
        GlassCard {
            Tags("No unlock needed" to Nova.Green, "Keeps your data" to Nova.Green)
            Para("For a recovery (OTA) package of a newer build for your phone and region.")
            Steps(listOf(
                "Check the package's codename and region letters match your phone. The Decoder reads both from the build number.",
                "Check the file with the ROM download verifier.",
                "Copy the package to your phone's storage.",
                "Open Settings, then About phone, and tap the HyperOS (or MIUI) logo several times until it says additional features are on.",
                "Tap the three dots at the top right and choose the option to pick an update package.",
                "Pick the file and tap Update. The phone restarts to install it.",
            ))
            Para("The logo taps and the package option come from tech sites, and the wording varies between versions.", Nova.TextFaint, 12)
        }

        SectionHeader("2. Unlock the bootloader", color = Nova.Red)
        GlassCard {
            Tags("Wipes your phone" to Nova.Red, "Ends warranty" to Nova.Red)
            Para("Needed before any fastboot flash. Xiaomi recommends that most people keep it locked.")
            Para("Xiaomi says unlocking ends the official warranty, can expose your data to unverified software, and wipes your data on most phones. Banking and payment apps may stop working.", Nova.Text)
            SectionHeader("The waiting period", color = Nova.Amber)
            Steps(listOf(
                "Only accounts outside mainland China can apply, through the Xiaomi Community app, which Xiaomi calls the only official way.",
                "Put a SIM in the phone and turn on Bind account and device in Developer options (under Mi Unlock status).",
                "Wait: usually 15 days with the phone online, sometimes 60. The Community app shows when you can unlock.",
                "Each account can unlock up to 3 phones, one per month.",
                "When the wait ends, unlock with Xiaomi's Mi Unlock tool on a computer. This wipes the phone.",
            ))
            Para("Xiaomi warns against other unlock tools and paid unlock services. Source: Xiaomi's Boot Loader Lock FAQ on mi.com.", Nova.TextFaint, 12)
        }

        SectionHeader("3. Flash a fastboot package with Mi Flash", color = Nova.Cyan)
        GlassCard {
            Tags("Unlocked bootloader" to Nova.Amber, "Needs a computer" to Nova.Cyan)
            Steps(listOf(
                "Download the fastboot package for your exact phone and region, check its MD5, and unpack it on the computer.",
                "Check the anti-rollback number with the Anti-rollback check before going to an older build.",
                "Turn the phone off, then hold Power and Volume down until Fastboot shows, and connect the cable.",
                "In Mi Flash, pick the unpacked folder and choose a script at the bottom.",
                "Press Flash and don't unplug until it says success.",
            ))
            Spacer(Modifier.height(6.dp))
            InfoRow("Clean all", "Installs and wipes")
            InfoRow("Save user data", "Keeps data; same region, same or newer build only")
            InfoRow("Clean all and lock", "Wipes and locks again (Mi Flash's default)", Nova.Amber)
            WarningBox("Careful with Clean all and lock",
                "Only lock again with Xiaomi's official package for your phone and region. Locking with anything else can leave the phone unable to start.")
        }

        SectionHeader("4. Go back to stock and lock again", color = Nova.Accent2)
        GlassCard {
            Tags("Wipes your phone" to Nova.Red)
            Para("Xiaomi's own way to relock is to reinstall the official package with the flash_all_lock script, which is what Clean all and lock runs. Follow guide 3 with that option and the official package.", Nova.Text)
        }
        Para("XyperOTA never flashes, unlocks or wipes anything itself.", Nova.TextFaint, 12)
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Before you update

@Composable
fun BeforeUpdatePage(vm: MainViewModel) {
    val context = LocalContext.current
    val items = listOf(
        "Charge to at least 50%, or keep it plugged in.",
        "Use Wi-Fi: system updates are large.",
        "Back up photos and chats (Google Photos, WhatsApp backup).",
        "Back up the phone with Xiaomi's Backup or Google One.",
        "Keep 5 GB or more free space.",
        "Write down your screen lock: some updates ask for it after restarting.",
        "Check the build is for your region (Decoder) and isn't older than yours (Anti-rollback check).",
    )
    val done = remember { mutableStateMapOf<Int, Boolean>() }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Para("Tick each one before you install a system update.")
        GlassCard(padding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
            items.forEachIndexed { i, t ->
                Row(Modifier.fillMaxWidth().clickable { done[i] = done[i] != true }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(done[i] == true, { done[i] = it }, colors = CheckboxDefaults.colors(checkedColor = Nova.Green))
                    Text(t, color = if (done[i] == true) Nova.TextDim else Nova.Text, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val all = done.count { it.value } == items.size
        GradientButton(if (all) "Open system updater" else "${done.count { it.value }} of ${items.size} done", Modifier.fillMaxWidth(), enabled = all) {
            openSystemUpdater(context)
        }
        Spacer(Modifier.height(8.dp))
        OutlineButton("Open Xiaomi Backup", Modifier.fillMaxWidth()) {
            val i = context.packageManager.getLaunchIntentForPackage("com.miui.backup") ?: android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
            runCatching { context.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Screen and hardware tests

private enum class HwTest { COLORS, TOUCH }

@Composable
fun HardwareTestsPage(vm: MainViewModel) {
    val context = LocalContext.current
    var full by remember { mutableStateOf<HwTest?>(null) }
    var torch by remember { mutableStateOf(false) }
    val sensors = remember { context.getSystemService(SensorManager::class.java) }
    val readings = remember { mutableStateMapOf<String, String>() }
    DisposableEffect(Unit) {
        val wanted = listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_LIGHT, Sensor.TYPE_PROXIMITY, Sensor.TYPE_MAGNETIC_FIELD)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                readings[e.sensor.name] = when (e.sensor.type) {
                    Sensor.TYPE_LIGHT -> "%.0f lux".format(e.values[0])
                    Sensor.TYPE_PROXIMITY -> if (e.values[0] < e.sensor.maximumRange) "Near" else "Far"
                    else -> e.values.take(3).joinToString("  ") { "%.1f".format(it) }
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        wanted.mapNotNull { sensors?.getDefaultSensor(it) }.forEach { sensors?.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose {
            sensors?.unregisterListener(listener)
            if (torch) setTorch(context, false)
        }
    }
    full?.let { t ->
        Dialog(onDismissRequest = { full = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            when (t) { HwTest.COLORS -> ColorTest { full = null }; HwTest.TOUCH -> TouchTest { full = null } }
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        SectionHeader("Screen", color = Nova.Accent)
        GlassCard {
            Para("Colours: fills the screen with one colour at a time so you can spot dead pixels, stuck pixels, burn-in or uneven brightness. Tap to change colour; tap the last one to close.")
            GradientButton("Start colour test", Modifier.fillMaxWidth()) { full = HwTest.COLORS }
            Spacer(Modifier.height(10.dp))
            Para("Touch: draw over the whole screen. Every square you touch turns green, so dead spots stay dark. It also counts how many fingers it sees at once.")
            OutlineButton("Start touch test", Modifier.fillMaxWidth()) { full = HwTest.TOUCH }
        }
        SectionHeader("Sound and vibration", color = Nova.Cyan)
        GlassCard {
            OutlineButton("Play a test tone (loudspeaker)", Modifier.fillMaxWidth()) {
                runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 90).startTone(ToneGenerator.TONE_DTMF_1, 1200) }
                    .onFailure { vm.toast("Couldn't play the tone.") }
            }
            Spacer(Modifier.height(8.dp))
            OutlineButton("Vibrate", Modifier.fillMaxWidth()) {
                val v = context.getSystemService(Vibrator::class.java)
                if (v?.hasVibrator() == true) v.vibrate(VibrationEffect.createOneShot(600, VibrationEffect.DEFAULT_AMPLITUDE))
                else vm.toast("This phone reports no vibration motor.")
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Flashlight", color = Nova.Text, modifier = Modifier.weight(1f))
                NovaSwitch(torch, { on -> if (setTorch(context, on)) torch = on else vm.toast("Couldn't switch the flashlight.") })
            }
        }
        SectionHeader("Sensors", color = Nova.Green)
        GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            Text("Move the phone and cover the top of the screen to see the values change.", color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
            if (readings.isEmpty()) Text("Waiting for sensors…", color = Nova.TextDim, modifier = Modifier.padding(vertical = 8.dp))
            readings.toSortedMap().entries.forEachIndexed { i, (name, value) ->
                if (i > 0) ThinDivider()
                Row(Modifier.padding(vertical = 8.dp)) {
                    Text(name, color = Nova.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(value, color = Nova.Accent, fontFamily = Nova.Mono, fontSize = 13.sp, maxLines = 1,
                        modifier = Modifier.widthIn(max = 170.dp))
                }
            }
            val count = sensors?.getSensorList(Sensor.TYPE_ALL)?.size ?: 0
            Text("$count sensors in total.", color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun setTorch(context: Context, on: Boolean): Boolean = runCatching {
    val cm = context.getSystemService(CameraManager::class.java)
    val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    cm.setTorchMode(id, on)
    true
}.getOrDefault(false)

@Composable
private fun ColorTest(onDone: () -> Unit) {
    val colors = listOf(Color.Red, Color.Green, Color.Blue, Color.White, Color.Black, Color(0xFF808080))
    var i by remember { mutableStateOf(0) }
    Box(Modifier.fillMaxSize().background(colors[i]).clickable { if (i == colors.lastIndex) onDone() else i++ }) {
        if (i == 0) Text("Tap to go to the next colour", color = Color.White, modifier = Modifier.align(Alignment.Center))
    }
}

@Composable
private fun TouchTest(onDone: () -> Unit) {
    val cols = 9
    val rows = 18
    val hit = remember { mutableStateListOf<Int>() }
    var fingers by remember { mutableStateOf(0) }
    var maxFingers by remember { mutableStateOf(0) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val ev = awaitPointerEvent()
                        val down = ev.changes.filter { it.pressed }
                        fingers = down.size
                        if (down.size > maxFingers) maxFingers = down.size
                        down.forEach { c ->
                            val cx = (c.position.x / size.width * cols).toInt().coerceIn(0, cols - 1)
                            val cy = (c.position.y / size.height * rows).toInt().coerceIn(0, rows - 1)
                            val k = cy * cols + cx
                            if (k !in hit) hit.add(k)
                        }
                    } while (ev.changes.any { it.pressed })
                    fingers = 0
                }
            },
        ) {
            val w = size.width / cols
            val h = size.height / rows
            for (y in 0 until rows) for (x in 0 until cols) {
                val k = y * cols + x
                drawRect(if (k in hit) Color(0xFF1DB954) else Color(0xFF202020), Offset(x * w + 1, y * h + 1), Size(w - 2, h - 2))
            }
        }
        Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(Color(0xCC000000)).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${hit.size} of ${cols * rows} squares", color = Color.White, fontWeight = FontWeight.Bold)
            Text("Fingers now: $fingers · most at once: $maxFingers", color = Color.White, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Text(if (hit.size == cols * rows) "All squares work. Tap here to close." else "Tap here to close", color = Color(0xFF8AB4F8),
                fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onDone() })
        }
    }
}

// ---------------------------------------------------------------- Heat and throttling

@Composable
fun HeatTestPage(vm: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var minutes by remember { mutableStateOf(3) }
    val samples = remember { mutableStateListOf<HeatSample>() }
    var running by remember { mutableStateOf<Job?>(null) }
    var stopNote by remember { mutableStateOf<String?>(null) }
    val startTemp = remember { mutableStateOf<Float?>(null) }
    DisposableEffect(Unit) { onDispose { running?.cancel() } }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Para("Runs every CPU core at full speed and measures how much work gets done every 2 seconds. If the phone slows itself down to cool off (throttling), the line drops. It stops by itself if the battery reaches 45 °C.")
        GlassCard {
            Text("Length", color = Nova.TextDim, fontSize = 12.sp)
            SegmentedToggle(listOf(1, 3, 5), minutes, { "$it min" }) { if (running == null) minutes = it }
            Spacer(Modifier.height(10.dp))
            if (running == null) {
                GradientButton("Start the test", Modifier.fillMaxWidth()) {
                    samples.clear(); stopNote = null
                    startTemp.value = HeatTest.batteryTemp(context)
                    running = scope.launch {
                        stopNote = runCatching { HeatTest.run(context, minutes * 60) { s -> samples.add(s) } }.getOrNull()
                        running = null
                    }
                }
                Text("Close other apps first, and don't run it while charging or in a case, for a fair result.", color = Nova.TextFaint, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp))
            } else {
                OutlineButton("Stop", Modifier.fillMaxWidth()) { running?.cancel(); running = null; stopNote = "Stopped." }
                val left = minutes * 60 - (samples.lastOrNull()?.second ?: 0)
                Text("Running… ${left}s left. Keep this screen open.", color = Nova.Accent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (samples.size >= 2) {
            val peak = samples.maxOf { it.score }.coerceAtLeast(1)
            val tail = samples.takeLast(5)
            val end = tail.map { it.score }.average()
            val keep = (end / peak * 100).toInt()
            val last = samples.last()
            SectionHeader("Result", color = Nova.Accent)
            GlassCard {
                Canvas(Modifier.fillMaxWidth().height(140.dp)) {
                    val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
                    val path = Path()
                    samples.forEachIndexed { i, s ->
                        val x = i * stepX
                        val y = size.height - (s.score.toFloat() / peak) * size.height * 0.95f
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, Color(0xFF7C8CFF), style = Stroke(width = 5f))
                }
                Text("Performance over time (top = fastest)", color = Nova.TextFaint, fontSize = 11.sp)
                Spacer(Modifier.height(8.dp))
                InfoRow("Speed kept", "$keep% of peak", when { keep >= 85 -> Nova.Green; keep >= 70 -> Nova.Amber; else -> Nova.Red })
                InfoRow("Battery temperature", listOfNotNull(startTemp.value?.let { "%.1f".format(it) }, last.batteryC?.let { "%.1f °C".format(it) }).joinToString(" → "))
                if (Build.VERSION.SDK_INT >= 29) InfoRow("Phone's heat level", HeatTest.thermalLabel(last.thermal))
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        running != null -> "Still running."
                        keep >= 85 -> "Little throttling: the phone kept most of its speed."
                        keep >= 70 -> "Some throttling: the phone slowed down to stay cool, which is normal under long heavy use like gaming."
                        else -> "Strong throttling: the phone slowed down a lot. A case, charging or a warm room makes this worse."
                    },
                    color = Nova.Text, fontWeight = FontWeight.SemiBold,
                )
                stopNote?.let { Text(it, color = Nova.Amber, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Rollout alerts by region

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RolloutAlertsPage(vm: MainViewModel) {
    val context = LocalContext.current
    val roms by vm.roms.collectAsState()
    LaunchedEffect(Unit) { vm.loadRoms() }
    val scope = rememberCoroutineScope()
    val app = context.applicationContext
    val prefs = remember { app.getSharedPreferences(RolloutWatchWorker.PREFS, Context.MODE_PRIVATE) }
    var saved by remember { mutableStateOf(RolloutWatchWorker.regions(app)) }
    var selection by rememberSaveable { mutableStateOf(ArrayList(saved)) }
    val picked = selection.toSet()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var confirmed by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(BuildWatchWorker.enabled(app)) }
    var checked by remember { mutableStateOf(prefs.getLong(RolloutWatchWorker.LAST, 0L)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            saved = RolloutWatchWorker.regions(app)
            checked = prefs.getLong(RolloutWatchWorker.LAST, 0L)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        enabled = BuildWatchWorker.enabled(app)
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        enabled = BuildWatchWorker.enabled(app)
    }
    val rows = roms.rows
    val stable = remember(rows, vm.device.romBuild) { RegionHistory.stableByRegion(rows, vm.device.romBuild) }
    val covered = stable.keys.count { it in picked }
    // A previously watched region must still be removable while the tracker is offline.
    val regions = (rows.map { it.region }.filter { it.isNotBlank() && it != "Unknown" } + saved + picked).distinct().sorted()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard {
            Text(stringResource(R.string.watch_saved, saved.size), color = Nova.Text, fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.watch_explain), color = Nova.TextDim)
            if (saved.isNotEmpty()) {
                Text(if (checked == 0L) stringResource(R.string.watch_wait)
                    else stringResource(R.string.watch_last, java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(checked))),
                    color = Nova.TextDim)
            }
            if (!enabled && saved.isNotEmpty()) {
                Text(stringResource(R.string.watch_block), color = Nova.Amber)
                androidx.compose.material3.TextButton(onClick = {
                    val channel = app.getSystemService(NotificationManager::class.java)
                        .getNotificationChannel(BuildWatchWorker.CHANNEL)
                    val intent = if (channel?.importance == NotificationManager.IMPORTANCE_NONE &&
                        app.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
                        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_CHANNEL_ID, BuildWatchWorker.CHANNEL)
                    } else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    runCatching { settings.launch(intent.putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName)) }
                        .onFailure { vm.toast(app.getString(R.string.watch_block)) }
                }) { Text(stringResource(R.string.watch_settings), color = Nova.Accent) }
            }
        }
        GlassCard {
            Text(when {
                roms.loading -> stringResource(R.string.checking_updates)
                roms.error != null -> stringResource(R.string.fw_check_failed)
                rows.isEmpty() -> stringResource(R.string.watch_none)
                picked.isEmpty() -> stringResource(R.string.watch_available, stable.size)
                else -> stringResource(R.string.watch_coverage, covered, picked.size)
            }, color = Nova.Text, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (!roms.loading) roms.checkedAt?.let { time ->
                Text(stringResource(R.string.watch_manual_time, java.text.DateFormat.getTimeInstance(
                    java.text.DateFormat.MEDIUM).format(java.util.Date(time))), color = Nova.TextDim, fontSize = 12.sp)
            }
            if (roms.loading) {
                androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = Nova.Accent)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.TextButton(
                    enabled = !saving && !roms.loading,
                    onClick = { vm.loadRoms(force = true) },
                ) { Text(stringResource(R.string.watch_check_now)) }
                if (regions.isNotEmpty()) androidx.compose.material3.TextButton(
                    enabled = !saving,
                    onClick = {
                        selection = if (picked.size == regions.size) arrayListOf() else ArrayList(regions)
                        confirmed = false
                        error = false
                    },
                ) {
                    Text(stringResource(if (picked.size == regions.size) R.string.watch_clear else R.string.watch_all))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                regions.forEach { r ->
                    val on = r in picked
                    val newest = stable[r]?.takeUnless { roms.loading || roms.error != null }
                    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(if (on) Nova.Accent else Nova.CardHigh)
                        .toggleable(value = on, enabled = !saving, role = Role.Checkbox) { select ->
                            selection = ArrayList(if (select) picked + r else picked - r)
                            confirmed = false
                            error = false
                        }.padding(horizontal = 12.dp, vertical = 13.dp)) {
                        Text(if (on) "✓  $r" else r, color = if (on) Nova.OnAccent else Nova.Text, fontWeight = FontWeight.SemiBold)
                        if (!roms.loading) Text(newest ?: stringResource(R.string.watch_missing),
                            color = if (on) Nova.OnAccent else Nova.TextDim, fontSize = 12.sp,
                            fontFamily = if (newest != null) Nova.Mono else androidx.compose.ui.text.font.FontFamily.Default)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            GradientButton(when {
                saving -> stringResource(R.string.loading)
                picked.isEmpty() && saved.isEmpty() -> stringResource(R.string.watch_disabled)
                picked.isEmpty() -> stringResource(R.string.watch_off)
                picked == saved && !error -> stringResource(R.string.watch_ok, saved.size)
                else -> stringResource(R.string.watch_action, picked.size)
            }, Modifier.fillMaxWidth(), enabled = !saving && (saved != picked || error) && (saved.isNotEmpty() || picked.isNotEmpty())) {
                saving = true
                confirmed = false
                error = false
                scope.launch {
                    val success = runCatching { RolloutWatchWorker.setRegions(app, picked) }.getOrDefault(false)
                    saving = false
                    saved = RolloutWatchWorker.regions(app)
                    enabled = BuildWatchWorker.enabled(app)
                    error = !success
                    confirmed = success
                    if (success && picked.isNotEmpty() && Build.VERSION.SDK_INT >= 33 &&
                        app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        runCatching { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    }
                }
            }
            Text(when {
                error -> stringResource(R.string.watch_failed)
                confirmed && saved.isEmpty() -> stringResource(R.string.watch_disabled)
                confirmed && !enabled -> stringResource(R.string.watch_block)
                confirmed -> stringResource(R.string.watch_saved, saved.size)
                picked != saved -> stringResource(R.string.watch_dirty)
                else -> ""
            }, color = if (error || (confirmed && !enabled && saved.isNotEmpty())) Nova.Amber else Nova.Text,
                modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
        Spacer(Modifier.height(20.dp))
    }
}
