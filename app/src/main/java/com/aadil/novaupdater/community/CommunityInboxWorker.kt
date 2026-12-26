package com.aadil.novaupdater.community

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
import java.util.concurrent.TimeUnit

/**
 * Checks your Communities inbox every 30 minutes and shows a notification for replies, follows and
 * new posts in communities where you turned the bell on. (Instant push would need Firebase Cloud
 * Messaging; this works without any extra account.)
 */
class CommunityInboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        Supa.init(applicationContext)
        if (!Supa.configured || Supa.session == null) return Result.success()
        if (!enabled(applicationContext)) return Result.success()
        return try {
            val prefs = applicationContext.getSharedPreferences("community_prefs", 0)
            val lastSeen = prefs.getLong("last_notified_id", 0)
            val fresh = CommunityRepo.notices(20).filter { !it.read && it.id > lastSeen }
            if (fresh.isNotEmpty()) {
                show(applicationContext, fresh)
                prefs.edit().putLong("last_notified_id", fresh.maxOf { it.id }).apply()
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val NAME = "community_inbox"
        private const val CHANNEL = "community"

        fun enabled(context: Context) = context.getSharedPreferences("community_prefs", 0).getBoolean("notify", true)

        fun setEnabled(context: Context, on: Boolean) {
            context.getSharedPreferences("community_prefs", 0).edit().putBoolean("notify", on).apply()
            if (on) schedule(context) else cancel(context)
        }

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<CommunityInboxWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }

        private fun show(context: Context, items: List<Notice>) {
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Communities", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(
                context, 7, Intent(context, MainActivity::class.java).putExtra("open", "community_inbox"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val title = if (items.size == 1) "Communities" else "${items.size} new in Communities"
            val style = NotificationCompat.InboxStyle()
            items.take(5).forEach { style.addLine(it.text) }
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(title)
                .setContentText(items.first().text)
                .setStyle(style)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(2001, n) }
        }
    }
}
