package com.myphone.dialer.domain.blocking

import android.telecom.Connection
import android.telecom.TelecomManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallBlockingEvaluatorTest {

    private fun rule(
        pattern: String,
        id: Long = 1L,
        enabled: Boolean = true,
    ): BlockRule {
        val valid = WildcardPhoneMatcher.validateAndNormalizePattern(pattern) as PatternValidationResult.Valid
        return BlockRule(
            id = id,
            rawPattern = pattern,
            normalizedPattern = valid.normalizedPattern,
            kind = valid.kind,
            enabled = enabled,
        )
    }

    @Test
    fun `emergency numbers are never blocked even with wildcard star or exact rule`() {
        val rules = listOf(
            rule("*", id = 1L),
            rule("9??", id = 2L),
            rule("1??", id = 3L),
            rule("911", id = 4L),
            rule("112", id = 5L),
        )
        val settings = BlockingSettings(
            blockUnknownPrivate = true,
            allowContactsBypassPatterns = false,
            filterSuspectedSpam = true,
        )

        for (emergency in listOf("911", "112", "999", "100", "108", "000", "tel:911")) {
            val decision = CallBlockingEvaluator.evaluate(
                context = IncomingCallContext(
                    rawHandle = emergency,
                    isIncoming = true,
                    verificationStatus = Connection.VERIFICATION_STATUS_FAILED,
                ),
                rules = rules,
                settings = settings,
            )
            assertEquals("Emergency $emergency must be allowed", BlockDecision.Allowed, decision)
        }
    }

    @Test
    fun `outgoing calls are never blocked`() {
        val rules = listOf(rule("*"), rule("1800*"))
        val decision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "18005551234",
                isIncoming = false,
            ),
            rules = rules,
            settings = BlockingSettings(blockUnknownPrivate = true),
        )
        assertEquals(BlockDecision.Allowed, decision)
    }

    @Test
    fun `restricted and empty numbers are blocked only when blockUnknownPrivate is enabled`() {
        val starOnlyRules = listOf(rule("*"))

        val allowedWhenToggleOff = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "",
                presentation = TelecomManager.PRESENTATION_RESTRICTED,
            ),
            rules = starOnlyRules,
            settings = BlockingSettings(blockUnknownPrivate = false),
        )
        assertEquals(BlockDecision.Allowed, allowedWhenToggleOff)

        val blockedWhenToggleOn = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = null,
                presentation = TelecomManager.PRESENTATION_UNKNOWN,
            ),
            rules = emptyList(),
            settings = BlockingSettings(blockUnknownPrivate = true),
        )
        assertTrue(blockedWhenToggleOn is BlockDecision.Blocked)
        assertEquals(
            BlockReason.UNKNOWN_OR_PRIVATE,
            (blockedWhenToggleOn as BlockDecision.Blocked).reason,
        )
    }

    @Test
    fun `disabled rules are ignored`() {
        val rules = listOf(rule("1800*", enabled = false))
        val decision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "18005551234"),
            rules = rules,
            settings = BlockingSettings(),
        )
        assertEquals(BlockDecision.Allowed, decision)
    }

    @Test
    fun `saved contact bypasses wildcard rule when enabled, while exact rule still blocks`() {
        val wildcardOnly = listOf(rule("+1800*"))
        val bypassAllowed = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+18005551234", isSavedContact = true),
            rules = wildcardOnly,
            settings = BlockingSettings(allowContactsBypassPatterns = true),
        )
        assertEquals(BlockDecision.Allowed, bypassAllowed)

        val bypassDisabled = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+18005551234", isSavedContact = true),
            rules = wildcardOnly,
            settings = BlockingSettings(allowContactsBypassPatterns = false),
        )
        assertTrue(bypassDisabled is BlockDecision.Blocked)

        val exactAndWildcard = listOf(rule("+1800*", id = 1L), rule("+18005551234", id = 2L))
        val exactDecision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+18005551234", isSavedContact = true),
            rules = exactAndWildcard,
            settings = BlockingSettings(allowContactsBypassPatterns = true),
        )
        assertTrue(exactDecision is BlockDecision.Blocked)
        assertEquals(BlockReason.EXACT_RULE, (exactDecision as BlockDecision.Blocked).reason)
    }

    @Test
    fun `stir shaken verification failed blocks when filterSuspectedSpam is true`() {
        val decision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "+14155550100",
                verificationStatus = Connection.VERIFICATION_STATUS_FAILED,
            ),
            rules = emptyList(),
            settings = BlockingSettings(filterSuspectedSpam = true),
        )
        assertTrue(decision is BlockDecision.Blocked)
        assertEquals(BlockReason.SUSPECTED_SPAM, (decision as BlockDecision.Blocked).reason)
    }
}
