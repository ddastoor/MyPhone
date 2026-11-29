package com.myphone.dialer.domain.blocking

import android.telecom.Call
import android.telecom.Connection
import android.telecom.TelecomManager

data class BlockRule(
    val id: Long = 0L,
    val rawPattern: String,
    val normalizedPattern: String,
    val kind: RuleKind,
    val label: String = "",
    val enabled: Boolean = true,
    val matchCount: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

data class BlockingSettings(
    val blockUnknownPrivate: Boolean = false,
    val allowContactsBypassPatterns: Boolean = true,
    val filterSuspectedSpam: Boolean = false,
)

data class IncomingCallContext(
    val rawHandle: String?,
    val isIncoming: Boolean = true,
    val presentation: Int = TelecomManager.PRESENTATION_ALLOWED,
    val verificationStatus: Int = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
    val isSavedContact: Boolean = false,
    val isEmergency: Boolean = false,
    val defaultCountryIso: String = "US",
)

enum class BlockReason {
    UNKNOWN_OR_PRIVATE,
    EXACT_RULE,
    WILDCARD_PATTERN,
    SUSPECTED_SPAM,
}

sealed interface BlockDecision {
    data object Allowed : BlockDecision
    data class Blocked(
        val reason: BlockReason,
        val matchedRule: BlockRule? = null,
    ) : BlockDecision
}

/**
 * Pure call screening evaluator shared by [com.myphone.dialer.telecom.PhoneCallScreeningService],
 * [com.myphone.dialer.telecom.PhoneInCallService], and the Blocked Numbers "Test a Number" preview.
 */
object CallBlockingEvaluator {

    fun evaluate(
        context: IncomingCallContext,
        rules: List<BlockRule>,
        settings: BlockingSettings,
    ): BlockDecision {
        if (!context.isIncoming) {
            return BlockDecision.Allowed
        }

        if (context.isEmergency || PhoneNumberNormalizer.isEmergencyNumber(context.rawHandle)) {
            return BlockDecision.Allowed
        }

        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(context.rawHandle)
        val isRestrictedOrEmpty =
            context.presentation != TelecomManager.PRESENTATION_ALLOWED || sanitized.isEmpty()

        if (isRestrictedOrEmpty) {
            return if (settings.blockUnknownPrivate) {
                BlockDecision.Blocked(reason = BlockReason.UNKNOWN_OR_PRIVATE)
            } else {
                // Do not let '*' or other patterns match empty/restricted/private caller IDs.
                BlockDecision.Allowed
            }
        }

        val activeRules = rules.filter { it.enabled }

        // Exact blocks always win, even for saved contacts.
        for (rule in activeRules) {
            if (rule.kind == RuleKind.EXACT &&
                WildcardPhoneMatcher.matchesNormalizedPattern(
                    normalizedPattern = rule.normalizedPattern,
                    rawIncoming = context.rawHandle,
                    defaultCountryIso = context.defaultCountryIso,
                )
            ) {
                return BlockDecision.Blocked(reason = BlockReason.EXACT_RULE, matchedRule = rule)
            }
        }

        // Wildcard patterns can optionally let saved contacts bypass.
        if (!(context.isSavedContact && settings.allowContactsBypassPatterns)) {
            for (rule in activeRules) {
                if (rule.kind == RuleKind.WILDCARD &&
                    WildcardPhoneMatcher.matchesNormalizedPattern(
                        normalizedPattern = rule.normalizedPattern,
                        rawIncoming = context.rawHandle,
                        defaultCountryIso = context.defaultCountryIso,
                    )
                ) {
                    return BlockDecision.Blocked(reason = BlockReason.WILDCARD_PATTERN, matchedRule = rule)
                }
            }
        }

        if (settings.filterSuspectedSpam &&
            context.verificationStatus == Connection.VERIFICATION_STATUS_FAILED
        ) {
            return BlockDecision.Blocked(reason = BlockReason.SUSPECTED_SPAM)
        }

        return BlockDecision.Allowed
    }

    fun isIncomingDirection(callDirection: Int): Boolean =
        callDirection == Call.Details.DIRECTION_INCOMING
}
