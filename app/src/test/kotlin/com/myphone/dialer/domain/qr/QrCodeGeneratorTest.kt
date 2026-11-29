package com.myphone.dialer.domain.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeGeneratorTest {

    @Test
    fun `buildVCard30 formats valid VCARD 3_0 payload and escapes reserved characters`() {
        val vcard = QrCodeGenerator.buildVCard30(
            displayName = "Aarav, Patel; Jr.",
            phones = listOf(
                "+91 98765 43210" to "Mobile",
                "022-26543210" to "Work",
            ),
            email = "aarav@example.in",
            notes = "Line1\nLine2;Important",
        )

        assertTrue(vcard.startsWith("BEGIN:VCARD\nVERSION:3.0\n"))
        assertTrue(vcard.contains("FN:Aarav\\, Patel\\; Jr.\n"))
        assertTrue(vcard.contains("N:Aarav\\, Patel\\; Jr.;;;;\n"))
        assertTrue(vcard.contains("TEL;TYPE=MOBILE:+91 98765 43210\n"))
        assertTrue(vcard.contains("TEL;TYPE=WORK:022-26543210\n"))
        assertTrue(vcard.contains("EMAIL:aarav@example.in\n"))
        assertTrue(vcard.contains("NOTE:Line1\\nLine2\\;Important\n"))
        assertTrue(vcard.endsWith("END:VCARD"))
    }

    @Test
    fun `encode produces ISO 18004 QR matrix with valid version size, finder patterns, timing patterns, and dark module`() {
        val smallVCard = QrCodeGenerator.buildVCard30(
            displayName = "Priya Sharma",
            phones = listOf("+919876543210" to "Mobile"),
        )
        val matrix = QrCodeGenerator.encode(smallVCard)

        assertTrue(matrix.size >= 21)
        assertEquals(0, (matrix.size - 17) % 4)
        assertEquals(matrix.size * matrix.size, matrix.modules.size)
        val version = (matrix.size - 17) / 4
        assertTrue("Expected version in 1..15, got $version", version in 1..15)

        assertFinderPattern(matrix, 0, 0)
        assertFinderPattern(matrix, matrix.size - 7, 0)
        assertFinderPattern(matrix, 0, matrix.size - 7)

        // Timing patterns along row 6 and col 6
        for (i in 8 until (matrix.size - 8)) {
            val expectedDark = (i % 2) == 0
            assertEquals("Horizontal timing ($i, 6)", expectedDark, matrix.get(i, 6))
            assertEquals("Vertical timing (6, $i)", expectedDark, matrix.get(6, i))
        }

        // Fixed dark module at (8, 4*version + 9) == (8, size - 8)
        assertTrue(matrix.get(8, matrix.size - 8))

        // Deterministic for same payload, distinct for different payload
        assertEquals(matrix, QrCodeGenerator.encode(smallVCard))
        val otherVCard = QrCodeGenerator.buildVCard30(
            displayName = "Rohan Verma",
            phones = listOf("+919123456789" to "Mobile"),
        )
        assertNotEquals(matrix, QrCodeGenerator.encode(otherVCard))

        // Larger payload scales cleanly to Version >= 7 (size >= 45)
        val largeVCard = QrCodeGenerator.buildVCard30(
            displayName = "Enterprise Operations Desk Mumbai",
            phones = listOf(
                "+919876543210" to "Mobile",
                "+912226543210" to "Work",
                "+14155550199" to "Other",
            ),
            email = "operations.mumbai.team@example-enterprise.co.in",
            notes = "Extension 402; Press 1 then 0# for duty engineer; Backup SIM Jio.",
        )
        val largeMatrix = QrCodeGenerator.encode(largeVCard)
        val largeVersion = (largeMatrix.size - 17) / 4
        assertTrue("Expected version >= 7 for large vCard, got $largeVersion", largeVersion >= 7)
        assertFinderPattern(largeMatrix, 0, 0)
        assertFinderPattern(largeMatrix, largeMatrix.size - 7, 0)
        assertFinderPattern(largeMatrix, 0, largeMatrix.size - 7)
    }

    private fun assertFinderPattern(matrix: QrMatrix, startX: Int, startY: Int) {
        for (dy in 0 until 7) {
            for (dx in 0 until 7) {
                val isOuterBorder = dx == 0 || dx == 6 || dy == 0 || dy == 6
                val isInnerCenter = dx in 2..4 && dy in 2..4
                val expectedDark = isOuterBorder || isInnerCenter
                assertEquals(
                    "Finder mismatch at (${startX + dx}, ${startY + dy})",
                    expectedDark,
                    matrix.get(startX + dx, startY + dy),
                )
            }
        }
        // Check adjacent separator modules are light (false) when within bounds
        for (i in -1..7) {
            listOf(
                startX + i to startY - 1,
                startX + i to startY + 7,
                startX - 1 to startY + i,
                startX + 7 to startY + i,
            ).forEach { (sx, sy) ->
                if (sx in 0 until matrix.size && sy in 0 until matrix.size) {
                    assertFalse("Separator ($sx, $sy) must be light", matrix.get(sx, sy))
                }
            }
        }
    }
}
