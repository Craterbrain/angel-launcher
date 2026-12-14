package vibes.launcher.angel.contrast

import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Which colour text over the wallpaper should have, and where it should split. Plain Kotlin (no Android), tested on
 * its own. The wallpaper, as the screen shows it, is sampled on a grid of cells ([fromSamples]); per cell:
 *
 * - [darkness]: the share of its pixels that are dark (each pixel decides for itself against [THRESHOLD]). The
 *   outline where text splits runs where half is dark, which is where the wallpaper's own edge is.
 * - [kind]: what the wallpaper does there, from the structure tensor of its brightness: [FLAT] (little change, or a
 *   soft gradient), [EDGE] (strong change in one direction, with calm on either side: a ridge against the sky) or
 *   [TEXTURE] (strong change in every direction, or edges packed together: leaves, twigs, ripples).
 * - [lo] and [hi]: its darkest and brightest tenth (luminance), for the worst case text has to read against.
 *
 * Text is split, light on the dark side and dark on the light side, where it crosses the outline and the two sides
 * differ by at least [splitStep] (in texture the outline follows the shade of the area around it, so it stays smooth
 * there). Other text gets one colour: whichever of light and dark has the better
 * worst-case contrast (APCA) against what is under it, as Android's own clock does over the wallpaper; and where
 * neither is good, a stronger halo ([weak]). Point (x, y) of the grid stands for the screen point
 * ((x + 0.5) * cell, (y + 0.5) * cell).
 */
class ContrastField(
    val columns: Int, val rows: Int, val cell: Float,
    val darkness: FloatArray, val kind: ByteArray, val lo: FloatArray, val hi: FloatArray,
) {
    enum class Shade { DARK, LIGHT, BOTH }

    /** Smoothed a little, so single cells do not each get an outline. */
    private val field = blur(darkness)

    /** Dark points: text there is light. */
    private val dark = BooleanArray(field.size) { field[it] >= HALF }

    /**
     * Closed outlines round the dark parts, in screen pixels: each is x0, y0, x1, y1, ... Fill them even-odd. Parts
     * smaller than a few grid cells are left out.
     */
    val outlines: List<FloatArray> = outlinesAt(HALF)

    /** The same outline a little larger and a little smaller: the band between them is where light fades into dark. */
    val outlinesWide: List<FloatArray> = outlinesAt(HALF - FADE_LEVEL)
    val outlinesNarrow: List<FloatArray> = outlinesAt(HALF + FADE_LEVEL)

    private fun outlinesAt(level: Float) = trace(level).filter { abs(area(it)) >= MIN_AREA_CELLS * cell * cell }

    /**
     * What text in this screen rectangle should look like, in one pass: [Shade] as the low bits ([Shade.DARK]: the
     * wallpaper is dark there, so light text; [Shade.BOTH]: split along the outline), plus [WEAK] when neither colour
     * reads well (a stronger halo then). Called for every text on every frame it moves, so it allocates nothing.
     * Main thread only (it reuses [scratch]).
     */
    fun decide(left: Float, top: Float, right: Float, bottom: Float): Int {
        val x0 = (left / cell).toInt().coerceIn(0, columns - 1)
        val y0 = (top / cell).toInt().coerceIn(0, rows - 1)
        val x1 = ((right - 1) / cell).toInt().coerceIn(x0, columns - 1)
        val y1 = ((bottom - 1) / cell).toInt().coerceIn(y0, rows - 1)
        // Split where the text crosses the outline (one cell of margin: the outline runs between grid points) and the
        // two sides differ by at least [splitStep]
        val mx0 = maxOf(x0 - 1, 0); val my0 = maxOf(y0 - 1, 0); val mx1 = minOf(x1 + 1, columns - 1); val my1 = minOf(y1 + 1, rows - 1)
        var darkSum = 0f; var darkN = 0; var lightSum = 0f; var lightN = 0
        for (y in my0..my1) for (x in mx0..mx1) {
            val i = y * columns + x
            val mid = (lo[i] + hi[i]) / 2
            if (dark[i]) { darkSum += mid; darkN++ } else { lightSum += mid; lightN++ }
        }
        if (darkN > 0 && lightN > 0 && outlines.isNotEmpty() &&
            (splitStep <= 1f || step(darkSum / darkN, lightSum / lightN) >= splitStep)) return Shade.BOTH.ordinal
        // One colour: the better worst case. Light text against the brightest tenth under it, dark against the darkest
        val n = (x1 - x0 + 1) * (y1 - y0 + 1)
        if (scratch.size < n) scratch = FloatArray(n)
        var k = 0
        for (y in y0..y1) for (x in x0..x1) scratch[k++] = hi[y * columns + x]
        java.util.Arrays.sort(scratch, 0, n)
        val light = kotlin.math.abs(apca(LIGHT_TEXT, scratch[((n - 1) * 0.9f).toInt()]))
        k = 0
        for (y in y0..y1) for (x in x0..x1) scratch[k++] = lo[y * columns + x]
        java.util.Arrays.sort(scratch, 0, n)
        val darkText = kotlin.math.abs(apca(DARK_TEXT, scratch[((n - 1) * 0.1f).toInt()]))
        val shade = if (light >= darkText) Shade.DARK else Shade.LIGHT
        return shade.ordinal or if (maxOf(light, darkText) < GOOD_LC) WEAK else 0
    }

    private var scratch = FloatArray(64)

    /** [decide]'s shade alone. */
    fun shadeOf(left: Float, top: Float, right: Float, bottom: Float): Shade = shadeOf(decide(left, top, right, bottom))

    /** Whether neither colour reads well here: [decide]'s [WEAK]. */
    fun weak(left: Float, top: Float, right: Float, bottom: Float): Boolean = decide(left, top, right, bottom) and WEAK != 0

    private fun blur(v: FloatArray): FloatArray = FloatArray(v.size) { i ->
        val x = i % columns
        val y = i / columns
        var sum = 0f
        var n = 0
        for (dy in -1..1) for (dx in -1..1) {
            val xx = x + dx
            val yy = y + dy
            if (xx in 0 until columns && yy in 0 until rows) { sum += v[yy * columns + xx]; n++ }
        }
        sum / n
    }

    /** Marching squares over the grid, with a light (not dark) border round it so every outline closes. */
    private fun trace(level: Float): List<FloatArray> {
        val w = columns + 2
        val h = rows + 2
        fun value(x: Int, y: Int) = if (x < 1 || y < 1 || x > columns || y > rows) 0f else field[(y - 1) * columns + (x - 1)]
        // A crossing on an edge of the grid: horizontal edges are (x, y)-(x+1, y), vertical (x, y)-(x, y+1)
        fun edgeKey(x: Int, y: Int, vertical: Boolean) = ((y * w + x) shl 1) or (if (vertical) 1 else 0)
        fun point(key: Int): Pair<Float, Float> {
            val vertical = key and 1 == 1
            val base = key shr 1
            val x = base % w
            val y = base / w
            val a = value(x, y)
            val b = if (vertical) value(x, y + 1) else value(x + 1, y)
            val t = if (a == b) 0.5f else ((level - a) / (b - a)).coerceIn(0f, 1f)
            val gx = if (vertical) x.toFloat() else x + t
            val gy = if (vertical) y + t else y.toFloat()
            return ((gx - 1 + 0.5f) * cell) to ((gy - 1 + 0.5f) * cell)
        }
        val links = HashMap<Int, IntArray>() // crossing -> the (at most two) crossings it joins
        fun link(a: Int, b: Int) {
            for ((p, q) in listOf(a to b, b to a)) {
                val l = links.getOrPut(p) { intArrayOf(-1, -1) }
                if (l[0] == -1) l[0] = q else l[1] = q
            }
        }
        for (y in 0 until h - 1) for (x in 0 until w - 1) {
            val tl = value(x, y) >= level
            val tr = value(x + 1, y) >= level
            val br = value(x + 1, y + 1) >= level
            val bl = value(x, y + 1) >= level
            val top = edgeKey(x, y, false)
            val bottom = edgeKey(x, y + 1, false)
            val left = edgeKey(x, y, true)
            val right = edgeKey(x + 1, y, true)
            val crossings = buildList {
                if (tl != tr) add(top)
                if (tr != br) add(right)
                if (bl != br) add(bottom)
                if (tl != bl) add(left)
            }
            when (crossings.size) {
                2 -> link(crossings[0], crossings[1])
                4 -> {
                    // A saddle: the average in the middle says whether the two dark corners join
                    val centreDark = (value(x, y) + value(x + 1, y) + value(x + 1, y + 1) + value(x, y + 1)) / 4 >= level
                    if (centreDark == tl) { link(top, right); link(bottom, left) } else { link(top, left); link(bottom, right) }
                }
            }
        }
        val seen = HashSet<Int>()
        val loops = ArrayList<FloatArray>()
        for (start in links.keys) {
            if (start in seen) continue
            val coords = ArrayList<Float>()
            var previous = -1
            var current = start
            while (current !in seen) {
                seen += current
                val (px, py) = point(current)
                coords += px; coords += py
                val l = links.getValue(current)
                val next = if (l[0] != previous) l[0] else l[1]
                previous = current
                current = next
                if (current == -1) break
            }
            if (coords.size >= 6) loops += coords.toFloatArray()
        }
        return loops
    }

    companion object {
        /** In [decide]'s result: neither colour reaches [GOOD_LC]. */
        const val WEAK = 4

        /**
         * How different the two sides of a boundary must be (contrast ratio of their middle tones) for text to split
         * along it: 1 splits at every boundary, [MAX_SPLIT_STEP] only at the strongest; across a weaker one text takes
         * one colour. The user's setting (Settings > Colors). Main thread.
         */
        @JvmField var splitStep: Float = 1f
        const val MAX_SPLIT_STEP = 4f

        /** The contrast ratio between two luminances (WCAG), at least 1. */
        fun step(a: Float, b: Float): Float = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)

        /** The shade in [decide]'s result. */
        fun shadeOf(decision: Int): Shade = Shade.entries[decision and 3]

        /**
         * The background luminance where light and dark text have the same APCA contrast; darker pixels count as dark.
         * About 0.36 (WCAG 2's ratio would say 0.18, but it overrates dark colours: APCA finds light text reads better
         * on mid tones, such as a blue sky). Found from [apca] itself, so the two never disagree.
         */
        @JvmField val THRESHOLD: Float = run {
            var a = 0.01f
            var b = 0.99f
            repeat(40) {
                val m = (a + b) / 2
                if (kotlin.math.abs(apca(LIGHT_TEXT, m)) > apca(DARK_TEXT, m)) a = m else b = m
            }
            (a + b) / 2
        }
        private const val HALF = 0.5f
        /** How far, in darkness, the fade band reaches each way: about 5 px either side of the edge on a phone. */
        const val FADE_LEVEL = 0.12f
        private const val MIN_AREA_CELLS = 4f
        /** APCA Lc 45: about 3:1, the least for large text over an image (WCAG, NN/g). */
        const val GOOD_LC = 45f
        /** The two text colours' luminance: white, and #222222. */
        const val LIGHT_TEXT = 1f
        const val DARK_TEXT = 0.016f

        const val FLAT: Byte = 0
        const val EDGE: Byte = 1
        const val TEXTURE: Byte = 2

        /** Structure tensor energy above which a cell is not flat (in sqrt-luminance per pixel, squared). */
        private const val ENERGY = 0.006f
        /** Coherence (0: changes in every direction, 1: all in one) from which strong change is an edge. */
        private const val COHERENCE = 0.5f
        /** An edge with more than this share of strong change around it (5 x 5 cells) is texture after all. */
        private const val BUSY = 0.8f

        /**
         * The field for a wallpaper sampled per cell: [darkness] (share of dark pixels), [luma] (mean), [lo] and [hi]
         * (its darkest and brightest tenth), and the structure tensor of its brightness summed over the cell
         * ([jxx], [jyy], [jxy], gradients of the square root of luminance, [sub] x [sub] pixels a cell).
         */
        fun fromSamples(columns: Int, rows: Int, cell: Float, darkness: FloatArray, luma: FloatArray, lo: FloatArray, hi: FloatArray,
            jxx: FloatArray, jyy: FloatArray, jxy: FloatArray, sub: Int): ContrastField {
            val n = columns * rows
            // The tensor over 3 x 3 cells (an edge is only an edge over some distance), then its eigenvalues
            val sxx = boxMean(jxx, columns, rows, 1); val syy = boxMean(jyy, columns, rows, 1); val sxy = boxMean(jxy, columns, rows, 1)
            val strong = BooleanArray(n)
            val coherent = BooleanArray(n)
            for (i in 0 until n) {
                val tr = sxx[i] + syy[i]
                val disc = sqrt((sxx[i] - syy[i]) * (sxx[i] - syy[i]) + 4 * sxy[i] * sxy[i])
                strong[i] = tr / (sub * sub) > ENERGY
                coherent[i] = disc / (tr + 1e-9f) >= COHERENCE // (l1 - l2) / (l1 + l2)
            }
            val strongShare = boxMean(FloatArray(n) { if (strong[it]) 1f else 0f }, columns, rows, 2)
            val kind = ByteArray(n) { i ->
                when {
                    !strong[i] -> FLAT
                    coherent[i] && strongShare[i] <= BUSY -> EDGE
                    else -> TEXTURE
                }
            }
            // Texture has no outline of its own: its cells take the shade of the wallpaper around them (7 x 7 cells)
            val around = boxMean(luma, columns, rows, 3)
            val d = FloatArray(n) { i -> if (kind[i] == TEXTURE) (if (around[i] < THRESHOLD) 1f else 0f) else darkness[i] }
            return ContrastField(columns, rows, cell, d, kind, lo, hi)
        }

        private fun boxMean(v: FloatArray, columns: Int, rows: Int, r: Int): FloatArray = FloatArray(v.size) { i ->
            val x = i % columns
            val y = i / columns
            var s = 0f
            var n = 0
            for (yy in maxOf(0, y - r)..minOf(rows - 1, y + r)) for (xx in maxOf(0, x - r)..minOf(columns - 1, x + r)) { s += v[yy * columns + xx]; n++ }
            s / n
        }

        /** sRGB channel value to linear light, once for all 256 values. */
        private val LINEAR = FloatArray(256) { v ->
            val s = v / 255f
            if (s <= 0.04045f) s / 12.92f else ((s + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
        }

        /** sRGB colour to relative luminance (WCAG). */
        fun luminance(rgb: Int): Float =
            0.2126f * LINEAR[rgb shr 16 and 0xff] + 0.7152f * LINEAR[rgb shr 8 and 0xff] + 0.0722f * LINEAR[rgb and 0xff]

        /**
         * APCA lightness contrast (0.0.98G-4g) of text of luminance [text] on a background of [background]: positive
         * for dark text on light, negative for light on dark. Lc 45 is about WCAG 3:1, Lc 60 about 4.5:1. (APCA uses
         * its own simple luminance; WCAG's relative luminance is close enough for choosing between two colours.)
         */
        fun apca(text: Float, background: Float): Float {
            fun clamp(y: Float) = if (y > 0.022f) y else y + (0.022f - y).toDouble().pow(1.414).toFloat()
            val t = clamp(text)
            val b = clamp(background)
            return if (b > t) {
                val s = (b.toDouble().pow(0.56) - t.toDouble().pow(0.57)).toFloat() * 1.14f
                if (s < 0.1f) 0f else (s - 0.027f) * 100
            } else {
                val s = (b.toDouble().pow(0.65) - t.toDouble().pow(0.62)).toFloat() * 1.14f
                if (s > -0.1f) 0f else (s + 0.027f) * 100
            }
        }

        /** [rgb] seen through [tint] (ARGB, its alpha is how much of it there is). */
        fun blend(rgb: Int, tint: Int): Int {
            val a = (tint ushr 24) / 255f
            fun ch(s: Int) = (((rgb shr s and 0xff) * (1 - a)) + ((tint shr s and 0xff) * a)).toInt().coerceIn(0, 255)
            return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        private fun area(p: FloatArray): Float {
            var s = 0f
            var i = 0
            while (i < p.size) {
                val j = (i + 2) % p.size
                s += p[i] * p[j + 1] - p[j] * p[i + 1]
                i += 2
            }
            return s / 2
        }

        private fun abs(v: Float) = if (v < 0) -v else v
    }
}
