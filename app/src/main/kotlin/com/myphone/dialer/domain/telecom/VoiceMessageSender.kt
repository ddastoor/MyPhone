package com.myphone.dialer.domain.telecom

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.system.runCatchingLogged
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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

    private val LABEL_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.ROOT)

    /** File names can't hold "/" or ":". */
    private val FILE_NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy HH.mm", Locale.ROOT)

    /** "Voicemail for my call at 11/12/2026 14:35" (day, month, year, hour, minute of the call). */
    fun voicemailLabel(callStartedAtMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "Voicemail for my call at " + Instant.ofEpochMilli(callStartedAtMillis).atZone(zone).format(LABEL_TIME)

    /** The clip's file name as it shows in WhatsApp or another app: "Voicemail for my call at 11-12-2026 14.35.m4a". */
    fun voicemailFileName(callStartedAtMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "Voicemail for my call at " + Instant.ofEpochMilli(callStartedAtMillis).atZone(zone).format(FILE_NAME_TIME) + ".m4a"

    /**
     * The text that goes with the clip: on WhatsApp it is sent as its own message right before the
     * recording (WhatsApp drops captions on audio), elsewhere as the share text. The voicemail label
     * with the call's date and time, then what you typed.
     */
    fun caption(typedText: String, callStartedAtMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val typed = typedText.trim()
        val label = voicemailLabel(callStartedAtMillis, zone)
        return if (typed.isEmpty()) label else "$label: $typed"
    }

    /**
     * The SMS that goes with the clip, starting with "Voicemail for my call at <date time>" and saying
     * where the recording is, plus what you typed. With the recording kept back, only typed text is
     * sent (as an ordinary note); empty when there is nothing to say.
     */
    fun smsText(
        typedText: String,
        audioRoute: AudioRoute,
        callStartedAtMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val typed = typedText.trim()
        val label = voicemailLabel(callStartedAtMillis, zone)
        return when (audioRoute) {
            AudioRoute.WHATSAPP ->
                if (typed.isEmpty()) "$label has been sent to you on WhatsApp." else "$label (sent on WhatsApp): $typed"
            AudioRoute.OTHER_APP ->
                if (typed.isEmpty()) "$label has been sent to you." else "$label: $typed"
            AudioRoute.NONE ->
                if (typed.isEmpty()) "" else UnansweredCallNoteFormatter.formatOutgoingNote(typed, callStartedAtMillis, zone)
        }
    }

    /**
     * Renames the recording to [voicemailFileName] (" (2)", " (3)"... if two calls share the minute), so
     * the person sees what it is. Returns the renamed file, or [clip] when renaming isn't possible.
     */
    fun renameForSending(clip: File, callStartedAtMillis: Long, zone: ZoneId = ZoneId.systemDefault()): File {
        val baseName = voicemailFileName(callStartedAtMillis, zone)
        if (clip.name == baseName) return clip
        val dir = clip.parentFile ?: return clip
        val stem = baseName.removeSuffix(".m4a")
        var target = File(dir, baseName)
        var n = 2
        while (target.exists()) {
            target = File(dir, "$stem ($n).m4a")
            n++
        }
        return if (runCatchingLogged { clip.renameTo(target) }.getOrDefault(false)) target else clip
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

    fun buildShareIntent(audioUri: Uri, label: String, caption: String = ""): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = AUDIO_MIME
            putExtra(Intent.EXTRA_STREAM, audioUri)
            putExtra(Intent.EXTRA_SUBJECT, caption.ifBlank { "Voice message for $label" })
            if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
            clipData = ClipData.newRawUri("Voice message", audioUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Send voice message to $label").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** The share sheet with the clip (Telegram, Signal, Gmail, Drive...). */
    fun shareAudio(context: Context, audioFile: File, label: String, caption: String = ""): Boolean {
        val uri = contentUri(context, audioFile) ?: return false
        return runCatchingLogged {
            context.startActivity(buildShareIntent(uri, label, caption))
            true
        }.getOrDefault(false)
    }

    private fun contentUri(context: Context, file: File): Uri? {
        if (!file.exists() || file.length() <= 0L) return null
        val authority = "${context.packageName}.fileprovider"
        return runCatchingLogged {
            try {
                FileProvider.getUriForFile(context, authority, file)
            } catch (_: IllegalArgumentException) {
                DocumentShareHelper.evictFileProviderCache(authority)
                FileProvider.getUriForFile(context, authority, file)
            }
        }.getOrNull()
    }
}
