package com.myphone.dialer.domain.calllog

import com.myphone.dialer.domain.search.NumberSearchMatcher
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * A Recents search written in plain words: "missed yesterday", "calls with Rahul last week",
 * "long calls this month", "outgoing this morning", "calls over 5 min".
 */
data class RecentsQuery(
    val types: Set<CallDirectionType> = emptySet(),
    val fromMillis: Long? = null,
    val toMillis: Long? = null,
    val person: String? = null,
    val minDurationSeconds: Long? = null,
    val maxDurationSeconds: Long? = null,
    /** Short description of the filter, e.g. "Missed · Yesterday". */
    val summary: String = "",
) {
    fun matches(entry: CallLogEntry): Boolean {
        if (types.isNotEmpty() && entry.type !in types) return false
        if (fromMillis != null && entry.timestampMillis < fromMillis) return false
        if (toMillis != null && entry.timestampMillis >= toMillis) return false
        if (minDurationSeconds != null && entry.durationSeconds < minDurationSeconds) return false
        if (maxDurationSeconds != null && entry.durationSeconds >= maxDurationSeconds) return false
        val who = person
        if (!who.isNullOrBlank()) {
            val folded = NumberSearchMatcher.foldForTextSearch(who)
            val nameMatches = NumberSearchMatcher.foldForTextSearch(entry.cachedName.orEmpty()).contains(folded)
            val numberMatches = who.count { it.isDigit() } >= 3 && NumberSearchMatcher.matches(who, entry.number)
            if (!nameMatches && !numberMatches) return false
        }
        return true
    }
}

object RecentsQueryParser {

    private const val LONG_CALL_SECONDS = 10L * 60L
    private const val SHORT_CALL_SECONDS = 60L

    private val TYPE_WORDS: Map<String, CallDirectionType> = mapOf(
        "missed" to CallDirectionType.MISSED,
        "unanswered" to CallDirectionType.MISSED,
        "incoming" to CallDirectionType.INCOMING,
        "received" to CallDirectionType.INCOMING,
        "answered" to CallDirectionType.INCOMING,
        "outgoing" to CallDirectionType.OUTGOING,
        "dialed" to CallDirectionType.OUTGOING,
        "dialled" to CallDirectionType.OUTGOING,
        "made" to CallDirectionType.OUTGOING,
        "rejected" to CallDirectionType.REJECTED,
        "declined" to CallDirectionType.REJECTED,
        "blocked" to CallDirectionType.BLOCKED,
        "voicemail" to CallDirectionType.VOICEMAIL,
        "voicemails" to CallDirectionType.VOICEMAIL,
    )

    private val TYPE_LABELS = mapOf(
        CallDirectionType.MISSED to "Missed",
        CallDirectionType.INCOMING to "Incoming",
        CallDirectionType.OUTGOING to "Outgoing",
        CallDirectionType.REJECTED to "Declined",
        CallDirectionType.BLOCKED to "Blocked",
        CallDirectionType.VOICEMAIL to "Voicemail",
    )

    private val FILLER_WORDS = setOf(
        "call", "calls", "called", "calling", "the", "my", "all", "show", "me", "find", "from", "with", "to",
        "by", "and", "in", "on", "of", "for", "at", "a", "an", "phone", "minute", "minutes", "min", "mins",
        "than", "more", "less", "over", "under", "above", "below", "longer", "shorter", "who", "i", "that",
    )

    private val LONGER_WORDS = setOf("over", "above", "longer", "more")
    private val COMPARATIVE_WORDS = LONGER_WORDS + setOf("under", "below", "shorter", "less")

    /** Index of the number in "over 5", "more than 5"; null when no number follows. */
    private fun amountIndexAfter(words: List<String>, index: Int): Int? {
        var j = index + 1
        if (words.getOrNull(j) == "than") j++
        return j.takeIf { words.getOrNull(it)?.toLongOrNull() != null }
    }

    private val WEEKDAYS = DayOfWeek.entries.associateBy { it.name.lowercase(Locale.ROOT) } +
        DayOfWeek.entries.associateBy { it.name.lowercase(Locale.ROOT).take(3) }

    private val DAY_PARTS: Map<String, Pair<LocalTime, LocalTime>> = mapOf(
        "morning" to (LocalTime.of(5, 0) to LocalTime.of(12, 0)),
        "afternoon" to (LocalTime.of(12, 0) to LocalTime.of(17, 0)),
        "evening" to (LocalTime.of(17, 0) to LocalTime.of(21, 0)),
        "night" to (LocalTime.of(21, 0) to LocalTime.MAX),
    )

    /**
     * Returns null when [query] has no call type, date or duration words: a plain name or number
     * search is left to the normal search.
     */
    fun parse(
        query: String,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): RecentsQuery? {
        val words = query.lowercase(Locale.ROOT)
            .replace(">", " over ")
            .replace("<", " under ")
            .split(Regex("[^\\p{L}\\p{N}+]+"))
            .filter { it.isNotEmpty() }
        if (words.isEmpty()) return null

        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val types = linkedSetOf<CallDirectionType>()
        var range: Pair<LocalDate, LocalDate>? = null // [start, endExclusive)
        var rangeLabel: String? = null
        var dayPart: Pair<LocalTime, LocalTime>? = null
        var dayPartLabel: String? = null
        var minDuration: Long? = null
        var maxDuration: Long? = null
        var durationLabel: String? = null
        val personWords = mutableListOf<String>()
        val consumed = BooleanArray(words.size)

        fun setRange(start: LocalDate, endExclusive: LocalDate, label: String) {
            range = start to endExclusive
            rangeLabel = label
        }

        var i = 0
        while (i < words.size) {
            val w = words[i]
            val next = words.getOrNull(i + 1)
            when {
                w in TYPE_WORDS -> {
                    types += TYPE_WORDS.getValue(w)
                    consumed[i] = true
                }
                w == "today" -> { setRange(today, today.plusDays(1), "Today"); consumed[i] = true }
                w == "yesterday" -> { setRange(today.minusDays(1), today, "Yesterday"); consumed[i] = true }
                w == "tonight" -> {
                    setRange(today, today.plusDays(1), "Today")
                    dayPart = DAY_PARTS["night"]; dayPartLabel = "Night"
                    consumed[i] = true
                }
                (w == "this" || w == "last" || w == "past") && next in setOf("week", "month", "year") -> {
                    val firstDay = WeekFields.of(locale).firstDayOfWeek
                    val weekStart = today.with(TemporalAdjusters.previousOrSame(firstDay))
                    val monthStart = today.withDayOfMonth(1)
                    val yearStart = today.withDayOfYear(1)
                    when {
                        w == "this" && next == "week" -> setRange(weekStart, today.plusDays(1), "This week")
                        w == "this" && next == "month" -> setRange(monthStart, today.plusDays(1), "This month")
                        w == "this" && next == "year" -> setRange(yearStart, today.plusDays(1), "This year")
                        next == "week" -> setRange(weekStart.minusWeeks(1), weekStart, "Last week")
                        next == "month" -> setRange(monthStart.minusMonths(1), monthStart, "Last month")
                        else -> setRange(yearStart.minusYears(1), yearStart, "Last year")
                    }
                    consumed[i] = true
                    consumed[i + 1] = true
                    i++
                }
                (w == "last" || w == "past") && next?.toIntOrNull() != null &&
                    words.getOrNull(i + 2) in setOf("day", "days", "week", "weeks") -> {
                    val n = next.toInt().coerceIn(1, 3650)
                    val unitWeeks = words[i + 2].startsWith("week")
                    val days = if (unitWeeks) n * 7L else n.toLong()
                    setRange(today.minusDays(days - 1), today.plusDays(1), "Last $n ${words[i + 2]}")
                    consumed[i] = true; consumed[i + 1] = true; consumed[i + 2] = true
                    i += 2
                }
                w in WEEKDAYS -> {
                    val day = WEEKDAYS.getValue(w)
                    val date = today.with(TemporalAdjusters.previousOrSame(day))
                    setRange(date, date.plusDays(1), day.name.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) })
                    consumed[i] = true
                }
                w in DAY_PARTS -> {
                    dayPart = DAY_PARTS.getValue(w)
                    dayPartLabel = w.replaceFirstChar { it.titlecase(Locale.ROOT) }
                    consumed[i] = true
                }
                w in COMPARATIVE_WORDS && amountIndexAfter(words, i) != null -> {
                    // "over 5 min", "more than 5 minutes", "under 2 min", "less than 30 sec"
                    val j = amountIndexAfter(words, i)!!
                    val amount = words[j].toLong()
                    val nextWord = words.getOrNull(j + 1).orEmpty()
                    val isUnit = nextWord.startsWith("sec") || nextWord.startsWith("min") ||
                        nextWord.startsWith("hour") || nextWord in setOf("s", "m", "h", "hr", "hrs")
                    val unit = if (isUnit) nextWord else ""
                    val (seconds, unitWord) = when {
                        unit.startsWith("sec") || unit == "s" -> amount to "sec"
                        unit.startsWith("h") -> amount * 3600L to "h"
                        else -> amount * 60L to "min"
                    }
                    if (w in LONGER_WORDS) {
                        minDuration = seconds
                        durationLabel = "Over $amount $unitWord"
                    } else {
                        maxDuration = seconds
                        durationLabel = "Under $amount $unitWord"
                    }
                    val last = if (isUnit) j + 1 else j
                    for (k in i..last) consumed[k] = true
                    i = last
                }
                w == "long" || w == "longer" -> {
                    minDuration = LONG_CALL_SECONDS
                    durationLabel = "10+ min"
                    consumed[i] = true
                }
                w == "short" || w == "shorter" -> {
                    maxDuration = SHORT_CALL_SECONDS
                    durationLabel = "Under 1 min"
                    consumed[i] = true
                }
            }
            i++
        }

        val hasStructure = types.isNotEmpty() || range != null || dayPart != null ||
            minDuration != null || maxDuration != null
        if (!hasStructure) return null

        // Whatever is left (after "with", "from"... or on its own) names the person or number.
        for ((index, word) in words.withIndex()) {
            if (consumed[index] || word in FILLER_WORDS) continue
            personWords += word
        }
        val person = personWords.joinToString(" ").takeIf { it.isNotBlank() }

        var fromMillis: Long? = null
        var toMillis: Long? = null
        val r = range
        val part = dayPart
        if (r != null) {
            fromMillis = r.first.atStartOfDay(zoneId).toInstant().toEpochMilli()
            toMillis = r.second.atStartOfDay(zoneId).toInstant().toEpochMilli()
        }
        if (part != null) {
            // A part of the day without a date means today.
            val day = if (r != null && r.second == r.first.plusDays(1)) r.first else if (r == null) today else null
            if (day != null) {
                fromMillis = day.atTime(part.first).atZone(zoneId).toInstant().toEpochMilli()
                toMillis = if (part.second == LocalTime.MAX) {
                    day.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                } else {
                    day.atTime(part.second).atZone(zoneId).toInstant().toEpochMilli()
                }
            }
        }

        val summary = buildList {
            if (types.isNotEmpty()) add(types.joinToString("/") { TYPE_LABELS.getValue(it) })
            if (person != null) add(person.split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.titlecase(Locale.ROOT) } })
            rangeLabel?.let(::add)
            dayPartLabel?.let(::add)
            durationLabel?.let(::add)
        }.joinToString(" · ")

        return RecentsQuery(
            types = types,
            fromMillis = fromMillis,
            toMillis = toMillis,
            person = person,
            minDurationSeconds = minDuration,
            maxDurationSeconds = maxDuration,
            summary = summary,
        )
    }

    fun filter(query: RecentsQuery, entries: List<CallLogEntry>): List<CallLogEntry> =
        entries.filter { query.matches(it) }.sortedByDescending { it.timestampMillis }
}
