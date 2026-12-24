package dev.sharknado55.serenitylauncher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.sharknado55.serenitykit.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Lines that can be dragged into another order by their grip. */
@Composable
private fun Lines(lines: List<String>, onOrder: (List<String>) -> Unit, first: @Composable (String) -> Unit = {}, last: @Composable (String) -> Unit = {}, onTap: ((String) -> Unit)? = null) {
    var held by remember { mutableIntStateOf(-1) }
    var by by remember { mutableFloatStateOf(0f) }
    val now by rememberUpdatedState(lines)
    Column {
        lines.forEachIndexed { index, line ->
            key(line, lines.subList(0, index).count { it == line }) {
                val mine by rememberUpdatedState(index)
                Row(
                    Modifier.fillMaxWidth().zIndex(if (held == index) 1f else 0f).rowShift(index, held, by, lines.size)
                        .heightIn(min = ROW.dp, max = ROW.dp).padding(start = 12.dp),
                    Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
                ) {
                    first(line)
                    Words(line, Type.body, Modifier.weight(1f).then(if (onTap != null) Modifier.tap { onTap(line) } else Modifier), lines = 2)
                    last(line)
                    if (lines.size > 1) Box(
                        Modifier.size(44.dp).semantics { contentDescription = "Drag to move $line" }.pointerInput(Unit) {
                            val high = ROW.dp.toPx()
                            detectVerticalDragGestures(
                                onDragStart = { held = mine; by = 0f },
                                onDragCancel = { held = -1 },
                                onDragEnd = {
                                    val to = (held + (by / high).roundToInt()).coerceIn(0, now.size - 1)
                                    if (held >= 0 && to != held) onOrder(now.toMutableList().apply { add(to, removeAt(held)) })
                                    held = -1
                                    by = 0f
                                },
                            ) { change, moved -> change.consume(); by += moved }
                        },
                        Alignment.Center,
                    ) { SignIcon(Sign.Grip, 20.dp, color = Ink.soft) }
                }
            }
        }
    }
}

private const val ROW = 56

/** Moves a row with the finger, and the others out of its way. */
@Composable
private fun Modifier.rowShift(index: Int, held: Int, by: Float, count: Int): Modifier {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val high = with(density) { ROW.dp.toPx() }
    val to = if (held < 0) -1 else (held + (by / high).roundToInt()).coerceIn(0, count - 1)
    val aside = if (held < 0 || index == held) 0f else if (index in (held + 1)..to) -high else if (index in to until held) high else 0f
    val shift = animateFloatAsState(aside, if (held < 0) snap() else Motion.pop(), label = "row")
    return graphicsLayer { translationY = if (index == held) by else shift.value }
}

// Tasks, thoughts and what was done

@Composable
fun ColumnScope.TaskList(ui: Ui) {
    val store = calm.store
    var new by remember { mutableStateOf("") }
    Field(new, "Add a task", onDone = { if (new.isNotBlank()) ui.addTask(new.trim(), first = false); new = "" }) { new = it }
    val tasks = store.tasks
    Spacer(Modifier.height(12.dp))
    if (tasks.isEmpty()) Words("Nothing to do.", Type.body, Modifier.padding(12.dp), Ink.soft) else {
        Group {
            Lines(tasks, { store.tasks = it; ui.buzz() }, first = { task ->
                var done by remember { mutableStateOf(false) }
                if (done) LaunchedEffect(Unit) { delay(420); store.finish(task) }
                Tick(done, 24, "Mark $task done") { done = !done; ui.buzz() }
            }) { ui.task = it }
        }
        Words(if (tasks.size > 1) "The top one is your one thing. Drag to change the order, tap to edit." else "Tap it to edit it or break it into small steps.", Type.small, Modifier.padding(12.dp, 10.dp), Ink.soft)
    }

    Section("Brain dump")
    Group {
        Link(Sign.Thought, "Write down a thought", "Sort it out later") { ui.thought = true }
        store.thoughts.forEachIndexed { index, thought ->
            key(thought, index) {
                fun drop() { store.thoughts = store.thoughts.filterIndexed { i, _ -> i != index } }
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Words(thought, Type.body, Modifier.weight(1f).padding(vertical = 8.dp))
                    SmallButton(Sign.List, "Make $thought a task") { drop(); ui.addTask(thought, first = false); ui.say("Added to your list") }
                    SmallButton(Sign.Remove, "Delete $thought") { val old = store.thoughts; drop(); ui.say("Thought deleted") { store.thoughts = old } }
                }
            }
        }
    }

    val done = store.doneToday
    Section(if (done.isEmpty()) "Done today" else "Done today: ${done.size}")
    if (done.isEmpty()) Words("What you finish shows up here.", Type.body, Modifier.padding(horizontal = 12.dp), Ink.soft) else Group {
        for (text in done) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            SignIcon(Sign.Check, 20.dp, color = calm.wallpaper.accent)
            Words(text, Type.body, Modifier.weight(1f), lines = 2)
            SmallButton(Sign.Close, "Take $text off this list") { store.unlog(text) }
        }
    }
    Section("Reminders")
    Group { Link(Sign.Bell, "Reminders", remindersNow()) { ui.sheet = null; ui.settings = "Reminders" } }
}

// What a widget can change

fun editable(item: Item) = !item.icon && item.kind != Kind.OTHER

@Composable
fun ColumnScope.WidgetEditor(ui: Ui, id: Int) {
    val store = calm.store
    val item = store.items.orEmpty().firstOrNull { it.id == id } ?: return
    when (item.kind) {
        Kind.ROUTINE -> {
            RoutineEditor(item)
            Section("Look")
            Group {
                Show(item, Option.Ticked, "Ticked ones", "They go to the end of the list")
                Show(item, Option.Count, "Count", "How many are done, on a wide widget")
                WordSize(item)
            }
        }
        Kind.COUNTDOWN -> {
            CountdownEditor(item)
            Section("Look")
            Group {
                Pick("Counts in", listOf("Days", "Weeks"), item[Option.Weeks]) { item[Option.Weeks] = it }
                Toggle("The date", "Below the days", item[Option.Date].let { if (it < 0) item.h > 2 else it == 1 }) { item[Option.Date] = if (it) 1 else 0 }
            }
        }
        Kind.WEATHER -> WeatherEditor(ui, item)
        Kind.WATER -> Group {
            Slider("Today", store.water, 0..maxOf(store.waterGoal, store.water), "", { if (it == 1) "1 glass" else "$it glasses" }) { store.water = it }
            Slider("Goal", store.waterGoal, 3..16, "", { "$it glasses" }) { store.waterGoal = it }
            Slider("One glass", store.waterMl / 50, 2..15, "", { "${it * 50} ml" }) { store.waterMl = it * 50 }
            Show(item, Option.Litres, "Litres", "On a wide or tall widget")
        }
        Kind.TODO -> {
            Sample(ui, item)
            Group {
                Show(item, Option.One, "The one thing", "Turn it off if Focus already shows it")
                Show(item, Option.Title, "Heading")
                if (item.has(Option.Title)) {
                    Show(item, Option.Add, "Button to add")
                    Show(item, Option.Count, "Count", "On a wide widget")
                }
                WordSize(item)
            }
        }
        Kind.CALENDAR -> {
            Sample(ui, item)
            Group {
                Either(ui, item, Option.Events, "Events", Option.Tasks)
                if (item.has(Option.Events)) {
                    Show(item, Option.AllDay, "All-day events", "Holidays and birthdays too")
                    Show(item, Option.Times, "Times")
                }
                Either(ui, item, Option.Tasks, "Tasks", Option.Events, "The first three of your to-do list, to tick here")
                if (item.has(Option.Events)) Pick("Looks ahead", listOf("Today", "3 days", "Week", "2 weeks"), item[Option.Days]) { item[Option.Days] = it }
                WordSize(item)
            }
        }
        Kind.NOTE -> {
            Sample(ui, item)
            Group {
                Show(item, Option.Title, "Big first line")
                Show(item, Option.Icon, "Icon")
                Pick("Side", listOf("Left", "Centre"), item[Option.Centred]) { item[Option.Centred] = it }
                WordSize(item)
            }
        }
        Kind.TIMER -> {
            Sample(ui, item)
            Group {
                Pick("A tap starts", listOf("Ask me", "15 m", "25 m", "45 m"), item[Option.Start]) { item[Option.Start] = it }
                Show(item, Option.Task, "Your task", "Beside the disc, on a wide widget")
            }
        }
        Kind.DONE -> {
            Sample(ui, item)
            Group {
                Either(ui, item, Option.Number, "Big number", Option.Names)
                Either(ui, item, Option.Names, "What you finished", Option.Number)
                WordSize(item)
            }
        }
        Kind.THOUGHT -> {
            Sample(ui, item)
            Group {
                Show(item, Option.Newest, "Your newest thought", "Instead of the question")
                Show(item, Option.Count, "Count", "On a wide widget")
                WordSize(item)
            }
        }
        Kind.BATTERY -> {
            Sample(ui, item)
            Group {
                Show(item, Option.Accent, "Accent colour")
                Show(item, Option.Icon, "Icon")
                Show(item, Option.Full, "Time until full", "While charging, if your phone knows it")
            }
        }
        Kind.COMPASS -> {
            Sample(ui, item)
            Group {
                Show(item, Option.Degrees, "Degrees")
                Show(item, Option.Letters, "East, south and west")
            }
        }
        Kind.PHOTO -> {
            Sample(ui, item)
            Group {
                Link(Sign.Photo, "Choose another photo", "Serenity keeps its own copy") { (ui.activity as MainActivity).pickPhoto(item.id) }
                Pick("Shows", listOf("Fill the space", "Whole photo"), item[Option.Whole]) { item[Option.Whole] = it }
                // Square glass would stick out behind round corners.
                Pick("Corners", listOf("Rounded", "Round"), item[Option.Round]) { item[Option.Round] = it; if (it == 1) ui.change(item, item.copy(glass = false)) }
            }
        }
        Kind.FOCUS -> {
            Section("Shows")
            Group {
                for (part in Part.entries) Toggle(part.title, "", part in item.parts) { on ->
                    val parts = if (on) item.parts + part else item.parts - part
                    if (parts.isEmpty()) ui.say("One part has to stay")
                    else ui.change(item, item.copy(ref = parts.joinToString(",") { it.name }))
                }
                if (Part.Also in item.parts) Slider("How many", item[Option.Most].takeIf { it > 0 } ?: 3, 1..6, "", { "Up to $it" }) { item[Option.Most] = it }
            }
        }
    }
    if (item.kind == Kind.CLOCK || item.kind == Kind.FOCUS && Part.Clock in item.parts) {
        ClockEditor(ui, item)
        if (item.kind == Kind.CLOCK) {
            Spacer(Modifier.height(12.dp))
            Group { Show(item, Option.Alarm, "Next alarm", "Below the date, within a day of it") }
        }
        Section("Clock style")
        Faces(item)
        Group { Link(Sign.Letters, "Clock font", fontName(store.clockFont.ifEmpty { store.font })) { ui.sheet = null; ui.fontForClock = true; ui.settings = "Fonts" } }
    }
    Spacer(Modifier.height(12.dp))
    if (item.kind == Kind.WATER) {
        Group { Link(Sign.Bell, "Reminders", remindersNow()) { ui.sheet = null; ui.settings = "Reminders" } }
        Spacer(Modifier.height(12.dp))
    }
    // A photo that fills its place covers the glass.
    if (item.kind != Kind.PHOTO || item.has(Option.Whole) && !item.has(Option.Round)) Group { Toggle("Glass behind it", "", item.glass) { ui.change(item, item.copy(glass = it)) } }
    Spacer(Modifier.height(16.dp))
    Pill("Done", Modifier.fillMaxWidth(), strong = true) { ui.sheet = null }
}

/** Something a widget can show or leave out. */
@Composable
fun Show(item: Item, option: Option, title: String, detail: String = "") = Toggle(title, detail, item.has(option)) { item[option] = if (it) 1 else 0 }

/** The same, but [other] has to be there when this is not, or the widget would be empty. */
@Composable
private fun Either(ui: Ui, item: Item, option: Option, title: String, other: Option, detail: String = "") = Toggle(title, detail, item.has(option)) {
    if (it || item.has(other)) item[option] = if (it) 1 else 0 else ui.say("One of them has to stay")
}

@Composable
private fun Pick(title: String, names: List<String>, chosen: Int, onPick: (Int) -> Unit) {
    Words(title, Type.body, Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp))
    Choice(names, chosen, onPick)
}

@Composable
private fun WordSize(item: Item) = Pick("Words", listOf("Small", "Normal", "Large"), item[Option.Text]) { item[Option.Text] = it }

/** The widget as it will look, out of reach of the finger. */
@Composable
private fun Sample(ui: Ui, item: Item) {
    val density = LocalDensity.current
    val full = ui.grid.size(item)
    // A very tall widget is shown smaller, so the choices below stay in view.
    val shrink = with(density) { minOf(1f, 260.dp.toPx() / full.height) }
    val plate = if (item.glass) Modifier.glass(WIDGET) else Modifier.drawBehind {
        // Without glass its words reach its edges, so the outline keeps its distance.
        val out = 10.dp.toPx()
        drawRoundRect(Color.White, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(WIDGET.toPx()), Stroke(1.5f.dp.toPx()), 0.25f)
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(with(density) { (full.height * shrink).toDp() }), Alignment.Center) {
        Box(Modifier.requiredSize(with(density) { full.width.toDp() }, with(density) { full.height.toDp() }).graphicsLayer { scaleX = shrink; scaleY = shrink }.then(plate)) {
            if (item.kind == Kind.FOCUS) FocusFace(ui, item) else CalmWidget(ui, item)
        }
        Box(Modifier.fillMaxSize().blocks())
    }
    Spacer(Modifier.height(16.dp))
}

/** Where the clock is in its widget, how big and in which colour, with the widget as it will look. */
@Composable
private fun ClockEditor(ui: Ui, item: Item) {
    val store = calm.store
    val dial = Dial.of(item.id)
    val focus = item.kind == Kind.FOCUS
    fun change(to: Dial) = to.keep(item.id)
    Section("Clock")
    Sample(ui, item)
    Group {
        Slider("Size", dial.size.coerceAtMost(if (focus) 160 else 100), 40..if (focus) 160 else 100, "%") { change(dial.copy(size = it)) }
        Pick("Side", listOf("Left", "Centre", "Right"), dial.side ?: if (focus && store.clockFirst) 1 else 0) { change(dial.copy(side = it)) }
        Pick("Height", listOf("Top", "Middle", "Bottom"), dial.level ?: if (focus && item.parts.size == 1) 1 else 0) { change(dial.copy(level = it)) }
        Pick("Date", listOf("Below", "Above", "Hidden"), dial.date ?: if (focus && Part.Next !in item.parts) Dial.HIDDEN else Dial.BELOW) { change(dial.copy(date = it)) }
        Pick("Colour", listOf("White", "Accent", "Soft"), dial.tone) { change(dial.copy(tone = it)) }
        if (dial.copy(face = null) != Dial()) Pill("Reset", Modifier.fillMaxWidth().padding(8.dp)) { change(Dial(dial.face)) }
    }
}

@Composable
private fun Faces(item: Item) {
    val store = calm.store
    val time = now(rememberMinute())
    val chosen = Dial.of(item.id).face ?: if (item.kind == Kind.CLOCK && item.w < 4 || item.kind == Kind.FOCUS && store.clockFirst) Face.Stacked else Face.Classic
    val wide = LocalConfiguration.current.screenWidthDp / 2f - 22
    for (pair in Face.entries.chunked(2)) Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
        for (face in pair) Column(
            Modifier.weight(1f).tap(role = Role.RadioButton, label = face.title) { Dial.of(item.id).copy(face = face).keep(item.id) }.glass(WIDGET)
                .then(if (face == chosen) Modifier.border(3.dp, calm.wallpaper.accent, RoundedCornerShape(WIDGET)) else Modifier).padding(16.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
        ) {
            Box(Modifier.height(104.dp), Alignment.Center) { ClockFace(face, time, hours(), wide - 32, 104f, side = if (face == Face.Day) 0 else 1) }
            Words(face.title, Type.small, color = Ink.soft)
        }
    }
}

@Composable
private fun RoutineEditor(item: Item) {
    val store = calm.store
    val lines = store.note(item.id).value.split('\n')
    val title = lines[0]
    val all = lines.drop(1).filter { it.isNotBlank() }
    fun save(title: String, all: List<String>) = store.setNote(item.id, (listOf(title) + all.distinct()).joinToString("\n"))
    Field(title, "Name, like Morning") { save(it, all) }
    Spacer(Modifier.height(12.dp))
    if (all.isNotEmpty()) Group { Lines(all, { save(title, it) }, last = { line -> SmallButton(Sign.Close, "Remove $line") { save(title, all - line) } }) }
    if (all.isNotEmpty()) Spacer(Modifier.height(12.dp))
    var new by remember { mutableStateOf("") }
    fun add() {
        // Read again, because this also runs when the page closes with something typed.
        val kept = store.note(item.id).value.split('\n')
        if (new.isNotBlank()) save(kept[0], kept.drop(1).filter { it.isNotBlank() } + new.trim())
        new = ""
    }
    DisposableEffect(Unit) { onDispose { add() } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Field(new, "Take meds, brush teeth", Modifier.weight(1f), action = androidx.compose.ui.text.input.ImeAction.Next, onDone = ::add) { new = it }
        RoundButton(Sign.Plus, "Add it", 60.dp) { add() }
    }
    Words("The ticks go away every night at four.", Type.small, Modifier.padding(12.dp, 10.dp), Ink.soft)
}

@Composable
private fun CountdownEditor(item: Item) {
    val store = calm.store
    val until = Until(store.note(item.id).value)
    val today = LocalDate.now()
    fun save(date: LocalDate?, name: String) = store.setNote(item.id, "${date ?: ""}|$name")
    Field(until.name, "What is it?") { save(until.date, it) }
    Spacer(Modifier.height(12.dp))
    var month by remember { mutableStateOf(YearMonth.from(until.date ?: today)) }
    val accent = calm.wallpaper.accent
    Group {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Words(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), Type.section, Modifier.weight(1f), lines = 1)
            SmallButton(Sign.Back, "Month before") { month = month.minusMonths(1) }
            SmallButton(Sign.Next, "Next month") { month = month.plusMonths(1) }
        }
        val first = java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            for (i in 0L..6L) Words(first.plus(i).getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), Type.small, Modifier.weight(1f), Ink.soft, TextAlign.Center)
        }
        val skip = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
        // Always six weeks, so the page stays still from month to month.
        for (week in 0 until 6) Row(Modifier.fillMaxWidth()) {
            for (day in 0 until 7) {
                val number = week * 7 + day - skip + 1
                if (number !in 1..month.lengthOfMonth()) { Box(Modifier.weight(1f).aspectRatio(1f)); continue }
                val date = month.atDay(number)
                val on = date == until.date
                Box(
                    Modifier.weight(1f).aspectRatio(1f).tap(role = Role.RadioButton, label = date.format(DateTimeFormatter.ofPattern("MMMM d"))) { save(date, until.name) }.padding(3.dp)
                        .then(if (on) Modifier.background(accent, CircleShape) else if (date == today) Modifier.border(2.dp, Color.White.copy(alpha = 0.5f), CircleShape) else Modifier),
                    Alignment.Center,
                ) { Words("$number", Type.body, color = if (on) Ink.on(accent) else Color.White) }
            }
        }
    }
}

// Settings: fonts

fun fontName(name: String) = if (name == Lettering.OWN) calm.store.ownFontName.ifEmpty { "Your font" } else (Lettering.entries.firstOrNull { it.name == name } ?: Lettering.Flex).title

@Composable
fun ColumnScope.Fonts(ui: Ui) {
    val store = calm.store
    val clock = ui.fontForClock
    Column(Modifier.fillMaxWidth().glass(32.dp).padding(20.dp)) {
        ClockFace(Face.Classic, now(rememberMinute()), hours(), 240f, 84f)
        Words(store.now.ifEmpty { "One thing at a time" }, Type.name, Modifier.padding(top = 10.dp), lines = 2)
        Words("Then a short break, a glass of water and the next one.", Type.body, Modifier.padding(top = 8.dp), Ink.soft)
    }
    Spacer(Modifier.height(12.dp))
    Group { Choice(listOf("Everything", "Clock only"), if (clock) 1 else 0) { ui.fontForClock = it == 1 } }
    Spacer(Modifier.height(12.dp))
    Group {
        val chosen = if (clock) store.clockFont else store.font
        fun pick(name: String) { if (clock) store.clockFont = name else store.font = name }
        @Composable fun FontRow(name: String, title: String, note: String, onTap: () -> Unit = { pick(name) }) = Row(
            Modifier.fillMaxWidth().tap(role = Role.RadioButton, onTap = onTap).heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Words(title, Type.large.copy(fontFamily = Families.of(name.ifEmpty { store.font }, store.ownFont)), lines = 1)
                if (note.isNotEmpty()) Words(note, Type.small, color = Ink.soft)
            }
            if (chosen == name) SignIcon(Sign.Check, 22.dp)
            if (name == Lettering.OWN) SmallButton(Sign.Remove, "Remove your font") {
                if (store.font == name) store.font = Lettering.Flex.name
                if (store.clockFont == name) store.clockFont = ""
                store.ownFont = ""
                calm.fonts.listFiles()?.forEach { it.delete() }
            }
        }
        if (clock) FontRow("", "Same as the rest", "")
        for (font in Lettering.entries) FontRow(font.name, font.title, font.note)
        if (store.ownFont.isNotEmpty()) FontRow(Lettering.OWN, fontName(Lettering.OWN), "Your own file")
        Link(Sign.Plus, if (store.ownFont.isEmpty()) "Use your own font" else "Use another file", "A .ttf or .otf file on your phone") { (ui.activity as MainActivity).pickFont() }
    }
    Section("Thickness")
    Group { Choice(listOf("Light", "Normal", "Heavy"), if (store.weight < 0) 0 else if (store.weight == 0) 1 else 2) { store.weight = listOf(-200, 0, 150)[it] } }
    Section("Size")
    Group { Slider("Text", store.textSize, 85..115, "%") { store.textSize = it } }
}

// Settings: reminders

fun remindersNow(): String {
    val store = calm.store
    val on = listOfNotNull("To-do".takeIf { store.remindTasks > 0 }, "time".takeIf { store.remindTime > 0 }, "water".takeIf { store.remindWater > 0 })
    return if (on.isEmpty()) "All off" else on.joinToString(", ").replaceFirstChar { it.uppercase() }
}

@Composable
fun ColumnScope.ReminderSettings(ui: Ui) {
    val store = calm.store
    val main = ui.activity as MainActivity
    @Composable fun Every(kind: String, now: Int, steps: List<Int>, onPick: (Int) -> Unit) = Choice(
        steps.map { if (it == 0) "Off" else if (it < 60) "${it}m" else "${it / 60}h" }, steps.indexOf(now).coerceAtLeast(0),
    ) {
        onPick(steps[it])
        Reminders.schedule(ui.activity, kind)
        if (it > 0) main.askNotices()
    }
    if (!Reminders.allowed(ui.activity)) Group { Link(Sign.Info, "Notifications are off", "Turn them on so reminders can reach you") { main.noticeSettings() } }
    Section("To-do list, every")
    Group {
        Every(Reminders.TASKS, store.remindTasks, listOf(0, 30, 60, 120, 180, 240)) { store.remindTasks = it }
        if (store.remindTasks > 0) Choice(listOf("The one thing", "Take turns"), if (store.remindAll) 1 else 0) { store.remindAll = it == 1 }
        if (store.tasks.isNotEmpty()) Link(Sign.Bell, "Show one now", "To see what it looks like") { main.askNoticesOr { Reminders.show(ui.activity, Reminders.TASKS) } }
    }
    Section("Time check, every")
    Group {
        Every(Reminders.TIME, store.remindTime, listOf(0, 30, 60, 120, 180)) { store.remindTime = it }
        Words("Says what time it is, how much of the day is left and what you were doing.", Type.small, Modifier.padding(16.dp, 0.dp, 16.dp, 10.dp), Ink.soft)
    }
    Section("Water, every")
    Group {
        Every(Reminders.WATER, store.remindWater, listOf(0, 60, 120, 180, 240)) { store.remindWater = it }
        Words("Stops for the day once you reach your goal.", Type.small, Modifier.padding(16.dp, 0.dp, 16.dp, 10.dp), Ink.soft)
    }
    Section("Your day")
    Group {
        fun hour(it: Int) = "%02d:00".format(it % 24)
        val again = { listOf(Reminders.TASKS, Reminders.TIME, Reminders.WATER).forEach { Reminders.schedule(ui.activity, it) } }
        Slider("Starts", store.dayStart, 4..14, "", ::hour, again) { store.dayStart = it }
        Slider("Ends", store.dayEnd, 17..28, "", ::hour, again) { store.dayEnd = it }
        Words("Reminders stay quiet outside these hours. The Day left clock uses them too.", Type.small, Modifier.padding(16.dp, 0.dp, 16.dp, 10.dp), Ink.soft)
    }
    Section("Sound")
    Group { Link(Sign.Bell, "Sound and pop-ups", "Set for each kind in your phone's settings") { main.noticeSettings() } }
}
