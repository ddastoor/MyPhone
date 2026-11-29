package com.myphone.dialer.domain.calllog

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class CallDirectionType {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED,
    BLOCKED,
    VOICEMAIL,
}

enum class RecentsFilter {
    ALL,
    MISSED,
    CONTACTS,
    BLOCKED,
}

enum class DayBucket {
    TODAY,
    YESTERDAY,
    OLDER,
}

data class CallLogEntry(
    val id: Long,
    val number: String,
    val cachedName: String? = null,
    val type: CallDirectionType,
    val timestampMillis: Long,
    val durationSeconds: Long = 0L,
    val numberLabel: String? = null,
    val geocodedLocation: String? = null,
    val photoUri: String? = null,
    val isKnownContact: Boolean = false,
    val blockReasonLabel: String? = null,
    val isLocalOnly: Boolean = false,
    val simLabel: String? = null,
    val note: String? = null,
)

data class GroupedCallLogItem(
    val primaryEntry: CallLogEntry,
    val entries: List<CallLogEntry>,
    val count: Int,
    val dayBucket: DayBucket,
) {
    val key: String
        get() = "${primaryEntry.id}_${primaryEntry.timestampMillis}_${entries.size}"
}

/**
 * Collapses consecutive calls with the same normalized number & day bucket, and assigns
 * Today / Yesterday / Older section buckets just like Google Phone.
 */
object CallLogGrouper {

    fun filterEntries(entries: List<CallLogEntry>, filter: RecentsFilter): List<CallLogEntry> {
        return when (filter) {
            RecentsFilter.ALL -> entries
            RecentsFilter.MISSED -> entries.filter { it.type == CallDirectionType.MISSED }
            RecentsFilter.CONTACTS -> entries.filter { it.isKnownContact || !it.cachedName.isNullOrBlank() }
            RecentsFilter.BLOCKED -> entries.filter { it.type == CallDirectionType.BLOCKED }
        }
    }

    fun group(
        entries: List<CallLogEntry>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<GroupedCallLogItem> {
        if (entries.isEmpty()) return emptyList()
        val sorted = entries.sortedByDescending { it.timestampMillis }
        val result = mutableListOf<GroupedCallLogItem>()

        var currentGroup = mutableListOf<CallLogEntry>()
        var currentKey: String? = null
        var currentBucket: DayBucket? = null

        for (entry in sorted) {
            val bucket = dayBucketFor(entry.timestampMillis, today, zoneId)
            val normNumber = normalizedGroupingKey(entry)
            val canMerge = currentGroup.isNotEmpty() &&
                currentBucket == bucket &&
                currentKey == normNumber &&
                currentGroup.first().type == entry.type

            if (canMerge) {
                currentGroup.add(entry)
            } else {
                if (currentGroup.isNotEmpty() && currentBucket != null) {
                    result.add(
                        GroupedCallLogItem(
                            primaryEntry = currentGroup.first(),
                            entries = currentGroup.toList(),
                            count = currentGroup.size,
                            dayBucket = currentBucket,
                        )
                    )
                }
                currentGroup = mutableListOf(entry)
                currentKey = normNumber
                currentBucket = bucket
            }
        }

        if (currentGroup.isNotEmpty() && currentBucket != null) {
            result.add(
                GroupedCallLogItem(
                    primaryEntry = currentGroup.first(),
                    entries = currentGroup.toList(),
                    count = currentGroup.size,
                    dayBucket = currentBucket,
                )
            )
        }

        return result
    }

    fun dayBucketFor(
        timestampMillis: Long,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): DayBucket {
        val date = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()
        return when {
            !date.isBefore(today) -> DayBucket.TODAY
            date == today.minusDays(1) -> DayBucket.YESTERDAY
            else -> DayBucket.OLDER
        }
    }

    private fun normalizedGroupingKey(entry: CallLogEntry): String {
        val norm = PhoneNumberNormalizer.sanitizeIncomingHandle(entry.number)
        if (norm.isEmpty()) return "unknown_${entry.id}"
        return norm.removePrefix("+")
    }
}
