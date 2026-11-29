package com.myphone.dialer.domain.blocking

import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry

enum class SmartPresetKind {
    EXACT,
    LAST_4_WILDCARD,
    SERIES_PREFIX,
}

data class SmartBlockPreset(
    val kind: SmartPresetKind,
    val title: String,
    val pattern: String,
    val subtitle: String,
    val defaultLabel: String,
)

data class SmartBlockImpactPreview(
    val pattern: String,
    val validation: PatternValidationResult,
    val matchingCallCount: Int,
    val matchingContactCount: Int,
    val matchingContactNames: List<String> = emptyList(),
)

/**
 * Derives smart exact, last-4 wildcard, and regional series prefix blocking presets
 * and evaluates live call-log/contact impact without modifying stored rules.
 */
object SmartBlockPresetGenerator {

    fun generatePresets(
        rawNumber: String?,
        defaultCountryIso: String = "US",
    ): List<SmartBlockPreset> {
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        if (sanitized.isEmpty()) return emptyList()

        val presets = mutableListOf<SmartBlockPreset>()
        val hasPlus = sanitized.startsWith("+")
        val body = sanitized.removePrefix("+")
        val digitOnlyBody = body.all { it in '0'..'9' }

        // 1. Exact number
        presets.add(
            SmartBlockPreset(
                kind = SmartPresetKind.EXACT,
                title = "Exact number",
                pattern = sanitized,
                subtitle = "Block only this exact phone number",
                defaultLabel = "Blocked number",
            )
        )

        // 2. Last 4 digits wildcard
        if (digitOnlyBody && body.length >= 5) {
            val prefix = if (hasPlus) "+${body.dropLast(4)}" else body.dropLast(4)
            val last4Pattern = "${prefix}????"
            if (isValidAndMatches(last4Pattern, rawNumber, defaultCountryIso)) {
                presets.add(
                    SmartBlockPreset(
                        kind = SmartPresetKind.LAST_4_WILDCARD,
                        title = "Block last 4 digits",
                        pattern = last4Pattern,
                        subtitle = "Blocks rotating extensions ending in any 4 digits",
                        defaultLabel = "Rotating suffix",
                    )
                )
            }
        }

        // 3. Series prefix
        if (digitOnlyBody && body.length >= 5) {
            val seriesPattern = deriveSeriesPrefixPattern(
                sanitized = sanitized,
                hasPlus = hasPlus,
                body = body,
                defaultCountryIso = defaultCountryIso,
            )
            if (seriesPattern != null && isValidAndMatches(seriesPattern, rawNumber, defaultCountryIso)) {
                presets.add(
                    SmartBlockPreset(
                        kind = SmartPresetKind.SERIES_PREFIX,
                        title = "Block series prefix",
                        pattern = seriesPattern,
                        subtitle = "Blocks all numbers starting with $seriesPattern",
                        defaultLabel = "Series / Telemarketer",
                    )
                )
            }
        }

        return presets
    }

    fun evaluateImpact(
        pattern: String,
        callLogs: List<CallLogEntry>,
        contacts: List<PhoneContact>,
        defaultCountryIso: String = "US",
    ): SmartBlockImpactPreview {
        val validation = WildcardPhoneMatcher.validateAndNormalizePattern(pattern)
        if (validation !is PatternValidationResult.Valid) {
            return SmartBlockImpactPreview(
                pattern = pattern,
                validation = validation,
                matchingCallCount = 0,
                matchingContactCount = 0,
                matchingContactNames = emptyList(),
            )
        }

        val matchedCalls = callLogs.count { entry ->
            entry.type != CallDirectionType.BLOCKED &&
                WildcardPhoneMatcher.matchesNormalizedPattern(
                    normalizedPattern = validation.normalizedPattern,
                    rawIncoming = entry.number,
                    defaultCountryIso = defaultCountryIso,
                )
        }

        val matchedContacts = contacts.filter { contact ->
            contact.phones.any { phone ->
                WildcardPhoneMatcher.matchesNormalizedPattern(
                    normalizedPattern = validation.normalizedPattern,
                    rawIncoming = phone.number,
                    defaultCountryIso = defaultCountryIso,
                )
            }
        }

        return SmartBlockImpactPreview(
            pattern = validation.normalizedPattern,
            validation = validation,
            matchingCallCount = matchedCalls,
            matchingContactCount = matchedContacts.size,
            matchingContactNames = matchedContacts.map { it.displayName }.take(5),
        )
    }

    private fun deriveSeriesPrefixPattern(
        sanitized: String,
        hasPlus: Boolean,
        body: String,
        defaultCountryIso: String,
    ): String? {
        // Indian 140* / 1600* telemarketer headers (bare, 0-trunk, or +91)
        val split = if (hasPlus) PhoneNumberNormalizer.splitCountryCode(sanitized) else null
        if (split != null && split.first == "91") {
            val national = split.second
            if (national.startsWith("140") && national.length >= 6) return "+91140*"
            if (national.startsWith("1600") && national.length >= 7) return "+911600*"
        }
        val bareNational = if (!hasPlus && body.startsWith("0")) body.drop(1) else body
        if (!hasPlus) {
            if (bareNational.startsWith("140") && bareNational.length >= 6) return "140*"
            if (bareNational.startsWith("1600") && bareNational.length >= 7) return "1600*"
        }

        // E.164 +CC numbers
        if (hasPlus && split != null) {
            val (cc, national) = split
            val prefixLen = if (national.length >= 10) 5 else (national.length - 4).coerceAtLeast(2)
            if (national.length > prefixLen) {
                return "+$cc${national.take(prefixLen)}*"
            }
        }

        // Trunk-0 STD / national numbers
        if (!hasPlus && body.startsWith("0") && body.length >= 6) {
            val afterZeroLen = body.length - 1
            val prefixDigits = if (afterZeroLen >= 10) 5 else (body.length - 5).coerceAtLeast(2)
            if (afterZeroLen > prefixDigits) {
                return "0${body.substring(1, 1 + prefixDigits)}*"
            }
        }

        // Local numbers >= 5 digits
        val localPrefixLen = (body.length - 4).coerceIn(2, 5)
        if (body.length > localPrefixLen) {
            val prefix = if (hasPlus) "+${body.take(localPrefixLen)}" else body.take(localPrefixLen)
            return "$prefix*"
        }

        return null
    }

    private fun isValidAndMatches(
        pattern: String,
        rawNumber: String?,
        defaultCountryIso: String,
    ): Boolean {
        val validation = WildcardPhoneMatcher.validateAndNormalizePattern(pattern)
        if (validation !is PatternValidationResult.Valid) return false
        return WildcardPhoneMatcher.matchesNormalizedPattern(
            normalizedPattern = validation.normalizedPattern,
            rawIncoming = rawNumber,
            defaultCountryIso = defaultCountryIso,
        )
    }
}
