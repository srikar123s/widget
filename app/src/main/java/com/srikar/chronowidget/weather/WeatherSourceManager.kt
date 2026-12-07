package com.srikar.chronowidget.weather

import android.content.Context
import android.util.Log

data class WeatherResolutionResult(
    val data: WeatherData,
    val isLiveFetchSuccess: Boolean
)

class WeatherSourceManager(
    private val context: Context,
    private val xiaomiProvider: XiaomiWeatherProvider = XiaomiWeatherProvider(context),
    private val openMeteoProvider: OpenMeteoWeatherProvider = OpenMeteoWeatherProvider(),
    private val cache: WeatherCache = WeatherCache(context)
) {

    companion object {
        private const val TAG = "WeatherSourceManager"
    }

    suspend fun resolveWeather(
        sourcePreference: String,
        latitude: Double,
        longitude: Double,
        cityName: String
    ): WeatherData {
        return resolveWeatherWithStatus(sourcePreference, latitude, longitude, cityName).data
    }

    suspend fun resolveWeatherWithStatus(
        sourcePreference: String,
        latitude: Double,
        longitude: Double,
        cityName: String
    ): WeatherResolutionResult {
        Log.d(TAG, "Resolving weather with preference: $sourcePreference, lat: $latitude, lon: $longitude, city: $cityName")

        when (sourcePreference.uppercase()) {
            "XIAOMI" -> {
                val xiaomiData = xiaomiProvider.queryWeatherData()
                if (xiaomiData != null) {
                    cache.saveWeather(xiaomiData)
                    return WeatherResolutionResult(xiaomiData, isLiveFetchSuccess = true)
                }
                Log.w(TAG, "Xiaomi provider requested but failed; trying cache")
                val cached = cache.getCachedWeather()?.copy(isStale = true) ?: cache.getDefaultFallbackWeather()
                return WeatherResolutionResult(cached, isLiveFetchSuccess = false)
            }

            "OPEN_METEO" -> {
                val openMeteoData = openMeteoProvider.fetchWeather(latitude, longitude, cityName)
                if (openMeteoData != null) {
                    cache.saveWeather(openMeteoData)
                    return WeatherResolutionResult(openMeteoData, isLiveFetchSuccess = true)
                }
                Log.w(TAG, "Open-Meteo requested but failed; trying cache")
                val cached = cache.getCachedWeather()?.copy(isStale = true) ?: cache.getDefaultFallbackWeather()
                return WeatherResolutionResult(cached, isLiveFetchSuccess = false)
            }

            else -> { // AUTO mode
                // 1. First priority: Check Xiaomi / OEM Weather Provider
                try {
                    val xiaomiData = xiaomiProvider.queryWeatherData()
                    if (xiaomiData != null && !xiaomiData.isStale) {
                        Log.i(TAG, "Successfully loaded fresh weather directly from Xiaomi Weather Provider")
                        cache.saveWeather(xiaomiData)
                        return WeatherResolutionResult(xiaomiData, isLiveFetchSuccess = true)
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "Xiaomi query error in AUTO mode: ${e.message}")
                }

                // 2. Second priority: Open-Meteo API fallback using exact device coordinates and detected city
                Log.d(TAG, "Xiaomi provider restricted or unavailable; requesting Open-Meteo API for $cityName")
                val openMeteoData = openMeteoProvider.fetchWeather(latitude, longitude, cityName)
                if (openMeteoData != null) {
                    Log.i(TAG, "Successfully loaded fresh weather from Open-Meteo API for $cityName")
                    cache.saveWeather(openMeteoData)
                    return WeatherResolutionResult(openMeteoData, isLiveFetchSuccess = true)
                }

                // 3. Third priority: Cached Weather (marked stale since live fetch failed)
                Log.w(TAG, "Network unavailable; falling back to cached weather")
                val cached = cache.getCachedWeather()?.copy(isStale = true) ?: cache.getDefaultFallbackWeather()
                return WeatherResolutionResult(cached, isLiveFetchSuccess = false)
            }
        }
    }

    fun isXiaomiAvailable(): Boolean = xiaomiProvider.isProviderAvailable()
}
