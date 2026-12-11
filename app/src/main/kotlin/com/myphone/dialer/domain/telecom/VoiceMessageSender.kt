package com.myphone.dialer.domain.telecom

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.myphone.dialer.system.runCatchingLogged
import java.io.File

/**
 * Sends the voice message recorded after an unanswered call. MyPhone has no internet, so the clip
 * leaves the phone through an app that does: it opens that person's WhatsApp chat with the clip
 * attached (you tap Send; MyPhone never sends in WhatsApp), or any other app from the share sheet.
 * A short SMS can go along, so they know to look.
 */
object VoiceMessageSender {

    const val AUDIO_MIME = "audio/mp4"

    /** Where the recording goes besides the SMS. */
    enum class AudioRoute { WHATSAPP, OTHER_APP, NONE }

    /** WhatsApp's extra for opening the share in one chat ("<digits>@s.whatsapp.net"). */
    private const val EXTRA_WHATSAPP_JID = "jid"

    fun isWhatsAppInstalled(context: Context): Boolean = DirectChatHelper.WHATSAPP_PACKAGES.any { pkg ->
        runCatchingLogged {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }

    /**
     * The SMS that goes with the clip: what you typed, or, with nothing typed, a line saying a voice
     * message is waiting. Empty when there is nothing to say.
     */
    fun smsBody(typedText: String, audioRoute: AudioRoute): String {
        val typed = typedText.trim()
        return when {
            typed.isNotEmpty() && audioRoute == AudioRoute.WHATSAPP -> "$typed (Voice message on WhatsApp too.)"
            typed.isNotEmpty() -> typed
            audioRoute == AudioRoute.WHATSAPP -> "I tried calling you. I've sent you a voice message on WhatsApp."
            audioRoute == AudioRoute.OTHER_APP -> "I tried calling you. I've sent you a voice message."
            else -> ""
        }
    }

    /** The WhatsApp chat id for a number: its international digits, e.g. 919820417392. */
    fun whatsAppJid(rawNumber: String, defaultCountryIso: String): String? {
        val digits = DirectChatHelper.normalizeE164ForChat(rawNumber, defaultCountryIso).filter { it in '0'..'9' }
        return if (digits.length >= 7) "$digits@s.whatsapp.net" else null
    }

    fun buildWhatsAppAudioIntent(
        audioUri: Uri,
        rawNumber: String,
        packageName: String,
        defaultCountryIso: String,
        caption: String = "",
    ): Intent = Intent(Intent.ACTION_SEND).apply {
        type = AUDIO_MIME
        setPackage(packageName)
        putExtra(Intent.EXTRA_STREAM, audioUri)
        clipData = ClipData.newRawUri("Voice message", audioUri)
        whatsAppJid(rawNumber, defaultCountryIso)?.let { putExtra(EXTRA_WHATSAPP_JID, it) }
        if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption.trim())
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Opens their WhatsApp (or WhatsApp Business) chat with the clip attached, ready for you to send. */
    fun openWhatsAppWithAudio(
        context: Context,
        rawNumber: String,
        audioFile: File,
        defaultCountryIso: String,
        caption: String = "",
    ): Boolean {
        val uri = contentUri(context, audioFile) ?: return false
        for (pkg in DirectChatHelper.WHATSAPP_PACKAGES) {
            val intent = buildWhatsAppAudioIntent(uri, rawNumber, pkg, defaultCountryIso, caption)
            val resolvable = runCatchingLogged {
                context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
            }.getOrDefault(false)
            if (!resolvable) continue
            val started = runCatchingLogged {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }

    fun buildShareIntent(audioUri: Uri, label: String): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = AUDIO_MIME
            putExtra(Intent.EXTRA_STREAM, audioUri)
            putExtra(Intent.EXTRA_SUBJECT, "Voice message for $label")
            clipData = ClipData.newRawUri("Voice message", audioUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Send voice message to $label").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** The share sheet with the clip (Telegram, Signal, Gmail, Drive...). */
    fun shareAudio(context: Context, audioFile: File, label: String): Boolean {
        val uri = contentUri(context, audioFile) ?: return false
        return runCatchingLogged {
            context.startActivity(buildShareIntent(uri, label))
            true
        }.getOrDefault(false)
    }

    private fun contentUri(context: Context, file: File): Uri? {
        if (!file.exists() || file.length() <= 0L) return null
        return runCatchingLogged {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }
}
