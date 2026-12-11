package com.myphone.dialer.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.myphone.dialer.domain.calendar.ConferenceBridgeParser
import com.myphone.dialer.domain.calendar.ParsedConferenceBridge
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import com.myphone.dialer.system.runCatchingLogged

data class CalendarEventSnapshot(
    val eventId: Long,
    val title: String,
    val beginMillis: Long,
    val endMillis: Long,
    val availability: Int = CalendarContract.Events.AVAILABILITY_BUSY,
    val location: String = "",
    val description: String = "",
    val attendeeNames: List<String> = emptyList(),
    val attendeeEmails: List<String> = emptyList(),
    val isAllDay: Boolean = false,
    /** On a calendar you own (not a subscribed holiday calendar or someone else's shared calendar). */
    val isOwnCalendar: Boolean = true,
    /** You organised it (false for an invitation from someone else). */
    val isOrganizer: Boolean = true,
)

data class UpcomingMeetingDialIn(
    val eventId: Long,
    val title: String,
    val beginMillis: Long,
    val endMillis: Long,
    val bridge: ParsedConferenceBridge,
)

/**
 * Optional, READ_CALENDAR-guarded CalendarContract reader + pure helpers for
 * caller-to-meeting context, busy-aware smart decline SMS, and 1-tap dial-in bridges.
 */
class CalendarRepository(
    private val context: Context,
) {
    fun hasReadCalendarPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /** Today's own event that mentions [rawNumber], if any (see [com.myphone.dialer.domain.calendar.ExpectedCallMatcher]). */
    fun expectedCallEventFor(rawNumber: String?, nowMillis: Long = System.currentTimeMillis()): CalendarEventSnapshot? {
        if (rawNumber.isNullOrBlank() || !hasReadCalendarPermission()) return null
        return com.myphone.dialer.domain.calendar.ExpectedCallMatcher.findEvent(
            rawNumber,
            queryTodayAndUpcomingEvents(nowMillis),
            nowMillis,
        )
    }

    fun queryTodayAndUpcomingEvents(nowMillis: Long = System.currentTimeMillis()): List<CalendarEventSnapshot> {
        if (!hasReadCalendarPermission()) return emptyList()
        return runCatchingLogged {
            val zone = ZoneId.systemDefault()
            val startOfToday = Instant.ofEpochMilli(nowMillis)
                .atZone(zone)
                .toLocalDate()
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
            val endWindow = nowMillis + 24L * 60L * 60L * 1000L

            val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(builder, startOfToday)
            ContentUris.appendId(builder, endWindow)

            val baseProjection = arrayOf(
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.AVAILABILITY,
                CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.ALL_DAY,
            )
            // Whose event it is, so auto-replies never act on holiday, shared or invited calendars.
            val ownershipProjection = baseProjection + arrayOf(
                CalendarContract.Instances.CALENDAR_ACCESS_LEVEL,
                CalendarContract.Instances.IS_ORGANIZER,
            )

            val rawEvents = mutableListOf<CalendarEventSnapshot>()
            val cursor = runCatching {
                context.contentResolver.query(builder.build(), ownershipProjection, null, null, "${CalendarContract.Instances.BEGIN} ASC")
            }.getOrNull() ?: context.contentResolver.query(
                builder.build(),
                baseProjection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )
            cursor?.use { cursor ->
                val hasOwnership = cursor.columnCount > baseProjection.size
                while (cursor.moveToNext()) {
                    val eventId = cursor.getLong(0)
                    val title = cursor.getString(1)?.trim().orEmpty()
                    if (title.isEmpty()) continue
                    val begin = cursor.getLong(2)
                    val end = cursor.getLong(3)
                    val availability = cursor.getInt(4)
                    val location = cursor.getString(5)?.trim().orEmpty()
                    val description = cursor.getString(6)?.trim().orEmpty()
                    val allDay = cursor.getInt(7) != 0
                    val ownCalendar = !hasOwnership || cursor.isNull(8) ||
                        cursor.getInt(8) >= CalendarContract.Calendars.CAL_ACCESS_OWNER
                    val organizer = !hasOwnership || cursor.isNull(9) || cursor.getInt(9) != 0
                    rawEvents.add(
                        CalendarEventSnapshot(
                            eventId = eventId,
                            title = title,
                            beginMillis = begin,
                            endMillis = end,
                            availability = availability,
                            location = location,
                            description = description,
                            isAllDay = allDay,
                            isOwnCalendar = ownCalendar,
                            isOrganizer = organizer,
                        )
                    )
                }
            }

            if (rawEvents.isEmpty()) return@runCatchingLogged emptyList()

            rawEvents.map { event ->
                val (names, emails) = queryAttendeesForEvent(event.eventId)
                event.copy(attendeeNames = names, attendeeEmails = emails)
            }
        }.getOrDefault(emptyList())
    }

    private fun queryAttendeesForEvent(eventId: Long): Pair<List<String>, List<String>> {
        if (eventId <= 0L) return emptyList<String>() to emptyList()
        return runCatchingLogged {
            val names = mutableListOf<String>()
            val emails = mutableListOf<String>()
            val projection = arrayOf(
                CalendarContract.Attendees.ATTENDEE_NAME,
                CalendarContract.Attendees.ATTENDEE_EMAIL,
            )
            context.contentResolver.query(
                CalendarContract.Attendees.CONTENT_URI,
                projection,
                "${CalendarContract.Attendees.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() }?.let { names.add(it) }
                    cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { emails.add(it) }
                }
            }
            names.distinct() to emails.distinct()
        }.getOrDefault(emptyList<String>() to emptyList())
    }

    companion object {
        private fun timeFormatter(): DateTimeFormatter =
            DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

        private val STRUCTURED_TITLE_PREFIX_REGEX = Regex(
            pattern = "^(?:call\\s+back|callback|phone\\s+call|follow[\\s-]+up\\s+with|follow[\\s-]+up|meeting\\s+with|meet\\s+with|sync\\s+with|talk\\s+with|catch[\\s-]+up\\s+with|call|phone|meet|meeting)\\s*[:\\-–—•]?\\s*",
            option = RegexOption.IGNORE_CASE,
        )

        private fun normalizeTitleOrName(raw: String): String =
            raw.trim().replace(Regex("\\s+"), " ")

        /**
         * Strict title matcher: matches ONLY when the event title equals [normalizedCallerName]
         * verbatim or uses a structured call/meeting prefix whose entire remaining person name
         * equals [normalizedCallerName] (e.g. `"Call: Dad"` matches `"Dad"`, whereas
         * `"Call: Jimmy Dad"` strictly matches `"Jimmy Dad"` and NEVER `"Dad"`).
         */
        internal fun matchesEventTitleStrictly(
            eventTitle: String,
            normalizedCallerName: String,
        ): Boolean {
            val cleanTitle = normalizeTitleOrName(eventTitle)
            if (cleanTitle.isEmpty() || normalizedCallerName.isEmpty()) return false
            if (cleanTitle.equals(normalizedCallerName, ignoreCase = true)) return true

            val stripped = STRUCTURED_TITLE_PREFIX_REGEX.replaceFirst(cleanTitle, "").trim()
            if (stripped.isNotEmpty() &&
                stripped.length < cleanTitle.length &&
                stripped.equals(normalizedCallerName, ignoreCase = true)
            ) {
                return true
            }
            return false
        }

        fun findMatchingCallerEvent(
            events: List<CalendarEventSnapshot>,
            callerName: String?,
            callerNumber: String?,
            callerEmail: String?,
            nowMillis: Long = System.currentTimeMillis(),
        ): CalendarEventSnapshot? {
            if (events.isEmpty()) return null
            val cleanName = callerName?.let(::normalizeTitleOrName)?.takeIf { it.length >= 2 }
            val cleanEmail = callerEmail?.trim()?.takeIf { it.isNotEmpty() }
            val numberDigits = callerNumber.orEmpty().filter { it.isDigit() }.takeLast(10)

            val matches = events.filter { event ->
                val emailMatch = cleanEmail != null && event.attendeeEmails.any {
                    it.trim().equals(cleanEmail, ignoreCase = true)
                }
                val attendeeExactNameMatch = cleanName != null && event.attendeeNames.any {
                    normalizeTitleOrName(it).equals(cleanName, ignoreCase = true)
                }
                val strictTitleMatch = cleanName != null && matchesEventTitleStrictly(event.title, cleanName)
                val numberMatch = numberDigits.length >= 7 && (
                    event.title.filter { it.isDigit() }.contains(numberDigits) ||
                        event.location.filter { it.isDigit() }.contains(numberDigits) ||
                        event.description.filter { it.isDigit() }.contains(numberDigits)
                    )
                emailMatch || attendeeExactNameMatch || strictTitleMatch || numberMatch
            }
            if (matches.isEmpty()) return null

            return matches.minByOrNull { event ->
                if (event.beginMillis <= nowMillis && nowMillis <= event.endMillis) 0L
                else abs(event.beginMillis - nowMillis)
            }
        }

        fun formatEventContextLabel(
            event: CalendarEventSnapshot,
            zoneId: ZoneId = ZoneId.systemDefault(),
            nowMillis: Long = System.currentTimeMillis(),
        ): String {
            val eventZoned = Instant.ofEpochMilli(event.beginMillis).atZone(zoneId)
            val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
            val dayPrefix = when (eventZoned.toLocalDate()) {
                today -> "Today"
                today.plusDays(1) -> "Tomorrow"
                else -> eventZoned.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
            }
            val timeText = eventZoned.format(timeFormatter())
            return "$dayPrefix $timeText • ${event.title}"
        }

        fun findActiveBusyEvent(
            events: List<CalendarEventSnapshot>,
            nowMillis: Long = System.currentTimeMillis(),
        ): CalendarEventSnapshot? {
            return events
                .filter {
                    !it.isAllDay &&
                        it.availability == CalendarContract.Events.AVAILABILITY_BUSY &&
                        it.beginMillis <= nowMillis &&
                        nowMillis < it.endMillis
                }
                .minByOrNull { it.endMillis }
        }

        /**
         * Determines whether an incoming call's ringer should be silenced automatically
         * because a non-all-day busy Google Calendar meeting is currently in progress.
         * Never silences saved contacts, VIPs, emergency numbers, or callers during an
         * active Delivery / Ride Pass.
         */
        fun shouldSilenceCallerForBusyMeeting(
            autoSilenceEnabled: Boolean,
            isSavedContact: Boolean,
            isVipContact: Boolean,
            isEmergencyNumber: Boolean,
            deliveryPassActive: Boolean,
            events: List<CalendarEventSnapshot>,
            nowMillis: Long = System.currentTimeMillis(),
        ): Boolean {
            if (!autoSilenceEnabled) return false
            if (isSavedContact || isVipContact || isEmergencyNumber || deliveryPassActive) return false
            return findActiveBusyEvent(events, nowMillis) != null
        }

        fun buildBusySmartDeclineMessage(
            event: CalendarEventSnapshot,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): String {
            val endTimeText = Instant.ofEpochMilli(event.endMillis)
                .atZone(zoneId)
                .format(timeFormatter())
            return "In a meeting until $endTimeText — I'll call you right back."
        }

        fun findImminentMeetingWarningLabel(
            events: List<CalendarEventSnapshot>,
            nowMillis: Long = System.currentTimeMillis(),
            withinMinutes: Int = 10,
        ): String? {
            val maxStart = nowMillis + withinMinutes * 60_000L
            val next = events
                .asSequence()
                .filter { !it.isAllDay && it.title.isNotBlank() }
                .filter { it.beginMillis > nowMillis && it.beginMillis <= maxStart }
                .minByOrNull { it.beginMillis }
                ?: return null
            val mins = (((next.beginMillis - nowMillis) + 59_999L) / 60_000L).toInt().coerceIn(1, withinMinutes)
            val title = next.title.trim().take(28)
            return "Next: $title in ${mins}m"
        }

        fun findNextMeetingDialIn(
            events: List<CalendarEventSnapshot>,
            nowMillis: Long = System.currentTimeMillis(),
            windowMillis: Long = 60L * 60_000L,
        ): UpcomingMeetingDialIn? {
            val maxStart = nowMillis + windowMillis
            val minActiveEnd = nowMillis
            return events
                .asSequence()
                .filter { !it.isAllDay }
                .filter { it.endMillis > minActiveEnd && it.beginMillis <= maxStart }
                .sortedBy { it.beginMillis }
                .mapNotNull { event ->
                    val bridge = ConferenceBridgeParser.parse(event.location, event.description)
                        ?: return@mapNotNull null
                    UpcomingMeetingDialIn(
                        eventId = event.eventId,
                        title = event.title,
                        beginMillis = event.beginMillis,
                        endMillis = event.endMillis,
                        bridge = bridge,
                    )
                }
                .firstOrNull()
        }
    }
}
