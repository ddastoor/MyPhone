package com.myphone.dialer.domain.convenience

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.BlockedCallLog
import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.BlockingSettings
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.calllog.CallContextSummarizer
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallInsightsCalculator
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.domain.telecom.SmartDialClipParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ConvenienceFeaturesDomainTest {

    @Test
    fun `Feature 1 CallContextSummarizer matches India and US variants, excludes live session and blocked logs, and counts missed today`() {
        val zone = ZoneId.of("UTC")
        val nowMillis = Instant.parse("2026-12-03T15:00:00Z").toEpochMilli()
        val sameDayEarlier = Instant.parse("2026-12-03T10:30:00Z").toEpochMilli()
        val sameDayMissed = Instant.parse("2026-12-03T08:15:00Z").toEpochMilli()
        val yesterdayMillis = Instant.parse("2026-12-02T18:00:00Z").toEpochMilli()

        val logs = listOf(
            // Current live call (within 5s of excludeCallStartedAtMillis) -> must be excluded
            CallLogEntry(
                id = 1L,
                number = "+919876543210",
                type = CallDirectionType.INCOMING,
                timestampMillis = nowMillis - 1_000L,
                durationSeconds = 0L,
            ),
            // Blocked call -> must be excluded
            CallLogEntry(
                id = 2L,
                number = "09876543210",
                type = CallDirectionType.BLOCKED,
                timestampMillis = nowMillis - 20_000L,
            ),
            // Most recent real prior call in local 0-prefix format
            CallLogEntry(
                id = 3L,
                number = "09876543210",
                type = CallDirectionType.OUTGOING,
                timestampMillis = sameDayEarlier,
                durationSeconds = 125L,
            ),
            // Missed today in 10-digit format
            CallLogEntry(
                id = 4L,
                number = "9876543210",
                type = CallDirectionType.MISSED,
                timestampMillis = sameDayMissed,
            ),
            // Missed yesterday -> NOT counted in missedTodayCount
            CallLogEntry(
                id = 5L,
                number = "+91 98765 43210",
                type = CallDirectionType.MISSED,
                timestampMillis = yesterdayMillis,
            ),
            // US caller log
            CallLogEntry(
                id = 6L,
                number = "+1 (415) 555-0100",
                type = CallDirectionType.INCOMING,
                timestampMillis = sameDayEarlier,
                durationSeconds = 45L,
            ),
        )

        val notes = listOf(
            CallNote(
                id = 10L,
                sessionKey = "live-session",
                phoneNumber = "+919876543210",
                noteText = "Should not show current session note",
                callTimestampMillis = nowMillis,
                updatedAtMillis = nowMillis,
            ),
            CallNote(
                id = 11L,
                sessionKey = "old-session",
                phoneNumber = "9876543210",
                noteText = "Old note",
                callTimestampMillis = yesterdayMillis,
                updatedAtMillis = yesterdayMillis,
            ),
            CallNote(
                id = 12L,
                sessionKey = "prior-session",
                phoneNumber = "09876543210",
                noteText = "Ask about invoice #402",
                callTimestampMillis = sameDayEarlier,
                updatedAtMillis = sameDayEarlier + 1_000L,
            ),
            CallNote(
                id = 13L,
                sessionKey = "blank-session",
                phoneNumber = "+919876543210",
                noteText = "   ",
                callTimestampMillis = sameDayEarlier + 10_000L,
                updatedAtMillis = sameDayEarlier + 10_000L,
            ),
        )

        val indiaSummary = CallContextSummarizer.summarize(
            rawNumber = "+91 98765-43210",
            callLogs = logs,
            notes = notes,
            defaultCountryIso = "IN",
            excludeSessionKey = "live-session",
            excludeCallStartedAtMillis = nowMillis,
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertNotNull(indiaSummary)
        assertTrue(indiaSummary!!.hasContent)
        assertEquals("Ask about invoice #402", indiaSummary.latestNoteText)
        assertEquals(1, indiaSummary.missedTodayCount)
        assertNotNull(indiaSummary.lastCallSummary)
        assertTrue(indiaSummary.lastCallSummary!!.contains("Outgoing"))
        assertTrue(indiaSummary.lastCallSummary!!.contains("2:05"))

        val usSummary = CallContextSummarizer.summarize(
            rawNumber = "4155550100",
            callLogs = logs,
            notes = notes,
            defaultCountryIso = "US",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertNotNull(usSummary)
        assertTrue(usSummary!!.lastCallSummary!!.contains("Incoming"))
        assertTrue(usSummary.lastCallSummary!!.contains("45s"))
        assertNull(usSummary.latestNoteText)
        assertEquals(0, usSummary.missedTodayCount)
    }

    @Test
    fun `Feature 1 CallContextSummarizer returns null for blank or unmatched numbers`() {
        assertNull(CallContextSummarizer.summarize(null, emptyList(), emptyList()))
        assertNull(CallContextSummarizer.summarize("   ", emptyList(), emptyList()))
        assertNull(CallContextSummarizer.summarize("+919876543210", emptyList(), emptyList(), "IN"))
    }

    @Test
    fun `Feature 2 DirectChatHelper normalizes India and global numbers and builds platform URIs and intents`() {
        assertEquals("+919876543210", DirectChatHelper.normalizeE164ForChat("98765 43210", "IN"))
        assertEquals("+919876543210", DirectChatHelper.normalizeE164ForChat("09876543210", "IN"))
        assertEquals("+14155550100", DirectChatHelper.normalizeE164ForChat("(415) 555-0100", "US"))
        assertEquals("+442079460958", DirectChatHelper.normalizeE164ForChat("+44 20 7946 0958", "IN"))

        assertEquals(
            "whatsapp://send?phone=919876543210",
            DirectChatHelper.buildPlatformUriString("9876543210", DirectChatPlatform.WHATSAPP, "IN"),
        )
        assertEquals(
            "sgnl://signal.me/#p/+919876543210",
            DirectChatHelper.buildPlatformUriString("09876543210", DirectChatPlatform.SIGNAL, "IN"),
        )
        assertEquals(
            "tg://resolve?phone=919876543210",
            DirectChatHelper.buildPlatformUriString("+91 98765 43210", DirectChatPlatform.TELEGRAM, "IN"),
        )
        assertEquals(
            "smsto:+14155550100",
            DirectChatHelper.buildPlatformUriString("4155550100", DirectChatPlatform.SMS, "US"),
        )

        val waIntent = DirectChatHelper.buildPlatformIntent("9876543210", DirectChatPlatform.WHATSAPP, "IN")
        assertNotNull(waIntent)
        assertEquals(Intent.ACTION_VIEW, waIntent!!.action)
        assertEquals("whatsapp://send?phone=919876543210", waIntent.data.toString())

        val smsIntent = DirectChatHelper.buildPlatformIntent("9876543210", DirectChatPlatform.SMS, "IN")
        assertNotNull(smsIntent)
        assertEquals(Intent.ACTION_SENDTO, smsIntent!!.action)
        assertEquals("smsto:+919876543210", smsIntent.data.toString())

        assertNull(DirectChatHelper.buildPlatformIntent("   ", DirectChatPlatform.WHATSAPP, "IN"))
    }

    @Test
    fun `Feature 2 DirectChatHelper launchDirectChat falls back safely to SMS or user feedback when messenger missing`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val launchedIntents = mutableListOf<Intent>()
        var failSchemes = setOf("whatsapp")

        val testContext = object : ContextWrapper(baseContext) {
            override fun startActivity(intent: Intent) {
                launchedIntents += intent
                if (intent.data?.scheme in failSchemes) {
                    throw ActivityNotFoundException("Missing handler for ${intent.data?.scheme}")
                }
            }
        }

        val feedbackMessages = mutableListOf<String>()
        val fallbackResult = DirectChatHelper.launchDirectChat(
            context = testContext,
            rawNumber = "9876543210",
            platform = DirectChatPlatform.WHATSAPP,
            defaultCountryIso = "IN",
            onFeedback = { feedbackMessages += it },
        )
        assertTrue(fallbackResult)
        assertEquals(2, launchedIntents.size)
        assertEquals("whatsapp", launchedIntents[0].data?.scheme)
        assertEquals("smsto", launchedIntents[1].data?.scheme)
        assertEquals("WhatsApp is not installed; opened SMS instead", feedbackMessages.last())

        // Neither messenger nor SMS installed -> returns false and shows Toast when onFeedback is null
        launchedIntents.clear()
        failSchemes = setOf("tg", "smsto")
        val noAppResult = DirectChatHelper.launchDirectChat(
            context = testContext,
            rawNumber = "9876543210",
            platform = DirectChatPlatform.TELEGRAM,
            defaultCountryIso = "IN",
            onFeedback = null,
        )
        assertFalse(noAppResult)
        assertEquals("Telegram is not installed on this device", ShadowToast.getTextOfLatestToast())

        // Blank number returns false safely with feedback
        feedbackMessages.clear()
        assertFalse(
            DirectChatHelper.launchDirectChat(
                context = testContext,
                rawNumber = "   ",
                platform = DirectChatPlatform.SIGNAL,
                defaultCountryIso = "IN",
                onFeedback = { feedbackMessages += it },
            )
        )
        assertTrue(feedbackMessages.single().contains("valid phone number"))
    }

    @Test
    fun `Feature 4 CallBlockingEvaluator skips expired TTL rules while preserving permanent, emergency, and outgoing invariants`() {
        val t0 = 1_700_000_000_000L
        val timedExactRule = BlockRule(
            id = 1L,
            rawPattern = "+919811112222",
            normalizedPattern = "+919811112222",
            kind = RuleKind.EXACT,
            enabled = true,
            expiresAtMillis = t0 + 3_600_000L,
        )
        val timedWildcardRule = BlockRule(
            id = 2L,
            rawPattern = "+91140*",
            normalizedPattern = "+91140*",
            kind = RuleKind.WILDCARD,
            enabled = true,
            expiresAtMillis = t0 + 3_600_000L,
        )
        val permanentWildcardRule = BlockRule(
            id = 3L,
            rawPattern = "+1800*",
            normalizedPattern = "+1800*",
            kind = RuleKind.WILDCARD,
            enabled = true,
            expiresAtMillis = null,
        )
        val rules = listOf(timedExactRule, timedWildcardRule, permanentWildcardRule)
        val settings = BlockingSettings(allowContactsBypassPatterns = true)

        // Before expiry -> timed rules block
        val beforeExact = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "9811112222", defaultCountryIso = "IN"),
            rules = rules,
            settings = settings,
            currentMinuteOfDay = 12 * 60,
            nowMillis = t0 + 1_000L,
        )
        assertTrue(beforeExact is BlockDecision.Blocked)
        assertEquals(BlockReason.EXACT_RULE, (beforeExact as BlockDecision.Blocked).reason)

        val beforeWildcard = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+911409998888", defaultCountryIso = "IN"),
            rules = rules,
            settings = settings,
            currentMinuteOfDay = 12 * 60,
            nowMillis = t0 + 3_599_999L,
        )
        assertTrue(beforeWildcard is BlockDecision.Blocked)
        assertEquals(BlockReason.WILDCARD_PATTERN, (beforeWildcard as BlockDecision.Blocked).reason)

        // At exact expiry boundary and after -> timed rules are skipped
        val atExpiry = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+919811112222", defaultCountryIso = "IN"),
            rules = rules,
            settings = settings,
            currentMinuteOfDay = 12 * 60,
            nowMillis = t0 + 3_600_000L,
        )
        assertEquals(BlockDecision.Allowed, atExpiry)

        val afterExpiryWildcard = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+911409998888", defaultCountryIso = "IN"),
            rules = rules,
            settings = settings,
            currentMinuteOfDay = 12 * 60,
            nowMillis = t0 + 7_200_000L,
        )
        assertEquals(BlockDecision.Allowed, afterExpiryWildcard)

        // Permanent rule remains active far in the future
        val permanentStillBlocks = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+18005550199", defaultCountryIso = "US"),
            rules = rules,
            settings = settings,
            currentMinuteOfDay = 12 * 60,
            nowMillis = t0 + 999_000_000_000L,
        )
        assertTrue(permanentStillBlocks is BlockDecision.Blocked)

        // Emergency & outgoing calls are never blocked
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                context = IncomingCallContext(rawHandle = "112", isEmergency = true, defaultCountryIso = "IN"),
                rules = listOf(
                    BlockRule(99L, "*", "*", RuleKind.WILDCARD, enabled = true, expiresAtMillis = null),
                ),
                settings = settings,
                currentMinuteOfDay = 12 * 60,
                nowMillis = t0,
            ),
        )
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                context = IncomingCallContext(rawHandle = "+919811112222", isIncoming = false, defaultCountryIso = "IN"),
                rules = rules,
                settings = settings,
                currentMinuteOfDay = 12 * 60,
                nowMillis = t0,
            ),
        )
    }

    @Test
    fun `Feature 6 SmartDialClipParser parses extensions, conference PINs, explicit pause or wait, plain numbers, and USSD`() {
        val extDot = SmartDialClipParser.parse("+91 80-4000-1234 ext. 209")
        assertNotNull(extDot)
        assertEquals("+918040001234", extDot!!.baseNumber)
        assertEquals("209", extDot.extensionSequence)
        assertEquals(';', extDot.separator)
        assertEquals("+918040001234;209", extDot.dialableString)
        assertTrue(extDot.hasExtension)

        val shortX = SmartDialClipParser.parse("1-800-555-0199 x402")
        assertNotNull(shortX)
        assertEquals("18005550199", shortX!!.baseNumber)
        assertEquals("402", shortX.extensionSequence)
        assertEquals(';', shortX.separator)
        assertEquals("18005550199;402", shortX.dialableString)
        assertTrue(shortX.hasExtension)

        val pinInvite = SmartDialClipParser.parse("Dial +1 (415) 555-0100, PIN: 482910#")
        assertNotNull(pinInvite)
        assertEquals("+14155550100", pinInvite!!.baseNumber)
        assertEquals("482910#", pinInvite.extensionSequence)
        assertEquals(',', pinInvite.separator)
        assertEquals("+14155550100,482910#", pinInvite.dialableString)
        assertTrue(pinInvite.hasExtension)

        val explicitSemiPin = SmartDialClipParser.parse("Call +1-415-555-0100; PIN 1234#")
        assertNotNull(explicitSemiPin)
        assertEquals(';', explicitSemiPin!!.separator)
        assertEquals("+14155550100;1234#", explicitSemiPin.dialableString)

        val explicitPause = SmartDialClipParser.parse("+919876543210,12")
        assertNotNull(explicitPause)
        assertEquals("+919876543210,12", explicitPause!!.dialableString)
        assertTrue(explicitPause.hasExtension)

        val plainIndia = SmartDialClipParser.parse("+91 98765 43210")
        assertNotNull(plainIndia)
        assertFalse(plainIndia!!.hasExtension)
        assertEquals("+919876543210", plainIndia.dialableString)

        val plainUs = SmartDialClipParser.parse("(415) 555-0101")
        assertNotNull(plainUs)
        assertFalse(plainUs!!.hasExtension)
        assertEquals("4155550101", plainUs.dialableString)

        val ussd = SmartDialClipParser.parse("*#06#")
        assertNotNull(ussd)
        assertFalse(ussd!!.hasExtension)
        assertEquals("*#06#", ussd.dialableString)

        assertNull(SmartDialClipParser.parse(null))
        assertNull(SmartDialClipParser.parse("   "))
        assertNull(SmartDialClipParser.parse("Meet at 4pm in conference room"))
        assertNull(SmartDialClipParser.parse("12"))
    }

    @Test
    fun `Feature 7 CallInsightsCalculator computes Dual-SIM metrics, top contacts, and spam pattern and hour breakdown`() {
        val zone = ZoneId.of("UTC")
        val h14 = Instant.parse("2026-12-03T14:20:00Z").toEpochMilli()
        val h09 = Instant.parse("2026-12-03T09:10:00Z").toEpochMilli()

        val contacts = listOf(
            PhoneContact(
                id = 1L,
                displayName = "Aarav Rao",
                phones = listOf(ContactPhone("+919876543210")),
            ),
            PhoneContact(
                id = 2L,
                displayName = "Priya Nair",
                phones = listOf(ContactPhone("+919820417392")),
            ),
        )

        val callLogs = listOf(
            CallLogEntry(
                id = 1L,
                number = "09876543210",
                type = CallDirectionType.OUTGOING,
                timestampMillis = h14,
                durationSeconds = 300L,
                simLabel = "SIM 1 - Jio",
            ),
            CallLogEntry(
                id = 2L,
                number = "+919876543210",
                type = CallDirectionType.INCOMING,
                timestampMillis = h14 + 5_000L,
                durationSeconds = 120L,
                simLabel = "SIM 1 - Jio",
            ),
            CallLogEntry(
                id = 3L,
                number = "+919820417392",
                type = CallDirectionType.INCOMING,
                timestampMillis = h09,
                durationSeconds = 180L,
                simLabel = "SIM 2 - Airtel",
            ),
            CallLogEntry(
                id = 4L,
                number = "+911409123456",
                type = CallDirectionType.MISSED,
                timestampMillis = h14,
                durationSeconds = 0L,
                simLabel = "SIM 2 - Airtel",
                spamVerdict = SpamVerdict.HIGH_CONFIDENCE_SPAM,
                spamCategory = SpamCategory.TELEMARKETER,
            ),
            // Blocked call in callLogs is excluded from nonBlocked call counts
            CallLogEntry(
                id = 5L,
                number = "+911409129999",
                type = CallDirectionType.BLOCKED,
                timestampMillis = h14,
                durationSeconds = 0L,
                simLabel = "SIM 1 - Jio",
            ),
        )

        val blockedLogs = listOf(
            BlockedCallLog(
                id = 10L,
                rawNumber = "+911409123456",
                normalizedNumber = "+911409123456",
                matchedRuleId = 1L,
                matchedPattern = "+91140*",
                reason = BlockReason.WILDCARD_PATTERN,
                timestampMillis = h14,
            ),
            BlockedCallLog(
                id = 11L,
                rawNumber = "+911409887766",
                normalizedNumber = "+911409887766",
                matchedRuleId = 1L,
                matchedPattern = "+91140*",
                reason = BlockReason.WILDCARD_PATTERN,
                timestampMillis = h14,
            ),
            BlockedCallLog(
                id = 12L,
                rawNumber = "Unknown / Private",
                normalizedNumber = "",
                matchedRuleId = null,
                matchedPattern = null,
                reason = BlockReason.UNKNOWN_OR_PRIVATE,
                timestampMillis = h09,
            ),
        )

        val report = CallInsightsCalculator.compute(
            callLogs = callLogs,
            blockedLogs = blockedLogs,
            contacts = contacts,
            defaultCountryIso = "IN",
            zoneId = zone,
        )

        assertEquals(4, report.totalCalls)
        assertEquals(600L, report.totalTalkSeconds)
        assertEquals(4, report.totalBlockedOrSpam)

        assertEquals(2, report.simMetrics.size)
        val sim1 = report.simMetrics.first { it.simLabel == "SIM 1 - Jio" }
        assertEquals(2, sim1.totalCalls)
        assertEquals(1, sim1.incomingCount)
        assertEquals(1, sim1.outgoingCount)
        assertEquals(0, sim1.missedOrRejectedCount)
        assertEquals(420L, sim1.totalDurationSeconds)

        val sim2 = report.simMetrics.first { it.simLabel == "SIM 2 - Airtel" }
        assertEquals(2, sim2.totalCalls)
        assertEquals(1, sim2.incomingCount)
        assertEquals(0, sim2.outgoingCount)
        assertEquals(1, sim2.missedOrRejectedCount)
        assertEquals(180L, sim2.totalDurationSeconds)

        assertEquals(2, report.topContacts.size)
        assertEquals("Aarav Rao", report.topContacts[0].displayName)
        assertEquals(420L, report.topContacts[0].totalDurationSeconds)
        assertEquals(2, report.topContacts[0].callCount)
        assertEquals("Priya Nair", report.topContacts[1].displayName)
        assertEquals(180L, report.topContacts[1].totalDurationSeconds)

        assertEquals("+91140*", report.spamByPattern.first().patternOrReason)
        assertEquals(2, report.spamByPattern.first().count)
        assertEquals(14, report.spamByHour.first().hourOfDay)
        assertEquals(3, report.spamByHour.first().count)
    }
}
