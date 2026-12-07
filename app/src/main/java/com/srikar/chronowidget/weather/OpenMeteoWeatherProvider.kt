package com.srikar.chronowidget.weather

import android.util.Log
import com.srikar.chronowidget.location.CityPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class OpenMeteoWeatherProvider {

    companion object {
        private const val TAG = "OpenMeteoProvider"
        private const val BASE_URL = "https://api.open-meteo.com/v1/forecast"
        private const val AQI_URL = "https://air-quality-api.open-meteo.com/v1/air-quality"
        private const val GEOCODING_URL = "https://geocoding-api.open-meteo.com/v1/search"
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun fetchWeather(latitude: Double, longitude: Double, cityName: String = "Current Location"): WeatherData? = withContext(Dispatchers.IO) {
        coroutineScope {
            val aqiDeferred = async { fetchAirQualityIndex(latitude, longitude) }
            val url = "$BASE_URL?latitude=$latitude&longitude=$longitude" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&forecast_days=1&timezone=auto&temperature_unit=celsius&wind_speed_unit=kmh"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "ChronoWidget-Android/1.0")
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.e(TAG, "Open-Meteo request failed with code: ${response.code}")
                        return@coroutineScope null
                    }

                    val body = response.body?.string() ?: return@coroutineScope null
                    val rootJson = JSONObject(body)
                    val current = rootJson.getJSONObject("current")

                    val temp = current.getDouble("temperature_2m")
                    val apparentTemp = current.optDouble("apparent_temperature", temp)
                    val humidity = current.optInt("relative_humidity_2m", 0)
                    val isDay = current.optInt("is_day", 1) == 1
                    val weatherCode = current.optInt("weather_code", 0)
                    val windSpeed = current.optDouble("wind_speed_10m", 0.0)

                    val daily = rootJson.optJSONObject("daily")
                    val tempMax = daily?.optJSONArray("temperature_2m_max")?.let { arr ->
                        if (arr.length() > 0 && !arr.isNull(0)) arr.getDouble(0) else null
                    }
                    val tempMin = daily?.optJSONArray("temperature_2m_min")?.let { arr ->
                        if (arr.length() > 0 && !arr.isNull(0)) arr.getDouble(0) else null
                    }
                    val rainChance = daily?.optJSONArray("precipitation_probability_max")?.let { arr ->
                        if (arr.length() > 0 && !arr.isNull(0)) arr.getInt(0) else null
                    }

                    val condition = mapWmoCodeToCondition(weatherCode)
                    val aqi = aqiDeferred.await()

                    WeatherData(
                        temperatureCelsius = temp,
                        condition = condition,
                        weatherCode = weatherCode,
                        relativeHumidity = humidity,
                        apparentTemperatureCelsius = apparentTemp,
                        windSpeedKmh = windSpeed,
                        locationName = cityName,
                        timestampMillis = System.currentTimeMillis(),
                        source = WeatherSource.OPEN_METEO,
                        isStale = false,
                        isDay = isDay,
                        tempMaxCelsius = tempMax,
                        tempMinCelsius = tempMin,
                        precipitationProbability = rainChance,
                        airQualityIndex = aqi
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Network exception fetching Open-Meteo weather: ${e.message}")
                null
            }
        }
    }

    suspend fun fetchAirQualityIndex(latitude: Double, longitude: Double): Int? = withContext(Dispatchers.IO) {
        val url = "$AQI_URL?latitude=$latitude&longitude=$longitude&current=us_aqi"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "ChronoWidget-Android/1.0")
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body?.string() ?: return@withContext null
                val current = JSONObject(body).optJSONObject("current") ?: return@withContext null
                if (current.isNull("us_aqi")) null else current.optInt("us_aqi", -1).takeIf { it >= 0 }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Could not fetch AQI: ${e.message}")
            null
        }
    }

    suspend fun searchCities(query: String): List<CityPreset> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val url = "$GEOCODING_URL?name=$encoded&count=8&language=en&format=json"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "ChronoWidget-Android/1.0")
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val body = response.body?.string() ?: return@withContext emptyList()
                val json = JSONObject(body)
                val results = json.optJSONArray("results") ?: return@withContext emptyList()
                val list = mutableListOf<CityPreset>()
                for (i in 0 until results.length()) {
                    val item = results.getJSONObject(i)
                    val name = item.optString("name", "").trim()
                    val admin1 = item.optString("admin1", "").trim()
                    val country = item.optString("country", "").trim()
                    val lat = item.optDouble("latitude", Double.NaN)
                    val lon = item.optDouble("longitude", Double.NaN)
                    if (name.isNotBlank() && !lat.isNaN() && !lon.isNaN()) {
                        val regionLabel = listOf(admin1, country).filter { it.isNotBlank() }.joinToString(", ")
                        list.add(CityPreset(name, regionLabel, lat, lon))
                    }
                }
                list
            }
        } catch (e: Exception) {
            Log.e(TAG, "City search failed: ${e.message}")
            emptyList()
        }
    }

    fun mapWmoCodeToCondition(code: Int): String {
        return when (code) {
            0 -> "Clear Sky"
            1 -> "Mainly Clear"
            2 -> "Partly Cloudy"
            3 -> "Overcast"
            45, 48 -> "Fog"
            51, 53, 55 -> "Drizzle"
            61, 63, 65 -> "Rain"
            66, 67 -> "Freezing Rain"
            71, 73, 75, 77 -> "Snow"
            80, 81, 82 -> "Rain Showers"
            85, 86 -> "Snow Showers"
            95, 96, 99 -> "Thunderstorm"
            else -> "Partly Cloudy"
        }
    }
}
