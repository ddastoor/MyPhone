package com.myphone.dialer.ui.incall

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.myphone.dialer.R
import com.myphone.dialer.domain.telecom.VoiceMessageSender
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CallNotificationManager
import java.io.File

/**
 * Step 2 of sending a voicemail on WhatsApp. Step 1 opened their chat with the text "Voicemail for my
 * call at <date time>" (you tap Send); this opens the same chat with the recording attached (you tap
 * Send again), so the audio always arrives right under its timestamp. Started from MyPhone's
 * "Send the recording" button or its notification; shows nothing itself.
 */
class SendVoicemailAudioActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_AUDIO_PATH)
        val number = intent.getStringExtra(EXTRA_NUMBER)
        val countryIso = intent.getStringExtra(EXTRA_COUNTRY_ISO) ?: "US"
        cancelNotification(this)
        val file = path?.let(::File)?.takeIf { isVoiceNoteFile(this, it) && it.exists() }
        val opened = file != null && !number.isNullOrBlank() &&
            VoiceMessageSender.openWhatsAppWithAudio(this, number, file, countryIso)
        if (!opened) {
            Toast.makeText(this, "Couldn't open WhatsApp. The recording is in Voice Memos.", Toast.LENGTH_SHORT).show()
        }
        // The voicemail is done: close the "send the recording" step if MyPhone still shows it.
        CallManager.clearUnansweredOutgoingNotePrompt()
        finish()
    }

    companion object {
        const val EXTRA_AUDIO_PATH = "com.myphone.dialer.extra.VOICEMAIL_AUDIO_PATH"
        const val EXTRA_NUMBER = "com.myphone.dialer.extra.VOICEMAIL_NUMBER"
        const val EXTRA_COUNTRY_ISO = "com.myphone.dialer.extra.VOICEMAIL_COUNTRY_ISO"
        private const val NOTIFICATION_ID = 230_001

        /** Only recordings MyPhone made can be sent from here. */
        internal fun isVoiceNoteFile(context: Context, file: File): Boolean = runCatchingLogged {
            val dir = File(context.filesDir, "voice_notes").canonicalFile
            file.canonicalFile.parentFile == dir
        }.getOrDefault(false)

        fun buildIntent(context: Context, audioFile: File, number: String, countryIso: String): Intent =
            Intent(context, SendVoicemailAudioActivity::class.java).apply {
                putExtra(EXTRA_AUDIO_PATH, audioFile.absolutePath)
                putExtra(EXTRA_NUMBER, number)
                putExtra(EXTRA_COUNTRY_ISO, countryIso)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        /** "Send the voicemail recording to Aarav": one tap from WhatsApp after sending the text. */
        fun postNotification(
            context: Context,
            audioFile: File,
            number: String,
            countryIso: String,
            recipientLabel: String,
        ): Boolean {
            CallNotificationManager.ensureChannels(context)
            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                buildIntent(context, audioFile, number, countryIso),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CallNotificationManager.CHANNEL_MISSED)
                .setSmallIcon(R.drawable.ic_phone_notification)
                .setContentTitle("Send the voicemail recording to $recipientLabel")
                .setContentText("After sending the text in WhatsApp, tap here to attach the recording.")
                .setContentIntent(pendingIntent)
                .addAction(0, "Attach recording", pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setTimeoutAfter(NOTIFICATION_TIMEOUT_MILLIS)
                .build()
            return try {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
                true
            } catch (_: SecurityException) {
                false // Notifications not allowed: MyPhone's own "Send the recording" button remains.
            }
        }

        fun cancelNotification(context: Context) {
            runCatchingLogged { context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }
        }

        private const val NOTIFICATION_TIMEOUT_MILLIS = 60 * 60_000L
    }
}
