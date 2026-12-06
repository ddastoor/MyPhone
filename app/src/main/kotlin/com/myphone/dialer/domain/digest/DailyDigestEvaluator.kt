package com.myphone.dialer.domain.digest

import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.CallbackReminderStatus
import com.myphone.dialer.data.TalkingPointItem
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import java.time.Instant
import java.time.ZoneId

data class UnreturnedMissedCaller(
    val phoneKey: String,
    val number: String,
    val displayName: String?,
    val missedAtMillis: Long,
    val missedCount: Int,
)

data class DailyDigestSummary(
    val unreturnedMissedCalls: List<UnreturnedMissedCaller> = emptyList(),
    val pendingTalkingPoints: List<TalkingPointItem> = emptyList(),
    val dueReminders: List<CallbackReminder> = emptyList(),
) {
    val hasPendingItems: Boolean
        get() = unreturnedMissedCalls.isNotEmpty() ||
            pendingTalkingPoints.isNotEmpty() ||
            dueReminders.isNotEmpty()

    val totalPendingCount: Int
        get() = unreturnedMissedCalls.size + pendingTalkingPoints.size + dueReminders.size

    fun buildNotificationTitle(): String = when {
        totalPendingCount == 1 -> "1 pending call follow-up today"
        else -> "$totalPendingCount pending call follow-ups today"
    }

    fun buildNotificationBody(): String {
        val parts = mutableListOf<String>()
        if (unreturnedMissedCalls.isNotEmpty()) {
            val n = unreturnedMissedCalls.size
            parts += if (n == 1) "1 unreturned missed call" else "$n unreturned missed calls"
        }
        if (dueReminders.isNotEmpty()) {
            val n = dueReminders.size
            parts += if (n == 1) "1 due callback" else "$n due callbacks"
        }
        if (pendingTalkingPoints.isNotEmpty()) {
            val n = pendingTalkingPoints.size
            parts += if (n == 1) "1 pending talking point" else "$n pending talking points"
        }
        return parts.joinToString(" • ")
    }

    /**
     * Produces deduplicated `(number, displayName)` pairs ready for Personal Call Queue,
     * prioritizing due callbacks first, then unreturned missed calls.
     */
    fun buildCallQueueTargets(defaultCountryIso: String = "IN"): List<Pair<String, String?>> {
        val seen = linkedSetOf<String>()
        val result = mutableListOf<Pair<String, String?>>()
        dueReminders.forEach { rem ->
            val key = PhoneNumberNormalizer.normalizeLookupKey(rem.phoneNumber, defaultCountryIso)
            if (key.isNotBlank() && seen.add(key)) {
                result += rem.phoneNumber to rem.displayName?.takeIf { it.isNotBlank() }
            }
        }
        unreturnedMissedCalls.forEach { missed ->
            if (missed.phoneKey.isNotBlank() && seen.add(missed.phoneKey)) {
                result += missed.number to missed.displayName?.takeIf { it.isNotBlank() }
            }
        }
        return result
    }
}

/**
 * 100% offline End-of-Day Follow-Up Digest evaluator:
 * - Finds today's missed calls that were NOT subsequently returned or answered (excluding spam/blocked).
 * - Collects unchecked talking points and due/overdue callback reminders.
 * - Produces `hasPendingItems = false` on quiet days so zero unnecessary notifications fire.
 */
object DailyDigestEvaluator {

    fun evaluate(
        callLogs: List<CallLogEntry>,
        talkingPoints: List<TalkingPointItem>,
        reminders: List<CallbackReminder>,
        nowMillis: Long = System.currentTimeMillis(),
        defaultCountryIso: String = "IN",
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): DailyDigestSummary {
        val startOfTodayMillis = Instant.ofEpochMilli(nowMillis)
            .atZone(zoneId)
            .toLocalDate()
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()

        val todayLogs = callLogs.filter { it.timestampMillis in startOfTodayMillis..nowMillis }

        // Track latest successful contact (outgoing call or answered incoming call) per normalized number
        val latestContactedByKey = mutableMapOf<String, Long>()
        todayLogs.forEach { entry ->
            val isReturnedOrAnswered = entry.type == CallDirectionType.OUTGOING ||
                (entry.type == CallDirectionType.INCOMING && entry.durationSeconds > 0L)
            if (isReturnedOrAnswered && entry.number.isNotBlank()) {
                val key = PhoneNumberNormalizer.normalizeLookupKey(entry.number, defaultCountryIso)
                if (key.isNotBlank()) {
                    val prev = latestContactedByKey[key] ?: Long.MIN_VALUE
                    if (entry.timestampMillis > prev) {
                        latestContactedByKey[key] = entry.timestampMillis
                    }
                }
            }
        }

        val unreturnedByKey = linkedMapOf<String, MutableList<CallLogEntry>>()
        todayLogs
            .filter { entry ->
                entry.type == CallDirectionType.MISSED &&
                    entry.number.isNotBlank() &&
                    entry.blockReasonLabel.isNullOrBlank() &&
                    !entry.isSpamEntry
            }
            .sortedByDescending { it.timestampMillis }
            .forEach { entry ->
                val key = PhoneNumberNormalizer.normalizeLookupKey(entry.number, defaultCountryIso)
                if (key.isBlank()) return@forEach
                val returnedAfter = (latestContactedByKey[key] ?: Long.MIN_VALUE) > entry.timestampMillis
                if (!returnedAfter) {
                    unreturnedByKey.getOrPut(key) { mutableListOf() }.add(entry)
                }
            }

        val unreturnedMissed = unreturnedByKey.map { (key, entries) ->
            val latest = entries.first()
            UnreturnedMissedCaller(
                phoneKey = key,
                number = latest.number,
                displayName = latest.cachedName?.takeIf { it.isNotBlank() },
                missedAtMillis = latest.timestampMillis,
                missedCount = entries.size,
            )
        }

        val pendingPoints = talkingPoints
            .filter { !it.checked }
            .sortedByDescending { it.createdAtMillis }

        val dueReminders = reminders
            .filter { it.status == CallbackReminderStatus.PENDING && it.remindAtMillis <= nowMillis }
            .sortedBy { it.remindAtMillis }

        return DailyDigestSummary(
            unreturnedMissedCalls = unreturnedMissed,
            pendingTalkingPoints = pendingPoints,
            dueReminders = dueReminders,
        )
    }
}
