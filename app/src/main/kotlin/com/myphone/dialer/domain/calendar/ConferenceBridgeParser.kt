package com.myphone.dialer.domain.calendar

import android.net.Uri
import com.myphone.dialer.domain.telecom.DialUriBuilder

data class ParsedConferenceBridge(
    val phoneNumber: String,
    val pinCode: String? = null,
    val providerLabel: String? = null,
    val dialableString: String,
)

/**
 * Pure parser extracting dial-in phone numbers and PIN/passcode extensions from
 * Google Meet, Zoom, Microsoft Teams, Webex, and generic conference invites.
 */
object ConferenceBridgeParser {

    private val PROVIDER_KEYWORDS = listOf(
        "meet.google.com" to "Google Meet",
        "google meet" to "Google Meet",
        "zoom.us" to "Zoom",
        "zoomgov.com" to "Zoom",
        "zoom meeting" to "Zoom",
        "teams.microsoft.com" to "Microsoft Teams",
        "microsoft teams" to "Microsoft Teams",
        "webex.com" to "Webex",
        "webex" to "Webex",
    )

    private val GENERIC_CONF_REGEX = Regex(
        pattern = """(?i)\b(?:dial[\s-]?in|join by phone|one tap mobile|conference(?:\s+id)?|teleconference|bridge)\b""",
    )

    // Matches phone numbers like +1 650-555-0199, (415) 555-0123, +44 20 7946 0958, or 1-800-555-0199
    // Uses horizontal whitespace [ \t] so numbers never concatenate across newlines.
    private val PHONE_CANDIDATE_REGEX = Regex(
        pattern = """(?<!\d)(\+?\d{1,3}[ \t.-]?(?:\(?\d{2,4}\)?[ \t.-]?){2,4}\d{2,6})(?!\d)""",
    )

    // Matches PIN:, Passcode:, Access code:, Phone Conference ID:, Meeting ID:, etc.
    private val PIN_REGEX = Regex(
        pattern = """(?i)\b(?:pin|passcode|access[ \t]*code|phone[ \t]+conference[ \t]+id|conference[ \t]+id|conf(?:erence)?[ \t]*code|meeting[ \t]*id)\b[ \t]*[:#\-]?[ \t]*([0-9][0-9 \t\-]{2,20}#?)""",
    )

    // Matches tel: or one-tap mobile strings like +16505550199,,123456789#
    private val ONE_TAP_REGEX = Regex(
        pattern = """(\+?\d{7,15})[,;]+([0-9*#]{3,20})""",
    )

    fun parse(location: String?, description: String?): ParsedConferenceBridge? {
        val combined = listOfNotNull(location?.trim(), description?.trim())
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        if (combined.isEmpty()) return null

        val lower = combined.lowercase()
        val providerLabel = PROVIDER_KEYWORDS.firstOrNull { (keyword, _) -> keyword in lower }?.second

        // First check explicit one-tap strings (e.g. +16505550199,,123456789#)
        ONE_TAP_REGEX.find(combined)?.let { oneTap ->
            val phone = normalizePhone(oneTap.groupValues[1])
            val rawPin = oneTap.groupValues[2].filter { it in '0'..'9' || it == '*' || it == '#' }
            if (phone.count { it.isDigit() } >= 7 && rawPin.any { it.isDigit() }) {
                val pinWithHash = if (rawPin.endsWith("#")) rawPin else "$rawPin#"
                return ParsedConferenceBridge(
                    phoneNumber = phone,
                    pinCode = pinWithHash,
                    providerLabel = providerLabel,
                    dialableString = "$phone,$pinWithHash",
                )
            }
        }

        val pinMatch = PIN_REGEX.find(combined)
        val rawPinDigits = pinMatch?.groupValues?.get(1)
            ?.filter { it in '0'..'9' || it == '#' }
            ?.takeIf { it.count { c -> c.isDigit() } >= 3 }

        val phoneMatch = PHONE_CANDIDATE_REGEX.findAll(combined)
            .mapNotNull { match ->
                // Avoid picking the PIN/Meeting ID digits themselves when no phone formatting exists
                if (pinMatch != null && match.range.first >= pinMatch.range.first && match.range.last <= pinMatch.range.last) {
                    return@mapNotNull null
                }
                val normalized = normalizePhone(match.groupValues[1])
                val digitCount = normalized.count { it.isDigit() }
                if (digitCount in 7..15) normalized else null
            }
            .firstOrNull()
            ?: return null

        val hasConferenceSignal = providerLabel != null ||
            rawPinDigits != null ||
            GENERIC_CONF_REGEX.containsMatchIn(combined)
        if (!hasConferenceSignal) return null

        val pinCode = rawPinDigits?.let { if (it.endsWith("#")) it else "$it#" }
        val dialable = if (pinCode != null) "$phoneMatch,$pinCode" else phoneMatch

        return ParsedConferenceBridge(
            phoneNumber = phoneMatch,
            pinCode = pinCode,
            providerLabel = providerLabel,
            dialableString = dialable,
        )
    }

    fun buildDialUri(bridge: ParsedConferenceBridge): Uri =
        DialUriBuilder.buildTelUri(bridge.dialableString)

    private fun normalizePhone(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.trim()) {
            when {
                ch == '+' && sb.isEmpty() -> sb.append(ch)
                ch in '0'..'9' -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
