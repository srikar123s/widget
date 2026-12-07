package com.srikar.screenlock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.srikar.screenlock.R

/**
 * Dedicated 1×1 Screen Lock Widget Provider for the standalone Screen Lock app.
 * Displays a centered grey lock symbol on a transparent background.
 * Dispatches taps securely via PendingIntent targeting the non-exported [ScreenLockActionReceiver].
 */
class ScreenLockWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_LOCK_SCREEN = "com.srikar.screenlock.ACTION_LOCK_SCREEN"
        const val ACTION_APPWIDGET_UPDATE = AppWidgetManager.ACTION_APPWIDGET_UPDATE

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
            val componentName = ComponentName(context, ScreenLockWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            if (appWidgetIds.isEmpty()) return

            for (appWidgetId in appWidgetIds) {
                updateAppWidget(context, appWidgetManager, appWidgetId)
            }
        }

        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_screen_lock)

            // Target non-exported ScreenLockActionReceiver so third-party apps cannot spoof ACTION_LOCK_SCREEN
            val lockIntent = Intent(context, ScreenLockActionReceiver::class.java).apply {
                action = ACTION_LOCK_SCREEN
            }

            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }

            val pendingIntent = PendingIntent.getBroadcast(
                context,
                201,
                lockIntent,
                flags
            )

            views.setOnClickPendingIntent(R.id.widget_screen_lock_root, pendingIntent)
            views.setOnClickPendingIntent(R.id.widget_screen_lock_icon, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }
}
