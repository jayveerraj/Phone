package com.jayveerraj.phone.recording

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.Call
import com.jayveerraj.phone.app
import com.jayveerraj.phone.telecom.CallManager
import com.jayveerraj.phone.telecom.CallUi
import com.jayveerraj.phone.telecom.Notifications
import java.util.Collections
import java.util.WeakHashMap

/** What the recorder is doing, shown on the call screen. */
sealed interface RecorderState {
    data object Idle : RecorderState

    /** [silenced]: Android hands the recorder silence during calls on this phone. */
    data class Recording(val startedAt: Long, val silenced: Boolean) : RecorderState

    data class Failed(val reason: Reason) : RecorderState

    enum class Reason {
        /** The microphone permission is missing. */
        PERMISSION,

        /** Android only lets Phone start the recorder while its screen is open; retried when it is. */
        BACKGROUND,
        ERROR,
    }
}

/**
 * Decides when calls are recorded. Auto-record starts as soon as a call connects, so the whole
 * call is on the recording. Only one recording runs at a time: it covers every call until the
 * last one ends.
 */
object CallRecorder {
    private val handled: MutableSet<Call> = Collections.newSetFromMap(WeakHashMap())

    /** A call that should be recording but couldn't start from the background. */
    private var pending: Call? = null

    val state get() = RecorderService.state

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun onCallStateChanged(context: Context, call: CallUi) {
        if (!call.active || !handled.add(call.call)) return
        if (context.app.settings.current.shouldAutoRecord(call.incoming)) start(context, call)
    }

    /** Starts recording [call]; returns false when it couldn't. */
    fun start(context: Context, call: CallUi): Boolean {
        if (state.value is RecorderState.Recording) return true
        if (!hasPermission(context)) {
            RecorderService.state.value = RecorderState.Failed(RecorderState.Reason.PERMISSION)
            return false
        }
        val intent = Intent(context, RecorderService::class.java)
            .setAction(RecorderService.ACTION_START)
            .putExtra(RecorderService.EXTRA_NUMBER, call.number.orEmpty())
            .putExtra(RecorderService.EXTRA_NAME, call.caller?.name ?: Notifications.displayName(context, call))
            .putExtra(RecorderService.EXTRA_INCOMING, call.incoming)
        return try {
            context.startForegroundService(intent)
            pending = null
            true
        } catch (_: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: the call screen wasn't open.
            pending = call.call
            RecorderService.state.value = RecorderState.Failed(RecorderState.Reason.BACKGROUND)
            false
        } catch (_: SecurityException) {
            RecorderService.state.value = RecorderState.Failed(RecorderState.Reason.ERROR)
            false
        }
    }

    /** Called when the call screen opens: starts a recording the background couldn't. */
    fun retryPending(context: Context) {
        val call = pending ?: return
        val ui = CallManager.state.value.calls.firstOrNull { it.call == call && it.active }
        if (ui == null) {
            pending = null
            return
        }
        start(context, ui)
    }

    fun stop(context: Context) {
        pending = null
        if (state.value is RecorderState.Recording) {
            runCatching { context.startService(Intent(context, RecorderService::class.java).setAction(RecorderService.ACTION_STOP)) }
        } else if (state.value is RecorderState.Failed) {
            RecorderService.state.value = RecorderState.Idle
        }
    }
}
