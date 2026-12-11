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

    /**
     * A zone that this phone's time-zone data may not know (older Android lacks newer names such as
     * Europe/Kyiv) must not take the whole table down: try each name, and skip the country if none
     * is known.
     */
    internal fun country(callingCode: String, iso: String, name: String, vararg zoneIds: String): CountryTimeZoneInfo? =
        zoneIds.firstNotNullOfOrNull { id -> runCatching { ZoneId.of(id) }.getOrNull() }
            ?.let { CountryTimeZoneInfo(callingCode, iso, name, it) }

    private val SUPPORTED_COUNTRIES: List<CountryTimeZoneInfo> = listOfNotNull(
        country("1", "US", "United States", "America/New_York"),
        country("7", "RU", "Russia", "Europe/Moscow"),
        country("20", "EG", "Egypt", "Africa/Cairo"),
        country("27", "ZA", "South Africa", "Africa/Johannesburg"),
        country("30", "GR", "Greece", "Europe/Athens"),
        country("31", "NL", "Netherlands", "Europe/Amsterdam"),
        country("32", "BE", "Belgium", "Europe/Brussels"),
        country("33", "FR", "France", "Europe/Paris"),
        country("34", "ES", "Spain", "Europe/Madrid"),
        country("36", "HU", "Hungary", "Europe/Budapest"),
        country("39", "IT", "Italy", "Europe/Rome"),
        country("40", "RO", "Romania", "Europe/Bucharest"),
        country("41", "CH", "Switzerland", "Europe/Zurich"),
        country("43", "AT", "Austria", "Europe/Vienna"),
        country("44", "GB", "United Kingdom", "Europe/London"),
        country("45", "DK", "Denmark", "Europe/Copenhagen"),
        country("46", "SE", "Sweden", "Europe/Stockholm"),
        country("47", "NO", "Norway", "Europe/Oslo"),
        country("48", "PL", "Poland", "Europe/Warsaw"),
        country("49", "DE", "Germany", "Europe/Berlin"),
        country("52", "MX", "Mexico", "America/Mexico_City"),
        country("54", "AR", "Argentina", "America/Argentina/Buenos_Aires"),
        country("55", "BR", "Brazil", "America/Sao_Paulo"),
        country("56", "CL", "Chile", "America/Santiago"),
        country("57", "CO", "Colombia", "America/Bogota"),
        country("60", "MY", "Malaysia", "Asia/Kuala_Lumpur"),
        country("61", "AU", "Australia", "Australia/Sydney"),
        country("62", "ID", "Indonesia", "Asia/Jakarta"),
        country("63", "PH", "Philippines", "Asia/Manila"),
        country("64", "NZ", "New Zealand", "Pacific/Auckland"),
        country("65", "SG", "Singapore", "Asia/Singapore"),
        country("66", "TH", "Thailand", "Asia/Bangkok"),
        country("81", "JP", "Japan", "Asia/Tokyo"),
        country("82", "KR", "South Korea", "Asia/Seoul"),
        country("84", "VN", "Vietnam", "Asia/Ho_Chi_Minh"),
        country("86", "CN", "China", "Asia/Shanghai"),
        country("90", "TR", "Turkey", "Europe/Istanbul"),
        country("91", "IN", "India", "Asia/Kolkata"),
        country("92", "PK", "Pakistan", "Asia/Karachi"),
        country("94", "LK", "Sri Lanka", "Asia/Colombo"),
        country("234", "NG", "Nigeria", "Africa/Lagos"),
        country("254", "KE", "Kenya", "Africa/Nairobi"),
        country("351", "PT", "Portugal", "Europe/Lisbon"),
        country("353", "IE", "Ireland", "Europe/Dublin"),
        country("358", "FI", "Finland", "Europe/Helsinki"),
        country("380", "UA", "Ukraine", "Europe/Kyiv", "Europe/Kiev"),
        country("420", "CZ", "Czechia", "Europe/Prague"),
        country("852", "HK", "Hong Kong", "Asia/Hong_Kong"),
        country("880", "BD", "Bangladesh", "Asia/Dhaka"),
        country("886", "TW", "Taiwan", "Asia/Taipei"),
        country("965", "KW", "Kuwait", "Asia/Kuwait"),
        country("966", "SA", "Saudi Arabia", "Asia/Riyadh"),
        country("971", "AE", "UAE", "Asia/Dubai"),
        country("972", "IL", "Israel", "Asia/Jerusalem"),
        country("974", "QA", "Qatar", "Asia/Qatar"),
        country("977", "NP", "Nepal", "Asia/Kathmandu"),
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
