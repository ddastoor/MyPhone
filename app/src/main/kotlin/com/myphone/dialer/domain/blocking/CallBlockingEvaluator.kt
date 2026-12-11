package com.myphone.dialer.domain.blocking

import android.telecom.Call
import android.telecom.Connection
import android.telecom.TelecomManager
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.domain.spam.SpamVerdict
import java.time.LocalTime

enum class BlockingScheduleMode(
    val displayName: String,
    val description: String,
) {
    STRICTLY_ALL("Strictly All", "Enforce blocking rules 24/7 at all times"),
    NIGHT_HOURS("Night Hours", "Enforce blocking only between 22:00 and 07:00"),
    WORK_HOURS("Work Hours", "Enforce blocking only between 09:00 and 18:00"),
    CUSTOM("Custom", "Enforce blocking during custom start and end hours"),
}

data class BlockRule(
    val id: Long = 0L,
    val rawPattern: String,
    val normalizedPattern: String,
    val kind: RuleKind,
    val label: String = "",
    val enabled: Boolean = true,
    val matchCount: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val expiresAtMillis: Long? = null,
)

data class BlockingSettings(
    val blockUnknownPrivate: Boolean = false,
    val allowContactsBypassPatterns: Boolean = true,
    val filterSuspectedSpam: Boolean = false,
    val allowRepeatCallerBreakthrough: Boolean = false,
    val blockingScheduleMode: BlockingScheduleMode = BlockingScheduleMode.STRICTLY_ALL,
    val customScheduleStartMinute: Int = 22 * 60,
    val customScheduleEndMinute: Int = 7 * 60,
    val spamProtectionMode: SpamProtectionMode = SpamProtectionMode.WARN_ONLY,
    val strictTelemarketerScreening: Boolean = false,
    val strictFocusShieldActive: Boolean = false,
    val deliveryPassActive: Boolean = false,
)

data class IncomingCallContext(
    val rawHandle: String?,
    val isIncoming: Boolean = true,
    val presentation: Int = TelecomManager.PRESENTATION_ALLOWED,
    val verificationStatus: Int = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
    val isSavedContact: Boolean = false,
    val isEmergency: Boolean = false,
    val defaultCountryIso: String = "US",
    /** The SIM's country (or the user's override) when known; see [WildcardPhoneMatcher.matchesNormalizedPattern]. */
    val homeCountryIso: String? = null,
    val isRepeatCallerRecent: Boolean = false,
    val spamAssessment: SpamAssessment? = null,
    val isVipContact: Boolean = false,
    val isTempAllowlisted: Boolean = false,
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

    const val REPEAT_CALLER_WINDOW_MILLIS: Long = 180_000L

    fun isMinuteInWindow(minuteOfDay: Int, startMinute: Int, endMinute: Int): Boolean {
        val m = ((minuteOfDay % 1440) + 1440) % 1440
        val start = ((startMinute % 1440) + 1440) % 1440
        val end = ((endMinute % 1440) + 1440) % 1440
        if (start == end) return true
        return if (start < end) {
            m in start until end
        } else {
            m >= start || m < end
        }
    }

    fun isWithinBlockingSchedule(settings: BlockingSettings, minuteOfDay: Int): Boolean {
        return when (settings.blockingScheduleMode) {
            BlockingScheduleMode.STRICTLY_ALL -> true
            BlockingScheduleMode.NIGHT_HOURS -> isMinuteInWindow(minuteOfDay, 22 * 60, 7 * 60)
            BlockingScheduleMode.WORK_HOURS -> isMinuteInWindow(minuteOfDay, 9 * 60, 18 * 60)
            BlockingScheduleMode.CUSTOM -> isMinuteInWindow(
                minuteOfDay = minuteOfDay,
                startMinute = settings.customScheduleStartMinute,
                endMinute = settings.customScheduleEndMinute,
            )
        }
    }

    fun evaluate(
        context: IncomingCallContext,
        rules: List<BlockRule>,
        settings: BlockingSettings,
        currentMinuteOfDay: Int? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): BlockDecision {
        if (!context.isIncoming) {
            return BlockDecision.Allowed
        }

        if (context.isEmergency || PhoneNumberNormalizer.isEmergencyNumber(context.rawHandle)) {
            return BlockDecision.Allowed
        }

        // Targeted "Expecting a Call" Temporary VIP Pass overrides all block & focus rules.
        if (context.isTempAllowlisted) {
            return BlockDecision.Allowed
        }

        val minuteNow = currentMinuteOfDay ?: run {
            val now = LocalTime.now()
            now.hour * 60 + now.minute
        }
        val withinSchedule = isWithinBlockingSchedule(settings, minuteNow)

        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(context.rawHandle)
        val isRestrictedOrEmpty =
            context.presentation != TelecomManager.PRESENTATION_ALLOWED || sanitized.isEmpty()

        val breakthroughAllowed = (settings.allowRepeatCallerBreakthrough && context.isRepeatCallerRecent) ||
            context.isVipContact
        val passOrBreakthrough = breakthroughAllowed || settings.deliveryPassActive
        val verifiedSafe = context.spamAssessment?.verdict == SpamVerdict.VERIFIED_SAFE

        if (!withinSchedule) {
            if (settings.strictFocusShieldActive &&
                !context.isSavedContact &&
                !verifiedSafe &&
                !passOrBreakthrough
            ) {
                return BlockDecision.Blocked(reason = BlockReason.UNKNOWN_OR_PRIVATE)
            }
            return BlockDecision.Allowed
        }

        if (isRestrictedOrEmpty) {
            return if (passOrBreakthrough) {
                BlockDecision.Allowed
            } else if (settings.strictFocusShieldActive) {
                // Strict Focus Shield rejects every unsaved caller; a withheld number is never a saved
                // contact, so it must not ring while visible unsaved numbers are rejected.
                BlockDecision.Blocked(reason = BlockReason.UNKNOWN_OR_PRIVATE)
            } else if (!settings.blockUnknownPrivate) {
                // Do not let '*' or other patterns match empty/restricted/private caller IDs.
                BlockDecision.Allowed
            } else {
                BlockDecision.Blocked(reason = BlockReason.UNKNOWN_OR_PRIVATE)
            }
        }

        val activeRules = rules.filter {
            it.enabled && (it.expiresAtMillis == null || nowMillis < it.expiresAtMillis)
        }

        // Exact blocks always win, even for saved contacts, repeat callers, and Delivery Pass.
        for (rule in activeRules) {
            if (rule.kind == RuleKind.EXACT &&
                WildcardPhoneMatcher.matchesNormalizedPattern(
                    normalizedPattern = rule.normalizedPattern,
                    rawIncoming = context.rawHandle,
                    defaultCountryIso = context.defaultCountryIso,
                    homeCountryIso = context.homeCountryIso,
                )
            ) {
                return BlockDecision.Blocked(reason = BlockReason.EXACT_RULE, matchedRule = rule)
            }
        }

        // Wildcard patterns can optionally let saved contacts, repeat callers, or Delivery Pass bypass.
        if (!(context.isSavedContact && settings.allowContactsBypassPatterns) && !passOrBreakthrough) {
            for (rule in activeRules) {
                if (rule.kind == RuleKind.WILDCARD &&
                    WildcardPhoneMatcher.matchesNormalizedPattern(
                        normalizedPattern = rule.normalizedPattern,
                        rawIncoming = context.rawHandle,
                        defaultCountryIso = context.defaultCountryIso,
                        homeCountryIso = context.homeCountryIso,
                    )
                ) {
                    return BlockDecision.Blocked(reason = BlockReason.WILDCARD_PATTERN, matchedRule = rule)
                }
            }
        }

        val autoRejectSpam = settings.filterSuspectedSpam ||
            settings.spamProtectionMode == SpamProtectionMode.AUTO_REJECT_SPAM
        if (!verifiedSafe && autoRejectSpam && !breakthroughAllowed) {
            val verdict = context.spamAssessment?.verdict
            val shouldBlockForSpam = if (settings.deliveryPassActive) {
                // Delivery Pass still protects against explicitly user-reported spam numbers.
                verdict == SpamVerdict.USER_REPORTED_SPAM
            } else {
                context.verificationStatus == Connection.VERIFICATION_STATUS_FAILED ||
                    verdict == SpamVerdict.USER_REPORTED_SPAM ||
                    verdict == SpamVerdict.HIGH_CONFIDENCE_SPAM ||
                    (verdict == SpamVerdict.SUSPECTED_SPAM &&
                        (settings.spamProtectionMode == SpamProtectionMode.AUTO_REJECT_SPAM ||
                            settings.strictTelemarketerScreening))
            }
            if (shouldBlockForSpam) {
                return BlockDecision.Blocked(reason = BlockReason.SUSPECTED_SPAM)
            }
        }

        if (settings.strictFocusShieldActive &&
            !context.isSavedContact &&
            !verifiedSafe &&
            !passOrBreakthrough
        ) {
            return BlockDecision.Blocked(reason = BlockReason.UNKNOWN_OR_PRIVATE)
        }

        return BlockDecision.Allowed
    }

    fun isIncomingDirection(callDirection: Int): Boolean =
        callDirection == Call.Details.DIRECTION_INCOMING
}
