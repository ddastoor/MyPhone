package com.myphone.dialer.telecom

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.data.QuickAlias
import com.myphone.dialer.data.QuickAliasesRepository
import com.myphone.dialer.ui.PhoneTab
import kotlinx.coroutines.launch
import com.myphone.dialer.system.runCatchingLogged

/**
 * Schedules a single next-due alarm for Quick Alias promotion reminders (Weekly / Monthly)
 * so users are gently nudged to save unsaved aliases permanently into Contacts.
 */
object QuickAliasReminderScheduler {

    const val ACTION_QUICK_ALIAS_REMINDER = "com.myphone.dialer.action.QUICK_ALIAS_PROMOTION_REMINDER"
    private const val REQUEST_CODE = 400_010
    private const val NOTIFICATION_ID = 400_011

    fun syncSchedule(
        context: Context,
        repository: QuickAliasesRepository,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val nextMillis = repository.getEarliestNextRemindAtMillis()
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        val pendingIntent = buildPendingIntent(
            context = context,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return false

        if (nextMillis == null) {
            runCatchingLogged { alarmManager.cancel(pendingIntent) }
            return false
        }

        // An overdue alias is already shown in the app (Recents review banner): schedule the next one
        // still to come, so one ignored alias doesn't keep pushing every other reminder back. Only
        // when all are overdue, check again in 12 hours (no loop-firing).
        val triggerAt = if (nextMillis <= nowMillis) {
            repository.getEarliestUpcomingRemindAtMillis(nowMillis) ?: (nowMillis + 12L * 3_600_000L)
        } else {
            nextMillis
        }

        return runCatchingLogged {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatchingLogged { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
            } else {
                true
            }
            if (canExact) {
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

    fun showDueAliasesNotification(
        context: Context,
        dueAliases: List<QuickAlias>,
    ) {
        if (dueAliases.isEmpty()) return
        CallNotificationManager.ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_REVIEW_QUICK_ALIASES
            putExtra(MainActivity.EXTRA_OPEN_TAB, PhoneTab.RECENTS.name)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            MainActivity.attachInternalToken(context, this)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (dueAliases.size == 1) {
            "Save \"${dueAliases.first().aliasName}\" to Contacts?"
        } else {
            "Review ${dueAliases.size} Quick Aliases"
        }
        val previewNames = dueAliases.take(3).joinToString(", ") { it.aliasName }
        val body = if (dueAliases.size == 1) {
            "Tap to make ${dueAliases.first().displayNumber} permanent in Contacts, snooze, or keep local."
        } else {
            "$previewNames — tap to save permanently in Contacts or keep local."
        }

        val notification = NotificationCompat.Builder(context, CallNotificationManager.CHANNEL_SUGGESTIONS)
            .setSmallIcon(R.drawable.ic_shield_tile)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Gracefully skip if notification permission was revoked
        }
    }

    fun cancelNotification(context: Context) {
        runCatchingLogged {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    private fun buildPendingIntent(
        context: Context,
        flags: Int,
    ): PendingIntent? {
        val intent = Intent(context, QuickAliasReminderReceiver::class.java).apply {
            action = ACTION_QUICK_ALIAS_REMINDER
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            flags,
        )
    }
}

class QuickAliasReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != QuickAliasReminderScheduler.ACTION_QUICK_ALIAS_REMINDER) return
        val app = context.applicationContext as? MyPhoneApplication ?: return
        val work = {
            val repo = app.container.quickAliasesRepository
            val due = repo.getDueAliases()
            if (due.isNotEmpty()) {
                QuickAliasReminderScheduler.showDueAliasesNotification(app, due)
            }
            QuickAliasReminderScheduler.syncSchedule(app, repo)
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
