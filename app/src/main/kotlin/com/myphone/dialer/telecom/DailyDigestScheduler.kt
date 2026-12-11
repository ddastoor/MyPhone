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
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.domain.digest.DailyDigestEvaluator
import com.myphone.dialer.domain.digest.DailyDigestSummary
import com.myphone.dialer.ui.PhoneTab
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import com.myphone.dialer.system.runCatchingLogged

/**
 * Schedules and dispatches the opt-in local End-of-Day "Missed & Pending Follow-Ups" digest
 * using Android's AlarmManager (100% offline, zero INTERNET permission, zero spam on quiet days).
 */
object DailyDigestScheduler {

    const val CHANNEL_ID_DAILY_DIGEST = "daily_followup_digest"
    const val NOTIFICATION_ID_DAILY_DIGEST = 78_220
    const val ACTION_TRIGGER_DAILY_DIGEST = "com.myphone.dialer.action.TRIGGER_DAILY_DIGEST"
    private const val REQUEST_CODE_ALARM = 78_221

    fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        var target = nowZdt.toLocalDate().atTime(LocalTime.of(safeHour, safeMinute)).atZone(zoneId)
        if (!target.toInstant().toEpochMilli().let { it > nowMillis + 15_000L }) {
            target = target.plusDays(1)
        }
        return target.toInstant().toEpochMilli()
    }

    fun syncSchedule(
        context: Context,
        enabled: Boolean,
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!enabled) {
            cancel(context)
            return false
        }
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        val pi = buildPendingIntent(
            context = context,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return false
        val triggerAt = computeNextTriggerMillis(hour, minute, nowMillis)
        return runCatchingLogged {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatchingLogged { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
            } else {
                true
            }
            if (canExact) {
                runCatchingLogged {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }.onFailure {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
            true
        }.getOrDefault(false)
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = buildPendingIntent(
            context = context,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        runCatchingLogged { alarmManager.cancel(pi) }
        pi.cancel()
    }

    fun showDigestNotificationIfNeeded(
        context: Context,
        summary: DailyDigestSummary,
    ): Boolean {
        if (!summary.hasPendingItems) return false
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = NotificationChannel(
            CHANNEL_ID_DAILY_DIGEST,
            "Daily follow-up digest",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "End-of-day summary of unreturned missed calls, due callbacks, and pending talking points"
        }
        nm.createNotificationChannel(channel)

        val openRecentsIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, PhoneTab.RECENTS.name)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_DAILY_DIGEST + 1,
            openRecentsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val startQueueIntent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_START_DIGEST_QUEUE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            MainActivity.attachInternalToken(context, this)
        }
        val startQueuePendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_DAILY_DIGEST + 2,
            startQueueIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_DAILY_DIGEST)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(summary.buildNotificationTitle())
            .setContentText(summary.buildNotificationBody())
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary.buildNotificationBody()))
            .setContentIntent(openPendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        if (summary.buildCallQueueTargets().isNotEmpty()) {
            builder.addAction(
                R.drawable.ic_launcher_foreground,
                "Start Call Queue",
                startQueuePendingIntent,
            )
        }

        runCatchingLogged { nm.notify(NOTIFICATION_ID_DAILY_DIGEST, builder.build()) }
        return true
    }

    private fun buildPendingIntent(context: Context, flags: Int): PendingIntent? {
        val intent = Intent(context, DailyDigestReceiver::class.java).apply {
            action = ACTION_TRIGGER_DAILY_DIGEST
        }
        return PendingIntent.getBroadcast(context, REQUEST_CODE_ALARM, intent, flags)
    }
}

class DailyDigestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? MyPhoneApplication ?: return
        val work = {
            val settings = app.container.settingsRepository.readSnapshotBlocking()
            if (settings.dailyDigestEnabled) {
                runCatchingLogged { app.container.callLogRepository.refresh() }
                val logs = app.container.callLogRepository.callLogsFlow.value
                val talkingPoints = app.container.talkingPointsRepository.talkingPointsFlow.value
                val reminders = app.container.callbackRemindersRepository.getActiveRemindersSnapshot()
                val summary = DailyDigestEvaluator.evaluate(
                    callLogs = logs,
                    talkingPoints = talkingPoints,
                    reminders = reminders,
                    defaultCountryIso = app.container.settingsRepository.resolveDefaultCountryIso(),
                )
                DailyDigestScheduler.showDigestNotificationIfNeeded(app, summary)

                // Schedule next day's digest
                DailyDigestScheduler.syncSchedule(
                    context = app,
                    enabled = true,
                    hour = settings.dailyDigestHour,
                    minute = settings.dailyDigestMinute,
                )
            }
        }
        val pendingResult = runCatchingLogged { goAsync() }.getOrNull()
        if (pendingResult == null) {
            work()
        } else {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                try {
                    work()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
