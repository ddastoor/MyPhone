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

data class CallInsightsReport(
    val totalCalls: Int = 0,
    val totalTalkSeconds: Long = 0L,
    val totalBlockedOrSpam: Int = 0,
    val simMetrics: List<SimCallMetrics> = emptyList(),
    val topContacts: List<TopContactTalkStat> = emptyList(),
    val spamByPattern: List<PatternSpamCount> = emptyList(),
    val spamByHour: List<HourSpamCount> = emptyList(),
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
        val nonBlockedCalls = callLogs.filter { it.type != CallDirectionType.BLOCKED }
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
            when (entry.type) {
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

        for (blocked in blockedLogs) {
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

        val spamNonBlockedCalls = nonBlockedCalls.filter { it.isSpamEntry }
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

        return CallInsightsReport(
            totalCalls = nonBlockedCalls.size,
            totalTalkSeconds = totalTalkSeconds,
            totalBlockedOrSpam = blockedLogs.size + spamNonBlockedCalls.size,
            simMetrics = simMetrics,
            topContacts = topContacts,
            spamByPattern = spamByPattern,
            spamByHour = spamByHour,
        )
    }
}
