package com.myphone.dialer.domain.calllog

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * "Usually picks up weekday evenings": when calls with someone actually connect, worked out on the
 * phone from the call history (nothing leaves it).
 *
 * Your calls they answered count for a time slot, your calls they didn't answer count against it,
 * and their own calls to you (answered or missed) show when they are free, at half weight. A slot
 * is only suggested with enough history behind it and a clearly good pick-up rate.
 */
object BestTimeToReach {

    enum class DayKind(val label: String) { WEEKDAY("weekday"), WEEKEND("weekend") }

    enum class PartOfDay(val label: String, val startHour: Int, val endHour: Int, val hoursLabel: String) {
        MORNING("mornings", 7, 12, "7 am–12 pm"),
        AFTERNOON("afternoons", 12, 17, "12–5 pm"),
        EVENING("evenings", 17, 21, "5–9 pm"),
        NIGHT("late evenings", 21, 24, "9 pm–12 am"),
    }

    data class Window(
        val dayKind: DayKind,
        val partOfDay: PartOfDay,
        /** Calls that connected in this slot (their calls to you count half). */
        val reachedCount: Double,
        val pickUpRate: Double,
    ) {
        /** "weekday evenings (5–9 pm)" */
        val description: String get() = "${dayKind.label} ${partOfDay.label} (${partOfDay.hoursLabel})"

        fun contains(dateTime: ZonedDateTime): Boolean =
            kindOf(dateTime.toLocalDate()) == dayKind &&
                dateTime.hour >= partOfDay.startHour && dateTime.hour < partOfDay.endHour

        /** The next time this window opens after [nowMillis] (today's start if it is still ahead). */
        fun nextStartMillis(nowMillis: Long, zone: ZoneId): Long {
            val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
            var day = now.toLocalDate()
            repeat(8) {
                if (kindOf(day) == dayKind) {
                    val start = day.atTime(LocalTime.of(partOfDay.startHour, 0)).atZone(zone)
                    if (start.isAfter(now)) return start.toInstant().toEpochMilli()
                }
                day = day.plusDays(1)
            }
            return now.plusDays(1).toInstant().toEpochMilli()
        }
    }

    private const val LOOKBACK_DAYS = 180L
    private const val MIN_SIGNALS = 5.0
    private const val MIN_REACHED_IN_WINDOW = 3.0
    private const val MIN_PICK_UP_RATE = 0.6
    private const val THEIR_CALL_WEIGHT = 0.5

    fun analyze(
        entries: List<CallLogEntry>,
        number: String,
        defaultCountryIso: String,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Window? {
        if (number.isBlank()) return null
        return analyzeCalls(
            contactCalls = entries.filter { PhoneNumberNormalizer.numbersMatch(it.number, number, defaultCountryIso) },
            nowMillis = nowMillis,
            zone = zone,
        )
    }

    /** Like [analyze], for calls already narrowed down to one person (all of their numbers). */
    fun analyzeCalls(
        contactCalls: List<CallLogEntry>,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Window? {
        val cutoff = nowMillis - LOOKBACK_DAYS * 24 * 3_600_000L
        val reached = HashMap<Pair<DayKind, PartOfDay>, Double>()
        val unanswered = HashMap<Pair<DayKind, PartOfDay>, Double>()
        var signals = 0.0
        for (entry in contactCalls) {
            if (entry.timestampMillis !in cutoff..nowMillis) continue
            val type = entry.reclassifiedFromType ?: entry.type
            val (reach, miss) = when {
                type == CallDirectionType.OUTGOING && entry.durationSeconds > 0L -> 1.0 to 0.0
                type == CallDirectionType.OUTGOING -> 0.0 to 1.0
                type == CallDirectionType.INCOMING && entry.durationSeconds > 0L -> THEIR_CALL_WEIGHT to 0.0
                type == CallDirectionType.MISSED -> THEIR_CALL_WEIGHT to 0.0
                else -> continue
            }
            val slot = slotOf(Instant.ofEpochMilli(entry.timestampMillis).atZone(zone)) ?: continue
            reached[slot] = (reached[slot] ?: 0.0) + reach
            unanswered[slot] = (unanswered[slot] ?: 0.0) + miss
            signals += reach + miss
        }
        if (signals < MIN_SIGNALS) return null

        return reached.entries
            .map { (slot, reachCount) ->
                val misses = unanswered[slot] ?: 0.0
                Window(
                    dayKind = slot.first,
                    partOfDay = slot.second,
                    reachedCount = reachCount,
                    // Smoothed, so one lucky call doesn't make a 100% slot.
                    pickUpRate = (reachCount + 1.0) / (reachCount + misses + 2.0),
                )
            }
            .filter { it.reachedCount >= MIN_REACHED_IN_WINDOW && it.pickUpRate >= MIN_PICK_UP_RATE }
            .maxWithOrNull(compareBy<Window> { it.pickUpRate }.thenBy { it.reachedCount })
    }

    private fun slotOf(dateTime: ZonedDateTime): Pair<DayKind, PartOfDay>? {
        val part = PartOfDay.entries.firstOrNull { dateTime.hour >= it.startHour && dateTime.hour < it.endHour }
            ?: return null // Small hours: not a time to suggest.
        return kindOf(dateTime.toLocalDate()) to part
    }

    private fun kindOf(date: LocalDate): DayKind =
        if (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY) DayKind.WEEKEND else DayKind.WEEKDAY
}
