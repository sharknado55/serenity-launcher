package dev.sharknado55.serenitylauncher

import android.Manifest
import android.app.WallpaperManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

private val DEFAULT_ACCENT = Color(0xFF0A9BFF)
/** For wallpapers without a colour of their own. */
private val NEUTRAL = Color(0xFFA6B1C0)
private const val HUES = 36
private const val SHRINK = 10
/** The lightest the glass may be on average, before its white shine. */
private const val GLASS = 0.42f
/** Where glass begins to hold back bright parts. */
private const val BRIGHT = 0.46f

/** The frosted copy of the wallpaper and the colour taken from it. */
class Wallpaper(private val context: Context, private val store: Store, private val scope: CoroutineScope) {
    private val manager = WallpaperManager.getInstance(context)
    private var picked by mutableStateOf(DEFAULT_ACCENT)
    private var job: Job? = null

    /** Paints the whole frosted screen, aligned to the screen's top left. Null while loading. */
    var frost by mutableStateOf<Shader?>(null)
        private set

    /** The same screen hardly blurred, for liquid glass. */
    var clear by mutableStateOf<Shader?>(null)
        private set

    val liquid get() = Build.VERSION.SDK_INT >= 33 && store.glass && store.liquid

    /** How much a bright wallpaper has to be darkened for white words, in percent. */
    private var shade by mutableStateOf(0)
    val dim get() = max(store.dim, if (store.shade) shade else 0)

    // Android 13 and later show apps no wallpaper, so what is set here is also kept here. Never in a backup, where it would meet another phone's numbers.
    private val kept = java.io.File(context.noBackupFilesDir, "wallpaper.webp")

    /** Our copy, while it still is the wallpaper. */
    fun own() = kept.takeIf {
        store.wallId > 0 && it.exists() && manager.wallpaperInfo == null && manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM) == store.wallId
    }

    /** Which of our own wallpapers is set, or "". */
    var name by mutableStateOf("")
        private set

    /** Sets a wallpaper and keeps a copy. */
    fun put(picture: Bitmap, name: String, lock: Boolean) = put(name, { out -> picture.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 40, out) }) {
        manager.setBitmap(picture, null, true, WallpaperManager.FLAG_SYSTEM or if (lock) WallpaperManager.FLAG_LOCK else 0)
    }

    /** The same with a picture file, as it lies in a setup. */
    fun put(file: ByteArray) = put("", { it.write(file) }) { manager.setStream(file.inputStream(), null, true, WallpaperManager.FLAG_SYSTEM) }

    private fun put(name: String, write: (java.io.OutputStream) -> Unit, set: () -> Int): Boolean {
        val done = runCatching {
            val fresh = java.io.File(kept.path + ".new")
            fresh.outputStream().use(write)
            if (set() == 0) { fresh.delete(); false } else {
                val moved = fresh.renameTo(kept)
                store.wallId = if (moved) manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM) else 0
                store.wallName = name
                true
            }
        }.getOrDefault(false)
        refresh()
        return done
    }

    val accent: Color get() = if (store.accent == 0) picked else Color(store.accent)

    /** From Android 12 on, many phones show the wallpaper a little larger behind home, so that it can move back when the shade comes down. */
    @android.annotation.SuppressLint("DiscouragedApi")
    val zoom: Float = if (Build.VERSION.SDK_INT < 31) 1f else runCatching {
        val system = android.content.res.Resources.getSystem()
        system.getFloat(system.getIdentifier("config_wallpaperMaxScale", "dimen", "android"))
    }.getOrDefault(1f).coerceIn(1f, 1.5f)

    /** Whether a setup can keep it. */
    val readable get() = own() != null || Build.VERSION.SDK_INT < 33 && manager.wallpaperInfo == null && !needsPermission

    val needsPermission: Boolean
        get() = Build.VERSION.SDK_INT < 33 && manager.wallpaperInfo == null && own() == null &&
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

    init {
        manager.addOnColorsChangedListener({ _, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) refresh()
        }, Handler(Looper.getMainLooper()))
    }

    fun refresh() {
        // Asked for from any thread, but only ever one at a time.
        scope.launch { job?.cancel(); job = scope.launch { look() } }
    }

    private suspend fun look() {
        run {
            val made = withContext(Dispatchers.Default) { make(readColours()) }
            picked = made.accent
            shade = made.shade
            clear = made.clear
            frost = made.frost
            name = if (own() != null) store.wallName else ""
        }
    }

    private fun readColours(): List<Int> {
        val found = runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
        return listOfNotNull(found?.primaryColor, found?.secondaryColor, found?.tertiaryColor).map { it.toArgb() }
    }

    /**
     * The colour that stands out in these pixels. How strong a colour is counts in real strength, from grey to pure.
     * Saturation would call a nearly black pixel with a trace of blue colourful, and black and white pictures would get a made-up accent.
     */
    private fun accentFrom(pixels: IntArray): Color {
        if (pixels.isEmpty()) return DEFAULT_ACCENT
        val strength = FloatArray(HUES)
        val hsl = FloatArray(3)
        var vivid = 0
        var all = 0f
        for (p in pixels) {
            val r = p shr 16 and 0xFF
            val g = p shr 8 and 0xFF
            val b = p and 0xFF
            val chroma = (maxOf(r, g, b) - minOf(r, g, b)) / 255f
            all += chroma
            if (chroma < 0.06f) continue
            if (chroma > 0.22f) vivid++
            ColorUtils.colorToHSL(p, hsl)
            strength[(hsl[0] / 360f * HUES).toInt() % HUES] += chroma * chroma
        }
        // A small bright spot in a grey picture is enough, and so is a light tint over all of it. Less than that is grey.
        if (vivid < pixels.size * 0.008f && all / pixels.size < 0.075f) return NEUTRAL
        fun around(i: Int) = strength[(i + HUES - 1) % HUES] + strength[i] + strength[(i + 1) % HUES]
        val best = (0 until HUES).maxBy(::around)
        val near = (-1..1).associateWith { strength[(best + it + HUES) % HUES] }
        val hue = (best + 0.5f + near.entries.sumOf { (by, much) -> (by * much).toDouble() }.toFloat() / around(best).coerceAtLeast(1e-6f)) * 360f / HUES
        return Color(ColorUtils.HSLToColor(floatArrayOf((hue + 360f) % 360f, if (vivid > pixels.size * 0.05f) 0.85f else 0.65f, 0.58f)))
    }

    /** The frost is the wallpaper itself, and not only its colours. */
    @Volatile var real = false
        private set

    private class Made(val accent: Color, val frost: Shader, val clear: Shader?, val shade: Int)

    private fun make(colours: List<Int>): Made {
        val screen = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        fun shader(of: Bitmap) = BitmapShader(of, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(screen.width() / of.width.toFloat(), screen.height() / of.height.toFloat()); postScale(zoom, zoom, screen.width() / 2f, screen.height() / 2f) })
            if (Build.VERSION.SDK_INT >= 33) filterMode = BitmapShader.FILTER_MODE_LINEAR
        }
        fun picture(shrink: Int) = readWallpaper(max(1, screen.width() / shrink), max(1, screen.height() / shrink))
        val seen = picture(SHRINK)
        real = seen != null
        val small = seen ?: gradient(colours, max(1, screen.width() / SHRINK), max(1, screen.height() / SHRINK))
        val light = if (seen != null) lightness(seen) else colours.firstOrNull()?.let { ColorUtils.calculateLuminance(it).toFloat().let { l -> Math.pow(l.toDouble(), 1 / 2.2).toFloat() } } ?: 0f
        val accent = accentFrom(if (seen != null) IntArray(seen.width * seen.height).also { seen.getPixels(it, 0, seen.width, 0, 0, seen.width, seen.height) } else colours.toIntArray())
        // White words need the glass to stay well below white.
        val most = if (light > GLASS) GLASS / light else if (seen != null) 2.2f else 1f
        soften(small, if (liquid) 2 + store.mist / 20 else 1 + store.blur / 5, most)
        val clear = if (liquid && seen != null) clear(::picture, most.coerceAtMost(1f)) else null
        return Made(accent, shader(small), clear?.let(::shader), shade(light))
    }

    /** Sharp, as through clear glass, only darker when the wallpaper is bright, and softer when the user wants that. */
    private fun clear(picture: (Int) -> Bitmap?, most: Float): Bitmap? {
        if (store.mist > 0) return picture(4)?.also { soften(it, 1 + store.mist / 12, most) }
        val sharp = picture(1) ?: return null
        if (most == 1f) return sharp
        val part = (most * 255).toInt()
        Canvas(sharp).drawColor(android.graphics.Color.rgb(part, part, part), android.graphics.PorterDuff.Mode.MULTIPLY)
        return sharp
    }

    private fun shade(light: Float) = ((light - 0.5f) * 95).toInt().coerceIn(0, 42)

    /** How much [of] would be darkened as the wallpaper, in percent. */
    fun shade(of: Bitmap) = shade(lightness(Bitmap.createScaledBitmap(of, 60, 120, true)))

    /** From 0 for black to 1 for white, as the eye sees it, on average. */
    private fun lightness(of: Bitmap): Float {
        val pixels = IntArray(of.width * of.height)
        of.getPixels(pixels, 0, of.width, 0, 0, of.width, of.height)
        return pixels.sumOf { 0.299 * (it shr 16 and 0xFF) + 0.587 * (it shr 8 and 0xFF) + 0.114 * (it and 0xFF) }.toFloat() / pixels.size / 255f
    }

    /** Live wallpapers and phones that refuse access give null. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun readWallpaper(w: Int, h: Int): Bitmap? {
        val own = own()?.let { android.graphics.BitmapFactory.decodeFile(it.path) }
        // From Android 13 on, apps get the phone's default picture instead of the real one.
        if (own == null && (Build.VERSION.SDK_INT >= 33 || manager.wallpaperInfo != null)) return null
        val drawable = own?.let { android.graphics.drawable.BitmapDrawable(context.resources, it) } ?: runCatching { manager.drawable }.getOrNull() ?: return null
        val iw = drawable.intrinsicWidth
        val ih = drawable.intrinsicHeight
        if (iw <= 0 || ih <= 0) return null
        // Shrink in halves: one big step would skip pixels and make thin lines flicker out.
        var steps = 1
        val scale = max(w / iw.toFloat(), h / ih.toFloat())
        while (steps * scale < 0.5f && steps < 16) steps *= 2
        var bw = w * steps
        var bh = h * steps
        var bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val dw = (iw * scale * steps).toInt()
        val dh = (ih * scale * steps).toInt()
        drawable.setBounds((bw - dw) / 2, (bh - dh) / 2, (bw + dw) / 2, (bh + dh) / 2)
        drawable.draw(Canvas(bitmap))
        if (own == null) manager.forgetLoadedWallpaper()
        while (bw > w) {
            bw /= 2
            bh /= 2
            bitmap = Bitmap.createScaledBitmap(bitmap, bw, bh, true)
        }
        return bitmap.copy(Bitmap.Config.ARGB_8888, true)
    }

    private fun gradient(colours: List<Int>, w: Int, h: Int): Bitmap {
        val stops = (colours.ifEmpty { listOf(0xFF16283F.toInt()) } + 0xFF0A0E14.toInt())
            .map { ColorUtils.blendARGB(it, 0xFF0A0E14.toInt(), 0.5f) }.toIntArray()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), stops, null, Shader.TileMode.CLAMP)
        }
        Canvas(bitmap).drawPaint(paint)
        return bitmap
    }

    /** Three box blurs look like a real one. Then dark wallpapers are lifted so the glass can glow. */
    private fun soften(bitmap: Bitmap, radius: Int, most: Float) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val channel = Array(3) { c -> FloatArray(w * h) { (pixels[it] shr (16 - 8 * c) and 0xFF).toFloat() } }
        for (values in channel) repeat(3) {
            blurLines(values, h, w, 1, w, radius)
            blurLines(values, w, h, w, 1, radius)
        }
        val light = FloatArray(w * h) { max(channel[0][it], max(channel[1][it], channel[2][it])) }
        light.sort()
        val lift = (165f / light[(light.size * 0.95f).toInt()].coerceAtLeast(1f)).coerceIn(minOf(1f, most), most)
        for (i in pixels.indices) {
            // The brightest parts are held back, so white words can be read on them too.
            val bright = (0.299f * channel[0][i] + 0.587f * channel[1][i] + 0.114f * channel[2][i]) * lift / 255f
            val held = if (bright > BRIGHT) lift * (BRIGHT + (bright - BRIGHT) * 0.3f) / bright else lift
            var p = 0xFF
            for (values in channel) p = p shl 8 or (values[i] * held).toInt().coerceAtMost(255)
            pixels[i] = p
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }
}

/** Blurs a picture that may be see-through in places. */
suspend fun blurred(picture: Bitmap, radius: Int): Bitmap = coroutineScope {
    val w = picture.width
    val h = picture.height
    val pixels = IntArray(w * h)
    picture.getPixels(pixels, 0, w, 0, 0, w, h)
    // Colours count as much as they are visible, or edges would get dark rims.
    val channel = (0..3).map { c ->
        async(Dispatchers.Default) {
            val values = FloatArray(w * h) {
                val alpha = pixels[it] ushr 24
                if (c == 0) alpha.toFloat() else (pixels[it] shr (24 - 8 * c) and 0xFF) * alpha / 255f
            }
            repeat(3) {
                blurLines(values, h, w, 1, w, radius)
                blurLines(values, w, h, w, 1, radius)
            }
            values
        }
    }.awaitAll()
    for (i in pixels.indices) {
        val alpha = channel[0][i]
        var p = alpha.toInt().coerceIn(0, 255)
        for (c in 1..3) p = p shl 8 or (if (alpha < 1f) 0 else (channel[c][i] * 255f / alpha).toInt().coerceIn(0, 255))
        pixels[i] = p
    }
    Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

private fun blurLines(values: FloatArray, lines: Int, length: Int, step: Int, next: Int, radius: Int) {
    val line = FloatArray(length)
    for (n in 0 until lines) {
        val start = n * next
        for (i in 0 until length) line[i] = values[start + i * step]
        var sum = 0f
        for (i in -radius..radius) sum += line[i.coerceIn(0, length - 1)]
        for (i in 0 until length) {
            values[start + i * step] = sum / (2 * radius + 1)
            sum += line[(i + radius + 1).coerceAtMost(length - 1)] - line[(i - radius).coerceAtLeast(0)]
        }
    }
}
