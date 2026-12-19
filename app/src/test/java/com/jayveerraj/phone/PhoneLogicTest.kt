package com.jayveerraj.phone

import com.jayveerraj.phone.data.CallEntry
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.data.RecordCalls
import com.jayveerraj.phone.data.Recents
import com.jayveerraj.phone.data.SettingsState
import com.jayveerraj.phone.recording.AutoRecordTap
import com.jayveerraj.phone.recording.autoRecordTap
import com.jayveerraj.phone.reminder.CallReminder
import com.jayveerraj.phone.reminder.RemindIn
import com.jayveerraj.phone.reminder.Reminders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NumbersTest {
    @Test
    fun sameNumberWrittenDifferently() {
        assertTrue(Numbers.same("+91 98765 43210", "098765-43210"))
        assertTrue(Numbers.same("9876543210", "+919876543210"))
        assertFalse(Numbers.same("+91 98765 43210", "+91 98765 43211"))
        assertFalse(Numbers.same("", ""))
    }

    @Test
    fun dialpadMatchPrefersWordStarts() {
        assertEquals(3, Numbers.dialpadMatch("533", "Ann Lee", emptyList()))
        assertEquals(3, Numbers.dialpadMatch("266", "Ann Lee", emptyList()))
        assertEquals(2, Numbers.dialpadMatch("26653", "Ann Lee", emptyList()))
        assertEquals(1, Numbers.dialpadMatch("4321", "Ann Lee", listOf("+91 98765 43210")))
        assertNull(Numbers.dialpadMatch("999", "Ann Lee", listOf("+91 98765 43210")))
        assertNull(Numbers.dialpadMatch("", "Ann Lee", emptyList()))
    }

    @Test
    fun textSearchMatchesNamesAndOnlyNumericQueriesMatchNumbers() {
        assertTrue(Numbers.textMatch("ann", "Ann Lee", emptyList()))
        assertTrue(Numbers.textMatch("98765 432", "Ann Lee", listOf("+91 98765 43210")))
        assertFalse(Numbers.textMatch("a9", "Ann Lee", listOf("+91 98765 43210")))
    }

    @Test
    fun formatsDurations() {
        assertEquals("0:05", Numbers.duration(5))
        assertEquals("12:30", Numbers.duration(750))
        assertEquals("1:02:03", Numbers.duration(3723))
    }

    @Test
    fun initialsSkipNumbers() {
        assertEquals("AL", Numbers.initials("Ann Lee Smith"))
        assertEquals("", Numbers.initials("+91 98765"))
    }
}

class RecentsTest {
    private fun call(id: Long, number: String, date: Long, presentation: Int = 1) =
        CallEntry(id, number, null, 1, date, 0, null, presentation)

    private val sameDay = { a: Long, b: Long -> a / 100 == b / 100 }

    @Test
    fun groupsConsecutiveCallsFromTheSameNumberOnTheSameDay() {
        val groups = Recents.group(
            listOf(
                call(1, "+919876543210", 250),
                call(2, "09876543210", 240),
                call(3, "+911111111111", 230),
                call(4, "+919876543210", 220),
                call(5, "+919876543210", 150),
            ),
            sameDay,
        )
        assertEquals(listOf(listOf(1L, 2L), listOf(3L), listOf(4L), listOf(5L)), groups.map { g -> g.entries.map { it.id } })
    }

    @Test
    fun hiddenCallersGroupTogetherButNotWithNumbers() {
        val groups = Recents.group(listOf(call(1, "", 250, 2), call(2, "", 240, 2), call(3, "+919876543210", 230)), sameDay)
        assertEquals(2, groups.size)
        assertEquals(2, groups[0].entries.size)
    }
}

class SettingsTest {
    @Test
    fun autoRecordFollowsTheToggleAndTheChoiceOfCalls() {
        assertFalse(SettingsState(autoRecord = false).shouldAutoRecord(incoming = true))
        val incomingOnly = SettingsState(autoRecord = true, recordCalls = RecordCalls.INCOMING)
        assertTrue(incomingOnly.shouldAutoRecord(incoming = true))
        assertFalse(incomingOnly.shouldAutoRecord(incoming = false))
        assertTrue(SettingsState(autoRecord = true, recordCalls = RecordCalls.ALL).shouldAutoRecord(incoming = false))
    }

    @Test
    fun tileTurnsOnOnlyWithTheMicrophoneAndAlwaysTurnsOff() {
        assertEquals(AutoRecordTap.TURN_ON, autoRecordTap(autoRecord = false, micGranted = true))
        assertEquals(AutoRecordTap.OPEN_SETTINGS, autoRecordTap(autoRecord = false, micGranted = false))
        assertEquals(AutoRecordTap.TURN_OFF, autoRecordTap(autoRecord = true, micGranted = true))
        assertEquals(AutoRecordTap.TURN_OFF, autoRecordTap(autoRecord = true, micGranted = false))
    }
}

class CallRemindersTest {
    @Test
    fun remindersComeDueAfterTheChosenTime() {
        val now = 1_700_000_000_000L
        assertEquals(now + 15 * 60_000, Reminders.dueAt(now, RemindIn.MINUTES_15))
        assertEquals(now + 60 * 60_000, Reminders.dueAt(now, RemindIn.HOUR_1))
        assertEquals(now + 3 * 60 * 60_000, Reminders.dueAt(now, RemindIn.HOURS_3))
    }

    @Test
    fun storageKeepsEveryFieldIncludingMissingNamesAndOddCharacters() {
        val reminders = listOf(
            CallReminder(1, "+91 98765 43210", "Ann \"Lee\", [work]\n", 2_000),
            CallReminder(2, "*123#", null, 3_000),
        )
        assertEquals(reminders, Reminders.decode(Reminders.encode(reminders)))
    }

    @Test
    fun unreadableOrIncompleteStorageIsSkipped() {
        assertEquals(emptyList<CallReminder>(), Reminders.decode(null))
        assertEquals(emptyList<CallReminder>(), Reminders.decode("not json"))
        val decoded = Reminders.decode("""[{"id":1,"number":"","at":5},{"id":2,"number":"123"},{"id":3,"number":"456","at":7},4]""")
        assertEquals(listOf(CallReminder(3, "456", null, 7)), decoded)
    }

    @Test
    fun oneReminderPerNumberSoonestFirst() {
        val first = CallReminder(1, "+919876543210", null, 5_000)
        val other = CallReminder(2, "+911111111111", null, 9_000)
        val again = CallReminder(3, "098765 43210", "Ann", 7_000)
        assertEquals(listOf(again, other), Reminders.add(listOf(first, other), again))
    }

    @Test
    fun idsStayUniqueWithinTheSameMillisecond() {
        val existing = listOf(CallReminder(1_000, "1", null, 1))
        assertEquals(1_001L, Reminders.nextId(existing, 1_000))
        assertEquals(5_000L, Reminders.nextId(existing, 5_000))
    }
}
