package com.myphone.dialer.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.CallbackReminderRecurrence
import com.myphone.dialer.data.CallbackReminderStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.myphone.dialer.system.runCatchingLogged

class CallbackReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0L) return

        val app = context.applicationContext as? MyPhoneApplication ?: return
        val action = intent.action ?: return
        val alarmOccurrenceMillis = intent.getLongExtra(EXTRA_REMIND_AT_MILLIS, -1L).takeIf { it > 0L }

        val work = {
            val repo = app.container.callbackRemindersRepository
            when (action) {
                ACTION_TRIGGER_REMINDER -> {
                    val reminder = repo.getReminderById(reminderId)
                    val alreadyHandled = reminder != null && alarmOccurrenceMillis != null &&
                        reminder.remindAtMillis != alarmOccurrenceMillis
                    if (reminder != null && reminder.status == CallbackReminderStatus.PENDING && alreadyHandled) {
                        // This occurrence was already alerted and moved on (e.g. by the start-up sync
                        // when this alarm woke the app): just keep the next occurrence scheduled.
                        CallbackReminderScheduler.schedule(app, reminder)
                    } else if (reminder != null && reminder.status == CallbackReminderStatus.PENDING) {
                        // Not forced: an alert already shown for this occurrence is not repeated.
                        CallbackReminderScheduler.dispatchReminderAlert(
                            context = app,
                            reminder = reminder,
                        )
                        // Advance recurring reminders right away so tapping/ignoring the notification
                        // or rebooting later never strands the recurrence in the past.
                        if (reminder.recurrence != CallbackReminderRecurrence.NONE) {
                            val nextRecurring = repo.completeOrAdvanceReminder(reminderId)
                            if (nextRecurring != null) {
                                CallbackReminderScheduler.schedule(app, nextRecurring)
                            }
                        }
                    }
                }

                ACTION_CALL_NOW -> {
                    val reminder = repo.getReminderById(reminderId)
                    val placed = if (reminder != null && reminder.phoneNumber.isNotBlank()) {
                        DialerCallController.placeCall(app, reminder.phoneNumber, fromBackground = true)
                    } else {
                        false
                    }
                    if (placed && reminder != null) {
                        CallbackReminderScheduler.clearAlerted(app, reminderId)
                        CallNotificationManager.cancelCallbackReminderNotification(app, reminderId)
                        val alreadyAdvanced = reminder.recurrence != CallbackReminderRecurrence.NONE &&
                            reminder.remindAtMillis > System.currentTimeMillis()
                        if (!alreadyAdvanced) {
                            val nextRecurring = repo.completeOrAdvanceReminder(reminderId)
                            if (nextRecurring != null) {
                                CallbackReminderScheduler.schedule(app, nextRecurring)
                            }
                        }
                    }
                }

                ACTION_SNOOZE_15M -> {
                    CallNotificationManager.cancelCallbackReminderNotification(app, reminderId)
                    CallbackReminderScheduler.clearAlerted(app, reminderId)
                    val updated = repo.snoozeReminder(reminderId, snoozeMinutes = 15)
                    if (updated != null) {
                        CallbackReminderScheduler.schedule(app, updated)
                    }
                }

                ACTION_DISMISS -> {
                    val reminder = repo.getReminderById(reminderId)
                    CallbackReminderScheduler.clearAlerted(app, reminderId)
                    CallNotificationManager.cancelCallbackReminderNotification(app, reminderId)
                    val alreadyAdvanced = reminder != null &&
                        reminder.recurrence != CallbackReminderRecurrence.NONE &&
                        reminder.remindAtMillis > System.currentTimeMillis()
                    if (!alreadyAdvanced) {
                        val nextRecurring = repo.dismissOrAdvanceReminder(reminderId)
                        if (nextRecurring != null) {
                            CallbackReminderScheduler.schedule(app, nextRecurring)
                        }
                    }
                }
            }
            // The home-screen widget shows the next reminder: keep it current.
            com.myphone.dialer.widget.FollowUpWidgetProvider.updateAll(app)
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
        const val ACTION_TRIGGER_REMINDER = "com.myphone.dialer.action.TRIGGER_CALLBACK_REMINDER"
        const val ACTION_CALL_NOW = "com.myphone.dialer.action.CALLBACK_CALL_NOW"
        const val ACTION_SNOOZE_15M = "com.myphone.dialer.action.CALLBACK_SNOOZE_15M"
        const val ACTION_DISMISS = "com.myphone.dialer.action.CALLBACK_DISMISS"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_REMIND_AT_MILLIS = "extra_remind_at_millis"
    }
}
