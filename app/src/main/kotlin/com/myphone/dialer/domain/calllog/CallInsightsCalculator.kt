package com.myphone.dialer.domain.calllog

import com.myphone.dialer.data.BlockedCallLog
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.time.Instant
import java.time.ZoneId

data class SimCallMetrics(
    val simLabel: String,
    val totalCalls: Int,
    val incomingCount: Int,
    val outgoingCount: Int,
    val missedOrRejectedCount: Int,
    val totalDurationSeconds: Long,
)

data class TopContactTalkStat(
    val displayName: String,
    val phoneNumber: String,
    val callCount: Int,
    val totalDurationSeconds: Long,
)

data class PatternSpamCount(
    val patternOrReason: String,
    val count: Int,
)

data class HourSpamCount(
    val hourOfDay: Int,
    val count: Int,
)

enum class CarrierQualityTier(val displayName: String) {
    EXCELLENT("Excellent"),
    FAIR("Fair"),
    POOR("Poor"),
}

data class SimDropMetrics(
    val simLabel: String,
    val connectedCalls: Int,
    val probableDrops: Int,
    val dropRatePercent: Double,
    val qualityTier: CarrierQualityTier,
)

data class CallInsightsReport(
    val totalCalls: Int = 0,
    val totalTalkSeconds: Long = 0L,
    val totalBlockedOrSpam: Int = 0,
    val simMetrics: List<SimCallMetrics> = emptyList(),
    val topContacts: List<TopContactTalkStat> = emptyList(),
    val spamByPattern: List<PatternSpamCount> = emptyList(),
    val spamByHour: List<HourSpamCount> = emptyList(),
    val simDropMetrics: List<SimDropMetrics> = emptyList(),
    val totalProbableDrops: Int = 0,
)

/**
 * Pure on-device analytics calculator aggregating Dual-SIM talk metrics, top contacts by talk
 * duration, and blocked/spam patterns & hour-of-day distributions.
 */
object CallInsightsCalculator {

    private class MutableSimAccumulator(val simLabel: String) {
        var totalCalls: Int = 0
        var incomingCount: Int = 0
        var outgoingCount: Int = 0
        var missedOrRejectedCount: Int = 0
        var totalDurationSeconds: Long = 0L

        fun toMetrics() = SimCallMetrics(
            simLabel = simLabel,
            totalCalls = totalCalls,
            incomingCount = incomingCount,
            outgoingCount = outgoingCount,
            missedOrRejectedCount = missedOrRejectedCount,
            totalDurationSeconds = totalDurationSeconds,
        )
    }

    private class MutableContactAccumulator(
        val key: String,
        var displayName: String,
        var phoneNumber: String,
    ) {
        var callCount: Int = 0
        var totalDurationSeconds: Long = 0L
    }

    fun compute(
        callLogs: List<CallLogEntry>,
        blockedLogs: List<BlockedCallLog>,
        contacts: List<PhoneContact>,
        defaultCountryIso: String = "US",
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CallInsightsReport {
        // Calls answered before the number was blocked count as normal calls, and the "blocked"
        // rows written for them after the fact are not counted as blocked calls.
        val nonBlockedCalls = callLogs.filter { it.typeForStats != CallDirectionType.BLOCKED }
        val answeredThenBlocked = callLogs.filter { it.isAnsweredBeforeBlocking }
        val realBlockedLogs = if (answeredThenBlocked.isEmpty()) {
            blockedLogs
        } else {
            blockedLogs.filterNot { blocked ->
                answeredThenBlocked.any { call ->
                    kotlin.math.abs(call.timestampMillis - blocked.timestampMillis) <= 5_000L &&
                        PhoneNumberNormalizer.numbersMatch(call.number, blocked.rawNumber, defaultCountryIso)
                }
            }
        }
        val simAccumulators = LinkedHashMap<String, MutableSimAccumulator>()
        val contactAccumulators = LinkedHashMap<String, MutableContactAccumulator>()

        var totalTalkSeconds = 0L

        for (entry in nonBlockedCalls) {
            val dur = entry.durationSeconds.coerceAtLeast(0L)
            totalTalkSeconds += dur

            val simName = entry.simLabel?.trim()?.takeIf { it.isNotEmpty() } ?: "Unassigned / Default SIM"
            val simAcc = simAccumulators.getOrPut(simName) { MutableSimAccumulator(simName) }
            simAcc.totalCalls++
            simAcc.totalDurationSeconds += dur
            when (entry.typeForStats) {
                CallDirectionType.INCOMING -> simAcc.incomingCount++
                CallDirectionType.OUTGOING -> simAcc.outgoingCount++
                CallDirectionType.MISSED, CallDirectionType.REJECTED -> simAcc.missedOrRejectedCount++
                CallDirectionType.VOICEMAIL, CallDirectionType.BLOCKED -> Unit
            }

            if (dur > 0L && entry.number.isNotBlank()) {
                val key = PhoneNumberNormalizer.normalizeLookupKey(entry.number, defaultCountryIso)
                    .ifEmpty { entry.number.trim() }
                val matchedContact = contacts.firstOrNull { c ->
                    c.phones.any { PhoneNumberNormalizer.numbersMatch(it.number, entry.number, defaultCountryIso) }
                }
                val bestName = matchedContact?.displayName
                    ?: entry.cachedName?.takeIf { it.isNotBlank() }
                    ?: entry.number
                val acc = contactAccumulators.getOrPut(key) {
                    MutableContactAccumulator(
                        key = key,
                        displayName = bestName,
                        phoneNumber = entry.number,
                    )
                }
                acc.callCount++
                acc.totalDurationSeconds += dur
            }
        }

        val simMetrics = simAccumulators.values
            .map { it.toMetrics() }
            .sortedWith(compareByDescending<SimCallMetrics> { it.totalCalls }.thenByDescending { it.totalDurationSeconds })

        val topContacts = contactAccumulators.values
            .map {
                TopContactTalkStat(
                    displayName = it.displayName,
                    phoneNumber = it.phoneNumber,
                    callCount = it.callCount,
                    totalDurationSeconds = it.totalDurationSeconds,
                )
            }
            .sortedWith(compareByDescending<TopContactTalkStat> { it.totalDurationSeconds }.thenByDescending { it.callCount })
            .take(10)

        val patternCounts = LinkedHashMap<String, Int>()
        val hourCounts = LinkedHashMap<Int, Int>()

        for (blocked in realBlockedLogs) {
            val label = when {
                !blocked.matchedPattern.isNullOrBlank() -> blocked.matchedPattern
                blocked.reason == BlockReason.UNKNOWN_OR_PRIVATE -> "Unknown / Private"
                blocked.reason == BlockReason.SUSPECTED_SPAM -> "Suspected Spam"
                blocked.reason == BlockReason.EXACT_RULE -> "Exact Rule"
                else -> "Wildcard Rule"
            }
            patternCounts[label] = (patternCounts[label] ?: 0) + 1
            val hour = Instant.ofEpochMilli(blocked.timestampMillis).atZone(zoneId).hour
            hourCounts[hour] = (hourCounts[hour] ?: 0) + 1
        }

        val spamNonBlockedCalls = nonBlockedCalls.filter { it.spamVerdict.isSpam }
        for (spam in spamNonBlockedCalls) {
            val label = spam.spamCategory.displayName.takeIf { it != "None" }
                ?: spam.spamReason?.takeIf { it.isNotBlank() }
                ?: "Suspected Spam"
            patternCounts[label] = (patternCounts[label] ?: 0) + 1
            val hour = Instant.ofEpochMilli(spam.timestampMillis).atZone(zoneId).hour
            hourCounts[hour] = (hourCounts[hour] ?: 0) + 1
        }

        val spamByPattern = patternCounts.entries
            .map { PatternSpamCount(it.key, it.value) }
            .sortedByDescending { it.count }

        val spamByHour = hourCounts.entries
            .map { HourSpamCount(it.key, it.value) }
            .sortedWith(compareByDescending<HourSpamCount> { it.count }.thenBy { it.hourOfDay })

        val (simDropMetrics, totalProbableDrops) = computeCallDropMetrics(
            nonBlockedCalls = nonBlockedCalls,
            defaultCountryIso = defaultCountryIso,
        )

        return CallInsightsReport(
            totalCalls = nonBlockedCalls.size,
            totalTalkSeconds = totalTalkSeconds,
            totalBlockedOrSpam = realBlockedLogs.size + spamNonBlockedCalls.size,
            simMetrics = simMetrics,
            topContacts = topContacts,
            spamByPattern = spamByPattern,
            spamByHour = spamByHour,
            simDropMetrics = simDropMetrics,
            totalProbableDrops = totalProbableDrops,
        )
    }

    private const val PROBABLE_DROP_REDIAL_WINDOW_MILLIS = 90_000L

    /**
     * Detects probable dropped calls: a connected call (durationSeconds > 0, INCOMING or OUTGOING)
     * followed within 90 seconds of its end by an OUTGOING redial to the same normalized number.
     */
    internal fun computeCallDropMetrics(
        nonBlockedCalls: List<CallLogEntry>,
        defaultCountryIso: String,
    ): Pair<List<SimDropMetrics>, Int> {
        val chronological = nonBlockedCalls
            .filter { it.number.isNotBlank() }
            .sortedBy { it.timestampMillis }

        val connectedBySim = LinkedHashMap<String, Int>()
        val dropsBySim = LinkedHashMap<String, Int>()
        var totalDrops = 0

        for (i in chronological.indices) {
            val current = chronological[i]
            val isConnected = current.durationSeconds > 0L &&
                (current.typeForStats == CallDirectionType.INCOMING || current.type == CallDirectionType.OUTGOING)
            if (!isConnected) continue

            val simName = current.simLabel?.trim()?.takeIf { it.isNotEmpty() } ?: "Unassigned / Default SIM"
            connectedBySim[simName] = (connectedBySim[simName] ?: 0) + 1

            val callEndMillis = current.timestampMillis + (current.durationSeconds * 1_000L)
            var dropped = false
            for (j in (i + 1) until chronological.size) {
                val next = chronological[j]
                val gap = next.timestampMillis - callEndMillis
                if (gap > PROBABLE_DROP_REDIAL_WINDOW_MILLIS) break
                if (gap < -5_000L) continue
                if (next.type == CallDirectionType.OUTGOING &&
                    PhoneNumberNormalizer.numbersMatch(current.number, next.number, defaultCountryIso)
                ) {
                    dropped = true
                    break
                }
            }
            if (dropped) {
                dropsBySim[simName] = (dropsBySim[simName] ?: 0) + 1
                totalDrops++
            }
        }

        val metrics = connectedBySim.entries.map { (sim, connected) ->
            val drops = dropsBySim[sim] ?: 0
            val rate = if (connected > 0) (drops.toDouble() * 100.0) / connected.toDouble() else 0.0
            val tier = when {
                rate <= 2.0 -> CarrierQualityTier.EXCELLENT
                rate <= 5.0 -> CarrierQualityTier.FAIR
                else -> CarrierQualityTier.POOR
            }
            SimDropMetrics(
                simLabel = sim,
                connectedCalls = connected,
                probableDrops = drops,
                dropRatePercent = rate,
                qualityTier = tier,
            )
        }.sortedByDescending { it.connectedCalls }

        return metrics to totalDrops
    }
}
