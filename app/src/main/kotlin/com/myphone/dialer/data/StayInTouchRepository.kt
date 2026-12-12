package com.myphone.dialer.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.data.db.upsertUnlessLocalIsNewer
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class StayInTouchCadence(
    val days: Int?,
    val label: String,
) {
    OFF(null, "Off"),
    EVERY_7_DAYS(7, "Every 7 days"),
    EVERY_14_DAYS(14, "Every 14 days"),
    EVERY_30_DAYS(30, "Every 30 days");

    companion object {
        fun fromDays(days: Int?): StayInTouchCadence = when (days) {
            7 -> EVERY_7_DAYS
            14 -> EVERY_14_DAYS
            30 -> EVERY_30_DAYS
            else -> OFF
        }
    }
}

data class StayInTouchRecord(
    val contactKey: String,
    val displayName: String,
    val phoneNumber: String,
    val cadenceDays: Int,
    val updatedAtMillis: Long,
)

data class StayInTouchStatus(
    val cadence: StayInTouchCadence,
    val lastContactedMillis: Long?,
    val daysSinceLastCall: Int?,
    val isOverdue: Boolean,
)

class StayInTouchRepository(
    private val dbHelper: AppDatabaseHelper,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val _cadences = MutableStateFlow<Map<String, StayInTouchRecord>>(emptyMap())
    val cadencesFlow: StateFlow<Map<String, StayInTouchRecord>> = _cadences.asStateFlow()

    @Volatile
    private var loaded = false

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _cadences.value = readAllFromDb().associateBy { it.contactKey }
        loaded = true
    }

    fun getCadenceForContact(
        contact: PhoneContact,
        defaultCountryIso: String = "US",
    ): StayInTouchCadence {
        val record = findRecordForContact(contact, defaultCountryIso) ?: return StayInTouchCadence.OFF
        return StayInTouchCadence.fromDays(record.cadenceDays)
    }

    fun setCadenceForContact(
        contact: PhoneContact,
        cadence: StayInTouchCadence,
        defaultCountryIso: String = "US",
    ) {
        val key = contactKeyFor(contact, defaultCountryIso)
        val db = dbHelper.writableDatabase
        if (cadence == StayInTouchCadence.OFF || cadence.days == null) {
            db.delete(
                AppDatabaseHelper.TABLE_STAY_IN_TOUCH_CADENCES,
                "contact_key = ?",
                arrayOf(key),
            )
            // The stored key may have been computed with another country (roaming) or number format
            // (before E.164 formatting); delete the row the lookup actually resolves to as well.
            findRecordForContact(contact, defaultCountryIso)?.let { found ->
                db.delete(
                    AppDatabaseHelper.TABLE_STAY_IN_TOUCH_CADENCES,
                    "contact_key = ?",
                    arrayOf(found.contactKey),
                )
            }
            // Also clean up any alt phone keys for this contact
            for (phone in contact.phones) {
                val pKey = PhoneNumberNormalizer.normalizeLookupKey(phone.number, defaultCountryIso)
                if (pKey.isNotEmpty() && pKey != key) {
                    db.delete(
                        AppDatabaseHelper.TABLE_STAY_IN_TOUCH_CADENCES,
                        "contact_key = ?",
                        arrayOf(pKey),
                    )
                }
            }
        } else {
            val values = ContentValues().apply {
                put("contact_key", key)
                put("display_name", contact.displayName.trim())
                put("phone_number", contact.primaryNumber.trim())
                put("cadence_days", cadence.days)
                put("updated_at_millis", nowProvider())
            }
            db.insertWithOnConflict(
                AppDatabaseHelper.TABLE_STAY_IN_TOUCH_CADENCES,
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        }
        refresh()
    }

    fun computeStatusForContact(
        contact: PhoneContact,
        callLogs: List<CallLogEntry>,
        defaultCountryIso: String = "US",
        nowMillis: Long = nowProvider(),
    ): StayInTouchStatus {
        val cadence = getCadenceForContact(contact, defaultCountryIso)
        val lastContactedMillis = callLogs
            .asSequence()
            .filter { it.type != CallDirectionType.BLOCKED }
            .filter { entry ->
                contact.phones.any { phone ->
                    PhoneNumberNormalizer.numbersMatch(phone.number, entry.number, defaultCountryIso)
                }
            }
            .maxOfOrNull { it.timestampMillis }

        val daysSinceLastCall = lastContactedMillis?.let { ts ->
            ((nowMillis - ts).coerceAtLeast(0L) / MILLIS_PER_DAY).toInt()
        }
        val cadenceDays = cadence.days
        val isOverdue = cadenceDays != null &&
            (lastContactedMillis == null || (nowMillis - lastContactedMillis) >= cadenceDays * MILLIS_PER_DAY)

        return StayInTouchStatus(
            cadence = cadence,
            lastContactedMillis = lastContactedMillis,
            daysSinceLastCall = daysSinceLastCall,
            isOverdue = isOverdue,
        )
    }

    fun getAllRecordsSnapshot(): List<StayInTouchRecord> = readAllFromDb()

    fun restoreRecords(records: List<StayInTouchRecord>) {
        if (records.isEmpty()) return
        val db = dbHelper.writableDatabase
        var changed = false
        db.beginTransaction()
        try {
            for (record in records) {
                val key = record.contactKey.trim()
                if (key.isEmpty() || record.cadenceDays <= 0) continue
                val values = ContentValues().apply {
                    put("contact_key", key)
                    put("display_name", record.displayName.trim())
                    put("phone_number", record.phoneNumber.trim())
                    put("cadence_days", record.cadenceDays)
                    put("updated_at_millis", record.updatedAtMillis)
                }
                if (db.upsertUnlessLocalIsNewer(AppDatabaseHelper.TABLE_STAY_IN_TOUCH_CADENCES, "contact_key", values)) {
                    changed = true
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (changed) {
            refresh()
        }
    }

    private fun findRecordForContact(
        contact: PhoneContact,
        defaultCountryIso: String,
    ): StayInTouchRecord? {
        val map = if (loaded) _cadences.value else readAllFromDb().associateBy { it.contactKey }
        val primaryKey = contactKeyFor(contact, defaultCountryIso)
        map[primaryKey]?.let { return it }
        for (phone in contact.phones) {
            val phoneKey = PhoneNumberNormalizer.normalizeLookupKey(phone.number, defaultCountryIso)
            if (phoneKey.isNotEmpty()) {
                map[phoneKey]?.let { return it }
            }
        }
        return map.values.firstOrNull { rec ->
            rec.phoneNumber.isNotBlank() && contact.phones.any { phone ->
                PhoneNumberNormalizer.numbersMatch(phone.number, rec.phoneNumber, defaultCountryIso)
            }
        }
    }

    private fun contactKeyFor(
        contact: PhoneContact,
        defaultCountryIso: String,
    ): String {
        val phoneKey = contact.phones.firstNotNullOfOrNull { phone ->
            PhoneNumberNormalizer.normalizeLookupKey(phone.number, defaultCountryIso).takeIf { it.isNotEmpty() }
        }
        return phoneKey ?: "contact:${contact.id}"
    }

    private fun readAllFromDb(): List<StayInTouchRecord> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<StayInTouchRecord>()
        db.rawQuery(
            """
            SELECT contact_key, display_name, phone_number, cadence_days, updated_at_millis
            FROM ${AppDatabaseHelper.TABLE_STAY_IN_TOUCH_CADENCES}
            ORDER BY updated_at_millis DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    StayInTouchRecord(
                        contactKey = cursor.getString(0),
                        displayName = cursor.getString(1) ?: "",
                        phoneNumber = cursor.getString(2) ?: "",
                        cadenceDays = cursor.getInt(3),
                        updatedAtMillis = cursor.getLong(4),
                    )
                )
            }
        }
        return list
    }

    companion object {
        private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
    }
}
