package com.myphone.dialer.data

import android.content.ContentValues
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import com.myphone.dialer.system.runCatchingLogged

enum class CallbackReminderStatus {
    PENDING,
    COMPLETED,
    DISMISSED,
}

enum class CallbackReminderRecurrence(
    val displayName: String,
    val rrule: String?,
) {
    NONE("Once", null),
    DAILY("Daily", "FREQ=DAILY"),
    WEEKLY("Weekly", "FREQ=WEEKLY"),
    BIWEEKLY("Biweekly", "FREQ=WEEKLY;INTERVAL=2"),
    MONTHLY("Monthly", "FREQ=MONTHLY");

    /**
     * Next occurrence strictly after both the current fire time and now. Occurrences are counted from
     * [seriesAnchorMillis] (the series' original time), never from the last, possibly snoozed or
     * month-end-clamped fire time: a Jan 31 monthly series stays on the 31st (or the month's last
     * day) instead of drifting to the 28th, and a snooze moves only that one reminder.
     */
    fun computeNextOccurrenceMillis(
        currentRemindAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        seriesAnchorMillis: Long? = null,
    ): Long? {
        if (this == NONE) return null
        val anchor = Instant.ofEpochMilli(seriesAnchorMillis ?: currentRemindAtMillis).atZone(zoneId)
        val floorMillis = maxOf(currentRemindAtMillis, nowMillis)
        val floorDate = Instant.ofEpochMilli(floorMillis).atZone(zoneId).toLocalDate()
        val anchorDate = anchor.toLocalDate()
        // Jump close to the floor first so long-running daily series don't iterate thousands of times.
        val estimate = when (this) {
            NONE -> return null
            DAILY -> ChronoUnit.DAYS.between(anchorDate, floorDate)
            WEEKLY -> ChronoUnit.WEEKS.between(anchorDate, floorDate)
            BIWEEKLY -> ChronoUnit.WEEKS.between(anchorDate, floorDate) / 2
            MONTHLY -> ChronoUnit.MONTHS.between(anchorDate, floorDate)
        }
        var k = maxOf(1L, estimate - 1L)
        while (true) {
            val candidate = when (this) {
                NONE -> return null
                DAILY -> anchor.plusDays(k)
                WEEKLY -> anchor.plusWeeks(k)
                BIWEEKLY -> anchor.plusWeeks(2L * k)
                MONTHLY -> anchor.plusMonths(k)
            }.toInstant().toEpochMilli()
            if (candidate > floorMillis) return candidate
            k++
        }
    }
}

data class CallbackReminder(
    val id: Long,
    val phoneKey: String,
    val phoneNumber: String,
    val displayName: String = "",
    val noteText: String = "",
    val remindAtMillis: Long,
    val status: CallbackReminderStatus = CallbackReminderStatus.PENDING,
    val recurrence: CallbackReminderRecurrence = CallbackReminderRecurrence.NONE,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

class CallbackRemindersRepository(
    private val dbHelper: AppDatabaseHelper,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val _reminders = MutableStateFlow<List<CallbackReminder>>(emptyList())
    val remindersFlow: StateFlow<List<CallbackReminder>> = _reminders.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _reminders.value = readAllFromDb()
    }

    fun getAllRemindersSnapshot(): List<CallbackReminder> = readAllFromDb()

    fun getActiveRemindersSnapshot(): List<CallbackReminder> =
        readAllFromDb()
            .filter { it.status == CallbackReminderStatus.PENDING }
            .sortedBy { it.remindAtMillis }

    private fun readSeriesAnchorMillis(id: Long): Long? = runCatchingLogged {
        dbHelper.readableDatabase.rawQuery(
            "SELECT series_anchor_millis FROM ${AppDatabaseHelper.TABLE_CALLBACK_REMINDERS} WHERE id = ?",
            arrayOf(id.toString()),
        ).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
    }.getOrNull()

    fun getReminderById(id: Long): CallbackReminder? =
        readAllFromDb().firstOrNull { it.id == id }

    fun scheduleReminder(
        phoneNumber: String,
        displayName: String = "",
        noteText: String = "",
        remindAtMillis: Long,
        defaultCountryIso: String = "US",
        nowMillis: Long = nowProvider(),
        recurrence: CallbackReminderRecurrence = CallbackReminderRecurrence.NONE,
    ): CallbackReminder? {
        val cleanNumber = phoneNumber.trim()
        if (cleanNumber.isEmpty()) return null
        val phoneKey = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber, defaultCountryIso)
            .ifEmpty { cleanNumber }

        val values = ContentValues().apply {
            put("phone_key", phoneKey)
            put("display_number", cleanNumber)
            put("display_name", displayName.trim())
            put("note_text", noteText.trim())
            put("remind_at_millis", remindAtMillis)
            put("status", CallbackReminderStatus.PENDING.name)
            put("recurrence", recurrence.name)
            put("created_at_millis", nowMillis)
            put("updated_at_millis", nowMillis)
            put("series_anchor_millis", remindAtMillis)
        }
        val newId = dbHelper.writableDatabase.insert(
            AppDatabaseHelper.TABLE_CALLBACK_REMINDERS,
            null,
            values,
        )
        if (newId <= 0L) return null
        refresh()
        return getReminderById(newId)
    }

    fun snoozeReminder(
        reminderId: Long,
        snoozeMinutes: Int = 15,
        nowMillis: Long = nowProvider(),
    ): CallbackReminder? {
        val existing = getReminderById(reminderId) ?: return null
        val nextRemindAt = nowMillis + snoozeMinutes.coerceAtLeast(1) * 60_000L
        val anchor = readSeriesAnchorMillis(existing.id) ?: existing.remindAtMillis
        val values = ContentValues().apply {
            put("series_anchor_millis", anchor)
            put("remind_at_millis", nextRemindAt)
            put("status", CallbackReminderStatus.PENDING.name)
            put("updated_at_millis", nowMillis)
        }
        val rows = dbHelper.writableDatabase.update(
            AppDatabaseHelper.TABLE_CALLBACK_REMINDERS,
            values,
            "id = ?",
            arrayOf(existing.id.toString()),
        )
        if (rows <= 0) return null
        refresh()
        return getReminderById(reminderId)
    }

    fun markCompleted(
        reminderId: Long,
        nowMillis: Long = nowProvider(),
    ): Boolean {
        val values = ContentValues().apply {
            put("status", CallbackReminderStatus.COMPLETED.name)
            put("updated_at_millis", nowMillis)
        }
        val rows = dbHelper.writableDatabase.update(
            AppDatabaseHelper.TABLE_CALLBACK_REMINDERS,
            values,
            "id = ?",
            arrayOf(reminderId.toString()),
        )
        if (rows > 0) refresh()
        return rows > 0
    }

    /**
     * Completes a one-shot reminder or advances a recurring reminder to its next occurrence.
     * Returns the updated [CallbackReminder] when advanced (so callers can re-schedule the alarm),
     * or null when completed permanently.
     */
    fun completeOrAdvanceReminder(
        reminderId: Long,
        nowMillis: Long = nowProvider(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CallbackReminder? {
        val existing = getReminderById(reminderId) ?: return null
        val anchor = readSeriesAnchorMillis(existing.id) ?: existing.remindAtMillis
        val nextAt = existing.recurrence.computeNextOccurrenceMillis(
            currentRemindAtMillis = existing.remindAtMillis,
            nowMillis = nowMillis,
            zoneId = zoneId,
            seriesAnchorMillis = anchor,
        )
        if (nextAt != null) {
            val values = ContentValues().apply {
                put("series_anchor_millis", anchor)
                put("remind_at_millis", nextAt)
                put("status", CallbackReminderStatus.PENDING.name)
                put("updated_at_millis", nowMillis)
            }
            val rows = dbHelper.writableDatabase.update(
                AppDatabaseHelper.TABLE_CALLBACK_REMINDERS,
                values,
                "id = ?",
                arrayOf(reminderId.toString()),
            )
            if (rows > 0) {
                refresh()
                return getReminderById(reminderId)
            }
            return null
        }
        markCompleted(reminderId, nowMillis)
        return null
    }

    /**
     * Dismisses a one-shot reminder or advances a recurring reminder to its next occurrence.
     */
    fun dismissOrAdvanceReminder(
        reminderId: Long,
        nowMillis: Long = nowProvider(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CallbackReminder? {
        val existing = getReminderById(reminderId) ?: return null
        val anchor = readSeriesAnchorMillis(existing.id) ?: existing.remindAtMillis
        val nextAt = existing.recurrence.computeNextOccurrenceMillis(
            currentRemindAtMillis = existing.remindAtMillis,
            nowMillis = nowMillis,
            zoneId = zoneId,
            seriesAnchorMillis = anchor,
        )
        if (nextAt != null) {
            val values = ContentValues().apply {
                put("series_anchor_millis", anchor)
                put("remind_at_millis", nextAt)
                put("status", CallbackReminderStatus.PENDING.name)
                put("updated_at_millis", nowMillis)
            }
            val rows = dbHelper.writableDatabase.update(
                AppDatabaseHelper.TABLE_CALLBACK_REMINDERS,
                values,
                "id = ?",
                arrayOf(reminderId.toString()),
            )
            if (rows > 0) {
                refresh()
                return getReminderById(reminderId)
            }
            return null
        }
        dismissReminder(reminderId, nowMillis)
        return null
    }

    fun dismissReminder(
        reminderId: Long,
        nowMillis: Long = nowProvider(),
    ): Boolean {
        val values = ContentValues().apply {
            put("status", CallbackReminderStatus.DISMISSED.name)
            put("updated_at_millis", nowMillis)
        }
        val rows = dbHelper.writableDatabase.update(
            AppDatabaseHelper.TABLE_CALLBACK_REMINDERS,
            values,
            "id = ?",
            arrayOf(reminderId.toString()),
        )
        if (rows > 0) refresh()
        return rows > 0
    }

    fun deleteReminder(reminderId: Long) {
        dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_CALLBACK_REMINDERS,
            "id = ?",
            arrayOf(reminderId.toString()),
        )
        refresh()
    }

    fun restoreReminders(reminders: List<CallbackReminder>) {
        if (reminders.isEmpty()) return
        val existing = readAllFromDb()
        val existingSignatures = existing.map {
            Triple(it.phoneKey, it.remindAtMillis, it.noteText.trim())
        }.toMutableSet()
        // A repeating or snoozed reminder has moved on since the backup, so its time no longer
        // matches; the number plus the moment it was created still identifies the same reminder.
        val existingIdentities = existing
            .filter { it.createdAtMillis > 0L }
            .map { it.phoneKey to it.createdAtMillis }
            .toMutableSet()

        val db = dbHelper.writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            for (r in reminders) {
                val cleanNumber = r.phoneNumber.trim()
                if (cleanNumber.isEmpty()) continue
                val key = r.phoneKey.trim().ifEmpty {
                    PhoneNumberNormalizer.normalizeLookupKey(cleanNumber).ifEmpty { cleanNumber }
                }
                val sig = Triple(key, r.remindAtMillis, r.noteText.trim())
                if (sig in existingSignatures) continue
                val identity = key to r.createdAtMillis
                if (r.createdAtMillis > 0L && identity in existingIdentities) continue
                val values = ContentValues().apply {
                    put("phone_key", key)
                    put("display_number", cleanNumber)
                    put("display_name", r.displayName.trim())
                    put("note_text", r.noteText.trim())
                    put("remind_at_millis", r.remindAtMillis)
                    put("status", r.status.name)
                    put("recurrence", r.recurrence.name)
                    put("created_at_millis", r.createdAtMillis)
                    put("updated_at_millis", r.updatedAtMillis)
                    put("series_anchor_millis", r.remindAtMillis)
                }
                if (db.insert(AppDatabaseHelper.TABLE_CALLBACK_REMINDERS, null, values) > 0L) {
                    existingSignatures.add(sig)
                    if (r.createdAtMillis > 0L) existingIdentities.add(identity)
                    inserted++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (inserted > 0) {
            refresh()
        }
    }

    private fun readAllFromDb(): List<CallbackReminder> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<CallbackReminder>()
        db.rawQuery(
            """
            SELECT id, phone_key, display_number, display_name, note_text, remind_at_millis, status, created_at_millis, updated_at_millis, recurrence
            FROM ${AppDatabaseHelper.TABLE_CALLBACK_REMINDERS}
            ORDER BY remind_at_millis ASC, id DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val statusName = cursor.getString(6)
                val status = CallbackReminderStatus.entries.firstOrNull { it.name == statusName }
                    ?: CallbackReminderStatus.PENDING
                val recurrenceName = cursor.getString(9)
                val recurrence = CallbackReminderRecurrence.entries.firstOrNull { it.name == recurrenceName }
                    ?: CallbackReminderRecurrence.NONE
                list.add(
                    CallbackReminder(
                        id = cursor.getLong(0),
                        phoneKey = cursor.getString(1),
                        phoneNumber = cursor.getString(2),
                        displayName = cursor.getString(3) ?: "",
                        noteText = cursor.getString(4) ?: "",
                        remindAtMillis = cursor.getLong(5),
                        status = status,
                        recurrence = recurrence,
                        createdAtMillis = cursor.getLong(7),
                        updatedAtMillis = cursor.getLong(8),
                    )
                )
            }
        }
        return list
    }
}
