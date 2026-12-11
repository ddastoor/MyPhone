package com.myphone.dialer.telecom

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.myphone.dialer.R
import com.myphone.dialer.ui.incall.FakeIncomingCallActivity
import com.myphone.dialer.system.runCatchingLogged

data class SafeExitScheduleState(
    val callerName: String,
    val callerSubtitle: String,
    val triggerAtMillis: Long,
) {
    fun remainingSeconds(nowMillis: Long = System.currentTimeMillis()): Int =
        (((triggerAtMillis - nowMillis) + 999L) / 1_000L).toInt().coerceAtLeast(0)
}

/**
 * 100% offline Safe Exit / Fake Incoming Call scheduler:
 * - Schedules a local AlarmManager trigger (30s / 1m / 2m / custom) with zero cellular network use.
 * - Launches FakeIncomingCallActivity + full-screen notification fallback.
 * - Never writes anything to Android's CallLog or local call history.
 */
object SafeExitCallScheduler {

    const val ACTION_TRIGGER_SAFE_EXIT = "com.myphone.dialer.action.TRIGGER_SAFE_EXIT_CALL"
    const val EXTRA_CALLER_NAME = "extra_safe_exit_caller_name"
    const val EXTRA_CALLER_SUBTITLE = "extra_safe_exit_caller_subtitle"
    const val CHANNEL_ID_SAFE_EXIT = "safe_exit_incoming_call"
    const val NOTIFICATION_ID_SAFE_EXIT = 78_230

    private const val PREFS_NAME = "myphone_safe_exit_schedule"
    private const val KEY_CALLER_NAME = "caller_name"
    private const val KEY_CALLER_SUBTITLE = "caller_subtitle"
    private const val KEY_TRIGGER_AT = "trigger_at_millis"
    private const val REQUEST_CODE_ALARM = 78_231

    fun schedule(
        context: Context,
        callerName: String,
        callerSubtitle: String = "Mobile",
        delaySeconds: Int = 30,
        nowMillis: Long = System.currentTimeMillis(),
    ): SafeExitScheduleState? {
        val cleanName = callerName.trim().ifBlank { "Office" }
        val cleanSubtitle = callerSubtitle.trim().ifBlank { "Mobile" }
        val safeDelaySec = delaySeconds.coerceIn(2, 3_600)
        val triggerAt = nowMillis + safeDelaySec * 1_000L

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return null
        val pi = buildAlarmPendingIntent(
            context = context,
            callerName = cleanName,
            callerSubtitle = cleanSubtitle,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return null

        val scheduled = runCatchingLogged {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatchingLogged { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
            } else {
                true
            }
            if (canExact) {
                // Tapping the "next alarm" chip opens MyPhone; it must not start the fake call early.
                val showIntent = PendingIntent.getActivity(
                    context,
                    REQUEST_CODE_ALARM + 1,
                    Intent(context, com.myphone.dialer.MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                runCatchingLogged {
                    alarmManager.setAlarmClock(
                        AlarmManager.AlarmClockInfo(triggerAt, showIntent),
                        pi,
                    )
                }.onFailure {
                    runCatchingLogged {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                    }.onFailure {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                    }
                }
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
            true
        }.getOrDefault(false)

        if (!scheduled) return null

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CALLER_NAME, cleanName)
            .putString(KEY_CALLER_SUBTITLE, cleanSubtitle)
            .putLong(KEY_TRIGGER_AT, triggerAt)
            .apply()

        return SafeExitScheduleState(
            callerName = cleanName,
            callerSubtitle = cleanSubtitle,
            triggerAtMillis = triggerAt,
        )
    }

    fun getScheduledState(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ): SafeExitScheduleState? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val triggerAt = prefs.getLong(KEY_TRIGGER_AT, 0L)
        if (triggerAt <= nowMillis) return null
        val name = prefs.getString(KEY_CALLER_NAME, "Office").orEmpty().ifBlank { "Office" }
        val subtitle = prefs.getString(KEY_CALLER_SUBTITLE, "Mobile").orEmpty().ifBlank { "Mobile" }
        return SafeExitScheduleState(name, subtitle, triggerAt)
    }

    fun resyncIfScheduled(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val pending = getScheduledState(context, nowMillis) ?: return false
        val remainingSec = pending.remainingSeconds(nowMillis).coerceAtLeast(2)
        return schedule(
            context = context,
            callerName = pending.callerName,
            callerSubtitle = pending.callerSubtitle,
            delaySeconds = remainingSec,
            nowMillis = nowMillis,
        ) != null
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val pi = buildAlarmPendingIntent(
            context = context,
            callerName = "",
            callerSubtitle = "",
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (alarmManager != null && pi != null) {
            runCatchingLogged { alarmManager.cancel(pi) }
            pi.cancel()
        }
        clearState(context)
        dismissNotification(context)
    }

    fun clearState(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun dismissNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatchingLogged { nm.cancel(NOTIFICATION_ID_SAFE_EXIT) }
    }

    fun launchFakeIncomingCall(
        context: Context,
        callerName: String,
        callerSubtitle: String,
    ) {
        clearState(context)
        val activityIntent = FakeIncomingCallActivity.createIntent(context, callerName, callerSubtitle)
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_SAFE_EXIT + 1,
            activityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Post full-screen incoming notification fallback for Android 10–16 background launch restrictions
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm != null) {
            val channel = NotificationChannel(
                CHANNEL_ID_SAFE_EXIT,
                "Safe Exit incoming call",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Discreet simulated incoming call alerts"
                setSound(null, null) // FakeIncomingCallActivity manages ringtone cleanly
            }
            nm.createNotificationChannel(channel)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID_SAFE_EXIT)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(callerName)
                .setContentText("Incoming call • $callerSubtitle")
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setFullScreenIntent(fullScreenPendingIntent, true)
                .setContentIntent(fullScreenPendingIntent)
                .setAutoCancel(true)
                .build()
            runCatchingLogged { nm.notify(NOTIFICATION_ID_SAFE_EXIT, notification) }
        }

        runCatchingLogged {
            context.startActivity(activityIntent)
        }
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        callerName: String,
        callerSubtitle: String,
        flags: Int,
    ): PendingIntent? {
        val intent = Intent(context, SafeExitCallReceiver::class.java).apply {
            action = ACTION_TRIGGER_SAFE_EXIT
            putExtra(EXTRA_CALLER_NAME, callerName)
            putExtra(EXTRA_CALLER_SUBTITLE, callerSubtitle)
        }
        return PendingIntent.getBroadcast(context, REQUEST_CODE_ALARM, intent, flags)
    }
}

class SafeExitCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != SafeExitCallScheduler.ACTION_TRIGGER_SAFE_EXIT) return
        val callerName = intent.getStringExtra(SafeExitCallScheduler.EXTRA_CALLER_NAME)
            .orEmpty().ifBlank { "Office" }
        val callerSubtitle = intent.getStringExtra(SafeExitCallScheduler.EXTRA_CALLER_SUBTITLE)
            .orEmpty().ifBlank { "Mobile" }
        SafeExitCallScheduler.launchFakeIncomingCall(
            context = context.applicationContext,
            callerName = callerName,
            callerSubtitle = callerSubtitle,
        )
    }
}
