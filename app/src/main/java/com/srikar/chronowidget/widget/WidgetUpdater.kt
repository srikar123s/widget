package com.srikar.chronowidget.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import com.srikar.chronowidget.R
import com.srikar.chronowidget.actions.CalendarLauncher
import com.srikar.chronowidget.actions.ClockLauncher
import com.srikar.chronowidget.actions.WeatherLauncher
import com.srikar.chronowidget.data.models.ColorPalettes
import com.srikar.chronowidget.data.models.WidgetPreferences
import com.srikar.chronowidget.data.preferences.PreferencesManager
import com.srikar.chronowidget.datetime.DateTimeUtils
import com.srikar.chronowidget.weather.WeatherCache
import com.srikar.chronowidget.weather.WeatherData
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object WidgetUpdater {

    private const val TAG = "WidgetUpdater"

    fun getWeatherIconRes(code: Int, isDay: Boolean = true): Int {
        if (!isDay) {
            when (code) {
                0 -> return R.drawable.ic_weather_night
                1, 2 -> return R.drawable.ic_weather_partly_cloudy_night
            }
        }
        return when (code) {
            0 -> R.drawable.ic_weather_sunny
            1, 2 -> R.drawable.ic_weather_partly_cloudy
            3 -> R.drawable.ic_weather_cloudy
            45, 48 -> R.drawable.ic_weather_fog
            51, 53, 55, 61, 63, 65, 66, 67, 80, 81, 82 -> R.drawable.ic_weather_rain
            71, 73, 75, 77, 85, 86 -> R.drawable.ic_weather_snow
            95, 96, 99 -> R.drawable.ic_weather_thunder
            else -> R.drawable.ic_weather_partly_cloudy
        }
    }

    suspend fun updateAllWidgets(context: Context) = withContext(Dispatchers.IO) {
        try {
            val prefsManager = PreferencesManager(context)
            val prefs = prefsManager.getPreferencesSnapshot()
            val weatherCache = WeatherCache(context)
            val weatherData = weatherCache.getCachedWeather() ?: weatherCache.getDefaultFallbackWeather()

            // 1. Update Native RemoteViews Widgets
            updateNativeWidgets(context, prefs, weatherData)

            // 2. Update Glance Widgets
            try {
                ChronoWidget().updateAll(context)
            } catch (ge: Throwable) {
                Log.d(TAG, "Glance update info: ${ge.message}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update widgets: ${e.message}", e)
        }
    }

    fun updateNativeWidgets(context: Context, prefs: WidgetPreferences, weather: WeatherData) {
        val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
        val componentName = ComponentName(context, ChronoNativeWidgetProvider::class.java)
        val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)

        if (appWidgetIds.isEmpty()) {
            return
        }

        for (appWidgetId in appWidgetIds) {
            val remoteViews = buildRemoteViews(context, prefs, weather)
            appWidgetManager.updateAppWidget(appWidgetId, remoteViews)
        }
    }

    fun buildRemoteViews(context: Context, prefs: WidgetPreferences, weather: WeatherData): RemoteViews {
        val isSplitLayout = prefs.widgetLayoutStyle.equals("SPLIT", ignoreCase = true)
        val layoutRes = if (isSplitLayout) {
            R.layout.widget_chrono_split_layout
        } else {
            R.layout.widget_chrono_layout
        }
        val views = RemoteViews(context.packageName, layoutRes)

        val isTransparentBg = prefs.backgroundOpacity <= 0.01f
        val isSystemLight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_NO
        val useDarkText = prefs.autoContrastMode && isTransparentBg && isSystemLight

        fun resolveElementColor(hex: String, fallback: Int, lightFallback: Int): Int {
            val base = if (useDarkText) lightFallback else parseColorSafe(hex, fallback)
            return applyTextOpacity(base, prefs.textOpacity)
        }

        // Parse granular independent element colors safely with auto-contrast & text opacity applied
        val timeDigitsColor = resolveElementColor(prefs.timeDigitsColorHex, Color.WHITE, Color.parseColor("#0F172A"))
        val amPmColor = resolveElementColor(prefs.amPmTextColorHex, Color.parseColor("#E2E8F0"), Color.parseColor("#334155"))
        val weekdayColor = resolveElementColor(prefs.weekdayTextColorHex, Color.WHITE, Color.parseColor("#0F172A"))
        val dateColor = resolveElementColor(prefs.dateTextColorHex, Color.WHITE, Color.parseColor("#0F172A"))
        val monthYearColor = resolveElementColor(prefs.monthYearTextColorHex, Color.parseColor("#E2E8F0"), Color.parseColor("#475569"))
        val tempColor = resolveElementColor(prefs.tempTextColorHex, Color.WHITE, Color.parseColor("#0F172A"))
        val conditionColor = resolveElementColor(prefs.conditionTextColorHex, Color.parseColor("#E2E8F0"), Color.parseColor("#334155"))
        val cityColor = resolveElementColor(prefs.cityTextColorHex, Color.parseColor("#E2E8F0"), Color.parseColor("#334155"))

        // --- 0. BACKGROUND, OPACITY & CORNER RADIUS ---
        if (isTransparentBg) {
            views.setViewVisibility(R.id.widget_bg_image, View.GONE)
            views.setInt(R.id.widget_root, "setBackgroundColor", Color.TRANSPARENT)
        } else {
            val baseColor = parseColorSafe(prefs.backgroundColorHex, Color.BLACK)
            val alpha = (prefs.backgroundOpacity * 255).toInt().coerceIn(0, 255)
            val effectiveColor = Color.argb(
                alpha,
                Color.red(baseColor),
                Color.green(baseColor),
                Color.blue(baseColor)
            )
            if (prefs.cornerRadiusDp > 0) {
                views.setInt(R.id.widget_root, "setBackgroundColor", Color.TRANSPARENT)
                views.setViewVisibility(R.id.widget_bg_image, View.VISIBLE)
                views.setImageViewBitmap(
                    R.id.widget_bg_image,
                    createRoundedRectBitmap(effectiveColor, prefs.cornerRadiusDp.coerceIn(0, 36))
                )
            } else {
                views.setViewVisibility(R.id.widget_bg_image, View.GONE)
                views.setInt(R.id.widget_root, "setBackgroundColor", effectiveColor)
            }
        }

        // --- 1. TIME SECTION ---
        if (!prefs.showTime) {
            views.setViewVisibility(R.id.widget_time_container, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_time_container, View.VISIBLE)

            // Digits pattern (e.g. "hh:mm" or "HH:mm")
            val digitsPattern = if (prefs.timeFormatOverride.isNotBlank()) {
                prefs.timeFormatOverride
            } else if (prefs.is24Hour) {
                if (prefs.showSeconds) "HH:mm:ss" else "HH:mm"
            } else {
                if (prefs.showSeconds) "hh:mm:ss" else "hh:mm"
            }

            views.setCharSequence(R.id.widget_time, "setFormat12Hour", digitsPattern)
            views.setCharSequence(R.id.widget_time, "setFormat24Hour", digitsPattern)
            views.setBoolean(R.id.widget_time, "setAllCaps", true)
            views.setTextColor(R.id.widget_time, timeDigitsColor)
            views.setTextViewTextSize(
                R.id.widget_time,
                TypedValue.COMPLEX_UNIT_SP,
                prefs.timeFontSizeSp.coerceIn(24, 64).toFloat()
            )

            // AM/PM TextClock (skip if custom timeFormatOverride already embeds 'a')
            val overrideIncludesAmPm = prefs.timeFormatOverride.isNotBlank() &&
                prefs.timeFormatOverride.contains('a')
            if (prefs.showAmPm && !prefs.is24Hour && !overrideIncludesAmPm) {
                views.setViewVisibility(R.id.widget_ampm, View.VISIBLE)
                views.setCharSequence(R.id.widget_ampm, "setFormat12Hour", "a")
                views.setCharSequence(R.id.widget_ampm, "setFormat24Hour", "")
                views.setBoolean(R.id.widget_ampm, "setAllCaps", true)
                views.setTextColor(R.id.widget_ampm, amPmColor)
                views.setTextViewTextSize(
                    R.id.widget_ampm,
                    TypedValue.COMPLEX_UNIT_SP,
                    prefs.amPmFontSizeSp.coerceIn(10, 30).toFloat()
                )
            } else {
                views.setViewVisibility(R.id.widget_ampm, View.GONE)
            }

            // Time Click Action (Opens Clock app)
            if (prefs.timeTapAction != "NONE") {
                val timePendingIntent = ClockLauncher.getPendingIntent(context)
                views.setOnClickPendingIntent(R.id.widget_time_container, timePendingIntent)
                views.setOnClickPendingIntent(R.id.widget_time, timePendingIntent)
                views.setOnClickPendingIntent(R.id.widget_ampm, timePendingIntent)
            }
        }

        // --- 2. DATE SECTION ---
        if (!prefs.showWeekday && !prefs.showDate && !prefs.showMonth && !prefs.showYear) {
            views.setViewVisibility(R.id.widget_date_container, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_date_container, View.VISIBLE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutMargin(
                    R.id.widget_date_container,
                    RemoteViews.MARGIN_TOP,
                    prefs.timeToDateSpacingDp.coerceIn(4, 24).toFloat(),
                    TypedValue.COMPLEX_UNIT_DIP
                )
            }

            val useSingleDateFormat = prefs.customDateFormat.isNotBlank() ||
                (prefs.dateFormatPreset != "EEEE, dd MMMM yyyy" &&
                    prefs.showWeekday && prefs.showDate && prefs.showMonth && prefs.showYear)

            if (useSingleDateFormat) {
                views.setViewVisibility(R.id.widget_date_weekday, View.GONE)
                views.setViewVisibility(R.id.widget_date_day, View.GONE)
                views.setViewVisibility(R.id.widget_date_month_year, View.GONE)
                views.setViewVisibility(R.id.widget_date, View.VISIBLE)
                views.setTextViewText(R.id.widget_date, styleText(DateTimeUtils.getFormattedDate(prefs), prefs))
                views.setTextColor(R.id.widget_date, dateColor)
                views.setTextViewTextSize(
                    R.id.widget_date,
                    TypedValue.COMPLEX_UNIT_SP,
                    prefs.dateFontSizeSp.coerceIn(10, 28).toFloat()
                )
            } else {
                views.setViewVisibility(R.id.widget_date, View.GONE)

                // Weekday
                if (prefs.showWeekday) {
                    views.setViewVisibility(R.id.widget_date_weekday, View.VISIBLE)
                    views.setTextViewText(R.id.widget_date_weekday, styleText(DateTimeUtils.getWeekday(), prefs))
                    views.setTextColor(R.id.widget_date_weekday, weekdayColor)
                    views.setTextViewTextSize(
                        R.id.widget_date_weekday,
                        TypedValue.COMPLEX_UNIT_SP,
                        prefs.dateFontSizeSp.coerceIn(10, 28).toFloat()
                    )
                } else {
                    views.setViewVisibility(R.id.widget_date_weekday, View.GONE)
                }

                // Day
                if (prefs.showDate) {
                    views.setViewVisibility(R.id.widget_date_day, View.VISIBLE)
                    views.setTextViewText(R.id.widget_date_day, styleText(DateTimeUtils.getDay(), prefs))
                    views.setTextColor(R.id.widget_date_day, dateColor)
                    views.setTextViewTextSize(
                        R.id.widget_date_day,
                        TypedValue.COMPLEX_UNIT_SP,
                        prefs.dateFontSizeSp.coerceIn(10, 28).toFloat()
                    )
                } else {
                    views.setViewVisibility(R.id.widget_date_day, View.GONE)
                }

                // Month & Year
                if (prefs.showMonth || prefs.showYear) {
                    views.setViewVisibility(R.id.widget_date_month_year, View.VISIBLE)
                    views.setTextViewText(
                        R.id.widget_date_month_year,
                        styleText(DateTimeUtils.getMonthAndYear(prefs.showMonth, prefs.showYear), prefs)
                    )
                    views.setTextColor(R.id.widget_date_month_year, monthYearColor)
                    views.setTextViewTextSize(
                        R.id.widget_date_month_year,
                        TypedValue.COMPLEX_UNIT_SP,
                        prefs.dateFontSizeSp.coerceIn(10, 28).toFloat()
                    )
                } else {
                    views.setViewVisibility(R.id.widget_date_month_year, View.GONE)
                }
            }

            // Date Click Action (Opens Calendar app)
            if (prefs.dateTapAction != "NONE") {
                val datePendingIntent = CalendarLauncher.getPendingIntent(context)
                views.setOnClickPendingIntent(R.id.widget_date_container, datePendingIntent)
                views.setOnClickPendingIntent(R.id.widget_date_weekday, datePendingIntent)
                views.setOnClickPendingIntent(R.id.widget_date_day, datePendingIntent)
                views.setOnClickPendingIntent(R.id.widget_date_month_year, datePendingIntent)
                views.setOnClickPendingIntent(R.id.widget_date, datePendingIntent)
            }
        }

        // --- 3. WEATHER SECTION ---
        if (!prefs.showWeather) {
            views.setViewVisibility(R.id.widget_weather_container, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_weather_container, View.VISIBLE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutMargin(
                    R.id.widget_weather_container,
                    RemoteViews.MARGIN_TOP,
                    prefs.dateToWeatherSpacingDp.coerceIn(4, 24).toFloat(),
                    TypedValue.COMPLEX_UNIT_DIP
                )
            }

            // Weather Icon
            if (prefs.showIcon) {
                views.setViewVisibility(R.id.widget_weather_icon, View.VISIBLE)
                val effectiveIsDay = if (prefs.useDayNightIcons) weather.isDay else true
                views.setImageViewResource(R.id.widget_weather_icon, getWeatherIconRes(weather.weatherCode, effectiveIsDay))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val iconSize = prefs.weatherIconSizeDp.coerceIn(16, 36).toFloat()
                    views.setViewLayoutWidth(R.id.widget_weather_icon, iconSize, TypedValue.COMPLEX_UNIT_DIP)
                    views.setViewLayoutHeight(R.id.widget_weather_icon, iconSize, TypedValue.COMPLEX_UNIT_DIP)
                }
                if (prefs.weatherIconColorHex.isNotBlank() && ColorPalettes.isValidHex(prefs.weatherIconColorHex)) {
                    val tint = applyTextOpacity(parseColorSafe(prefs.weatherIconColorHex, Color.WHITE), prefs.textOpacity)
                    views.setInt(R.id.widget_weather_icon, "setColorFilter", tint)
                }
            } else {
                views.setViewVisibility(R.id.widget_weather_icon, View.GONE)
            }

            // Temperature
            if (prefs.showTemperature) {
                views.setViewVisibility(R.id.widget_weather_temp, View.VISIBLE)
                views.setTextViewText(R.id.widget_weather_temp, styleText(weather.getFormattedTemperature(prefs.isCelsius), prefs))
                views.setTextColor(R.id.widget_weather_temp, tempColor)
                views.setTextViewTextSize(
                    R.id.widget_weather_temp,
                    TypedValue.COMPLEX_UNIT_SP,
                    prefs.tempFontSizeSp.coerceIn(10, 28).toFloat()
                )
            } else {
                views.setViewVisibility(R.id.widget_weather_temp, View.GONE)
            }

            // Weather Condition
            if (prefs.showCondition) {
                views.setViewVisibility(R.id.widget_weather_condition, View.VISIBLE)
                views.setTextViewText(R.id.widget_weather_condition, styleText(weather.condition, prefs))
                views.setTextColor(R.id.widget_weather_condition, conditionColor)
                views.setTextViewTextSize(
                    R.id.widget_weather_condition,
                    TypedValue.COMPLEX_UNIT_SP,
                    prefs.conditionFontSizeSp.coerceIn(9, 24).toFloat()
                )
            } else {
                views.setViewVisibility(R.id.widget_weather_condition, View.GONE)
            }

            // Current Detected City Name
            if (prefs.showLocation && weather.locationName.isNotBlank()) {
                views.setViewVisibility(R.id.widget_weather_city, View.VISIBLE)
                val cityPrefix = if (isSplitLayout) "" else "• "
                views.setTextViewText(R.id.widget_weather_city, styleText("$cityPrefix${weather.locationName}", prefs))
                views.setTextColor(R.id.widget_weather_city, cityColor)
                views.setTextViewTextSize(
                    R.id.widget_weather_city,
                    TypedValue.COMPLEX_UNIT_SP,
                    prefs.cityFontSizeSp.coerceIn(9, 22).toFloat()
                )
            } else {
                views.setViewVisibility(R.id.widget_weather_city, View.GONE)
            }

            // Humidity is rendered in widget_extras_row below the main weather line
            views.setViewVisibility(R.id.widget_weather_extra, View.GONE)

            // Weather Click Action (Opens Xiaomi Weather or ChronoWidget Weather Details)
            if (prefs.weatherTapAction != "NONE") {
                val weatherPendingIntent = WeatherLauncher.getPendingIntent(context, prefs.weatherTapAction)
                views.setOnClickPendingIntent(R.id.widget_weather_container, weatherPendingIntent)
                views.setOnClickPendingIntent(R.id.widget_weather_icon, weatherPendingIntent)
                views.setOnClickPendingIntent(R.id.widget_weather_temp, weatherPendingIntent)
                views.setOnClickPendingIntent(R.id.widget_weather_condition, weatherPendingIntent)
                views.setOnClickPendingIntent(R.id.widget_weather_city, weatherPendingIntent)
                views.setOnClickPendingIntent(R.id.widget_weather_extra, weatherPendingIntent)
            }
        }

        // --- 3b. GLANCEABLE EXTRAS & WORLD CLOCK ---
        val extrasText = WidgetExtrasHelper.buildExtrasLine(context, prefs, weather)
        if (extrasText.isNotBlank()) {
            views.setViewVisibility(R.id.widget_extras_row, View.VISIBLE)
            views.setTextViewText(R.id.widget_extras_row, styleText(extrasText, prefs))
            views.setTextColor(R.id.widget_extras_row, conditionColor)
        } else {
            views.setViewVisibility(R.id.widget_extras_row, View.GONE)
        }

        if (prefs.showSecondTimezone && prefs.secondTimezoneId.isNotBlank()) {
            views.setViewVisibility(R.id.widget_second_tz_container, View.VISIBLE)
            val label = prefs.secondTimezoneLabel.ifBlank { prefs.secondTimezoneId }
            views.setTextViewText(R.id.widget_second_tz_label, "$label ")
            views.setTextColor(R.id.widget_second_tz_label, cityColor)
            views.setString(R.id.widget_second_tz_clock, "setTimeZone", prefs.secondTimezoneId)
            val secondPattern = if (prefs.is24Hour) "HH:mm" else "hh:mm a"
            views.setCharSequence(R.id.widget_second_tz_clock, "setFormat12Hour", secondPattern)
            views.setCharSequence(R.id.widget_second_tz_clock, "setFormat24Hour", secondPattern)
            views.setTextColor(R.id.widget_second_tz_clock, cityColor)
        } else {
            views.setViewVisibility(R.id.widget_second_tz_container, View.GONE)
        }

        // --- 4. ALIGNMENT & PADDING ---
        val hGravity = when (prefs.horizontalAlignment.uppercase()) {
            "LEFT" -> Gravity.START
            "RIGHT" -> Gravity.END
            else -> Gravity.CENTER_HORIZONTAL
        }
        val vGravity = when (prefs.verticalAlignment.uppercase()) {
            "TOP" -> Gravity.TOP
            "BOTTOM" -> Gravity.BOTTOM
            else -> Gravity.CENTER_VERTICAL
        }
        if (isSplitLayout) {
            views.setInt(R.id.widget_root, "setGravity", vGravity)
        } else {
            views.setInt(R.id.widget_root, "setGravity", hGravity or vGravity)
        }

        val padPx = (prefs.paddingDp.coerceIn(0, 24) * context.resources.displayMetrics.density).toInt()
        views.setViewPadding(R.id.widget_root, padPx, padPx, padPx, padPx)

        return views
    }

    private fun parseColorSafe(hex: String, fallback: Int): Int {
        return ColorPalettes.parseColorSafe(hex, fallback)
    }

    private fun applyTextOpacity(color: Int, textOpacity: Float): Int {
        val clamped = textOpacity.coerceIn(0.1f, 1.0f)
        val alpha = (Color.alpha(color) * clamped).toInt().coerceIn(0, 255)
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun styleText(text: String, prefs: WidgetPreferences): CharSequence {
        if (text.isEmpty()) return text
        val isBold = prefs.fontWeightName.equals("BOLD", ignoreCase = true) ||
            prefs.fontWeightName.equals("SEMIBOLD", ignoreCase = true)
        val style = when {
            isBold && prefs.isItalic -> Typeface.BOLD_ITALIC
            isBold -> Typeface.BOLD
            prefs.isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        if (style == Typeface.NORMAL) return text
        return SpannableString(text).apply {
            setSpan(StyleSpan(style), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun createRoundedRectBitmap(color: Int, radiusDp: Int): Bitmap {
        val width = 400
        val height = 200
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        val radiusPx = (radiusDp.coerceIn(0, 36) * 2.2f).coerceAtMost(height / 2f)
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), radiusPx, radiusPx, paint)
        return bitmap
    }
}
