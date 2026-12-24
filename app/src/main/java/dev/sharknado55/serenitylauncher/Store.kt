package dev.sharknado55.serenitylauncher

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** What a gesture on an icon does. */
enum class Swipe(val title: String, val x: Int, val y: Int) {
    Up("Swipe up", 0, -1), Down("Swipe down", 0, 1), Left("Swipe left", -1, 0), Right("Swipe right", 1, 0), Twice("Double tap", 0, 0)
}

/** [ref] is an app's component, "package/shortcut id", or the components in a small folder split by commas. */
data class Act(val kind: String, val ref: String, val label: String = "") {
    companion object {
        const val APP = "app"
        const val SHORTCUT = "shortcut"
        const val FOLDER = "folder"
    }
}

/** Every user choice. Each property is saved on write and redraws whatever reads it. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("calm", Context.MODE_PRIVATE)

    private inner class Saved<T>(
        private val key: String,
        first: T,
        private val write: SharedPreferences.Editor.(String, T) -> Unit,
    ) : ReadWriteProperty<Any?, T> {
        private val state = mutableStateOf(first)
        override fun getValue(thisRef: Any?, property: KProperty<*>) = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            if (value == state.value) return
            state.value = value
            prefs.edit().apply { write(key, value) }.apply()
        }
    }

    private fun int(key: String, default: Int) =
        Saved(key, prefs.getInt(key, default)) { k, v -> putInt(k, v) }

    private fun flag(key: String, default: Boolean) =
        Saved(key, prefs.getBoolean(key, default)) { k, v -> putBoolean(k, v) }

    private fun long(key: String) =
        Saved(key, prefs.getLong(key, 0L)) { k, v -> putLong(k, v) }

    private fun text(key: String, default: String) =
        Saved(key, prefs.getString(key, default)!!) { k, v -> putString(k, v) }

    private fun lines(key: String) =
        Saved(key, prefs.getString(key, "")!!.lines().filter { it.isNotEmpty() }) { k, v ->
            putString(k, v.joinToString("\n"))
        }

    // Look
    var glass by flag("look.glass", true)
    /** Liquid glass instead of frosted. Only Android 13 and later can draw it, see [Wallpaper.liquid]. */
    var liquid by flag("look.liquid", true)
    var blur by int("look.blur", 14)
    var strength by int("look.strength", 13)
    /** Liquid glass has its own numbers, from 0 to 100, so both kinds keep their look. */
    var bend by int("lens.bend", 50)
    var rim by int("lens.rim", 50)
    var vivid by int("lens.vivid", 25)
    var split by int("lens.split", 25)
    var shine by int("lens.shine", 50)
    var mist by int("lens.mist", 0)
    var milk by int("lens.milk", 5)
    var radius by int("look.radius", 24)
    var iconSize by int("look.iconSize", 72)
    /** Space between icons, in percent of what spreads them evenly over the screen. */
    var across by int("look.across", 100)
    var down by int("look.down", 100)
    /** How much of its tile a glyph fills, in percent. */
    var symbol by int("look.symbol", 60)
    /** What icons are made of: 0 glass, 1 light and 2 dark tiles in the accent colour, see [Tones]. */
    var tiles by int("look.tiles", 0)
    /** 0 means "take it from the wallpaper". */
    var accent by int("look.accent", 0)
    /** Names from [Lettering], or [Lettering.OWN]. An empty clock font is the same as the rest. */
    var font by text("look.font", Lettering.Flex.name)
    var clockFont by text("look.clockFont", "")
    /** The user's own font: the name of the file kept here, and what it was called. */
    var ownFont by text("look.ownFont", "")
    var ownFontName by text("look.ownFontName", "")
    /** Added to the weight of every text. */
    var weight by int("look.weight", 0)
    var textSize by int("look.textSize", 100)
    /** Package name of the chosen icon pack, or "" for none. */
    var iconPack by text("iconPack", "")

    // Home
    var clockFirst by flag("home.clockFirst", false)
    var labels by flag("home.labels", false)
    var drawerLabels by flag("drawer.labels", true)
    var showEvent by flag("home.event", true)
    var dim by int("home.dim", 0)
    /** Darkens a bright wallpaper by itself, so white words can be read on it. */
    var shade by flag("home.shade", true)
    /** Android's number for the wallpaper we set last, and which of ours it is. */
    var wallId by int("wall.id", 0)
    var wallName by text("wall.name", "")
    /** The question about the home app is still to come. A new wallpaper can restart the launcher before it. */
    var offerHome by flag("home.offer", false)
    var now by text("home.now", "")
    var also by lines("home.also")

    // Search
    /** A swipe down on home opens the search, otherwise the notifications. */
    var pullSearch by flag("search.pull", true)
    /** How many apps are there before anything is typed. */
    var searchApps by int("search.apps", 8)
    var searchShortcuts by flag("search.shortcuts", true)
    private var placeNames by text("search.places", "Google,YouTube,Play,Maps")
    var places: List<Place>
        get() = placeNames.split(',').let { names -> Place.entries.filter { it.name in names } }
        set(value) { placeNames = value.joinToString(",") { it.name } }

    // Focus
    var pauseSeconds by int("pauseSeconds", 10)
    var askReason by flag("focus.reason", true)
    var showAway by flag("focus.away", true)
    var distracting: Set<String> by Saved(
        "distracting",
        prefs.getStringSet("distracting", setOf("com.instagram.android"))!!.toSet(),
    ) { k, v -> putStringSet(k, v) }

    // Motion
    var speed by int("motion.speed", 100)
    var haptics by flag("motion.haptics", true)

    var welcomed by flag("welcomed", false)
    var askedNotices by flag("askedNotices", false)

    /** Everything on home. Null until the first run has placed some apps. */
    var items: List<Item>? by Saved(
        "items",
        prefs.getString("items", null)?.lines()?.mapNotNull(Item::read),
    ) { k, v -> putString(k, v?.joinToString("\n") { it.save() }) }
    var pages by int("home.pages", 1)
    /** The page the home button opens. */
    var homePage by int("home.main", 0)
    /** The page after the last one is the first again. */
    var endless by flag("home.endless", false)
    /** Things on home line up in cells. Without it they stay where they are dropped, also over each other. */
    var snap by flag("home.snap", true)
    /** "latitude|longitude|name", or empty until a city is chosen. */
    var weatherPlace by text("weather.place", "")
    /** The place follows the phone. */
    var weatherAuto by flag("weather.auto", false)
    var weatherFahrenheit by flag("weather.fahrenheit", (context.getSystemService(android.telephony.TelephonyManager::class.java)?.simCountryIso?.uppercase()?.ifEmpty { null } ?: java.util.Locale.getDefault().country) in listOf("US", "LR", "KY", "BS", "BZ", "PW", "FM", "MH"))
    /** Whether saved setups hold gestures, and bring them back. */
    var setupGestures by flag("setups.gestures", true)

    private var lastId by int("home.lastId", 0)
    fun newId(): Int = ++lastId

    private val texts = HashMap<String, androidx.compose.runtime.MutableState<String>>()
    private fun kept(key: String) = texts.getOrPut(key) { mutableStateOf(prefs.getString(key, "")!!) }
    private fun keep(key: String, text: String) {
        kept(key).value = text
        prefs.edit().putString(key, text).apply()
    }

    /** What a widget keeps for itself: a note's text, a clock's style, a routine's lines, a countdown's "date|name". */
    fun note(id: Int): androidx.compose.runtime.State<String> = kept("note:$id")
    fun setNote(id: Int, text: String) = keep("note:$id", text)

    /** What was changed on a widget's page, as "Title=0;Days=1". Only what differs from the start is kept. */
    fun options(id: Int): String = kept("options:$id").value
    fun setOptions(id: Int, text: String) = keep("options:$id", text)
    fun option(id: Int, option: Option): Int =
        options(id).split(';').firstOrNull { it.substringBefore('=') == option.name }?.substringAfter('=')?.toIntOrNull() ?: option.first
    fun setOption(id: Int, option: Option, value: Int) {
        val rest = options(id).split(';').filter { it.isNotEmpty() && it.substringBefore('=') != option.name }
        setOptions(id, (if (value == option.first) rest else rest + "${option.name}=$value").joinToString(";"))
    }

    // The day. A new one starts at four at night, so a late evening still counts as today.

    fun today(): LocalDate = LocalDateTime.now().minusHours(4).toLocalDate()

    /** The hours reminders may use. An end past 24 is after midnight. */
    var dayStart by int("day.start", 8)
    var dayEnd by int("day.end", 23)

    /** What a routine has ticked today. */
    fun ticked(id: Int): Set<String> = kept("done:$id").value.split('\n').let { if (it[0] == today().toString()) it.drop(1).toSet() else emptySet() }

    fun tick(id: Int, line: String) {
        val now = ticked(id)
        val on = line !in now
        keep("done:$id", (listOf(today().toString()) + if (on) now + line else now - line).joinToString("\n"))
        if (on) log(line) else unlog(line)
    }

    private var waterLog by text("water.today", "")
    var waterGoal by int("water.goal", 8)
    var waterMl by int("water.ml", 250)
    /** Glasses today. */
    var water: Int
        get() = waterLog.split('|').let { if (it[0] == today().toString()) it[1].toInt() else 0 }
        set(glasses) { waterLog = "${today()}|${glasses.coerceAtLeast(0)}" }

    // Tasks

    /** Every open task, the one to do now first. */
    var tasks: List<String>
        get() = (listOf(now) + also).filter { it.isNotEmpty() }
        set(all) {
            now = all.firstOrNull().orEmpty()
            also = all.drop(1)
        }

    /** The small steps left of a task, and how many are done. */
    class Steps(val done: Int, val left: List<String>)

    private var stepLines by lines("tasks.steps")
    fun steps(task: String): Steps? = stepLines.firstOrNull { it.startsWith("$task\t") }?.split('\t')
        ?.let { Steps(it[1].toIntOrNull() ?: 0, it.drop(2)) }?.takeIf { it.left.isNotEmpty() }
    fun setSteps(task: String, done: Int, left: List<String>) {
        val rest = stepLines.filter { !it.startsWith("$task\t") }
        stepLines = if (left.isEmpty() || task.isEmpty()) rest else rest + (listOf(task, "$done") + left.map { it.replace('\t', ' ') }).joinToString("\t")
    }

    fun finish(task: String) { log(task); drop(task) }

    fun drop(task: String) {
        tasks = tasks - task
        setSteps(task, 0, emptyList())
    }

    /** Ticks the next small step, and the task with its last one. */
    fun finishStep(task: String) {
        val steps = steps(task) ?: return finish(task)
        log(steps.left.first())
        if (steps.left.size == 1) finish(task) else setSteps(task, steps.done + 1, steps.left.drop(1))
    }

    fun rename(old: String, new: String) {
        if (old == new) return
        val steps = steps(old)
        setSteps(old, 0, emptyList())
        if (steps != null) setSteps(new, steps.done, steps.left)
        val at = tasks.indexOf(old)
        if (at >= 0) tasks = tasks.toMutableList().apply { set(at, new) }
    }

    /** Thoughts written down to sort out later, newest first. */
    var thoughts by lines("thoughts")

    private var doneLines by lines("done.log")
    private fun dayOf(line: String) = line.substringBefore('|')
    /** What was finished today, newest first. */
    val doneToday: List<String> get() = today().toString().let { day -> doneLines.filter { dayOf(it) == day }.map { it.substringAfter('|') }.reversed() }
    fun log(text: String) { doneLines = (doneLines + "${today()}|$text").takeLast(200) }
    fun unlog(text: String) {
        val at = doneLines.lastIndexOf("${today()}|$text")
        if (at >= 0) doneLines = doneLines.filterIndexed { i, _ -> i != at }
    }

    // The timer. An end in the past means it ran out and nobody has said so yet. 0 is off.

    var timerEnd by long("timer.end")
    var timerMinutes by int("timer.minutes", 25)

    // Reminders, in minutes between them. 0 is off.

    var remindTasks by int("remind.tasks", 180)
    var remindTime by int("remind.time", 0)
    var remindWater by int("remind.water", 0)
    /** Go through the whole list instead of only naming the one thing. */
    var remindAll by flag("remind.all", false)
    var remindTurn by int("remind.turn", 0)

    /** The widget being added while another app asks its questions: "number|page|w|h". */
    var pendingWidget by text("home.pendingWidget", "")

    /** The setup being exported while a place for it is chosen. */
    var exporting by text("setups.exporting", "")

    /** The photo widget a picture is being chosen for. */
    var photoFor by int("home.photoFor", 0)

    /** Gestures by app component. */
    var gestures: Map<String, Map<Swipe, Act>> by Saved(
        "gestures",
        prefs.getString("gestures", "")!!.lines().mapNotNull { line ->
            val part = line.split('|', limit = 5)
            val swipe = Swipe.entries.firstOrNull { it.name == part.getOrNull(1) }
            if (part.size < 5 || swipe == null) null else Triple(part[0], swipe, Act(part[2], part[3], part[4]))
        }.groupBy({ it.first }, { it.second to it.third }).mapValues { it.value.toMap() },
    ) { k, v ->
        putString(k, v.entries.joinToString("\n") { (key, acts) ->
            acts.entries.joinToString("\n") { (swipe, act) -> "$key|${swipe.name}|${act.kind}|${act.ref}|${act.label}" }
        })
    }

    fun setGesture(key: String, swipe: Swipe, act: Act?) {
        val acts = gestures[key].orEmpty().let { if (act == null) it - swipe else it + (swipe to act) }
        gestures = if (acts.isEmpty()) gestures - key else gestures + (key to acts)
    }

    /** Version 0.2's icons as (component, page, column, row from the bottom). Used once to fill the new grid. */
    val oldSpots: List<Item>?
        get() = prefs.getString("spots", null)?.lines()?.mapNotNull {
            val part = it.split('|')
            if (part.size == 4) Item(0, Kind.APP, part[0], part[1].toInt(), part[2].toInt(), part[3].toInt()) else null
        }

    /** The flat app list version 0.1 kept, used once to fill the new grid. */
    val oldHome: List<String>
        get() = prefs.getString("home", null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()

    fun category(pkg: String): String? = prefs.getString("cat:$pkg", null)
    fun setCategory(pkg: String, category: String) = prefs.edit().putString("cat:$pkg", category).apply()

    fun launches(key: String) = prefs.getInt("count:$key", 0)
    fun countLaunch(key: String) = prefs.edit().putInt("count:$key", launches(key) + 1).apply()

    fun opensToday(pkg: String): Int =
        if (prefs.getString("day:$pkg", null) == LocalDate.now().toString()) prefs.getInt("opens:$pkg", 0) else 0

    fun recordOpen(pkg: String) {
        val next = opensToday(pkg) + 1
        prefs.edit().putString("day:$pkg", LocalDate.now().toString()).putInt("opens:$pkg", next).apply()
    }

    /** The last few reasons given for an app, newest first. */
    fun reasons(pkg: String): List<String> =
        prefs.getString("reasons:$pkg", "")!!.lines().filter { it.isNotEmpty() }

    fun addReason(pkg: String, reason: String) = prefs.edit()
        .putString("reasons:$pkg", (listOf(reason) + reasons(pkg)).distinct().take(3).joinToString("\n"))
        .apply()

    fun lastStay(pkg: String) = prefs.getInt("stay:$pkg", 0)

    // How long a paused app has kept the user. Saved, so it survives the launcher being killed.

    class Away(val pkg: String, val reason: String, val minutes: Int)

    fun leaveFor(pkg: String, reason: String) = prefs.edit()
        .putString("away.pkg", pkg).putString("away.reason", reason)
        .putLong("away.spent", 0).putLong("away.since", System.currentTimeMillis())
        .apply()

    /** Time with the screen off does not count. */
    fun screen(on: Boolean) {
        if (prefs.getString("away.pkg", null) == null) return
        val since = prefs.getLong("away.since", 0)
        val now = System.currentTimeMillis()
        if (on && since == 0L) prefs.edit().putLong("away.since", now).apply()
        if (!on && since != 0L) prefs.edit()
            .putLong("away.spent", prefs.getLong("away.spent", 0) + now - since)
            .putLong("away.since", 0).apply()
    }

    fun comeBack(): Away? {
        val pkg = prefs.getString("away.pkg", null) ?: return null
        screen(on = false)
        val minutes = (prefs.getLong("away.spent", 0) / 60_000).toInt()
        val away = Away(pkg, prefs.getString("away.reason", "")!!, minutes)
        prefs.edit().remove("away.pkg").putInt("stay:$pkg", minutes).apply()
        return away
    }
}
