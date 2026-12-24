package dev.sharknado55.serenitylauncher

import android.appwidget.AppWidgetProviderInfo
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.sharknado55.serenitykit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** One thing a widget can change. */
private class Bubble(val sign: Sign, val label: String, val on: Boolean = false, val onTap: () -> Unit)

private fun bubbles(ui: Ui, item: Item): List<Bubble> = buildList {
    if (item.kind == Kind.PHOTO) add(Bubble(Sign.Photo, "Choose another photo") { (ui.activity as MainActivity).pickPhoto(item.id) })
    if (editable(item)) add(Bubble(Sign.Look, "Edit") { ui.sheet = Sheet.Widget(item.id) })
    if (item.kind == Kind.CLOCK || item.kind == Kind.FOCUS && Part.Clock in item.parts) add(Bubble(Sign.Letters, "Clock font") {
        ui.fontForClock = true
        ui.settings = "Fonts"
    })
    // Many widgets of other apps have a page of their own.
    val other = if (item.kind == Kind.OTHER) item.ref.toIntOrNull() else null
    if (other != null && calm.widgets.getAppWidgetInfo(other)?.let { it.configure != null && it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0 } == true)
        add(Bubble(Sign.Settings, "Change this widget") { (ui.activity as MainActivity).changeWidget(other) })
    // A photo covers all of its glass.
    if (!item.icon && item.kind != Kind.PHOTO) add(Bubble(Sign.Glass, if (item.glass) "Take the glass away" else "Put glass behind it", item.glass) { ui.buzz(); ui.change(item, item.copy(glass = !item.glass)) })
    if (ui.touching(item).isNotEmpty()) {
        add(Bubble(Sign.Forward, "Bring forward") { ui.layer(item, up = true) })
        add(Bubble(Sign.Backward, "Send back") { ui.layer(item, up = false) })
    }
}

/**
 * The buttons of the widget being edited. They drip out of its lower right corner like drops: the first one falls
 * from the edge, the others split off from the one before, and they flow back when the widget is let go.
 */
@Composable
fun Bubbles(ui: Ui) {
    val item = calm.store.items.orEmpty().firstOrNull { it.id == ui.selected && (!it.icon || ui.touching(it).isNotEmpty()) }
    val open = item != null && ui.edit && ui.drag == null && ui.partDrag == null
    var shown by remember { mutableStateOf<Item?>(null) }
    if (open) shown = item
    val now = shown ?: return
    key(now.id) { Drops(ui, now, open) { if (shown?.id == now.id) shown = null } }
}

@Composable
private fun Drops(ui: Ui, item: Item, open: Boolean, onGone: () -> Unit) {
    val all = bubbles(ui, item)
    val out = remember(all.size) { List(all.size) { Animatable(0f) } }
    LaunchedEffect(open, all.size) {
        val steps = if (open) out else out.reversed()
        val jobs = steps.mapIndexed { index, drop ->
            launch {
                delay(index * if (open) 70L else 30L)
                drop.animateTo(if (open) 1f else 0f, if (open) spring(0.52f, 260f) else spring(0.9f, 700f))
            }
        }
        jobs.forEach { it.join() }
        if (!open) onGone()
    }
    val sources = remember(all.size) { List(all.size) { MutableInteractionSource() } }
    val presses: List<State<Float>> = sources.map {
        val pressed by it.collectIsPressedAsState()
        animateFloatAsState(if (pressed) 0.84f else 1f, spring(0.4f, 600f), label = "press")
    }

    /** Where the widget is on screen right now. */
    fun area(): Rect {
        val grid = ui.grid
        val zoom = ui.zoom.value
        val on = grid.rect(item)
        val sizing = ui.sizing
        val shift = Offset(ui.off(item.page) * grid.width, 0f)
        val end = if (sizing != null) on.topLeft + Offset(sizing.wide, sizing.tall) else on.bottomRight
        return Rect(grid.onScreen(on.topLeft + shift, zoom), grid.onScreen(end + shift, zoom))
    }

    /** The middle and radius of every drop, and the edge they come from. */
    fun drops(density: Float): Drips {
        val area = area()
        val r = 25 * density
        val under = 18 * density
        // Below when there is room above the bar, otherwise out of the top.
        val down = area.bottom + under + 2 * r < minOf(ui.binTop, ui.grid.height) - 6 * density || area.top - under - 2 * r < ui.grid.top
        val edge = if (down) area.bottom + 5 * density else area.top - 5 * density
        val way = if (down) 1f else -1f
        val from = Offset(area.right - r - 4 * density, edge - way * r * 0.8f)
        // A widget at the left may be narrower than its row of drops, which then moves over to stay on the screen.
        val short = (r + 8 * density + (out.size - 1) * (2 * r + 12 * density) - from.x).coerceAtLeast(0f)
        val rest = Offset(from.x + short, edge + way * (under - 5 * density + r))
        var before = from
        val middles = out.mapIndexed { index, drop ->
            val goal = if (index == 0) rest else rest - Offset(index * (2 * r + 12 * density), 0f)
            val v = drop.value
            (before + (goal - before) * v).also { before = it }
        }
        return Drips(from, r, edge, down, middles, out.mapIndexed { index, drop -> r * (0.45f + 0.55f * drop.value.coerceIn(0f, 1.15f)) * presses[index].value })
    }

    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    Box(Modifier.fillMaxSize().drawBehind {
        if (out.first().value < 0.01f) return@drawBehind
        val at = drops(density)
        // Just short of where the drops come to rest, so every one of them pinches off.
        val reach = 9.dp.toPx()
        val apart = 11.dp.toPx()
        var shape = Path()
        fun add(more: Path) { shape = Path().apply { op(shape, more, PathOperation.Union) } }
        at.middles.forEachIndexed { index, middle ->
            if (out[index].value < 0.02f) return@forEachIndexed
            add(Path().apply { addOval(Rect(middle, at.sizes[index])) })
            // The neck to what it came from thins out and snaps as they get further apart.
            val from = if (index == 0) at.from else at.middles[index - 1]
            val size = if (index == 0) at.r * 0.95f else at.sizes[index - 1]
            neck(from, size, middle, at.sizes[index], if (index == 0) reach else apart)?.let(::add)
        }
        // Nothing shows on the widget itself, so the drops really come out of its edge.
        clipRect(top = if (at.down) at.edge else 0f, bottom = if (at.down) size.height else at.edge) {
            val frost = calm.wallpaper.frost
            val blobs = at.middles.indices.filter { out[it].value >= 0.02f }.map { Blob(Rect(at.middles[it], at.sizes[it]), at.sizes[it]) }
            val melted = melt(shape, paint, blobs, true)
            if (melted) Unit
            else if (calm.store.glass && frost != null) {
                paint.shader = frost
                drawIntoCanvas { it.nativeCanvas.drawPath(shape.asAndroidPath(), paint) }
                drawPath(shape, Color.White.copy(alpha = 0.2f))
            } else drawPath(shape, Ink.solid)
            all.forEachIndexed { index, bubble ->
                if (bubble.on) drawCircle(calm.wallpaper.accent, at.sizes[index], at.middles[index], alpha = out[index].value.coerceIn(0f, 1f) * if (melted) STAIN else 1f)
            }
            if (melted) return@clipRect
            val box = shape.getBounds()
            drawPath(shape, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.02f)), box.top, box.bottom))
            drawPath(shape, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.2f)), box.top, box.bottom), style = Stroke(1.5f.dp.toPx()))
        }
    })
    all.forEachIndexed { index, bubble ->
        Box(
            Modifier.offset {
                val middle = drops(density).middles[index]
                val half = 28.dp.toPx()
                IntOffset((middle.x - half).roundToInt(), (middle.y - half).roundToInt())
            }.size(56.dp).graphicsLayer {
                val v = out[index].value
                alpha = ((v - 0.45f) * 2.2f).coerceIn(0f, 1f)
                scaleX = (0.4f + 0.6f * v) * presses[index].value
                scaleY = scaleX
            }.semantics { contentDescription = bubble.label }
                .clickable(sources[index], null, open, bubble.label, Role.Button, bubble.onTap),
            Alignment.Center,
        ) { SignIcon(bubble.sign, 23.dp, color = if (bubble.on) Ink.on(calm.wallpaper.accent) else Color.White) }
    }
}

private class Drips(val from: Offset, val r: Float, val edge: Float, val down: Boolean, val middles: List<Offset>, val sizes: List<Float>)
