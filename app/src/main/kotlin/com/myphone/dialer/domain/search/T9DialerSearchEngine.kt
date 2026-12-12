package com.myphone.dialer.domain.search

import java.text.Normalizer
import java.util.Locale

data class SearchableContact(
    val id: Long,
    val displayName: String,
    val phoneNumbers: List<String>,
    val isFavorite: Boolean = false,
    val photoUri: String? = null,
    val lookupKey: String? = null,
    val nicknames: List<String> = emptyList(),
)

data class T9MatchResult(
    val contact: SearchableContact,
    val matchedNumber: String,
    val score: Int,
)

/**
 * T9 dialpad search engine matching digits against contact names (word-start priority,
 * diacritic-normalized) and phone numbers.
 */
object T9DialerSearchEngine {

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val WORD_SEPARATORS = Regex("[\\s._-]+")

    fun charToT9Digit(ch: Char): Char? {
        return when (ch.lowercaseChar()) {
            'a', 'b', 'c' -> '2'
            'd', 'e', 'f' -> '3'
            'g', 'h', 'i' -> '4'
            'j', 'k', 'l' -> '5'
            'm', 'n', 'o' -> '6'
            'p', 'q', 'r', 's' -> '7'
            't', 'u', 'v' -> '8'
            'w', 'x', 'y', 'z' -> '9'
            '+' -> '0'
            in '0'..'9', '*', '#' -> ch
            else -> null
        }
    }

    fun toT9Digits(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
        val sb = StringBuilder(ascii.length)
        for (ch in ascii) {
            val mapped = charToT9Digit(ch)
            if (mapped != null) sb.append(mapped)
        }
        return sb.toString()
    }

    fun search(queryDigits: String, contacts: List<SearchableContact>): List<T9MatchResult> {
        val cleanQuery = queryDigits.trim().filter { it in '0'..'9' || it == '*' || it == '#' || it == '+' }
        if (cleanQuery.isEmpty()) return emptyList()

        val digitsOnlyQuery = cleanQuery.replace("+", "")
        val results = mutableListOf<T9MatchResult>()

        for (contact in contacts) {
            val primaryNumber = contact.phoneNumbers.firstOrNull().orEmpty()
            var bestScore = Int.MAX_VALUE
            var bestNumber = primaryNumber

            // 1. Phone number matching (with or without country code / trunk "0").
            // Codes with * or # (USSD, MMI) are not phone numbers and match no contact.
            val isServiceCode = '*' in cleanQuery || '#' in cleanQuery
            for (number in contact.phoneNumbers) {
                val strength = if (isServiceCode) null else NumberSearchMatcher.match(cleanQuery, number)
                val score = when (strength) {
                    NumberSearchMatcher.Strength.EXACT -> 10
                    NumberSearchMatcher.Strength.PREFIX -> 25
                    NumberSearchMatcher.Strength.CONTAINS -> 50
                    null -> Int.MAX_VALUE
                }
                if (score < bestScore) {
                    bestScore = score
                    bestNumber = number
                }
            }

            // 2. Contact name T9 matching (word-start priority), then nicknames ("Mom" = 666)
            if (digitsOnlyQuery.isNotEmpty() && (contact.displayName.isNotBlank() || contact.nicknames.isNotEmpty())) {
                val nameScore = (listOf(contact.displayName) + contact.nicknames)
                    .filter { it.isNotBlank() }
                    .minOf { t9NameScore(it, digitsOnlyQuery) }
                if (nameScore < bestScore) {
                    bestScore = nameScore
                    bestNumber = primaryNumber
                }
            }

            if (bestScore < Int.MAX_VALUE) {
                val favoriteBoost = if (contact.isFavorite) -5 else 0
                results.add(T9MatchResult(contact, bestNumber, bestScore + favoriteBoost))
            }
        }

        return results.sortedWith(
            compareBy<T9MatchResult> { it.score }
                .thenBy { it.contact.displayName.lowercase(Locale.ROOT) }
        )
    }

    private fun t9NameScore(name: String, digitsOnlyQuery: String): Int {
        val decomposed = Normalizer.normalize(name, Normalizer.Form.NFD)
        val asciiName = DIACRITICS_REGEX.replace(decomposed, "").lowercase(Locale.ROOT)
        val words = asciiName.split(WORD_SEPARATORS).filter { it.isNotEmpty() }

        val fullT9 = toT9Digits(asciiName)
        val initialsT9 = words.mapNotNull { it.firstOrNull()?.let(::charToT9Digit) }.joinToString("")

        return when {
            fullT9.startsWith(digitsOnlyQuery) -> 15
            words.any { toT9Digits(it).startsWith(digitsOnlyQuery) } -> 20
            initialsT9.startsWith(digitsOnlyQuery) -> 30
            fullT9.contains(digitsOnlyQuery) -> 60
            else -> Int.MAX_VALUE
        }
    }

    /**
     * Plain text contact/call-log search by name, nickname or phone digits.
     */
    fun filterContactsByText(query: String, contacts: List<SearchableContact>): List<SearchableContact> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return contacts
        val folded = NumberSearchMatcher.foldForTextSearch(trimmed)
        val queryDigits = trimmed.filter { it in '0'..'9' }
        return contacts.filter { contact ->
            NumberSearchMatcher.foldForTextSearch(contact.displayName).contains(folded) ||
                contact.nicknames.any { NumberSearchMatcher.foldForTextSearch(it).contains(folded) } ||
                contact.phoneNumbers.any { num ->
                    num.contains(trimmed, ignoreCase = true) ||
                        (queryDigits.isNotEmpty() && NumberSearchMatcher.matches(trimmed, num))
                }
        }
    }
}
