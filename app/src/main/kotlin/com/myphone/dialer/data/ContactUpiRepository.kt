package com.myphone.dialer.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.data.db.upsertUnlessLocalIsNewer
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ContactUpiRecord(
    val id: Long = 0L,
    val phoneKey: String,
    val rawNumber: String,
    val upiId: String,
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

/**
 * Offline SQLite-backed store mapping contact phone numbers to explicit UPI VPAs (`name@bank`).
 */
class ContactUpiRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _upis = MutableStateFlow<Map<String, ContactUpiRecord>>(emptyMap())
    val upisFlow: StateFlow<Map<String, ContactUpiRecord>> = _upis.asStateFlow()

    // Every write ends in refresh(), so lookups (asked while screens draw) use this copy, not the database.
    @Volatile
    private var cachedRecords: List<ContactUpiRecord> = emptyList()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        val records = readAllFromDb()
        cachedRecords = records
        _upis.value = records.associateBy { it.phoneKey }
    }

    fun getUpiIdForNumber(
        rawNumber: String?,
        defaultCountryIso: String = "US",
    ): String? {
        if (rawNumber.isNullOrBlank()) return null
        val records = cachedRecords
        val key = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        if (key.isNotEmpty()) {
            records.firstOrNull { it.phoneKey == key }?.upiId?.let { return it }
        }
        return records.firstOrNull { record ->
            PhoneNumberNormalizer.numbersMatch(record.rawNumber, rawNumber, defaultCountryIso)
        }?.upiId
    }

    fun getUpiIdForPhones(
        phones: List<ContactPhone>,
        defaultCountryIso: String = "US",
    ): String? {
        for (phone in phones) {
            getUpiIdForNumber(phone.number, defaultCountryIso)?.let { return it }
        }
        return null
    }

    fun setUpiId(
        rawNumber: String,
        upiId: String,
        defaultCountryIso: String = "US",
        updatedAtMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val cleanNumber = rawNumber.trim()
        val key = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber, defaultCountryIso)
        if (cleanNumber.isEmpty() || key.isEmpty()) return false

        val cleanUpi = upiId.trim()
        if (cleanUpi.isEmpty()) {
            deleteUpiId(cleanNumber, defaultCountryIso)
            return true
        }
        val validatedUpi = PaymentLaunchHelper.extractUpiVpa(cleanUpi)
            ?: cleanUpi.takeIf { '@' in it && !it.startsWith("@") && !it.endsWith("@") }
            ?: return false

        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("phone_key", key)
            put("raw_number", cleanNumber)
            put("upi_id", validatedUpi)
            put("updated_at_millis", updatedAtMillis)
        }
        val rowId = db.insertWithOnConflict(
            AppDatabaseHelper.TABLE_CONTACT_UPI_IDS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        if (rowId <= 0L) return false
        refresh()
        return true
    }

    fun deleteUpiId(
        rawNumber: String,
        defaultCountryIso: String = "US",
    ) {
        val cleanNumber = rawNumber.trim()
        if (cleanNumber.isEmpty()) return
        val key = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber, defaultCountryIso)
        val all = cachedRecords
        val matchingKeys = buildSet {
            if (key.isNotEmpty()) add(key)
            all.filter {
                PhoneNumberNormalizer.numbersMatch(it.rawNumber, cleanNumber, defaultCountryIso)
            }.forEach { add(it.phoneKey) }
        }
        if (matchingKeys.isEmpty()) return
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            matchingKeys.forEach { targetKey ->
                db.delete(
                    AppDatabaseHelper.TABLE_CONTACT_UPI_IDS,
                    "phone_key = ?",
                    arrayOf(targetKey),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refresh()
    }

    fun snapshot(): List<ContactUpiRecord> = readAllFromDb()

    fun restoreRecords(
        records: List<ContactUpiRecord>,
        clearExisting: Boolean = false,
    ): Int {
        val db = dbHelper.writableDatabase
        var restored = 0
        db.beginTransaction()
        try {
            if (clearExisting) {
                db.delete(AppDatabaseHelper.TABLE_CONTACT_UPI_IDS, null, null)
            }
            for (record in records) {
                val raw = record.rawNumber.trim()
                val upi = record.upiId.trim()
                val key = record.phoneKey.trim().ifEmpty {
                    PhoneNumberNormalizer.normalizeLookupKey(raw)
                }
                if (raw.isEmpty() || key.isEmpty() || upi.isEmpty() || '@' !in upi) continue
                val values = ContentValues().apply {
                    put("phone_key", key)
                    put("raw_number", raw)
                    put("upi_id", upi)
                    put(
                        "updated_at_millis",
                        if (record.updatedAtMillis > 0L) record.updatedAtMillis else System.currentTimeMillis(),
                    )
                }
                if (db.upsertUnlessLocalIsNewer(AppDatabaseHelper.TABLE_CONTACT_UPI_IDS, "phone_key", values)) {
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

    private fun readAllFromDb(): List<ContactUpiRecord> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<ContactUpiRecord>()
        db.rawQuery(
            """
            SELECT id, phone_key, raw_number, upi_id, updated_at_millis
            FROM ${AppDatabaseHelper.TABLE_CONTACT_UPI_IDS}
            ORDER BY updated_at_millis DESC, id DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    ContactUpiRecord(
                        id = cursor.getLong(0),
                        phoneKey = cursor.getString(1),
                        rawNumber = cursor.getString(2),
                        upiId = cursor.getString(3),
                        updatedAtMillis = cursor.getLong(4),
                    )
                )
            }
        }
        return list
    }
}
