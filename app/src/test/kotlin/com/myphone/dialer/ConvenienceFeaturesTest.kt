package com.myphone.dialer

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.calllog.BestTimeToReach
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.dialing.AssistedDialing
import com.myphone.dialer.domain.dialing.WrongNumberCheck
import com.myphone.dialer.domain.search.SearchableContact
import com.myphone.dialer.domain.search.T9DialerSearchEngine
import com.myphone.dialer.domain.search.UniversalSearchEngine
import com.myphone.dialer.telecom.CallConvenienceTimers
import com.myphone.dialer.ui.settings.SettingsSearchKeywords
import com.myphone.dialer.ui.settings.matchesSettingsSection
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

/** Wrong-number check, dialing help abroad, best time to reach, nicknames and the in-call timers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ConvenienceFeaturesTest {

    private val mom = PhoneContact(
        id = 1L,
        displayName = "Mom",
        phones = listOf(ContactPhone("+919820417392")),
        nicknames = listOf("Mummy"),
    )
    private val ravi = PhoneContact(id = 2L, displayName = "Ravi Shah", phones = listOf(ContactPhone("022 2345 6789")))

    @After
    fun tearDown() {
        CallConvenienceTimers.reset()
    }

    // --- Wrong-number check ---------------------------------------------------------------------

    @Test
    fun `a typed number one digit off a contact's asks about that contact`() {
        val suggestion = WrongNumberCheck.findLikelyIntended("9820417393", listOf(mom, ravi), "IN")
        assertEquals("Mom", suggestion?.contactName)
        assertEquals("+919820417392", suggestion?.contactNumber)
        // Same with the trunk 0 or the country code typed.
        assertEquals("Mom", WrongNumberCheck.findLikelyIntended("09820417393", listOf(mom), "IN")?.contactName)
        assertEquals("Mom", WrongNumberCheck.findLikelyIntended("+91 98204 17393", listOf(mom), "IN")?.contactName)
    }

    @Test
    fun `two neighbouring digits swapped is a slip too, two far-apart changes are not`() {
        assertEquals("Mom", WrongNumberCheck.findLikelyIntended("9820413792", listOf(mom), "IN")?.contactName)
        assertEquals("Ravi Shah", WrongNumberCheck.findLikelyIntended("022 2354 6789", listOf(ravi), "IN")?.contactName)
        assertNull(WrongNumberCheck.findLikelyIntended("1820417393", listOf(mom), "IN"))
        assertNull("a digit missing changes the length", WrongNumberCheck.findLikelyIntended("982041739", listOf(mom), "IN"))
    }

    @Test
    fun `the check stays quiet for saved numbers, known numbers, ties and service codes`() {
        assertNull(WrongNumberCheck.findLikelyIntended("98204 17392", listOf(mom), "IN"))
        assertNull(
            "Called before, so it is a real number",
            WrongNumberCheck.findLikelyIntended("9820417393", listOf(mom), "IN", isKnownNumber = { true }),
        )
        val sister = PhoneContact(id = 3L, displayName = "Sister", phones = listOf(ContactPhone("+919820417394")))
        assertNull("Two contacts equally close", WrongNumberCheck.findLikelyIntended("9820417393", listOf(mom, sister), "IN"))
        assertNull(WrongNumberCheck.findLikelyIntended("*121#", listOf(mom), "IN"))
        assertNull(WrongNumberCheck.findLikelyIntended("112", listOf(mom), "IN"))
        assertNull("short codes are not phone numbers", WrongNumberCheck.findLikelyIntended("12345", listOf(mom), "IN"))
    }

    // --- Dialing help abroad --------------------------------------------------------------------

    @Test
    fun `while roaming a home number without a country code gets the home code`() {
        assertEquals("+919820417392", AssistedDialing.homeNumberAbroad("98204 17392", "IN", "AE"))
        assertEquals("+919820417392", AssistedDialing.homeNumberAbroad("09820417392", "in", "ae"))
        assertEquals("+912223456789", AssistedDialing.homeNumberAbroad("022 2345 6789", "IN", "GB"))
        assertEquals("+14158927401", AssistedDialing.homeNumberAbroad("(415) 892-7401", "US", "IN"))
        assertEquals("+14158927401", AssistedDialing.homeNumberAbroad("1 415 892 7401", "US", "IN"))
        assertEquals("Italy keeps its 0", "+390612345678", AssistedDialing.homeNumberAbroad("06 1234 5678", "IT", "FR"))
    }

    @Test
    fun `numbers are left alone at home, with a code, for codes, and between countries sharing one`() {
        assertNull(AssistedDialing.homeNumberAbroad("98204 17392", "IN", "IN"))
        assertNull(AssistedDialing.homeNumberAbroad("+44 20 7946 0958", "IN", "AE"))
        assertNull(AssistedDialing.homeNumberAbroad("0044 20 7946 0958", "IN", "AE"))
        assertNull(AssistedDialing.homeNumberAbroad("*121#", "IN", "AE"))
        assertNull(AssistedDialing.homeNumberAbroad("1800,123", "IN", "AE"))
        assertNull(AssistedDialing.homeNumberAbroad("112", "IN", "AE"))
        assertNull("US and Canada share +1", AssistedDialing.homeNumberAbroad("415 892 7401", "US", "CA"))
        assertNull("unknown SIM country", AssistedDialing.homeNumberAbroad("98204 17392", null, "AE"))
        assertNull(AssistedDialing.homeNumberAbroad("12345", "IN", "AE"))
    }

    // --- Best time to reach ---------------------------------------------------------------------

    private val zone = ZoneId.of("Asia/Kolkata")

    private fun at(day: Int, hour: Int): Long =
        LocalDateTime.of(2026, 12, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun call(id: Long, time: Long, type: CallDirectionType, seconds: Long) =
        CallLogEntry(id = id, number = "+919820417392", type = type, timestampMillis = time, durationSeconds = seconds)

    @Test
    fun `best time to reach is the slot where calls connect`() {
        // Dec 2026: 1st is a Tuesday. Mornings go unanswered, weekday evenings connect.
        val calls = listOf(
            call(1, at(1, 10), CallDirectionType.OUTGOING, 0),
            call(2, at(2, 9), CallDirectionType.OUTGOING, 0),
            call(3, at(3, 11), CallDirectionType.OUTGOING, 0),
            call(4, at(1, 18), CallDirectionType.OUTGOING, 240),
            call(5, at(2, 19), CallDirectionType.OUTGOING, 600),
            call(6, at(3, 18), CallDirectionType.OUTGOING, 120),
            call(7, at(4, 20), CallDirectionType.INCOMING, 300),
            call(8, at(7, 19), CallDirectionType.OUTGOING, 0),
        )
        val now = at(10, 14) // Thursday afternoon
        val window = BestTimeToReach.analyze(calls, "98204 17392", "IN", nowMillis = now, zone = zone)
        assertNotNull(window)
        assertEquals(BestTimeToReach.DayKind.WEEKDAY, window!!.dayKind)
        assertEquals(BestTimeToReach.PartOfDay.EVENING, window.partOfDay)
        assertEquals("weekday evenings (5–9 pm)", window.description)
        assertEquals("the reminder is for 5 pm today", at(10, 17), window.nextStartMillis(now, zone))
        assertEquals("Friday evening opens Friday", at(11, 17), window.nextStartMillis(at(10, 18), zone))
        assertEquals("after Friday comes Monday", at(14, 17), window.nextStartMillis(at(11, 21), zone))
    }

    @Test
    fun `best time to reach needs enough history and a clearly good slot`() {
        val few = listOf(
            call(1, at(1, 18), CallDirectionType.OUTGOING, 240),
            call(2, at(2, 19), CallDirectionType.OUTGOING, 600),
        )
        assertNull(BestTimeToReach.analyzeCalls(few, nowMillis = at(10, 12), zone = zone))
        val coinFlip = (1..8).map { i ->
            call(i.toLong(), at(i, 18), CallDirectionType.OUTGOING, if (i % 2 == 0) 60 else 0)
        }
        assertNull(BestTimeToReach.analyzeCalls(coinFlip, nowMillis = at(10, 12), zone = zone))
    }

    // --- Nickname search ------------------------------------------------------------------------

    @Test
    fun `contacts are found by nickname in search and on the dialpad`() {
        val searchable = listOf(mom.toSearchable(), ravi.toSearchable())
        assertEquals(listOf(1L), T9DialerSearchEngine.filterContactsByText("mummy", searchable).map { it.id })
        // "Mummy" on the keypad is 6-8-6-6-9.
        assertEquals(1L, T9DialerSearchEngine.search("68669", searchable).firstOrNull()?.contact?.id)
        val bhai = SearchableContact(id = 9L, displayName = "Rohan Kapoor", phoneNumbers = listOf("+919811111111"), nicknames = listOf("Bhai"))
        assertEquals(9L, T9DialerSearchEngine.search("2424", listOf(bhai)).single().contact.id)
        val results = UniversalSearchEngine.search(
            query = "mummy",
            contacts = listOf(mom, ravi),
            contactTagsByPhoneKey = emptyMap(),
            callNotes = emptyList(),
            voiceMemos = emptyList(),
            callLogs = emptyList(),
            payments = emptyList(),
        )
        assertEquals(listOf(1L), results.contacts.map { it.id })
    }

    // --- In-call timers -------------------------------------------------------------------------

    @Test
    fun `hang up in N minutes ends that call, and cancelling stops it`() {
        val context = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val ended = mutableListOf<String>()
        CallConvenienceTimers.scheduleHangUp(context, "call-1", minutes = 1, disconnect = { ended += it; true })
        assertEquals("call-1", CallConvenienceTimers.scheduledHangUp.value?.callId)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(3))
        assertEquals(listOf("call-1"), ended)
        assertNull(CallConvenienceTimers.scheduledHangUp.value)

        CallConvenienceTimers.scheduleHangUp(context, "call-2", minutes = 1, disconnect = { ended += it; true })
        CallConvenienceTimers.cancelHangUp()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(3))
        assertEquals(listOf("call-1"), ended)

        CallConvenienceTimers.scheduleHangUp(context, "call-3", minutes = 5, disconnect = { ended += it; true })
        CallConvenienceTimers.onCallEnded("call-3")
        assertNull("the call ended first", CallConvenienceTimers.scheduledHangUp.value)
    }

    @Test
    fun `a call left on hold for 2 minutes raises a reminder until it is resumed`() {
        val context = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val heldAt = System.currentTimeMillis()
        CallConvenienceTimers.onHoldStateChanged(context, "c2", isHolding = true, heldSinceMillis = heldAt, enabled = true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(60))
        assertNull(CallConvenienceTimers.holdReminder.value)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(90))
        assertEquals("c2", CallConvenienceTimers.holdReminder.value?.callId)

        CallConvenienceTimers.onHoldStateChanged(context, "c2", isHolding = false, heldSinceMillis = heldAt, enabled = true)
        assertNull(CallConvenienceTimers.holdReminder.value)

        CallConvenienceTimers.onHoldStateChanged(context, "c3", isHolding = true, heldSinceMillis = heldAt, enabled = false)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10))
        assertNull("switched off in Settings", CallConvenienceTimers.holdReminder.value)
    }

    @Test
    fun `dismissing the hold reminder stops it for that hold`() {
        val context = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        CallConvenienceTimers.onHoldStateChanged(
            context, "c2", isHolding = true, heldSinceMillis = System.currentTimeMillis(), enabled = true,
        )
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(3))
        assertNotNull(CallConvenienceTimers.holdReminder.value)
        CallConvenienceTimers.dismissHoldReminder()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10))
        assertNull(CallConvenienceTimers.holdReminder.value)
    }

    // --- Settings -------------------------------------------------------------------------------

    @Test
    fun `the new switches are on by default and findable in Settings search`() {
        val settings = com.myphone.dialer.data.AppSettings()
        assertTrue(settings.wrongNumberCheckEnabled)
        assertTrue(settings.assistedDialingEnabled)
        assertTrue(settings.holdReminderEnabled)
        assertTrue(settings.lowBatteryCallHelperEnabled)
        for (query in listOf("wrong number", "did you mean", "abroad", "roaming", "on hold", "low battery")) {
            assertTrue(query, matchesSettingsSection("Sounds & calling", SettingsSearchKeywords.SOUNDS, query))
        }
        assertFalse(matchesSettingsSection("Sounds & calling", SettingsSearchKeywords.SOUNDS, "zebra"))
    }
}
