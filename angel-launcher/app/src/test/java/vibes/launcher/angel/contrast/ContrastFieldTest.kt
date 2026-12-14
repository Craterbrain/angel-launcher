package vibes.launcher.angel.contrast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vibes.launcher.angel.contrast.ContrastField.Shade
import kotlin.math.sqrt

class ContrastFieldTest {
    private val cols = 40
    private val rows = 80
    private val sub = 7
    private val cell = 14f

    /** A wallpaper from a function of the pixel (luminance), sampled the way WallpaperContrast does. */
    private fun field(lum: (x: Int, y: Int) -> Float): ContrastField {
        val w = cols * sub
        val h = rows * sub
        val l = FloatArray(w * h) { lum(it % w, it / w) }
        val root = FloatArray(l.size) { sqrt(l[it]) }
        val n = cols * rows
        val darkness = FloatArray(n); val luma = FloatArray(n); val lo = FloatArray(n); val hi = FloatArray(n)
        val jxx = FloatArray(n); val jyy = FloatArray(n); val jxy = FloatArray(n)
        for (y in 0 until rows) for (x in 0 until cols) {
            val i = y * cols + x
            val block = ArrayList<Float>()
            for (dy in 0 until sub) for (dx in 0 until sub) {
                val px = x * sub + dx; val py = y * sub + dy
                val v = l[py * w + px]
                block += v
                if (v < ContrastField.THRESHOLD) darkness[i] += 1f / (sub * sub)
                luma[i] += v / (sub * sub)
                val gx = (root[py * w + minOf(px + 1, w - 1)] - root[py * w + maxOf(px - 1, 0)]) / 2
                val gy = (root[minOf(py + 1, h - 1) * w + px] - root[maxOf(py - 1, 0) * w + px]) / 2
                jxx[i] += gx * gx; jyy[i] += gy * gy; jxy[i] += gx * gy
            }
            block.sort()
            lo[i] = block[(block.size - 1) / 10]; hi[i] = block[(block.size - 1) * 9 / 10]
        }
        return ContrastField.fromSamples(cols, rows, cell, darkness, luma, lo, hi, jxx, jyy, jxy, sub)
    }

    /** Pixel to screen: a grid pixel is cell / sub screen pixels. */
    private val s = cell / sub

    @Test fun aHardEdgeSplitsText() {
        // dark above the line y = 300 + 0.4 x (screen px), light below: a ridge against the sky
        val f = field { x, y -> if (y * s < 300 + 0.4f * x * s) 0.02f else 0.8f }
        assertEquals(Shade.BOTH, f.shadeOf(100f, 320f, 400f, 360f))
        assertEquals(Shade.DARK, f.shadeOf(100f, 100f, 400f, 140f))
        assertEquals(Shade.LIGHT, f.shadeOf(100f, 700f, 400f, 740f))
        // the outline lies on the edge
        val o = f.outlines.maxByOrNull { it.size }!!
        for (i in o.indices step 2) {
            val x = o[i]; val y = o[i + 1]
            if (x < 30 || x > cols * cell - 30 || y < 30 || y > rows * cell - 30) continue
            assertTrue("outline ${y - (300 + 0.4f * x)} px off", kotlin.math.abs(y - (300 + 0.4f * x)) < 3f)
        }
    }

    @Test fun textureGetsOneColour() {
        // twigs: thin dark and light specks everywhere, light on the whole (no outline of their own runs through them)
        val rnd = java.util.Random(5)
        val noise = FloatArray(cols * sub * rows * sub) { if (rnd.nextFloat() < 0.5f) 0.02f else 0.9f }
        val f = field { x, y -> noise[y * cols * sub + x] }
        assertFalse(f.shadeOf(20f, 100f, 300f, 140f) == Shade.BOTH)
        assertFalse(f.shadeOf(20f, 500f, 300f, 540f) == Shade.BOTH)
    }

    @Test fun aGentleStepStillSplits() {
        // a darker and a lighter part, not far apart (0.22 and 0.5): text across them splits rather than flipping
        val f = field { _, y -> if (y * s < 500) 0.22f else 0.5f }
        assertEquals(Shade.BOTH, f.shadeOf(100f, 480f, 400f, 520f))
        assertEquals(Shade.DARK, f.shadeOf(100f, 300f, 400f, 340f))
        assertEquals(Shade.LIGHT, f.shadeOf(100f, 700f, 400f, 740f))
    }

    @Test fun theSplitSettingLeavesWeakBoundariesWhole() {
        val gentle = field { _, y -> if (y * s < 500) 0.22f else 0.5f }   // about 2:1
        val hard = field { _, y -> if (y * s < 500) 0.02f else 0.8f }     // about 12:1
        try {
            ContrastField.splitStep = 3f
            assertFalse(gentle.shadeOf(100f, 480f, 400f, 520f) == Shade.BOTH)
            assertEquals(Shade.BOTH, hard.shadeOf(100f, 480f, 400f, 520f))
            ContrastField.splitStep = 1.5f
            assertEquals(Shade.BOTH, gentle.shadeOf(100f, 480f, 400f, 520f))
        } finally {
            ContrastField.splitStep = 1f
        }
    }

    @Test fun aSoftGradientSplitsWhereItCrossesOver() {
        // a sky: 0.25 at the top to 0.50 at the bottom, across the threshold
        val f = field { _, y -> 0.25f + 0.25f * y / (rows * sub) }
        val cross = (ContrastField.THRESHOLD - 0.25f) / 0.25f * rows * cell
        assertEquals(Shade.BOTH, f.shadeOf(20f, cross - 20f, 300f, cross + 20f))
        // away from it, one colour
        for (top in listOf(100f, cross + 100f)) assertFalse("at $top", f.shadeOf(20f, top, 300f, top + 40f) == Shade.BOTH)
    }

    @Test fun mixedBackgroundsChooseByTheWorstPart() {
        // mostly light grey (0.6: dark text) with a few dark specks: dark text still, the specks are too few to matter
        val f = field { x, y -> if ((x * 7 + y * 13) % 29 == 0) 0.02f else 0.6f }
        assertEquals(Shade.LIGHT, f.shadeOf(20f, 100f, 300f, 140f))
        // mostly mid grey with dark holes: the holes are the worst case for dark text, so the choice weighs them
        val g = field { x, y -> if ((x / 3 + y / 3) % 3 == 0) 0.01f else 0.3f }
        val shade = g.shadeOf(20f, 100f, 300f, 140f)
        assertFalse(shade == Shade.BOTH)
    }

    @Test fun apca() {
        // white on black and black on white are both strong; mid grey is weak for both
        assertTrue(kotlin.math.abs(ContrastField.apca(1f, 0f)) > 100)
        assertTrue(ContrastField.apca(0f, 1f) > 100)
        assertTrue(kotlin.math.abs(ContrastField.apca(1f, 0.3f)) < 60)
        assertEquals(0f, ContrastField.apca(0.5f, 0.5f), 0.001f)
    }

    @Test fun contrastThreshold() {
        assertEquals(1f, ContrastField.luminance(0xffffff), 0.001f)
        assertEquals(0f, ContrastField.luminance(0x000000), 0.001f)
        // APCA's crossover: light and dark text equally good there
        println("crossover luminance ${ContrastField.THRESHOLD}")
        assertTrue(ContrastField.THRESHOLD in 0.3f..0.42f)
        val t = ContrastField.THRESHOLD
        assertEquals(kotlin.math.abs(ContrastField.apca(ContrastField.LIGHT_TEXT, t)), ContrastField.apca(ContrastField.DARK_TEXT, t), 0.5f)
        assertEquals(0x808080, ContrastField.blend(0x000000, 0x80ffffff.toInt()))
    }
}
