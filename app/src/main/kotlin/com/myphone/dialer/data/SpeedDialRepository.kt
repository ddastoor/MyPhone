package com.myphone.dialer.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.myphone.dialer.data.db.AppDatabaseHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SpeedDialEntry(
    val digit: Int,
    val phoneNumber: String,
    val displayLabel: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

class SpeedDialRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _speedDials = MutableStateFlow<Map<Int, SpeedDialEntry>>(emptyMap())
    val speedDialsFlow: StateFlow<Map<Int, SpeedDialEntry>> = _speedDials.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _speedDials.value = readAllFromDb()
    }

    fun getSpeedDialsSnapshot(): Map<Int, SpeedDialEntry> = readAllFromDb()

    fun assign(digit: Int, phoneNumber: String, displayLabel: String = ""): Boolean {
        if (digit !in 2..9) return false
        val cleanNumber = phoneNumber.trim()
        if (cleanNumber.isEmpty()) return false
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("digit", digit)
            put("phone_number", cleanNumber)
            put("display_label", displayLabel.trim())
            put("updated_at_millis", now)
        }
        val rowId = dbHelper.writableDatabase.insertWithOnConflict(
            AppDatabaseHelper.TABLE_SPEED_DIALS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        if (rowId < 0L) return false
        refresh()
        return true
    }

    fun clear(digit: Int) {
        if (digit !in 2..9) return
        dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_SPEED_DIALS,
            "digit = ?",
            arrayOf(digit.toString()),
        )
        refresh()
    }

    fun restoreSpeedDials(entries: List<SpeedDialEntry>): Int {
        if (entries.isEmpty()) return 0
        val db = dbHelper.writableDatabase
        var restored = 0
        db.beginTransaction()
        try {
            for (entry in entries) {
                if (entry.digit !in 2..9) continue
                val cleanNumber = entry.phoneNumber.trim()
                if (cleanNumber.isEmpty()) continue
                val values = ContentValues().apply {
                    put("digit", entry.digit)
                    put("phone_number", cleanNumber)
                    put("display_label", entry.displayLabel.trim())
                    put("updated_at_millis", entry.updatedAtMillis)
                }
                val rowId = db.insertWithOnConflict(
                    AppDatabaseHelper.TABLE_SPEED_DIALS,
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
                if (rowId >= 0L) restored++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (restored > 0) {
            refresh()
        }
        return restored
    }

    private fun readAllFromDb(): Map<Int, SpeedDialEntry> {
        val db = dbHelper.readableDatabase
        val map = LinkedHashMap<Int, SpeedDialEntry>()
        db.rawQuery(
            """
            SELECT digit, phone_number, display_label, updated_at_millis
            FROM ${AppDatabaseHelper.TABLE_SPEED_DIALS}
            ORDER BY digit ASC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val digit = cursor.getInt(0)
                if (digit in 2..9) {
                    map[digit] = SpeedDialEntry(
                        digit = digit,
                        phoneNumber = cursor.getString(1),
                        displayLabel = cursor.getString(2) ?: "",
                        updatedAtMillis = cursor.getLong(3),
                    )
                }
            }
        }
        return map
    }
}
