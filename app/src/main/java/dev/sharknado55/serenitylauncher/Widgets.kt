package dev.sharknado55.serenitylauncher

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.em
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sharknado55.serenitykit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Keeps lettering readable on a bright wallpaper. */
fun TextStyle.lit() = copy(shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 14f))

/** Corner of every widget. */
val WIDGET = 32.dp

// What the Serene widgets show

@Composable
fun CalmWidget(ui: Ui, item: Item) {
    val density = LocalDensity.current
    val size = listOf(0.86f, 1f, 1.2f)[item[Option.Text].coerceIn(0, 2)]
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * size)) { Serene(ui, item) }
}

@Composable
private fun Serene(ui: Ui, item: Item) = when (item.kind) {
    Kind.FOCUS -> Focus(ui, item)
    Kind.BATTERY -> Battery(item)
    Kind.NOTE -> Note(ui, item)
    Kind.CLOCK -> Clock(ui, item)
    Kind.CALENDAR -> Coming(ui, item)
    Kind.WATER -> Water(ui, item)
    Kind.TIMER -> TimerWidget(ui, item)
    Kind.ROUTINE -> Routine(ui, item)
    Kind.TODO -> Todo(ui, item)
    Kind.COUNTDOWN -> Countdown(ui, item)
    Kind.DONE -> DoneToday(ui, item)
    Kind.THOUGHT -> ThoughtWidget(ui, item)
    Kind.PHOTO -> PhotoWidget(ui, item)
    Kind.COMPASS -> CompassWidget(ui, item)
    Kind.WEATHER -> WeatherWidget(ui, item)
    else -> Unit
}

fun signOf(kind: String) = when (kind) {
    Kind.FOCUS -> Sign.Target
    Kind.FOLDER -> Sign.Folder
    Kind.BATTERY -> Sign.Battery
    Kind.NOTE -> Sign.Note
    Kind.CLOCK -> Sign.Clock
    Kind.CALENDAR -> Sign.Calendar
    Kind.WATER -> Sign.Drop
    Kind.TIMER -> Sign.Timer
    Kind.ROUTINE -> Sign.Routine
    Kind.TODO -> Sign.List
    Kind.COUNTDOWN -> Sign.Flag
    Kind.DONE -> Sign.Check
    Kind.THOUGHT -> Sign.Thought
    Kind.PHOTO -> Sign.Photo
    Kind.COMPASS -> Sign.Compass
    Kind.WEATHER -> Sign.Weather
    else -> Sign.Widget
}

@Composable
fun rememberMinute(): Long {
    val time by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000 - value % 60_000 + 20)
        }
    }
    return time
}

fun now(time: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault())
fun LocalDateTime.say(pattern: String) = format(DateTimeFormatter.ofPattern(pattern))

@Composable
fun hours() = if (DateFormat.is24HourFormat(LocalContext.current)) "HH" else "hh"

/** Text beside its icon. */
@Composable
private fun Sentence(sign: Sign, text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.White, side: Int = 0) = Row(
    modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, aligned(side)), Alignment.CenterVertically,
) {
    SignIcon(sign, (style.fontSize.value * 1.1f).dp, color = color)
    Words(text, style, color = color, lines = 1)
}

@Composable
private fun Battery(item: Item) {
    val context = LocalContext.current
    var level by remember { mutableStateOf(0f) }
    var charging by remember { mutableStateOf(false) }
    /** Minutes until it is full. 0 when Android doesn't know. */
    var full by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val listener = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) / intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).toFloat()
                charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                full = if (charging && level < 1f) (context.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining() / 60_000).toInt().coerceAtLeast(0) else 0
            }
        }
        context.registerReceiver(listener, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose { context.unregisterReceiver(listener) }
    }
    val shown = animateFloatAsState(level, Motion.calm(), label = "battery")
    val fill = if (item.has(Option.Accent)) calm.wallpaper.accent.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.2f)
    Row(
        Modifier.fillMaxSize().clip(RoundedCornerShape(WIDGET))
            .drawBehind { drawRect(fill, size = Size(size.width * shown.value.coerceIn(0f, 1f), size.height)) }
            .padding(horizontal = 20.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Words("${(level * 100).roundToInt()}%", Type.head.copy(fontSize = 36.sp), Modifier.weight(1f), lines = 1)
        if (full > 0 && item.w > 2 && item.has(Option.Full)) Words(if (full < 60) "Full in $full min" else "Full in ${full / 60} h ${full % 60} min", Type.body, lines = 1)
        if (item.has(Option.Icon)) SignIcon(if (charging) Sign.Bolt else Sign.Battery, 28.dp, color = if (charging && !item.has(Option.Accent)) calm.wallpaper.accent else Color.White)
    }
}

@Composable
private fun Note(ui: Ui, item: Item) {
    val text = calm.store.note(item.id).value.trim()
    val side = if (item.has(Option.Centred)) 1 else 0
    val whole = Modifier.fillMaxWidth()
    Column(Modifier.fillMaxSize().tap(label = "Edit note") { ui.sheet = Sheet.Note(item.id) }.padding(18.dp).clipToBounds(), horizontalAlignment = aligned(side)) {
        if (item.has(Option.Icon)) {
            SignIcon(Sign.Note, 24.dp, color = calm.wallpaper.accent)
            Spacer(Modifier.height(10.dp))
        }
        val plain = Type.body.copy(lineHeight = 1.4.em)
        if (text.isEmpty()) Words("Tap to write", Type.body, whole, Ink.soft, written(side))
        else if (!item.has(Option.Title)) Words(text, plain, whole, align = written(side)) else {
            Words(text.lineSequence().first(), Type.section, whole, align = written(side), lines = 2)
            val rest = text.substringAfter('\n', "").trim()
            if (rest.isNotEmpty()) Words(rest, plain, whole.padding(top = 8.dp), Color.White.copy(alpha = 0.9f), written(side))
        }
    }
}

@Composable
private fun Clock(ui: Ui, item: Item) {
    val context = LocalContext.current
    val minute = rememberMinute()
    val time = now(minute)
    val alarm = if (!item.has(Option.Alarm)) null else remember(minute, ui.arrive.targetValue) {
        context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.takeIf { it - minute < 86_400_000L }?.let(::now)
    }
    val size = with(LocalDensity.current) { ui.grid.size(item).let { it.width.toDp().value to it.height.toDp().value } }
    val clock = hours()
    val tap = Modifier.fillMaxSize().tap(label = "Open the clock") { ui.openClock() }
    val dial = Dial.of(item.id)
    val own = dial.face
    val side = dial.side ?: 0
    // Short ones put the date beside the time.
    if (item.h == 1) Row(tap.padding(horizontal = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        val face = own?.takeIf { it != Face.Stacked } ?: Face.Classic
        val alone = item.w < 3 || face == Face.Day || dial.date == Dial.HIDDEN
        @Composable fun Date() = Words(time.say("EEE, MMM d"), Type.body, Modifier.tap(label = "Open the calendar") { ui.openCalendar(minute) }, lines = 1)
        if (!alone && dial.date == Dial.ABOVE) Date()
        Box(if (alone) Modifier.fillMaxWidth() else Modifier, listOf(Alignment.CenterStart, Alignment.Center, Alignment.CenterEnd)[side]) {
            ClockFace(face, dial, time, clock, (size.first - 40) * if (alone) 1f else 0.5f, size.second - 24, side = side)
        }
        if (!alone && dial.date != Dial.ABOVE) Date()
    } else Column(tap.padding(18.dp, 16.dp), stacked(dial.level ?: 0), aligned(side)) {
        val face = own ?: if (item.w < 4) Face.Stacked else Face.Classic
        val room = size.second - 32 - (if (dial.date == Dial.HIDDEN) 0 else 30) - if (alarm != null) 30 else 0
        @Composable fun Date() = Sentence(Sign.Calendar, time.say(if (item.w > 2) "EEEE, MMMM d" else "EEE, MMM d"), Type.body, Modifier.tap(label = "Open the calendar") { ui.openCalendar(minute) }, side = side)
        if (dial.date == Dial.ABOVE) Date()
        ClockFace(face, dial, time, clock, size.first - 36, room - 6, side = side)
        // Until it is given a height, the time is at the top and the date at the bottom.
        if (dial.level == null && dial.date != Dial.ABOVE) Spacer(Modifier.weight(1f))
        if (dial.date != Dial.ABOVE && dial.date != Dial.HIDDEN) Date()
        if (alarm != null) Sentence(Sign.Alarm, alarm.say(if (clock == "HH") "HH:mm" else "h:mm a"), Type.body, Modifier.padding(top = 4.dp), Ink.soft, side)
    }
}

@Composable
private fun Coming(ui: Ui, item: Item) {
    val context = LocalContext.current
    val minute = rememberMinute()
    val days = AHEAD[item[Option.Days].coerceIn(AHEAD.indices)]
    val events = item.has(Option.Events)
    val plans by produceState<List<Plan>?>(null, minute / 5, ui.arrive.targetValue, ui.ask == null, days) {
        value = withContext(Dispatchers.IO) { if (Agenda.allowed(context)) Agenda.coming(context, days) else null }
    }
    val clock = hours()
    val list = if (events) plans?.filter { it.time != null || item.has(Option.AllDay) } else emptyList()
    val tasks = if (item.has(Option.Tasks)) calm.store.tasks.take(3) else emptyList()
    Column(
        Modifier.fillMaxSize().tap(label = "Open the calendar") {
            if (list == null) (ui.activity as MainActivity).askCalendar() else ui.openCalendar(minute)
        }.padding(18.dp),
    ) {
        if (list.isNullOrEmpty() && tasks.isEmpty()) {
            SignIcon(Sign.Calendar, 26.dp, color = calm.wallpaper.accent)
            Words(if (list == null) "Tap to show your events" else if (!events) "Nothing to do" else if (days == 1) "Nothing today" else "Nothing in the next $days days", Type.body, Modifier.padding(top = 10.dp))
            return@Column
        }
        val today = now(minute).toLocalDate()
        @Composable fun Heading(sign: Sign, text: String) = Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            SignIcon(sign, 18.dp, color = calm.wallpaper.accent)
            Words(text, Type.section.copy(fontSize = 20.sp), lines = 1)
        }
        @Composable fun Day(day: LocalDate, there: List<Plan>) = there.forEachIndexed { index, plan ->
            // A day and its first event stay together, so no day is left without one.
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                if (index == 0) Heading(Sign.Calendar, if (day == today) "Today" else if (day == today.plusDays(1)) "Tomorrow" else day.format(DateTimeFormatter.ofPattern(if (day < today.plusDays(7)) "EEE d" else "EEE, MMM d")))
                Words(plan.title, Type.body, lines = 1)
                if (item.has(Option.Times)) Words(plan.time?.format(DateTimeFormatter.ofPattern(if (clock == "HH") "HH:mm" else "h:mm a")) ?: "All day", Type.small, color = Ink.soft)
            }
        }
        Fit {
            val byDay = list.orEmpty().groupBy { it.day }
            byDay[today]?.let { Day(today, it) }
            tasks.forEachIndexed { index, task ->
                Column(Modifier.fillMaxWidth().padding(bottom = if (index == tasks.lastIndex) 10.dp else 0.dp)) {
                    if (index == 0) Heading(Sign.List, "To do")
                    TaskLine(ui, task, index)
                }
            }
            for ((day, there) in byDay) if (day != today) Day(day, there)
            if (list == null) Words("Tap to show your events", Type.small, color = Ink.soft)
        }
    }
}

// Focus: the time, what's next and the one task

@Composable
private fun Focus(ui: Ui, item: Item) {
    // While it is picked, its parts are rows that can be pulled around, see [Pieces].
    if (!ui.opened(item)) FocusFace(ui, item)
}

/** Focus as it looks when nobody is changing it. */
@Composable
fun FocusFace(ui: Ui, whole: Item) {
    val item = whole.copy(ref = whole.fitting.joinToString(",") { it.name })
    val parts = item.parts
    val center = calm.store.clockFirst
    // Without room for what's next, the date moves to the clock instead of going with it.
    val dial = if (Part.Clock in parts) Dial.of(item.id).let { if (it.date == null && Part.Next in whole.parts && Part.Next !in parts) it.copy(date = Dial.BELOW) else it } else Dial()
    val side = dial.side ?: if (center) 1 else 0
    val quiet = animateFloatAsState(if (ui.away != null) 0f else 1f, Motion.calm(), label = "quiet")
    val inset = if (item.glass) 18.dp else 3.dp
    Column(
        Modifier.fillMaxSize().clipToBounds().padding(horizontal = inset, vertical = if (item.glass) 16.dp else 0.dp)
            .graphicsLayer { alpha = quiet.value.coerceIn(0f, 1f) },
        // Alone, a part sits in the middle of its place.
        stacked(dial.level ?: if (parts.size == 1) 1 else 0),
        aligned(side),
    ) {
        parts.forEachIndexed { index, part ->
            if (index > 0) Spacer(Modifier.height(if (parts[index - 1] == Part.Clock) (if (dial.face in listOf(Face.Day, Face.Hands)) 10.dp else if (dial.date == Dial.BELOW) 8.dp else 0.dp) else if (part == Part.Also) (if (center) 4.dp else 12.dp) else if (center) 14.dp else if (part == Part.Now) 24.dp else 14.dp))
            when (part) {
                Part.Clock -> BigClock(ui, item, dial, side)
                // A date with a place of its own belongs to the clock.
                Part.Next -> Next(ui, side, date = dial.date == null)
                Part.Now -> Now(ui, small = center || item.w < 3, narrow = item.w < 3, side = side)
                Part.Also -> Also(ui, item[Option.Most].takeIf { it > 0 } ?: if (center && parts.size > 1) 2 else 3, alone = parts.size == 1, side = side)
            }
        }
    }
}

@Composable
private fun BigClock(ui: Ui, item: Item, dial: Dial, side: Int) {
    val minute = rememberMinute()
    val time = now(minute)
    val size = with(LocalDensity.current) { ui.grid.size(item).let { it.width.toDp().value to it.height.toDp().value } }
    val face = dial.face ?: if (calm.store.clockFirst) Face.Stacked else Face.Classic
    val inset = if (item.glass) 36 else 6
    // The other parts keep at least half of the widget.
    val alone = item.parts.size == 1
    val date = dial.date == Dial.BELOW || dial.date == Dial.ABOVE
    val whole = size.second - (if (item.glass) 32 else 0) - if (date) 30 else 0
    val tall = if (alone) whole else minOf(face.tall, size.second * 0.55f)
    @Composable fun Date() = Words(time.say("EEEE, MMMM d"), Type.body.lit(), Modifier.fillMaxWidth().tap(label = "Open the calendar") { ui.openCalendar(minute) }, align = written(side), lines = 1)
    if (dial.date == Dial.ABOVE) Date()
    // Made bigger by hand, it may take up to three quarters.
    Box(Modifier.tap(label = "Open the clock") { ui.openClock() }) {
        ClockFace(face, dial, time, hours(), size.first - inset, tall, if (alone) whole else size.second * 0.75f, if (face == Face.Stacked) 158f else 128f, side, lit = true)
    }
    if (dial.date == Dial.BELOW) Date()
}

@Composable
private fun Next(ui: Ui, side: Int, date: Boolean) = Column(Modifier.fillMaxWidth()) {
    val context = LocalContext.current
    val store = calm.store
    val minute = rememberMinute()
    val event by produceState<Event?>(null, minute, ui.arrive.targetValue, store.showEvent, ui.ask == null) {
        value = if (store.showEvent) withContext(Dispatchers.IO) { Agenda.next(context) } else null
    }
    if (date) Words(now(minute).say("EEEE, MMMM d"), Type.body.lit(), Modifier.fillMaxWidth().tap(label = "Open the calendar") { ui.openCalendar(minute) }, align = written(side))
    if (!store.showEvent) return@Column
    val next = event
    if (next != null) Sentence(
        Sign.Calendar, next.countdown(minute), Type.body.copy(fontWeight = FontWeight(600)).lit(), Modifier.padding(top = 2.dp).tap(label = "Open the calendar") { ui.openCalendar(next.start) }, calm.wallpaper.accent, side,
    ) else if (!Agenda.allowed(context)) Sentence(
        Sign.Calendar, "Show my next event", Type.body.lit(),
        Modifier.padding(top = 2.dp).tap { (ui.activity as MainActivity).askCalendar() }, Ink.soft, side,
    )
}

@Composable
private fun Now(ui: Ui, small: Boolean, narrow: Boolean, side: Int) {
    val store = calm.store
    val task = store.now
    val steps = store.steps(task)
    // With small steps, the big words are the next step and the task is only named.
    val now = steps?.left?.first() ?: task
    if (steps != null && !narrow) Words(
        "$task, step ${steps.done + 1} of ${steps.done + steps.left.size}", Type.body.lit(),
        Modifier.fillMaxWidth().padding(bottom = 6.dp).tap(label = "Change task") { ui.task = task }, Color.White.copy(alpha = 0.9f), align = written(side), lines = 1,
    )
    key(task, now) {
        // A new task rises from the list below it.
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, Motion.pop()) }
        var done by remember { mutableStateOf(false) }
        val gone = animateFloatAsState(if (done) 1f else 0f, Motion.pop(), label = "done")
        if (done) LaunchedEffect(Unit) { delay(520); store.finishStep(task) }
        val style = when {
            narrow -> Type.section.copy(fontSize = 20.sp)
            small || now.length > 44 -> Type.now.copy(fontSize = 30.sp)
            now.length > 24 -> Type.now.copy(fontSize = 38.sp)
            else -> Type.now
        }.lit()
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(if (narrow) 0.dp else if (side == 1) 4.dp else 12.dp, aligned(side))) {
            if (now.isNotEmpty()) Tick(done, if (narrow) 24 else 32, "Mark $now done") { done = !done; ui.buzz(strong = true) }
            Words(
                now.ifEmpty { "Pick one thing" },
                style.copy(textDecoration = if (done) TextDecoration.LineThrough else null),
                Modifier.weight(1f, fill = side == 0).padding(top = if (style.fontSize.value > 32) 0.dp else if (narrow) 11.dp else 4.dp)
                    .tap(label = if (task.isEmpty()) "Pick one thing" else "Change task") { ui.task = task }
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(side / 2f, 0f)
                        val size = 0.55f + 0.45f * rise.value
                        scaleX = size
                        scaleY = size
                        translationY = (1f - rise.value) * 64.dp.toPx()
                        translationX = gone.value * 18.dp.toPx()
                        alpha = (0.3f + 0.7f * rise.value).coerceIn(0f, 1f) * (1f - 0.6f * gone.value.coerceIn(0f, 1f))
                    },
                align = written(side), lines = if (small) 2 else 3,
            )
        }
    }
}

@Composable
private fun Also(ui: Ui, most: Int, alone: Boolean, side: Int) {
    val store = calm.store
    Fit(middle = side == 1) {
        val shown = store.also.take(most)
        shown.forEachIndexed { index, text ->
            key(text, index) {
                var done by remember { mutableStateOf(false) }
                if (done) LaunchedEffect(Unit) { delay(380); store.finish(text) }
                // The circle is as far from its words as the big one, see [Now].
                Row((if (side == 1) Modifier else Modifier.fillMaxWidth()).heightIn(min = 44.dp), Arrangement.spacedBy(if (side == 1) 0.dp else 8.dp, aligned(side)), Alignment.CenterVertically) {
                    Tick(done, 24, "Mark $text done") { done = !done; ui.buzz() }
                    Words(text, Type.large.lit(), Modifier.weight(1f, fill = side == 0).tap(label = "Do $text now") { ui.promote(index) }, lines = 1)
                }
            }
        }
        // Inside Focus an empty list takes no room. On its own it says why it is empty.
        if (shown.isEmpty() && alone) Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).tap { ui.task = "" }, when (side) { 0 -> Alignment.CenterStart; 1 -> Alignment.Center; else -> Alignment.CenterEnd }) {
            Words("Nothing else to do", Type.large.lit(), color = Ink.soft)
        }
    }
}

/** A column that leaves out what does not fit, instead of squashing it. In the [middle], rows stay in line with each other. */
@Composable
fun Fit(middle: Boolean = false, content: @Composable () -> Unit) = Layout(content) { rows, limits ->
    var used = 0
    val placed = ArrayList<Placeable>()
    for (row in rows) {
        val next = row.measure(limits.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        if (used + next.height > limits.maxHeight) break
        placed += next
        used += next.height
    }
    layout(limits.maxWidth, used) {
        val x = if (middle) (limits.maxWidth - (placed.maxOfOrNull { it.width } ?: 0)) / 2 else 0
        var y = 0
        for (row in placed) { row.place(x, y); y += row.height }
    }
}

@Composable
fun Tick(on: Boolean, size: Int, label: String, onTap: () -> Unit) {
    val accent = calm.wallpaper.accent
    val grow = animateFloatAsState(if (on) 1.14f else 1f, Motion.pop(), label = "tick")
    Box(Modifier.offset(x = (-6).dp).size(44.dp).tap(label = label, onTap = onTap), Alignment.Center) {
        val ring = if (on) Modifier.background(accent, CircleShape) else Modifier.border(if (size > 28) 3.dp else 2.dp, Color.White, CircleShape)
        Box(Modifier.size(size.dp).graphicsLayer { scaleX = grow.value; scaleY = grow.value }.then(ring), Alignment.Center) {
            if (on) SignIcon(Sign.Check, (size * 0.66f).dp, color = Ink.on(accent))
        }
    }
}

/** Focus opened up for editing: every part is a row, and its grip moves it. */
@Composable
fun Pieces(ui: Ui, item: Item) {
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val rows = remember { HashMap<Part, LayoutCoordinates>() }
    fun bounds() = place[0]?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero
    fun index(y: Float) = item.parts.filter { it != ui.partDrag?.part }.count { part -> rows[part]?.takeIf { it.isAttached }?.boundsInRoot()?.let { y > it.center.y } == true }
    Column(Modifier.fillMaxSize().onPlaced { place[0] = it }.padding(6.dp), Arrangement.spacedBy(8.dp)) {
        for (part in item.parts) key(part) {
            val pulled = ui.partDrag?.part == part
            Piece(
                part,
                Modifier.weight(part.share).onPlaced { rows[part] = it }.graphicsLayer { alpha = if (pulled) 0.25f else 1f },
                Modifier.partTouch(ui, item, part, ::bounds, ::index),
            )
        }
    }
}

@Composable
fun Piece(part: Part, modifier: Modifier, grip: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().glass(24.dp).padding(start = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    val time = now(rememberMinute())
    val store = calm.store
    val (text, style) = when (part) {
        Part.Clock -> time.say("${hours()}:mm") to Type.head
        Part.Next -> time.say("EEEE, MMMM d") to Type.body
        Part.Now -> store.now.ifEmpty { "Pick one thing" } to Type.name
        Part.Also -> store.also.joinToString("\n").ifEmpty { "Nothing else yet" } to Type.body
    }
    Column(Modifier.weight(1f)) {
        Words(part.title, Type.small, color = Ink.soft, lines = 1)
        Words(text, style, lines = 2)
    }
    Box(grip.width(64.dp).fillMaxHeight(), Alignment.Center) { SignIcon(Sign.Grip, 26.dp) }
}

// Widgets from other apps

/** A widget from an imported setup that Android wants the user to agree to first. */
@Composable
private fun Wanted(ui: Ui, item: Item) {
    val info = remember(item.ref) { calm.widgets.installedProviders.firstOrNull { it.provider.flattenToString() == item.ref } }
    val name = info?.loadLabel(ui.activity.packageManager)
    Box(
        Modifier.fillMaxSize().then(if (info != null) Modifier.tap(label = "Add $name") { (ui.activity as MainActivity).addWidget(info, item.id) } else Modifier).padding(18.dp),
        Alignment.Center,
    ) {
        Words(if (info != null) "Tap to add $name" else "This widget's app isn't on this phone. Hold to remove it.", Type.body, color = if (info != null) Color.White else Ink.soft, align = TextAlign.Center)
    }
}

@Composable
fun OtherWidget(ui: Ui, item: Item) {
    val number = item.ref.toIntOrNull() ?: return Wanted(ui, item)
    val info = remember(number, calm.apps) { calm.widgets.getAppWidgetInfo(number) }
    if (info == null) return Box(Modifier.fillMaxSize().padding(18.dp), Alignment.Center) {
        Words("This widget's app is gone. Hold to remove it.", Type.body, color = Ink.soft, align = TextAlign.Center)
    }
    val view = remember(number) {
        calm.host.createView(ui.activity, number, info).apply { setPadding(0, 0, 0, 0) }
    }
    DisposableEffect(view) { ui.views[item.id] = view; onDispose { ui.views.remove(item.id) } }
    // Glass is a card of ours, so the widget gets a margin in it. Without glass it fills its whole place.
    val inset = if (item.glass) 16 else 0
    val size = with(LocalDensity.current) { ui.grid.size(item).let { it.width.toDp().value.toInt() - 2 * inset to it.height.toDp().value.toInt() - 2 * inset } }
    LaunchedEffect(view, size) {
        @Suppress("DEPRECATION")
        view.updateAppWidgetSize(null, size.first, size.second, size.first, size.second)
    }
    AndroidView({ view }, Modifier.fillMaxSize().padding(inset.dp).clip(RoundedCornerShape(WIDGET - inset.dp)))
}
