package com.myphone.dialer.domain.telecom

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.spam.SpamCategory

/**
 * 100% offline prompt builder and safe Intent handoff to the Google Gemini app
 * (`com.google.android.apps.bard`), copying the prompt to Clipboard and falling back
 * cleanly to ACTION_ASSIST or Intent.createChooser.
 */
object GeminiPromptHelper {

    const val GEMINI_PACKAGE = "com.google.android.apps.bard"

    fun buildFollowUpDraftPrompt(
        contactName: String?,
        phoneNumber: String,
        callNotes: List<String> = emptyList(),
        dossierSummary: String = "",
        voicemailTranscript: String = "",
    ): String {
        val target = contactName?.trim()?.takeIf { it.isNotEmpty() }
            ?: phoneNumber.trim().ifEmpty { "this contact" }
        val cleanNotes = callNotes.map { it.trim() }.filter { it.isNotEmpty() }
        val cleanDossier = dossierSummary.trim()
        val cleanTranscript = voicemailTranscript.trim()

        return buildString {
            append("Turn these call notes with ")
            append(target)
            append(" into a clear follow-up message and bulleted action items:\n")
            if (cleanNotes.isNotEmpty()) {
                append("\nCall notes:\n")
                cleanNotes.forEach { note ->
                    append("- ").append(note).append('\n')
                }
            }
            if (cleanTranscript.isNotEmpty()) {
                append("\nVoicemail transcript:\n")
                append(cleanTranscript).append('\n')
            }
            if (cleanDossier.isNotEmpty()) {
                append("\nContext summary:\n")
                append(cleanDossier).append('\n')
            }
            if (cleanNotes.isEmpty() && cleanTranscript.isEmpty() && cleanDossier.isEmpty()) {
                append("\n- Recent phone conversation with ")
                append(target)
                append('\n')
            }
        }.trim()
    }

    fun buildPreCallPrepPrompt(
        contactName: String?,
        phoneNumber: String,
        pinnedNotes: List<String> = emptyList(),
        lastCallSummary: String? = null,
        upcomingMeetingTitle: String? = null,
    ): String {
        val target = contactName?.trim()?.takeIf { it.isNotEmpty() }
            ?: phoneNumber.trim().ifEmpty { "this caller" }
        val cleanNotes = pinnedNotes.map { it.trim() }.filter { it.isNotEmpty() }
        val cleanLastCall = lastCallSummary?.trim().orEmpty()
        val cleanMeeting = upcomingMeetingTitle?.trim().orEmpty()

        return buildString {
            append("Prepare a concise 3-bullet pre-call briefing and suggested talking points for my call with ")
            append(target)
            append(":\n")
            if (cleanMeeting.isNotEmpty()) {
                append("\nUpcoming calendar meeting: ").append(cleanMeeting).append('\n')
            }
            if (cleanLastCall.isNotEmpty()) {
                append("\nLast call summary: ").append(cleanLastCall).append('\n')
            }
            if (cleanNotes.isNotEmpty()) {
                append("\nPinned call notes:\n")
                cleanNotes.forEach { note ->
                    append("- ").append(note).append('\n')
                }
            }
        }.trim()
    }

    fun buildSanitizedScamCheckPrompt(
        rawNumber: String,
        defaultCountryIso: String = "US",
        spamCategory: SpamCategory = SpamCategory.NONE,
        spamReasons: List<String> = emptyList(),
        voicemailTranscript: String = "",
    ): String {
        val normalized = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
            .ifEmpty { PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber) }
        val countryInfo = CountryTimeZoneResolver.resolveCountryForNumber(normalized)
        val maskedPattern = maskSubscriberDigits(normalized)
        val cleanReasons = spamReasons.map { it.trim() }.filter { it.isNotEmpty() }
        val cleanTranscript = voicemailTranscript.trim()

        return buildString {
            append("Analyze whether this anonymized incoming call pattern matches common phone scam or spam tactics, and suggest safe next steps:\n")
            append("- Number pattern: ").append(maskedPattern.ifEmpty { "Unknown / Hidden" }).append('\n')
            if (countryInfo != null) {
                append("- Originating country code: +").append(countryInfo.callingCode)
                    .append(" (").append(countryInfo.countryLabel).append(")\n")
            }
            if (spamCategory != SpamCategory.NONE) {
                append("- Local spam category: ").append(spamCategory.displayName).append('\n')
            }
            if (cleanReasons.isNotEmpty()) {
                append("- Local screening signals: ").append(cleanReasons.joinToString("; ")).append('\n')
            }
            if (cleanTranscript.isNotEmpty()) {
                append("- Voicemail transcript excerpt: ").append(cleanTranscript).append('\n')
            }
        }.trim()
    }

    fun buildGeminiIntent(
        prompt: String,
        packageName: String? = GEMINI_PACKAGE,
    ): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, prompt)
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchGeminiPrompt(
        context: Context,
        prompt: String,
        chooserTitle: String = "Open in Gemini",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Gemini Prompt", prompt))
        }

        val targeted = buildGeminiIntent(prompt, GEMINI_PACKAGE)
        if (isResolvable(context, targeted)) {
            val started = runCatching {
                context.startActivity(targeted)
                true
            }.getOrDefault(false)
            if (started) return true
        }

        val assistIntent = Intent(Intent.ACTION_ASSIST).apply {
            putExtra(Intent.EXTRA_TEXT, prompt)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isResolvable(context, assistIntent)) {
            val started = runCatching {
                context.startActivity(assistIntent)
                true
            }.getOrDefault(false)
            if (started) {
                val msg = "Copied prompt and opened assistant"
                onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                return true
            }
        }

        val genericSend = buildGeminiIntent(prompt, packageName = null)
        val startedChooser = runCatching {
            val chooser = Intent.createChooser(genericSend, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (startedChooser) return true

        val msg = "Prompt copied to clipboard; Gemini app is not installed"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    private fun maskSubscriberDigits(normalized: String): String {
        if (normalized.isEmpty()) return ""
        val hasPlus = normalized.startsWith("+")
        val digits = normalized.removePrefix("+")
        if (digits.isEmpty()) return ""
        if (digits.length <= 4) {
            return (if (hasPlus) "+" else "") + "X".repeat(digits.length)
        }
        val keepPrefixCount = when {
            digits.length >= 10 -> (digits.length - 6).coerceAtLeast(3)
            else -> (digits.length - 4).coerceAtLeast(2)
        }
        val prefix = digits.substring(0, keepPrefixCount)
        val maskedTail = "X".repeat(digits.length - keepPrefixCount)
        return (if (hasPlus) "+" else "") + prefix + maskedTail
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
