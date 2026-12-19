package com.jayveerraj.phone

import android.provider.CallLog.Calls
import android.telecom.Call
import com.jayveerraj.phone.data.AnnounceCaller
import com.jayveerraj.phone.data.CallEntry
import com.jayveerraj.phone.data.KeyLongPress
import com.jayveerraj.phone.data.NumberKind
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.data.RecordCalls
import com.jayveerraj.phone.data.Recents
import com.jayveerraj.phone.data.SettingsState
import com.jayveerraj.phone.data.SimChoices
import com.jayveerraj.phone.data.SimKey
import com.jayveerraj.phone.data.SpeedDialEntry
import com.jayveerraj.phone.data.SpeedDials
import com.jayveerraj.phone.missed.MissedCallsLogic
import com.jayveerraj.phone.recording.AutoRecordTap
import com.jayveerraj.phone.recording.autoRecordTap
import com.jayveerraj.phone.reminder.CallReminder
import com.jayveerraj.phone.reminder.RemindIn
import com.jayveerraj.phone.reminder.Reminders
import com.jayveerraj.phone.telecom.AnnounceLogic
import com.jayveerraj.phone.telecom.ConferenceLogic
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

    @Test
    fun indianSeriesAreLabelledInAnyFormat() {
        assertEquals(NumberKind.Telemarketer, NumberKind.of("+91 140 1234567", "in"))
        assertEquals(NumberKind.Telemarketer, NumberKind.of("1401234567", "IN"))
        assertEquals(NumberKind.FinancialService, NumberKind.of("+911600123456", "IN"))
        assertEquals(NumberKind.FinancialService, NumberKind.of("00911600123456", "IN"))
        assertNull(NumberKind.of("+91 98765 43210", "IN"))
        assertNull(NumberKind.of("09876543210", "IN"))
        // The series only mean something in India.
        assertNull(NumberKind.of("1401234567", "US"))
    }

    @Test
    fun callsFromAbroadNameTheMainCountryOfTheirCode() {
        assertEquals(NumberKind.International("GB"), NumberKind.of("+44 7911 123456", "IN"))
        assertEquals(NumberKind.International("PK"), NumberKind.of("0092 300 1234567", "IN"))
        assertEquals(NumberKind.International("RU"), NumberKind.of("+7 912 345 6789", "IN"))
        // +1 is shared by the US, Canada and the Caribbean.
        assertEquals(NumberKind.International(null), NumberKind.of("+1 876 555 0100", "IN"))
        assertEquals(NumberKind.International("IN"), NumberKind.of("011 91 98765 43210", "US"))
        assertNull(NumberKind.of("+1 212 555 0100", "CA"))
        assertNull(NumberKind.of("+44 7911 123456", "ZZ"))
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

class SpeedDialTest {
    private val ann = SpeedDialEntry("+91 98765 43210", "Ann Lee")
    private val assigned = mapOf(2 to ann)

    @Test
    fun longPressOnAnEmptyDialpadCallsVoicemailOrTheSpeedDial() {
        assertEquals(KeyLongPress.Voicemail, SpeedDials.longPress('1', "", assigned))
        assertEquals(KeyLongPress.Call(ann), SpeedDials.longPress('2', "", assigned))
        assertEquals(KeyLongPress.Assign(9), SpeedDials.longPress('9', "", assigned))
    }

    @Test
    fun longPressWhileTypingOnlyTypes() {
        assertEquals(KeyLongPress.Press, SpeedDials.longPress('1', "98", assigned))
        assertEquals(KeyLongPress.Press, SpeedDials.longPress('2', "98", assigned))
        assertEquals(KeyLongPress.Press, SpeedDials.longPress('5', "*", assigned))
        assertEquals(KeyLongPress.Type("+"), SpeedDials.longPress('0', "", assigned))
        assertEquals(KeyLongPress.Type("+"), SpeedDials.longPress('0', "00", assigned))
        assertEquals(KeyLongPress.Press, SpeedDials.longPress('#', "", assigned))
    }

    @Test
    fun onlyQueriesWithoutLettersCanBeUsedAsANumber() {
        assertEquals("+919876543210", SpeedDials.typedNumber("+91 98765-43210"))
        assertEquals("*123#", SpeedDials.typedNumber("*123#"))
        assertNull(SpeedDials.typedNumber("Ann 2"))
        assertNull(SpeedDials.typedNumber("+ -"))
        assertNull(SpeedDials.typedNumber(""))
    }

    @Test
    fun storageKeepsNumbersNamesAndTypedNumbers() {
        val entries = mapOf(2 to ann, 5 to SpeedDialEntry("*123#", null), 9 to SpeedDialEntry("100", "Police \"emergency\"\n"))
        assertEquals(entries, SpeedDials.decode(SpeedDials.encode(entries)))
        assertEquals(emptyMap<Int, SpeedDialEntry>(), SpeedDials.decode(SpeedDials.encode(emptyMap())))
    }

    @Test
    fun unreadableOrInvalidStorageIsSkipped() {
        assertEquals(emptyMap<Int, SpeedDialEntry>(), SpeedDials.decode(null))
        assertEquals(emptyMap<Int, SpeedDialEntry>(), SpeedDials.decode("not json"))
        val decoded = SpeedDials.decode(
            """{"1":{"number":"123"},"10":{"number":"123"},"x":{"number":"123"},"3":{"number":" "},"4":5,"6":{"number":"456"}}""",
        )
        assertEquals(mapOf(6 to SpeedDialEntry("456", null)), decoded)
    }
}

class SimChoicesTest {
    private val sim1 = SimKey("com.android.phone/com.android.services.telephony.TelephonyConnectionService", "1")
    private val sim2 = SimKey("com.android.phone/com.android.services.telephony.TelephonyConnectionService", "2")
    private val sip = SimKey("com.example.sip/.SipService", "1")

    @Test
    fun theSameNumberWrittenDifferentlyGetsTheRememberedSim() {
        val choices = SimChoices.set(emptyMap(), "+91 98765 43210", sim2)
        assertEquals(sim2, SimChoices.pick(choices, "098765-43210", listOf(sim1, sim2)) { it })
        assertNull(SimChoices.pick(choices, "+91 98765 43211", listOf(sim1, sim2)) { it })
    }

    @Test
    fun choosingAgainReplacesAndNullForgets() {
        val first = SimChoices.set(emptyMap(), "9876543210", sim1)
        val changed = SimChoices.set(first, "+919876543210", sim2)
        assertEquals(mapOf("9876543210" to sim2), changed)
        assertEquals(emptyMap<String, SimKey>(), SimChoices.set(changed, "09876543210", null))
        assertEquals(first, SimChoices.set(first, "*#", sim2))
    }

    @Test
    fun aSimThatIsGoneOrASingleSimPhoneFallsBackToNormal() {
        val choices = SimChoices.set(emptyMap(), "9876543210", sim2)
        // Matched by component and id: another app's account with the same id isn't the same SIM.
        assertNull(SimChoices.pick(choices, "9876543210", listOf(sim1, sip)) { it })
        assertNull(SimChoices.pick(choices, "9876543210", listOf(sim2)) { it })
        assertNull(SimChoices.pick(choices, "", listOf(sim1, sim2)) { it })
    }

    @Test
    fun storageKeepsComponentAndId() {
        val choices = mapOf("9876543210" to sim2, "121" to sip)
        assertEquals(choices, SimChoices.decode(SimChoices.encode(choices)))
    }

    @Test
    fun unreadableOrIncompleteStorageIsSkipped() {
        assertEquals(emptyMap<String, SimKey>(), SimChoices.decode(null))
        assertEquals(emptyMap<String, SimKey>(), SimChoices.decode("not json"))
        val decoded = SimChoices.decode("""{"1":{"component":"a/.B"},"2":{"id":"1"},"3":5,"4":{"component":"a/.B","id":"7"}}""")
        assertEquals(mapOf("4" to SimKey("a/.B", "7")), decoded)
    }
}

class CallerAnnouncementTest {
    private val ringing = AnnounceLogic.RingingCall(hidden = false, spam = false, otherCalls = false, silenced = false)
    private val ringer = AnnounceLogic.Ringer(normal = true, volume = 5, headphones = false, dndAllows = true)

    @Test
    fun onlyIdentifiedCallersRingingAloneAreAnnounced() {
        assertTrue(AnnounceLogic.wanted(AnnounceCaller.ALWAYS, ringing))
        assertTrue(AnnounceLogic.wanted(AnnounceCaller.HEADPHONES, ringing))
        assertFalse(AnnounceLogic.wanted(AnnounceCaller.NEVER, ringing))
        assertFalse(AnnounceLogic.wanted(AnnounceCaller.ALWAYS, ringing.copy(hidden = true)))
        assertFalse(AnnounceLogic.wanted(AnnounceCaller.ALWAYS, ringing.copy(spam = true)))
        assertFalse(AnnounceLogic.wanted(AnnounceCaller.ALWAYS, ringing.copy(otherCalls = true)))
        assertFalse(AnnounceLogic.wanted(AnnounceCaller.ALWAYS, ringing.copy(silenced = true)))
    }

    @Test
    fun announcementsAreOnlyHeardWhenTheRingtoneIs() {
        assertTrue(AnnounceLogic.audible(AnnounceCaller.ALWAYS, ringer))
        assertFalse(AnnounceLogic.audible(AnnounceCaller.ALWAYS, ringer.copy(normal = false)))
        assertFalse(AnnounceLogic.audible(AnnounceCaller.ALWAYS, ringer.copy(volume = 0)))
        assertFalse(AnnounceLogic.audible(AnnounceCaller.ALWAYS, ringer.copy(dndAllows = false)))
        assertFalse(AnnounceLogic.audible(AnnounceCaller.NEVER, ringer.copy(headphones = true)))
    }

    @Test
    fun headphonesOnlyNeedsHeadphones() {
        assertFalse(AnnounceLogic.audible(AnnounceCaller.HEADPHONES, ringer))
        assertTrue(AnnounceLogic.audible(AnnounceCaller.HEADPHONES, ringer.copy(headphones = true)))
        assertFalse(AnnounceLogic.audible(AnnounceCaller.HEADPHONES, ringer.copy(headphones = true, normal = false)))
    }

    @Test
    fun namesAreSaidAndOtherwiseTheNumber() {
        assertEquals(AnnounceLogic.Spoken.Name("Ann Lee"), AnnounceLogic.spoken(" Ann Lee ", "+919876543210", "IN"))
        assertEquals(AnnounceLogic.Spoken.Number("9 8 7 6 5 4 3 2 1 0"), AnnounceLogic.spoken(" ", "+919876543210", "IN"))
        assertEquals(AnnounceLogic.Spoken.Number("1 2 3"), AnnounceLogic.spoken(null, "123", "IN"))
        assertNull(AnnounceLogic.spoken(null, null, "IN"))
        assertNull(AnnounceLogic.spoken(null, "+", "IN"))
    }

    @Test
    fun numbersAreSpokenDigitByDigitWithoutTheHomeCallingCode() {
        assertEquals("9 8 7 6 5 4 3 2 1 0", AnnounceLogic.digits("+91 98765 43210", "IN"))
        assertEquals("0 9 8 7 6 5 4 3 2 1 0", AnnounceLogic.digits("098765-43210", "in"))
        assertEquals("+ 4 4 7 9 1 1 1 2 3 4 5 6", AnnounceLogic.digits("+44 7911 123456", "IN"))
        assertEquals("2 0 2 5 5 5 0 1 2 3", AnnounceLogic.digits("+1 (202) 555-0123", "US"))
        assertEquals("+ 9 1 9 8 7 6 5", AnnounceLogic.digits("+9198765", ""))
    }
}

class ConferenceTest {
    private val separate = Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE
    private val disconnect = Call.Details.CAPABILITY_DISCONNECT_FROM_CONFERENCE
    private val mute = Call.Details.CAPABILITY_MUTE

    @Test
    fun voLteParticipantAddressesBecomeNumbers() {
        assertEquals("+919876543210", ConferenceLogic.participantNumber("+919876543210@ims.mnc001.mcc404.3gppnetwork.org;user=phone"))
        assertEquals("+91 98765 43210", ConferenceLogic.participantNumber("+91 98765 43210;user=phone"))
        assertEquals("09876543210", ConferenceLogic.participantNumber("09876543210@10.0.0.1"))
    }

    @Test
    fun numbersAndOtherAddressesStayAsTheyAre() {
        assertEquals("+91 98765 43210", ConferenceLogic.participantNumber("+91 98765 43210"))
        assertEquals("*123#", ConferenceLogic.participantNumber("*123#"))
        assertEquals("ann@example.com", ConferenceLogic.participantNumber("ann@example.com"))
        assertEquals("@ims.example.com", ConferenceLogic.participantNumber("@ims.example.com"))
        assertEquals("", ConferenceLogic.participantNumber(""))
    }

    @Test
    fun privateAndEndFollowTheirOwnCapability() {
        assertTrue(ConferenceLogic.canSplit(separate or mute, Call.STATE_ACTIVE))
        assertFalse(ConferenceLogic.canDisconnect(separate or mute, Call.STATE_ACTIVE))
        assertTrue(ConferenceLogic.canDisconnect(disconnect, Call.STATE_ACTIVE))
        assertFalse(ConferenceLogic.canSplit(disconnect, Call.STATE_ACTIVE))
        assertFalse(ConferenceLogic.canSplit(mute, Call.STATE_ACTIVE))
        assertFalse(ConferenceLogic.canDisconnect(0, Call.STATE_ACTIVE))
        assertTrue(ConferenceLogic.canDisconnect(separate or disconnect, Call.STATE_HOLDING))
    }

    @Test
    fun peopleLeavingAreListedWithoutActionsAndThoseGoneAreNot() {
        assertTrue(ConferenceLogic.listed(Call.STATE_DISCONNECTING))
        assertFalse(ConferenceLogic.canSplit(separate or disconnect, Call.STATE_DISCONNECTING))
        assertFalse(ConferenceLogic.canDisconnect(separate or disconnect, Call.STATE_DISCONNECTING))
        assertFalse(ConferenceLogic.listed(Call.STATE_DISCONNECTED))
        assertFalse(ConferenceLogic.canSplit(separate or disconnect, Call.STATE_DISCONNECTED))
    }
}

class MissedCallsTest {
    private fun call(id: Long, number: String, type: Int = Calls.MISSED_TYPE, presentation: Int = Calls.PRESENTATION_ALLOWED) =
        CallEntry(id, number, null, type, date = 1_000 - id, durationSeconds = 0, accountId = null, presentation = presentation)

    @Test
    fun countZeroAlwaysRemovesTheNotification() {
        assertNull(MissedCallsLogic.summary(0, null, listOf(call(1, "+919876543210")), now = 0))
        assertNull(MissedCallsLogic.summary(0, "+919876543210", null, now = 0))
    }

    @Test
    fun oneMissedCallCanBeCalledBack() {
        val summary = MissedCallsLogic.summary(1, "+919876543210", listOf(call(1, "+919876543210")), now = 0)!!
        assertEquals(1, summary.count)
        assertEquals(1L, summary.latest.id)
        assertEquals("+919876543210", summary.singleCaller)
    }

    @Test
    fun blockedCallsTelecomCountedAreNoMissedCalls() {
        assertNull(MissedCallsLogic.summary(1, "+911401234567", listOf(call(1, "+911401234567", Calls.BLOCKED_TYPE)), now = 0))
        assertNull(MissedCallsLogic.summary(2, null, emptyList(), now = 0))
        val summary = MissedCallsLogic.summary(2, null, listOf(call(1, "+911401234567", Calls.BLOCKED_TYPE), call(2, "+919876543210")), now = 0)!!
        assertEquals(1, summary.count)
        assertEquals("+919876543210", summary.singleCaller)
    }

    @Test
    fun severalCallsListEachCallerOnceNewestFirst() {
        val calls = listOf(
            call(1, "+919876543210"),
            call(2, "+911111111111"),
            call(3, "098765 43210"),
            call(4, "", presentation = Calls.PRESENTATION_RESTRICTED),
            call(5, "", presentation = Calls.PRESENTATION_UNKNOWN),
        )
        val summary = MissedCallsLogic.summary(5, null, calls, now = 0)!!
        assertEquals(5, summary.count)
        assertEquals(listOf(1L, 2L, 4L), summary.callers.map { it.id })
        assertNull(summary.singleCaller)
    }

    @Test
    fun severalCallsFromOneCallerCanStillBeCalledBack() {
        val summary = MissedCallsLogic.summary(3, null, listOf(call(1, "+919876543210"), call(2, "09876543210"), call(3, "9876543210")), now = 0)!!
        assertEquals(3, summary.count)
        assertEquals("+919876543210", summary.singleCaller)
        val hidden = MissedCallsLogic.summary(2, null, listOf(call(1, "", presentation = 2), call(2, "", presentation = 2)), now = 0)!!
        assertNull(hidden.singleCaller)
    }

    @Test
    fun withoutTheCallLogTelecomsExtrasAreUsed() {
        val one = MissedCallsLogic.summary(1, "+919876543210", null, now = 42)!!
        assertEquals(42L, one.latest.date)
        assertEquals("+919876543210", one.singleCaller)
        val hidden = MissedCallsLogic.summary(1, null, null, now = 42)!!
        assertTrue(MissedCallsLogic.hidden(hidden.latest))
        assertNull(hidden.singleCaller)
        val several = MissedCallsLogic.summary(3, "+919876543210", null, now = 42)!!
        assertEquals(3, several.count)
        assertNull(several.singleCaller)
        assertNull(MissedCallsLogic.summary(-1, null, null, now = 42))
    }

    @Test
    fun aMissingCountFollowsTheCallLog() {
        assertEquals(2, MissedCallsLogic.summary(-1, null, listOf(call(1, "1"), call(2, "2")), now = 0)!!.count)
    }
}