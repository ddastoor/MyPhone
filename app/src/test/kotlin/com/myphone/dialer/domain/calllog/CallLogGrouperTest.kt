package com.myphone.dialer.domain.calllog

import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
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
    fun `a new call does not renumber the rows already on screen`() {
        // Two separate missed-call rows from Ravi today (another caller in between).
        val before = listOf(
            CallLogEntry(10L, "+919820011223", "Ravi", CallDirectionType.MISSED, millis(today, 11, 0)),
            CallLogEntry(11L, "+14155550199", "Alex", CallDirectionType.OUTGOING, millis(today, 10, 0)),
            CallLogEntry(12L, "+919820011223", "Ravi", CallDirectionType.MISSED, millis(today, 9, 0)),
        )
        val keysBefore = CallLogGrouper.group(before, today = today, zoneId = zone).associate { it.primaryEntry.id to it.key }

        // Alex calls, then Ravi misses again: a new Ravi row on top.
        val after = listOf(
            CallLogEntry(14L, "+919820011223", "Ravi", CallDirectionType.MISSED, millis(today, 12, 30)),
            CallLogEntry(13L, "+14155550199", "Alex", CallDirectionType.INCOMING, millis(today, 12, 0)),
        ) + before
        val keysAfter = CallLogGrouper.group(after, today = today, zoneId = zone).associate { it.primaryEntry.id to it.key }

        assertEquals(keysBefore[10L], keysAfter[10L])
        assertEquals(keysBefore[12L], keysAfter[12L])
        assertEquals(keysBefore[11L], keysAfter[11L])
        assertEquals(5, keysAfter.values.toSet().size)
    }

    @Test
    fun `the oldest call leaving a full history does not renumber Mom's other older rows`() {
        val older = today.minusDays(10)
        // Mom's outgoing calls on three older days, other calls in between so each is its own row.
        val window = listOf(
            CallLogEntry(30L, "+919811100000", "Mom", CallDirectionType.OUTGOING, millis(older, 18, 0)),
            CallLogEntry(29L, "+14155550199", "Alex", CallDirectionType.INCOMING, millis(older.minusDays(1), 12, 0)),
            CallLogEntry(28L, "+919811100000", "Mom", CallDirectionType.OUTGOING, millis(older.minusDays(1), 9, 0)),
            CallLogEntry(27L, "+14155550199", "Alex", CallDirectionType.INCOMING, millis(older.minusDays(2), 12, 0)),
            CallLogEntry(26L, "+919811100000", "Mom", CallDirectionType.OUTGOING, millis(older.minusDays(2), 9, 0)),
        )
        val before = CallLogGrouper.group(window, today = today, zoneId = zone).associate { it.primaryEntry.id to it.key }
        // A new call arrives and the capped history drops its oldest call (Mom, 12 days ago).
        val after = CallLogGrouper.group(
            listOf(CallLogEntry(31L, "+14155550199", "Alex", CallDirectionType.INCOMING, millis(today, 9, 0))) + window.dropLast(1),
            today = today,
            zoneId = zone,
        ).associate { it.primaryEntry.id to it.key }

        assertEquals(before[30L], after[30L])
        assertEquals(before[28L], after[28L])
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

    @Test
    fun `filterEntries separates SPAM and NON_SPAM and hides blocked and spam from ALL when enabled`() {
        val entries = listOf(
            CallLogEntry(1L, "+919876543210", "Priya", CallDirectionType.INCOMING, 100L, isKnownContact = true),
            CallLogEntry(2L, "+14155550199", null, CallDirectionType.OUTGOING, 200L, spamVerdict = SpamVerdict.VERIFIED_SAFE),
            CallLogEntry(
                id = 3L,
                number = "+911409123456",
                cachedName = null,
                type = CallDirectionType.MISSED,
                timestampMillis = 300L,
                spamVerdict = SpamVerdict.SUSPECTED_SPAM,
                spamCategory = SpamCategory.TELEMARKETER,
            ),
            CallLogEntry(
                id = 4L,
                number = "+15557777777",
                cachedName = null,
                type = CallDirectionType.INCOMING,
                timestampMillis = 400L,
                spamVerdict = SpamVerdict.HIGH_CONFIDENCE_SPAM,
                spamCategory = SpamCategory.ROBOCALL,
            ),
            CallLogEntry(
                id = 5L,
                number = "+14155550999",
                cachedName = null,
                type = CallDirectionType.REJECTED,
                timestampMillis = 500L,
                spamVerdict = SpamVerdict.USER_REPORTED_SPAM,
                spamCategory = SpamCategory.SCAM_FRAUD,
            ),
            CallLogEntry(
                id = 6L,
                number = "+18005559999",
                cachedName = null,
                type = CallDirectionType.BLOCKED,
                timestampMillis = 600L,
                blockReasonLabel = "Blocked suspected spam",
            ),
            CallLogEntry(
                id = 7L,
                number = "+14155550888",
                cachedName = null,
                type = CallDirectionType.BLOCKED,
                timestampMillis = 700L,
                blockReasonLabel = "Blocked number",
            ),
        )

        // SPAM includes suspected, high-confidence, user-reported, and spam-blocked entries
        val spamIds = CallLogGrouper.filterEntries(entries, RecentsFilter.SPAM).map { it.id }
        assertEquals(listOf(3L, 4L, 5L, 6L), spamIds)

        // NON_SPAM excludes all blocked and all spam entries while keeping normal + verified safe calls
        val nonSpamIds = CallLogGrouper.filterEntries(entries, RecentsFilter.NON_SPAM).map { it.id }
        assertEquals(listOf(1L, 2L), nonSpamIds)

        // ALL with hideBlockedAndSpamInAll = false (default) preserves all 7 entries
        assertEquals(
            listOf(1L, 2L, 3L, 4L, 5L, 6L, 7L),
            CallLogGrouper.filterEntries(entries, RecentsFilter.ALL, hideBlockedAndSpamInAll = false).map { it.id },
        )

        // ALL with hideBlockedAndSpamInAll = true hides both blocked and spam entries
        assertEquals(
            listOf(1L, 2L),
            CallLogGrouper.filterEntries(entries, RecentsFilter.ALL, hideBlockedAndSpamInAll = true).map { it.id },
        )
    }
}
