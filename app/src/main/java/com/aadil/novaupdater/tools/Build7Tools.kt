package com.aadil.novaupdater.tools

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

// ---------------------------------------------------------------- Undo log

/** One change XyperOTA made, with the command that puts it back (if there is one). */
data class TweakEntry(val id: Long, val time: Long, val title: String, val undo: String?, val note: String?)

/**
 * Records every change the app makes to the phone (debloat, notification fixes, rollbacks, battery saver),
 * so each one can be undone with a tap, or all of them with Reset all. Kept on the phone only.
 */
object TweakLog {
    private fun file(context: Context) = File(context.filesDir, "tweak_log.json")

    @Synchronized
    fun list(context: Context): List<TweakEntry> = runCatching {
        val arr = JSONArray(file(context).readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            TweakEntry(o.getLong("id"), o.getLong("time"), o.getString("title"),
                o.optString("undo").ifEmpty { null }, o.optString("note").ifEmpty { null })
        }
    }.getOrDefault(emptyList())

    @Synchronized
    private fun save(context: Context, items: List<TweakEntry>) {
        val arr = JSONArray()
        items.takeLast(300).forEach { e ->
            arr.put(JSONObject().put("id", e.id).put("time", e.time).put("title", e.title).put("undo", e.undo ?: "").put("note", e.note ?: ""))
        }
        file(context).writeText(arr.toString())
    }

    fun add(context: Context, title: String, undo: String?, note: String? = null) {
        val now = System.currentTimeMillis()
        save(context, list(context) + TweakEntry(now, now, title, undo, note))
    }

    fun remove(context: Context, id: Long) = save(context, list(context).filter { it.id != id })

    /** Undoes one change. Returns an error message, or null when it worked. */
    suspend fun undo(context: Context, e: TweakEntry): String? {
        val cmd = e.undo ?: return "This change can't be undone from the app. ${e.note.orEmpty()}".trim()
        val r = ShellBridge.run(context, cmd)
        if (r.isSuccess) { remove(context, e.id); return null }
        return r.exceptionOrNull()?.message ?: "Couldn't undo it."
    }
}

// ---------------------------------------------------------------- Notification fixer

data class NotifCheck(val label: String, val ok: Boolean?, val detail: String)

/**
 * The settings that stop notifications on HyperOS: battery restrictions, autostart, background running,
 * lock-screen display and notification permission. Reads what Android shares; the rest opens the right page.
 */
object NotificationFixer {
    val SUGGESTED = listOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.google.android.gm",
        "com.instagram.android", "com.facebook.orca", "com.snapchat.android", "com.microsoft.teams",
        "com.slack", "com.discord", "com.google.android.apps.messaging", "com.truecaller",
    )

    fun checks(context: Context, pkg: String): List<NotifCheck> {
        val pm = context.getSystemService(PowerManager::class.java)
        val battery = runCatching { pm.isIgnoringBatteryOptimizations(pkg) }.getOrNull()
        val notifs = runCatching {
            val nm = context.getSystemService(android.app.NotificationManager::class.java)
            // Only readable for our own app on most phones; otherwise unknown.
            if (pkg == context.packageName) nm.areNotificationsEnabled() else null
        }.getOrNull()
        return listOf(
            NotifCheck("Battery: no restrictions", battery,
                if (battery == true) "Android won't pause it to save battery." else "HyperOS may stop it in the background, so messages arrive late."),
            NotifCheck("Autostart", null, "Lets it start again after HyperOS closes it. HyperOS doesn't share this, so check it on the page."),
            NotifCheck("Background running", null, "Allows it to keep working when you're not using it."),
            NotifCheck("Notifications and lock screen", notifs, "Notifications on, and shown on the lock screen."),
            NotifCheck("Lock it in Recents", null, "Open Recents, long-press the app and tap the lock, so clearing Recents doesn't close it."),
        )
    }

    /** Shell commands that remove HyperOS's background limits for one app, with their undo commands. */
    fun fixCommands(pkg: String) = listOf(
        "cmd deviceidle whitelist +$pkg" to "cmd deviceidle whitelist -$pkg",
        "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow" to "cmd appops set $pkg RUN_ANY_IN_BACKGROUND default",
        "am set-standby-bucket $pkg active" to "am set-standby-bucket $pkg working_set",
    )

    fun openBattery(context: Context, pkg: String, label: String): Boolean = tryStart(context,
        Intent().setComponent(ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"))
            .putExtra("package_name", pkg).putExtra("package_label", label),
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")),
        appDetails(pkg),
    )

    fun openAutostart(context: Context, pkg: String): Boolean = tryStart(context,
        Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
        appDetails(pkg),
    )

    fun openNotifications(context: Context, pkg: String): Boolean = tryStart(context,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
        appDetails(pkg),
    )

    fun openAppDetails(context: Context, pkg: String): Boolean = tryStart(context, appDetails(pkg))

    private fun appDetails(pkg: String) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
}

fun tryStart(context: Context, vararg intents: Intent): Boolean {
    for (i in intents) {
        if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return true
    }
    return false
}

// ---------------------------------------------------------------- Turn off ads

/**
 * Where to send you for one ad switch. Tried in this order until one opens:
 * [known] exact screens, [actions] standard Android actions, then an exported settings screen found on
 * the phone itself in [search] (package to name keywords), then the app, then its app info page.
 */
data class AdPlace(
    val id: String, val title: String, val pkg: String?, val steps: String,
    val known: List<String> = emptyList(),
    val actions: List<String> = emptyList(),
    val search: List<Pair<String, List<String>>> = emptyList(),
)

/** Opens the most exact screen the phone has, and keeps a log of what opened for problem reports. */
object DeepLink {
    data class Result(val opened: Boolean, val what: String, val exact: Boolean)

    private fun startable(context: Context, i: Intent): Boolean {
        val ri = context.packageManager.resolveActivity(i, 0) ?: return false
        val ai = ri.activityInfo ?: return false
        return ai.exported && (ai.permission == null ||
            context.checkSelfPermission(ai.permission) == android.content.pm.PackageManager.PERMISSION_GRANTED)
    }

    /** Exported screens in [pkg] whose class name contains a keyword, best match first. */
    fun find(context: Context, pkg: String, keywords: List<String>): List<ComponentName> {
        val acts = runCatching {
            context.packageManager.getPackageInfo(pkg, android.content.pm.PackageManager.GET_ACTIVITIES).activities
        }.getOrNull() ?: return emptyList()
        return acts.filter { a -> a.exported && a.permission == null && keywords.any { k -> a.name.contains(k, ignoreCase = true) } }
            .sortedWith(compareBy(
                { a -> keywords.indexOfFirst { k -> a.name.contains(k, ignoreCase = true) } },
                { a -> if (a.name.endsWith("SettingsActivity") || a.name.endsWith("SettingActivity")) 0 else 1 },
                { a -> a.name.substringAfterLast('.').length },
            ))
            .map { ComponentName(pkg, it.name) }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("deeplink_choice", Context.MODE_PRIVATE)

    /** The screen you picked for this step on your phone, if any. */
    fun chosen(context: Context, id: String): ComponentName? =
        prefs(context).getString(id, null)?.let { ComponentName.unflattenFromString(it) }

    fun choose(context: Context, id: String, c: ComponentName?) {
        prefs(context).edit().apply { if (c == null) remove(id) else putString(id, c.flattenToString()) }.apply()
    }

    /** Opens one screen; true if the phone started it. */
    fun tryOpen(context: Context, c: ComponentName): Boolean = tryStart(context, Intent().setComponent(c))

    /** Exported screens the phone has for this step, for you to try one by one. */
    fun candidates(context: Context, p: AdPlace): List<ComponentName> {
        val words = listOf("Revoc", "Revoke", "Privacy", "Advert", "AdService", "Recommend", "Personal", "Setting", "Preference", "Msa")
        val pkgs = (listOfNotNull(p.pkg) + p.search.map { it.first }).distinct()
        return pkgs.flatMap { find(context, it, words) }.distinct()
    }

    fun open(context: Context, p: AdPlace): Result {
        val tries = ArrayList<Pair<String, Intent>>()
        chosen(context, p.id)?.let { tries += "your pick ${it.flattenToShortString()}" to Intent().setComponent(it) }
        p.known.forEach { c -> ComponentName.unflattenFromString(c)?.let { tries += c to Intent().setComponent(it) } }
        p.actions.forEach { a -> tries += a to Intent(a) }
        // Guessing a settings screen inside an app opened the wrong page on HyperOS 3, so for apps the
        // steps start from the app itself; you can pick the exact screen once and it's remembered.
        if (p.pkg == null) p.search.forEach { (pkg, keys) -> find(context, pkg, keys).take(2).forEach { c -> tries += c.flattenToShortString() to Intent().setComponent(c) } }
        for ((label, i) in tries) {
            if (startable(context, i) && tryStart(context, i)) return log(context, p, Result(true, label, true))
        }
        p.pkg?.let { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg)?.let { if (tryStart(context, it)) return log(context, p, Result(true, "app $pkg", false)) }
            val info = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$pkg"))
            if (tryStart(context, info)) return log(context, p, Result(true, "app info $pkg", false))
        }
        if (p.id == "folders") {
            if (tryStart(context, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))) return log(context, p, Result(true, "home screen", false))
        }
        if (tryStart(context, Intent(Settings.ACTION_SETTINGS))) return log(context, p, Result(true, "Settings", false))
        return log(context, p, Result(false, "nothing", false))
    }

    private fun log(context: Context, p: AdPlace, r: Result): Result {
        val prefs = context.getSharedPreferences("deeplink_log", Context.MODE_PRIVATE)
        val line = "${java.time.LocalDateTime.now().withNano(0)}  ${p.id}: ${if (r.exact) "exact" else "fallback"} ${r.what}"
        val old = prefs.getString("log", "").orEmpty().lines().filter { it.isNotBlank() }.take(29)
        prefs.edit().putString("log", (listOf(line) + old).joinToString("\n")).apply()
        return r
    }

    fun readLog(context: Context): String = context.getSharedPreferences("deeplink_log", Context.MODE_PRIVATE).getString("log", "").orEmpty()
}

object AdsWizard {
    private const val SEC = "com.miui.securitycenter"
    private val MSA = listOf("com.miui.msa.global", "com.miui.systemAdSolution")
    private val SETTINGS_WORDS = listOf("SettingsActivity", "SettingActivity", "Preference", "Setting")

    /** Where HyperOS shows ads, with the switch to look for. Menu names vary a little between versions. */
    val places = listOf(
        AdPlace("msa", "System ads service (MSA)", null,
            "Settings › Passwords & security › Authorization & revocation › turn off msa. If it turns itself back on, try again a few times.",
            search = listOf(SEC to listOf("Revocation", "Revoke"), "com.android.settings" to listOf("Revocation", "Revoke")) +
                MSA.map { it to SETTINGS_WORDS }),
        AdPlace("personal", "Personalised ads", null,
            "Settings › Passwords & security › Privacy › Ad services › turn off Personalised ad recommendations.",
            actions = listOf("android.adservices.ui.SETTINGS", "com.google.android.gms.settings.ADS_PRIVACY"),
            search = listOf("com.android.settings" to listOf("AdService", "AdsSetting", "Advertis", "PersonalizedAd", "PersonalisedAd")) + MSA.map { it to SETTINGS_WORDS }),
        AdPlace("security", "Security app", SEC, "Open Security › gear icon › turn off Receive recommendations.",
            search = listOf(SEC to listOf("securityscan.ui.settings", "SecurityScanSetting"))),
        AdPlace("files", "File Manager", "com.mi.android.globalFileexplorer", "Open File Manager › menu › Settings › About › turn off Recommendations.",
            search = listOf("com.mi.android.globalFileexplorer" to SETTINGS_WORDS, "com.android.fileexplorer" to SETTINGS_WORDS)),
        AdPlace("downloads", "Downloads", "com.android.providers.downloads.ui", "Open Downloads › menu › Settings › turn off Show recommended content.",
            search = listOf("com.android.providers.downloads.ui" to SETTINGS_WORDS)),
        AdPlace("browser", "Mi Browser", "com.mi.globalbrowser", "Open Mi Browser › Settings › Privacy & security › turn off Personalised services, and in Advanced turn off recommendations.",
            search = listOf("com.mi.globalbrowser" to SETTINGS_WORDS, "com.android.browser" to SETTINGS_WORDS)),
        AdPlace("video", "Mi Video", "com.miui.videoplayer", "Open Mi Video › Profile › Settings › turn off Online recommendations and Personalised recommendations.",
            search = listOf("com.miui.videoplayer" to SETTINGS_WORDS)),
        AdPlace("music", "Music", "com.miui.player", "Open Music › Settings › Advanced settings › turn off Receive recommendations.",
            search = listOf("com.miui.player" to SETTINGS_WORDS)),
        AdPlace("themes", "Themes", "com.android.thememanager", "Open Themes › Profile › Settings › turn off Show ads.",
            search = listOf("com.android.thememanager" to SETTINGS_WORDS)),
        AdPlace("vault", "App Vault", "com.mi.android.globalminusscreen", "Swipe right on the home screen › Settings › turn off recommendations and Shortcuts suggestions.",
            search = listOf("com.mi.android.globalminusscreen" to SETTINGS_WORDS)),
        AdPlace("installer", "App installer", "com.miui.packageinstaller", "When you next install an app, tap the gear on the installer screen and turn off Receive recommendations.",
            search = listOf("com.miui.packageinstaller" to SETTINGS_WORDS)),
        AdPlace("folders", "Home screen folders", null, "Open a folder, tap its name, and turn off Recommended apps."),
    )

    fun open(context: Context, p: AdPlace): DeepLink.Result = DeepLink.open(context, p)

    fun installed(context: Context, p: AdPlace): Boolean =
        p.pkg == null || runCatching { context.packageManager.getApplicationInfo(p.pkg, 0); true }.getOrDefault(false)
}

// ---------------------------------------------------------------- Update doctor

data class Diagnosis(val title: String, val status: Int, val detail: String) // status: 0 ok, 1 warning, 2 problem, 3 unknown

/** Answers "why don't I have the update?" from what the phone itself reports. Read-only. */
object UpdateDoctor {
    fun run(context: Context, buildRaw: String, model: String, eolDate: String?, newestForMe: String?, updateAvailable: Boolean?): List<Diagnosis> {
        val out = ArrayList<Diagnosis>()
        val rb = RollbackState.read()
        out += when (rb.unlocked) {
            true -> Diagnosis("Bootloader", 2, "Unlocked. Phones with an unlocked bootloader often don't get updates over the air, and some updates refuse to install.")
            false -> Diagnosis("Bootloader", 0, "Locked, as Xiaomi expects.")
            null -> Diagnosis("Bootloader", 3, "Your phone doesn't share this with apps.")
        }
        val rooted = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/data/adb/magisk", "/data/adb/ksu").any { File(it).exists() }
        out += if (rooted) Diagnosis("Root", 2, "Signs of root found. Rooted phones usually can't install updates over the air.")
        else Diagnosis("Root", 0, "No signs of root.")

        // Region of the installed build vs the region the hardware was made for.
        val rom = com.aadil.novaupdater.core.RomBuild(buildRaw)
        val buildRegion = rom.regionCode
        val hwc = (Props.get("ro.boot.hwc") ?: "").uppercase()
        val mod = (Props.get("ro.product.mod_device") ?: "").lowercase()
        val last = model.trim().uppercase().lastOrNull()
        val modelRegion = when (last) { 'G' -> "global"; 'C' -> "china"; 'I' -> "india"; 'J' -> "japan"; 'Y' -> "global"; 'R' -> "japan"; else -> null }
        val chinaHw = hwc == "CN" || modelRegion == "china"
        out += when {
            buildRegion.isEmpty() -> Diagnosis("Region", 3, "Couldn't read the region from your build number.")
            buildRegion == "CN" && !chinaHw && hwc.isNotEmpty() ->
                Diagnosis("Region", 2, "Your phone runs a China build, but its hardware is for $hwc. Seller-installed ROMs like this often never update. A Xiaomi service centre can put the right ROM back.")
            buildRegion != "CN" && chinaHw ->
                Diagnosis("Region", 2, "This is a China phone running a ${com.aadil.novaupdater.core.RomBuild.REGION_NAMES[buildRegion] ?: buildRegion} build, usually installed by the seller. These ROMs often don't get updates, and some are modified.")
            else -> Diagnosis("Region", 0, "Your build (${com.aadil.novaupdater.core.RomBuild.REGION_NAMES[buildRegion] ?: buildRegion}) matches your phone" +
                (if (mod.isNotEmpty()) " ($mod)." else "."))
        }
        // Vendor ROMs: Xiaomi's real build numbers end in XM (or carrier letters). A build number in another shape suggests a modified ROM.
        out += if (rom.isValid) Diagnosis("Build number", 0, "Looks like an official Xiaomi build number.")
        else Diagnosis("Build number", 2, "Your build number doesn't look like Xiaomi's. The phone may run a modified or vendor ROM, which Xiaomi doesn't update.")

        eolDate?.let { d ->
            val ended = runCatching { java.time.LocalDate.parse(d).isBefore(java.time.LocalDate.now()) }.getOrDefault(false)
            out += if (ended) Diagnosis("Support", 2, "Xiaomi's support for this phone ended on $d, so no more updates are planned.")
            else Diagnosis("Support", 0, "Supported until $d.")
        } ?: run { out += Diagnosis("Support", 3, "End-of-support date not loaded yet. Open Support & EOL once.") }

        out += when (updateAvailable) {
            true -> Diagnosis("Rollout", 1, "A newer build${newestForMe?.let { " ($it)" } ?: ""} is listed for your region. Xiaomi releases updates in waves, so it can take days or weeks to reach every phone. You can also check again in Settings › About phone.")
            false -> Diagnosis("Rollout", 0, "You're on the newest build listed for your region. Friends with a different region or model may get updates earlier.")
            null -> Diagnosis("Rollout", 3, "Open Home once to check for updates, then come back.")
        }
        val sdk = Build.VERSION.SECURITY_PATCH
        out += Diagnosis("Security patch", 0, "Your phone's patch is $sdk.")
        val net = context.getSystemService(ConnectivityManager::class.java)
        val wifi = runCatching { net.getNetworkCapabilities(net.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }.getOrNull()
        if (wifi == false) out += Diagnosis("Network", 1, "You're not on Wi-Fi. Big updates often wait for Wi-Fi.")
        return out
    }
}

// ---------------------------------------------------------------- Undo a system app update

data class UpdatedSystemApp(val pkg: String, val label: String, val version: String?)

object SystemAppRollback {
    fun list(context: Context): List<UpdatedSystemApp> {
        val pm = context.packageManager
        return runCatching {
            pm.getInstalledApplications(0)
                .filter { it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0 }
                .map { ai ->
                    val v = runCatching { pm.getPackageInfo(ai.packageName, 0).versionName }.getOrNull()
                    UpdatedSystemApp(ai.packageName, pm.getApplicationLabel(ai).toString(), v)
                }
                .sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())
    }

    /** Apps where rolling back can lock you out or break the phone. */
    val PROTECTED = setOf(
        "com.google.android.gms", "com.android.vending", "com.google.android.webview", "com.android.chrome",
        "com.android.systemui", "com.miui.home", "com.android.settings", "com.miui.securitycenter",
        "com.android.phone", "com.google.android.packageinstaller", "com.miui.packageinstaller",
    )

    fun command(pkg: String) = "cmd package uninstall-system-updates $pkg"
}

// ---------------------------------------------------------------- Shizuku auto-start after reboot

/**
 * After a restart, waits for Wi-Fi and turns Wireless debugging back on, so Shizuku (with its own
 * "start on boot" option) and XyperOTA's ADB mode can reconnect. Needs a one-time grant of
 * WRITE_SECURE_SETTINGS through Shizuku or ADB. Only runs on Wi-Fi networks you marked as trusted.
 */
object AutoStart {
    private const val PREFS = "auto_start"

    fun enabled(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", false)
    fun setEnabled(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
    fun trusted(context: Context): Set<String> = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("trusted", emptySet()).orEmpty()
    fun setTrusted(context: Context, s: Set<String>) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("trusted", s).apply()

    fun canWriteSecure(context: Context) =
        context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    /** The current Wi-Fi name, or null when Android hides it (it needs location permission and location on). */
    @Suppress("DEPRECATION")
    fun currentWifi(context: Context): String? = runCatching {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java)
        wm.connectionInfo?.ssid?.trim('"')?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
    }.getOrNull()

    fun wirelessDebuggingOn(context: Context): Boolean =
        runCatching { Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) == 1 }.getOrDefault(false)

    fun turnOnWirelessDebugging(context: Context): Boolean = runCatching {
        Settings.Global.putInt(context.contentResolver, "adb_wifi_enabled", 1)
    }.getOrDefault(false)

    fun schedule(context: Context) {
        val req = OneTimeWorkRequestBuilder<AutoStartWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
            .setInitialDelay(20, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("auto_start", ExistingWorkPolicy.REPLACE, req)
    }
}

class AutoStartWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        if (!AutoStart.enabled(c) || !AutoStart.canWriteSecure(c)) return Result.success()
        val ssid = AutoStart.currentWifi(c)
        if (ssid == null || ssid !in AutoStart.trusted(c)) return Result.success()
        if (!AutoStart.wirelessDebuggingOn(c)) AutoStart.turnOnWirelessDebugging(c)
        if (ShellBridge.ADB_SUPPORTED) {
            kotlinx.coroutines.delay(4000)
            ShellBridge.adbConnect(c, null)
        }
        return Result.success()
    }
}

class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && AutoStart.enabled(context)) AutoStart.schedule(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) DebloatWatch.check(context)
    }
}

// ---------------------------------------------------------------- Debloat profiles

/** A named list of apps to turn off, which can be saved, shared as text and applied on another phone. */
data class DebloatProfile(val name: String, val device: String, val packages: List<String>) {
    fun toText(): String = JSONObject()
        .put("format", "turbo-enhancer-debloat-1").put("name", name).put("device", device)
        .put("packages", JSONArray(packages)).toString(2)

    companion object {
        fun fromText(text: String): DebloatProfile? = runCatching {
            val start = text.indexOf('{'); val end = text.lastIndexOf('}')
            val o = JSONObject(text.substring(start, end + 1))
            require(o.optString("format") == "turbo-enhancer-debloat-1")
            val arr = o.getJSONArray("packages")
            val pkgs = (0 until arr.length()).map { arr.getString(it) }
                .filter { Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+").matches(it) }
                .distinct().take(200)
            DebloatProfile(o.optString("name").take(60).ifEmpty { "Shared list" }, o.optString("device").take(60), pkgs)
        }.getOrNull()
    }
}

object DebloatProfiles {
    private fun file(context: Context) = File(context.filesDir, "debloat_profiles.json")

    fun list(context: Context): List<DebloatProfile> = runCatching {
        val arr = JSONArray(file(context).readText())
        (0 until arr.length()).mapNotNull { DebloatProfile.fromText(arr.getJSONObject(it).toString()) }
    }.getOrDefault(emptyList())

    fun save(context: Context, p: DebloatProfile) {
        val all = list(context).filter { it.name != p.name } + p
        val arr = JSONArray(); all.forEach { arr.put(JSONObject(it.toText())) }
        file(context).writeText(arr.toString())
    }

    fun delete(context: Context, name: String) {
        val arr = JSONArray(); list(context).filter { it.name != name }.forEach { arr.put(JSONObject(it.toText())) }
        file(context).writeText(arr.toString())
    }
}

/** Warns when a system update turns apps you switched off back on. */
object DebloatWatch {
    fun turnedBackOn(context: Context): List<String> {
        val ours = context.getSharedPreferences("tools", Context.MODE_PRIVATE).getStringSet("disabled_by_us", emptySet()).orEmpty()
        val pm = context.packageManager
        return ours.filter { p -> runCatching { pm.getApplicationInfo(p, 0).enabled }.getOrDefault(false) }
    }

    fun check(context: Context) {
        val back = turnedBackOn(context)
        if (back.isNotEmpty()) BuildWatchWorker.notify(context, "${back.size} app${if (back.size == 1) "" else "s"} you turned off came back on after an update. Open the Debloater to turn them off again.")
    }
}
