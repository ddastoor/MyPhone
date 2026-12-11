package com.myphone.dialer

import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * [CallLogGrouper.group] for UI tests that build calls "a few minutes ago": "today" is the day of the
 * newest call, so a run just after midnight still files them under Today.
 */
object TestCallLogGrouping {
    fun group(entries: List<CallLogEntry>, zoneId: ZoneId = ZoneId.systemDefault()): List<GroupedCallLogItem> {
        val today = entries.maxOfOrNull { it.timestampMillis }
            ?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
            ?: LocalDate.now(zoneId)
        return CallLogGrouper.group(entries, today = today, zoneId = zoneId)
    }
}
