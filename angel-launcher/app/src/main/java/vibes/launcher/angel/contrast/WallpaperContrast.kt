package vibes.launcher.angel.contrast

import android.Manifest
import android.annotation.SuppressLint
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import android.view.View
import android.view.WindowManager
import java.io.File
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Text that follows the wallpaper: light on its dark parts, dark on its light parts, split along hard edges
 * ([ContrastField] decides; [ContrastTextView] and the letter scrubber draw).
 *
 * When it runs: the wallpaper is read (decoded, sampled on a grid, analysed) only when it is new (its ID changes,
 * which Android does on every set and re-crop; or a live wallpaper's colours change) or the screen changed size or
 * direction. Angel hears of a new wallpaper at once (the wallpaper-changed broadcast and the colours callback) and
 * also checks each time it comes back, since neither is always delivered. A new tint over the app list (dark mode,
 * the user's colour) only recomputes the tinted map, from the samples kept in memory. Nothing runs otherwise.
 *
 * Reading the wallpaper needs READ_WALLPAPER_INTERNAL (PlaitOS grants it), or all-files access (storage access before
 * Android 11): Android checks nothing narrower. Without either, the whole screen gets one shade, from the wallpaper's
 * own light/dark hint.
 */
object WallpaperContrast {
    /** `adb shell setprop log.tag.WallpaperContrast DEBUG` logs how long each reading takes. */
    private const val TAG = "WallpaperContrast"
    /** Grid points across the screen: about 14 px apart on a phone, fine enough for text, cheap to analyse. */
    private const val COLUMNS = 72
    /** Pixels sampled across each grid cell (each way): how finely an edge is placed within a cell. */
    private const val SUB = 7
    /** Of the saved map (see [save]). */
    private const val VERSION = 6
    /** The fade mask's blur radius in its pixels (2 on screen each): a 10-pixel ramp on screen. */
    private const val MASK_BLUR = 2

    /** One reading of the screen's wallpaper: a map without and with Angel's tint. */
    class Map(val field: ContrastField?, val wholeScreenDark: Boolean, val width: Int, val height: Int) {
        /** The dark parts' outline, in screen pixels, and the same a few pixels larger and smaller (the fade band). */
        val darkPath: Path = path(field?.outlines)
        val darkWide: Path = path(field?.outlinesWide)
        val darkNarrow: Path = path(field?.outlinesNarrow)

        /**
         * Where dark text shows, softened across the edge: opaque on the light parts, clear on the dark ones, a ramp
         * of about 10 px between. Half the screen's size. Made on the worker ([prepare]) before any text needs it.
         */
        val fadeMask: Bitmap? by lazy { field?.let { makeMask(darkPath, width, height) } }

        fun prepare() { fadeMask }

        /** [fadeMask] as a shader for text drawn at [x], [y] on screen (where the view's own coordinates start). */
        fun fadeShader(x: Float, y: Float): android.graphics.Shader? = fadeMask?.let {
            android.graphics.BitmapShader(it, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(2f, 2f); postTranslate(-x, -y) })
            }
        }

        /** [ContrastField.decide] for a screen rectangle; with no reading, the whole screen's shade. */
        fun decide(left: Float, top: Float, right: Float, bottom: Float): Int = field?.decide(left, top, right, bottom)
            ?: (if (wholeScreenDark) ContrastField.Shade.DARK else ContrastField.Shade.LIGHT).ordinal

        private fun path(outlines: List<FloatArray>?) = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            outlines?.forEach { o ->
                moveTo(o[0], o[1])
                var i = 2
                while (i < o.size) { lineTo(o[i], o[i + 1]); i += 2 }
                close()
            }
        }
    }

    interface ContrastAware {
        /** The map changed, or what is behind the view may have: draw again if that changes anything. */
        fun contrastChanged()
    }

    /** Off: text keeps the colours chosen in settings. */
    @Volatile var enabled = false
        set(value) { if (field != value) { field = value; redrawAll() } }

    /**
     * How strong a boundary must be for text to split along it, 0..1 (the setting): 0 splits at every boundary, 1 needs
     * a contrast ratio of [ContrastField.MAX_SPLIT_STEP] between its sides ([ContrastField.splitStep]). Main thread.
     */
    var strictness: Float
        get() = (ContrastField.splitStep - 1f) / (ContrastField.MAX_SPLIT_STEP - 1f)
        set(value) {
            val step = 1f + value.coerceIn(0f, 1f) * (ContrastField.MAX_SPLIT_STEP - 1f)
            if (ContrastField.splitStep != step) { ContrastField.splitStep = step; redrawAll() }
        }

    /** Whether Angel's app-list tint is over the wallpaper now (it changes what text is seen against). */
    var tinted = false
        set(value) { if (field != value) { field = value; redrawAll() } }

    @Volatile private var plain: Map? = null
    @Volatile private var withTint: Map? = null
    val current: Map? get() = if (tinted) withTint else plain

    private val views = Collections.newSetFromMap(WeakHashMap<ContrastAware, Boolean>())
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "wallpaper-contrast").apply { isDaemon = true } }
    private var listening = false
    /** What the maps were made from: the wallpaper and screen ([key]), and the tint. Main thread only. */
    private var madeFor: String? = null
    private var madeWithTint = 0
    private var generation = 0
    /** The last reading's samples (screen layout, sRGB), kept for a tint-only change. Worker thread only. */
    private var samples: IntArray? = null
    private var sampleRows = 0
    private var workerPlain: Map? = null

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
    fun accessIntent(context: Context): Intent? = if (Build.VERSION.SDK_INT >= 30)
        Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, android.net.Uri.parse("package:" + context.packageName))
    else null

    /** Where Angel keeps the wallpaper (it has one page): its start edge, as Android shows it when nobody says. */
    fun wallpaperOffsetX(context: Context) = if (rtl(context)) 1f else 0f

    private fun rtl(context: Context) = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    /**
     * What a reading depends on: the wallpaper (its ID, and its colours for a live one that changes them), the screen
     * size and direction, and whether the pixels may be read. Cheap: no image is decoded.
     */
    private fun key(context: Context): String {
        val wm = WallpaperManager.getInstance(context)
        val id = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)
        val colors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            runCatching { wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()?.let { c ->
                listOfNotNull(c.primaryColor, c.secondaryColor, c.tertiaryColor).joinToString(",") { Integer.toHexString(it.toArgb()) }
            }
        } else null
        val (w, h) = screenSize(context)
        return "$id|$colors|${w}x$h|${rtl(context)}|${canRead(context)}"
    }

    /**
     * Brings the maps up to date: reads the wallpaper again if it or the screen changed, recomputes the tinted map if
     * only [tint] (ARGB; null: the last one) changed, and does nothing otherwise. Call it whenever Angel comes back.
     */
    fun refresh(context: Context, tint: Int? = null) {
        val app = context.applicationContext
        listen(app)
        val key = key(app)
        val t = tint ?: madeWithTint
        if (key == madeFor && t == madeWithTint) return
        val readSavedMaps = madeFor == null
        val wallpaperChanged = key != madeFor
        madeFor = key
        madeWithTint = t
        val mine = ++generation
        val storedKey = "$key|$t"
        worker.execute {
            val started = android.os.SystemClock.elapsedRealtime()
            if (readSavedMaps) {
                load(app, storedKey)?.let { (a, b) ->
                    a.prepare(); b.prepare()
                    main.post {
                        if (mine != generation) return@post
                        plain = a; withTint = b
                        redrawAll()
                    }
                }
            }
            val a = if (wallpaperChanged || workerPlain == null) {
                read(app)
                map(app, 0).also { workerPlain = it }
            } else {
                checkNotNull(workerPlain)
            }
            val b = if (t ushr 24 == 0) a else map(app, t)
            a.prepare(); b.prepare()
            if (android.util.Log.isLoggable(TAG, android.util.Log.DEBUG)) android.util.Log.d(TAG,
                "${if (wallpaperChanged) "read the wallpaper" else "new tint"} in ${android.os.SystemClock.elapsedRealtime() - started} ms")
            main.post {
                if (mine != generation) return@post
                plain = a; withTint = b
                redrawAll()
                worker.execute { save(app, a, b, storedKey) }
            }
        }
    }

    /** Angel is told when the wallpaper changes: the broadcast (sent on every set) and the colours callback. */
    private fun listen(app: Context) {
        if (listening) return
        listening = true
        val again = Runnable { refresh(app) }
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) { main.post(again) }
        }, @Suppress("DEPRECATION") IntentFilter(Intent.ACTION_WALLPAPER_CHANGED))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            WallpaperManager.getInstance(app).addOnColorsChangedListener({ _, which ->
                if (which and WallpaperManager.FLAG_SYSTEM != 0) main.post(again)
            }, main)
        }
    }

    // ---------------------------------------------------------------- reading (worker thread)

    /** Decodes the wallpaper and samples it as the screen shows it into [samples]; null when it cannot be read. */
    @SuppressLint("MissingPermission")
    private fun read(context: Context) {
        samples = null
        if (!canRead(context)) return
        val wm = WallpaperManager.getInstance(context)
        val bitmap = runCatching { (wm.drawable as? BitmapDrawable)?.bitmap }.getOrNull() // null for a live wallpaper
        if (bitmap == null) return
        val (w, h) = screenSize(context)
        val cell = w.toFloat() / COLUMNS
        val rows = (h / cell).toInt().coerceAtLeast(1)
        // As the system draws it (WallpaperCropper, then the window manager's offset, which Angel sets with
        // [wallpaperOffsetX]): scaled to cover the screen from its start edge, centred top to bottom, then zoomed
        // about the screen's centre while the launcher is not zoomed out (it never is)
        val sample = Bitmap.createBitmap(COLUMNS * SUB, rows * SUB, Bitmap.Config.ARGB_8888)
        val scale = max(w.toFloat() / bitmap.width, h.toFloat() / bitmap.height)
        val zoom = maxZoom()
        val m = Matrix().apply {
            postScale(scale, scale)
            postTranslate(if (rtl(context)) w - bitmap.width * scale else 0f, (h - bitmap.height * scale) / 2)
            postScale(zoom, zoom, w / 2f, h / 2f)
            postScale(sample.width.toFloat() / w, sample.height.toFloat() / h)
        }
        Canvas(sample).drawBitmap(bitmap, m, Paint(Paint.FILTER_BITMAP_FLAG))
        val px = IntArray(sample.width * sample.height)
        sample.getPixels(px, 0, sample.width, 0, 0, sample.width, sample.height)
        sample.recycle()
        // Android keeps the decoded wallpaper (tens of MB) for the next caller; Angel needs it no more
        wm.forgetLoadedWallpaper()
        samples = px
        sampleRows = rows
    }

    /** A map from [samples] with [tint] over them; the whole screen's hint when there are none. */
    private fun map(context: Context, tint: Int): Map {
        val (w, h) = screenSize(context)
        val px = samples ?: return Map(null, hintDark(context, tint), w, h)
        val rows = sampleRows
        val sw = COLUMNS * SUB
        val sh = rows * SUB
        // Luminance per sampled pixel (table lookups, no pow), and its square root (about lightness) for the tensor
        val lum = FloatArray(px.size)
        val root = FloatArray(px.size)
        for (k in px.indices) {
            val c = if (tint ushr 24 == 0) px[k] else ContrastField.blend(px[k], tint)
            val l = ContrastField.luminance(c)
            lum[k] = l
            root[k] = kotlin.math.sqrt(l)
        }
        val n = COLUMNS * rows
        val darkness = FloatArray(n); val luma = FloatArray(n); val lo = FloatArray(n); val hi = FloatArray(n)
        val jxx = FloatArray(n); val jyy = FloatArray(n); val jxy = FloatArray(n)
        val block = FloatArray(SUB * SUB)
        for (y in 0 until rows) for (x in 0 until COLUMNS) {
            val i = y * COLUMNS + x
            var dark = 0
            var sum = 0f
            var sxx = 0f; var syy = 0f; var sxy = 0f
            for (dy in 0 until SUB) for (dx in 0 until SUB) {
                val px0 = x * SUB + dx
                val py0 = y * SUB + dy
                val l = lum[py0 * sw + px0]
                block[dy * SUB + dx] = l
                sum += l
                if (l < ContrastField.THRESHOLD) dark++
                // central differences, across cell borders too
                val gx = (root[py0 * sw + minOf(px0 + 1, sw - 1)] - root[py0 * sw + maxOf(px0 - 1, 0)]) / 2
                val gy = (root[minOf(py0 + 1, sh - 1) * sw + px0] - root[maxOf(py0 - 1, 0) * sw + px0]) / 2
                sxx += gx * gx; syy += gy * gy; sxy += gx * gy
            }
            block.sort()
            darkness[i] = dark / (SUB * SUB).toFloat()
            luma[i] = sum / (SUB * SUB)
            lo[i] = block[(SUB * SUB - 1) / 10]
            hi[i] = block[(SUB * SUB - 1) * 9 / 10]
            jxx[i] = sxx; jyy[i] = syy; jxy[i] = sxy
        }
        return Map(ContrastField.fromSamples(COLUMNS, rows, w.toFloat() / COLUMNS, darkness, luma, lo, hi, jxx, jyy, jxy, SUB), false, w, h)
    }

    /** Without the pixels: the wallpaper's own light/dark hint, or its main colour under a strong tint. */
    private fun hintDark(context: Context, tint: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return false
        val c: WallpaperColors = runCatching { WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }
            .getOrNull() ?: return false
        if (Build.VERSION.SDK_INT >= 31 && (tint ushr 24) < 0x40) return c.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT == 0
        return ContrastField.luminance(ContrastField.blend(c.primaryColor.toArgb(), tint)) < ContrastField.THRESHOLD
    }

    private fun screenSize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        else context.resources.displayMetrics.let { it.widthPixels to it.heightPixels }
    }

    /** The system's wallpaper zoom (config_wallpaperMaxScale, 1.1 on AOSP). */
    @SuppressLint("DiscouragedApi")
    private fun maxZoom(): Float {
        val res = android.content.res.Resources.getSystem()
        val id = res.getIdentifier("config_wallpaperMaxScale", "dimen", "android")
        return if (id != 0 && Build.VERSION.SDK_INT >= 29) runCatching { res.getFloat(id) }.getOrDefault(1f) else 1f
    }

    private fun makeMask(darkPath: Path, width: Int, height: Int): Bitmap {
        val mw = (width + 1) / 2
        val mh = (height + 1) / 2
        val mask = Bitmap.createBitmap(mw, mh, Bitmap.Config.ALPHA_8)
        val canvas = Canvas(mask)
        canvas.drawColor(0xFF000000.toInt())
        canvas.scale(0.5f, 0.5f)
        canvas.drawPath(darkPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        })
        val px = ByteArray(mw * mh)
        mask.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(px))
        boxBlur(px, mw, mh, MASK_BLUR)
        mask.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(px))
        return mask
    }

    /** A box blur of [r] pixels each way, rows then columns, in place (running sums: the same cost for any [r]). */
    private fun boxBlur(px: ByteArray, w: Int, h: Int, r: Int) {
        val line = IntArray(maxOf(w, h))
        val n = 2 * r + 1
        fun pass(count: Int, length: Int, at: (Int, Int) -> Int) {
            for (a in 0 until count) {
                for (b in 0 until length) line[b] = px[at(a, b)].toInt() and 0xff
                var s = 0
                for (k in -r..r) s += line[k.coerceIn(0, length - 1)]
                for (b in 0 until length) {
                    px[at(a, b)] = (s / n).toByte()
                    s += line[(b + r + 1).coerceAtMost(length - 1)] - line[(b - r).coerceAtLeast(0)]
                }
            }
        }
        pass(h, w) { y, x -> y * w + x }
        pass(w, h) { x, y -> y * w + x }
    }

    // ---------------------------------------------------------------- the last maps, for the next start

    private fun store(context: Context) = File(context.noBackupFilesDir, "wallpaper_contrast.bin")

    /** The grid's numbers only, nothing of the picture itself. */
    private fun save(context: Context, a: Map, b: Map, key: String) = runCatching {
        java.io.DataOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream(store(context)))).use { out ->
            out.writeInt(VERSION)
            out.writeUTF(key)
            for (m in listOf(a, b)) {
                out.writeInt(m.width); out.writeInt(m.height); out.writeBoolean(m.wholeScreenDark)
                val f = m.field
                out.writeBoolean(f != null)
                if (f != null) out.writeContrastField(f)
            }
        }
    }

    /** The saved maps, if they were made for [key] (this wallpaper on this screen). */
    private fun load(context: Context, key: String): Pair<Map, Map>? = runCatching {
        java.io.DataInputStream(java.io.BufferedInputStream(java.io.FileInputStream(store(context)))).use { input ->
            if (input.readInt() != VERSION || input.readUTF() != key) return null
            fun one(): Map {
                val mw = input.readInt(); val mh = input.readInt(); val dark = input.readBoolean()
                val field = if (input.readBoolean()) input.readContrastField() else null
                return Map(field, dark, mw, mh)
            }
            one() to one()
        }
    }.getOrNull()
}
