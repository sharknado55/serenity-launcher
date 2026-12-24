package dev.sharknado55.serenitylauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// The Serene widgets for getting through the day

/** A widget's name beside its icon, with room for something at the end. */
@Composable
private fun Head(sign: Sign, title: String, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) = Row(
    modifier.fillMaxWidth().heightIn(min = 32.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    SignIcon(sign, 22.dp, color = calm.wallpaper.accent)
    Words(title, Type.body.copy(fontWeight = FontWeight(700)), Modifier.weight(1f), lines = 1)
    end()
}

/** A plain icon that can be tapped, without a tile of its own. */
@Composable
fun SmallButton(sign: Sign, label: String, onTap: () -> Unit) =
    Box(Modifier.tap(label = label, onTap = onTap).size(44.dp), Alignment.Center) { SignIcon(sign, 20.dp, color = Ink.soft) }

/** A line with a tick in front, struck through once it is done. */
@Composable
private fun Line(text: String, done: Boolean, strong: Boolean = false, onText: () -> Unit, onTick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Tick(done, 24, if (done) "$text is done" else "Mark $text done", onTick)
    val style = if (strong) Type.section else Type.body
    Words(
        text, style.copy(lineHeight = 1.15.em, textDecoration = if (done) TextDecoration.LineThrough else null), Modifier.weight(1f).padding(vertical = 4.dp).tap(label = text, onTap = onText),
        Color.White.copy(alpha = if (done) 0.6f else 1f), lines = 2,
    )
}

// Water

/** Fills up with every glass. A tap is one glass. */
@Composable
fun Water(ui: Ui, item: Item) {
    // A new day empties it.
    rememberMinute()
    val store = calm.store
    val glasses = store.water
    val goal = store.waterGoal
    val level = animateFloatAsState((glasses / goal.toFloat()).coerceAtMost(1f), Motion.calm(), label = "water")
    // A glass poured in sets it swaying, and it comes to rest by itself.
    val sway = remember { Animatable(0f) }
    var poured by remember { mutableIntStateOf(glasses) }
    LaunchedEffect(glasses) {
        if (glasses == poured) return@LaunchedEffect
        poured = glasses
        sway.snapTo(1f)
        sway.animateTo(0f, tween(2_800, easing = LinearOutSlowInEasing))
    }
    val accent = calm.wallpaper.accent
    val flat = item.h == 1
    val low = with(LocalDensity.current) { ui.grid.size(item).height.toDp() } < 165.dp
    Box(
        Modifier.fillMaxSize().tap(label = "Add a glass of water, $glasses of $goal") {
            store.water = glasses + 1
            ui.buzz(strong = glasses + 1 == goal)
            ui.say(if (glasses + 1 == goal) "That's all your water for today" else "${glasses + 1} of $goal glasses") { store.water = glasses }
        }.clip(RoundedCornerShape(WIDGET)).drawBehind {
            val part = level.value
            if (part <= 0.001f) return@drawBehind
            val swing = sway.value
            val time = (1f - swing) * 20
            // Two waves run against each other, and the whole surface tips from side to side.
            fun wave(at: Float) = swing * (9.dp.toPx() * sin(at * 7f - time * 1.3f) + 6.dp.toPx() * sin(at * 4f + time) + 14.dp.toPx() * (at - 0.5f) * sin(time * 0.8f))
            if (flat) return@drawBehind drawPath(Path().apply {
                moveTo(0f, 0f)
                var y = 0f
                while (y <= size.height + 4f) { lineTo(size.width * part + wave(y / size.height) * 0.6f, y); y += 4f }
                lineTo(0f, size.height)
                close()
            }, accent, alpha = 0.6f)
            // The surface only moves while the level does.
            val high = if (part >= 0.999f) 0f else 5.dp.toPx()
            val top = size.height * (1f - part) + if (part >= 0.999f) swing * 12.dp.toPx() else 0f
            val wave = Path().apply {
                moveTo(0f, size.height)
                var x = 0f
                while (x <= size.width + 8f) {
                    lineTo(x, top + high * sin(x / size.width * 2 * PI + part * 12).toFloat() + wave(x / size.width))
                    x += 8f
                }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(wave, accent, alpha = 0.6f)
        },
    ) {
        val full = glasses >= goal
        val amount = item.has(Option.Litres)
        val litres = "%.1f of %.1f L".format(glasses * store.waterMl / 1000f, goal * store.waterMl / 1000f)
        if (flat) Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            SignIcon(if (full) Sign.Check else Sign.Drop, 28.dp)
            if (item.w > 1) Words("$glasses of $goal", Type.section, Modifier.weight(1f), lines = 1)
            if (item.w > 2 && amount) Words(litres, Type.body, lines = 1)
        } else Column(Modifier.fillMaxSize().padding(18.dp)) {
            SignIcon(if (full) Sign.Check else Sign.Drop, 26.dp)
            Spacer(Modifier.weight(1f))
            Words("$glasses", Type.clock.copy(fontSize = if (low) 46.sp else 64.sp), lines = 1)
            Words(if (item.w > 1) "of $goal glasses" else "of $goal", Type.body, lines = 1)
            if (item.h > 2 && amount) Words(litres, Type.small, lines = 1)
        }
    }
}

// The focus timer

/** Milliseconds until the timer ends. 0 when it is off, below 0 once it ran out. */
@Composable
fun timeLeft(): Long {
    val end = calm.store.timerEnd
    var now by remember(end) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(end) {
        while (end > now) {
            delay(if (end - now < 65_000) 1_000 else 5_000)
            now = System.currentTimeMillis()
        }
    }
    return if (end == 0L) 0 else (end - now).let { if (it == 0L) -1 else it }
}

fun minutes(left: Long): String {
    val seconds = ((left + 999) / 1000).toInt()
    if (seconds < 60) return "$seconds seconds"
    val whole = (seconds + 59) / 60
    return if (whole == 1) "1 minute" else "$whole minutes"
}

/** Time as a disc that gets smaller, because a shape is easier to feel than a number. */
@Composable
fun TimerWidget(ui: Ui, item: Item) {
    val store = calm.store
    val left = timeLeft()
    val part = if (left > 0) (left / (store.timerMinutes * 60_000f)).coerceIn(0f, 1f) else 0f
    val shown = animateFloatAsState(part, Motion.calm(), label = "timer")
    val accent = calm.wallpaper.accent
    val disc = @Composable { modifier: Modifier ->
        Box(modifier, Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                val line = 3.dp.toPx()
                drawCircle(Color.White.copy(alpha = 0.3f), r - line / 2, style = Stroke(line))
                val inner = r - 8.dp.toPx()
                drawCircle(Color.White.copy(alpha = 0.08f), inner)
                val turn = 360f * shown.value
                if (turn > 0f) drawArc(accent, -90f - turn, turn, true, center - Offset(inner, inner), Size(inner * 2, inner * 2))
            }
            if (left == 0L) SignIcon(Sign.Timer, 34.dp) else if (left < 0) SignIcon(Sign.Check, 38.dp, color = accent)
        }
    }
    // A length picked on its page starts at once, without asking how long.
    val start = LENGTHS[item[Option.Start].coerceIn(LENGTHS.indices)]
    val says = if (left > 0) "${minutes(left)} left" else if (left < 0) "Time's up" else if (start > 0) "Start $start minutes" else "Start a timer"
    val tap = Modifier.fillMaxSize().tap(label = "Focus timer, $says") {
        if (left < 0) Reminders.stopTimer(ui.activity)
        else if (left == 0L && start > 0) { Reminders.startTimer(ui.activity, start); ui.buzz() }
        else ui.timer = true
    }
    if (item.h == 1 || item.w > item.h) Row(tap.padding(16.dp, 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        disc(Modifier.fillMaxHeight().aspectRatio(1f))
        if (item.w > 1) Column(Modifier.weight(1f)) {
            Words(says, if (item.h > 1) Type.name else Type.section, lines = 2)
            if (store.now.isNotEmpty() && item.h > 1 && item.has(Option.Task)) Words(store.now, Type.body, Modifier.padding(top = 6.dp), Ink.soft, lines = 2)
        }
    } else Column(tap.padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        disc(Modifier.weight(1f).fillMaxWidth())
        Words(if (item.w > 1) (if (left == 0L && start > 0) "Start $start min" else says) else if (left > 0) "${(left + 59_999) / 60_000} m" else "Timer", Type.body, lines = 1)
    }
}

// Lists

/** Small things for every day. The ticks are gone the next morning. */
@Composable
fun Routine(ui: Ui, item: Item) {
    rememberMinute()
    val store = calm.store
    val lines = store.note(item.id).value.split('\n')
    val all = lines.drop(1).filter { it.isNotBlank() }
    val done = store.ticked(item.id)
    // A ticked line stays put for a moment, then makes room for the ones still open.
    var settled by remember { mutableStateOf(done) }
    LaunchedEffect(done) { delay(700); settled = done }
    Column(Modifier.fillMaxSize().padding(16.dp, 12.dp)) {
        Head(Sign.Routine, lines[0].ifBlank { "Routine" }, Modifier.tap(label = "Change this routine") { ui.sheet = Sheet.Widget(item.id) }) {
            if (all.isNotEmpty() && item.w > 2 && item.has(Option.Count)) Words("${all.count { it in done }}/${all.size}", Type.body, color = Ink.soft)
        }
        if (all.isEmpty()) Words(
            "Tap to add what you do every day", Type.body, Modifier.padding(top = 8.dp).tap { ui.sheet = Sheet.Widget(item.id) }, Ink.soft,
        ) else if (all.all { it in settled }) Box(Modifier.fillMaxSize(), Alignment.Center) { Words("All done today", Type.section) }
        else Fit {
            for (line in all.distinct().filter { it !in settled || item.has(Option.Ticked) }.sortedBy { it in settled }) key(line) {
                Line(line, line in done, onText = { ui.buzz(); store.tick(item.id, line) }) { ui.buzz(); store.tick(item.id, line) }
            }
        }
    }
}

/** The task list with its own button to add. The first one is the one thing in Focus. */
@Composable
fun Todo(ui: Ui, item: Item) {
    val store = calm.store
    val tasks = store.tasks
    Column(Modifier.fillMaxSize().padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp)) {
        if (item.has(Option.Title)) Head(Sign.List, "To do", Modifier.tap(label = "Open the to-do list") { ui.sheet = Sheet.Tasks }) {
            if (tasks.size > 1 && item.w > 2 && item.has(Option.Count)) Words("${tasks.size}", Type.body, color = Ink.soft)
            if (item.has(Option.Add)) SmallButton(Sign.Plus, "Add a task") { ui.task = "" }
        }
        // The one thing is already big in Focus, so it can be left out here.
        val skip = if (item.has(Option.One)) 0 else 1
        if (tasks.size <= skip) Words(if (tasks.isEmpty()) "Nothing to do" else "Nothing else to do", Type.body, Modifier.padding(top = 4.dp).tap { ui.task = "" }, Ink.soft)
        else Fit { tasks.forEachIndexed { index, task -> if (index >= skip) TaskLine(ui, task, index, strong = index == 0 && item.w > 2) } }
    }
}

/** A task from the list, which is gone a moment after it is ticked. */
@Composable
fun TaskLine(ui: Ui, task: String, index: Int, strong: Boolean = false) = key(task, index) {
    var done by remember { mutableStateOf(false) }
    if (done) LaunchedEffect(Unit) { delay(420); calm.store.finish(task) }
    Line(task, done, strong, onText = { if (index == 0) ui.task = task else { ui.buzz(); ui.promote(index - 1) } }) { done = !done; ui.buzz() }
}

@Composable
fun DoneToday(ui: Ui, item: Item) {
    rememberMinute()
    val done = calm.store.doneToday
    Column(Modifier.fillMaxSize().tap(label = "${done.size} done today") { ui.sheet = Sheet.Tasks }.padding(16.dp, 12.dp)) {
        Head(Sign.Check, if (item.w > 1) "Done today" else "Done")
        if (done.isEmpty()) return@Column Words("What you finish shows up here", Type.body, Modifier.padding(top = 8.dp), Ink.soft)
        if (item.has(Option.Number)) Words("${done.size}", Type.clock.copy(fontSize = 64.sp), Modifier.padding(top = 6.dp, bottom = 4.dp), lines = 1)
        if (item.has(Option.Names)) Fit { for (text in done) Words(text, Type.body, Modifier.padding(vertical = 2.dp), Color.White.copy(alpha = 0.9f), lines = 1) }
    }
}

// Countdown

/** A countdown's date and name. */
class Until(text: String) {
    val date: LocalDate? = runCatching { LocalDate.parse(text.substringBefore('|')) }.getOrNull()
    val name = text.substringAfter('|', "")
}

@Composable
fun Countdown(ui: Ui, item: Item) {
    rememberMinute()
    val until = Until(calm.store.note(item.id).value)
    val tap = Modifier.fillMaxSize().tap(label = "Change the countdown") { ui.sheet = Sheet.Widget(item.id) }
    val name = until.name.ifBlank { "Countdown" }
    val date = until.date ?: return Column(tap.padding(18.dp)) {
        SignIcon(Sign.Flag, 26.dp, color = calm.wallpaper.accent)
        Words("Tap to pick a date", Type.body, Modifier.padding(top = 10.dp), Ink.soft)
    }
    val days = ChronoUnit.DAYS.between(LocalDate.now(), date).toInt()
    fun some(count: Int, name: String) = if (count == 1) name else "${name}s"
    // From a week on it can count those instead.
    val weeks = if (item.has(Option.Weeks)) abs(days) / 7 else 0
    val rest = abs(days) % 7
    val number = if (days == 0) "Today" else if (weeks > 0) "$weeks" else "${abs(days)}"
    val unit = (if (weeks == 0) some(abs(days), "day") else some(weeks, "week") + if (rest > 0) ", $rest ${some(rest, "day")}" else "") + if (days < 0) " ago" else ""
    val dated = item[Option.Date].let { if (it < 0) item.h > 2 else it == 1 }
    if (item.h == 1) Row(tap.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        SignIcon(Sign.Flag, 26.dp, color = calm.wallpaper.accent)
        if (item.w > 2) Words(name, Type.body, Modifier.weight(1f), lines = 1)
        Words(if (days == 0) number else "$number $unit", Type.section, lines = 1)
    } else Column(tap.padding(18.dp, 14.dp)) {
        Head(Sign.Flag, name)
        Spacer(Modifier.weight(1f))
        Words(number, Type.clock.copy(fontSize = if (days == 0) 42.sp else if (number.length > 3 || dated && item.h == 2) 54.sp else 72.sp), lines = 1)
        Words(if (days == 0) "It's here" else unit, Type.body, lines = 1)
        if (dated) Words(date.format(DateTimeFormatter.ofPattern("EEE, MMM d")), Type.small, Modifier.padding(top = 4.dp), Ink.soft, lines = 1)
    }
}

// Brain dump

@Composable
fun ThoughtWidget(ui: Ui, item: Item) {
    val count = calm.store.thoughts.size
    val newest = calm.store.thoughts.firstOrNull()?.takeIf { item.has(Option.Newest) }
    Row(
        Modifier.fillMaxSize().tap(label = "Write down a thought") { ui.thought = true }.padding(horizontal = if (item.w > 1) 20.dp else 0.dp),
        Arrangement.spacedBy(12.dp, if (item.w > 1) Alignment.Start else Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        SignIcon(Sign.Thought, 28.dp, color = calm.wallpaper.accent)
        if (item.w > 1) Words(newest ?: if (item.w > 2) "What's on your mind?" else "Thought", Type.large, Modifier.weight(1f), lines = 1)
        if (item.w > 2 && count > 0 && item.has(Option.Count)) Words("$count", Type.body, color = Ink.soft)
    }
}
