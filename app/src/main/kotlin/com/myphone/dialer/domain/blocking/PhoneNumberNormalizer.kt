package com.myphone.dialer.domain.blocking

import java.util.Locale

/**
 * Normalizes incoming telecom handles (URIs, formatted phone strings, post-dial extensions,
 * invisible Unicode marks) and expands matching candidates according to country dialing rules.
 */
object PhoneNumberNormalizer {

    private val COUNTRY_CALLING_CODES: Map<String, String> = mapOf(
        // North & South America
        "US" to "1", "CA" to "1", "PR" to "1", "DO" to "1", "JM" to "1",
        "MX" to "52", "BR" to "55", "AR" to "54", "CL" to "56", "CO" to "57",
        "PE" to "51", "VE" to "58", "EC" to "593", "UY" to "598", "PY" to "595",
        "BO" to "591", "CR" to "506", "PA" to "507", "GT" to "502",
        // Europe
        "GB" to "44", "UK" to "44", "IE" to "353", "DE" to "49", "FR" to "33",
        "IT" to "39", "ES" to "34", "PT" to "351", "NL" to "31", "BE" to "32",
        "CH" to "41", "AT" to "43", "SE" to "46", "NO" to "47", "DK" to "45",
        "FI" to "358", "PL" to "48", "CZ" to "420", "SK" to "421", "HU" to "36",
        "RO" to "40", "BG" to "359", "GR" to "30", "HR" to "385", "SI" to "386",
        "RS" to "381", "UA" to "380", "RU" to "7", "TR" to "90", "IS" to "354",
        "LU" to "352", "EE" to "372", "LV" to "371", "LT" to "370",
        // Asia-Pacific
        "IN" to "91", "PK" to "92", "BD" to "880", "LK" to "94", "NP" to "977",
        "CN" to "86", "HK" to "852", "TW" to "886", "JP" to "81", "KR" to "82",
        "SG" to "65", "MY" to "60", "ID" to "62", "PH" to "63", "TH" to "66",
        "VN" to "84", "MM" to "95", "KH" to "855", "AU" to "61", "NZ" to "64",
        // Middle East & Africa
        "AE" to "971", "SA" to "966", "QA" to "974", "KW" to "965", "OM" to "968",
        "BH" to "973", "JO" to "962", "IL" to "972", "LB" to "961", "IQ" to "964",
        "IR" to "98", "AF" to "93", "EG" to "20", "MA" to "212", "DZ" to "213",
        "TN" to "216", "LY" to "218", "SD" to "249", "ZA" to "27", "NG" to "234",
        "KE" to "254", "GH" to "233", "TZ" to "255", "ET" to "251", "UG" to "256",
        "RW" to "250", "ZM" to "260", "ZW" to "263", "BW" to "267", "NA" to "264",
        "MU" to "230", "SN" to "221", "CI" to "225", "CM" to "237",
        // Caucasus, Central Asia, Eastern & Mediterranean Europe, Americas & Pacific
        "UZ" to "998", "KZ" to "7", "GE" to "995", "AM" to "374", "AZ" to "994",
        "BY" to "375", "MD" to "373", "AL" to "355", "MK" to "389", "BA" to "387",
        "ME" to "382", "CY" to "357", "MT" to "356", "HN" to "504", "SV" to "503",
        "NI" to "505", "CU" to "53", "FJ" to "679", "PG" to "675", "LA" to "856",
        "BN" to "673", "MV" to "960", "BT" to "975", "MN" to "976",
    )

    private val EMERGENCY_NUMBERS: Set<String> = setOf(
        "911", "112", "999", "000", "100", "101", "102", "108", "110", "118", "119", "122", "9911",
    )

    private val INVISIBLE_AND_SEPARATOR_CHARS: Set<Char> = setOf(
        ' ', '\t', '\r', '\n', '-', '(', ')', '.', '/',
        '\u00A0', '\uFEFF', '\u061C',
        '\u200B', '\u200C', '\u200D', '\u200E', '\u200F',
        '\u202A', '\u202B', '\u202C', '\u202D', '\u202E',
        '\u2066', '\u2067', '\u2068', '\u2069',
    )

    private val SORTED_CALLING_CODES: List<String> =
        COUNTRY_CALLING_CODES.values.distinct().sortedByDescending { it.length }

    fun callingCodeForCountry(countryIso: String?): String? {
        val code = countryIso?.trim()?.uppercase(Locale.ROOT) ?: return null
        return COUNTRY_CALLING_CODES[code]
    }

    /**
     * Splits an E.164 digit string (with or without leading `+`) into `(countryCode, nationalNumber)`.
     */
    fun splitCountryCode(e164Digits: String): Pair<String, String>? {
        val cleaned = e164Digits.trim().removePrefix("+")
        if (cleaned.isEmpty() || !cleaned.all { it in '0'..'9' }) return null
        for (cc in SORTED_CALLING_CODES) {
            if (cleaned.startsWith(cc) && cleaned.length > cc.length) {
                val national = cleaned.substring(cc.length)
                if (national.isNotEmpty()) {
                    return cc to national
                }
            }
        }
        return null
    }

    /**
     * Produces a canonical normalized key for local database lookup across formatting variants.
     */
    fun normalizeLookupKey(raw: String?, defaultCountryIso: String = "US"): String {
        val sanitized = sanitizeIncomingHandle(raw)
        if (sanitized.isEmpty()) return ""
        if (sanitized.startsWith("+")) {
            val digits = sanitized.drop(1)
            return if (digits.isNotEmpty() && digits.all { it in '0'..'9' }) "+$digits" else sanitized
        }
        val countryCode = callingCodeForCountry(defaultCountryIso)
        if (countryCode != null && sanitized.all { it in '0'..'9' }) {
            val isTenDigitIndianMobile = countryCode == "91" &&
                sanitized.length == 10 &&
                sanitized[0] in '6'..'9'
            return when {
                sanitized.startsWith("00") && sanitized.length >= 9 -> "+${sanitized.drop(2)}"
                isTenDigitIndianMobile -> "+91$sanitized"
                sanitized.startsWith("0") && sanitized.length >= 7 -> "+$countryCode${sanitized.drop(1)}"
                sanitized.startsWith(countryCode) && sanitized.length >= countryCode.length + 7 -> "+$sanitized"
                sanitized.length >= 7 -> "+$countryCode$sanitized"
                else -> sanitized
            }
        }
        return sanitized
    }

    fun numbersMatch(first: String?, second: String?, defaultCountryIso: String = "US"): Boolean {
        val s1 = sanitizeIncomingHandle(first)
        val s2 = sanitizeIncomingHandle(second)
        if (s1.isEmpty() || s2.isEmpty()) return false
        if (s1 == s2) return true
        if (s1.startsWith("+") && s2.startsWith("+")) {
            val split1 = splitCountryCode(s1) ?: return false
            val split2 = splitCountryCode(s2) ?: return false
            return split1.first == split2.first &&
                split1.second.trimStart('0') == split2.second.trimStart('0')
        }
        val key1 = normalizeLookupKey(s1, defaultCountryIso)
        val key2 = normalizeLookupKey(s2, defaultCountryIso)
        if (key1.isNotEmpty() && key1 == key2) return true
        val c1 = expandMatchCandidates(s1, defaultCountryIso, patternStartsWithPlus = false).toSet()
        val c2 = expandMatchCandidates(s2, defaultCountryIso, patternStartsWithPlus = false)
        return c2.any { it in c1 }
    }

    /**
     * Strips URI schemes, safely decodes common percent-encoded phone characters (`%2B`, `%23`, `%2A`),
     * drops `@domain` and post-dial suffixes (`;`, `,`), removes invisible Unicode directional marks
     * and formatting separators, and preserves a leading `+` plus `0-9`, `*`, `#`.
     */
    fun sanitizeIncomingHandle(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var working = raw.trim()

        // Strip URI scheme if present (tel:, sip:, sips:, voicemail:)
        val lower = working.lowercase(Locale.ROOT)
        working = when {
            lower.startsWith("tel:") -> working.substring(4)
            lower.startsWith("sips:") -> working.substring(5)
            lower.startsWith("sip:") -> working.substring(4)
            lower.startsWith("voicemail:") -> working.substring(10)
            else -> working
        }

        // Decode common percent-encoded sequences safely without failing on malformed '%'
        working = safeDecodePercentTokens(working)

        // Strip SIP domain and post-dial DTMF/subaddress extensions
        val atIdx = working.indexOf('@')
        if (atIdx >= 0) working = working.substring(0, atIdx)
        val semiIdx = working.indexOf(';')
        if (semiIdx >= 0) working = working.substring(0, semiIdx)
        val commaIdx = working.indexOf(',')
        if (commaIdx >= 0) working = working.substring(0, commaIdx)

        val sb = StringBuilder(working.length)
        for (ch in working) {
            if (ch in INVISIBLE_AND_SEPARATOR_CHARS) continue
            when {
                ch == '+' && sb.isEmpty() -> sb.append(ch)
                ch in '0'..'9' || ch == '*' || ch == '#' -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun safeDecodePercentTokens(input: String): String {
        if ('%' !in input) return input
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%' && i + 2 < input.length) {
                val hex = input.substring(i + 1, i + 3).uppercase(Locale.ROOT)
                val decoded = when (hex) {
                    "2B" -> '+'
                    "23" -> '#'
                    "2A" -> '*'
                    "20" -> ' '
                    else -> null
                }
                if (decoded != null) {
                    sb.append(decoded)
                    i += 3
                    continue
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    /**
     * Produces normalized candidate strings for matching against a rule.
     *
     * When [patternStartsWithPlus] is `true`, only `+`-prefixed candidates are produced.
     * When [patternStartsWithPlus] is `false`, candidates never start with `+`.
     */
    fun expandMatchCandidates(
        raw: String?,
        defaultCountryIso: String = "US",
        patternStartsWithPlus: Boolean,
    ): List<String> {
        val sanitized = sanitizeIncomingHandle(raw)
        if (sanitized.isEmpty()) return emptyList()

        val countryCode = callingCodeForCountry(defaultCountryIso)
        val out = LinkedHashSet<String>()

        if (patternStartsWithPlus) {
            if (sanitized.startsWith("+")) {
                // Keep exact explicit international prefix without rewriting country codes.
                out.add(sanitized)
            } else if (sanitized.startsWith("00") && sanitized.length >= 9 && sanitized.all { it in '0'..'9' }) {
                out.add("+${sanitized.drop(2)}")
            } else if (countryCode != null && sanitized.all { it in '0'..'9' }) {
                val isTenDigitIndianMobile = countryCode == "91" &&
                    sanitized.length == 10 &&
                    sanitized[0] in '6'..'9'
                if (isTenDigitIndianMobile) {
                    out.add("+91$sanitized")
                } else if (sanitized.startsWith(countryCode) && sanitized.length >= countryCode.length + 7) {
                    out.add("+$sanitized")
                } else if (sanitized.startsWith("0") && sanitized.length >= 7) {
                    out.add("+$countryCode${sanitized.drop(1)}")
                } else if (sanitized.length >= 7) {
                    out.add("+$countryCode$sanitized")
                }
            }
        } else {
            val normalizedIntl = when {
                sanitized.startsWith("+") -> sanitized
                sanitized.startsWith("00") && sanitized.length >= 9 && sanitized.all { it in '0'..'9' } -> {
                    out.add(sanitized)
                    "+${sanitized.drop(2)}"
                }
                else -> null
            }
            if (normalizedIntl != null) {
                val digits = normalizedIntl.drop(1)
                // A rule written without "+" is a domestic pattern (e.g. India's "140*" telemarketing
                // series). Only numbers from the home country may match it; otherwise "+1 404..."
                // (Atlanta) or "+1 408..." (San Jose) would be blocked by "140*". Foreign numbers
                // are matched only by "+"-prefixed rules.
                val isHomeCountry = countryCode == null || digits.startsWith(countryCode)
                if (digits.isNotEmpty() && isHomeCountry) {
                    out.add(digits)
                    if (countryCode != null && digits.startsWith(countryCode)) {
                        val national = digits.removePrefix(countryCode)
                        if (national.length >= 6) {
                            out.add(national)
                            out.add("0$national")
                        }
                    }
                    splitCountryCode(normalizedIntl)?.let { (_, rawNational) ->
                        val national = rawNational.trimStart('0').ifEmpty { rawNational }
                        if (national.length >= 6) {
                            out.add(national)
                            out.add("0$national")
                            if (rawNational != national) {
                                out.add(rawNational)
                            }
                        }
                    }
                }
            } else {
                out.add(sanitized)
                if (countryCode != null && sanitized.all { it in '0'..'9' }) {
                    val isTenDigitIndianMobile = countryCode == "91" &&
                        sanitized.length == 10 &&
                        sanitized[0] in '6'..'9'
                    if (!isTenDigitIndianMobile && sanitized.startsWith(countryCode) && sanitized.length >= countryCode.length + 7) {
                        out.add(sanitized.removePrefix(countryCode))
                    } else if (sanitized.startsWith("0") && sanitized.length >= 7) {
                        out.add(sanitized.drop(1))
                    }
                }
            }
        }
        return out.toList()
    }

    fun isEmergencyNumber(raw: String?): Boolean {
        val sanitized = sanitizeIncomingHandle(raw)
        if (sanitized.isEmpty()) return false
        val withoutPlus = sanitized.removePrefix("+")
        return sanitized in EMERGENCY_NUMBERS || withoutPlus in EMERGENCY_NUMBERS
    }

    /**
     * Strips formatting for exact-number storage/comparison while keeping `+` if present.
     */
    fun normalizeForExactComparison(raw: String?): String = sanitizeIncomingHandle(raw)
}
