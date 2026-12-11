package com.myphone.dialer.domain.spam

import android.telecom.Connection
import android.telecom.TelecomManager
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.BlockingSettings
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.RuleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpamProtectionEngineTest {

    @Test
    fun `emergency numbers and toll-free 1800 numbers are never falsely flagged as spam`() {
        for (emergency in listOf("911", "112", "100", "108", "999")) {
            val assessment = SpamProtectionEngine.assess(
                rawNumber = emergency,
                verificationStatus = Connection.VERIFICATION_STATUS_FAILED,
                defaultCountryIso = "IN",
            )
            assertEquals("Emergency $emergency must stay NONE", SpamVerdict.NONE, assessment.verdict)
            assertTrue("Emergency $emergency must be verified safe", assessment.isVerifiedSafe)
            assertFalse(assessment.isSpam)
        }

        for (tollFree in listOf("+18005550199", "+18005551234", "18005550199")) {
            val assessment = SpamProtectionEngine.assess(
                rawNumber = tollFree,
                defaultCountryIso = "US",
            )
            assertEquals("Toll-free $tollFree must not false-positive", SpamVerdict.NONE, assessment.verdict)
            assertFalse(assessment.isSpam)
        }
    }

    @Test
    fun `saved contacts avoid heuristic false positives unless explicitly reported by user`() {
        val savedHeuristicCheck = SpamProtectionEngine.assess(
            rawNumber = "+911409123456",
            isSavedContact = true,
            verificationStatus = Connection.VERIFICATION_STATUS_FAILED,
            defaultCountryIso = "IN",
            recentCalls = List(5) { idx ->
                RecentCallSignal(
                    number = "+911409123456",
                    timestampMillis = 1_700_000_000_000L - idx * 60_000L,
                    durationSeconds = 1L,
                    isMissedOrRejectedOrBlocked = true,
                )
            },
            nowMillis = 1_700_000_000_000L,
        )
        assertEquals(SpamVerdict.NONE, savedHeuristicCheck.verdict)
        assertFalse(savedHeuristicCheck.isSpam)

        val savedButReported = SpamProtectionEngine.assess(
            rawNumber = "+911409123456",
            isSavedContact = true,
            defaultCountryIso = "IN",
            reputationRecord = SpamReputationRecord(
                phoneKey = "+911409123456",
                displayNumber = "+911409123456",
                verdict = SpamVerdict.USER_REPORTED_SPAM,
                category = SpamCategory.LOAN_PROMO,
                reportCount = 2,
            ),
        )
        assertEquals(SpamVerdict.USER_REPORTED_SPAM, savedButReported.verdict)
        assertEquals(SpamCategory.LOAN_PROMO, savedButReported.category)
        assertEquals(100, savedButReported.confidenceScore)
        assertEquals(2, savedButReported.userReportCount)
        assertTrue(savedButReported.isSpam)
    }

    @Test
    fun `VERIFIED_SAFE reputation permanently bypasses STIR SHAKEN failure, 140x, wangiri, and velocity`() {
        val safeOverride = SpamProtectionEngine.assess(
            rawNumber = "+911409123456",
            isSavedContact = false,
            verificationStatus = Connection.VERIFICATION_STATUS_FAILED,
            defaultCountryIso = "IN",
            reputationRecord = SpamReputationRecord(
                phoneKey = "+911409123456",
                displayNumber = "+911409123456",
                verdict = SpamVerdict.VERIFIED_SAFE,
                category = SpamCategory.NONE,
                reason = "Verified bank desk",
            ),
            recentCalls = List(6) {
                RecentCallSignal("+911409123456", 1_700_000_000_000L - it * 1_000L, 1L, true)
            },
            strictTelemarketerScreening = true,
            nowMillis = 1_700_000_000_000L,
        )
        assertEquals(SpamVerdict.VERIFIED_SAFE, safeOverride.verdict)
        assertTrue(safeOverride.isVerifiedSafe)
        assertFalse(safeOverride.isSpam)
    }

    @Test
    fun `STIR SHAKEN failed yields HIGH_CONFIDENCE_SPAM and passed reduces ambiguous score without clearing 140x`() {
        val failedStir = SpamProtectionEngine.assess(
            rawNumber = "+14155550177",
            verificationStatus = Connection.VERIFICATION_STATUS_FAILED,
            defaultCountryIso = "US",
        )
        assertEquals(SpamVerdict.HIGH_CONFIDENCE_SPAM, failedStir.verdict)
        assertEquals(SpamCategory.SCAM_FRAUD, failedStir.category)
        assertTrue(failedStir.confidenceScore >= 75)

        // TRAI 1600* (+45) with STIR/SHAKEN PASSED (-25) drops below threshold -> NONE
        val passed1600 = SpamProtectionEngine.assess(
            rawNumber = "+911600984210",
            verificationStatus = Connection.VERIFICATION_STATUS_PASSED,
            defaultCountryIso = "IN",
        )
        assertEquals(SpamVerdict.NONE, passed1600.verdict)

        // TRAI 140* (+60) is NOT cleared by STIR/SHAKEN PASSED
        val passed140 = SpamProtectionEngine.assess(
            rawNumber = "+911409123456",
            verificationStatus = Connection.VERIFICATION_STATUS_PASSED,
            defaultCountryIso = "IN",
        )
        assertEquals(SpamVerdict.SUSPECTED_SPAM, passed140.verdict)
        assertEquals(SpamCategory.TELEMARKETER, passed140.category)
    }

    @Test
    fun `India 140x and 1600x telemarketer series and strict screening mode evaluate accurately`() {
        for (trai140 in listOf("+911409123456", "01409123456", "1409123456")) {
            val standard = SpamProtectionEngine.assess(
                rawNumber = trai140,
                defaultCountryIso = "IN",
                strictTelemarketerScreening = false,
            )
            assertEquals("Standard 140* ($trai140) should be SUSPECTED_SPAM", SpamVerdict.SUSPECTED_SPAM, standard.verdict)
            assertEquals(SpamCategory.TELEMARKETER, standard.category)

            val strict = SpamProtectionEngine.assess(
                rawNumber = trai140,
                defaultCountryIso = "IN",
                strictTelemarketerScreening = true,
            )
            assertEquals("Strict 140* ($trai140) should be HIGH_CONFIDENCE_SPAM", SpamVerdict.HIGH_CONFIDENCE_SPAM, strict.verdict)
            assertEquals(SpamCategory.TELEMARKETER, strict.category)
        }

        val trai1600 = SpamProtectionEngine.assess(
            rawNumber = "+911600984210",
            defaultCountryIso = "IN",
        )
        assertEquals(SpamVerdict.SUSPECTED_SPAM, trai1600.verdict)
        assertEquals(SpamCategory.TELEMARKETER, trai1600.category)
    }

    @Test
    fun `spoofed repeated, sequential, malformed, and international wangiri numbers are flagged`() {
        val repeated = SpamProtectionEngine.assess("+15557777777", defaultCountryIso = "US")
        assertEquals(SpamVerdict.SUSPECTED_SPAM, repeated.verdict)
        assertEquals(SpamCategory.ROBOCALL, repeated.category)

        val sequential = SpamProtectionEngine.assess("+1234567890", defaultCountryIso = "US")
        assertEquals(SpamVerdict.SUSPECTED_SPAM, sequential.verdict)
        assertEquals(SpamCategory.ROBOCALL, sequential.category)

        val malformedLong = SpamProtectionEngine.assess("+123456789012345678", defaultCountryIso = "US")
        assertTrue(malformedLong.isSpam)

        val malformedLeadingZero = SpamProtectionEngine.assess("+012345678", defaultCountryIso = "US")
        assertTrue(malformedLeadingZero.isSpam)

        val wangiriForeign = SpamProtectionEngine.assess("+375294817263", defaultCountryIso = "IN")
        assertEquals(SpamVerdict.SUSPECTED_SPAM, wangiriForeign.verdict)
        assertEquals(SpamCategory.SCAM_FRAUD, wangiriForeign.category)

        // Normal Indian mobile and US mobile must not trigger wangiri or digit anomalies
        assertEquals(SpamVerdict.NONE, SpamProtectionEngine.assess("+919820417392", defaultCountryIso = "IN").verdict)
        assertEquals(SpamVerdict.NONE, SpamProtectionEngine.assess("+14158927401", defaultCountryIso = "US").verdict)
    }

    @Test
    fun `behavioral velocity strengthens other spam evidence with ping calls and 30-minute series bursts`() {
        val now = 1_700_000_000_000L
        val signals = listOf(
            RecentCallSignal("+911600410001", now - 2 * 60_000L, durationSeconds = 1L, isMissedOrRejectedOrBlocked = true),
            RecentCallSignal("+911600410001", now - 5 * 60_000L, durationSeconds = 2L, isMissedOrRejectedOrBlocked = true),
            RecentCallSignal("+911600410099", now - 10 * 60_000L, durationSeconds = 0L, isMissedOrRejectedOrBlocked = true),
            RecentCallSignal("+911600410088", now - 15 * 60_000L, durationSeconds = 0L, isMissedOrRejectedOrBlocked = true),
        )

        val assessment = SpamProtectionEngine.assess(
            rawNumber = "+911600410001",
            defaultCountryIso = "IN",
            recentCalls = signals,
            nowMillis = now,
        )
        assertEquals(SpamVerdict.HIGH_CONFIDENCE_SPAM, assessment.verdict)
        assertTrue(assessment.confidenceScore >= 75)
        assertTrue(assessment.reasons.any { it.contains("1600") })
        assertTrue(assessment.reasons.any { it.contains("ping", ignoreCase = true) })
        assertTrue(assessment.reasons.any { it.contains("burst", ignoreCase = true) })
    }

    @Test
    fun `repeated unanswered calls alone never label a delivery rider or cab driver as spam`() {
        val now = 1_700_000_000_000L
        // A rider on a masked number rings five times in 20 minutes while the phone is in a bag; missed
        // calls are logged with 0 seconds however long they rang. Plus a second masked number from the
        // same range (another order) - neither may look like spam.
        val rider = "+918047112233"
        val signals = (1..5).map { i ->
            RecentCallSignal(rider, now - i * 4 * 60_000L, durationSeconds = 0L, isMissedOrRejectedOrBlocked = true)
        } + RecentCallSignal("+918047112299", now - 6 * 60_000L, durationSeconds = 0L, isMissedOrRejectedOrBlocked = true)

        val assessment = SpamProtectionEngine.assess(
            rawNumber = rider,
            defaultCountryIso = "IN",
            recentCalls = signals,
            nowMillis = now,
        )
        assertEquals(SpamVerdict.NONE, assessment.verdict)
        assertTrue(assessment.reasons.isEmpty())

        // ...so even "Auto-reject spam" + "Filter suspected spam" let the next ring through.
        val decision = CallBlockingEvaluator.evaluate(
            IncomingCallContext(rider, defaultCountryIso = "IN", spamAssessment = assessment),
            rules = emptyList(),
            settings = BlockingSettings(
                spamProtectionMode = SpamProtectionMode.AUTO_REJECT_SPAM,
                filterSuspectedSpam = true,
                strictTelemarketerScreening = true,
            ),
        )
        assertEquals(BlockDecision.Allowed, decision)
    }

    @Test
    fun `CallBlockingEvaluator respects SpamProtectionMode WARN_ONLY, SILENCE_SPAM_RINGER, AUTO_REJECT_SPAM, and VERIFIED_SAFE`() {
        val suspected = SpamAssessment(
            verdict = SpamVerdict.SUSPECTED_SPAM,
            category = SpamCategory.TELEMARKETER,
            confidenceScore = 60,
            reasons = listOf("TRAI 140 commercial telemarketer series"),
        )
        val highRisk = SpamAssessment(
            verdict = SpamVerdict.HIGH_CONFIDENCE_SPAM,
            category = SpamCategory.SCAM_FRAUD,
            confidenceScore = 80,
            reasons = listOf("Failed STIR/SHAKEN"),
        )
        val verifiedSafe = SpamAssessment(
            verdict = SpamVerdict.VERIFIED_SAFE,
            isVerifiedSafe = true,
        )

        // WARN_ONLY never blocks even high-risk spam when filterSuspectedSpam = false
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext("+911409123456", defaultCountryIso = "IN", spamAssessment = highRisk),
                rules = emptyList(),
                settings = BlockingSettings(spamProtectionMode = SpamProtectionMode.WARN_ONLY, filterSuspectedSpam = false),
            ),
        )

        // SILENCE_SPAM_RINGER allows call through (silencing happens in screening/InCallService)
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext("+911409123456", defaultCountryIso = "IN", spamAssessment = highRisk),
                rules = emptyList(),
                settings = BlockingSettings(spamProtectionMode = SpamProtectionMode.SILENCE_SPAM_RINGER, filterSuspectedSpam = false),
            ),
        )

        // AUTO_REJECT_SPAM blocks SUSPECTED_SPAM, HIGH_CONFIDENCE_SPAM, and USER_REPORTED_SPAM
        val autoRejectedSuspected = CallBlockingEvaluator.evaluate(
            IncomingCallContext("+911409123456", defaultCountryIso = "IN", spamAssessment = suspected),
            rules = emptyList(),
            settings = BlockingSettings(spamProtectionMode = SpamProtectionMode.AUTO_REJECT_SPAM),
        )
        assertTrue(autoRejectedSuspected is BlockDecision.Blocked)
        assertEquals(BlockReason.SUSPECTED_SPAM, (autoRejectedSuspected as BlockDecision.Blocked).reason)

        // VERIFIED_SAFE bypasses AUTO_REJECT_SPAM and filterSuspectedSpam
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext("+911409123456", defaultCountryIso = "IN", spamAssessment = verifiedSafe),
                rules = emptyList(),
                settings = BlockingSettings(spamProtectionMode = SpamProtectionMode.AUTO_REJECT_SPAM, filterSuspectedSpam = true),
            ),
        )

        // Repeat-caller breakthrough bypasses AUTO_REJECT_SPAM, but exact rule and emergency invariants remain
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext(
                    rawHandle = "+911409123456",
                    defaultCountryIso = "IN",
                    isRepeatCallerRecent = true,
                    spamAssessment = highRisk,
                ),
                rules = emptyList(),
                settings = BlockingSettings(
                    spamProtectionMode = SpamProtectionMode.AUTO_REJECT_SPAM,
                    allowRepeatCallerBreakthrough = true,
                ),
            ),
        )

        val exactRule = BlockRule(1L, "+911409123456", "+911409123456", RuleKind.EXACT)
        val exactDecision = CallBlockingEvaluator.evaluate(
            IncomingCallContext(
                rawHandle = "+911409123456",
                defaultCountryIso = "IN",
                isRepeatCallerRecent = true,
                spamAssessment = verifiedSafe,
            ),
            rules = listOf(exactRule),
            settings = BlockingSettings(allowRepeatCallerBreakthrough = true),
        )
        assertTrue(exactDecision is BlockDecision.Blocked)
        assertEquals(BlockReason.EXACT_RULE, (exactDecision as BlockDecision.Blocked).reason)
    }
}
