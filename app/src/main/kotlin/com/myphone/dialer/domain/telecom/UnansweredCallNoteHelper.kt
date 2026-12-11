package com.myphone.dialer.domain.telecom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.DisconnectCause
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

enum class SmartSmsEncoding(val label: String) {
    GSM_7("GSM-7"),
    UNICODE("Unicode"),
}

data class SmsLengthAnalysis(
    val normalizedText: String,
    val encoding: SmartSmsEncoding,
    val codeUnitCount: Int,
    val singlePartLimit: Int,
    val multipartLimit: Int,
    val partsCount: Int,
    val isLongSms: Boolean,
    val normalizedPunctuationCount: Int,
) {
    val activeLimit: Int
        get() = if (partsCount <= 1) singlePartLimit else partsCount * multipartLimit

    val summaryBadge: String
        get() = if (partsCount <= 1) {
            "$codeUnitCount/$singlePartLimit · 1 SMS"
        } else {
            "$codeUnitCount chars · $partsCount SMS parts (${encoding.label})"
        }
}

data class SmsDispatchResult(
    val sentDirectly: Boolean,
    val openedComposerFallback: Boolean,
    val partsSent: Int,
    val finalText: String,
)

/**
 * Pure offline GSM 03.38 / UCS-2 SMS length analyzer and smart-punctuation normalizer so
 * voice dictation smart quotes/dashes do not silently shrink SMS capacity from 160 to 70 chars.
 */
object SmartSmsLengthAnalyzer {

    const val GSM_SINGLE_LIMIT = 160
    const val GSM_MULTIPART_LIMIT = 153
    const val UNICODE_SINGLE_LIMIT = 70
    const val UNICODE_MULTIPART_LIMIT = 67
    const val DEFAULT_LONG_SMS_PARTS_THRESHOLD = 4

    // GSM 03.38 basic character set (1 septet each)
    private val GSM_BASIC_CHARS: Set<Char> = buildSet {
        add('@'); add('£'); add('$'); add('¥'); add('è'); add('é'); add('ù'); add('ì')
        add('ò'); add('Ç'); add('\n'); add('Ø'); add('ø'); add('\r'); add('Å'); add('å')
        add('Δ'); add('_'); add('Φ'); add('Γ'); add('Λ'); add('Ω'); add('Π'); add('Ψ')
        add('Σ'); add('Θ'); add('Ξ'); add('Æ'); add('æ'); add('ß'); add('É'); add(' ')
        add('!'); add('"'); add('#'); add('¤'); add('%'); add('&'); add('\''); add('(')
        add(')'); add('*'); add('+'); add(','); add('-'); add('.'); add('/')
        for (c in '0'..'9') add(c)
        add(':'); add(';'); add('<'); add('='); add('>'); add('?'); add('¡')
        for (c in 'A'..'Z') add(c)
        add('Ä'); add('Ö'); add('Ñ'); add('Ü'); add('§'); add('¿')
        for (c in 'a'..'z') add(c)
        add('ä'); add('ö'); add('ñ'); add('ü'); add('à')
    }

    // GSM 03.38 extension table (2 septets each: ESC 0x1B + code)
    private val GSM_EXTENDED_CHARS: Set<Char> = setOf(
        '^', '{', '}', '\\', '[', '~', ']', '|', '€', '\u000C',
    )

    fun normalizeForGsm7(raw: String): Pair<String, Int> {
        if (raw.isEmpty()) return "" to 0
        var replaced = 0
        val out = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '\u2018', '\u2019', '\u201A', '\u2032' -> {
                    out.append('\'')
                    replaced++
                }
                '\u201C', '\u201D', '\u201E', '\u2033' -> {
                    out.append('"')
                    replaced++
                }
                '\u2013', '\u2014', '\u2212' -> {
                    out.append('-')
                    replaced++
                }
                '\u2026' -> {
                    out.append("...")
                    replaced++
                }
                '\u00A0', '\u2007', '\u202F' -> {
                    out.append(' ')
                    replaced++
                }
                else -> out.append(ch)
            }
        }
        return out.toString() to replaced
    }

    fun analyze(
        rawText: String,
        longSmsThresholdParts: Int = DEFAULT_LONG_SMS_PARTS_THRESHOLD,
    ): SmsLengthAnalysis {
        val (normalized, replacedCount) = normalizeForGsm7(rawText)
        if (normalized.isEmpty()) {
            return SmsLengthAnalysis(
                normalizedText = "",
                encoding = SmartSmsEncoding.GSM_7,
                codeUnitCount = 0,
                singlePartLimit = GSM_SINGLE_LIMIT,
                multipartLimit = GSM_MULTIPART_LIMIT,
                partsCount = 0,
                isLongSms = false,
                normalizedPunctuationCount = replacedCount,
            )
        }

        var isGsm7 = true
        var gsmSeptets = 0
        for (ch in normalized) {
            when {
                ch in GSM_BASIC_CHARS -> gsmSeptets += 1
                ch in GSM_EXTENDED_CHARS -> gsmSeptets += 2
                else -> {
                    isGsm7 = false
                    break
                }
            }
        }

        if (isGsm7) {
            val parts = if (gsmSeptets <= GSM_SINGLE_LIMIT) {
                1
            } else {
                (gsmSeptets + GSM_MULTIPART_LIMIT - 1) / GSM_MULTIPART_LIMIT
            }
            return SmsLengthAnalysis(
                normalizedText = normalized,
                encoding = SmartSmsEncoding.GSM_7,
                codeUnitCount = gsmSeptets,
                singlePartLimit = GSM_SINGLE_LIMIT,
                multipartLimit = GSM_MULTIPART_LIMIT,
                partsCount = parts,
                isLongSms = parts > longSmsThresholdParts,
                normalizedPunctuationCount = replacedCount,
            )
        }

        val utf16Units = normalized.length
        val parts = if (utf16Units <= UNICODE_SINGLE_LIMIT) {
            1
        } else {
            (utf16Units + UNICODE_MULTIPART_LIMIT - 1) / UNICODE_MULTIPART_LIMIT
        }
        return SmsLengthAnalysis(
            normalizedText = normalized,
            encoding = SmartSmsEncoding.UNICODE,
            codeUnitCount = utf16Units,
            singlePartLimit = UNICODE_SINGLE_LIMIT,
            multipartLimit = UNICODE_MULTIPART_LIMIT,
            partsCount = parts,
            isLongSms = parts > longSmsThresholdParts,
            normalizedPunctuationCount = replacedCount,
        )
    }

    /**
     * Trims [rawText] cleanly at a word boundary with "..." so the entire message (including any
     * call-timestamp prefix) fits within 1 single SMS segment.
     */
    fun trimToSingleSms(rawText: String): String {
        val analysis = analyze(rawText)
        if (analysis.partsCount <= 1) return analysis.normalizedText
        val text = analysis.normalizedText
        val ellipsis = "..."
        val maxUnits = analysis.singlePartLimit
        val ellipsisUnits = if (analysis.encoding == SmartSmsEncoding.GSM_7) 3 else 3
        val budget = (maxUnits - ellipsisUnits).coerceAtLeast(1)

        var used = 0
        var cutIndex = 0
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            val unitCost = when {
                analysis.encoding == SmartSmsEncoding.UNICODE -> {
                    if (Character.isHighSurrogate(ch) && i + 1 < text.length && Character.isLowSurrogate(text[i + 1])) {
                        2
                    } else {
                        1
                    }
                }
                ch in GSM_EXTENDED_CHARS -> 2
                else -> 1
            }
            if (used + unitCost > budget) break
            used += unitCost
            i += if (analysis.encoding == SmartSmsEncoding.UNICODE && unitCost == 2) 2 else 1
            cutIndex = i
        }

        val rawSlice = text.substring(0, cutIndex).trimEnd()
        val lastSpace = rawSlice.lastIndexOf(' ')
        val cleanSlice = if (lastSpace > rawSlice.length / 2) {
            rawSlice.substring(0, lastSpace).trimEnd()
        } else {
            rawSlice
        }
        return cleanSlice + ellipsis
    }

    /**
     * Splits text safely into SMS chunks matching GSM-7 septet or UCS-2 UTF-16 code unit limits
     * (used as fallback if platform `SmsManager.divideMessage` returns empty/throws).
     */
    fun fallbackSplitForSms(text: String): ArrayList<String> {
        val analysis = analyze(text)
        if (analysis.normalizedText.isEmpty()) return arrayListOf()
        if (analysis.partsCount <= 1) return arrayListOf(analysis.normalizedText)
        val normalized = analysis.normalizedText
        val partLimit = analysis.multipartLimit
        val parts = ArrayList<String>()
        val current = StringBuilder()
        var currentUnits = 0
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            val isSurrogatePair = analysis.encoding == SmartSmsEncoding.UNICODE &&
                Character.isHighSurrogate(ch) &&
                i + 1 < normalized.length &&
                Character.isLowSurrogate(normalized[i + 1])
            val unitCost = when {
                analysis.encoding == SmartSmsEncoding.UNICODE -> if (isSurrogatePair) 2 else 1
                ch in GSM_EXTENDED_CHARS -> 2
                else -> 1
            }
            if (currentUnits + unitCost > partLimit && current.isNotEmpty()) {
                parts.add(current.toString())
                current.clear()
                currentUnits = 0
            }
            current.append(ch)
            if (isSurrogatePair) {
                current.append(normalized[i + 1])
                i += 2
            } else {
                i += 1
            }
            currentUnits += unitCost
        }
        if (current.isNotEmpty()) {
            parts.add(current.toString())
        }
        return parts
    }
}

/**
 * Formats the exact timestamp prefix required for unanswered outgoing call notes:
 * `"[Re. my call on ddMMyyyy : HHmm] => "`
 */
object UnansweredCallNoteFormatter {

    private const val PREFIX_MARKER = "[Re. my call on "
    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("ddMMyyyy", Locale.US)
    private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HHmm", Locale.US)

    fun formatPrefix(
        callStartedAtMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val zdt = Instant.ofEpochMilli(callStartedAtMillis).atZone(zoneId)
        return "[Re. my call on ${zdt.format(DATE_FORMATTER)} : ${zdt.format(TIME_FORMATTER)}] => "
    }

    fun formatOutgoingNote(
        noteBody: String,
        callStartedAtMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val trimmed = noteBody.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith(PREFIX_MARKER)) return trimmed
        return formatPrefix(callStartedAtMillis, zoneId) + trimmed
    }
}

/**
 * Pure policy determining when the 2-second "Send a note" pill should appear after an
 * unanswered or rejected outgoing call ends.
 */
object UnansweredOutgoingNotePolicy {

    const val PILL_TIMEOUT_MILLIS = 2_000L
    const val MIN_LOCAL_HANGUP_RING_MILLIS = 3_000L
    const val MIN_DIALABLE_DIGITS = 4

    fun shouldPromptForUnansweredOutgoing(
        wasIncoming: Boolean,
        wasConnected: Boolean,
        rawNumber: String?,
        disconnectCauseCode: Int?,
        ringDurationMillis: Long,
        isPrivateDial: Boolean,
        isGuestMode: Boolean,
        featureEnabled: Boolean,
    ): Boolean {
        if (!featureEnabled || isGuestMode || wasIncoming || wasConnected || isPrivateDial) {
            return false
        }
        val clean = rawNumber?.trim().orEmpty()
        if (clean.isEmpty() || clean.equals("Unknown", ignoreCase = true)) {
            return false
        }
        if (PhoneNumberNormalizer.isEmergencyNumber(clean)) {
            return false
        }
        // Skip USSD / MMI codes like *#06# or *123#
        if ((clean.startsWith("*") || clean.startsWith("#")) && clean.endsWith("#")) {
            return false
        }
        val digits = clean.filter { it.isDigit() }
        if (digits.length < MIN_DIALABLE_DIGITS) {
            return false
        }

        return when (disconnectCauseCode) {
            DisconnectCause.REJECTED,
            DisconnectCause.BUSY,
            DisconnectCause.MISSED,
            DisconnectCause.REMOTE,
            -> true

            DisconnectCause.CANCELED,
            DisconnectCause.ERROR,
            DisconnectCause.RESTRICTED,
            -> false

            else -> ringDurationMillis >= MIN_LOCAL_HANGUP_RING_MILLIS
        }
    }
}

/**
 * Offline dispatcher for Unanswered Outgoing Call Notes (direct multipart SMS with GSM-7
 * optimization + pre-filled WhatsApp handoff).
 */
object UnansweredCallNoteDispatcher {

    fun hasSendSmsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS,
        ) == PackageManager.PERMISSION_GRANTED

    fun sendSmsSmart(
        context: Context,
        rawNumber: String,
        fullMessage: String,
        defaultCountryIso: String = "US",
        subscriptionId: Int? = null,
    ): SmsDispatchResult {
        val cleanNumber = rawNumber.trim()
        val analysis = SmartSmsLengthAnalyzer.analyze(fullMessage.trim())
        val finalText = analysis.normalizedText
        if (cleanNumber.isEmpty() || finalText.isEmpty()) {
            return SmsDispatchResult(
                sentDirectly = false,
                openedComposerFallback = false,
                partsSent = 0,
                finalText = finalText,
            )
        }
        val destination = PhoneNumberNormalizer.normalizeLookupKey(cleanNumber, defaultCountryIso)
            .ifEmpty { cleanNumber }

        if (hasSendSmsPermission(context)) {
            val smsManager = resolveSmsManager(context, subscriptionId)
            if (smsManager != null) {
                val directParts = runCatchingLogged {
                    val divided = runCatchingLogged { smsManager.divideMessage(finalText) }.getOrNull()
                        ?.takeIf { it.isNotEmpty() }
                        ?: SmartSmsLengthAnalyzer.fallbackSplitForSms(finalText)
                    val sentIntents = com.myphone.dialer.telecom.SmsSendReporter
                        .sentIntents(context, destination, finalText, divided.size)
                    if (divided.size > 1) {
                        smsManager.sendMultipartTextMessage(destination, null, divided, sentIntents, null)
                    } else {
                        smsManager.sendTextMessage(
                            destination,
                            null,
                            divided.firstOrNull() ?: finalText,
                            sentIntents.firstOrNull(),
                            null,
                        )
                    }
                    divided.size.coerceAtLeast(1)
                }.getOrNull()
                if (directParts != null) {
                    return SmsDispatchResult(
                        sentDirectly = true,
                        openedComposerFallback = false,
                        partsSent = directParts,
                        finalText = finalText,
                    )
                }
            }
        }

        val composer = DirectChatHelper.buildSmsWithBodyIntent(
            rawNumber = cleanNumber,
            message = finalText,
            defaultCountryIso = defaultCountryIso,
        )
        val launchedFallback = composer != null && runCatchingLogged {
            context.startActivity(composer)
            true
        }.getOrDefault(false)

        return SmsDispatchResult(
            sentDirectly = false,
            openedComposerFallback = launchedFallback,
            partsSent = analysis.partsCount,
            finalText = finalText,
        )
    }

    fun launchWhatsAppPrefilled(
        context: Context,
        rawNumber: String,
        fullMessage: String,
        defaultCountryIso: String = "US",
    ): Boolean {
        val cleanNumber = rawNumber.trim()
        val cleanMsg = fullMessage.trim()
        if (cleanNumber.isEmpty() || cleanMsg.isEmpty()) return false
        val intent = PreCallContextHelper.buildWhatsAppIntent(
            context = context,
            rawNumber = cleanNumber,
            message = cleanMsg,
            defaultCountryIso = defaultCountryIso,
        ) ?: return false
        return runCatchingLogged {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun resolveSmsManager(
        context: Context,
        subscriptionId: Int?,
    ): SmsManager? {
        return runCatchingLogged {
            if (subscriptionId != null && subscriptionId >= 0) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)
                        ?.createForSubscriptionId(subscriptionId)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
            }
        }.getOrNull()
    }
}
