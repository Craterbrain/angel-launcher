package vibes.launcher.angel.contrast

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Region
import android.os.Build
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import vibes.launcher.angel.contrast.ContrastField.Shade

/**
 * Text drawn over the wallpaper ([WallpaperContrast]): white with a dark shadow on dark parts, dark with a light glow
 * on light parts, a stronger halo where neither reads well, and both colours split along a hard edge it crosses (dark
 * fading in over light across a few pixels). Its own colour's opacity is kept. With [WallpaperContrast.enabled] off,
 * or [followsWallpaper] false, it is a plain TextView.
 */
class ContrastTextView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null, defStyle: Int = android.R.attr.textViewStyle) :
    AppCompatTextView(context, attrs, defStyle), WallpaperContrast.ContrastAware {

    /** False for text that is not over the wallpaper (the search page's list). */
    var followsWallpaper = true
        set(value) { field = value; invalidate() }

    private var drawing = false
    private var chosenColor = currentTextColor
    private var chosenRadius = shadowRadius
    private var chosenDx = shadowDx
    private var chosenDy = shadowDy
    private var chosenShadowColor = shadowColor

    // The last decision, for the map and text position it was made for: moving without crossing anything costs nothing
    private var decidedMap: WallpaperContrast.Map? = null
    private var decidedStep = 0f
    private val decidedBox = FloatArray(4)
    private var decision = -1
    private var drawnDecision = -1
    private val where = IntArray(2)

    private val active get() = followsWallpaper && WallpaperContrast.enabled && WallpaperContrast.current != null

    override fun setTextColor(color: Int) {
        if (!drawing) chosenColor = color
        super.setTextColor(color)
    }

    override fun setShadowLayer(radius: Float, dx: Float, dy: Float, color: Int) {
        if (!drawing) { chosenRadius = radius; chosenDx = dx; chosenDy = dy; chosenShadowColor = color }
        super.setShadowLayer(radius, dx, dy, color)
    }

    // Changing the colour while drawing must not ask for another frame
    override fun invalidate() { if (!drawing) super.invalidate() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); WallpaperContrast.register(this) }
    override fun onDetachedFromWindow() { WallpaperContrast.unregister(this); super.onDetachedFromWindow() }

    /** The decision for where the text is now: the text's own rectangle (not the view's: a name's row is wider). */
    private fun decide(map: WallpaperContrast.Map): Int {
        getLocationOnScreen(where)
        var left = 0f
        var right = width.toFloat()
        var top = 0f
        var bottom = height.toFloat()
        val l = layout
        if (l != null && l.lineCount > 0) {
            left = Float.MAX_VALUE; right = -Float.MAX_VALUE
            for (i in 0 until l.lineCount) { left = minOf(left, l.getLineLeft(i)); right = maxOf(right, l.getLineRight(i)) }
            left += totalPaddingLeft - scrollX; right += totalPaddingLeft - scrollX
            top = (totalPaddingTop + l.getLineTop(0) - scrollY).toFloat()
            bottom = (totalPaddingTop + l.getLineBottom(l.lineCount - 1) - scrollY).toFloat()
            if (right <= left) { left = 0f; right = width.toFloat() }
        }
        val a = where[0] + left; val b = where[1] + top; val c = where[0] + right; val d = where[1] + bottom
        if (map !== decidedMap || ContrastField.splitStep != decidedStep || a != decidedBox[0] || b != decidedBox[1] || c != decidedBox[2] || d != decidedBox[3]) {
            decidedMap = map
            decidedStep = ContrastField.splitStep
            decidedBox[0] = a; decidedBox[1] = b; decidedBox[2] = c; decidedBox[3] = d
            decision = map.decide(a, b, c, d)
        }
        return decision
    }

    override fun contrastChanged() {
        val map = WallpaperContrast.current
        if (!active || map == null) { if (drawnDecision != -1) super.invalidate(); return }
        val now = decide(map)
        // Text split along an edge moves against it whenever it moves at all
        if (now != drawnDecision || ContrastField.shadeOf(now) == Shade.BOTH) super.invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val map = WallpaperContrast.current
        if (!active || map == null) {
            drawnDecision = -1
            super.onDraw(canvas)
            return
        }
        val decision = decide(map)
        drawnDecision = decision
        val halo = decision and ContrastField.WEAK != 0
        drawing = true
        try {
            when (ContrastField.shadeOf(decision)) {
                Shade.DARK -> drawAs(canvas, light = true, halo)
                Shade.LIGHT -> drawAs(canvas, light = false, halo)
                Shade.BOTH -> {
                    // The screen's outlines moved into this view's coordinates. Light text reaches a few pixels past
                    // the edge; dark text starts a few pixels before it and fades in over the light (the fade mask).
                    val dx = (scrollX - where[0]).toFloat()
                    val dy = (scrollY - where[1]).toFloat()
                    canvas.save()
                    canvas.translate(dx, dy)
                    canvas.clipPath(map.darkWide)
                    canvas.translate(-dx, -dy)
                    drawAs(canvas, light = true, halo = false)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(dx, dy)
                    if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(map.darkNarrow)
                    else @Suppress("DEPRECATION") canvas.clipPath(map.darkNarrow, Region.Op.DIFFERENCE)
                    canvas.translate(-dx, -dy)
                    paint.shader = map.fadeShader(-dx, -dy)
                    drawAs(canvas, light = false, halo = false)
                    paint.shader = null
                    canvas.restore()
                }
            }
        } finally {
            super.setTextColor(chosenColor)
            super.setShadowLayer(chosenRadius, chosenDx, chosenDy, chosenShadowColor)
            drawing = false
        }
    }

    // This is one text pass inside onDraw. Calling draw would start the entire view draw again.
    @SuppressLint("WrongCall")
    private fun drawAs(canvas: Canvas, light: Boolean, halo: Boolean) {
        val alpha = Color.alpha(chosenColor)
        val r = HALO_RADIUS * resources.displayMetrics.density
        if (light) {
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
