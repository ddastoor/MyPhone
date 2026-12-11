package com.myphone.dialer.domain.calllog

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

data class CallSuggestion(
    val number: String,
    val displayName: String?,
    val score: Double,
)

/**
 * "Who you usually call now": ranks people by how often you talk to them around this time of day,
 * on this kind of day, with recent weeks counting more. Worked out on the phone from the call log only.
 */
object CallSuggestionEngine {

    private const val LOOKBACK_DAYS = 56L
    private const val WINDOW_MINUTES = 90
    private const val HALF_LIFE_DAYS = 21.0
    private const val MIN_SCORE = 1.2
    private const val JUST_CALLED_MILLIS = 15L * 60L * 1000L
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    fun suggest(
        entries: List<CallLogEntry>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        defaultCountryIso: String = "US",
        limit: Int = 4,
    ): List<CallSuggestion> {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val nowMinuteOfDay = now.hour * 60 + now.minute
        val nowDay = now.dayOfWeek
        val cutoff = nowMillis - LOOKBACK_DAYS * DAY_MILLIS

        val scores = HashMap<String, Double>()
        val latestEntry = HashMap<String, CallLogEntry>()
        val recentlyCalled = HashSet<String>()

        for (entry in entries) {
            if (entry.timestampMillis < cutoff || entry.timestampMillis > nowMillis) continue
            if (entry.isSpamEntry || entry.number.isBlank()) continue
            val directionWeight = when (entry.typeForStats) {
                CallDirectionType.OUTGOING -> 1.0
                CallDirectionType.INCOMING -> if (entry.durationSeconds > 0L) 0.7 else 0.0
                else -> 0.0
            }
            if (directionWeight == 0.0) continue
            val key = PhoneNumberNormalizer.normalizeLookupKey(entry.number, defaultCountryIso)
                .ifEmpty { entry.number.trim() }
            if (nowMillis - entry.timestampMillis < JUST_CALLED_MILLIS) recentlyCalled += key

            val at = Instant.ofEpochMilli(entry.timestampMillis).atZone(zoneId)
            val minuteOfDay = at.hour * 60 + at.minute
            val rawDistance = abs(minuteOfDay - nowMinuteOfDay)
            val distance = min(rawDistance, 24 * 60 - rawDistance)
            if (distance > WINDOW_MINUTES) continue
            val timeWeight = 1.0 - distance.toDouble() / WINDOW_MINUTES
            val dayWeight = when {
                at.dayOfWeek == nowDay -> 1.0
                at.dayOfWeek.isWeekend() == nowDay.isWeekend() -> 0.6
                else -> 0.2
            }
            val ageDays = (nowMillis - entry.timestampMillis).toDouble() / DAY_MILLIS
            val recency = exp(-ln(2.0) * ageDays / HALF_LIFE_DAYS)

            scores[key] = (scores[key] ?: 0.0) + directionWeight * timeWeight * dayWeight * recency
            val previous = latestEntry[key]
            if (previous == null || entry.timestampMillis > previous.timestampMillis ||
                (previous.cachedName.isNullOrBlank() && !entry.cachedName.isNullOrBlank())
            ) {
                latestEntry[key] = entry
            }
        }

        return scores.entries
            .filter { (key, score) -> score >= MIN_SCORE && key !in recentlyCalled }
            .sortedByDescending { it.value }
            .take(limit)
            .mapNotNull { (key, score) ->
                val entry = latestEntry[key] ?: return@mapNotNull null
                CallSuggestion(
                    number = entry.number,
                    displayName = entry.cachedName?.takeIf { it.isNotBlank() },
                    score = score,
                )
            }
    }

    private fun DayOfWeek.isWeekend(): Boolean = this == DayOfWeek.SATURDAY || this == DayOfWeek.SUNDAY
}
