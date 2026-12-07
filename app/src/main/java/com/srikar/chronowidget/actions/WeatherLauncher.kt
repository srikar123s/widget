package com.srikar.chronowidget.actions

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.srikar.chronowidget.MainActivity
import com.srikar.chronowidget.widget.ChronoNativeWidgetProvider

object WeatherLauncher {

    const val EXTRA_DESTINATION = "extra_destination"
    const val DESTINATION_WEATHER_DETAILS = "destination_weather_details"

    fun getLaunchIntent(context: Context, preference: String = "XIAOMI_OR_SYSTEM"): Intent {
        val packageManager = context.packageManager

        if (preference == "DETAILS") {
            return Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_DESTINATION, DESTINATION_WEATHER_DETAILS)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }

        if (preference == "DASHBOARD") {
            return Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }

        // 1. Xiaomi Weather app (MIUI / HyperOS) and other common weather packages
        val weatherPackages = listOf(
            "com.miui.weather2",
            "com.xiaomi.weather",
            "com.google.android.apps.weather",
            "com.sec.android.daemonapp" // Samsung Weather
        )
        for (pkg in weatherPackages) {
            val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                return launchIntent
            }
        }

        // 3. Fallback to ChronoWidget Weather Details
        return Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_DESTINATION, DESTINATION_WEATHER_DETAILS)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
    }

    fun getPendingIntent(context: Context, preference: String = "XIAOMI_OR_SYSTEM", requestCode: Int = 103): PendingIntent {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        if (preference == "REFRESH") {
            val refreshIntent = Intent(context, ChronoNativeWidgetProvider::class.java).apply {
                action = ChronoNativeWidgetProvider.ACTION_REFRESH_WEATHER
            }
            return PendingIntent.getBroadcast(context, requestCode, refreshIntent, flags)
        }
        val intent = getLaunchIntent(context, preference)
        return PendingIntent.getActivity(context, requestCode, intent, flags)
    }
}
