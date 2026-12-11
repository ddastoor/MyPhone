package com.myphone.dialer.data

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.telecom.SimAccountOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.myphone.dialer.system.runCatchingLogged

data class PreferredSimRecord(
    val phoneKey: String,
    val phoneNumber: String,
    val accountId: String,
    val componentName: String,
    val simLabel: String,
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

class PreferredSimRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _preferredSims = MutableStateFlow<Map<String, PreferredSimRecord>>(emptyMap())
    val preferredSimsFlow: StateFlow<Map<String, PreferredSimRecord>> = _preferredSims.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _preferredSims.value = readAllFromDb()
    }

    fun getPreferredSimForNumber(
        rawNumber: String?,
        defaultCountryIso: String = "US",
    ): PreferredSimRecord? {
        if (rawNumber.isNullOrBlank()) return null
        val all = readAllFromDb()
        val key = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        if (key.isNotEmpty()) {
            all[key]?.let { return it }
        }
        return all.values.firstOrNull { record ->
            PhoneNumberNormalizer.numbersMatch(record.phoneNumber, rawNumber, defaultCountryIso)
        }
    }

    fun getPreferredSimForNumbers(
        numbers: List<String>,
        defaultCountryIso: String = "US",
    ): PreferredSimRecord? {
        for (number in numbers) {
            getPreferredSimForNumber(number, defaultCountryIso)?.let { return it }
        }
        return null
    }

    fun setPreferredSim(phoneNumber: String, option: SimAccountOption): Boolean {
        return setPreferredSimForNumbers(listOf(phoneNumber), option)
    }

    fun setPreferredSimForNumbers(numbers: List<String>, option: SimAccountOption): Boolean {
        val cleanNumbers = numbers.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanNumbers.isEmpty() || option.accountId.isBlank() || option.componentName.isBlank()) {
            return false
        }
        val now = System.currentTimeMillis()
        val db = dbHelper.writableDatabase
        var insertedAny = false
        db.beginTransaction()
        try {
            for (number in cleanNumbers) {
                val key = PhoneNumberNormalizer.normalizeLookupKey(number)
                if (key.isEmpty()) continue
                val values = ContentValues().apply {
                    put("phone_key", key)
                    put("display_number", number)
                    put("account_id", option.accountId)
                    put("component_name", option.componentName)
                    put("sim_label", option.label)
                    put("updated_at_millis", now)
                }
                db.insertWithOnConflict(
                    AppDatabaseHelper.TABLE_PREFERRED_SIMS,
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
                insertedAny = true
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (insertedAny) {
            refresh()
        }
        return insertedAny
    }

    fun clearPreferredSimForNumbers(numbers: List<String>, defaultCountryIso: String = "US") {
        val existing = readAllFromDb()
        // Delete the rows the lookup would actually find too: their stored key may have been computed
        // with a different country (roaming) or number format (before E.164 formatting).
        val keys = (
            numbers.mapNotNull { num ->
                PhoneNumberNormalizer.normalizeLookupKey(num, defaultCountryIso).takeIf { it.isNotEmpty() }
            } + numbers.flatMap { num ->
                existing.filter { (_, record) ->
                    PhoneNumberNormalizer.numbersMatch(record.phoneNumber, num, defaultCountryIso)
                }.keys
            }
            ).distinct()
        if (keys.isEmpty()) return
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            for (key in keys) {
                db.delete(
                    AppDatabaseHelper.TABLE_PREFERRED_SIMS,
                    "phone_key = ?",
                    arrayOf(key),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refresh()
    }

    fun getAvailableSimOptions(context: Context): List<SimAccountOption> {
        val telecomManager = context.getSystemService(TelecomManager::class.java) ?: return emptyList()
        val handles = try {
            telecomManager.callCapablePhoneAccounts.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        return handles.mapIndexed { idx, handle ->
            val account = runCatchingLogged { telecomManager.getPhoneAccount(handle) }.getOrNull()
            val label = account?.label?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${idx + 1}"
            val desc = account?.shortDescription?.toString()?.takeIf { it.isNotBlank() }
                ?: account?.address?.schemeSpecificPart?.takeIf { it.isNotBlank() }
                ?: ""
            SimAccountOption(
                index = idx,
                label = label,
                description = desc,
                accountId = handle.id,
                componentName = handle.componentName.flattenToString(),
            )
        }
    }

    fun resolvePreferredPhoneAccountHandle(
        context: Context,
        rawNumber: String?,
        defaultCountryIso: String = "US",
    ): PhoneAccountHandle? {
        val record = getPreferredSimForNumber(rawNumber, defaultCountryIso) ?: return null
        val telecomManager = context.getSystemService(TelecomManager::class.java) ?: return null
        var querySucceeded = true
        val handles = try {
            telecomManager.callCapablePhoneAccounts.orEmpty()
        } catch (_: SecurityException) {
            querySucceeded = false
            emptyList()
        }
        handles.firstOrNull { handle ->
            handle.id == record.accountId &&
                handle.componentName.flattenToString() == record.componentName
        }?.let { return it }

        // If we queried active SIM accounts and the saved SIM no longer exists (cross-device restore or SIM swap),
        // return null so calls fall back safely to SIM routing rules / active default SIM.
        if (querySucceeded && handles.isNotEmpty()) {
            return null
        }

        val component = ComponentName.unflattenFromString(record.componentName) ?: return null
        return PhoneAccountHandle(component, record.accountId)
    }

    fun getAllRecordsSnapshot(): List<PreferredSimRecord> = readAllFromDb().values.toList()

    fun restorePreferredSims(records: List<PreferredSimRecord>): Int {
        if (records.isEmpty()) return 0
        val db = dbHelper.writableDatabase
        var restored = 0
        db.beginTransaction()
        try {
            for (record in records) {
                val key = record.phoneKey.trim().ifEmpty {
                    PhoneNumberNormalizer.normalizeLookupKey(record.phoneNumber)
                }
                if (key.isEmpty() || record.accountId.isBlank() || record.componentName.isBlank()) continue
                val values = ContentValues().apply {
                    put("phone_key", key)
                    put("display_number", record.phoneNumber.trim())
                    put("account_id", record.accountId)
                    put("component_name", record.componentName)
                    put("sim_label", record.simLabel)
                    put("updated_at_millis", record.updatedAtMillis)
                }
                val rowId = db.insertWithOnConflict(
                    AppDatabaseHelper.TABLE_PREFERRED_SIMS,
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

    private fun readAllFromDb(): Map<String, PreferredSimRecord> {
        val db = dbHelper.readableDatabase
        val map = LinkedHashMap<String, PreferredSimRecord>()
        db.rawQuery(
            """
            SELECT phone_key, display_number, account_id, component_name, sim_label, updated_at_millis
            FROM ${AppDatabaseHelper.TABLE_PREFERRED_SIMS}
            ORDER BY updated_at_millis DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val phoneKey = cursor.getString(0)
                map[phoneKey] = PreferredSimRecord(
                    phoneKey = phoneKey,
                    phoneNumber = cursor.getString(1),
                    accountId = cursor.getString(2),
                    componentName = cursor.getString(3),
                    simLabel = cursor.getString(4),
                    updatedAtMillis = cursor.getLong(5),
                )
            }
        }
        return map
    }
}
