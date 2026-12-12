package com.myphone.dialer.domain.calllog

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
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
    SPAM,
    NON_SPAM,
    BLOCKED,
    STARRED,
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
    val spamVerdict: SpamVerdict = SpamVerdict.NONE,
    val spamCategory: SpamCategory = SpamCategory.NONE,
    val spamReason: String? = null,
    /** The call's real type when Recents files it under Blocked only because the number was blocked later. */
    val reclassifiedFromType: CallDirectionType? = null,
) {
    val isSpamEntry: Boolean
        get() = spamVerdict.isSpam ||
            (type == CallDirectionType.BLOCKED && blockReasonLabel?.contains("spam", ignoreCase = true) == true)

    /**
     * The type used for talk-time stats and billing. A call the user answered stays an answered call
     * there, even after the number is blocked and Recents shows it under Blocked.
     */
    val typeForStats: CallDirectionType
        get() = if (isAnsweredBeforeBlocking) CallDirectionType.INCOMING else type

    val isAnsweredBeforeBlocking: Boolean
        get() = type == CallDirectionType.BLOCKED &&
            reclassifiedFromType == CallDirectionType.INCOMING &&
            durationSeconds > 0L
}

data class GroupedCallLogItem(
    val primaryEntry: CallLogEntry,
    val entries: List<CallLogEntry>,
    val count: Int,
    val dayBucket: DayBucket,
    /**
     * Identity that survives a call-log refresh (set by [CallLogGrouper.group]): after a call, MyPhone's
     * own row is replaced by Android's row with a new id and timestamp, which must not close an open
     * row menu or jump the list.
     */
    val stableKey: String? = null,
) {
    val key: String
        get() = stableKey ?: "${primaryEntry.id}_${primaryEntry.timestampMillis}_${entries.size}"
}

/**
 * Collapses consecutive calls with the same normalized number & day bucket, and assigns
 * Today / Yesterday / Older section buckets just like Google Phone.
 */
object CallLogGrouper {

    fun filterEntries(
        entries: List<CallLogEntry>,
        filter: RecentsFilter,
        hideBlockedAndSpamInAll: Boolean = false,
        isStarred: (CallLogEntry) -> Boolean = { false },
    ): List<CallLogEntry> {
        return when (filter) {
            RecentsFilter.ALL -> if (hideBlockedAndSpamInAll) {
                entries.filterNot { it.type == CallDirectionType.BLOCKED || it.isSpamEntry }
            } else {
                entries
            }
            RecentsFilter.STARRED -> entries.filter(isStarred)
            RecentsFilter.MISSED -> entries.filter { it.type == CallDirectionType.MISSED }
            RecentsFilter.CONTACTS -> entries.filter {
                it.type != CallDirectionType.BLOCKED && (it.isKnownContact || !it.cachedName.isNullOrBlank())
            }
            RecentsFilter.SPAM -> entries.filter { it.isSpamEntry }
            RecentsFilter.NON_SPAM -> entries.filterNot { it.type == CallDirectionType.BLOCKED || it.isSpamEntry }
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
        val groupNumbers = mutableListOf<String>()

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
                    groupNumbers.add(currentKey.orEmpty())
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
            groupNumbers.add(currentKey.orEmpty())
        }

        // Rows from the same number, direction and date are numbered from the OLDEST, so a new call
        // (always the newest) never renumbers the rows already on screen and an open row menu keeps
        // acting on the call it was opened for. Keyed by date, not by Today/Yesterday/Older: keys
        // survive midnight, and when the oldest call leaves the (capped) history only rows from that
        // same oldest date can renumber.
        val ordinals = HashMap<String, Int>()
        for (i in result.indices.reversed()) {
            val item = result[i]
            val date = Instant.ofEpochMilli(item.entries.last().timestampMillis).atZone(zoneId).toLocalDate()
            val base = "${groupNumbers[i]}|${item.primaryEntry.type}|$date"
            val ordinal = ordinals[base] ?: 0
            ordinals[base] = ordinal + 1
            result[i] = item.copy(stableKey = "$base|$ordinal")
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
