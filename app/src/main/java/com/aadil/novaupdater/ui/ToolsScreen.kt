package com.aadil.novaupdater.ui

import androidx.compose.ui.res.stringResource
import com.aadil.novaupdater.R

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Upcoming
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.AppInfoText
import com.aadil.novaupdater.data.MainViewModel
import com.aadil.novaupdater.tools.BatteryEntry
import com.aadil.novaupdater.tools.CheckItem
import com.aadil.novaupdater.tools.CheckLevel
import com.aadil.novaupdater.tools.DeviceCheck
import com.aadil.novaupdater.tools.HiddenSettings
import com.aadil.novaupdater.tools.PermissionGroup
import com.aadil.novaupdater.tools.Safety
import com.aadil.novaupdater.tools.Shortcut
import com.aadil.novaupdater.tools.ShellBridge
import com.aadil.novaupdater.tools.SpecGroup
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter

/** Every tool page. Tool pages open over the current screen, so the list underneath keeps its place. */
enum class ToolPage { APP_MANAGER, INSPECT, FILE_AUDIT, FILE_WORKSPACE, APP_EXPORT, CHECK, HIDDEN, UPCOMING, DEBLOAT, DIALER, CHANGES, SPECS, PERMISSIONS, BATTERY, SUPPORT, ROMS, DECODER, CODES, CODENAMES, SECRET, PHONES, GCAM, ROLLBACK, VERIFY, FLASHING, BEFORE, HARDWARE, HEAT, ROLLOUT, NOTIF, ADS, DOCTOR, ROLLBACKAPP, AUTOSTART, PROFILES, UNDO, NEWS, EOL, RECENTS, TEXT_TOOLS, SCREEN_MEASURE, CONVERTER, COMPASS_LEVEL, JOIN_SCREENSHOTS, PASSWORD_GENERATOR, IMAGE_CODES, PAKISTAN_PRAYERS }

/** One line in the Tools list and its search. */
data class ToolEntry(val page: ToolPage, val title: String, val subtitle: String, val icon: ImageVector, val tint: Color, val keywords: String = "")

/** A group of tools. [home] groups are shown in the Tools list; the rest are found on Overview and in search. */
data class ToolGroup(val title: String, val entries: List<ToolEntry>, val home: Boolean = true)

@Composable
fun toolGroups(): List<ToolGroup> {
    val blue = Color(0xFF3482FF); val green = Color(0xFF1DB26B); val orange = Color(0xFFFF8A00); val red = Color(0xFFF2443A)
    val purple = Color(0xFF8A5CF6); val teal = Color(0xFF14A9E0); val grey = Color(0xFF7D8694)
    val debloatNote = if (ShellBridge.SUPPORTED) "Turn off preinstalled apps, with what each one does" else "Available in the GitHub edition"
    return listOf(
        ToolGroup(stringResource(R.string.updates), listOf(
            ToolEntry(ToolPage.ROMS, "All builds for your phone", "Every region, with changelogs and ROM files", Icons.Rounded.SystemUpdate, blue, "rom recovery fastboot ota firmware changelog"),
            ToolEntry(ToolPage.UPCOMING, "Upcoming updates", "HyperOS 3, 4 and 4.1, Android 16 and 17", Icons.Rounded.Upcoming, purple, "hyperos 4 android 17"),
            ToolEntry(ToolPage.ROLLOUT, "Rollout alerts by region", "A notification when a build reaches the regions you pick", Icons.Rounded.Public, teal, "notification region"),
            ToolEntry(ToolPage.DOCTOR, "Update doctor", "Why you don't have the update yet", Icons.Rounded.MedicalServices, green),
            ToolEntry(ToolPage.BEFORE, "Before you update", "Backup and battery checklist", Icons.Rounded.Checklist, orange, "backup"),
            ToolEntry(ToolPage.CHANGES, stringResource(R.string.app_changes), "What each app update changed inside the app", Icons.Rounded.Difference, blue, "diff"),
            ToolEntry(ToolPage.ROLLBACKAPP, "Undo a system app update", "Go back to the version that came with your system", Icons.Rounded.SettingsBackupRestore, grey, "rollback uninstall updates"),
        )),
        ToolGroup(stringResource(R.string.rom_tools), listOf(
            ToolEntry(ToolPage.VERIFY, "ROM download verifier", "Check a downloaded ROM's MD5", Icons.Rounded.Verified, green, "md5 checksum"),
            ToolEntry(ToolPage.ROLLBACK, "Anti-rollback check", "Whether a fastboot package can go on your phone", Icons.Rounded.Lock, red, "arb"),
            ToolEntry(ToolPage.FLASHING, "Unlock and flashing guides", "Bootloader unlock, Mi Flash and going back to stock", Icons.Rounded.LockOpen, orange, "bootloader mi flash fastboot"),
        )),
        ToolGroup(stringResource(R.string.fixes), listOf(
            ToolEntry(ToolPage.NOTIF, "Notification fixer", "Late WhatsApp or bank alerts? Fix what stops them", Icons.Rounded.NotificationsActive, orange, "battery autostart"),
            ToolEntry(ToolPage.ADS, "Turn off ads", "Every place HyperOS shows ads, one by one", Icons.Rounded.VisibilityOff, red, "msa recommendations"),
            ToolEntry(ToolPage.HIDDEN, "Hidden settings", "Settings screens your phone has but doesn't show", Icons.Rounded.Tune, purple, "activities"),
            ToolEntry(ToolPage.DIALER, "Phone app", "Switch between the Xiaomi and Google phone apps", Icons.Rounded.Call, green, "dialer"),
            ToolEntry(ToolPage.RECENTS, "Recents style", "Opens Home screen settings: Arrange items in Recents", Icons.Rounded.ViewCarousel, teal, "launcher"),
            ToolEntry(ToolPage.AUTOSTART, "Auto-start after restart", "Turn Wireless debugging back on for Shizuku", Icons.Rounded.RestartAlt, grey, "shizuku adb"),
        )),
        ToolGroup(stringResource(R.string.debloat), listOf(
            ToolEntry(ToolPage.DEBLOAT, "Debloater", debloatNote, Icons.Rounded.CleaningServices, orange, "bloatware disable"),
            ToolEntry(ToolPage.PROFILES, "Debloat lists", "Save, share and restore the apps you turned off", Icons.Rounded.Inventory, blue),
            ToolEntry(ToolPage.UNDO, "Undo log", "Every change the app made, with one-tap undo", Icons.Rounded.History, grey),
        )),
        ToolGroup(stringResource(R.string.health), listOf(
            ToolEntry(ToolPage.CHECK, "Device check", "Score, security, support dates, storage and battery", Icons.Rounded.HealthAndSafety, green),
            ToolEntry(ToolPage.BATTERY, "Battery", "Health, temperature, usage graph and battery saver", Icons.Rounded.BatteryChargingFull, green),
            ToolEntry(ToolPage.HARDWARE, "Screen and hardware tests", "Dead pixels, touch, speaker, vibration and sensors", Icons.Rounded.TouchApp, blue, "pixel touch speaker sensor"),
            ToolEntry(ToolPage.HEAT, "Heat and throttling test", "How much your phone slows down when hot", Icons.Rounded.Thermostat, red, "throttle temperature"),
            ToolEntry(ToolPage.PERMISSIONS, "Permission audit", "Which apps can use the camera, mic and location", Icons.Rounded.PrivacyTip, purple, "privacy"),
            ToolEntry(ToolPage.APP_MANAGER, "App manager", "Local app inventory, selection, metadata and verified APK backups", Icons.Rounded.Inventory, blue, "app manager installed packages app backup permissions components apk export"),
            ToolEntry(ToolPage.INSPECT, stringResource(R.string.inspect), stringResource(R.string.inspect_hint), Icons.Rounded.Search, blue, "apk analyzer tracker certificate permission risk inspect app manager"),
            ToolEntry(ToolPage.APP_EXPORT, stringResource(R.string.export_title), stringResource(R.string.export_hint), Icons.Rounded.Save, blue, "app manager export backup json list"),
            ToolEntry(ToolPage.FILE_AUDIT, "File & folder inspector", "Browse selected folders, file details, hashes and text preview", Icons.Rounded.Storage, teal, "file manager mt archive checksum sha256 md5 documents"),
            ToolEntry(ToolPage.FILE_WORKSPACE, "Dual-pane file workspace", "Scoped file operations, text editing and safe archive extraction", Icons.Rounded.Storage, purple, "mt manager vip file manager two panes copy move rename zip extract editor diff bookmarks"),
        )),
        ToolGroup(stringResource(R.string.library), listOf(
            ToolEntry(ToolPage.PHONES, "Phones, specs and rankings", "Spec sheets, rankings and side-by-side comparison", Icons.Rounded.PhoneAndroid, blue, "compare"),
            ToolEntry(ToolPage.EOL, "End of support list", "When each Xiaomi phone stops getting updates", Icons.Rounded.EventBusy, orange, "eol"),
            ToolEntry(ToolPage.DECODER, "Model and build decoder", "Explains a model number or build number", Icons.Rounded.Search, teal),
            ToolEntry(ToolPage.CODES, "Device codes AA to ZZ", "Build codes in use, and upcoming phones", Icons.Rounded.GridView, purple, "upcoming unreleased"),
            ToolEntry(ToolPage.CODENAMES, "Codename explorer", "Phones by codename and naming themes", Icons.Rounded.Badge, green),
            ToolEntry(ToolPage.SECRET, "Secret codes", "Checked Xiaomi dialer codes, with warnings", Icons.Rounded.Dialpad, red, "dialer"),
            ToolEntry(ToolPage.GCAM, "GCam finder", "Camera2 support and where to find GCam", Icons.Rounded.PhotoCamera, grey, "camera google"),
        )),
        ToolGroup(stringResource(R.string.txt_group), listOf(
            ToolEntry(ToolPage.PAKISTAN_PRAYERS, stringResource(R.string.pt_title), stringResource(R.string.pt_hint),
                Icons.Rounded.Mosque, green, "namaz salah prayer timings city qibla pakistan azan offline نماز قبلہ"),
            ToolEntry(ToolPage.IMAGE_CODES, stringResource(R.string.scan_title), stringResource(R.string.scan_hint),
                Icons.Rounded.QrCodeScanner, teal, "QR barcode scan image offline EAN"),
            ToolEntry(ToolPage.PASSWORD_GENERATOR, stringResource(R.string.pw_title), stringResource(R.string.pw_hint),
                Icons.Rounded.Lock, purple, "offline random password generator private"),
            ToolEntry(ToolPage.JOIN_SCREENSHOTS, stringResource(R.string.join_title), stringResource(R.string.join_hint),
                Icons.Rounded.ViewStream, teal, "join long screenshot stitch images png"),
            ToolEntry(ToolPage.COMPASS_LEVEL, stringResource(R.string.cl_title), stringResource(R.string.cl_hint),
                Icons.Rounded.Explore, teal, "compass level magnetic north spirit bubble sensor tilt angle"),
            ToolEntry(ToolPage.CONVERTER, stringResource(R.string.cv_title), stringResource(R.string.cv_hint),
                Icons.Rounded.Calculate, teal, "converter unit currency pkr usd length mass temperature speed storage"),
            ToolEntry(ToolPage.SCREEN_MEASURE, stringResource(R.string.measure_title), stringResource(R.string.measure_hint),
                Icons.Rounded.Straighten, teal, "ruler millimetres millimeters scale pixel density display screen dpi ppi"),
            ToolEntry(ToolPage.TEXT_TOOLS, stringResource(R.string.txt_title), stringResource(R.string.txt_hint),
                Icons.Rounded.TextFields, purple, "text words count case upper lower duplicate lines compare diff unicode"),
        )),
        ToolGroup(stringResource(R.string.your_phone), listOf(
            ToolEntry(ToolPage.SPECS, "Spec sheet", "Your phone's specs", Icons.Rounded.Memory, blue, "specifications"),
            ToolEntry(ToolPage.SUPPORT, "Support and end of life", "When your phone stops getting updates, and AER", Icons.Rounded.Shield, green, "eol aer"),
            ToolEntry(ToolPage.NEWS, "News", "New builds for your phone and XyperOTA news", Icons.Rounded.Newspaper, orange),
        ), home = false),
    )
}

@Composable
fun toolTitle(page: ToolPage): String = toolGroups().flatMap { it.entries }.firstOrNull { it.page == page }?.title ?: ""

/** Opens a tool page over whatever is on screen. Recents style is an action, not a page. */
@Composable
fun ToolHost(vm: MainViewModel, page: ToolPage, onBack: () -> Unit) {
    val context = LocalContext.current
    if (page == ToolPage.RECENTS) {
        LaunchedEffect(Unit) {
            val s = HiddenSettings.recentsShortcut(context)
            if (s != null && HiddenSettings.open(context, s)) {
                vm.toast("Choose Arrange items in Recents, then Vertically for the stacked style.")
            } else {
                runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                vm.toast("Your phone doesn't let other apps open that page directly. In Settings, open Home screen, then Arrange items in Recents.")
            }
            onBack()
        }
        return
    }
    FullPage(toolTitle(page), onBack) {
        when (page) {
            ToolPage.APP_MANAGER -> ManagedAppsPage()
            ToolPage.INSPECT -> InspectApkPage()
            ToolPage.FILE_AUDIT -> FileAuditPage()
            ToolPage.FILE_WORKSPACE -> FileWorkspacePage()
            ToolPage.APP_EXPORT -> AppListExportPage()
            ToolPage.TEXT_TOOLS -> TextToolsPage()
            ToolPage.SCREEN_MEASURE -> ScreenMeasurePage()
            ToolPage.CONVERTER -> OfflineConverterPage()
            ToolPage.COMPASS_LEVEL -> CompassLevelPage()
            ToolPage.JOIN_SCREENSHOTS -> ScreenshotJoinPage()
            ToolPage.PAKISTAN_PRAYERS -> PakistanPrayerPage()
            ToolPage.IMAGE_CODES -> ImageCodesPage()
            ToolPage.PASSWORD_GENERATOR -> PasswordGeneratorPage()
            ToolPage.CHECK -> DeviceCheckPage(vm)
            ToolPage.HIDDEN -> HiddenPage(vm)
            ToolPage.UPCOMING -> UpcomingPage(vm)
            ToolPage.DEBLOAT -> DebloatPage(vm)
            ToolPage.DIALER -> DialerPage(vm)
            ToolPage.CHANGES -> ChangesScreen(vm)
            ToolPage.SPECS -> SpecsPage(vm)
            ToolPage.PERMISSIONS -> PermissionsPage(vm)
            ToolPage.BATTERY -> BatteryPage2(vm)
            ToolPage.SECRET -> SecretCodesPage(vm)
            ToolPage.PHONES -> PhonesPage(vm)
            ToolPage.GCAM -> GcamPage(vm)
            ToolPage.SUPPORT -> SupportPage(vm)
            ToolPage.ROMS -> RomBrowser(vm)
            ToolPage.DECODER -> DecoderPage(vm)
            ToolPage.CODES -> DeviceCodesPage(vm)
            ToolPage.CODENAMES -> CodenameExplorer(vm)
            ToolPage.ROLLBACK -> AntiRollbackPage(vm)
            ToolPage.VERIFY -> VerifyPage(vm)
            ToolPage.FLASHING -> FlashingGuidesPage(vm)
            ToolPage.BEFORE -> BeforeUpdatePage(vm)
            ToolPage.HARDWARE -> HardwareTestsPage(vm)
            ToolPage.HEAT -> HeatTestPage(vm)
            ToolPage.ROLLOUT -> RolloutAlertsPage(vm)
            ToolPage.NOTIF -> NotificationFixerPage(vm)
            ToolPage.ADS -> AdsWizardPage(vm)
            ToolPage.DOCTOR -> UpdateDoctorPage(vm)
            ToolPage.ROLLBACKAPP -> RollbackPage(vm)
            ToolPage.AUTOSTART -> AutoStartPage(vm)
            ToolPage.PROFILES -> DebloatProfilesPage(vm)
            ToolPage.UNDO -> UndoLogPage(vm)
            ToolPage.NEWS -> NewsPage(vm)
            ToolPage.EOL -> EolListPage(vm)
            ToolPage.RECENTS -> Unit
        }
    }
}

/** The Tools tab: search, recently used, then tools in groups. */
@Composable
fun ToolsScreen(vm: MainViewModel, open: (ToolPage) -> Unit) {
    val groups = toolGroups()
    val all = remember(groups) { groups.flatMap { it.entries } }
    val recent by vm.recentTools.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim().lowercase()
    val hits = if (q.isEmpty()) emptyList() else all.filter { e ->
        q.split(' ').filter { it.isNotBlank() }.all { w -> "${e.title} ${e.subtitle} ${e.keywords}".lowercase().contains(w) }
    }
    val openTool: (ToolEntry) -> Unit = { e -> vm.noteToolOpened(e.page.name); open(e.page) }
    LazyColumn(
        state = rememberLazyListState(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
    ) {
        item {
            ScreenHeader(stringResource(R.string.tools), "Extras " + com.aadil.novaupdater.core.Legal.TAGLINE)
            ToolSearchField(query) { query = it }
        }
        if (q.isNotEmpty()) {
            item {
                SectionHeader(if (hits.isEmpty()) "No tools match \"$query\"" else "Results", hits.size.takeIf { it > 0 })
                if (hits.isNotEmpty()) SettingsGroup { hits.forEachIndexed { i, e -> if (i > 0) ThinDivider(); ToolRow(e) { openTool(e) } } }
            }
            return@LazyColumn
        }
        val recentEntries = recent.mapNotNull { id -> all.firstOrNull { it.page.name == id } }
        if (recentEntries.isNotEmpty()) {
            item {
                SectionHeader(stringResource(R.string.recent))
                SettingsGroup { recentEntries.forEachIndexed { i, e -> if (i > 0) ThinDivider(); ToolRow(e) { openTool(e) } } }
            }
        }
        groups.filter { it.home }.forEach { g ->
            item(key = g.title) {
                SectionHeader(g.title)
                SettingsGroup { g.entries.forEachIndexed { i, e -> if (i > 0) ThinDivider(); ToolRow(e) { openTool(e) } } }
            }
        }
        item {
            Text(
                "Spec sheet, Support and end of life, and News are on Overview, under Your phone.",
                color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp, top = 16.dp, end = 12.dp),
            )
        }
    }
}

@Composable
fun ToolRow(e: ToolEntry, onClick: () -> Unit) = SettingRow(e.icon, e.tint, e.title, e.subtitle, onClick = onClick)

@Composable
private fun ToolSearchField(value: String, onChange: (String) -> Unit) {
    val shape = RoundedCornerShape(if (Nova.Hyper) 14.dp else 18.dp)
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(shape).background(if (Nova.Hyper) Nova.CardHigh else Nova.Card)
            .then(if (Nova.Hyper) Modifier else Modifier.border(1.dp, Nova.Stroke, shape)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = Nova.TextDim, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(stringResource(R.string.search_tools), color = Nova.TextDim, fontSize = 16.sp)
            androidx.compose.foundation.text.BasicTextField(
                value, onChange, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Nova.Text, fontSize = 16.sp),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Nova.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { onChange("") }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Close, "Clear", tint = Nova.TextDim) }
        }
    }
}

@Composable
fun IconBubble(icon: ImageVector, tint: Color, sizeDp: Int = 40) {
    Box(
        Modifier.size(sizeDp.dp).clip(RoundedCornerShape((sizeDp / 3).dp)).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size((sizeDp * 0.55f).dp)) }
}

// ---------------------------------------------------------------- Device check

@Composable
private fun levelColor(l: CheckLevel): Color = when (l) { CheckLevel.GOOD -> Nova.Green; CheckLevel.WARN -> Nova.Amber; CheckLevel.INFO -> Nova.Accent }

/** "2 years 9 months left" from an ISO date. */
fun timeLeft(iso: String?): Pair<String, Boolean>? {
    val end = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return null
    val now = LocalDate.now()
    if (!end.isAfter(now)) return "Ended" to false
    val p = Period.between(now, end)
    val parts = listOfNotNull(
        p.years.takeIf { it > 0 }?.let { "$it year" + if (it > 1) "s" else "" },
        p.months.takeIf { it > 0 }?.let { "$it month" + if (it > 1) "s" else "" },
        if (p.years == 0 && p.months == 0) "${p.days} days" else null,
    )
    return parts.joinToString(" ") + " left" to true
}

fun prettyDate(iso: String?): String =
    runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM yyyy")) }.getOrDefault(iso ?: "Unknown")

@Composable
private fun DeviceCheckPage(vm: MainViewModel) {
    val list by vm.checks.collectAsState()
    val life by vm.lifecycle.collectAsState()
    val system by vm.system.collectAsState()
    LaunchedEffect(Unit) { vm.runDeviceCheck() }
    val rated = list.filter { it.level != CheckLevel.INFO }
    val good = rated.count { it.level == CheckLevel.GOOD }
    val warn = rated.size - good
    val score = DeviceCheck.score(list)
    val name = vm.device.marketName
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, color = Nova.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(vm.device.codename, color = Nova.TextDim, fontSize = 13.sp, fontFamily = Nova.Mono)
                }
                IconButton(onClick = { vm.runDeviceCheck() }) { Icon(Icons.Rounded.Refresh, "Run again", tint = Nova.Text) }
            }
            Spacer(Modifier.height(8.dp))
            GlassCard(brush = Nova.heroGradient) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    val ringColor = when { score >= 80 -> Nova.Green; score >= 60 -> Nova.Amber; else -> Nova.Red }
                    ProgressRing(score / 100f, 180.dp, ringColor, stroke = 14.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text("$score", color = Nova.Text, fontSize = 52.sp, fontWeight = FontWeight.Bold)
                                Text("/100", color = Nova.TextDim, fontSize = 16.sp, modifier = Modifier.padding(bottom = 10.dp))
                            }
                            Text(when { score >= 80 -> "Excellent"; score >= 60 -> "Good"; else -> "Needs attention" }, color = ringColor,
                                fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("$good of ${rated.size} checks passed", color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CountPill(Icons.Rounded.CheckCircle, "$good", "Healthy", Nova.Green, Modifier.weight(1f))
                        CountPill(Icons.Rounded.Error, "$warn", "To look at", Nova.Amber, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Read-only: nothing on your phone is changed.", color = Nova.TextFaint, fontSize = 11.sp)
                }
            }
        }
        item {
            SectionHeader("Support & updates", color = Nova.Accent2)
            SupportCard(life?.eolDate, life?.isAer, vm.device.securityPatch)
        }
        val order = listOf("Security", "System", "Network", "Battery", "Storage & memory")
        val icons = mapOf("Security" to Icons.Rounded.Shield, "System" to Icons.Rounded.Android, "Network" to Icons.Rounded.Wifi,
            "Battery" to Icons.Rounded.BatteryChargingFull, "Storage & memory" to Icons.Rounded.Storage)
        order.forEach { cat ->
            val rows = list.filter { it.category == cat }
            if (rows.isEmpty()) return@forEach
            item(key = cat) {
                SectionHeader(cat, color = Nova.Cyan)
                if (cat == "Storage & memory") {
                    GlassCard {
                        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                            rows.forEach { r ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                    val f = r.fraction ?: 0f
                                    ProgressRing(f, 96.dp, if (f > 0.9f) Nova.Amber else Nova.Accent) {
                                        Text("${(f * 100).toInt()}%", color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(r.title + " used", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                                    Text(r.value, color = Nova.TextDim, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                } else {
                    GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        rows.forEachIndexed { i, r ->
                            if (i > 0) ThinDivider()
                            CheckRow(r, icons[cat] ?: Icons.Rounded.Shield)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountPill(icon: ImageVector, count: String, label: String, color: Color, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(count, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.width(6.dp))
        Text(label, color = Nova.TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CheckRow(r: CheckItem, icon: ImageVector) {
    val c = levelColor(r.level)
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBubble(icon, c, 36)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.title, color = Nova.Text, fontWeight = FontWeight.SemiBold)
            r.note?.let { Text(it, color = Nova.TextDim, fontSize = 12.sp) }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            r.value, color = c, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

/** EOL date, time left and AER, shared by Device check, Support & EOL and Overview. */
@Composable
fun SupportCard(eol: String?, aer: Boolean?, patch: String) {
    GlassCard {
        val left = timeLeft(eol)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val total = 5 * 365f
            val remainingDays = runCatching { java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(eol)).toFloat() }.getOrNull()
            ProgressRing(((remainingDays ?: 0f) / total).coerceIn(0f, 1f), 96.dp, if (left?.second == false) Nova.Red else Nova.Green) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(eol?.take(4) ?: "?", color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text("EOL", color = Nova.TextDim, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(if (eol != null) "Updates until ${prettyDate(eol)}" else "Support end date not found", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                left?.let { Text(it.first, color = if (it.second) Nova.Green else Nova.Red, fontWeight = FontWeight.SemiBold) }
                Text("Security patches and system updates stop after this date.", color = Nova.TextDim, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        ThinDivider()
        InfoRow("Security patch", "$patch · ${patchAge(patch)}")
        InfoRow("Android Enterprise Recommended", when (aer) { true -> "Yes"; false -> "No"; null -> "Checking…" },
            when (aer) { true -> Nova.Green; else -> Nova.TextDim })
        Text("EOL date from MobileOS Updates; AER list from Xiaomi's AER page.", color = Nova.TextFaint, fontSize = 11.sp)
    }
}

private fun patchAge(patch: String): String = runCatching {
    val m = java.time.temporal.ChronoUnit.MONTHS.between(LocalDate.parse(patch), LocalDate.now())
    if (m <= 0) "this month" else "$m month" + (if (m > 1) "s" else "") + " old"
}.getOrDefault("")

// ---------------------------------------------------------------- Support & EOL

@Composable
private fun SupportPage(vm: MainViewModel) {
    val life by vm.lifecycle.collectAsState()
    var showEol by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.loadLifecycle() }
    if (showEol) FullPage("End of support list", { showEol = false }) { EolListPage(vm) }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            SupportCard(life?.eolDate, life?.isAer, vm.device.securityPatch)
            Spacer(Modifier.height(12.dp))
            OutlineButton("Open the full EOL list", Modifier.fillMaxWidth()) { showEol = true }
            SectionHeader("Android Enterprise Recommended phones", life?.aerDevices?.size, Nova.Cyan)
            Text("Phones that Google and Xiaomi certify for work use, with regular security updates.",
                color = Nova.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            SearchBox(query) { query = it }
            Spacer(Modifier.height(8.dp))
        }
        val list = life?.aerDevices.orEmpty().filter { query.isBlank() || it.contains(query, true) }
        if (life == null) item { Text("Loading…", color = Nova.TextDim) }
        else if (list.isEmpty()) item { Text("Couldn't load Xiaomi's AER list right now.", color = Nova.TextDim) }
        item {
            GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                list.forEachIndexed { i, n ->
                    if (i > 0) ThinDivider()
                    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(n, color = Nova.Text, modifier = Modifier.weight(1f))
                        val cn = remember(n) { vm.codenameFor(n) }
                        if (cn != null) {
                            Text(cn, color = Nova.Accent, fontSize = 12.sp, fontFamily = Nova.Mono,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(Nova.Accent.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                        if (cn?.split(", ")?.contains(vm.device.codename) == true) { Spacer(Modifier.width(6.dp)); StatusChip("Yours", Nova.Green) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Hidden settings

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HiddenPage(vm: MainViewModel) {
    val context = LocalContext.current
    val favs by vm.favourites.collectAsState()
    val list by produceState<List<Shortcut>?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { HiddenSettings.available(context) }
    }
    var query by remember { mutableStateOf("") }
    LazyColumn(contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 32.dp)) {
        item {
            Text("Screens your phone lets other apps open. They're your phone's own settings; nothing is changed until you change it there.",
                color = Nova.TextDim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.height(8.dp))
            SearchBox(query) { query = it }
        }
        val all = list
        if (all == null) {
            item { Text("Looking for screens…", color = Nova.TextDim, modifier = Modifier.padding(16.dp)) }
            return@LazyColumn
        }
        val filtered = all.filter { query.isBlank() || it.title.contains(query, true) || it.description.contains(query, true) }
        val favList = filtered.filter { it.id in favs }
        val sections = buildList {
            if (favList.isNotEmpty()) add("Favourites" to favList)
            HiddenSettings.CATEGORIES.forEach { c -> filtered.filter { it.category == c }.takeIf { it.isNotEmpty() }?.let { add(c to it) } }
        }
        sections.forEach { (title, items) ->
            item(key = "h_$title") {
                SectionHeader(title, items.size, if (title == "Favourites") Nova.Red else Nova.Accent)
                if (title == "Other screens") {
                    Text("Unnamed screens found on your phone. Some may need extra steps or show nothing.",
                        color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                    items.forEach { s ->
                        SettingTile(s, s.id in favs, Modifier.weight(1f), onFav = { vm.toggleFavourite(s.id) }) {
                            if (!HiddenSettings.open(context, s)) vm.toast("Your phone didn't open that screen.")
                        }
                    }
                    if (items.size % 2 == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SettingTile(s: Shortcut, fav: Boolean, modifier: Modifier, onFav: () -> Unit, onOpen: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(22.dp)).background(Nova.Card).clickable(onClick = onOpen).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            IconBubble(Icons.Rounded.Search, Nova.Accent2, 32)
            Spacer(Modifier.weight(1f))
            Icon(
                if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite",
                tint = if (fav) Nova.Red else Nova.TextFaint,
                modifier = Modifier.size(22.dp).clickable(onClick = onFav),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(s.title, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(s.description, color = Nova.TextDim, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- Upcoming updates + tracker alerts

@Composable
private fun UpcomingPage(vm: MainViewModel) {
    val context = LocalContext.current
    val elig by vm.eligibility.collectAsState()
    val alerts by vm.alerts.collectAsState()
    val system by vm.system.collectAsState()
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setTrackerAlerts(granted)
    }
    LaunchedEffect(Unit) { vm.loadEligibility() }
    val d = vm.device
    val fw = system.firmware
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            GlassCard {
                Text(d.marketName, color = Nova.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(d.codename, color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono)
                Spacer(Modifier.height(8.dp))
                BuildLine("Installed", d.romBuild.raw.ifEmpty { "Unknown" }, d.romBuild.takeIf { it.isValid }?.let { "${it.osLabel} · ${it.regionName} · Android ${it.androidVersion ?: "?"}" })
                val mine = fw?.latestForMyBranch
                BuildLine("Newest for your region", mine?.raw ?: if (elig.isEmpty()) "Checking…" else "No matching build",
                    mine?.let { if (it.raw == d.romBuild.raw) "You're on it" else "${it.osLabel} · Android ${it.androidVersion ?: "?"}" })
                val any = fw?.newestAnywhere
                BuildLine("Newest anywhere", any?.raw ?: if (elig.isEmpty()) "Checking…" else "No matching build", any?.let { "${it.osLabel} · ${it.regionName} · Android ${it.androidVersion ?: "?"}" })
            }
            SectionHeader("Update lists")
            GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                if (elig.isEmpty()) {
                    listOf("HyperOS 3", "HyperOS 4.0", "HyperOS 4.1", "Android 16", "Android 17").forEach {
                        InfoRow(it, "Checking…")
                    }
                }
                elig.forEachIndexed { i, e ->
                    if (i > 0) ThinDivider()
                    val (value, color) = when {
                        e.installed -> "Installed" to Nova.Green
                        e.publishedBuild != null -> "Published · ${e.publishedBuild.regionName}" to Nova.Green
                        e.listed == true -> "On tracker list" to Nova.Accent
                        e.listed == false -> "Absent from tracker list" to Nova.TextDim
                        e.source == null -> "No verified listing" to Nova.TextDim
                        else -> "List unavailable" to Nova.TextDim
                    }
                    InfoRow(e.label, value, if (Nova.Light) Nova.Text else color)
                    e.publishedBuild?.let { Text(it.raw, color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono) }
                    e.source?.let { url -> TextButton(onClick = { openUrl(context, url) }) { Text("Open ${e.label} tracker") } }
                }
            }
            Text("A build in another region does not confirm an update for yours. Missing tracker data leaves eligibility open.",
                color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
            if (elig.isNotEmpty()) OutlineButton("Refresh update lists", Modifier.fillMaxWidth()) { vm.loadEligibility(true) }
            Spacer(Modifier.height(12.dp))
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.NotificationsActive, null, tint = Nova.Accent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Tracker alerts", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text("Checks every 30 minutes and tells you when a new build for your phone is listed.",
                            color = Nova.TextDim, fontSize = 12.sp)
                    }
                    NovaSwitch(
                        checked = alerts,
                        onCheckedChange = { on ->
                            if (on && Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else vm.setTrackerAlerts(on)
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = Nova.Accent),
                    )
                }
            }
            Text("Source: MobileOS Updates, a public, fan-made build tracker. XyperOTA doesn't ask Xiaomi's servers about builds that aren't public.",
                color = Nova.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
        }
    }
}

@Composable
private fun BuildLine(label: String, build: String, sub: String?) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, color = Nova.TextDim, fontSize = 12.sp)
        Text(build, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontFamily = Nova.Mono, fontSize = 15.sp)
        sub?.let { Text(it, color = Nova.TextDim, fontSize = 12.sp) }
    }
}

// ---------------------------------------------------------------- Connection (Shizuku or wireless ADB)

@Composable
fun ConnectionCard(vm: MainViewModel) {
    val shizuku by vm.shizuku.collectAsState()
    val adb by vm.adb.collectAsState()
    val busy by vm.adbBusy.collectAsState()
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var pairPort by remember { mutableStateOf("") }
    var pairCode by remember { mutableStateOf("") }
    var connectPort by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.refreshShizuku() }
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Rounded.Lan, if (shizuku == 2) Nova.Green else Nova.Amber, 36)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        adb -> "Connected with wireless ADB"
                        shizuku == 2 -> "Connected with Shizuku"
                        shizuku == 1 -> "Shizuku is running"
                        else -> "Not connected"
                    }, color = Nova.Text, fontWeight = FontWeight.SemiBold,
                )
                Text("Needed to turn apps off or switch the phone app. No root.", color = Nova.TextDim, fontSize = 12.sp)
            }
        }
        if (shizuku == 1) {
            Spacer(Modifier.height(10.dp))
            GradientButton("Allow in Shizuku", Modifier.fillMaxWidth(), height = 48.dp) { vm.requestShizuku() }
        }
        if (shizuku != 2 && ShellBridge.ADB_SUPPORTED) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
                Text("Use wireless ADB instead", color = Nova.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Nova.Accent)
            }
            AnimatedVisibility(expanded) {
                Column {
                    Text(
                        "1. Turn on Developer options, then Wireless debugging (Wi-Fi must be on).\n" +
                            "2. Open Wireless debugging in a floating window or split screen, and tap Pair device with pairing code.\n" +
                            "3. Type the port and the 6-digit code here, then Pair.\n" +
                            "4. Tap Connect. Next time, only Connect is needed while Wireless debugging is on.",
                        color = Nova.TextDim, fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlineButton("Open Wireless debugging", Modifier.fillMaxWidth()) {
                        val i = Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
                        runCatching { context.startActivity(i) }.onFailure {
                            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Pairing port", pairPort, Modifier.weight(1f)) { pairPort = it }
                        NumberField("Code", pairCode, Modifier.weight(1f)) { pairCode = it }
                    }
                    Spacer(Modifier.height(8.dp))
                    GradientButton(if (busy) "Working…" else "Pair", Modifier.fillMaxWidth(), height = 48.dp,
                        enabled = !busy && pairPort.toIntOrNull() != null && pairCode.length == 6) {
                        vm.adbPair(pairPort.toInt(), pairCode)
                    }
                    Spacer(Modifier.height(8.dp))
                    NumberField("Connect port (optional)", connectPort, Modifier.fillMaxWidth()) { connectPort = it }
                    Spacer(Modifier.height(8.dp))
                    OutlineButton(if (busy) "Working…" else "Connect", Modifier.fillMaxWidth()) {
                        if (!busy) vm.adbConnect(connectPort.toIntOrNull())
                    }
                }
            }
        }
        if (adb) {
            Spacer(Modifier.height(8.dp))
            Text("Disconnect", color = Nova.TextFaint, fontSize = 13.sp, modifier = Modifier.clickable { vm.adbDisconnect() })
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { onChange(it.filter(Char::isDigit).take(6)) }, label = { Text(label) },
        singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Nova.Text, unfocusedTextColor = Nova.Text,
            focusedBorderColor = Nova.Accent, unfocusedBorderColor = Nova.Stroke,
            focusedLabelColor = Nova.Accent, unfocusedLabelColor = Nova.TextDim,
        ),
    )
}

// ---------------------------------------------------------------- Debloater

@Composable
private fun DebloatPage(vm: MainViewModel) {
    val rows by vm.debloat.collectAsState()
    val shizuku by vm.shizuku.collectAsState()
    var filter by remember { mutableStateOf<Safety?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.refreshDebloat() }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            if (!ShellBridge.SUPPORTED) {
                NoteBox("The debloater is part of the GitHub edition, because it needs Shizuku or wireless ADB.", Nova.Accent)
            } else {
                ConnectionCard(vm)
                Spacer(Modifier.height(8.dp))
                NoteBox("Apps are turned off, not deleted. Tap any app to see what it does and what you'd lose.", Nova.Green)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterPill("All", filter == null) { filter = null }
                Safety.entries.forEach { s -> FilterPill(s.label, filter == s) { filter = s } }
            }
            if (rows.any { it.disabledByUs }) {
                Spacer(Modifier.height(10.dp))
                OutlineButton("Restore everything I turned off", Modifier.fillMaxWidth()) { vm.restoreAllDebloated() }
            }
            Spacer(Modifier.height(6.dp))
        }
        items(rows.filter { filter == null || it.entry.safety == filter }, key = { it.entry.pkg }) { r ->
            val color = when (r.entry.safety) {
                Safety.RECOMMENDED -> Nova.Green
                Safety.ADVANCED -> Nova.Accent
                Safety.EXPERT -> Nova.Amber
                Safety.UNSAFE -> Nova.Red
            }
            val about = AppInfoText.about(r.entry.pkg)
            val expanded = open == r.entry.pkg
            GlassCard(modifier = Modifier.padding(vertical = 4.dp), padding = PaddingValues(14.dp),
                onClick = { open = if (expanded) null else r.entry.pkg }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(r.entry.pkg, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.entry.name, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text(r.entry.safety.label + if (!r.enabled) "  ·  Off" else "", color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (!expanded) Text(about?.what ?: r.entry.note, color = Nova.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (r.entry.safety == Safety.UNSAFE) {
                        Text("Protected", color = Nova.TextFaint, fontSize = 12.sp)
                    } else {
                        NovaSwitch(
                            checked = r.enabled, enabled = shizuku == 2,
                            onCheckedChange = { vm.setAppEnabled(r, it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Nova.Green),
                        )
                    }
                }
                AnimatedVisibility(expanded) {
                    Column(Modifier.padding(top = 10.dp)) {
                        Text("What it does", color = Nova.TextDim, fontSize = 12.sp)
                        Text(about?.what ?: r.entry.note, color = Nova.Text, fontSize = 14.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("If you turn it off", color = Nova.TextDim, fontSize = 12.sp)
                        Text(about?.ifOff ?: r.entry.safety.description, color = Nova.Text, fontSize = 14.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(r.entry.pkg, color = Nova.TextFaint, fontSize = 11.sp, fontFamily = Nova.Mono)
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label, maxLines = 1,
        color = if (on) Color.White else Nova.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (on) Nova.Accent else Nova.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

// ---------------------------------------------------------------- Phone app

@Composable
private fun DialerPage(vm: MainViewModel) {
    val context = LocalContext.current
    val shizuku by vm.shizuku.collectAsState()
    var current by remember { mutableStateOf(vm.currentDialer()) }
    val pm = context.packageManager
    fun installed(p: String) = runCatching { pm.getApplicationInfo(p, 0); true }.getOrDefault(false)
    val xiaomi = "com.android.contacts"
    val google = "com.google.android.dialer"
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            GlassCard {
                InfoRow("Phone app now", when (current) { xiaomi -> "Xiaomi"; google -> "Google"; null -> "Unknown"; else -> current ?: "" })
                InfoRow("Xiaomi Phone ($xiaomi)", if (installed(xiaomi)) "Installed" else "Not installed")
                InfoRow("Google Phone ($google)", if (installed(google)) "Installed" else "Not installed")
            }
            Spacer(Modifier.height(12.dp))
            if (ShellBridge.SUPPORTED) {
                ConnectionCard(vm)
                Spacer(Modifier.height(12.dp))
                GlassCard {
                    Text("What switching does", color = Nova.Text, fontWeight = FontWeight.SemiBold)
                    Text("1. Makes the app you pick the default phone app (Android's own setting).\n" +
                        "2. Calls, the call screen and the dial pad then use that app.\n" +
                        "3. Restore switches back the same way. Nothing is uninstalled.", color = Nova.TextDim, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    if (installed(xiaomi)) GradientButton("Use Xiaomi Phone", Modifier.fillMaxWidth(), height = 48.dp, enabled = shizuku == 2) {
                        vm.setDialer(xiaomi); current = xiaomi
                    }
                    Spacer(Modifier.height(8.dp))
                    if (installed(google)) OutlineButton("Use Google Phone", Modifier.fillMaxWidth()) {
                        if (shizuku == 2) { vm.setDialer(google); current = google } else vm.toast("Connect Shizuku or wireless ADB first.")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlineButton("Open default apps", Modifier.fillMaxWidth()) {
                runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            Text("You can always pick the phone app yourself under Default apps.", color = Nova.TextFaint, fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
}

// ---------------------------------------------------------------- Spec sheet

@Composable
private fun SpecsPage(vm: MainViewModel) {
    val context = LocalContext.current
    val read by produceState<List<SpecGroup>?>(null) { value = vm.specSheet() }
    val life by vm.lifecycle.collectAsState()
    LaunchedEffect(Unit) { vm.loadLifecycle() }
    val known = remember { com.aadil.novaupdater.tools.Phones.load(context).firstOrNull { it.code.equals(vm.device.codename, true) } }
    // Merge the phone's own readings with the shared spec data, GSMArena-style groups.
    val groups = remember(read, known) {
        val g = read?.associate { it.title to it.rows }?.toMutableMap() ?: return@remember null
        fun add(title: String, rows: List<Pair<String, String?>>, first: Boolean = false) {
            val extra = rows.mapNotNull { (k, v) -> v?.let { k to it } }
            if (extra.isEmpty()) return
            val old = g[title].orEmpty().filter { o -> extra.none { it.first == o.first } }
            g[title] = if (first) extra + old else old + extra
        }
        known?.let { k ->
            add("Launch & body", listOf("Announced" to k.launch, "Shipped with" to k.os), first = false)
            add("Display", listOf("Type" to k.panel?.let { p -> p + (k.hz?.let { ", $it Hz" } ?: "") }, "Size (maker)" to k.size?.let { "$it inches" }, "Resolution (maker)" to k.res), first = true)
            add("Platform", listOf("Chipset (maker)" to k.chip))
            add("Camera", listOf("Main (maker)" to k.main, "Telephoto (maker)" to k.tele, "Ultrawide (maker)" to k.uw))
            add("Battery", listOf("Capacity (maker)" to k.battery?.let { "$it mAh" }, "Wired charging" to k.wired?.let { "${it}W" },
                "Wireless charging" to k.wireless?.let { if (it == 0) "No" else "${it}W" }))
            add("Updates", listOf("OS upgrades" to k.upgrades?.let { "$it" }, "Security updates" to k.security?.let { "$it years" }))
        }
        life?.eolDate?.let { add("Updates", listOf("Support ends" to it)) }
        val order = listOf("Launch & body", "Network", "Platform", "Memory", "Display", "Camera", "Battery", "Connectivity", "Features", "Updates")
        order.mapNotNull { t -> g[t]?.let { SpecGroup(t, it) } } + g.filterKeys { it !in order }.map { SpecGroup(it.key, it.value) }
    }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            GlassCard(brush = Nova.heroGradient, padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    life?.photo?.let { url ->
                        RemoteImage(url, { vm.screenshotBytes(it) }, Modifier.width(84.dp).height(120.dp), androidx.compose.ui.layout.ContentScale.Fit)
                        Spacer(Modifier.width(14.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(vm.device.marketName, color = Nova.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("${vm.device.model} · ${vm.device.codename}", color = Nova.TextDim, fontSize = 13.sp)
                        Text(vm.device.romBuild.raw, color = Nova.TextDim, fontSize = 12.sp, fontFamily = Nova.Mono)
                    }
                }
                Spacer(Modifier.height(12.dp))
                // Quick specs, like the strip at the top of a spec site's page.
                val flat = read?.flatMap { it.rows }?.toMap().orEmpty()
                val quick = listOf(
                    "Display" to (known?.size?.let { "$it\"" } ?: flat["Size"]?.substringAfter("about ")?.substringBefore(" inches")?.let { "$it\"" } ?: "?"),
                    "Camera" to (known?.main ?: flat.entries.firstOrNull { it.key.startsWith("Back") }?.value?.substringBefore(",") ?: "?"),
                    "Memory" to (flat["RAM"] ?: "?"),
                    "Battery" to (known?.battery?.let { "$it mAh" } ?: "?"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    quick.forEach { (k, v) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Nova.Card.copy(alpha = 0.6f)).padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            // Number and unit on separate lines, so "5000 mAh" always fits in full.
                            val num = v.substringBefore(' '); val unit = v.substringAfter(' ', "")
                            Text(num, color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, softWrap = false)
                            Text(unit.ifEmpty { " " }, color = Nova.Text, fontSize = 12.sp, maxLines = 1, softWrap = false)
                            Text(k, color = Nova.TextDim, fontSize = 11.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            Text("Rows marked (maker) come from Xiaomi's published specs; the rest are read from this phone.",
                color = Nova.TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
        val g = groups
        if (g == null) item { Text("Reading…", color = Nova.TextDim) }
        else items(g, key = { it.title }) { grp ->
            // GSMArena-style table: the group name in a left column, its rows on the right.
            GlassCard(modifier = Modifier.padding(top = 10.dp), padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                Row {
                    Text(grp.title, color = Nova.Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        modifier = Modifier.width(78.dp).padding(top = 8.dp, end = 6.dp))
                    Column(Modifier.weight(1f)) {
                        grp.rows.forEachIndexed { i, (k, v) ->
                            if (i > 0) ThinDivider()
                            Row(Modifier.padding(vertical = 8.dp)) {
                                Text(k, color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(0.42f).padding(end = 8.dp))
                                Text(v, color = Nova.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Permission audit

@Composable
private fun PermissionsPage(vm: MainViewModel) {
    val context = LocalContext.current
    var includeSystem by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    val groups by produceState<List<PermissionGroup>?>(null, includeSystem) { value = vm.permissionAudit(includeSystem) }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            Text("Apps that are allowed each permission right now. Tap an app to change it in its settings.",
                color = Nova.TextDim, fontSize = 13.sp)
            ToggleRow("Include system apps", includeSystem) { includeSystem = it }
        }
        val g = groups
        if (g == null) item { Text("Checking apps…", color = Nova.TextDim) }
        else items(g, key = { it.title }) { grp ->
            val expanded = open == grp.title
            GlassCard(modifier = Modifier.padding(vertical = 4.dp), padding = PaddingValues(14.dp),
                onClick = { open = if (expanded) null else grp.title }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Rounded.Lock, if (grp.apps.isEmpty()) Nova.Green else Nova.Amber, 36)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(grp.title, color = Nova.Text, fontWeight = FontWeight.SemiBold)
                        Text(grp.description, color = Nova.TextDim, fontSize = 12.sp)
                    }
                    Text("${grp.apps.size}", color = Nova.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                AnimatedVisibility(expanded) {
                    Column(Modifier.padding(top = 8.dp)) {
                        grp.apps.forEach { (pkg, label) ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }.padding(vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppIcon(pkg, 30.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(label, color = Nova.Text, modifier = Modifier.weight(1f))
                                Icon(Icons.Rounded.ChevronRight, null, tint = Nova.TextFaint)
                            }
                        }
                        if (grp.apps.isEmpty()) Text("No apps have this.", color = Nova.TextDim)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Battery history

@Composable
private fun BatteryPage(vm: MainViewModel) {
    val entries by produceState<List<BatteryEntry>>(emptyList()) { value = vm.batteryLog() }
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            Text("Recorded when you open Device check and, with tracker alerts on, every 30 minutes. Stays on your phone.",
                color = Nova.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            if (entries.isNotEmpty()) {
                GlassCard {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Fact("Entries", "${entries.size}")
                        Fact("Hottest", "%.1f °C".format(entries.maxOf { it.tempC }))
                        Fact("Average", "%.1f °C".format(entries.map { it.tempC }.average()))
                        entries.lastOrNull { it.cycles != null }?.cycles?.let { Fact("Cycles", "$it") }
                    }
                }
                Spacer(Modifier.height(10.dp))
            } else {
                NoteBox("No entries yet. Open Device check, or turn on tracker alerts to record in the background.", Nova.Accent)
            }
        }
        items(entries.reversed().take(200), key = { it.time }) { e ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(e.time)),
                    color = Nova.TextDim, fontSize = 12.sp, modifier = Modifier.width(120.dp))
                MiniBar(e.level / 100f, if (e.charging) Nova.Green else Nova.Accent, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text("${e.level}% · " + "%.1f°".format(e.tempC), color = Nova.Text, fontSize = 12.sp)
            }
        }
    }
}


// ---------------------------------------------------------------- Decoder

@Composable
private fun DecoderPage(vm: MainViewModel) {
    var text by remember { mutableStateOf(vm.device.romBuild.raw) }
    val build = com.aadil.novaupdater.tools.Decoder.build(text.uppercase().replace(Regex("""\.[CD]\d{2}$"""), ""))
    val model = if (build == null) com.aadil.novaupdater.tools.Decoder.model(text) else null
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp)) {
        item {
            Text("Type a build number like OS3.0.304.0.WNNMIXM (endings like .C07 too), or a model number like M2012K11AG or ${vm.device.model}.",
                color = Nova.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = text, onValueChange = { text = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text("Model or build number") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Nova.Text, unfocusedTextColor = Nova.Text,
                    focusedBorderColor = Nova.Accent, unfocusedBorderColor = Nova.Stroke,
                    focusedLabelColor = Nova.Accent, unfocusedLabelColor = Nova.TextDim,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterPill("My build", false) { text = vm.device.romBuild.raw }
                FilterPill("My model", false) { text = vm.device.model }
            }
            Spacer(Modifier.height(12.dp))
            val rows = build ?: model
            if (rows == null) {
                if (text.isNotBlank()) NoteBox("That doesn't look like a Xiaomi model or build number.", Nova.Amber)
            } else {
                if (build != null) { BuildPillsCard(text); Spacer(Modifier.height(10.dp)) }
                GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                    rows.forEachIndexed { i, (part, meaning) ->
                        if (i > 0) ThinDivider()
                        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(part, color = Nova.Accent, fontFamily = Nova.Mono, fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(110.dp))
                            Text(meaning, color = Nova.Text, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
