package dev.sharknado55.serenitylauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.sharknado55.serenitykit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** A soft light in a [Wall]. Its place is a part of the picture, its size a part of the height. */
private class Glow(val x: Float, val y: Float, val size: Float, val colour: Long)

/** Wallpapers that come with Serenity: pictures first, then plain ones that are drawn to fit the screen. */
enum class Wall(val title: String, private val top: Long = 0, private val bottom: Long = 0, private val glows: List<Glow> = emptyList(), private val hills: List<Long> = emptyList(), private val art: Int = 0) {
    Dusk("Dusk", art = R.raw.wall_dusk),
    Dune("Dune", art = R.raw.wall_dune),
    Tide("Tide", art = R.raw.wall_tide),
    Bloom("Bloom", art = R.raw.wall_bloom),
    Ember("Ember", art = R.raw.wall_ember),
    Lagoon("Lagoon", art = R.raw.wall_lagoon),
    Graphite("Graphite", art = R.raw.wall_graphite),
    Pearl("Pearl", art = R.raw.wall_pearl),
    Night("Night", 0xFF070B14, 0xFF0B1424, listOf(Glow(0.1f, 0.72f, 0.42f, 0xFF1B5FD0), Glow(1f, 0.4f, 0.3f, 0xFF123A86))),
    Fjord("Fjord", 0xFF07171B, 0xFF0B2A2E, listOf(Glow(0.85f, 0.2f, 0.4f, 0xFF167C7E), Glow(0.1f, 0.85f, 0.38f, 0xFF1C5A78))),
    Hills("Hills", 0xFF1A2140, 0xFF6A4B66, listOf(Glow(0.7f, 0.42f, 0.3f, 0xFFD98A78)), listOf(0xFF4A3B62, 0xFF352F55, 0xFF232444, 0xFF141830)),
    Plum("Plum", 0xFF130A1C, 0xFF1D0F2B, listOf(Glow(0.2f, 0.25f, 0.4f, 0xFF6B2F8E), Glow(0.95f, 0.8f, 0.4f, 0xFF8E2F66))),
    Dawn("Dawn", 0xFFB9C6EA, 0xFFF3D3C4, listOf(Glow(0.8f, 0.55f, 0.4f, 0xFFF6B7A6), Glow(0.1f, 0.2f, 0.35f, 0xFFCDB9EC))),
    Mist("Mist", 0xFFDCE5EC, 0xFFB5C7D4, listOf(Glow(0.2f, 0.15f, 0.4f, 0xFFF4F7F9), Glow(0.9f, 0.8f, 0.4f, 0xFF93B2C4)));

    fun paint(context: Context, w: Int, h: Int): Bitmap = if (art != 0) picture(context, w, h) else draw(w, h)

    /** One that comes as a picture, cut to the shape of the screen. */
    private fun picture(context: Context, w: Int, h: Int): Bitmap {
        val whole = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.resources, art)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = max(w / info.size.width.toFloat(), h / info.size.height.toFloat())
            decoder.setTargetSize(max(w, (info.size.width * scale).toInt()), max(h, (info.size.height * scale).toInt()))
        }
        val cut = Bitmap.createBitmap(whole, (whole.width - w) / 2, (whole.height - h) / 2, w, h)
        if (w <= 700) return cut
        val bitmap = if (cut.isMutable) cut else cut.copy(Bitmap.Config.ARGB_8888, true)
        grain(bitmap)
        return bitmap
    }

    private fun draw(w: Int, h: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), top.toInt(), bottom.toInt(), Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
        for (glow in glows) {
            val colour = glow.colour.toInt() and 0xFFFFFF
            paint.shader = RadialGradient(
                glow.x * w, glow.y * h, glow.size * h,
                intArrayOf(colour or (0xE0 shl 24), colour or (0x70 shl 24), colour or (0x20 shl 24), colour), floatArrayOf(0f, 0.42f, 0.75f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawPaint(paint)
        }
        hills.forEachIndexed { index, colour ->
            val rest = h * (0.56f + 0.12f * index)
            val path = Path().apply {
                moveTo(0f, h.toFloat())
                for (step in 0..60) {
                    val x = step / 60f
                    lineTo(x * w, rest + h * (0.035f * sin(x * 4.2f + index * 2.1f) + 0.014f * sin(x * 9f + index * 1.3f)))
                }
                lineTo(w.toFloat(), h.toFloat())
                close()
            }
            val low = androidx.core.graphics.ColorUtils.blendARGB(colour.toInt(), hills.last().toInt(), 0.5f)
            paint.shader = LinearGradient(0f, rest, 0f, rest + h * 0.3f, colour.toInt(), low, Shader.TileMode.CLAMP)
            canvas.drawPath(path, paint)
        }
        if (w > 700) grain(bitmap)
        return bitmap
    }

    /** A grain too fine to see. Without it, wide soft colours show as bands. */
    private fun grain(bitmap: Bitmap) {
        val row = IntArray(bitmap.width)
        val random = java.util.Random(7)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for (x in row.indices) {
                val by = random.nextInt(5) - 2
                val p = row[x]
                fun part(shift: Int) = ((p shr shift and 0xFF) + by).coerceIn(0, 255) shl shift
                row[x] = 0xFF shl 24 or part(16) or part(8) or part(0)
            }
            bitmap.setPixels(row, 0, row.size, 0, y, row.size, 1)
        }
    }
}

/** A wallpaper being tried before it is set. [name] is empty for a photo. */
class Trial(val name: String, val load: suspend () -> Bitmap?)

/** Saves the picture without losing anything. More [effort] makes a smaller file. On Android 10, 100 stands for lossless. */
fun Bitmap.lossless(to: java.io.OutputStream, effort: Int = 60) =
    if (android.os.Build.VERSION.SDK_INT >= 30) compress(Bitmap.CompressFormat.WEBP_LOSSLESS, effort, to)
    else @Suppress("DEPRECATION") compress(Bitmap.CompressFormat.WEBP, 100, to)

/** The whole screen, with the parts under the bars. */
fun screen(context: Context): android.graphics.Rect {
    val windows = context.getSystemService(WindowManager::class.java)
    if (android.os.Build.VERSION.SDK_INT >= 30) return windows.maximumWindowMetrics.bounds
    val size = android.graphics.Point()
    @Suppress("DEPRECATION")
    windows.defaultDisplay.getRealSize(size)
    return android.graphics.Rect(0, 0, size.x, size.y)
}

/** A photo with some detail to spare, so it can be zoomed into. */
fun photo(context: Context, uri: Uri) = Trial("") {
    withContext(Dispatchers.IO) {
        runCatching {
            val screen = screen(context)
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val wide = info.size.width.toFloat()
                val tall = info.size.height.toFloat()
                // Android refuses to draw a picture of more than 100 MB.
                val scale = minOf(1.6f * max(screen.width() / wide, screen.height() / tall), kotlin.math.sqrt(20_000_000f / (wide * tall)))
                if (scale < 1f) decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
            }
        }.getOrNull()
    }
}

/** Wallpapers to choose from: a photo, or one of ours. */
@Composable
fun ColumnScope.WallpaperPage(ui: Ui) {
    val main = ui.activity as MainActivity
    val screen = remember { screen(main) }
    val shape = RoundedCornerShape(24.dp)
    val now = calm.wallpaper.name
    Words("Glass is made from the wallpaper you set here.", Type.body, Modifier.padding(12.dp, 0.dp, 12.dp, 20.dp), Ink.soft)
    for (row in (listOf<Wall?>(null) + Wall.entries).chunked(3)) Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
        for (wall in row) Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            val place = Modifier.fillMaxWidth().aspectRatio(screen.width() / screen.height().toFloat())
            if (wall == null) Box(place.tap(label = "Choose a photo") { main.pickWallpaper() }.dashed(24.dp), Alignment.Center) { SignIcon(Sign.Photo, 32.dp) }
            else {
                val picture by produceState<Bitmap?>(null) { value = withContext(Dispatchers.Default) { wall.paint(main, screen.width() / 5, screen.height() / 5) } }
                Box(
                    place.tap(label = "Try ${wall.title}") { ui.trial = Trial(wall.name) { withContext(Dispatchers.Default) { wall.paint(main.applicationContext, screen.width(), screen.height()) } } }
                        .clip(shape).background(Ink.well)
                        .then(if (now == wall.name) Modifier.border(3.dp, calm.wallpaper.accent, shape) else Modifier),
                ) {
                    picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
            }
            Words(wall?.title ?: "Your photo", Type.label, align = TextAlign.Center, lines = 1)
        }
    }
    Spacer(Modifier.height(8.dp))
    Group {
        Link(
            Sign.Wall, "Your phone's wallpapers",
            if (android.os.Build.VERSION.SDK_INT >= 33) "Also live ones. The glass only gets their colours" else "Also live ones",
        ) { ui.start(android.content.Intent(android.content.Intent.ACTION_SET_WALLPAPER)) }
    }
}

/** The whole screen as it would look. A photo can be moved and zoomed first. */
@Composable
fun WallpaperTrial(ui: Ui) = Presence(ui.trial, Motion.rise()) { trial, amount ->
    val scope = rememberCoroutineScope()
    val picture by produceState<Bitmap?>(null, trial) {
        value = null
        value = trial.load()
        if (value == null) { ui.say("That picture can't be read"); ui.trial = null }
    }
    var full by remember { mutableStateOf(Size.Zero) }
    var zoom by remember(trial) { mutableFloatStateOf(1f) }
    var shift by remember(trial) { mutableStateOf(Offset.Zero) }
    var lock by remember { mutableStateOf(false) }
    val busy = ui.settingWall
    // Bright ones are darkened on home, so they are here too.
    val shade by produceState(0, picture) { value = picture?.let { withContext(Dispatchers.Default) { calm.wallpaper.shade(it) } } ?: 0 }

    /** Where the picture lies when it covers a screen of [size]. */
    fun frame(of: Bitmap, size: Size): RectF {
        val scale = max(size.width / of.width, size.height / of.height) * zoom
        val w = of.width * scale
        val h = of.height * scale
        val x = (size.width - w) / 2 + shift.x * size.width
        val y = (size.height - h) / 2 + shift.y * size.height
        return RectF(x, y, x + w, y + h)
    }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG) }
    Box(
        (if (ui.trial != null) Modifier.blocks() else Modifier).fillMaxSize().graphicsLayer { alpha = amount().coerceIn(0f, 1f) }
            .background(Ink.night).onSizeChanged { full = it.toSize() }
            .pointerInput(trial) {
                detectTransformGestures { center, pan, by, _ ->
                    val of = picture ?: return@detectTransformGestures
                    if (busy) return@detectTransformGestures
                    val old = zoom
                    zoom = (zoom * by).coerceIn(1f, 4f)
                    val scale = max(full.width / of.width, full.height / of.height) * zoom
                    // The point between the fingers stays under them.
                    val middle = Offset(full.width / 2, full.height / 2)
                    val at = Offset(shift.x * full.width, shift.y * full.height)
                    val finger = middle + (center - middle) / calm.wallpaper.zoom
                    val to = (at + middle - finger) * (zoom / old) + finger - middle + pan / calm.wallpaper.zoom
                    val x = max(0f, (of.width * scale - full.width) / 2)
                    val y = max(0f, (of.height * scale - full.height) / 2)
                    shift = Offset(to.x.coerceIn(-x, x) / full.width, to.y.coerceIn(-y, y) / full.height)
                }
            }
            .drawBehind {
                val of = picture ?: return@drawBehind
                scale(calm.wallpaper.zoom) { drawIntoCanvas { it.nativeCanvas.drawBitmap(of, null, frame(of, size), paint) } }
                drawRect(androidx.compose.ui.graphics.Color.Black.copy(alpha = max(calm.store.dim, if (calm.store.shade) shade else 0) / 100f))
            },
    ) {
        if (trial.name.isEmpty() && picture != null) Words(
            "Drag and pinch to fit", Type.body.lit(), Modifier.fillMaxWidth().statusBarsPadding().padding(top = 16.dp), align = TextAlign.Center,
        )
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).graphicsLayer { wells(amount()) }
                .fillMaxWidth().blocks().background(Ink.solid, RoundedCornerShape(36.dp)).padding(12.dp),
        ) {
            Toggle("Lock screen too", "Otherwise only home changes", lock) { lock = it }
            Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
                Pill(if (busy) "Setting it" else "Set wallpaper", Modifier.weight(1f), strong = true) {
                    val of = picture
                    if (of != null && !busy) scope.launch {
                        ui.settingWall = true
                        val screen = screen(ui.activity)
                        val done = withContext(Dispatchers.Default) {
                            val out = Bitmap.createBitmap(screen.width(), screen.height(), Bitmap.Config.ARGB_8888)
                            Canvas(out).drawBitmap(of, null, frame(of, Size(out.width.toFloat(), out.height.toFloat())), paint)
                            calm.wallpaper.put(out, trial.name, lock)
                        }
                        ui.settingWall = false
                        if (!done) return@launch ui.say("Your phone didn't take that wallpaper")
                        ui.trial = null
                        ui.sheet = null
                        ui.settings = null
                    }
                }
                Pill("Cancel", Modifier.weight(1f), plain = true) { if (!busy) ui.trial = null }
            }
        }
    }
}
