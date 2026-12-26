package com.aadil.novaupdater.tools

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

data class Shortcut(
    val title: String,
    val description: String,
    val intent: Intent,
    val category: String,
    /** Stable id used for favourites. */
    val id: String,
)

/**
 * Shortcuts to settings screens that already exist on the phone. Turbo Enhancer looks through the
 * screens that the Settings apps let other apps open, names the ones it recognises, and shows only
 * those. Nothing is forced open and no setting is changed.
 */
object HiddenSettings {

    val CATEGORIES = listOf("Display", "Battery & power", "Notifications & sound", "Privacy & security",
        "Gestures & users", "Accessibility", "Home & recents", "General", "Other screens")

    private class Rule(val pattern: Regex, val title: String, val category: String, val description: String)

    private fun rule(p: String, title: String, cat: String, desc: String) = Rule(Regex(p, RegexOption.IGNORE_CASE), title, cat, desc)

    /** Matched against the activity's class name. First match wins. */
    private val rules = listOf(
        rule("memc", "MEMC (motion smoothing)", "Display", "Adds frames to videos for smoother motion"),
        rule("aihdr|hdrenhance|hdr", "AI HDR", "Display", "Brighter, more vivid HDR for photos and videos"),
        rule("imageengine|aiimage|screenenhance|visualenhance", "AI image engine", "Display", "Sharper, more colourful video and photos"),
        rule("papermode.*v2|paperv2", "Paper mode (new)", "Display", "Reading mode with paper texture"),
        rule("papermode|readingmode|paper", "Paper / reading mode", "Display", "Warmer, softer screen for reading"),
        rule("superresolution|superres", "Super resolution", "Display", "Upscales low-resolution video"),
        rule("screenzoom|displaysize|fontandsize", "Display size", "Display", "Make everything on screen larger or smaller"),
        rule("flicker|dcdimming|dclight", "Anti-flicker", "Display", "Reduces flicker at low brightness"),
        rule("reducebrightcolors|extradim", "Extra dim", "Display", "Dims the screen below the normal minimum"),
        rule("aod|alwayson|ambientdisplay", "Always-on display", "Display", "Clock and info on the locked screen"),
        rule("nightdisplay|nightlight", "Night light", "Display", "Android's own blue-light filter"),
        rule("refreshrate|framerate|screenfps", "Refresh rate", "Display", "Choose 60, 120 or custom refresh rate"),
        rule("screencolor|colortemperature|screeneffect|colorscheme", "Colour scheme", "Display", "Screen colours and temperature"),
        rule("darkmode|darktheme", "Dark mode", "Display", "Dark mode and per-app dark mode"),
        rule("performancemode|powermode|perfmode", "Performance mode", "Battery & power", "Balanced or performance profiles"),
        rule("chargeprotect|smartcharg|optimizedcharg|boostcharg|charging|chargemode", "Charging options", "Battery & power", "Charging speed and battery protection"),
        rule("batteryhealth|batteryinfo|batterydetail", "Battery information", "Battery & power", "Detailed battery health and status"),
        rule("powerusage|batteryusage|powerconsum", "Battery usage", "Battery & power", "Which apps use the most battery"),
        rule("reversecharg|reversewireless|wirelessreverse", "Reverse wireless charging", "Battery & power", "Charge earbuds or a watch from the phone"),
        rule("clearspeaker|speakerclean|cleanspeaker", "Clear speaker", "Battery & power", "Plays a tone to push water out of the speaker"),
        rule("smartscene", "Smart scenes", "Battery & power", "Automatic actions by place or time"),
        rule("highpower|batteryoptim", "Battery optimisation", "Battery & power", "Which apps may run without battery limits"),
        rule("notificationhistory", "Notification history", "Notifications & sound", "Notifications you dismissed recently"),
        rule("notificationstation|notificationlog", "Notification log", "Notifications & sound", "Every notification with its details"),
        rule("adaptivenotification|notificationassistant", "Adaptive notifications", "Notifications & sound", "Suggested actions and ranking"),
        rule("notificationstyle|notificationshade|statusbarstyle|controlcenter", "Notification style", "Notifications & sound", "HyperOS or Android-style notification shade"),
        rule("bubble", "Bubbles", "Notifications & sound", "Chat bubbles"),
        rule("zen|donotdisturb", "Do not disturb", "Notifications & sound", "Quiet hours and exceptions"),
        rule("dolby|misound|soundeffect|audioeffect", "Sound effects", "Notifications & sound", "Equaliser and Dolby"),
        rule("vibrat|haptic", "Vibration & haptics", "Notifications & sound", "Vibration strength and feel"),
        rule("privacy", "Privacy", "Privacy & security", "Privacy dashboard and controls"),
        rule("incognito", "Incognito mode", "Privacy & security", "Hide sensitive info in apps"),
        rule("trustedcredential|usercredential|certificate", "Certificates", "Privacy & security", "Security certificates installed on the phone"),
        rule("appbehavior|behaviorrecord", "App behaviour record", "Privacy & security", "What apps did with permissions"),
        rule("emergencylocation|elsettings", "Emergency location", "Privacy & security", "Shares location with emergency services"),
        rule("emergencyalert|cellbroadcast|disaster", "Emergency & disaster alerts", "Privacy & security", "Government alerts"),
        rule("emergencysos|sossetting", "Emergency SOS", "Privacy & security", "SOS shortcut settings"),
        rule("autostart", "Autostart", "Privacy & security", "Choose which apps may start by themselves"),
        rule("permissionmanag|permcenter|appperm", "Permissions", "Privacy & security", "App permissions"),
        rule("deviceadmin", "Device admin apps", "Privacy & security", "Apps with admin rights"),
        rule("keyshortcut|gestureshortcut|assistgesture", "Gesture shortcuts", "Gestures & users", "Double-tap, knock and button shortcuts"),
        rule("gesture", "Gestures", "Gestures & users", "Navigation and screen gestures"),
        rule("usersettings|multiuser|userdetail", "Multiple users", "Gestures & users", "Add or manage users"),
        rule("quickrepl", "Quick replies", "Gestures & users", "Reply from floating notifications"),
        rule("secondspace", "Second space", "Gestures & users", "A separate space on the same phone"),
        rule("xspace|dualapp", "Dual apps", "Gestures & users", "Run two copies of an app"),
        rule("sidebar|smartbar", "Sidebar", "Gestures & users", "Edge sidebar with apps and tools"),
        rule("daltonizer|colorcorrection", "Colour correction", "Accessibility", "Adjust colours for colour blindness"),
        rule("colorinversion", "Colour inversion", "Accessibility", "Invert screen colours"),
        rule("magnif", "Magnification", "Accessibility", "Zoom into the screen"),
        rule("visionsetting|accessibilitysetting", "Accessibility", "Accessibility", "Vision, hearing and interaction settings"),
        rule("recent", "Recents", "Home & recents", "Recents screen layout and options"),
        rule("homesetting|launchersetting|miuihomesetting|desktopsetting", "Home screen settings", "Home & recents", "Layout, Recents style (Vertically or Horizontally) and gestures"),
        rule("^cit|citlauncher|citactivity", "Hardware tests (CIT)", "General", "Tests for screen, sensors, speakers and more"),
        rule("radioinfo|testingsettings", "Phone info", "General", "Signal, network type and radio details"),
        rule("runningservice", "Running services", "General", "Apps and services running now"),
        rule("usagestats", "Usage stats", "General", "How long each app was used"),
        rule("managedefault|defaultapp", "Default apps", "General", "Phone, browser, SMS and home apps"),
        rule("emergencyinfo|emergencydetail", "Emergency information", "General", "Medical info and emergency contacts"),
        rule("developmentsetting|devsetting", "Developer options", "General", "Advanced system options"),
        rule("wirelessdebug|adbwifi", "Wireless debugging", "General", "ADB over Wi-Fi, used by Shizuku"),
        rule("dashboard", "All settings (Android)", "General", "Android's original settings list"),
    )

    /** Screens Android itself offers to other apps. These always open the right page. */
    private val actions: List<Shortcut> = listOf(
        Shortcut("Notification history", "Notifications you dismissed recently", Intent("android.settings.NOTIFICATION_HISTORY"), "Notifications & sound", "a:nh"),
        Shortcut("Default apps", "Phone, browser, SMS and home apps", Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS), "General", "a:def"),
        Shortcut("Developer options", "Advanced system options", Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), "General", "a:dev"),
        Shortcut("Battery usage", "Which apps use the most battery", Intent(Intent.ACTION_POWER_USAGE_SUMMARY), "Battery & power", "a:pu"),
        Shortcut("Battery optimisation", "Which apps may run without battery limits", Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), "Battery & power", "a:bo"),
        Shortcut("Usage access", "Apps that can see app usage", Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), "Privacy & security", "a:ua"),
        Shortcut("Night light", "Android's own blue-light filter", Intent(Settings.ACTION_NIGHT_DISPLAY_SETTINGS), "Display", "a:nl"),
        Shortcut("Accessibility", "Vision, hearing and interaction settings", Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), "Accessibility", "a:acc"),
        Shortcut("Do not disturb", "Quiet hours and exceptions", Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS), "Notifications & sound", "a:zen"),
        Shortcut("Privacy", "Privacy dashboard and controls", Intent(Settings.ACTION_PRIVACY_SETTINGS), "Privacy & security", "a:priv"),
        Shortcut("Security", "Screen lock, encryption and more", Intent(Settings.ACTION_SECURITY_SETTINGS), "Privacy & security", "a:sec"),
        Shortcut("Wireless debugging", "ADB over Wi-Fi, used by Shizuku and the ADB mode", Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS"), "General", "a:wd"),
        Shortcut("Picture-in-picture", "Apps allowed to show a small video window", Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS"), "General", "a:pip"),
        Shortcut("Display over other apps", "Apps that can draw over others", Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION), "Privacy & security", "a:ovl"),
        Shortcut("Install unknown apps", "Apps allowed to install other apps", Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES), "Privacy & security", "a:unk"),
        Shortcut("Hardware tests (CIT)", "Tests for screen, sensors, speakers and more",
            Intent().setComponent(ComponentName("com.miui.cit", "com.miui.cit.home.CitLauncherActivity")), "General", "c:cit"),
        Shortcut("Autostart", "Choose which apps may start by themselves",
            Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")), "Privacy & security", "c:auto"),
        Shortcut("Phone info", "Signal, network type and radio details",
            Intent().setComponent(ComponentName("com.android.phone", "com.android.phone.settings.RadioInfo")), "General", "c:radio"),
    )

    private val SCAN_PACKAGES = listOf(
        "com.android.settings", "com.xiaomi.misettings", "com.miui.securitycenter", "com.miui.powerkeeper",
        "com.miui.home", "com.miui.cit", "com.android.phone", "com.miui.aod", "com.miui.misound",
        "com.android.systemui", "com.miui.notification", "com.android.cellbroadcastreceiver",
        "com.google.android.cellbroadcastreceiver", "com.android.emergency", "com.miui.securityadd",
    )

    @Volatile private var cache: List<Shortcut>? = null

    fun available(context: Context): List<Shortcut> {
        cache?.let { return it }
        val pm = context.packageManager
        val out = LinkedHashMap<String, Shortcut>()
        for (s in actions) if (resolves(pm, s.intent)) out.putIfAbsent(s.title, s)
        val others = mutableListOf<Shortcut>()
        for (pkg in SCAN_PACKAGES) {
            val acts: Array<ActivityInfo> = runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong())).activities
                } else {
                    @Suppress("DEPRECATION") pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES).activities
                }
            }.getOrNull() ?: continue
            for (a in acts) {
                if (!a.exported || !a.enabled || a.permission != null) continue
                val cls = a.name
                val simple = cls.substringAfterLast('.').substringAfterLast('$')
                if (simple.contains("Trampoline", true) || simple.contains("Receiver", true) || simple.contains("Alias", true)) continue
                val intent = Intent().setComponent(ComponentName(pkg, cls))
                // Home and Recents screens only count when they belong to the home screen app itself.
                val r = rules.firstOrNull { it.pattern.containsMatchIn(simple) }
                    ?.takeUnless { it.category == "Home & recents" && pkg != "com.miui.home" }
                    ?.takeUnless { simple.contains("battery", true) && it.category != "Battery & power" }
                if (r != null) {
                    out.putIfAbsent(r.title, Shortcut(r.title, r.description, intent, r.category, "c:$pkg/$cls"))
                } else if (simple.contains("Settings", true) || simple.contains("Activity", true)) {
                    others += Shortcut(pretty(simple), appLabel(pm, pkg), intent, "Other screens", "c:$pkg/$cls")
                }
            }
        }
        val list = out.values.toList() + others.distinctBy { it.title }.sortedBy { it.title }
        cache = list
        return list
    }

    fun clearCache() { cache = null }

    /** The Home screen settings page, where HyperOS keeps "Arrange items in Recents". */
    fun recentsShortcut(context: Context): Shortcut? {
        available(context).firstOrNull { it.title == "Home screen settings" }?.let { return it }
        // Any exported settings screen of the home screen app (com.miui.home) itself.
        val pm = context.packageManager
        val acts = runCatching {
            if (Build.VERSION.SDK_INT >= 33) pm.getPackageInfo("com.miui.home", PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong())).activities
            else @Suppress("DEPRECATION") pm.getPackageInfo("com.miui.home", PackageManager.GET_ACTIVITIES).activities
        }.getOrNull().orEmpty()
        val a = acts.filter { it.exported && it.enabled && it.permission == null && it.name.contains("Setting", true) }
            .sortedBy { if (it.name.contains("Home", true) || it.name.contains("Launcher", true)) 0 else 1 }
            .firstOrNull() ?: return null
        return Shortcut("Home screen settings", "Arrange items in Recents", Intent().setComponent(ComponentName("com.miui.home", a.name)), "Home & recents", "c:recents")
    }

    private fun resolves(pm: PackageManager, intent: Intent): Boolean {
        val ri = if (Build.VERSION.SDK_INT >= 33) pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0))
        else @Suppress("DEPRECATION") pm.resolveActivity(intent, 0)
        return ri?.activityInfo?.exported == true
    }

    private fun appLabel(pm: PackageManager, pkg: String): String =
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    private fun pretty(simple: String): String {
        val base = simple.removeSuffix("Activity").removeSuffix("Settings").ifEmpty { simple }
        return base.replace(Regex("([a-z])([A-Z])"), "$1 $2").replace(Regex("([A-Z])([A-Z][a-z])"), "$1 $2")
            .replaceFirstChar { it.uppercase() }
    }

    fun open(context: Context, s: Shortcut): Boolean =
        runCatching { context.startActivity(Intent(s.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
