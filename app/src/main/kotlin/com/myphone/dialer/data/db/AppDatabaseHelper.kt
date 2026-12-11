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

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_IVR_SHORTCUTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                phone_key TEXT NOT NULL,
                display_number TEXT NOT NULL,
                label TEXT NOT NULL,
                dtmf_sequence TEXT NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                created_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_ivr_shortcuts_phone ON $TABLE_IVR_SHORTCUTS(phone_key)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_CALL_NOTES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                call_log_id INTEGER,
                session_key TEXT,
                phone_key TEXT NOT NULL,
                display_number TEXT NOT NULL,
                note_text TEXT NOT NULL,
                call_timestamp_millis INTEGER NOT NULL,
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_call_notes_call_id ON $TABLE_CALL_NOTES(call_log_id)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_call_notes_phone ON $TABLE_CALL_NOTES(phone_key)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_call_notes_ts ON $TABLE_CALL_NOTES(call_timestamp_millis DESC)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_SPEED_DIALS (
                digit INTEGER PRIMARY KEY,
                phone_number TEXT NOT NULL,
                display_label TEXT NOT NULL DEFAULT '',
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PREFERRED_SIMS (
                phone_key TEXT PRIMARY KEY,
                display_number TEXT NOT NULL,
                account_id TEXT NOT NULL,
                component_name TEXT NOT NULL,
                sim_label TEXT NOT NULL,
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_SPAM_REPUTATION (
                phone_key TEXT PRIMARY KEY,
                display_number TEXT NOT NULL,
                verdict TEXT NOT NULL,
                category TEXT NOT NULL DEFAULT 'NONE',
                reason TEXT NOT NULL DEFAULT '',
                report_count INTEGER NOT NULL DEFAULT 1,
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_spam_reputation_verdict ON $TABLE_SPAM_REPUTATION(verdict)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_CALLBACK_REMINDERS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                phone_key TEXT NOT NULL,
                display_number TEXT NOT NULL,
                display_name TEXT NOT NULL DEFAULT '',
                note_text TEXT NOT NULL DEFAULT '',
                remind_at_millis INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'PENDING',
                recurrence TEXT NOT NULL DEFAULT 'NONE',
                created_at_millis INTEGER NOT NULL,
                updated_at_millis INTEGER NOT NULL,
                series_anchor_millis INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_callback_reminders_status_ts ON $TABLE_CALLBACK_REMINDERS(status, remind_at_millis ASC)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_STAY_IN_TOUCH_CADENCES (
                contact_key TEXT PRIMARY KEY,
                display_name TEXT NOT NULL DEFAULT '',
                phone_number TEXT NOT NULL DEFAULT '',
                cadence_days INTEGER NOT NULL,
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_CONTACT_UPI_IDS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                phone_key TEXT NOT NULL UNIQUE,
                raw_number TEXT NOT NULL,
                upi_id TEXT NOT NULL,
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_contact_upi_ids_key ON $TABLE_CONTACT_UPI_IDS(phone_key)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_CONTACT_TAGS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                phone_key TEXT NOT NULL,
                raw_number TEXT NOT NULL,
                tag TEXT NOT NULL,
                created_at_millis INTEGER NOT NULL,
                UNIQUE(phone_key, tag)
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_contact_tags_key ON $TABLE_CONTACT_TAGS(phone_key)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_contact_tags_tag ON $TABLE_CONTACT_TAGS(tag)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_VOICE_CALL_NOTES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                normalized_number TEXT NOT NULL,
                file_path TEXT NOT NULL,
                duration_seconds INTEGER NOT NULL DEFAULT 0,
                created_at_millis INTEGER NOT NULL,
                call_log_id INTEGER,
                call_timestamp_millis INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_voice_call_notes_num ON $TABLE_VOICE_CALL_NOTES(normalized_number, created_at_millis DESC)"
        )
        ensureColumnExists(db, TABLE_VOICE_CALL_NOTES, "call_log_id", "INTEGER")
        ensureColumnExists(db, TABLE_VOICE_CALL_NOTES, "call_timestamp_millis", "INTEGER")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_voice_call_notes_call_id ON $TABLE_VOICE_CALL_NOTES(call_log_id)"
        )

        ensureColumnExists(db, TABLE_LOCAL_CALL_LOGS, "sim_label", "TEXT")
        ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "expires_at_millis", "INTEGER")
        ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "postal_address", "TEXT")
        ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "birthday", "TEXT")
        ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "anniversary", "TEXT")
        ensureColumnExists(db, TABLE_BLOCK_RULES, "expires_at_millis", "INTEGER")
        ensureColumnExists(db, TABLE_CALLBACK_REMINDERS, "recurrence", "TEXT NOT NULL DEFAULT 'NONE'")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_STARRED_CALLS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                call_log_id INTEGER,
                normalized_number TEXT NOT NULL,
                call_timestamp_millis INTEGER NOT NULL,
                created_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_starred_calls_call_id ON $TABLE_STARRED_CALLS(call_log_id)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_starred_calls_num_ts ON $TABLE_STARRED_CALLS(normalized_number, call_timestamp_millis DESC)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PAYMENT_LEDGER (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                phone_key TEXT NOT NULL,
                display_name TEXT NOT NULL DEFAULT '',
                raw_number TEXT NOT NULL DEFAULT '',
                amount_text TEXT NOT NULL,
                amount_value REAL NOT NULL DEFAULT 0.0,
                currency_symbol TEXT NOT NULL DEFAULT '₹',
                note TEXT NOT NULL DEFAULT '',
                upi_app_label TEXT NOT NULL DEFAULT '',
                paid_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_payment_ledger_phone ON $TABLE_PAYMENT_LEDGER(phone_key, paid_at_millis DESC)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DISMISSED_UNSAVED_NUDGES (
                phone_key TEXT PRIMARY KEY,
                dismissed_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_QUICK_SNIPPETS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                label TEXT NOT NULL,
                value TEXT NOT NULL,
                sensitive INTEGER NOT NULL DEFAULT 1,
                sort_order INTEGER NOT NULL DEFAULT 0,
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_TALKING_POINTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                phone_key TEXT NOT NULL,
                text TEXT NOT NULL,
                checked INTEGER NOT NULL DEFAULT 0,
                created_at_millis INTEGER NOT NULL,
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_talking_points_phone ON $TABLE_TALKING_POINTS(phone_key, checked, created_at_millis ASC)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_CONTACT_CALL_PREFS (
                target_key TEXT PRIMARY KEY,
                start_muted INTEGER NOT NULL DEFAULT 0,
                vibration_pattern TEXT NOT NULL DEFAULT 'DEFAULT',
                ringtone_uri TEXT NOT NULL DEFAULT '',
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_QUICK_ALIASES (
                phone_key TEXT PRIMARY KEY,
                display_number TEXT NOT NULL,
                alias_name TEXT NOT NULL,
                reminder_cadence TEXT NOT NULL DEFAULT 'MONTHLY',
                next_remind_at_millis INTEGER,
                created_at_millis INTEGER NOT NULL,
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_quick_aliases_remind ON $TABLE_QUICK_ALIASES(next_remind_at_millis)"
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_TEMP_ALLOWLIST (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                raw_pattern TEXT NOT NULL,
                normalized_pattern TEXT NOT NULL UNIQUE,
                kind TEXT NOT NULL,
                label TEXT NOT NULL DEFAULT '',
                break_through_silent INTEGER NOT NULL DEFAULT 1,
                expires_at_millis INTEGER NOT NULL,
                created_at_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_temp_allowlist_exp ON $TABLE_TEMP_ALLOWLIST(expires_at_millis)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
        ensureColumnExists(db, TABLE_LOCAL_CALL_LOGS, "sim_label", "TEXT")
        ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "expires_at_millis", "INTEGER")
        ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "postal_address", "TEXT")
        ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "birthday", "TEXT")
        ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "anniversary", "TEXT")
        ensureColumnExists(db, TABLE_BLOCK_RULES, "expires_at_millis", "INTEGER")
        ensureColumnExists(db, TABLE_CALLBACK_REMINDERS, "recurrence", "TEXT NOT NULL DEFAULT 'NONE'")
        ensureColumnExists(db, TABLE_CALLBACK_REMINDERS, "series_anchor_millis", "INTEGER")
        ensureColumnExists(db, TABLE_VOICE_CALL_NOTES, "call_log_id", "INTEGER")
        ensureColumnExists(db, TABLE_VOICE_CALL_NOTES, "call_timestamp_millis", "INTEGER")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_voice_call_notes_call_id ON $TABLE_VOICE_CALL_NOTES(call_log_id)"
        )
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if (!db.isReadOnly) {
            ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "postal_address", "TEXT")
            ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "birthday", "TEXT")
            ensureColumnExists(db, TABLE_LOCAL_CONTACTS, "anniversary", "TEXT")
            ensureColumnExists(db, TABLE_CALLBACK_REMINDERS, "recurrence", "TEXT NOT NULL DEFAULT 'NONE'")
            ensureColumnExists(db, TABLE_CALLBACK_REMINDERS, "series_anchor_millis", "INTEGER")
            ensureColumnExists(db, TABLE_VOICE_CALL_NOTES, "call_log_id", "INTEGER")
            ensureColumnExists(db, TABLE_VOICE_CALL_NOTES, "call_timestamp_millis", "INTEGER")
        }
    }

    private fun ensureColumnExists(
        db: SQLiteDatabase,
        tableName: String,
        columnName: String,
        columnType: String,
    ) {
        var exists = false
        db.rawQuery("PRAGMA table_info($tableName)", null).use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0 && cursor.getString(nameIdx) == columnName) {
                    exists = true
                    break
                }
            }
        }
        if (!exists) {
            db.execSQL("ALTER TABLE $tableName ADD COLUMN $columnName $columnType")
        }
    }

    companion object {
        const val DEFAULT_DB_NAME = "myphone_dialer.db"
        const val DATABASE_VERSION = 9

        const val TABLE_BLOCK_RULES = "block_rules"
        const val TABLE_BLOCKED_LOGS = "blocked_call_logs"
        const val TABLE_LOCAL_CONTACTS = "local_contacts"
        const val TABLE_LOCAL_CALL_LOGS = "local_call_logs"
        const val TABLE_LOCAL_VOICEMAILS = "local_voicemails"
        const val TABLE_IVR_SHORTCUTS = "ivr_shortcuts"
        const val TABLE_CALL_NOTES = "call_notes"
        const val TABLE_SPEED_DIALS = "speed_dials"
        const val TABLE_PREFERRED_SIMS = "preferred_sim_accounts"
        const val TABLE_SPAM_REPUTATION = "spam_reputation"
        const val TABLE_CALLBACK_REMINDERS = "callback_reminders"
        const val TABLE_STAY_IN_TOUCH_CADENCES = "stay_in_touch_cadences"
        const val TABLE_CONTACT_UPI_IDS = "contact_upi_ids"
        const val TABLE_CONTACT_TAGS = "contact_tags"
        const val TABLE_VOICE_CALL_NOTES = "voice_call_notes"
        const val TABLE_STARRED_CALLS = "starred_calls"
        const val TABLE_PAYMENT_LEDGER = "payment_ledger"
        const val TABLE_DISMISSED_UNSAVED_NUDGES = "dismissed_unsaved_nudges"
        const val TABLE_QUICK_SNIPPETS = "quick_snippets"
        const val TABLE_TALKING_POINTS = "talking_points"
        const val TABLE_CONTACT_CALL_PREFS = "contact_call_prefs"
        const val TABLE_QUICK_ALIASES = "quick_aliases"
        const val TABLE_TEMP_ALLOWLIST = "temp_allowlist"
    }
}
