package com.myphone.dialer.domain.telecom

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import com.myphone.dialer.system.runCatchingLogged

/**
 * Feature #2: "Just Came Out of a Meeting" Missed-Call Batch Triage evaluator.
 */
data class MissedCallTriageItem(
    val phoneKey: String,
    val phoneNumber: String,
    val displayName: String,
    val missedCount: Int,
    val latestTimestampMillis: Long,
)

object MissedCallTriageEvaluator {

    const val DEFAULT_WINDOW_MILLIS: Long = 12L * 3_600_000L

    fun evaluate(
        callLogs: List<CallLogEntry>,
        dismissedKeys: Set<String> = emptySet(),
        dismissedUpToByPhoneKey: Map<String, Long> = emptyMap(),
        defaultCountryIso: String = "US",
        nowMillis: Long = System.currentTimeMillis(),
        windowMillis: Long = DEFAULT_WINDOW_MILLIS,
    ): List<MissedCallTriageItem> {
        val cutoff = nowMillis - windowMillis
        val recent = callLogs.filter { it.timestampMillis in cutoff..nowMillis }
        if (recent.isEmpty()) return emptyList()

        // Track latest answered/outgoing contact per normalized key
        val latestContactedByKey = HashMap<String, Long>()
        for (entry in recent) {
            if (entry.type == CallDirectionType.OUTGOING ||
                (entry.type == CallDirectionType.INCOMING && entry.durationSeconds > 0L)
            ) {
                val key = normalizeKey(entry.number, defaultCountryIso) ?: continue
                val prev = latestContactedByKey[key] ?: Long.MIN_VALUE
                if (entry.timestampMillis > prev) {
                    latestContactedByKey[key] = entry.timestampMillis
                }
            }
        }

        val groupedMissed = LinkedHashMap<String, MutableList<CallLogEntry>>()
        for (entry in recent.sortedByDescending { it.timestampMillis }) {
            if (entry.type != CallDirectionType.MISSED) continue
            if (entry.isSpamEntry || !entry.blockReasonLabel.isNullOrBlank()) continue
            val key = normalizeKey(entry.number, defaultCountryIso) ?: continue
            if (key in dismissedKeys) continue
            val dismissedUpTo = dismissedUpToByPhoneKey[key]
            if (dismissedUpTo != null && entry.timestampMillis <= dismissedUpTo) continue
            val answeredAfter = latestContactedByKey[key]
            if (answeredAfter != null && answeredAfter >= entry.timestampMillis) continue
            groupedMissed.getOrPut(key) { mutableListOf() }.add(entry)
        }

        return groupedMissed.entries.map { (key, entries) ->
            val latest = entries.first()
            val bestName = entries.firstNotNullOfOrNull { it.cachedName?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            MissedCallTriageItem(
                phoneKey = key,
                phoneNumber = latest.number,
                displayName = bestName,
                missedCount = entries.size,
                latestTimestampMillis = latest.timestampMillis,
            )
        }.sortedByDescending { it.latestTimestampMillis }
    }

    private fun normalizeKey(rawNumber: String, defaultCountryIso: String): String? {
        val clean = rawNumber.trim()
        if (clean.isEmpty()) return null
        return PhoneNumberNormalizer.normalizeLookupKey(clean, defaultCountryIso).ifEmpty { clean }
    }
}

/**
 * Feature #3: 1-Tap "Free to Talk?" Polite Ping (WhatsApp first, automatic SMS fallback).
 */
object PolitePingHelper {

    const val DEFAULT_POLITE_PING_MESSAGE = "Hey! Free for a quick call?"
    const val MISSED_CALL_PING_MESSAGE = "Hey! Just saw your missed call — I'll call you right back."

    fun buildSmsPingIntent(rawNumber: String, message: String): Intent {
        val cleanNumber = rawNumber.trim()
        val normalized = PhoneNumberNormalizer.sanitizeIncomingHandle(cleanNumber).ifEmpty { cleanNumber }
        return Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:$normalized")
            putExtra("sms_body", message.trim())
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    fun sendPing(
        context: Context,
        rawNumber: String,
        message: String = DEFAULT_POLITE_PING_MESSAGE,
        defaultCountryIso: String = "US",
    ): Boolean {
        val cleanNumber = rawNumber.trim()
        if (cleanNumber.isEmpty()) return false
        val body = message.trim().ifEmpty { DEFAULT_POLITE_PING_MESSAGE }

        val launchedWa = DirectChatHelper.launchWhatsAppWithMessage(
            context = context,
            rawNumber = cleanNumber,
            message = body,
            defaultCountryIso = defaultCountryIso,
        )
        if (launchedWa) return true

        val smsIntent = buildSmsPingIntent(cleanNumber, body)
        return runCatchingLogged {
            context.startActivity(smsIntent)
            true
        }.getOrDefault(false)
    }
}

/**
 * Feature #6: Smart Copy Formatter (Name + Number, 10-Digit Clean for forms, International E.164).
 */
data class SmartCopyOptions(
    val nameAndNumber: String,
    val cleanDigitsForForms: String,
    val e164International: String,
)

object SmartCopyFormatter {

    fun buildOptions(
        rawNumber: String,
        displayName: String = "",
        defaultCountryIso: String = "US",
    ): SmartCopyOptions {
        val cleanRaw = rawNumber.trim()
        val formatted = PhoneDisplayFormatter.formatNumberForDisplay(cleanRaw).ifBlank { cleanRaw }
        val cleanName = displayName.trim()
        val nameAndNumber = if (cleanName.isNotEmpty() && !cleanName.equals(cleanRaw, ignoreCase = true)) {
            "$cleanName: $formatted"
        } else {
            formatted
        }

        val dialPart = cleanRaw.substringBefore(',').substringBefore(';').trim()
        val digitsOnly = dialPart.filter { it in '0'..'9' }
        val callingCode = PhoneNumberNormalizer.callingCodeForCountry(defaultCountryIso.uppercase(Locale.ROOT))
        val cleanDigitsForForms = when {
            callingCode != null &&
                digitsOnly.startsWith(callingCode) &&
                digitsOnly.length - callingCode.length == 10 -> digitsOnly.drop(callingCode.length)
            digitsOnly.length == 11 && digitsOnly.startsWith("0") -> digitsOnly.drop(1)
            digitsOnly.length > 10 && digitsOnly.takeLast(10).length == 10 && dialPart.startsWith("+") &&
                (digitsOnly.length in 11..13) -> digitsOnly.takeLast(10)
            else -> digitsOnly.ifEmpty { cleanRaw }
        }

        val isUssdOrShortCode = dialPart.startsWith("*") || dialPart.startsWith("#") || digitsOnly.length < 7
        val e164Digits = if (isUssdOrShortCode) "" else DirectChatHelper.normalizeE164ForChat(dialPart, defaultCountryIso)
        val e164 = when {
            e164Digits.startsWith("+") -> e164Digits
            e164Digits.isNotEmpty() && e164Digits.all { it in '0'..'9' } && e164Digits.length >= 7 -> "+$e164Digits"
            else -> PhoneNumberNormalizer.sanitizeIncomingHandle(dialPart).ifEmpty { cleanRaw }
        }

        return SmartCopyOptions(
            nameAndNumber = nameAndNumber,
            cleanDigitsForForms = cleanDigitsForForms,
            e164International = e164,
        )
    }

    fun copyToClipboard(context: Context, label: String, value: String): Boolean {
        return runCatchingLogged {
            val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
            cm.setPrimaryClip(ClipData.newPlainText(label, value))
            true
        }.getOrDefault(false)
    }
}

/**
 * Feature #7: In-memory tracker for "Dial Privately (No History)" calls.
 * Never writes private numbers to disk; auto-expires entries after 2 hours.
 */
object PrivateDialSessionTracker {

    private const val ENTRY_TTL_MILLIS = 2L * 3_600_000L
    private val pendingPrivateCalls = ConcurrentHashMap<String, Long>()

    fun markNextCallPrivate(
        rawNumber: String?,
        defaultCountryIso: String = "US",
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val key = normalizeKey(rawNumber, defaultCountryIso) ?: return
        pruneExpired(nowMillis)
        pendingPrivateCalls[key] = nowMillis
    }

    fun isMarkedPrivate(
        rawNumber: String?,
        defaultCountryIso: String = "US",
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val key = normalizeKey(rawNumber, defaultCountryIso) ?: return false
        pruneExpired(nowMillis)
        val markedAt = pendingPrivateCalls[key] ?: return false
        return (nowMillis - markedAt) <= ENTRY_TTL_MILLIS
    }

    fun consumeIfPrivate(
        rawNumber: String?,
        defaultCountryIso: String = "US",
        nowMillis: Long = System.currentTimeMillis(),
    ): Long? {
        val key = normalizeKey(rawNumber, defaultCountryIso) ?: return null
        pruneExpired(nowMillis)
        val markedAt = pendingPrivateCalls.remove(key) ?: return null
        return if ((nowMillis - markedAt) <= ENTRY_TTL_MILLIS) markedAt else null
    }

    fun clearAll() {
        pendingPrivateCalls.clear()
    }

    private fun pruneExpired(nowMillis: Long) {
        val iterator = pendingPrivateCalls.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if ((nowMillis - entry.value) > ENTRY_TTL_MILLIS) {
                iterator.remove()
            }
        }
    }

    private fun normalizeKey(rawNumber: String?, defaultCountryIso: String): String? {
        val clean = rawNumber?.trim().orEmpty()
        if (clean.isEmpty()) return null
        return PhoneNumberNormalizer.normalizeLookupKey(clean, defaultCountryIso).ifEmpty { clean }
    }
}
