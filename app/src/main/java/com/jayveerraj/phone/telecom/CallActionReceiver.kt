package com.jayveerraj.phone.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jayveerraj.phone.recording.CallRecorder

/** Buttons of the call and recording notifications that act without opening the call screen. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val state = CallManager.state.value
        when (intent.action) {
            ACTION_DECLINE -> CallManager.ringing()?.let(CallManager::decline)
            ACTION_HANG_UP -> state.primary?.call?.let(CallManager::hangUp)
            ACTION_STOP_RECORDING -> CallRecorder.stop(context)
        }
    }

    companion object {
        const val ACTION_DECLINE = "com.jayveerraj.phone.action.DECLINE"
        const val ACTION_HANG_UP = "com.jayveerraj.phone.action.HANG_UP"
        const val ACTION_STOP_RECORDING = "com.jayveerraj.phone.action.STOP_RECORDING"
    }
}
