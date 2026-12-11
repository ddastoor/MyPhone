package com.myphone.dialer.domain.telecom

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.system.runCatchingLogged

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

    const val WHATSAPP_PACKAGE = "com.whatsapp"
    const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
    val WHATSAPP_PACKAGES = listOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE)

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

    fun buildWhatsAppMessageUri(
        rawNumber: String,
        message: String,
        defaultCountryIso: String = "US",
    ): String {
        val normalized = normalizeE164ForChat(rawNumber, defaultCountryIso)
        if (normalized.isEmpty()) return ""
        val digitsOnly = normalized.removePrefix("+")
        if (digitsOnly.isEmpty()) return ""
        val cleanMessage = message.trim()
        return if (cleanMessage.isEmpty()) {
            "whatsapp://send?phone=$digitsOnly"
        } else {
            "whatsapp://send?phone=$digitsOnly&text=${Uri.encode(cleanMessage)}"
        }
    }

    fun buildWhatsAppMessageIntent(
        rawNumber: String,
        message: String = "",
        defaultCountryIso: String = "US",
        packageName: String? = null,
    ): Intent? {
        val uriString = buildWhatsAppMessageUri(rawNumber, message, defaultCountryIso)
        if (uriString.isEmpty()) return null
        return Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    fun buildSmsWithBodyIntent(
        rawNumber: String,
        message: String = "",
        defaultCountryIso: String = "US",
    ): Intent? {
        val normalized = normalizeE164ForChat(rawNumber, defaultCountryIso)
        if (normalized.isEmpty()) return null
        return Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$normalized")).apply {
            val cleanMessage = message.trim()
            if (cleanMessage.isNotEmpty()) {
                putExtra("sms_body", cleanMessage)
            }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    fun launchWhatsAppWithMessage(
        context: Context,
        rawNumber: String,
        message: String = "",
        defaultCountryIso: String = "US",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val genericIntent = buildWhatsAppMessageIntent(
            rawNumber = rawNumber,
            message = message,
            defaultCountryIso = defaultCountryIso,
            packageName = null,
        )
        if (genericIntent == null) {
            val msg = "Enter a valid phone number for WhatsApp"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }

        for (pkg in WHATSAPP_PACKAGES) {
            val targeted = buildWhatsAppMessageIntent(
                rawNumber = rawNumber,
                message = message,
                defaultCountryIso = defaultCountryIso,
                packageName = pkg,
            ) ?: continue
            if (isResolvable(context, targeted)) {
                val started = runCatchingLogged {
                    context.startActivity(targeted)
                    true
                }.getOrDefault(false)
                if (started) return true
            }
        }

        val launchedGeneric = runCatchingLogged {
            context.startActivity(genericIntent)
            true
        }.getOrDefault(false)
        if (launchedGeneric) return true

        val smsIntent = buildSmsWithBodyIntent(rawNumber, message, defaultCountryIso)
        val fallbackLaunched = smsIntent != null && runCatchingLogged {
            context.startActivity(smsIntent)
            true
        }.getOrDefault(false)
        val msg = if (fallbackLaunched) {
            "WhatsApp is not installed; opened SMS instead"
        } else {
            "WhatsApp is not installed on this device"
        }
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return fallbackLaunched
    }

    fun launchDirectChat(
        context: Context,
        rawNumber: String,
        platform: DirectChatPlatform,
        defaultCountryIso: String = "US",
        onFeedback: ((String) -> Unit)? = null,
        initialMessage: String = "",
    ): Boolean {
        val cleanMessage = initialMessage.trim()
        if (platform == DirectChatPlatform.WHATSAPP) {
            if (cleanMessage.isNotEmpty()) {
                return launchWhatsAppWithMessage(
                    context = context,
                    rawNumber = rawNumber,
                    message = cleanMessage,
                    defaultCountryIso = defaultCountryIso,
                    onFeedback = onFeedback,
                )
            }
            for (pkg in WHATSAPP_PACKAGES) {
                val targeted = buildWhatsAppMessageIntent(
                    rawNumber = rawNumber,
                    message = "",
                    defaultCountryIso = defaultCountryIso,
                    packageName = pkg,
                ) ?: break
                if (isResolvable(context, targeted)) {
                    val started = runCatchingLogged {
                        context.startActivity(targeted)
                        true
                    }.getOrDefault(false)
                    if (started) return true
                }
            }
        }

        val intent = if (platform == DirectChatPlatform.SMS && cleanMessage.isNotEmpty()) {
            buildSmsWithBodyIntent(rawNumber, cleanMessage, defaultCountryIso)
        } else {
            buildPlatformIntent(rawNumber, platform, defaultCountryIso)
        }
        if (intent == null) {
            val msg = "Enter a valid phone number for ${platform.label}"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }

        val launched = runCatchingLogged {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (launched) return true

        if (platform != DirectChatPlatform.SMS) {
            val smsIntent = if (cleanMessage.isNotEmpty()) {
                buildSmsWithBodyIntent(rawNumber, cleanMessage, defaultCountryIso)
            } else {
                buildPlatformIntent(rawNumber, DirectChatPlatform.SMS, defaultCountryIso)
            }
            val fallbackLaunched = smsIntent != null && runCatchingLogged {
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

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return runCatchingLogged {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
