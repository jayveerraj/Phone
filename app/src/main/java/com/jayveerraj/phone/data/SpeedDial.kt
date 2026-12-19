package com.jayveerraj.phone.data

import org.json.JSONObject

/**
 * The number a dialpad key calls on a long press. The name is kept as it was when assigned, so the
 * speed dial keeps working and stays recognizable after the contact is renamed or deleted.
 */
data class SpeedDialEntry(
    val number: String,
    /** The contact's name; null for a number typed in. */
    val name: String?,
)

/** What a long press on a dialpad key does. */
sealed interface KeyLongPress {
    /** Acts like a short press: types the key. */
    data object Press : KeyLongPress
    data class Type(val text: String) : KeyLongPress
    data object Voicemail : KeyLongPress
    data class Call(val entry: SpeedDialEntry) : KeyLongPress
    /** Nothing is assigned to [key] yet: offer to assign it. */
    data class Assign(val key: Int) : KeyLongPress
}

/** Logic with no Android dependency (besides org.json), so it can be unit tested on the JVM. */
object SpeedDials {
    /** The keys that can hold a speed dial; 1 is voicemail. */
    val keys: IntRange = 2..9

    /**
     * What a long press on [key] does with [typed] on the dialpad: 0 types "+"; on an empty dialpad
     * 1 calls voicemail and 2–9 call their speed dial (or offer to assign one). Once something is
     * typed, digits are only digits, so a slow press in the middle of a number can't call anyone.
     */
    fun longPress(key: Char, typed: String, assigned: Map<Int, SpeedDialEntry>): KeyLongPress {
        if (key == '0') return KeyLongPress.Type("+")
        val digit = key.digitToIntOrNull()
        if (typed.isNotEmpty() || digit == null) return KeyLongPress.Press
        return when (digit) {
            1 -> KeyLongPress.Voicemail
            in keys -> assigned[digit]?.let { KeyLongPress.Call(it) } ?: KeyLongPress.Assign(digit)
            else -> KeyLongPress.Press
        }
    }

    /** A typed number for the picker's "Use number" choice: the query when it is one, otherwise null. */
    fun typedNumber(query: String): String? {
        if (query.any { it.isLetter() }) return null
        val number = Numbers.dialable(query)
        return number.takeIf { n -> n.any { it.isDigit() } }
    }

    fun encode(entries: Map<Int, SpeedDialEntry>): String {
        val json = JSONObject()
        entries.toSortedMap().forEach { (key, entry) ->
            json.put(key.toString(), JSONObject().put("number", entry.number).put("name", entry.name ?: ""))
        }
        return json.toString()
    }

    /** The stored speed dials; keys outside 2–9 and entries without a number are skipped, unreadable data gives none. */
    fun decode(json: String?): Map<Int, SpeedDialEntry> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            obj.keys().asSequence().mapNotNull { name ->
                val key = name.toIntOrNull()?.takeIf { it in keys } ?: return@mapNotNull null
                val entry = obj.optJSONObject(name) ?: return@mapNotNull null
                val number = entry.optString("number").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                key to SpeedDialEntry(number, entry.optString("name").takeIf { it.isNotBlank() })
            }.toMap()
        }.getOrDefault(emptyMap())
    }
}
