package com.myphone.dialer.data

import android.content.ContentValues
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.telecom.CallManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class IvrShortcut(
    val id: Long,
    val phoneNumber: String,
    val label: String,
    val dtmfSequence: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

class IvrShortcutsRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _shortcuts = MutableStateFlow<List<IvrShortcut>>(emptyList())
    val shortcutsFlow: StateFlow<List<IvrShortcut>> = _shortcuts.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _shortcuts.value = readAllFromDb()
    }

    fun getShortcutsSnapshot(): List<IvrShortcut> = readAllFromDb()

    fun shortcutsForNumber(rawNumber: String?, defaultCountryIso: String = "US"): List<IvrShortcut> {
        if (rawNumber.isNullOrBlank()) return emptyList()
        return getShortcutsSnapshot().filter { shortcut ->
            PhoneNumberNormalizer.numbersMatch(shortcut.phoneNumber, rawNumber, defaultCountryIso)
        }
    }

    fun shortcutsForNumbers(numbers: List<String>, defaultCountryIso: String = "US"): List<IvrShortcut> {
        val clean = numbers.filter { it.isNotBlank() }
        if (clean.isEmpty()) return emptyList()
        return getShortcutsSnapshot().filter { shortcut ->
            clean.any { num ->
                PhoneNumberNormalizer.numbersMatch(shortcut.phoneNumber, num, defaultCountryIso)
            }
        }
    }

    fun saveShortcut(
        phoneNumber: String,
        label: String,
        dtmfSequence: String,
        existingId: Long? = null,
    ): IvrShortcut? {
        val cleanNumber = phoneNumber.trim()
        val cleanLabel = label.trim()
        val cleanDtmf = CallManager.sanitizeDtmfSequence(dtmfSequence.trim())
        val phoneKey = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber)
        if (cleanNumber.isEmpty() || phoneKey.isEmpty() || cleanLabel.isEmpty() || cleanDtmf.isEmpty()) {
            return null
        }

        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("phone_key", phoneKey)
            put("display_number", cleanNumber)
            put("label", cleanLabel)
            put("dtmf_sequence", cleanDtmf)
        }

        val targetId = if (existingId != null && existingId > 0L) {
            val updated = db.update(
                AppDatabaseHelper.TABLE_IVR_SHORTCUTS,
                values,
                "id = ?",
                arrayOf(existingId.toString()),
            )
            if (updated > 0) existingId else {
                values.put("sort_order", 0)
                values.put("created_at_millis", now)
                db.insert(AppDatabaseHelper.TABLE_IVR_SHORTCUTS, null, values)
            }
        } else {
            values.put("sort_order", 0)
            values.put("created_at_millis", now)
            db.insert(AppDatabaseHelper.TABLE_IVR_SHORTCUTS, null, values)
        }

        if (targetId <= 0L) return null
        refresh()
        return getShortcutsSnapshot().firstOrNull { it.id == targetId }
            ?: IvrShortcut(
                id = targetId,
                phoneNumber = cleanNumber,
                label = cleanLabel,
                dtmfSequence = cleanDtmf,
                createdAtMillis = now,
            )
    }

    fun deleteShortcut(id: Long) {
        dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_IVR_SHORTCUTS,
            "id = ?",
            arrayOf(id.toString()),
        )
        refresh()
    }

    fun restoreShortcuts(shortcuts: List<IvrShortcut>): Int {
        if (shortcuts.isEmpty()) return 0
        val existingSigs = getShortcutsSnapshot().map { s ->
            Triple(
                PhoneNumberNormalizer.normalizeLookupKey(s.phoneNumber),
                s.label.trim().lowercase(),
                s.dtmfSequence.trim(),
            )
        }.toMutableSet()

        val db = dbHelper.writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            for (s in shortcuts) {
                val cleanNumber = s.phoneNumber.trim()
                val cleanLabel = s.label.trim()
                val cleanDtmf = CallManager.sanitizeDtmfSequence(s.dtmfSequence.trim())
                val phoneKey = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber)
                if (cleanNumber.isEmpty() || phoneKey.isEmpty() || cleanLabel.isEmpty() || cleanDtmf.isEmpty()) {
                    continue
                }
                val sig = Triple(phoneKey, cleanLabel.lowercase(), cleanDtmf)
                if (sig in existingSigs) continue
                val values = ContentValues().apply {
                    put("phone_key", phoneKey)
                    put("display_number", cleanNumber)
                    put("label", cleanLabel)
                    put("dtmf_sequence", cleanDtmf)
                    put("sort_order", 0)
                    put("created_at_millis", s.createdAtMillis)
                }
                if (db.insert(AppDatabaseHelper.TABLE_IVR_SHORTCUTS, null, values) > 0L) {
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

    private fun readAllFromDb(): List<IvrShortcut> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<IvrShortcut>()
        db.rawQuery(
            """
            SELECT id, display_number, label, dtmf_sequence, created_at_millis
            FROM ${AppDatabaseHelper.TABLE_IVR_SHORTCUTS}
            ORDER BY sort_order ASC, created_at_millis ASC, id ASC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    IvrShortcut(
                        id = cursor.getLong(0),
                        phoneNumber = cursor.getString(1),
                        label = cursor.getString(2),
                        dtmfSequence = cursor.getString(3),
                        createdAtMillis = cursor.getLong(4),
                    )
                )
            }
        }
        return list
    }
}
