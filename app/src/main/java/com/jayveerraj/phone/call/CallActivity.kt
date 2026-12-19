package com.jayveerraj.phone.call

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.PowerManager
import android.telecom.CallAudioState
import android.telecom.TelecomManager
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.Blocker
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.recording.CallRecorder
import com.jayveerraj.phone.reminder.RemindIn
import com.jayveerraj.phone.telecom.CallManager
import com.jayveerraj.phone.telecom.CallUi
import com.jayveerraj.phone.telecom.PhoneState
import com.jayveerraj.phone.ui.MainActivity
import com.jayveerraj.phone.ui.PhoneTheme
import com.jayveerraj.phone.ui.reminderTime
import kotlinx.coroutines.launch

/**
 * The full call screen: incoming, outgoing and ongoing calls. Shows over the lock screen and
 * turns the screen on. Leaving it (Home, Back, another app) never affects the call.
 */
class CallActivity : ComponentActivity() {
    private var proximityLock: PowerManager.WakeLock? = null
    private var afterSmsPermission: ((Boolean) -> Unit)? = null
    private var afterMicPermission: ((Boolean) -> Unit)? = null

    private val smsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        afterSmsPermission?.invoke(granted)
        afterSmsPermission = null
    }
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        afterMicPermission?.invoke(granted)
        afterMicPermission = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        handle(intent)
        if (!CallManager.state.value.hasCalls && savedInstanceState == null && intent.action != ACTION_ANSWER) {
            finish()
            return
        }
        setContent {
            PhoneTheme(forceDark = true) {
                CallScreen(
                    actions = actions,
                    onEnded = { finishAndRemoveTask() },
                )
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                CallManager.state.collect(::updateProximity)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        CallRecorder.retryPending(this)
    }

    override fun onDestroy() {
        releaseProximity()
        super.onDestroy()
    }

    private fun handle(intent: Intent?) {
        if (intent?.action == ACTION_ANSWER) CallManager.ringing()?.let(CallManager::answer)
    }

    /** Volume keys silence the ringtone, like on every phone. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) && CallManager.ringing() != null) {
            silenceRinger()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    /** Silences the ringtone and the caller's announcement. */
    @SuppressLint("MissingPermission")
    private fun silenceRinger() {
        CallManager.service?.silenceAnnouncement()
        runCatching { getSystemService(TelecomManager::class.java).silenceRinger() }
    }

    /** Turns the screen off at the ear during a call on the earpiece. */
    private fun updateProximity(state: PhoneState) {
        val primary = state.primary
        val wanted = primary != null && (primary.active || primary.dialing) && state.route == CallAudioState.ROUTE_EARPIECE
        if (wanted) acquireProximity() else releaseProximity()
    }

    private fun acquireProximity() {
        if (proximityLock?.isHeld == true) return
        val power = getSystemService(PowerManager::class.java)
        if (!power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
        proximityLock = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "phone:proximity").apply {
            setReferenceCounted(false)
            acquire(4 * 60 * 60 * 1000L)
        }
    }

    private fun releaseProximity() {
        proximityLock?.let { if (it.isHeld) it.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY) }
        proximityLock = null
    }

    private val actions = object : CallActions {
        override fun silence() = silenceRinger()

        override fun block(call: CallUi) {
            val number = call.number ?: return
            CallManager.hangUp(call.call)
            app.scope.launch {
                val result = app.blocker.block(number)
                runOnUiThread {
                    val text = when (result) {
                        Blocker.Result.SPAMWALL -> R.string.blocked_spamwall
                        Blocker.Result.SYSTEM -> R.string.blocked_system
                        Blocker.Result.FAILED -> R.string.block_failed
                    }
                    Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
                }
            }
        }

        override fun replySms(call: CallUi, text: String) {
            val number = call.number ?: return
            if (call.ringing) CallManager.decline(call.call)
            fun send(granted: Boolean) {
                val sent = granted && Messaging.sendSms(applicationContext, number, text, call.account)
                if (sent) {
                    Toast.makeText(applicationContext, R.string.reply_sent, Toast.LENGTH_SHORT).show()
                } else {
                    openUnlocked(Messaging.smsIntent(number, text))
                }
            }
            if (Messaging.canSendSms(this@CallActivity)) {
                send(true)
            } else {
                afterSmsPermission = ::send
                smsPermission.launch(Manifest.permission.SEND_SMS)
            }
        }

        override fun replyWhatsApp(call: CallUi, text: String) {
            val number = call.number ?: return
            val intent = Messaging.whatsAppIntent(applicationContext, number, text)
            if (intent == null) {
                Toast.makeText(applicationContext, R.string.whatsapp_missing, Toast.LENGTH_SHORT).show()
                return
            }
            if (call.ringing) CallManager.decline(call.call)
            openUnlocked(intent)
        }

        override fun hasWhatsApp(): Boolean = Messaging.whatsAppPackage(applicationContext) != null

        override fun remind(call: CallUi, after: RemindIn) {
            val number = call.number ?: return
            val reminder = app.reminders.add(number, call.caller?.name, after)
            if (call.ringing) CallManager.decline(call.call)
            Toast.makeText(applicationContext, getString(R.string.reminder_set, reminderTime(applicationContext, reminder.at)), Toast.LENGTH_LONG).show()
        }

        override fun toggleRecording(call: CallUi) {
            if (CallRecorder.state.value is com.jayveerraj.phone.recording.RecorderState.Recording) {
                CallRecorder.stop(applicationContext)
                return
            }
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                CallRecorder.start(applicationContext, call)
            } else {
                afterMicPermission = { granted -> if (granted) CallRecorder.start(applicationContext, call) }
                micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        override fun addCall() {
            startActivity(MainActivity.dialpadIntent(this@CallActivity))
        }
    }

    /** Opens another app; over the lock screen, Android asks to unlock first. */
    private fun openUnlocked(intent: Intent) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard.isKeyguardLocked) {
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    runCatching { startActivity(intent) }
                }
            })
        } else {
            runCatching { startActivity(intent) }
        }
    }

    companion object {
        const val ACTION_ANSWER = "com.jayveerraj.phone.action.ANSWER"

        fun intent(context: Context): Intent = Intent(context, CallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}

/** What the call screen asks the activity to do (things that need permissions or other apps). */
interface CallActions {
    fun silence()
    fun block(call: CallUi)
    fun replySms(call: CallUi, text: String)
    fun replyWhatsApp(call: CallUi, text: String)
    fun hasWhatsApp(): Boolean
    /** Declines the call and reminds to call back after [after]. */
    fun remind(call: CallUi, after: RemindIn)
    fun toggleRecording(call: CallUi)
    fun addCall()
}
