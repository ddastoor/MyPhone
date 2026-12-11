package com.myphone.dialer.telecom

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Flash call ("give me a missed call"): the next call to a number rings the other phone briefly and
 * hangs up by itself, [RING_MILLIS] after dialling starts, or at once if they pick up. No note
 * prompt, follow-up card or auto-redial follows it.
 */
object FlashCallController {

    /** Long enough for about one ring on most networks after the call connects to theirs. */
    const val RING_MILLIS = 7_000L

    /** A flash mark expires if the call never starts (e.g. it was cancelled). */
    private const val MARK_TTL_MILLIS = 60_000L

    private val pending = ConcurrentHashMap<String, Long>()

    fun markNext(number: String, defaultCountryIso: String, nowMillis: Long = System.currentTimeMillis()) {
        val key = PhoneNumberNormalizer.normalizeLookupKey(number, defaultCountryIso).ifEmpty { return }
        pending[key] = nowMillis
    }

    /** True (once) when the call now being placed to [number] was started as a flash call. */
    fun consumeIfFlash(number: String?, defaultCountryIso: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val key = PhoneNumberNormalizer.normalizeLookupKey(number, defaultCountryIso).ifEmpty { return false }
        val markedAt = pending.remove(key) ?: return false
        return nowMillis - markedAt in 0..MARK_TTL_MILLIS
    }

    fun clear() = pending.clear()
}
