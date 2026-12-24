package dev.sharknado55.serenitylauncher

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.ui.graphics.toArgb
import dev.sharknado55.serenitykit.*
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Notifications about tasks, the time, water and the timer. Android wakes [Alarms] at the right moment, also when the
 * launcher is not running. Each reminder sets the next one of its kind.
 */
object Reminders {
    const val TASKS = "tasks"
    const val TIME = "time"
    const val WATER = "water"
    const val TIMER = "timer"
    private const val RUNNING = "running"
    private val KINDS = listOf(TASKS, TIME, WATER)
    private const val AGAIN_MS = 15 * 60_000L

    /** Creates the channels and sets every alarm. Safe to call again at any time. */
    fun prepare(context: Context, store: Store = calm.store) {
        fun channel(id: String, name: String, about: String, importance: Int) =
            NotificationChannel(id, name, importance).apply { description = about; setShowBadge(false) }
        manager(context).createNotificationChannels(
            listOf(
                channel(TASKS, "To-do list", "What is still on your list", NotificationManager.IMPORTANCE_DEFAULT),
                channel(TIME, "Time check", "The time and what you were doing", NotificationManager.IMPORTANCE_DEFAULT),
                channel(WATER, "Water", "When it is time for a glass", NotificationManager.IMPORTANCE_DEFAULT),
                channel(TIMER, "Timer ended", "When the focus timer runs out", NotificationManager.IMPORTANCE_HIGH),
                channel(RUNNING, "Timer running", "The time left while the timer runs", NotificationManager.IMPORTANCE_LOW),
            ),
        )
        KINDS.forEach { schedule(context, it, store) }
        val end = store.timerEnd
        if (end > System.currentTimeMillis()) alarm(context, TIMER, end)
    }

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    fun allowed(context: Context) = manager(context).areNotificationsEnabled()

    private fun every(store: Store, kind: String) = when (kind) {
        TASKS -> store.remindTasks
        TIME -> store.remindTime
        else -> store.remindWater
    }

    fun schedule(context: Context, kind: String, store: Store = calm.store) {
        val every = every(store, kind)
        if (every <= 0) return context.getSystemService(AlarmManager::class.java).cancel(broadcast(context, kind))
        alarm(context, kind, next(LocalDateTime.now(), every, store.dayStart, store.dayEnd, aside(kind)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
    }

    /** Minutes past the step, so the three never arrive together. */
    private fun aside(kind: String) = when (kind) { TASKS -> 10L; WATER -> 20L; else -> 0L }

    /** The next moment that is a whole number of steps after the day's start, and not after its end. */
    fun next(now: LocalDateTime, every: Int, start: Int, end: Int, aside: Long = 0): LocalDateTime {
        val soon = now.plusSeconds(20)
        for (day in -1L..1L) {
            val first = now.toLocalDate().plusDays(day).atStartOfDay().plusHours(start.toLong())
            val last = first.plusHours((end - start).toLong())
            var at = first.plusMinutes(aside)
            while (!at.isAfter(last)) {
                if (at.isAfter(soon)) return at
                at = at.plusMinutes(every.toLong())
            }
        }
        return now.plusDays(1)
    }

    private fun alarm(context: Context, kind: String, at: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, broadcast(context, kind))
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, broadcast(context, kind))
    }

    private fun broadcast(context: Context, action: String, text: String = ""): PendingIntent = PendingIntent.getBroadcast(
        context, text.hashCode(), Intent(context, Alarms::class.java).setAction(action).putExtra("text", text),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // What they say

    fun show(context: Context, kind: String) = when (kind) {
        TASKS -> showTask(context)
        TIME -> showTime(context)
        WATER -> showWater(context)
        else -> Unit
    }

    private fun note(context: Context, channel: String, title: String, text: String) = Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_note).setContentTitle(title).setContentText(text).setAutoCancel(true).setShowWhen(false)
        .setColor(calm.wallpaper.accent.toArgb())
        .setContentIntent(
            PendingIntent.getActivity(
                context, channel.hashCode(),
                Intent(context, MainActivity::class.java).putExtra(MainActivity.OPEN, if (channel == TASKS) TASKS else "")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )

    private fun Notification.Builder.button(context: Context, name: String, action: String, text: String = "") =
        addAction(Notification.Action.Builder(null, name, broadcast(context, action, text)).build())

    private fun showTask(context: Context) {
        val store = calm.store
        val tasks = store.tasks
        if (tasks.isEmpty()) return manager(context).cancel(TASKS, 1)
        val at = if (store.remindAll) store.remindTurn % tasks.size else 0
        store.remindTurn = at + 1
        val task = tasks[at]
        val more = tasks.size - 1
        val text = store.steps(task)?.let { "Next step: ${it.left.first()}" }
            ?: when (more) { 0 -> "The only thing on your list"; 1 -> "And 1 other thing on your list"; else -> "And $more other things on your list" }
        manager(context).notify(TASKS, 1, note(context, TASKS, task, text).button(context, "Done", Alarms.FINISH, task).button(context, "In 15 minutes", Alarms.AGAIN).build())
    }

    private fun showTime(context: Context) {
        val now = LocalDateTime.now()
        val time = now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"))
        val task = calm.store.now
        val left = DayLeft.at(now).text
        // Old times are of no use, so it leaves by itself.
        manager(context).notify(TIME, 1, note(context, TIME, "It's $time", if (task.isEmpty()) left else "$left. You were on: $task").setTimeoutAfter(20 * 60_000L).build())
    }

    private fun showWater(context: Context) {
        val store = calm.store
        if (store.water >= store.waterGoal) return manager(context).cancel(WATER, 1)
        manager(context).notify(WATER, 1, note(context, WATER, "Time for some water", "${store.water} of ${store.waterGoal} glasses so far").button(context, "Drank one", Alarms.DRINK).build())
    }

    // The timer

    fun startTimer(context: Context, minutes: Int) {
        calm.store.timerMinutes = minutes
        runTimer(context, System.currentTimeMillis() + minutes * 60_000L)
    }

    /** Five more minutes, on top of what is left. */
    fun moreTime(context: Context) {
        val store = calm.store
        val now = System.currentTimeMillis()
        val left = (store.timerEnd - now).coerceAtLeast(0)
        store.timerMinutes = if (left == 0L) 5 else store.timerMinutes + 5
        runTimer(context, now + left + 5 * 60_000L)
    }

    private fun runTimer(context: Context, end: Long) {
        calm.store.timerEnd = end
        manager(context).cancel(TIMER, 1)
        alarm(context, TIMER, end)
        val task = calm.store.now
        manager(context).notify(
            RUNNING, 1,
            note(context, RUNNING, task.ifEmpty { "Focus timer" }, "Time left").setAutoCancel(false).setOngoing(true).setOnlyAlertOnce(true)
                .setShowWhen(true).setWhen(end).setUsesChronometer(true).setChronometerCountDown(true)
                .setTimeoutAfter(end - System.currentTimeMillis()).button(context, "5 more minutes", Alarms.MORE).button(context, "Stop", Alarms.STOP).build(),
        )
    }

    fun stopTimer(context: Context) {
        calm.store.timerEnd = 0
        context.getSystemService(AlarmManager::class.java).cancel(broadcast(context, TIMER))
        manager(context).cancel(RUNNING, 1)
        manager(context).cancel(TIMER, 1)
    }

    private fun timeUp(context: Context) {
        val store = calm.store
        // A longer time was set after this alarm.
        if (store.timerEnd == 0L || store.timerEnd > System.currentTimeMillis() + 2_000) return
        manager(context).cancel(RUNNING, 1)
        val task = store.now
        val note = note(context, TIMER, "Time's up", if (task.isEmpty()) "${store.timerMinutes} minutes are over" else "You were on: $task")
            .setCategory(Notification.CATEGORY_ALARM)
        if (task.isNotEmpty()) note.button(context, "It's done", Alarms.FINISH, task)
        manager(context).notify(TIMER, 1, note.button(context, "5 more minutes", Alarms.MORE).build())
    }

    fun handle(context: Context, intent: Intent) {
        val store = calm.store
        when (val action = intent.action) {
            TASKS, TIME, WATER -> { show(context, action); schedule(context, action) }
            TIMER -> timeUp(context)
            Alarms.FINISH -> {
                val task = intent.getStringExtra("text").orEmpty()
                if (task in store.tasks) store.finish(task)
                manager(context).cancel(TASKS, 1)
                if (store.timerEnd != 0L && store.timerEnd <= System.currentTimeMillis()) stopTimer(context)
            }
            Alarms.AGAIN -> {
                manager(context).cancel(TASKS, 1)
                alarm(context, TASKS, System.currentTimeMillis() + AGAIN_MS)
            }
            Alarms.DRINK -> { store.water += 1; manager(context).cancel(WATER, 1) }
            Alarms.MORE -> moreTime(context)
            Alarms.STOP -> stopTimer(context)
            // The phone restarted, its clock was changed or the app was updated. Alarms are gone or wrong then.
            else -> prepare(context)
        }
    }
}

class Alarms : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminders.handle(context.applicationContext, intent)

    companion object {
        const val FINISH = "finish"
        const val AGAIN = "again"
        const val DRINK = "drink"
        const val MORE = "more"
        const val STOP = "stop"
    }
}
