package com.myphone.dialer.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.CallbackReminderStatus

class CallbackReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0L) return

        val app = context.applicationContext as? MyPhoneApplication ?: return
        val repo = app.container.callbackRemindersRepository

        when (intent.action) {
            ACTION_TRIGGER_REMINDER -> {
                val reminder = repo.getReminderById(reminderId) ?: return
                if (reminder.status == CallbackReminderStatus.PENDING) {
                    CallbackReminderScheduler.dispatchReminderAlert(
                        context = context,
                        reminder = reminder,
                        forceNotify = true,
                    )
                }
            }

            ACTION_CALL_NOW -> {
                val reminder = repo.getReminderById(reminderId)
                val placed = if (reminder != null && reminder.phoneNumber.isNotBlank()) {
                    DialerCallController.placeCall(context, reminder.phoneNumber)
                } else {
                    false
                }
                if (placed) {
                    CallbackReminderScheduler.clearAlerted(context, reminderId)
                    CallNotificationManager.cancelCallbackReminderNotification(context, reminderId)
                    val nextRecurring = repo.completeOrAdvanceReminder(reminderId)
                    if (nextRecurring != null) {
                        CallbackReminderScheduler.schedule(context, nextRecurring)
                    }
                }
            }

            ACTION_SNOOZE_15M -> {
                CallNotificationManager.cancelCallbackReminderNotification(context, reminderId)
                CallbackReminderScheduler.clearAlerted(context, reminderId)
                val updated = repo.snoozeReminder(reminderId, snoozeMinutes = 15) ?: return
                CallbackReminderScheduler.schedule(context, updated)
            }

            ACTION_DISMISS -> {
                CallbackReminderScheduler.clearAlerted(context, reminderId)
                CallNotificationManager.cancelCallbackReminderNotification(context, reminderId)
                val nextRecurring = repo.dismissOrAdvanceReminder(reminderId)
                if (nextRecurring != null) {
                    CallbackReminderScheduler.schedule(context, nextRecurring)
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
    }
}
