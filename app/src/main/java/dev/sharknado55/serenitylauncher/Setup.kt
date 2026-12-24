package dev.sharknado55.serenitylauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.sharknado55.serenitykit.*

/** What gets the most room on the first page. */
enum class Lead(val title: String, val about: String) {
    Task("One thing to do", "Your current task in big letters, under the time"),
    Clock("The time", "A tall clock, with your task small below it"),
    Apps("My apps", "A small clock and room for more apps"),
}

/** What someone wants help with. Each brings a widget to the second page, except the pause. */
enum class Help(val title: String, val about: String, val sign: Sign, val kind: String, val w: Int, val h: Int) {
    Remember("Remembering tasks", "A to-do list, with a reminder every 3 hours", Sign.List, Kind.TODO, COLUMNS, 3),
    Routine("Daily habits", "A routine to tick off, new every morning", Sign.Routine, Kind.ROUTINE, 2, 3),
    Plans("Seeing what's next", "Events from your phone's calendar", Sign.Calendar, Kind.CALENDAR, 2, 3),
    Water("Drinking enough water", "Counts glasses, with a reminder every 2 hours", Sign.Drop, Kind.WATER, 2, 2),
    Focus("Staying with one thing", "A timer you can see running out", Sign.Timer, Kind.TIMER, 2, 2),
    Less("Scrolling less", "A short pause before apps that eat time", Sign.Pause, "", 0, 0),
}

/** Apps that get a pause when someone wants to scroll less. */
private val SCROLL = listOf(
    "com.instagram.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.facebook.katana", "com.twitter.android",
    "com.reddit.frontpage", "com.snapchat.android", "com.instagram.barcelona", "com.pinterest", "com.google.android.youtube",
)

private const val STEPS = 5
private const val MOST = 12

/** The answers so far. Fonts are applied at once, so the questions already show them. */
class Setup {
    private val store = calm.store
    private val font = store.font
    private val textSize = store.textSize
    private val old = store.items.orEmpty()

    var step by mutableIntStateOf(0)
    var lead by mutableStateOf(if (store.clockFirst) Lead.Clock else Lead.Task)
    var helps by mutableStateOf(
        if (!store.welcomed) setOf(Help.Remember)
        else Help.entries.filter { help -> if (help == Help.Less) store.distracting.isNotEmpty() else old.any { it.kind == help.kind } }.toSet(),
    )
    var apps by mutableStateOf(old.filter { it.kind == Kind.APP && it.page == store.homePage }.sortedBy { it.row * COLUMNS + it.col }.map { it.ref }.take(MOST))

    /** Leaves everything as it was. */
    fun cancel() { store.font = font; store.textSize = textSize }

    /** Builds the pages from the answers and returns how to take that back. */
    fun finish(): () -> Unit {
        val before = listOf<Any?>(store.items, store.pages, store.homePage, store.clockFirst, store.showEvent, store.distracting, store.remindTasks, store.remindWater)
        var all = listOf<Item>()
        fun put(kind: String, ref: String, page: Int, w: Int, h: Int, glass: Boolean) {
            val (col, row) = free(all, page, w, h) ?: return
            all = all + Item(store.newId(), kind, ref, page, col, row, w, h, glass)
        }
        val rows = (apps.size + COLUMNS - 1) / COLUMNS
        when (lead) {
            Lead.Task -> put(Kind.FOCUS, Part.FIRST, 0, COLUMNS, 4, false)
            Lead.Clock -> put(Kind.FOCUS, Part.FIRST, 0, COLUMNS, 5, false)
            Lead.Apps -> put(Kind.CLOCK, "", 0, COLUMNS, 2, true)
        }
        // Apps sit at the bottom, where the thumb is.
        apps.forEachIndexed { index, app ->
            all = all + Item(store.newId(), Kind.APP, app, 0, index % COLUMNS, ROWS - rows + index / COLUMNS)
        }
        for (help in Help.entries) if (help in helps && help.kind.isNotEmpty()) put(help.kind, "", 1, help.w, help.h, true)
        store.pages = all.maxOf { it.page } + 1
        store.items = all
        store.homePage = 0
        store.clockFirst = lead == Lead.Clock
        store.showEvent = Help.Plans in helps
        store.distracting = if (Help.Less in helps) store.distracting + SCROLL.filter { pkg -> calm.apps.any { it.pkg == pkg } } else emptySet()
        if (Help.Remember !in helps) store.remindTasks = 0 else if (store.remindTasks == 0) store.remindTasks = 180
        if (Help.Water !in helps) store.remindWater = 0 else if (store.remindWater == 0) store.remindWater = 120
        return {
            @Suppress("UNCHECKED_CAST")
            store.items = before[0] as List<Item>?
            store.pages = before[1] as Int
            store.homePage = before[2] as Int
            store.clockFirst = before[3] as Boolean
            store.showEvent = before[4] as Boolean
            @Suppress("UNCHECKED_CAST")
            store.distracting = before[5] as Set<String>
            store.remindTasks = before[6] as Int
            store.remindWater = before[7] as Int
            cancel()
        }
    }
}

/** A few questions for a new user. The answers build the first pages. */
@Composable
fun SetupScreen(ui: Ui) = Presence(ui.setup, Motion.rise()) { setup, amount ->
    val main = ui.activity as MainActivity
    Backdrop(0.5f, if (ui.setup != null) Modifier.blocks() else Modifier, amount)
    Box(Modifier.fillMaxSize().rises(amount)) {
        for (step in 0 until STEPS) key(step) {
            // Each question slides in from the side, and back again.
            Presence(if (setup.step == step) Unit else null, Motion.follow()) { _, slide ->
                val aside = Modifier.graphicsLayer {
                    translationX = (1f - slide()) * size.width * if (setup.step >= step && setup.step != step) -0.4f else 1f
                    alpha = (slide() * 1.4f).coerceIn(0f, 1f)
                }
                Step(ui, setup, step, { amount(); slide() }, aside)
            }
        }
        CompositionLocalProvider(LocalMoves provides { amount() }) {
            Fade(0.5f, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.dp))
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 14.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                if (setup.step > 0) RoundButton(Sign.Back, "Back", 58.dp) { setup.step-- }
                else Pill(if (calm.store.welcomed) "Cancel" else "Skip", Modifier.weight(1f)) { main.endSetup(null) }
                Pill(if (setup.step == 0) "Start" else if (setup.step < STEPS - 1) "Next" else "Finish", Modifier.weight(1f), strong = true) {
                    ui.buzz()
                    if (setup.step < STEPS - 1) setup.step++ else main.endSetup(setup)
                }
            }
        }
    }
}

@Composable
private fun Step(ui: Ui, setup: Setup, step: Int, moves: () -> Unit, modifier: Modifier) {
    if (step == 3) return AppGrid(
        "Apps on home", moves, modifier, chosen = { it.key in setup.apps }, foot = 90.dp,
        head = {
            Counter(step)
            Words("Pick up to $MOST. ${setup.apps.size} picked. All the others are a swipe up away.", Type.body, Modifier.padding(12.dp, 0.dp, 12.dp, 12.dp), Ink.soft)
        },
    ) {
        ui.buzz()
        if (it.key in setup.apps) setup.apps -= it.key
        else if (setup.apps.size < MOST) setup.apps += it.key
        else ui.say("$MOST is the most. Take one out first.")
    }
    val scroll = rememberScrollState()
    CompositionLocalProvider(LocalMoves provides { moves(); scroll.value }) {
        Column(modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding().padding(top = if (step == 0) 200.dp else 60.dp).navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 100.dp)) {
            when (step) {
                0 -> {
                    Title("Serenity", Modifier.padding(12.dp, 0.dp, 12.dp, 16.dp))
                    Words("Four quick questions, and your home screen is ready.", Type.name.copy(lineHeight = Type.head.lineHeight), Modifier.padding(horizontal = 12.dp))
                    Words(
                        if (calm.store.welcomed) "This builds new pages in place of the ones you have. You can undo it right after." else "You can change every answer later.",
                        Type.body, Modifier.padding(12.dp, 20.dp), Ink.soft,
                    )
                }
                1 -> {
                    Title("What comes first?", Modifier.padding(12.dp, 8.dp, 12.dp, 12.dp))
                    Counter(step)
                    for (lead in Lead.entries) Pick(lead == setup.lead, lead.title, lead.about, { ui.buzz(); setup.lead = lead }) { Sketch(lead, setup) }
                }
                2 -> {
                    Title("Help me with", Modifier.padding(12.dp, 8.dp, 12.dp, 12.dp))
                    Counter(step)
                    Words("Pick as many as you like.", Type.body, Modifier.padding(12.dp, 0.dp, 12.dp, 16.dp), Ink.soft)
                    for (help in Help.entries) Pick(help in setup.helps, help.title, help.about, {
                        ui.buzz()
                        setup.helps = if (help in setup.helps) setup.helps - help else setup.helps + help
                    }) { Box(Modifier.size(46.dp), Alignment.Center) { SignIcon(help.sign, 30.dp) } }
                }
                4 -> {
                    val store = calm.store
                    Title("Easy to read?", Modifier.padding(12.dp, 8.dp, 12.dp, 12.dp))
                    Counter(step)
                    for ((font, about) in listOf(Lettering.Flex to "Round and clear", Lettering.Lexend to "Made for easier reading, also with dyslexia", Lettering.Nunito to "Soft and cozy"))
                        Pick(store.font == font.name, font.title, about, { ui.buzz(); store.font = font.name }) {
                            Box(Modifier.size(64.dp, 46.dp), Alignment.Center) { Words("Aa", Type.head.copy(fontFamily = Families.of(font.name, "")), lines = 1) }
                        }
                    Section("Text size")
                    Group { Slider("Text", store.textSize, 85..115, "%") { store.textSize = it } }
                }
            }
        }
    }
}

/** How far along the questions are. */
@Composable
private fun Counter(step: Int) {
    val accent = calm.wallpaper.accent
    Box(Modifier.padding(12.dp, 4.dp, 12.dp, 20.dp).size(((STEPS - 1) * 34 - 6).dp, 6.dp).drawBehind {
        val wide = 28.dp.toPx()
        for (i in 1 until STEPS) drawRoundRect(
            if (i <= step) accent else Color.White.copy(alpha = 0.22f), androidx.compose.ui.geometry.Offset((i - 1) * 34.dp.toPx(), 0f),
            androidx.compose.ui.geometry.Size(wide, size.height), CornerRadius(size.height),
        )
    })
}

@Composable
private fun Pick(on: Boolean, title: String, about: String, onTap: () -> Unit, picture: @Composable () -> Unit) = Row(
    Modifier.padding(bottom = 12.dp).fillMaxWidth().tap(role = Role.Checkbox, onTap = onTap).glass(28.dp)
        .then(if (on) Modifier.border(3.dp, calm.wallpaper.accent, RoundedCornerShape(28.dp)) else Modifier).padding(16.dp, 14.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    picture()
    Column(Modifier.weight(1f)) {
        Words(title, Type.large)
        Words(about, Type.small, Modifier.padding(top = 2.dp), Ink.soft)
    }
    Box(Modifier.size(26.dp).background(if (on) calm.wallpaper.accent else Ink.well, RoundedCornerShape(13.dp)), Alignment.Center) {
        if (on) SignIcon(Sign.Check, 16.dp, color = Ink.on(calm.wallpaper.accent))
    }
}

/** A tiny first page. */
@Composable
private fun Sketch(lead: Lead, setup: Setup) = Column(
    Modifier.size(84.dp, 132.dp).background(Ink.well, RoundedCornerShape(18.dp)).padding(9.dp),
) {
    val time = now(rememberMinute())
    when (lead) {
        Lead.Task -> {
            ClockFace(Face.Classic, time, hours(), 40f, 18f)
            Spacer(Modifier.height(4.dp))
            Words("Call mum", Type.section.copy(fontSize = Type.small.fontSize), lines = 1)
        }
        Lead.Clock -> Box(Modifier.fillMaxWidth(), Alignment.TopCenter) { ClockFace(Face.Stacked, time, hours(), 60f, 58f, side = 1) }
        Lead.Apps -> ClockFace(Face.Classic, time, hours(), 34f, 14f)
    }
    Spacer(Modifier.weight(1f))
    val apps = setup.apps.mapNotNull(calm::app)
    for (row in apps.take(if (lead == Lead.Apps) 16 else 8).chunked(4)) Row(Modifier.padding(top = 3.dp), Arrangement.spacedBy(3.dp)) {
        for (app in row) Tile(app, 14.dp, radius = 5.dp)
    }
}
