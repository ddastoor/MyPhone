package com.myphone.dialer.domain.contacts

import com.myphone.dialer.data.PhoneContact
import java.time.LocalDate
import java.time.Month
import java.time.MonthDay
import java.time.Year
import java.time.temporal.ChronoUnit
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

enum class OccasionKind {
    BIRTHDAY,
    ANNIVERSARY,
}

data class OccasionMatch(
    val kind: OccasionKind,
    val label: String,
    val daysUntil: Int,
)

data class UpcomingContactOccasion(
    val contact: PhoneContact,
    val match: OccasionMatch,
    val dismissKey: String,
)

/**
 * Pure offline evaluator for upcoming contact birthdays and anniversaries.
 */
object ContactOccasionEvaluator {

    private val ISO_FULL_DATE_REGEX = Regex("""^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$""")
    private val MONTH_DAY_ONLY_REGEX = Regex("""^(?:--)?(\d{1,2})[-/](\d{1,2})$""")
    private val DAY_MONTH_NAME_REGEX = Regex("""^(\d{1,2})\s+([A-Za-z]+)(?:[\s,]+\d{4})?$""")
    private val MONTH_NAME_DAY_REGEX = Regex("""^([A-Za-z]+)\s+(\d{1,2})(?:[\s,]+\d{4})?$""")

    fun parseMonthDay(rawDate: String?): MonthDay? {
        val trimmed = rawDate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val fullMatch = ISO_FULL_DATE_REGEX.matchEntire(trimmed)
        if (fullMatch != null) {
            val month = fullMatch.groupValues[2].toIntOrNull() ?: return null
            val day = fullMatch.groupValues[3].toIntOrNull() ?: return null
            return runCatchingLogged { MonthDay.of(month, day) }.getOrNull()
        }
        val mdMatch = MONTH_DAY_ONLY_REGEX.matchEntire(trimmed)
        if (mdMatch != null) {
            val month = mdMatch.groupValues[1].toIntOrNull() ?: return null
            val day = mdMatch.groupValues[2].toIntOrNull() ?: return null
            return runCatchingLogged { MonthDay.of(month, day) }.getOrNull()
        }
        val dayMonthNameMatch = DAY_MONTH_NAME_REGEX.matchEntire(trimmed)
        if (dayMonthNameMatch != null) {
            val day = dayMonthNameMatch.groupValues[1].toIntOrNull() ?: return null
            val month = parseMonthToken(dayMonthNameMatch.groupValues[2]) ?: return null
            return runCatchingLogged { MonthDay.of(month, day) }.getOrNull()
        }
        val monthNameDayMatch = MONTH_NAME_DAY_REGEX.matchEntire(trimmed)
        if (monthNameDayMatch != null) {
            val month = parseMonthToken(monthNameDayMatch.groupValues[1]) ?: return null
            val day = monthNameDayMatch.groupValues[2].toIntOrNull() ?: return null
            return runCatchingLogged { MonthDay.of(month, day) }.getOrNull()
        }
        return null
    }

    private fun parseMonthToken(token: String): Month? {
        val lower = token.trim().lowercase(Locale.ROOT)
        if (lower.length < 3) return null
        return Month.entries.firstOrNull { m ->
            val name = m.name.lowercase(Locale.ROOT)
            name == lower || name.startsWith(lower.take(3))
        }
    }

    fun evaluateDates(
        birthday: String?,
        anniversary: String?,
        today: LocalDate = LocalDate.now(),
        maxDaysAhead: Int = 2,
    ): OccasionMatch? {
        val birthdayMatch = evaluateSingle(birthday, OccasionKind.BIRTHDAY, today, maxDaysAhead)
        val anniversaryMatch = evaluateSingle(anniversary, OccasionKind.ANNIVERSARY, today, maxDaysAhead)
        return when {
            birthdayMatch != null && anniversaryMatch != null ->
                if (birthdayMatch.daysUntil <= anniversaryMatch.daysUntil) birthdayMatch else anniversaryMatch
            birthdayMatch != null -> birthdayMatch
            else -> anniversaryMatch
        }
    }

    fun evaluateContact(
        contact: PhoneContact?,
        today: LocalDate = LocalDate.now(),
        maxDaysAhead: Int = 2,
    ): OccasionMatch? {
        if (contact == null) return null
        return evaluateDates(
            birthday = contact.birthday,
            anniversary = contact.anniversary,
            today = today,
            maxDaysAhead = maxDaysAhead,
        )
    }

    fun findUpcomingOccasions(
        contacts: List<PhoneContact>,
        today: LocalDate = LocalDate.now(),
        maxDaysAhead: Int = 1,
        dismissedKeys: Set<String> = emptySet(),
    ): List<UpcomingContactOccasion> {
        return contacts.mapNotNull { contact ->
            if (contact.primaryNumber.isBlank()) return@mapNotNull null
            val match = evaluateContact(contact, today, maxDaysAhead = maxDaysAhead) ?: return@mapNotNull null
            val key = "${contact.id}:${match.kind.name}:$today"
            if (key in dismissedKeys) return@mapNotNull null
            UpcomingContactOccasion(
                contact = contact,
                match = match,
                dismissKey = key,
            )
        }.sortedWith(
            compareBy<UpcomingContactOccasion> { it.match.daysUntil }
                .thenBy { it.contact.displayName.lowercase(Locale.ROOT) }
        )
    }

    fun buildWishMessage(
        displayName: String,
        kind: OccasionKind,
        daysUntil: Int,
    ): String {
        val firstName = displayName.trim()
            .substringBefore(' ')
            .takeIf { it.isNotEmpty() }
            ?: "there"
        return when (kind) {
            OccasionKind.BIRTHDAY -> if (daysUntil == 0) {
                "Happy Birthday, $firstName! Wishing you a wonderful year ahead."
            } else {
                "Wishing you a very Happy Birthday in advance, $firstName!"
            }
            OccasionKind.ANNIVERSARY -> if (daysUntil == 0) {
                "Happy Anniversary, $firstName! Wishing you a wonderful celebration."
            } else {
                "Wishing you a Happy Anniversary in advance, $firstName!"
            }
        }
    }

    private fun evaluateSingle(
        rawDate: String?,
        kind: OccasionKind,
        today: LocalDate,
        maxDaysAhead: Int = 2,
    ): OccasionMatch? {
        val monthDay = parseMonthDay(rawDate) ?: return null
        val occurrenceThisYear = resolveOccurrenceInYear(monthDay, today.year)
        val nextOccurrence = if (occurrenceThisYear.isBefore(today)) {
            resolveOccurrenceInYear(monthDay, today.year + 1)
        } else {
            occurrenceThisYear
        }
        val daysUntil = ChronoUnit.DAYS.between(today, nextOccurrence).toInt()
        if (daysUntil !in 0..maxDaysAhead) return null

        val prefix = when (kind) {
            OccasionKind.BIRTHDAY -> "Birthday"
            OccasionKind.ANNIVERSARY -> "Anniversary"
        }
        val label = when (daysUntil) {
            0 -> "$prefix today"
            1 -> "$prefix tomorrow"
            else -> "$prefix in $daysUntil days"
        }
        return OccasionMatch(
            kind = kind,
            label = label,
            daysUntil = daysUntil,
        )
    }

    private fun resolveOccurrenceInYear(monthDay: MonthDay, year: Int): LocalDate {
        return if (monthDay.monthValue == 2 && monthDay.dayOfMonth == 29 && !Year.isLeap(year.toLong())) {
            LocalDate.of(year, 2, 28)
        } else {
            monthDay.atYear(year)
        }
    }
}
