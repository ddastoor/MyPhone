package com.myphone.dialer.data

import android.content.ContentValues
import android.content.Context
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlin.math.abs
import com.myphone.dialer.system.runCatchingLogged

data class VoiceCallNote(
    val id: Long = 0L,
    val normalizedNumber: String,
    val filePath: String,
    val durationSeconds: Int,
    val createdAtMillis: Long,
    val callLogId: Long? = null,
    val callTimestampMillis: Long? = null,
)

/**
 * Offline SQLite + app-private storage repository for quick post-call voice memos.
 * Each memo binds to its specific call history entry (`callLogId` / `callTimestampMillis`)
 * so multiple calls with the same contact keep independent voice memos.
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

    @Synchronized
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
        callLogId: Long? = null,
        callTimestampMillis: Long? = null,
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
            if (callLogId != null) put("call_log_id", callLogId) else putNull("call_log_id")
            if (callTimestampMillis != null) put("call_timestamp_millis", callTimestampMillis) else putNull("call_timestamp_millis")
        }
        val rowId = db.insert(AppDatabaseHelper.TABLE_VOICE_CALL_NOTES, null, values)
        refresh()
        return VoiceCallNote(
            id = if (rowId > 0L) rowId else 0L,
            normalizedNumber = normalized,
            filePath = cleanPath,
            durationSeconds = clampedDuration,
            createdAtMillis = createdAtMillis,
            callLogId = callLogId,
            callTimestampMillis = callTimestampMillis,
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
        runCatchingLogged {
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
            SELECT id, normalized_number, file_path, duration_seconds, created_at_millis, call_log_id, call_timestamp_millis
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
                        callLogId = if (cursor.isNull(5)) null else cursor.getLong(5),
                        callTimestampMillis = if (cursor.isNull(6)) null else cursor.getLong(6),
                    )
                )
            }
        }
        return list
    }

    companion object {
        /**
         * Sentinel `callLogId` for memos explicitly recorded from Contact Detail
         * (outside any specific call history row) so they stay on the Contact sheet
         * and Voice Memos hub without attaching to unrelated Recents history rows.
         * Uses Long.MIN_VALUE so it never collides with negated local call log IDs (-1L, -2L, ...).
         */
        const val CONTACT_SCOPED_CALL_LOG_ID = Long.MIN_VALUE

        private const val FOLLOW_UP_MATCH_WINDOW_MILLIS = 15 * 60 * 1000L

        /**
         * Assigns each [VoiceCallNote] to AT MOST ONE [GroupedCallLogItem] row in Recents:
         * - Pass 1: Memos with an explicit `callLogId` attach ONLY to the row containing that entry id.
         * - Pass 2: Memos with a `callTimestampMillis` (e.g. recorded from a Follow-Up card before
         *   the OS CallLog row landed) attach ONLY to the single closest matching call row within 15 min.
         * - Pass 3: Legacy pre-migration memos (`callLogId == null && callTimestampMillis == null`)
         *   attach ONLY to the single closest matching call row (preferring the latest call at or before
         *   the memo's `createdAtMillis`), never duplicating across multiple rows for the same contact.
         */
        fun resolveNotesByRecentsRow(
            groupedCalls: List<GroupedCallLogItem>,
            voiceNotes: List<VoiceCallNote>,
            defaultCountryIso: String = "US",
        ): Map<String, List<VoiceCallNote>> {
            if (groupedCalls.isEmpty() || voiceNotes.isEmpty()) return emptyMap()

            val result = LinkedHashMap<String, MutableList<VoiceCallNote>>()
            val rowByEntryId = HashMap<Long, GroupedCallLogItem>()
            for (group in groupedCalls) {
                for (entry in group.entries) {
                    rowByEntryId[entry.id] = group
                }
            }

            for (note in voiceNotes) {
                val explicitId = note.callLogId
                if (explicitId != null) {
                    if (explicitId == CONTACT_SCOPED_CALL_LOG_ID) continue
                    val targetRow = rowByEntryId[explicitId]?.takeIf { row ->
                        // Reassigned OS call-log IDs must not move a memo onto another person's call.
                        CallLogIdBinding.numbersAgree(note.normalizedNumber, row.primaryEntry.number, defaultCountryIso)
                    }
                    if (targetRow != null) {
                        result.getOrPut(targetRow.key) { mutableListOf() }.add(note)
                        continue
                    }
                    // If a local negative-ID row was deduplicated by a synced system CallLog row,
                    // fall through to Pass 2 temporal + phone matching when callTimestampMillis is available.
                    if (note.callTimestampMillis == null) continue
                }

                val matchingRows = groupedCalls.filter { group ->
                    group.primaryEntry.number.isNotBlank() &&
                        PhoneNumberNormalizer.numbersMatch(
                            note.normalizedNumber,
                            group.primaryEntry.number,
                            defaultCountryIso,
                        )
                }
                if (matchingRows.isEmpty()) continue

                val pinnedTs = note.callTimestampMillis
                val bestRow = if (pinnedTs != null) {
                    matchingRows
                        .mapNotNull { group ->
                            val minDelta = group.entries.minOfOrNull { abs(it.timestampMillis - pinnedTs) }
                                ?: return@mapNotNull null
                            if (minDelta <= FOLLOW_UP_MATCH_WINDOW_MILLIS) group to minDelta else null
                        }
                        .minByOrNull { it.second }
                        ?.first
                } else {
                    val preceding = matchingRows
                        .mapNotNull { group ->
                            val latestBefore = group.entries
                                .filter { it.timestampMillis <= note.createdAtMillis }
                                .maxByOrNull { it.timestampMillis }
                                ?: return@mapNotNull null
                            group to (note.createdAtMillis - latestBefore.timestampMillis)
                        }
                        .minByOrNull { it.second }
                        ?.first
                    preceding ?: matchingRows
                        .mapNotNull { group ->
                            val minDelta = group.entries.minOfOrNull { abs(it.timestampMillis - note.createdAtMillis) }
                                ?: return@mapNotNull null
                            group to minDelta
                        }
                        .minByOrNull { it.second }
                        ?.first
                }

                if (bestRow != null) {
                    result.getOrPut(bestRow.key) { mutableListOf() }.add(note)
                }
            }

            return result
        }

        /**
         * Returns only voice memos belonging to the specific completed call shown in the
         * Post-Call Follow-Up card, preventing older calls' memos for the same contact from
         * showing up on a brand-new call's Follow-Up card.
         */
        fun resolveNotesForFollowUp(
            voiceNotes: List<VoiceCallNote>,
            followUpNumber: String,
            matchedCallLogId: Long?,
            followUpEndedAtMillis: Long,
            defaultCountryIso: String = "US",
        ): List<VoiceCallNote> {
            if (followUpNumber.isBlank() || voiceNotes.isEmpty()) return emptyList()
            return voiceNotes.filter { note ->
                if (!PhoneNumberNormalizer.numbersMatch(note.normalizedNumber, followUpNumber, defaultCountryIso)) {
                    return@filter false
                }
                when {
                    note.callLogId == CONTACT_SCOPED_CALL_LOG_ID -> false
                    note.callLogId != null && matchedCallLogId != null -> note.callLogId == matchedCallLogId
                    note.callLogId != null -> {
                        val ts = note.callTimestampMillis ?: note.createdAtMillis
                        abs(ts - followUpEndedAtMillis) <= FOLLOW_UP_MATCH_WINDOW_MILLIS
                    }
                    note.callTimestampMillis != null -> {
                        abs(note.callTimestampMillis - followUpEndedAtMillis) <= FOLLOW_UP_MATCH_WINDOW_MILLIS
                    }
                    else -> {
                        abs(note.createdAtMillis - followUpEndedAtMillis) <= FOLLOW_UP_MATCH_WINDOW_MILLIS
                    }
                }
            }
        }
    }
}
