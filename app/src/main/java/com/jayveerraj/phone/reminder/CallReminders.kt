package com.jayveerraj.phone.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.edit
import com.jayveerraj.phone.data.Numbers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** The choices of "Remind me": how long until Phone reminds you to call back. */
enum class RemindIn(val minutes: Long) {
    MINUTES_15(15),
    HOUR_1(60),
    HOURS_3(180),
}

/** A reminder to call [number] back at [at] (System.currentTimeMillis based). */
data class CallReminder(
    val id: Long,
    val number: String,
    /** The contact's name when the reminder was set; null for numbers that aren't contacts. */
    val name: String?,
    val at: Long,
)

/** Logic with no Android dependency (besides org.json), so it can be unit tested on the JVM. */
object Reminders {
    fun dueAt(now: Long, after: RemindIn): Long = now + after.minutes * 60_000

    /** Ids are creation times, nudged past existing ones so two reminders set in the same millisecond differ. */
    fun nextId(existing: List<CallReminder>, now: Long): Long = maxOf(now, (existing.maxOfOrNull { it.id } ?: 0) + 1)

    /** Adds [reminder], replacing an earlier one for the same number: one reminder per caller, soonest first. */
    fun add(existing: List<CallReminder>, reminder: CallReminder): List<CallReminder> =
        (existing.filterNot { Numbers.same(it.number, reminder.number) } + reminder).sortedBy { it.at }

    fun encode(reminders: List<CallReminder>): String {
        val array = JSONArray()
        reminders.forEach { r ->
            array.put(
                JSONObject()
                    .put("id", r.id)
                    .put("number", r.number)
                    .put("name", r.name ?: "")
                    .put("at", r.at)
            )
        }
        return array.toString()
    }

    /** The stored reminders; entries without a number or time are skipped, unreadable data gives none. */
    fun decode(json: String?): List<CallReminder> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) { i -> array.optJSONObject(i) }.mapNotNull { o ->
                val number = o?.optString("number").orEmpty()
                val at = o?.optLong("at") ?: 0
                if (o == null || number.isBlank() || at <= 0) return@mapNotNull null
                CallReminder(
                    id = o.optLong("id", at),
                    number = number,
                    name = o.optString("name").takeIf { it.isNotBlank() },
                    at = at,
                )
            }.sortedBy { it.at }
        }.getOrDefault(emptyList())
    }
}

/**
 * The pending call back reminders, kept in SharedPreferences so they outlive a reboot, and their
 * alarms. Alarms are inexact (no exact-alarm permission). Each reminder gets two:
 * - [AlarmManager.setWindow] fires within 10 minutes of the time while the phone is awake, where a
 *   plain inexact alarm may come up to an hour late on Android 12+;
 * - [AlarmManager.setAndAllowWhileIdle] also fires in Doze, where window alarms wait for the
 *   next maintenance window.
 * Whichever comes first shows the notification and removes the reminder, cancelling the other.
 */
class CallReminders(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val _items = MutableStateFlow(Reminders.decode(prefs.getString(KEY, null)))
    val items: StateFlow<List<CallReminder>> = _items.asStateFlow()

    /** Reminds to call [number] back after [after]; replaces an earlier reminder for the same number. */
    @Synchronized
    fun add(number: String, name: String?, after: RemindIn, now: Long = System.currentTimeMillis()): CallReminder {
        val current = _items.value
        val reminder = CallReminder(Reminders.nextId(current, now), number, name, Reminders.dueAt(now, after))
        current.filter { Numbers.same(it.number, number) }.forEach(::cancelAlarms)
        save(Reminders.add(current, reminder))
        schedule(reminder)
        return reminder
    }

    fun get(id: Long): CallReminder? = _items.value.firstOrNull { it.id == id }

    @Synchronized
    fun remove(id: Long) {
        val reminder = get(id) ?: return
        cancelAlarms(reminder)
        save(_items.value - reminder)
    }

    /** Sets the alarms again: after a reboot (Android forgets them) or a force stop. Overdue reminders fire right away. */
    fun rescheduleAll() = _items.value.forEach(::schedule)

    private fun schedule(reminder: CallReminder) {
        val at = maxOf(reminder.at, System.currentTimeMillis())
        runCatching {
            alarms.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MS, alarm(reminder, REQUEST_WINDOW))
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(reminder, REQUEST_IDLE))
        }
    }

    private fun cancelAlarms(reminder: CallReminder) {
        alarms.cancel(alarm(reminder, REQUEST_WINDOW))
        alarms.cancel(alarm(reminder, REQUEST_IDLE))
    }

    private fun alarm(reminder: CallReminder, request: Int): PendingIntent = PendingIntent.getBroadcast(
        appContext, request,
        Intent(appContext, ReminderReceiver::class.java)
            .setAction(ReminderReceiver.ACTION_FIRE)
            // The data makes each reminder's PendingIntent distinct.
            .setData(Uri.fromParts(ReminderReceiver.SCHEME, reminder.id.toString(), null))
            .putExtra(ReminderReceiver.EXTRA_ID, reminder.id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun save(items: List<CallReminder>) {
        prefs.edit { putString(KEY, Reminders.encode(items)) }
        _items.value = items
    }

    private companion object {
        const val KEY = "items"
        const val WINDOW_MS = 10 * 60_000L
        const val REQUEST_WINDOW = 0
        const val REQUEST_IDLE = 1
    }
}
