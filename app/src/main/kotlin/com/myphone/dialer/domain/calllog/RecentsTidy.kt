package com.myphone.dialer.domain.calllog

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer

/**
 * "Auto-tidy Recents": one-off numbers (OTP callers, delivery riders, cab drivers) fade out of Recents
 * a few days after their call unless you saved, starred, noted or otherwise kept them. Only MyPhone's
 * list changes; Android's call log keeps every call.
 */
object RecentsTidy {

    const val DEFAULT_HIDE_AFTER_DAYS = 3
    /** A number with more calls than this is someone you deal with, not a one-off. */
    const val MAX_CALLS_FOR_ONE_OFF = 2
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    data class Result(val visible: List<CallLogEntry>, val hiddenCount: Int)

    /**
     * [isKept] says whether the user kept a number some other way (starred call, reminder, alias,
     * payment, tag...). Saved contacts, blocked/spam entries and calls with a note are always kept.
     */
    fun apply(
        entries: List<CallLogEntry>,
        nowMillis: Long = System.currentTimeMillis(),
        hideAfterDays: Int = DEFAULT_HIDE_AFTER_DAYS,
        defaultCountryIso: String = "US",
        isKept: (CallLogEntry) -> Boolean = { false },
    ): Result {
        if (entries.isEmpty()) return Result(entries, 0)
        val cutoff = nowMillis - hideAfterDays.coerceAtLeast(1) * DAY_MILLIS
        fun keyOf(entry: CallLogEntry) = PhoneNumberNormalizer.normalizeLookupKey(entry.number, defaultCountryIso)
            .ifEmpty { entry.number.trim() }
        val callsPerNumber = entries.groupingBy(::keyOf).eachCount()
        val keptNumbers = entries.filter { it.isKnownContact || !it.note.isNullOrBlank() || isKept(it) }
            .map(::keyOf)
            .toSet()

        var hidden = 0
        val visible = entries.filter { entry ->
            val key = keyOf(entry)
            val hide = entry.timestampMillis < cutoff &&
                entry.number.isNotBlank() &&
                !entry.isKnownContact &&
                entry.type != CallDirectionType.BLOCKED &&
                !entry.isSpamEntry &&
                (callsPerNumber[key] ?: 0) <= MAX_CALLS_FOR_ONE_OFF &&
                key !in keptNumbers
            if (hide) hidden++
            !hide
        }
        return Result(visible, hidden)
    }
}
