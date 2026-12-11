package vibes.launcher.angel.contrast

import android.Manifest
import android.annotation.SuppressLint
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Text that follows the wallpaper: light where the wallpaper is dark, dark where it is light, split along the line
 * between the two. When the wallpaper (or Angel's tint over it) changes, the wallpaper is read once, sampled on a grid
 * and the outline of its dark parts traced ([ContrastField]); text then only looks up which side it is on, and text
 * that crosses the line is drawn twice, each copy clipped to its side ([ContrastTextView]).
 *
 * Reading the wallpaper needs READ_WALLPAPER_INTERNAL (PlaitOS grants it), or all-files access (storage access before
 * Android 11): Android checks nothing narrower. Without one, the whole screen gets one side, from the wallpaper's own
 * light/dark hint.
 */
object WallpaperContrast {
    private const val TAG = "WallpaperContrast"
    /** Grid points across the screen: about 14 px apart on a phone, fine enough for text, cheap to trace. */
    private const val COLUMNS = 72

    class Map(val field: ContrastField?, val wholeScreenDark: Boolean, val width: Int, val height: Int) {
        /** The dark parts' outline, in screen pixels. */
        val darkPath: Path = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            field?.outlines?.forEach { o ->
                moveTo(o[0], o[1])
                var i = 2
                while (i < o.size) { lineTo(o[i], o[i + 1]); i += 2 }
                close()
            }
        }

        fun shadeOf(left: Float, top: Float, right: Float, bottom: Float): ContrastField.Shade = field?.shadeOf(left, top, right, bottom)
            ?: if (wholeScreenDark) ContrastField.Shade.DARK else ContrastField.Shade.LIGHT
    }

    /** Where Angel keeps the wallpaper (it has one page): its start edge, as Android shows it when nobody says. */
    fun wallpaperOffsetX(context: Context) =
        if (context.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) 1f else 0f

    /** Off: text keeps the colours chosen in settings. */
    @Volatile var enabled = false
        set(value) { if (field != value) { field = value; redrawAll() } }

    /** Whether Angel's app-list tint is over the wallpaper now (it changes what text is seen against). */
    var tinted = false
        set(value) { if (field != value) { field = value; redrawAll() } }

    @Volatile private var plain: Map? = null
    @Volatile private var withTint: Map? = null
    val current: Map? get() = if (tinted) withTint else plain

    /** Whether the last reading saw the wallpaper itself (and not only its hint). */
    @Volatile var readWallpaper = false
        private set

    private val views = Collections.newSetFromMap(WeakHashMap<ContrastAware, Boolean>())
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "wallpaper-contrast").apply { isDaemon = true } }
    private var listening = false
    private var lastTint = 0
    private var generation = 0

    interface ContrastAware {
        /** The map changed, or what is behind the view may have: draw again if that changes anything. */
        fun contrastChanged()
    }

    fun register(v: ContrastAware) { views += v }
    fun unregister(v: ContrastAware) { views -= v }

    /** After the views moved (the list scrolled): each one checks whether what is behind it changed. */
    fun moved() { if (enabled) views.toList().forEach { it.contrastChanged() } }

    private fun redrawAll() = main.post { views.toList().forEach { it.contrastChanged() } }

    /** Whether Angel may read the wallpaper's pixels. */
    fun canRead(context: Context): Boolean {
        fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        return has("android.permission.READ_WALLPAPER_INTERNAL") ||
            if (Build.VERSION.SDK_INT >= 30) android.os.Environment.isExternalStorageManager() else has(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /** Where to ask for it, when [canRead] is false: the all-files access screen, or null for the storage permission. */
    fun accessIntent(context: Context): android.content.Intent? = if (Build.VERSION.SDK_INT >= 30)
        android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, android.net.Uri.parse("package:" + context.packageName))
    else null

    /** Reads the wallpaper again (in the background) with [tint] (ARGB) as Angel's app-list tint over it. */
    fun refresh(context: Context, tint: Int, force: Boolean = false) {
        val app = context.applicationContext
        if (!listening) {
            listening = true
            // A new wallpaper, or a live one whose colours changed
            WallpaperManager.getInstance(app).addOnColorsChangedListener({ _, which ->
                if (which and WallpaperManager.FLAG_SYSTEM != 0) refresh(app, lastTint, force = true)
            }, main)
        }
        if (!force && tint == lastTint && plain != null) return
        lastTint = tint
        val mine = ++generation
        worker.execute {
            val (a, b) = compute(app, tint)
            main.post {
                if (mine != generation) return@post
                plain = a; withTint = b
                redrawAll()
            }
        }
    }

    private fun screenSize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        else context.resources.displayMetrics.let { it.widthPixels to it.heightPixels }
    }

    /** The system's wallpaper zoom (config_wallpaperMaxScale, 1.1 on AOSP). */
    @SuppressLint("DiscouragedApi")
    private fun maxZoom(context: Context): Float {
        val res = android.content.res.Resources.getSystem()
        val id = res.getIdentifier("config_wallpaperMaxScale", "dimen", "android")
        return if (id != 0 && Build.VERSION.SDK_INT >= 29) runCatching { res.getFloat(id) }.getOrDefault(1f) else 1f
    }

    @SuppressLint("MissingPermission")
    private fun compute(context: Context, tint: Int): Pair<Map, Map> {
        val (w, h) = screenSize(context)
        val wm = WallpaperManager.getInstance(context)
        val bitmap = if (!canRead(context)) null else try {
            (wm.drawable as? BitmapDrawable)?.bitmap // null for a live wallpaper
        } catch (e: Exception) {
            Log.w(TAG, "cannot read the wallpaper: ${e.message}")
            null
        }
        readWallpaper = bitmap != null
        if (bitmap == null) {
            // One side for the whole screen, from the wallpaper's own hint and main colour
            val colors: WallpaperColors? = try { wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) } catch (e: Exception) { null }
            fun dark(t: Int): Boolean {
                val c = colors ?: return false
                if (Build.VERSION.SDK_INT >= 31 && (t ushr 24) < 0x40) return c.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT == 0
                return ContrastField.luminance(ContrastField.blend(c.primaryColor.toArgb(), t)) < ContrastField.THRESHOLD
            }
            return Map(null, dark(0), w, h) to Map(null, dark(tint), w, h)
        }
        val cell = w.toFloat() / COLUMNS
        val rows = (h / cell).toInt().coerceAtLeast(1)
        // The wallpaper as the system draws it (WallpaperCropper, then the window manager's offset, which Angel sets
        // with [wallpaperOffsetX]): scaled to cover the screen, from its left edge (right edge in a right-to-left language),
        // centred top to bottom
        val sample = Bitmap.createBitmap(COLUMNS * 4, rows * 4, Bitmap.Config.ARGB_8888)
        val scale = max(w.toFloat() / bitmap.width, h.toFloat() / bitmap.height)
        val rtl = context.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        val m = Matrix().apply {
            postScale(scale, scale)
            postTranslate(if (rtl) w - bitmap.width * scale else 0f, (h - bitmap.height * scale) / 2)
            // Android zooms the wallpaper in about the screen's centre while the launcher is not zoomed out (it never is)
            val zoom = maxZoom(context)
            postScale(zoom, zoom, w / 2f, h / 2f)
            postScale(sample.width.toFloat() / w, sample.height.toFloat() / h)
        }
        Canvas(sample).drawBitmap(bitmap, m, Paint(Paint.FILTER_BITMAP_FLAG))
        val px = IntArray(sample.width * sample.height)
        sample.getPixels(px, 0, sample.width, 0, 0, sample.width, sample.height)
        sample.recycle()
        fun field(t: Int): ContrastField {
            val luma = FloatArray(COLUMNS * rows)
            for (y in 0 until rows) for (x in 0 until COLUMNS) {
                var s = 0f
                for (dy in 0 until 4) for (dx in 0 until 4) {
                    val c = px[(y * 4 + dy) * sample.width + x * 4 + dx] and 0xffffff
                    s += ContrastField.luminance(if (t ushr 24 == 0) c else ContrastField.blend(c, t))
                }
                luma[y * COLUMNS + x] = s / 16
            }
            return ContrastField(COLUMNS, rows, cell, luma)
        }
        return Map(field(0), false, w, h) to Map(field(tint), false, w, h)
    }
}
