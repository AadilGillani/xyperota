package com.aadil.novaupdater.data

import android.content.Context
import com.aadil.novaupdater.ui.Accent
import com.aadil.novaupdater.ui.ThemeMode

enum class InstallerChoice(val label: String, val description: String) {
    SYSTEM("Android package installer", "Default. Android asks you to confirm every install."),
    ROOT("Root installer", "Only on rooted phones. Installs with pm after your confirmation here."),
}

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("nova_settings", Context.MODE_PRIVATE)

    // New keys in 0.9, so everyone starts on the HyperOS look.
    var easyReading: Boolean
        get() = prefs.getBoolean("easy_reading", false)
        set(v) = prefs.edit().putBoolean("easy_reading", v).apply()

    var theme: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString("theme_mode", null) ?: "") }.getOrDefault(ThemeMode.SYSTEM)
        set(v) = prefs.edit().putString("theme_mode", v.name).apply()

    var style: com.aadil.novaupdater.ui.UiStyle
        get() = runCatching { com.aadil.novaupdater.ui.UiStyle.valueOf(prefs.getString("ui_style", null) ?: "") }
            .getOrDefault(com.aadil.novaupdater.ui.UiStyle.HYPEROS)
        set(v) = prefs.edit().putString("ui_style", v.name).apply()

    var accent: Accent
        get() = runCatching { Accent.valueOf(prefs.getString("colour", null) ?: "") }.getOrDefault(Accent.HYPER)
        set(v) = prefs.edit().putString("colour", v.name).apply()

    /** Tools opened lately, newest first. */
    var recentTools: List<String>
        get() = prefs.getString("recent_tools", "")!!.split(',').filter { it.isNotBlank() }
        set(v) = prefs.edit().putString("recent_tools", v.joinToString(",")).apply()

    var channel: Channel
        get() = runCatching { Channel.valueOf(prefs.getString("channel", null) ?: "") }.getOrDefault(Channel.GLOBAL)
        set(v) = prefs.edit().putString("channel", v.name).apply()

    var installer: InstallerChoice
        get() = runCatching { InstallerChoice.valueOf(prefs.getString("installer", null) ?: "") }
            .getOrDefault(InstallerChoice.SYSTEM)
        set(v) = prefs.edit().putString("installer", v.name).apply()

    var includeBetas: Boolean
        get() = prefs.getBoolean("betas", false)
        set(v) = prefs.edit().putBoolean("betas", v).apply()

    var allAppsIncludeSystem: Boolean
        get() = prefs.getBoolean("all_include_system", false)
        set(v) = prefs.edit().putBoolean("all_include_system", v).apply()
}
