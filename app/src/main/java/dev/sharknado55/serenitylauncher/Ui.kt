package dev.sharknado55.serenitylauncher

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Process
import android.provider.AlarmClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** [folder] is the folder on home that the app was held in. */
class MenuFor(val app: App, val bounds: Rect, val item: Item?, val shortcuts: List<ShortcutInfo>, val folder: Item? = null) {
    val onHome get() = item != null
}
/** [id] is the folder on home, or 0 for one that an icon's gesture opened. */
class FolderFor(val apps: List<App>, val bounds: Rect, val id: Int = 0)
class Toast(val text: String, val undo: (() -> Unit)?)
class PauseFor(val app: App, val bounds: Rect, val open: (Rect) -> Unit)
class AwayFrom(val label: String, val minutes: Int, val reason: String)
class Ask(val title: String, val text: String, val yes: String, val onNo: () -> Unit = {}, val more: (@Composable () -> Unit)? = null, val onYes: () -> Unit)

/** Everything under something that opened. It stays in place, but out of focus. */
class Under {
    /** A small blurred picture of it. Null until it is ready. */
    var picture by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    /** While true, it is also drawn into [layer], at a [BEHIND]th of its size. */
    var looking by mutableStateOf(false)
    var layer: androidx.compose.ui.graphics.layer.GraphicsLayer? = null
    /** How far the sharp page has given way to [picture], where nothing covers it. */
    var faded by mutableStateOf<() -> Float>({ 0f })
    /** Android blurs the wallpaper for this one. */
    var wallpaper = false

    /** Takes a new [picture]. */
    suspend fun look() {
        layer = null
        looking = true
        val seen = try {
            // One frame takes the held icon out of the picture and one draws it.
            repeat(2) { androidx.compose.runtime.withFrameNanos {} }
            runCatching { layer?.toImageBitmap()?.asAndroidBitmap()?.copy(android.graphics.Bitmap.Config.ARGB_8888, false) }.getOrNull()
        } finally {
            looking = false
        }
        if (seen != null) picture = blurred(seen, 2).asImageBitmap()
    }
}

/** Something being moved. [at] is its middle on screen; [grab] is how far that is from the finger; [from] is the folder it leaves. */
class Drag(val item: Item, val app: App?, at: Offset, val grab: Offset, val from: Item? = null) {
    var at by mutableStateOf(at)
    var landing by mutableStateOf(false)
}

/** One part of a Focus widget being pulled out of it. */
class PartDrag(val item: Item, val part: Part, at: Offset, val bounds: Rect) {
    var at by mutableStateOf(at)
    val inside get() = bounds.contains(at)
}

/** A widget's corner being pulled. Pixels on the page. */
class Sizing(val item: Item, wide: Float, tall: Float) {
    var wide by mutableFloatStateOf(wide)
    var tall by mutableFloatStateOf(tall)
}

/** An icon rolling over to show what its gesture opens. */
class Roll(val item: Item, val act: Act, val swipe: Swipe, val bounds: Rect) {
    val amount = Animatable(0f)
    val ready by derivedStateOf { amount.value >= 0.999f }
}

/** The screens for changing home. [sub] is the page opened from it. */
sealed interface Sheet {
    data object Pages : Sheet
    data object Add : Sheet
    data object Wallpaper : Sheet
    data class Gestures(val app: App) : Sheet
    data class Note(val id: Int) : Sheet
    /** What one of the Serene widgets can change. */
    data class Widget(val id: Int) : Sheet
    /** The whole forecast, from that widget. */
    data class Sky(val id: Int) : Sheet
    /** Every task, the thoughts to sort out and what was finished today. */
    data object Tasks : Sheet
    /** What is in a folder and its name. 0 is a new one, which gets its number with its first app. */
    class Folder(id: Int, var name: String = "Folder") : Sheet { var id by mutableIntStateOf(id) }
}

/** How much smaller the picture of an [Under] is than the screen. */
const val BEHIND = 6

/** What is open and where everything is. One per activity. */
class Ui(val activity: Activity, private val scope: CoroutineScope) {
    private val store = calm.store
    private val launcher = activity.getSystemService(LauncherApps::class.java)

    val page = Animatable(store.homePage.toFloat())
    /** 0 closed, 1 open. */
    val drawer = Animatable(0f)
    val tab = Animatable(0f)
    /** The search that is pulled down from the top. 0 closed, 1 open. */
    val pull = Animatable(0f)
    /** What the search found. A swipe up closes the search only from the end of it. */
    val found = androidx.compose.foundation.ScrollState(0)
    /** 0 right after coming back from an app, then 1. */
    val arrive = Animatable(1f)

    /** Hooked up by the drawer, so a pull down closes it only from the top of the list. */
    val lists = HashMap<Int, LazyGridState>()
    var tabs by mutableIntStateOf(CATEGORIES.size)
    var pages by mutableIntStateOf(1)
    /** Watched, so that home follows when the size or spacing of icons changes. */
    private var measured by mutableStateOf<HomeGrid?>(null)
    var grid: HomeGrid
        get() = measured!!
        set(value) { measured = value }
    /** The grid with the newest settings. Home and the drawer wait for [sliding] to end, which keeps the sliders smooth. */
    var next by mutableStateOf<HomeGrid?>(null)
    var sliding by mutableStateOf(false)

    var menu by mutableStateOf<MenuFor?>(null)
    var folder by mutableStateOf<FolderFor?>(null)
    var sheet by mutableStateOf<Sheet?>(null)
    var sub by mutableStateOf<String?>(null)
    var toast by mutableStateOf<Toast?>(null)
    var pause by mutableStateOf<PauseFor?>(null)
    var away by mutableStateOf<AwayFrom?>(null)
    var ask by mutableStateOf<Ask?>(null)
    var customise by mutableStateOf(false)
    /** The questions for a new user, while they are being asked. */
    var setup by mutableStateOf<Setup?>(null)
    /** Null when closed, "" for a new task, otherwise the task being changed. */
    var task by mutableStateOf<String?>(null)
    /** Writing down a thought. */
    var thought by mutableStateOf(false)
    /** Choosing how long the timer runs. */
    var timer by mutableStateOf(false)
    /** Android's own screen is open to pick something, and what is open here stays. */
    var picking = false
    /** A wallpaper shown over the whole screen before it is set. */
    var trial by mutableStateOf<Trial?>(null)
    var settingWall by mutableStateOf(false)
    /** What comes after the page that is open, once it is closed. */
    var then: (() -> Unit)? = null
    /** The font settings are changing the clock's font, not everything's. */
    var fontForClock by mutableStateOf(false)
    /** Null when closed, "" for the first settings page. */
    var settings by mutableStateOf<String?>(null)
    var search by mutableStateOf(false)
    private var editing by mutableStateOf(false)
    /** Moving things around. The pages shrink so their neighbours show. */
    var edit: Boolean
        get() = editing
        set(on) {
            if (on == editing) return
            // While editing the pages lie in a row, so the one in view needs its own number.
            if (on && page.value.roundToInt() !in 0 until pages) follow(page, here.toFloat())
            editing = on
            if (!on) { selected = 0; sizing = null; partDrag = null }
            go(zoom, if (on) 1f else 0f, spec = Motion.ease())
        }
    /** 0 normal, 1 while editing. */
    val zoom = Animatable(0f)
    /** The item picked in edit mode, 0 for none. */
    var selected by mutableIntStateOf(0)
    var drag by mutableStateOf<Drag?>(null)
    var partDrag by mutableStateOf<PartDrag?>(null)
    var sizing by mutableStateOf<Sizing?>(null)
    var roll by mutableStateOf<Roll?>(null)
    /** The icon under the finger, so a swipe that starts on it can be its own gesture. */
    var touched: Item? = null
    /** Everything below this line on screen removes what is dropped there. */
    var binTop = Float.MAX_VALUE
    /** A finger is holding an icon, so swipes must leave it alone. */
    var holding = false

    val overlay: Boolean
        get() = menu != null || folder != null || sheet != null || pause != null || ask != null || customise || task != null || thought || timer || settings != null || setup != null

    fun go(
        value: Animatable<Float, *>, to: Float, velocity: Float = 0f,
        spec: SpringSpec<Float> = if (value === pull && to > 0f) Motion.land() else if (value === drawer || value === pull) Motion.swift() else Motion.glide(),
    ) {
        // Faster than this, a flick would still carry it past its goal.
        val most = sqrt(spec.stiffness) * abs(to - value.value)
        val speed = if (spec.dampingRatio < 1f && value !== pull) velocity else velocity.coerceIn(-most, most)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            @Suppress("UNCHECKED_CAST")
            (value as Animatable<Float, androidx.compose.animation.core.AnimationVector1D>).animateTo(to, Motion.fine(spec), speed)
            // Past the last page and round to the first: the same place, so nothing moves.
            if (value === page && page.value.roundToInt() !in 0 until pages) page.snapTo(here.toFloat())
        }
    }

    /** Whether the last page leads back to the first. Then [page] may run past the ends while it moves. */
    val loops get() = store.endless && pages > 1 && !editing && zoom.value < 0.01f

    /** How many pages away from the middle of the screen that one is. */
    fun off(index: Int): Float = (index - page.value).let { if (loops) wrap(it) else it }

    private fun wrap(way: Float) = (way + pages / 2f).mod(pages.toFloat()) - pages / 2f

    /** Goes to a page, the short way round. */
    fun turn(to: Int) = go(page, if (loops) (page.value + off(to)).roundToInt().toFloat() else to.toFloat())

    fun follow(value: Animatable<Float, *>, to: Float) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { value.snapTo(to) }
    }

    fun buzz(strong: Boolean = false) {
        if (!store.haptics) return
        activity.window.decorView.performHapticFeedback(
            if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK,
        )
    }

    // Getting around

    fun home() {
        closeOverlays()
        go(drawer, 0f)
        go(pull, 0f)
        turn(store.homePage)
    }

    private fun closeOverlays() {
        menu = null; pause = null; ask = null; task = null; settings = null; folder = null; sheet = null; sub = null; trial = null
        customise = false; search = false; edit = false; thought = false; timer = false
        // The first time, the questions wait until they are answered or skipped.
        if (store.welcomed) { setup?.cancel(); setup = null }
    }

    /** Back closes the topmost thing. */
    fun back() {
        when {
            ask != null -> ask?.let { ask = null; it.onNo() }
            pause != null -> pause = null
            setup != null -> setup?.let { if (it.step > 0) it.step-- else if (store.welcomed) { it.cancel(); setup = null } }
            menu != null -> menu = null
            folder != null -> folder = null
            task != null -> task = null
            thought -> thought = false
            timer -> timer = false
            trial != null -> if (!settingWall) trial = null
            sub != null -> sub = null
            sheet != null -> sheet = null
            customise -> customise = false
            settings != null -> settings = if (settings == "" || pull.targetValue > 0f) null else ""
            search -> search = false
            selected != 0 -> selected = 0
            edit -> edit = false
            pull.targetValue > 0f -> go(pull, 0f)
            drawer.targetValue > 0f -> go(drawer, 0f)
            else -> turn(store.homePage)
        }
    }

    fun left() {
        drag = null
        roll = null
        touched = null
        holding = false
        // Another app may be asking about a widget. Editing goes on when it is done.
        val adding = store.pendingWidget.isNotEmpty()
        if (!picking) closeOverlays()
        if (adding) edit = true
        follow(drawer, 0f)
        follow(pull, 0f)
        follow(arrive, 0f)
    }

    fun returned() {
        picking = false
        go(arrive, 1f, spec = Motion.rise())
        val back = store.comeBack() ?: return
        if (!store.showAway || back.minutes < 5) return
        follow(page, store.homePage.toFloat())
        // Asks Android for the name, because the app list may still be loading.
        val name = runCatching {
            val packages = activity.packageManager
            packages.getApplicationLabel(packages.getApplicationInfo(back.pkg, 0)).toString()
        }.getOrNull() ?: return
        away = AwayFrom(name, back.minutes, back.reason)
    }

    fun notifications() {
        // No public way to do this. If a phone blocks it, the swipe simply does nothing.
        runCatching {
            val bar = activity.getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(bar)
        }
    }

    /** What lies under an open folder, and what lies under the menu of an icon, that folder included. */
    val underFolder = Under()
    val underMenu = Under()

    /** Android 12 and later can blur the wallpaper, also where apps can't read it. */
    fun blurWallpaper(under: Under, on: Boolean) {
        under.wallpaper = on
        if (android.os.Build.VERSION.SDK_INT < 31) return
        blurWallpaper(underFolder.wallpaper || underMenu.wallpaper)
    }

    @androidx.annotation.RequiresApi(31)
    private fun blurWallpaper(on: Boolean) {
        // The blur sits on the layer that dims, and Android leaves that one out while it is clear.
        val flags = android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND or android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND
        activity.window.attributes = activity.window.attributes.apply {
            blurBehindRadius = if (on) (24 * activity.resources.displayMetrics.density).toInt() else 0
            dimAmount = if (on) 0.1f else 0f
            this.flags = if (on) this.flags or flags else this.flags and flags.inv()
        }
    }

    /** While true, home is also drawn into [posed]. */
    var posing by mutableStateOf(false)
    var posed: androidx.compose.ui.graphics.layer.GraphicsLayer? = null

    /** A picture of the main page without its wallpaper, also when something covers it. */
    suspend fun picture(): android.graphics.Bitmap = kotlinx.coroutines.withContext(scope.coroutineContext[androidx.compose.runtime.MonotonicFrameClock]!!) {
        val at = page.value
        edit = false
        zoom.snapTo(0f)
        page.snapTo(store.homePage.toFloat())
        posed = null
        posing = true
        try {
            // Two frames: one to put the page in place and one to draw it.
            while (posed == null) androidx.compose.runtime.withFrameNanos {}
            repeat(2) { androidx.compose.runtime.withFrameNanos {} }
            posed!!.toImageBitmap().asAndroidBitmap().copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        } finally {
            posing = false
            page.snapTo(at)
        }
    }

    fun say(text: String, undo: (() -> Unit)? = null) { toast = Toast(text, undo) }

    // Opening apps

    fun open(app: App, from: Rect) = guarded(app, from) { launch(app, it) }

    fun open(app: App, shortcut: ShortcutInfo, from: Rect) = guarded(app, from) { bounds ->
        runCatching { launcher.startShortcut(shortcut, null, reveal(bounds)) }.onFailure { missing(app) }
    }

    private fun guarded(app: App, from: Rect, start: (Rect) -> Unit) {
        menu = null
        folder = null
        if (app.pkg in store.distracting) pause = PauseFor(app, from, start) else start(from)
    }

    private fun launch(app: App, from: Rect) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { activity.startActivity(intent, reveal(from)) }
            .onSuccess { store.countLaunch(app.key) }
            .onFailure { missing(app) }
    }

    /** Hands what was typed to another app. One that pauses first does so here too. */
    fun look(place: Place, typed: String, from: Rect) {
        val app = calm.apps.firstOrNull { it.pkg == place.pkg }
        fun online() { runCatching { activity.startActivity(place.online(typed)) }.onFailure { say("No app can open that search") } }
        if (app == null) return online()
        guarded(app, from) { bounds ->
            val inApp = place.inApp(typed)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (inApp == null || runCatching { activity.startActivity(inApp, reveal(bounds)) }.isFailure) online()
        }
    }

    private fun missing(app: App) {
        pause = null
        ask = Ask("${app.label} won't open", "It may be disabled or still updating. App info shows its state.", "App info") { info(app) }
    }

    private fun reveal(from: Rect) = ActivityOptions.makeClipRevealAnimation(
        activity.window.decorView, from.left.toInt(), from.top.toInt(), from.width.toInt(), from.height.toInt(),
    ).toBundle()

    fun openPaused(request: PauseFor, reason: String) {
        val pkg = request.app.pkg
        store.recordOpen(pkg)
        if (reason.isNotEmpty()) store.addReason(pkg, reason)
        store.leaveFor(pkg, reason)
        request.open(request.bounds)
    }

    /** False when there is no app for it. */
    fun start(intent: Intent) = runCatching { activity.startActivity(intent) }.isSuccess

    /** The phone's clock app. Asking it for its alarms right away takes a permission, opening it does not. */
    fun openClock() {
        val packages = activity.packageManager
        val clocks = packages.queryIntentActivities(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0).map { it.activityInfo.applicationInfo }
        val clock = clocks.firstOrNull { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 } ?: clocks.firstOrNull()
        val open = clock?.let { packages.getLaunchIntentForPackage(it.packageName) }
        if (open == null || !start(open)) say("No clock app found")
    }

    /** The calendar app, on the day of [time]. */
    fun openCalendar(time: Long) {
        if (start(Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/$time")))) return
        if (!start(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))) say("No calendar app found")
    }

    fun info(app: App) = start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.pkg, null)))
    fun uninstall(app: App) = start(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.pkg, null)))

    // Gestures on icons

    fun appOf(act: Act): App? = when (act.kind) {
        Act.APP -> calm.app(act.ref)
        Act.SHORTCUT -> act.ref.substringBefore('/').let { pkg -> calm.apps.firstOrNull { it.pkg == pkg } }
        else -> null
    }

    fun appsOf(act: Act): List<App> = if (act.kind == Act.FOLDER) act.ref.split(',').mapNotNull(calm::app) else listOfNotNull(appOf(act))

    fun nameOf(act: Act) = when (act.kind) {
        Act.APP -> appOf(act)?.label.orEmpty()
        Act.FOLDER -> "Small folder"
        else -> act.label
    }

    /** Null when nothing is set, or when what was set is no longer installed. */
    fun gesture(app: String, swipe: Swipe): Act? = store.gestures[app]?.get(swipe)?.takeIf { appsOf(it).isNotEmpty() }

    fun gesture(app: String, moved: Offset): Pair<Swipe, Act>? {
        val swipe = if (abs(moved.x) > abs(moved.y)) { if (moved.x < 0) Swipe.Left else Swipe.Right }
        else if (moved.y < 0) Swipe.Up else Swipe.Down
        return gesture(app, swipe)?.let { swipe to it }
    }

    fun perform(act: Act, from: Rect) {
        when (act.kind) {
            Act.APP -> appOf(act)?.let { open(it, from) }
            Act.FOLDER -> folder = FolderFor(appsOf(act), from)
            Act.SHORTCUT -> appOf(act)?.let { app ->
                guarded(app, from) { bounds ->
                    val at = android.graphics.Rect(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt())
                    runCatching { launcher.startShortcut(app.pkg, act.ref.substringAfter('/'), at, reveal(bounds), Process.myUserHandle()) }
                        .onFailure { say("${app.label} no longer has that shortcut") }
                }
            }
        }
    }

    /** Views of other apps' widgets, by item. */
    val views = HashMap<Int, View>()

    /** Whether something on home is under this point. */
    fun covered(at: Offset) = store.items.orEmpty().any { it.page == here && grid.rect(it).contains(at) }

    /** Whether a widget under this point has a list that can move that way. */
    fun scrolls(at: Offset, way: Float): Boolean {
        val item = store.items.orEmpty().firstOrNull { it.kind == Kind.OTHER && it.page == here && grid.rect(it).contains(at) } ?: return false
        val from = at - grid.spot(item)
        fun find(view: View, x: Float, y: Float): Boolean {
            if (x < 0 || y < 0 || x > view.width || y > view.height) return false
            if (view.canScrollVertically(if (way < 0) 1 else -1)) return true
            return view is ViewGroup && (0 until view.childCount).any {
                val child = view.getChildAt(it)
                child.visibility == View.VISIBLE && find(child, x - child.left + view.scrollX, y - child.top + view.scrollY)
            }
        }
        return views[item.id]?.let { find(it, from.x, from.y) } == true
    }

    /** Lets go of a rolling icon: opens what it shows, or rolls back. */
    fun release(rolling: Roll, opens: Boolean) {
        if (opens) perform(rolling.act, rolling.bounds)
        scope.launch {
            if (opens) {
                rolling.amount.animateTo(1f, Motion.pop())
                delay(320)
            }
            rolling.amount.animateTo(0f, Motion.pop())
            if (roll === rolling) roll = null
        }
    }

    /** Shortcuts of every app, by package. Android only answers this for the default launcher. */
    fun shortcuts(pkg: String? = null): List<ShortcutInfo> = runCatching {
        if (!launcher.hasShortcutHostPermission()) emptyList() else launcher.getShortcuts(
            LauncherApps.ShortcutQuery().setPackage(pkg).setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
            ),
            Process.myUserHandle(),
        ).orEmpty().filter { it.isEnabled }.sortedBy { it.rank }
    }.getOrDefault(emptyList())

    /** The picture an app gave one of its shortcuts, filling its square. Null when it has none. */
    fun picture(shortcut: ShortcutInfo): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
        val icon = launcher.getShortcutIconDrawable(shortcut, activity.resources.displayMetrics.densityDpi) ?: return null
        val side = (40 * activity.resources.displayMetrics.density).roundToInt()
        val bitmap = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        // Android cuts a quarter off every side of these for the phone's own icon shape. The rounded square does that here.
        if (icon is android.graphics.drawable.AdaptiveIconDrawable) for (layer in listOfNotNull(icon.background, icon.foreground)) {
            layer.setBounds(-side / 4, -side / 4, side + side / 4, side + side / 4)
            layer.draw(canvas)
        } else {
            icon.setBounds(0, 0, side, side)
            icon.draw(canvas)
        }
        bitmap.asImageBitmap()
    }.getOrNull()

    fun setGesture(app: App, swipe: Swipe, act: Act?) {
        val before = store.gestures[app.key]?.get(swipe)
        store.setGesture(app.key, swipe, act)
        pin(listOfNotNull(before, act))
    }

    /** Android forgets shortcuts that nobody has pinned, so the ones gestures use are. [changed] are the acts that came or went. */
    fun pin(changed: List<Act>) {
        for (pkg in changed.filter { it.kind == Act.SHORTCUT }.map { it.ref.substringBefore('/') }.distinct()) {
            val used = store.gestures.values.flatMap { it.values }
                .filter { it.kind == Act.SHORTCUT && it.ref.startsWith("$pkg/") }.map { it.ref.substringAfter('/') }.distinct()
            runCatching { launcher.pinShortcuts(pkg, used, Process.myUserHandle()) }
        }
    }

    // Holding and moving

    fun hold(app: App, bounds: Rect, item: Item?) {
        buzz(strong = true)
        menu = MenuFor(app, bounds, item, shortcuts(app.pkg).filter { it.isDynamic || it.isDeclaredInManifest }.take(3), if (item == null) openFolder else null)
    }

    /** Holding a widget picks it for editing. */
    fun hold(item: Item) {
        buzz(strong = true)
        edit = true
        selected = item.id
    }

    fun edit(item: Item) {
        menu = null
        edit = true
        selected = item.id
    }

    /** From the drawer there is no [item] yet. */
    fun lift(app: App, item: Item?, at: Offset) {
        val moving = item ?: Item(store.newId(), Kind.APP, app.key)
        menu = null
        search = false
        edit = true
        selected = 0
        drag = Drag(moving, app, at, Offset.Zero, if (item == null) openFolder else null)
        if (drawer.targetValue > 0f) go(drawer, 0f)
        if (pull.targetValue > 0f) go(pull, 0f)
    }

    fun lift(item: Item, finger: Offset) {
        edit = true
        selected = item.id
        drag = Drag(item, null, finger, grid.onScreen(grid.rect(item).center, zoom.value) - finger).also { it.at = finger + it.grab }
    }

    /** The page in view, or the one that is about to be. */
    val here get() = page.targetValue.roundToInt().let { if (store.endless) it.mod(pages.coerceAtLeast(1)) else it }

    /** True while [item] is a Focus widget that shows its parts to be sorted. In the hand it looks as it always does. */
    fun opened(item: Item) = edit && selected == item.id && item.kind == Kind.FOCUS && item.parts.size > 1 && drag?.item?.id != item.id

    /** Where the thing being moved would land. */
    fun aim(): Item? {
        drag?.takeIf { !it.landing && it.at.y < binTop }?.let {
            joins(it)?.let { other -> return other }
            val middle = grid.onPage(it.at, zoom.value)
            if (!store.snap) return grid.size(it.item).let { full -> grid.loose(it.item.copy(page = here), middle - Offset(full.width / 2, full.height / 2), full) }
            val (col, row) = grid.nearest(middle, it.item.w, it.item.h)
            return it.item.copy(page = here, col = col, row = row)
        }
        partDrag?.takeIf { !it.inside && it.at.y < binTop }?.let {
            val (_, row) = grid.nearest(grid.onPage(it.at, zoom.value), COLUMNS, it.part.rows)
            return Item(0, Kind.FOCUS, it.part.name, here, 0, row, COLUMNS, it.part.rows)
        }
        sizing?.let {
            if (!store.snap) return grid.loose(it.item, grid.spot(it.item), androidx.compose.ui.geometry.Size(it.wide, it.tall))
            val (w, h) = grid.cells(it.wide, it.tall)
            return it.item.copy(w = w.coerceAtMost(COLUMNS - it.item.col), h = h.coerceAtMost(ROWS - it.item.row))
        }
        return null
    }

    // Layers

    /** What [item] lies over or under. */
    fun touching(item: Item): List<Item> {
        val area = grid.rect(item)
        return store.items.orEmpty().filter { it.id != item.id && it.page == item.page && grid.rect(it).overlaps(area) }
    }

    /** One step up or down through what it overlaps. */
    fun layer(item: Item, up: Boolean) {
        val items = store.items.orEmpty()
        val at = items.indexOfFirst { it.id == item.id }
        val others = touching(item).map { items.indexOf(it) }
        val to = if (up) others.filter { it > at }.minOrNull() else others.filter { it < at }.maxOrNull()
        if (at < 0 || to == null) return say(if (up) "Already in front" else "Already at the back")
        buzz()
        store.items = items.toMutableList().apply { add(to, removeAt(at)) }
        // An open Focus widget covers everything, so its step can't be seen.
        if (opened(item)) say(if (up) "One layer forward" else "One layer back")
    }

    /** Puts [item] on home as it now is. On the grid others make room for it, otherwise everything stays. Null if that can't work. */
    private fun put(items: List<Item>, item: Item): List<Item>? {
        if (store.snap) return place(items, item)
        val old = items.firstOrNull { it.id == item.id }
        val rest = items.filter { it.id != item.id }
        val area = grid.rect(item)
        // It keeps its layer. Only where it comes to lie on something new, the smaller of the two goes on top, so nothing gets out of reach.
        val new = rest.filter {
            it.page == item.page && grid.rect(it).overlaps(area) && !(old != null && old.page == it.page && grid.rect(old).overlaps(grid.rect(it)))
        }
        fun room(one: Item) = grid.size(one).let { it.width * it.height }
        val (under, over) = new.partition { room(it) >= room(item) }
        val least = (under.maxOfOrNull { rest.indexOf(it) } ?: -1) + 1
        val most = over.minOfOrNull { rest.indexOf(it) } ?: rest.size
        val at = if (old != null) items.indexOf(old) else rest.size
        return rest.toMutableList().apply { add(if (least <= most) at.coerceIn(least, most) else least, item) }
    }

    /** Turning the grid back on puts everything in a cell again. */
    fun snap(on: Boolean) {
        val before = store.items.orEmpty()
        store.snap = on
        if (!on) return
        val next = tidy(before)
        if (next == before) return
        val pages = store.pages
        store.items = next
        store.pages = maxOf(pages, next.maxOf { it.page } + 1)
        say("Everything is back on the grid") { store.snap = false; store.items = before; store.pages = pages }
    }

    // Folders on home

    private val openFolder get() = folder?.let { open -> store.items.orEmpty().firstOrNull { it.id == open.id && it.kind == Kind.FOLDER } }

    fun openFolder(item: Item, bounds: Rect) {
        buzz()
        folder = FolderFor(item.apps.mapNotNull(calm::app), bounds, item.id)
    }

    /** True while an app is held over the app or folder it would join. */
    val joining get() = drag?.takeIf { !it.landing && it.item.kind == Kind.APP }?.let { joins(it) != null } == true

    /** Two apps make a folder, named after their category when they share one. */
    private fun joined(other: Item, app: String): Item {
        if (other.kind == Kind.FOLDER) return other.folder(other.name, other.apps + app)
        val kinds = listOf(other.ref, app).map { calm.app(it)?.category }.distinct()
        return other.folder(kinds.singleOrNull() ?: "Folder", listOf(other.ref, app))
    }

    /** Puts an app from a folder on home, close to that folder. */
    fun takeOut(app: App, from: Item) {
        val before = store.items
        val left = before.orEmpty().mapNotNull { if (it.id == from.id) it.without(app.key) else it }
        menu = null
        folder = null
        var on = from.page
        var at = free(left, on, 1, 1, from.col, from.row)
        while (at == null) at = free(left, ++on, 1, 1)
        store.items = left + Item(store.newId(), Kind.APP, app.key, on, at.first, at.second)
        if (on >= store.pages) store.pages = on + 1
        turn(on)
        say("${app.label} is on home") { store.items = before }
    }

    /** Adds an app to a folder or takes it out of it. */
    fun toggle(sheet: Sheet.Folder, app: App) {
        val item = store.items.orEmpty().firstOrNull { it.id == sheet.id }
        if (item == null) {
            // Adding closes the screen, but there are more apps to pick.
            sheet.id = add(Kind.FOLDER, Item(0, Kind.APP, "").folder(sheet.name, listOf(app.key)).ref, 1, 1, false).id
            this.sheet = sheet
            return
        }
        val apps = if (app.key in item.apps) item.apps - app.key else item.apps + app.key
        when {
            apps.size > FOLDER_MAX -> say("Twelve is the most that fit")
            apps.isEmpty() -> say("A folder needs at least one app")
            else -> change(item, item.folder(item.name, apps))
        }
    }

    /** What the thing in the hand would go into: a Focus widget for a loose part, a folder or another app for an app. */
    private fun joins(moving: Drag): Item? {
        if (moving.item.kind == Kind.APP) {
            val at = grid.onPage(moving.at, zoom.value)
            return store.items.orEmpty().firstOrNull {
                it.icon && it.id != moving.item.id && it.page == here && it.apps != listOf(moving.item.ref) &&
                    (grid.rect(it).center - at).getDistance() < grid.iconPx * 0.4f
            }
        }
        if (moving.item.kind != Kind.FOCUS) return null
        val at = grid.onPage(moving.at, zoom.value)
        return store.items.orEmpty().firstOrNull {
            it.kind == Kind.FOCUS && it.id != moving.item.id && it.page == here && grid.rect(it).contains(at)
        }
    }

    fun drop() {
        val moving = drag ?: return
        holding = false
        val item = moving.item
        val before = store.items.orEmpty()
        val other = joins(moving)
        folder = null
        // Back into the folder it came from: nothing changes.
        if (other != null && other.id == moving.from?.id) { drag = null; return }
        val items = if (moving.from == null) before else before.mapNotNull { if (it.id == moving.from.id) it.without(item.ref) else it }
        val known = items.any { it.id == item.id }
        if (moving.at.y >= binTop) {
            drag = null
            if (known) remove(item) else if (moving.from != null) {
                store.items = items
                say("${titleOf(item)} removed") { store.items = before }
            }
            return
        }
        if (other != null && item.kind == Kind.APP) {
            val into = joined(other, item.ref)
            if (into.apps.size > FOLDER_MAX) { drag = null; return say("That folder is full") }
            store.items = items.filter { it.id != item.id }.map { if (it.id == other.id) into else it }
            drag = null
            selected = other.id
            return buzz()
        }
        if (other != null) {
            drag = null
            val parts = (other.parts + item.parts).distinct()
            val joined = other.copy(ref = parts.joinToString(",") { it.name })
            val rest = items.filter { it.id != item.id }
            // Taller if there is room, otherwise as tall as it was.
            val tall = joined.copy(h = maxOf(other.h, Part.height(parts)).coerceAtMost(ROWS - other.row))
            store.items = put(rest, tall) ?: rest.map { if (it.id == other.id) joined else it }
            selected = other.id
            buzz()
            return
        }
        val target = aim()?.let { aimed -> put(items, aimed)?.let { it to aimed } }
        if (target == null) say("No room for that here") else {
            store.items = target.first
            if (target.second.page >= store.pages) store.pages = target.second.page + 1
        }
        buzz()
        val lands = target?.second ?: if (known) item else { drag = null; return }
        if (target == null) turn(item.page)
        moving.landing = true
        scope.launch {
            val from = moving.at
            Animatable(0f).animateTo(1f, Motion.pop()) {
                moving.at = from + (grid.onScreen(grid.rect(lands).center, zoom.value) - from) * value
            }
            if (drag === moving) drag = null
        }
    }

    fun resize() {
        val aimed = aim()
        sizing = null
        val items = store.items.orEmpty()
        if (aimed == null || items.any { it == aimed }) return
        val next = put(items, aimed)
        if (next == null) say("No room to grow here") else { store.items = next; buzz() }
    }

    /** Lets go of a part of Focus. [index] is its new place when it stays inside. */
    fun dropPart(index: Int) {
        val moving = partDrag ?: return
        val aimed = aim()
        partDrag = null
        val items = store.items.orEmpty()
        val old = moving.item
        val left = old.parts - moving.part
        fun with(parts: List<Part>) = old.copy(ref = parts.joinToString(",") { it.name })
        buzz()
        if (moving.inside) {
            val parts = left.toMutableList().apply { add(index.coerceIn(0, size), moving.part) }
            store.items = items.map { if (it.id == old.id) with(parts) else it }
            return
        }
        val smaller = with(left).copy(h = minOf(old.h, Part.height(left)))
        val rest = items.map { if (it.id == old.id) smaller else it }
        if (aimed == null) {
            store.items = rest
            say("${moving.part.title} removed") { store.items = items }
            return
        }
        val alone = aimed.copy(id = store.newId())
        // A clock keeps its style when it leaves.
        if (moving.part == Part.Clock) store.setNote(alone.id, store.note(old.id).value)
        // On a full page, what stays behind gets shorter to make room.
        val next = (smaller.h downTo minOf(smaller.h, left.size)).firstNotNullOfOrNull { h ->
            put(rest.map { if (it.id == old.id) smaller.copy(h = h) else it }, alone)
        } ?: return say("No room for that here")
        store.items = next
        if (alone.page >= store.pages) store.pages = alone.page + 1
        selected = alone.id
    }

    /** Puts something new on the page in view, or the first page after it with room. */
    fun add(kind: String, ref: String, w: Int, h: Int, glass: Boolean, from: Int = here): Item {
        val items = store.items.orEmpty()
        var on = from
        var at = free(items, on, w, h)
        while (at == null) at = free(items, ++on, w, h)
        val item = Item(store.newId(), kind, ref, on, at.first, at.second, w, h, glass)
        store.items = items + item
        if (on >= store.pages) store.pages = on + 1
        menu = null; sheet = null; sub = null; search = false
        go(drawer, 0f)
        go(pull, 0f)
        turn(on)
        return item
    }

    fun addToHome(app: App) { add(Kind.APP, app.key, 1, 1, false, from = store.homePage) }

    fun change(item: Item, to: Item) { store.items = store.items.orEmpty().map { if (it.id == item.id) to else it } }

    fun remove(item: Item) {
        val before = store.items
        menu = null
        selected = 0
        store.items = store.items.orEmpty().filter { it.id != item.id }
        say("${titleOf(item)} removed") { store.items = before }
    }

    fun titleOf(item: Item) = when (item.kind) {
        Kind.APP -> calm.app(item.ref)?.label ?: "App"
        Kind.FOLDER -> item.name.ifBlank { "Folder" }
        Kind.FOCUS -> item.parts.singleOrNull()?.title ?: "Focus"
        Kind.BATTERY -> "Battery"
        Kind.NOTE -> "Note"
        Kind.CLOCK -> "Clock"
        Kind.CALENDAR -> "Calendar"
        Kind.WATER -> "Water"
        Kind.TIMER -> "Focus timer"
        Kind.ROUTINE -> "Routine"
        Kind.TODO -> "To-do list"
        Kind.COUNTDOWN -> "Countdown"
        Kind.DONE -> "Done today"
        Kind.THOUGHT -> "Brain dump"
        Kind.PHOTO -> "Photo"
        Kind.COMPASS -> "Compass"
        Kind.WEATHER -> "Weather"
        else -> "Widget"
    }

    /** While something is held at the side of the screen, turn the page now and then. */
    suspend fun turnPages() {
        while (true) {
            delay(550)
            val x = drag?.takeIf { !it.landing }?.let { it.at.x - it.grab.x } ?: partDrag?.at?.x ?: continue
            val next = if (x < grid.width * 0.08f) here - 1 else if (x > grid.width * 0.92f) here + 1 else continue
            if (next in 0 until pages) { buzz(); go(page, next.toFloat()) }
        }
    }

    // Pages

    fun addPage() { store.pages += 1 }

    fun movePage(from: Int, to: Int) {
        if (from == to) return
        val order = (0 until store.pages).toMutableList().apply { add(to, removeAt(from)) }
        val seen = here
        store.items = store.items.orEmpty().map { it.copy(page = order.indexOf(it.page)) }
        store.homePage = order.indexOf(store.homePage)
        follow(page, order.indexOf(seen).coerceAtLeast(0).toFloat())
        buzz()
    }

    fun deletePage(index: Int) {
        if (store.pages < 2) return say("One page has to stay")
        val items = store.items
        val main = store.homePage
        store.items = items.orEmpty().filter { it.page != index }.map { if (it.page > index) it.copy(page = it.page - 1) else it }
        store.pages -= 1
        store.homePage = (if (main > index) main - 1 else main).coerceAtMost(store.pages - 1)
        if (page.targetValue > store.pages - 1) follow(page, store.pages - 1f)
        say("Page deleted") { store.pages += 1; store.items = items; store.homePage = main }
    }

    // Tasks

    fun promote(index: Int) {
        val next = store.also[index]
        store.also = store.also.toMutableList().apply { if (store.now.isEmpty()) removeAt(index) else set(index, store.now) }
        store.now = next
    }

    fun addTask(text: String, first: Boolean) {
        val old = store.now
        if (first || old.isEmpty()) {
            if (old.isNotEmpty()) store.also = listOf(old) + store.also
            store.now = text
        } else store.also = store.also + text
    }
}

/**
 * Where a swipe ends up, from its momentum. [goal] is where things were or were already going, [speed] is in dp per
 * second and [span] is how many dp one step is long. A flick goes one step on from the goal, or back to it when it
 * undoes the drag. Slower swipes go where they would coast to.
 */
fun settle(value: Float, start: Float, goal: Float, speed: Float, span: Float, last: Float, first: Float = 0f): Float {
    val moved = value - start
    return when {
        abs(speed) < FLICK -> (value + speed / span * COAST).roundToInt().toFloat()
        speed * moved < 0f -> goal
        speed > 0 -> goal + 1
        else -> goal - 1
    }.coerceIn(first, last)
}

/** Lets a drag go past the ends, but only with resistance. */
fun resist(value: Float, last: Float) = when {
    value < 0f -> value * 0.3f
    value > last -> last + (value - last) * 0.3f
    else -> value
}
