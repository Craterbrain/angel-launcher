package vibes.launcher.angel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vibes.launcher.angel.data.NwsPeriod
import vibes.launcher.angel.data.NwsWeatherRepository

class NwsWeatherRepositoryTest {
    @Test
    fun tonightDoesNotConsumeTomorrowsHigh() {
        val forecast = NwsWeatherRepository.processPeriodsToDaily(
            listOf(period("Tonight", 30, false), period("Tuesday", 52, true), period("Tuesday Night", 35, false))
        )
        assertEquals(listOf("Today", "Tue"), forecast.map { it.dayName })
        assertEquals(listOf(30 to 30, 52 to 35), forecast.map { it.highTemp to it.lowTemp })
    }

    @Test
    fun partlyCloudyIsDistinctFromCloudyDuringTheDay() {
        assertEquals("⛅", NwsWeatherRepository.getConditionEmoji("Partly Cloudy"))
        assertEquals("☁", NwsWeatherRepository.getConditionEmoji("Mostly Cloudy"))
    }

    @Test
    fun emptyForecastAndLongForecastRespectTheFiveDayLimit() {
        assertTrue(NwsWeatherRepository.processPeriodsToDaily(emptyList()).isEmpty())

        val periods = List(2_000) { index ->
            period(if (index % 2 == 0) "Unknown" else "Night", 60 - index, index % 2 == 0)
        }
        val forecast = NwsWeatherRepository.processPeriodsToDaily(periods)
        assertEquals(listOf("Today", "Unk", "Unk", "Unk", "Unk"), forecast.map { it.dayName })
        assertEquals(listOf(60 to 59, 58 to 57, 56 to 55, 54 to 53, 52 to 51),
            forecast.map { it.highTemp to it.lowTemp })
    }

    @Test
    fun pairsReverseTemperaturesAndKeepTheHighestAvailablePrecipitationChance() {
        val forecast = NwsWeatherRepository.processPeriodsToDaily(
            listOf(
                period("Monday", -20, true),
                period("Monday Night", -5, false, 75),
                period("Tuesday", 10, true, 40),
                period("Tuesday Night", 5, false, 10),
                period("Wednesday", 20, true, 0),
                period("Wednesday Night", 10, false),
                period("Thursday", 21, true)
            )
        )
        assertEquals(listOf(-5 to -20, 10 to 5, 20 to 10, 21 to 21), forecast.map { it.highTemp to it.lowTemp })
        assertEquals(listOf(75, 40, 0, null), forecast.map { it.precipChance })
    }

    @Test
    fun coverageIncludesEdgesOnBothSidesOfTheDateLine() {
        assertTrue(NwsWeatherRepository.isWithinNwsCoverage(24.0, -125.0))
        assertTrue(NwsWeatherRepository.isWithinNwsCoverage(51.0, -180.0))
        assertTrue(NwsWeatherRepository.isWithinNwsCoverage(54.0, 180.0))
        assertFalse(NwsWeatherRepository.isWithinNwsCoverage(23.999, -125.0))
        assertFalse(NwsWeatherRepository.isWithinNwsCoverage(54.0, 180.001))
        assertFalse(NwsWeatherRepository.isWithinNwsCoverage(Double.NaN, -100.0))
        assertFalse(NwsWeatherRepository.isWithinNwsCoverage(40.0, Double.NEGATIVE_INFINITY))
    }

    private fun period(name: String, temp: Int, daytime: Boolean, precip: Int? = null) =
        NwsPeriod(0, name, temp, "F", daytime, "Clear", "", "", precipChance = precip)
}
