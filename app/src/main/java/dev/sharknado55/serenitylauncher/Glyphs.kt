package dev.sharknado55.serenitylauncher

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.TextPaint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.xmlpull.v1.XmlPullParser
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** What a tile shows. [bare] icons fill the tile and bring their own shape. */
class Glyph(val image: ImageBitmap, val bare: Boolean)

/** Turns app icons into clean white glyphs. See "Icons" in DESIGN.md. */
class Glyphs(private val context: Context) {
    private val pm = context.packageManager
    private val folder = File(context.cacheDir, "glyphs-5").apply {
        if (mkdirs()) context.cacheDir.listFiles { file -> file.name.startsWith("glyphs-") && file != this }?.forEach { it.deleteRecursively() }
    }

    fun make(app: App, pack: IconPack): Glyph {
        pack.icon(app)?.let { return fromPack(it) }
        val updated = runCatching { pm.getPackageInfo(app.pkg, 0).lastUpdateTime }.getOrDefault(0)
        val file = File(folder, "${app.key.hashCode()}-$updated.png")
        BitmapFactory.decodeFile(file.path)?.let { return Glyph(it.asImageBitmap(), false) }
        val bitmap = runCatching { own(app) }.getOrNull() ?: initial(app.label)
        runCatching { file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return Glyph(bitmap.asImageBitmap(), false)
    }

    private fun fromPack(icon: Drawable): Glyph {
        val pixels = draw(icon, inset = 0f)
        unplate(pixels)?.let(::white)?.let { return Glyph(it.asImageBitmap(), false) }
        val filled = pixels.count { Color.alpha(it) > 200 } / pixels.size.toFloat()
        // A pack that draws its own tile is used as it is. One with loose glyphs gets our glass.
        if (filled > 0.7f) return Glyph(bitmap(pixels).asImageBitmap(), true)
        val box = bounds(IntArray(pixels.size) { Color.alpha(pixels[it]) }) ?: return Glyph(bitmap(pixels).asImageBitmap(), true)
        return Glyph(square(bitmap(pixels), box).asImageBitmap(), false)
    }

    private fun own(app: App): Bitmap? {
        // A glass icon pack set in the phone's own settings has drawn glyphs, which beat anything worked out here.
        unplate(draw(pm.getActivityIcon(app.component), inset = 0f))?.let { return white(it) }
        val icon = original(app) ?: pm.getActivityIcon(app.component)
        monochrome(app, icon)?.let { layer ->
            val alpha = draw(layer, inset = 0.25f).map { Color.alpha(it) }.toIntArray()
            if (clean(alpha) && !hollow(alpha)) return white(alpha)
        }
        if (icon is AdaptiveIconDrawable) {
            val back = draw(icon.background, inset = 0.25f, under = Color.WHITE)
            val whole = draw(icon.foreground, inset = 0.25f, over = back)
            val mask = difference(whole) { back[it] }
            // Some icons have their picture in the background and next to nothing in front of it.
            if (mask != null && scrap(mask)) return white(shaded(frame(), whole))
            if (mask != null && clean(mask)) return white(shaded(mask, whole))
            return plate(whole)?.let { white(shaded(it, whole)) }
        }
        val pixels = draw(icon, inset = 0f)
        val alpha = IntArray(pixels.size) { Color.alpha(pixels[it]) }
        val covered = alpha.count { it > 128 } / alpha.size.toFloat()
        if (covered < 0.55f && clean(alpha)) return white(shaded(alpha, pixels))
        return plate(pixels)?.let { white(shaded(it, pixels)) }
    }

    /** Lifts a solid glyph off a see-through plate, as glass icon packs draw them. Null for any other icon. */
    private fun unplate(pixels: IntArray): IntArray? {
        val alpha = IntArray(pixels.size) { Color.alpha(pixels[it]) }
        val box = bounds(IntArray(alpha.size) { if (alpha[it] > 12) 255 else 0 }) ?: return null
        var thin = 0
        var solid = 0
        for (y in box.top until box.bottom) for (x in box.left until box.right) {
            val a = alpha[y * N + x]
            if (a in 13..170) thin++ else if (a > 225) solid++
        }
        val area = box.width() * box.height().toFloat()
        if (thin / area < 0.3f || solid / area !in 0.015f..0.6f) return null
        val cut = split(FloatArray(alpha.size) { alpha[it].toFloat() }, 255f).coerceIn(60f, 200f)
        return IntArray(alpha.size) { (((alpha[it] - cut) / ((255 - cut) * 0.6f)).coerceIn(0f, 1f) * 255).toInt() }.takeIf(::clean)
    }

    /** The icon from the app's own files. OxygenOS answers the usual call with its system icon pack instead. */
    private fun original(app: App): Drawable? = runCatching {
        val info = pm.getActivityInfo(app.component, 0)
        pm.getResourcesForApplication(info.applicationInfo).getDrawableForDensity(info.iconResource, 640, null)
    }.getOrNull()

    /** The themed-icon layer. Android 12 and older ignore it but it is there in the icon's XML. */
    private fun monochrome(app: App, icon: Drawable): Drawable? {
        if (Build.VERSION.SDK_INT >= 33) return (icon as? AdaptiveIconDrawable)?.monochrome
        return runCatching {
            val info = pm.getActivityInfo(app.component, 0)
            val res = pm.getResourcesForApplication(info.applicationInfo)
            val parser = res.getXml(info.iconResource)
            var inside = false
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                if (parser.name == "monochrome") inside = true
                if (!inside) continue
                val id = parser.getAttributeResourceValue(ANDROID, "drawable", Resources.ID_NULL)
                if (id != Resources.ID_NULL) return@runCatching res.getDrawable(id, null)
            }
            null
        }.getOrNull()
    }

    /** For icons that paint their own plate: whatever differs from the colour around the edge. */
    private fun plate(pixels: IntArray): IntArray? {
        val counts = HashMap<Int, Int>()
        val sums = HashMap<Int, IntArray>()
        // The plate rarely reaches the edge of the image, so measure from the plate itself.
        val box = bounds(IntArray(pixels.size) { Color.alpha(pixels[it]) }) ?: return null
        for (y in box.top until box.bottom) for (x in box.left until box.right) {
            val edge = minOf(x - box.left, y - box.top, box.right - 1 - x, box.bottom - 1 - y)
            val p = pixels[y * N + x]
            if (edge > box.width() / 6 || Color.alpha(p) < 250) continue
            val bin = (Color.red(p) shr 5 shl 6) or (Color.green(p) shr 5 shl 3) or (Color.blue(p) shr 5)
            counts[bin] = (counts[bin] ?: 0) + 1
            val sum = sums.getOrPut(bin) { IntArray(3) }
            sum[0] += Color.red(p); sum[1] += Color.green(p); sum[2] += Color.blue(p)
        }
        val best = counts.maxByOrNull { it.value } ?: return null
        val sum = sums.getValue(best.key)
        val plate = Color.rgb(sum[0] / best.value, sum[1] / best.value, sum[2] / best.value)
        return difference(pixels) { plate }?.takeIf(::clean)
    }

    /** How far each pixel is from its background, stretched so the glyph is solid and shadows vanish. */
    private inline fun difference(pixels: IntArray, back: (Int) -> Int): IntArray? {
        val far = FloatArray(pixels.size) {
            val p = pixels[it]
            val b = back(it)
            val r = (Color.red(p) - Color.red(b)).toFloat()
            val g = (Color.green(p) - Color.green(b)).toFloat()
            val l = (Color.blue(p) - Color.blue(b)).toFloat()
            sqrt(r * r + g * g + l * l) * Color.alpha(p) / 255f
        }
        val top = far.sortedArray()[(far.size * 0.985f).toInt()]
        if (top < 45f) return null
        val cut = split(far, top).coerceIn(top * 0.15f, top * 0.5f)
        val low = cut * 0.8f
        val high = cut * 1.2f
        return IntArray(far.size) { (((far[it] - low) / (high - low)).coerceIn(0f, 1f) * 255).toInt() }
    }

    /** The best cut between "background" and "glyph" (Otsu's method), so a shaded plate stays background. */
    private fun split(values: FloatArray, top: Float): Float {
        val bins = IntArray(64)
        for (v in values) bins[(v / top * 63).toInt().coerceIn(0, 63)]++
        val total = values.size.toFloat()
        val all = bins.withIndex().sumOf { (i, n) -> i.toDouble() * n }
        var below = 0f
        var sum = 0.0
        var best = 0.0
        var cut = 0
        for (i in bins.indices) {
            below += bins[i]
            sum += i.toDouble() * bins[i]
            if (below == 0f || below == total) continue
            val gap = sum / below - (all - sum) / (total - below)
            val score = below * (total - below) * gap * gap
            if (score > best) { best = score; cut = i }
        }
        return (cut + 1) / 64f * top
    }

    /** Rejects blobs, specks and busy artwork. */
    private fun clean(alpha: IntArray): Boolean {
        val covered = alpha.sum() / 255f / alpha.size
        if (covered < 0.02f || covered > 0.6f) return false
        var changes = 0
        for (y in 0 until N) for (x in 1 until N) {
            if ((alpha[y * N + x] > 128) != (alpha[y * N + x - 1] > 128)) changes++
        }
        return changes / N.toFloat() < 8f
    }

    /** An outline with nothing in the middle, like Google Calendar's, which waits for a date. */
    private fun hollow(alpha: IntArray): Boolean {
        val box = bounds(alpha) ?: return true
        for (y in box.top + box.height() / 4 until box.bottom - box.height() / 4)
            for (x in box.left + box.width() / 4 until box.right - box.width() / 4) if (alpha[y * N + x] > 128) return false
        return true
    }

    /** A dot or a bar that can't be all there is to an icon. */
    private fun scrap(alpha: IntArray): Boolean {
        val box = bounds(alpha) ?: return false
        val solid = alpha.count { it > 128 }
        return solid > 0.7f * box.width() * box.height() && (solid < 0.045f * N * N || box.width() > 3.2f * box.height())
    }

    /** A rounded square for icons that are a whole picture. */
    private fun frame(): IntArray {
        val round = N * 0.26f
        val reach = N * 0.44f - round
        return IntArray(N * N) {
            val dx = max(abs(it % N + 0.5f - N / 2f) - reach, 0f)
            val dy = max(abs(it / N + 0.5f - N / 2f) - reach, 0f)
            ((round - sqrt(dx * dx + dy * dy) + 0.5f).coerceIn(0f, 1f) * 255).toInt()
        }
    }

    /** Whether a glyph is one solid shape: a short outline around a lot of white. Thin lines inside don't count. */
    private fun solid(alpha: IntArray): Boolean {
        val box = bounds(alpha) ?: return false
        val sums = IntArray((N + 1) * (N + 1))
        for (y in 0 until N) for (x in 0 until N)
            sums[(y + 1) * (N + 1) + x + 1] = alpha[y * N + x] + sums[y * (N + 1) + x + 1] + sums[(y + 1) * (N + 1) + x] - sums[y * (N + 1) + x]
        val soft = BooleanArray(N * N) {
            val l = max(it % N - 3, 0); val r = min(it % N + 4, N); val t = max(it / N - 3, 0); val b = min(it / N + 4, N)
            sums[b * (N + 1) + r] - sums[t * (N + 1) + r] - sums[b * (N + 1) + l] + sums[t * (N + 1) + l] > 128 * 49
        }
        var outline = 0
        for (y in 0 until N) for (x in 0 until N) {
            if (x > 0 && soft[y * N + x] != soft[y * N + x - 1]) outline++
            if (y > 0 && soft[y * N + x] != soft[y * N + x - N]) outline++
        }
        val side = max(box.width(), box.height())
        return outline < 1.7f * 2 * (box.width() + box.height()) && soft.count { it } > 0.38f * side * side
    }

    /**
     * Gives a solid shape its inside back. Its two or three main colours become brighter and fainter white, so a
     * speech bubble keeps its dots and a clock its hands. Colours that only fade into each other stay one.
     */
    private fun shaded(alpha: IntArray, pixels: IntArray): IntArray {
        if (!solid(alpha)) return alpha
        // Away from the rim, where the shape blends with what is behind it.
        val inner = BooleanArray(N * N) {
            val x = it % N
            val y = it / N
            x in 2 until N - 2 && y in 2 until N - 2 && (-2..2).all { d -> alpha[it + d] > 200 && alpha[it + d * N] > 200 } &&
                alpha[it - N - 1] > 200 && alpha[it - N + 1] > 200 && alpha[it + N - 1] > 200 && alpha[it + N + 1] > 200
        }
        val spots = pixels.indices.filter { inner[it] }
        if (spots.size < 200) return alpha
        fun rgb(p: Int) = floatArrayOf(Color.red(p).toFloat(), Color.green(p).toFloat(), Color.blue(p).toFloat())
        fun far(p: Int, c: FloatArray): Float {
            val r = Color.red(p) - c[0]; val g = Color.green(p) - c[1]; val b = Color.blue(p) - c[2]
            return sqrt(r * r + g * g + b * b)
        }
        fun far(a: FloatArray, b: FloatArray) = sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]))
        fun mean(of: List<Int>): FloatArray {
            val sum = FloatArray(3)
            for (i in of) rgb(pixels[i]).forEachIndexed { n, v -> sum[n] += v }
            return FloatArray(3) { sum[it] / of.size }
        }
        // The most common colour first, then whatever is least like the ones there are.
        val tones = mutableListOf(mean(spots.groupBy { val p = pixels[it]; (Color.red(p) shr 5 shl 6) or (Color.green(p) shr 5 shl 3) or (Color.blue(p) shr 5) }.values.maxBy { it.size }))
        while (tones.size < 3) {
            val away = FloatArray(spots.size) { i -> tones.minOf { far(pixels[spots[i]], it) } }
            val top = away.sortedArray()[(away.size * 0.985f).toInt()]
            if (top < ALIKE) break
            tones += mean(spots.filterIndexed { i, _ -> away[i] >= top * 0.9f })
        }
        fun closest(p: Int) = tones.indices.minBy { far(p, tones[it]) }
        repeat(8) {
            val groups = spots.groupBy { closest(pixels[it]) }
            for ((tone, of) in groups) tones[tone] = mean(of)
        }
        val label = IntArray(N * N) { if (inner[it]) closest(pixels[it]) else -1 }

        /** Whether two colours meet at an edge and don't just fade into each other. */
        fun edge(a: Int, b: Int): Boolean {
            val step = far(tones[a], tones[b]) * 0.55f
            var met = 0
            var sharp = 0
            for (i in spots) for (d in intArrayOf(1, N)) {
                val before = i - 2 * d
                val after = i + 2 * d
                if (after + d >= N * N || before < 0 || label[before] < 0 || label[after] < 0) continue
                val next = label[i + d]
                if (!(label[i] == a && next == b || label[i] == b && next == a)) continue
                met++
                if (far(pixels[after], rgb(pixels[before])) > step) sharp++
            }
            return met <= 12 || sharp * 2 >= met
        }
        val left = tones.indices.toMutableList()
        while (left.size > 1) {
            val sizes = left.associateWith { tone -> label.count { it == tone } }
            val (from, to) = left.sortedBy { sizes.getValue(it) }.firstNotNullOfOrNull { tone ->
                val others = left - tone
                val same = if (sizes.getValue(tone) < 0.012f * spots.size) others.minBy { far(tones[it], tones[tone]) }
                else others.firstOrNull { far(tones[it], tones[tone]) < ALIKE || !edge(tone, it) }
                same?.let { tone to it }
            } ?: break
            val a = sizes.getValue(from).toFloat()
            val b = sizes.getValue(to).toFloat()
            tones[to] = FloatArray(3) { (tones[from][it] * a + tones[to][it] * b) / max(1f, a + b) }
            for (i in label.indices) if (label[i] == from) label[i] = to
            left -= from
        }
        fun light(tone: Int) = tones[tone].let { it[0] * 0.299f + it[1] * 0.587f + it[2] * 0.114f }
        val order = left.sortedBy(::light)
        if (order.size < 2 || light(order.last()) - light(order.first()) < 14f) return alpha

        val shade = FloatArray(N * N) { if (label[it] < 0) 0f else FAINT + (1 - FAINT) * order.indexOf(label[it]) / (order.size - 1) }
        // The rim takes the shade beside it.
        repeat(6) {
            val old = shade.copyOf()
            for (y in 1 until N - 1) for (x in 1 until N - 1) {
                val i = y * N + x
                if (old[i] > 0f) continue
                var sum = 0f
                var count = 0
                for (d in intArrayOf(-1, 1, -N, N)) if (old[i + d] > 0f) { sum += old[i + d]; count++ }
                if (count > 0) shade[i] = sum / count
            }
        }
        return IntArray(N * N) {
            if (shade[it] == 0f || it < N + 1 || it >= N * N - N - 1) return@IntArray alpha[it]
            var sum = shade[it] * 4
            var count = 4
            for (d in intArrayOf(-1, 1, -N, N)) if (shade[it + d] > 0f) { sum += shade[it + d]; count++ }
            (alpha[it] * sum / count).toInt()
        }
    }

    private fun white(alpha: IntArray): Bitmap? {
        val box = bounds(alpha) ?: return null
        return square(bitmap(IntArray(alpha.size) { (alpha[it] shl 24) or 0xFFFFFF }), box)
    }

    private fun initial(label: String): Bitmap {
        val text = label.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = N * 0.9f
            typeface = Typeface.create(context.resources.getFont(dev.sharknado55.serenitykit.R.font.google_sans_flex), Typeface.NORMAL)
            fontVariationSettings = "'wght' 700, 'ROND' 100"
        }
        val box = Rect()
        paint.getTextBounds(text, 0, text.length, box)
        val side = max(N, max(box.width(), box.height()))
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText(text, side / 2f - box.exactCenterX(), side / 2f - box.exactCenterY(), paint)
        return bitmap
    }

    /** Draws to N by N pixels. [inset] is how far adaptive layers reach past what is visible. */
    private fun draw(icon: Drawable?, inset: Float, under: Int = 0, over: IntArray? = null): IntArray {
        val bitmap = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888)
        if (over != null) bitmap.setPixels(over, 0, N, 0, 0, N, N) else bitmap.eraseColor(under)
        val extra = (N * inset).toInt()
        icon?.mutate()?.apply {
            setBounds(-extra, -extra, N + extra, N + extra)
            draw(Canvas(bitmap))
        }
        return IntArray(N * N).also { bitmap.getPixels(it, 0, N, 0, 0, N, N) }
    }

    private fun bitmap(pixels: IntArray) = Bitmap.createBitmap(pixels, N, N, Bitmap.Config.ARGB_8888)

    private fun bounds(alpha: IntArray): Rect? {
        val box = Rect(N, N, 0, 0)
        for (y in 0 until N) for (x in 0 until N) if (alpha[y * N + x] > 60) box.union(x, y, x + 1, y + 1)
        return box.takeIf { it.width() > 4 && it.height() > 4 && abs(it.width()) <= N }
    }

    /** Crops to the glyph and centres it in a square, so every glyph ends up the same size. */
    private fun square(source: Bitmap, box: Rect): Bitmap {
        val side = max(box.width(), box.height())
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(
            source,
            (side - box.width()) / 2f - box.left,
            (side - box.height()) / 2f - box.top,
            null,
        )
        return out
    }

    private companion object {
        const val N = 192
        /** Colours closer than this count as one. */
        const val ALIKE = 28f
        /** The faintest white inside a glyph. */
        const val FAINT = 0.36f
        const val ANDROID = "http://schemas.android.com/apk/res/android"
    }
}
