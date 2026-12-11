package com.myphone.dialer.domain.dialing

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import java.util.concurrent.ConcurrentHashMap

/**
 * Double-call guard: asks once before calling the same person again by accident (a double tap on
 * a call button) or for the fourth time in a few minutes without an answer, so nobody gets spammed.
 * Emergency numbers are never held up.
 */
object DoubleCallGuard {

    enum class Reason { JUST_CALLED, MANY_UNANSWERED }

    data class Warning(val reason: Reason, val unansweredCount: Int = 0)

    const val DOUBLE_TAP_WINDOW_MILLIS = 10_000L
    const val UNANSWERED_WINDOW_MILLIS = 10 * 60_000L
    const val UNANSWERED_LIMIT = 3

    /** When each number was last dialled from MyPhone (the call log can lag a few seconds behind). */
    private val lastPlacedAt = ConcurrentHashMap<String, Long>()

    fun recordPlaced(number: String, defaultCountryIso: String, nowMillis: Long = System.currentTimeMillis()) {
        val key = PhoneNumberNormalizer.normalizeLookupKey(number, defaultCountryIso).ifEmpty { return }
        lastPlacedAt[key] = nowMillis
    }

    fun clear() = lastPlacedAt.clear()

    fun check(
        number: String,
        callLog: List<CallLogEntry>,
        defaultCountryIso: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Warning? {
        if (number.isBlank() || PhoneNumberNormalizer.isEmergencyNumber(number)) return null
        if (number.any { it == '*' || it == '#' }) return null // Service codes are meant to be repeated.
        val key = PhoneNumberNormalizer.normalizeLookupKey(number, defaultCountryIso)
        val placedAt = if (key.isNotEmpty()) lastPlacedAt[key] else null
        if (placedAt != null && nowMillis - placedAt in 0 until DOUBLE_TAP_WINDOW_MILLIS) {
            return Warning(Reason.JUST_CALLED)
        }
        val unanswered = callLog.count { entry ->
            entry.type == CallDirectionType.OUTGOING &&
                entry.durationSeconds == 0L &&
                nowMillis - entry.timestampMillis in 0..UNANSWERED_WINDOW_MILLIS &&
                PhoneNumberNormalizer.numbersMatch(entry.number, number, defaultCountryIso)
        }
        return if (unanswered >= UNANSWERED_LIMIT) Warning(Reason.MANY_UNANSWERED, unanswered) else null
    }

    fun message(warning: Warning, who: String): String = when (warning.reason) {
        Reason.JUST_CALLED -> "You called $who a few seconds ago."
        Reason.MANY_UNANSWERED ->
            "You've called $who ${warning.unansweredCount} times in the last 10 minutes without an answer."
    }
}
