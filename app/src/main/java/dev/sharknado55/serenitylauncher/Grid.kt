package dev.sharknado55.serenitylauncher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.roundToInt

const val COLUMNS = 4
const val ROWS = 8
/** How many apps a folder on home holds. */
const val FOLDER_MAX = 12
/** How much smaller the pages are while home is being edited. */
private const val SHRINK = 0.16f

/** The kinds of things that sit on home. Everything except APP and FOLDER is called a widget on screen. */
object Kind {
    const val APP = "app"
    const val FOLDER = "folder"
    const val FOCUS = "focus"
    const val BATTERY = "battery"
    const val NOTE = "note"
    const val CLOCK = "clock"
    const val CALENDAR = "calendar"
    const val WATER = "water"
    const val TIMER = "timer"
    const val ROUTINE = "routine"
    const val TODO = "todo"
    const val COUNTDOWN = "countdown"
    const val DONE = "done"
    const val THOUGHT = "thought"
    const val PHOTO = "photo"
    const val COMPASS = "compass"
    const val WEATHER = "weather"

    val all = setOf(APP, FOLDER, FOCUS, BATTERY, NOTE, CLOCK, CALENDAR, WATER, TIMER, ROUTINE, TODO, COUNTDOWN, DONE, THOUGHT, PHOTO, COMPASS, WEATHER, OTHER)
    /** A widget from another app. */
    const val OTHER = "widget"
}

/**
 * One thing on home. Rows count from the top.
 * [dx], [dy], [dw] and [dh] are how far it is from its cell and how much bigger it is, in cells. They are 0 while things snap to the grid.
 * Later ones in the list lie over earlier ones.
 * [ref] is the component of an app, "name;component,component" of a folder, the parts of a Focus widget, or the number Android gave another app's widget.
 */
data class Item(
    val id: Int,
    val kind: String,
    val ref: String,
    val page: Int = 0,
    val col: Int = 0,
    val row: Int = 0,
    val w: Int = 1,
    val h: Int = 1,
    val glass: Boolean = false,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val dw: Float = 0f,
    val dh: Float = 0f,
) {
    val parts: List<Part> get() = ref.split(',').mapNotNull { name -> Part.entries.firstOrNull { it.name == name } }

    /** The parts there is room for. A short Focus widget leaves out the least important ones instead of cutting them off. */
    val fitting: List<Part> get() {
        var left = parts
        for (part in listOf(Part.Next, Part.Also, Part.Clock)) if (left.size > 1 && h < Part.height(left) - 1) left = left - part
        return left
    }

    /** Apps and folders are as big as an icon and cannot be resized. */
    val icon get() = kind == Kind.APP || kind == Kind.FOLDER
    /** The components of the apps in it. */
    val apps: List<String> get() = when (kind) {
        Kind.APP -> listOf(ref)
        Kind.FOLDER -> ref.substringAfterLast(';').split(',').filter { it.isNotEmpty() }
        else -> emptyList()
    }
    /** A folder's name. */
    val name get() = ref.substringBeforeLast(';')

    fun folder(name: String, apps: List<String>) =
        copy(kind = Kind.FOLDER, ref = name.replace(Regex("[;\n]"), " ") + ";" + apps.distinct().joinToString(","))

    /** This without one app. A folder of one becomes that app again, and an empty one is gone. */
    fun without(app: String): Item? {
        val rest = apps - app
        return when (rest.size) {
            0 -> null
            1 -> copy(kind = Kind.APP, ref = rest[0])
            else -> folder(name, rest)
        }
    }

    val loose get() = dx != 0f || dy != 0f || dw != 0f || dh != 0f
    val snapped get() = if (loose) copy(dx = 0f, dy = 0f, dw = 0f, dh = 0f) else this

    /** Whether they share a cell. Loose ones may touch the next cell a little. */
    fun covers(other: Item): Boolean {
        fun meet(a: Float, wide: Float, b: Float, other: Float) = a < b + other - 0.1f && b < a + wide - 0.1f
        return page == other.page && meet(col + dx, w + dw, other.col + other.dx, other.w + other.dw) &&
            meet(row + dy, h + dh, other.row + other.dy, other.h + other.dh)
    }

    fun save() = "$id|$kind|$page|$col|$row|$w|$h|${if (glass) 1 else 0}${if (loose) ",$dx,$dy,$dw,$dh" else ""}|$ref"

    companion object {
        fun read(line: String): Item? {
            val part = line.split('|', limit = 9)
            if (part.size < 9) return null
            val n = part.map { it.toIntOrNull() ?: 0 }
            val more = part[7].split(',')
            fun by(index: Int) = more.getOrNull(index)?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f
            return Item(n[0], part[1], part[8], n[2], n[3], n[4], n[5], n[6], more[0] == "1", by(1), by(2), by(3), by(4))
        }
    }
}

/** What a Focus widget is made of. [rows] is the height a part needs when it stands alone. */
enum class Part(val title: String, val rows: Int, val share: Float) {
    Clock("Clock", 2, 1.2f),
    Next("What's next", 1, 0.8f),
    Now("One thing", 2, 1.3f),
    Also("Other tasks", 2, 1.7f);

    companion object {
        /** What a new Focus widget shows. */
        val FIRST = listOf(Clock, Next, Now).joinToString(",") { it.name }

        fun height(parts: List<Part>) = if (parts.size == 1) parts[0].rows
        else kotlin.math.ceil(parts.sumOf { it.share.toDouble() }).toInt().coerceIn(1, ROWS)
    }
}

/** The free place closest to a cell, or null when the page is full. */
fun free(items: List<Item>, page: Int, w: Int, h: Int, col: Int = 0, row: Int = 0): Pair<Int, Int>? {
    val here = items.filter { it.page == page }
    var best: Pair<Int, Int>? = null
    var far = Int.MAX_VALUE
    for (r in 0..ROWS - h) for (c in 0..COLUMNS - w) {
        val away = abs(r - row) + abs(c - col)
        if (away < far && here.none { it.covers(Item(0, "", "", page, c, r, w, h)) }) {
            best = c to r
            far = away
        }
    }
    return best
}

/** Puts [item] where it now says it is. Whatever is in the way moves to the nearest free place. Null if that can't work. */
fun place(items: List<Item>, item: Item): List<Item>? {
    if (item.col < 0 || item.row < 0 || item.col + item.w > COLUMNS || item.row + item.h > ROWS) return null
    val old = items.firstOrNull { it.id == item.id }
    val (hit, stay) = items.filter { it.id != item.id }.partition { it.covers(item) }
    val done = (stay + item).toMutableList()
    for (other in hit.sortedByDescending { it.w * it.h }) {
        // Two icons swap: the other one goes where this one came from.
        val near = if (old?.page == item.page) old else other
        val (col, row) = free(done, item.page, other.w, other.h, near.col, near.row) ?: return null
        done += other.copy(col = col, row = row)
    }
    return done
}

/** Everything back on the grid. The biggest things keep their cells, and what lay over them moves to the nearest free place. */
fun tidy(items: List<Item>): List<Item> {
    val done = ArrayList<Item>()
    for (item in items.map { it.snapped }.sortedByDescending { it.w * it.h }) {
        if (done.none { it.covers(item) }) { done += item; continue }
        var page = item.page
        var at = free(done, page, item.w, item.h, item.col, item.row)
        while (at == null) at = free(done, ++page, item.w, item.h)
        done += item.copy(page = page, col = at.first, row = at.second)
    }
    return items.map { item -> done.first { it.id == item.id } }
}

/**
 * Pixel positions on a home page. Widgets fill the columns evenly. Icons can stand closer together or further apart,
 * always around the middle, so they stay in line with the widgets and never run into one.
 */
class HomeGrid(val width: Float, val height: Float, private val dp: Float, val top: Float, bottom: Float, icon: Int, labels: Boolean, across: Int = 100, down: Int = 100) {
    /** Where the rows end. */
    val foot = height - maxOf(bottom, 16 * dp) - 28 * dp
    /** The height of a row when they are spread over the whole screen. */
    val tallest = (foot - top - 8 * dp) / ROWS
    private val cell = (width - 26 * dp) / COLUMNS
    /** The biggest icon there is room for. */
    val most = minOf(tallest - (if (labels) 30 else 8) * dp, cell - 8 * dp)
    val iconPx = minOf(icon * dp, most)
    private val block = iconPx + if (labels) 26 * dp else 0f
    private val side = minOf((cell - iconPx) / 2, 13 * dp)
    private val gap = 7 * dp

    // The space between icons, and how far it can go: up to a widget beside them, and up to 8 dp from the screen's sides.
    private val even = cell - iconPx
    private val least = ((cell - side + 4 * dp - iconPx) / 1.5f).coerceIn(0f, even)
    private val widest = ((width - 16 * dp - COLUMNS * iconPx) / (COLUMNS - 1)).coerceAtLeast(even)
    /** What the setting for the space between icons can be, in percent. */
    val across = kotlin.math.ceil(least / even * 100).toInt()..(widest / even * 100).toInt()
    private val step = iconPx + (even * across / 100).coerceIn(least, widest)
    /** Where the icons' columns start. */
    val edge = (width - COLUMNS * step) / 2

    // Widgets share the rows, so those never get too low for one. Closer rows move down, towards the thumb.
    private val lowest = maxOf(block + 4 * dp, 76 * dp).coerceAtMost(tallest)
    private val pitch = lowest + (tallest - lowest) * down / 100
    private val head = foot - ROWS * pitch

    /** Top left of an app's tile. */
    fun tile(col: Int, row: Int) = Offset(edge + col * step + (step - iconPx) / 2, head + row * pitch + (pitch - block) / 2)

    fun spot(item: Item): Offset {
        val at = if (item.icon) tile(item.col, item.row) + Offset(item.dx * step, item.dy * pitch)
        else Offset(13 * dp + (item.col + item.dx) * cell + side, head + (item.row + item.dy) * pitch + gap)
        if (!item.loose) return at
        // Rows and columns may have changed since it was put there. It always stays within reach.
        val full = size(item)
        return Offset(at.x.coerceIn(rim, maxOf(rim, width - rim - full.width)), at.y.coerceIn(top, maxOf(top, foot - if (item.icon) block else full.height)))
    }

    fun size(item: Item) = if (item.icon) Size(iconPx, iconPx) else size(item.w, item.h).let {
        if (!item.loose) it else Size((it.width + item.dw * cell).coerceIn(iconPx, width - 2 * rim), (it.height + item.dh * pitch).coerceIn(iconPx / 2, foot - top))
    }
    fun size(w: Int, h: Int) = Size(w * cell - 2 * side, h * pitch - 2 * gap)
    fun rect(item: Item) = Rect(spot(item), size(item))

    /** The cell for something this many cells big whose middle is at [center]. */
    fun nearest(center: Offset, w: Int, h: Int): Pair<Int, Int> {
        val wide = if (w == 1) step else cell
        val col = ((center.x - width / 2) / wide + COLUMNS / 2f - w / 2f).roundToInt().coerceIn(0, COLUMNS - w)
        val row = ((center.y - head) / pitch - h / 2f).roundToInt().coerceIn(0, ROWS - h)
        return col to row
    }

    /** How close to the screen's sides something without a grid can go. */
    val rim = 6 * dp

    /** [item] with this corner and size, wherever that is on the page. It still knows its nearest cell, to find back to the grid. */
    fun loose(item: Item, corner: Offset, full: Size): Item {
        val x = corner.x.coerceIn(rim, maxOf(rim, width - rim - full.width))
        val y = corner.y.coerceIn(top, maxOf(top, foot - if (item.icon) block else full.height))
        val (w, h) = if (item.icon) 1 to 1 else cells(full.width, full.height)
        val (col, row) = nearest(Offset(x + full.width / 2, y + full.height / 2), w, h)
        val on = item.snapped.copy(col = col, row = row, w = w, h = h)
        val from = spot(on)
        val small = size(on)
        return on.copy(
            dx = (x - from.x) / if (item.icon) step else cell, dy = (y - from.y) / pitch,
            dw = (full.width - small.width) / cell, dh = (full.height - small.height) / pitch,
        )
    }

    /** How many cells a widget of this size covers. */
    fun cells(wide: Float, tall: Float) =
        ((wide + 2 * side) / cell).roundToInt().coerceIn(1, COLUMNS) to ((tall + 2 * gap) / pitch).roundToInt().coerceIn(1, ROWS)

    /** The cells needed to show at least this much. */
    fun needs(wide: Int, tall: Int) =
        kotlin.math.ceil((wide + 2 * side) / cell - 0.15f).toInt().coerceIn(1, COLUMNS) to
            kotlin.math.ceil((tall + 2 * gap) / pitch - 0.15f).toInt().coerceIn(1, ROWS)

    // While editing, the pages shrink around this point. Zoom runs from 0 to 1.

    val pivot = Offset(width / 2, height * 0.3f)
    fun scale(zoom: Float) = 1f - SHRINK * zoom
    fun onPage(screen: Offset, zoom: Float) = pivot + (screen - pivot) / scale(zoom)
    fun onScreen(page: Offset, zoom: Float) = pivot + (page - pivot) * scale(zoom)
}
