package com.myphone.dialer.domain.search

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.text.Normalizer
import java.util.Locale

/**
 * Matches typed digits against saved numbers the way people type them: with or without the
 * country code, and with or without the leading trunk "0". "022 2345 6789" finds
 * "+91 22 2345 6789", and "+91 98765 43210" finds "098765 43210".
 */
object NumberSearchMatcher {

    private const val MIN_NATIONAL_QUERY_DIGITS = 3
    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    /** How well [query] matches [number]: lower is better, null when it doesn't match. */
    enum class Strength { EXACT, PREFIX, CONTAINS }

    fun match(query: String, number: String): Strength? {
        val queryDigits = query.filter { it in '0'..'9' }
        if (queryDigits.isEmpty()) return null
        val numberDigits = number.filter { it in '0'..'9' }
        if (numberDigits.isEmpty()) return null
        when {
            numberDigits == queryDigits -> return Strength.EXACT
            numberDigits.startsWith(queryDigits) -> return Strength.PREFIX
        }
        val queryNational = nationalDigits(query)
        val numberNational = nationalDigits(number)
        if (queryNational.length >= MIN_NATIONAL_QUERY_DIGITS && numberNational.isNotEmpty()) {
            if (numberNational == queryNational) return Strength.EXACT
            if (numberNational.startsWith(queryNational)) return Strength.PREFIX
        }
        return if (numberDigits.contains(queryDigits)) Strength.CONTAINS else null
    }

    fun matches(query: String, number: String): Boolean = match(query, number) != null

    /**
     * The number without its country calling code ("+91…" or "0091…") or trunk "0".
     * Returns the plain digits when there is neither.
     */
    fun nationalDigits(raw: String): String {
        val trimmed = raw.trim()
        val digits = trimmed.filter { it in '0'..'9' }
        if (digits.isEmpty()) return ""
        return when {
            trimmed.startsWith("+") ->
                PhoneNumberNormalizer.splitCountryCode(digits)?.second?.trimStart('0') ?: digits
            digits.startsWith("00") ->
                PhoneNumberNormalizer.splitCountryCode(digits.drop(2))?.second?.trimStart('0') ?: digits
            digits.startsWith("0") -> digits.drop(1)
            else -> digits
        }
    }

    /** Lower-case text with accents removed, so "jose" finds "José". */
    fun foldForTextSearch(text: String): String {
        if (text.all { it.code < 128 }) return text.lowercase(Locale.ROOT)
        return DIACRITICS_REGEX.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)
    }
}
