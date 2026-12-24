package dev.sharknado55.serenitylauncher

import android.Manifest
import android.app.WallpaperManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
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
import dev.sharknado55.serenitykit.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/** The frosted copy of the wallpaper and the colour taken from it. */
class Wallpaper(private val context: Context, private val store: Store, private val scope: CoroutineScope) {
    private val manager = WallpaperManager.getInstance(context)
    private var picked by mutableStateOf(Ink.blue)
    private var job: Job? = null

    /** Paints the whole frosted screen, aligned to the screen's top left. Null while loading. */
    var frost by mutableStateOf<Shader?>(null)
        private set

    /** The same screen hardly blurred, for liquid glass. */
    var clear by mutableStateOf<Shader?>(null)
        private set

    val liquid get() = Kit.liquid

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
            real = made.real
            frost = made.frost
            name = if (own() != null) store.wallName else ""
        }
    }

    private fun readColours(): List<Int> {
        val found = runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
        return listOfNotNull(found?.primaryColor, found?.secondaryColor, found?.tertiaryColor).map { it.toArgb() }
    }

    /** The frost is the wallpaper itself, and not only its colours. */
    var real = false
        private set

    private fun make(colours: List<Int>): Scene {
        val screen = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        return Frost.make(screen.width(), screen.height(), colours, liquid, zoom, store.blur, store.mist, ::readWallpaper)
    }

    /** How much [of] would be darkened as the wallpaper, in percent. */
    fun shade(of: Bitmap) = Frost.shade(of)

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

}
