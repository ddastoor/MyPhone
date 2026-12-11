package com.myphone.dialer.domain.spam

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

/**
 * Formats and optionally dispatches TRAI DND (1909) unsolicited commercial communication
 * complaints for Indian numbers within TRAI's 3-day reporting window.
 */
object TraiDndReporter {

    const val TRAI_SHORTCODE = "1909"
    const val MAX_WINDOW_MILLIS = 3L * 24L * 60L * 60L * 1_000L

    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yy", Locale.US)

    fun extractIndianTenDigitNumber(
        rawNumber: String?,
        defaultCountryIso: String = "IN",
    ): String? {
        val trimmed = rawNumber?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val startsWithPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length < 10) return null

        if (startsWithPlus) {
            return if (digits.length == 12 && digits.startsWith("91")) {
                digits.substring(2)
            } else {
                null
            }
        }

        if (digits.length == 12 && digits.startsWith("91")) {
            return digits.substring(2)
        }

        val isIndiaIso = defaultCountryIso.equals("IN", ignoreCase = true)
        if (!isIndiaIso) return null

        return when {
            digits.length == 11 && digits.startsWith("0") -> digits.substring(1)
            digits.length == 10 && digits[0] in '1'..'9' -> digits
            else -> null
        }
    }

    fun isEligible(
        rawNumber: String?,
        callTimestampMillis: Long?,
        defaultCountryIso: String = "IN",
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (extractIndianTenDigitNumber(rawNumber, defaultCountryIso) == null) return false
        if (callTimestampMillis != null && callTimestampMillis > 0L) {
            val age = nowMillis - callTimestampMillis
            if (age > MAX_WINDOW_MILLIS) return false
        }
        return true
    }

    fun formatDndSms(
        category: SpamCategory,
        tenDigitNumber: String,
        callTimestampMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val desc = when (category) {
            SpamCategory.TELEMARKETER -> "Unsolicited telemarketing call"
            SpamCategory.SCAM_FRAUD -> "Suspected scam fraud call"
            SpamCategory.ROBOCALL -> "Automated promotional robocall"
            SpamCategory.LOAN_PROMO -> "Unsolicited loan or credit offer"
            SpamCategory.PHISHING -> "Suspected phishing call"
            SpamCategory.OTHER, SpamCategory.NONE -> "Unsolicited commercial call"
        }
        val effectiveMillis = callTimestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
        val dateStr = Instant.ofEpochMilli(effectiveMillis)
            .atZone(zoneId)
            .toLocalDate()
            .format(DATE_FORMATTER)
        return "$desc, $tenDigitNumber, $dateStr"
    }

    fun sendTraiReport(
        context: Context,
        smsBody: String,
        subscriptionId: Int? = null,
    ): Boolean {
        val cleanBody = smsBody.trim()
        if (cleanBody.isEmpty()) return false

        val hasSendSms = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS,
        ) == PackageManager.PERMISSION_GRANTED

        if (hasSendSms) {
            val sent = runCatchingLogged {
                val smsManager = resolveSmsManager(context, subscriptionId) ?: return@runCatchingLogged false
                smsManager.sendTextMessage(
                    TRAI_SHORTCODE,
                    null,
                    cleanBody,
                    com.myphone.dialer.telecom.SmsSendReporter.sentIntent(context, TRAI_SHORTCODE, cleanBody),
                    null,
                )
                true
            }.getOrDefault(false)
            if (sent) {
                Toast.makeText(context, "Sending TRAI DND complaint to 1909…", Toast.LENGTH_SHORT).show()
                return true
            }
        }

        val fallback = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$TRAI_SHORTCODE")).apply {
            putExtra("sms_body", cleanBody)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatchingLogged {
            context.startActivity(fallback)
            true
        }.getOrDefault(false)
        if (!opened) {
            Toast.makeText(context, "Unable to send 1909 SMS complaint", Toast.LENGTH_SHORT).show()
        }
        return opened
    }

    private fun resolveSmsManager(
        context: Context,
        subscriptionId: Int?,
    ): SmsManager? {
        return if (subscriptionId != null && subscriptionId >= 0) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)?.createForSubscriptionId(subscriptionId)
            } else {
                SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
            }
        } else {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
        }
    }
}
