package vibes.launcher.angel.util

import org.junit.Assert.assertEquals
import org.junit.Test
import vibes.launcher.angel.R

class WeatherIconHelperTest {
    @Test
    fun specificCloudConditionsTakePrecedenceOverGenericCloudy() {
        assertEquals(26, WeatherIconHelper.getWeatherConditionCode("Cloudy"))
        assertEquals(28, WeatherIconHelper.getWeatherConditionCode("Mostly Cloudy"))
        assertEquals(29, WeatherIconHelper.getWeatherConditionCode("Partly Cloudy", isDaytime = false))
        assertEquals(R.drawable.ic_weather_partly_cloudy, WeatherIconHelper.getWeatherIconRes("Partly Cloudy"))
    }

    @Test
    fun specificRainCodesTakePrecedenceOverGeneralRain() {
        assertEquals(4, WeatherIconHelper.getWeatherConditionCode("THUNDERSTORMS and rain"))
        assertEquals(5, WeatherIconHelper.getWeatherConditionCode("Freezing Rain"))
        assertEquals(12, WeatherIconHelper.getWeatherConditionCode("Heavy Rain"))
        assertEquals(11, WeatherIconHelper.getWeatherConditionCode("Chance Rain Showers"))
    }

    @Test
    fun emptyForecastUsesTheDayOrNightDefault() {
        assertEquals(32, WeatherIconHelper.getWeatherConditionCode(""))
        assertEquals(31, WeatherIconHelper.getWeatherConditionCode("", isDaytime = false))
        assertEquals(vibes.launcher.angel.R.drawable.ic_weather_sunny, WeatherIconHelper.getWeatherIconRes(""))
        assertEquals(
            vibes.launcher.angel.R.drawable.ic_weather_clear_night,
            WeatherIconHelper.getWeatherIconRes("", isDaytime = false)
        )
    }
}
