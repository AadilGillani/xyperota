package com.aadil.novaupdater.tools

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

data class Shortcut(val title: String, val description: String, val intent: Intent)

/**
 * Shortcuts to settings screens that already exist on the phone. Only screens that the phone
 * reports as openable by other apps are shown, so nothing is forced open.
 */
object HiddenSettings {

    private fun comp(pkg: String, cls: String) = Intent().setComponent(ComponentName(pkg, cls))

    private val candidates: List<Shortcut> = listOf(
        Shortcut("Hardware test menu (CIT)", "Xiaomi's built-in tests for screen, sensors, speakers and more",
            comp("com.miui.cit", "com.miui.cit.home.CitLauncherActivity")),
        Shortcut("Autostart", "Choose which apps may start by themselves",
            comp("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
        Shortcut("Battery saver per app", "Background limits for each app",
            comp("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")),
        Shortcut("Phone info", "Signal, network type and radio details",
            comp("com.android.phone", "com.android.phone.settings.RadioInfo")),
        Shortcut("Phone info", "Signal, network type and radio details",
            comp("com.android.settings", "com.android.settings.RadioInfo")),
        Shortcut("Notification history", "Notifications you dismissed recently",
            Intent("android.settings.NOTIFICATION_HISTORY")),
        Shortcut("Default apps", "Choose your phone, browser, SMS and home apps",
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)),
        Shortcut("Developer options", "Advanced system options",
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)),
        Shortcut("Battery usage", "Which apps use the most battery",
            Intent(Intent.ACTION_POWER_USAGE_SUMMARY)),
        Shortcut("Usage access", "Apps that can see app usage",
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)),
        Shortcut("Xiaomi system updater", "Check and install system updates",
            comp("com.android.updater", "com.android.updater.MainActivity")),
        Shortcut("Home screen settings", "Layout, recents style and gestures, where your phone offers them",
            comp("com.miui.home", "com.miui.home.settings.MiuiHomeSettingActivity")),
    )

    fun available(context: Context): List<Shortcut> {
        val pm = context.packageManager
        return candidates.filter { s ->
            val ri = if (Build.VERSION.SDK_INT >= 33) {
                pm.resolveActivity(s.intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION") pm.resolveActivity(s.intent, 0)
            }
            ri?.activityInfo?.exported == true
        }.distinctBy { it.title }
    }

    fun open(context: Context, s: Shortcut): Boolean =
        runCatching { context.startActivity(Intent(s.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
