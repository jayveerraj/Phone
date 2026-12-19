package com.jayveerraj.phone.data

import android.content.Context
import android.media.MediaRecorder
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** Which calls are recorded automatically once they connect. */
enum class RecordCalls { INCOMING, ALL }

/** When Phone says who's calling while the phone rings. */
enum class AnnounceCaller { NEVER, ALWAYS, HEADPHONES }

/** Where the recorder takes its sound from; phones differ in which one hears the call best. */
enum class RecordSource(val audioSource: Int) {
    MIC(MediaRecorder.AudioSource.MIC),
    VOICE_RECOGNITION(MediaRecorder.AudioSource.VOICE_RECOGNITION),
    VOICE_COMMUNICATION(MediaRecorder.AudioSource.VOICE_COMMUNICATION),
    CAMCORDER(MediaRecorder.AudioSource.CAMCORDER),
}

data class SettingsState(
    /** Incoming calls open the full call screen even while the phone is unlocked and in use. */
    val alwaysFullScreen: Boolean = true,
    /** Saved contacts also show the caller name the network sends, in small text under the contact's name. */
    val networkNameForContacts: Boolean = false,
    val announceCaller: AnnounceCaller = AnnounceCaller.NEVER,
    val autoRecord: Boolean = false,
    val recordCalls: RecordCalls = RecordCalls.INCOMING,
    val recordSource: RecordSource = RecordSource.MIC,
    val dialpadTones: Boolean = true,
    val quickReplies: List<String> = emptyList(),
    /** Dialpad keys 2–9 and who a long press on them calls. */
    val speedDial: Map<Int, SpeedDialEntry> = emptyMap(),
) {
    fun shouldAutoRecord(incoming: Boolean): Boolean =
        autoRecord && (recordCalls == RecordCalls.ALL || incoming)
}

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val defaultReplies = context.resources.getStringArray(com.jayveerraj.phone.R.array.default_quick_replies).toList()
    private val _state = MutableStateFlow(read())
    val state: StateFlow<SettingsState> = _state.asStateFlow()
    val current: SettingsState get() = _state.value

    fun update(transform: (SettingsState) -> SettingsState) {
        val next = transform(_state.value)
        prefs.edit {
            putBoolean(KEY_FULL_SCREEN, next.alwaysFullScreen)
            putBoolean(KEY_NETWORK_NAME, next.networkNameForContacts)
            putString(KEY_ANNOUNCE_CALLER, next.announceCaller.name)
            putBoolean(KEY_AUTO_RECORD, next.autoRecord)
            putString(KEY_RECORD_CALLS, next.recordCalls.name)
            putString(KEY_RECORD_SOURCE, next.recordSource.name)
            putBoolean(KEY_DIALPAD_TONES, next.dialpadTones)
            putString(KEY_QUICK_REPLIES, JSONArray(next.quickReplies).toString())
            putString(KEY_SPEED_DIAL, SpeedDials.encode(next.speedDial))
        }
        _state.value = next
    }

    private fun read(): SettingsState {
        val defaults = SettingsState()
        val replies = prefs.getString(KEY_QUICK_REPLIES, null)?.let { json ->
            runCatching { JSONArray(json).let { array -> List(array.length()) { array.getString(it) } } }.getOrNull()
        } ?: defaultReplies
        return SettingsState(
            alwaysFullScreen = prefs.getBoolean(KEY_FULL_SCREEN, defaults.alwaysFullScreen),
            networkNameForContacts = prefs.getBoolean(KEY_NETWORK_NAME, defaults.networkNameForContacts),
            announceCaller = enumOr(prefs.getString(KEY_ANNOUNCE_CALLER, null), defaults.announceCaller),
            autoRecord = prefs.getBoolean(KEY_AUTO_RECORD, defaults.autoRecord),
            recordCalls = enumOr(prefs.getString(KEY_RECORD_CALLS, null), defaults.recordCalls),
            recordSource = enumOr(prefs.getString(KEY_RECORD_SOURCE, null), defaults.recordSource),
            dialpadTones = prefs.getBoolean(KEY_DIALPAD_TONES, defaults.dialpadTones),
            quickReplies = replies,
            speedDial = SpeedDials.decode(prefs.getString(KEY_SPEED_DIAL, null)),
        )
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default

    private companion object {
        const val KEY_FULL_SCREEN = "always_full_screen"
        const val KEY_NETWORK_NAME = "network_name_for_contacts"
        const val KEY_ANNOUNCE_CALLER = "announce_caller"
        const val KEY_AUTO_RECORD = "auto_record"
        const val KEY_RECORD_CALLS = "record_calls"
        const val KEY_RECORD_SOURCE = "record_source"
        const val KEY_DIALPAD_TONES = "dialpad_tones"
        const val KEY_QUICK_REPLIES = "quick_replies"
        const val KEY_SPEED_DIAL = "speed_dial"
    }
}
