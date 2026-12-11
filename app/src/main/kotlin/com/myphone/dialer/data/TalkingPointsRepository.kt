package com.myphone.dialer.data

import android.content.ContentValues
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TalkingPointItem(
    val id: Long,
    val phoneKey: String,
    val text: String,
    val checked: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

/**
 * Offline repository for In-Call Interactive Talking-Points Checklists ("Don't Forget to Ask").
 *
 * Checked items can be archived into the call's pinned note summary when the call finishes,
 * while unchecked items stay pending on the Post-Call Follow-Up card and the next call.
 */
class TalkingPointsRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _talkingPoints = MutableStateFlow<List<TalkingPointItem>>(emptyList())
    val talkingPointsFlow: StateFlow<List<TalkingPointItem>> = _talkingPoints.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _talkingPoints.value = queryAll()
    }

    fun getAllSnapshot(): List<TalkingPointItem> = queryAll()

    fun getForNumber(rawNumber: String, defaultCountryIso: String = "IN"): List<TalkingPointItem> {
        val key = normalizeKey(rawNumber, defaultCountryIso)
        if (key.isEmpty()) return emptyList()
        return queryAll().filter {
            it.phoneKey == key || PhoneNumberNormalizer.numbersMatch(it.phoneKey, rawNumber, defaultCountryIso)
        }
    }

    fun getPendingForNumber(rawNumber: String, defaultCountryIso: String = "IN"): List<TalkingPointItem> =
        getForNumber(rawNumber, defaultCountryIso).filterNot { it.checked }

    fun addItem(
        rawNumber: String,
        text: String,
        defaultCountryIso: String = "IN",
    ): TalkingPointItem? {
        val key = normalizeKey(rawNumber, defaultCountryIso)
        val cleanText = text.trim()
        if (key.isEmpty() || cleanText.isEmpty()) return null
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("phone_key", key)
            put("text", cleanText)
            put("checked", 0)
            put("created_at_millis", now)
            put("updated_at_millis", now)
        }
        val rowId = dbHelper.writableDatabase.insert(AppDatabaseHelper.TABLE_TALKING_POINTS, null, values)
        refresh()
        return _talkingPoints.value.firstOrNull { it.id == rowId }
    }

    fun setChecked(id: Long, checked: Boolean) {
        val values = ContentValues().apply {
            put("checked", if (checked) 1 else 0)
            put("updated_at_millis", System.currentTimeMillis())
        }
        dbHelper.writableDatabase.update(
            AppDatabaseHelper.TABLE_TALKING_POINTS,
            values,
            "id = ?",
            arrayOf(id.toString()),
        )
        refresh()
    }

    fun deleteItem(id: Long) {
        dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_TALKING_POINTS,
            "id = ?",
            arrayOf(id.toString()),
        )
        refresh()
    }

    /**
     * Archives and removes all checked talking points for [rawNumber], returning a formatted
     * summary string (or null if no items were checked) suitable for appending to a call note.
     */
    fun archiveCheckedForNumber(
        rawNumber: String,
        defaultCountryIso: String = "IN",
    ): String? {
        val checkedItems = getForNumber(rawNumber, defaultCountryIso).filter { it.checked }
        if (checkedItems.isEmpty()) return null
        val db = dbHelper.writableDatabase
        checkedItems.forEach { item ->
            db.delete(AppDatabaseHelper.TABLE_TALKING_POINTS, "id = ?", arrayOf(item.id.toString()))
        }
        refresh()
        return "Discussed: " + checkedItems.joinToString("; ") { "[done] ${it.text}" }
    }

    fun importItems(items: List<TalkingPointItem>, replaceExisting: Boolean = false): Int {
        val db = dbHelper.writableDatabase
        if (replaceExisting) {
            db.delete(AppDatabaseHelper.TABLE_TALKING_POINTS, null, null)
        }
        val existing = queryAll()
        var imported = 0
        items.forEach { item ->
            val key = item.phoneKey.trim()
            val cleanText = item.text.trim()
            if (key.isEmpty() || cleanText.isEmpty()) return@forEach
            val dup = !replaceExisting && existing.any {
                it.phoneKey == key && it.text.equals(cleanText, ignoreCase = true)
            }
            if (!dup) {
                val values = ContentValues().apply {
                    put("phone_key", key)
                    put("text", cleanText)
                    put("checked", if (item.checked) 1 else 0)
                    put("created_at_millis", item.createdAtMillis)
                    put("updated_at_millis", item.updatedAtMillis)
                }
                db.insert(AppDatabaseHelper.TABLE_TALKING_POINTS, null, values)
                imported++
            }
        }
        refresh()
        return imported
    }

    private fun queryAll(): List<TalkingPointItem> {
        val result = mutableListOf<TalkingPointItem>()
        dbHelper.readableDatabase.query(
            AppDatabaseHelper.TABLE_TALKING_POINTS,
            arrayOf("id", "phone_key", "text", "checked", "created_at_millis", "updated_at_millis"),
            null,
            null,
            null,
            null,
            "checked ASC, created_at_millis ASC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    TalkingPointItem(
                        id = cursor.getLong(0),
                        phoneKey = cursor.getString(1).orEmpty(),
                        text = cursor.getString(2).orEmpty(),
                        checked = cursor.getInt(3) != 0,
                        createdAtMillis = cursor.getLong(4),
                        updatedAtMillis = cursor.getLong(5),
                    ),
                )
            }
        }
        return result
    }

    companion object {
        fun normalizeKey(rawNumber: String, defaultCountryIso: String = "IN"): String {
            val normalized = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
            return normalized.ifBlank { rawNumber.filter { it.isDigit() } }
        }
    }
}
