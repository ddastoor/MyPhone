package com.myphone.dialer.domain.telecom

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CountryTimeZoneInfo(
    val callingCode: String,
    val countryIso: String,
    val countryLabel: String,
    val zoneId: ZoneId,
)

data class TimeZoneGuardStatus(
    val countryIso: String,
    val countryLabel: String,
    val destinationZoneId: ZoneId,
    val destinationLocalTimeLabel: String,
    val destinationHour: Int,
    val isOffHours: Boolean,
    val isForeignZone: Boolean,
    val nextNineAmLocalHour: Int,
    val nextNineAmLocalMinute: Int,
    val nextNineAmLocalTimeLabel: String,
    val nextNineAmMillis: Long = 0L,
)

/**
 * Pure offline international dialing prefix to ZoneId resolver, off-hours detector
 * (< 08:00 or >= 22:00 at destination), and DST-safe next 09:00 local alarm converter.
 */
object CountryTimeZoneResolver {

    private val TIME_FORMATTER = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    private val SUPPORTED_COUNTRIES: List<CountryTimeZoneInfo> = listOf(
        CountryTimeZoneInfo("1", "US", "United States", ZoneId.of("America/New_York")),
        CountryTimeZoneInfo("7", "RU", "Russia", ZoneId.of("Europe/Moscow")),
        CountryTimeZoneInfo("20", "EG", "Egypt", ZoneId.of("Africa/Cairo")),
        CountryTimeZoneInfo("27", "ZA", "South Africa", ZoneId.of("Africa/Johannesburg")),
        CountryTimeZoneInfo("30", "GR", "Greece", ZoneId.of("Europe/Athens")),
        CountryTimeZoneInfo("31", "NL", "Netherlands", ZoneId.of("Europe/Amsterdam")),
        CountryTimeZoneInfo("32", "BE", "Belgium", ZoneId.of("Europe/Brussels")),
        CountryTimeZoneInfo("33", "FR", "France", ZoneId.of("Europe/Paris")),
        CountryTimeZoneInfo("34", "ES", "Spain", ZoneId.of("Europe/Madrid")),
        CountryTimeZoneInfo("36", "HU", "Hungary", ZoneId.of("Europe/Budapest")),
        CountryTimeZoneInfo("39", "IT", "Italy", ZoneId.of("Europe/Rome")),
        CountryTimeZoneInfo("40", "RO", "Romania", ZoneId.of("Europe/Bucharest")),
        CountryTimeZoneInfo("41", "CH", "Switzerland", ZoneId.of("Europe/Zurich")),
        CountryTimeZoneInfo("43", "AT", "Austria", ZoneId.of("Europe/Vienna")),
        CountryTimeZoneInfo("44", "GB", "United Kingdom", ZoneId.of("Europe/London")),
        CountryTimeZoneInfo("45", "DK", "Denmark", ZoneId.of("Europe/Copenhagen")),
        CountryTimeZoneInfo("46", "SE", "Sweden", ZoneId.of("Europe/Stockholm")),
        CountryTimeZoneInfo("47", "NO", "Norway", ZoneId.of("Europe/Oslo")),
        CountryTimeZoneInfo("48", "PL", "Poland", ZoneId.of("Europe/Warsaw")),
        CountryTimeZoneInfo("49", "DE", "Germany", ZoneId.of("Europe/Berlin")),
        CountryTimeZoneInfo("52", "MX", "Mexico", ZoneId.of("America/Mexico_City")),
        CountryTimeZoneInfo("54", "AR", "Argentina", ZoneId.of("America/Argentina/Buenos_Aires")),
        CountryTimeZoneInfo("55", "BR", "Brazil", ZoneId.of("America/Sao_Paulo")),
        CountryTimeZoneInfo("56", "CL", "Chile", ZoneId.of("America/Santiago")),
        CountryTimeZoneInfo("57", "CO", "Colombia", ZoneId.of("America/Bogota")),
        CountryTimeZoneInfo("60", "MY", "Malaysia", ZoneId.of("Asia/Kuala_Lumpur")),
        CountryTimeZoneInfo("61", "AU", "Australia", ZoneId.of("Australia/Sydney")),
        CountryTimeZoneInfo("62", "ID", "Indonesia", ZoneId.of("Asia/Jakarta")),
        CountryTimeZoneInfo("63", "PH", "Philippines", ZoneId.of("Asia/Manila")),
        CountryTimeZoneInfo("64", "NZ", "New Zealand", ZoneId.of("Pacific/Auckland")),
        CountryTimeZoneInfo("65", "SG", "Singapore", ZoneId.of("Asia/Singapore")),
        CountryTimeZoneInfo("66", "TH", "Thailand", ZoneId.of("Asia/Bangkok")),
        CountryTimeZoneInfo("81", "JP", "Japan", ZoneId.of("Asia/Tokyo")),
        CountryTimeZoneInfo("82", "KR", "South Korea", ZoneId.of("Asia/Seoul")),
        CountryTimeZoneInfo("84", "VN", "Vietnam", ZoneId.of("Asia/Ho_Chi_Minh")),
        CountryTimeZoneInfo("86", "CN", "China", ZoneId.of("Asia/Shanghai")),
        CountryTimeZoneInfo("90", "TR", "Turkey", ZoneId.of("Europe/Istanbul")),
        CountryTimeZoneInfo("91", "IN", "India", ZoneId.of("Asia/Kolkata")),
        CountryTimeZoneInfo("92", "PK", "Pakistan", ZoneId.of("Asia/Karachi")),
        CountryTimeZoneInfo("94", "LK", "Sri Lanka", ZoneId.of("Asia/Colombo")),
        CountryTimeZoneInfo("234", "NG", "Nigeria", ZoneId.of("Africa/Lagos")),
        CountryTimeZoneInfo("254", "KE", "Kenya", ZoneId.of("Africa/Nairobi")),
        CountryTimeZoneInfo("351", "PT", "Portugal", ZoneId.of("Europe/Lisbon")),
        CountryTimeZoneInfo("353", "IE", "Ireland", ZoneId.of("Europe/Dublin")),
        CountryTimeZoneInfo("358", "FI", "Finland", ZoneId.of("Europe/Helsinki")),
        CountryTimeZoneInfo("380", "UA", "Ukraine", ZoneId.of("Europe/Kyiv")),
        CountryTimeZoneInfo("420", "CZ", "Czechia", ZoneId.of("Europe/Prague")),
        CountryTimeZoneInfo("852", "HK", "Hong Kong", ZoneId.of("Asia/Hong_Kong")),
        CountryTimeZoneInfo("880", "BD", "Bangladesh", ZoneId.of("Asia/Dhaka")),
        CountryTimeZoneInfo("886", "TW", "Taiwan", ZoneId.of("Asia/Taipei")),
        CountryTimeZoneInfo("965", "KW", "Kuwait", ZoneId.of("Asia/Kuwait")),
        CountryTimeZoneInfo("966", "SA", "Saudi Arabia", ZoneId.of("Asia/Riyadh")),
        CountryTimeZoneInfo("971", "AE", "UAE", ZoneId.of("Asia/Dubai")),
        CountryTimeZoneInfo("972", "IL", "Israel", ZoneId.of("Asia/Jerusalem")),
        CountryTimeZoneInfo("974", "QA", "Qatar", ZoneId.of("Asia/Qatar")),
        CountryTimeZoneInfo("977", "NP", "Nepal", ZoneId.of("Asia/Kathmandu")),
    )

    private val COUNTRIES_BY_PREFIX_LENGTH: List<CountryTimeZoneInfo> =
        SUPPORTED_COUNTRIES.sortedByDescending { it.callingCode.length }

    fun allSupportedCountries(): List<CountryTimeZoneInfo> = SUPPORTED_COUNTRIES

    private fun extractInternationalDigits(rawNumber: String?): String? {
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        val digits = when {
            sanitized.startsWith("+") -> sanitized.drop(1)
            sanitized.startsWith("00") && sanitized.length >= 6 -> sanitized.drop(2)
            else -> return null
        }
        return if (digits.length >= 4 && digits.all { it in '0'..'9' }) digits else null
    }

    fun resolveCountryForNumber(rawNumber: String?): CountryTimeZoneInfo? {
        val digits = extractInternationalDigits(rawNumber) ?: return null

        for (info in COUNTRIES_BY_PREFIX_LENGTH) {
            if (digits.startsWith(info.callingCode)) {
                val nationalLength = digits.length - info.callingCode.length
                if (nationalLength >= 2) {
                    return info
                }
            }
        }
        return null
    }

    fun isForeignNumber(rawNumber: String?, defaultCountryIso: String = "US"): Boolean {
        val destInfo = resolveCountryForNumber(rawNumber) ?: return false
        val normalizedDefaultIso = defaultCountryIso.trim().uppercase(Locale.ROOT)
        val defaultCallingCode = PhoneNumberNormalizer.callingCodeForCountry(normalizedDefaultIso)
        if (destInfo.countryIso.equals(normalizedDefaultIso, ignoreCase = true)) return false
        if (defaultCallingCode != null && destInfo.callingCode == defaultCallingCode) return false
        return true
    }

    fun computeNextNineAmMillis(
        destinationZoneId: ZoneId,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        val destNow = Instant.ofEpochMilli(nowMillis).atZone(destinationZoneId)
        val nineAm = LocalTime.of(9, 0)
        val targetDate = if (destNow.toLocalTime().isBefore(nineAm)) {
            destNow.toLocalDate()
        } else {
            destNow.toLocalDate().plusDays(1)
        }
        return ZonedDateTime.of(targetDate, nineAm, destinationZoneId).toInstant().toEpochMilli()
    }

    fun computeNextNineAmLocalHourMinute(
        destinationZoneId: ZoneId,
        userZoneId: ZoneId = ZoneId.systemDefault(),
        nowMillis: Long = System.currentTimeMillis(),
    ): Pair<Int, Int> {
        val nextMillis = computeNextNineAmMillis(destinationZoneId, nowMillis)
        val userTarget = Instant.ofEpochMilli(nextMillis).atZone(userZoneId)
        return userTarget.hour to userTarget.minute
    }

    fun evaluateForNumber(
        rawNumber: String?,
        defaultCountryIso: String = "US",
        nowMillis: Long = System.currentTimeMillis(),
        userZoneId: ZoneId = ZoneId.systemDefault(),
    ): TimeZoneGuardStatus? {
        val digits = extractInternationalDigits(rawNumber) ?: return null

        val destInfo = resolveCountryForNumber("+$digits") ?: return null
        val nationalDigits = digits.length - destInfo.callingCode.length
        if (nationalDigits < 2) return null

        val normalizedDefaultIso = defaultCountryIso.trim().uppercase(Locale.ROOT)
        val defaultCallingCode = PhoneNumberNormalizer.callingCodeForCountry(normalizedDefaultIso)
        val isForeign = !destInfo.countryIso.equals(normalizedDefaultIso, ignoreCase = true) &&
            (defaultCallingCode == null || destInfo.callingCode != defaultCallingCode)
        if (!isForeign) return null

        val destNow = Instant.ofEpochMilli(nowMillis).atZone(destInfo.zoneId)
        val destHour = destNow.hour
        val isOffHours = destHour < 8 || destHour >= 22
        val nextNineAmMillis = computeNextNineAmMillis(
            destinationZoneId = destInfo.zoneId,
            nowMillis = nowMillis,
        )
        val userTarget = Instant.ofEpochMilli(nextNineAmMillis).atZone(userZoneId)
        val localHour = userTarget.hour
        val localMinute = userTarget.minute
        val localNineAmLabel = LocalTime.of(localHour, localMinute).format(TIME_FORMATTER)

        return TimeZoneGuardStatus(
            countryIso = destInfo.countryIso,
            countryLabel = destInfo.countryLabel,
            destinationZoneId = destInfo.zoneId,
            destinationLocalTimeLabel = destNow.format(TIME_FORMATTER),
            destinationHour = destHour,
            isOffHours = isOffHours,
            isForeignZone = true,
            nextNineAmLocalHour = localHour,
            nextNineAmLocalMinute = localMinute,
            nextNineAmLocalTimeLabel = localNineAmLabel,
            nextNineAmMillis = nextNineAmMillis,
        )
    }
}
