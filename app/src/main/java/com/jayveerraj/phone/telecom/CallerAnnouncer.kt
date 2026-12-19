package com.jayveerraj.phone.telecom

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telecom.Call
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.AnnounceCaller
import com.jayveerraj.phone.data.CallingCodes
import com.jayveerraj.phone.data.Messaging
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Logic with no Android dependency, so it can be unit tested on the JVM. */
object AnnounceLogic {
    /** What Phone knows about the ringing call shown on top. */
    data class RingingCall(
        val hidden: Boolean,
        /** SpamWall blocks or silences the number. */
        val spam: Boolean,
        /** Another call that hasn't ended: active, on hold, being dialed or also ringing. */
        val otherCalls: Boolean,
        /** Silenced with the volume keys, the Silence button or by Android. */
        val silenced: Boolean,
    )

    /** How the phone would ring right now. */
    data class Ringer(
        /** Neither silent nor vibrate. */
        val normal: Boolean,
        val volume: Int,
        /** Wired or USB headphones, or a Bluetooth audio device, are connected. */
        val headphones: Boolean,
        /** Do Not Disturb is off, or lets this caller ring. */
        val dndAllows: Boolean,
    )

    sealed interface Spoken {
        /** "Ann Lee is calling". */
        data class Name(val name: String) : Spoken

        /** "Call from 9 8 7 6 5 4 3 2 1 0". */
        data class Number(val digits: String) : Spoken
    }

    /** Whether the call is one to announce at all; checked again whenever the calls change. */
    fun wanted(setting: AnnounceCaller, call: RingingCall): Boolean =
        setting != AnnounceCaller.NEVER && !call.hidden && !call.spam && !call.otherCalls && !call.silenced

    /** Whether the announcement would be heard like the ringtone; checked before every announcement. */
    fun audible(setting: AnnounceCaller, ringer: Ringer): Boolean = when (setting) {
        AnnounceCaller.NEVER -> false
        AnnounceCaller.ALWAYS -> true
        AnnounceCaller.HEADPHONES -> ringer.headphones
    } && ringer.normal && ringer.volume > 0 && ringer.dndAllows

    /** The caller's [name] (contact or network name) when there is one, otherwise the number; null when neither. */
    fun spoken(name: String?, number: String?, homeIso: String): Spoken? {
        name?.trim()?.takeIf { it.isNotEmpty() }?.let { return Spoken.Name(it) }
        return digits(number.orEmpty(), homeIso).takeIf { it.isNotEmpty() }?.let { Spoken.Number(it) }
    }

    /**
     * [number] digit by digit, so text-to-speech doesn't read it as one big number. The calling code
     * of [homeIso] (the SIM's country) is left out, as people say their numbers:
     * "+91 98765 43210" in India is "9 8 7 6 5 4 3 2 1 0". Calls from abroad keep the plus.
     */
    fun digits(number: String, homeIso: String): String {
        val raw = number.trim()
        val all = raw.filter { it.isDigit() }
        val homeCode = CallingCodes.forRegion(homeIso)
        val international = raw.startsWith("+")
        val national = if (international && homeCode != null && all.startsWith(homeCode)) all.drop(homeCode.length) else all
        val spoken = national.toList().joinToString(" ")
        return if (international && national == all && spoken.isNotEmpty()) "+ $spoken" else spoken
    }
}

/**
 * Says who's calling while the phone rings ("Ann Lee is calling"), with *Settings → Announce caller*.
 *
 * Telecom plays the ringtone itself; Phone speaks over it with TextToSpeech, after about one ring
 * and then every few seconds, until the call stops ringing (answered, declined, ended, missed) or is
 * silenced. TextToSpeech only exists while there is a call to announce.
 *
 * The speech has the ringtone's audio attributes (USAGE_NOTIFICATION_RINGTONE): it plays at ring
 * volume on the ring stream, goes where the ringtone goes (the speaker and connected headphones),
 * and Android mutes it like the ringtone in silent and vibrate mode and when Do Not Disturb
 * silences calls. Do Not Disturb that lets some callers through is decided per call by Telecom,
 * not by audio attributes, so Phone also asks Android whether this caller may ring ([dndAllows]).
 */
class CallerAnnouncer(private val context: Context) {
    private val scope = MainScope()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private var current: Announcement? = null
    private val silenced = HashSet<Call>()

    /** Called on the main thread with every change of the calls: starts, keeps or stops the announcement. */
    fun update(state: PhoneState) {
        silenced.retainAll(state.calls.map { it.call }.toSet())
        val call = candidate(state)
        if (call != null && call == current?.call) return
        stop()
        if (call != null) current = Announcement(call)
    }

    /** The ringer was silenced: stop at once, and don't announce this call again. */
    fun silence() {
        current?.call?.let { silenced += it }
        stop()
    }

    fun release() {
        stop()
        scope.cancel()
    }

    private fun stop() {
        current?.close()
        current = null
    }

    private fun candidate(state: PhoneState): Call? {
        val ringing = state.primary?.takeIf { it.ringing } ?: return null
        val call = AnnounceLogic.RingingCall(
            hidden = ringing.hidden,
            spam = ringing.spam != null,
            otherCalls = state.calls.any { it.call != ringing.call && !it.ended },
            silenced = ringing.call in silenced,
        )
        return ringing.call.takeIf { AnnounceLogic.wanted(context.app.settings.current.announceCaller, call) }
    }

    private inner class Announcement(val call: Call) {
        private var speaker: Speaker? = null
        private var dndAllowsCaller: Boolean? = null
        private val job = scope.launch {
            try {
                run()
            } finally {
                close()
            }
        }

        private suspend fun run() {
            val startedAt = SystemClock.elapsedRealtime()
            // Text-to-speech takes a moment to start: warm it up during the first ring.
            CallManager.state.value.calls.firstOrNull { it.call == call }?.let { if (audible(it)) speaker() }
            delay(FIRST_RING_MS - (SystemClock.elapsedRealtime() - startedAt))
            // Who's calling, and whether SpamWall labels the number, is only known once identified.
            CallManager.state.map { state -> state.calls.firstOrNull { it.call == call } }.first { it == null || it.identified }
            while (true) {
                val state = CallManager.state.value
                if (candidate(state) != call) return
                val ui = state.calls.first { it.call == call }
                val text = text(ui) ?: return
                if (audible(ui)) speaker().say(text)
                delay(REPEAT_AFTER_MS)
            }
        }

        private fun speaker(): Speaker = speaker ?: Speaker(context).also { speaker = it }

        private suspend fun audible(call: CallUi): Boolean {
            val setting = context.app.settings.current.announceCaller
            val ringer = AnnounceLogic.Ringer(
                normal = audio.ringerMode == AudioManager.RINGER_MODE_NORMAL,
                volume = audio.getStreamVolume(AudioManager.STREAM_RING),
                headphones = headphones(),
                dndAllows = true,
            )
            // Asking Do Not Disturb can take a while, so only when everything else allows it.
            return AnnounceLogic.audible(setting, ringer) && dndAllows(call)
        }

        /**
         * Whether Do Not Disturb lets this caller ring. Android 13+ answers per caller (starred
         * contacts, repeat callers). Before, Telecom only takes the ringtone audio mode when it
         * actually rings for the call.
         */
        private suspend fun dndAllows(call: CallUi): Boolean {
            val filter = notifications.currentInterruptionFilter
            if (filter == NotificationManager.INTERRUPTION_FILTER_ALL || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return true
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return audio.mode == AudioManager.MODE_RINGTONE
            dndAllowsCaller?.let { return it }
            val number = call.number ?: return false
            return withContext(Dispatchers.IO) {
                runCatching { notifications.matchesCallFilter(Uri.fromParts("tel", number, null)) }.getOrDefault(false)
            }.also { dndAllowsCaller = it }
        }

        private fun headphones(): Boolean =
            audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in HEADPHONE_TYPES }

        private fun text(call: CallUi): String? =
            when (val spoken = AnnounceLogic.spoken(call.caller?.name ?: call.networkName, call.number, Messaging.countryIso(context))) {
                is AnnounceLogic.Spoken.Name -> context.getString(R.string.announce_name, spoken.name)
                is AnnounceLogic.Spoken.Number -> context.getString(R.string.announce_number, spoken.digits)
                null -> null
            }

        /** Stops speaking at once and releases text-to-speech. */
        fun close() {
            job.cancel()
            speaker?.shutdown()
            speaker = null
        }
    }

    /** One TextToSpeech instance, playing like the ringtone. */
    private class Speaker(context: Context) {
        private val ready = CompletableDeferred<Boolean>()
        private var said = 0

        /** The utterance being spoken and what completes once it's over; set on the main thread, read on TextToSpeech's. */
        @Volatile
        private var speaking: Pair<String, CompletableDeferred<Unit>>? = null

        private val tts = TextToSpeech(context.applicationContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }.apply {
            setAudioAttributes(ATTRIBUTES)
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) = over(utteranceId)

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = over(utteranceId)
                override fun onError(utteranceId: String?, errorCode: Int) = over(utteranceId)
                override fun onStop(utteranceId: String?, interrupted: Boolean) = over(utteranceId)
            })
        }

        private fun over(utteranceId: String?) {
            speaking?.takeIf { it.first == utteranceId }?.second?.complete(Unit)
        }

        /** Speaks [text] and returns once it has been said; at once when there's no text-to-speech engine. */
        suspend fun say(text: String) {
            if (!ready.await()) return
            val id = "announce_caller_${++said}"
            val done = CompletableDeferred<Unit>()
            speaking = id to done
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) return
            withTimeoutOrNull(SPEECH_TIMEOUT_MS) { done.await() }
        }

        fun shutdown() {
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }

    private companion object {
        /** About one ring of a typical ringtone. */
        const val FIRST_RING_MS = 3_000L
        /** The pause between announcements, about one more ring. */
        const val REPEAT_AFTER_MS = 4_000L
        const val SPEECH_TIMEOUT_MS = 10_000L

        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val HEADPHONE_TYPES: Set<Int> = buildSet {
            addAll(
                listOf(
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_HEARING_AID,
                ),
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(AudioDeviceInfo.TYPE_BLE_HEADSET)
                add(AudioDeviceInfo.TYPE_BLE_SPEAKER)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(AudioDeviceInfo.TYPE_BLE_BROADCAST)
        }
    }
}
