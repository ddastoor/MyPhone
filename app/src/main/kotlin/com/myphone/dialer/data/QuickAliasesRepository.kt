package com.myphone.dialer.data

import android.content.ContentValues
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.data.db.upsertUnlessLocalIsNewer
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class QuickAliasReminderCadence(
    val displayName: String,
    val description: String,
    val intervalDays: Int?,
) {
    WEEKLY(
        displayName = "Weekly",
        description = "Remind every 7 days to save permanently to Contacts",
        intervalDays = 7,
    ),
    MONTHLY(
        displayName = "Monthly",
        description = "Remind every 30 days to save permanently to Contacts",
        intervalDays = 30,
    ),
    NONE(
        displayName = "No reminder",
        description = "Keep local-only without promotion reminders",
        intervalDays = null,
    );

    fun computeNextRemindAtMillis(fromMillis: Long): Long? {
        val days = intervalDays ?: return null
        return fromMillis + days * 24L * 3_600_000L
    }
}

data class QuickAlias(
    val phoneKey: String,
    val displayNumber: String,
    val aliasName: String,
    val reminderCadence: QuickAliasReminderCadence = QuickAliasReminderCadence.MONTHLY,
    val nextRemindAtMillis: Long? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun isReminderDue(nowMillis: Long = System.currentTimeMillis()): Boolean =
        reminderCadence != QuickAliasReminderCadence.NONE &&
            nextRemindAtMillis != null &&
            nextRemindAtMillis <= nowMillis
}

class QuickAliasesRepository(
    private val dbHelper: AppDatabaseHelper,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val _aliases = MutableStateFlow<List<QuickAlias>>(emptyList())
    val aliasesFlow: StateFlow<List<QuickAlias>> = _aliases.asStateFlow()

    @Volatile
    private var loaded = false

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _aliases.value = readAllFromDb()
        loaded = true
    }

    fun getAllAliasesSnapshot(): List<QuickAlias> = readAllFromDb()

    fun getDueAliases(nowMillis: Long = nowProvider()): List<QuickAlias> =
        readAllFromDb().filter { it.isReminderDue(nowMillis) }

    fun getEarliestNextRemindAtMillis(): Long? =
        readAllFromDb()
            .filter { it.reminderCadence != QuickAliasReminderCadence.NONE }
            .mapNotNull { it.nextRemindAtMillis }
            .minOrNull()

    /** The earliest reminder still in the future (an overdue one is already shown in the app). */
    fun getEarliestUpcomingRemindAtMillis(nowMillis: Long): Long? =
        readAllFromDb()
            .filter { it.reminderCadence != QuickAliasReminderCadence.NONE }
            .mapNotNull { it.nextRemindAtMillis }
            .filter { it > nowMillis }
            .minOrNull()

    fun lookupAliasForNumber(
        rawNumber: String?,
        defaultCountryIso: String = "US",
    ): QuickAlias? {
        val clean = rawNumber?.trim().orEmpty()
        if (clean.isEmpty()) return null
        val key = PhoneNumberNormalizer.normalizeLookupKey(clean, defaultCountryIso)
            .ifEmpty { clean }
        val aliases = if (loaded) _aliases.value else readAllFromDb()
        return aliases.firstOrNull { it.phoneKey == key }
            ?: aliases.firstOrNull {
                PhoneNumberNormalizer.numbersMatch(it.displayNumber, clean, defaultCountryIso)
            }
    }

    fun upsertAlias(
        rawNumber: String,
        aliasName: String,
        cadence: QuickAliasReminderCadence = QuickAliasReminderCadence.MONTHLY,
        defaultCountryIso: String = "US",
        nowMillis: Long = nowProvider(),
    ): QuickAlias? {
        val cleanNumber = rawNumber.trim()
        val cleanName = aliasName.trim()
        if (cleanNumber.isEmpty() || cleanName.isEmpty()) return null
        val phoneKey = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber, defaultCountryIso)
            .ifEmpty { cleanNumber }
        val existing = getAllAliasesSnapshot().firstOrNull { it.phoneKey == phoneKey }
        val nextRemind = cadence.computeNextRemindAtMillis(nowMillis)
        val createdAt = existing?.createdAtMillis ?: nowMillis

        val values = ContentValues().apply {
            put("phone_key", phoneKey)
            put("display_number", cleanNumber)
            put("alias_name", cleanName)
            put("reminder_cadence", cadence.name)
            if (nextRemind != null) {
                put("next_remind_at_millis", nextRemind)
            } else {
                putNull("next_remind_at_millis")
            }
            put("created_at_millis", createdAt)
            put("updated_at_millis", nowMillis)
        }
        val rowId = dbHelper.writableDatabase.insertWithOnConflict(
            AppDatabaseHelper.TABLE_QUICK_ALIASES,
            null,
            values,
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
        )
        if (rowId <= 0L) return null
        refresh()
        return _aliases.value.firstOrNull { it.phoneKey == phoneKey }
    }

    fun snoozeAliasReminder(
        phoneKey: String,
        nowMillis: Long = nowProvider(),
    ): QuickAlias? {
        val existing = getAllAliasesSnapshot().firstOrNull { it.phoneKey == phoneKey } ?: return null
        val cadence = if (existing.reminderCadence == QuickAliasReminderCadence.NONE) {
            QuickAliasReminderCadence.MONTHLY
        } else {
            existing.reminderCadence
        }
        val nextRemind = cadence.computeNextRemindAtMillis(nowMillis) ?: return existing
        val values = ContentValues().apply {
            put("reminder_cadence", cadence.name)
            put("next_remind_at_millis", nextRemind)
            put("updated_at_millis", nowMillis)
        }
        val rows = dbHelper.writableDatabase.update(
            AppDatabaseHelper.TABLE_QUICK_ALIASES,
            values,
            "phone_key = ?",
            arrayOf(phoneKey),
        )
        if (rows <= 0) return null
        refresh()
        return _aliases.value.firstOrNull { it.phoneKey == phoneKey }
    }

    fun keepLocalWithoutReminder(
        phoneKey: String,
        nowMillis: Long = nowProvider(),
    ): QuickAlias? {
        val existing = getAllAliasesSnapshot().firstOrNull { it.phoneKey == phoneKey } ?: return null
        val values = ContentValues().apply {
            put("reminder_cadence", QuickAliasReminderCadence.NONE.name)
            putNull("next_remind_at_millis")
            put("updated_at_millis", nowMillis)
        }
        val rows = dbHelper.writableDatabase.update(
            AppDatabaseHelper.TABLE_QUICK_ALIASES,
            values,
            "phone_key = ?",
            arrayOf(existing.phoneKey),
        )
        if (rows <= 0) return null
        refresh()
        return _aliases.value.firstOrNull { it.phoneKey == existing.phoneKey }
    }

    fun deleteAlias(phoneKey: String): Boolean {
        val rows = dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_QUICK_ALIASES,
            "phone_key = ?",
            arrayOf(phoneKey),
        )
        if (rows > 0) refresh()
        return rows > 0
    }

    fun deleteAliasForNumber(rawNumber: String?, defaultCountryIso: String = "US"): Boolean {
        val match = lookupAliasForNumber(rawNumber, defaultCountryIso) ?: return false
        return deleteAlias(match.phoneKey)
    }

    fun restoreAliases(aliases: List<QuickAlias>): Int {
        if (aliases.isEmpty()) return 0
        val db = dbHelper.writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            for (alias in aliases) {
                val cleanNumber = alias.displayNumber.trim()
                val cleanName = alias.aliasName.trim()
                if (cleanNumber.isEmpty() || cleanName.isEmpty()) continue
                val key = alias.phoneKey.trim().ifEmpty {
                    PhoneNumberNormalizer.normalizeLookupKey(cleanNumber).ifEmpty { cleanNumber }
                }
                val values = ContentValues().apply {
                    put("phone_key", key)
                    put("display_number", cleanNumber)
                    put("alias_name", cleanName)
                    put("reminder_cadence", alias.reminderCadence.name)
                    if (alias.nextRemindAtMillis != null && alias.reminderCadence != QuickAliasReminderCadence.NONE) {
                        put("next_remind_at_millis", alias.nextRemindAtMillis)
                    } else {
                        putNull("next_remind_at_millis")
                    }
                    put("created_at_millis", alias.createdAtMillis)
                    put("updated_at_millis", alias.updatedAtMillis)
                }
                if (db.upsertUnlessLocalIsNewer(AppDatabaseHelper.TABLE_QUICK_ALIASES, "phone_key", values)) {
                    inserted++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (inserted > 0) refresh()
        return inserted
    }

    private fun readAllFromDb(): List<QuickAlias> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<QuickAlias>()
        db.rawQuery(
            """
            SELECT phone_key, display_number, alias_name, reminder_cadence, next_remind_at_millis, created_at_millis, updated_at_millis
            FROM ${AppDatabaseHelper.TABLE_QUICK_ALIASES}
            ORDER BY updated_at_millis DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val cadenceName = cursor.getString(3)
                val cadence = QuickAliasReminderCadence.entries.firstOrNull { it.name == cadenceName }
                    ?: QuickAliasReminderCadence.MONTHLY
                val nextRemind = if (cursor.isNull(4)) null else cursor.getLong(4)
                list.add(
                    QuickAlias(
                        phoneKey = cursor.getString(0),
                        displayNumber = cursor.getString(1),
                        aliasName = cursor.getString(2),
                        reminderCadence = cadence,
                        nextRemindAtMillis = nextRemind,
                        createdAtMillis = cursor.getLong(5),
                        updatedAtMillis = cursor.getLong(6),
                    ),
                )
            }
        }
        return list
    }
}
