package com.myphone.dialer.telecom

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import com.myphone.dialer.MainActivity
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.CallbackReminderStatus
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.ui.PhoneTab
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import com.myphone.dialer.system.runCatchingLogged

/**
 * Schedules, syncs, and dispatches callback reminder alerts reliably across Android 10–16+.
 */
object CallbackReminderScheduler {

    const val ALERT_PREFS_NAME = "myphone_callback_reminder_alerts"
    const val DEFAULT_OVERDUE_CATCHUP_WINDOW_MS = 12L * 3_600_000L

    // replay = 1: a reminder that falls due while the main screen isn't showing (during a call, app
    // in the background) still pops up when it comes back. The screen only shows it if that occurrence
    // is still pending, so a handled or snoozed one is not shown again.
    private val _dueReminderEvents = MutableSharedFlow<CallbackReminder>(
        replay = 1,
        extraBufferCapacity = 8,
    )
    val dueReminderEvents: SharedFlow<CallbackReminder> = _dueReminderEvents.asSharedFlow()

    /** Reminder occurrences already shown in the app (and dismissed): the replayed event skips them. */
    private val seenInApp = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private fun occurrenceKey(reminder: CallbackReminder) = "${reminder.id}@${reminder.remindAtMillis}"

    fun markSeenInApp(reminder: CallbackReminder) {
        seenInApp.add(occurrenceKey(reminder))
    }

    fun wasSeenInApp(reminder: CallbackReminder): Boolean = occurrenceKey(reminder) in seenInApp

    internal fun clearSeenInApp() = seenInApp.clear()

    fun hasAlerted(
        context: Context,
        reminderId: Long,
        remindAtMillis: Long,
    ): Boolean {
        val prefs = context.getSharedPreferences(ALERT_PREFS_NAME, Context.MODE_PRIVATE)
        val key = alertKey(reminderId)
        return prefs.contains(key) && prefs.getLong(key, Long.MIN_VALUE) == remindAtMillis
    }

    fun markAlerted(
        context: Context,
        reminderId: Long,
        remindAtMillis: Long,
    ) {
        val prefs = context.getSharedPreferences(ALERT_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(alertKey(reminderId), remindAtMillis).apply()
    }

    fun clearAlerted(
        context: Context,
        reminderId: Long,
    ) {
        val prefs = context.getSharedPreferences(ALERT_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(alertKey(reminderId)).apply()
    }

    fun dispatchReminderAlert(
        context: Context,
        reminder: CallbackReminder,
        forceNotify: Boolean = false,
    ): Boolean {
        if (reminder.status != CallbackReminderStatus.PENDING) return false
        if (!forceNotify && hasAlerted(context, reminder.id, reminder.remindAtMillis)) {
            return false
        }
        // Only count it as delivered when the notification can actually appear. With notifications
        // off (or this channel muted) it stays due, and MyPhone shows it when the app is opened.
        if (canShowReminderNotification(context)) {
            markAlerted(context, reminder.id, reminder.remindAtMillis)
        }
        CallNotificationManager.showCallbackReminderNotification(context, reminder)
        runCatchingLogged {
            val vibrator = context.getSystemService(Vibrator::class.java)
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0L, 250L, 120L, 250L), -1),
                )
            }
        }
        _dueReminderEvents.tryEmit(reminder)
        return true
    }

    internal fun canShowReminderNotification(context: Context): Boolean = runCatchingLogged {
        val manager = androidx.core.app.NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return@runCatchingLogged false
        CallNotificationManager.ensureChannels(context)
        val channel = context.getSystemService(android.app.NotificationManager::class.java)
            ?.getNotificationChannel(CallNotificationManager.CHANNEL_REMINDERS)
        channel == null || channel.importance != android.app.NotificationManager.IMPORTANCE_NONE
    }.getOrDefault(true)

    fun schedule(context: Context, reminder: CallbackReminder): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        val pendingIntent = buildPendingIntent(
            context = context,
            reminderId = reminder.id,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            remindAtMillis = reminder.remindAtMillis,
        ) ?: return false

        val showIntent = PendingIntent.getActivity(
            context,
            (reminder.id.toInt() and 0x3FFF) + 180_000,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, PhoneTab.RECENTS.name)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val triggerAt = reminder.remindAtMillis.coerceAtLeast(System.currentTimeMillis() + 1_000L)
        return runCatchingLogged {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatchingLogged { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
            } else {
                true
            }
            if (canExact) {
                runCatchingLogged {
                    alarmManager.setAlarmClock(
                        AlarmManager.AlarmClockInfo(triggerAt, showIntent),
                        pendingIntent,
                    )
                }.onFailure {
                    runCatchingLogged {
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

    fun syncPendingReminders(
        context: Context,
        repository: CallbackRemindersRepository,
        nowMillis: Long = System.currentTimeMillis(),
        maxOverdueCatchUpMillis: Long = DEFAULT_OVERDUE_CATCHUP_WINDOW_MS,
    ): Int {
        var syncedCount = 0
        for (reminder in repository.getActiveRemindersSnapshot()) {
            if (reminder.remindAtMillis > nowMillis) {
                if (schedule(context, reminder)) {
                    syncedCount++
                }
            } else {
                val withinCatchUp = !hasAlerted(context, reminder.id, reminder.remindAtMillis) &&
                    (nowMillis - reminder.remindAtMillis) <= maxOverdueCatchUpMillis
                if (withinCatchUp && dispatchReminderAlert(context, reminder)) {
                    syncedCount++
                }
                if (reminder.recurrence != com.myphone.dialer.data.CallbackReminderRecurrence.NONE) {
                    val nextRecurring = repository.completeOrAdvanceReminder(
                        reminderId = reminder.id,
                        nowMillis = nowMillis,
                    )
                    if (nextRecurring != null && schedule(context, nextRecurring)) {
                        syncedCount++
                    }
                }
            }
        }
        return syncedCount
    }

    fun cancel(context: Context, reminderId: Long) {
        clearAlerted(context, reminderId)
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = buildPendingIntent(
            context = context,
            reminderId = reminderId,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        runCatchingLogged { alarmManager.cancel(pendingIntent) }
        runCatchingLogged { pendingIntent.cancel() }
    }

    private fun alertKey(reminderId: Long): String = "alerted_$reminderId"

    private fun buildPendingIntent(
        context: Context,
        reminderId: Long,
        flags: Int,
        remindAtMillis: Long? = null,
    ): PendingIntent? {
        val intent = Intent(context, CallbackReminderReceiver::class.java).apply {
            action = CallbackReminderReceiver.ACTION_TRIGGER_REMINDER
            putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, reminderId)
            // The occurrence this alarm is for: lets the receiver spot one that was already handled.
            if (remindAtMillis != null) {
                putExtra(CallbackReminderReceiver.EXTRA_REMIND_AT_MILLIS, remindAtMillis)
            }
        }
        return PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            flags,
        )
    }
}
