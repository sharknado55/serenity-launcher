package dev.sharknado55.serenitylauncher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Instances
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class Event(val title: String, val start: Long) {
    fun countdown(now: Long): String {
        val minutes = ((start - now + 59_999) / 60_000).toInt()
        return when {
            minutes <= 0 -> "$title now"
            minutes == 1 -> "$title in 1 minute"
            minutes < 60 -> "$title in $minutes minutes"
            minutes < 120 -> "$title in 1 hour" + if (minutes > 60) " ${minutes - 60} min" else ""
            else -> "$title in ${minutes / 60} hours"
        }
    }
}

/** One line in the calendar widget. [time] is null for an event that lasts all day. */
class Plan(val title: String, val day: LocalDate, val time: LocalTime?, val start: Long)

object Agenda {
    private const val DAY = 86_400_000L

    fun allowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** The next timed event in the coming day. One that began in the last 5 minutes still counts. */
    fun next(context: Context): Event? {
        if (!allowed(context)) return null
        val now = System.currentTimeMillis()
        val uri = Instances.CONTENT_URI.buildUpon().let {
            ContentUris.appendId(it, now - 5 * 60_000)
            ContentUris.appendId(it, now + DAY)
            it.build()
        }
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(Instances.TITLE, Instances.BEGIN),
                "${Instances.ALL_DAY} = 0 AND ${Instances.VISIBLE} = 1 AND ${Instances.BEGIN} >= ?",
                arrayOf((now - 5 * 60_000).toString()),
                "${Instances.BEGIN} ASC",
            )?.use { if (it.moveToFirst()) Event(it.getString(0).orEmpty().ifBlank { "Event" }, it.getLong(1)) else null }
        }.getOrNull()
    }

    /** Events from today on, for this many days, in order. */
    fun coming(context: Context, days: Int): List<Plan> {
        if (!allowed(context)) return emptyList()
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val uri = Instances.CONTENT_URI.buildUpon().let {
            ContentUris.appendId(it, now)
            ContentUris.appendId(it, now + days * DAY)
            it.build()
        }
        return runCatching {
            context.contentResolver.query(
                uri, arrayOf(Instances.TITLE, Instances.BEGIN, Instances.ALL_DAY), "${Instances.VISIBLE} = 1", null, "${Instances.BEGIN} ASC",
            )?.use {
                buildList {
                    while (it.moveToNext()) {
                        val start = it.getLong(1)
                        val whole = it.getInt(2) == 1
                        // Android stores all-day events in UTC.
                        val at = Instant.ofEpochMilli(start).atZone(if (whole) ZoneOffset.UTC else ZoneId.systemDefault())
                        val day = at.toLocalDate()
                        if (whole && day < today || day >= today.plusDays(days.toLong())) continue
                        add(Plan(it.getString(0).orEmpty().ifBlank { "Event" }, maxOf(day, today), if (whole) null else at.toLocalTime(), start))
                    }
                }.sortedWith(compareBy({ it.day }, { it.time ?: LocalTime.MIN })).distinctBy { listOf(it.title, it.day, it.time) }
            }
        }.getOrNull().orEmpty()
    }
}
