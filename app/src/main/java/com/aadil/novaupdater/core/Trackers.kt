package com.aadil.novaupdater.core

/**
 * Known analytics, advertising and crash-reporting SDKs, matched by the class-name prefix
 * of an app's components. Written for XyperOTA; extend it as needed.
 * (A later version can load the open Exodus Privacy tracker list instead.)
 */
object Trackers {

    val SIGNATURES: List<Pair<String, String>> = listOf(
        "com.google.firebase.analytics" to "Google Firebase Analytics",
        "com.google.android.gms.measurement" to "Google Analytics for Firebase",
        "com.google.firebase.crashlytics" to "Google Crashlytics",
        "com.crashlytics" to "Google Crashlytics",
        "com.google.android.gms.ads" to "Google AdMob",
        "com.google.ads" to "Google Ads",
        "com.google.android.datatransport" to "Google Data Transport",
        "com.facebook.ads" to "Facebook Audience Network",
        "com.facebook.appevents" to "Facebook Analytics",
        "com.facebook.FacebookContentProvider" to "Facebook SDK",
        "com.appsflyer" to "AppsFlyer",
        "com.adjust.sdk" to "Adjust",
        "io.branch" to "Branch",
        "com.onesignal" to "OneSignal",
        "com.mixpanel" to "Mixpanel",
        "com.amplitude" to "Amplitude",
        "com.flurry" to "Flurry",
        "com.unity3d.ads" to "Unity Ads",
        "com.unity3d.services" to "Unity Ads",
        "com.applovin" to "AppLovin",
        "com.ironsource" to "ironSource",
        "com.mbridge" to "Mintegral",
        "com.bytedance.sdk" to "Pangle (ByteDance)",
        "com.vungle" to "Vungle / Liftoff",
        "com.chartboost" to "Chartboost",
        "com.inmobi" to "InMobi",
        "com.mopub" to "MoPub",
        "com.startapp" to "Start.io",
        "com.yandex.metrica" to "Yandex AppMetrica",
        "io.appmetrica" to "Yandex AppMetrica",
        "com.huawei.hms.analytics" to "Huawei Analytics",
        "com.miui.analytics" to "Xiaomi Analytics",
        "com.xiaomi.analytics" to "Xiaomi Analytics",
        "com.xiaomi.mipush" to "Xiaomi Push",
        "com.tencent.bugly" to "Tencent Bugly",
        "com.umeng" to "Umeng",
        "com.sensorsdata" to "Sensors Analytics",
        "io.sentry" to "Sentry",
        "com.bugsnag" to "Bugsnag",
        "com.instabug" to "Instabug",
        "com.newrelic" to "New Relic",
        "com.microsoft.appcenter" to "App Center",
        "com.clevertap" to "CleverTap",
        "com.braze" to "Braze",
        "com.appboy" to "Braze",
        "com.moengage" to "MoEngage",
        "com.batch.android" to "Batch",
        "com.kochava" to "Kochava",
        "com.singular.sdk" to "Singular",
        "com.tenjin" to "Tenjin",
        "io.radar" to "Radar",
        "com.foursquare" to "Foursquare",
    )

    fun detect(componentNames: Collection<String>): Set<String> =
        detectDetailed(componentNames).map { it.label }.toSet()

    /**
     * Detailed hints for the APK inspector: matched component plus the XyperOTA rule.
     * A rule only matches on a package boundary, so look-alike packages do not match.
     * Component-name hints only; an empty result never proves an app is tracker-free.
     */
    fun detectDetailed(componentNames: Collection<String>): List<TrackerMatch> {
        val out = mutableListOf<TrackerMatch>()
        for (name in componentNames) {
            for ((prefix, label) in SIGNATURES) {
                if (name == prefix || name.startsWith("$prefix.")) {
                    out += TrackerMatch(label, name, prefix)
                }
            }
        }
        return out.distinct().sortedWith(compareBy({ it.label }, { it.component }))
    }
}
