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
    /** Of the saved map (see save). */
    private const val VERSION = 5
    /** The mask's blur radius in its pixels (2 on screen each): a 5-pixel box, a 10-pixel ramp on screen. */
    private const val MASK_BLUR = 2

    /** A box blur of [r] pixels each way, rows then columns, in place. */
    private fun boxBlur(px: ByteArray, w: Int, h: Int, r: Int) {
        val tmp = IntArray(maxOf(w, h))
        val n = 2 * r + 1
        for (y in 0 until h) {
            for (x in 0 until w) tmp[x] = px[y * w + x].toInt() and 0xff
            for (x in 0 until w) {
                var s = 0
                for (k in -r..r) s += tmp[(x + k).coerceIn(0, w - 1)]
                px[y * w + x] = (s / n).toByte()
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) tmp[y] = px[y * w + x].toInt() and 0xff
            for (y in 0 until h) {
                var s = 0
                for (k in -r..r) s += tmp[(y + k).coerceIn(0, h - 1)]
                px[y * w + x] = (s / n).toByte()
            }
        }
    }
    /** Pixels sampled across each grid cell (each way): how finely the edge is found within a cell. */
    private const val SUB = 7

    class Map(val field: ContrastField?, val wholeScreenDark: Boolean, val width: Int, val height: Int) {
        private fun path(outlines: List<FloatArray>?) = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            outlines?.forEach { o ->
                moveTo(o[0], o[1])
                var i = 2
                while (i < o.size) { lineTo(o[i], o[i + 1]); i += 2 }
                close()
            }
        }

        /** The dark parts' outline, in screen pixels. */
        val darkPath: Path = path(field?.outlines)
        /** A few pixels larger, and smaller: light text is drawn up to the first, dark text from the second on. */
        val darkWide: Path = path(field?.outlinesWide)
        val darkNarrow: Path = path(field?.outlinesNarrow)

        /**
         * Where dark text shows, softened across the edge: opaque on the light parts, clear on the dark ones, a ramp
         * of about 10 px between them. Half the screen's size, so 1 px of it is 2 on screen; made when first needed.
         */
        val fadeMask: Bitmap? by lazy {
            if (field == null) return@lazy null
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
            mask
        }

        /** [fadeMask] as a shader for text drawn at [x], [y] on screen (the view's own coordinates start there). */
        fun fadeShader(x: Float, y: Float): android.graphics.Shader? = fadeMask?.let {
            android.graphics.BitmapShader(it, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(2f, 2f); postTranslate(-x, -y) })
            }
        }

        fun shadeOf(left: Float, top: Float, right: Float, bottom: Float): ContrastField.Shade = field?.shadeOf(left, top, right, bottom)
            ?: if (wholeScreenDark) ContrastField.Shade.DARK else ContrastField.Shade.LIGHT

        /** Whether neither colour reads well over this rectangle: text there gets a stronger halo. */
        fun weak(left: Float, top: Float, right: Float, bottom: Float): Boolean = field?.weak(left, top, right, bottom) ?: false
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
    private var lastSignature: String? = null

    private fun wallpaperSignature(context: Context): String? = runCatching {
        val c = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) ?: return null
        listOfNotNull(c.primaryColor, c.secondaryColor, c.tertiaryColor).joinToString(",") { Integer.toHexString(it.toArgb()) } +
            if (Build.VERSION.SDK_INT >= 31) "|" + c.colorHints else ""
    }.getOrNull()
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
        // A new wallpaper since the last map? The colours-changed callback is not always delivered (seen on Android
        // 16), so each time Angel comes back its colours are compared too: cheap, and needs no permission
        val signature = wallpaperSignature(app)
        val newWallpaper = signature != lastSignature
        lastSignature = signature
        if (!force && !newWallpaper && tint == lastTint && plain != null) return
        // The last map straight away, so text does not start in the wrong colours while the wallpaper is read
        if (plain == null) load(app, signature)?.let { (a, b) -> plain = a; withTint = b; redrawAll() }
        lastTint = tint
        val mine = ++generation
        worker.execute {
            val (a, b) = compute(app, tint)
            main.post {
                if (mine != generation) return@post
                plain = a; withTint = b
                worker.execute { save(app, a, b, signature) }
                Log.i(TAG, "map: wallpaper read=$readWallpaper, outlines ${a.field?.outlines?.size} / ${b.field?.outlines?.size}, " +
                    "whole screen dark ${a.wholeScreenDark} / ${b.wholeScreenDark}, tint ${Integer.toHexString(tint)}")
                redrawAll()
            }
        }
    }

    /** The last maps, kept so the next start has them at once: the grid's darkness, nothing of the picture itself. */
    private fun store(context: Context) = java.io.File(context.noBackupFilesDir, "wallpaper_contrast.bin")

    private fun save(context: Context, a: Map, b: Map, signature: String?) = runCatching {
        java.io.DataOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream(store(context)))).use { out ->
            out.writeInt(VERSION)
            out.writeUTF(signature ?: "")
            for (m in listOf(a, b)) {
                out.writeInt(m.width); out.writeInt(m.height); out.writeBoolean(m.wholeScreenDark)
                val f = m.field
                out.writeBoolean(f != null)
                if (f != null) {
                    out.writeInt(f.columns); out.writeInt(f.rows); out.writeFloat(f.cell)
                    for (k in f.darkness.indices) {
                        out.writeFloat(f.darkness[k]); out.writeByte(f.kind[k].toInt()); out.writeFloat(f.lo[k]); out.writeFloat(f.hi[k])
                    }
                }
            }
        }
    }

    private fun load(context: Context, signature: String?): Pair<Map, Map>? = runCatching {
        val (w, h) = screenSize(context)
        java.io.DataInputStream(java.io.BufferedInputStream(java.io.FileInputStream(store(context)))).use { input ->
            if (input.readInt() != VERSION) return null
            if (input.readUTF() != (signature ?: "")) return null // made for another wallpaper
            fun one(): Map {
                val mw = input.readInt(); val mh = input.readInt(); val dark = input.readBoolean()
                val field = if (!input.readBoolean()) null else {
                    val c = input.readInt(); val r = input.readInt(); val cell = input.readFloat()
                    val d = FloatArray(c * r); val k = ByteArray(c * r); val lo = FloatArray(c * r); val hi = FloatArray(c * r)
                    for (i in 0 until c * r) { d[i] = input.readFloat(); k[i] = input.readByte(); lo[i] = input.readFloat(); hi[i] = input.readFloat() }
                    ContrastField(c, r, cell, d, k, lo, hi)
                }
                return Map(field, dark, mw, mh)
            }
            val a = one()
            val b = one()
            // Only for this screen size (a rotated or another screen gets a new reading)
            if (a.width != w || a.height != h) null else a to b
        }
    }.getOrNull()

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
        val sample = Bitmap.createBitmap(COLUMNS * SUB, rows * SUB, Bitmap.Config.ARGB_8888)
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
            // Luminance of every sampled pixel, and its square root (roughly lightness) for the structure tensor
            val sw = sample.width
            val sh = sample.height
            val lum = FloatArray(sw * sh)
            for (k in lum.indices) {
                val c = px[k] and 0xffffff
                lum[k] = ContrastField.luminance(if (t ushr 24 == 0) c else ContrastField.blend(c, t))
            }
            val root = FloatArray(lum.size) { kotlin.math.sqrt(lum[it]) }
            val n = COLUMNS * rows
            val darkness = FloatArray(n); val luma = FloatArray(n); val lo = FloatArray(n); val hi = FloatArray(n)
            val jxx = FloatArray(n); val jyy = FloatArray(n); val jxy = FloatArray(n)
            val block = FloatArray(SUB * SUB)
            for (y in 0 until rows) for (x in 0 until COLUMNS) {
                val i = y * COLUMNS + x
                var dark = 0
                var sum = 0f
                for (dy in 0 until SUB) for (dx in 0 until SUB) {
                    val px0 = x * SUB + dx
                    val py0 = y * SUB + dy
                    val k = py0 * sw + px0
                    val l = lum[k]
                    block[dy * SUB + dx] = l
                    sum += l
                    if (l < ContrastField.THRESHOLD) dark++
                    // central differences, across cell borders too
                    val gx = (root[py0 * sw + minOf(px0 + 1, sw - 1)] - root[py0 * sw + maxOf(px0 - 1, 0)]) / 2
                    val gy = (root[minOf(py0 + 1, sh - 1) * sw + px0] - root[maxOf(py0 - 1, 0) * sw + px0]) / 2
                    jxx[i] += gx * gx; jyy[i] += gy * gy; jxy[i] += gx * gy
                }
                block.sort()
                darkness[i] = dark / (SUB * SUB).toFloat()
                luma[i] = sum / (SUB * SUB)
                lo[i] = block[(SUB * SUB - 1) / 10]
                hi[i] = block[(SUB * SUB - 1) * 9 / 10]
            }
            return ContrastField.fromSamples(COLUMNS, rows, cell, darkness, luma, lo, hi, jxx, jyy, jxy, SUB)
        }
        return Map(field(0), false, w, h) to Map(field(tint), false, w, h)
    }
}
