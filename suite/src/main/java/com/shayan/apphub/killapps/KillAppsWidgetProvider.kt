package com.shayan.apphub.killapps

import android.app.PendingIntent
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.shayan.apphub.R

class KillAppsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.killapps_widget)
            val launch = Intent(context, CleanKillAppsActivity::class.java).apply {
                putExtra(CleanKillAppsActivity.EXTRA_WIDGET_CLOSE_ALL, true)
            }
            val pending = PendingIntent.getActivity(
                context,
                id,
                launch,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (android.os.Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
            )
            views.setOnClickPendingIntent(R.id.killapps_widget_root, pending)
            views.setOnClickPendingIntent(R.id.killapps_widget_open, pending)
            manager.updateAppWidget(id, views)
        }
    }
}