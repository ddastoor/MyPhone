package com.myphone.dialer.telecom

import android.content.Context
import android.telecom.Call
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer

/**
 * Keeps every MyPhone blocking, silencing and auto-reply feature away from emergency traffic.
 *
 * An incoming call bypasses MyPhone's own rules when it is an emergency number, when Telecom marks
 * it as an emergency callback or network-identified emergency call, or when it arrives within
 * [CALLBACK_WINDOW_MILLIS] of an outgoing emergency call (a PSAP often calls back from a private or
 * administrative number that would otherwise match "block unknown", Focus Shield or wildcard rules).
 */
object EmergencyCallGuard {

    const val CALLBACK_WINDOW_MILLIS: Long = 2L * 60L * 60L * 1000L

    private const val PREFS = "myphone_emergency_guard"
    private const val KEY_LAST_OUTGOING_EMERGENCY_AT = "last_outgoing_emergency_at"

    /** Remembers an outgoing emergency call; persisted so a process restart keeps the window. */
    fun recordOutgoingEmergencyCall(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_OUTGOING_EMERGENCY_AT, nowMillis)
            .apply()
    }

    fun isWithinCallbackWindow(context: Context, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val last = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_OUTGOING_EMERGENCY_AT, 0L)
        return last > 0L && nowMillis >= last && nowMillis - last < CALLBACK_WINDOW_MILLIS
    }

    fun hasEmergencyProperty(details: Call.Details?): Boolean {
        if (details == null) return false
        return details.hasProperty(Call.Details.PROPERTY_EMERGENCY_CALLBACK_MODE) ||
            details.hasProperty(Call.Details.PROPERTY_NETWORK_IDENTIFIED_EMERGENCY_CALL)
    }

    /** True when MyPhone must neither block, silence, auto-answer-reject nor auto-reply to this call. */
    fun shouldBypassBlocking(
        context: Context,
        details: Call.Details?,
        rawNumber: String?,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean = hasEmergencyProperty(details) ||
        PhoneNumberNormalizer.isEmergencyNumber(rawNumber) ||
        isWithinCallbackWindow(context, nowMillis)
}
