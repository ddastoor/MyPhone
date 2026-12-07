package com.myphone.dialer.domain.notes

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ExtractedTimeAction(
    val triggerAtMillis: Long,
    val displayLabel: String,
    val matchedPhrase: String,
)

data class ExtractedPaymentAction(
    val amountText: String,
    val currencySymbol: String,
    val displayLabel: String,
    val cleanedNote: String,
)

data class ExtractedNoteActions(
    val reminderAction: ExtractedTimeAction? = null,
    val paymentAction: ExtractedPaymentAction? = null,
) {
    val hasAny: Boolean get() = reminderAction != null || paymentAction != null
}

/**
 * 100% offline regex extractor that spots dates/times ("tomorrow 4pm", "Fri 11:30 am", "in 2 hours",
 * "today 7pm") and payment amounts ("Paid ₹1,200", "Rs. 450", "INR 800", "$25") inside call notes.
 */
object SmartNoteActionExtractor {

    private val RELATIVE_DURATION_REGEX = Regex(
        """\bin\s+(\d{1,2})\s*(min|mins|minute|minutes|hr|hrs|hour|hours)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val DAY_TIME_REGEX = Regex(
        """\b(today|tomorrow|tmrw|tonight|mon(?:day)?|tue(?:sday)?|wed(?:nesday)?|thu(?:rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)(?:\s+(?:at\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm)?)?\b""",
        RegexOption.IGNORE_CASE,
    )

    private val EXPLICIT_AT_TIME_REGEX = Regex(
        """\b(?:at|by)\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val PAYMENT_REGEX = Regex(
        """(?:(₹|\$|€|£)\s*|(?:\b(?:rs\.?|inr)\s*))(\d{1,3}(?:,\d{2,3})*(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )

    fun extract(
        noteText: String,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ExtractedNoteActions {
        val text = noteText.trim()
        if (text.isEmpty()) return ExtractedNoteActions()
        return ExtractedNoteActions(
            reminderAction = extractTimeAction(text, nowMillis, zoneId),
            paymentAction = extractPaymentAction(text),
        )
    }

    private fun extractTimeAction(
        text: String,
        nowMillis: Long,
        zoneId: ZoneId,
    ): ExtractedTimeAction? {
        val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

        RELATIVE_DURATION_REGEX.find(text)?.let { match ->
            val unit = match.groupValues[2].lowercase(Locale.ROOT)
            val isHours = unit.startsWith("h")
            val rawQty = match.groupValues[1].toIntOrNull() ?: return@let
            val qty = if (isHours) rawQty.coerceIn(1, 48) else rawQty.coerceIn(1, 720)
            val addMillis = if (isHours) qty * 3_600_000L else qty * 60_000L
            val target = nowMillis + addMillis
            val targetZoned = Instant.ofEpochMilli(target).atZone(zoneId)
            return ExtractedTimeAction(
                triggerAtMillis = target,
                displayLabel = targetZoned.format(timeFmt),
                matchedPhrase = match.value,
            )
        }

        DAY_TIME_REGEX.find(text)?.let { match ->
            val dayToken = match.groupValues[1].lowercase(Locale.ROOT)
            val hourRaw = match.groupValues[2].toIntOrNull()
            val minRaw = match.groupValues[3].toIntOrNull() ?: 0
            val amPm = match.groupValues[4].lowercase(Locale.ROOT)

            val today = nowZoned.toLocalDate()
            val targetDate: LocalDate = when {
                dayToken == "today" || dayToken == "tonight" -> today
                dayToken == "tomorrow" || dayToken == "tmrw" -> today.plusDays(1)
                else -> nextDayOfWeek(today, parseDayOfWeek(dayToken) ?: return@let)
            }
            val targetTime: LocalTime = if (hourRaw != null) {
                val effectiveAmPm = if (dayToken == "tonight" && amPm.isEmpty() && hourRaw in 1..11) "pm" else amPm
                resolveClockTime(hourRaw, minRaw, effectiveAmPm) ?: return@let
            } else {
                // If an explicit "at <time>" exists elsewhere in the note (e.g. "Sent quote today, call back at 4pm"), honor it
                val explicitTime = EXPLICIT_AT_TIME_REGEX.find(text)?.let { m ->
                    val h = m.groupValues[1].toIntOrNull() ?: return@let null
                    val min = m.groupValues[2].toIntOrNull() ?: 0
                    val ap = m.groupValues[3].lowercase(Locale.ROOT)
                    resolveClockTime(h, min, ap)
                }
                explicitTime ?: if (dayToken == "tonight") {
                    LocalTime.of(20, 0)
                } else {
                    LocalTime.of(10, 0)
                }
            }
            var targetDateTime = LocalDateTime.of(targetDate, targetTime)
            if (targetDate == today && !targetDateTime.isAfter(nowZoned.toLocalDateTime())) {
                targetDateTime = targetDateTime.plusDays(1)
            }
            val millis = targetDateTime.atZone(zoneId).toInstant().toEpochMilli()
            val dayLabel = when (targetDateTime.toLocalDate()) {
                today -> "Today"
                today.plusDays(1) -> "Tomorrow"
                else -> targetDateTime.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()))
            }
            return ExtractedTimeAction(
                triggerAtMillis = millis,
                displayLabel = "$dayLabel ${targetDateTime.format(timeFmt)}",
                matchedPhrase = match.value,
            )
        }

        EXPLICIT_AT_TIME_REGEX.find(text)?.let { match ->
            val hourRaw = match.groupValues[1].toIntOrNull() ?: return@let
            val minRaw = match.groupValues[2].toIntOrNull() ?: 0
            val amPm = match.groupValues[3].lowercase(Locale.ROOT)
            val targetTime = resolveClockTime(hourRaw, minRaw, amPm) ?: return@let
            val today = nowZoned.toLocalDate()
            var targetDateTime = LocalDateTime.of(today, targetTime)
            if (!targetDateTime.isAfter(nowZoned.toLocalDateTime())) {
                targetDateTime = targetDateTime.plusDays(1)
            }
            val millis = targetDateTime.atZone(zoneId).toInstant().toEpochMilli()
            val dayLabel = if (targetDateTime.toLocalDate() == today) "Today" else "Tomorrow"
            return ExtractedTimeAction(
                triggerAtMillis = millis,
                displayLabel = "$dayLabel ${targetDateTime.format(timeFmt)}",
                matchedPhrase = match.value,
            )
        }

        return null
    }

    private fun extractPaymentAction(text: String): ExtractedPaymentAction? {
        val match = PAYMENT_REGEX.find(text) ?: return null
        val symRaw = match.groupValues[1]
        val symbol = when {
            symRaw.isNotEmpty() -> symRaw
            else -> "₹"
        }
        val cleanNum = match.groupValues[2].replace(",", "")
        val numericVal = cleanNum.toDoubleOrNull() ?: return null
        if (numericVal <= 0.0) return null
        val displayAmount = if (cleanNum.endsWith(".00")) cleanNum.removeSuffix(".00") else cleanNum
        return ExtractedPaymentAction(
            amountText = displayAmount,
            currencySymbol = symbol,
            displayLabel = "$symbol$displayAmount",
            cleanedNote = text.take(80),
        )
    }

    private fun resolveClockTime(hour: Int, minute: Int, amPm: String): LocalTime? {
        if (minute !in 0..59) return null
        val resolvedHour = when (amPm) {
            "am" -> when (hour) {
                12 -> 0
                in 1..11 -> hour
                else -> return null
            }
            "pm" -> when (hour) {
                12 -> 12
                in 1..11 -> hour + 12
                else -> return null
            }
            else -> when (hour) {
                in 0..23 -> hour
                else -> return null
            }
        }
        return LocalTime.of(resolvedHour, minute)
    }

    private fun parseDayOfWeek(token: String): DayOfWeek? = when {
        token.startsWith("mon") -> DayOfWeek.MONDAY
        token.startsWith("tue") -> DayOfWeek.TUESDAY
        token.startsWith("wed") -> DayOfWeek.WEDNESDAY
        token.startsWith("thu") -> DayOfWeek.THURSDAY
        token.startsWith("fri") -> DayOfWeek.FRIDAY
        token.startsWith("sat") -> DayOfWeek.SATURDAY
        token.startsWith("sun") -> DayOfWeek.SUNDAY
        else -> null
    }

    private fun nextDayOfWeek(today: LocalDate, desired: DayOfWeek): LocalDate {
        val diff = ((desired.value - today.dayOfWeek.value) + 7) % 7
        return today.plusDays(if (diff == 0) 7L else diff.toLong())
    }
}
