package com.srikar.chronowidget.weather

enum class WeatherSource(val displayName: String) {
    AUTO("Auto (Xiaomi / Open-Meteo)"),
    XIAOMI("Xiaomi Weather Provider"),
    OPEN_METEO("Open-Meteo API"),
    CACHED("Cached Weather")
}

data class WeatherData(
    val temperatureCelsius: Double,
    val condition: String,
    val weatherCode: Int,
    val relativeHumidity: Int = 0,
    val apparentTemperatureCelsius: Double = temperatureCelsius,
    val windSpeedKmh: Double = 0.0,
    val locationName: String = "Current Location",
    val timestampMillis: Long = System.currentTimeMillis(),
    val source: WeatherSource = WeatherSource.AUTO,
    val isStale: Boolean = false,
    val isDay: Boolean = true,
    val tempMaxCelsius: Double? = null,
    val tempMinCelsius: Double? = null,
    val precipitationProbability: Int? = null,
    val airQualityIndex: Int? = null
) {
    fun getFormattedTemperature(isCelsius: Boolean): String {
        return formatTempValue(temperatureCelsius, isCelsius)
    }

    fun getFormattedHumidity(): String {
        return if (relativeHumidity > 0) "$relativeHumidity%" else ""
    }

    fun getFormattedHighLow(isCelsius: Boolean): String {
        val hi = tempMaxCelsius ?: return ""
        val lo = tempMinCelsius ?: return ""
        return "H:${formatTempShort(hi, isCelsius)} L:${formatTempShort(lo, isCelsius)}"
    }

    fun getFormattedFeelsLike(isCelsius: Boolean): String {
        return "Feels ${formatTempValue(apparentTemperatureCelsius, isCelsius)}"
    }

    fun getFormattedWindSpeed(): String {
        return if (windSpeedKmh > 0.0) "${Math.round(windSpeedKmh)} km/h" else ""
    }

    fun getFormattedAqi(): String {
        val aqi = airQualityIndex ?: return ""
        return "AQI $aqi"
    }

    fun getAqiCategory(): String {
        val aqi = airQualityIndex ?: return "N/A"
        return when {
            aqi <= 50 -> "Good"
            aqi <= 100 -> "Moderate"
            aqi <= 150 -> "Sensitive"
            aqi <= 200 -> "Unhealthy"
            aqi <= 300 -> "Very Unhealthy"
            else -> "Hazardous"
        }
    }

    private fun formatTempValue(celsius: Double, isCelsius: Boolean): String {
        return if (isCelsius) {
            "${Math.round(celsius)}°C"
        } else {
            val fahrenheit = (celsius * 9.0 / 5.0) + 32.0
            "${Math.round(fahrenheit)}°F"
        }
    }

    private fun formatTempShort(celsius: Double, isCelsius: Boolean): String {
        return if (isCelsius) {
            "${Math.round(celsius)}°"
        } else {
            val fahrenheit = (celsius * 9.0 / 5.0) + 32.0
            "${Math.round(fahrenheit)}°"
        }
    }
}
