package com.myphone.dialer.domain.calendar

import com.myphone.dialer.data.CalendarEventSnapshot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CalendarCallbackSuggestion(
    val id: String,
    val label: String,
    val remindAtMillis: Long,
)

/**
 * Computes up to 2 dynamic, Calendar-aware callback presets from local CalendarContract events:
 * 1) "After <Current Meeting> (4:32 PM)" (+2m buffer) if currently in a non-all-day busy event.
 * 2) "Next free slot (5:00 PM)" if back-to-back meetings are currently active or starting within 30m.
 *
 * Returns an empty list cleanly when no calendar events are available or the user is already free.
 */
object CalendarFreeSlotResolver {

    private const val AFTER_MEETING_BUFFER_MILLIS = 2L * 60_000L
    private const val BACK_TO_BACK_GAP_MILLIS = 10L * 60_000L
    private const val UPCOMING_LOOKAHEAD_MILLIS = 30L * 60_000L

    fun resolveSuggestions(
        events: List<CalendarEventSnapshot>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<CalendarCallbackSuggestion> {
        val timedBusy = events
            .filter {
                !it.isAllDay &&
                    it.availability == android.provider.CalendarContract.Events.AVAILABILITY_BUSY &&
                    it.endMillis > nowMillis &&
                    it.endMillis > it.beginMillis
            }
            .sortedBy { it.beginMillis }
        if (timedBusy.isEmpty()) return emptyList()

        val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
        fun formatTime(ms: Long): String =
            Instant.ofEpochMilli(ms).atZone(zoneId).format(timeFmt)

        val result = mutableListOf<CalendarCallbackSuggestion>()

        val currentEvent = timedBusy.firstOrNull { it.beginMillis <= nowMillis && it.endMillis > nowMillis }
        if (currentEvent != null) {
            val afterCurrent = currentEvent.endMillis + AFTER_MEETING_BUFFER_MILLIS
            val shortTitle = currentEvent.title.trim().ifBlank { "meeting" }.let {
                if (it.length > 18) it.take(17) + "…" else it
            }
            result.add(
                CalendarCallbackSuggestion(
                    id = "after_current_meeting",
                    label = "After $shortTitle (${formatTime(afterCurrent)})",
                    remindAtMillis = afterCurrent,
                ),
            )
        }

        // Merge overlapping/back-to-back meetings starting now or within 30 minutes to find the next clear free slot
        val clusterStart = currentEvent ?: timedBusy.firstOrNull {
            it.beginMillis in nowMillis..(nowMillis + UPCOMING_LOOKAHEAD_MILLIS)
        }
        if (clusterStart != null) {
            var busyUntil = clusterStart.endMillis
            for (ev in timedBusy) {
                if (ev.beginMillis <= busyUntil + BACK_TO_BACK_GAP_MILLIS && ev.endMillis > busyUntil) {
                    busyUntil = ev.endMillis
                }
            }
            val nextFree = busyUntil + AFTER_MEETING_BUFFER_MILLIS
            val differsFromFirst = result.none { kotlin.math.abs(it.remindAtMillis - nextFree) < 3L * 60_000L }
            if (differsFromFirst) {
                result.add(
                    CalendarCallbackSuggestion(
                        id = "next_free_slot",
                        label = "Next free slot (${formatTime(nextFree)})",
                        remindAtMillis = nextFree,
                    ),
                )
            }
        }

        return result.take(2)
    }
}
