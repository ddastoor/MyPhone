package com.myphone.dialer.domain.spam

import android.telecom.Connection
import android.telecom.TelecomManager
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer

enum class SpamVerdict {
    NONE,
    VERIFIED_SAFE,
    SUSPECTED_SPAM,
    HIGH_CONFIDENCE_SPAM,
    USER_REPORTED_SPAM;

    val isSpam: Boolean
        get() = this == SUSPECTED_SPAM || this == HIGH_CONFIDENCE_SPAM || this == USER_REPORTED_SPAM
}

enum class SpamCategory(val displayName: String) {
    NONE("None"),
    TELEMARKETER("Telemarketer"),
    SCAM_FRAUD("Scam / Fraud"),
    ROBOCALL("Robocall"),
    LOAN_PROMO("Loan / Promo"),
    PHISHING("Phishing"),
    OTHER("Other"),
}

enum class SpamProtectionMode(
    val displayName: String,
    val description: String,
) {
    WARN_ONLY("Warn only", "Show spam alerts on call screen without blocking"),
    SILENCE_SPAM_RINGER("Silence spam ringer", "Ring silently without sound for suspected spam"),
    AUTO_REJECT_SPAM("Auto-reject spam", "Automatically block suspected and reported spam calls"),
}

data class SpamReputationRecord(
    val phoneKey: String,
    val displayNumber: String,
    val verdict: SpamVerdict,
    val category: SpamCategory = SpamCategory.NONE,
    val reason: String = "",
    val reportCount: Int = 1,
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class RecentCallSignal(
    val number: String,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val isMissedOrRejectedOrBlocked: Boolean,
)

data class SpamAssessment(
    val verdict: SpamVerdict = SpamVerdict.NONE,
    val category: SpamCategory = SpamCategory.NONE,
    val confidenceScore: Int = 0,
    val reasons: List<String> = emptyList(),
    val isVerifiedSafe: Boolean = false,
    val userReportCount: Int = 0,
) {
    val isSpam: Boolean get() = verdict.isSpam
    val primaryReason: String? get() = reasons.firstOrNull()
}

object SpamProtectionEngine {

    // Exact 10-digit Indian TRAI 140/1600 series (with optional +91 / 91 / 0 prefix)
    // Bounding national digits prevents false positives on 11-digit NANP 1-40x numbers (e.g. 1-408-555-0199).
    private val TRAI_140_REGEX = Regex("""^(\+?91|0)?140\d{7}$""")
    private val TRAI_1600_REGEX = Regex("""^(\+?91|0)?1600\d{6}$""")

    private val HIGH_RISK_WANGIRI_PREFIXES = setOf(
        "222", "224", "232", "236", "245", "252", "257", "269",
        "371", "375", "381", "509", "674", "675", "676", "678",
        "682", "685", "686", "688", "690", "881", "882", "883", "960",
    )

    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L
    private const val THIRTY_MINUTES_MILLIS = 30L * 60L * 1000L

    fun assess(
        rawNumber: String?,
        isSavedContact: Boolean = false,
        presentation: Int = TelecomManager.PRESENTATION_ALLOWED,
        verificationStatus: Int = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        defaultCountryIso: String = "US",
        reputationRecord: SpamReputationRecord? = null,
        recentCalls: List<RecentCallSignal> = emptyList(),
        strictTelemarketerScreening: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
    ): SpamAssessment {
        if (PhoneNumberNormalizer.isEmergencyNumber(rawNumber)) {
            return SpamAssessment(
                verdict = SpamVerdict.NONE,
                isVerifiedSafe = true,
            )
        }

        if (reputationRecord?.verdict == SpamVerdict.VERIFIED_SAFE) {
            return SpamAssessment(
                verdict = SpamVerdict.VERIFIED_SAFE,
                isVerifiedSafe = true,
                reasons = listOf(reputationRecord.reason.ifBlank { "Marked not spam" }),
            )
        }

        if (reputationRecord?.verdict == SpamVerdict.USER_REPORTED_SPAM) {
            val cat = reputationRecord.category
            val reasonText = reputationRecord.reason.ifBlank { "Reported as ${cat.displayName}" }
            return SpamAssessment(
                verdict = SpamVerdict.USER_REPORTED_SPAM,
                category = cat,
                confidenceScore = 100,
                reasons = listOf(reasonText),
                userReportCount = reputationRecord.reportCount,
            )
        }

        if (isSavedContact) {
            return SpamAssessment(verdict = SpamVerdict.NONE)
        }

        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        if (sanitized.isEmpty() || presentation != TelecomManager.PRESENTATION_ALLOWED && sanitized.isEmpty()) {
            return SpamAssessment(verdict = SpamVerdict.NONE)
        }

        var score = 0
        val reasons = mutableListOf<String>()
        var bestCategory = SpamCategory.NONE
        var bestWeight = 0

        fun addSignal(points: Int, category: SpamCategory, reason: String) {
            score += points
            reasons.add(reason)
            if (points > bestWeight) {
                bestWeight = points
                bestCategory = category
            }
        }

        // 1. Carrier STIR/SHAKEN verification failure
        if (verificationStatus == Connection.VERIFICATION_STATUS_FAILED) {
            addSignal(75, SpamCategory.SCAM_FRAUD, "Failed carrier STIR/SHAKEN verification")
        }

        // 2. India TRAI 140* / 1600* commercial telemarketer headers
        val isTrai140 = TRAI_140_REGEX.matches(sanitized)
        val isTrai1600 = !isTrai140 && TRAI_1600_REGEX.matches(sanitized)
        if (isTrai140) {
            addSignal(60, SpamCategory.TELEMARKETER, "TRAI 140 commercial telemarketer series")
        } else if (isTrai1600) {
            addSignal(45, SpamCategory.TELEMARKETER, "TRAI 1600 service/telemarketer header")
        }

        // 3. Spoofed / repeated / sequential / malformed digit anomalies
        val digitsOnly = sanitized.filter { it in '0'..'9' }
        val isShortCodeOrStar = sanitized.startsWith("*") || sanitized.startsWith("#")

        if (digitsOnly.length >= 7) {
            if (hasRepeatedDigitsRun(digitsOnly, minRun = 7) || digitsOnly.toSet().size == 1) {
                addSignal(65, SpamCategory.ROBOCALL, "Repeated-digit spoofed pattern")
            } else if (hasSequentialDigitsRun(digitsOnly, minRun = 7)) {
                addSignal(55, SpamCategory.ROBOCALL, "Sequential-digit robocall pattern")
            }
        }

        // 1-3 digit numbers are carrier/service short codes (121, 198, 611, 311...), not malformed IDs.
        val isShortServiceCode = digitsOnly.length in 1..3 && !sanitized.startsWith("+")
        if (!isShortCodeOrStar && !isShortServiceCode &&
            (digitsOnly.length > 15 || digitsOnly.isEmpty() || sanitized.startsWith("+0") || digitsOnly.startsWith("000"))
        ) {
            addSignal(50, SpamCategory.SCAM_FRAUD, "Malformed caller ID")
        }

        // 4. International Wangiri / high-risk calling code prefixes (explicit '+' differing from default country)
        if (sanitized.startsWith("+")) {
            val withoutPlus = sanitized.drop(1)
            val defaultCallingCode = PhoneNumberNormalizer.callingCodeForCountry(defaultCountryIso)
            val splitCode = PhoneNumberNormalizer.splitCountryCode(sanitized)?.first
            val isSameDefaultCountry = defaultCallingCode != null && splitCode == defaultCallingCode
            if (!isSameDefaultCountry && withoutPlus.length > 6) {
                val matchedPrefix = HIGH_RISK_WANGIRI_PREFIXES.firstOrNull { prefix ->
                    prefix != defaultCallingCode && withoutPlus.startsWith(prefix)
                }
                if (matchedPrefix != null) {
                    addSignal(45, SpamCategory.SCAM_FRAUD, "High-risk international prefix (+$matchedPrefix)")
                }
            }
        }

        // 5. Behavioral call velocity & short ping-ring detection.
        // Repeated calls only ever strengthen other evidence (a 140/1600 header, spoofed digits, a
        // high-risk prefix...): on their own they are what a delivery rider, cab driver or anyone
        // urgently trying to reach you looks like, usually from a masked number. Missed calls are also
        // logged with 0 seconds however long they rang, so "short ring" can't be told apart from
        // "nobody picked up".
        val hasNonBehavioralSignal = reasons.isNotEmpty()
        if (hasNonBehavioralSignal && recentCalls.isNotEmpty() && !rawNumber.isNullOrBlank()) {
            val dayCutoff = nowMillis - DAY_MILLIS
            val pingCount = recentCalls.count { signal ->
                signal.timestampMillis in dayCutoff..nowMillis &&
                    signal.isMissedOrRejectedOrBlocked &&
                    signal.durationSeconds <= 3L &&
                    PhoneNumberNormalizer.numbersMatch(signal.number, rawNumber, defaultCountryIso)
            }
            if (pingCount >= 2) {
                addSignal(35, SpamCategory.ROBOCALL, "Repeated short-ring ping calls")
            }

            val burstCutoff = nowMillis - THIRTY_MINUTES_MILLIS
            val targetSeriesPrefix = seriesPrefix7(rawNumber, defaultCountryIso)
            val burstCount = recentCalls.count { signal ->
                if (signal.timestampMillis !in burstCutoff..nowMillis || !signal.isMissedOrRejectedOrBlocked) {
                    false
                } else if (PhoneNumberNormalizer.numbersMatch(signal.number, rawNumber, defaultCountryIso)) {
                    true
                } else if (targetSeriesPrefix != null) {
                    seriesPrefix7(signal.number, defaultCountryIso) == targetSeriesPrefix
                } else {
                    false
                }
            }
            if (burstCount >= 4) {
                addSignal(40, SpamCategory.TELEMARKETER, "High-velocity burst calling")
            }
        }

        // STIR/SHAKEN passed reduces ambiguous heuristic score, without clearing TRAI 140* identity
        if (verificationStatus == Connection.VERIFICATION_STATUS_PASSED && !isTrai140) {
            score = (score - 25).coerceAtLeast(0)
        }

        val confidenceScore = score.coerceIn(0, 100)
        val verdict = when {
            verificationStatus == Connection.VERIFICATION_STATUS_FAILED -> SpamVerdict.HIGH_CONFIDENCE_SPAM
            isTrai140 && strictTelemarketerScreening -> SpamVerdict.HIGH_CONFIDENCE_SPAM
            confidenceScore >= 70 -> SpamVerdict.HIGH_CONFIDENCE_SPAM
            confidenceScore >= 40 -> SpamVerdict.SUSPECTED_SPAM
            else -> SpamVerdict.NONE
        }

        return if (verdict == SpamVerdict.NONE) {
            SpamAssessment(
                verdict = SpamVerdict.NONE,
                category = SpamCategory.NONE,
                confidenceScore = confidenceScore,
                reasons = emptyList(),
            )
        } else {
            SpamAssessment(
                verdict = verdict,
                category = bestCategory,
                confidenceScore = confidenceScore,
                reasons = reasons,
            )
        }
    }

    private fun hasRepeatedDigitsRun(digits: String, minRun: Int): Boolean {
        if (digits.length < minRun) return false
        var run = 1
        for (i in 1 until digits.length) {
            if (digits[i] == digits[i - 1]) {
                run++
                if (run >= minRun) return true
            } else {
                run = 1
            }
        }
        return false
    }

    private fun hasSequentialDigitsRun(digits: String, minRun: Int): Boolean {
        if (digits.length < minRun) return false
        var ascRun = 1
        var descRun = 1
        for (i in 1 until digits.length) {
            val diff = digits[i] - digits[i - 1]
            ascRun = if (diff == 1) ascRun + 1 else 1
            descRun = if (diff == -1) descRun + 1 else 1
            if (ascRun >= minRun || descRun >= minRun) return true
        }
        return false
    }

    private fun seriesPrefix7(rawNumber: String, defaultCountryIso: String): String? {
        val key = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        val digits = key.filter { it in '0'..'9' }
        val nationalDigits = if (key.startsWith("+")) {
            PhoneNumberNormalizer.splitCountryCode(key)?.second ?: digits
        } else {
            digits
        }
        return if (nationalDigits.length >= 9) nationalDigits.take(7) else null
    }
}
