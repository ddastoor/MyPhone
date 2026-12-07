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

data class ExtractedPhoneAction(
    val rawMatch: String,
    val dialableNumber: String,
)

data class ExtractedEmailAction(
    val email: String,
)

data class ExtractedReferenceCode(
    val label: String,
    val code: String,
)

data class ExtractedNoteActions(
    val reminderAction: ExtractedTimeAction? = null,
    val paymentAction: ExtractedPaymentAction? = null,
    val phoneNumbers: List<ExtractedPhoneAction> = emptyList(),
    val emails: List<ExtractedEmailAction> = emptyList(),
    val referenceCodes: List<ExtractedReferenceCode> = emptyList(),
) {
    val hasAny: Boolean
        get() = reminderAction != null ||
            paymentAction != null ||
            phoneNumbers.isNotEmpty() ||
            emails.isNotEmpty() ||
            referenceCodes.isNotEmpty()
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

    private val DAY_WITH_INLINE_TIME_REGEX = Regex(
        """\b(today|tomorrow|tmrw|tonight|mon(?:day)?|tue(?:sday)?|wed(?:nesday)?|thu(?:rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)\s+(?:at\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?|(\d{1,2}):(\d{2})\s*(am|pm)?|(\d{1,2})\s*(am|pm))\b""",
        RegexOption.IGNORE_CASE,
    )

    private val DAY_ONLY_REGEX = Regex(
        """\b(today|tomorrow|tmrw|tonight|mon(?:day)?|tue(?:sday)?|wed(?:nesday)?|thu(?:rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val EXPLICIT_AT_TIME_REGEX = Regex(
        """\b(?:at|by)\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val PAYMENT_REGEX = Regex(
        """(?:(₹|\$|€|£)\s*|(?:\b(?:rs\.?|inr)\s*))(\d{1,3}(?:,\d{2,3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)(?!\d)""",
        RegexOption.IGNORE_CASE,
    )

    private val EMAIL_REGEX = Regex(
        """\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""",
    )

    private val PHONE_REGEX = Regex(
        """(?<!\d)(\+?\d[\d\s().-]{6,18}\d)(?!\d)""",
    )

    private val REFERENCE_CODE_REGEX = Regex(
        """\b(ticket|pnr|ref(?:erence)?|order|conf(?:irmation)?|case|invoice|inv|policy|awb|claim|complaint|docket|tracking|booking|sr|crn|arn|id|code|otp)\s*(?:no\.?|number|id)?\s*[:#-]?\s*([A-Z0-9][A-Z0-9\-/]{2,19})\b""",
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
            phoneNumbers = extractPhoneNumbers(text),
            emails = extractEmails(text),
            referenceCodes = extractReferenceCodes(text),
        )
    }

    private fun extractPhoneNumbers(text: String): List<ExtractedPhoneAction> {
        val seen = mutableSetOf<String>()
        val results = mutableListOf<ExtractedPhoneAction>()
        for (match in PHONE_REGEX.findAll(text)) {
            val raw = match.groupValues[1].trim()
            val dialable = buildString {
                for (ch in raw) {
                    if (ch == '+' && isEmpty()) append(ch)
                    else if (ch in '0'..'9') append(ch)
                }
            }
            val digitsOnly = dialable.filter { it in '0'..'9' }
            if (digitsOnly.length in 7..15 && seen.add(digitsOnly)) {
                results.add(ExtractedPhoneAction(rawMatch = raw, dialableNumber = dialable))
            }
            if (results.size >= 4) break
        }
        return results
    }

    private fun extractEmails(text: String): List<ExtractedEmailAction> {
        val seen = mutableSetOf<String>()
        val results = mutableListOf<ExtractedEmailAction>()
        for (match in EMAIL_REGEX.findAll(text)) {
            val email = match.value.trim()
            if (seen.add(email.lowercase(Locale.ROOT))) {
                results.add(ExtractedEmailAction(email = email))
            }
            if (results.size >= 4) break
        }
        return results
    }

    private fun extractReferenceCodes(text: String): List<ExtractedReferenceCode> {
        val seen = mutableSetOf<String>()
        val results = mutableListOf<ExtractedReferenceCode>()
        for (match in REFERENCE_CODE_REGEX.findAll(text)) {
            val rawLabel = match.groupValues[1].trim()
            val code = match.groupValues[2].trim().trimEnd('.', ',', ';', ')')
            // Require at least one digit OR uppercase alphanumeric PNR-style code (>= 5 chars)
            val hasDigit = code.any { it.isDigit() }
            val isAlphaBooking = (rawLabel.equals("pnr", ignoreCase = true) ||
                rawLabel.equals("booking", ignoreCase = true)) &&
                code.length in 5..10 && code.all { it.isLetterOrDigit() }
            if (!hasDigit && !isAlphaBooking) continue
            // Skip if it's purely a long phone number already extracted
            val digitsOnly = code.filter { it.isDigit() }
            if (digitsOnly.length >= 10 && code.all { it.isDigit() || it == '-' }) continue
            val normalizedLabel = rawLabel.replaceFirstChar { it.uppercaseChar() }
            if (seen.add(code.uppercase(Locale.ROOT))) {
                results.add(ExtractedReferenceCode(label = normalizedLabel, code = code))
            }
            if (results.size >= 4) break
        }
        return results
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

        val today = nowZoned.toLocalDate()
        for (match in DAY_WITH_INLINE_TIME_REGEX.findAll(text)) {
            val dayToken = match.groupValues[1].lowercase(Locale.ROOT)
            val hourRaw = match.groupValues[2].toIntOrNull()
                ?: match.groupValues[5].toIntOrNull()
                ?: match.groupValues[8].toIntOrNull()
                ?: continue
            val minRaw = match.groupValues[3].toIntOrNull()
                ?: match.groupValues[6].toIntOrNull()
                ?: 0
            val amPm = (match.groupValues[4].ifEmpty {
                match.groupValues[7].ifEmpty { match.groupValues[9] }
            }).lowercase(Locale.ROOT)

            val targetDate: LocalDate = when {
                dayToken == "today" || dayToken == "tonight" -> today
                dayToken == "tomorrow" || dayToken == "tmrw" -> today.plusDays(1)
                else -> nextDayOfWeek(today, parseDayOfWeek(dayToken) ?: continue)
            }
            val effectiveAmPm = if (dayToken == "tonight" && amPm.isEmpty() && hourRaw in 1..11) "pm" else amPm
            val targetTime = resolveClockTime(hourRaw, minRaw, effectiveAmPm) ?: continue
            return buildDayTimeAction(
                today = today,
                targetDate = targetDate,
                targetTime = targetTime,
                nowZoned = nowZoned,
                zoneId = zoneId,
                timeFmt = timeFmt,
                matchedPhrase = match.value,
            )
        }

        val dayMatches = DAY_ONLY_REGEX.findAll(text).toList()
        if (dayMatches.isNotEmpty()) {
            val explicitMatch = EXPLICIT_AT_TIME_REGEX.find(text)
            val chosenDayMatch = if (explicitMatch != null) {
                dayMatches.lastOrNull { it.range.first <= explicitMatch.range.first } ?: dayMatches.first()
            } else {
                dayMatches.first()
            }
            val dayToken = chosenDayMatch.groupValues[1].lowercase(Locale.ROOT)
            val targetDate: LocalDate? = when {
                dayToken == "today" || dayToken == "tonight" -> today
                dayToken == "tomorrow" || dayToken == "tmrw" -> today.plusDays(1)
                else -> parseDayOfWeek(dayToken)?.let { nextDayOfWeek(today, it) }
            }
            if (targetDate != null) {
                val explicitTime = explicitMatch?.let { m ->
                    val h = m.groupValues[1].toIntOrNull() ?: return@let null
                    val min = m.groupValues[2].toIntOrNull() ?: 0
                    val ap = m.groupValues[3].lowercase(Locale.ROOT)
                    resolveClockTime(h, min, ap)
                }
                val targetTime = explicitTime ?: if (dayToken == "tonight") {
                    LocalTime.of(20, 0)
                } else {
                    LocalTime.of(10, 0)
                }
                return buildDayTimeAction(
                    today = today,
                    targetDate = targetDate,
                    targetTime = targetTime,
                    nowZoned = nowZoned,
                    zoneId = zoneId,
                    timeFmt = timeFmt,
                    matchedPhrase = chosenDayMatch.value,
                )
            }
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

    private fun buildDayTimeAction(
        today: LocalDate,
        targetDate: LocalDate,
        targetTime: LocalTime,
        nowZoned: java.time.ZonedDateTime,
        zoneId: ZoneId,
        timeFmt: DateTimeFormatter,
        matchedPhrase: String,
    ): ExtractedTimeAction {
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
            matchedPhrase = matchedPhrase,
        )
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
