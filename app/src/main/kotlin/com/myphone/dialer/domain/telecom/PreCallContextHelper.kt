package com.myphone.dialer.domain.telecom

import android.content.Context
import android.content.Intent
import android.widget.Toast

enum class PreCallContextChannel(val label: String) {
    SMS("SMS"),
    WHATSAPP("WhatsApp"),
}

/**
 * Pure offline helper for sending a short heads-up SMS or WhatsApp note immediately before dialing.
 */
object PreCallContextHelper {

    val PRESET_LABELS: List<String> = listOf(
        "Urgent - please pick up",
        "Quick 2-min question",
        "At the gate / outside",
    )

    fun formatHeadsUpMessage(contextLabel: String): String {
        val trimmed = contextLabel.trim()
        if (trimmed.isEmpty()) return "Calling now"
        return if (trimmed.startsWith("Calling now", ignoreCase = true)) {
            trimmed
        } else {
            "Calling now: $trimmed"
        }
    }

    fun buildSmsIntent(
        rawNumber: String,
        message: String,
        defaultCountryIso: String = "US",
    ): Intent? = DirectChatHelper.buildSmsWithBodyIntent(
        rawNumber = rawNumber,
        message = message,
        defaultCountryIso = defaultCountryIso,
    )

    fun buildWhatsAppIntent(
        context: Context,
        rawNumber: String,
        message: String,
        defaultCountryIso: String = "US",
    ): Intent? {
        for (pkg in DirectChatHelper.WHATSAPP_PACKAGES) {
            val targeted = DirectChatHelper.buildWhatsAppMessageIntent(
                rawNumber = rawNumber,
                message = message,
                defaultCountryIso = defaultCountryIso,
                packageName = pkg,
            ) ?: return null
            if (isResolvable(context, targeted)) {
                return targeted
            }
        }
        return DirectChatHelper.buildWhatsAppMessageIntent(
            rawNumber = rawNumber,
            message = message,
            defaultCountryIso = defaultCountryIso,
            packageName = null,
        )
    }

    fun dispatchAndCall(
        context: Context,
        rawNumber: String,
        contextText: String,
        channel: PreCallContextChannel,
        defaultCountryIso: String = "US",
        onPlaceCall: (String) -> Unit,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val cleanNumber = rawNumber.trim()
        if (cleanNumber.isEmpty()) {
            val msg = "Enter a valid phone number"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }
        val formatted = formatHeadsUpMessage(contextText)
        val launched = when (channel) {
            PreCallContextChannel.WHATSAPP -> {
                DirectChatHelper.launchWhatsAppWithMessage(
                    context = context,
                    rawNumber = cleanNumber,
                    message = formatted,
                    defaultCountryIso = defaultCountryIso,
                    onFeedback = onFeedback,
                )
            }
            PreCallContextChannel.SMS -> {
                val smsIntent = buildSmsIntent(cleanNumber, formatted, defaultCountryIso)
                if (smsIntent == null) {
                    false
                } else {
                    runCatching {
                        context.startActivity(smsIntent)
                        true
                    }.getOrDefault(false)
                }
            }
        }
        onPlaceCall(cleanNumber)
        return launched
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean =
        runCatching { intent.resolveActivity(context.packageManager) != null }.getOrDefault(false)
}
