package dev.sharknado55.serenitylauncher

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.animateIntSizeAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import kotlin.math.abs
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
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun HomeScreen(ui: Ui) {
    val store = calm.store
    val saved = store.items.orEmpty()
    // Something from the drawer has no place on home yet, but is already in the hand.
    val moving = ui.drag?.item
    val items = if (moving != null && !moving.icon && saved.none { it.id == moving.id }) saved + moving else saved
    // While something is being moved there is always one empty page to drop it on.
    val spare = (ui.drag != null || ui.partDrag != null) && saved.any { it.page == store.pages - 1 }
    ui.pages = store.pages + if (spare) 1 else 0
    LaunchedEffect(ui.pages) { if (ui.page.targetValue > ui.pages - 1) ui.turn(ui.pages - 1) }

    val page = rememberGraphicsLayer()
    CompositionLocalProvider(LocalMoves provides { ui.page.value; ui.drawer.value; ui.pull.value; ui.arrive.value; ui.zoom.value }) {
        Box(
            Modifier.fillMaxSize()
                .pointerInput(ui) {
                    detectTapGestures(onLongPress = { at ->
                        // A hold on something is about that thing. Android's own hold time can be shorter than a widget's.
                        if (!ui.edit && !ui.covered(at)) { ui.buzz(strong = true); ui.customise = true }
                    }, onTap = { if (ui.selected != 0) ui.selected = 0 else ui.edit = false })
                }
                .graphicsLayer {
                    val pull = ui.pull.value.coerceIn(0f, 1f)
                    val open = maxOf(ui.drawer.value.coerceIn(0f, 1f), pull)
                    val arrive = ui.arrive.value
                    val size = (1f - open * 0.07f) * (0.93f + 0.07f * arrive)
                    scaleX = size
                    scaleY = size
                    translationY = (if (pull > 0f) pull else -open) * 70.dp.toPx()
                    alpha = ((1f - open * 1.7f) * (0.3f + 0.7f * arrive)).coerceIn(0f, 1f)
                },
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = ui.grid.scale(ui.zoom.value)
                    scaleY = scaleX
                    transformOrigin = TransformOrigin(0.5f, 0.3f)
                }.drawWithContent {
                    // Drawn into a picture as well while a setup is being saved.
                    if (ui.posing) { page.record { this@drawWithContent.drawContent() }; ui.posed = page }
                    drawContent()
                }.editGuides(ui),
            ) {
                for (item in items) key(item.id) {
                    val app = if (item.kind == Kind.APP) calm.app(item.ref) else null
                    if (item.kind != Kind.APP || app != null) HomeItem(ui, item, app)
                }
            }
            if (ui.pages > 1) Dots(ui)
        }
    }
}

/** The page outlines, free cells and landing place shown while editing. */
@Composable
private fun Modifier.editGuides(ui: Ui): Modifier {
    val accent = calm.wallpaper.accent
    val round = calm.store.radius.dp
    return drawBehind {
        val shown = ui.zoom.value.coerceIn(0f, 1f)
        if (shown == 0f) return@drawBehind
        val grid = ui.grid
        val inset = 6.dp.toPx()
        val items = calm.store.items.orEmpty()
        val aim = ui.aim()
        for (page in 0 until ui.pages) {
            val x = ui.off(page) * size.width
            if (abs(x) > size.width * 1.2f) continue
            val corner = Offset(x + inset, grid.top)
            val area = Size(size.width - 2 * inset, size.height - grid.top)
            drawRoundRect(Color.White, corner, area, CornerRadius(44.dp.toPx()), alpha = 0.07f * shown)
            drawRoundRect(Color.White, corner, area, CornerRadius(44.dp.toPx()), Stroke(1.5f.dp.toPx()), alpha = 0.22f * shown)
            if (calm.store.snap) for (row in 0 until ROWS) for (col in 0 until COLUMNS) {
                val cell = Item(0, "", "", page, col, row)
                if (items.none { it.covers(cell) }) drawCircle(Color.White, 2.5f.dp.toPx(), grid.tile(col, row) + Offset(grid.iconPx / 2 + x, grid.iconPx / 2), 0.35f * shown)
            }
            if (page == ui.here) merging(ui, x)
            // Without a grid a thing lands exactly where it is held, so only something it would go into is marked.
            if (aim != null && aim.page == page && (calm.store.snap || ui.sizing == null && aim.id != ui.drag?.item?.id)) {
                // A bigger ring means the app goes into what it is held over, instead of taking its place.
                val around = grid.rect(aim).inflate(if (ui.joining) 11.dp.toPx() else 4.dp.toPx()).translate(x, 0f)
                val bend = CornerRadius((if (aim.icon) round else WIDGET).toPx() + 4.dp.toPx())
                drawRoundRect(accent, around.topLeft, around.size, bend, alpha = 0.28f)
                drawRoundRect(accent, around.topLeft, around.size, bend, Stroke(2.dp.toPx()))
            }
        }
    }
}

/** An icon held close to another one runs into it like a drop. Letting go there makes a folder. */
private fun DrawScope.merging(ui: Ui, x: Float) {
    val drag = ui.drag?.takeIf { !it.landing && it.item.kind == Kind.APP } ?: return
    val grid = ui.grid
    val at = grid.onPage(drag.at, ui.zoom.value) + Offset(x, 0f)
    val r = grid.iconPx * 0.54f
    val reach = grid.iconPx * 0.3f
    val other = calm.store.items.orEmpty().filter { it.icon && it.id != drag.item.id && it.page == ui.here && it.apps != listOf(drag.item.ref) }
        .map { grid.rect(it).translate(x, 0f) }.minByOrNull { (it.center - at).getDistance() } ?: return
    val far = (other.center - at).getDistance()
    if (far > 2 * r + reach) return
    val corner = calm.store.radius.dp.toPx() + 4.dp.toPx()
    val shape = round(Rect(other.center, r), corner).with(round(Rect(at, r), corner)).with(neck(other.center, r, at, r, reach))
    val near = ((2 * r + reach - far) / reach).coerceIn(0f, 1f)
    drawPath(shape, Color.White, alpha = 0.3f * near)
    drawPath(shape, Color.White, alpha = 0.5f * near, style = Stroke(1.5f.dp.toPx()))
}

@Composable
private fun HomeItem(ui: Ui, item: Item, app: App?) {
    val store = calm.store
    val grid = ui.grid
    val density = LocalDensity.current
    val spot = grid.spot(item)
    val at by animateIntOffsetAsState(IntOffset(spot.x.roundToInt(), spot.y.roundToInt()), Motion.pop(), label = "cell")
    val full = grid.size(item)
    val size by animateIntSizeAsState(IntSize(full.width.roundToInt(), full.height.roundToInt()), Motion.follow(), label = "size")
    val carried by remember(item.id) { derivedStateOf { ui.drag?.item?.id == item.id } }
    // An icon in the hand or in the open menu is drawn over everything instead.
    val hidden by remember(item.id) { derivedStateOf { app != null && (carried || ui.menu?.item?.id == item.id) } }
    val near by remember(item.id, item.page) { derivedStateOf { carried || abs(ui.off(item.page)) < 1.2f } }
    val picked = ui.edit && ui.selected == item.id
    val radius = if (item.icon) store.radius.dp else WIDGET
    val accent = calm.wallpaper.accent
    fun Modifier.where(layer: Float) = offset { at }.zIndex(layer).graphicsLayer {
        val drag = ui.drag
        if (carried && drag != null && app == null) {
            val center = grid.onPage(drag.at, ui.zoom.value)
            translationX = center.x - this.size.width / 2 - at.x
            translationY = center.y - this.size.height / 2 - at.y
        } else translationX = ui.off(item.page) * grid.width
        alpha = if (hidden || !near) 0f else 1f
    }.size(with(density) { size.width.toDp() }, with(density) { size.height.toDp() })
    val old = LocalMoves.current
    val moves = { if (near) { old(); at; if (carried) ui.drag?.at } }

    Box(Modifier.where(if (carried) 1f else 0f)) {
        CompositionLocalProvider(LocalMoves provides moves) {
            if (app != null) {
                val roll = ui.roll?.takeIf { it.item.id == item.id }
                val icon = with(density) { grid.iconPx.toDp() }
                // The box keeps the finger while what is inside it changes.
                Box(Modifier.appTouch(ui, app, item)) {
                    if (roll != null) RollTile(ui, app, roll, icon, Modifier) else Tile(app, icon)
                }
                if (store.labels) Words(
                    app.label, Type.label.lit(),
                    Modifier.wrapContentWidth(unbounded = true).width(icon + 20.dp).offset(y = icon + 6.dp),
                    align = TextAlign.Center, lines = 1,
                )
            } else if (item.kind == Kind.FOLDER) {
                val icon = with(density) { grid.iconPx.toDp() }
                var bounds by remember { mutableStateOf(Rect.Zero) }
                Box(
                    Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }.widgetTouch(ui, item)
                        .tap(label = "${item.name}, folder") { ui.openFolder(item, bounds) },
                ) { FolderTile(item.apps, icon) }
                if (store.labels) Words(
                    item.name, Type.label.lit(),
                    Modifier.wrapContentWidth(unbounded = true).width(icon + 20.dp).offset(y = icon + 6.dp),
                    align = TextAlign.Center, lines = 1,
                )
            } else Box(Modifier.fillMaxSize().widgetTouch(ui, item).then(if (item.glass) Modifier.glass(WIDGET) else Modifier)) {
                if (item.kind == Kind.OTHER) OtherWidget(ui, item) else CalmWidget(ui, item)
            }
            if (ui.edit) Box(Modifier.fillMaxSize().editTouch(ui, item, app))
        }
    }
    // What is picked can be moved and resized even where something lies over it, so its frame is above everything.
    if (picked) Box(Modifier.where(2f)) {
        CompositionLocalProvider(LocalMoves provides moves) {
            Box(Modifier.fillMaxSize().editTouch(ui, item, app))
            // Only the grips of its parts take a finger. Anywhere else moves the whole widget.
            if (ui.opened(item)) Pieces(ui, item)
        }
        if (!carried) {
            Box(Modifier.fillMaxSize().drawBehind {
                val out = 4.dp.toPx()
                val sizing = ui.sizing
                val area = if (sizing != null) Size(sizing.wide, sizing.tall) else this.size
                drawRoundRect(
                    accent, Offset(-out, -out), Size(area.width + 2 * out, area.height + 2 * out), CornerRadius(radius.toPx() + out), Stroke(3.dp.toPx()),
                )
            })
            if (!item.icon) Box(
                Modifier.align(Alignment.BottomEnd).offset {
                    val sizing = ui.sizing
                    val out = 14.dp.roundToPx()
                    if (sizing == null) IntOffset(out, out) else IntOffset((sizing.wide - size.width).roundToInt() + out, (sizing.tall - size.height).roundToInt() + out)
                }.size(48.dp).sizeTouch(ui, item).drawBehind {
                    drawCircle(accent, 13.dp.toPx())
                    drawCircle(Color.White, 6.dp.toPx())
                },
            )
        }
    }
}

/** An icon turning over to show where a swipe leads. */
@Composable
private fun RollTile(ui: Ui, app: App, roll: Roll, size: Dp, modifier: Modifier) {
    val radius = calm.store.radius.dp
    val from = calm.glyphs[app.key]
    val to = ui.appsOf(roll.act).take(4).mapNotNull { calm.glyphs[it.key] }
    val folder = roll.act.kind == Act.FOLDER
    val accent = calm.wallpaper.accent
    val tones = Tones.now
    Canvas(modifier.size(size).plate(radius).clip(RoundedCornerShape(radius))) {
        val side = this.size.width
        val turn = roll.amount.value
        val way = Offset(roll.swipe.x * side, roll.swipe.y * side)
        if (roll.ready) drawRect(accent, alpha = 0.55f)
        fun glyph(glyph: Glyph, at: Offset, wide: Float) {
            val inner = if (glyph.bare) wide else wide * 0.6f
            val edge = (wide - inner) / 2
            drawImage(
                glyph.image, dstOffset = IntOffset((at.x + edge).roundToInt(), (at.y + edge).roundToInt()),
                dstSize = IntSize(inner.roundToInt(), inner.roundToInt()), colorFilter = if (glyph.bare) tones?.picture else tones?.ink, filterQuality = FilterQuality.Medium,
            )
        }
        from?.let { glyph(it, way * turn, side) }
        val start = way * (turn - 1f)
        if (!folder) to.firstOrNull()?.let { glyph(it, start, side) }
        else to.forEachIndexed { index, small ->
            val half = side * 0.36f
            glyph(small, start + Offset(side * 0.14f + index % 2 * half, side * 0.14f + index / 2 * half), half)
        }
        if (roll.ready) drawRoundRect(Color.White, cornerRadius = CornerRadius(radius.toPx()), style = Stroke(5.dp.toPx()))
    }
}

@Composable
private fun Dots(ui: Ui) {
    // While editing, the bar takes their place.
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - ui.zoom.value * 2).coerceIn(0f, 1f) }.navigationBarsPadding().padding(bottom = 12.dp), Alignment.BottomCenter) {
        // A drop runs from dot to dot with the finger, and takes in the ones it touches.
        Box(Modifier.size(((ui.pages - 1) * 17 + 24).dp, 10.dp).drawBehind {
            val step = 17.dp.toPx()
            val small = 3.5f.dp.toPx()
            val r = 4.dp.toPx()
            val long = 5.dp.toPx()
            val middle = size.height / 2
            fun x(page: Float) = 12.dp.toPx() + page * step
            val last = ui.pages - 1f
            val now = if (ui.loops) ui.page.value.mod(ui.pages.toFloat()) else ui.page.value.coerceIn(0f, last)
            for (page in 0 until ui.pages) drawCircle(Color.White, small, Offset(x(page.toFloat()), middle), 0.38f)
            fun puddle(back: Float, front: Float, part: Float) {
                if (part < 0.05f) return
                val left = x(back) - long * part
                val right = x(front) + long * part
                val high = r * part * (1f - 0.3f * ((front - back) * 1.4f).coerceIn(0f, 1f))
                var shape = round(Rect(left - high, middle - high, right + high, middle + high), high)
                for (page in 0 until ui.pages) {
                    val dot = Offset(x(page.toFloat()), middle)
                    val end = if (dot.x < left) left else if (dot.x > right) right else continue
                    neck(Offset(end, middle), high, dot, small, 3.dp.toPx())?.let { shape = shape.with(it).with(round(Rect(dot, small), small)) }
                }
                drawPath(shape, Color.White)
            }
            // Between the last page and the first it drains away at one end and wells up at the other.
            if (now > last) { puddle(last, last, 1f - (now - last)); puddle(0f, 0f, now - last) }
            else flow(now).let { (back, front) -> puddle(back, front, 1f) }
        })
    }
}

// Over home

/** The name of what a swipe on an icon is about to open. */
@Composable
fun RollName(ui: Ui) {
    val roll = ui.roll ?: return
    Box(
        Modifier.layout { measurable, limits ->
            val pill = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
            val edge = 14.dp.roundToPx()
            val x = (roll.bounds.center.x - pill.width / 2f).roundToInt().coerceIn(edge, limits.maxWidth - pill.width - edge)
            val above = roll.bounds.top.roundToInt() - pill.height - 12.dp.roundToPx()
            val y = if (above > ui.grid.top) above else roll.bounds.bottom.roundToInt() + 12.dp.roundToPx()
            layout(limits.maxWidth, limits.maxHeight) { pill.placeWithLayer(x, y) { alpha = (roll.amount.value * 1.5f).coerceIn(0f, 1f) } }
        }.glass(24.dp, tint = Ink.night.copy(alpha = 0.92f)).padding(18.dp, 10.dp),
    ) { Words(ui.nameOf(roll.act), Type.name, lines = 1) }
}

/** What can be done while editing, in reach of the thumb. */
@Composable
fun EditBar(ui: Ui) = Presence(if (ui.edit) Unit else null, Motion.pop()) { _, amount ->
    val item = calm.store.items.orEmpty().firstOrNull { it.id == ui.selected }
    CompositionLocalProvider(LocalMoves provides { amount() }) {
        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 10.dp), Alignment.BottomCenter) {
            Row(
                Modifier.fillMaxWidth().onPlaced { if (ui.edit) ui.binTop = it.positionInRoot().y }.graphicsLayer { translationY = (1f - amount()) * 140.dp.toPx() },
                Arrangement.spacedBy(10.dp),
            ) {
                if (ui.drag != null || ui.partDrag != null) {
                    val over by remember { derivedStateOf { (ui.drag?.takeIf { !it.landing }?.at ?: ui.partDrag?.at)?.let { it.y >= ui.binTop } == true } }
                    Row(
                        Modifier.weight(1f).background(if (over) Color(0xFFFF3B52) else Color(0xFFA82A3B), RoundedCornerShape(29.dp)).height(58.dp),
                        Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
                    ) {
                        SignIcon(Sign.Remove, 22.dp)
                        Words("Drop here to remove", Type.body, lines = 1)
                    }
                    return@Row
                }
                if (item == null) {
                    BarButton(Sign.Plus, "Add", Modifier.weight(1f)) { ui.sheet = Sheet.Add }
                    BarButton(Sign.Pages, "Pages", Modifier.weight(1f)) { ui.sheet = Sheet.Pages }
                } else {
                    val app = calm.app(item.ref)
                    if (item.kind == Kind.APP) BarButton(Sign.Swipe, "Gestures", Modifier.weight(1.1f)) { app?.let { ui.sheet = Sheet.Gestures(it) } }
                    else if (item.kind == Kind.FOLDER) BarButton(Sign.Folder, "Edit", Modifier.weight(1.1f)) { ui.sheet = Sheet.Folder(item.id) }
                    // What a widget can change drops out of the widget itself, see Bubbles.
                    BarButton(Sign.Remove, "Remove", Modifier.weight(1.1f)) { ui.remove(item) }
                }
                BarButton(null, "Done", Modifier.weight(0.9f)) { ui.edit = false }
            }
        }
    }
}

@Composable
private fun BarButton(sign: Sign?, text: String, modifier: Modifier, onTap: () -> Unit) {
    val accent = calm.wallpaper.accent
    val look = if (sign == null) Modifier.glass(29.dp, tint = accent) else Modifier.glass(29.dp)
    Row(
        modifier.tap(onTap = onTap).then(look).height(58.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (sign != null) SignIcon(sign, 20.dp)
        Words(text, Type.body, color = if (sign == null) Ink.on(accent) else Color.White, lines = 1)
    }
}

/** A short message with a way back, gone after a few seconds. */
@Composable
fun ToastPill(ui: Ui) = Presence(ui.toast, Motion.pop()) { toast, amount ->
    LaunchedEffect(toast) { delay(if (toast.undo != null) 5_000 else 2_500); if (ui.toast === toast) ui.toast = null }
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp, 8.dp), Alignment.TopCenter) {
        Row(
            Modifier.graphicsLayer { val v = amount(); translationY = (v - 1f) * 120.dp.toPx(); alpha = v.coerceIn(0f, 1f) }
                .glass(28.dp, tint = Ink.solid).heightIn(min = 52.dp).padding(horizontal = 22.dp),
            Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
        ) {
            Words(toast.text, Type.body, Modifier.weight(1f, fill = false), lines = 2)
            if (toast.undo != null) Box(Modifier.heightIn(min = 48.dp).tap { toast.undo.invoke(); ui.toast = null }, Alignment.Center) {
                Words("Undo", Type.body.copy(fontWeight = FontWeight(700)), color = calm.wallpaper.accent)
            }
        }
    }
}

@Composable
fun AwayCard(ui: Ui) = Presence(ui.away, Motion.calm()) { away, amount ->
    CompositionLocalProvider(LocalMoves provides { amount() }) {
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp)
                .graphicsLayer {
                    val v = amount()
                    translationY = -(1f - v) * size.height * 1.3f
                    alpha = v.coerceIn(0f, 1f)
                }
                .blocks().glass(36.dp).padding(24.dp),
        ) {
            Words("${away.minutes} minutes on ${away.label}", Type.head)
            if (away.reason.isNotEmpty()) Words("You said: ${away.reason}", Type.body, Modifier.padding(top = 12.dp), Ink.soft)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val job = away.reason.isNotEmpty() && away.reason != BORED
                Pill(if (job) "Done that" else "Got it", Modifier.weight(1f), strong = true) { ui.away = null }
                if (job) Pill("Still to do", Modifier.weight(1f)) {
                    ui.addTask(away.reason, first = false)
                    ui.away = null
                }
            }
        }
    }
}
