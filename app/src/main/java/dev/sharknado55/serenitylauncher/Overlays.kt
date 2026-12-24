package dev.sharknado55.serenitylauncher

import android.graphics.Paint
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.key
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

const val BORED = "I'm bored"
private val REASONS = listOf("Reply to someone", "Post something", BORED)

// Hold an icon

private enum class Side { Above, Below, Beside }

/**
 * A glass card that is pulled out of whatever is at [bounds] like a drop, and hangs on to it until it is too far away.
 * With [aside] it never lies over what it came from: a card too tall for the room above and below goes to the side,
 * and what is there moves over by [aside] when the card needs its place.
 */
@Composable
private fun Popup(bounds: Rect, width: Dp, amount: () -> Float, aside: MutableFloatState? = null, content: @Composable ColumnScope.() -> Unit) {
    var card by remember { mutableStateOf(Rect.Zero) }
    var side by remember { mutableStateOf<Side?>(null) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    /** The glass on its way from the icon to the card. */
    fun body(v: Float): Rect {
        val grown = v.coerceAtLeast(0f)
        val wide = bounds.width * 0.7f + (card.width - bounds.width * 0.7f) * grown
        val tall = bounds.height * 0.7f + (card.height - bounds.height * 0.7f) * grown
        val middle = bounds.center + (card.center - bounds.center) * grown
        return Rect(middle.x - wide / 2, middle.y - tall / 2, middle.x + wide / 2, middle.y + tall / 2)
    }
    Box(Modifier.fillMaxSize().graphicsLayer {
        alpha = (amount() * 5f).coerceIn(0f, 1f)
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }.drawBehind {
        if (card.isEmpty || bounds.isEmpty) return@drawBehind
        val body = body(amount())
        val held = bounds.center + Offset((aside?.floatValue ?: 0f) * amount(), 0f)
        val corner = minOf(32.dp.toPx(), body.minDimension / 2)
        // The neck sits on the part of the card that is closest to the icon.
        val r = minOf(bounds.width / 2, body.minDimension / 2)
        val near = Offset(
            maxOf(minOf(held.x, body.right - r), body.left + r),
            maxOf(minOf(held.y, body.bottom - r), body.top + r),
        )
        pour(round(body, corner).with(neck(held, bounds.width * 0.48f, near, r, 13.dp.toPx())), paint, listOf(Blob(body, corner), Blob(Rect(held, bounds.width * 0.48f), bounds.width)))
    })
    Column(
        Modifier
            .layout { measurable, limits ->
                val gap = 18.dp.roundToPx()
                val edge = 14.dp.roundToPx()
                // The held icon is a tenth bigger than its place.
                val grown = (bounds.width * 0.05f).roundToInt()
                val most = if (aside == null) limits.maxWidth else limits.maxWidth - 3 * edge - bounds.width.roundToInt() - 2 * grown
                val it = measurable.measure(limits.copy(minWidth = 0, minHeight = 0, maxWidth = most))
                val right = bounds.center.x > limits.maxWidth / 2f
                // Once it is open it stays on its side, even when what is in it changes.
                val on = side ?: when {
                    bounds.top - it.height - gap > 40.dp.toPx() -> Side.Above
                    aside == null || bounds.bottom + gap + it.height <= limits.maxHeight - 2 * edge -> Side.Below
                    else -> Side.Beside
                }.also { side = it }
                val x = if (on != Side.Beside) (if (right) bounds.right - it.width else bounds.left).roundToInt().coerceIn(edge, limits.maxWidth - it.width - edge) else {
                    val at = if (right) bounds.left.roundToInt() - grown - edge - it.width else bounds.right.roundToInt() + grown + edge
                    at.coerceIn(edge, limits.maxWidth - it.width - edge).also { x -> aside?.floatValue = (x - at).toFloat() }
                }
                val y = when (on) {
                    Side.Above -> (bounds.top.roundToInt() - it.height - gap).coerceAtLeast(3 * edge)
                    Side.Below -> (bounds.bottom.roundToInt() + gap).coerceAtMost(limits.maxHeight - it.height - 2 * edge)
                    Side.Beside -> (bounds.center.y - it.height / 2f).roundToInt().coerceAtMost(limits.maxHeight - it.height - 2 * edge).coerceAtLeast(3 * edge)
                }
                card = Rect(Offset(x.toFloat(), y.toFloat()), Size(it.width.toFloat(), it.height.toFloat()))
                layout(limits.maxWidth, limits.maxHeight) {
                    it.placeWithLayer(x, y) {
                        // What is written on it moves with the glass and shows once there is room.
                        val v = amount()
                        val body = body(v)
                        translationX = body.center.x - card.center.x
                        translationY = body.center.y - card.center.y
                        scaleX = minOf(body.width / card.width, body.height / card.height)
                        scaleY = scaleX
                        alpha = ((v - 0.3f) * 1.8f).coerceIn(0f, 1f)
                    }
                }
            }
            .width(width).blocks().animateContentSize(Motion.follow()).padding(8.dp),
        content = content,
    )
}

/** Everything under a folder or a menu stays where it is, only out of focus. [opened] is what is open now, and [live] is false once it closes. */
@Composable
private fun Unfocus(ui: Ui, under: Under, opened: Any, live: Boolean, amount: () -> Float, close: () -> Unit) {
    // Nothing fades until its picture is there, so nothing flickers.
    LaunchedEffect(opened) { under.look() }
    // Straight on the wallpaper, and apps can't read that one: then the page fades and Android blurs what is left.
    val bare = remember { !(calm.wallpaper.real && calm.store.glass) && ui.drawer.value == 0f && ui.pull.value == 0f }
    val ready = animateFloatAsState(if (under.picture != null) 1f else 0f, Motion.calm(), label = "behind")
    val now by rememberUpdatedState(amount)
    val shade = { minOf(now(), ready.value).coerceIn(0f, 1f) }
    DisposableEffect(Unit) {
        if (bare) under.faded = shade
        onDispose { under.picture = null; under.faded = { 0f } }
    }
    if (bare) DisposableEffect(live) {
        ui.blurWallpaper(under, live)
        onDispose { ui.blurWallpaper(under, false) }
    }
    Backdrop(0.3f, if (live) Modifier.blocks(close) else Modifier, shade, !bare) { under.picture }
}

@Composable
fun AppMenu(ui: Ui) = Presence(ui.menu, Motion.drip(), { ui.underMenu.picture != null }) { menu, amount ->
    val density = LocalDensity.current
    val app = menu.app
    val store = calm.store
    var choosing by remember(menu) { mutableStateOf(false) }
    val close = { ui.menu = null }

    Unfocus(ui, ui.underMenu, menu, ui.menu != null, amount, close)
    CompositionLocalProvider(LocalMoves provides { amount() }) {
        val bounds = menu.bounds
        val aside = remember(menu) { mutableFloatStateOf(0f) }
        Popup(bounds, 276.dp, amount, aside) {
            Words(app.label, Type.name, Modifier.padding(16.dp, 12.dp, 16.dp, 8.dp), lines = 2)
            if (choosing) {
                for (name in CATEGORIES) MenuRow(Sign.category(name), name, chosen = name == app.category) {
                    calm.move(app, name)
                    close()
                    ui.say("${app.label} is in $name now")
                }
                return@Popup
            }
            for (shortcut in menu.shortcuts) MenuRow(Sign.Bolt, (shortcut.shortLabel ?: shortcut.longLabel ?: "Shortcut").toString()) {
                ui.open(app, shortcut, bounds)
            }
            if (menu.shortcuts.isNotEmpty()) Box(Modifier.padding(16.dp, 4.dp).fillMaxWidth().height(1.dp).background(Ink.line))
            val paused = app.pkg in store.distracting
            MenuRow(Sign.Pause, "Pause first", switch = paused) {
                store.distracting = if (paused) store.distracting - app.pkg else store.distracting + app.pkg
            }
            if (menu.onHome) {
                val set = Swipe.entries.count { ui.gesture(app.key, it) != null }
                MenuRow(Sign.Swipe, if (set > 0) "Gestures, $set set" else "Gestures") { close(); ui.sheet = Sheet.Gestures(app) }
                MenuRow(Sign.Move, "Move") { menu.item?.let(ui::edit) }
                MenuRow(Sign.Close, "Remove from home") { menu.item?.let(ui::remove) }
            } else if (menu.folder != null) MenuRow(Sign.Move, "Take out of folder") { ui.takeOut(app, menu.folder) }
            else if (store.items.orEmpty().none { app.key in it.apps }) MenuRow(Sign.Home, "Add to home") { ui.addToHome(app) }
            MenuRow(Sign.category(app.category), "Move to category") { choosing = true }
            MenuRow(Sign.Info, "App info") { close(); ui.info(app) }
            MenuRow(Sign.Remove, "Uninstall") { close(); ui.uninstall(app) }
        }
        // Over the neck, so the card hangs on the icon itself.
        Tile(app, with(density) { bounds.width.toDp() }, Modifier
            .offset { IntOffset((bounds.left + aside.floatValue * amount()).roundToInt(), bounds.top.roundToInt()) }
            .graphicsLayer { val v = amount(); scaleX = 1f + 0.1f * v; scaleY = scaleX; alpha = if (ui.menu == null && v < 0.05f) 0f else 1f })
    }
}

@Composable
private fun MenuRow(sign: Sign, text: String, switch: Boolean? = null, chosen: Boolean = false, onTap: () -> Unit) = Row(
    Modifier.fillMaxWidth()
        .tap(role = if (switch != null) Role.Switch else Role.Button, onTap = onTap)
        .then(if (switch != null) Modifier.semantics { toggleableState = ToggleableState(switch) } else Modifier)
        .heightIn(min = 48.dp).padding(horizontal = 16.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    SignIcon(sign, 22.dp)
    Words(text, Type.body, Modifier.weight(1f), lines = 1)
    if (switch != null) Switch(switch)
    if (chosen) SignIcon(Sign.Check, 20.dp)
}

@Composable
fun Switch(on: Boolean) {
    val accent = calm.wallpaper.accent
    val flow = rememberFlow(if (on) 1f else 0f)
    val place = remember { Anchor() }
    val moves = LocalMoves.current
    Box(Modifier.size(54.dp, 32.dp).onPlaced { place.at = it }.drawBehind {
        moves()
        val round = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        if (!lens(place, Rect(Offset.Zero, size), Color.White.copy(alpha = 0.18f))) drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = round)
        val r = size.height / 2
        val way = size.width - 2 * r
        // The colour runs in behind the knob.
        val filled = 2 * r + way * flow.at.coerceIn(0f, 1f)
        val colour = accent.copy(alpha = (flow.to * 2.5f).coerceIn(0f, 1f))
        if (flow.to <= 0.01f || !lens(place, Rect(0f, 0f, filled, size.height), colour.copy(alpha = colour.alpha * 0.86f)))
            drawRoundRect(colour, size = Size(filled, size.height), cornerRadius = round)
        val knob = r - 4.dp.toPx()
        drop(Color.White, r + way * flow.from.coerceAtLeast(-0.05f) - knob, r + way * flow.to.coerceAtMost(1.05f) + knob, r, 2 * knob, 2 * knob)
    })
}

/** The apps of a folder on home, or of the small folder an icon's gesture opens. */
@Composable
fun FolderCard(ui: Ui) = Presence(ui.folder, Motion.drip(), { ui.underFolder.picture != null }) { folder, amount ->
    // An app pulled out of the folder still belongs to the finger, so the card only turns invisible until it lands.
    val gone = ui.drag != null
    val shown = { if (gone) 0f else amount() }
    Unfocus(ui, ui.underFolder, folder, ui.folder != null && !gone, shown) { ui.folder = null }
    CompositionLocalProvider(LocalMoves provides { shown() }) {
        val size = 72.dp
        val item = calm.store.items.orEmpty().firstOrNull { it.id == folder.id && it.kind == Kind.FOLDER }
        Popup(folder.bounds, size * 3 + 14.dp * 4 + 16.dp, shown) {
            if (item != null) Row(Modifier.padding(start = 16.dp, top = 6.dp, end = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Words(ui.titleOf(item), Type.name, Modifier.weight(1f), lines = 1)
                RoundButton(Sign.Plus, "Edit folder", 46.dp) { ui.folder = null; ui.sheet = Sheet.Folder(item.id) }
            }
            for (row in folder.apps.chunked(3)) Row(Modifier.padding(14.dp, 7.dp), Arrangement.spacedBy(14.dp)) {
                for (app in row) key(app.key) {
                    Column(Modifier.width(size), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.appTouch(ui, app, null)) { Tile(app, size) }
                        Words(app.label, Type.label, Modifier.padding(top = 6.dp), align = TextAlign.Center, lines = 1)
                    }
                }
            }
        }
    }
}

/** Hold an empty part of home. */
@Composable
fun CustomiseCard(ui: Ui) = Presence(if (ui.customise) Unit else null, Motion.rise()) { _, amount ->
    val close = { ui.customise = false }
    Backdrop(0.45f, if (ui.customise) Modifier.blocks(close) else Modifier, amount)
    CompositionLocalProvider(LocalMoves provides { amount() }) {
        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(16.dp), Alignment.BottomCenter) {
            Column(
                Modifier.graphicsLayer {
                    val v = amount()
                    wells(v)
                }.fillMaxWidth().blocks().glass(36.dp).padding(12.dp),
            ) {
                Words("Make it yours", Type.head, Modifier.padding(16.dp, 12.dp, 16.dp, 12.dp))
                MenuRow(Sign.Plus, "Add apps and widgets") { close(); ui.sheet = Sheet.Add }
                MenuRow(Sign.Move, "Move things around") { close(); ui.edit = true }
                MenuRow(Sign.Pages, "Pages") { close(); ui.sheet = Sheet.Pages }
                MenuRow(Sign.Wall, "Wallpaper") { close(); ui.sheet = Sheet.Wallpaper }
                MenuRow(Sign.Look, "Settings") { close(); ui.settings = "" }
            }
        }
    }
}

// Pause

@Composable
fun PauseScreen(ui: Ui) = Presence(ui.pause, Motion.calm()) { request, amount ->
    val app = request.app
    val store = calm.store
    val live = ui.pause != null
    val wait = store.pauseSeconds
    var spent by remember(request) { mutableFloatStateOf(0f) }
    var picked by remember(request) { mutableStateOf("") }
    var typed by remember(request) { mutableStateOf("") }
    // Real time, not an animation, so turning animations off cannot skip the wait.
    LaunchedEffect(request) {
        val start = withFrameMillis { it }
        while (spent < wait) spent = withFrameMillis { it - start } / 1000f
    }
    val reason = typed.trim().ifEmpty { picked }
    val left = ceil(wait - spent).toInt()
    val ready = left <= 0 && (reason.isNotEmpty() || !store.askReason)
    val accent = calm.wallpaper.accent

    Backdrop(0.45f, if (live) Modifier.blocks() else Modifier, amount)
    val scroll = rememberScrollState()
    CompositionLocalProvider(LocalMoves provides { amount(); scroll.value }) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                .graphicsLayer { val v = amount(); translationY = (1f - v) * 60.dp.toPx(); alpha = v.coerceIn(0f, 1f) }
                .verticalScroll(scroll, reverseScrolling = true).padding(28.dp, 20.dp),
            Arrangement.Bottom,
        ) {
            Words("Why ${app.label}?", if (app.label.length > 10) Type.head else Type.title)
            val opens = store.opensToday(app.pkg)
            val stay = store.lastStay(app.pkg)
            Words(
                when (opens) {
                    0 -> "First time today."
                    1 -> "Second time today."
                    2 -> "Third time today."
                    else -> "You've opened it $opens times today."
                } + if (stay > 0) " Last time you stayed $stay ${if (stay == 1) "minute" else "minutes"}." else "",
                Type.large, Modifier.padding(top = 16.dp, bottom = 28.dp), Ink.soft,
            )
            if (store.askReason) {
                for (text in remember(request) { (store.reasons(app.pkg) + REASONS).distinct().take(4) }) {
                    val on = picked == text && typed.isBlank()
                    Box(
                        Modifier.padding(bottom = 8.dp).fillMaxWidth().tap { picked = text; typed = "" }
                            .then(if (on) Modifier.glass(28.dp, tint = Color.White) else Modifier.glass(28.dp))
                            .heightIn(min = 56.dp).padding(horizontal = 24.dp),
                        Alignment.CenterStart,
                    ) { Words(text, Type.body, color = if (on) Ink.night else Color.White, lines = 1) }
                }
                Field(typed, "Something else") { typed = it }
                Spacer(Modifier.height(28.dp))
            }
            Pill(if (store.now.isEmpty()) "Go back home" else "Go back to: ${store.now}", Modifier.fillMaxWidth().heightIn(min = 64.dp), strong = true) { ui.home() }
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.fillMaxWidth().tap(enabled = ready && live) { ui.openPaused(request, reason) }
                    .glass(28.dp).clip(RoundedCornerShape(28.dp))
                    .drawBehind { drawRect(Color.White.copy(alpha = 0.18f), size = Size(size.width * (spent / wait).coerceIn(0f, 1f), size.height)) }
                    .heightIn(min = 56.dp).padding(horizontal = 20.dp),
                Alignment.Center,
            ) {
                Words(
                    when {
                        left > 0 -> "${app.label} opens in $left"
                        ready -> "Open ${app.label}"
                        else -> "Pick a reason to open it"
                    },
                    Type.body, color = if (ready) Color.White else Ink.soft, align = TextAlign.Center, lines = 1,
                )
            }
        }
    }
}

// Small sheets

/** A card that wells up from the bottom edge: narrow at first, then as wide as the screen. */
fun androidx.compose.ui.graphics.GraphicsLayerScope.wells(v: Float) {
    transformOrigin = TransformOrigin(0.5f, 1f)
    translationY = (1f - v) * (size.height * 0.6f + 60.dp.toPx())
    scaleX = 0.62f + 0.38f * v
    scaleY = 0.8f + 0.2f * v
    alpha = (v * 2.5f).coerceIn(0f, 1f)
}

@Composable
fun Card(open: Boolean, amount: () -> Float, onClose: () -> Unit, content: @Composable () -> Unit) {
    Backdrop(0.45f, if (open) Modifier.blocks(onClose) else Modifier, amount)
    CompositionLocalProvider(LocalMoves provides { amount() }) {
        Box(Modifier.fillMaxSize().navigationBarsPadding().imePadding().padding(16.dp), Alignment.BottomCenter) {
            Column(
                Modifier.graphicsLayer {
                    val v = amount()
                    wells(v)
                }.fillMaxWidth().blocks().glass(36.dp).padding(24.dp),
            ) { content() }
        }
    }
}

@Composable
fun TaskSheet(ui: Ui) = Presence(ui.task, Motion.rise()) { task, amount ->
    val store = calm.store
    val change = task.isNotEmpty()
    var text by remember(task) { mutableStateOf(task) }
    var step by remember(task) { mutableStateOf("") }
    val before = remember(task) { store.steps(task) }
    var steps by remember(task) { mutableStateOf(before?.left.orEmpty()) }
    val focus = remember { FocusRequester() }
    // Changing one starts calm. Only a new one needs the keyboard at once.
    LaunchedEffect(task) { if (!change) focus.requestFocus() }
    fun addStep() {
        if (step.isNotBlank()) steps = steps + step.trim()
        step = ""
    }
    fun save(first: Boolean) {
        val new = text.trim()
        addStep()
        if (change) {
            if (new.isEmpty()) store.drop(task) else {
                store.rename(task, new)
                store.setSteps(new, before?.done ?: 0, steps)
            }
        } else if (new.isNotEmpty()) ui.addTask(new, first)
        ui.task = null
    }
    Card(ui.task != null, amount, { ui.task = null }) {
        Words(if (change) "Change it" else "What needs doing?", Type.head)
        Spacer(Modifier.height(20.dp))
        Field(text, "One small thing", Modifier.focusRequester(focus), onDone = { save(first = store.now.isEmpty()) }) { text = it }
        if (change) {
            Column(Modifier.padding(top = 12.dp).heightIn(max = 190.dp).verticalScroll(rememberScrollState())) {
                steps.forEachIndexed { index, line ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                        Words(line, Type.body, Modifier.weight(1f), lines = 2)
                        SmallButton(Sign.Close, "Remove $line") { steps = steps.filterIndexed { i, _ -> i != index } }
                    }
                }
            }
            Field(step, if (steps.isEmpty()) "Break it up: the first tiny step" else "Then", action = androidx.compose.ui.text.input.ImeAction.Next, onDone = ::addStep) { step = it }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (change) {
                Pill("Save", Modifier.weight(1f), strong = true) { save(true) }
                Pill("Add another", Modifier.weight(1f)) { save(true); ui.task = "" }
            } else {
                Pill("Do it now", Modifier.weight(1f), strong = true) { save(true) }
                if (store.now.isNotEmpty()) Pill("Later", Modifier.weight(1f)) { save(false) }
            }
        }
        if (change) Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
            Pill("Delete", Modifier.weight(1f)) {
                val old = store.tasks
                store.drop(task)
                ui.task = null
                ui.say("Task deleted") { store.tasks = old; if (before != null) store.setSteps(task, before.done, before.left) }
            }
            if (ui.sheet != Sheet.Tasks) Pill("All tasks", Modifier.weight(1f)) { save(true); ui.sheet = Sheet.Tasks }
        }
    }
}

/** A thought gets out of the head and into a list, and the way back is one tap. */
@Composable
fun ThoughtSheet(ui: Ui) = Presence(if (ui.thought) Unit else null, Motion.rise()) { _, amount ->
    val store = calm.store
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val close = { ui.thought = false }
    Card(ui.thought, amount, close) {
        Words("What's on your mind?", Type.head)
        Spacer(Modifier.height(20.dp))
        val keep = {
            if (text.isNotBlank()) { store.thoughts = listOf(text.trim()) + store.thoughts; ui.buzz(); ui.say("Kept for later") }
            close()
        }
        Field(text, "Anything", Modifier.focusRequester(focus), onDone = keep) { text = it }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Pill("Keep it", Modifier.weight(1f), strong = true, onTap = keep)
            Pill("It's a task", Modifier.weight(1f)) { if (text.isNotBlank()) { ui.addTask(text.trim(), first = false); ui.say("Added to your list") }; close() }
        }
        if (store.thoughts.isNotEmpty()) Pill("See all ${store.thoughts.size}", Modifier.fillMaxWidth().padding(top = 12.dp)) { close(); ui.sheet = Sheet.Tasks }
    }
}

@Composable
fun TimerSheet(ui: Ui) = Presence(if (ui.timer) Unit else null, Motion.rise()) { _, amount ->
    val close = { ui.timer = false }
    val left = timeLeft()
    Card(ui.timer, amount, close) {
        Words(if (left > 0) "${minutes(left)} left" else "How long?", Type.head)
        if (calm.store.now.isNotEmpty()) Words(calm.store.now, Type.body, Modifier.padding(top = 8.dp), Ink.soft, lines = 1)
        Spacer(Modifier.height(20.dp))
        if (left > 0) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Pill("5 more minutes", Modifier.weight(1f), strong = true) { Reminders.moreTime(ui.activity); close() }
            Pill("Stop", Modifier.weight(1f)) { Reminders.stopTimer(ui.activity); close() }
        } else for (row in listOf(listOf(5, 15), listOf(25, 45))) Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
            for (length in row) Pill("$length minutes", Modifier.weight(1f), strong = length == calm.store.timerMinutes) { Reminders.startTimer(ui.activity, length); ui.buzz(); close() }
        }
    }
}

@Composable
fun AskCard(ui: Ui) = Presence(ui.ask, Motion.rise()) { ask, amount ->
    val no = { ui.ask = null; ask.onNo() }
    Card(ui.ask != null, amount, no) {
        Words(ask.title, Type.head)
        Words(ask.text, Type.body, Modifier.padding(top = 16.dp, bottom = 24.dp), Ink.soft)
        ask.more?.let { more -> more(); Spacer(Modifier.height(16.dp)) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Pill(ask.yes, Modifier.weight(1f), strong = true) { ui.ask = null; ask.onYes() }
            Pill("Not now", Modifier.weight(1f)) { no() }
        }
    }
}
