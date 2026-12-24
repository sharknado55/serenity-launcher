package dev.sharknado55.serenitylauncher

import android.app.SearchManager
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.Paint
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** How much of the screen's height the finger covers to pull the search down. */
const val SEARCH_TRAVEL = 0.16f
private val BAR = 62.dp

/** Where else to look. Serenity doesn't look anything up itself: the words are handed to that app, or to the browser without it. */
enum class Place(val title: String, val pkg: String, private val web: String) {
    Google("Google", "com.google.android.googlequicksearchbox", "https://www.google.com/search?q="),
    YouTube("YouTube", "com.google.android.youtube", "https://www.youtube.com/results?search_query="),
    Play("Play Store", "com.android.vending", "https://play.google.com/store/search?c=apps&q="),
    Maps("Maps", "com.google.android.apps.maps", "https://www.google.com/maps/search/?api=1&query="),
    Spotify("Spotify", "com.spotify.music", "https://open.spotify.com/search/"),
    Reddit("Reddit", "com.reddit.frontpage", "https://www.reddit.com/search/?q="),
    Wikipedia("Wikipedia", "org.wikipedia", "https://LANGUAGE.wikipedia.org/w/index.php?search="),
    DuckDuckGo("DuckDuckGo", "com.duckduckgo.mobile.android", "https://duckduckgo.com/?q=");

    /** Null when the app has no way in of its own. */
    fun inApp(typed: String): Intent? = when (this) {
        Google -> Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, typed)
        YouTube -> Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, typed)
        Play -> Intent(Intent.ACTION_VIEW, Uri.parse("market://search?c=apps&q=${Uri.encode(typed)}"))
        Maps -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(typed)}"))
        Spotify -> Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:${Uri.encode(typed)}"))
        else -> null
    }?.setPackage(pkg)

    fun online(typed: String) = Intent(Intent.ACTION_VIEW, Uri.parse(web.replace("LANGUAGE", Locale.getDefault().language) + Uri.encode(typed)))
}

/** The apps opened most from here, then those on home. */
private fun favourites(count: Int): List<App> {
    val home = calm.store.items.orEmpty().filter { it.kind == Kind.APP }.map { it.ref }.toSet()
    return calm.apps.sortedWith(compareBy({ -calm.store.launches(it.key) }, { it.key !in home })).take(count)
}

/** Pulled down from home: a search bar, the apps used most, and whatever matches what is typed. */
@Composable
fun SearchScreen(ui: Ui) {
    val shown by remember { derivedStateOf { ui.pull.value > 0f } }
    if (shown) SearchPage(ui)
}

@Composable
private fun SearchPage(ui: Ui) {
    val store = calm.store
    var typed by remember { mutableStateOf("") }
    val words = typed.trim()
    val apps = remember(words, calm.apps) {
        if (words.isEmpty()) favourites(store.searchApps) else search(calm.apps, words, store::launches, COLUMNS)
    }
    val all by produceState(emptyList<ShortcutInfo>(), store.searchShortcuts) {
        value = if (store.searchShortcuts) withContext(Dispatchers.IO) { ui.shortcuts() } else emptyList()
    }
    val shortcuts = remember(words, all, calm.apps) {
        if (words.isEmpty()) emptyList() else all.mapNotNull { one ->
            val app = calm.apps.firstOrNull { it.pkg == one.`package` } ?: return@mapNotNull null
            val name = (one.shortLabel ?: one.longLabel ?: return@mapNotNull null).toString().replace('\n', ' ')
            Triple(app, one, name).takeIf { words.split(' ').all { "${app.label} $name".contains(it, ignoreCase = true) } }
        }.take(4)
    }
    val places = store.places
    val focus = remember { FocusRequester() }
    val focused = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scroll = ui.found
    val bounds = remember { HashMap<Any, Rect>() }
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val open by remember { derivedStateOf { ui.pull.targetValue >= 1f } }
    val covered = ui.menu != null || ui.pause != null || ui.ask != null || ui.settings != null

    LaunchedEffect(open, covered) {
        if (open && !covered) { focus.requestFocus(); keyboard?.show() } else keyboard?.hide()
    }
    // Reading further down needs the room more than the keyboard does.
    LaunchedEffect(scroll.isScrollInProgress) { if (scroll.isScrollInProgress) keyboard?.hide() }
    LaunchedEffect(words) { scroll.scrollTo(0) }
    DisposableEffect(Unit) { onDispose { focused.clearFocus(); keyboard?.hide() } }

    fun go() {
        val best = apps.firstOrNull()
        when {
            words.isEmpty() -> Unit
            best != null -> ui.open(best, bounds[best.key] ?: Rect.Zero)
            places.isNotEmpty() -> ui.look(places.first(), words, bounds[places.first()] ?: Rect.Zero)
        }
    }

    CompositionLocalProvider(
        LocalMoves provides { ui.pull.value; scroll.value; ime.getBottom(density) },
        LocalOverscrollFactory provides null,
    ) {
        Box(Modifier.fillMaxSize().blocks { ui.go(ui.pull, 0f) }) {
            val top = with(density) { ui.grid.top.toDp() } + 8.dp
            Column(
                Modifier.fillMaxSize().graphicsLayer {
                    // Home is nearly gone by the time these come in.
                    translationY = (ui.pull.value - 1f) * 40.dp.toPx()
                    alpha = ((ui.pull.value - 0.4f) / 0.6f).coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }.imePadding().verticalScroll(scroll).navigationBarsPadding()
                    .padding(top = top + BAR + 28.dp, bottom = 16.dp),
            ) {
                Apps(ui, apps, words.isNotEmpty(), bounds)
                if (words.isNotEmpty()) Column(Modifier.padding(horizontal = 16.dp)) {
                    if (apps.isEmpty()) Words("No app by that name", Type.body, Modifier.padding(12.dp, 0.dp, 12.dp, 4.dp), Ink.soft)
                    if (shortcuts.isNotEmpty()) {
                        Section("Shortcuts")
                        Group {
                            for ((app, one, name) in shortcuts) key(one.`package`, one.id) {
                                Hit({ ShortcutTile(ui, app, one, it) }, name, app.label) { ui.open(app, one, it) }
                            }
                        }
                    }
                    if (places.isNotEmpty()) {
                        Section("Search on")
                        Group {
                            for (place in places) key(place) {
                                val app = calm.apps.firstOrNull { it.pkg == place.pkg }
                                Hit({ look ->
                                    Box(look.onGloballyPositioned { bounds[place] = it.boundsInRoot() }) {
                                        if (app != null) Tile(app, 40.dp, radius = 14.dp)
                                        else Box(Modifier.size(40.dp).glass(14.dp), Alignment.Center) { SignIcon(Sign.Search, 20.dp) }
                                    }
                                }, place.title, "", first = apps.isEmpty() && place == places.first()) { ui.look(place, words, it) }
                            }
                        }
                    }
                }
            }
            Fade(0.34f, Modifier.fillMaxWidth().height(top + BAR + 28.dp).graphicsLayer { alpha = frosted(ui.pull.value) }, top = true)
            SearchBar(ui, top, open, typed, Modifier.focusRequester(focus), ::go) { typed = it }
        }
    }
}

/** The bar leads, straight from behind the top edge. Once it is down the settings button drips off its end. */
@Composable
private fun SearchBar(ui: Ui, top: Dp, open: Boolean, typed: String, field: Modifier, onGo: () -> Unit, onChange: (String) -> Unit) {
    val split = animateFloatAsState(if (open) 1f else 0f, if (open) spring(0.6f, 170f, 0.001f) else spring(1f, 700f, 0.001f), label = "split")
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    fun up(density: Density) = with(density) { (ui.pull.value - 1f) * (top + BAR).toPx() }
    Box(Modifier.fillMaxWidth().height(top + BAR + 24.dp).drawBehind {
        val r = BAR.toPx() / 2
        val middle = top.toPx() + r + up(this)
        val end = size.width - 16.dp.toPx() - 2 * r - 12.dp.toPx()
        val bar = Rect(16.dp.toPx(), middle - r, end, middle + r)
        val from = Offset(end - r, middle)
        val button = Offset(from.x + (size.width - 16.dp.toPx() - r - from.x) * split.value, middle)
        val round = r * (0.8f + 0.2f * split.value)
        pour(round(bar, r).with(round(Rect(button, round), round)).with(neck(from, r, button, round, 9.dp.toPx())), paint, listOf(Blob(bar, r), Blob(Rect(button, round), round)))
    }) {
        Row(
            Modifier.fillMaxWidth().offset { IntOffset(0, up(this).roundToInt()) }.padding(16.dp, top, 16.dp, 0.dp).height(BAR),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Field(typed, "Search", field.weight(1f), ImeAction.Go, Modifier, onGo, onChange)
                Presence(if (typed.isEmpty()) null else Unit, Motion.pop()) { _, amount ->
                    Box(
                        Modifier.padding(end = 6.dp).graphicsLayer { scaleX = amount(); scaleY = scaleX; alpha = amount().coerceIn(0f, 1f) }
                            .tap(label = "Clear") { onChange("") }.size(48.dp),
                        Alignment.Center,
                    ) { SignIcon(Sign.Close, 17.dp, color = Ink.soft) }
                }
            }
            Box(
                Modifier.graphicsLayer {
                    translationX = (split.value - 1f) * (12.dp.toPx() + size.width)
                    alpha = ((split.value - 0.5f) * 2.4f).coerceIn(0f, 1f)
                }.tap(label = "Search settings") { ui.settings = "Search" }.size(BAR),
                Alignment.Center,
            ) { SignIcon(Sign.Settings, 25.dp) }
        }
    }
}

/** A shortcut with the picture its app gave it. */
@Composable
private fun ShortcutTile(ui: Ui, app: App, shortcut: ShortcutInfo, modifier: Modifier) {
    val picture by produceState<ImageBitmap?>(null, shortcut) { value = withContext(Dispatchers.IO) { ui.picture(shortcut) } }
    val shown = picture ?: return Tile(app, 40.dp, modifier, radius = 14.dp)
    Image(shown, null, modifier.size(40.dp).clip(RoundedCornerShape(14.dp)))
}

/** Icons in the same columns as on home. The first one is what the keyboard's button opens, so it gets the arrow. */
@Composable
private fun Apps(ui: Ui, apps: List<App>, typed: Boolean, bounds: HashMap<Any, Rect>) {
    val density = LocalDensity.current
    val icon = with(density) { ui.grid.iconPx.toDp() }
    val edge = with(density) { ui.grid.edge.toDp() }.coerceAtLeast(0.dp)
    for (row in apps.chunked(COLUMNS)) Row(Modifier.fillMaxWidth().padding(horizontal = edge).padding(bottom = 18.dp)) {
        for (app in row) key(app.key) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val hidden by remember(app.key) { derivedStateOf { ui.menu?.let { !it.onHome && it.app.key == app.key } == true } }
                Tile(
                    app, icon,
                    Modifier.onGloballyPositioned { bounds[app.key] = it.boundsInRoot() }.appTouch(ui, app, null)
                        .graphicsLayer { alpha = if (hidden) 0f else 1f },
                )
                val first = typed && app == apps.first()
                Row(Modifier.padding(horizontal = 4.dp).padding(top = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    if (first) SignIcon(Sign.Enter, 16.dp, color = Ink.bright(calm.wallpaper.accent))
                    Words(app.label, Type.label, Modifier.weight(1f, fill = false), if (typed && !first) Ink.soft else Color.White, TextAlign.Center, 1)
                }
            }
        }
        repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun Hit(icon: @Composable (Modifier) -> Unit, title: String, detail: String, first: Boolean = false, onTap: (Rect) -> Unit) {
    val at = remember { arrayOf(Rect.Zero) }
    Row(
        Modifier.fillMaxWidth().tap { onTap(at[0]) }.heightIn(min = 58.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        icon(Modifier.onGloballyPositioned { at[0] = it.boundsInRoot() })
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (first) SignIcon(Sign.Enter, 18.dp, color = Ink.bright(calm.wallpaper.accent))
                Words(title, Type.body, lines = 1)
            }
            if (detail.isNotEmpty()) Words(detail, Type.small, color = Ink.soft, lines = 1)
        }
        SignIcon(Sign.Next, 16.dp, color = if (first) Ink.bright(calm.wallpaper.accent) else Ink.soft)
    }
}
