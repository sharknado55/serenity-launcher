package dev.sharknado55.serenitylauncher

import android.app.Application
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.sharknado55.serenitykit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The one launcher in this process. */
lateinit var calm: Model
    private set

class CalmApp : Application() {
    override fun onCreate() {
        super.onCreate()
        calm = Model(this)
    }
}

/** Everything that outlives the activity: settings, installed apps, icons and wallpaper. */
class Model(private val context: Application) {
    private val scope = MainScope()
    private val maker = Glyphs(context)
    private var loading: Job? = null

    val store = Store(context)
    /** Where the user's own font file is kept. */
    val fonts = java.io.File(context.filesDir, "fonts")
    val wallpaper = Wallpaper(context, store, scope)
    val weather = Weather(context, store, scope)
    var apps by mutableStateOf(emptyList<App>())
        private set
    val glyphs = mutableStateMapOf<String, Glyph>()
    /** Shows other apps' widgets. */
    val host = AppWidgetHost(context, 1)
    val widgets: AppWidgetManager = AppWidgetManager.getInstance(context)

    init {
        Kit.look = Chosen(store, wallpaper)
        wallpaper.refresh()
        reload()
        Reminders.prepare(context, store)
        val packages = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                // An update is a removal and an addition. Waiting for the second keeps its place on home.
                if (intent.action == Intent.ACTION_PACKAGE_REMOVED &&
                    intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                reload()
            }
        }
        context.registerReceiver(packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        val screen = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = store.screen(intent.action == Intent.ACTION_USER_PRESENT)
        }
        context.registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        })
    }

    fun app(key: String) = apps.firstOrNull { it.key == key }

    /** Moves an app to another part of the drawer. */
    fun move(app: App, category: String) {
        store.setCategory(app.pkg, category)
        apps = apps.map { if (it.pkg == app.pkg) it.copy(category = category) else it }
    }

    fun reload(redrawIcons: Boolean = false) {
        loading?.cancel()
        loading = scope.launch {
            val found = withContext(Dispatchers.IO) { loadApps(context, store) }
            apps = found
            if (store.items == null) firstHome(found) else {
                // An uninstalled app gives its place back.
                val gone = store.items.orEmpty().flatMap { it.apps }.distinct().filter { app(it) == null && !installed(it) }
                if (gone.isNotEmpty()) store.items = store.items.orEmpty().mapNotNull { item ->
                    gone.fold(item as Item?) { left, key -> if (left != null && key in left.apps) left.without(key) else left }
                }
            }
            if (redrawIcons) glyphs.clear()
            val pack = withContext(Dispatchers.IO) { IconPack(context, store.iconPack) }
            // Home first, so the first screen is complete soonest.
            val home = store.items.orEmpty().flatMap { it.apps }.toSet()
            for (app in found.sortedBy { it.key !in home }) {
                glyphs[app.key] = withContext(Dispatchers.Default) { maker.make(app, pack) }
            }
        }
    }

    private fun installed(component: String) = runCatching {
        context.packageManager.getPackageInfo(component.substringBefore('/'), 0)
    }.isSuccess

    /** Fills home the first time, or carries over the icons from an earlier version. */
    private fun firstHome(apps: List<App>) {
        val old = store.oldSpots ?: firstApps(apps)
        val focus = Item(store.newId(), Kind.FOCUS, Part.FIRST, w = COLUMNS, h = ROWS - 4)
        var all = listOf(focus)
        for (spot in old) {
            val icon = spot.copy(id = store.newId(), row = ROWS - 1 - spot.row)
            var page = spot.page
            var place = free(all, page, 1, 1, icon.col, icon.row.coerceAtLeast(0))
            while (place == null) place = free(all, ++page, 1, 1)
            all = all + icon.copy(page = page, col = place.first, row = place.second)
        }
        store.pages = all.maxOf { it.page } + 1
        store.items = all
    }

    private fun firstApps(apps: List<App>): List<Item> {
        val wanted = listOf(
            listOf("vending"), listOf("dialer", "phone"), listOf("messaging", "mms"), listOf("camera"),
            listOf("youtube"), listOf("spotify"), listOf("instagram"), listOf("photos", "gallery"),
        )
        val keys = store.oldHome.filter { old -> apps.any { it.key == old } }.ifEmpty {
            wanted.mapNotNull { names -> apps.firstOrNull { a -> names.any { a.pkg.contains(it) } }?.key }.distinct()
        }
        return keys.mapIndexed { i, key ->
            // 12 fit under the Focus widget on the first page. The rest go to the pages after it.
            val page = if (i < 12) 0 else 1 + (i - 12) / 20
            val at = if (i < 12) i else (i - 12) % 20
            Item(0, Kind.APP, key, page, at % 4, at / 4)
        }
    }
}
