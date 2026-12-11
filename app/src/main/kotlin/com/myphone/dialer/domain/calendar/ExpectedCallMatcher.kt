package com.myphone.dialer.domain.calendar

import com.myphone.dialer.data.CalendarEventSnapshot

/**
 * "Expected call": an unsaved number written in one of today's calendar events you made yourself
 * ("Plumber 98200 11223", "Clinic +91 22 2345 6789"). Such a caller isn't labelled or filtered as
 * suspected spam and isn't silenced by meeting auto-silence. Events with other guests are ignored,
 * so a spammer can't get through by sending you an invite with their number in it, and so are
 * events on calendars you don't own (subscribed or shared calendars).
 */
object ExpectedCallMatcher {

    private const val MIN_DIGITS = 8
    private const val COMPARE_DIGITS = 10
    private const val PAST_WINDOW_MILLIS = 12 * 60 * 60_000L
    private const val FUTURE_WINDOW_MILLIS = 24 * 60 * 60_000L
    private val NUMBER_RUN = Regex("""\+?\d[\d\s().\-]{5,}\d""")

    fun findEvent(
        rawNumber: String?,
        events: List<CalendarEventSnapshot>,
        nowMillis: Long = System.currentTimeMillis(),
    ): CalendarEventSnapshot? {
        val caller = rawNumber.orEmpty().filter { it.isDigit() }
        if (caller.length < MIN_DIGITS) return null
        return events
            .asSequence()
            .filter { it.isOwnCalendar && it.attendeeEmails.isEmpty() && it.attendeeNames.isEmpty() }
            .filter { it.endMillis >= nowMillis - PAST_WINDOW_MILLIS && it.beginMillis <= nowMillis + FUTURE_WINDOW_MILLIS }
            .firstOrNull { event -> numbersIn(event).any { sameNumber(it, caller) } }
    }

    internal fun numbersIn(event: CalendarEventSnapshot): List<String> =
        listOf(event.title, event.location, event.description)
            .flatMap { text -> NUMBER_RUN.findAll(text).map { m -> m.value.filter { it.isDigit() } }.toList() }
            .filter { it.length >= MIN_DIGITS }

    internal fun sameNumber(a: String, b: String): Boolean {
        val n = minOf(a.length, b.length, COMPARE_DIGITS)
        return n >= MIN_DIGITS && a.takeLast(n) == b.takeLast(n)
    }
}
