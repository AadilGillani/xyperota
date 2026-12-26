package com.aadil.novaupdater.tools

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.aadil.novaupdater.MainActivity
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.DeviceInfoReader
import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit

/** Home screen widget: build, update status, security patch age and end-of-support countdown. */
class StatusWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, views(context)) }
    }

    companion object {
        private fun prefs(c: Context) = c.getSharedPreferences("widget", Context.MODE_PRIVATE)

        /** Called by the app when it learns something new, such as the EOL date or an update. */
        fun save(context: Context, eol: String? = null, update: String? = null) {
            prefs(context).edit().apply {
                eol?.let { putString("eol", it) }
                update?.let { putString("update", it) }
            }.apply()
            refresh(context)
        }

        fun refresh(context: Context) {
            val m = AppWidgetManager.getInstance(context)
            val ids = m.getAppWidgetIds(ComponentName(context, StatusWidget::class.java))
            if (ids.isNotEmpty()) ids.forEach { m.updateAppWidget(it, views(context)) }
        }

        private fun views(context: Context): RemoteViews {
            val d = runCatching { DeviceInfoReader.read() }.getOrNull()
            val v = RemoteViews(context.packageName, R.layout.widget_status)
            v.setTextViewText(R.id.w_build, d?.romBuild?.raw?.ifEmpty { d.osLabel } ?: "Turbo Enhancer")
            v.setTextViewText(R.id.w_update, prefs(context).getString("update", null) ?: "Open the app to check for updates")
            val patch = Build.VERSION.SECURITY_PATCH
            val months = runCatching { ChronoUnit.MONTHS.between(LocalDate.parse(patch), LocalDate.now()) }.getOrNull()
            v.setTextViewText(R.id.w_patch, "Security patch $patch" + (months?.let { " · $it mo old" } ?: ""))
            val eol = prefs(context).getString("eol", null)
            val left = runCatching {
                val p = Period.between(LocalDate.now(), LocalDate.parse(eol))
                if (p.isNegative) "Support ended" else "Updates until ${eol!!.take(4)} · ${p.years}y ${p.months}m left"
            }.getOrNull()
            v.setTextViewText(R.id.w_eol, left ?: "Support date: open Device check")
            val pi = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.widget_root, pi)
            return v
        }
    }
}
