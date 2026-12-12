package com.myphone.dialer.telecom

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.telecom.Call
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.myphone.dialer.MainActivity
import com.myphone.dialer.R
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.domain.telecom.DialUriBuilder
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.ui.PhoneTab
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.incall.InCallActivity
import com.myphone.dialer.system.runCatchingLogged

object CallNotificationManager {

    const val LEGACY_CHANNEL_INCALL = "myphone_incall_channel"
    const val CHANNEL_INCOMING_CALL = "myphone_incoming_call_channel"
    const val CHANNEL_ONGOING_CALL = "myphone_ongoing_call_channel"
    const val CHANNEL_MISSED = "myphone_missed_channel"
    // v2: the original reminders channel forced VISIBILITY_PUBLIC, which overrode the user's
    // "hide sensitive lock-screen content" choice; channel visibility cannot be changed after creation.
    const val LEGACY_CHANNEL_REMINDERS = "myphone_callback_reminders_channel"
    const val CHANNEL_REMINDERS = "myphone_callback_reminders_v2"
    /** Suggestions and housekeeping (temporary-contact review, client-call calendar, backups): kept
     *  apart from callback reminders so turning these down never silences a reminder. */
    const val CHANNEL_SUGGESTIONS = "myphone_suggestions_backup"
    const val CALL_NOTIFICATION_ID = 1001
    const val REMINDER_NOTIFICATION_BASE_ID = 100_000
    const val FOCUS_SHIELD_NOTIFICATION_BASE_ID = 200_000
    const val QUEUED_CONTEXT_CALL_BASE_ID = 300_000

    const val ACTION_ANSWER = "com.myphone.dialer.action.ANSWER_CALL"
    const val ACTION_DECLINE = "com.myphone.dialer.action.DECLINE_CALL"
    const val ACTION_HANGUP = "com.myphone.dialer.action.HANGUP_CALL"
    const val ACTION_QUEUED_CONTEXT_CALL_NOW = "com.myphone.dialer.action.QUEUED_CONTEXT_CALL_NOW"
    const val ACTION_QUEUED_CONTEXT_CANCEL = "com.myphone.dialer.action.QUEUED_CONTEXT_CANCEL"
    const val EXTRA_QUEUED_CALL_NUMBER = "extra_queued_call_number"
    const val EXTRA_QUEUED_NOTIF_ID = "extra_queued_notif_id"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        // Remove legacy sound-enabled channel so notification audio never competes with Telecom's Ringer
        runCatchingLogged { nm.deleteNotificationChannel(LEGACY_CHANNEL_INCALL) }
        runCatchingLogged { nm.deleteNotificationChannel(LEGACY_CHANNEL_REMINDERS) }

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

        if (nm.getNotificationChannel(CHANNEL_REMINDERS) == null) {
            val remindersChannel = NotificationChannel(
                CHANNEL_REMINDERS,
                context.getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Scheduled callback reminders"
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 300L, 150L, 300L)
                enableLights(true)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }
            nm.createNotificationChannel(remindersChannel)
        }

        if (nm.getNotificationChannel(CHANNEL_SUGGESTIONS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_SUGGESTIONS,
                    "Suggestions & backup",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Temporary contacts to review, client calls to add to Calendar, backup results"
                },
            )
        }
    }

    /** Lock-screen stand-in that reveals neither who to call nor the private note text. */
    private fun buildRedactedPublicVersion(context: Context, channelId: String, title: String): Notification =
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle(title)
            .setContentText("Unlock to see details")
            .build()

    /** Placing a call from a notification must not work from a locked phone. */
    private fun unlockRequiredAction(title: String, intent: PendingIntent): NotificationCompat.Action =
        NotificationCompat.Action.Builder(0, title, intent)
            .setAuthenticationRequired(true)
            .build()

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

    fun buildCallbackReminderNotification(
        context: Context,
        reminder: CallbackReminder,
    ): Notification {
        ensureChannels(context)
        val maskedId = reminder.id.toInt() and 0x3FFF
        val notifId = REMINDER_NOTIFICATION_BASE_ID + maskedId

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, PhoneTab.RECENTS.name)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val hasCallPhone = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE,
        ) == PackageManager.PERMISSION_GRANTED
        val callNowIntent = if (hasCallPhone) {
            PendingIntent.getBroadcast(
                context,
                120_000 + maskedId,
                Intent(context, CallbackReminderReceiver::class.java).apply {
                    action = CallbackReminderReceiver.ACTION_CALL_NOW
                    putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            PendingIntent.getActivity(
                context,
                120_000 + maskedId,
                Intent(Intent.ACTION_DIAL, DialUriBuilder.buildTelUri(reminder.phoneNumber)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val snoozeIntent = PendingIntent.getBroadcast(
            context,
            140_000 + maskedId,
            Intent(context, CallbackReminderReceiver::class.java).apply {
                action = CallbackReminderReceiver.ACTION_SNOOZE_15M
                putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dismissIntent = PendingIntent.getBroadcast(
            context,
            160_000 + maskedId,
            Intent(context, CallbackReminderReceiver::class.java).apply {
                action = CallbackReminderReceiver.ACTION_DISMISS
                putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val targetName = reminder.displayName.takeIf { it.isNotBlank() }
            ?: PhoneDisplayFormatter.formatNumberForDisplay(reminder.phoneNumber)
        val body = reminder.noteText.takeIf { it.isNotBlank() }
            ?: "Scheduled callback • ${PhoneDisplayFormatter.formatNumberForDisplay(reminder.phoneNumber)}"

        return NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle("Call back $targetName")
            .setContentText(body)
            .setContentIntent(contentPendingIntent)
            .setDeleteIntent(dismissIntent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(buildRedactedPublicVersion(context, CHANNEL_REMINDERS, "Callback reminder"))
            .setAutoCancel(true)
            .addAction(unlockRequiredAction("Call Now", callNowIntent))
            .addAction(0, "Snooze 15m", snoozeIntent)
            .build()
    }

    fun showCallbackReminderNotification(
        context: Context,
        reminder: CallbackReminder,
    ) {
        val notification = buildCallbackReminderNotification(context, reminder)
        val notifId = REMINDER_NOTIFICATION_BASE_ID + (reminder.id.toInt() and 0x3FFF)
        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied by user
        }
    }

    fun cancelCallbackReminderNotification(
        context: Context,
        reminderId: Long,
    ) {
        val notifId = REMINDER_NOTIFICATION_BASE_ID + (reminderId.toInt() and 0x3FFF)
        val nm = context.getSystemService(NotificationManager::class.java)
        nm?.cancel(notifId)
    }

    fun showFocusShieldReplyNotification(
        context: Context,
        rawNumber: String,
        displayName: String?,
        message: String,
        defaultCountryIso: String = "US",
    ): Boolean {
        ensureChannels(context)
        val smsIntent = DirectChatHelper.buildSmsWithBodyIntent(
            rawNumber = rawNumber,
            message = message,
            defaultCountryIso = defaultCountryIso,
        ) ?: return false

        val maskedHash = rawNumber.hashCode() and 0x3FFF
        val notifId = FOCUS_SHIELD_NOTIFICATION_BASE_ID + maskedHash
        val replyPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            smsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            220_000 + maskedHash,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val callerLabel = displayName?.takeIf { it.isNotBlank() }
            ?: PhoneDisplayFormatter.formatNumberForDisplay(rawNumber)

        val notification = NotificationCompat.Builder(context, CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle("Focus Shield silenced $callerLabel")
            .setContentText("Tap to send reply: $message")
            .setContentIntent(openAppPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(0, "Send SMS Reply", replyPendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun showQueuedContextCallNotification(
        context: Context,
        rawNumber: String,
        displayName: String? = null,
        contextMessage: String,
    ): Boolean {
        val cleanNumber = rawNumber.trim()
        if (cleanNumber.isEmpty()) return false
        ensureChannels(context)
        val maskedHash = cleanNumber.hashCode() and 0x1FFF
        val notifId = QUEUED_CONTEXT_CALL_BASE_ID + maskedHash

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, PhoneTab.RECENTS.name)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val hasCallPhone = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE,
        ) == PackageManager.PERMISSION_GRANTED
        val callNowPendingIntent = if (hasCallPhone) {
            PendingIntent.getBroadcast(
                context,
                310_000 + maskedHash,
                Intent(context, CallNotificationActionReceiver::class.java).apply {
                    action = ACTION_QUEUED_CONTEXT_CALL_NOW
                    putExtra(EXTRA_QUEUED_CALL_NUMBER, cleanNumber)
                    putExtra(EXTRA_QUEUED_NOTIF_ID, notifId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            PendingIntent.getActivity(
                context,
                310_000 + maskedHash,
                Intent(Intent.ACTION_DIAL, DialUriBuilder.buildTelUri(cleanNumber)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val cancelPendingIntent = PendingIntent.getBroadcast(
            context,
            320_000 + maskedHash,
            Intent(context, CallNotificationActionReceiver::class.java).apply {
                action = ACTION_QUEUED_CONTEXT_CANCEL
                putExtra(EXTRA_QUEUED_NOTIF_ID, notifId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val who = displayName?.takeIf { it.isNotBlank() }
            ?: PhoneDisplayFormatter.formatNumberForDisplay(cleanNumber)
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle("Ready to call $who")
            .setContentText("After sending on WhatsApp, tap Call Now • $contextMessage")
            .setContentIntent(contentPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(buildRedactedPublicVersion(context, CHANNEL_REMINDERS, "Ready to call"))
            .setAutoCancel(true)
            .addAction(unlockRequiredAction("Call Now", callNowPendingIntent))
            .addAction(0, "Cancel", cancelPendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
