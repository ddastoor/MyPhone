package com.myphone.dialer.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks unsaved phone numbers for which the user dismissed the "Frequent unsaved caller" save nudge.
 */
class UnsavedNudgeRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _dismissedKeys = MutableStateFlow<Set<String>>(emptySet())
    val dismissedKeysFlow: StateFlow<Set<String>> = _dismissedKeys.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        val db = dbHelper.readableDatabase
        val keys = mutableSetOf<String>()
        db.rawQuery(
            "SELECT phone_key FROM ${AppDatabaseHelper.TABLE_DISMISSED_UNSAVED_NUDGES}",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                keys += cursor.getString(0)
            }
        }
        _dismissedKeys.value = keys
    }

    fun dismiss(
        rawNumber: String,
        defaultCountryIso: String = "IN",
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val key = normalizeKey(rawNumber, defaultCountryIso)
        if (key.isBlank()) return
        val cv = ContentValues().apply {
            put("phone_key", key)
            put("dismissed_at_millis", nowMillis)
        }
        dbHelper.writableDatabase.insertWithOnConflict(
            AppDatabaseHelper.TABLE_DISMISSED_UNSAVED_NUDGES,
            null,
            cv,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        refresh()
    }

    fun isDismissed(rawNumber: String, defaultCountryIso: String = "IN"): Boolean {
        val key = normalizeKey(rawNumber, defaultCountryIso)
        return key.isNotBlank() && _dismissedKeys.value.contains(key)
    }

    fun clearAll() {
        dbHelper.writableDatabase.delete(AppDatabaseHelper.TABLE_DISMISSED_UNSAVED_NUDGES, null, null)
        refresh()
    }

    companion object {
        fun normalizeKey(rawNumber: String, defaultCountryIso: String = "IN"): String {
            return PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
                .ifBlank { rawNumber.trim() }
        }
    }
}
