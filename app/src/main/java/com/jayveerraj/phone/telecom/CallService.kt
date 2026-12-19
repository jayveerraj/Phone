package com.jayveerraj.phone.telecom

import android.app.KeyguardManager
import android.app.NotificationManager
import android.os.Build
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import com.jayveerraj.phone.app
import com.jayveerraj.phone.call.CallActivity
import com.jayveerraj.phone.data.CallHistory
import com.jayveerraj.phone.data.CallLogRepository
import com.jayveerraj.phone.data.CallerInfo
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.data.NumberKind
import com.jayveerraj.phone.data.SpamLabel
import com.jayveerraj.phone.recording.CallRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android binds this service while Phone is the default phone app and there is at least one call.
 *
 * Incoming calls get the full call screen whenever possible, also while the phone is unlocked and
 * another app is open: Android lets an in-call service start its activity from the background, so
 * Phone opens the call screen itself instead of relying on a heads-up notification, which some
 * phones show as a small banner only. Leaving the screen never touches the call; the notification
 * and the banner in Phone bring it back.
 */
class CallService : InCallService() {
    private val scope = MainScope()
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    /** The ringing call announced with a heads-up (phone locked, or full screen turned off). */
    private var headsUpCall: Call? = null

    private val announcer by lazy { CallerAnnouncer(this) }

    override fun onCreate() {
        super.onCreate()
        CallManager.service = this
        CallManager.onCallStateChanged = { CallRecorder.onCallStateChanged(this, it) }
        scope.launch { CallManager.state.collect(::updateNotification) }
        scope.launch { CallManager.state.collect(announcer::update) }
    }

    override fun onDestroy() {
        scope.cancel()
        announcer.release()
        if (CallManager.service === this) {
            CallManager.service = null
            CallManager.onCallStateChanged = null
        }
        notifications.cancel(Notifications.ID_CALL)
        CallRecorder.stop(this)
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallManager.add(call)
        if (call.stateCompat() == Call.STATE_RINGING) {
            val locked = isLocked()
            val fullScreen = locked || app.settings.current.alwaysFullScreen
            headsUpCall = if (locked || !fullScreen) call else null
            if (fullScreen) showCallScreen()
        } else {
            showCallScreen()
        }
        identify(call)
        updateNotification(CallManager.state.value)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        if (headsUpCall == call) headsUpCall = null
        CallManager.remove(call)
        if (CallManager.state.value.calls.none { it.active || it.onHold }) CallRecorder.stop(this)
    }

    @Deprecated("Deprecated in Android 14, still delivered")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        @Suppress("DEPRECATION")
        super.onCallAudioStateChanged(audioState)
        CallManager.setAudio(audioState)
    }

    override fun onBringToForeground(showDialpad: Boolean) {
        super.onBringToForeground(showDialpad)
        showCallScreen()
    }

    /** Telecom silenced the ringtone: the volume or power key, the Silence button, a watch... */
    override fun onSilenceRinger() {
        super.onSilenceRinger()
        silenceAnnouncement()
    }

    /** Stops announcing the ringing call at once, without waiting for Telecom's [onSilenceRinger]. */
    fun silenceAnnouncement() = announcer.silence()

    private fun showCallScreen() {
        runCatching { startActivity(CallActivity.intent(this)) }
    }

    private fun isLocked(): Boolean {
        val keyguard = getSystemService(KeyguardManager::class.java)
        val power = getSystemService(PowerManager::class.java)
        return keyguard.isKeyguardLocked || !power.isInteractive
    }

    /**
     * Looks the caller up in the contacts and, for others, asks SpamWall what it knows and checks
     * the number's series. Incoming calls also get the earlier calls with the number.
     */
    private fun identify(call: Call) {
        val address = call.details.number() ?: return
        // VoLTE conference participants can arrive as SIP addresses; the contact has the number.
        val number = if (call.parent != null) ConferenceLogic.participantNumber(address) else address
        val isIncoming = call.details.callDirection == Call.Details.DIRECTION_INCOMING
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val info = app.contacts.lookup(number)
                val spam = if (info == null && isIncoming) {
                    app.spamWall.refresh()
                    app.spamWall.labelFor(number)
                } else {
                    null
                }
                val kind = if (info == null) NumberKind.of(number, Messaging.countryIso(this@CallService)) else null
                val history = if (isIncoming) CallLogRepository(this@CallService).history(number) else null
                Identity(info, spam, kind, history)
            }
            CallManager.setCaller(call, result.info, result.spam, result.kind, result.history)
        }
    }

    private data class Identity(val info: CallerInfo?, val spam: SpamLabel?, val kind: NumberKind?, val history: CallHistory?)

    private fun updateNotification(state: PhoneState) {
        val primary = state.primary
        if (primary == null || !state.hasCalls) {
            notifications.cancel(Notifications.ID_CALL)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifications.areNotificationsEnabled()) return
        runCatching {
            notifications.notify(Notifications.ID_CALL, Notifications.call(this, primary, heads = primary.call == headsUpCall))
        }
    }
}
