package com.myphone.dialer.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CallNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            CallNotificationManager.ACTION_ANSWER -> CallManager.answerPrimaryCall()
            CallNotificationManager.ACTION_DECLINE -> CallManager.rejectPrimaryCall()
            CallNotificationManager.ACTION_HANGUP -> CallManager.disconnectPrimaryCall()
        }
    }
}
