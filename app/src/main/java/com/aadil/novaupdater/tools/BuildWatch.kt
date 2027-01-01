package com.aadil.novaupdater.tools

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aadil.novaupdater.MainActivity
import com.aadil.novaupdater.core.DeviceInfoReader
import com.aadil.novaupdater.core.WatchStep
import com.aadil.novaupdater.data.Repository
import java.util.concurrent.TimeUnit

/** Keep pending alerts eligible on the next check when Android blocks delivery. */
internal fun WatchStep.afterDelivery(delivered: Boolean?): Set<String>? =
    remember.takeIf { alertBuild == null || delivered == true }

/**
 * Tracker alerts: every 30 minutes, reads the public build tracker (MobileOS Updates) for this phone and tells you
 * when a newer build appears for your branch. It never contacts Xiaomi's servers or guesses links.
 */
class BuildWatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        runCatching { BatteryLog.record(applicationContext) }
        val d = DeviceInfoReader.read()
        val st = runCatching { Repository(applicationContext).checkFirmware(d.firmwareCodename, d.romBuild, force = true) }
            .getOrElse { return Result.retry() }
        if (!st.evidenceComplete) return Result.success()
        val prefs = applicationContext.getSharedPreferences("build_watch", Context.MODE_PRIVATE)
        val newest = st.builds.filter { it.isStable }.map { it.raw }.toSet()
        val seen = prefs.getStringSet("seen", null)?.toSet()
        val step = com.aadil.novaupdater.core.FirmwareRules.watchStep(
            seen, newest, st.latestForMyBranch?.raw, st.updateAvailable, fresh = true,
        )
        if (isStopped) return Result.success()
        val delivered = step.alertBuild?.let { notify(applicationContext, "New build for your phone: $it") }
        step.afterDelivery(delivered)?.let { prefs.edit().putStringSet("seen", it).apply() }
        return Result.success()
    }

    companion object {
        private const val NAME = "build_watch"
        internal const val CHANNEL = "builds"

        fun enable(context: Context) {
            val req = PeriodicWorkRequestBuilder<BuildWatchWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun disable(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }

        fun enabled(context: Context): Boolean {
            val nm = context.getSystemService(NotificationManager::class.java)
            return RegionHistory.mayPost(
                Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED,
                nm.areNotificationsEnabled(),
                nm.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE,
            )
        }

        fun notify(context: Context, text: String, url: String? = null, notificationId: Int = 1001): Boolean {
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return false
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Tracker alerts", NotificationManager.IMPORTANCE_DEFAULT))
            val target = if (url != null) Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
            else Intent(context, MainActivity::class.java)
            val open = PendingIntent.getActivity(context, 0, target, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("XyperOTA")
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            if (!enabled(context)) return false
            return runCatching { NotificationManagerCompat.from(context).notify(notificationId, n) }.isSuccess
        }
    }
}
