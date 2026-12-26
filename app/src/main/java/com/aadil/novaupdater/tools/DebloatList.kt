package com.aadil.novaupdater.tools

/**
 * Turbo Enhancer's own list of Xiaomi/partner apps that are safe or risky to turn off.
 * Written for this app (not copied from other debloaters). Apps are disabled, never removed,
 * and can be turned back on at any time.
 */
enum class Safety(val label: String, val description: String) {
    RECOMMENDED("Recommended", "Safe to turn off for most people"),
    ADVANCED("Advanced", "Safe, but you lose a feature"),
    EXPERT("Expert", "Can break related features; know what it does"),
    UNSAFE("Unsafe", "Turning it off can break your phone"),
}

data class DebloatEntry(val pkg: String, val name: String, val safety: Safety, val note: String)

object DebloatList {

    val entries: List<DebloatEntry> = listOf(
        DebloatEntry("com.miui.analytics", "Xiaomi Analytics", Safety.RECOMMENDED, "Usage statistics sent to Xiaomi."),
        DebloatEntry("com.miui.msa.global", "MSA (system ads)", Safety.RECOMMENDED, "Shows ads in Xiaomi apps. Turning it off removes most system ads."),
        DebloatEntry("com.miui.daemon", "MIUI Daemon", Safety.ADVANCED, "Collects performance data."),
        DebloatEntry("com.facebook.appmanager", "Facebook App Manager", Safety.RECOMMENDED, "Preinstalled Facebook updater."),
        DebloatEntry("com.facebook.services", "Facebook Services", Safety.RECOMMENDED, "Preinstalled Facebook background service."),
        DebloatEntry("com.facebook.system", "Facebook App Installer", Safety.RECOMMENDED, "Preinstalled Facebook installer."),
        DebloatEntry("com.netflix.partner.activation", "Netflix activation", Safety.RECOMMENDED, "Partner activation for Netflix."),
        DebloatEntry("com.miui.yellowpage", "Yellow Pages", Safety.RECOMMENDED, "Caller business lookup."),
        DebloatEntry("com.xiaomi.glgm", "Xiaomi Games", Safety.RECOMMENDED, "Game store and promotions."),
        DebloatEntry("com.miui.bugreport", "Bug report", Safety.RECOMMENDED, "Sends bug reports to Xiaomi."),
        DebloatEntry("com.xiaomi.mipicks", "GetApps", Safety.ADVANCED, "Xiaomi's app store. Some system app updates come from here."),
        DebloatEntry("com.mi.globalbrowser", "Mi Browser", Safety.ADVANCED, "Xiaomi's browser."),
        DebloatEntry("com.miui.videoplayer", "Mi Video", Safety.ADVANCED, "Xiaomi's video player."),
        DebloatEntry("com.miui.player", "Mi Music", Safety.ADVANCED, "Xiaomi's music player."),
        DebloatEntry("com.mi.android.globalminusscreen", "App Vault", Safety.ADVANCED, "The cards screen left of the home screen."),
        DebloatEntry("com.miui.hybrid", "Quick Apps", Safety.ADVANCED, "Runs instant web apps."),
        DebloatEntry("com.miui.cleaner", "Cleaner", Safety.ADVANCED, "Xiaomi's cleaner app."),
        DebloatEntry("com.xiaomi.joyose", "Joyose", Safety.EXPERT, "Performance and thermal tuning; turning it off can change heat and speed."),
        DebloatEntry("com.miui.cloudservice", "Xiaomi Cloud", Safety.EXPERT, "Cloud sync and Find device."),
        DebloatEntry("com.miui.cloudbackup", "Cloud backup", Safety.EXPERT, "Backups to Xiaomi Cloud."),
        DebloatEntry("com.xiaomi.mi_connect_service", "Mi Connect", Safety.EXPERT, "Connects to other Xiaomi devices."),
        DebloatEntry("com.miui.securitycenter", "Security", Safety.UNSAFE, "Core HyperOS app for permissions and battery. Never turn off."),
        DebloatEntry("com.android.systemui", "System UI", Safety.UNSAFE, "Status bar and navigation. Never turn off."),
        DebloatEntry("com.miui.home", "System Launcher", Safety.UNSAFE, "Your home screen. Never turn off."),
        DebloatEntry("com.android.settings", "Settings", Safety.UNSAFE, "Never turn off."),
        DebloatEntry("com.miui.packageinstaller", "Package installer", Safety.UNSAFE, "Needed to install apps. Never turn off."),
    )

    /** These can't be turned off from Turbo Enhancer at all. */
    val protected: Set<String> = entries.filter { it.safety == Safety.UNSAFE }.map { it.pkg }.toSet() +
        setOf("android", "com.android.phone", "com.google.android.gms", "com.android.vending", "com.android.providers.settings")
}
