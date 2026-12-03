package com.myphone.dialer.telecom

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.telecom.Call
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.myphone.dialer.R
import com.myphone.dialer.ui.incall.InCallActivity

object CallNotificationManager {

    const val LEGACY_CHANNEL_INCALL = "myphone_incall_channel"
    const val CHANNEL_INCOMING_CALL = "myphone_incoming_call_channel"
    const val CHANNEL_ONGOING_CALL = "myphone_ongoing_call_channel"
    const val CHANNEL_MISSED = "myphone_missed_channel"
    const val CALL_NOTIFICATION_ID = 1001

    const val ACTION_ANSWER = "com.myphone.dialer.action.ANSWER_CALL"
    const val ACTION_DECLINE = "com.myphone.dialer.action.DECLINE_CALL"
    const val ACTION_HANGUP = "com.myphone.dialer.action.HANGUP_CALL"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        // Remove legacy sound-enabled channel so notification audio never competes with Telecom's Ringer
        runCatching { nm.deleteNotificationChannel(LEGACY_CHANNEL_INCALL) }

        if (nm.getNotificationChannel(CHANNEL_INCOMING_CALL) == null) {
            val incomingChannel = NotificationChannel(
                CHANNEL_INCOMING_CALL,
                context.getString(R.string.incoming_call_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Heads-up and full-screen alerts for incoming calls (ringtone handled by system phone service)"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(incomingChannel)
        }

        if (nm.getNotificationChannel(CHANNEL_ONGOING_CALL) == null) {
            val ongoingChannel = NotificationChannel(
                CHANNEL_ONGOING_CALL,
                context.getString(R.string.ongoing_call_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Ongoing and dialing phone call status"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(ongoingChannel)
        }

        if (nm.getNotificationChannel(CHANNEL_MISSED) == null) {
            val missedChannel = NotificationChannel(
                CHANNEL_MISSED,
                context.getString(R.string.missed_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            nm.createNotificationChannel(missedChannel)
        }
    }

    fun buildCallNotification(context: Context, call: ManagedCallUi): Notification {
        ensureChannels(context)

        val fullScreenIntent = Intent(context, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            0,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val callerName = call.displayName?.takeIf { it.isNotBlank() } ?: call.number
        val callerPerson = Person.Builder()
            .setName(callerName)
            .setImportant(true)
            .build()

        val answerPendingIntent = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, CallNotificationActionReceiver::class.java).setAction(ACTION_ANSWER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val declinePendingIntent = PendingIntent.getBroadcast(
            context,
            2,
            Intent(context, CallNotificationActionReceiver::class.java).setAction(ACTION_DECLINE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val hangupPendingIntent = PendingIntent.getBroadcast(
            context,
            3,
            Intent(context, CallNotificationActionReceiver::class.java).setAction(ACTION_HANGUP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val isIncoming = call.state == Call.STATE_RINGING ||
            call.state == Call.STATE_SIMULATED_RINGING
        val channelId = if (isIncoming) CHANNEL_INCOMING_CALL else CHANNEL_ONGOING_CALL
        val style = if (isIncoming) {
            NotificationCompat.CallStyle.forIncomingCall(
                callerPerson,
                declinePendingIntent,
                answerPendingIntent,
            )
        } else {
            NotificationCompat.CallStyle.forOngoingCall(
                callerPerson,
                hangupPendingIntent,
            )
        }

        val statusText = when (call.state) {
            Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> "Incoming call"
            Call.STATE_DIALING, Call.STATE_CONNECTING -> "Dialing..."
            Call.STATE_HOLDING -> "On hold"
            else -> "Ongoing call"
        }
        val contentText = if (call.isSpam) {
            val reasonPart = call.spamReason?.takeIf { it.isNotBlank() } ?: call.spamCategory.displayName
            "Suspected spam • $reasonPart"
        } else {
            statusText
        }

        return NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle(callerName)
            .setContentText(contentText)
            .setContentIntent(contentPendingIntent)
            .apply {
                if (isIncoming) {
                    setFullScreenIntent(contentPendingIntent, true)
                }
            }
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(if (isIncoming) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addPerson(callerPerson)
            .setStyle(style)
            .build()
    }

    fun cancelCallNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm?.cancel(CALL_NOTIFICATION_ID)
    }
}
