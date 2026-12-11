package com.myphone.dialer.domain.blocking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WildcardPhoneMatcherTest {

    // 1. Exact matching & full-string anchoring
    @Test
    fun `exact match succeeds and non-matching prefix or suffix fails`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+18005551234", "+18005551234"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("8005551234", "+18005551234", "US"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("800555123", "+18005551234", "US"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("180055512349", "+18005551234", "US"))
    }

    // 2. Leading, trailing, middle, and multiple '*' wildcards
    @Test
    fun `leading star matches zero chars and arbitrary prefix`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("*0000", "0000"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("*0000", "+18005550000"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("*0000", "5550000"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("*0000", "5550001"))
    }

    @Test
    fun `trailing star matches zero or more digits`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+1800*", "+1800"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+1800*", "+18005551234"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+1800*", "18005551234", "US"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+1800*", "8005551234", "US"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("+1800*", "+18885551234"))
    }

    @Test
    fun `middle and multiple stars match across segments`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+1800*99", "+180099"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+1800*99", "+18005550199"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("+1800*99", "+18005550198"))

        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("*800*555*", "+18005551234"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("*800*555*", "800555"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("*800*555*", "+18885551234"))
    }

    @Test
    fun `consecutive stars collapse during normalization`() {
        val result = WildcardPhoneMatcher.validateAndNormalizePattern("1800***99")
        assertTrue(result is PatternValidationResult.Valid)
        val valid = result as PatternValidationResult.Valid
        assertEquals("1800*99", valid.normalizedPattern)
        assertEquals(RuleKind.WILDCARD, valid.kind)
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("1800***99", "180055599"))
    }

    // 3. Single and multiple '?' wildcards + strict length bounds
    @Test
    fun `question mark matches exactly one digit and enforces length`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("555123?", "5551230"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("555123?", "5551239"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("555123?", "555123"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("555123?", "55512345"))
    }

    @Test
    fun `four question marks match 4-digit shortcodes and never match plus123`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("????", "1234"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("????", "9876"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("????", "+123"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("????", "123"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("????", "12345"))
    }

    @Test
    fun `mixed star and question mark patterns work accurately`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+9198????????", "+919876543210"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("+9198????????", "+91987654321"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("+9198????????", "+9198765432100"))

        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("0?0*", "02079460123"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("0?0*", "0079460123"))
    }

    // 4. Regex escaping & validation edge cases
    @Test
    fun `plus sign is escaped literally and not treated as regex quantifier`() {
        val regexStr = WildcardPhoneMatcher.toAnchoredRegexString("+1800*")
        assertEquals("\\A\\+1800.*\\z", regexStr)
        assertTrue(WildcardPhoneMatcher.matchesLiteralCandidate("+1800*", "+18005551234"))
        // If '+' were unescaped in regex, "111800" might be mishandled; here it must NOT match '+1800*'
        assertFalse(WildcardPhoneMatcher.matchesLiteralCandidate("+1800*", "111800555"))
    }

    @Test
    fun `validation rejects empty, separator-only, mid-string plus, letters, and raw regex chars`() {
        val invalidInputs = listOf(
            "",
            "   ",
            "--- ( ) .",
            "1800+555",
            "1800[0-9]*",
            "^1800$",
            "1800\\d+",
            "1800|1888",
            "1800{3}",
            "1800SPAM",
            "+",
        )
        for (bad in invalidInputs) {
            val res = WildcardPhoneMatcher.validateAndNormalizePattern(bad)
            assertTrue("Expected invalid for '$bad'", res is PatternValidationResult.Invalid)
        }
    }

    @Test
    fun `validation accepts formatted wildcard patterns and emits broad warnings`() {
        val formatted = WildcardPhoneMatcher.validateAndNormalizePattern("+1 (800) 555-????")
        assertTrue(formatted is PatternValidationResult.Valid)
        val validFormatted = formatted as PatternValidationResult.Valid
        assertEquals("+1800555????", validFormatted.normalizedPattern)
        assertEquals(RuleKind.WILDCARD, validFormatted.kind)
        assertFalse(validFormatted.isBroadPattern)

        for (broad in listOf("*", "+*", "?*", "??*")) {
            val res = WildcardPhoneMatcher.validateAndNormalizePattern(broad) as PatternValidationResult.Valid
            assertTrue("Expected broad warning for '$broad'", res.isBroadPattern)
        }
    }

    // 5. Telecom URI, post-dial, formatting, and Unicode bidi edge cases
    @Test
    fun `sanitizes tel uri, percent encoding, sip uri, post-dial, and invisible unicode marks`() {
        assertEquals("+18005551234", PhoneNumberNormalizer.sanitizeIncomingHandle("tel:+18005551234"))
        assertEquals("+18005551234", PhoneNumberNormalizer.sanitizeIncomingHandle("tel:%2B18005551234"))
        assertEquals("*#06#", PhoneNumberNormalizer.sanitizeIncomingHandle("tel:%2A%2306%23"))
        assertEquals("18005551234", PhoneNumberNormalizer.sanitizeIncomingHandle("sip:18005551234@ims.carrier.org"))
        assertEquals("+18005551234", PhoneNumberNormalizer.sanitizeIncomingHandle("+18005551234;postd=99"))
        assertEquals("18005551234", PhoneNumberNormalizer.sanitizeIncomingHandle("18005551234,123"))
        assertEquals(
            "+18005551234",
            PhoneNumberNormalizer.sanitizeIncomingHandle("\u202A+1\u00A0(800)\u200B 555-1234\u202C\uFEFF"),
        )
        // Malformed percent should not crash
        assertEquals("1800555", PhoneNumberNormalizer.sanitizeIncomingHandle("1800%ZZ555"))
    }

    @Test
    fun `matches formatted incoming telecom URIs against wildcard rules`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+1800*", "tel:%2B1-800-555-0199"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("1800*", "sip:18005550199@ims.org"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+1800555????", "+1 (800) 555-0199;postd=22"))
        assertTrue(
            WildcardPhoneMatcher.matchesPhoneNumber(
                "+1800*",
                "\u202A+1\u00A0(800)\u200E 555-1234\u202C",
            )
        )
    }

    // 6. International E.164 vs national number matching
    @Test
    fun `international and national candidates match appropriately without cross-country bleed`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("98765*", "+919876543210", "IN"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("098765*", "+919876543210", "IN"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+9198765*", "09876543210", "IN"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+9198765*", "9876543210", "IN"))

        // Explicit +1800* must NOT match +4418005551234
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("+1800*", "+4418005551234", "US"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("+1800*", "+4418005551234", "GB"))
    }

    // 7. Adversarial ReDoS & matcher equivalence
    @Test
    fun `adversarial multi-star pattern evaluates in linear time`() {
        val adversarialPattern = "*1*1*1*1*1*1*1*1*1*1*2"
        val longNonMatching = "1".repeat(200)
        // Warm up first and time the best of several runs: a cold JVM, GC or coverage agent on a busy
        // CI machine must not fail this. Backtracking blow-up would take seconds, far above the bound.
        repeat(20) { WildcardPhoneMatcher.matchesLiteralCandidate(adversarialPattern, longNonMatching) }
        val bestMillis = (1..5).minOf {
            val startNanos = System.nanoTime()
            val matched = WildcardPhoneMatcher.matchesLiteralCandidate(adversarialPattern, longNonMatching)
            assertFalse(matched)
            (System.nanoTime() - startNanos) / 1_000_000.0
        }
        assertTrue("Expected < 200ms, best run took $bestMillis ms", bestMillis < 200.0)
    }

    @Test
    fun `glob matcher agrees with anchored regex compiler across diverse test vectors`() {
        val patterns = listOf(
            "+1800*",
            "*0000",
            "555????",
            "*800*555*",
            "+9198????????",
            "1234",
            "0?0*",
        )
        val candidates = listOf(
            "+18005550000",
            "+1800",
            "0000",
            "5551234",
            "555123",
            "8009955511",
            "+919876543210",
            "1234",
            "02079460123",
            "+123",
        )
        for (pat in patterns) {
            val regex = WildcardPhoneMatcher.toAnchoredRegex(pat)
            for (cand in candidates) {
                val globResult = WildcardPhoneMatcher.matchesLiteralCandidate(pat, cand)
                val regexResult = regex.matches(cand)
                assertEquals("Mismatch for pattern '$pat' vs '$cand'", regexResult, globResult)
            }
        }
    }

    @Test
    fun `null, empty, and whitespace incoming numbers never match even star wildcard`() {
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("*", null))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("*", ""))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("*", "   "))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("+*", "---"))
    }

    @Test
    fun `multiple plus signs rejected and leading trailing whitespace trimmed`() {
        assertTrue(WildcardPhoneMatcher.validateAndNormalizePattern("++1800*") is PatternValidationResult.Invalid)
        assertTrue(WildcardPhoneMatcher.validateAndNormalizePattern("+1+800*") is PatternValidationResult.Invalid)
        val trimmed = WildcardPhoneMatcher.validateAndNormalizePattern("  +1 800 *  ") as PatternValidationResult.Valid
        assertEquals("+1800*", trimmed.normalizedPattern)
    }

    @Test
    fun `three-digit country codes like AE 971 and E164 15-digit max numbers match accurately`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("50???????", "+971501234567", "AE"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+97150*", "0501234567", "AE"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+12345678901234?", "+123456789012345"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("+12345678901234?", "+12345678901234"))
    }

    @Test
    fun `shortcodes and exact question-mark counts behave predictably`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("???", "411"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("???", "611"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("???", "41"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("???", "4111"))
    }

    @Test
    fun `global non-US country calling codes expand accurately`() {
        // Germany (+49), Japan (+81), Brazil (+55), South Africa (+27)
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+4930*", "0301234567", "DE"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("030*", "+49301234567", "DE"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+813*", "0312345678", "JP"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+5511*", "11987654321", "BR"))
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("+2782*", "0821234567", "ZA"))
    }
}
