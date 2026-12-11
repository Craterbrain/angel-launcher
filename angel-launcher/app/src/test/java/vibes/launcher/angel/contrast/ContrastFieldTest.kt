package vibes.launcher.angel.contrast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vibes.launcher.angel.contrast.ContrastField.Shade

class ContrastFieldTest {
    /** A light screen with a dark disc in the middle (radius [r] cells), 40 x 80 cells of 10 px. */
    private fun disc(r: Float = 12f) = ContrastField(40, 80, 10f, FloatArray(40 * 80) { i ->
        val x = i % 40 - 19.5f
        val y = i / 40 - 39.5f
        if (x * x + y * y < r * r) 0.02f else 0.9f
    })

    @Test fun oneOutlineRoundADarkDisc() {
        val f = disc()
        assertEquals(1, f.outlines.size)
        // every point of it is about 12 cells (120 px) from the centre
        val o = f.outlines[0]
        for (i in o.indices step 2) {
            val d = Math.hypot((o[i] - 200).toDouble(), (o[i + 1] - 400).toDouble())
            assertTrue("$d", d in 100.0..140.0)
        }
    }

    @Test fun textIsSortedByWhatIsBehindIt() {
        val f = disc()
        assertEquals(Shade.DARK, f.shadeOf(180f, 390f, 220f, 410f))   // in the middle of the disc
        assertEquals(Shade.LIGHT, f.shadeOf(10f, 10f, 90f, 40f))      // in a corner
        assertEquals(Shade.BOTH, f.shadeOf(100f, 390f, 300f, 410f))   // across its edge
    }

    @Test fun specklesGetNoOutline() {
        val f = ContrastField(40, 80, 10f, FloatArray(40 * 80) { if (it == 1000) 0f else 0.9f })
        assertTrue(f.outlines.isEmpty())
        assertEquals(Shade.LIGHT, f.shadeOf(0f, 0f, 400f, 800f))
    }

    @Test fun allDarkAndAllLight() {
        val dark = ContrastField(10, 10, 10f, FloatArray(100) { 0.01f })
        assertEquals(Shade.DARK, dark.shadeOf(0f, 0f, 100f, 100f))
        // the border round the grid is light, so an all-dark screen has one outline along its edge
        assertEquals(1, dark.outlines.size)
        assertEquals(Shade.LIGHT, ContrastField(10, 10, 10f, FloatArray(100) { 0.8f }).shadeOf(0f, 0f, 100f, 100f))
    }

    @Test fun twoDiscsTwoOutlines() {
        val f = ContrastField(40, 80, 10f, FloatArray(40 * 80) { i ->
            val x = i % 40; val y = i / 40
            if ((x - 10) * (x - 10) + (y - 20) * (y - 20) < 25 || (x - 30) * (x - 30) + (y - 60) * (y - 60) < 25) 0f else 1f
        })
        assertEquals(2, f.outlines.size)
    }

    @Test fun contrastThreshold() {
        assertEquals(1f, ContrastField.luminance(0xffffff), 0.001f)
        assertEquals(0f, ContrastField.luminance(0x000000), 0.001f)
        // mid grey (#767676) is the darkest grey that black text still reads on as well as white does
        assertTrue(ContrastField.luminance(0x777777) > ContrastField.THRESHOLD)
        assertTrue(ContrastField.luminance(0x707070) < ContrastField.THRESHOLD)
        assertEquals(0x808080, ContrastField.blend(0x000000, 0x80ffffff.toInt()))
    }
}
