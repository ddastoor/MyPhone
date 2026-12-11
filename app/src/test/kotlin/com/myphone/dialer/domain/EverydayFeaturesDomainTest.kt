package com.myphone.dialer.domain

import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallSuggestionEngine
import com.myphone.dialer.domain.calllog.RecentsQueryParser
import com.myphone.dialer.domain.calllog.RecentsTidy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** Pure logic behind the v1.34 everyday features (no Android needed). */
class EverydayFeaturesDomainTest {

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")

    // Thursday 2026-12-10, 15:00 IST
    private val now = LocalDateTime.of(2026, 12, 10, 15, 0).atZone(zone).toInstant().toEpochMilli()

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun call(
        id: Long,
        number: String,
        type: CallDirectionType,
        time: Long,
        duration: Long = 0L,
        name: String? = null,
        known: Boolean = false,
    ) = CallLogEntry(
        id = id,
        number = number,
        cachedName = name,
        type = type,
        timestampMillis = time,
        durationSeconds = duration,
        isKnownContact = known,
    )

    @Test
    fun `plain-language Recents queries become filters`() {
        val missedYesterday = RecentsQueryParser.parse("missed yesterday", now, zone, Locale.UK)!!
        assertEquals(setOf(CallDirectionType.MISSED), missedYesterday.types)
        assertEquals(at(2026, 12, 9, 0), missedYesterday.fromMillis)
        assertEquals(at(2026, 12, 10, 0), missedYesterday.toMillis)
        assertEquals("Missed · Yesterday", missedYesterday.summary)

        val withRahul = RecentsQueryParser.parse("calls with Rahul last week", now, zone, Locale.UK)!!
        assertEquals("rahul", withRahul.person)
        assertEquals(at(2026, 11, 30, 0), withRahul.fromMillis) // Monday of last week (UK weeks start Monday)
        assertEquals(at(2026, 12, 7, 0), withRahul.toMillis)

        val long = RecentsQueryParser.parse("long calls this month", now, zone, Locale.UK)!!
        assertEquals(600L, long.minDurationSeconds)
        assertEquals(at(2026, 12, 1, 0), long.fromMillis)

        val over5 = RecentsQueryParser.parse("calls more than 5 minutes today", now, zone, Locale.UK)!!
        assertEquals(300L, over5.minDurationSeconds)
        assertEquals(at(2026, 12, 10, 0), over5.fromMillis)
        assertNull(over5.person)

        val morning = RecentsQueryParser.parse("outgoing this morning", now, zone, Locale.UK)
        assertNotNull(morning)

        assertNull("A bare name is a normal search", RecentsQueryParser.parse("Rahul", now, zone, Locale.UK))
        assertNull(RecentsQueryParser.parse("98765", now, zone, Locale.UK))
    }

    @Test
    fun `query filters match type, time, person and duration`() {
        val entries = listOf(
            call(1, "+919800000001", CallDirectionType.MISSED, at(2026, 12, 9, 10), name = "Rahul Mehta"),
            call(2, "+919800000002", CallDirectionType.MISSED, at(2026, 12, 9, 11), name = "Asha"),
            call(3, "+919800000001", CallDirectionType.INCOMING, at(2026, 12, 9, 12), 900L, name = "Rahul Mehta"),
            call(4, "+919800000001", CallDirectionType.MISSED, at(2026, 12, 8, 12), name = "Rahul Mehta"),
        )
        val q = RecentsQueryParser.parse("missed from rahul yesterday", now, zone, Locale.UK)!!
        assertEquals(listOf(1L), RecentsQueryParser.filter(q, entries).map { it.id })
        val long = RecentsQueryParser.parse("long calls", now, zone, Locale.UK)!!
        assertEquals(listOf(3L), RecentsQueryParser.filter(long, entries).map { it.id })
    }

    @Test
    fun `suggestions favour people you call around this time on similar days`() {
        val entries = buildList {
            // Mom: called most weekday afternoons around 15:00 for the last 4 weeks
            for (week in 0 until 4) {
                for (dayOffset in 1..4) {
                    add(call(100L + week * 10 + dayOffset, "+919811111111", CallDirectionType.OUTGOING,
                        at(2026, 12, 10, 15, 10) - (week * 7L + dayOffset) * 86_400_000L, 120L, name = "Mom"))
                }
            }
            // Office: called at 09:00 every day (wrong time of day)
            for (d in 1..20) add(call(300L + d, "+912240000000", CallDirectionType.OUTGOING,
                at(2026, 12, 10, 9) - d * 86_400_000L, 60L, name = "Office"))
            // Missed calls never count
            for (d in 1..10) add(call(400L + d, "+919822222222", CallDirectionType.MISSED,
                at(2026, 12, 10, 15) - d * 86_400_000L))
        }
        val suggestions = CallSuggestionEngine.suggest(entries, now, zone, "IN")
        assertEquals("Mom", suggestions.first().displayName)
        assertTrue(suggestions.none { it.displayName == "Office" })
        assertTrue(suggestions.none { it.number == "+919822222222" })

        val justCalledMom = entries + call(999, "+919811111111", CallDirectionType.OUTGOING, now - 5 * 60_000L, 60L, "Mom")
        assertTrue(
            "Someone you just called isn't suggested again",
            CallSuggestionEngine.suggest(justCalledMom, now, zone, "IN").none { it.displayName == "Mom" },
        )
    }

    @Test
    fun `auto-tidy hides old one-off numbers but keeps saved, noted, frequent and recent ones`() {
        val old = now - 5 * 86_400_000L
        val entries = listOf(
            call(1, "+919700000001", CallDirectionType.INCOMING, old, 20L), // delivery rider: hidden
            call(2, "+919700000002", CallDirectionType.MISSED, now - 3_600_000L), // recent: kept
            call(3, "+919700000003", CallDirectionType.INCOMING, old, known = true, name = "Saved"), // saved
            call(4, "+919700000004", CallDirectionType.INCOMING, old).copy(note = "Plumber"), // noted
            call(5, "+919700000005", CallDirectionType.OUTGOING, old), // frequent: 3 calls
            call(6, "+919700000005", CallDirectionType.OUTGOING, old - 1000),
            call(7, "+919700000005", CallDirectionType.OUTGOING, old - 2000),
            call(8, "+919700000008", CallDirectionType.BLOCKED, old), // blocked stays in Blocked
            call(9, "+919700000009", CallDirectionType.INCOMING, old), // kept by the caller (e.g. starred)
        )
        val result = RecentsTidy.apply(entries, now, defaultCountryIso = "IN") { it.number == "+919700000009" }
        assertEquals(1, result.hiddenCount)
        assertTrue(result.visible.none { it.id == 1L })
        assertEquals(entries.size - 1, result.visible.size)
    }
}
