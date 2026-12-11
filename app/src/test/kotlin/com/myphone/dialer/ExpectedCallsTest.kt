package com.myphone.dialer

import android.content.Context
import android.telecom.Connection
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.calendar.ExpectedCallMatcher
import com.myphone.dialer.domain.spam.SpamProtectionMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Expected calls: a number in today's own calendar event isn't treated as suspected spam. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExpectedCallsTest {

    private val now = 1_800_000_000_000L
    private fun event(title: String, location: String = "", description: String = "", hoursFromNow: Long = 2, guests: List<String> = emptyList()) =
        CalendarEventSnapshot(
            eventId = 1,
            title = title,
            beginMillis = now + hoursFromNow * 3_600_000L,
            endMillis = now + (hoursFromNow + 1) * 3_600_000L,
            location = location,
            description = description,
            attendeeEmails = guests,
        )

    @Test
    fun `a number written any usual way in today's event matches the caller`() {
        val events = listOf(event("Plumber 98200 11223"))
        assertEquals(1L, ExpectedCallMatcher.findEvent("+919820011223", events, now)?.eventId)
        assertEquals(1L, ExpectedCallMatcher.findEvent("09820011223", events, now)?.eventId)
        assertEquals(1L, ExpectedCallMatcher.findEvent("+91 98200-11223", listOf(event("Clinic", location = "Call +91 (98200) 11-223")), now)?.eventId)
        assertEquals(1L, ExpectedCallMatcher.findEvent("+912223456789", listOf(event("Gas booking", description = "Agency 022 2345 6789 between 2-5")), now)?.eventId)
    }

    @Test
    fun `different numbers, short codes, invites and stale events don't match`() {
        assertNull(ExpectedCallMatcher.findEvent("+919820011224", listOf(event("Plumber 98200 11223")), now))
        // Separate numbers in the text are never glued together.
        assertNull(ExpectedCallMatcher.findEvent("+919820011223", listOf(event("Room 98200", description = "ext 11223")), now))
        assertNull(ExpectedCallMatcher.findEvent("121", listOf(event("Recharge 121")), now))
        // An invite someone sent you (it has guests) can't vouch for a number.
        assertNull(ExpectedCallMatcher.findEvent("+919820011223", listOf(event("Plumber 98200 11223", guests = listOf("x@example.com"))), now))
        assertNull(ExpectedCallMatcher.findEvent("+919820011223", listOf(event("Plumber 98200 11223", hoursFromNow = -20)), now))
        assertNull(ExpectedCallMatcher.findEvent("+919820011223", listOf(event("Plumber 98200 11223", hoursFromNow = 30)), now))
    }

    private lateinit var context: Context
    private lateinit var dbHelper: AppDatabaseHelper
    private lateinit var dbName: String
    private lateinit var dsFile: File
    private lateinit var settings: SettingsRepository
    private lateinit var spamRepo: SpamReputationRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "expected_calls_${System.nanoTime()}.db"
        dbHelper = AppDatabaseHelper(context, dbName = dbName)
        dsFile = File(context.filesDir, "expected_calls_${System.nanoTime()}.preferences_pb")
        settings = SettingsRepository(context, PreferenceDataStoreFactory.create { dsFile })
        spamRepo = SpamReputationRepository(dbHelper, settings)
        runBlocking { settings.setSpamProtectionMode(SpamProtectionMode.AUTO_REJECT_SPAM) }
    }

    @After
    fun tearDown() {
        dbHelper.close()
        context.deleteDatabase(dbName)
        dsFile.delete()
    }

    private fun repo(expected: Set<String>) = BlockedNumbersRepository(
        context,
        dbHelper,
        settings,
        spamRepo,
        expectedCallLookup = { number -> number in expected },
    )

    private fun evaluate(repo: BlockedNumbersRepository, number: String, verification: Int = Connection.VERIFICATION_STATUS_NOT_VERIFIED) =
        repo.evaluateIncomingWithSpam(
            rawNumber = number,
            verificationStatus = verification,
            defaultCountryIso = "IN",
            currentMinuteOfDay = 12 * 60,
        )

    // A bank's 140-series callback you noted in your calendar: normally scored as telemarketer spam.
    private val bank = "1401234567"

    @Test
    fun `an expected caller isn't labelled or rejected as suspected spam`() {
        val (blocked, spam) = evaluate(repo(emptySet()), bank)
        assertTrue(spam.isSpam)
        assertTrue(blocked is BlockDecision.Blocked)

        val (decision, assessment) = evaluate(repo(setOf(bank)), bank)
        assertEquals(BlockDecision.Allowed, decision)
        assertFalse(assessment.isSpam)
        assertEquals(BlockedNumbersRepository.EXPECTED_FROM_CALENDAR_REASON, assessment.primaryReason)
    }

    @Test
    fun `reported numbers and spoofed caller IDs stay blocked even if they're in your calendar`() {
        spamRepo.reportSpam(bank, defaultCountryIso = "IN")
        val (decision, assessment) = evaluate(repo(setOf(bank)), bank)
        assertTrue(assessment.isSpam)
        assertTrue(decision is BlockDecision.Blocked)

        val spoofed = evaluate(repo(setOf("+919820011223")), "+919820011223", Connection.VERIFICATION_STATUS_FAILED)
        assertTrue(spoofed.first is BlockDecision.Blocked)
    }
}
