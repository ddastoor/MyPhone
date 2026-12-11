package com.myphone.dialer.domain.telecom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.SmsManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.telecom.CallNotificationManager
import com.myphone.dialer.system.runCatchingLogged

enum class PreCallContextChannel(val label: String) {
    SMS("SMS"),
    WHATSAPP("WhatsApp"),
}

/**
 * Pure offline helper for sending a short heads-up SMS (directly via SmsManager when SEND_SMS
 * is granted) or opening pre-filled WhatsApp alongside a 1-tap Call Now banner before dialing.
 */
object PreCallContextHelper {

    val PRESET_LABELS: List<String> = listOf(
        "Urgent - please pick up",
        "Quick 2-min question",
        "At the gate / outside",
    )

    const val MSG_SMS_SENT_CALLING = "Sending context SMS - calling..."
    const val MSG_WHATSAPP_CALL_NOW_HINT = "Tap Send in WhatsApp, then tap 'Call Now' in the top banner"

    fun hasSendSmsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS,
        ) == PackageManager.PERMISSION_GRANTED

    fun formatHeadsUpMessage(contextLabel: String): String {
        val trimmed = contextLabel.trim()
        if (trimmed.isEmpty()) return "Calling now"
        return if (trimmed.startsWith("Calling now", ignoreCase = true)) {
            trimmed
        } else {
            "Calling now: $trimmed"
        }
    }

    fun sendDirectSms(
        context: Context,
        rawNumber: String,
        message: String,
        defaultCountryIso: String = "US",
    ): Boolean {
        val cleanNumber = rawNumber.trim()
        val cleanMessage = message.trim()
        if (cleanNumber.isEmpty() || cleanMessage.isEmpty() || !hasSendSmsPermission(context)) {
            return false
        }
        val destination = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber, defaultCountryIso)
            .ifEmpty { cleanNumber }
        return runCatchingLogged {
            val smsManager = context.getSystemService(SmsManager::class.java)
                ?: @Suppress("DEPRECATION") SmsManager.getDefault()
            val divided = runCatchingLogged { smsManager.divideMessage(cleanMessage) }.getOrNull()
                ?.takeIf { it.isNotEmpty() }
            val parts = divided ?: if (cleanMessage.length > 160) {
                ArrayList(cleanMessage.chunked(153))
            } else {
                arrayListOf(cleanMessage)
            }
            val sentIntents = com.myphone.dialer.telecom.SmsSendReporter
                .sentIntents(context, destination, cleanMessage, parts.size)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(destination, null, parts, sentIntents, null)
            } else {
                smsManager.sendTextMessage(
                    destination,
                    null,
                    parts.firstOrNull() ?: cleanMessage,
                    sentIntents.firstOrNull(),
                    null,
                )
            }
            true
        }.getOrDefault(false)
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
        displayName: String? = null,
    ): Boolean {
        val cleanNumber = rawNumber.trim()
        if (cleanNumber.isEmpty()) {
            emitFeedback(context, "Enter a valid phone number", onFeedback)
            return false
        }
        val formatted = formatHeadsUpMessage(contextText)
        return when (channel) {
            PreCallContextChannel.SMS -> {
                val sentDirectly = sendDirectSms(
                    context = context,
                    rawNumber = cleanNumber,
                    message = formatted,
                    defaultCountryIso = defaultCountryIso,
                )
                val dispatched = if (sentDirectly) {
                    emitFeedback(context, MSG_SMS_SENT_CALLING, onFeedback)
                    true
                } else {
                    val smsIntent = buildSmsIntent(cleanNumber, formatted, defaultCountryIso)
                    if (smsIntent == null) {
                        false
                    } else {
                        runCatchingLogged {
                            context.startActivity(smsIntent)
                            true
                        }.getOrDefault(false)
                    }
                }
                onPlaceCall(cleanNumber)
                dispatched
            }

            PreCallContextChannel.WHATSAPP -> {
                val launched = DirectChatHelper.launchWhatsAppWithMessage(
                    context = context,
                    rawNumber = cleanNumber,
                    message = formatted,
                    defaultCountryIso = defaultCountryIso,
                    onFeedback = onFeedback,
                )
                if (launched) {
                    CallNotificationManager.showQueuedContextCallNotification(
                        context = context,
                        rawNumber = cleanNumber,
                        displayName = displayName,
                        contextMessage = formatted,
                    )
                    emitFeedback(context, MSG_WHATSAPP_CALL_NOW_HINT, onFeedback)
                    true
                } else {
                    onPlaceCall(cleanNumber)
                    false
                }
            }
        }
    }

    private fun emitFeedback(
        context: Context,
        message: String,
        onFeedback: ((String) -> Unit)?,
    ) {
        onFeedback?.invoke(message) ?: Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean =
        runCatchingLogged { intent.resolveActivity(context.packageManager) != null }.getOrDefault(false)
}
