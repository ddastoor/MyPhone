package com.myphone.dialer.domain.calendar

import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.PhoneContact
import java.util.Locale

/**
 * Running late: the meeting starting soon (or just started) and the attendees you have saved, so
 * one tap tells them "Running about 10 minutes late for …".
 */
object RunningLate {

    const val SOON_WINDOW_MILLIS = 30 * 60_000L
    const val JUST_STARTED_MILLIS = 15 * 60_000L
    val MINUTE_OPTIONS = listOf(5, 10, 15, 20)

    fun findSoonMeeting(events: List<CalendarEventSnapshot>, nowMillis: Long = System.currentTimeMillis()): CalendarEventSnapshot? =
        events
            .filter { !it.isAllDay && (it.attendeeEmails.isNotEmpty() || it.attendeeNames.isNotEmpty()) }
            .filter { it.beginMillis - nowMillis in -JUST_STARTED_MILLIS..SOON_WINDOW_MILLIS }
            .minByOrNull { kotlin.math.abs(it.beginMillis - nowMillis) }

    /** Attendees with a phone number in your contacts, matched by email, then by exact name. */
    fun recipients(event: CalendarEventSnapshot, contacts: List<PhoneContact>): List<PhoneContact> {
        val emails = event.attendeeEmails.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        val names = event.attendeeNames.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        return contacts
            .filter { it.primaryNumber.isNotBlank() }
            .filter { c ->
                c.email.trim().lowercase(Locale.ROOT).let { it.isNotEmpty() && it in emails } ||
                    c.displayName.trim().lowercase(Locale.ROOT) in names
            }
            .distinctBy { it.id }
    }

    fun message(minutes: Int, title: String): String {
        val what = title.trim().takeIf { it.isNotEmpty() }?.let { " for \"$it\"" }.orEmpty()
        return "Running about $minutes minutes late$what. Sorry!"
    }
}
