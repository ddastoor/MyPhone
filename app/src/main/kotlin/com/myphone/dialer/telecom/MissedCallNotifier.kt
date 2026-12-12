package com.myphone.dialer.telecom

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telecom.TelecomManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.telecom.PreCallContextHelper
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.ui.PhoneTab
import com.myphone.dialer.ui.components.PhoneDisplayFormatter

/**
 * MyPhone's own missed-call notification (Android hands it to the default phone app): Call back, a
 * Message reply typed right in the notification (sent as SMS), and Remind me in 1 hour. Built from
 * the call log, so it can't be faked by another app's broadcast.
 */
object MissedCallNotifier {

    const val NOTIFICATION_ID = 400_001
    const val REPLY_FAILED_NOTIFICATION_ID = 400_011
    const val ACTION_REPLY = "com.myphone.dialer.action.MISSED_CALL_REPLY"
    const val ACTION_REMIND = "com.myphone.dialer.action.MISSED_CALL_REMIND"
    const val EXTRA_NUMBER = "com.myphone.dialer.extra.MISSED_CALL_NUMBER"
    const val EXTRA_NAME = "com.myphone.dialer.extra.MISSED_CALL_NAME"
    const val KEY_REPLY_TEXT = "missed_call_reply_text"
    const val REMIND_AFTER_MILLIS = 60 * 60_000L
    private const val RECENT_WINDOW_MILLIS = 24 * 60 * 60_000L

    data class Summary(
        val count: Int,
        val latestNumber: String,
        val latestName: String?,
        val latestTimeMillis: Long,
        val otherNames: List<String>,
    ) {
        val title: String
            get() = if (count <= 1) {
                "Missed call from ${latestName ?: PhoneDisplayFormatter.formatNumberForDisplay(latestNumber)}"
            } else {
                "$count missed calls"
            }

        val text: String
            get() = if (count <= 1) {
                if (latestName != null) PhoneDisplayFormatter.formatNumberForDisplay(latestNumber) else "Tap to see Recents"
            } else {
                val who = (listOfNotNull(latestName ?: PhoneDisplayFormatter.formatNumberForDisplay(latestNumber)) + otherNames)
                    .distinct()
                    .take(3)
                "Latest: " + who.joinToString(", ")
            }
    }

    /**
     * What to show for [count] missed calls: the newest missed calls of the last day from the call
     * log, else (log unreadable or behind) just the count and the number Android reported.
     */
    fun summarize(
        count: Int,
        reportedNumber: String?,
        callLog: List<CallLogEntry>,
        nowMillis: Long = System.currentTimeMillis(),
    ): Summary? {
        if (count <= 0) return null
        val missed = callLog
            .filter { it.type == CallDirectionType.MISSED && nowMillis - it.timestampMillis in 0..RECENT_WINDOW_MILLIS }
            .sortedByDescending { it.timestampMillis }
        val latest = missed.firstOrNull()
        val number = latest?.number?.takeIf { it.isNotBlank() } ?: reportedNumber.orEmpty()
        return Summary(
            count = count,
            latestNumber = number,
            latestName = latest?.cachedName?.takeIf { it.isNotBlank() },
            latestTimeMillis = latest?.timestampMillis ?: nowMillis,
            otherNames = missed.drop(1).take(count - 1)
                .map { it.cachedName?.takeIf { n -> n.isNotBlank() } ?: PhoneDisplayFormatter.formatNumberForDisplay(it.number) },
        )
    }

    fun show(context: Context, summary: Summary) {
        CallNotificationManager.ensureChannels(context)
        val number = summary.latestNumber
        val canAct = summary.count == 1 && number.isNotBlank() && number.any { it.isDigit() }
        val openRecents = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, PhoneTab.RECENTS.name)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val publicVersion = NotificationCompat.Builder(context, CallNotificationManager.CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle(if (summary.count <= 1) "Missed call" else "${summary.count} missed calls")
            .build()
        val builder = NotificationCompat.Builder(context, CallNotificationManager.CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle(summary.title)
            .setContentText(summary.text)
            .setWhen(summary.latestTimeMillis)
            .setShowWhen(true)
            .setNumber(summary.count)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setContentIntent(openRecents)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
        if (canAct) {
            val callBack = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID + 1,
                Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            // Inline reply only when MyPhone may send the SMS itself; otherwise "Message" opens the
            // SMS app (a notification action may open an app; a background receiver may not).
            val canSendSms = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
                PackageManager.PERMISSION_GRANTED
            val reply = PendingIntent.getBroadcast(
                context,
                NOTIFICATION_ID + 2,
                actionIntent(context, ACTION_REPLY, number, summary.latestName),
                // Mutable: Android fills in the typed reply.
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            val openSms = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID + 4,
                Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val remind = PendingIntent.getBroadcast(
                context,
                NOTIFICATION_ID + 3,
                actionIntent(context, ACTION_REMIND, number, summary.latestName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val replyInput = RemoteInput.Builder(KEY_REPLY_TEXT).setLabel("Text ${summary.latestName ?: "them"}").build()
            builder
                .addAction(0, "Call back", callBack)
                .addAction(
                    if (canSendSms) {
                        NotificationCompat.Action.Builder(0, "Message", reply)
                            .addRemoteInput(replyInput)
                            .setAllowGeneratedReplies(true)
                            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                            .build()
                    } else {
                        NotificationCompat.Action.Builder(0, "Message", openSms).build()
                    },
                )
                .addAction(0, "Remind in 1h", remind)
        }
        post(context, builder.build())
    }

    /** "Couldn't send your reply": tapping it opens the SMS app with the typed text. */
    fun showReplyFailed(context: Context, number: String, name: String?, text: String, iso: String) {
        val sms = PreCallContextHelper.buildSmsIntent(number, text, iso)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
        CallNotificationManager.ensureChannels(context)
        val open = PendingIntent.getActivity(
            context,
            REPLY_FAILED_NOTIFICATION_ID,
            sms,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val who = name?.takeIf { it.isNotBlank() } ?: PhoneDisplayFormatter.formatNumberForDisplay(number)
        val notification = NotificationCompat.Builder(context, CallNotificationManager.CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle("Couldn't send your reply to $who")
            .setContentText("Tap to send it from your messages app: \"$text\"")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Tap to send it from your messages app:\n$text"))
            .setContentIntent(open)
            .addAction(0, "Send", open)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(REPLY_FAILED_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Notifications turned off.
        }
    }

    private fun actionIntent(context: Context, action: String, number: String, name: String?) =
        Intent(context, MissedCallActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_NUMBER, number)
            putExtra(EXTRA_NAME, name)
        }

    private fun post(context: Context, notification: Notification) {
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Notifications turned off for MyPhone.
        }
    }

    /**
     * Recents was opened: clear MyPhone's notification and Android's missed-call count. Telecom lets
     * the default phone app do this without MODIFY_PHONE_STATE; otherwise it throws and is ignored.
     */
    @android.annotation.SuppressLint("MissingPermission")
    fun clear(context: Context) {
        runCatchingLogged { context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }
        runCatchingLogged { context.getSystemService(TelecomManager::class.java)?.cancelMissedCallsNotification() }
    }
}

/** Android's "show the missed-call notification" hand-off to the default phone app. */
class MissedCallNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        val count = intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0)
        val reported = intent.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER)
        if (count <= 0) {
            runCatchingLogged { context.getSystemService(NotificationManager::class.java)?.cancel(MissedCallNotifier.NOTIFICATION_ID) }
            return
        }
        val pending = goAsync()
        Thread {
            try {
                val app = context.applicationContext as? MyPhoneApplication
                val log = runCatchingLogged {
                    app?.container?.callLogRepository?.let { repo ->
                        repo.refresh()
                        repo.callLogsFlow.value
                    }
                }.getOrNull().orEmpty()
                val summary = MissedCallNotifier.summarize(count, reported, log)
                    ?: MissedCallNotifier.Summary(count, reported.orEmpty(), null, System.currentTimeMillis(), emptyList())
                MissedCallNotifier.show(context, summary)
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** Message (typed in the notification) and Remind in 1h. */
class MissedCallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val number = intent.getStringExtra(MissedCallNotifier.EXTRA_NUMBER)?.takeIf { it.isNotBlank() } ?: return
        val name = intent.getStringExtra(MissedCallNotifier.EXTRA_NAME)
        val app = context.applicationContext as? MyPhoneApplication
        val iso = app?.container?.settingsRepository?.resolveDefaultCountryIso() ?: "US"
        when (intent.action) {
            MissedCallNotifier.ACTION_REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(MissedCallNotifier.KEY_REPLY_TEXT)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    val sent = PreCallContextHelper.sendDirectSms(context, number, text, iso)
                    if (!sent) {
                        // Couldn't send (permission revoked, no service): keep the typed text one tap
                        // away in the SMS app. A receiver isn't allowed to open the app by itself.
                        MissedCallNotifier.showReplyFailed(context, number, name, text, iso)
                    }
                }
                MissedCallNotifier.clear(context)
            }
            MissedCallNotifier.ACTION_REMIND -> {
                val repo = app?.container?.callbackRemindersRepository
                val reminder = repo?.scheduleReminder(
                    phoneNumber = number,
                    displayName = name ?: PhoneDisplayFormatter.formatNumberForDisplay(number),
                    noteText = "Missed call",
                    remindAtMillis = System.currentTimeMillis() + MissedCallNotifier.REMIND_AFTER_MILLIS,
                    defaultCountryIso = iso,
                )
                if (reminder != null) CallbackReminderScheduler.schedule(context, reminder)
                MissedCallNotifier.clear(context)
            }
        }
    }
}
