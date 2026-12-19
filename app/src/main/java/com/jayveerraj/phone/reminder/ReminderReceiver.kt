package com.jayveerraj.phone.reminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jayveerraj.phone.app
import com.jayveerraj.phone.telecom.Notifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Reminder alarms going off, the reminder notification's Dismiss button, and setting the alarms again after a reboot. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_FIRE -> fire(context, intent.getLongExtra(EXTRA_ID, -1))
            ACTION_DISMISS -> Notifications.cancelReminder(context, intent.getLongExtra(EXTRA_ID, -1))
            Intent.ACTION_BOOT_COMPLETED -> context.app.reminders.rescheduleAll()
        }
    }

    private fun fire(context: Context, id: Long) {
        val app = context.app
        // Already shown by the other of the two alarms, or cancelled.
        val reminder = app.reminders.get(id) ?: return
        app.reminders.remove(id)
        val pending = goAsync()
        app.scope.launch(Dispatchers.IO) {
            try {
                // The contact's current name: the caller may have been added since the reminder was set.
                val name = app.contacts.lookup(reminder.number)?.name ?: reminder.name
                val notifications = context.getSystemService(NotificationManager::class.java)
                runCatching {
                    notifications.notify(Notifications.reminderTag(id), Notifications.ID_REMINDER, Notifications.reminder(context, reminder, name))
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "com.jayveerraj.phone.action.REMINDER_FIRE"
        const val ACTION_DISMISS = "com.jayveerraj.phone.action.REMINDER_DISMISS"
        const val EXTRA_ID = "reminder_id"
        const val SCHEME = "phone-reminder"
    }
}
