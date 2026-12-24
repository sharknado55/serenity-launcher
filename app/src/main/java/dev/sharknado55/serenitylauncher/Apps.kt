package dev.sharknado55.serenitylauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

val CATEGORIES = listOf("Chat", "Social", "Games", "Media", "Tools")

data class App(val label: String, val component: ComponentName, val category: String) {
    val key: String get() = component.flattenToString()
    val pkg: String get() = component.packageName
}

private val CHAT = listOf("whatsapp", "telegram", "discord", "messaging", "messenger", "dialer",
    "contacts", "android.gm", "mms", "com.iMe.", "signal")
private val SOCIAL = listOf("instagram", "facebook.katana", "reddit", "twitter", "snapchat",
    "musically", "tiktok", "pinterest", "barcelona")
private val MEDIA = listOf("youtube", "spotify", "photos", "gallery", "camera", "netflix", "music",
    "video", "vlc")

fun loadApps(context: Context, store: Store): List<App> {
    val pm = context.packageManager
    val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(main, 0)
        .filter { it.activityInfo.packageName != context.packageName }
        .map {
            val info = it.activityInfo
            App(
                it.loadLabel(pm).toString(),
                ComponentName(info.packageName, info.name),
                store.category(info.packageName) ?: guessCategory(info.applicationInfo),
            )
        }
        .sortedBy { it.label.lowercase() }
}

private fun guessCategory(info: ApplicationInfo): String {
    val pkg = info.packageName
    fun matches(list: List<String>) = list.any { pkg.contains(it, ignoreCase = true) }
    return when {
        matches(CHAT) -> "Chat"
        matches(SOCIAL) -> "Social"
        matches(MEDIA) -> "Media"
        info.category == ApplicationInfo.CATEGORY_GAME -> "Games"
        info.category == ApplicationInfo.CATEGORY_SOCIAL -> "Social"
        info.category == ApplicationInfo.CATEGORY_AUDIO ||
            info.category == ApplicationInfo.CATEGORY_VIDEO ||
            info.category == ApplicationInfo.CATEGORY_IMAGE -> "Media"
        else -> "Tools"
    }
}

/** Icons from the chosen pack, or null where the pack has none. */
class IconPack(private val context: Context, private val pack: String) {
    private val names: Map<String, String> = if (pack.isEmpty()) emptyMap() else
        runCatching { readAppFilter() }.getOrDefault(emptyMap())

    fun icon(app: App): Drawable? {
        val name = names["ComponentInfo{${app.pkg}/${app.component.className}}"]
            ?: names.entries.firstOrNull { it.key.startsWith("ComponentInfo{${app.pkg}/") }?.value
            ?: return null
        return runCatching {
            val res = context.packageManager.getResourcesForApplication(pack)
            @Suppress("DiscouragedApi")
            val id = res.getIdentifier(name, "drawable", pack)
            if (id == 0) null else res.getDrawable(id, null)
        }.getOrNull()
    }

    @Suppress("DiscouragedApi")
    private fun readAppFilter(): Map<String, String> {
        val res = context.packageManager.getResourcesForApplication(pack)
        val xmlId = res.getIdentifier("appfilter", "xml", pack)
        val parser: XmlPullParser = if (xmlId != 0) {
            res.getXml(xmlId)
        } else {
            XmlPullParserFactory.newInstance().newPullParser().apply {
                setInput(res.assets.open("appfilter.xml"), null)
            }
        }
        val map = HashMap<String, String>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name != "item") continue
            val component = parser.getAttributeValue(null, "component") ?: continue
            val drawable = parser.getAttributeValue(null, "drawable") ?: continue
            map[component] = drawable
        }
        return map
    }
}

/** Installed icon packs as (package, label). */
fun iconPacks(context: Context): List<Pair<String, String>> {
    val pm = context.packageManager
    return listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME")
        .flatMap { pm.queryIntentActivities(Intent(it), 0) }
        .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
        .distinctBy { it.first }
        .sortedBy { it.second.lowercase() }
}

/**
 * Apps matching what was typed, best first. Forgives typos and prefers apps that get used.
 * Lower scores are better: 0 starts with it, 1 has a word starting with it, 2 contains it, 3+ is a near miss.
 */
fun search(apps: List<App>, typed: String, launches: (String) -> Int, most: Int = 4): List<App> {
    val query = typed.trim().lowercase()
    if (query.isEmpty()) return apps.sortedByDescending { launches(it.key) }.take(most)
    return apps.mapNotNull { app ->
        val name = app.label.lowercase()
        val score = when {
            name.startsWith(query) -> 0
            name.split(' ', '-', '.').any { it.startsWith(query) } -> 1
            name.contains(query) -> 2
            query.length < 3 -> return@mapNotNull null
            else -> {
                val misses = typos(query, name)
                if (misses > maxOf(1, query.length / 3)) return@mapNotNull null
                2 + misses
            }
        }
        app to score
    }.sortedWith(compareBy({ it.second }, { -launches(it.first.key) }, { it.first.label.length }))
        .take(most).map { it.first }
}

/** Edits needed to turn the query into the start of the name. */
fun typos(query: String, name: String): Int {
    var previous = IntArray(name.length + 1) { it }
    for (i in 1..query.length) {
        val row = IntArray(name.length + 1)
        row[0] = i
        for (j in 1..name.length) {
            val change = if (query[i - 1] == name[j - 1]) 0 else 1
            row[j] = minOf(previous[j] + 1, row[j - 1] + 1, previous[j - 1] + change)
        }
        previous = row
    }
    return previous.min()
}
