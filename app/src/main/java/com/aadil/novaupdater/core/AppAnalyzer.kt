package com.aadil.novaupdater.core

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.util.zip.ZipFile

/**
 * LibChecker-style look inside an app: native libraries and ABIs, components,
 * permissions, known tracker SDKs and the framework it's built with.
 */
data class AppAnalysis(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val targetSdk: Int?,
    val minSdk: Int?,
    val abis: Set<String>,
    val nativeLibs: Set<String>,
    val activities: Set<String>,
    val services: Set<String>,
    val receivers: Set<String>,
    val providers: Set<String>,
    val permissions: Set<String>,
    val trackers: Set<String>,
    val frameworks: Set<String>,
) {
    fun toLines(): List<String> = buildList {
        add("pkg=$packageName"); add("vn=$versionName"); add("vc=$versionCode")
        add("target=${targetSdk ?: ""}"); add("min=${minSdk ?: ""}")
        abis.forEach { add("abi=$it") }
        nativeLibs.forEach { add("lib=$it") }
        activities.forEach { add("act=$it") }
        services.forEach { add("svc=$it") }
        receivers.forEach { add("rcv=$it") }
        providers.forEach { add("prv=$it") }
        permissions.forEach { add("perm=$it") }
        trackers.forEach { add("trk=$it") }
        frameworks.forEach { add("fw=$it") }
    }

    companion object {
        fun fromLines(lines: List<String>): AppAnalysis? {
            val m = HashMap<String, MutableList<String>>()
            lines.forEach { l ->
                val i = l.indexOf('=')
                if (i > 0) m.getOrPut(l.substring(0, i)) { mutableListOf() }.add(l.substring(i + 1))
            }
            val pkg = m["pkg"]?.firstOrNull() ?: return null
            fun set(k: String) = m[k]?.toSet() ?: emptySet()
            return AppAnalysis(
                packageName = pkg,
                versionName = m["vn"]?.firstOrNull() ?: "",
                versionCode = m["vc"]?.firstOrNull()?.toLongOrNull() ?: 0,
                targetSdk = m["target"]?.firstOrNull()?.toIntOrNull(),
                minSdk = m["min"]?.firstOrNull()?.toIntOrNull(),
                abis = set("abi"), nativeLibs = set("lib"),
                activities = set("act"), services = set("svc"), receivers = set("rcv"), providers = set("prv"),
                permissions = set("perm"), trackers = set("trk"), frameworks = set("fw"),
            )
        }
    }
}

/** What changed between two versions of an app. */
data class AppDiff(
    val from: String,
    val to: String,
    val sections: List<DiffSection>,
) {
    val isEmpty: Boolean get() = sections.all { it.added.isEmpty() && it.removed.isEmpty() }
    val addedTrackers: List<String> get() = sections.firstOrNull { it.title == "Trackers" }?.added ?: emptyList()
}

data class DiffSection(val title: String, val added: List<String>, val removed: List<String>)

object AppAnalyzer {

    internal val COMPONENT_FLAGS = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
        PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_PERMISSIONS

    fun analyzeInstalled(pm: PackageManager, pkg: String): AppAnalysis? {
        val pi = try {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(COMPONENT_FLAGS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, COMPONENT_FLAGS)
            }
        } catch (_: Exception) {
            return null
        }
        return analyzeInstalled(pi)
    }

    /** Inspect components and APKs from the same package record as the certificate and grants. */
    internal fun analyzeInstalled(pi: PackageInfo): AppAnalysis {
        val apks = buildList {
            pi.applicationInfo?.sourceDir?.let { add(File(it)) }
            pi.applicationInfo?.splitSourceDirs?.forEach { add(File(it)) }
        }
        return analyze(pi, apks)
    }

    fun analyzeArchive(pm: PackageManager, apks: List<File>, base: File): AppAnalysis? {
        val pi = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(base.absolutePath, PackageManager.PackageInfoFlags.of(COMPONENT_FLAGS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(base.absolutePath, COMPONENT_FLAGS)
        } ?: return null
        return analyze(pi, apks)
    }

    private fun analyze(pi: PackageInfo, apks: List<File>): AppAnalysis {
        val libs = HashSet<String>()
        val abis = HashSet<String>()
        val dexHints = HashSet<String>()
        for (f in apks) {
            runCatching {
                ZipFile(f).use { z ->
                    for (e in z.entries()) {
                        val n = e.name
                        if (n.startsWith("lib/") && n.endsWith(".so")) {
                            val parts = n.split('/')
                            if (parts.size >= 3) {
                                abis += parts[1]
                                libs += parts.last()
                            }
                        } else if (n == "assets/flutter_assets/AssetManifest.json" || n.startsWith("assets/flutter_assets/")) {
                            dexHints += "flutter"
                        } else if (n.startsWith("assets/index.android.bundle")) {
                            dexHints += "react-native"
                        } else if (n.startsWith("assemblies/") || n.startsWith("assets/assemblies/")) {
                            dexHints += "xamarin"
                        } else if (n.startsWith("kotlin/") && n.endsWith(".kotlin_builtins")) {
                            dexHints += "kotlin"
                        } else if (n.startsWith("META-INF/androidx.compose")) {
                            dexHints += "compose"
                        }
                    }
                }
            }
        }
        val activities = pi.activities?.map { it.name }?.toSet() ?: emptySet()
        val services = pi.services?.map { it.name }?.toSet() ?: emptySet()
        val receivers = pi.receivers?.map { it.name }?.toSet() ?: emptySet()
        val providers = pi.providers?.map { it.name }?.toSet() ?: emptySet()
        val allComponents = activities + services + receivers + providers
        val trackers = Trackers.detect(allComponents)
        val frameworks = HashSet<String>().apply {
            if ("libflutter.so" in libs || "flutter" in dexHints) add("Flutter")
            if ("libreactnativejni.so" in libs || "libhermes.so" in libs || "react-native" in dexHints) add("React Native")
            if ("libunity.so" in libs) add("Unity")
            if ("libmonosgen-2.0.so" in libs || "xamarin" in dexHints) add(".NET / Xamarin")
            if ("compose" in dexHints) add("Jetpack Compose")
            if ("kotlin" in dexHints) add("Kotlin")
            if (libs.any { it.startsWith("libcocos") }) add("Cocos")
        }
        return AppAnalysis(
            packageName = pi.packageName,
            versionName = pi.versionName ?: "",
            versionCode = AppScanner.longVersionCode(pi),
            targetSdk = pi.applicationInfo?.targetSdkVersion,
            minSdk = pi.applicationInfo?.minSdkVersion,
            abis = abis,
            nativeLibs = libs,
            activities = activities,
            services = services,
            receivers = receivers,
            providers = providers,
            permissions = pi.requestedPermissions?.toSet() ?: emptySet(),
            trackers = trackers,
            frameworks = frameworks,
        )
    }

    fun diff(old: AppAnalysis, new: AppAnalysis): AppDiff {
        fun section(title: String, a: Set<String>, b: Set<String>) =
            DiffSection(title, (b - a).sorted(), (a - b).sorted())
        return AppDiff(
            from = old.versionName,
            to = new.versionName,
            sections = listOf(
                section("Trackers", old.trackers, new.trackers),
                section("Permissions", old.permissions, new.permissions),
                section("Activities", old.activities, new.activities),
                section("Services", old.services, new.services),
                section("Receivers", old.receivers, new.receivers),
                section("Providers", old.providers, new.providers),
                section("Native libraries", old.nativeLibs, new.nativeLibs),
                section("ABIs", old.abis, new.abis),
                section("Frameworks", old.frameworks, new.frameworks),
                section(
                    "Target SDK",
                    setOfNotNull(old.targetSdk?.let { "API $it" }),
                    setOfNotNull(new.targetSdk?.let { "API $it" }),
                ),
            ).filter { it.added.isNotEmpty() || it.removed.isNotEmpty() },
        )
    }
}
