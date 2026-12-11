package com.myphone.dialer.telecom

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.myphone.dialer.MyPhoneApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.myphone.dialer.system.runCatchingLogged

/**
 * Re-schedules pending callback reminders and catches up recently overdue alerts after device boot,
 * app updates, time/timezone changes, or exact-alarm permission changes.
 */
class CallbackReminderBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in SUPPORTED_ACTIONS) return
        val app = context.applicationContext as? MyPhoneApplication ?: return
        val work = {
            CallbackReminderScheduler.syncPendingReminders(
                context = app,
                repository = app.container.callbackRemindersRepository,
            )
            QuickAliasReminderScheduler.syncSchedule(
                context = app,
                repository = app.container.quickAliasesRepository,
            )
            val settings = app.container.settingsRepository.readSnapshotBlocking()
            DailyDigestScheduler.syncSchedule(
                context = app,
                enabled = settings.dailyDigestEnabled,
                hour = settings.dailyDigestHour,
                minute = settings.dailyDigestMinute,
            )
            SafeExitCallScheduler.resyncIfScheduled(app)
            com.myphone.dialer.domain.telecom.AutoRedialController.restorePendingIfNeeded(app)
        }
        val pendingResult = runCatchingLogged { goAsync() }.getOrNull()
        if (pendingResult == null) {
            work()
        } else {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    work()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
