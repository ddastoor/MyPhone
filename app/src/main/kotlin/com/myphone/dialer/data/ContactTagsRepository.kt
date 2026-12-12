package com.myphone.dialer.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class ContactTagRecord(
    val id: Long = 0L,
    val phoneKey: String,
    val rawNumber: String,
    val tag: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

/**
 * Offline SQLite-backed store for contact labels/tags including VIP priority breakthrough.
 */
class ContactTagsRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _tagsByPhoneKey = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val tagsByPhoneKeyFlow: StateFlow<Map<String, Set<String>>> = _tagsByPhoneKey.asStateFlow()

    // Every write ends in refresh(), so this copy answers lookups without a database read per call
    // (screens ask for a contact's tags while drawing).
    @Volatile
    private var cachedRecords: List<ContactTagRecord> = emptyList()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        val records = readAllFromDb()
        cachedRecords = records
        val grouped = LinkedHashMap<String, MutableSet<String>>()
        for (record in records) {
            grouped.getOrPut(record.phoneKey) { linkedSetOf() }.add(record.tag)
        }
        _tagsByPhoneKey.value = grouped.mapValues { it.value.toSet() }
    }

    fun getTagsForNumber(
        rawNumber: String?,
        defaultCountryIso: String = "US",
    ): Set<String> {
        if (rawNumber.isNullOrBlank()) return emptySet()
        val records = cachedRecords
        val key = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        return records.filter { record ->
            (key.isNotEmpty() && record.phoneKey == key) ||
                PhoneNumberNormalizer.numbersMatch(record.rawNumber, rawNumber, defaultCountryIso)
        }.mapTo(linkedSetOf()) { it.tag }
    }

    fun getTagsForContact(
        contact: PhoneContact,
        defaultCountryIso: String = "US",
    ): Set<String> {
        if (contact.phones.isEmpty()) return emptySet()
        val records = cachedRecords
        val result = linkedSetOf<String>()
        for (phone in contact.phones) {
            val key = PhoneNumberNormalizer.normalizeLookupKey(phone.number, defaultCountryIso)
            records.forEach { record ->
                if ((key.isNotEmpty() && record.phoneKey == key) ||
                    PhoneNumberNormalizer.numbersMatch(record.rawNumber, phone.number, defaultCountryIso)
                ) {
                    result.add(record.tag)
                }
            }
        }
        return result
    }

    fun isVipNumber(
        rawNumber: String?,
        defaultCountryIso: String = "US",
    ): Boolean = getTagsForNumber(rawNumber, defaultCountryIso)
        .any { it.equals(VIP_TAG, ignoreCase = true) }

    fun isVipContact(
        contact: PhoneContact,
        defaultCountryIso: String = "US",
    ): Boolean = getTagsForContact(contact, defaultCountryIso)
        .any { it.equals(VIP_TAG, ignoreCase = true) }

    fun addTag(
        rawNumber: String,
        tag: String,
        defaultCountryIso: String = "US",
        createdAtMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val cleanNumber = rawNumber.trim()
        val canonicalTag = canonicalizeTag(tag)
        val key = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber, defaultCountryIso)
        if (cleanNumber.isEmpty() || key.isEmpty() || canonicalTag.isEmpty()) return false

        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("phone_key", key)
            put("raw_number", cleanNumber)
            put("tag", canonicalTag)
            put("created_at_millis", createdAtMillis)
        }
        val inserted = db.insertWithOnConflict(
            AppDatabaseHelper.TABLE_CONTACT_TAGS,
            null,
            values,
            SQLiteDatabase.CONFLICT_IGNORE,
        )
        refresh()
        return inserted > 0L || getTagsForNumber(cleanNumber, defaultCountryIso)
            .any { it.equals(canonicalTag, ignoreCase = true) }
    }

    fun removeTag(
        rawNumber: String,
        tag: String,
        defaultCountryIso: String = "US",
    ) {
        val cleanNumber = rawNumber.trim()
        val canonicalTag = canonicalizeTag(tag)
        if (cleanNumber.isEmpty() || canonicalTag.isEmpty()) return
        val key = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber, defaultCountryIso)
        val matchingKeys = buildSet {
            if (key.isNotEmpty()) add(key)
            cachedRecords.filter {
                PhoneNumberNormalizer.numbersMatch(it.rawNumber, cleanNumber, defaultCountryIso)
            }.forEach { add(it.phoneKey) }
        }
        if (matchingKeys.isEmpty()) return
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            matchingKeys.forEach { targetKey ->
                db.delete(
                    AppDatabaseHelper.TABLE_CONTACT_TAGS,
                    "phone_key = ? AND LOWER(tag) = ?",
                    arrayOf(targetKey, canonicalTag.lowercase(Locale.ROOT)),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refresh()
    }

    fun toggleTag(
        rawNumber: String,
        tag: String,
        defaultCountryIso: String = "US",
    ): Boolean {
        val canonicalTag = canonicalizeTag(tag)
        if (canonicalTag.isEmpty()) return false
        val currentlyAssigned = getTagsForNumber(rawNumber, defaultCountryIso)
            .any { it.equals(canonicalTag, ignoreCase = true) }
        return if (currentlyAssigned) {
            removeTag(rawNumber, canonicalTag, defaultCountryIso)
            false
        } else {
            addTag(rawNumber, canonicalTag, defaultCountryIso)
            true
        }
    }

    fun allAvailableTags(): List<String> {
        val custom = cachedRecords
            .map { it.tag }
            .filter { tag -> PREDEFINED_TAGS.none { it.equals(tag, ignoreCase = true) } }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .sortedBy { it.lowercase(Locale.ROOT) }
        return PREDEFINED_TAGS + custom
    }

    fun snapshot(): List<ContactTagRecord> = readAllFromDb()

    fun restoreRecords(
        records: List<ContactTagRecord>,
        clearExisting: Boolean = false,
    ): Int {
        val db = dbHelper.writableDatabase
        var restored = 0
        db.beginTransaction()
        try {
            if (clearExisting) {
                db.delete(AppDatabaseHelper.TABLE_CONTACT_TAGS, null, null)
            }
            for (record in records) {
                val raw = record.rawNumber.trim()
                val canonicalTag = canonicalizeTag(record.tag)
                val key = record.phoneKey.trim().ifEmpty {
                    PhoneNumberNormalizer.normalizeLookupKey(raw)
                }
                if (raw.isEmpty() || key.isEmpty() || canonicalTag.isEmpty()) continue
                val values = ContentValues().apply {
                    put("phone_key", key)
                    put("raw_number", raw)
                    put("tag", canonicalTag)
                    put(
                        "created_at_millis",
                        if (record.createdAtMillis > 0L) record.createdAtMillis else System.currentTimeMillis(),
                    )
                }
                if (db.insertWithOnConflict(
                        AppDatabaseHelper.TABLE_CONTACT_TAGS,
                        null,
                        values,
                        SQLiteDatabase.CONFLICT_IGNORE,
                    ) > 0L
                ) {
                    restored++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refresh()
        return restored
    }

    private fun canonicalizeTag(rawTag: String): String {
        val trimmed = rawTag.trim()
        if (trimmed.isEmpty()) return ""
        return PREDEFINED_TAGS.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: trimmed
    }

    private fun readAllFromDb(): List<ContactTagRecord> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<ContactTagRecord>()
        db.rawQuery(
            """
            SELECT id, phone_key, raw_number, tag, created_at_millis
            FROM ${AppDatabaseHelper.TABLE_CONTACT_TAGS}
            ORDER BY created_at_millis ASC, id ASC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    ContactTagRecord(
                        id = cursor.getLong(0),
                        phoneKey = cursor.getString(1),
                        rawNumber = cursor.getString(2),
                        tag = cursor.getString(3),
                        createdAtMillis = cursor.getLong(4),
                    )
                )
            }
        }
        return list
    }

    companion object {
        const val VIP_TAG = "VIP"
        val PREDEFINED_TAGS: List<String> = listOf("VIP", "Family", "Work", "Client", "Doctor", "Delivery")
    }
}
