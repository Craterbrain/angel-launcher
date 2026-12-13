package vibes.launcher.angel.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class IconExtractorTest {
    @Test
    fun theSmallestPossiblePackageHashStillSelectsAnIconBack() {
        assertEquals(2, IconExtractor.backIndex(Int.MIN_VALUE, 3))
    }

    @Test
    fun aMalformedScaleCannotProduceAZeroSizedBitmap() {
        assertEquals(96, IconExtractor.scaledSide(96, Float.POSITIVE_INFINITY))
        assertEquals(96, IconExtractor.scaledSide(96, -1f))
        assertEquals(1, IconExtractor.scaledSide(96, 0.001f))
    }

    @Test
    fun iconBackSelectionStaysWithinTheAvailableBacksForExtremeHashes() {
        assertEquals(0, IconExtractor.backIndex(Int.MIN_VALUE, 1))
        assertEquals(0, IconExtractor.backIndex(Int.MAX_VALUE, 1))
        assertEquals(3, IconExtractor.backIndex(-7, 4))
        assertEquals(3, IconExtractor.backIndex(Int.MAX_VALUE, 4))
    }

    @Test
    fun iconScalingHandlesFractionalAndHugeFactors() {
        assertEquals(38, IconExtractor.scaledSide(96, 0.4f))
        assertEquals(96, IconExtractor.scaledSide(96, Float.NaN))
        assertEquals(Int.MAX_VALUE, IconExtractor.scaledSide(96, Float.MAX_VALUE))
    }
}
