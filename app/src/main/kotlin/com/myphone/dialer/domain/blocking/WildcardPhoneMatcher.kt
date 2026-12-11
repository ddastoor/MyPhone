package com.myphone.dialer.domain.blocking

enum class RuleKind {
    EXACT,
    WILDCARD,
}

sealed interface PatternValidationResult {
    data class Valid(
        val normalizedPattern: String,
        val kind: RuleKind,
        val isBroadPattern: Boolean,
        val warningMessage: String? = null,
    ) : PatternValidationResult

    data class Invalid(
        val errorMessage: String,
    ) : PatternValidationResult
}

/**
 * Validates, normalizes, compiles, and evaluates phone blocking patterns using `*` (zero or more digits)
 * and `?` (exactly one digit) wildcard semantics.
 */
object WildcardPhoneMatcher {

    private val UNSUPPORTED_REGEX_META = setOf('[', ']', '{', '}', '^', '$', '\\', '|', '(', ')')
    private val STRIPPABLE_FORMATTING = setOf(
        ' ', '\t', '\r', '\n', '-', '(', ')', '.', '/',
        '\u00A0', '\uFEFF', '\u061C',
        '\u200B', '\u200C', '\u200D', '\u200E', '\u200F',
        '\u202A', '\u202B', '\u202C', '\u202D', '\u202E',
        '\u2066', '\u2067', '\u2068', '\u2069',
    )

    fun validateAndNormalizePattern(rawPattern: String): PatternValidationResult {
        if (rawPattern.isBlank()) {
            return PatternValidationResult.Invalid("Enter a phone number or pattern using * and ?")
        }

        // Check for unsupported regex metacharacters before stripping parentheses.
        for (ch in rawPattern) {
            if (ch == '(' || ch == ')') {
                // Allow standard phone formatting parentheses like (800) only when not wrapping wildcards/alternation
                continue
            }
            if (ch in UNSUPPORTED_REGEX_META) {
                return PatternValidationResult.Invalid(
                    "Unsupported character '$ch'. Use digits, optional leading '+', '*' (any digits), and '?' (single digit)."
                )
            }
        }

        val cleaned = StringBuilder(rawPattern.length)
        var lastWasStar = false
        for (ch in rawPattern) {
            if (ch in STRIPPABLE_FORMATTING) continue
            when {
                ch == '+' -> {
                    if (cleaned.isNotEmpty()) {
                        return PatternValidationResult.Invalid(
                            "'+' is only allowed at the beginning of a number or pattern."
                        )
                    }
                    cleaned.append('+')
                    lastWasStar = false
                }
                ch == '*' -> {
                    if (!lastWasStar) {
                        cleaned.append('*')
                        lastWasStar = true
                    }
                }
                ch == '?' || ch in '0'..'9' || ch == '#' -> {
                    cleaned.append(ch)
                    lastWasStar = false
                }
                else -> {
                    return PatternValidationResult.Invalid(
                        "Unsupported character '$ch'. Only digits, leading '+', '*', '?', and '#' are allowed."
                    )
                }
            }
        }

        val normalized = cleaned.toString()
        if (normalized.isEmpty() || normalized == "+") {
            return PatternValidationResult.Invalid("Enter at least one digit or wildcard (* or ?).")
        }

        val hasWildcard = '*' in normalized || '?' in normalized
        val kind = if (hasWildcard) RuleKind.WILDCARD else RuleKind.EXACT

        val broadWarning = when {
            normalized == "*" || normalized == "+*" ->
                "Very broad pattern: matches almost all non-emergency numbers."
            normalized == "?*" || normalized == "+?*" || normalized == "??*" || normalized == "+??*" ->
                "Broad pattern: matches a very wide range of phone numbers."
            else -> null
        }

        return PatternValidationResult.Valid(
            normalizedPattern = normalized,
            kind = kind,
            isBroadPattern = broadWarning != null,
            warningMessage = broadWarning,
        )
    }

    /**
     * Converts a normalized wildcard pattern into an anchored JVM regex string using `\A` and `\z`.
     * All non-wildcard characters (such as leading `+`) are escaped literally.
     */
    fun toAnchoredRegexString(normalizedPattern: String): String {
        val sb = StringBuilder(normalizedPattern.length * 2 + 4)
        sb.append("\\A")
        for (ch in normalizedPattern) {
            when (ch) {
                '*' -> sb.append(".*")
                '?' -> sb.append('.')
                '+', '.', '^', '$', '(', ')', '[', ']', '{', '}', '|', '\\' -> {
                    sb.append('\\').append(ch)
                }
                else -> sb.append(ch)
            }
        }
        sb.append("\\z")
        return sb.toString()
    }

    fun toAnchoredRegex(normalizedPattern: String): Regex =
        Regex(toAnchoredRegexString(normalizedPattern), RegexOption.DOT_MATCHES_ALL)

    /**
     * Linear-time iterative glob matcher (`*` = 0..N chars, `?` = exactly 1 char).
     * Guarantees O(N * M) worst-case time with zero catastrophic regex backtracking.
     */
    fun matchesLiteralCandidate(normalizedPattern: String, candidate: String): Boolean {
        var p = 0
        var c = 0
        var starIdx = -1
        var matchAfterStar = 0

        while (c < candidate.length) {
            if (p < normalizedPattern.length &&
                (normalizedPattern[p] == '?' || normalizedPattern[p] == candidate[c])
            ) {
                p++
                c++
            } else if (p < normalizedPattern.length && normalizedPattern[p] == '*') {
                starIdx = p
                matchAfterStar = c
                p++
            } else if (starIdx != -1) {
                p = starIdx + 1
                matchAfterStar++
                c = matchAfterStar
            } else {
                return false
            }
        }

        while (p < normalizedPattern.length && normalizedPattern[p] == '*') {
            p++
        }
        return p == normalizedPattern.length
    }

    /**
     * Evaluates whether [rawPattern] matches [rawIncoming] after normalization and country-code
     * candidate expansion.
     */
    fun matchesPhoneNumber(
        rawPattern: String,
        rawIncoming: String?,
        defaultCountryIso: String = "US",
    ): Boolean {
        val validation = validateAndNormalizePattern(rawPattern)
        if (validation !is PatternValidationResult.Valid) return false
        return matchesNormalizedPattern(validation.normalizedPattern, rawIncoming, defaultCountryIso)
    }

    fun matchesNormalizedPattern(
        normalizedPattern: String,
        rawIncoming: String?,
        defaultCountryIso: String = "US",
    ): Boolean {
        if (normalizedPattern.isEmpty() || rawIncoming.isNullOrBlank()) return false
        val startsWithPlus = normalizedPattern.startsWith("+")
        // A rule written without "+" is a domestic pattern (e.g. India's "140*" telemarketing series).
        // A number dialled in international form from another country must not match it, otherwise
        // "+1 404..." (Atlanta) or "+1 408..." (San Jose) would be blocked by "140*". Foreign numbers are
        // matched only by "+"-prefixed rules.
        // Exact numbers keep matching across formats (a blocked number stays blocked while roaming).
        val isWildcard = normalizedPattern.any { it == '*' || it == '?' }
        if (isWildcard && !startsWithPlus && isForeignInternationalNumber(rawIncoming, defaultCountryIso)) return false
        val candidates = PhoneNumberNormalizer.expandMatchCandidates(
            raw = rawIncoming,
            defaultCountryIso = defaultCountryIso,
            patternStartsWithPlus = startsWithPlus,
        )
        if (candidates.isEmpty()) return false
        return candidates.any { candidate -> matchesLiteralCandidate(normalizedPattern, candidate) }
    }

    private fun isForeignInternationalNumber(rawIncoming: String, defaultCountryIso: String): Boolean {
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawIncoming)
        val international = when {
            sanitized.startsWith("+") -> sanitized.drop(1)
            sanitized.startsWith("00") && sanitized.length >= 9 -> sanitized.drop(2)
            else -> return false
        }
        val homeCode = PhoneNumberNormalizer.callingCodeForCountry(defaultCountryIso) ?: return false
        return !international.startsWith(homeCode)
    }
}
