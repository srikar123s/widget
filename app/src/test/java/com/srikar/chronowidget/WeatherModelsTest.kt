package com.srikar.chronowidget

import com.srikar.chronowidget.data.models.WidgetPreferences
import com.srikar.chronowidget.weather.OpenMeteoWeatherProvider
import com.srikar.chronowidget.weather.WeatherData
import com.srikar.chronowidget.weather.WeatherSource
import com.srikar.chronowidget.weather.XiaomiWeatherProvider
import com.srikar.chronowidget.widget.WidgetExtrasHelper
import com.srikar.chronowidget.widget.WidgetUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherModelsTest {

    @Test
    fun testCelsiusFormatting() {
        val weather = WeatherData(
            temperatureCelsius = 28.4,
            condition = "Partly Cloudy",
            weatherCode = 2
        )
        assertEquals("28°C", weather.getFormattedTemperature(isCelsius = true))
    }

    @Test
    fun testFahrenheitFormatting() {
        val weather = WeatherData(
            temperatureCelsius = 20.0,
            condition = "Clear",
            weatherCode = 0
        )
        // 20 * 9/5 + 32 = 68.0
        assertEquals("68°F", weather.getFormattedTemperature(isCelsius = false))
    }

    @Test
    fun testWmoCodeMapping() {
        val provider = OpenMeteoWeatherProvider()
        assertEquals("Clear Sky", provider.mapWmoCodeToCondition(0))
        assertEquals("Partly Cloudy", provider.mapWmoCodeToCondition(2))
        assertEquals("Overcast", provider.mapWmoCodeToCondition(3))
        assertEquals("Rain", provider.mapWmoCodeToCondition(61))
        assertEquals("Freezing Rain", provider.mapWmoCodeToCondition(66))
        assertEquals("Thunderstorm", provider.mapWmoCodeToCondition(95))
    }

    @Test
    fun testFreezingRainUsesRainIcon() {
        assertEquals(R.drawable.ic_weather_rain, WidgetUpdater.getWeatherIconRes(66))
        assertEquals(R.drawable.ic_weather_rain, WidgetUpdater.getWeatherIconRes(67))
    }

    @Test
    fun testDayAndNightWeatherIcons() {
        assertEquals(R.drawable.ic_weather_sunny, WidgetUpdater.getWeatherIconRes(0, isDay = true))
        assertEquals(R.drawable.ic_weather_night, WidgetUpdater.getWeatherIconRes(0, isDay = false))
        assertEquals(R.drawable.ic_weather_partly_cloudy, WidgetUpdater.getWeatherIconRes(2, isDay = true))
        assertEquals(R.drawable.ic_weather_partly_cloudy_night, WidgetUpdater.getWeatherIconRes(2, isDay = false))
    }

    @Test
    fun testExtendedWeatherFormattingAndExtrasBuilder() {
        val weather = WeatherData(
            temperatureCelsius = 26.0,
            condition = "Clear Sky",
            weatherCode = 0,
            relativeHumidity = 72,
            apparentTemperatureCelsius = 28.0,
            windSpeedKmh = 14.2,
            tempMaxCelsius = 31.0,
            tempMinCelsius = 19.0,
            precipitationProbability = 35,
            airQualityIndex = 42
        )
        assertEquals("H:31° L:19°", weather.getFormattedHighLow(isCelsius = true))
        assertEquals("Feels 28°C", weather.getFormattedFeelsLike(isCelsius = true))
        assertEquals("14 km/h", weather.getFormattedWindSpeed())
        assertEquals("AQI 42", weather.getFormattedAqi())
        assertEquals("Good", weather.getAqiCategory())

        val prefs = WidgetPreferences(
            showHighLow = true,
            showRainChance = true,
            showFeelsLike = true,
            showHumidity = true,
            showWindSpeed = true,
            showAqi = true
        )
        val extras = WidgetExtrasHelper.buildExtrasLine(context = null, prefs = prefs, weather = weather)
        assertTrue(extras.contains("H:31° L:19°"))
        assertTrue(extras.contains("35%"))
        assertTrue(extras.contains("Feels 28°C"))
        assertTrue(extras.contains("RH 72%"))
        assertTrue(extras.contains("14 km/h"))
        assertTrue(extras.contains("AQI 42"))
    }

    @Test
    fun testXiaomiWeatherCodeAndTempMapping() {
        assertEquals(0, XiaomiWeatherProvider.Mapper.mapMiuiWeatherCodeToWmo(0))
        assertEquals(3, XiaomiWeatherProvider.Mapper.mapMiuiWeatherCodeToWmo(2))
        assertEquals(95, XiaomiWeatherProvider.Mapper.mapMiuiWeatherCodeToWmo(4))
        assertEquals(61, XiaomiWeatherProvider.Mapper.mapMiuiWeatherCodeToWmo(7))
        assertEquals(45, XiaomiWeatherProvider.Mapper.mapMiuiWeatherCodeToWmo(18))

        assertEquals(25.0, XiaomiWeatherProvider.Mapper.parseTemperature("25°C")!!, 0.01)
        assertEquals(20.0, XiaomiWeatherProvider.Mapper.parseTemperature("68°F")!!, 0.01)
    }

    @Test
    fun testHumidityFormatting() {
        val weatherWithHumidity = WeatherData(
            temperatureCelsius = 25.0,
            condition = "Sunny",
            weatherCode = 0,
            relativeHumidity = 65
        )
        assertEquals("65%", weatherWithHumidity.getFormattedHumidity())

        val weatherWithoutHumidity = WeatherData(
            temperatureCelsius = 25.0,
            condition = "Sunny",
            weatherCode = 0,
            relativeHumidity = 0
        )
        assertEquals("", weatherWithoutHumidity.getFormattedHumidity())
    }
}
