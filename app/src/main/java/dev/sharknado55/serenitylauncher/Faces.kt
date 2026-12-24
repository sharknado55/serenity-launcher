package dev.sharknado55.serenitylauncher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The clock styles. [tall] is the most height one takes in a Focus widget, in dp. */
enum class Face(val title: String, val tall: Float) {
    Classic("Classic", 118f),
    Stacked("Stacked", 270f),
    Light("Light", 118f),
    Heavy("Heavy", 118f),
    Outline("Outline", 118f),
    Spoken("In words", 124f),
    Hands("Hands", 180f),
    Day("Day left", 150f)
}

/**
 * How one Clock or Focus widget shows the time. Null is what suits the widget by itself.
 * [side] runs from left to right and [level] from top to bottom, 0 to 2. [size] is in percent.
 */
data class Dial(val face: Face? = null, val side: Int? = null, val level: Int? = null, val size: Int = 100, val tone: Int = 0, val date: Int? = null) {
    val save get() = if (this == Dial()) "" else listOf(face?.name ?: "", side ?: "", level ?: "", size, tone, date ?: "").joinToString(";")
    val color get() = when (tone) { 1 -> Ink.bright(calm.wallpaper.accent); 2 -> Color.White.copy(alpha = 0.65f); else -> Color.White }

    fun keep(id: Int) = calm.store.setNote(id, save)

    companion object {
        const val BELOW = 0
        const val ABOVE = 1
        const val HIDDEN = 2

        fun of(id: Int) = read(calm.store.note(id).value)

        /** Also reads what was saved before there was more than a style: only its name. */
        fun read(text: String): Dial {
            val part = text.split(';')
            fun pick(index: Int) = part.getOrNull(index)?.toIntOrNull()?.takeIf { it in 0..2 }
            return Dial(
                Face.entries.firstOrNull { it.name == part[0] }, pick(1), pick(2), (part.getOrNull(3)?.toIntOrNull() ?: 100).coerceIn(40, 160), pick(4) ?: 0, pick(5),
            )
        }
    }
}

fun aligned(side: Int) = when (side) { 0 -> Alignment.Start; 1 -> Alignment.CenterHorizontally; else -> Alignment.End }
fun written(side: Int) = when (side) { 0 -> TextAlign.Start; 1 -> TextAlign.Center; else -> TextAlign.End }
fun stacked(level: Int) = when (level) { 0 -> Arrangement.Top; 1 -> Arrangement.Center; else -> Arrangement.Bottom }

/** A [ClockFace] in the size and colour of [dial]. [room] is the height it may grow into. */
@Composable
fun ClockFace(face: Face, dial: Dial, time: LocalDateTime, clock: String, wide: Float, tall: Float, room: Float = tall, most: Float = 400f, side: Int = 0, lit: Boolean = false) {
    val size = dial.size / 100f
    ClockFace(face, time, clock, wide * minOf(size, 1f), minOf(tall * size, maxOf(tall, room)), most * size, side, lit, dial.color, wide < 220)
}

/** The time in a style, as large as fits in [wide] by [tall] dp and never above [most] sp. */
@Composable
fun ClockFace(
    face: Face, time: LocalDateTime, clock: String, wide: Float, tall: Float, most: Float = 400f, side: Int = 0, lit: Boolean = false,
    color: Color = Color.White, narrow: Boolean = wide < 220,
) {
    val accent = calm.wallpaper.accent
    val base = (if (face == Face.Stacked) Type.clockTall else Type.clock).let { if (lit) it.lit() else it }
        .copy(textAlign = written(side), color = color)
    val hour = time.format(DateTimeFormatter.ofPattern(clock))
    val minute = time.format(DateTimeFormatter.ofPattern("mm"))
    val thin = SpanStyle(fontWeight = FontWeight(300))
    // Sized for zeros, so the time keeps its size from minute to minute.
    @Composable fun Digits(style: TextStyle, wide: Float, tall: Float, line: String = ":", first: SpanStyle = SpanStyle(), last: SpanStyle = thin, hollow: Boolean = false) {
        fun text(hour: String, minute: String) = buildAnnotatedString {
            withStyle(first) { append(hour) }
            withStyle(last) { append(line + minute) }
        }
        val size = fit(text("00", "00"), style, wide, tall).coerceAtMost(most)
        val sized = style.copy(fontSize = size.sp)
        if (!hollow) return BasicText(text(hour, minute), style = sized, softWrap = false)
        var placed by remember { mutableStateOf<TextLayoutResult?>(null) }
        BasicText(text(hour, minute), Modifier.outlined(hour, sized.copy(letterSpacing = first.letterSpacing)) { placed }, sized, { placed = it }, softWrap = false)
    }
    when (face) {
        Face.Classic -> Digits(base, wide, tall)
        Face.Stacked -> Digits(base, wide, tall, "\n")
        Face.Light -> Digits(base.copy(fontWeight = FontWeight(200)), wide, tall, last = SpanStyle())
        Face.Heavy -> Digits(base.copy(fontWeight = FontWeight(900)), wide, tall, last = SpanStyle(color = accent))
        // A little further apart, so the lines of two digits never touch.
        Face.Outline -> Digits(base.copy(shadow = null), wide, tall, first = SpanStyle(color = Color.Transparent, letterSpacing = (-0.02).em), last = SpanStyle(), hollow = true)
        Face.Spoken -> {
            fun text(lead: String, name: String, clock: Boolean) = buildAnnotatedString {
                val soft = if (narrow) lead.replace(' ', '\n') else lead
                if (clock) { append("$name\n"); withStyle(thin) { append(soft) } } else { withStyle(thin) { append("$soft\n") }; append(name) }
            }
            val (lead, name) = spoken(time)
            val style = base.copy(lineHeight = 0.98.em)
            val size = fit(text("twenty-five past", "eleven", false), style, wide, tall).coerceAtMost(most)
            BasicText(text(lead, name, lead == OCLOCK), style = style.copy(fontSize = size.sp), softWrap = false)
        }
        Face.Hands -> Canvas(Modifier.size(minOf(wide, tall).dp)) {
            val r = size.minDimension / 2
            val middle = this.center
            fun at(turn: Double, far: Float) = middle + Offset(sin(turn * 2 * PI).toFloat(), -cos(turn * 2 * PI).toFloat()) * (r * far)
            for (i in 0 until 12) {
                val main = i % 3 == 0
                drawLine(color.copy(alpha = color.alpha * if (main) 1f else 0.5f), at(i / 12.0, if (main) 0.82f else 0.88f), at(i / 12.0, 0.95f), r * 0.045f, StrokeCap.Round)
            }
            drawLine(color, middle, at((time.hour % 12 + time.minute / 60.0) / 12, 0.5f), r * 0.11f, StrokeCap.Round)
            drawLine(accent, middle, at(time.minute / 60.0, 0.76f), r * 0.075f, StrokeCap.Round)
            drawCircle(color, r * 0.075f)
        }
        Face.Day -> {
            val left = DayLeft.at(time)
            if (tall < 90) Row(Modifier.width(wide.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Digits(base, wide * 0.42f, tall)
                Column(Modifier.weight(1f)) { DayBar(left.part, 10f); Spacer(Modifier.height(4.dp)); Words(left.short, Type.small, lines = 1) }
            } else Column(Modifier.width(wide.dp), Arrangement.spacedBy(8.dp), aligned(side)) {
                Digits(base, wide, tall - 50)
                DayBar(left.part, 14f)
                Words(if (narrow) left.short else left.text, Type.body.let { if (lit) it.lit() else it }, lines = 1)
            }
        }
    }
}

/**
 * Draws the outline of the [start] of a text, which leaves it blank itself. Many fonts build a digit from pieces that lie
 * over each other, so the pieces are joined first. Otherwise lines run right through a 4.
 */
@Composable
private fun Modifier.outlined(start: String, style: TextStyle, placed: () -> TextLayoutResult?): Modifier {
    val face by LocalFontFamilyResolver.current.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal)
    return drawWithCache {
        val text = placed()
        val shape = android.graphics.Path()
        if (text != null) {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.SUBPIXEL_TEXT_FLAG)
            paint.typeface = face as? android.graphics.Typeface
            paint.textSize = style.fontSize.toPx()
            paint.letterSpacing = style.letterSpacing.value
            val raw = android.graphics.Path()
            paint.getTextPath(start, 0, start.length, text.getLineLeft(0), text.getLineBaseline(0), raw)
            if (!shape.op(raw, android.graphics.Path(), android.graphics.Path.Op.UNION)) shape.set(raw)
        }
        val path = shape.asComposePath()
        onDrawBehind { drawPath(path, style.color, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round)) }
    }
}

/** A page's name on one line, as large as its length and font allow. */
@Composable
fun Title(text: String, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val most = Type.title.fontSize.value
    val size = fit(AnnotatedString(text), Type.title, maxWidth.value, 400f).coerceAtMost(most)
    // Too long even for a small heading, so it may take two lines.
    if (size < 34) Words(text, Type.head, lines = 2) else Words(text, Type.title.copy(fontSize = size.sp), lines = 1)
}

/** The size in sp at which a text fills the space. */
@Composable
private fun fit(text: AnnotatedString, style: TextStyle, wide: Float, tall: Float): Float {
    val measurer = rememberTextMeasurer(1)
    val density = LocalDensity.current
    return remember(text, style, wide, tall, density) {
        val size = measurer.measure(text, style.copy(fontSize = 100.sp), softWrap = false, density = density).size
        with(density) { 100f * minOf(wide.dp.toPx() / size.width, tall.dp.toPx() / size.height) }.coerceAtLeast(1f)
    }
}

@Composable
private fun DayBar(part: Float, thick: Float) {
    val accent = calm.wallpaper.accent
    Box(Modifier.fillMaxWidth().height(thick.dp).drawBehind {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = round)
        // What is left sits at the end, and shrinks towards it.
        val wide = (size.width * part).coerceAtLeast(if (part > 0f) size.height else 0f)
        drawRoundRect(accent, Offset(size.width - wide, 0f), Size(wide, size.height), round)
    })
}

/** How much of the day is still to come, between the hours set under Reminders. */
class DayLeft(val part: Float, val minutes: Int) {
    val short get() = when {
        part >= 1f -> "All day left"
        minutes <= 0 -> "Day is over"
        minutes < 60 -> "$minutes min left"
        else -> "${(minutes + 30) / 60} h left"
    }
    val text get() = when {
        part >= 1f -> "The whole day is left"
        minutes <= 0 -> "Time to wind down"
        minutes < 60 -> "$minutes minutes left today"
        minutes < 90 -> "1 hour left today"
        else -> "${(minutes + 30) / 60} hours left today"
    }

    companion object {
        fun at(time: LocalDateTime): DayLeft {
            val store = calm.store
            val start = store.dayStart * 60
            val end = store.dayEnd * 60
            // Until four at night it is still the evening before.
            val now = time.hour * 60 + time.minute + if (time.hour < 4) 24 * 60 else 0
            return DayLeft(((end - now) / (end - start).toFloat()).coerceIn(0f, 1f), end - now)
        }
    }
}

private const val OCLOCK = "o'clock"
private val NAMES = listOf("twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven")

/** The time to the nearest five minutes, as people say it. */
private fun spoken(time: LocalDateTime): Pair<String, String> {
    val five = (time.minute + 2) / 5
    val name = NAMES[(time.hour + if (five > 6) 1 else 0) % 12]
    return listOf(
        OCLOCK, "five past", "ten past", "quarter past", "twenty past", "twenty-five past", "half past",
        "twenty-five to", "twenty to", "quarter to", "ten to", "five to", OCLOCK,
    )[five] to name
}
