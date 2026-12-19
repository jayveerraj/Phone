package com.jayveerraj.phone.data

/** Logic with no Android dependency, so it can be unit tested on the JVM. */
object Numbers {
    /**
     * A key under which the same number written differently (`+91 98765 43210`, `098765-43210`)
     * compares equal: its last 10 digits, the length of a national number in most countries.
     */
    fun key(number: String?): String = number.orEmpty().filter { it.isDigit() }.takeLast(10)

    fun same(a: String?, b: String?): Boolean {
        val keyA = key(a)
        return keyA.isNotEmpty() && keyA == key(b)
    }

    /** What the dialpad shows and dials: digits plus the characters a dial string may hold. */
    fun dialable(input: String): String = input.filter { it.isDigit() || it in "+*#,;" }

    private val t9 = mapOf(
        'a' to '2', 'b' to '2', 'c' to '2', 'd' to '3', 'e' to '3', 'f' to '3',
        'g' to '4', 'h' to '4', 'i' to '4', 'j' to '5', 'k' to '5', 'l' to '5',
        'm' to '6', 'n' to '6', 'o' to '6', 'p' to '7', 'q' to '7', 'r' to '7', 's' to '7',
        't' to '8', 'u' to '8', 'v' to '8', 'w' to '9', 'x' to '9', 'y' to '9', 'z' to '9',
    )

    /** The keys spelling each word of [name] on a phone keypad, e.g. "Ann Lee" -> ["266", "533"]. */
    fun t9Words(name: String): List<String> = name.lowercase()
        .split(' ', '-', '.', '_')
        .filter { it.isNotEmpty() }
        .map { word -> word.mapNotNull { c -> if (c.isDigit()) c else t9[c] }.joinToString("") }
        .filter { it.isNotEmpty() }

    /**
     * How well a contact matches what was typed on the dialpad, or null if it doesn't:
     * 3 when a word of the name starts with the keys, 2 when the whole name typed without spaces
     * does, 1 when one of the numbers contains the digits.
     */
    fun dialpadMatch(query: String, name: String, numbers: List<String>): Int? {
        val digits = query.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        val words = t9Words(name)
        return when {
            words.any { it.startsWith(digits) } -> 3
            words.joinToString("").startsWith(digits) -> 2
            numbers.any { number -> number.filter { it.isDigit() }.contains(digits) } -> 1
            else -> null
        }
    }

    fun textMatch(query: String, name: String, numbers: List<String>): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        if (name.contains(q, ignoreCase = true)) return true
        // Only a query that looks like a number (no letters) searches the numbers.
        if (q.any { it.isLetter() }) return false
        val digits = q.filter { it.isDigit() }
        return digits.isNotEmpty() && numbers.any { number -> number.filter { it.isDigit() }.contains(digits) }
    }

    /** Initials for an avatar: "Ann Lee" -> "AL"; a number or empty name -> "". */
    fun initials(name: String): String = name.split(' ')
        .filter { it.firstOrNull()?.isLetter() == true }
        .take(2)
        .joinToString("") { it.first().uppercase() }

    /** "1:05", "12:30" or "1:02:03" for a duration in seconds. */
    fun duration(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }
}

/** One row of the system call log. */
data class CallEntry(
    val id: Long,
    val number: String,
    val cachedName: String?,
    val type: Int,
    val date: Long,
    val durationSeconds: Long,
    val accountId: String?,
    /** Hidden or unknown callers: CallLog.Calls.PRESENTATION_*; 1 is a normal number. */
    val presentation: Int,
)

/** Consecutive calls with the same number on the same day, shown as one row in Recents. */
data class RecentGroup(val entries: List<CallEntry>) {
    val latest: CallEntry get() = entries.first()
    val key: Long get() = latest.id
}

object Recents {
    /** Groups [entries] (newest first) the way Recents shows them. */
    fun group(entries: List<CallEntry>, sameDay: (Long, Long) -> Boolean): List<RecentGroup> {
        val groups = mutableListOf<MutableList<CallEntry>>()
        for (entry in entries) {
            val current = groups.lastOrNull()
            val previous = current?.last()
            val joins = previous != null &&
                previous.presentation == entry.presentation &&
                (Numbers.same(previous.number, entry.number) || (previous.number.isEmpty() && entry.number.isEmpty())) &&
                sameDay(previous.date, entry.date)
            if (joins) current.add(entry) else groups.add(mutableListOf(entry))
        }
        return groups.map { RecentGroup(it) }
    }
}
