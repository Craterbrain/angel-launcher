package vibes.launcher.angel.contrast

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Region
import android.os.Build
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import vibes.launcher.angel.contrast.ContrastField.Shade

/**
 * Text drawn over the wallpaper: white with a dark shadow where the wallpaper is dark, black with a light glow where it
 * is light, and both, each clipped to its side, where the text crosses the line between them ([WallpaperContrast]).
 * Its own colour's opacity is kept. With [WallpaperContrast.enabled] off, or [followsWallpaper] false, it is a plain
 * TextView.
 */
class ContrastTextView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null, defStyle: Int = android.R.attr.textViewStyle) :
    AppCompatTextView(context, attrs, defStyle), WallpaperContrast.ContrastAware {

    /** False for text that is not over the wallpaper (the search page's list). */
    var followsWallpaper = true
        set(value) { field = value; invalidate() }

    private var drawing = false
    private var chosenColor = currentTextColor
    private var chosenShadow = floatArrayOf(shadowRadius, shadowDx, shadowDy)
    private var chosenShadowColor = shadowColor
    private var drawnShade: Shade? = null
    private val where = IntArray(2)

    private val active get() = followsWallpaper && WallpaperContrast.enabled && WallpaperContrast.current != null

    override fun setTextColor(color: Int) {
        if (!drawing) chosenColor = color
        super.setTextColor(color)
    }

    override fun setShadowLayer(radius: Float, dx: Float, dy: Float, color: Int) {
        if (!drawing) { chosenShadow = floatArrayOf(radius, dx, dy); chosenShadowColor = color }
        super.setShadowLayer(radius, dx, dy, color)
    }

    // Changing the colour while drawing must not ask for another frame
    override fun invalidate() { if (!drawing) super.invalidate() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); WallpaperContrast.register(this) }
    override fun onDetachedFromWindow() { WallpaperContrast.unregister(this); super.onDetachedFromWindow() }

    private fun shadeNow(): Shade? {
        val map = WallpaperContrast.current ?: return null
        getLocationOnScreen(where)
        // The text itself, not the whole view (an app's name is as wide as the screen, its words are not)
        val l = layout
        var left = 0f
        var right = width.toFloat()
        var top = 0f
        var bottom = height.toFloat()
        if (l != null && l.lineCount > 0) {
            left = Float.MAX_VALUE; right = -Float.MAX_VALUE
            for (i in 0 until l.lineCount) { left = minOf(left, l.getLineLeft(i)); right = maxOf(right, l.getLineRight(i)) }
            left += totalPaddingLeft - scrollX; right += totalPaddingLeft - scrollX
            top = (totalPaddingTop + l.getLineTop(0) - scrollY).toFloat()
            bottom = (totalPaddingTop + l.getLineBottom(l.lineCount - 1) - scrollY).toFloat()
            if (right <= left) { left = 0f; right = width.toFloat() }
        }
        textBox[0] = where[0] + left; textBox[1] = where[1] + top; textBox[2] = where[0] + right; textBox[3] = where[1] + bottom
        return map.shadeOf(textBox[0], textBox[1], textBox[2], textBox[3])
    }

    /** The text's own rectangle on screen, as [shadeNow] last measured it. */
    private val textBox = FloatArray(4)

    override fun contrastChanged() {
        if (!active) { if (drawnShade != null) { drawnShade = null; super.invalidate() }; return }
        val now = shadeNow()
        // Text across the line moves against it whenever it moves at all
        if (now != drawnShade || now == Shade.BOTH) super.invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val map = WallpaperContrast.current
        if (!active || map == null) {
            drawnShade = null
            super.onDraw(canvas)
            return
        }
        val shade = shadeNow() ?: Shade.LIGHT
        drawnShade = shade
        // Neither colour reads well over this patch: a stronger halo carries it
        halo = shade != Shade.BOTH && map.weak(textBox[0], textBox[1], textBox[2], textBox[3])
        drawing = true
        try {
            when (shade) {
                Shade.DARK -> drawAs(canvas, dark = true)
                Shade.LIGHT -> drawAs(canvas, dark = false)
                Shade.BOTH -> {
                    // The screen's outlines, moved into this view's own coordinates. Light text reaches a few pixels
                    // past the edge; dark text starts a few pixels before it and fades in over the light across
                    // that band ([WallpaperContrast.Map.fadeMask]).
                    val dx = (scrollX - where[0]).toFloat()
                    val dy = (scrollY - where[1]).toFloat()
                    canvas.save()
                    canvas.translate(dx, dy)
                    canvas.clipPath(map.darkWide)
                    canvas.translate(-dx, -dy)
                    drawAs(canvas, dark = true)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(dx, dy)
                    if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(map.darkNarrow)
                    else @Suppress("DEPRECATION") canvas.clipPath(map.darkNarrow, Region.Op.DIFFERENCE)
                    canvas.translate(-dx, -dy)
                    paint.shader = map.fadeShader(-dx, -dy)
                    drawAs(canvas, dark = false)
                    paint.shader = null
                    canvas.restore()
                }
            }
        } finally {
            super.setTextColor(chosenColor)
            super.setShadowLayer(chosenShadow[0], chosenShadow[1], chosenShadow[2], chosenShadowColor)
            drawing = false
        }
    }

    private var halo = false

    private fun drawAs(canvas: Canvas, dark: Boolean) {
        val alpha = Color.alpha(chosenColor)
        val r = if (halo) HALO_RADIUS * resources.displayMetrics.density else 0f
        if (dark) {
            super.setTextColor(Color.argb(alpha, 255, 255, 255))
            if (halo) super.setShadowLayer(r, 0f, 0f, Color.argb(alpha * 0xD0 / 255, 0, 0, 0))
            else super.setShadowLayer(4f, 1f, 2f, 0x80000000.toInt())
        } else {
            super.setTextColor(Color.argb(alpha, 0x22, 0x22, 0x22))
            super.setShadowLayer(if (halo) r else 3f, 0f, 0f, Color.argb(alpha, 255, 255, 255))
        }
        super.onDraw(canvas)
    }

    private companion object {
        /** The stronger halo's blur, in dp. */
        const val HALO_RADIUS = 4f
    }
}
