package com.myphone.dialer.domain.telecom

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer

/**
 * Extracts clean subscriber digits, copies them to the clipboard, and launches
 * an installed UPI / payment app chooser with a safe clipboard-only fallback.
 */
object PaymentLaunchHelper {

    fun extractPayableNumber(
        rawNumber: String,
        defaultCountryIso: String = "US",
    ): String {
        val normalized = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        if (normalized.isEmpty()) return ""
        val digitsOnly = normalized.filter { it in '0'..'9' }
        if (digitsOnly.isEmpty()) return ""
        val split = PhoneNumberNormalizer.splitCountryCode(digitsOnly)
        if (split != null && split.second.length >= 10) {
            return split.second
        }
        return if (digitsOnly.length > 10) digitsOnly.takeLast(10) else digitsOnly
    }

    fun buildUpiIntent(): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun launchPayNumber(
        context: Context,
        rawNumber: String,
        defaultCountryIso: String = "US",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val payable = extractPayableNumber(rawNumber, defaultCountryIso)
        if (payable.isEmpty()) {
            val msg = "No valid phone number to copy for payment"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }

        runCatching {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Phone number", payable))
        }

        val upiIntent = buildUpiIntent()
        val hasUpiHandler = runCatching {
            context.packageManager.queryIntentActivities(upiIntent, 0).isNotEmpty()
        }.getOrDefault(false)

        if (hasUpiHandler) {
            val launched = runCatching {
                val chooser = Intent.createChooser(upiIntent, "Pay $payable via UPI").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                true
            }.getOrDefault(false)
            if (launched) {
                val msg = "Copied $payable — choose a payment app"
                onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                return true
            }
        }

        val fallbackMsg = "Copied $payable to clipboard (no UPI app installed)"
        onFeedback?.invoke(fallbackMsg) ?: Toast.makeText(context, fallbackMsg, Toast.LENGTH_SHORT).show()
        return false
    }
}
