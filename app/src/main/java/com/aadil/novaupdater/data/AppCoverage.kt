package com.aadil.novaupdater.data

import com.aadil.novaupdater.core.InstalledApp
import com.aadil.novaupdater.core.versionNumbers

// Suggestions are opt-in for this session. An explicit user link takes precedence.
internal object AppCoverage {
    val suggested = mapOf(
        "org.telegram.messenger" to "/apk/telegram-fz-llc/telegram/",
        "com.google.android.youtube" to "/apk/google-inc/youtube/",
        "com.google.android.apps.youtube.music" to "/apk/google-inc/youtube-music/",
        "com.google.android.gm" to "/apk/google-inc/gmail/",
        "com.google.android.apps.maps" to "/apk/google-inc/maps/",
        "com.android.chrome" to "/apk/google-inc/chrome/",
        "com.google.android.apps.photos" to "/apk/google-inc/photos/",
        "com.google.android.apps.docs" to "/apk/google-inc/drive/",
        "com.google.android.apps.messaging" to "/apk/google-inc/messenger-google-inc/",
        "com.google.android.inputmethod.latin" to "/apk/google-inc/gboard/",
        "com.google.android.calendar" to "/apk/google-inc/calendar/",
        "com.google.android.googlequicksearchbox" to "/apk/google-inc/google-search/",
        "com.google.android.apps.translate" to "/apk/google-inc/translate/",
        "com.google.android.apps.authenticator2" to "/apk/google-inc/authenticator/",
        "com.google.android.dialer" to "/apk/google-inc/google-phone/",
        "com.google.android.contacts" to "/apk/google-inc/google-contacts/",
        "com.openai.chatgpt" to "/apk/openai/chatgpt-9/",
        "com.snapchat.android" to "/apk/snap-inc/snapchat/",
        "com.twitter.android" to "/apk/x-corp/twitter/",
        "com.microsoft.teams" to "/apk/microsoft-corporation/microsoft-teams/",
        "com.zhiliaoapp.musically" to "/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/",
        "com.linkedin.android" to "/apk/linkedin/linkedin-linkedin/",
        "com.microsoft.office.outlook" to "/apk/microsoft-corporation/outlook/",
        "com.reddit.frontpage" to "/apk/redditinc/reddit/",
        "com.android.vending" to "/apk/google-inc/google-play-store/",
        "com.google.android.apps.walletnfcrel" to "/apk/google-inc/google-wallet/",
    )

    fun plan(apps: List<InstalledApp>, extras: Boolean, lookup: (String) -> String?): Map<String, String> =
        buildMap {
            for (app in apps) {
                val pkg = app.packageName
                val path = lookup(pkg) ?: if (extras) suggested[pkg] else null
                if (path != null) put(pkg, path)
            }
        }

    fun compared(result: ApkMirrorStatus): Boolean =
        !result.notFound && result.error == null && versionNumbers(result.app.versionName).isNotEmpty() &&
            result.latestVersion?.let { versionNumbers(it).isNotEmpty() } == true

    /** Accept only a real APKMirror app page, not release URLs, spoofed hosts or path traversal. */
    fun userLink(url: String): String? = runCatching {
        val uri = java.net.URI(url.trim())
        if (uri.scheme != "https" || uri.host?.lowercase() !in setOf("www.apkmirror.com", "apkmirror.com") ||
            uri.userInfo != null || uri.port != -1) return@runCatching null
        val path = uri.rawPath ?: return@runCatching null
        if (!Regex("/apk/[a-z0-9-]+/[a-z0-9-]+/?").matches(path)) return@runCatching null
        path.trimEnd('/') + "/"
    }.getOrNull()

    fun feedLink(path: String, link: String): Boolean = runCatching {
        val uri = java.net.URI(link)
        uri.scheme == "https" && uri.host in setOf("www.apkmirror.com", "apkmirror.com") &&
            uri.userInfo == null && uri.port == -1 && uri.normalize().rawPath.startsWith(path)
    }.getOrDefault(false)
}
