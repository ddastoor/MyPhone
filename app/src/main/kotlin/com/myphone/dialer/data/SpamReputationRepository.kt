package com.myphone.dialer.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.telecom.Connection
import android.telecom.TelecomManager
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.data.db.upsertUnlessLocalIsNewer
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.spam.RecentCallSignal
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamProtectionEngine
import com.myphone.dialer.domain.spam.SpamReputationRecord
import com.myphone.dialer.domain.spam.SpamVerdict
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SpamReputationRepository(
    private val dbHelper: AppDatabaseHelper,
    private val settingsRepository: SettingsRepository,
) {
    private val _reputations = MutableStateFlow<Map<String, SpamReputationRecord>>(emptyMap())
    val reputationFlow: StateFlow<Map<String, SpamReputationRecord>> = _reputations.asStateFlow()

    @Volatile
    private var loaded = false

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        val records = readRecordsFromDb()
        _reputations.value = records.associateBy { it.phoneKey }
        loaded = true
    }

    fun getAllRecordsSnapshot(): List<SpamReputationRecord> = readRecordsFromDb()

    fun getRecordForNumber(
        rawNumber: String?,
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
    ): SpamReputationRecord? {
        if (rawNumber.isNullOrBlank()) return null
        val key = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        if (key.isEmpty()) return null
        // Once loaded the in-memory copy is authoritative (every write refreshes it): an empty map
        // means "no reports", not "read the table again" for every call-log row.
        val map = if (loaded) _reputations.value else readRecordsFromDb().associateBy { it.phoneKey }
        map[key]?.let { return it }
        return map.values.firstOrNull { record ->
            PhoneNumberNormalizer.numbersMatch(record.displayNumber, rawNumber, defaultCountryIso) ||
                PhoneNumberNormalizer.numbersMatch(record.phoneKey, rawNumber, defaultCountryIso)
        }
    }

    fun reportSpam(
        rawNumber: String,
        category: SpamCategory = SpamCategory.OTHER,
        reason: String = "",
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
    ): SpamReputationRecord? {
        val key = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        if (key.isEmpty()) return null
        val display = rawNumber.trim().ifEmpty { key }
        val existing = getRecordForNumber(rawNumber, defaultCountryIso)
        val nextCount = if (existing?.verdict == SpamVerdict.USER_REPORTED_SPAM) {
            existing.reportCount + 1
        } else {
            1
        }
        val effectiveReason = reason.trim().ifEmpty { "Reported as ${category.displayName}" }
        val now = System.currentTimeMillis()

        val db = dbHelper.writableDatabase
        val targetKey = existing?.phoneKey ?: key
        val values = ContentValues().apply {
            put("phone_key", targetKey)
            put("display_number", display)
            put("verdict", SpamVerdict.USER_REPORTED_SPAM.name)
            put("category", category.name)
            put("reason", effectiveReason)
            put("report_count", nextCount)
            put("updated_at_millis", now)
        }
        db.insertWithOnConflict(
            AppDatabaseHelper.TABLE_SPAM_REPUTATION,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        refresh()
        return SpamReputationRecord(
            phoneKey = targetKey,
            displayNumber = display,
            verdict = SpamVerdict.USER_REPORTED_SPAM,
            category = category,
            reason = effectiveReason,
            reportCount = nextCount,
            updatedAtMillis = now,
        )
    }

    fun markNotSpam(
        rawNumber: String,
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
    ): SpamReputationRecord? {
        val key = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        if (key.isEmpty()) return null
        val display = rawNumber.trim().ifEmpty { key }
        val existing = getRecordForNumber(rawNumber, defaultCountryIso)
        val targetKey = existing?.phoneKey ?: key
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("phone_key", targetKey)
            put("display_number", display)
            put("verdict", SpamVerdict.VERIFIED_SAFE.name)
            put("category", SpamCategory.NONE.name)
            put("reason", "Marked not spam")
            put("report_count", 0)
            put("updated_at_millis", now)
        }
        dbHelper.writableDatabase.insertWithOnConflict(
            AppDatabaseHelper.TABLE_SPAM_REPUTATION,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        refresh()
        return SpamReputationRecord(
            phoneKey = targetKey,
            displayNumber = display,
            verdict = SpamVerdict.VERIFIED_SAFE,
            category = SpamCategory.NONE,
            reason = "Marked not spam",
            reportCount = 0,
            updatedAtMillis = now,
        )
    }

    fun clearReputation(
        rawNumber: String,
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
    ) {
        val existing = getRecordForNumber(rawNumber, defaultCountryIso)
        val key = existing?.phoneKey ?: PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        if (key.isEmpty()) return
        dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_SPAM_REPUTATION,
            "phone_key = ?",
            arrayOf(key),
        )
        refresh()
    }

    fun assessNumber(
        rawNumber: String?,
        isSavedContact: Boolean = false,
        presentation: Int = TelecomManager.PRESENTATION_ALLOWED,
        verificationStatus: Int = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        recentCalls: List<RecentCallSignal> = emptyList(),
        strictTelemarketerScreening: Boolean = settingsRepository.currentSettings.strictTelemarketerScreening,
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
    ): SpamAssessment {
        val record = getRecordForNumber(rawNumber, defaultCountryIso)
        return SpamProtectionEngine.assess(
            rawNumber = rawNumber,
            isSavedContact = isSavedContact,
            presentation = presentation,
            verificationStatus = verificationStatus,
            defaultCountryIso = defaultCountryIso,
            reputationRecord = record,
            recentCalls = recentCalls,
            strictTelemarketerScreening = strictTelemarketerScreening,
        )
    }

    fun restoreReputations(records: List<SpamReputationRecord>): Int {
        if (records.isEmpty()) return 0
        val db = dbHelper.writableDatabase
        var restored = 0
        db.beginTransaction()
        try {
            for (record in records) {
                val key = record.phoneKey.trim().ifEmpty {
                    PhoneNumberNormalizer.normalizeLookupKey(record.displayNumber)
                }
                if (key.isEmpty()) continue
                val values = ContentValues().apply {
                    put("phone_key", key)
                    put("display_number", record.displayNumber.trim().ifEmpty { key })
                    put("verdict", record.verdict.name)
                    put("category", record.category.name)
                    put("reason", record.reason)
                    put("report_count", record.reportCount)
                    put("updated_at_millis", record.updatedAtMillis)
                }
                if (db.upsertUnlessLocalIsNewer(AppDatabaseHelper.TABLE_SPAM_REPUTATION, "phone_key", values)) {
                    restored++
                }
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

    private fun readRecordsFromDb(): List<SpamReputationRecord> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<SpamReputationRecord>()
        db.rawQuery(
            """
            SELECT phone_key, display_number, verdict, category, reason, report_count, updated_at_millis
            FROM ${AppDatabaseHelper.TABLE_SPAM_REPUTATION}
            ORDER BY updated_at_millis DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val verdictName = cursor.getString(2)
                val verdict = SpamVerdict.entries.firstOrNull { it.name == verdictName }
                    ?: SpamVerdict.NONE
                val categoryName = cursor.getString(3)
                val category = SpamCategory.entries.firstOrNull { it.name == categoryName }
                    ?: SpamCategory.NONE
                list.add(
                    SpamReputationRecord(
                        phoneKey = cursor.getString(0),
                        displayNumber = cursor.getString(1),
                        verdict = verdict,
                        category = category,
                        reason = cursor.getString(4) ?: "",
                        reportCount = cursor.getInt(5),
                        updatedAtMillis = cursor.getLong(6),
                    )
                )
            }
        }
        return list
    }
}
