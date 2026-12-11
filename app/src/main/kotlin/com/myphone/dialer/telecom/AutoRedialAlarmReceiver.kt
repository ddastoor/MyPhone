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
import com.myphone.dialer.MainActivity
import com.myphone.dialer.R
import com.myphone.dialer.domain.telecom.AutoRedialController
import com.myphone.dialer.domain.telecom.AutoRedialState
import com.myphone.dialer.system.runCatchingLogged

/**
 * AlarmManager-backed wakeup & notification cancel handler for Auto-Redial so retry countdowns
 * survive Android Doze, screen-off sleep, and Android 14+ Cached App Freezer reliably.
 */
class AutoRedialAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        when (intent?.action) {
            AutoRedialAlarmScheduler.ACTION_NEXT_ATTEMPT -> {
                AutoRedialController.onAlarmTriggered(appContext)
            }
            AutoRedialAlarmScheduler.ACTION_CANCEL -> {
                AutoRedialController.cancel(appContext)
            }
        }
    }
}

object AutoRedialAlarmScheduler {

    const val ACTION_NEXT_ATTEMPT = "com.myphone.dialer.action.AUTO_REDIAL_NEXT_ATTEMPT"
    const val ACTION_CANCEL = "com.myphone.dialer.action.AUTO_REDIAL_CANCEL"
    const val CHANNEL_ID_AUTO_REDIAL = "myphone_auto_redial_channel"
    const val NOTIFICATION_ID_AUTO_REDIAL = 78_240

    private const val REQUEST_CODE_NEXT_ATTEMPT = 78_241
    private const val REQUEST_CODE_CANCEL = 78_242
    private const val REQUEST_CODE_OPEN = 78_243

    private const val PREFS_NAME = "myphone_auto_redial_state"
    private const val KEY_NUMBER = "target_number"
    private const val KEY_DISPLAY_NAME = "display_name"
    private const val KEY_CURRENT_ATTEMPT = "current_attempt"
    private const val KEY_MAX_ATTEMPTS = "max_attempts"
    private const val KEY_INTERVAL_SECONDS = "interval_seconds"
    private const val KEY_AUTO_SPEAKER = "auto_speaker"
    private const val KEY_NEXT_ATTEMPT_AT = "next_attempt_at_millis"
    private const val KEY_IS_DIALING = "is_dialing"

    fun persistState(context: Context, state: AutoRedialState) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NUMBER, state.targetNumber)
            .putString(KEY_DISPLAY_NAME, state.displayName)
            .putInt(KEY_CURRENT_ATTEMPT, state.currentAttempt)
            .putInt(KEY_MAX_ATTEMPTS, state.maxAttempts)
            .putInt(KEY_INTERVAL_SECONDS, state.intervalSeconds)
            .putBoolean(KEY_AUTO_SPEAKER, state.autoSpeakerOnConnect)
            .putLong(KEY_NEXT_ATTEMPT_AT, state.nextAttemptAtMillis)
            .putBoolean(KEY_IS_DIALING, state.isDialing)
            .apply()
    }

    fun readPersistedState(context: Context): AutoRedialState? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val number = prefs.getString(KEY_NUMBER, null)?.trim().orEmpty()
        if (number.isEmpty()) return null
        val nextAt = prefs.getLong(KEY_NEXT_ATTEMPT_AT, 0L)
        val current = prefs.getInt(KEY_CURRENT_ATTEMPT, 1)
        val max = prefs.getInt(KEY_MAX_ATTEMPTS, 5)
        val interval = prefs.getInt(KEY_INTERVAL_SECONDS, 20)
        val autoSpeaker = prefs.getBoolean(KEY_AUTO_SPEAKER, true)
        val isDialing = prefs.getBoolean(KEY_IS_DIALING, false)
        val displayName = prefs.getString(KEY_DISPLAY_NAME, number).orEmpty().ifBlank { number }
        val remaining = if (!isDialing && nextAt > 0L) {
            (((nextAt - System.currentTimeMillis()) + 999L) / 1_000L).toInt().coerceAtLeast(0)
        } else {
            0
        }
        return AutoRedialState(
            targetNumber = number,
            displayName = displayName,
            currentAttempt = current,
            maxAttempts = max,
            intervalSeconds = interval,
            autoSpeakerOnConnect = autoSpeaker,
            secondsUntilNextAttempt = remaining,
            isDialing = isDialing,
            nextAttemptAtMillis = nextAt,
        )
    }

    fun clearPersistedState(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun scheduleNextAttempt(context: Context, triggerAtMillis: Long): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        val pendingIntent = buildAlarmPendingIntent(
            context = context,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return false
        val safeTrigger = triggerAtMillis.coerceAtLeast(System.currentTimeMillis() + 1_000L)
        return runCatchingLogged {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatchingLogged { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
            } else {
                true
            }
            if (canExact) {
                val showIntent = PendingIntent.getActivity(
                    context,
                    REQUEST_CODE_OPEN,
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                runCatchingLogged {
                    alarmManager.setAlarmClock(
                        AlarmManager.AlarmClockInfo(safeTrigger, showIntent),
                        pendingIntent,
                    )
                }.onFailure {
                    runCatchingLogged {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, pendingIntent)
                    }.onFailure {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, pendingIntent)
                    }
                }
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, pendingIntent)
            }
            true
        }.getOrDefault(false)
    }

    fun cancelScheduledAlarm(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = buildAlarmPendingIntent(
            context = context,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        runCatchingLogged { alarmManager.cancel(pi) }
        pi.cancel()
    }

    fun showStatusNotification(context: Context, state: AutoRedialState) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID_AUTO_REDIAL) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID_AUTO_REDIAL,
                "Auto-Redial status",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Active Auto-Redial retry status with one-tap Cancel"
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }
        val openPi = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cancelPi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_CANCEL,
            Intent(context, AutoRedialAlarmReceiver::class.java).apply {
                action = ACTION_CANCEL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val targetLabel = state.displayName.ifBlank { state.targetNumber }
        val body = if (state.isDialing) {
            "Dialing $targetLabel (attempt ${state.currentAttempt} of ${state.maxAttempts})"
        } else {
            "Retrying $targetLabel in ${state.secondsUntilNextAttempt}s (next: ${state.currentAttempt + 1}/${state.maxAttempts})"
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID_AUTO_REDIAL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Auto-Redial active")
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(R.drawable.ic_launcher_foreground, "Cancel", cancelPi)
            .build()
        runCatchingLogged { nm.notify(NOTIFICATION_ID_AUTO_REDIAL, notification) }
    }

    fun cancelStatusNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatchingLogged { nm.cancel(NOTIFICATION_ID_AUTO_REDIAL) }
    }

    private fun buildAlarmPendingIntent(context: Context, flags: Int): PendingIntent? {
        val intent = Intent(context, AutoRedialAlarmReceiver::class.java).apply {
            action = ACTION_NEXT_ATTEMPT
        }
        return PendingIntent.getBroadcast(context, REQUEST_CODE_NEXT_ATTEMPT, intent, flags)
    }
}
