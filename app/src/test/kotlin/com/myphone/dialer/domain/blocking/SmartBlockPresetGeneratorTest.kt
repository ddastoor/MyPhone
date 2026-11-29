package com.myphone.dialer.domain.blocking

import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartBlockPresetGeneratorTest {

    @Test
    fun `PhoneNumberNormalizer splits international country codes and matches India and global variants`() {
        assertEquals("91" to "9876543210", PhoneNumberNormalizer.splitCountryCode("+919876543210"))
        assertEquals("1" to "8005550199", PhoneNumberNormalizer.splitCountryCode("+18005550199"))
        assertEquals("44" to "2079460123", PhoneNumberNormalizer.splitCountryCode("+442079460123"))
        assertEquals("971" to "501234567", PhoneNumberNormalizer.splitCountryCode("+971501234567"))
        assertEquals("65" to "91234567", PhoneNumberNormalizer.splitCountryCode("+6591234567"))
        assertNull(PhoneNumberNormalizer.splitCountryCode(""))

        assertEquals("+919876543210", PhoneNumberNormalizer.normalizeLookupKey("09876543210", "IN"))
        assertEquals("+919876543210", PhoneNumberNormalizer.normalizeLookupKey("98765 43210", "IN"))
        assertTrue(PhoneNumberNormalizer.numbersMatch("+91 98765 43210", "09876543210", "IN"))
        assertTrue(PhoneNumberNormalizer.numbersMatch("tel:+919876543210", "9876543210", "IN"))
        assertTrue(PhoneNumberNormalizer.numbersMatch("(415) 555-0101", "+14155550101", "US"))
        assertFalse(PhoneNumberNormalizer.numbersMatch("+919876543210", "+919876543211", "IN"))
    }

    @Test
    fun `generatePresets derives exact, last-4 wildcard, and series prefix for India mobile, STD, and telemarketers`() {
        // India +91 mobile
        val indiaMobile = SmartBlockPresetGenerator.generatePresets("+91 98765 43210", defaultCountryIso = "IN")
        assertEquals(
            mapOf(
                SmartPresetKind.EXACT to "+919876543210",
                SmartPresetKind.LAST_4_WILDCARD to "+91987654????",
                SmartPresetKind.SERIES_PREFIX to "+9198765*",
            ),
            indiaMobile.associate { it.kind to it.pattern },
        )
        assertAllPresetsValidAndMatching(indiaMobile, "+91 98765 43210", "IN")

        // India 0-trunk Mumbai STD
        val mumbaiStd = SmartBlockPresetGenerator.generatePresets("022-2654-3210", defaultCountryIso = "IN")
        assertEquals(
            mapOf(
                SmartPresetKind.EXACT to "02226543210",
                SmartPresetKind.LAST_4_WILDCARD to "0222654????",
                SmartPresetKind.SERIES_PREFIX to "022265*",
            ),
            mumbaiStd.associate { it.kind to it.pattern },
        )
        assertAllPresetsValidAndMatching(mumbaiStd, "022-2654-3210", "IN")

        // India 140* telemarketer (+91 and bare)
        val india140Intl = SmartBlockPresetGenerator.generatePresets("+91 140 912 3456", defaultCountryIso = "IN")
        assertEquals("+91140*", india140Intl.first { it.kind == SmartPresetKind.SERIES_PREFIX }.pattern)
        assertAllPresetsValidAndMatching(india140Intl, "+91 140 912 3456", "IN")

        val india140Bare = SmartBlockPresetGenerator.generatePresets("1409123456", defaultCountryIso = "IN")
        assertEquals("140*", india140Bare.first { it.kind == SmartPresetKind.SERIES_PREFIX }.pattern)
        assertAllPresetsValidAndMatching(india140Bare, "1409123456", "IN")

        // India 1600* banking/service header (+91 and bare)
        val india1600Intl = SmartBlockPresetGenerator.generatePresets("+91 1600 123 456", defaultCountryIso = "IN")
        assertEquals("+911600*", india1600Intl.first { it.kind == SmartPresetKind.SERIES_PREFIX }.pattern)
        assertAllPresetsValidAndMatching(india1600Intl, "+91 1600 123 456", "IN")

        val india1600Bare = SmartBlockPresetGenerator.generatePresets("1600123456", defaultCountryIso = "IN")
        assertEquals("1600*", india1600Bare.first { it.kind == SmartPresetKind.SERIES_PREFIX }.pattern)
        assertAllPresetsValidAndMatching(india1600Bare, "1600123456", "IN")
    }

    @Test
    fun `generatePresets supports international E164 numbers and handles short or empty inputs`() {
        val us = SmartBlockPresetGenerator.generatePresets("+1 (800) 555-0199", defaultCountryIso = "US")
        assertEquals(
            mapOf(
                SmartPresetKind.EXACT to "+18005550199",
                SmartPresetKind.LAST_4_WILDCARD to "+1800555????",
                SmartPresetKind.SERIES_PREFIX to "+180055*",
            ),
            us.associate { it.kind to it.pattern },
        )
        assertAllPresetsValidAndMatching(us, "+1 (800) 555-0199", "US")

        val uk = SmartBlockPresetGenerator.generatePresets("+44 20 7946 0123", defaultCountryIso = "GB")
        assertEquals(
            mapOf(
                SmartPresetKind.EXACT to "+442079460123",
                SmartPresetKind.LAST_4_WILDCARD to "+44207946????",
                SmartPresetKind.SERIES_PREFIX to "+4420794*",
            ),
            uk.associate { it.kind to it.pattern },
        )
        assertAllPresetsValidAndMatching(uk, "+44 20 7946 0123", "GB")

        val sg = SmartBlockPresetGenerator.generatePresets("+65 9123 4567", defaultCountryIso = "SG")
        assertEquals("+659123*", sg.first { it.kind == SmartPresetKind.SERIES_PREFIX }.pattern)
        assertAllPresetsValidAndMatching(sg, "+65 9123 4567", "SG")

        assertTrue(SmartBlockPresetGenerator.generatePresets("").isEmpty())
        assertTrue(SmartBlockPresetGenerator.generatePresets(null).isEmpty())

        val shortNum = SmartBlockPresetGenerator.generatePresets("100")
        assertEquals(listOf(SmartPresetKind.EXACT), shortNum.map { it.kind })
    }

    @Test
    fun `evaluateImpact counts non-blocked recent calls, saved contacts warning names, and rejects invalid patterns`() {
        val logs = listOf(
            CallLogEntry(id = 1L, number = "+911409123456", type = CallDirectionType.INCOMING, timestampMillis = 1000L),
            CallLogEntry(id = 2L, number = "+911409129999", type = CallDirectionType.MISSED, timestampMillis = 2000L),
            CallLogEntry(id = 3L, number = "+911409120000", type = CallDirectionType.BLOCKED, timestampMillis = 3000L),
            CallLogEntry(id = 4L, number = "+919820012345", type = CallDirectionType.OUTGOING, timestampMillis = 4000L),
        )
        val contacts = listOf(
            PhoneContact(
                id = -1L,
                displayName = "Bank Helpline",
                phones = listOf(ContactPhone("+911409128888")),
            ),
            PhoneContact(
                id = -2L,
                displayName = "Mom",
                phones = listOf(ContactPhone("+919820012345")),
            ),
        )

        val broadImpact = SmartBlockPresetGenerator.evaluateImpact(
            pattern = "+91140*",
            callLogs = logs,
            contacts = contacts,
            defaultCountryIso = "IN",
        )
        assertTrue(broadImpact.validation is PatternValidationResult.Valid)
        assertEquals(2, broadImpact.matchingCallCount) // excludes BLOCKED entry id=3
        assertEquals(1, broadImpact.matchingContactCount)
        assertEquals(listOf("Bank Helpline"), broadImpact.matchingContactNames)

        val safeImpact = SmartBlockPresetGenerator.evaluateImpact(
            pattern = "+911409123456",
            callLogs = logs,
            contacts = contacts,
            defaultCountryIso = "IN",
        )
        assertEquals(1, safeImpact.matchingCallCount)
        assertEquals(0, safeImpact.matchingContactCount)
        assertTrue(safeImpact.matchingContactNames.isEmpty())

        val invalidImpact = SmartBlockPresetGenerator.evaluateImpact(
            pattern = "[0-9]+",
            callLogs = logs,
            contacts = contacts,
            defaultCountryIso = "IN",
        )
        assertTrue(invalidImpact.validation is PatternValidationResult.Invalid)
        assertEquals(0, invalidImpact.matchingCallCount)
        assertEquals(0, invalidImpact.matchingContactCount)
    }

    private fun assertAllPresetsValidAndMatching(
        presets: List<SmartBlockPreset>,
        rawNumber: String,
        countryIso: String,
    ) {
        assertTrue("Expected presets for $rawNumber", presets.isNotEmpty())
        presets.forEach { preset ->
            val validation = WildcardPhoneMatcher.validateAndNormalizePattern(preset.pattern)
            assertTrue(
                "Preset ${preset.pattern} should validate cleanly, got $validation",
                validation is PatternValidationResult.Valid,
            )
            assertTrue(
                "Preset ${preset.pattern} must match $rawNumber",
                WildcardPhoneMatcher.matchesPhoneNumber(preset.pattern, rawNumber, countryIso),
            )
        }
    }
}
