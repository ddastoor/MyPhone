package com.myphone.dialer.data

import android.content.ContentValues
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.abs

data class CallNote(
    val id: Long,
    val callLogId: Long? = null,
    val phoneNumber: String,
    val noteText: String,
    val callTimestampMillis: Long,
    val updatedAtMillis: Long,
    val sessionKey: String? = null,
)

class CallNotesRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _notes = MutableStateFlow<List<CallNote>>(emptyList())
    val notesFlow: StateFlow<List<CallNote>> = _notes.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _notes.value = readAllFromDb()
    }

    fun getNotesSnapshot(): List<CallNote> = readAllFromDb()

    fun getNoteForInCallSession(sessionKey: String, rawNumber: String?): CallNote? {
        val all = getNotesSnapshot()
        all.firstOrNull { it.sessionKey == sessionKey }?.let { return it }
        if (rawNumber.isNullOrBlank()) return null
        return null
    }

    fun saveInCallNote(
        sessionKey: String,
        rawNumber: String,
        noteText: String,
        callTimestampMillis: Long = System.currentTimeMillis(),
    ): CallNote? {
        val cleanText = noteText.trim()
        val existing = getNotesSnapshot().firstOrNull { it.sessionKey == sessionKey }
        if (cleanText.isEmpty()) {
            if (existing != null) deleteNote(existing.id)
            return null
        }

        val cleanNumber = rawNumber.trim().ifEmpty { "Unknown" }
        val phoneKey = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber).ifEmpty { cleanNumber }
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase

        val values = ContentValues().apply {
            put("session_key", sessionKey)
            put("phone_key", phoneKey)
            put("display_number", cleanNumber)
            put("note_text", cleanText)
            put("updated_at_millis", now)
        }

        val savedId = if (existing != null) {
            db.update(
                AppDatabaseHelper.TABLE_CALL_NOTES,
                values,
                "id = ?",
                arrayOf(existing.id.toString()),
            )
            existing.id
        } else {
            values.put("call_timestamp_millis", callTimestampMillis)
            db.insert(AppDatabaseHelper.TABLE_CALL_NOTES, null, values)
        }

        if (savedId <= 0L) return null
        refresh()
        return getNotesSnapshot().firstOrNull { it.id == savedId }
    }

    fun saveCallLogNote(entry: CallLogEntry, noteText: String): CallNote? {
        val cleanText = noteText.trim()
        val existing = resolveNotesByCallEntry(listOf(entry))[entry.id]
        if (cleanText.isEmpty()) {
            if (existing != null) deleteNote(existing.id)
            return null
        }

        val cleanNumber = entry.number.trim().ifEmpty { "Unknown" }
        val phoneKey = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber).ifEmpty { cleanNumber }
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase

        val values = ContentValues().apply {
            put("call_log_id", entry.id)
            put("phone_key", phoneKey)
            put("display_number", cleanNumber)
            put("note_text", cleanText)
            put("call_timestamp_millis", entry.timestampMillis)
            put("updated_at_millis", now)
        }

        val savedId = if (existing != null) {
            db.update(
                AppDatabaseHelper.TABLE_CALL_NOTES,
                values,
                "id = ?",
                arrayOf(existing.id.toString()),
            )
            existing.id
        } else {
            db.insert(AppDatabaseHelper.TABLE_CALL_NOTES, null, values)
        }

        if (savedId <= 0L) return null
        refresh()
        return getNotesSnapshot().firstOrNull { it.id == savedId }
    }

    fun deleteNote(noteId: Long) {
        dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_CALL_NOTES,
            "id = ?",
            arrayOf(noteId.toString()),
        )
        refresh()
    }

    fun resolveNotesByCallEntry(
        entries: List<CallLogEntry>,
        defaultCountryIso: String = "US",
    ): Map<Long, CallNote> {
        if (entries.isEmpty()) return emptyMap()
        val notes = getNotesSnapshot()
        if (notes.isEmpty()) return emptyMap()

        val result = LinkedHashMap<Long, CallNote>()
        val usedNoteIds = HashSet<Long>()
        val usedEntryIds = HashSet<Long>()

        // Pass 1: exact callLogId binding. OS call-log row IDs are reassigned on a new phone or after
        // a backup restore, so an ID match only counts when the number agrees too.
        for (entry in entries) {
            val matched = notes.firstOrNull {
                it.callLogId == entry.id && it.id !in usedNoteIds &&
                    CallLogIdBinding.numbersAgree(it.phoneNumber, entry.number, defaultCountryIso)
            }
            if (matched != null) {
                result[entry.id] = matched
                usedNoteIds.add(matched.id)
                usedEntryIds.add(entry.id)
            }
        }

        // Pass 2: deterministic 1-to-1 temporal + normalized phone matching for session-pinned notes
        val candidatePairs = mutableListOf<Triple<CallLogEntry, CallNote, Long>>()
        for (note in notes) {
            if (note.id in usedNoteIds) continue
            for (entry in entries) {
                if (entry.id in usedEntryIds) continue
                val sameNumber = PhoneNumberNormalizer.numbersMatch(
                    first = note.phoneNumber,
                    second = entry.number,
                    defaultCountryIso = defaultCountryIso,
                ) || (note.phoneNumber == entry.number && note.phoneNumber.isNotBlank())
                if (!sameNumber) continue
                val delta = abs(entry.timestampMillis - note.callTimestampMillis)
                if (delta <= SESSION_MATCH_WINDOW_MILLIS) {
                    candidatePairs.add(Triple(entry, note, delta))
                }
            }
        }

        candidatePairs.sortBy { it.third }
        for ((entry, note, _) in candidatePairs) {
            if (entry.id in usedEntryIds || note.id in usedNoteIds) continue
            result[entry.id] = note
            usedEntryIds.add(entry.id)
            usedNoteIds.add(note.id)
        }

        return result
    }

    fun searchNotes(query: String): List<CallNote> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        return getNotesSnapshot().filter { note ->
            note.noteText.lowercase(Locale.ROOT).contains(q) ||
                note.phoneNumber.lowercase(Locale.ROOT).contains(q)
        }
    }

    fun restoreNotes(notes: List<CallNote>): Int {
        if (notes.isEmpty()) return 0
        val existing = getNotesSnapshot()
        val existingSessions = existing.mapNotNull { it.sessionKey?.takeIf(String::isNotBlank) }.toMutableSet()
        val existingSigs = existing.map {
            Triple(
                PhoneNumberNormalizer.normalizeLookupKey(it.phoneNumber).ifEmpty { it.phoneNumber.trim() },
                it.callTimestampMillis,
                it.noteText.trim(),
            )
        }.toMutableSet()

        val db = dbHelper.writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            for (note in notes) {
                val cleanText = note.noteText.trim()
                val cleanNumber = note.phoneNumber.trim()
                if (cleanText.isEmpty() || cleanNumber.isEmpty()) continue
                val phoneKey = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber).ifEmpty { cleanNumber }
                val sig = Triple(phoneKey, note.callTimestampMillis, cleanText)
                val sessionKey = note.sessionKey?.takeIf { it.isNotBlank() }
                if ((sessionKey != null && sessionKey in existingSessions) || sig in existingSigs) {
                    continue
                }
                val values = ContentValues().apply {
                    if (note.callLogId != null) put("call_log_id", note.callLogId) else putNull("call_log_id")
                    if (sessionKey != null) put("session_key", sessionKey) else putNull("session_key")
                    put("phone_key", phoneKey)
                    put("display_number", cleanNumber)
                    put("note_text", cleanText)
                    put("call_timestamp_millis", note.callTimestampMillis)
                    put("updated_at_millis", note.updatedAtMillis)
                }
                if (db.insert(AppDatabaseHelper.TABLE_CALL_NOTES, null, values) > 0L) {
                    if (sessionKey != null) existingSessions.add(sessionKey)
                    existingSigs.add(sig)
                    inserted++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (inserted > 0) {
            refresh()
        }
        return inserted
    }

    private fun readAllFromDb(): List<CallNote> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<CallNote>()
        db.rawQuery(
            """
            SELECT id, call_log_id, session_key, display_number, note_text, call_timestamp_millis, updated_at_millis
            FROM ${AppDatabaseHelper.TABLE_CALL_NOTES}
            ORDER BY call_timestamp_millis DESC, updated_at_millis DESC, id DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    CallNote(
                        id = cursor.getLong(0),
                        callLogId = if (cursor.isNull(1)) null else cursor.getLong(1),
                        sessionKey = if (cursor.isNull(2)) null else cursor.getString(2),
                        phoneNumber = cursor.getString(3),
                        noteText = cursor.getString(4),
                        callTimestampMillis = cursor.getLong(5),
                        updatedAtMillis = cursor.getLong(6),
                    )
                )
            }
        }
        return list
    }

    companion object {
        private const val SESSION_MATCH_WINDOW_MILLIS = 30 * 60 * 1000L
    }
}
