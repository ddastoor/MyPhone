package com.myphone.dialer.domain.telecom

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

enum class NumberRiskLevel {
    NORMAL,
    INFO_TOLL_FREE,
    TELEMARKETER,
    HIGH_RISK_PREMIUM,
}

data class DialpadNumberInspection(
    val regionLabel: String,
    val localTimeLabel: String? = null,
    val badgeLabel: String? = null,
    val riskLevel: NumberRiskLevel = NumberRiskLevel.NORMAL,
    val warningReason: String? = null,
) {
    val requiresPremiumConfirmation: Boolean
        get() = riskLevel == NumberRiskLevel.HIGH_RISK_PREMIUM

    fun summaryText(): String = buildString {
        append(regionLabel)
        if (!localTimeLabel.isNullOrBlank()) {
            append(" • ")
            append(localTimeLabel)
        }
        if (!badgeLabel.isNullOrBlank() && !regionLabel.contains(badgeLabel, ignoreCase = true)) {
            append(" • ")
            append(badgeLabel)
        }
    }
}

/**
 * 100% offline prefix inspector for Dialpad, Recents, and InCallScreen:
 * - India STD landlines (020 Pune, 022 Mumbai, 080 Bengaluru, etc.)
 * - India toll-free (1800), shared-cost (1860), TRAI 140 telemarketer, 1600 banking/service headers
 * - 85+ international countries with live local time via CountryTimeZoneResolver
 * - High-risk international premium / Wangiri prefixes (+881/+882/+247/+674/+252/+375/+1-809/+1-900 etc.)
 */
object DialpadNumberInspector {

    private val INDIA_STD_CODES: List<Pair<String, String>> = listOf(
        // 2-digit metro STD codes
        "11" to "Delhi NCR, India",
        "22" to "Mumbai, India",
        "33" to "Kolkata, India",
        "44" to "Chennai, India",
        "20" to "Pune, Maharashtra",
        "40" to "Hyderabad, Telangana",
        "79" to "Ahmedabad, Gujarat",
        "80" to "Bengaluru, Karnataka",
        // 3-digit major city STD codes
        "120" to "Noida, NCR",
        "124" to "Gurugram, NCR",
        "141" to "Jaipur, Rajasthan",
        "161" to "Ludhiana, Punjab",
        "172" to "Chandigarh",
        "183" to "Amritsar, Punjab",
        "231" to "Kolhapur, Maharashtra",
        "253" to "Nashik, Maharashtra",
        "261" to "Surat, Gujarat",
        "265" to "Vadodara, Gujarat",
        "281" to "Rajkot, Gujarat",
        "361" to "Guwahati, Assam",
        "422" to "Coimbatore, Tamil Nadu",
        "452" to "Madurai, Tamil Nadu",
        "471" to "Thiruvananthapuram, Kerala",
        "484" to "Kochi, Kerala",
        "512" to "Kanpur, UP",
        "522" to "Lucknow, UP",
        "542" to "Varanasi, UP",
        "562" to "Agra, UP",
        "612" to "Patna, Bihar",
        "651" to "Ranchi, Jharkhand",
        "674" to "Bhubaneswar, Odisha",
        "712" to "Nagpur, Maharashtra",
        "731" to "Indore, MP",
        "755" to "Bhopal, MP",
        "821" to "Mysuru, Karnataka",
        "824" to "Mangaluru, Karnataka",
        "832" to "Goa, India",
        "891" to "Visakhapatnam, AP",
    ).sortedByDescending { it.first.length }

    private val PREMIUM_WANGIRI_PREFIXES: List<Pair<String, String>> = listOf(
        "881" to "Global Satellite (+881)",
        "882" to "International Satellite (+882)",
        "883" to "International Premium (+883)",
        "247" to "Ascension Island (+247)",
        "674" to "Nauru (+674)",
        "252" to "Somalia (+252)",
        "375" to "Belarus (+375)",
        "371" to "Latvia Premium (+371)",
        "224" to "Guinea (+224)",
        "232" to "Sierra Leone (+232)",
        "231" to "Liberia (+231)",
        "216" to "Tunisia (+216)",
        "1809" to "Dominican Rep. (+1-809)",
        "1829" to "Dominican Rep. (+1-829)",
        "1849" to "Dominican Rep. (+1-849)",
        "1876" to "Jamaica (+1-876)",
        "1900" to "US Premium Rate (+1-900)",
        "1473" to "Grenada (+1-473)",
        "1284" to "British Virgin Is. (+1-284)",
    ).sortedByDescending { it.first.length }

    fun inspect(
        rawNumber: String,
        defaultCountryIso: String = "IN",
        nowMillis: Long = System.currentTimeMillis(),
    ): DialpadNumberInspection? {
        val trimmed = rawNumber.trim()
        val base = trimmed.substringBefore(';').substringBefore(',')
        val digits = base.filter { it.isDigit() }
        if (digits.length < 4) return null
        if (PhoneNumberNormalizer.isEmergencyNumber(base)) return null

        val hasExplicitIntlPrefix = base.startsWith("+") || digits.startsWith("00")
        val intlDigits = when {
            base.startsWith("+") -> digits
            digits.startsWith("00") && digits.length >= 6 -> digits.drop(2)
            else -> null
        }

        // 1. Check high-risk international premium / Wangiri prefixes FIRST
        if (intlDigits != null) {
            for ((prefix, label) in PREMIUM_WANGIRI_PREFIXES) {
                if (intlDigits.startsWith(prefix)) {
                    return DialpadNumberInspection(
                        regionLabel = label,
                        badgeLabel = "Premium / Wangiri risk",
                        riskLevel = NumberRiskLevel.HIGH_RISK_PREMIUM,
                        warningReason = "High-rate international or Wangiri callback-scam prefix ($label). Confirm before calling.",
                    )
                }
            }
        }

        // 2. India toll-free, shared-cost, TRAI 140/1600, STD landline & mobile classification
        val isIndiaContext = if (intlDigits != null) {
            intlDigits.startsWith("91")
        } else {
            defaultCountryIso.equals("IN", ignoreCase = true)
        }

        if (isIndiaContext) {
            val national = when {
                intlDigits != null && intlDigits.startsWith("91") -> intlDigits.drop(2)
                digits.startsWith("0") && !digits.startsWith("00") -> digits.drop(1)
                else -> digits
            }
            if (national.startsWith("1800")) {
                return DialpadNumberInspection(
                    regionLabel = "India Toll-Free (1800)",
                    badgeLabel = "Toll-Free",
                    riskLevel = NumberRiskLevel.INFO_TOLL_FREE,
                )
            }
            if (national.startsWith("1860")) {
                return DialpadNumberInspection(
                    regionLabel = "India Shared-Cost (1860)",
                    badgeLabel = "Helpline",
                    riskLevel = NumberRiskLevel.INFO_TOLL_FREE,
                )
            }
            if (national.startsWith("140") && national.length >= 6) {
                return DialpadNumberInspection(
                    regionLabel = "India 140 Series",
                    badgeLabel = "Telemarketer",
                    riskLevel = NumberRiskLevel.TELEMARKETER,
                )
            }
            if (national.startsWith("1600") && national.length >= 6) {
                return DialpadNumberInspection(
                    regionLabel = "India 1600 Series",
                    badgeLabel = "Bank / Service Call",
                    riskLevel = NumberRiskLevel.INFO_TOLL_FREE,
                )
            }
            // Check India STD landline city codes (when dialed with leading 0 or +91 and not 6/7/8/9 10-digit mobile)
            val looksLikeLandline = (digits.startsWith("0") && !digits.startsWith("00")) ||
                (intlDigits != null && intlDigits.startsWith("91") && national.firstOrNull() !in listOf('6', '7', '8', '9'))
            if (looksLikeLandline && national.length >= 4) {
                for ((stdCode, cityLabel) in INDIA_STD_CODES) {
                    if (national.startsWith(stdCode)) {
                        return DialpadNumberInspection(
                            regionLabel = cityLabel,
                            badgeLabel = "Landline",
                            riskLevel = NumberRiskLevel.NORMAL,
                        )
                    }
                }
            }
            if (national.length == 10 && national.first() in listOf('6', '7', '8', '9')) {
                return DialpadNumberInspection(
                    regionLabel = "India Mobile (+91)",
                    riskLevel = NumberRiskLevel.NORMAL,
                )
            }
        } else if (digits.startsWith("1800") || digits.startsWith("800")) {
            return DialpadNumberInspection(
                regionLabel = "Toll-Free (800)",
                badgeLabel = "Toll-Free",
                riskLevel = NumberRiskLevel.INFO_TOLL_FREE,
            )
        }

        // 3. International countries with live local time via CountryTimeZoneResolver
        if (hasExplicitIntlPrefix && intlDigits != null) {
            val normalized = "+$intlDigits"
            val countryInfo = CountryTimeZoneResolver.resolveCountryForNumber(normalized)
            if (countryInfo != null) {
                val localTime = runCatchingLogged {
                    Instant.ofEpochMilli(nowMillis)
                        .atZone(countryInfo.zoneId)
                        .format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
                }.getOrNull()
                return DialpadNumberInspection(
                    regionLabel = countryInfo.countryLabel,
                    localTimeLabel = localTime?.let { "$it local" },
                    riskLevel = NumberRiskLevel.NORMAL,
                )
            }
        }

        return null
    }
}
