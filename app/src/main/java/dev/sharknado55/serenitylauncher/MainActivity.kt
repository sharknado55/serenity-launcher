package dev.sharknado55.serenitylauncher

import android.app.role.RoleManager
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private const val CONFIGURE = 7
private const val CHANGE = 8

class MainActivity : ComponentActivity() {
    private lateinit var ui: Ui

    private val wallpaperAccess = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        calm.wallpaper.refresh()
        offerDefault()
    }
    private val calendarAccess = registerForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        if (!given) calm.store.showEvent = false
    }

    private val locationAccess = registerForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        if (given) useLocation() else ui.say("Then type a city instead")
    }

    fun askLocation() {
        if (calm.weather.located()) return useLocation()
        ui.ask = Ask(
            "Weather where you are",
            "Serenity needs your rough location for this, not the exact one. Only Open-Meteo gets it, rounded to about a kilometre.",
            "Allow",
        ) { locationAccess.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION) }
    }

    private fun useLocation() {
        if (!getSystemService(android.location.LocationManager::class.java).isLocationEnabled) {
            ui.ask = Ask("Location is off", "Turn it on for your phone, then come back and tap Use my location again.", "Open settings") {
                runCatching { startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            }
            return
        }
        ui.say("Finding out where you are")
        lifecycleScope.launch {
            val spot = calm.weather.locate()
            if (spot != null) calm.weather.show(spot, auto = true)
            ui.say(if (spot != null) "The weather follows you now" else "Your phone doesn't know where it is yet. Try again in a moment.")
        }
    }

    private val widgetAccess = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) configureWidget() else dropWidget()
    }

    // Another app's widget is added in up to three steps: Android's permission, the widget's own questions, then
    // a place on home. What is being added is saved, because Android may close the launcher in between.

    /** [place] is something on home that is already waiting for this widget. */
    fun addWidget(info: AppWidgetProviderInfo, place: Int = 0) {
        val number = calm.host.allocateAppWidgetId()
        val (w, h) = ui.grid.needs(info.minWidth, info.minHeight)
        calm.store.pendingWidget = "$number|$w|$h|$place"
        if (calm.widgets.bindAppWidgetIdIfAllowed(number, info.provider)) return configureWidget()
        widgetAccess.launch(
            Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, number)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider),
        )
    }

    private fun configureWidget() {
        val number = pendingNumber ?: return
        val info = calm.widgets.getAppWidgetInfo(number) ?: return dropWidget()
        val optional = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure == null || optional) return finishWidget()
        runCatching { calm.host.startAppWidgetConfigureActivityForResult(this, number, 0, CONFIGURE, null) }.onFailure { finishWidget() }
    }

    /** Opens the page another app has for a widget that is already on home. Whatever comes of it, the widget stays. */
    fun changeWidget(number: Int) {
        runCatching { calm.host.startAppWidgetConfigureActivityForResult(this, number, 0, CHANGE, null) }.onFailure { ui.say("This widget can't be changed") }
    }

    @Deprecated("Android's widget host still answers this way")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == CONFIGURE) if (resultCode == Activity.RESULT_OK) finishWidget() else dropWidget()
    }

    private val pendingNumber get() = calm.store.pendingWidget.split('|').firstOrNull()?.toIntOrNull()

    private fun finishWidget() {
        val pending = calm.store.pendingWidget
        val (number, w, h, place) = pending.split('|').map { it.toIntOrNull() ?: 0 }.takeIf { it.size == 4 } ?: return
        calm.store.pendingWidget = ""
        // After a restart there is no screen yet. The first composition picks this up.
        if (!::ui.isInitialized) { calm.store.pendingWidget = pending; return }
        calm.store.items.orEmpty().firstOrNull { it.id == place }?.let { return ui.change(it, it.copy(ref = number.toString())) }
        ui.edit(ui.add(Kind.OTHER, number.toString(), w, h, glass = true))
    }

    private fun dropWidget() {
        pendingNumber?.let(calm.host::deleteAppWidgetId)
        calm.store.pendingWidget = ""
    }

    /** Gives back widget numbers that nothing on home uses any more. */
    private fun tidyWidgets() {
        val used = calm.store.items.orEmpty().filter { it.kind == Kind.OTHER }.mapNotNull { it.ref.toIntOrNull() } + listOfNotNull(pendingNumber)
        val (numbers, photos) = Setups.needs(this)
        calm.host.appWidgetIds.filter { it !in used && it !in numbers }.forEach(calm.host::deleteAppWidgetId)
        Photos.tidy(this, calm.store.items.orEmpty().filter { it.kind == Kind.PHOTO }.map { calm.store.note(it.id).value }.toSet() + photos)
    }

    override fun onStart() {
        super.onStart()
        // Fails if one of the widgets sends too much at once. The rest of home must still open.
        runCatching { calm.host.startListening() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val clear = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        enableEdgeToEdge(clear, clear)
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        setContent {
            // The frame clock lives in the composition, so animations have to start from its scope.
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val ui = remember { Ui(this, scope).also { ui = it } }
            // Very large system text would push the oversized lettering off the screen.
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f))) {
                BackHandler { ui.back() }
                Launcher(ui)
            }
            LaunchedEffect(Unit) {
                // Android may have closed the launcher meanwhile. Then onResume runs before there is a Ui to tell.
                ui.returned()
                follow(intent)
                tidyWidgets()
                if (!calm.store.welcomed) {
                    // The questions suggest apps, so the list has to be there first.
                    androidx.compose.runtime.snapshotFlow { calm.store.items }.first { it != null }
                    ui.setup = Setup()
                } else if (calm.store.offerHome) offerDefault()
                tried?.let { ui.trial = photo(applicationContext, it); tried = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The home button while home is already showing.
        if (::ui.isInitialized) { ui.home(); follow(intent) }
    }

    override fun onResume() {
        super.onResume()
        if (::ui.isInitialized) ui.returned()
    }

    override fun onStop() {
        super.onStop()
        runCatching { calm.host.stopListening() }
        if (::ui.isInitialized) ui.left()
    }

    /** Closes the questions. With answers the pages are built from them, otherwise home stays as it is. */
    fun endSetup(done: Setup?) {
        val store = calm.store
        val new = !store.welcomed
        val current = ui.setup
        ui.setup = null
        store.welcomed = true
        if (done == null) current?.cancel() else {
            val undo = done.finish()
            ui.turn(0)
            val remind = { listOf(Reminders.TASKS, Reminders.WATER).forEach { Reminders.schedule(this, it) } }
            remind()
            if (!new) ui.say("Home is set up") { undo(); remind() }
            if (store.remindTasks > 0 || store.remindWater > 0) if (!Reminders.allowed(this)) askNotices()
        }
        if (new) welcome()
    }

    private fun welcome() {
        if (android.os.Build.VERSION.SDK_INT >= 33) askGlass()
        else if (calm.wallpaper.needsPermission) askWallpaper(::offerDefault) else offerDefault()
    }

    /** New phones hide the wallpaper from apps, but can draw liquid glass. */
    private fun askGlass() {
        val store = calm.store
        store.offerHome = true
        ui.ask = Ask(
            "Choose your glass",
            "It shows your wallpaper. Android hides that from apps, so pick one here to see it through the glass. It never leaves your phone.",
            "Pick one",
            onNo = ::offerDefault,
            more = {
                GlassSample()
                androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
                Choice(listOf("Frosted", "Liquid"), if (store.liquid) 1 else 0) { store.liquid = it == 1; calm.wallpaper.refresh() }
            },
        ) {
            ui.then = ::offerDefault
            ui.sheet = Sheet.Wallpaper
        }
    }

    fun askWallpaper(otherwise: () -> Unit = {}) {
        ui.ask = Ask(
            "Let the glass see your wallpaper",
            "Frosted glass is made from a blurred copy of it. Android calls this storage access. " +
                "Nothing else is read, and it never leaves your phone.",
            "Allow",
            onNo = otherwise,
        ) { wallpaperAccess.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE) }
    }

    fun askCalendar() {
        ui.ask = Ask(
            "Show what's next",
            "Your next event appears under the clock with a countdown. Serenity reads your calendar and never changes it.",
            "Allow",
            onNo = { calm.store.showEvent = false },
        ) { calendarAccess.launch(android.Manifest.permission.READ_CALENDAR) }
    }

    private val fontFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) takeFont(uri) }

    fun pickFont() {
        ui.picking = true
        runCatching { fontFile.launch(arrayOf("*/*")) }.onFailure { ui.picking = false }
    }

    /** Copies a font file into the app, so it stays when the original is moved or deleted. */
    private fun takeFont(uri: android.net.Uri) {
        val store = calm.store
        val name = "own-${System.currentTimeMillis()}"
        val file = java.io.File(calm.fonts.apply { mkdirs() }, name)
        val good = runCatching {
            contentResolver.openInputStream(uri)!!.use { from -> file.outputStream().use { from.copyTo(it) } }
            android.graphics.Typeface.Builder(file).build() != null
        }.getOrDefault(false)
        if (!good) {
            file.delete()
            return ui.say("That file isn't a font Android can read")
        }
        val title = contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        store.ownFontName = title.orEmpty().substringBeforeLast('.').ifEmpty { "Your font" }
        store.ownFont = name
        if (ui.fontForClock) store.clockFont = Lettering.OWN else store.font = Lettering.OWN
        calm.fonts.listFiles()?.filter { it.name != name }?.forEach { it.delete() }
    }

    private val photoFile = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val id = calm.store.photoFor
        calm.store.photoFor = 0
        if (uri != null && id != 0) lifecycleScope.launch {
            val name = withContext(Dispatchers.IO) { Photos.keep(applicationContext, uri) }
            if (name != null) calm.store.setNote(id, name) else if (::ui.isInitialized) ui.say("That picture can't be read")
        }
    }

    fun pickPhoto(id: Int) {
        // Saved, because Android may close the launcher while a photo is being chosen.
        calm.store.photoFor = id
        ui.picking = true
        runCatching { photoFile.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { ui.picking = false }
    }

    private val wallFile = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        // Android may have closed the launcher while a photo was being chosen. Then there is no screen yet.
        if (uri != null) if (::ui.isInitialized) ui.trial = photo(applicationContext, uri) else tried = uri
    }
    private var tried: android.net.Uri? = null

    fun pickWallpaper() {
        ui.picking = true
        runCatching { wallFile.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { ui.picking = false }
    }

    // Setups

    fun saveSetup() {
        lifecycleScope.launch {
            val whole = Setups.save(this@MainActivity, ui.picture(), Setups.freeName())
            ui.say(if (whole) "Saved" else "Saved without the wallpaper. Android only lets Serenity keep one you set here.")
        }
    }

    fun useSetup(kept: Kept) {
        if (!kept.wallpaper || calm.wallpaper.readable) return swapSetup(kept)
        ui.ask = Ask(
            "Use ${kept.name}?",
            "It brings its own wallpaper. Yours can't be saved first, because Android hides it from apps, so Undo won't bring it back.",
            "Use it",
        ) { swapSetup(kept) }
    }

    private fun swapSetup(kept: Kept) {
        // A new wallpaper can restart the launcher, and half a setup would be left.
        lifecycleScope.launch(kotlinx.coroutines.NonCancellable) {
            // What home is now is kept too. Going back to that swaps the two.
            val from = if (kept.id == Setups.BEFORE) withContext(Dispatchers.IO) { Setups.aside(this@MainActivity, kept) } else kept
            Setups.save(this@MainActivity, ui.picture(), "Before", Setups.BEFORE)
            val acts = calm.store.gestures.values.flatMap { it.values }
            val used = Setups.use(this@MainActivity, from)
            ui.pin(acts + calm.store.gestures.values.flatMap { it.values })
            ui.settings = null
            ui.turn(calm.store.homePage)
            val left = if (used.missing == 1) "1 app isn't on this phone" else if (used.missing > 1) "${used.missing} apps aren't on this phone" else null
            ui.say(left ?: if (used.wallpaper) "Home is set up" else "Home is set up. The wallpaper stayed the same.") {
                Setups.all.firstOrNull { it.id == Setups.BEFORE }?.let(::useSetup)
            }
        }
    }

    fun renameSetup(kept: Kept, name: String) { lifecycleScope.launch { Setups.rename(this@MainActivity, kept, name) } }
    fun deleteSetup(kept: Kept) { lifecycleScope.launch { Setups.delete(this@MainActivity, kept) } }

    private val setupOut = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val id = calm.store.exporting
        calm.store.exporting = ""
        if (uri != null && id.isNotEmpty()) lifecycleScope.launch {
            val good = Setups.export(this@MainActivity, id, uri)
            if (::ui.isInitialized) ui.say(if (good) "Exported" else "The file couldn't be written there")
        }
    }

    fun exportSetup(kept: Kept) {
        ui.ask = Ask(
            "Export ${kept.name}?",
            "The file holds your pages, look, gestures, wallpaper and this picture. Whoever gets it can see your apps and everything in the picture. Other to-dos, notes and photos stay out of it.",
            "Export",
        ) {
            calm.store.exporting = kept.id
            ui.picking = true
            runCatching { setupOut.launch(kept.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "") + ".serenity") }.onFailure { ui.picking = false }
        }
    }

    private val setupIn = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lifecycleScope.launch {
            val good = Setups.import(this@MainActivity, uri)
            if (::ui.isInitialized) ui.say(if (good) "Imported. Tap Use this to try it." else "That file isn't a Serenity setup")
        }
    }

    fun importSetup() {
        ui.picking = true
        runCatching { setupIn.launch(arrayOf("*/*")) }.onFailure { ui.picking = false }
    }

    private val noticeAccess = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /** Android 13 and later ask before the first notification. */
    fun askNotices() {
        if (Reminders.allowed(this)) return
        if (android.os.Build.VERSION.SDK_INT >= 33 && shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS).not() && !calm.store.askedNotices) {
            calm.store.askedNotices = true
            noticeAccess.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else noticeSettings()
    }

    fun askNoticesOr(show: () -> Unit) = if (Reminders.allowed(this)) show() else askNotices()

    fun noticeSettings() = ui.start(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    /** A tap on a reminder opens the list it is about. */
    private fun follow(intent: Intent) {
        if (intent.getStringExtra(OPEN) == Reminders.TASKS) ui.sheet = Sheet.Tasks
        intent.removeExtra(OPEN)
    }

    companion object { const val OPEN = "open" }

    val isDefault get() = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)

    private fun offerDefault() {
        calm.store.offerHome = false
        if (isDefault) return
        ui.ask = Ask(
            "Make this your home screen?",
            "The home button will come here. You can switch back any time in your phone's settings.",
            "Choose",
            onYes = ::chooseDefault,
        )
    }

    fun chooseDefault() = ui.start(Intent(Settings.ACTION_HOME_SETTINGS))
}

@Composable
private fun Launcher(ui: Ui) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    // At a start behind another window the insets can stay 0, so the window itself is asked as well.
    val bars = remember(constraints, ui.arrive.targetValue) {
        ui.activity.windowManager.currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars())
    }
    val top = maxOf(WindowInsets.statusBars.getTop(density), bars.top)
    val bottom = maxOf(WindowInsets.navigationBars.getBottom(density), bars.bottom)
    val store = calm.store
    val width = constraints.maxWidth.toFloat()
    val height = constraints.maxHeight.toFloat()
    val grid = remember(width, height, top, bottom, store.iconSize, store.labels, store.across, store.down, density) {
        HomeGrid(width, height, density.density, top.toFloat(), bottom.toFloat(), store.iconSize, store.labels, store.across, store.down)
    }
    ui.next = grid
    if (!ui.sliding) ui.grid = grid

    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = calm.wallpaper.dim / 100f)) })
    OutOfFocus(ui.underMenu) {
        OutOfFocus(ui.underFolder) { UnderFolder(ui) }
        FolderCard(ui)
    }
    AppMenu(ui)
    RollName(ui)
    PauseScreen(ui)
    SetupScreen(ui)
    AskCard(ui)
    ToastPill(ui)
    if (ui.sheet == null) LaunchedEffect(Unit) { ui.then?.let { ui.then = null; it() } }

    val moving = ui.drag ?: ui.partDrag
    if (moving != null) LaunchedEffect(moving) { ui.turnPages() }
    ui.partDrag?.let { drag ->
        CompositionLocalProvider(LocalMoves provides { drag.at }) {
            Piece(drag.part, Modifier.width(300.dp).height(76.dp).offset {
                IntOffset((drag.at.x - 150.dp.toPx()).roundToInt(), (drag.at.y - 38.dp.toPx()).roundToInt())
            })
        }
    }
    ui.drag?.let { drag ->
        val app = drag.app ?: return@let
        val icon = with(density) { ui.grid.iconPx.toDp() }
        CompositionLocalProvider(LocalMoves provides { drag.at }, LocalClear provides true) {
            Tile(app, icon, Modifier.offset {
                val half = icon.toPx() / 2
                val at = drag.at - Offset(half, half)
                IntOffset(at.x.roundToInt(), at.y.roundToInt())
            }.graphicsLayer {
                // A little bigger in the hand, the size of the page once it lands.
                val size = if (drag.landing) ui.grid.scale(ui.zoom.value) else 1.08f
                scaleX = size
                scaleY = size
            })
        }
    }
}

/** Holds what lies under a folder or a menu, so that it can blur while that is open. */
@Composable
private fun OutOfFocus(under: Under, content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - under.faded() }.drawWithContent {
        if (under.looking) {
            layer.record(size = IntSize(size.width.toInt() / BEHIND, size.height.toInt() / BEHIND)) {
                scale(1f / BEHIND, Offset.Zero) { this@drawWithContent.drawContent() }
            }
            under.layer = layer
        }
        drawContent()
    }) { content() }
}

/** Home, the drawer and everything that opens over them, up to an open folder. */
@Composable
private fun UnderFolder(ui: Ui) {
    Box(Modifier.fillMaxSize().swipes(ui)) {
        CompositionLocalProvider(LocalClear provides true) { HomeScreen(ui) }
        Backdrop(0.34f) { maxOf(ui.drawer.value, ui.pull.value) * FROST }
        DrawerScreen(ui)
        SearchScreen(ui)
    }
    CompositionLocalProvider(LocalClear provides true) { EditBar(ui) }
    Bubbles(ui)
    AwayCard(ui)
    CustomiseCard(ui)
    SettingsScreen(ui)
    SheetScreen(ui)
    WallpaperTrial(ui)
    TaskSheet(ui)
    ThoughtSheet(ui)
    TimerSheet(ui)
}
