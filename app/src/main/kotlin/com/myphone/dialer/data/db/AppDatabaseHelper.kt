package com.myphone.dialer.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class AppDatabaseHelper(
    context: Context,
    dbName: String? = DEFAULT_DB_NAME,
) : SQLiteOpenHelper(context, dbName, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_BLOCK_RULES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                raw_pattern TEXT NOT NULL,
                normalized_pattern TEXT NOT NULL UNIQUE,
                kind TEXT NOT NULL,
                label TEXT NOT NULL DEFAULT '',
                enabled INTEGER NOT NULL DEFAULT 1,
                match_count INTEGER NOT NULL DEFAULT 0,
                created_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_block_rules_norm ON $TABLE_BLOCK_RULES(normalized_pattern)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_BLOCKED_LOGS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                raw_number TEXT NOT NULL,
                normalized_number TEXT NOT NULL,
                matched_rule_id INTEGER,
                matched_pattern TEXT,
                reason TEXT NOT NULL,
                timestamp_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_blocked_logs_ts ON $TABLE_BLOCKED_LOGS(timestamp_millis DESC)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_LOCAL_CONTACTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                display_name TEXT NOT NULL,
                phone_number TEXT NOT NULL,
                number_type TEXT NOT NULL DEFAULT 'Mobile',
                is_favorite INTEGER NOT NULL DEFAULT 0,
                email TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT '',
                created_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_local_contacts_name ON $TABLE_LOCAL_CONTACTS(display_name)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_LOCAL_CALL_LOGS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                number TEXT NOT NULL,
                cached_name TEXT,
                call_type TEXT NOT NULL,
                timestamp_millis INTEGER NOT NULL,
                duration_seconds INTEGER NOT NULL DEFAULT 0,
                block_reason_label TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_local_call_logs_ts ON $TABLE_LOCAL_CALL_LOGS(timestamp_millis DESC)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_LOCAL_VOICEMAILS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                number TEXT NOT NULL,
                sender_name TEXT,
                timestamp_millis INTEGER NOT NULL,
                duration_seconds INTEGER NOT NULL DEFAULT 0,
                transcription TEXT NOT NULL DEFAULT '',
                is_read INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    companion object {
        const val DEFAULT_DB_NAME = "myphone_dialer.db"
        const val DATABASE_VERSION = 1

        const val TABLE_BLOCK_RULES = "block_rules"
        const val TABLE_BLOCKED_LOGS = "blocked_call_logs"
        const val TABLE_LOCAL_CONTACTS = "local_contacts"
        const val TABLE_LOCAL_CALL_LOGS = "local_call_logs"
        const val TABLE_LOCAL_VOICEMAILS = "local_voicemails"
    }
}
