package com.myphone.dialer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.CallbackReminderRecurrence
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.BlockingSettings
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.WildcardPhoneMatcher
import com.myphone.dialer.domain.contacts.ContactHygieneAnalyzer
import com.myphone.dialer.domain.export.CallLogCsvExporter
import com.myphone.dialer.domain.spam.SpamProtectionEngine
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.system.AppLog
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.telecom.CallNotificationManager
import com.myphone.dialer.telecom.EmergencyCallGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Regression tests for the full-codebase bug-hunt sweep (v1.33.0).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BugHuntRegressionTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `emergency guard opens a two hour callback window after an outgoing emergency call`() {
        val start = 1_800_000_000_000L
        assertFalse(EmergencyCallGuard.isWithinCallbackWindow(context, start))

        EmergencyCallGuard.recordOutgoingEmergencyCall(context, start)

        assertTrue(EmergencyCallGuard.isWithinCallbackWindow(context, start + 60L * 60L * 1000L))
        assertTrue(
            "A private-number PSAP callback must bypass MyPhone blocking",
            EmergencyCallGuard.shouldBypassBlocking(context, null, null, start + 5L * 60L * 1000L),
        )
        assertFalse(
            EmergencyCallGuard.isWithinCallbackWindow(
                context,
                start + EmergencyCallGuard.CALLBACK_WINDOW_MILLIS + 1L,
            ),
        )
    }

    @Test
    fun `emergency numbers always bypass blocking even without a recent outgoing emergency call`() {
        assertTrue(EmergencyCallGuard.shouldBypassBlocking(context, null, "112", nowMillis = 0L))
        assertFalse(EmergencyCallGuard.shouldBypassBlocking(context, null, "+919876543210", nowMillis = 0L))
    }

    @Test
    fun `callback reminder stays private on the lock screen and Call Now requires unlocking`() {
        val reminder = CallbackReminder(
            id = 9L,
            phoneKey = "+919876543210",
            phoneNumber = "+919876543210",
            displayName = "Dr. Rao",
            noteText = "Discuss biopsy result",
            remindAtMillis = System.currentTimeMillis() + 60_000L,
            createdAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis(),
        )
        val notification = CallNotificationManager.buildCallbackReminderNotification(context, reminder)

        assertEquals(android.app.Notification.VISIBILITY_PRIVATE, notification.visibility)
        val publicVersion = notification.publicVersion
        assertNotNull("A redacted lock-screen version must be provided", publicVersion)
        val publicText = publicVersion!!.extras.getCharSequence("android.title").toString() + " " +
            publicVersion.extras.getCharSequence("android.text").toString()
        assertFalse(publicText.contains("Rao"))
        assertFalse(publicText.contains("biopsy"))

        val callNow = notification.actions.first { it.title.toString() == "Call Now" }
        assertTrue("Call Now must not dial from a locked phone", callNow.isAuthenticationRequired)

        val channel = context.getSystemService(android.app.NotificationManager::class.java)
            .getNotificationChannel(CallNotificationManager.CHANNEL_REMINDERS)
        assertNotNull(channel)
        assertTrue(channel.lockscreenVisibility != android.app.Notification.VISIBILITY_PUBLIC)
    }

    @Test
    fun `E164 formatting only writes numbers the platform validates for the home country`() {
        assertEquals("+390612345678", ContactHygieneAnalyzer.toE164IfPossible("06 1234 5678", "IT"))
        assertEquals("+79123456789", ContactHygieneAnalyzer.toE164IfPossible("8 912 345-67-89", "RU"))
        assertEquals("+919876543210", ContactHygieneAnalyzer.toE164IfPossible("98765 43210", "IN"))
        assertNull(ContactHygieneAnalyzer.toE164IfPossible("12345", "IN"))
    }

    @Test
    fun `domestic wildcard rules never match foreign numbers`() {
        assertFalse(
            "+1 404 (Atlanta) must not be blocked by India's 140* telemarketing rule",
            WildcardPhoneMatcher.matchesNormalizedPattern("140*", "+14045551234", defaultCountryIso = "IN"),
        )
        assertTrue(WildcardPhoneMatcher.matchesNormalizedPattern("140*", "1401234567", defaultCountryIso = "IN"))
        assertTrue(WildcardPhoneMatcher.matchesNormalizedPattern("+1404*", "+14045551234", defaultCountryIso = "IN"))
    }

    @Test
    fun `strict focus shield also blocks withheld numbers`() {
        val decision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = null,
                presentation = android.telecom.TelecomManager.PRESENTATION_RESTRICTED,
            ),
            rules = emptyList(),
            settings = BlockingSettings(strictFocusShieldActive = true),
            currentMinuteOfDay = 12 * 60,
        )
        assertTrue(decision is BlockDecision.Blocked)
        assertEquals(BlockReason.UNKNOWN_OR_PRIVATE, (decision as BlockDecision.Blocked).reason)
    }

    @Test
    fun `monthly reminder keeps its day of month and snoozes do not shift the series`() {
        val utc = ZoneId.of("UTC")
        val jan31 = LocalDateTime.of(2027, 1, 31, 10, 0).atZone(utc).toInstant().toEpochMilli()
        val feb28 = LocalDateTime.of(2027, 2, 28, 10, 0).atZone(utc).toInstant().toEpochMilli()
        val mar31 = LocalDateTime.of(2027, 3, 31, 10, 0).atZone(utc).toInstant().toEpochMilli()
        val monthly = CallbackReminderRecurrence.MONTHLY
        assertEquals(feb28, monthly.computeNextOccurrenceMillis(jan31, jan31, utc, seriesAnchorMillis = jan31))
        assertEquals(mar31, monthly.computeNextOccurrenceMillis(feb28, feb28, utc, seriesAnchorMillis = jan31))

        val weeklyAnchor = LocalDateTime.of(2027, 3, 1, 9, 0).atZone(utc).toInstant().toEpochMilli()
        val snoozedFire = weeklyAnchor + 15L * 60_000L
        assertEquals(
            "A snoozed 9:15 fire must not move the weekly series off 9:00",
            weeklyAnchor + 7L * 24L * 3_600_000L,
            CallbackReminderRecurrence.WEEKLY.computeNextOccurrenceMillis(
                snoozedFire,
                snoozedFire,
                utc,
                seriesAnchorMillis = weeklyAnchor,
            ),
        )
    }

    @Test
    fun `carrier short codes are not flagged as malformed spam`() {
        for (code in listOf("121", "198", "611")) {
            assertEquals(code, SpamVerdict.NONE, SpamProtectionEngine.assess(code, defaultCountryIso = "IN").verdict)
        }
    }

    @Test
    fun `csv export keeps phone numbers as text and neutralizes formulas`() {
        assertEquals("'+919876543210", CallLogCsvExporter.escapeCsvField("+919876543210"))
        assertEquals("'=HYPERLINK(\"x\")".let { "\"" + it.replace("\"", "\"\"") + "\"" }, CallLogCsvExporter.escapeCsvField("=HYPERLINK(\"x\")"))
        assertEquals("Raju", CallLogCsvExporter.escapeCsvField("Raju"))
    }

    @Test
    fun `handled failures are recorded without their messages and cancellation is never swallowed`() {
        AppLog.clear()
        val result = runCatchingLogged<Int> { throw IllegalStateException("caller +919876543210 Priya") }
        assertTrue(result.isFailure)
        val report = AppLog.recentForReport()
        assertEquals(1, report.size)
        assertTrue(report.single().startsWith("IllegalStateException at "))
        assertFalse(report.single().contains("9876543210"))
        assertFalse(report.single().contains("Priya"))

        var rethrown = false
        try {
            runCatchingLogged<Unit> { throw kotlinx.coroutines.CancellationException("cancelled") }
        } catch (expected: kotlinx.coroutines.CancellationException) {
            rethrown = true
        }
        assertTrue("CancellationException must propagate for structured concurrency", rethrown)
        AppLog.clear()
    }
}
