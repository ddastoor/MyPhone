package com.myphone.dialer.domain.dialing

import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.search.NumberSearchMatcher

/**
 * "Did you mean Mom?": spots a hand-typed number that is one slip away from a saved contact's
 * number, so a fat-fingered digit doesn't ring a stranger.
 *
 * A slip is exactly one wrong digit, or two neighbouring digits swapped, in a number of the same
 * length. The check stays quiet when the typed number is itself a contact's or one you have called
 * or been called by, when two contacts are equally close (no way to know which was meant), and for
 * short codes, service codes and emergency numbers.
 */
object WrongNumberCheck {

    data class Suggestion(
        val contactName: String,
        val contactNumber: String,
    )

    /** National numbers shorter than this are short codes or extensions, not mistyped phone numbers. */
    private const val MIN_NATIONAL_DIGITS = 7

    fun findLikelyIntended(
        typed: String,
        contacts: List<PhoneContact>,
        defaultCountryIso: String,
        isKnownNumber: (String) -> Boolean = { false },
    ): Suggestion? {
        val trimmed = typed.trim()
        if (trimmed.isEmpty() || '*' in trimmed || '#' in trimmed || ',' in trimmed || ';' in trimmed) return null
        if (PhoneNumberNormalizer.isEmergencyNumber(trimmed)) return null
        val typedNational = NumberSearchMatcher.nationalDigits(trimmed)
        if (typedNational.length < MIN_NATIONAL_DIGITS) return null

        var match: Suggestion? = null
        var matchedContactId: Long? = null
        for (contact in contacts) {
            for (phone in contact.phones) {
                if (PhoneNumberNormalizer.numbersMatch(trimmed, phone.number, defaultCountryIso)) {
                    return null // It is a saved number.
                }
                if (!isOneSlipApart(typedNational, NumberSearchMatcher.nationalDigits(phone.number))) continue
                when (matchedContactId) {
                    null -> {
                        matchedContactId = contact.id
                        match = Suggestion(contact.displayName.ifBlank { phone.number }, phone.number)
                    }
                    contact.id -> Unit // Another number of the same contact.
                    else -> return null // Two different contacts are equally close.
                }
            }
        }
        if (match == null) return null
        return if (isKnownNumber(trimmed)) null else match
    }

    /** One substituted digit, or one pair of adjacent digits swapped, in two same-length numbers. */
    internal fun isOneSlipApart(a: String, b: String): Boolean {
        if (a.length != b.length || a.length < MIN_NATIONAL_DIGITS || a == b) return false
        val diffs = a.indices.filter { a[it] != b[it] }
        return when (diffs.size) {
            1 -> true
            2 -> diffs[1] == diffs[0] + 1 && a[diffs[0]] == b[diffs[1]] && a[diffs[1]] == b[diffs[0]]
            else -> false
        }
    }
}
