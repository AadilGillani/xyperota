package com.aadil.novaupdater.core

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.UserManager
import com.aadil.novaupdater.BuildConfig
import java.net.URI
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

enum class UsageEvidenceState(val label: String) {
    AVAILABLE("Reported by Android"), DISABLED("Usage Access is not enabled"),
    LOCKED("Device is locked; statistics unavailable"), NO_RECORD("No accessible record"),
    CHANGED("Package changed or is no longer visible"), UNAVAILABLE("Android did not return a usable value"),
}

data class UsageWindow(val begin: Long, val end: Long, val days: Int)
data class ForegroundEvidence(
    val state: UsageEvidenceState,
    val millis: Long? = null,
    val firstBucket: Long? = null,
    val lastBucket: Long? = null,
    val mayExtendWindow: Boolean? = null,
    val lastUsed: Long? = null,
)
data class StorageEvidence(
    val state: UsageEvidenceState,
    val appBytes: Long? = null,
    val dataBytes: Long? = null,
    val cacheBytes: Long? = null,
)
data class UsageStorageReport(
    val packageName: String,
    val window: UsageWindow,
    val foreground: ForegroundEvidence,
    val storage: StorageEvidence,
)

object UsageEvidenceLogic {
    private const val DAY = 86_400_000L
    fun window(end: Long, days: Int): UsageWindow {
        require(days in setOf(1, 7, 30) && end >= DAY * days)
        return UsageWindow(end - DAY * days, end, days)
    }

    fun foreground(window: UsageWindow, millis: Long?, first: Long?, last: Long?, lastUsed: Long?): ForegroundEvidence {
        if (millis == null) return ForegroundEvidence(UsageEvidenceState.NO_RECORD)
        if (millis < 0) return ForegroundEvidence(UsageEvidenceState.UNAVAILABLE)
        val valid = first != null && last != null && first >= 0 && last >= first &&
            last >= window.begin && first <= window.end && millis <= last - first
        // Android aggregates whole interval buckets; do not present a precise daily value if absent/inconsistent.
        if (!valid) return ForegroundEvidence(UsageEvidenceState.UNAVAILABLE)
        val bucketBegin = requireNotNull(first)
        val bucketEnd = requireNotNull(last)
        val extends = bucketBegin < window.begin || bucketEnd > window.end
        return ForegroundEvidence(UsageEvidenceState.AVAILABLE, millis, bucketBegin, bucketEnd, extends,
            lastUsed?.takeIf { it > 0 && it <= window.end && it >= bucketBegin && it <= bucketEnd })
    }

    fun storage(app: Long, data: Long, cache: Long): StorageEvidence {
        if (app < 0 || data < 0 || cache < 0) return StorageEvidence(UsageEvidenceState.UNAVAILABLE)
        // Android's dataBytes includes cacheBytes. Do not add cache again or derive a freeable-storage claim.
        return StorageEvidence(UsageEvidenceState.AVAILABLE, app, data, cache)
    }
}

enum class LinkHostStatus(val label: String) {
    VERIFIED("Verified by Android"), SELECTED("User selected"), NONE("Not verified / selected"), UNKNOWN("Unknown")
}
data class LinkHostEvidence(val host: String, val state: LinkHostStatus)
data class DomainEvidence(
    val available: Boolean,
    val handlingAllowed: Boolean? = null,
    val hosts: List<LinkHostEvidence> = emptyList(),
    val reportedHosts: Int = 0,
)
data class LinkHandlerEvidence(val name: String, val requiredPermission: String?)
data class LinkQueryEvidence(val available: Boolean, val handlers: List<LinkHandlerEvidence> = emptyList(), val truncated: Boolean = false)

object LinkEvidenceLogic {
    fun validWebUrl(text: String): String? {
        val value = text.trim()
        if (value.length !in 1..2048 || value.any { it.isISOControl() || it.isWhitespace() }) return null
        return try {
            val uri = URI(value)
            if (uri.scheme?.lowercase(Locale.ROOT) !in setOf("http", "https") ||
                uri.host.isNullOrBlank() || uri.rawUserInfo != null || uri.port < -1 || uri.port > 65535) null
            else value
        } catch (_: IllegalArgumentException) { null }
        catch (_: java.net.URISyntaxException) { null }
    }

    fun hostState(state: Int): LinkHostStatus = when (state) {
        DomainVerificationUserState.DOMAIN_STATE_VERIFIED -> LinkHostStatus.VERIFIED
        DomainVerificationUserState.DOMAIN_STATE_SELECTED -> LinkHostStatus.SELECTED
        DomainVerificationUserState.DOMAIN_STATE_NONE -> LinkHostStatus.NONE
        else -> LinkHostStatus.UNKNOWN
    }

    fun domain(allowed: Boolean, mapping: Map<String, Int>): DomainEvidence {
        val rows = mapping.entries.sortedBy { it.key }.take(100).map {
            LinkHostEvidence(it.key.take(253), hostState(it.value))
        }
        return DomainEvidence(true, allowed, rows, mapping.size)
    }
}

/** No usage queries on open/refresh; only explicit button requests for the visible selected app. */
class ManagedAppEvidenceRepository(context: Context) {
    private val app = context.applicationContext
    private val pm get() = app.packageManager

    @Suppress("DEPRECATION")
    fun usageAllowed(): Boolean {
        if (!BuildConfig.INSTALL_ENABLED) return false
        val ops = app.getSystemService(AppOpsManager::class.java) ?: return false
        return try {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName) ==
                AppOpsManager.MODE_ALLOWED
        } catch (_: RuntimeException) { false }
    }

    private fun current(row: ManagedApp): PackageInfo? {
        if (row.pkg == app.packageName) return null
        val pi = try { AppScanner.installed(pm, row.pkg) } catch (_: SecurityException) { null }
        return pi?.takeIf { AppScanner.longVersionCode(it) == row.versionCode &&
            it.lastUpdateTime.takeIf { value -> value > 0 } == row.lastUpdated }
    }

    suspend fun usage(row: ManagedApp, days: Int): UsageStorageReport = withContext(Dispatchers.IO) {
        val window = UsageEvidenceLogic.window(System.currentTimeMillis(), days)
        fun status(state: UsageEvidenceState) = UsageStorageReport(row.pkg, window, ForegroundEvidence(state), StorageEvidence(state))
        if (!usageAllowed()) return@withContext status(UsageEvidenceState.DISABLED)
        val pi = current(row) ?: return@withContext status(UsageEvidenceState.CHANGED)
        val user = app.getSystemService(UserManager::class.java)
        if (user?.isUserUnlocked != true) return@withContext status(UsageEvidenceState.LOCKED)
        val usage = try {
            val service = app.getSystemService(UsageStatsManager::class.java)
            if (service == null) ForegroundEvidence(UsageEvidenceState.UNAVAILABLE) else {
                // Framework returns aggregate data for the range. Discard all non-selected rows immediately.
                val stats = service.queryAndAggregateUsageStats(window.begin, window.end)?.get(row.pkg)
                UsageEvidenceLogic.foreground(window, stats?.totalTimeInForeground, stats?.firstTimeStamp,
                    stats?.lastTimeStamp, stats?.lastTimeUsed)
            }
        } catch (_: RuntimeException) { ForegroundEvidence(UsageEvidenceState.UNAVAILABLE) }
        currentCoroutineContext().ensureActive()
        if (!usageAllowed()) return@withContext status(UsageEvidenceState.DISABLED)
        val storage = try {
            val ai = pi.applicationInfo
            val manager = app.getSystemService(StorageStatsManager::class.java)
            val uuid = ai?.storageUuid
            if (manager == null || uuid == null) StorageEvidence(UsageEvidenceState.UNAVAILABLE)
            else {
                val stats = manager.queryStatsForPackage(uuid, row.pkg, Process.myUserHandle())
                UsageEvidenceLogic.storage(stats.appBytes, stats.dataBytes, stats.cacheBytes)
            }
        } catch (_: Exception) { StorageEvidence(UsageEvidenceState.UNAVAILABLE) }
        currentCoroutineContext().ensureActive()
        if (!usageAllowed()) return@withContext status(UsageEvidenceState.DISABLED)
        if (current(row) == null) return@withContext status(UsageEvidenceState.CHANGED)
        UsageStorageReport(row.pkg, window, usage, storage)
    }

    suspend fun domains(row: ManagedApp): DomainEvidence = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 31 || current(row) == null) return@withContext DomainEvidence(false)
        try {
            val service = app.getSystemService(DomainVerificationManager::class.java)
            val state = service?.getDomainVerificationUserState(row.pkg)
                ?: return@withContext DomainEvidence(false)
            if (state.packageName != row.pkg || current(row) == null) DomainEvidence(false)
            else LinkEvidenceLogic.domain(state.isLinkHandlingAllowed, state.hostToStateMap)
        } catch (_: Exception) { DomainEvidence(false) }
    }

    @Suppress("DEPRECATION")
    suspend fun matchWeb(row: ManagedApp, url: String): LinkQueryEvidence = withContext(Dispatchers.IO) {
        val safe = LinkEvidenceLogic.validWebUrl(url) ?: return@withContext LinkQueryEvidence(false)
        if (current(row) == null) return@withContext LinkQueryEvidence(false)
        try {
            // Resolve locally for this selected package only. Never start the Intent or contact the URL.
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe))
                .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(row.pkg)
            val flags = PackageManager.MATCH_DEFAULT_ONLY
            val resolved = if (Build.VERSION.SDK_INT >= 33)
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
            else pm.queryIntentActivities(intent, flags)
            val matches = resolved.mapNotNull {
                val info = it.activityInfo
                info?.takeIf { a -> a.packageName == row.pkg && a.exported && a.isEnabled() }?.let { a ->
                    LinkHandlerEvidence(a.name, a.permission)
                }
            }.distinctBy { it.name }.sortedBy { it.name }
            if (current(row) == null) LinkQueryEvidence(false)
            else LinkQueryEvidence(true, matches.take(100), matches.size > 100)
        } catch (_: Exception) { LinkQueryEvidence(false) }
    }
}
