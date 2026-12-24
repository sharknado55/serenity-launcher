package dev.sharknado55.serenitylauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A slider with a drop of glass for a knob. It rests as a small white pill. Under the finger it swells into clear glass
 * that magnifies the track behind it, stretches as it is pulled along and gives a little past the ends.
 */
@Composable
fun Slider(title: String, value: Int, range: IntRange, unit: String, show: (Int) -> String = { "$it$unit" }, onDone: () -> Unit = {}, onChange: (Int) -> Unit) {
    val accent = calm.wallpaper.accent
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val now by rememberUpdatedState(value)
    val scope = rememberCoroutineScope()
    val span = (range.last - range.first).coerceAtLeast(1).toFloat()
    fun part(of: Int) = ((of - range.first) / span).coerceIn(0f, 1f)

    /** Where the knob is, from 0 to 1 and a little beyond while it is pulled past an end. */
    val knob = remember { Animatable(part(value)) }
    /** Runs after the knob. The distance between the two is how far the glass is stretched. */
    val tail = remember { Animatable(part(value)) }
    /** 0 is the white pill, 1 the glass. */
    val lift = remember { Animatable(0f) }
    var held by remember { mutableStateOf(false) }
    val glide = Motion.follow<Float>()
    val pop = Motion.pop<Float>()
    LaunchedEffect(value, range, held) { if (!held) knob.animateTo(part(value), glide) }
    LaunchedEffect(held) { lift.animateTo(if (held) 1f else 0f, pop) }
    LaunchedEffect(Unit) { snapshotFlow { knob.value }.collectLatest { tail.animateTo(it, pop) } }

    Column(Modifier.padding(16.dp, 8.dp, 16.dp, 8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Words(title, Type.body)
            Words(show(value), Type.body, color = if (held) Color.White else Ink.soft)
        }
        Box(
            Modifier.fillMaxWidth().height(52.dp)
                .semantics {
                    contentDescription = title
                    progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat())
                    setProgress { change(it.roundToInt().coerceIn(range)); done(); true }
                }
                .pointerInput(range) {
                    val end = INSET.toPx()
                    fun at(x: Float) = (x - end) / (size.width - 2 * end)
                    fun pick(x: Float) {
                        val picked = (range.first + at(x).coerceIn(0f, 1f) * span).roundToInt()
                        if (picked != now) change(picked)
                    }
                    awaitEachGesture {
                        // Only sideways movement counts, so the page can still be scrolled from here.
                        val down = awaitFirstDown()
                        var dragging = false
                        // Taking hold of the knob itself must not make it jump under the finger.
                        val near = abs(at(down.position.x) - knob.value) * (size.width - 2 * end) < 34.dp.toPx()
                        val grip = if (near) end + knob.value * (size.width - 2 * end) - down.position.x else 0f
                        if (near) held = true
                        try {
                            while (true) {
                                val touch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (touch.isConsumed && !dragging) return@awaitEachGesture
                                val moved = touch.position - down.position
                                if (!touch.pressed) { if (!dragging && !near && moved.getDistance() < viewConfiguration.touchSlop) pick(touch.position.x); done(); break }
                                if (!dragging && abs(moved.x) > viewConfiguration.touchSlop / 2 && abs(moved.x) > abs(moved.y)) { dragging = true; held = true }
                                if (dragging) {
                                    touch.consume()
                                    val x = touch.position.x + grip
                                    pick(x)
                                    val free = at(x)
                                    val kept = free.coerceIn(0f, 1f)
                                    // Past an end it follows less and less.
                                    val over = free - kept
                                    val to = kept + over / (1f + abs(over) * 12f) * 0.25f
                                    scope.launch { if (abs(to - knob.value) > 0.12f) knob.animateTo(to, glide) else knob.snapTo(to) }
                                }
                            }
                        } finally { held = false }
                    }
                }
                .drawBehind { glassSlider(knob.value, tail.value, lift.value, accent) },
        )
    }
}

/** From the end of the track to the middle of the knob at its lowest and highest. */
private val INSET = 17.dp

private fun DrawScope.glassSlider(knob: Float, tail: Float, lift: Float, accent: Color) {
    val middle = size.height / 2
    val end = INSET.toPx()
    val x = end + (size.width - 2 * end) * knob
    val drag = ((knob - tail) * (size.width - 2 * end)).coerceIn(-70.dp.toPx(), 70.dp.toPx())
    val clear = lift.coerceIn(0f, 1f)

    // The knob gets longer and flatter the harder it is pulled, and the glass trails behind the finger.
    val pull = abs(drag) * (0.12f + 0.24f * clear)
    val w = 34.dp.toPx() + 30.dp.toPx() * lift + pull
    val h = (24.dp.toPx() + 20.dp.toPx() * lift) * (1f - 0.22f * (pull / w).coerceAtMost(0.5f))
    val body = Rect(Offset(x - w / 2 - drag * 0.12f, middle - h / 2), Size(w, h))
    val pill = Path().apply { addRoundRect(RoundRect(body, CornerRadius(h / 2))) }

    val thick = 14.dp.toPx()
    val light = lerp(accent, Color.White, 0.2f)
    val fill = Brush.horizontalGradient(listOf(accent, light), 0f, x.coerceAtLeast(1f))
    clipPath(pill, ClipOp.Difference) {
        val top = Offset(0f, middle - thick / 2)
        drawRoundRect(Ink.well, top, Size(size.width, thick), CornerRadius(thick / 2))
        drawRoundRect(Color.White, top, Size(size.width, thick), CornerRadius(thick / 2), Stroke(1.dp.toPx()), alpha = 0.1f)
        drawRoundRect(fill, top, Size(x.coerceIn(thick, size.width), thick), CornerRadius(thick / 2))
        // A soft shadow under the pill.
        for (i in 1..4) {
            val out = i * (1.2f + 1.3f * clear).dp.toPx()
            drawRoundRect(Color.Black, body.topLeft + Offset(-out, -out + 2.dp.toPx()), Size(w + 2 * out, h + 2 * out), CornerRadius(h / 2 + out), alpha = 0.07f)
        }
    }

    if (clear > 0f) clipPath(pill) {
        // The track as the glass bends it: true at the rim, twice as thick in the middle.
        val bulge = thick / 2 + (h * 0.62f - thick) / 2 * clear
        val bend = Path().apply {
            moveTo(body.left, middle - thick / 2)
            cubicTo(body.left + w * 0.2f, middle - bulge * 1.25f, body.right - w * 0.2f, middle - bulge * 1.25f, body.right, middle - thick / 2)
            lineTo(body.right, middle + thick / 2)
            cubicTo(body.right - w * 0.2f, middle + bulge * 1.25f, body.left + w * 0.2f, middle + bulge * 1.25f, body.left, middle + thick / 2)
            close()
        }
        drawPath(bend, Color.Black, alpha = 0.34f * clear)
        // The colour ends in a round front, like a drop that runs along the track. It leans the way it is pulled.
        val front = x + bulge * (0.5f + 0.5f * (drag / 24.dp.toPx()).coerceIn(-1f, 1f))
        clipPath(bend) {
            drawRoundRect(
                Brush.horizontalGradient(listOf(light, lerp(accent, Color.White, 0.38f)), body.left, front.coerceAtLeast(body.left + 1f)),
                Offset(body.left - h, middle - bulge), Size((front - body.left + h).coerceAtLeast(0f), bulge * 2), CornerRadius(bulge), alpha = clear,
            )
        }
        // Light falls in from above and collects at the bottom.
        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.34f), 0.42f to Color.White.copy(alpha = 0.05f), 0.7f to Color.Transparent, 1f to Color.White.copy(alpha = 0.22f), startY = body.top, endY = body.bottom), body.topLeft, body.size, alpha = clear)
    }
    // The white pill turns clear.
    if (clear < 1f) drawPath(pill, Color.White, alpha = 1f - clear)
    if (clear > 0f) {
        val line = 1.4f.dp.toPx()
        val rim = Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.95f), 0.35f to Color.White.copy(alpha = 0.25f), 0.65f to Color.White.copy(alpha = 0.15f), 1f to Color.White.copy(alpha = 0.75f),
            start = body.topLeft, end = body.bottomRight,
        )
        drawRoundRect(rim, body.topLeft + Offset(line / 2, line / 2), Size(w - line, h - line), CornerRadius((h - line) / 2), style = Stroke(line), alpha = clear)
    }
}
