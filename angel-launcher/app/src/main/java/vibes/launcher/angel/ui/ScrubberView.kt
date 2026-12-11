package vibes.launcher.angel.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.exp
import kotlin.math.abs

class ScrubberView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), vibes.launcher.angel.contrast.WallpaperContrast.ContrastAware {

    // Letters that follow the wallpaper (contrast/WallpaperContrast): light on dark parts, dark on light ones
    private val where = IntArray(2)
    /** False while something else covers the wallpaper behind the letters (the search page). */
    var followsWallpaper = true
        set(value) { if (field != value) { field = value; invalidate() } }
    override fun contrastChanged() = invalidate()
    override fun onAttachedToWindow() { super.onAttachedToWindow(); vibes.launcher.angel.contrast.WallpaperContrast.register(this) }
    override fun onDetachedFromWindow() { vibes.launcher.angel.contrast.WallpaperContrast.unregister(this); super.onDetachedFromWindow() }

    /** Draws [text] at ([x], [y]) with [p], in the wallpaper's contrasting colours when that is on. */
    private fun drawLetter(canvas: Canvas, text: String, x: Float, y: Float, p: Paint, alpha: Int) {
        val map = vibes.launcher.angel.contrast.WallpaperContrast.current
        if (!followsWallpaper || !vibes.launcher.angel.contrast.WallpaperContrast.enabled || map == null) { canvas.drawText(text, x, y, p); return }
        val half = p.measureText(text) / 2
        val shade = vibes.launcher.angel.contrast.ContrastField.shadeOf(
            map.decide(where[0] + x - half, where[1] + y + p.ascent(), where[0] + x + half, where[1] + y + p.descent()))
        val keepColor = p.color
        fun side(dark: Boolean) {
            if (dark) { p.color = Color.argb(alpha, 255, 255, 255); p.setShadowLayer(2f, 1f, 1f, 0x80000000.toInt()) }
            else { p.color = Color.argb(alpha, 0x22, 0x22, 0x22); p.setShadowLayer(3f, 0f, 0f, Color.argb(alpha, 255, 255, 255)) }
            canvas.drawText(text, x, y, p)
        }
        when (shade) {
            vibes.launcher.angel.contrast.ContrastField.Shade.DARK -> side(true)
            vibes.launcher.angel.contrast.ContrastField.Shade.LIGHT -> side(false)
            vibes.launcher.angel.contrast.ContrastField.Shade.BOTH -> {
                // Light up to a little past the edge, dark from a little before it, fading in over the light
                canvas.save(); canvas.translate(-where[0].toFloat(), -where[1].toFloat()); canvas.clipPath(map.darkWide)
                canvas.translate(where[0].toFloat(), where[1].toFloat()); side(true); canvas.restore()
                canvas.save(); canvas.translate(-where[0].toFloat(), -where[1].toFloat())
                if (android.os.Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(map.darkNarrow)
                else @Suppress("DEPRECATION") canvas.clipPath(map.darkNarrow, android.graphics.Region.Op.DIFFERENCE)
                canvas.translate(where[0].toFloat(), where[1].toFloat())
                p.shader = map.fadeShader(where[0].toFloat(), where[1].toFloat())
                side(false); p.shader = null; canvas.restore()
            }
        }
        p.color = keepColor
        if (p === apexPaint) p.setShadowLayer(4f, 2f, 2f, Color.parseColor("#80000000"))
        else p.setShadowLayer(2f, 1f, 1f, Color.parseColor("#80000000"))
    }

    private val letters = listOf("☆", "#") + ('A'..'Z').map { it.toString() } + listOf("○")
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 14f * resources.displayMetrics.density
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setShadowLayer(2f, 1f, 1f, Color.parseColor("#80000000"))
    }
    
    private val apexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#80FFFFFF") // Faded white
        textAlign = Paint.Align.CENTER
        textSize = 64f * resources.displayMetrics.density // Large
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setShadowLayer(4f, 2f, 2f, Color.parseColor("#80000000"))
    }
    
    private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#40FFFFFF") // Translucent white
        style = Paint.Style.FILL
    }

    fun setTextColor(color: Int, opacity: Float = 1.0f) {
        val alpha = (opacity.coerceIn(0f, 1f) * 255).toInt()
        paint.color = androidx.core.graphics.ColorUtils.setAlphaComponent(color, alpha)
        val apexAlpha = (opacity.coerceIn(0f, 1f) * 0.5f * 255).toInt()
        apexPaint.color = androidx.core.graphics.ColorUtils.setAlphaComponent(color, apexAlpha)
        invalidate()
    }

    var onLetterSelected: ((String) -> Unit)? = null
    var onInteractionStarted: (() -> Unit)? = null
    var onInteractionEnded: (() -> Unit)? = null
    
    var isActive = false
        private set
        
    private var lastSelectedIndex = -1
    
    // Wave animation variables
    private var touchY: Float? = null
    private var waveAmplitude: Float = 0f
    private val maxAmplitude = 60f * resources.displayMetrics.density
    private val waveSpread = (150f * resources.displayMetrics.density).let { it * it } // Pre-squared
    
    private var animator: ValueAnimator? = null



    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        getLocationOnScreen(where)
        
        val startY = height * (2f / 7f)
        val usableHeight = height * (4f / 7f)
        val itemHeight = usableHeight / letters.size
        val screenWidth = resources.displayMetrics.widthPixels
        val baseX = width - (screenWidth * 0.03f) // Right aligned (3% of screen width)
        

        for (i in letters.indices) {
            val y = startY + (i * itemHeight) + (itemHeight / 2) - ((paint.descent() + paint.ascent()) / 2)
            var x = baseX
            
            if (isActive) {
                touchY?.let { ty ->
                    val distance = abs(startY + (i * itemHeight) + (itemHeight / 2) - ty)
                    // Gaussian bell curve for horizontal offset
                    val offset = waveAmplitude * exp(-(distance * distance) / waveSpread)
                    x -= offset // Shift left
                }
            }
            
            drawLetter(canvas, letters[i], x, y, paint, Color.alpha(paint.color))
        }
        
        // Draw apex character if active
        if (isActive && touchY != null && waveAmplitude > 0 && lastSelectedIndex in letters.indices) {
            val letter = letters[lastSelectedIndex]
            val apexX = baseX - maxAmplitude - (50f * resources.displayMetrics.density) // Further left
            drawLetter(canvas, letter, apexX, touchY!! - ((apexPaint.descent() + apexPaint.ascent()) / 2), apexPaint, Color.alpha(apexPaint.color))
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || visibility != View.VISIBLE) {
            return false
        }
        val startY = height * (2f / 7f)
        val usableHeight = height * (4f / 7f)
        val endY = startY + usableHeight

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                if (event.y < startY || event.y > endY) {
                    return false // Ignore touches outside the 4/7 scrubber area
                }
                if (!isActive) {
                    isActive = true
                    onInteractionStarted?.invoke()
                }
                handleTouch(event, startY, usableHeight)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                handleTouch(event, startY, usableHeight)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isActive) {
                    isActive = false
                    onInteractionEnded?.invoke()
                }
                lastSelectedIndex = -1
                animator = ValueAnimator.ofFloat(waveAmplitude, 0f).apply {
                    duration = 200
                    addUpdateListener { anim ->
                        waveAmplitude = anim.animatedValue as Float
                        if (waveAmplitude == 0f) {
                            touchY = null
                        }
                        invalidate()
                    }
                    start()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
    
    private fun handleTouch(event: MotionEvent, startY: Float, usableHeight: Float) {
        animator?.cancel()
        waveAmplitude = maxAmplitude
        val y = event.y.coerceIn(startY, startY + usableHeight)
        touchY = y
        
        val itemHeight = usableHeight / letters.size
        var index = ((y - startY) / itemHeight).toInt()
        index = index.coerceIn(0, letters.size - 1)
        
        if (index != lastSelectedIndex) {
            lastSelectedIndex = index
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onLetterSelected?.invoke(letters[index])
        }
        invalidate()
    }
}
