package dev.sharknado55.serenitylauncher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.sharknado55.serenitykit.*
import kotlin.math.abs
import kotlin.math.roundToInt

private val BAR = 62.dp

@Composable
fun DrawerScreen(ui: Ui) {
    val apps = calm.apps
    val groups = remember(apps) {
        CATEGORIES.map { name -> name to apps.filter { it.category == name } }.filter { it.second.isNotEmpty() }
    }
    ui.tabs = groups.size.coerceAtLeast(1)
    LaunchedEffect(ui.tabs) { if (ui.tab.targetValue > ui.tabs - 1) ui.follow(ui.tab, ui.tabs - 1f) }
    val bottom = WindowInsets.navigationBars
    val density = LocalDensity.current

    CompositionLocalProvider(
        LocalMoves provides { ui.drawer.value; ui.tab.value },
        LocalOverscrollFactory provides null,
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val open = ui.drawer.value
                // Kept composed so it opens at once. When closed it waits well off the screen.
                translationY = if (open <= 0.001f) size.height * 2 else (1f - open) * size.height * DRAWER_TRAVEL
                // Home is nearly gone by then, so the two never lie on top of each other.
                alpha = ((open - 0.25f) * 2f).coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        ) {
            val seek = animateFloatAsState(if (ui.search) 1f else 0f, Motion.fine(Motion.rise()), label = "search")
            val browse by remember { derivedStateOf { !ui.search && seek.value < 0.6f } }
            Box(Modifier.fillMaxSize().graphicsLayer {
                val v = seek.value.coerceIn(0f, 1f)
                alpha = (1f - v * 2f).coerceAtLeast(0f)
                scaleX = 1f - 0.05f * v
                scaleY = scaleX
                // Out of reach too, or taps would land on icons hidden behind the search.
                translationY = if (browse || v < 0.5f) 0f else size.height * 2
            }) {
                groups.forEachIndexed { index, (name, list) ->
                    key(name) {
                        val near by remember { derivedStateOf { abs(ui.tab.value - index) < 1f } }
                        val state = rememberLazyGridState()
                        DisposableEffect(index) { ui.lists[index] = state; onDispose { ui.lists.remove(index) } }
                        LaunchedEffect(near, ui.drawer.targetValue == 0f) { if (ui.drawer.targetValue == 0f || !near) state.scrollToItem(0) }
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            translationX = (index - ui.tab.value) * size.width
                            alpha = if (near) 1f else 0f
                        }) {
                            // Tabs out of view must not redraw their glass on every frame.
                            val old = LocalMoves.current
                            CompositionLocalProvider(LocalMoves provides { if (near) old() }) {
                                Category(ui, name, list, state, bottom.getBottom(density)) { (index - ui.tab.value) * 110f }
                            }
                        }
                    }
                }
                // They only match the background once that is fully there. Before, they would show as grey bands.
                val late = Modifier.graphicsLayer { alpha = frosted(ui.drawer.value) }
                Fade(0.34f, late.fillMaxWidth().height(with(density) { ui.grid.top.toDp() } + 28.dp), top = true)
                // Apps melt into the background before they reach the bar.
                Fade(0.34f, late.align(Alignment.BottomCenter).fillMaxWidth().height(with(density) { bottom.getBottom(density).toDp() } + BAR + 44.dp))
                Bar(ui, groups.map { it.first }, Modifier.align(Alignment.BottomCenter))
            }
            Presence(if (ui.search) Unit else null, Motion.rise()) { _, amount -> Search(ui, amount) }
        }
    }
}

@Composable
private fun Category(
    ui: Ui,
    name: String,
    apps: List<App>,
    state: androidx.compose.foundation.lazy.grid.LazyGridState,
    navigation: Int,
    drift: () -> Float,
) {
    val density = LocalDensity.current
    val icon = with(density) { ui.grid.iconPx.toDp() }
    val edge = with(density) { ui.grid.edge.toDp() }.coerceAtLeast(0.dp)
    val names = calm.store.drawerLabels
    val foot = with(density) { navigation.toDp() } + BAR + 36.dp
    val row = icon + if (names) 26.dp + 24.dp * (calm.store.down / 100f) else 24.dp * (calm.store.down / 100f)
    // Few apps sit low, near the thumb. Many start at the reference height and scroll.
    val rows = (apps.size + COLUMNS - 1) / COLUMNS
    val screen = with(density) { ui.grid.height.toDp() }
    val head = (screen - foot - row * rows).coerceAtLeast(300.dp)
    val old = LocalMoves.current
    CompositionLocalProvider(
        LocalMoves provides { old(); state.firstVisibleItemIndex; state.firstVisibleItemScrollOffset },
    ) { LazyVerticalGrid(
        GridCells.Fixed(COLUMNS),
        Modifier.fillMaxSize(),
        state,
        PaddingValues(start = edge, end = edge, bottom = foot),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, contentType = "title") {
            Box(Modifier.height(head).fillMaxWidth().padding(start = (28.dp - edge).coerceAtLeast(0.dp), bottom = 26.dp), Alignment.BottomStart) {
                Words(name, Type.title, Modifier.graphicsLayer { translationX = drift().dp.toPx() }, lines = 1)
            }
        }
        items(apps, key = { it.key }, contentType = { "app" }) { app ->
            Column(Modifier.height(row), horizontalAlignment = Alignment.CenterHorizontally) {
                val hidden by remember(app.key) { derivedStateOf { ui.menu?.let { !it.onHome && it.app.key == app.key } == true } }
                Tile(app, icon, Modifier.appTouch(ui, app, null).graphicsLayer { alpha = if (hidden) 0f else 1f })
                if (names) Words(app.label, Type.label, Modifier.padding(horizontal = 4.dp).padding(top = 8.dp), align = TextAlign.Center, lines = 1)
            }
        }
    } }
}

@Composable
private fun Bar(ui: Ui, names: List<String>, modifier: Modifier) {
    val accent = calm.wallpaper.accent
    val now by remember { derivedStateOf { ui.tab.value.roundToInt() } }
    val place = remember { Anchor() }
    val moves = LocalMoves.current
    // Once the drawer is up, the search button drips off the end of the bar.
    val open by remember { derivedStateOf { ui.drawer.targetValue >= 1f && !ui.search } }
    val split = rememberSplit(open)
    val whole = remember { Anchor() }
    Row(modifier.navigationBarsPadding().padding(16.dp).height(BAR).onPlaced { whole.at = it }.drawBehind {
        moves()
        val at = whole.at?.takeIf { it.isAttached }?.positionInRoot() ?: return@drawBehind
        translate(-at.x, -at.y) { dripping(Rect(at, size), split.value, whole.paint) }
    }, Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.weight(1f).onPlaced { place.at = it }.drawBehind {
                if (names.isEmpty()) return@drawBehind
                moves()
                val slot = size.width / names.size
                // Runs from one category to the next under the finger.
                val (back, front) = flow(ui.tab.value)
                val half = 23.dp.toPx()
                val area = drop(slot * (back + 0.5f) - half, slot * (front + 0.5f) + half, size.height / 2, 2 * half, 2 * half)
                val white = Color.White.copy(alpha = 0.16f)
                if (!lens(place, area, white)) drawRoundRect(white, area.topLeft, area.size, androidx.compose.ui.geometry.CornerRadius(area.height / 2))
                val line = 17.dp.toPx()
                val thick = 4.dp.toPx()
                along(accent, slot * (back + 0.5f), slot * (front + 0.5f), line, thick)
            },
        ) {
            names.forEachIndexed { index, name ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().tap(label = name) { ui.buzz(); ui.go(ui.tab, index.toFloat()) }
                        .graphicsLayer { alpha = if (index == now) 1f else 0.7f },
                    Alignment.Center,
                ) { SignIcon(Sign.category(name), 28.dp) }
            }
        }
        Box(Modifier.dripped(split).tap(label = "Search") { ui.search = true }.size(BAR), Alignment.Center) { SignIcon(Sign.Search, BAR * 0.42f) }
    }
}

@Composable
private fun Search(ui: Ui, amount: () -> Float) {
    var typed by remember { mutableStateOf("") }
    val hits = remember(typed, calm.apps) { search(calm.apps, typed, calm.store::launches) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val bounds = remember { HashMap<String, Rect>() }
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val old = LocalMoves.current
    fun open(app: App) {
        keyboard?.hide()
        ui.open(app, bounds[app.key] ?: Rect.Zero)
    }
    LaunchedEffect(ui.search) { if (ui.search) { focus.requestFocus(); keyboard?.show() } else keyboard?.hide() }

    CompositionLocalProvider(LocalMoves provides { old(); ime.getBottom(density); amount() }) {
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().imePadding().padding(16.dp),
            Arrangement.Bottom,
        ) {
            if (hits.isEmpty()) Words(
                "No app by that name. Check the spelling, or look in Tools.", Type.large,
                Modifier.padding(12.dp, 0.dp, 12.dp, 20.dp), Ink.soft,
            )
            // The best match is the biggest and closest to the thumb.
            for ((index, app) in hits.withIndex().reversed()) key(app.key) {
                val best = index == 0
                Row(
                    Modifier.fillMaxWidth().graphicsLayer {
                        // The best one comes first, the others follow it up.
                        val v = ((amount() * (1f + index * 0.12f)) - index * 0.12f).coerceAtLeast(0f)
                        translationY = (1f - v) * (30 + index * 14).dp.toPx()
                        alpha = v.coerceIn(0f, 1f)
                    }.tap { open(app) }.heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = if (best) 14.dp else 4.dp),
                    Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
                ) {
                    val size = if (best) calm.store.iconSize.dp else 48.dp
                    Tile(
                        app, size, Modifier.onGloballyPositioned { bounds[app.key] = it.boundsInRoot() },
                        calm.store.radius.dp * (size / calm.store.iconSize.dp),
                    )
                    if (best) SignIcon(Sign.Enter, 24.dp, color = Ink.bright(calm.wallpaper.accent))
                    Words(app.label, if (best) Type.head else Type.large, lines = 1)
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                // The bar flows out of the button that opened it.
                Box(Modifier.weight(1f), Alignment.CenterEnd) {
                    Field(
                        typed, "Search apps",
                        Modifier.layout { measurable, limits ->
                            val wide = (limits.maxWidth * (0.2f + 0.8f * amount())).roundToInt().coerceIn(0, limits.maxWidth)
                            val bar = measurable.measure(limits.copy(minWidth = wide, maxWidth = wide))
                            layout(bar.width, bar.height) { bar.placeWithLayer(0, 0) { alpha = (amount() * 3f).coerceIn(0f, 1f) } }
                        }.focusRequester(focus),
                        ImeAction.Go, onDone = { hits.firstOrNull()?.let(::open) },
                    ) { typed = it }
                }
                RoundButton(Sign.Close, "Close search", BAR) { ui.search = false }
            }
        }
    }
}
