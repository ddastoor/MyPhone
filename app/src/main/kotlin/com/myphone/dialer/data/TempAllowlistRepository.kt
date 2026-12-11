package com.myphone.dialer.data

import android.content.ContentValues
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.data.db.upsertUnlessLocalIsNewer
import com.myphone.dialer.domain.blocking.PatternValidationResult
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.blocking.WildcardPhoneMatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import com.myphone.dialer.system.runCatchingLogged

enum class TempAllowlistDuration(
    val displayName: String,
) {
    TWO_HOURS("2 hours"),
    REST_OF_TODAY("Today"),
    TWENTY_FOUR_HOURS("24 hours");

    fun computeExpiresAtMillis(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long = when (this) {
        TWO_HOURS -> nowMillis + 2L * 3_600_000L
        TWENTY_FOUR_HOURS -> nowMillis + 24L * 3_600_000L
        REST_OF_TODAY -> {
            val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
            val endOfToday = nowZoned.toLocalDate().atTime(LocalTime.of(23, 59, 59)).atZone(zoneId)
                .toInstant().toEpochMilli()
            if (endOfToday > nowMillis + 15L * 60_000L) {
                endOfToday
            } else {
                nowMillis + 2L * 3_600_000L
            }
        }
    }
}

data class TempAllowlistEntry(
    val id: Long = 0L,
    val rawPattern: String,
    val normalizedPattern: String,
    val kind: RuleKind,
    val label: String = "",
    val breakThroughSilent: Boolean = true,
    val expiresAtMillis: Long,
    val createdAtMillis: Long = System.currentTimeMillis(),
) {
    fun isActive(nowMillis: Long = System.currentTimeMillis()): Boolean = expiresAtMillis > nowMillis

    fun remainingLabel(nowMillis: Long = System.currentTimeMillis()): String {
        val diffMillis = (expiresAtMillis - nowMillis).coerceAtLeast(0L)
        if (diffMillis <= 0L) return "Expired"
        val totalMinutes = ((diffMillis + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}m left"
            hours > 0 -> "${hours}h left"
            else -> "${mins}m left"
        }
    }
}

sealed interface AddTempAllowlistResult {
    data class Success(val entry: TempAllowlistEntry) : AddTempAllowlistResult
    data class ValidationError(val message: String) : AddTempAllowlistResult
}

class TempAllowlistRepository(
    private val dbHelper: AppDatabaseHelper,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val _entries = MutableStateFlow<List<TempAllowlistEntry>>(emptyList())
    val entriesFlow: StateFlow<List<TempAllowlistEntry>> = _entries.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh(nowMillis: Long = nowProvider()) {
        pruneExpiredInternal(nowMillis)
        _entries.value = readAllFromDb().filter { it.isActive(nowMillis) }
    }

    fun getAllActiveSnapshot(nowMillis: Long = nowProvider()): List<TempAllowlistEntry> =
        readAllFromDb().filter { it.isActive(nowMillis) }

    fun addEntry(
        rawPattern: String,
        label: String = "",
        breakThroughSilent: Boolean = true,
        expiresAtMillis: Long,
        nowMillis: Long = nowProvider(),
    ): AddTempAllowlistResult {
        val validation = validatePattern(rawPattern)
        if (validation is PatternValidationResult.Invalid) {
            return AddTempAllowlistResult.ValidationError(validation.errorMessage)
        }
        val valid = validation as PatternValidationResult.Valid
        if (expiresAtMillis <= nowMillis) {
            return AddTempAllowlistResult.ValidationError("Expiry time must be in the future.")
        }

        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("raw_pattern", rawPattern.trim())
            put("normalized_pattern", valid.normalizedPattern)
            put("kind", valid.kind.name)
            put("label", label.trim())
            put("break_through_silent", if (breakThroughSilent) 1 else 0)
            put("expires_at_millis", expiresAtMillis)
            put("created_at_millis", nowMillis)
        }
        val rowId = db.insertWithOnConflict(
            AppDatabaseHelper.TABLE_TEMP_ALLOWLIST,
            null,
            values,
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
        )
        if (rowId <= 0L) {
            return AddTempAllowlistResult.ValidationError("Failed to save temporary VIP pass.")
        }
        refresh(nowMillis)
        val saved = _entries.value.firstOrNull { it.normalizedPattern == valid.normalizedPattern }
            ?: TempAllowlistEntry(
                id = rowId,
                rawPattern = rawPattern.trim(),
                normalizedPattern = valid.normalizedPattern,
                kind = valid.kind,
                label = label.trim(),
                breakThroughSilent = breakThroughSilent,
                expiresAtMillis = expiresAtMillis,
                createdAtMillis = nowMillis,
            )
        return AddTempAllowlistResult.Success(saved)
    }

    fun deleteEntry(id: Long) {
        dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_TEMP_ALLOWLIST,
            "id = ?",
            arrayOf(id.toString()),
        )
        refresh()
    }

    fun findActiveMatch(
        rawNumber: String?,
        defaultCountryIso: String = "US",
        nowMillis: Long = nowProvider(),
    ): TempAllowlistEntry? {
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        if (sanitized.isEmpty()) return null
        val active = getAllActiveSnapshot(nowMillis)
        return active.firstOrNull { entry ->
            WildcardPhoneMatcher.matchesNormalizedPattern(
                normalizedPattern = entry.normalizedPattern,
                rawIncoming = rawNumber,
                defaultCountryIso = defaultCountryIso,
            )
        }
    }

    fun restoreEntries(entries: List<TempAllowlistEntry>, nowMillis: Long = nowProvider()): Int {
        if (entries.isEmpty()) return 0
        val db = dbHelper.writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            for (entry in entries) {
                if (entry.expiresAtMillis <= nowMillis) continue
                // Same rules as adding a pass by hand: at least 3 digits (no bare "*"), and no pass
                // from a backup file can last longer than the longest pass the app offers.
                val validation = validatePattern(entry.rawPattern)
                if (validation !is PatternValidationResult.Valid) continue
                val expiresAt = entry.expiresAtMillis.coerceAtMost(nowMillis + MAX_PASS_DURATION_MILLIS)
                val values = ContentValues().apply {
                    put("raw_pattern", entry.rawPattern.trim())
                    put("normalized_pattern", validation.normalizedPattern)
                    put("kind", validation.kind.name)
                    put("label", entry.label.trim())
                    put("break_through_silent", if (entry.breakThroughSilent) 1 else 0)
                    put("expires_at_millis", expiresAt)
                    put("created_at_millis", entry.createdAtMillis.coerceAtMost(nowMillis))
                }
                // A pass already on the phone that lasts longer is kept as it is.
                if (db.upsertUnlessLocalIsNewer(
                        table = AppDatabaseHelper.TABLE_TEMP_ALLOWLIST,
                        keyColumn = "normalized_pattern",
                        values = values,
                        timestampColumn = "expires_at_millis",
                    )
                ) {
                    inserted++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (inserted > 0) refresh(nowMillis)
        return inserted
    }

    private fun pruneExpiredInternal(nowMillis: Long) {
        runCatchingLogged {
            dbHelper.writableDatabase.delete(
                AppDatabaseHelper.TABLE_TEMP_ALLOWLIST,
                "expires_at_millis <= ?",
                arrayOf(nowMillis.toString()),
            )
        }
    }

    private fun readAllFromDb(): List<TempAllowlistEntry> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<TempAllowlistEntry>()
        db.rawQuery(
            """
            SELECT id, raw_pattern, normalized_pattern, kind, label, break_through_silent, expires_at_millis, created_at_millis
            FROM ${AppDatabaseHelper.TABLE_TEMP_ALLOWLIST}
            ORDER BY expires_at_millis ASC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val kind = RuleKind.entries.firstOrNull { it.name == cursor.getString(3) }
                    ?: RuleKind.EXACT
                list.add(
                    TempAllowlistEntry(
                        id = cursor.getLong(0),
                        rawPattern = cursor.getString(1),
                        normalizedPattern = cursor.getString(2),
                        kind = kind,
                        label = cursor.getString(4) ?: "",
                        breakThroughSilent = cursor.getInt(5) != 0,
                        expiresAtMillis = cursor.getLong(6),
                        createdAtMillis = cursor.getLong(7),
                    ),
                )
            }
        }
        return list
    }

    companion object {
        /** The longest pass the app can create (the "24 hours" option). */
        const val MAX_PASS_DURATION_MILLIS = 24L * 3_600_000L

        fun validatePattern(rawPattern: String): PatternValidationResult {
            val base = WildcardPhoneMatcher.validateAndNormalizePattern(rawPattern)
            if (base is PatternValidationResult.Invalid) return base
            val valid = base as PatternValidationResult.Valid
            val digitCount = valid.normalizedPattern.count { it in '0'..'9' }
            if (digitCount < 3) {
                return PatternValidationResult.Invalid(
                    "Enter at least 3 digits for a temporary VIP pass (e.g. 022* or +919820011223).",
                )
            }
            return valid
        }
    }
}
