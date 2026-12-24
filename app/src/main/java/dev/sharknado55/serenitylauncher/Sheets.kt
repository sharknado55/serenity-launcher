package dev.sharknado55.serenitylauncher

import android.appwidget.AppWidgetProviderInfo
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.sharknado55.serenitykit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val APPS = "Apps"

/** The full screens for changing home: pages, adding, gestures and notes. */
@Composable
fun SheetScreen(ui: Ui) = Presence(ui.sheet, Motion.rise()) { sheet, amount ->
    Backdrop(0.45f, if (ui.sheet != null) Modifier.blocks() else Modifier, amount)
    Box(Modifier.fillMaxSize().rises(amount)) {
        val push = animateFloatAsState(if (ui.sub != null) 1f else 0f, Motion.follow(), label = "push")
        val title = when (sheet) {
            Sheet.Pages -> "Pages"
            Sheet.Add -> "Add"
            Sheet.Wallpaper -> "Wallpaper"
            is Sheet.Gestures -> sheet.app.label
            is Sheet.Note -> "Note"
            is Sheet.Sky -> calm.weather.name.ifEmpty { "Weather" }
            is Sheet.Widget -> calm.store.items.orEmpty().firstOrNull { it.id == sheet.id }?.let(ui::titleOf) ?: "Widget"
            Sheet.Tasks -> "To do"
            is Sheet.Folder -> "Folder"
        }
        if (sheet is Sheet.Folder) FolderEditor(ui, sheet) { amount() }
        else Page(title, { amount(); push.value }, Modifier.graphicsLayer {
            translationX = -push.value * size.width * 0.28f
            alpha = (1f - push.value * 1.3f).coerceIn(0f, 1f)
        }) {
            when (sheet) {
                Sheet.Pages -> Pages(ui)
                Sheet.Add -> Add(ui)
                Sheet.Wallpaper -> WallpaperPage(ui)
                is Sheet.Gestures -> Gestures(ui, sheet.app)
                is Sheet.Note -> NoteEditor(sheet.id)
                is Sheet.Sky -> SkyPage(ui, sheet.id)
                is Sheet.Widget -> WidgetEditor(ui, sheet.id)
                Sheet.Tasks -> TaskList(ui)
                is Sheet.Folder -> Unit
            }
        }
        Presence(ui.sub, Motion.follow()) { sub, slide ->
            val moves = { amount(); slide(); Unit }
            val aside = Modifier.graphicsLayer { translationX = (1f - slide()) * size.width }
            if (sheet is Sheet.Gestures) Choose(ui, sheet.app, Swipe.valueOf(sub), moves, aside)
            else if (sub == APPS) AppGrid("Apps", moves, aside) { app -> ui.edit(ui.add(Kind.APP, app.key, 1, 1, false)) }
            else WidgetsOf(ui, sub, moves, aside)
        }
        CompositionLocalProvider(LocalMoves provides { amount() }) {
            Fade(0.45f, Modifier.fillMaxWidth().height(with(LocalDensity.current) { ui.grid.top.toDp() } + 84.dp), top = true)
        }
        RoundButton(Sign.Back, "Back", 48.dp, Modifier.statusBarsPadding().padding(16.dp, 4.dp)) { ui.back() }
    }
}

// Pages

@Composable
private fun ColumnScope.Pages(ui: Ui) {
    val store = calm.store
    Words("Tap to open, hold and drag to reorder. The house marks the page your home button opens.", Type.body, Modifier.padding(12.dp, 0.dp, 12.dp, 24.dp), Ink.soft)
    // Pages have no names, so each gets a number here to move smoothly to its new place.
    var ids by remember { mutableStateOf(List(store.pages) { it }) }
    if (ids.size != store.pages) ids = List(store.pages) { it + ids.size * 100 }
    var held by remember { mutableIntStateOf(-1) }
    var by by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val wide = 114.dp
    val scale = with(density) { wide.toPx() } / ui.grid.width
    val tall = with(density) { (ui.grid.height * scale).toDp() }
    val stepX = with(density) { (wide + 12.dp).toPx() }
    val stepY = with(density) { (tall + 68.dp).toPx() }
    fun slot(index: Int) = Offset(index % 3 * stepX, index / 3 * stepY)
    val target = if (held < 0) -1 else (slot(held) + by).let { at ->
        val col = (at.x / stepX).roundToInt().coerceIn(0, 2)
        ((at.y / stepY).roundToInt().coerceAtLeast(0) * 3 + col).coerceIn(0, store.pages - 1)
    }
    val seen = ui.here

    Box(Modifier.fillMaxWidth().height((tall + 68.dp) * (store.pages / 3 + 1))) {
        for (index in 0 until store.pages) key(ids[index]) {
            val mine by rememberUpdatedState(index)
            val lifted = held == index
            // The others close the gap and open one where the held page would land.
            val place = when {
                held < 0 || lifted -> index
                index in (held + 1)..target -> index - 1
                index in target until held -> index + 1
                else -> index
            }
            val rest by animateIntOffsetAsState(slot(place).let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) }, Motion.pop(), label = "page")
            Column(
                Modifier.offset { if (lifted) slot(index).plus(by).let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } else rest }
                    .zIndex(if (lifted) 1f else 0f).width(wide),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val edge = if (index == seen) Modifier.border(3.dp, calm.wallpaper.accent, RoundedCornerShape(22.dp)) else Modifier
                Box(
                    Modifier.pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { ui.buzz(strong = true); by = Offset.Zero; held = mine },
                            onDrag = { change, move -> change.consume(); by += move },
                            onDragCancel = { held = -1 },
                            onDragEnd = {
                                val from = held
                                val to = (slot(from) + by).let { at ->
                                    val col = (at.x / stepX).roundToInt().coerceIn(0, 2)
                                    ((at.y / stepY).roundToInt().coerceAtLeast(0) * 3 + col).coerceIn(0, store.pages - 1)
                                }
                                held = -1
                                ids = ids.toMutableList().apply { add(to, removeAt(from)) }
                                ui.movePage(from, to)
                            },
                        )
                    }.tap(label = "Open page ${index + 1}") { ui.sheet = null; ui.edit = false; ui.turn(mine) }
                        .size(wide, tall).glass(22.dp).then(edge),
                ) { Mini(ui, index, scale) }
                Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(10.dp)) {
                    val main = store.homePage == index
                    Box(
                        Modifier.tap(label = if (main) "This is your home page" else "Make this your home page") { ui.buzz(); store.homePage = mine }
                            .size(46.dp).then(if (main) Modifier.glass(23.dp, tint = calm.wallpaper.accent) else Modifier.glass(23.dp)),
                        Alignment.Center,
                    ) { SignIcon(Sign.Home, 21.dp, color = if (main) Ink.on(calm.wallpaper.accent) else Color.White) }
                    if (store.pages > 1) RoundButton(Sign.Remove, "Delete page ${index + 1}", 46.dp) {
                        ids = ids.toMutableList().apply { removeAt(mine) }
                        ui.deletePage(mine)
                    }
                }
            }
        }
        val end by animateIntOffsetAsState(slot(store.pages).let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) }, Motion.pop(), label = "new")
        Box(
            Modifier.offset { end }.tap(label = "Add a page") { ui.buzz(); ids = ids + (ids.max() + 1); ui.addPage() }.size(wide, tall).dashed(22.dp),
            Alignment.Center,
        ) { SignIcon(Sign.Plus, 34.dp) }
    }
    Spacer(Modifier.height(12.dp))
    Group {
        if (store.pages > 1) Toggle("Endless pages", "Past the last page comes the first", store.endless) { store.endless = it }
        Toggle("Snap to grid", SNAP, store.snap, ui::snap)
    }
}

fun Modifier.dashed(radius: Dp) = drawBehind {
    drawRoundRect(
        Color.White, cornerRadius = CornerRadius(radius.toPx()), alpha = 0.4f,
        style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))),
    )
}

/** A page seen from far away: icons as they are, widgets as plates with their sign. */
@Composable
private fun Mini(ui: Ui, page: Int, scale: Float) = Box(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    for (item in calm.store.items.orEmpty()) if (item.page == page) key(item.id) {
        val area = ui.grid.rect(item)
        fun Float.small(): Dp = with(density) { (this@small * scale).toDp() }
        val at = Modifier.offset(area.left.small(), area.top.small())
        val app = if (item.kind == Kind.APP) calm.app(item.ref) else null
        if (app != null) Tile(app, area.width.small(), at, calm.store.radius.dp * scale)
        else if (item.kind == Kind.FOLDER) FolderTile(item.apps, area.width.small(), at, calm.store.radius.dp * scale)
        else if (item.kind != Kind.APP) Box(
            at.size(area.width.small(), area.height.small()).background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(9.dp)), Alignment.Center,
        ) { SignIcon(signOf(item.kind), minOf(area.height.small() * 0.6f, 26.dp)) }
    }
}

// Add

/** Another app that brings widgets. */
private class Source(val pkg: String, val label: String, val widgets: List<AppWidgetProviderInfo>)

@Composable
private fun ColumnScope.Add(ui: Ui) {
    Group { AddRow({ SignIcon(Sign.Plus, 26.dp) }, "App icons", "Any app, on the page you were looking at") { ui.sub = APPS }
        AddRow({ SignIcon(Sign.Folder, 26.dp) }, "Folder", "Up to twelve apps behind one icon") { ui.sheet = Sheet.Folder(0) }
    }
    Section("Serene widgets")
    val density = LocalDensity.current
    @Composable fun Preview(kind: String, name: String, w: Int, h: Int, asW: Int, asH: Int, ref: String = "") {
        val item = Item(-1, kind, ref, w = w, h = h, glass = true)
        val size = ui.grid.size(item)
        Column(Modifier.width(with(density) { size.width.toDp() }), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(with(density) { size.height.toDp() }).glass(WIDGET)) {
                CalmWidget(ui, item)
                Box(Modifier.fillMaxSize().tap(label = "Add $name") {
                    val added = ui.add(kind, ref, asW, asH, glass = kind != Kind.FOCUS)
                    ui.edit(added)
                    // These say nothing until they are filled in.
                    if (kind == Kind.ROUTINE || kind == Kind.COUNTDOWN || kind == Kind.WEATHER && !calm.weather.placed) ui.sheet = Sheet.Widget(added.id)
                    if (kind == Kind.PHOTO) (ui.activity as MainActivity).pickPhoto(added.id)
                })
            }
            Words(name, Type.label, Modifier.padding(top = 8.dp, bottom = 16.dp))
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val gap = with(density) { (ui.grid.size(COLUMNS, 1).width - 2 * ui.grid.size(2, 1).width).toDp() }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            Preview(Kind.FOCUS, "Focus", 2, 2, COLUMNS, ROWS - 4, Part.FIRST)
            Preview(Kind.TODO, "To-do list", 2, 2, COLUMNS, 3)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            Preview(Kind.TIMER, "Focus timer", 2, 2, 2, 2)
            Preview(Kind.ROUTINE, "Routine", 2, 2, 2, 3)
        }
        Preview(Kind.WEATHER, "Weather", COLUMNS, 2, COLUMNS, 3)
        Preview(Kind.THOUGHT, "Brain dump", COLUMNS, 1, COLUMNS, 1)
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            Preview(Kind.WATER, "Water", 2, 2, 2, 2)
            Preview(Kind.DONE, "Done today", 2, 2, 2, 2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            Preview(Kind.CLOCK, "Clock", 2, 2, 2, 2)
            Preview(Kind.COUNTDOWN, "Countdown", 2, 2, 2, 2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            Preview(Kind.NOTE, "Note", 2, 2, 2, 2)
            Preview(Kind.CALENDAR, "Calendar", 2, 2, 2, 3)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            Preview(Kind.PHOTO, "Photo", 2, 2, 2, 2)
            Preview(Kind.COMPASS, "Compass", 2, 2, 2, 2)
        }
        Preview(Kind.BATTERY, "Battery", COLUMNS, 1, COLUMNS, 1)
    }
    Section("From your apps")
    val sources = sources()
    Group {
        if (sources == null) Words("Looking for widgets", Type.body, Modifier.padding(16.dp), Ink.soft)
        for (source in sources.orEmpty()) {
            val app = calm.apps.firstOrNull { it.pkg == source.pkg }
            AddRow(
                { if (app != null) Tile(app, 46.dp, radius = 15.dp) else SignIcon(Sign.Widget, 26.dp) },
                source.label, if (source.widgets.size == 1) "1 widget" else "${source.widgets.size} widgets",
            ) { ui.sub = source.pkg }
        }
    }
}

@Composable
private fun sources(): List<Source>? {
    val context = LocalContext.current
    val found by produceState<List<Source>?>(null, calm.apps) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            calm.widgets.installedProviders.groupBy { it.provider.packageName }.map { (pkg, widgets) ->
                Source(pkg, runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg), widgets)
            }.sortedBy { it.label.lowercase() }
        }
    }
    return found
}

@Composable
private fun AddRow(icon: @Composable () -> Unit, title: String, detail: String, onTap: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(onTap = onTap).heightIn(min = 66.dp).padding(horizontal = 12.dp, vertical = 8.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(46.dp), Alignment.Center) { icon() }
    Column(Modifier.weight(1f)) {
        Words(title, Type.body, lines = 1)
        if (detail.isNotEmpty()) Words(detail, Type.small, color = Ink.soft, lines = 2)
    }
}

/** The widgets one app brings, as pictures. */
@Composable
private fun WidgetsOf(ui: Ui, pkg: String, moves: () -> Unit, modifier: Modifier) {
    val source = sources()?.firstOrNull { it.pkg == pkg }
    val context = LocalContext.current
    Page(source?.label.orEmpty(), moves, modifier) {
        for (info in source?.widgets.orEmpty()) key(info.provider) {
            val picture by produceState<Drawable?>(null) {
                value = withContext(Dispatchers.IO) { runCatching { info.loadPreviewImage(context, 0) ?: info.loadIcon(context, 0) }.getOrNull() }
            }
            val (w, h) = ui.grid.needs(info.minWidth, info.minHeight)
            Column(
                Modifier.fillMaxWidth().padding(bottom = 12.dp).tap { (ui.activity as MainActivity).addWidget(info) }.glass(WIDGET).padding(20.dp),
            ) {
                Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                    val image = picture ?: return@Canvas
                    val wide = image.intrinsicWidth.coerceAtLeast(1)
                    val tall = image.intrinsicHeight.coerceAtLeast(1)
                    val fit = minOf(size.width / wide, size.height / tall, 3f)
                    val left = ((size.width - wide * fit) / 2).toInt()
                    val top = ((size.height - tall * fit) / 2).toInt()
                    image.setBounds(left, top, left + (wide * fit).toInt(), top + (tall * fit).toInt())
                    drawIntoCanvas { image.draw(it.nativeCanvas) }
                }
                Words(info.loadLabel(context.packageManager), Type.body, Modifier.padding(top = 14.dp))
                Words("$w wide, $h tall. You can resize it.", Type.small, color = Ink.soft)
            }
        }
    }
}

// Grids of apps

/** A page of apps to pick from. [head] goes above them; [rows] take their place when given. */
@Composable
fun AppGrid(
    title: String,
    moves: () -> Unit,
    modifier: Modifier,
    chosen: (App) -> Boolean = { false },
    head: (@Composable () -> Unit)? = null,
    rows: (@Composable () -> Unit)? = null,
    foot: Dp = 0.dp,
    onPick: (App) -> Unit,
) {
    val state = rememberLazyGridState()
    var typed by remember { mutableStateOf("") }
    // What is already picked comes first. The order stays put while picking.
    val all = remember(calm.apps) { calm.apps.sortedByDescending(chosen) }
    val apps = remember(typed, all) { if (typed.isBlank()) all else search(calm.apps, typed, calm.store::launches, 12) }
    CompositionLocalProvider(
        LocalMoves provides { moves(); state.firstVisibleItemIndex; state.firstVisibleItemScrollOffset },
        LocalOverscrollFactory provides null,
    ) {
        LazyVerticalGrid(
            GridCells.Fixed(COLUMNS), modifier.fillMaxSize().statusBarsPadding().imePadding(), state,
            PaddingValues(16.dp, 60.dp, 16.dp, 28.dp + foot + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "head") {
                Column {
                    Title(title, Modifier.padding(12.dp, 8.dp, 12.dp, 12.dp))
                    head?.invoke()
                    if (rows == null) Field(typed, "Search apps", Modifier.padding(vertical = 4.dp)) { typed = it }
                }
            }
            if (rows != null) item(span = { GridItemSpan(maxLineSpan) }, contentType = "rows") { rows() }
            else items(apps, key = { it.key }, contentType = { "app" }) { app ->
                Column(Modifier.tap(label = app.label) { onPick(app) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    val on = chosen(app)
                    Box(Modifier.size(74.dp).then(if (on) Modifier.border(3.dp, calm.wallpaper.accent, RoundedCornerShape(27.dp)) else Modifier), Alignment.Center) {
                        Tile(app, 64.dp, radius = 22.dp)
                    }
                    Words(app.label, Type.label, Modifier.padding(4.dp, 2.dp), align = TextAlign.Center, lines = 1)
                }
            }
        }
    }
}

// Gestures

@Composable
private fun ColumnScope.Gestures(ui: Ui, app: App) {
    Words("Swipe or double tap the icon on home to do something else. Tap a place to choose what.", Type.body, Modifier.padding(12.dp, 0.dp, 12.dp, 24.dp), Ink.soft)
    Box(Modifier.fillMaxWidth().height(404.dp)) {
        Tile(app, 112.dp, Modifier.align(Alignment.Center).offset(y = (-14).dp), 36.dp)
        for ((swipe, side) in listOf(
            Swipe.Up to Alignment.TopCenter, Swipe.Down to Alignment.BottomCenter, Swipe.Left to Alignment.CenterStart, Swipe.Right to Alignment.CenterEnd,
        )) {
            val act = ui.gesture(app.key, swipe)
            Column(
                Modifier.align(side).width(118.dp).tap(label = swipe.title) { ui.sub = swipe.name }, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ActTile(ui, act, 76.dp)
                Words(act?.let(ui::nameOf) ?: swipe.title, Type.label, Modifier.padding(top = 8.dp), if (act == null) Ink.soft else Color.White, TextAlign.Center, 2)
            }
        }
    }
    Section("Double tap")
    val twice = ui.gesture(app.key, Swipe.Twice)
    Group {
        Row(
            Modifier.fillMaxWidth().tap { ui.sub = Swipe.Twice.name }.padding(12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            ActTile(ui, twice, 60.dp)
            Column {
                Words(twice?.let(ui::nameOf) ?: "Nothing yet", Type.body, lines = 1)
                Words(if (twice == null) "A single tap stays instant" else "A single tap now waits a quarter second", Type.small, color = Ink.soft)
            }
        }
    }
    Spacer(Modifier.height(20.dp))
    Pill("Done", Modifier.fillMaxWidth(), strong = true) { ui.sheet = null }
}

/** What a gesture opens, as a tile. Empty places are dashed. */
@Composable
private fun ActTile(ui: Ui, act: Act?, size: Dp) {
    val radius = size / 3
    val apps = act?.let(ui::appsOf).orEmpty()
    when {
        apps.isEmpty() -> Box(Modifier.size(size).dashed(radius), Alignment.Center) { SignIcon(Sign.Plus, size * 0.34f) }
        act?.kind != Act.FOLDER -> Tile(apps.first(), size, radius = radius)
        else -> Column(Modifier.size(size).glass(radius).padding(size * 0.13f), Arrangement.SpaceBetween) {
            for (row in apps.take(4).chunked(2)) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                for (one in row) Tile(one, size * 0.34f, radius = size * 0.11f)
            }
        }
    }
}

/** Picks what one gesture does. */
@Composable
private fun Choose(ui: Ui, app: App, swipe: Swipe, moves: () -> Unit, modifier: Modifier) {
    val act = ui.gesture(app.key, swipe)
    var kind by remember { mutableIntStateOf(if (act?.kind == Act.SHORTCUT) 1 else if (act?.kind == Act.FOLDER) 2 else 0) }
    val inside = if (act?.kind == Act.FOLDER) act.ref.split(',') else emptyList()
    val shortcuts by produceState<List<Pair<App, List<ShortcutInfo>>>?>(null, calm.apps) {
        value = withContext(Dispatchers.IO) {
            // The app itself first, then the rest by name.
            ui.shortcuts().groupBy { it.`package` }
                .mapNotNull { (pkg, list) -> calm.apps.firstOrNull { it.pkg == pkg }?.to(list) }
                .sortedBy { (owner, _) -> if (owner.pkg == app.pkg) "" else owner.label.lowercase() }
        }
    }
    fun finish(new: Act?) {
        ui.setGesture(app, swipe, new)
        ui.buzz()
        ui.sub = null
    }
    AppGrid(
        swipe.title, moves, modifier,
        chosen = { if (kind == 2) it.key in inside else act?.kind == Act.APP && act.ref == it.key },
        head = {
            Column(Modifier.padding(bottom = 8.dp)) {
                Words("on ${app.label}", Type.large, Modifier.padding(horizontal = 12.dp), Ink.soft, lines = 1)
                Spacer(Modifier.height(8.dp))
                Choice(listOf("App", "Shortcut", "Folder"), kind) { kind = it }
                if (kind == 2) Words("Pick up to nine apps. They open beside the icon.", Type.body, Modifier.padding(12.dp, 4.dp, 12.dp, 8.dp), Ink.soft)
                if (act != null) Pill("Turn off this gesture", Modifier.fillMaxWidth().padding(vertical = 4.dp)) { finish(null) }
            }
        },
        rows = if (kind != 1) null else ({
            val list = shortcuts
            if (list.isNullOrEmpty()) Words(
                if (list == null) "Looking for shortcuts" else "Android shows shortcuts only to your home app. Make Serenity your home app first, in Settings.",
                Type.body, Modifier.padding(12.dp), Ink.soft,
            ) else Group {
                for ((owner, all) in list) for (one in all) {
                    val ref = "${owner.pkg}/${one.id}"
                    val name = (one.shortLabel ?: one.longLabel ?: "Shortcut").toString()
                    AddRow({ Tile(owner, 46.dp, radius = 15.dp) }, name, owner.label) { finish(Act(Act.SHORTCUT, ref, name.replace('\n', ' '))) }
                }
            }
        }),
    ) { picked ->
        if (kind == 0) finish(Act(Act.APP, picked.key)) else {
            val next = if (picked.key in inside) inside - picked.key else inside + picked.key
            if (next.size > 9) ui.say("Nine is the most that fit")
            else ui.setGesture(app, swipe, if (next.isEmpty()) null else Act(Act.FOLDER, next.joinToString(",")))
        }
    }
}

// Folders on home

/** A folder's name and which apps are in it. Every change shows on home at once. */
@Composable
private fun FolderEditor(ui: Ui, sheet: Sheet.Folder, moves: () -> Unit) {
    val item = calm.store.items.orEmpty().firstOrNull { it.id == sheet.id && it.kind == Kind.FOLDER }
    AppGrid(
        "Folder", moves, Modifier, chosen = { item != null && it.key in item.apps },
        head = {
            Column(Modifier.padding(bottom = 4.dp)) {
                var name by remember(sheet) { mutableStateOf(item?.name ?: sheet.name) }
                Field(name, "Name", Modifier.padding(vertical = 4.dp)) {
                    name = it
                    sheet.name = it
                    if (item != null) ui.change(item, item.folder(it, item.apps))
                }
                Words("Tap apps to add them or take them out.", Type.body, Modifier.padding(12.dp, 8.dp), Ink.soft)
                Pill("Done", Modifier.fillMaxWidth().padding(vertical = 4.dp), strong = true) { ui.sheet = null }
            }
        },
    ) { ui.buzz(); ui.toggle(sheet, it) }
}

// Notes

@Composable
private fun NoteEditor(id: Int) {
    val store = calm.store
    var text by remember(id) { mutableStateOf(store.note(id).value) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BasicTextField(
        text, { text = it; store.setNote(id, it) },
        Modifier.fillMaxWidth().focusRequester(focus).glass(36.dp).heightIn(min = 260.dp).padding(24.dp),
        textStyle = Type.large.copy(lineHeight = 30.sp), cursorBrush = SolidColor(calm.wallpaper.accent),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    ) { field ->
        Box {
            if (text.isEmpty()) Words("The first line becomes the title", Type.large, color = Ink.soft)
            field()
        }
    }
    Words("Saved as you type.", Type.body, Modifier.padding(12.dp, 14.dp), Ink.soft)
}
