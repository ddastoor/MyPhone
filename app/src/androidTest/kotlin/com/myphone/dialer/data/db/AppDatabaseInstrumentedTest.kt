package com.myphone.dialer.data.db

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented tests verifying [AppDatabaseHelper] directly against the real Android SQLite engine.
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseInstrumentedTest {

    @Test
    fun inMemoryDatabaseCreatesAllTablesAndCurrentSchemaColumns() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        AppDatabaseHelper(context, dbName = null).use { helper ->
            val db = helper.writableDatabase
            val tables = readTableNames(db)
            val expectedTables = setOf(
                AppDatabaseHelper.TABLE_BLOCK_RULES,
                AppDatabaseHelper.TABLE_BLOCKED_LOGS,
                AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS,
                AppDatabaseHelper.TABLE_LOCAL_VOICEMAILS,
                AppDatabaseHelper.TABLE_IVR_SHORTCUTS,
                AppDatabaseHelper.TABLE_CALL_NOTES,
                AppDatabaseHelper.TABLE_SPEED_DIALS,
                AppDatabaseHelper.TABLE_PREFERRED_SIMS,
                AppDatabaseHelper.TABLE_SPAM_REPUTATION,
                AppDatabaseHelper.TABLE_CALLBACK_REMINDERS,
                AppDatabaseHelper.TABLE_STAY_IN_TOUCH_CADENCES,
                AppDatabaseHelper.TABLE_CONTACT_UPI_IDS,
                AppDatabaseHelper.TABLE_CONTACT_TAGS,
                AppDatabaseHelper.TABLE_VOICE_CALL_NOTES,
                AppDatabaseHelper.TABLE_STARRED_CALLS,
                AppDatabaseHelper.TABLE_PAYMENT_LEDGER,
                AppDatabaseHelper.TABLE_DISMISSED_UNSAVED_NUDGES,
                AppDatabaseHelper.TABLE_QUICK_SNIPPETS,
                AppDatabaseHelper.TABLE_TALKING_POINTS,
                AppDatabaseHelper.TABLE_CONTACT_CALL_PREFS,
                AppDatabaseHelper.TABLE_QUICK_ALIASES,
                AppDatabaseHelper.TABLE_TEMP_ALLOWLIST,
            )
            assertTrue("Expected all 23 tables, missing: ${expectedTables - tables}", tables.containsAll(expectedTables))

            val reminderColumns = readColumnNames(db, AppDatabaseHelper.TABLE_CALLBACK_REMINDERS)
            assertTrue(reminderColumns.contains("recurrence"))

            val voiceColumns = readColumnNames(db, AppDatabaseHelper.TABLE_VOICE_CALL_NOTES)
            assertTrue(voiceColumns.contains("call_log_id"))
            assertTrue(voiceColumns.contains("call_timestamp_millis"))

            val contactColumns = readColumnNames(db, AppDatabaseHelper.TABLE_LOCAL_CONTACTS)
            assertTrue(contactColumns.containsAll(setOf("expires_at_millis", "postal_address", "birthday", "anniversary")))

            val callLogColumns = readColumnNames(db, AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS)
            assertTrue(callLogColumns.contains("sim_label"))

            val blockRuleColumns = readColumnNames(db, AppDatabaseHelper.TABLE_BLOCK_RULES)
            assertTrue(blockRuleColumns.contains("expires_at_millis"))
        }
    }

    @Test
    fun upgradeFromLegacyV5VoiceNotesPreservesExistingRowsAndAddsPerCallColumns() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = SQLiteDatabase.create(null)
        try {
            db.execSQL(
                """
                CREATE TABLE ${AppDatabaseHelper.TABLE_VOICE_CALL_NOTES} (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    normalized_number TEXT NOT NULL,
                    file_path TEXT NOT NULL,
                    duration_seconds INTEGER NOT NULL DEFAULT 0,
                    created_at_millis INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.insertOrThrow(
                AppDatabaseHelper.TABLE_VOICE_CALL_NOTES,
                null,
                ContentValues().apply {
                    put("normalized_number", "+919820011223")
                    put("file_path", "/data/user/0/com.myphone.dialer/files/memo_legacy.m4a")
                    put("duration_seconds", 12)
                    put("created_at_millis", 1_700_000_000_000L)
                },
            )

            AppDatabaseHelper(context, dbName = null).use { helper ->
                helper.onUpgrade(db, oldVersion = 5, newVersion = AppDatabaseHelper.DATABASE_VERSION)
            }

            val voiceColumns = readColumnNames(db, AppDatabaseHelper.TABLE_VOICE_CALL_NOTES)
            assertTrue(voiceColumns.contains("call_log_id"))
            assertTrue(voiceColumns.contains("call_timestamp_millis"))

            val newRowId = db.insertOrThrow(
                AppDatabaseHelper.TABLE_VOICE_CALL_NOTES,
                null,
                ContentValues().apply {
                    put("normalized_number", "+919820011223")
                    put("file_path", "/data/user/0/com.myphone.dialer/files/memo_v6.m4a")
                    put("duration_seconds", 9)
                    put("created_at_millis", 1_700_000_120_000L)
                    put("call_log_id", 42L)
                    put("call_timestamp_millis", 1_700_000_100_000L)
                },
            )
            assertTrue(newRowId > 0L)

            db.rawQuery(
                "SELECT file_path, call_log_id FROM ${AppDatabaseHelper.TABLE_VOICE_CALL_NOTES} ORDER BY id ASC",
                null,
            ).use { cursor ->
                assertEquals(2, cursor.count)
                assertTrue(cursor.moveToFirst())
                assertEquals("/data/user/0/com.myphone.dialer/files/memo_legacy.m4a", cursor.getString(0))
                assertTrue(cursor.isNull(1))
                assertTrue(cursor.moveToNext())
                assertEquals("/data/user/0/com.myphone.dialer/files/memo_v6.m4a", cursor.getString(0))
                assertEquals(42L, cursor.getLong(1))
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun uniqueConstraintsEnforcedForBlockRulesAndContactTags() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        AppDatabaseHelper(context, dbName = null).use { helper ->
            val db = helper.writableDatabase
            val ruleValues = ContentValues().apply {
                put("raw_pattern", "+91140*")
                put("normalized_pattern", "+91140*")
                put("kind", "WILDCARD")
                put("label", "Telemarketer")
                put("enabled", 1)
                put("match_count", 0)
                put("created_at_millis", 1_700_000_000_000L)
            }
            assertTrue(db.insertOrThrow(AppDatabaseHelper.TABLE_BLOCK_RULES, null, ruleValues) > 0L)
            try {
                db.insertOrThrow(AppDatabaseHelper.TABLE_BLOCK_RULES, null, ruleValues)
                fail("Expected SQLiteConstraintException for duplicate normalized_pattern")
            } catch (_: SQLiteConstraintException) {
                // Expected unique constraint enforcement
            }

            val tagValues = ContentValues().apply {
                put("phone_key", "+919820011223")
                put("raw_number", "+91 98200 11223")
                put("tag", "VIP")
                put("created_at_millis", 1_700_000_000_000L)
            }
            assertTrue(db.insertOrThrow(AppDatabaseHelper.TABLE_CONTACT_TAGS, null, tagValues) > 0L)
            try {
                db.insertOrThrow(AppDatabaseHelper.TABLE_CONTACT_TAGS, null, tagValues)
                fail("Expected SQLiteConstraintException for duplicate (phone_key, tag)")
            } catch (_: SQLiteConstraintException) {
                // Expected unique constraint enforcement
            }
        }
    }

    private fun readTableNames(db: SQLiteDatabase): Set<String> {
        val result = mutableSetOf<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { cursor ->
            while (cursor.moveToNext()) {
                result += cursor.getString(0)
            }
        }
        return result
    }

    private fun readColumnNames(db: SQLiteDatabase, tableName: String): Set<String> {
        val result = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info($tableName)", null).use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0) result += cursor.getString(nameIdx)
            }
        }
        return result
    }
}
