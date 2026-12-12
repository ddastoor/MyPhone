package com.myphone.dialer.telecom

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.myphone.dialer.R
import java.util.Locale

/**
 * Opt-in: after a call with a contact tagged "Client", a notification offers "Add to calendar",
 * which opens your Calendar app's new-event screen filled in with the call's time, length and your
 * notes. You save it there: MyPhone has no calendar write access (it only reads your calendar).
 */
object ClientCallCalendarLogger {

    const val CLIENT_TAG = "Client"
    const val MIN_CONNECTED_MILLIS = 10_000L
    private const val NOTIFICATION_ID_BASE = 240_000
    private const val NOTIFICATION_TIMEOUT_MILLIS = 24 * 60 * 60_000L

    data class Entry(val title: String, val description: String, val beginMillis: Long, val endMillis: Long)

    fun isClient(tags: Collection<String>): Boolean = tags.any { it.trim().equals(CLIENT_TAG, ignoreCase = true) }

    /** The calendar entry for a connected call, or null when the call never really connected. */
    fun entryFor(
        name: String?,
        number: String,
        wasIncoming: Boolean,
        connectedAtMillis: Long,
        endedAtMillis: Long,
        notes: String?,
    ): Entry? {
        if (connectedAtMillis <= 0L || endedAtMillis - connectedAtMillis < MIN_CONNECTED_MILLIS) return null
        val who = name?.trim()?.takeIf { it.isNotEmpty() } ?: number
        val minutes = ((endedAtMillis - connectedAtMillis + 59_999L) / 60_000L).coerceAtLeast(1L)
        val length = if (minutes >= 60) String.format(Locale.US, "%d h %02d min", minutes / 60, minutes % 60) else "$minutes min"
        val description = buildString {
            append(if (wasIncoming) "Incoming call" else "Outgoing call")
            append(" · ").append(length)
            if (name != null && name.isNotBlank()) append(" · ").append(number)
            notes?.trim()?.takeIf { it.isNotEmpty() }?.let { append("\n\nNotes:\n").append(it) }
            append("\n\nLogged by MyPhone")
        }
        return Entry("Call with $who", description, connectedAtMillis, endedAtMillis)
    }

    /** The Calendar app's "new event" screen, filled in. Marked Free so it never counts as busy. */
    fun insertIntent(entry: Entry): Intent =
        Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, entry.beginMillis)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, entry.endMillis)
            .putExtra(CalendarContract.Events.TITLE, entry.title)
            .putExtra(CalendarContract.Events.DESCRIPTION, entry.description)
            .putExtra(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun notificationIdFor(entry: Entry): Int = NOTIFICATION_ID_BASE + ((entry.beginMillis / 1000L) % 10_000L).toInt()

    /** Posts "Add call with … to your calendar?". False when notifications are off or no Calendar app exists. */
    fun notify(context: Context, entry: Entry): Boolean {
        val intent = insertIntent(entry)
        if (intent.resolveActivity(context.packageManager) == null) return false
        CallNotificationManager.ensureChannels(context)
        val id = notificationIdFor(entry)
        val open = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CallNotificationManager.CHANNEL_SUGGESTIONS)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle("Add \"${entry.title}\" to your calendar?")
            .setContentText(entry.description.substringBefore('\n'))
            .setContentIntent(open)
            .addAction(0, "Add to calendar", open)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setTimeoutAfter(NOTIFICATION_TIMEOUT_MILLIS)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
