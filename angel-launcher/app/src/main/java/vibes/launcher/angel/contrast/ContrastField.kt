package vibes.launcher.angel.contrast

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Where on the screen text should be light, and where dark: the wallpaper's brightness sampled on a grid, and the
 * outline of its dark parts. Plain Kotlin (no Android), so it can be tested on its own.
 *
 * [darkness] is, for each grid point row after row, how much of the wallpaper around it is dark (0 = none, 1 = all):
 * each pixel counts as dark or light by itself ([isDark]), and a cell's share of dark pixels is its darkness. The
 * outline runs where half is dark, which is where the wallpaper's own edge is; averaging brightness instead would
 * move the outline into the dark side (the threshold is far from mid grey). Point (x, y) stands for the screen point
 * ((x + 0.5) * cell, (y + 0.5) * cell).
 */
class ContrastField(val columns: Int, val rows: Int, val cell: Float, val darkness: FloatArray) {
    enum class Shade { DARK, LIGHT, BOTH }

    /** Smoothed a little, so speckles in a photo do not each get an outline. */
    private val field = blur(darkness)

    /** Dark points: text there is light. */
    private val dark = BooleanArray(field.size) { field[it] >= HALF }

    /**
     * Closed outlines round the dark parts, in screen pixels: each is x0, y0, x1, y1, ... Fill them even-odd. Parts
     * smaller than a few grid cells are left out: text never sits on them long enough to be worth a second colour.
     */
    val outlines: List<FloatArray> = trace().filter { abs(area(it)) >= MIN_AREA_CELLS * cell * cell }

    /** Whether text in this screen rectangle is all on dark, all on light, or crosses an outline. */
    fun shadeOf(left: Float, top: Float, right: Float, bottom: Float): Shade {
        // One grid cell of margin: the outline runs between grid points, so a rectangle near one may still touch it
        val x0 = ((left / cell) - 1.5f).toInt().coerceIn(0, columns - 1)
        val x1 = ((right / cell) + 0.5f).toInt().coerceIn(0, columns - 1)
        val y0 = ((top / cell) - 1.5f).toInt().coerceIn(0, rows - 1)
        val y1 = ((bottom / cell) + 0.5f).toInt().coerceIn(0, rows - 1)
        val first = dark[y0 * columns + x0]
        for (y in y0..y1) for (x in x0..x1) if (dark[y * columns + x] != first) return Shade.BOTH
        // Small parts have no outline (see [outlines]): with none at all, nothing on screen is dark enough to matter
        return if (!first || outlines.isEmpty()) Shade.LIGHT else Shade.DARK
    }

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
    private fun trace(): List<FloatArray> {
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
            val t = if (a == b) 0.5f else ((HALF - a) / (b - a)).coerceIn(0f, 1f)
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
            val tl = value(x, y) >= HALF
            val tr = value(x + 1, y) >= HALF
            val br = value(x + 1, y + 1) >= HALF
            val bl = value(x, y + 1) >= HALF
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
                    val centreDark = (value(x, y) + value(x + 1, y) + value(x + 1, y + 1) + value(x, y + 1)) / 4 >= HALF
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
        /** Where white and black text have the same contrast with what is behind them (both about 4.6 : 1). */
        const val THRESHOLD = 0.179f
        private const val HALF = 0.5f

        /** Whether text on this colour reads better light than dark. */
        fun isDark(rgb: Int) = luminance(rgb) < THRESHOLD
        private const val MIN_AREA_CELLS = 4f

        /** sRGB colour to relative luminance (WCAG). */
        fun luminance(rgb: Int): Float {
            fun c(v: Int): Float {
                val s = v / 255f
                return if (s <= 0.04045f) s / 12.92f else ((s + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
            }
            return 0.2126f * c(rgb shr 16 and 0xff) + 0.7152f * c(rgb shr 8 and 0xff) + 0.0722f * c(rgb and 0xff)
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
