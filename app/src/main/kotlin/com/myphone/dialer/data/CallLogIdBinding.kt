package com.myphone.dialer.data

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer

/**
 * Guards bindings to OS call-log row IDs. Those IDs are only stable on one install: after an Android
 * backup restore or a device transfer the same ID points at a different call, so a stored ID is
 * trusted only when the stored number still agrees with the row's number.
 */
internal object CallLogIdBinding {
    fun numbersAgree(storedNumber: String?, rowNumber: String?, defaultCountryIso: String): Boolean {
        val stored = storedNumber?.trim().orEmpty()
        val row = rowNumber?.trim().orEmpty()
        if (stored.isEmpty() || row.isEmpty()) return stored.isEmpty() && row.isEmpty()
        return stored == row || PhoneNumberNormalizer.numbersMatch(stored, row, defaultCountryIso)
    }
}
