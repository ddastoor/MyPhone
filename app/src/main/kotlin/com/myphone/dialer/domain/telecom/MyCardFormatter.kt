package com.myphone.dialer.domain.telecom

import com.myphone.dialer.data.AppSettings

enum class MyCardField(val label: String) {
    NAME_PHONE("Name & Phone"),
    HOME_ADDRESS("Home Address"),
    OFFICE_ADDRESS("Office Address"),
    MAP_LINK("Location / Map Link"),
    EMAIL("Email"),
    UPI_ID("UPI ID"),
}

/**
 * Formats selected fields from the user's offline "My Card" profile for 1-tap sharing
 * via WhatsApp, SMS, or clipboard.
 */
object MyCardFormatter {

    fun fieldValue(settings: AppSettings, field: MyCardField): String = when (field) {
        MyCardField.NAME_PHONE -> listOf(
            settings.personalUpiName.trim(),
            settings.myCardPhone.trim(),
        ).filter { it.isNotEmpty() }.joinToString(" • ")
        MyCardField.HOME_ADDRESS -> settings.myCardHomeAddress.trim()
        MyCardField.OFFICE_ADDRESS -> settings.myCardOfficeAddress.trim()
        MyCardField.MAP_LINK -> settings.myCardMapLink.trim()
        MyCardField.EMAIL -> settings.myCardEmail.trim()
        MyCardField.UPI_ID -> settings.personalUpiId.trim()
    }

    fun availableFields(settings: AppSettings): List<MyCardField> =
        MyCardField.entries.filter { fieldValue(settings, it).isNotBlank() }

    fun formatShareText(
        settings: AppSettings,
        selectedFields: Set<MyCardField>,
    ): String {
        val lines = mutableListOf<String>()
        MyCardField.entries.forEach { field ->
            if (field !in selectedFields) return@forEach
            val value = fieldValue(settings, field)
            if (value.isBlank()) return@forEach
            val prefix = when (field) {
                MyCardField.NAME_PHONE -> "Contact"
                MyCardField.HOME_ADDRESS -> "Home Address"
                MyCardField.OFFICE_ADDRESS -> "Office Address"
                MyCardField.MAP_LINK -> "Location"
                MyCardField.EMAIL -> "Email"
                MyCardField.UPI_ID -> "UPI ID"
            }
            lines += "$prefix: $value"
        }
        return lines.joinToString("\n")
    }
}
