package com.myphone.dialer.domain.calllog

import com.myphone.dialer.data.CallNote
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

data class CallContextSummary(
    val lastCallSummary: String? = null,
    val latestNoteText: String? = null,
    val missedTodayCount: Int = 0,
    val calendarContext: String? = null,
    val contactAddress: String? = null,
    val occasionLabel: String? = null,
) {
    val hasContent: Boolean
        get() = !lastCallSummary.isNullOrBlank() ||
            !latestNoteText.isNullOrBlank() ||
            missedTodayCount > 0 ||
            !calendarContext.isNullOrBlank() ||
            !contactAddress.isNullOrBlank() ||
            !occasionLabel.isNullOrBlank()
}

/**
 * Pure offline summarizer that collects prior call history, missed-today counts, and scratchpad
 * notes for a caller across international/local formatting variants without matching the live call.
 */
object CallContextSummarizer {

    private fun dateTimeFormatter(): DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())

    fun summarize(
        rawNumber: String?,
        callLogs: List<CallLogEntry>,
        notes: List<CallNote>,
        defaultCountryIso: String = "US",
        excludeSessionKey: String? = null,
        excludeCallStartedAtMillis: Long? = null,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        occasionLabel: String? = null,
    ): CallContextSummary? {
        if (rawNumber.isNullOrBlank()) return null
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        if (sanitized.isEmpty()) return null

        val matchingLogs = callLogs
            .asSequence()
            .filter { it.type != CallDirectionType.BLOCKED }
            .filter { entry ->
                excludeCallStartedAtMillis == null ||
                    abs(entry.timestampMillis - excludeCallStartedAtMillis) >= 5_000L
            }
            .filter { entry ->
                PhoneNumberNormalizer.numbersMatch(entry.number, rawNumber, defaultCountryIso)
            }
            .sortedByDescending { it.timestampMillis }
            .toList()

        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val missedTodayCount = matchingLogs.count { entry ->
            entry.type == CallDirectionType.MISSED &&
                Instant.ofEpochMilli(entry.timestampMillis).atZone(zoneId).toLocalDate() == today
        }

        val lastEntry = matchingLogs.firstOrNull()
        val lastCallSummary = lastEntry?.let { entry ->
            val typeLabel = when (entry.type) {
                CallDirectionType.INCOMING -> "Incoming"
                CallDirectionType.OUTGOING -> "Outgoing"
                CallDirectionType.MISSED -> "Missed"
                CallDirectionType.REJECTED -> "Rejected"
                CallDirectionType.VOICEMAIL -> "Voicemail"
                CallDirectionType.BLOCKED -> "Blocked"
            }
            val whenText = Instant.ofEpochMilli(entry.timestampMillis)
                .atZone(zoneId)
                .format(dateTimeFormatter())
            val durationSuffix = if (entry.durationSeconds > 0L) {
                " (${formatDuration(entry.durationSeconds)})"
            } else {
                ""
            }
            "Last call: $typeLabel • $whenText$durationSuffix"
        }

        val latestNoteText = notes
            .asSequence()
            .filter { note -> excludeSessionKey == null || note.sessionKey != excludeSessionKey }
            .filter { it.noteText.isNotBlank() }
            .filter { note ->
                PhoneNumberNormalizer.numbersMatch(note.phoneNumber, rawNumber, defaultCountryIso)
            }
            .sortedByDescending { maxOf(it.updatedAtMillis, it.callTimestampMillis) }
            .firstOrNull()
            ?.noteText
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        val summary = CallContextSummary(
            lastCallSummary = lastCallSummary,
            latestNoteText = latestNoteText,
            missedTodayCount = missedTodayCount,
            occasionLabel = occasionLabel?.trim()?.takeIf { it.isNotEmpty() },
        )
        return if (summary.hasContent) summary else null
    }

    private fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return "0s"
        val hrs = seconds / 3600L
        val mins = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return when {
            hrs > 0L -> String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
            mins > 0L -> String.format(Locale.US, "%d:%02d", mins, secs)
            else -> "${secs}s"
        }
    }
}
