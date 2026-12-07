package com.srikar.chronowidget.widget

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.srikar.chronowidget.data.models.WidgetPreferences
import com.srikar.chronowidget.datetime.DateTimeUtils
import com.srikar.chronowidget.weather.WeatherData
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

data class TimezonePreset(
    val zoneId: String,
    val shortLabel: String,
    val displayName: String
)

object WidgetExtrasHelper {

    val COMMON_TIMEZONES = listOf(
        TimezonePreset("UTC", "UTC", "UTC (Universal)"),
        TimezonePreset("America/New_York", "NYC", "New York"),
        TimezonePreset("America/Los_Angeles", "LAX", "Los Angeles"),
        TimezonePreset("Europe/London", "LON", "London"),
        TimezonePreset("Europe/Paris", "PAR", "Paris"),
        TimezonePreset("Asia/Dubai", "DXB", "Dubai"),
        TimezonePreset("Asia/Kolkata", "IST", "India (IST)"),
        TimezonePreset("Asia/Singapore", "SGP", "Singapore"),
        TimezonePreset("Asia/Tokyo", "TYO", "Tokyo"),
        TimezonePreset("Australia/Sydney", "SYD", "Sydney")
    )

    fun getNextAlarmText(context: Context, is24Hour: Boolean): String? {
        return try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return null
            val nextAlarm = alarmManager.nextAlarmClock ?: return null
            val triggerTime = nextAlarm.triggerTime
            if (triggerTime <= 0L) return null
            val pattern = if (is24Hour) "EEE HH:mm" else "EEE hh:mm a"
            val formatted = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(triggerTime))
            "⏰ ${DateTimeUtils.uppercaseAmPm(formatted)}"
        } catch (_: Exception) {
            null
        }
    }

    fun getBatteryText(context: Context): String? {
        return try {
            val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val pctFromManager = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

            val statusIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val pct = if (pctFromManager in 0..100) {
                pctFromManager
            } else if (statusIntent != null) {
                val level = statusIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = statusIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (level >= 0 && scale > 0) (level * 100) / scale else -1
            } else {
                -1
            }

            if (pct !in 0..100) return null

            val status = statusIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL ||
                (batteryManager?.isCharging == true)

            if (isCharging) "⚡ $pct%" else "🔋 $pct%"
        } catch (_: Exception) {
            null
        }
    }

    fun getFormattedSecondTimezone(zoneId: String, is24Hour: Boolean): String {
        return try {
            val zoned = ZonedDateTime.now(ZoneId.of(zoneId))
            val pattern = if (is24Hour) "HH:mm" else "hh:mm a"
            val formatted = zoned.format(DateTimeFormatter.ofPattern(pattern, Locale.US))
            DateTimeUtils.uppercaseAmPm(formatted)
        } catch (_: Exception) {
            ""
        }
    }

    fun buildExtrasLine(
        context: Context?,
        prefs: WidgetPreferences,
        weather: WeatherData
    ): String {
        val parts = mutableListOf<String>()

        if (prefs.showHighLow) {
            val hl = weather.getFormattedHighLow(prefs.isCelsius)
            if (hl.isNotBlank()) parts.add(hl)
        }

        if (prefs.showRainChance && weather.precipitationProbability != null) {
            parts.add("💧 ${weather.precipitationProbability}%")
        }

        if (prefs.showFeelsLike) {
            parts.add(weather.getFormattedFeelsLike(prefs.isCelsius))
        }

        if (prefs.showHumidity && weather.relativeHumidity > 0) {
            parts.add("RH ${weather.relativeHumidity}%")
        }

        if (prefs.showWindSpeed) {
            val wind = weather.getFormattedWindSpeed()
            if (wind.isNotBlank()) parts.add(wind)
        }

        if (prefs.showAqi && weather.airQualityIndex != null) {
            parts.add("AQI ${weather.airQualityIndex}")
        }

        if (prefs.showNextAlarm && context != null) {
            getNextAlarmText(context, prefs.is24Hour)?.let { parts.add(it) }
        }

        if (prefs.showBattery && context != null) {
            getBatteryText(context)?.let { parts.add(it) }
        }

        return parts.joinToString(" • ")
    }
}
