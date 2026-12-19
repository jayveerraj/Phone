package com.jayveerraj.phone.data

import android.content.Context
import android.telecom.PhoneAccountHandle
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** A SIM as it is remembered: its PhoneAccountHandle's component name (flattened) and id. */
data class SimKey(val component: String, val id: String)

val PhoneAccountHandle.simKey: SimKey get() = SimKey(componentName.flattenToString(), id)

/** Logic with no Android dependency (besides org.json), so it can be unit tested on the JVM. */
object SimChoices {
    /** [choices] with [sim] remembered for [number], or forgotten when [sim] is null. Numbers without digits are left out. */
    fun set(choices: Map<String, SimKey>, number: String, sim: SimKey?): Map<String, SimKey> {
        val key = Numbers.key(number)
        if (key.isEmpty()) return choices
        return if (sim == null) choices - key else choices + (key to sim)
    }

    /**
     * The SIM remembered for [number] among the [available] ones, or null: when none is remembered,
     * when it's no longer in the phone (it's kept in case the SIM comes back), or with only one SIM.
     */
    fun <T> pick(choices: Map<String, SimKey>, number: String, available: List<T>, keyOf: (T) -> SimKey): T? {
        if (available.size < 2) return null
        val sim = choices[Numbers.key(number)] ?: return null
        return available.firstOrNull { keyOf(it) == sim }
    }

    fun encode(choices: Map<String, SimKey>): String {
        val json = JSONObject()
        choices.toSortedMap().forEach { (number, sim) ->
            json.put(number, JSONObject().put("component", sim.component).put("id", sim.id))
        }
        return json.toString()
    }

    /** The remembered SIMs; entries without a component or id are skipped, unreadable data gives none. */
    fun decode(json: String?): Map<String, SimKey> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            obj.keys().asSequence().mapNotNull { number ->
                val entry = obj.optJSONObject(number) ?: return@mapNotNull null
                val component = entry.optString("component").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val id = entry.optString("id").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                number to SimKey(component, id)
            }.toMap()
        }.getOrDefault(emptyMap())
    }
}

/** Which SIM to call each number on, by [Numbers.key], kept in SharedPreferences. */
class RememberedSims(context: Context) {
    private val prefs = context.getSharedPreferences("remembered_sims", Context.MODE_PRIVATE)
    private val _choices = MutableStateFlow(SimChoices.decode(prefs.getString(KEY, null)))
    val choices: StateFlow<Map<String, SimKey>> = _choices.asStateFlow()

    /** Remembers [sim] for [number]; null forgets it, so calls go out on the default SIM (or ask) again. */
    @Synchronized
    fun set(number: String, sim: PhoneAccountHandle?) {
        val next = SimChoices.set(_choices.value, number, sim?.simKey)
        if (next == _choices.value) return
        prefs.edit { putString(KEY, SimChoices.encode(next)) }
        _choices.value = next
    }

    /** The SIM remembered for [number], if it is one of [sims] and there's more than one. */
    fun forNumber(number: String, sims: List<Sim>): PhoneAccountHandle? = find(_choices.value, number, sims)

    companion object {
        private const val KEY = "choices"

        fun find(choices: Map<String, SimKey>, number: String, sims: List<Sim>): PhoneAccountHandle? =
            SimChoices.pick(choices, number, sims) { it.handle.simKey }?.handle
    }
}
