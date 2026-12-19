package com.jayveerraj.phone.telecom

import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.core.os.BundleCompat
import com.jayveerraj.phone.data.CallHistory
import com.jayveerraj.phone.data.CallerInfo
import com.jayveerraj.phone.data.NumberKind
import com.jayveerraj.phone.data.SpamLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the call screen and the notification need to know about one call, as an immutable snapshot. */
data class CallUi(
    val call: Call,
    val state: Int,
    val number: String?,
    /** TelecomManager.PRESENTATION_*: hidden and unknown callers have no number to show. */
    val presentation: Int,
    val incoming: Boolean,
    val conference: Boolean,
    val conferenceSize: Int,
    /** When the call connected (System.currentTimeMillis based); 0 before that. */
    val connectedAt: Long,
    val account: PhoneAccountHandle?,
    val canHold: Boolean,
    val canMergeConference: Boolean,
    val canSwapConference: Boolean,
    val caller: CallerInfo?,
    /** The caller name the network sends (CNAP), when it does and allows showing it. */
    val networkName: String?,
    val spam: SpamLabel?,
    /** What the number's series says (140, 1600, from abroad); only looked up for callers not in contacts. */
    val kind: NumberKind?,
    /** Earlier calls with this number; only looked up for incoming calls. */
    val history: CallHistory?,
    /** The contact, SpamWall and series lookup has finished: [caller], [spam] and [kind] are final. */
    val identified: Boolean,
    val disconnectLabel: String?,
) {
    val ringing: Boolean get() = state == Call.STATE_RINGING
    val active: Boolean get() = state == Call.STATE_ACTIVE
    val onHold: Boolean get() = state == Call.STATE_HOLDING
    val dialing: Boolean get() = state == Call.STATE_DIALING || state == Call.STATE_CONNECTING || state == Call.STATE_PULLING_CALL
    val ended: Boolean get() = state == Call.STATE_DISCONNECTED || state == Call.STATE_DISCONNECTING
    val choosingSim: Boolean get() = state == Call.STATE_SELECT_PHONE_ACCOUNT
    val hidden: Boolean get() = number.isNullOrBlank() || presentation != TelecomManager.PRESENTATION_ALLOWED
}

/** Every call Phone knows about, with the one shown on top ([primary]) and the other one, if any. */
data class PhoneState(
    val calls: List<CallUi> = emptyList(),
    val audio: CallAudioState? = null,
) {
    /** Ringing first (call waiting), then the one being set up, then the active one, then held ones. */
    val primary: CallUi? get() = calls.minByOrNull { priority(it.state) }
    val secondary: CallUi? get() = primary?.let { p -> calls.filter { it.call != p.call }.minByOrNull { priority(it.state) } }
    val hasCalls: Boolean get() = calls.any { !it.ended }
    val muted: Boolean get() = audio?.isMuted == true
    val route: Int get() = audio?.route ?: CallAudioState.ROUTE_EARPIECE

    private fun priority(state: Int): Int = when (state) {
        Call.STATE_RINGING -> 0
        Call.STATE_SELECT_PHONE_ACCOUNT, Call.STATE_NEW, Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_PULLING_CALL -> 1
        Call.STATE_ACTIVE -> 2
        Call.STATE_HOLDING -> 3
        Call.STATE_DISCONNECTING -> 4
        else -> 5
    }
}

/**
 * Holds the calls Telecom gives [CallService] and turns them into [PhoneState] for the UI.
 * All Telecom callbacks arrive on the main thread, and so do the methods here.
 */
object CallManager {
    private val _state = MutableStateFlow(PhoneState())
    val state: StateFlow<PhoneState> = _state.asStateFlow()

    var service: CallService? = null
        internal set

    private val calls = mutableListOf<Call>()
    private val callers = HashMap<Call, CallerInfo?>()
    private val spam = HashMap<Call, SpamLabel?>()
    private val kinds = HashMap<Call, NumberKind?>()
    private val histories = HashMap<Call, CallHistory?>()
    private val incoming = HashSet<Call>()
    private val main = Handler(Looper.getMainLooper())

    /** Called for every state change of any call, after [state] is updated. */
    var onCallStateChanged: ((CallUi) -> Unit)? = null

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            publish()
            snapshot(call)?.let { onCallStateChanged?.invoke(it) }
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) = publish()
        override fun onChildrenChanged(call: Call, children: MutableList<Call>) = publish()
        override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: MutableList<Call>) = publish()
        override fun onParentChanged(call: Call, parent: Call?) = publish()
    }

    internal fun add(call: Call) {
        if (call.stateCompat() == Call.STATE_RINGING || call.details.callDirection == Call.Details.DIRECTION_INCOMING) {
            incoming += call
        }
        calls += call
        call.registerCallback(callback)
        publish()
    }

    internal fun remove(call: Call) {
        call.unregisterCallback(callback)
        calls.remove(call)
        callers.remove(call)
        spam.remove(call)
        kinds.remove(call)
        histories.remove(call)
        incoming.remove(call)
        publish()
    }

    internal fun setCaller(call: Call, info: CallerInfo?, label: SpamLabel?, kind: NumberKind?, history: CallHistory?) {
        if (call !in calls) return
        callers[call] = info
        spam[call] = label
        kinds[call] = kind
        histories[call] = history
        publish()
    }

    internal fun setAudio(audio: CallAudioState) {
        _state.value = _state.value.copy(audio = audio)
    }

    // CallAudioState and setAudioRoute are deprecated since Android 14 in favor of CallEndpoint,
    // but still work there and are the only API on Android 10 to 13.
    @Suppress("DEPRECATION")
    private fun publish() {
        _state.value = PhoneState(
            calls = calls.filter { it.parent == null }.mapNotNull(::snapshot),
            audio = service?.callAudioState ?: _state.value.audio,
        )
    }

    fun snapshot(call: Call): CallUi? {
        val details = call.details ?: return null
        val state = call.stateCompat()
        val conference = details.hasProperty(Call.Details.PROPERTY_CONFERENCE)
        return CallUi(
            call = call,
            state = state,
            number = details.number(),
            presentation = details.handlePresentation,
            incoming = call in incoming,
            conference = conference,
            conferenceSize = call.children.size,
            connectedAt = details.connectTimeMillis,
            account = details.accountHandle,
            canHold = details.can(Call.Details.CAPABILITY_HOLD) || details.can(Call.Details.CAPABILITY_SUPPORT_HOLD),
            canMergeConference = call.conferenceableCalls.isNotEmpty() || details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE),
            canSwapConference = details.can(Call.Details.CAPABILITY_SWAP_CONFERENCE),
            caller = callers[call],
            networkName = details.networkName(),
            spam = spam[call],
            kind = kinds[call],
            history = histories[call],
            identified = call in callers,
            disconnectLabel = details.disconnectCause?.label?.toString()?.takeIf { it.isNotBlank() },
        )
    }

    fun answer(call: Call) = call.answer(VideoProfile.STATE_AUDIO_ONLY)

    fun decline(call: Call) = call.reject(false, null)

    fun hangUp(call: Call) {
        if (call.stateCompat() == Call.STATE_RINGING) call.reject(false, null) else call.disconnect()
    }

    /** Answers a waiting call after ending the current one, instead of putting it on hold. */
    fun endAndAnswer(waiting: Call) {
        calls.filter { it != waiting && it.parent == null && it.stateCompat() != Call.STATE_RINGING }.forEach { it.disconnect() }
        main.postDelayed({ answer(waiting) }, 300)
    }

    fun ringing(): Call? = calls.firstOrNull { it.stateCompat() == Call.STATE_RINGING }

    fun toggleHold(call: Call) {
        if (call.stateCompat() == Call.STATE_HOLDING) call.unhold() else call.hold()
    }

    /** Brings the held call back; Telecom holds the active one. */
    fun swap() {
        val held = calls.firstOrNull { it.parent == null && it.stateCompat() == Call.STATE_HOLDING } ?: return
        held.unhold()
    }

    fun merge(primary: Call) {
        val other = primary.conferenceableCalls.firstOrNull()
        if (other != null) primary.conference(other)
        else if (primary.details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE)) primary.mergeConference()
    }

    fun setMuted(muted: Boolean) {
        service?.setMuted(muted)
    }

    @Suppress("DEPRECATION")
    fun setRoute(route: Int) {
        service?.setAudioRoute(route)
    }

    fun playDtmf(call: Call, digit: Char) {
        call.playDtmfTone(digit)
        main.postDelayed({ call.stopDtmfTone() }, 150)
    }

    fun selectAccount(call: Call, handle: PhoneAccountHandle, remember: Boolean) = call.phoneAccountSelected(handle, remember)

    /** The SIMs Telecom offers for a call waiting in [Call.STATE_SELECT_PHONE_ACCOUNT]. */
    fun availableAccounts(call: Call): List<PhoneAccountHandle> {
        val extras = call.details.intentExtras
        val fromCall = extras?.let {
            @Suppress("DEPRECATION")
            BundleCompat.getParcelableArrayList(it, Call.AVAILABLE_PHONE_ACCOUNTS, PhoneAccountHandle::class.java)
        }
        val fromDetails = call.details.extras?.let {
            @Suppress("DEPRECATION")
            BundleCompat.getParcelableArrayList(it, Call.AVAILABLE_PHONE_ACCOUNTS, PhoneAccountHandle::class.java)
        }
        return fromCall ?: fromDetails ?: emptyList()
    }
}

fun Call.stateCompat(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) details.state else @Suppress("DEPRECATION") state

fun Call.Details.number(): String? {
    val address: Uri? = handle ?: gatewayInfo?.originalAddress
    return address?.schemeSpecificPart?.takeIf { it.isNotBlank() }
}

/** The network's caller name (CNAP); null when missing, restricted, or just the number again. */
fun Call.Details.networkName(): String? {
    if (callerDisplayNamePresentation != TelecomManager.PRESENTATION_ALLOWED) return null
    return callerDisplayName?.trim()?.takeIf { name -> name.any { it.isLetter() } }
}
