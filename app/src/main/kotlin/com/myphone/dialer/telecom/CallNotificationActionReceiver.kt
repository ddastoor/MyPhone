package com.myphone.dialer.telecom

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CallNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            CallNotificationManager.ACTION_ANSWER -> CallManager.answerPrimaryCall(context)
            CallNotificationManager.ACTION_DECLINE -> CallManager.rejectPrimaryCall(context = context)
            CallNotificationManager.ACTION_HANGUP -> CallManager.disconnectPrimaryCall(context)
            CallNotificationManager.ACTION_QUEUED_CONTEXT_CALL_NOW -> {
                val notifId = intent.getIntExtra(CallNotificationManager.EXTRA_QUEUED_NOTIF_ID, -1)
                if (notifId > 0) {
                    context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
                }
                val number = intent.getStringExtra(CallNotificationManager.EXTRA_QUEUED_CALL_NUMBER).orEmpty()
                if (number.isNotBlank()) {
                    DialerCallController.placeCall(context, number)
                }
            }
            CallNotificationManager.ACTION_QUEUED_CONTEXT_CANCEL -> {
                val notifId = intent.getIntExtra(CallNotificationManager.EXTRA_QUEUED_NOTIF_ID, -1)
                if (notifId > 0) {
                    context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
                }
            }
        }
    }
}
