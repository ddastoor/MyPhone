package com.myphone.dialer.domain

import com.myphone.dialer.domain.telecom.CountryTimeZoneResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Regression: older Android time-zone data doesn't know newer zone names (Europe/Kyiv). One unknown
 * name used to throw while the country table loaded, crashing the dialpad and contact details on
 * Android 11 (found by the emulator run).
 */
class CountryTimeZoneSafetyTest {

    @Test
    fun `an unknown zone name falls back to the next one, or the country is skipped`() {
        assertEquals("Europe/Kiev", CountryTimeZoneResolver.country("380", "UA", "Ukraine", "Mars/Olympus", "Europe/Kiev")?.zoneId?.id)
        assertNull(CountryTimeZoneResolver.country("999", "XX", "Nowhere", "Mars/Olympus"))
    }

    @Test
    fun `Ukraine still resolves`() {
        assertNotNull(CountryTimeZoneResolver.evaluateForNumber("+380441234567", defaultCountryIso = "IN"))
    }
}
