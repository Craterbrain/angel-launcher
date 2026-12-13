package vibes.launcher.angel.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupPreferencesTest {
    @Test
    fun versionOneNumbersRestoreWithThePreferenceTypeOnAFreshInstall() {
        assertEquals(1f, decodeBackupPreference("icon_scale", 1, null))
        assertEquals(0L, decodeBackupPreference("weather_custom_lat", 0, null))
        assertEquals(0xFF000000.toInt(), decodeBackupPreference("app_list_custom_color", 0xFF000000.toInt(), null))
    }

    @Test(expected = IllegalArgumentException::class)
    fun aScaleThatWouldProduceInvalidIconDimensionsIsRejected() {
        decodeBackupPreference("icon_scale", -1, null)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aStringCannotReplaceAnIntegerPreference() {
        decodeBackupPreference("theme_mode", "2", null)
    }

    @Test(expected = IllegalArgumentException::class)
    fun anOutOfRangeIntegerIsRejected() {
        decodeBackupPreference("theme_mode", Int.MAX_VALUE.toLong() + 1, null)
    }

    @Test
    fun numericBoundariesRestoreWithTheirDeclaredTypes() {
        assertEquals(0.5f, decodeBackupPreference("global_scale", 0.5, null))
        assertEquals(2f, decodeBackupPreference("text_scale", 2L, null))
        assertEquals(0f, decodeBackupPreference("app_text_opacity", 0, null))
        assertEquals(1f, decodeBackupPreference("app_text_opacity", 1.0, null))
        assertEquals(Int.MIN_VALUE, decodeBackupPreference("clock_text_color", Int.MIN_VALUE.toLong(), null))
        assertEquals(Int.MAX_VALUE, decodeBackupPreference("clock_text_color", Int.MAX_VALUE.toLong(), null))
        assertEquals(Long.MIN_VALUE, decodeBackupPreference("weather_custom_lat", Long.MIN_VALUE, null))
        assertEquals(Long.MAX_VALUE, decodeBackupPreference("weather_custom_lon", Long.MAX_VALUE, null))
    }

    @Test
    fun typeAndRangeChecksRejectMalformedKnownPreferences() {
        val invalid = listOf(
            "global_scale" to Double.NaN,
            "icon_scale" to Double.MAX_VALUE,
            "text_scale" to 0.49,
            "app_text_opacity" to -0.01,
            "app_text_opacity" to 1.01,
            "weather_custom_lat" to 0.0,
            "weather_use_device_location" to "true",
            "favorite_order" to setOf("com.example"),
            "theme_mode" to 1.5
        )
        for ((key, value) in invalid) {
            assertThrows("$key = $value", IllegalArgumentException::class.java) {
                decodeBackupPreference(key, value, null)
            }
        }
    }

    @Test
    fun unknownPreferencesKeepSupportedTypesAndUseExistingNumericTypesWhenNeeded() {
        val key = "future_preference"
        val set = setOf("one", "two")
        assertEquals(set, decodeBackupPreference(key, set, null))
        assertEquals(true, decodeBackupPreference(key, true, null))
        assertEquals("", decodeBackupPreference(key, "", null))
        assertEquals(7, decodeBackupPreference(key, 7.0, 0))
        assertEquals(7L, decodeBackupPreference(key, 7.0, 0L))
        assertEquals(0.25f, decodeBackupPreference(key, 0.25, null))
        assertNull(decodeBackupPreference(key, Double.MAX_VALUE, null))
        assertNull(decodeBackupPreference(key, listOf("unsupported"), null))
    }
}
