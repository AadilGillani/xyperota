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

    var theme: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString("theme", null) ?: "") }.getOrDefault(ThemeMode.NOVA)
        set(v) = prefs.edit().putString("theme", v.name).apply()

    var accent: Accent
        get() = runCatching { Accent.valueOf(prefs.getString("accent", null) ?: "") }.getOrDefault(Accent.TURBO)
        set(v) = prefs.edit().putString("accent", v.name).apply()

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
