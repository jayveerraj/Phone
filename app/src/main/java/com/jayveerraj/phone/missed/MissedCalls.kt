package com.jayveerraj.phone.missed

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.net.Uri
import android.provider.CallLog.Calls
import android.telecom.TelecomManager
import androidx.core.graphics.createBitmap
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.CallEntry
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.telecom.Notifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The unread missed calls the notification shows. */
data class MissedCallsSummary(
    val count: Int,
    /** The newest missed call. */
    val latest: CallEntry,
    /** The newest call of each caller, newest first; hidden callers count as one caller. */
    val callers: List<CallEntry>,
) {
    /** The number to call back or message: set when every call came from the same caller, who isn't hidden. */
    val singleCaller: String? get() = callers.singleOrNull()?.takeUnless { MissedCallsLogic.hidden(it) }?.number
}

/** Logic with no Android dependency (besides constants), so it can be unit tested on the JVM. */
object MissedCallsLogic {
    /**
     * What to show for Telecom's [count] and [number] (the extras of
     * ACTION_SHOW_MISSED_CALLS_NOTIFICATION; [count] is -1 when missing) and the [unread] missed
     * calls in the call log, newest first; null when there's nothing to show.
     *
     * The call log decides whenever it can be read: Telecom also counts calls a screening app
     * blocked but asked to be notified about (logged as BLOCKED_TYPE: not missed calls), and calls
     * marked read elsewhere since. Without call log access ([unread] null) only the extras are left.
     */
    fun summary(count: Int, number: String?, unread: List<CallEntry>?, now: Long): MissedCallsSummary? {
        if (count == 0) return null
        if (unread == null) {
            if (count < 1) return null
            val known = count == 1 && !number.isNullOrBlank()
            val latest = CallEntry(
                id = 0, number = if (known) number.orEmpty() else "", cachedName = null, type = Calls.MISSED_TYPE,
                date = now, durationSeconds = 0, accountId = null,
                presentation = if (known) Calls.PRESENTATION_ALLOWED else Calls.PRESENTATION_UNKNOWN,
            )
            return MissedCallsSummary(count, latest, if (count == 1) listOf(latest) else emptyList())
        }
        val missed = unread.filter { it.type == Calls.MISSED_TYPE }
        val latest = missed.firstOrNull() ?: return null
        val callers = missed.distinctBy { if (hidden(it)) "" else Numbers.key(it.number).ifEmpty { it.number } }
        return MissedCallsSummary(missed.size, latest, callers)
    }

    fun hidden(entry: CallEntry): Boolean = entry.number.isBlank() || entry.presentation != Calls.PRESENTATION_ALLOWED
}

/**
 * Phone's missed-call notification. Telecom leaves it to the default phone app when that app has
 * a receiver for ACTION_SHOW_MISSED_CALLS_NOTIFICATION ([MissedCallReceiver]) and sends that
 * broadcast after every missed call, with the count since they were last cleared; after a restart
 * once per unread missed call (counts 1, 2, ...); and with count 0 when they are cleared.
 *
 * Marking them read in the call log is then up to Phone too: for such a dialer, Telecom's
 * cancelMissedCallsNotification only resets its count and sends count 0.
 */
class MissedCalls(context: Context) {
    private val appContext = context.applicationContext
    private val notifications = context.getSystemService(NotificationManager::class.java)

    /** One at a time, in order: a "count 0" handled after a newer missed call would hide that call. */
    private val serial = Dispatchers.IO.limitedParallelism(1)

    /** The call log id of the newest call the notification showed, to vibrate only for new calls. */
    private var shownLatest: Long? = null

    /** Shows, updates or removes the notification for the extras of Telecom's broadcast. */
    suspend fun show(count: Int, number: String?) = withContext(serial) {
        val unread = if (count != 0) unread() else emptyList()
        val summary = MissedCallsLogic.summary(count, number, unread, System.currentTimeMillis())
        if (summary == null) {
            shownLatest = null
            notifications.cancel(Notifications.ID_MISSED)
            return@withContext
        }
        val app = appContext.app
        val single = summary.count == 1 && !MissedCallsLogic.hidden(summary.latest)
        val caller = if (single) app.contacts.lookup(summary.latest.number) else null
        val spam = if (single && caller == null) {
            app.spamWall.refresh()
            app.spamWall.labelFor(summary.latest.number)
        } else {
            null
        }
        val names = summary.callers.take(MAX_NAMES).map { call ->
            if (MissedCallsLogic.hidden(call)) appContext.getString(R.string.unknown_caller)
            else app.contacts.lookup(call.number)?.name ?: call.cachedName ?: Messaging.format(appContext, call.number)
        }
        val photo = caller?.photo?.let(::circlePhoto)
        // Without the call log every broadcast is a new call (id 0).
        val newCall = summary.latest.id == 0L || summary.latest.id != shownLatest
        shownLatest = summary.latest.id
        runCatching {
            notifications.notify(
                Notifications.ID_MISSED,
                Notifications.missedCalls(appContext, summary, names, caller, spam, photo, newCall),
            )
        }
    }

    /**
     * Marks the missed calls read and removes the notification: Recents was opened, or the
     * notification was acted on or swiped away.
     */
    @SuppressLint("MissingPermission") // cancelMissedCallsNotification is allowed for the default phone app.
    suspend fun clear() = withContext(serial) {
        val marked = markRead()
        val showing = notifications.activeNotifications.any { it.id == Notifications.ID_MISSED }
        shownLatest = null
        notifications.cancel(Notifications.ID_MISSED)
        // Resets Telecom's count, so the next missed call counts from 1 again.
        if (marked > 0 || showing) {
            runCatching { appContext.getSystemService(TelecomManager::class.java).cancelMissedCallsNotification() }
        }
    }

    /**
     * Telecom leaves the notification to Phone as soon as Phone has the receiver, but only
     * delivers the broadcast to apps holding READ_PHONE_STATE, and Phone can't post it with its
     * notifications off: missed calls would then show no notification at all. So the receiver is
     * only on when Phone can show it, and Android shows its own notification otherwise.
     */
    fun syncReceiver() {
        val granted = appContext.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val wanted = if (granted && notifications.areNotificationsEnabled()) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val component = ComponentName(appContext, MissedCallReceiver::class.java)
        val packages = appContext.packageManager
        runCatching {
            if (packages.getComponentEnabledSetting(component) != wanted) {
                packages.setComponentEnabledSetting(component, wanted, PackageManager.DONT_KILL_APP)
            }
        }
    }

    /** Unread missed calls, newest first; null without call log access. */
    private fun unread(): List<CallEntry>? {
        if (appContext.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return null
        val projection = arrayOf(
            Calls._ID, Calls.NUMBER, Calls.CACHED_NAME, Calls.TYPE, Calls.DATE, Calls.PHONE_ACCOUNT_ID, Calls.NUMBER_PRESENTATION,
        )
        return runCatching {
            appContext.contentResolver.query(Calls.CONTENT_URI, projection, UNREAD, missedType(), "${Calls.DATE} DESC")?.use { c ->
                buildList {
                    while (c.moveToNext() && size < MAX_UNREAD) {
                        add(
                            CallEntry(
                                id = c.getLong(0),
                                number = c.getString(1).orEmpty(),
                                cachedName = c.getString(2)?.takeIf { it.isNotBlank() },
                                type = c.getInt(3),
                                date = c.getLong(4),
                                durationSeconds = 0,
                                accountId = c.getString(5),
                                presentation = c.getInt(6),
                            )
                        )
                    }
                }
            }
        }.getOrNull()
    }

    /** The number of call log rows changed. */
    private fun markRead(): Int {
        if (appContext.checkSelfPermission(Manifest.permission.WRITE_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return 0
        val values = ContentValues().apply {
            put(Calls.NEW, 0)
            put(Calls.IS_READ, 1)
        }
        return runCatching { appContext.contentResolver.update(Calls.CONTENT_URI, values, NOT_READ, missedType()) }.getOrDefault(0)
    }

    private fun missedType() = arrayOf(Calls.MISSED_TYPE.toString())

    /** The contact photo cut to a circle, like the avatars in Phone. */
    private fun circlePhoto(uri: Uri): Bitmap? = runCatching {
        val source = appContext.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream) ?: return null
        val size = minOf(source.width, source.height)
        val out = createBitmap(size, size)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(source, -(source.width - size) / 2f, -(source.height - size) / 2f, paint)
        out
    }.getOrNull()

    private companion object {
        /** Unread missed calls as Telecom and AOSP's dialer see them; AOSP's dialer takes a missing IS_READ as unread. */
        val UNREAD = "${Calls.TYPE} = ? AND ${Calls.NEW} = 1 AND (${Calls.IS_READ} = 0 OR ${Calls.IS_READ} IS NULL)"
        /** Missed calls not yet marked both seen (NEW) and read (IS_READ). */
        val NOT_READ = "${Calls.TYPE} = ? AND (${Calls.NEW} = 1 OR ${Calls.IS_READ} = 0 OR ${Calls.IS_READ} IS NULL)"
        const val MAX_UNREAD = 200
        const val MAX_NAMES = 5
    }
}
