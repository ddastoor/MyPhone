package com.myphone.dialer.data

import android.content.ContentValues
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

data class StarredCallRecord(
    val id: Long,
    val callLogId: Long?,
    val normalizedNumber: String,
    val callTimestampMillis: Long,
    val createdAtMillis: Long,
)

class StarredCallsRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _starredCalls = MutableStateFlow<List<StarredCallRecord>>(emptyList())
    val starredCallsFlow: StateFlow<List<StarredCallRecord>> = _starredCalls.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _starredCalls.value = readAll()
    }

    fun readAll(): List<StarredCallRecord> {
        val db = dbHelper.readableDatabase
        val out = mutableListOf<StarredCallRecord>()
        db.rawQuery(
            """
            SELECT id, call_log_id, normalized_number, call_timestamp_millis, created_at_millis
            FROM ${AppDatabaseHelper.TABLE_STARRED_CALLS}
            ORDER BY created_at_millis DESC, id DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                out += StarredCallRecord(
                    id = cursor.getLong(0),
                    callLogId = if (cursor.isNull(1)) null else cursor.getLong(1),
                    normalizedNumber = cursor.getString(2),
                    callTimestampMillis = cursor.getLong(3),
                    createdAtMillis = cursor.getLong(4),
                )
            }
        }
        return out
    }

    fun toggleStar(
        entry: CallLogEntry,
        defaultCountryIso: String = "US",
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val normalized = normalizeKey(entry.number, defaultCountryIso)
        val existing = _starredCalls.value.firstOrNull { matchesEntry(it, entry, defaultCountryIso) }
        val db = dbHelper.writableDatabase
        return if (existing != null) {
            db.delete(AppDatabaseHelper.TABLE_STARRED_CALLS, "id = ?", arrayOf(existing.id.toString()))
            refresh()
            false
        } else {
            val cv = ContentValues().apply {
                if (entry.id > 0L) put("call_log_id", entry.id) else putNull("call_log_id")
                put("normalized_number", normalized)
                put("call_timestamp_millis", entry.timestampMillis)
                put("created_at_millis", nowMillis)
            }
            db.insert(AppDatabaseHelper.TABLE_STARRED_CALLS, null, cv)
            refresh()
            true
        }
    }

    fun upsertRecord(
        callLogId: Long?,
        normalizedNumber: String,
        callTimestampMillis: Long,
        createdAtMillis: Long = System.currentTimeMillis(),
    ) {
        val cleanNum = normalizedNumber.trim()
        if (cleanNum.isEmpty()) return
        val existing = _starredCalls.value.firstOrNull { rec ->
            (callLogId != null && rec.callLogId == callLogId) ||
                (rec.normalizedNumber == cleanNum && abs(rec.callTimestampMillis - callTimestampMillis) <= 2_000L)
        }
        if (existing != null) return
        val db = dbHelper.writableDatabase
        val cv = ContentValues().apply {
            if (callLogId != null && callLogId > 0L) put("call_log_id", callLogId) else putNull("call_log_id")
            put("normalized_number", cleanNum)
            put("call_timestamp_millis", callTimestampMillis)
            put("created_at_millis", createdAtMillis)
        }
        db.insert(AppDatabaseHelper.TABLE_STARRED_CALLS, null, cv)
        refresh()
    }

    fun clearAll() {
        dbHelper.writableDatabase.delete(AppDatabaseHelper.TABLE_STARRED_CALLS, null, null)
        refresh()
    }

    companion object {
        fun normalizeKey(rawNumber: String, defaultCountryIso: String = "US"): String {
            return PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
                .ifBlank { rawNumber.trim() }
        }

        fun matchesEntry(
            record: StarredCallRecord,
            entry: CallLogEntry,
            defaultCountryIso: String = "US",
        ): Boolean {
            if (record.callLogId != null && entry.id > 0L) {
                return record.callLogId == entry.id
            }
            val numMatch = PhoneNumberNormalizer.numbersMatch(
                record.normalizedNumber,
                entry.number,
                defaultCountryIso,
            )
            return numMatch && abs(record.callTimestampMillis - entry.timestampMillis) <= 2_000L
        }

        fun isAnyEntryStarred(
            starred: List<StarredCallRecord>,
            entries: List<CallLogEntry>,
            defaultCountryIso: String = "US",
        ): Boolean {
            if (starred.isEmpty() || entries.isEmpty()) return false
            return entries.any { entry ->
                starred.any { rec -> matchesEntry(rec, entry, defaultCountryIso) }
            }
        }
    }
}
