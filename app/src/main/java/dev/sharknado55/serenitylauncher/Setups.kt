package dev.sharknado55.serenitylauncher

import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.sharknado55.serenitykit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.absoluteValue
import kotlin.math.max
import kotlin.math.roundToInt

/** Pages, look and wallpaper kept together in a folder of their own. */
class Kept(val folder: File, val name: String) {
    val id: String get() = folder.name
    val picture get() = File(folder, Setups.PICTURE)
    val wallpaper get() = File(folder, Setups.WALL).exists()
}

/**
 * Saved setups. A setup holds where everything on home is, every look setting, the wallpaper and a picture of the
 * main page. What the user wrote stays out of it: on this phone a widget finds its own text again by its number,
 * and an exported file has no numbers.
 */
object Setups {
    const val PICTURE = "picture.webp"
    const val WALL = "wallpaper.webp"
    private const val DATA = "setup.json"
    /** What home was before a setup was used, so that can always be taken back. */
    const val BEFORE = "before"
    private const val MOST_BYTES = 40_000_000

    var all by mutableStateOf<List<Kept>>(emptyList())
        private set

    private fun root(context: Context) = File(context.filesDir, "setups").apply { mkdirs() }
    private fun data(folder: File) = JSONObject(File(folder, DATA).readText())

    suspend fun load(context: Context) {
        all = withContext(Dispatchers.IO) {
            root(context).listFiles().orEmpty().filter { !it.name.endsWith(".new") }.mapNotNull { folder ->
                runCatching { Kept(folder, data(folder).getString("name")) }.getOrNull()
            }.sortedByDescending { if (it.id == BEFORE) "" else it.id }
        }
    }

    // Saving

    /** Saves home as it is now. [page] is a picture of the main page without its wallpaper. False when Android kept the wallpaper back. */
    suspend fun save(context: Context, page: Bitmap, name: String, id: String = System.currentTimeMillis().toString()): Boolean {
        val text = describe(name).toString()
        val whole = withContext(Dispatchers.IO) {
            // Written beside the old one first, so a full phone never leaves half a setup.
            val fresh = File(root(context), "$id.new").apply { deleteRecursively(); mkdirs() }
            val wall = wallpaper(context)
            // Without loss, so the colours taken from it stay the same however often setups are switched.
            wall?.let { picture -> File(fresh, WALL).outputStream().use { picture.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 60, it) } }
            write(paint(page, wall), File(fresh, PICTURE), 88)
            File(fresh, DATA).writeText(text)
            val folder = File(root(context), id)
            folder.deleteRecursively()
            fresh.renameTo(folder)
            wall != null
        }
        load(context)
        return whole
    }

    fun freeName(): String = generateSequence(1) { it + 1 }.map { if (it == 1) "My setup" else "My setup $it" }.first { name -> all.none { it.name == name } }

    private fun describe(name: String) = JSONObject().apply {
        val store = calm.store
        put("version", 1)
        put("name", name)
        put("pages", store.pages)
        put("homePage", store.homePage)
        for ((key, setting) in numbers) put(key, setting.get())
        for ((key, setting) in switches) put(key, setting.get())
        put("font", store.font)
        put("clockFont", store.clockFont)
        put("iconPack", store.iconPack)
        if (store.setupGestures) {
            put("pullSearch", store.pullSearch)
            put("gestures", JSONObject().apply {
                for ((app, acts) in store.gestures) put(app, JSONObject().apply {
                    for ((swipe, act) in acts) put(swipe.name, JSONObject().put("kind", act.kind).put("ref", act.ref).put("label", act.label))
                })
            })
        }
        put("items", JSONArray().apply {
            for (item in store.items.orEmpty()) put(JSONObject().apply {
                put("id", item.id)
                put("kind", item.kind)
                // A widget's number means nothing on another phone, so its app is named as well.
                val number = if (item.kind == Kind.OTHER) item.ref.toIntOrNull() else null
                put("ref", if (number != null) calm.widgets.getAppWidgetInfo(number)?.provider?.flattenToString().orEmpty() else item.ref)
                if (number != null) put("number", number)
                if (item.kind == Kind.CLOCK || item.kind == Kind.FOCUS) Dial.of(item.id).save.let { if (it.isNotEmpty()) put("face", it) }
                if (item.kind == Kind.WEATHER) put("look", store.note(item.id).value)
                store.options(item.id).let { if (it.isNotEmpty()) put("options", it) }
                put("page", item.page); put("col", item.col); put("row", item.row); put("w", item.w); put("h", item.h)
                put("glass", item.glass)
                if (item.loose) for ((name, by) in listOf("dx" to item.dx, "dy" to item.dy, "dw" to item.dw, "dh" to item.dh)) put(name, by.toDouble())
            })
        })
    }

    private class Setting<T>(val get: () -> T, val set: (T) -> Unit)

    /** Every number of the look and what it may be. */
    private val numbers = calm.store.run {
        mapOf(
            "blur" to Setting({ blur }) { blur = it.coerceIn(0, 30) },
            "strength" to Setting({ strength }) { strength = it.coerceIn(5, 40) },
            "bend" to Setting({ bend }) { bend = it.coerceIn(0, 100) },
            "rim" to Setting({ rim }) { rim = it.coerceIn(0, 100) },
            "vivid" to Setting({ vivid }) { vivid = it.coerceIn(0, 100) },
            "split" to Setting({ split }) { split = it.coerceIn(0, 100) },
            "shine" to Setting({ shine }) { shine = it.coerceIn(0, 100) },
            "mist" to Setting({ mist }) { mist = it.coerceIn(0, 100) },
            "milk" to Setting({ milk }) { milk = it.coerceIn(0, 40) },
            "radius" to Setting({ radius }) { radius = it.coerceIn(8, 46) },
            "iconSize" to Setting({ iconSize }) { iconSize = it.coerceIn(44, 96) },
            "across" to Setting({ across }) { across = it.coerceIn(20, 200) },
            "down" to Setting({ down }) { down = it.coerceIn(0, 100) },
            "tiles" to Setting({ tiles }) { tiles = it.coerceIn(0, 2) },
            "symbol" to Setting({ symbol }) { symbol = it.coerceIn(40, 80) },
            "accent" to Setting({ accent }) { accent = it },
            "weight" to Setting({ weight }) { weight = it.coerceIn(-200, 300) },
            "textSize" to Setting({ textSize }) { textSize = it.coerceIn(85, 115) },
            "dim" to Setting({ dim }) { dim = it.coerceIn(0, 70) },
            "speed" to Setting({ speed }) { speed = it.coerceIn(60, 200) },
        )
    }
    private val switches = calm.store.run {
        mapOf(
            "glass" to Setting({ glass }) { glass = it },
            "clockFirst" to Setting({ clockFirst }) { clockFirst = it },
            "labels" to Setting({ labels }) { labels = it },
            "drawerLabels" to Setting({ drawerLabels }) { drawerLabels = it },
            "event" to Setting({ showEvent }) { showEvent = it },
            "endless" to Setting({ endless }) { endless = it },
            "liquid" to Setting({ liquid }) { liquid = it },
            "shade" to Setting({ shade }) { shade = it },
            "snap" to Setting({ snap }) { snap = it },
        )
    }

    private fun write(picture: Bitmap, to: File, quality: Int) = to.outputStream().use {
        @Suppress("DEPRECATION")
        picture.compress(Bitmap.CompressFormat.WEBP, quality, it)
    }

    /** The wallpaper, made smaller only when it is huge. Null for live ones and without permission. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun wallpaper(context: Context): Bitmap? {
        calm.wallpaper.own()?.let { own -> android.graphics.BitmapFactory.decodeFile(own.path)?.let { return it } }
        val manager = WallpaperManager.getInstance(context)
        // From Android 13 on, apps get the phone's default picture instead of the real one.
        if (android.os.Build.VERSION.SDK_INT >= 33 || manager.wallpaperInfo != null) return null
        return runCatching {
            val drawable = manager.drawable ?: return null
            val scale = (4000f / max(drawable.intrinsicWidth, drawable.intrinsicHeight)).coerceAtMost(1f)
            val w = (drawable.intrinsicWidth * scale).roundToInt()
            val h = (drawable.intrinsicHeight * scale).roundToInt()
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                drawable.setBounds(0, 0, w, h)
                drawable.draw(Canvas(it))
                manager.forgetLoadedWallpaper()
            }
        }.getOrNull()
    }

    /** The main page on its wallpaper, at half the size of the screen. */
    private fun paint(page: Bitmap, wall: Bitmap?): Bitmap {
        val w = page.width / 2
        val h = page.height / 2
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(0xFF0A0E14.toInt())
        val smooth = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
        if (wall != null) {
            val scale = max(w / wall.width.toFloat(), h / wall.height.toFloat())
            val dw = (wall.width * scale).roundToInt()
            val dh = (wall.height * scale).roundToInt()
            canvas.drawBitmap(wall, null, Rect((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), smooth)
        }
        canvas.drawColor(android.graphics.Color.argb((calm.wallpaper.dim * 2.55f).roundToInt(), 0, 0, 0))
        canvas.drawBitmap(page, null, Rect(0, 0, w, h), smooth)
        return out
    }

    // Using

    /** What came of using a setup. */
    class Used(val missing: Int, val wallpaper: Boolean)

    /** Puts a setup on home. Apps this phone doesn't have are left out. */
    suspend fun use(context: Context, kept: Kept): Used {
        val store = calm.store
        val (data, wall) = withContext(Dispatchers.IO) { data(kept.folder) to File(kept.folder, WALL).takeIf { it.exists() }?.readBytes() }
        var missing = 0
        fun here(key: String) = (calm.app(key) ?: calm.apps.firstOrNull { it.pkg == key.substringBefore('/') })?.key.also { if (it == null) missing++ }
        var all = listOf<Item>()
        val list = data.getJSONArray("items")
        // Only without the grid may things lie over each other.
        val snap = data.optBoolean("snap", true)
        for (i in 0 until minOf(list.length(), 400)) {
            val from = list.getJSONObject(i)
            val item = read(from) ?: continue
            val number = from.optInt("number")
            val fit = when (item.kind) {
                Kind.APP -> here(item.ref)?.let { item.copy(ref = it) }
                Kind.FOLDER -> item.apps.mapNotNull(::here).takeIf { it.isNotEmpty() }?.let { item.folder(item.name, it) }
                Kind.OTHER -> item.copy(ref = if (number != 0 && calm.widgets.getAppWidgetInfo(number) != null) "$number" else bind(item.ref) ?: item.ref)
                else -> item
            } ?: continue
            if (all.any { snap && it.covers(fit.snapped) || it.id == fit.id }) continue
            all = all + if (snap) fit.snapped else fit
            if (fit.kind == Kind.CLOCK || fit.kind == Kind.FOCUS) Dial.read(from.optString("face")).keep(fit.id)
            if (fit.kind == Kind.WEATHER) store.setNote(fit.id, from.optString("look").take(20))
            // The file may come from anywhere, so only what is known gets in.
            store.setOptions(fit.id, "")
            for (part in from.optString("options").take(400).split(';')) {
                val option = Option.entries.firstOrNull { it.name == part.substringBefore('=') } ?: continue
                part.substringAfter('=').toIntOrNull()?.takeIf { it in 0..9 }?.let { store.setOption(fit.id, option, it) }
            }
        }
        // Setups from before spacing could be changed were made with these.
        store.run { across = 100; down = 100; symbol = 60; drawerLabels = true; this.snap = true }
        for ((key, setting) in numbers) if (data.has(key)) setting.set(data.optInt(key))
        for ((key, setting) in switches) if (data.has(key)) setting.set(data.optBoolean(key))
        fun font(name: String) = Lettering.entries.any { it.name == name } || name == Lettering.OWN && store.ownFont.isNotEmpty()
        data.optString("font").let { if (font(it)) store.font = it }
        data.optString("clockFont").let { if (it.isEmpty() || font(it)) store.clockFont = it }
        if (store.setupGestures) data.optJSONObject("gestures")?.let { set ->
            store.gestures = buildMap {
                for (key in set.keys()) {
                    val app = calm.app(key) ?: calm.apps.firstOrNull { it.pkg == key.substringBefore('/') } ?: continue
                    val acts = set.optJSONObject(key) ?: continue
                    val read = Swipe.entries.mapNotNull { swipe -> acts.optJSONObject(swipe.name)?.let(::act)?.let { swipe to it } }.toMap()
                    if (read.isNotEmpty()) put(app.key, read)
                }
            }
            if (data.has("pullSearch")) store.pullSearch = data.optBoolean("pullSearch")
        }
        val pack = data.optString("iconPack")
        val there = pack.isEmpty() || runCatching { context.packageManager.getPackageInfo(pack, 0) }.isSuccess
        if (there && pack != store.iconPack) { store.iconPack = pack; calm.reload(redrawIcons = true) }
        store.pages = max(data.optInt("pages", 1).coerceIn(1, 20), (all.maxOfOrNull { it.page } ?: 0) + 1)
        store.homePage = data.optInt("homePage").coerceIn(0, store.pages - 1)
        store.items = all
        val set = wall == null || withContext(Dispatchers.IO) {
            calm.wallpaper.put(wall)
        }
        calm.wallpaper.refresh()
        return Used(missing, set)
    }

    /** One thing on home, or null when a file asks for something that can't be. Without a number it gets a new one. */
    private fun read(from: JSONObject): Item? {
        fun by(name: String, most: Float) = from.optDouble(name, 0.0).toFloat().takeIf { it.isFinite() }?.coerceIn(-most, most) ?: 0f
        val item = Item(
            from.optInt("id").takeIf { it > 0 } ?: calm.store.newId(), from.optString("kind"), from.optString("ref").replace('\n', ' '), from.optInt("page"),
            from.optInt("col"), from.optInt("row"), from.optInt("w", 1), from.optInt("h", 1), from.optBoolean("glass"),
            by("dx", 1.5f), by("dy", ROWS.toFloat()), by("dw", 1.5f), by("dh", ROWS.toFloat()),
        )
        val fits = item.page in 0..19 && item.w >= 1 && item.h >= 1 && item.col >= 0 && item.row >= 0 && item.col + item.w <= COLUMNS && item.row + item.h <= ROWS
        return item.takeIf { fits && it.kind in Kind.all && !(it.icon && (it.w != 1 || it.h != 1)) }
    }

    /** What a gesture does. The file may come from anyone, so nothing in it may break the lines this is saved in. */
    private fun act(from: JSONObject): Act? {
        fun text(name: String) = from.optString(name).replace(Regex("[\\p{Cntrl}|]"), " ").take(2_000)
        return Act(from.optString("kind"), text("ref"), text("label")).takeIf { it.kind in listOf(Act.APP, Act.SHORTCUT, Act.FOLDER) && it.ref.isNotEmpty() }
    }

    /** Asks Android for another app's widget. Null when it isn't here or Android wants the user to agree first. */
    private fun bind(provider: String): String? {
        val name = ComponentName.unflattenFromString(provider) ?: return null
        val number = calm.host.allocateAppWidgetId()
        if (runCatching { calm.widgets.bindAppWidgetIdIfAllowed(number, name) }.getOrDefault(false)) return "$number"
        calm.host.deleteAppWidgetId(number)
        return null
    }

    // Files

    suspend fun rename(context: Context, kept: Kept, name: String) {
        withContext(Dispatchers.IO) { File(kept.folder, DATA).writeText(data(kept.folder).put("name", name).toString()) }
        load(context)
    }

    /** A copy to read from while the original is written again. */
    fun aside(context: Context, kept: Kept): Kept {
        val copy = File(context.cacheDir, "setup").apply { deleteRecursively() }
        kept.folder.copyRecursively(copy)
        return Kept(copy, kept.name)
    }

    suspend fun delete(context: Context, kept: Kept) {
        withContext(Dispatchers.IO) { kept.folder.deleteRecursively() }
        load(context)
    }

    /** Writes one file with everything in it except the widgets' numbers. */
    suspend fun export(context: Context, id: String, to: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val folder = File(root(context), File(id).name)
            val data = data(folder)
            data.getJSONArray("items").let { list -> for (i in 0 until list.length()) list.getJSONObject(i).apply { remove("id"); remove("number") } }
            ZipOutputStream(context.contentResolver.openOutputStream(to, "wt")!!.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(DATA))
                zip.write(data.toString(1).toByteArray())
                for (name in listOf(PICTURE, WALL)) File(folder, name).takeIf { it.exists() }?.let { file ->
                    zip.putNextEntry(ZipEntry(name))
                    file.inputStream().use { it.copyTo(zip) }
                }
            }
        }.isSuccess
    }

    /** Takes a file in. It may come from anyone, so only the three known parts are read, and only up to a size. */
    suspend fun import(context: Context, from: Uri): Boolean {
        val good = withContext(Dispatchers.IO) {
            val folder = File(root(context), System.currentTimeMillis().toString()).apply { mkdirs() }
            runCatching {
                ZipInputStream(context.contentResolver.openInputStream(from)!!.buffered()).use { zip ->
                    generateSequence { zip.nextEntry }.take(20).forEach { entry ->
                        if (entry.name in listOf(DATA, PICTURE, WALL)) File(folder, entry.name).writeBytes(zip.upTo(MOST_BYTES))
                    }
                }
                val data = data(folder)
                val items = data.getJSONArray("items")
                for (i in 0 until items.length()) items.getJSONObject(i).apply { remove("id"); remove("number") }
                data.put("name", data.optString("name").replace('\n', ' ').trim().take(40).ifEmpty { "Setup" })
                File(folder, DATA).writeText(data.toString())
                for (name in listOf(PICTURE, WALL)) File(folder, name).takeIf { it.exists() }?.let { size(it) }
            }.onFailure { folder.deleteRecursively() }.isSuccess
        }
        load(context)
        return good
    }

    /** Throws when it isn't a picture, or one so big that opening it would crash home. */
    private fun size(file: File) = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        require(info.size.width.toLong() * info.size.height <= 30_000_000) { "too big" }
        decoder.setTargetSize(8, 8)
    }

    private fun InputStream.upTo(most: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val part = ByteArray(64 * 1024)
        while (true) {
            val n = read(part)
            if (n < 0) return out.toByteArray()
            out.write(part, 0, n)
            require(out.size() <= most) { "too big" }
        }
    }

    /** The widgets and photos that saved setups still need. */
    fun needs(context: Context): Pair<Set<Int>, Set<String>> {
        val numbers = mutableSetOf<Int>()
        val photos = mutableSetOf<String>()
        for (folder in root(context).listFiles().orEmpty()) runCatching {
            val items = data(folder).getJSONArray("items")
            for (i in 0 until items.length()) items.getJSONObject(i).let {
                if (it.has("number")) numbers += it.getInt("number")
                if (it.optString("kind") == Kind.PHOTO && it.has("id")) photos += calm.store.note(it.getInt("id")).value
            }
        }
        return numbers to photos
    }
}

/** The saved setups, one big picture at a time. */
@Composable
fun SetupsPage(ui: Ui, moves: () -> Unit, modifier: Modifier) {
    val main = ui.activity as MainActivity
    LaunchedEffect(Unit) { Setups.load(main) }
    val all = Setups.all
    val pager = rememberPagerState { all.size }
    // A setup that was just saved or imported comes into view.
    var seen by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(all) {
        val new = all.indexOfFirst { it.id != Setups.BEFORE && seen?.contains(it.id) == false }
        if (all.isNotEmpty()) seen = all.map { it.id }.toSet()
        if (new >= 0) pager.animateScrollToPage(new)
    }
    CompositionLocalProvider(LocalMoves provides { moves(); pager.currentPageOffsetFraction; pager.currentPage }) {
        Column(modifier.fillMaxSize().statusBarsPadding().padding(top = 60.dp).navigationBarsPadding().imePadding().padding(bottom = 14.dp)) {
            Title("Setups", Modifier.padding(28.dp, 8.dp, 28.dp, 16.dp))
            if (all.isEmpty()) Column(Modifier.weight(1f).padding(28.dp, 8.dp)) {
                Words("Keep your pages, look, gestures and wallpaper together, and switch between them.", Type.name.copy(lineHeight = Type.head.lineHeight))
                Words("Save the one you have now, or import one from a file.", Type.body, Modifier.padding(top = 20.dp), Ink.soft)
            } else {
                HorizontalPager(
                    pager, Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 64.dp), pageSpacing = 14.dp,
                    key = { all.getOrNull(it)?.id ?: it },
                ) { index -> all.getOrNull(index)?.let { SetupPicture(ui, it) { ((pager.currentPage - index) + pager.currentPageOffsetFraction).absoluteValue.coerceAtMost(1f) } } }
                val now = all[pager.currentPage.coerceIn(all.indices)]
                key(now.id) {
                    var name by remember { mutableStateOf(now.name) }
                    if (now.id == Setups.BEFORE) Words("What home was before you last used a setup", Type.body, Modifier.fillMaxWidth().padding(28.dp, 16.dp), Ink.soft, align = androidx.compose.ui.text.style.TextAlign.Center)
                    else Field(name, "Name", Modifier.padding(16.dp, 14.dp, 16.dp, 0.dp)) {
                        name = it.take(40)
                        if (name.isNotBlank()) main.renameSetup(now, name.trim())
                    }
                }
                Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 0.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Pill("Use this", Modifier.weight(1f), strong = true) { main.useSetup(now) }
                    RoundButton(Sign.Export, "Export", 56.dp) { main.exportSetup(now) }
                    RoundButton(Sign.Remove, "Delete", 56.dp) {
                        ui.ask = Ask("Delete ${now.name}?", "Your home screen stays as it is. Only this saved setup goes.", "Delete") { main.deleteSetup(now) }
                    }
                }
            }
            Box(Modifier.padding(16.dp, 10.dp, 16.dp, 0.dp)) {
                Group { Toggle("Gestures too", "Swipes on icons, and what swipe down does", calm.store.setupGestures) { calm.store.setupGestures = it } }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp, 16.dp, 0.dp), Arrangement.spacedBy(10.dp)) {
                Pill("Save home as it is", Modifier.weight(1.4f), strong = all.isEmpty()) { main.saveSetup() }
                Pill("Import", Modifier.weight(1f)) { main.importSetup() }
            }
        }
    }
}

@Composable
private fun SetupPicture(ui: Ui, kept: Kept, away: () -> Float) {
    val picture by produceState<ImageBitmap?>(null, kept.folder, kept.picture.lastModified()) {
        value = withContext(Dispatchers.IO) { runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(kept.picture)).asImageBitmap() }.getOrNull() }
    }
    Box(Modifier.fillMaxSize().graphicsLayer {
        val size = 1f - 0.08f * away()
        scaleX = size
        scaleY = size
        alpha = 1f - 0.4f * away()
    }, Alignment.Center) {
        val shape = RoundedCornerShape(34.dp)
        Box(
            Modifier.aspectRatio(ui.grid.width / ui.grid.height, matchHeightConstraintsFirst = true).clip(shape).background(Ink.solid)
                .border(1.5.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.28f), shape),
            Alignment.Center,
        ) {
            val shown = picture
            if (shown != null) Image(shown, "${kept.name}, main page", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}
