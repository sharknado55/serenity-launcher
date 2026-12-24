package dev.sharknado55.serenitylauncher

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun SettingsScreen(ui: Ui) = Presence(if (ui.settings != null) Unit else null, Motion.rise()) { _, amount ->
    Backdrop(0.45f, if (ui.settings != null) Modifier.blocks() else Modifier, amount)
    Box(Modifier.fillMaxSize().rises(amount)) {
        val sub = ui.settings?.takeIf { it.isNotEmpty() }
        val push = androidx.compose.animation.core.animateFloatAsState(if (sub != null) 1f else 0f, Motion.follow(), label = "push")
        Page("Settings", { amount(); push.value }, Modifier.graphicsLayer {
            translationX = -push.value * size.width * 0.28f
            alpha = (1f - push.value * 1.3f).coerceIn(0f, 1f)
        }) { Top(ui) }
        Presence(sub, Motion.follow()) { name, slide ->
            val aside = Modifier.graphicsLayer { translationX = (1f - slide()) * size.width }
            if (name == "Setups") SetupsPage(ui, { amount(); slide() }, aside) else Page(name, { amount(); slide() }, aside) {
                when (name) {
                    "Look" -> Look()
                    "Icons" -> Icons(ui)
                    "Home screen" -> HomeSettings(ui)
                    "Focus" -> Focus()
                    "Motion" -> MotionSettings()
                    "Fonts" -> Fonts(ui)
                    "Reminders" -> ReminderSettings(ui)
                    "App drawer" -> DrawerSettings()
                    "Search" -> SearchSettings()
                }
            }
        }
        CompositionLocalProvider(LocalMoves provides { amount() }) {
            Fade(0.45f, Modifier.fillMaxWidth().height(with(LocalDensity.current) { ui.grid.top.toDp() } + 84.dp), top = true)
        }
        RoundButton(Sign.Back, "Back", 48.dp, Modifier.statusBarsPadding().padding(16.dp, 4.dp)) { ui.back() }
    }
}

@Composable
fun Page(title: String, moves: () -> Unit, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    // Another page in the same place starts at its top.
    val scroll = key(title) { rememberScrollState() }
    CompositionLocalProvider(LocalMoves provides { moves(); scroll.value }, LocalOverscrollFactory provides null) {
        Column(
            modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding().padding(top = 60.dp)
                .navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 28.dp),
        ) {
            Title(title, Modifier.padding(12.dp, 8.dp, 12.dp, 20.dp))
            content()
        }
    }
}

private const val REPO = "https://github.com/sharknado55/serenity-launcher"

@Composable
private fun Top(ui: Ui) {
    val main = ui.activity as MainActivity
    Group {
        Link(Sign.Look, "Look", "Glass and colour") { ui.settings = "Look" }
        Link(Sign.Tools, "Icons", "Size, spacing, names, icon pack") { ui.settings = "Icons" }
        Link(Sign.Letters, "Fonts", fontName(calm.store.font)) { ui.fontForClock = false; ui.settings = "Fonts" }
        Link(Sign.Home, "Home screen", "Pages, widgets, what's next") { ui.settings = "Home screen" }
    }
    Spacer(Modifier.height(12.dp))
    Group {
        Link(Sign.Drawer, "App drawer", "Which category each app is in") { ui.settings = "App drawer" }
        Link(Sign.Search, "Search", "What it finds, and swipe down") { ui.settings = "Search" }
        val count = calm.store.distracting.count { pkg -> calm.apps.any { it.pkg == pkg } }
        Link(Sign.Pause, "Focus", if (count == 1) "1 app paused" else "$count apps paused") { ui.settings = "Focus" }
        Link(Sign.Bell, "Reminders", remindersNow()) { ui.settings = "Reminders" }
        Link(Sign.Hand, "Motion", "Speed and vibration") { ui.settings = "Motion" }
    }
    Spacer(Modifier.height(12.dp))
    Group {
        Link(Sign.Pages, "Setups", "Save, switch, export and import") { ui.settings = "Setups" }
        Link(Sign.Wall, "Wallpaper", "Ours, or a photo of yours") { ui.sheet = Sheet.Wallpaper }
        if (calm.wallpaper.needsPermission) Link(Sign.Info, "Match glass to wallpaper", "Needs your permission") { main.askWallpaper() }
        Link(Sign.Check, "Home app", if (main.isDefault) "Serenity is your home screen" else "Choose Serenity") { main.chooseDefault() }
        Link(Sign.Target, "Set up again", "Answer the first questions again") { ui.settings = null; ui.setup = Setup() }
        Link(Sign.Chat, "Report a problem", "Opens GitHub") {
            val about = "What happened?\n\n\nSerenity ${version(ui.activity)}, Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
            ui.start(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("$REPO/issues/new").buildUpon().appendQueryParameter("body", about).build()))
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 28.dp).tap(label = "Open sharknado55 on GitHub") {
            ui.start(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/sharknado55")))
        }.padding(16.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
    ) {
        Words("Serenity ${version(ui.activity)}, made by sharknado55", Type.body, color = Ink.soft, align = TextAlign.Center)
        Words("github.com/sharknado55", Type.large, align = TextAlign.Center)
    }
}

@Composable
private fun ColumnScope.Look() {
    val store = calm.store
    GlassSample()
    Section("Glass")
    Group {
        val new = android.os.Build.VERSION.SDK_INT >= 33
        if (new) Choice(listOf("Frosted", "Liquid", "Off"), if (!store.glass) 2 else if (store.liquid) 1 else 0) {
            store.glass = it < 2
            if (it < 2) store.liquid = it == 1
            calm.wallpaper.refresh()
        } else Choice(listOf("Frosted", "Off"), if (store.glass) 0 else 1) { store.glass = it == 0 }
        Words(
            if (!store.glass) "Flat tiles. Saves the most battery."
            else if (!new) "Liquid glass needs Android 13, so it isn't offered here."
            else if (!calm.wallpaper.real) "Android hides this wallpaper from apps, so the glass only has its colours. Set one in Serenity to see it through the glass."
            else if (store.liquid) "Clear, and bent at the edges." else "Blurred, with a thin lit edge.",
            Type.small, Modifier.padding(16.dp, 0.dp, 16.dp, 8.dp), Ink.soft,
        )
        if (calm.wallpaper.liquid) {
            Slider("Refraction", store.bend, 0..100, "%") { store.bend = it }
            Slider("Rim", store.rim, 0..100, "%") { store.rim = it }
            Slider("Vibrancy", store.vivid, 0..100, "%") { store.vivid = it }
            Slider("Rainbow", store.split, 0..100, "%") { store.split = it }
            Slider("Shine", store.shine, 0..100, "%") { store.shine = it }
            Slider("Blur", store.mist, 0..100, "%", onDone = { calm.wallpaper.refresh() }) { store.mist = it }
            Slider("Milkiness", store.milk, 0..40, "%") { store.milk = it }
            if (listOf(store.bend, store.rim, store.vivid, store.split, store.shine, store.mist, store.milk) != listOf(50, 50, 25, 25, 50, 0, 5)) {
                Pill("Reset", Modifier.fillMaxWidth().padding(8.dp)) {
                    store.bend = 50; store.rim = 50; store.vivid = 25; store.split = 25; store.shine = 50; store.mist = 0; store.milk = 5
                    calm.wallpaper.refresh()
                }
            }
        } else if (store.glass) {
            Slider("Blur", store.blur, 0..30, "", onDone = { calm.wallpaper.refresh() }) { store.blur = it }
            Slider("Strength", store.strength, 5..40, "%") { store.strength = it }
        }
    }
    Section("Colour")
    Group {
        Wheel(Color(calm.wallpaper.accent.toArgb())) { store.accent = it.toArgb() }
        if (store.accent != 0) Pill("Use wallpaper colour", Modifier.fillMaxWidth().padding(8.dp)) { store.accent = 0 }
        else Words("Taken from your wallpaper", Type.small, Modifier.fillMaxWidth().padding(bottom = 16.dp), Ink.soft, TextAlign.Center)
    }
}

/** The glass as it is on home. */
@Composable
fun GlassSample() = androidx.compose.runtime.CompositionLocalProvider(LocalClear provides true) {
    Row(Modifier.fillMaxWidth().heightIn(min = 120.dp).glass(32.dp).padding(16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        for (app in samples(4)) Tile(app, 64.dp)
    }
}

/** Some of the user's own apps to show a look with, home's first. */
private fun samples(count: Int): List<App> {
    val home = calm.store.items.orEmpty().filter { it.kind == Kind.APP }.sortedBy { it.page }.mapNotNull { calm.app(it.ref) }
    return (home + calm.apps).distinctBy { it.key }.take(count)
}

@Composable
private fun ColumnScope.Icons(ui: Ui) {
    val store = calm.store
    val grid = ui.next ?: ui.grid
    fun change(set: () -> Unit) { ui.sliding = true; set() }
    val rest = { ui.sliding = false }
    DisposableEffect(Unit) { onDispose(rest) }
    val density = LocalDensity.current
    val apps = remember { samples(COLUMNS * 2) }
    // Two rows exactly as they are on home, so they reach past the padding of this page. The room for them stays
    // the same, or the sliders would move away under the finger.
    Box(Modifier.fillMaxWidth().height(with(density) { (grid.tallest * 2).toDp() } + 12.dp)) {
        val icon = with(density) { grid.iconPx.toDp() }
        for ((index, app) in apps.withIndex()) Box(
            Modifier.offset {
                val at = grid.tile(index % COLUMNS, index / COLUMNS) - grid.tile(0, 0)
                val room = (grid.tallest * 2 - (grid.tile(0, 1).y - grid.tile(0, 0).y) - grid.iconPx) / 2
                IntOffset((grid.tile(0, 0).x + at.x - 16.dp.toPx()).roundToInt(), (room + at.y).roundToInt())
            },
        ) {
            Tile(app, icon)
            if (store.labels) Words(
                app.label, Type.label,
                Modifier.wrapContentWidth(unbounded = true).width(icon + 20.dp).offset(y = icon + 6.dp),
                align = TextAlign.Center, lines = 1,
            )
        }
    }
    Group {
        Choice(listOf("Glass", "Light", "Dark"), store.tiles) { store.tiles = it }
        Words(if (store.tiles == 0) "Clear tiles with white symbols." else "Material icons, coloured by your accent.", Type.small, Modifier.padding(16.dp, 4.dp, 16.dp, 14.dp), Ink.soft)
    }
    Spacer(Modifier.height(12.dp))
    Group {
        val most = with(density) { grid.most.toDp().value.toInt() }.coerceIn(45, 96)
        Slider("Size", store.iconSize.coerceAtMost(most), 44..most, "", onDone = rest) { change { store.iconSize = it } }
        Slider("Space side to side", store.across.coerceIn(grid.across), grid.across, "%", onDone = rest) { change { store.across = it } }
        Slider("Space up and down", store.down, 0..100, "%", onDone = rest) { change { store.down = it } }
        Slider("Symbol", store.symbol, 40..80, "%") { store.symbol = it }
        Slider("Roundness", store.radius, 8..46, "") { store.radius = it }
        Words("Rows that are closer together make widgets a little lower too.", Type.small, Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp), Ink.soft)
    }
    Spacer(Modifier.height(12.dp))
    Group {
        Toggle("Names on home", "", store.labels) { store.labels = it }
        Toggle("Names in the app drawer", "", store.drawerLabels) { store.drawerLabels = it }
    }
    if (store.run { iconSize != 72 || across != 100 || down != 100 || symbol != 60 || radius != 24 }) {
        Spacer(Modifier.height(12.dp))
        Pill("Reset size and spacing", Modifier.fillMaxWidth()) { store.run { iconSize = 72; across = 100; down = 100; symbol = 60; radius = 24 } }
    }
    val context = LocalContext.current
    val packs by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { iconPacks(context) } }
    Section("Icon pack")
    Group {
        for ((pkg, name) in listOf("" to "Clean white glyphs") + packs) Row(
            Modifier.fillMaxWidth().tap(role = Role.RadioButton) { store.iconPack = pkg; calm.reload(redrawIcons = true) }
                .heightIn(min = 56.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Words(name, Type.body, Modifier.weight(1f), lines = 1)
            if (store.iconPack == pkg) SignIcon(Sign.Check, 22.dp)
        }
    }
}

const val SNAP = "Off, things stay where you drop them, also over each other"

@Composable
private fun ColumnScope.HomeSettings(ui: Ui) {
    val store = calm.store
    Group {
        Link(Sign.Plus, "Add apps and widgets", "To-do, water, timer and other apps' widgets") { ui.settings = null; ui.sheet = Sheet.Add }
        Link(Sign.Pages, "Pages", "Order, add, delete, and which one is home") { ui.settings = null; ui.sheet = Sheet.Pages }
        Toggle("Endless pages", "Swiping past the last page brings back the first", store.endless) { store.endless = it }
        Toggle("Snap to grid", SNAP, store.snap, ui::snap)
    }
    Section("What leads the Focus widget")
    Group { Choice(listOf("The one thing", "The clock"), if (store.clockFirst) 1 else 0) { store.clockFirst = it == 1 } }
    Section("Shown on home")
    Group {
        Toggle("What's next", "Your next event with a countdown", store.showEvent) {
            store.showEvent = it
            if (it && !Agenda.allowed(ui.activity)) (ui.activity as MainActivity).askCalendar()
        }
    }
    Section("Background")
    Group {
        Slider("Darken wallpaper", store.dim, 0..70, "%") { store.dim = it }
        Toggle("Darken bright ones by itself", "So white words stay readable", store.shade) { store.shade = it }
    }
}

@Composable
private fun ColumnScope.Focus() {
    val store = calm.store
    Section("Before opening")
    Group {
        Slider("Wait", store.pauseSeconds, 3..60, " s") { store.pauseSeconds = it }
        Toggle("Ask for a reason", "", store.askReason) { store.askReason = it }
        Toggle("Time away", "Shows how long a paused app kept you, from 5 minutes", store.showAway) { store.showAway = it }
    }
    Section("Paused apps")
    Group {
        // Paused ones first, in the order they had when the page opened, so rows don't jump on a tap.
        val first = remember { store.distracting }
        for (app in calm.apps.distinctBy { it.pkg }.sortedBy { it.pkg !in first }) {
            val opens = store.opensToday(app.pkg)
            Toggle(app.label, if (opens > 0) "Opened $opens ${if (opens == 1) "time" else "times"} today" else "", app.pkg in store.distracting) {
                store.distracting = if (it) store.distracting + app.pkg else store.distracting - app.pkg
            }
        }
    }
}

private fun version(context: android.content.Context) = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

/** Every app with its category. A tap opens the categories under it. */
@Composable
private fun ColumnScope.DrawerSettings() {
    var typed by remember { mutableStateOf("") }
    var open by remember { mutableStateOf("") }
    Words("Tap an app to move it. You can also hold it in the drawer.", Type.body, Modifier.padding(12.dp, 0.dp, 12.dp, 16.dp), Ink.soft)
    Field(typed, "Search apps") { typed = it }
    val groups = remember { calm.apps.distinctBy { it.pkg }.groupBy { it.category } }
    @Composable fun AppRow(app: App) {
        val now = calm.apps.firstOrNull { it.pkg == app.pkg }?.category ?: app.category
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().tap { open = if (open == app.pkg) "" else app.pkg }.heightIn(min = 62.dp).padding(horizontal = 12.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                Tile(app, 44.dp, radius = 15.dp)
                Words(app.label, Type.body, Modifier.weight(1f), lines = 1)
                if (now != app.category) Words(now, Type.small)
                SignIcon(Sign.category(now), 22.dp, color = Ink.soft)
            }
            if (open == app.pkg) Row(Modifier.fillMaxWidth().padding(8.dp, 0.dp, 8.dp, 10.dp), Arrangement.spacedBy(8.dp)) {
                for (name in CATEGORIES) Column(
                    Modifier.weight(1f).tap(role = Role.RadioButton, label = "Move ${app.label} to $name") { calm.move(app, name) }
                        .background(if (name == now) calm.wallpaper.accent else Ink.well, RoundedCornerShape(20.dp)).padding(vertical = 10.dp),
                    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
                ) {
                    val ink = if (name == now) Ink.on(calm.wallpaper.accent) else Color.White
                    SignIcon(Sign.category(name), 24.dp, color = ink)
                    Words(name, Type.small, color = ink, lines = 1)
                }
            }
        }
    }
    if (typed.isNotBlank()) {
        Spacer(Modifier.height(12.dp))
        val hits = search(calm.apps.distinctBy { it.pkg }, typed, calm.store::launches, 8)
        if (hits.isEmpty()) Words("No app by that name", Type.body, Modifier.padding(12.dp), Ink.soft)
        else Group { for (app in hits) key(app.pkg) { AppRow(app) } }
        return
    }
    // Apps stay in the list they were in when the page opened, so rows don't jump away on a tap.
    for (name in CATEGORIES) {
        val apps = groups[name].orEmpty()
        if (apps.isEmpty()) continue
        Section(name)
        Group { for (app in apps) key(app.pkg) { AppRow(app) } }
    }
}

@Composable
private fun ColumnScope.SearchSettings() {
    val store = calm.store
    Section("Swipe down on home")
    Group {
        Choice(listOf("Search", "Notifications"), if (store.pullSearch) 0 else 1) { store.pullSearch = it == 0 }
        Words(
            if (store.pullSearch) "Notifications still open with a swipe from the top edge." else "Search is still in the app drawer.",
            Type.small, Modifier.padding(16.dp, 0.dp, 16.dp, 8.dp), Ink.soft,
        )
    }
    Section("Most used apps shown")
    val counts = listOf(0, 4, 8, 12)
    Group { Choice(counts.map { if (it == 0) "None" else "$it" }, counts.indexOf(store.searchApps)) { store.searchApps = counts[it] } }
    Section("Search on")
    Group {
        for (place in Place.entries) Toggle(place.title, "", place in store.places) { store.places = if (it) store.places + place else store.places - place }
    }
    Words(
        "What you type goes only to the app or site you tap.",
        Type.small, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), Ink.soft,
    )
    Spacer(Modifier.height(12.dp))
    Group { Toggle("App shortcuts", "Such as a new chat. Only while Serenity is your home app.", store.searchShortcuts) { store.searchShortcuts = it } }
}

@Composable
private fun ColumnScope.MotionSettings() {
    val store = calm.store
    Group {
        Slider("Speed", store.speed, 60..200, "%") { store.speed = it }
        Toggle("Light vibration", "On hold, drop and tick", store.haptics) { store.haptics = it }
    }
    Section("Gestures")
    Group {
        for ((swipe, does) in listOf("Swipe up" to "Apps", "Swipe down" to if (store.pullSearch) "Search" else "Notifications", "Swipe on an icon" to "You choose", "Double tap an icon" to "You choose", "Hold an icon" to "Its menu", "Hold and move" to "Move it", "Hold empty space" to "Make it yours"))
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Words(swipe, Type.body, Modifier.weight(1f))
                Words(does, Type.body, color = Ink.soft)
            }
    }
}

// Controls

@Composable
fun Section(title: String) = Words(title, Type.section, Modifier.padding(12.dp, 28.dp, 12.dp, 12.dp))

@Composable
fun Group(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().glass(32.dp).padding(8.dp), content = content)

@Composable
fun Link(sign: Sign, title: String, detail: String, onTap: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(onTap = onTap).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    SignIcon(sign, 26.dp)
    Column(Modifier.weight(1f)) {
        Words(title, Type.body)
        Words(detail, Type.small, color = Ink.soft)
    }
    SignIcon(Sign.Next, 18.dp, color = Ink.soft)
}

@Composable
fun Toggle(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().tap(role = Role.Switch) { onChange(!on) }.semantics { toggleableState = ToggleableState(on) }
        .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Words(title, Type.body, lines = 1)
        if (detail.isNotEmpty()) Words(detail, Type.small, color = Ink.soft)
    }
    Switch(on)
}

@Composable
fun Choice(names: List<String>, chosen: Int, onChoose: (Int) -> Unit) {
    val flow = rememberFlow(chosen.toFloat())
    val place = remember { Anchor() }
    val moves = LocalMoves.current
    val liquid = calm.wallpaper.liquid
    Row(Modifier.padding(8.dp).fillMaxWidth().background(Ink.well, RoundedCornerShape(26.dp)).padding(4.dp).onPlaced { place.at = it }.drawBehind {
        moves()
        val slot = size.width / names.size
        val area = drop(flow.from * slot, (flow.to + 1) * slot, size.height / 2, size.height, slot)
        if (!lens(place, area, Color.White.copy(alpha = 0.26f))) drawRoundRect(Color.White, area.topLeft, area.size, androidx.compose.ui.geometry.CornerRadius(area.height / 2))
    }) {
        names.forEachIndexed { index, name ->
            Box(Modifier.weight(1f).heightIn(min = 44.dp).tap(role = Role.RadioButton) { onChoose(index) }, Alignment.Center) {
                Words(name, Type.body, color = if (index == chosen && !liquid) Ink.night else Color.White, lines = 1)
            }
        }
    }
}

/** Hue around the circle, strength from the middle out. */
@Composable
private fun ColumnScope.Wheel(value: Color, onPick: (Color) -> Unit) {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(value.toArgb(), it) }
    val rim = remember { List(13) { Color(ColorUtils.HSLToColor(floatArrayOf((it * 30f) % 360f, 1f, 0.5f))) } }
    Box(
        Modifier.padding(16.dp).size(216.dp).align(Alignment.CenterHorizontally)
            .semantics { contentDescription = "Accent colour" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var touch = down
                    while (true) {
                        touch.consume()
                        val x = touch.position.x - size.width / 2f
                        val y = touch.position.y - size.height / 2f
                        val far = (kotlin.math.hypot(x, y) / (size.width * 0.41f)).coerceIn(0f, 1f)
                        val hue = ((atan2(y, x) * 180 / PI).toFloat() + 360f) % 360f
                        onPick(Color(ColorUtils.HSLToColor(floatArrayOf(hue, far, 0.72f - 0.17f * far))))
                        touch = awaitPointerEvent().changes.firstOrNull { it.id == down.id && it.pressed } ?: break
                    }
                }
            }
            .drawBehind {
                drawCircle(Brush.sweepGradient(rim))
                drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), radius = size.width * 0.38f))
                val angle = hsl[0] * PI.toFloat() / 180f
                val far = hsl[1] * size.width * 0.41f
                val at = center + Offset(cos(angle) * far, sin(angle) * far)
                drawCircle(value, 20.dp.toPx(), at)
                drawCircle(Color.White, 20.dp.toPx(), at, style = Stroke(4.dp.toPx()))
            },
    )
}
