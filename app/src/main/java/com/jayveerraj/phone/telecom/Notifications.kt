package com.jayveerraj.phone.telecom

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.jayveerraj.phone.R
import com.jayveerraj.phone.call.CallActivity
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.reminder.CallReminder
import com.jayveerraj.phone.reminder.ReminderReceiver
import com.jayveerraj.phone.ui.MainActivity

object Notifications {
    /** Rings the screen awake: heads-up and full screen. Silent, because Telecom plays the ringtone. */
    const val CHANNEL_INCOMING = "incoming_calls"
    const val CHANNEL_ONGOING = "ongoing_calls"
    const val CHANNEL_RECORDING = "recording"
    /** "Remind me to call back": heads-up with the default sound, like any reminder. */
    const val CHANNEL_REMINDERS = "call_reminders"

    const val ID_CALL = 1
    const val ID_RECORDING = 2
    const val ID_RECORDING_FAILED = 3
    /** With a tag per reminder ([reminderTag]), so each reminder has its own notification. */
    const val ID_REMINDER = 4

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_INCOMING, context.getString(R.string.channel_incoming), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(CHANNEL_ONGOING, context.getString(R.string.channel_ongoing), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(CHANNEL_RECORDING, context.getString(R.string.channel_recording), NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null)
                },
                NotificationChannel(CHANNEL_REMINDERS, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH),
            )
        )
    }

    /** Reminds to call back [reminder]'s number: tap or *Call back* calls, *Message* opens the quick replies. */
    fun reminder(context: Context, reminder: CallReminder, name: String?): Notification {
        val number = Messaging.format(context, reminder.number)
        val callBack = PendingIntent.getActivity(
            context, 0, MainActivity.reminderIntent(context, MainActivity.ACTION_REMINDER_CALL, reminder),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val message = PendingIntent.getActivity(
            context, 0, MainActivity.reminderIntent(context, MainActivity.ACTION_REMINDER_MESSAGE, reminder),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val dismiss = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ReminderReceiver.ACTION_DISMISS)
                .setData(Uri.fromParts(ReminderReceiver.SCHEME, reminder.id.toString(), null))
                .putExtra(ReminderReceiver.EXTRA_ID, reminder.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = context.getString(R.string.reminder_text)
        return NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(name ?: number)
            .setContentText(if (name != null) context.getString(R.string.reminder_text_with_number, text, number) else text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setWhen(reminder.at)
            .setShowWhen(true)
            .setContentIntent(callBack)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.call_back), callBack)
            .addAction(0, context.getString(R.string.message), message)
            .addAction(0, context.getString(R.string.dismiss), dismiss)
            .build()
    }

    fun reminderTag(id: Long): String = "reminder:$id"

    fun cancelReminder(context: Context, id: Long) {
        context.getSystemService(NotificationManager::class.java).cancel(reminderTag(id), ID_REMINDER)
    }

    /**
     * The notification for the call shown on top. [heads] picks the high-importance channel: a
     * heads-up that Android turns into the full call screen when the phone is locked or asleep.
     * A full-screen intent is always attached, because Android only allows the call style with one
     * (or from a foreground service); on the quieter channel it never fires.
     */
    fun call(context: Context, call: CallUi, heads: Boolean): Notification {
        val name = displayName(context, call)
        val person = Person.Builder().setName(name).setImportant(true).build()
        val open = PendingIntent.getActivity(context, 0, CallActivity.intent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val style = if (call.ringing) {
            val answer = PendingIntent.getActivity(
                context, 1, CallActivity.intent(context).setAction(CallActivity.ACTION_ANSWER),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            NotificationCompat.CallStyle.forIncomingCall(person, broadcast(context, CallActionReceiver.ACTION_DECLINE, 2), answer)
        } else {
            NotificationCompat.CallStyle.forOngoingCall(person, broadcast(context, CallActionReceiver.ACTION_HANG_UP, 3))
        }
        val status = context.getString(
            when {
                call.ringing -> if (call.spam != null) R.string.status_incoming_spam else R.string.status_incoming
                call.dialing || call.choosingSim -> R.string.status_dialing
                call.onHold -> R.string.status_on_hold
                call.ended -> R.string.status_ended
                else -> R.string.status_ongoing
            }
        )
        return NotificationCompat.Builder(context, if (heads && call.ringing) CHANNEL_INCOMING else CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(name)
            .setContentText(status)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(if (heads && call.ringing) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .setOngoing(true)
            .setOnlyAlertOnce(!call.ringing)
            .setSilent(!(heads && call.ringing))
            .apply {
                if (call.active && call.connectedAt > 0) {
                    setWhen(call.connectedAt)
                    setUsesChronometer(true)
                    setShowWhen(true)
                } else {
                    setShowWhen(false)
                }
            }
            .build()
    }

    fun displayName(context: Context, call: CallUi): String = when {
        call.conference -> context.getString(R.string.conference_call)
        call.caller != null -> call.caller.name
        call.hidden -> context.getString(R.string.unknown_caller)
        else -> Messaging.format(context, call.number.orEmpty())
    }

    private fun broadcast(context: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        context, code, Intent(context, CallActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
