package com.srikar.chronowidget

import android.app.Application
import android.util.Log
import com.srikar.chronowidget.data.preferences.PreferencesManager
import com.srikar.chronowidget.weather.WeatherRepository
import com.srikar.chronowidget.weather.WeatherWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ChronoApplication : Application() {

    companion object {
        private const val TAG = "ChronoApplication"
    }

    private val appScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "Initializing ChronoWidget Application...")

        // Schedule periodic background weather updates using the user's saved refresh interval
        appScope.launch {
            try {
                val prefs = PreferencesManager(this@ChronoApplication).getPreferencesSnapshot()
                WeatherWorker.schedulePeriodicWork(
                    this@ChronoApplication,
                    prefs.weatherRefreshIntervalMinutes
                )
            } catch (e: Exception) {
                Log.e(TAG, "Could not initialize WorkManager: ${e.message}")
            }
        }

        // Pre-warm weather repository (triggers background fetch + widget update)
        WeatherRepository.getInstance(this)
    }
}
