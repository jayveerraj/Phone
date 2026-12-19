package com.jayveerraj.phone.missed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import com.jayveerraj.phone.app
import kotlinx.coroutines.launch

/**
 * Telecom's ACTION_SHOW_MISSED_CALLS_NOTIFICATION. Having this receiver makes Telecom leave the
 * missed-call notification to Phone while it's the default phone app; Telecom only delivers it to
 * apps holding READ_PHONE_STATE, and Phone turns it off when it couldn't show the notification
 * ([MissedCalls.syncReceiver]).
 *
 * Exported without a permission, like AOSP's dialer: Telecom sends it from the system. What the
 * notification shows comes from the call log, so anything else sending it can at most show or
 * hide the notification for the user's own unread missed calls.
 */
class MissedCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        val count = intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, -1)
        val number = intent.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER)
        val app = context.app
        val pending = goAsync()
        app.scope.launch {
            try {
                app.missedCalls.show(count, number)
            } finally {
                pending.finish()
            }
        }
    }
}
