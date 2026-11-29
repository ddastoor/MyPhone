package com.myphone.dialer.domain.calllog

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class CallLogGrouperTest {

    private val today = LocalDate.of(2026, 11, 29)
    private val zone = ZoneOffset.UTC

    private fun millis(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun `groups consecutive calls of same number, type, and day bucket`() {
        val entries = listOf(
            CallLogEntry(1L, "+18005551234", null, CallDirectionType.MISSED, millis(today, 11, 30)),
            CallLogEntry(2L, "18005551234", null, CallDirectionType.MISSED, millis(today, 11, 15)),
            CallLogEntry(3L, "+18005551234", null, CallDirectionType.OUTGOING, millis(today, 10, 0)),
            CallLogEntry(4L, "+18005551234", null, CallDirectionType.OUTGOING, millis(today.minusDays(1), 16, 0)),
            CallLogEntry(5L, "+14155550199", "Alex", CallDirectionType.BLOCKED, millis(today.minusDays(4), 9, 0), isKnownContact = true),
        )

        val grouped = CallLogGrouper.group(entries, today = today, zoneId = zone)
        assertEquals(4, grouped.size)
        assertEquals(2, grouped[0].count)
        assertEquals(DayBucket.TODAY, grouped[0].dayBucket)
        assertEquals(1, grouped[1].count)
        assertEquals(DayBucket.TODAY, grouped[1].dayBucket)
        assertEquals(DayBucket.YESTERDAY, grouped[2].dayBucket)
        assertEquals(DayBucket.OLDER, grouped[3].dayBucket)
    }

    @Test
    fun `filterEntries separates all, missed, contacts, and blocked`() {
        val entries = listOf(
            CallLogEntry(1L, "111", null, CallDirectionType.MISSED, 100L),
            CallLogEntry(2L, "222", "Sam", CallDirectionType.INCOMING, 200L, isKnownContact = true),
            CallLogEntry(3L, "333", null, CallDirectionType.BLOCKED, 300L),
        )

        assertEquals(3, CallLogGrouper.filterEntries(entries, RecentsFilter.ALL).size)
        assertEquals(1, CallLogGrouper.filterEntries(entries, RecentsFilter.MISSED).size)
        assertEquals(1, CallLogGrouper.filterEntries(entries, RecentsFilter.CONTACTS).size)
        assertEquals(1, CallLogGrouper.filterEntries(entries, RecentsFilter.BLOCKED).size)
    }
}
