package com.myphone.dialer.domain.calllog

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer

/**
 * Identifies non-spam, non-blocked unsaved callers who interacted 3+ times in the last 7 days
 * so Recents can offer a gentle, dismissible "Save contact?" nudge.
 */
object FrequentUnsavedCallerEvaluator {
    const val DEFAULT_MIN_CALLS = 3
    const val DEFAULT_WINDOW_MILLIS = 7L * 24L * 60L * 60L * 1000L

    fun evaluateCountsByPhoneKey(
        callLogs: List<CallLogEntry>,
        dismissedKeys: Set<String>,
        defaultCountryIso: String = "IN",
        nowMillis: Long = System.currentTimeMillis(),
        minCalls: Int = DEFAULT_MIN_CALLS,
        windowMillis: Long = DEFAULT_WINDOW_MILLIS,
    ): Map<String, Int> {
        val cutoff = nowMillis - windowMillis
        val counts = mutableMapOf<String, Int>()
        callLogs.forEach { entry ->
            if (entry.timestampMillis < cutoff) return@forEach
            if (!entry.cachedName.isNullOrBlank()) return@forEach
            if (entry.isKnownContact) return@forEach
            if (entry.type == CallDirectionType.BLOCKED || entry.isSpamEntry) return@forEach
            if (entry.number.isBlank() || PhoneNumberNormalizer.isEmergencyNumber(entry.number)) return@forEach
            val key = PhoneNumberNormalizer.normalizeLookupKey(entry.number, defaultCountryIso)
            if (key.isBlank() || key in dismissedKeys) return@forEach
            counts[key] = (counts[key] ?: 0) + 1
        }
        return counts.filterValues { it >= minCalls }
    }

    fun frequentCountForEntry(
        entry: CallLogEntry,
        countsByKey: Map<String, Int>,
        defaultCountryIso: String = "IN",
    ): Int {
        if (!entry.cachedName.isNullOrBlank() || entry.isKnownContact) return 0
        if (entry.type == CallDirectionType.BLOCKED || entry.isSpamEntry) return 0
        val key = PhoneNumberNormalizer.normalizeLookupKey(entry.number, defaultCountryIso)
        return countsByKey[key] ?: 0
    }
}
