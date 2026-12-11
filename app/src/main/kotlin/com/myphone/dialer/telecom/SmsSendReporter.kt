package com.myphone.dialer.telecom

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.myphone.dialer.R
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import java.util.concurrent.atomic.AtomicInteger

/**
 * SMS that MyPhone sends itself (Focus Shield replies, "no answer" notes, pre-call context, TRAI
 * reports) only count as sent when the phone confirms it. Android reports the outcome through these
 * PendingIntents; a failure (no signal, no SMS SIM chosen on a dual-SIM phone, the phone maker's own
 * send block) posts a notification that opens the message in the SMS app to send by hand.
 */
object SmsSendReporter {

    const val ACTION_SMS_SENT_RESULT = "com.myphone.dialer.action.SMS_SENT_RESULT"
    const val EXTRA_DESTINATION = "extra_destination"
    const val EXTRA_BODY = "extra_body"
    const val EXTRA_SEND_ID = "extra_send_id"

    private const val NOTIFICATION_BASE_ID = 260_000
    private val requestCodes = AtomicInteger(0)
    private val reportedFailures = java.util.Collections.newSetFromMap(
        java.util.concurrent.ConcurrentHashMap<Int, Boolean>(),
    )

    /** One "sent" callback per SMS part; all parts share a send id so a failure is reported once. */
    fun sentIntents(context: Context, destination: String, body: String, parts: Int): ArrayList<PendingIntent?> {
        val sendId = requestCodes.incrementAndGet()
        return ArrayList((0 until parts.coerceAtLeast(1)).map { buildSentIntent(context, destination, body, sendId) })
    }

    fun sentIntent(context: Context, destination: String, body: String): PendingIntent? =
        sentIntents(context, destination, body, 1).first()

    private fun buildSentIntent(context: Context, destination: String, body: String, sendId: Int): PendingIntent? {
        val intent = Intent(context, SmsSentReceiver::class.java).apply {
            action = ACTION_SMS_SENT_RESULT
            putExtra(EXTRA_DESTINATION, destination)
            putExtra(EXTRA_BODY, body)
            putExtra(EXTRA_SEND_ID, sendId)
        }
        return runCatchingLogged {
            PendingIntent.getBroadcast(
                context,
                NOTIFICATION_BASE_ID + (requestCodes.incrementAndGet() and 0xFFFF),
                intent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
            )
        }.getOrNull()
    }

    internal fun onSendResult(context: Context, resultCode: Int, intent: Intent) {
        if (resultCode == Activity.RESULT_OK) return
        val sendId = intent.getIntExtra(EXTRA_SEND_ID, -1)
        if (sendId >= 0 && !reportedFailures.add(sendId)) return
        val destination = intent.getStringExtra(EXTRA_DESTINATION).orEmpty()
        val body = intent.getStringExtra(EXTRA_BODY).orEmpty()
        if (destination.isBlank()) return
        showNotSentNotification(context, destination, body)
    }

    private fun showNotSentNotification(context: Context, destination: String, body: String) {
        CallNotificationManager.ensureChannels(context)
        val composer = DirectChatHelper.buildSmsWithBodyIntent(rawNumber = destination, message = body)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return
        val notificationId = NOTIFICATION_BASE_ID + (destination.hashCode() and 0x3FFF)
        val openComposer = PendingIntent.getActivity(
            context,
            notificationId,
            composer,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val label = PhoneDisplayFormatter.formatNumberForDisplay(destination)
        val publicVersion = NotificationCompat.Builder(context, CallNotificationManager.CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle("An SMS couldn't be sent")
            .setContentText("Unlock to see it")
            .build()
        val notification = NotificationCompat.Builder(context, CallNotificationManager.CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle("SMS to $label wasn't sent")
            .setContentText("Tap to send it from your messages app: $body")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Tap to send it from your messages app:\n$body"))
            .setContentIntent(openComposer)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Notifications are off for MyPhone: nothing more to do.
        }
    }
}

/** Receives Android's "SMS sent / failed" result for SMS sent by MyPhone. Not exported. */
class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SmsSendReporter.ACTION_SMS_SENT_RESULT) return
        SmsSendReporter.onSendResult(context.applicationContext, resultCode, intent)
    }
}
