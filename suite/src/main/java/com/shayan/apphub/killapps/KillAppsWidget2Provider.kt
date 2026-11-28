package com.shayan.apphub.killapps

import android.app.PendingIntent
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.shayan.apphub.R

class KillAppsWidget2Provider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.killapps_widget2)
            val intent = Intent(context, CleanKillAppsActivity::class.java)
            val pending = PendingIntent.getActivity(
                context,
                id + 3000,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (android.os.Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
            )
            views.setOnClickPendingIntent(R.id.killapps_widget2_root, pending)
            views.setOnClickPendingIntent(R.id.killapps_widget2_open, pending)
            manager.updateAppWidget(id, views)
        }
    }
}