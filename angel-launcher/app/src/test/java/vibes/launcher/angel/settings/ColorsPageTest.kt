package vibes.launcher.angel.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ColorsPageTest {
    @Test
    fun acceptsSixHexDigitsButRejectsSignedNumbers() {
        assertEquals(0xFF1A2B3C.toInt(), parseHex("#1a2b3c"))
        assertNull(parseHex("+12345"))
        assertNull(parseHex("-12345"))
    }

    @Test
    fun hexRoundTripsOpaqueRgbAndDiscardsAlpha() {
        assertEquals("#000000", hex(0))
        assertEquals("#FFFFFF", hex(-1))
        assertEquals("#0123AB", hex(0x450123AB))
        assertEquals(0xFF0123AB.toInt(), parseHex(hex(0x450123AB)))
        assertEquals(0xFFFFFFFF.toInt(), parseHex("  fFffFF  "))
    }

    @Test
    fun malformedOrOversizedHexIsRejected() {
        for (input in listOf("", "#", "#abc", "##123456", "12 3456", "01234g", "１２３４５６", "F".repeat(4096))) {
            assertNull(input, parseHex(input))
        }
    }
}
