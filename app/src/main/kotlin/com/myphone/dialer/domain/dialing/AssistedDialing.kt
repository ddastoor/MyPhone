package com.myphone.dialer.domain.dialing

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.util.Locale

/**
 * Dialing help abroad: while roaming in another country, a home number saved without its country
 * code ("98204 17392", "022 2345 6789") would be dialled as a local number of the visited country
 * and fail. [homeNumberAbroad] gives the same number with the home country code added.
 *
 * The caller decides when to apply it: MyPhone only does so for numbers that belong to a saved
 * contact (saved at home, so a home number), never for a number typed by hand that could be local.
 */
object AssistedDialing {

    private const val MIN_NATIONAL_DIGITS = 6
    private const val MAX_NATIONAL_DIGITS = 12

    /** Countries whose leading 0 is part of the number, also after the country code (+39 06…). */
    private val KEEPS_LEADING_ZERO = setOf("IT", "SM", "VA")

    /**
     * The number in international format ("+919820417392") when the phone is roaming in a country
     * with another calling code ([networkIso] differs from [homeIso]) and [number] has no country code;
     * null when nothing should change.
     */
    fun homeNumberAbroad(number: String, homeIso: String?, networkIso: String?): String? {
        val home = homeIso?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.length == 2 } ?: return null
        val network = networkIso?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.length == 2 } ?: return null
        if (home == network) return null
        val homeCode = PhoneNumberNormalizer.callingCodeForCountry(home) ?: return null
        val networkCode = PhoneNumberNormalizer.callingCodeForCountry(network) ?: return null
        if (homeCode == networkCode) return null // e.g. the US and Canada share +1.

        val trimmed = number.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("+")) return null
        // Service codes, pauses and waits are dialled as they are.
        if (trimmed.any { it == '*' || it == '#' || it == ',' || it == ';' || it.isLetter() }) return null
        if (PhoneNumberNormalizer.isEmergencyNumber(trimmed)) return null
        val digits = trimmed.filter { it in '0'..'9' }
        if (digits.startsWith("00")) return null // Already international.

        val national = when {
            homeCode == "1" && digits.length == 11 && digits.startsWith("1") -> digits.drop(1)
            homeCode != "1" && home !in KEEPS_LEADING_ZERO && digits.startsWith("0") -> digits.drop(1)
            else -> digits
        }
        if (national.length !in MIN_NATIONAL_DIGITS..MAX_NATIONAL_DIGITS) return null
        return "+$homeCode$national"
    }
}
