package com.myphone.dialer.data

import android.content.ContentValues
import android.content.Context
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class VoiceCallNote(
    val id: Long = 0L,
    val normalizedNumber: String,
    val filePath: String,
    val durationSeconds: Int,
    val createdAtMillis: Long,
)

/**
 * Offline SQLite + app-private storage repository for quick post-call voice memos.
 */
class VoiceNotesRepository(
    private val context: Context,
    private val dbHelper: AppDatabaseHelper,
) {
    private val _notes = MutableStateFlow<List<VoiceCallNote>>(emptyList())
    val notesFlow: StateFlow<List<VoiceCallNote>> = _notes.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _notes.value = readAllFromDb()
    }

    fun voiceNotesDir(): File {
        val dir = File(context.filesDir, "voice_notes")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun allocateOutputFile(
        rawNumber: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): File {
        val digits = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
            .filter { it in '0'..'9' }
            .ifEmpty { "unknown" }
        val fileName = "vn_${digits}_${nowMillis}.m4a"
        return File(voiceNotesDir(), fileName)
    }

    fun saveVoiceNote(
        rawNumber: String,
        filePath: String,
        durationSeconds: Int,
        defaultCountryIso: String = "US",
        createdAtMillis: Long = System.currentTimeMillis(),
    ): VoiceCallNote {
        val cleanPath = filePath.trim()
        val normalized = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
            .ifEmpty { PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber) }
            .ifEmpty { rawNumber.trim() }
        val clampedDuration = durationSeconds.coerceAtLeast(1)
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("normalized_number", normalized)
            put("file_path", cleanPath)
            put("duration_seconds", clampedDuration)
            put("created_at_millis", createdAtMillis)
        }
        val rowId = db.insert(AppDatabaseHelper.TABLE_VOICE_CALL_NOTES, null, values)
        refresh()
        return VoiceCallNote(
            id = if (rowId > 0L) rowId else 0L,
            normalizedNumber = normalized,
            filePath = cleanPath,
            durationSeconds = clampedDuration,
            createdAtMillis = createdAtMillis,
        )
    }

    fun notesForNumber(
        rawNumber: String?,
        defaultCountryIso: String = "US",
    ): List<VoiceCallNote> {
        if (rawNumber.isNullOrBlank()) return emptyList()
        return readAllFromDb().filter { note ->
            PhoneNumberNormalizer.numbersMatch(note.normalizedNumber, rawNumber, defaultCountryIso)
        }
    }

    fun deleteVoiceNote(noteId: Long): Boolean {
        val target = readAllFromDb().firstOrNull { it.id == noteId } ?: return false
        val deleted = dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_VOICE_CALL_NOTES,
            "id = ?",
            arrayOf(noteId.toString()),
        )
        runCatching {
            val file = File(target.filePath)
            if (file.exists()) {
                file.delete()
            }
        }
        refresh()
        return deleted > 0
    }

    private fun readAllFromDb(): List<VoiceCallNote> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<VoiceCallNote>()
        db.rawQuery(
            """
            SELECT id, normalized_number, file_path, duration_seconds, created_at_millis
            FROM ${AppDatabaseHelper.TABLE_VOICE_CALL_NOTES}
            ORDER BY created_at_millis DESC, id DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    VoiceCallNote(
                        id = cursor.getLong(0),
                        normalizedNumber = cursor.getString(1),
                        filePath = cursor.getString(2),
                        durationSeconds = cursor.getInt(3),
                        createdAtMillis = cursor.getLong(4),
                    )
                )
            }
        }
        return list
    }
}
