package com.myphone.dialer.data

import android.content.ContentValues
import com.myphone.dialer.data.db.AppDatabaseHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class QuickSnippet(
    val id: Long,
    val label: String,
    val value: String,
    val sensitive: Boolean = true,
    val sortOrder: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis(),
) {
    fun maskedValue(): String {
        if (!sensitive) return value
        val trimmed = value.trim()
        if (trimmed.length <= 4) return "••••"
        return "••••" + trimmed.takeLast(4)
    }
}

/**
 * Offline repository for In-Call Quick Reference Snippets ("Read-Out Card":
 * GSTIN, Policy #, Bank IFSC, Address, Flight PNR, etc.) masked by default with tap-to-reveal.
 */
class QuickSnippetsRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _snippets = MutableStateFlow<List<QuickSnippet>>(emptyList())
    val snippetsFlow: StateFlow<List<QuickSnippet>> = _snippets.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _snippets.value = queryAll()
    }

    fun getAllSnapshot(): List<QuickSnippet> = queryAll()

    fun addOrUpdateSnippet(
        id: Long? = null,
        label: String,
        value: String,
        sensitive: Boolean = true,
    ): QuickSnippet? {
        val cleanLabel = label.trim()
        val cleanValue = value.trim()
        if (cleanLabel.isEmpty() || cleanValue.isEmpty()) return null
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        val existingCount = queryAll().size
        val values = ContentValues().apply {
            put("label", cleanLabel)
            put("value", cleanValue)
            put("sensitive", if (sensitive) 1 else 0)
            put("updated_at_millis", now)
        }
        val rowId = if (id != null && id > 0L) {
            val updated = db.update(
                AppDatabaseHelper.TABLE_QUICK_SNIPPETS,
                values,
                "id = ?",
                arrayOf(id.toString()),
            )
            if (updated > 0) id else {
                values.put("sort_order", existingCount)
                db.insert(AppDatabaseHelper.TABLE_QUICK_SNIPPETS, null, values)
            }
        } else {
            values.put("sort_order", existingCount)
            db.insert(AppDatabaseHelper.TABLE_QUICK_SNIPPETS, null, values)
        }
        refresh()
        return _snippets.value.firstOrNull { it.id == rowId }
    }

    fun deleteSnippet(id: Long) {
        dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_QUICK_SNIPPETS,
            "id = ?",
            arrayOf(id.toString()),
        )
        refresh()
    }

    fun importSnippets(items: List<QuickSnippet>, replaceExisting: Boolean = false): Int {
        val db = dbHelper.writableDatabase
        if (replaceExisting) {
            db.delete(AppDatabaseHelper.TABLE_QUICK_SNIPPETS, null, null)
        }
        val existing = queryAll()
        var imported = 0
        items.forEachIndexed { idx, snippet ->
            val cleanLabel = snippet.label.trim()
            val cleanValue = snippet.value.trim()
            if (cleanLabel.isEmpty() || cleanValue.isEmpty()) return@forEachIndexed
            val alreadyExists = !replaceExisting && existing.any {
                it.label.equals(cleanLabel, ignoreCase = true) && it.value == cleanValue
            }
            if (!alreadyExists) {
                val values = ContentValues().apply {
                    put("label", cleanLabel)
                    put("value", cleanValue)
                    put("sensitive", if (snippet.sensitive) 1 else 0)
                    put("sort_order", snippet.sortOrder.takeIf { it >= 0 } ?: (existing.size + idx))
                    put("updated_at_millis", snippet.updatedAtMillis)
                }
                db.insert(AppDatabaseHelper.TABLE_QUICK_SNIPPETS, null, values)
                imported++
            }
        }
        refresh()
        return imported
    }

    private fun queryAll(): List<QuickSnippet> {
        val result = mutableListOf<QuickSnippet>()
        val db = dbHelper.readableDatabase
        db.query(
            AppDatabaseHelper.TABLE_QUICK_SNIPPETS,
            arrayOf("id", "label", "value", "sensitive", "sort_order", "updated_at_millis"),
            null,
            null,
            null,
            null,
            "sort_order ASC, updated_at_millis DESC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    QuickSnippet(
                        id = cursor.getLong(0),
                        label = cursor.getString(1).orEmpty(),
                        value = cursor.getString(2).orEmpty(),
                        sensitive = cursor.getInt(3) != 0,
                        sortOrder = cursor.getInt(4),
                        updatedAtMillis = cursor.getLong(5),
                    ),
                )
            }
        }
        return result
    }
}
