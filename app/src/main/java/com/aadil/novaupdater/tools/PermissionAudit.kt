package com.aadil.novaupdater.tools

import android.Manifest
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build

data class PermissionGroup(val title: String, val description: String, val apps: List<Pair<String, String>>)

/** Which apps currently hold sensitive permissions. Read-only; tapping an app opens its own settings page. */
object PermissionAudit {

    private val groups = listOf(
        Triple("Camera", "Can take photos and video", listOf(Manifest.permission.CAMERA)),
        Triple("Microphone", "Can record audio", listOf(Manifest.permission.RECORD_AUDIO)),
        Triple("Location", "Can see where you are", listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)),
        Triple("Location in the background", "Can see where you are when not in use",
            listOf("android.permission.ACCESS_BACKGROUND_LOCATION")),
        Triple("Contacts", "Can read your contacts", listOf(Manifest.permission.READ_CONTACTS)),
        Triple("SMS", "Can read your text messages", listOf(Manifest.permission.READ_SMS)),
        Triple("Call logs", "Can read your call history", listOf(Manifest.permission.READ_CALL_LOG)),
        Triple("Body sensors", "Can read health sensors", listOf(Manifest.permission.BODY_SENSORS)),
        Triple("Photos and videos", "Can read your media", listOf("android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO", Manifest.permission.READ_EXTERNAL_STORAGE)),
    )

    internal val trackedPermissions: Set<String> = groups.flatMap { it.third }.toSet()

    /**
     * Plain-words explanation for one sensitive permission, or null when it is not
     * sensitive. Reuses the audit categories above so wording stays consistent.
     * Used by the APK inspector's Permission Risk Report.
     */
    fun explain(permission: String): Pair<String, String>? {
        for ((title, desc, perms) in groups) {
            if (permission in perms) return title to desc
        }
        return EXTRA_EXPLANATIONS[permission]
    }

    private val EXTRA_EXPLANATIONS = mapOf(
        "android.permission.SYSTEM_ALERT_WINDOW" to
            ("Draw over other apps" to "Can show windows on top of other apps"),
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to
            ("Accessibility service" to "Can read the screen and act for you"),
        "android.permission.REQUEST_INSTALL_PACKAGES" to
            ("Install other apps" to "Can ask Android to install APK files"),
        "android.permission.QUERY_ALL_PACKAGES" to
            ("See all installed apps" to "Can list every app on the phone"),
        "android.permission.PACKAGE_USAGE_STATS" to
            ("App usage access" to "Can see which apps you use and when"),
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" to
            ("Read notifications" to "Can read notifications from other apps"),
        "android.permission.SEND_SMS" to
            ("Send SMS" to "Can send text messages, possibly at your cost"),
        "android.permission.CALL_PHONE" to
            ("Make calls" to "Can start phone calls"),
        "android.permission.WRITE_SETTINGS" to
            ("Change system settings" to "Can modify some system settings"),
        "android.permission.MANAGE_EXTERNAL_STORAGE" to
            ("All files access" to "Can read and write files across storage"),
    )

    fun run(context: Context, includeSystem: Boolean): List<PermissionGroup> {
        val pm = context.packageManager
        val pkgs: List<PackageInfo> = if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else @Suppress("DEPRECATION") pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        val apps = pkgs.filter { p ->
            val ai = p.applicationInfo ?: return@filter false
            p.packageName != context.packageName &&
                (includeSystem || (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 ||
                    (ai.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
        }
        return groups.map { (title, desc, perms) ->
            val holders = apps.filter { p ->
                val req = p.requestedPermissions ?: return@filter false
                val flags = p.requestedPermissionsFlags ?: return@filter false
                req.indices.any { i -> req[i] in perms && (flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0 }
            }.map { p -> p.packageName to (p.applicationInfo?.loadLabel(pm)?.toString() ?: p.packageName) }
                .sortedBy { it.second.lowercase() }
            PermissionGroup(title, desc, holders)
        }
    }
}
