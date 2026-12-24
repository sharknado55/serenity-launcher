package dev.sharknado55.serenitylauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** How much of the screen's height the finger covers to open the drawer. */
const val DRAWER_TRAVEL = 0.32f
/** Slower than this, in dp per second, is a drag and not a flick. */
const val FLICK = 160f
/** How long a swipe coasts on after the finger lets go, in seconds. */
const val COAST = 0.3f
private const val HOLD_MS = 380L
/** Editing is a bigger step than a menu, so a widget is held for longer. */
private const val WIDGET_HOLD_MS = 440L
private const val DOUBLE_MS = 260L
/** How far an icon has to be swiped to turn over completely. */
private const val ROLL_DP = 34f

/** How fast a finger is going. */
private class Finger {
    private val tracker = VelocityTracker()
    private var first: PointerInputChange? = null
    private var last: PointerInputChange? = null

    fun add(change: PointerInputChange) {
        if (first == null) first = change
        last = change
        tracker.addPointerInputChange(change)
    }

    /** In pixels per second. */
    fun speed(): Velocity {
        val from = first ?: return Velocity.Zero
        val to = last ?: return Velocity.Zero
        val time = to.uptimeMillis - from.uptimeMillis
        // The tracker needs three touches and says 0 for a very quick flick. All of that one is the flick.
        if (time >= 60) return tracker.calculateVelocity()
        val way = (to.position - from.position) * (1000f / time.coerceAtLeast(8))
        return Velocity(way.x, way.y)
    }
}

private enum class Way { Page, Drawer, Tab, Search, Shade }

/**
 * Every swipe on home and in the drawer. It sees touches before the icons do and takes over once the
 * direction is clear. Touching something that is still moving catches it, and a flick then counts from
 * where it was going, so quick flicks add up.
 */
fun Modifier.swipes(ui: Ui): Modifier = pointerInput(ui) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val moving = listOf(ui.page, ui.drawer, ui.tab, ui.pull).filter { it.isRunning && abs(it.velocity) > 0.4f }
        val pageGoal = ui.page.targetValue
        val drawerGoal = ui.drawer.targetValue
        val tabGoal = ui.tab.targetValue
        val pullGoal = ui.pull.targetValue
        val goals = moving.map { it to it.targetValue }
        moving.forEach { ui.follow(it, it.value) }
        if (moving.isNotEmpty()) down.consume()
        // What was caught but not swiped goes on to where it was going.
        fun release(used: Any? = null) = goals.forEach { (value, goal) -> if (value !== used) ui.go(value, goal) }

        val startPage = ui.page.value
        val startDrawer = ui.drawer.value
        val startTab = ui.tab.value
        val startPull = ui.pull.value
        val open = startDrawer > 0.5f
        val travel = size.height * DRAWER_TRAVEL
        val drop = size.height * SEARCH_TRAVEL
        val finger = Finger().apply { add(down) }
        var way: Way? = null
        var from = down.position
        var moved = Offset.Zero

        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if (ui.holding) { release(); return@awaitEachGesture }
            finger.add(change)
            moved = change.position - from
            if (way == null) {
                // A very quick flick can be over before it was ever seen moving, so the last touch counts too.
                if (moved.getDistance() < viewConfiguration.touchSlop) { if (change.pressed) continue else break }
                val sideways = abs(moved.x) > abs(moved.y)
                way = when {
                    ui.search -> null
                    // Results that go on below keep a swipe up until they end.
                    startPull > 0f -> Way.Search.takeIf { !sideways && (startPull < 1f || moved.y < 0 && !ui.found.canScrollForward) }
                    // A swipe that starts on an icon can be that icon's own.
                    !ui.edit && !open && ui.touched?.let { ui.gesture(it.ref, moved) } != null -> null
                    // So can one that scrolls a list inside a widget.
                    !ui.edit && !open && !sideways && ui.scrolls(down.position, moved.y) -> null
                    open && sideways -> Way.Tab
                    // A list that is scrolled down keeps the gesture until it is back at the top.
                    open -> Way.Drawer.takeIf { moved.y > 0 && ui.lists[ui.tab.value.roundToInt()]?.canScrollBackward != true }
                    sideways -> Way.Page
                    ui.edit -> null
                    moved.y < 0 || startDrawer > 0f -> Way.Drawer
                    calm.store.pullSearch -> Way.Search
                    else -> Way.Shade
                } ?: run { release(); return@awaitEachGesture }
                // From the edge of the slop, so the page is right under the finger and nothing of a flick is lost.
                from += moved * (viewConfiguration.touchSlop / moved.getDistance())
                moved = change.position - from
            }
            change.consume()
            when (way) {
                Way.Page -> {
                    val to = startPage - moved.x / size.width / ui.grid.scale(ui.zoom.value)
                    ui.follow(ui.page, if (ui.loops) to else resist(to, ui.pages - 1f))
                }
                Way.Tab -> ui.follow(ui.tab, resist(startTab - moved.x / size.width, ui.tabs - 1f))
                Way.Drawer -> ui.follow(ui.drawer, resist(startDrawer - moved.y / travel, 1f))
                Way.Search -> ui.follow(ui.pull, resist(startPull + moved.y / drop, 1f).coerceAtLeast(0f))
                Way.Shade -> Unit
            }
            if (!change.pressed) break
        }

        val speed = finger.speed()
        when (way) {
            Way.Page -> {
                val (first, last) = if (ui.loops) -1e6f to 1e6f else 0f to ui.pages - 1f
                ui.go(ui.page, settle(ui.page.value, startPage, pageGoal, -speed.x / density, size.width / density, last, first), -speed.x / size.width)
            }
            Way.Tab -> ui.go(ui.tab, settle(ui.tab.value, startTab, tabGoal, -speed.x / density, size.width / density, ui.tabs - 1f), -speed.x / size.width)
            Way.Drawer -> ui.go(ui.drawer, settle(ui.drawer.value, startDrawer, drawerGoal, -speed.y / density, travel / density, 1f), -speed.y / travel)
            Way.Search -> ui.go(ui.pull, settle(ui.pull.value, startPull, pullGoal, speed.y / density, drop / density, 1f), speed.y / drop)
            Way.Shade -> if (moved.y > 40 * density || speed.y > FLICK * density) ui.notifications()
            null -> Unit
        }
        release(when (way) { Way.Page -> ui.page; Way.Tab -> ui.tab; Way.Drawer -> ui.drawer; Way.Search -> ui.pull; else -> null })
    }
}

/** Follows the finger until it lifts. [lift] is called once it has really moved, [move] from then on, [drop] at the end. */
private suspend fun AwaitPointerEventScope.carry(
    ui: Ui,
    down: PointerInputChange,
    place: Array<LayoutCoordinates?>,
    pass: PointerEventPass = PointerEventPass.Main,
    lift: (Offset) -> Unit,
    move: (Offset) -> Unit,
    drop: () -> Unit,
): Boolean {
    ui.holding = true
    var lifted = false
    try {
        while (true) {
            val change = awaitPointerEvent(pass).changes.firstOrNull { it.id == down.id } ?: break
            val far = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
            change.consume()
            if (!change.pressed) break
            val at = place[0]?.takeIf { it.isAttached }?.localToRoot(change.position) ?: continue
            if (!lifted && far) {
                lifted = true
                lift(at)
            }
            if (lifted) move(at)
        }
        if (lifted) drop()
    } finally {
        ui.holding = false
        if (ui.drag?.landing == false) ui.drag = null
    }
    return lifted
}

/** Tap to open, hold for the menu, keep holding and move to drag, swipe or double tap for its own gestures. */
@Composable
fun Modifier.appTouch(ui: Ui, app: App, item: Item?): Modifier {
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var pressed by remember { mutableStateOf(false) }
    val size = animateFloatAsState(if (pressed) 0.9f else 1f, Motion.pop(), label = "press")
    val now by rememberUpdatedState(item)
    fun bounds() = place[0]?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero
    return onPlaced { place[0] = it }
        .semantics(mergeDescendants = true) {
            role = Role.Button
            contentDescription = app.label
            onClick { ui.open(app, bounds()); true }
            onLongClick { ui.hold(app, bounds(), now); true }
            // Swipes on an icon are out of reach for screen readers, so they are offered as actions.
            if (item != null) customActions = Swipe.entries.mapNotNull { swipe ->
                ui.gesture(app.key, swipe)?.let { act -> CustomAccessibilityAction(ui.nameOf(act)) { ui.perform(act, bounds()); true } }
            }
        }
        .pointerInput(ui, app) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                ui.touched = now
                pressed = true
                var rolling: Roll? = null
                var tapped = false
                try {
                    val early = withTimeoutOrNull(HOLD_MS) {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            if (!change.pressed) { change.consume(); tapped = true; break }
                            val moved = change.position - down.position
                            if (moved.getDistance() < viewConfiguration.touchSlop) continue
                            val own = now?.let { ui.gesture(app.key, moved) } ?: break
                            change.consume()
                            rolling = Roll(now!!, own.second, own.first, bounds())
                            break
                        }
                    }
                    pressed = false
                    rolling?.let { return@awaitEachGesture roll(ui, it, down) }
                    if (early == null) {
                        ui.hold(app, bounds(), now)
                        carry(ui, down, place, lift = { ui.lift(app, now, it) }, move = { ui.drag?.at = it }, drop = ui::drop)
                        return@awaitEachGesture
                    }
                } finally {
                    pressed = false
                    ui.touched = null
                }
                if (!tapped) return@awaitEachGesture
                val twice = now?.let { ui.gesture(app.key, Swipe.Twice) }
                if (twice != null) {
                    // Only icons with a double tap wait for a second one.
                    val second = withTimeoutOrNull(DOUBLE_MS) { awaitFirstDown() }
                    if (second != null) {
                        second.consume()
                        waitForUpOrCancellation()?.consume()
                        return@awaitEachGesture ui.perform(twice, bounds())
                    }
                }
                ui.open(app, bounds())
            }
        }
        .graphicsLayer { scaleX = size.value; scaleY = size.value }
}

/** The icon turns over with the finger. All the way and let go opens it, back again cancels. */
private suspend fun AwaitPointerEventScope.roll(ui: Ui, roll: Roll, down: PointerInputChange) {
    ui.roll = roll
    ui.holding = true
    var ready = false
    val start = viewConfiguration.touchSlop
    val finger = Finger()
    try {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            change.consume()
            finger.add(change)
            if (!change.pressed) {
                // A quick flick counts too. Icons at the edge leave little room for a long swipe.
                val speed = finger.speed()
                if (speed.x * roll.swipe.x + speed.y * roll.swipe.y > 300 * density && roll.amount.value > 0.2f) ready = true
                break
            }
            val moved = change.position - down.position
            val along = moved.x * roll.swipe.x + moved.y * roll.swipe.y - start
            ui.follow(roll.amount, (along / (ROLL_DP * density)).coerceIn(0f, 1f))
            if (roll.ready != ready) { ready = roll.ready; if (ready) ui.buzz() }
        }
    } finally {
        ui.holding = false
        ui.release(roll, ready)
    }
}

/** Hold a widget to edit it, keep holding and move to drag. The widget still gets its own taps. */
@Composable
fun Modifier.widgetTouch(ui: Ui, item: Item): Modifier {
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val now by rememberUpdatedState(item)
    var held by remember { mutableStateOf(false) }
    // It sinks slowly while it is held, which says that something is about to happen.
    val sink = remember { Animatable(1f) }
    LaunchedEffect(held) {
        if (held) { delay(80); sink.animateTo(0.95f, tween(360, easing = FastOutSlowInEasing)) } else sink.animateTo(1f, Motion.pop())
    }
    return onPlaced { place[0] = it }.pointerInput(ui, item.id) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (ui.edit) return@awaitEachGesture
            held = true
            val early = try {
                withTimeoutOrNull(WIDGET_HOLD_MS) {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed || change.isConsumed) break
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    }
                }
            } finally { held = false }
            if (early != null) return@awaitEachGesture
            ui.hold(now)
            carry(ui, down, place, PointerEventPass.Initial, { ui.lift(now, it) }, { at -> ui.drag?.let { it.at = at + it.grab } }, ui::drop)
        }
    }.graphicsLayer { scaleX = sink.value; scaleY = sink.value }
}

/** In edit mode: tap to pick, move to drag at once. */
@Composable
fun Modifier.editTouch(ui: Ui, item: Item, app: App?): Modifier {
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val now by rememberUpdatedState(item)
    return onPlaced { place[0] = it }
        .semantics { contentDescription = ui.titleOf(item); onClick { ui.selected = item.id; true } }
        .pointerInput(ui, item.id, app) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val moved = carry(
                    ui, down, place,
                    lift = { if (app != null) ui.lift(app, now, it) else ui.lift(now, it) },
                    move = { at -> ui.drag?.let { it.at = at + it.grab } },
                    drop = ui::drop,
                )
                if (!moved) { ui.buzz(); ui.selected = if (ui.selected == now.id) 0 else now.id }
            }
        }
}

/** Pulls a part of Focus to another place in it, or out of it. [index] tells where it is over the others. */
@Composable
fun Modifier.partTouch(ui: Ui, item: Item, part: Part, bounds: () -> Rect, index: (Float) -> Int): Modifier {
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val now by rememberUpdatedState(item)
    return onPlaced { place[0] = it }.pointerInput(ui, item.id, part) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            carry(
                ui, down, place,
                lift = { ui.buzz(); ui.partDrag = PartDrag(now, part, it, bounds()) },
                move = { ui.partDrag?.at = it },
                drop = { ui.partDrag?.let { ui.dropPart(index(it.at.y)) } },
            )
            ui.partDrag = null
        }
    }
}

/** The corner that changes a widget's size. */
@Composable
fun Modifier.sizeTouch(ui: Ui, item: Item): Modifier {
    val now by rememberUpdatedState(item)
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onPlaced { place[0] = it }.pointerInput(ui, item.id) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val from = place[0]?.localToRoot(down.position) ?: return@awaitEachGesture
            val size = ui.grid.size(now)
            carry(
                ui, down, place,
                lift = { ui.sizing = Sizing(now, size.width, size.height) },
                move = { at ->
                    val by = (at - from) / ui.grid.scale(ui.zoom.value)
                    ui.sizing?.let {
                        val least = ui.grid.size(1, 1)
                        val most = if (calm.store.snap) ui.grid.size(COLUMNS - now.col, ROWS - now.row)
                        else ui.grid.spot(now).let { at -> Size(ui.grid.width - ui.grid.rim - at.x, ui.grid.foot - at.y) }
                        it.wide = (size.width + by.x).coerceIn(least.width, maxOf(least.width, most.width))
                        it.tall = (size.height + by.y).coerceIn(least.height, maxOf(least.height, most.height))
                    }
                },
                drop = ui::resize,
            )
            ui.sizing = null
        }
    }
}
