package dev.sharknado55.serenitylauncher

import android.graphics.Paint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

// Things that move like drops. Text and lists never do.

/** The two ends of a drop on its way to [goal]: the front hurries ahead and the back is pulled along. */
class Flow(private val front: State<Float>, private val back: State<Float>) {
    val from get() = minOf(front.value, back.value)
    val to get() = maxOf(front.value, back.value)
    val at get() = front.value
}

@Composable
fun rememberFlow(goal: Float) = Flow(
    animateFloatAsState(goal, Motion.front(), 0.001f, "front"),
    animateFloatAsState(goal, Motion.back(), 0.001f, "back"),
)

/** The two ends of a drop that a finger pulls from one whole number to the next. */
fun flow(value: Float): Pair<Float, Float> {
    val from = floor(value)
    val way = value - from
    fun ease(part: Float) = part.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    return from + ease(way * 1.6f - 0.6f) to from + ease(way * 1.6f)
}

/** A pill that gets thinner as it is stretched past [rest], as the same water would. */
fun DrawScope.drop(color: Color, left: Float, right: Float, middle: Float, tall: Float, rest: Float, alpha: Float = 1f) {
    val area = drop(left, right, middle, tall, rest)
    drawRoundRect(color, area.topLeft, area.size, CornerRadius(area.height / 2), alpha = alpha)
}

fun drop(left: Float, right: Float, middle: Float, tall: Float, rest: Float): Rect {
    val wide = right - left
    val high = tall * (1f - 0.42f * ((wide - rest) / (wide + rest)).coerceIn(0f, 1f))
    return Rect(left, middle - high / 2, right, middle + high / 2)
}

/** The same drop lying on the lower edge of a pill, from under [from] to under [to] and [more] further on both sides. It bends with the ends. */
fun DrawScope.along(color: Color, from: Float, to: Float, more: Float, thick: Float) {
    val r = (size.height - thick) / 2
    val inset = thick / 2
    val end = size.width - inset
    val low = size.height - inset
    val bend = r * PI.toFloat() / 2
    val flat = (size.width - size.height).coerceAtLeast(0f)
    // How far along the edge a place is, counted from the leftmost point.
    fun way(x: Float) = when {
        x < inset + r -> r * acos(((inset + r - x) / r).coerceIn(0f, 1f))
        x > end - r -> bend + flat + r * asin(((x - end + r) / r).coerceIn(0f, 1f))
        else -> bend + x - inset - r
    }
    val edge = Path().apply {
        arcTo(Rect(inset, inset, inset + 2 * r, low), 180f, -90f, true)
        arcTo(Rect(end - 2 * r, inset, end, low), 90f, -90f, false)
    }
    val a = way(from) - more
    val b = way(to) + more
    val high = thick * (1f - 0.42f * ((b - a - 2 * more) / (b - a + 2 * more)).coerceIn(0f, 1f))
    val part = Path()
    // The round ends reach half the thickness further.
    PathMeasure().apply { setPath(edge, false); getSegment(a + high / 2, b - high / 2, part, true) }
    translate(0f, (thick - high) / 2) { drawPath(part, color, style = Stroke(high, cap = StrokeCap.Round)) }
}

fun round(area: Rect, corner: Float) = Path().apply { addRoundRect(RoundRect(area, CornerRadius(corner.coerceAtMost(area.minDimension / 2)))) }

fun Path.with(more: Path?): Path = if (more == null) this else Path().also { it.op(this, more, PathOperation.Union) }

/** The same glass as a tile's, in any shape. The canvas has to start in the corner of the screen. [blobs] are the parts it is made of. */
fun DrawScope.pour(shape: Path, paint: Paint, blobs: List<Blob>) {
    if (melt(shape, paint, blobs, false)) return
    val store = calm.store
    val frost = calm.wallpaper.frost
    if (!store.glass) return drawPath(shape, Ink.solid)
    if (frost != null) {
        paint.shader = frost
        drawIntoCanvas { it.nativeCanvas.drawPath(shape.asAndroidPath(), paint) }
    }
    val white = store.strength / 100f
    val box = shape.getBounds()
    drawPath(shape, Brush.verticalGradient(listOf(Color.White.copy(alpha = white + 0.05f), Color.White.copy(alpha = (white - 0.04f).coerceAtLeast(0f))), box.top, box.bottom))
    drawPath(shape, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.09f)), box.top, box.bottom), style = Stroke(1.dp.toPx()))
}

/** Liquid glass in any shape. False when it can't be drawn. [clear] as in [LocalClear]. */
fun DrawScope.melt(shape: Path, paint: Paint, blobs: List<Blob>, clear: Boolean): Boolean {
    val frost = calm.wallpaper.frost
    val canvas = drawContext.canvas.nativeCanvas
    if (android.os.Build.VERSION.SDK_INT < 33 || !calm.wallpaper.liquid || frost == null || blobs.isEmpty() || !canvas.isHardwareAccelerated) return false
    paint.shader = Lens.over((if (clear) calm.wallpaper.clear else null) ?: frost, blobs, 1.dp.toPx())
    canvas.drawPath(shape.asAndroidPath(), paint)
    val white = calm.store.milk / 100f
    val box = shape.getBounds()
    drawPath(shape, Brush.verticalGradient(listOf(Color.White.copy(alpha = white * 1.5f), Color.White.copy(alpha = white * 0.5f)), box.top, box.bottom))
    return true
}

/** How far a round button has dripped off the end of its bar, from 0 to 1. */
@Composable
fun rememberSplit(open: Boolean): State<Float> =
    animateFloatAsState(if (open) 1f else 0f, if (open) spring(0.6f, 170f, 0.001f) else spring(1f, 700f, 0.001f), label = "split")

private val APART = 12.dp

/** A bar and the round button at its right end, which comes out of it like a drop. [area] holds both, in screen space like [pour]. */
fun DrawScope.dripping(area: Rect, split: Float, paint: Paint) {
    val r = area.height / 2
    val bar = Rect(area.left, area.top, area.right - 2 * r - APART.toPx(), area.bottom)
    val from = Offset(bar.right - r, area.center.y)
    val button = Offset(from.x + (area.right - r - from.x) * split, from.y)
    val round = r * (0.8f + 0.2f * split)
    pour(round(bar, r).with(round(Rect(button, round), round)).with(neck(from, r, button, round, 9.dp.toPx())), paint, listOf(Blob(bar, r), Blob(Rect(button, round), round)))
}

/** The sign on that button, which goes along with its drop. */
fun Modifier.dripped(split: State<Float>) = graphicsLayer {
    translationX = (split.value - 1f) * (APART.toPx() + size.width)
    alpha = ((split.value - 0.5f) * 2.4f).coerceIn(0f, 1f)
}

/** The liquid between two drops, or null when they are too far apart ([reach] past touching) or one is inside the other. */
fun neck(a: Offset, ra: Float, b: Offset, rb: Float, reach: Float): Path? {
    val way = b - a
    val far = way.getDistance()
    if (ra <= 0f || rb <= 0f || far > ra + rb + reach || far <= abs(ra - rb)) return null
    // How wide the neck sits on each drop. Overlapping drops start from where their edges cross.
    val thick = 0.5f * (1f - ((far - ra - rb) / reach).coerceIn(0f, 1f) * 0.7f)
    val crossA = if (far < ra + rb) acos(((ra * ra + far * far - rb * rb) / (2 * ra * far)).coerceIn(-1f, 1f)) else 0f
    val crossB = if (far < ra + rb) acos(((rb * rb + far * far - ra * ra) / (2 * rb * far)).coerceIn(-1f, 1f)) else 0f
    val line = atan2(way.y, way.x)
    val spread = acos(((ra - rb) / far).coerceIn(-1f, 1f))
    val pi = PI.toFloat()
    val a1 = line + crossA + (spread - crossA) * thick
    val a2 = line - crossA - (spread - crossA) * thick
    val b1 = line + pi - crossB - (pi - crossB - spread) * thick
    val b2 = line - pi + crossB + (pi - crossB - spread) * thick
    fun on(middle: Offset, r: Float, angle: Float) = middle + Offset(cos(angle), sin(angle)) * r
    val p1 = on(a, ra, a1)
    val p2 = on(a, ra, a2)
    val p3 = on(b, rb, b1)
    val p4 = on(b, rb, b2)
    val pull = minOf(thick * 2.4f, (p1 - p3).getDistance() / (ra + rb)) * minOf(1f, far * 2 / (ra + rb))
    val h1 = on(p1, ra * pull, a1 - pi / 2)
    val h2 = on(p2, ra * pull, a2 + pi / 2)
    val h3 = on(p3, rb * pull, b1 + pi / 2)
    val h4 = on(p4, rb * pull, b2 - pi / 2)
    return Path().apply {
        moveTo(p1.x, p1.y)
        cubicTo(h1.x, h1.y, h3.x, h3.y, p3.x, p3.y)
        lineTo(p4.x, p4.y)
        cubicTo(h4.x, h4.y, h2.x, h2.y, p2.x, p2.y)
        close()
    }
}
