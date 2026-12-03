package com.myphone.dialer.domain.telecom

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer

enum class DirectChatPlatform(
    val label: String,
    val testTag: String,
) {
    WHATSAPP("WhatsApp", "direct_chat_option_whatsapp"),
    SIGNAL("Signal", "direct_chat_option_signal"),
    TELEGRAM("Telegram", "direct_chat_option_telegram"),
    SMS("SMS", "direct_chat_option_sms"),
}

/**
 * Normalizes unsaved numbers via [PhoneNumberNormalizer] and constructs deep-link intents
 * for WhatsApp, Signal, Telegram, and SMS completely offline.
 */
object DirectChatHelper {

    fun normalizeE164ForChat(
        rawNumber: String,
        defaultCountryIso: String = "US",
    ): String {
        return PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
    }

    fun buildPlatformUriString(
        rawNumber: String,
        platform: DirectChatPlatform,
        defaultCountryIso: String = "US",
    ): String {
        val normalized = normalizeE164ForChat(rawNumber, defaultCountryIso)
        if (normalized.isEmpty()) return ""
        val digitsOnly = normalized.removePrefix("+")
        val signalNumber = if (normalized.startsWith("+")) normalized else "+$digitsOnly"
        return when (platform) {
            DirectChatPlatform.WHATSAPP -> "whatsapp://send?phone=$digitsOnly"
            DirectChatPlatform.SIGNAL -> "sgnl://signal.me/#p/$signalNumber"
            DirectChatPlatform.TELEGRAM -> "tg://resolve?phone=$digitsOnly"
            DirectChatPlatform.SMS -> "smsto:$normalized"
        }
    }

    fun buildPlatformIntent(
        rawNumber: String,
        platform: DirectChatPlatform,
        defaultCountryIso: String = "US",
    ): Intent? {
        val uriString = buildPlatformUriString(rawNumber, platform, defaultCountryIso)
        if (uriString.isEmpty()) return null
        val action = if (platform == DirectChatPlatform.SMS) {
            Intent.ACTION_SENDTO
        } else {
            Intent.ACTION_VIEW
        }
        return Intent(action, Uri.parse(uriString)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    fun launchDirectChat(
        context: Context,
        rawNumber: String,
        platform: DirectChatPlatform,
        defaultCountryIso: String = "US",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val intent = buildPlatformIntent(rawNumber, platform, defaultCountryIso)
        if (intent == null) {
            val msg = "Enter a valid phone number for ${platform.label}"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }

        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (launched) return true

        if (platform != DirectChatPlatform.SMS) {
            val smsIntent = buildPlatformIntent(rawNumber, DirectChatPlatform.SMS, defaultCountryIso)
            val fallbackLaunched = smsIntent != null && runCatching {
                context.startActivity(smsIntent)
                true
            }.getOrDefault(false)
            val msg = if (fallbackLaunched) {
                "${platform.label} is not installed; opened SMS instead"
            } else {
                "${platform.label} is not installed on this device"
            }
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return fallbackLaunched
        }

        val msg = "No messaging app available"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }
}
