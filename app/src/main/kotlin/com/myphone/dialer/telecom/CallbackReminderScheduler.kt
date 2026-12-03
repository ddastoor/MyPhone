package com.myphone.dialer.telecom

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.myphone.dialer.data.CallbackReminder

/**
 * Schedules and cancels callback reminder alarms safely across Android 10–16+ without requiring
 * `SCHEDULE_EXACT_ALARM` permission (falls back to `setAndAllowWhileIdle`).
 */
object CallbackReminderScheduler {

    fun schedule(context: Context, reminder: CallbackReminder): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        val pendingIntent = buildPendingIntent(
            context = context,
            reminderId = reminder.id,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return false

        val triggerAt = reminder.remindAtMillis.coerceAtLeast(System.currentTimeMillis() + 1_000L)
        return runCatching {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
            } else {
                true
            }
            if (canExact) {
                runCatching {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAt,
                        pendingIntent,
                    )
                }.onFailure {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAt,
                        pendingIntent,
                    )
                }
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent,
                )
            }
            true
        }.getOrDefault(false)
    }

    fun cancel(context: Context, reminderId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = buildPendingIntent(
            context = context,
            reminderId = reminderId,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        runCatching { alarmManager.cancel(pendingIntent) }
        runCatching { pendingIntent.cancel() }
    }

    private fun buildPendingIntent(
        context: Context,
        reminderId: Long,
        flags: Int,
    ): PendingIntent? {
        val intent = Intent(context, CallbackReminderReceiver::class.java).apply {
            action = CallbackReminderReceiver.ACTION_TRIGGER_REMINDER
            putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            flags,
        )
    }
}
