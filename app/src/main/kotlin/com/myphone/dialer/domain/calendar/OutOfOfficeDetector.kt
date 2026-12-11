package com.myphone.dialer.domain.calendar

import com.myphone.dialer.data.CalendarEventSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Out-of-office: a calendar event happening now that says you're away (all day or at least 4
 * hours, titled "Out of office", "Vacation", "Leave", "Holiday"...). Missed calls from saved
 * contacts then get "I'm away until …" by SMS (when that setting is on).
 */
object OutOfOfficeDetector {

    private val AWAY_WORDS = listOf(
        "out of office", "ooo", "vacation", "holiday", "leave", "annual leave", "sick", "away",
        "travelling", "traveling", "off work", "day off", "time off", "pto", "out of town",
    )
    private const val MIN_TIMED_MILLIS = 4 * 60 * 60_000L
    private val DATE_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

    data class Away(val title: String, val lastDay: LocalDate)

    fun looksAway(title: String): Boolean {
        val t = " " + title.lowercase(Locale.ROOT) + " "
        return AWAY_WORDS.any { word -> Regex("\\b${Regex.escape(word)}\\b").containsMatchIn(t) }
    }

    fun findActiveAway(
        events: List<CalendarEventSnapshot>,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Away? {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return events
            // Only your own away events: not public-holiday calendars, a partner's shared "Vacation"
            // or a colleague's "annual leave" invitation.
            .filter { it.isOwnCalendar && (it.isOrganizer || (it.attendeeEmails.isEmpty() && it.attendeeNames.isEmpty())) }
            .filter { looksAway(it.title) }
            .mapNotNull { event ->
                if (event.isAllDay) {
                    // All-day events are stored as UTC midnights; compare calendar dates, end exclusive.
                    val first = Instant.ofEpochMilli(event.beginMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    val endExclusive = Instant.ofEpochMilli(event.endMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    if (!today.isBefore(first) && today.isBefore(endExclusive)) Away(event.title, endExclusive.minusDays(1)) else null
                } else {
                    val long = event.endMillis - event.beginMillis >= MIN_TIMED_MILLIS
                    if (long && nowMillis in event.beginMillis until event.endMillis) {
                        Away(event.title, Instant.ofEpochMilli(event.endMillis - 1).atZone(zone).toLocalDate())
                    } else {
                        null
                    }
                }
            }
            .maxByOrNull { it.lastDay }
    }

    fun replyMessage(away: Away, today: LocalDate): String =
        if (away.lastDay == today) {
            "I'm away today and will get back to you tomorrow."
        } else {
            "I'm away until ${away.lastDay.format(DATE_LABEL)} and will get back to you when I'm back."
        }
}
