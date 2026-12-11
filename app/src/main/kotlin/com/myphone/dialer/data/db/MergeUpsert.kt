package com.myphone.dialer.data.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase

/**
 * Writes a row restored from a Vault backup without rolling back newer data on the phone.
 *
 * The row is inserted when no row has the same [keyColumn] value. An existing row is overwritten
 * only when the backup's [timestampColumn] is not older than the stored one, so a number the user
 * marked "Not spam", or a UPI ID they corrected, after the backup was made stays as it is.
 *
 * Returns true when the row was written.
 */
internal fun SQLiteDatabase.upsertUnlessLocalIsNewer(
    table: String,
    keyColumn: String,
    values: ContentValues,
    timestampColumn: String = "updated_at_millis",
): Boolean {
    val key = values.getAsString(keyColumn) ?: return false
    val incomingUpdatedAt = values.getAsLong(timestampColumn) ?: 0L
    val localUpdatedAt = rawQuery(
        "SELECT $timestampColumn FROM $table WHERE $keyColumn = ? LIMIT 1",
        arrayOf(key),
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
    if (localUpdatedAt != null && incomingUpdatedAt < localUpdatedAt) return false
    return insertWithOnConflict(table, null, values, SQLiteDatabase.CONFLICT_REPLACE) >= 0L
}
