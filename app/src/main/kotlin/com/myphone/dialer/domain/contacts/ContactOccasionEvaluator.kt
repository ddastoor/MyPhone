package com.myphone.dialer.domain.contacts

import com.myphone.dialer.data.PhoneContact
import java.time.LocalDate
import java.time.MonthDay
import java.time.Year
import java.time.temporal.ChronoUnit

enum class OccasionKind {
    BIRTHDAY,
    ANNIVERSARY,
}

data class OccasionMatch(
    val kind: OccasionKind,
    val label: String,
    val daysUntil: Int,
)

/**
 * Pure offline evaluator for upcoming contact birthdays and anniversaries within 0..2 days.
 */
object ContactOccasionEvaluator {

    private val ISO_FULL_DATE_REGEX = Regex("""^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$""")
    private val MONTH_DAY_ONLY_REGEX = Regex("""^(?:--)?(\d{1,2})[-/](\d{1,2})$""")

    fun parseMonthDay(rawDate: String?): MonthDay? {
        val trimmed = rawDate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val fullMatch = ISO_FULL_DATE_REGEX.matchEntire(trimmed)
        if (fullMatch != null) {
            val month = fullMatch.groupValues[2].toIntOrNull() ?: return null
            val day = fullMatch.groupValues[3].toIntOrNull() ?: return null
            return runCatching { MonthDay.of(month, day) }.getOrNull()
        }
        val mdMatch = MONTH_DAY_ONLY_REGEX.matchEntire(trimmed)
        if (mdMatch != null) {
            val month = mdMatch.groupValues[1].toIntOrNull() ?: return null
            val day = mdMatch.groupValues[2].toIntOrNull() ?: return null
            return runCatching { MonthDay.of(month, day) }.getOrNull()
        }
        return null
    }

    fun evaluateDates(
        birthday: String?,
        anniversary: String?,
        today: LocalDate = LocalDate.now(),
    ): OccasionMatch? {
        val birthdayMatch = evaluateSingle(birthday, OccasionKind.BIRTHDAY, today)
        val anniversaryMatch = evaluateSingle(anniversary, OccasionKind.ANNIVERSARY, today)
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
    ): OccasionMatch? {
        if (contact == null) return null
        return evaluateDates(
            birthday = contact.birthday,
            anniversary = contact.anniversary,
            today = today,
        )
    }

    private fun evaluateSingle(
        rawDate: String?,
        kind: OccasionKind,
        today: LocalDate,
    ): OccasionMatch? {
        val monthDay = parseMonthDay(rawDate) ?: return null
        val occurrenceThisYear = resolveOccurrenceInYear(monthDay, today.year)
        val nextOccurrence = if (occurrenceThisYear.isBefore(today)) {
            resolveOccurrenceInYear(monthDay, today.year + 1)
        } else {
            occurrenceThisYear
        }
        val daysUntil = ChronoUnit.DAYS.between(today, nextOccurrence).toInt()
        if (daysUntil !in 0..2) return null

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
