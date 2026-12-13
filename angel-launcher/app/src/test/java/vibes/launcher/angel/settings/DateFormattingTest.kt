package vibes.launcher.angel.settings

import java.util.GregorianCalendar
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class DateFormattingTest {
    private val leapDay = GregorianCalendar(2024, 1, 29, 12, 0).time

    @Test
    fun datePatternSupportsLeapDayAndLocalizedNames() {
        assertEquals("2024-02-29", formatDate("yyyy-MM-dd", leapDay, Locale.US))
        assertEquals("Thursday, February 29", formatDate("EEEE, MMMM d", leapDay, Locale.US))
        assertEquals("jeudi 29 février", formatDate("EEEE d MMMM", leapDay, Locale.FRANCE))
    }

    @Test
    fun invalidPatternsFallBackToTheOriginalText() {
        assertEquals("yyyy-MM-dd '", formatDate("yyyy-MM-dd '", leapDay, Locale.US))
        assertEquals("", formatDate("", leapDay, Locale.US))
    }
}
