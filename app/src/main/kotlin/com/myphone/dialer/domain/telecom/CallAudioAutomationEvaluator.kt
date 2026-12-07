package com.myphone.dialer.domain.telecom

import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer

data class CallAudioAutomationDecision(
    val shouldAutoMute: Boolean = false,
    val shouldAutoSpeaker: Boolean = false,
    val muteReason: String? = null,
    val speakerReason: String? = null,
)

/**
 * Pure evaluator for Feature 3:
 * - Auto-Mute on Conference Bridges (Meet/Zoom/Teams/Webex dial-ins, post-dial DTMF PINs, or flagged contacts)
 * - Auto-Speaker on Toll-Free / Helpline numbers (1800/1860/HelplineIvrDirectory) ONLY when no headset/BT is connected.
 * Emergency numbers are never auto-muted or auto-rerouted.
 */
object CallAudioAutomationEvaluator {

    private val TOLL_FREE_PREFIXES = listOf("1800", "1860", "1888", "1877", "1866", "1855", "1844", "1833", "0800")

    fun evaluateOnConnect(
        rawNumber: String?,
        settings: AppSettings,
        contactStartMuted: Boolean,
        isHeadsetOrBluetoothConnected: Boolean,
        knownMeetingBridgeNumbers: Set<String> = emptySet(),
        knownHelplineNumbers: Set<String> = emptySet(),
        defaultCountryIso: String = "IN",
    ): CallAudioAutomationDecision {
        val number = rawNumber?.trim().orEmpty()
        if (number.isEmpty() || PhoneNumberNormalizer.isEmergencyNumber(number)) {
            return CallAudioAutomationDecision()
        }

        val isConferenceBridge = isLikelyConferenceBridge(number, knownMeetingBridgeNumbers, defaultCountryIso)
        val shouldMute = when {
            contactStartMuted -> true
            settings.autoMuteConferenceBridges && isConferenceBridge -> true
            else -> false
        }
        val muteReason = when {
            contactStartMuted -> "Auto-muted (contact pref)"
            shouldMute -> "Auto-muted (conference)"
            else -> null
        }

        val isHelpline = isLikelyHelplineOrTollFree(number, knownHelplineNumbers, defaultCountryIso)
        val shouldSpeaker = settings.autoSpeakerHelplines &&
            !isHeadsetOrBluetoothConnected &&
            isHelpline
        val speakerReason = if (shouldSpeaker) "Auto-speaker (helpline)" else null

        return CallAudioAutomationDecision(
            shouldAutoMute = shouldMute,
            shouldAutoSpeaker = shouldSpeaker,
            muteReason = muteReason,
            speakerReason = speakerReason,
        )
    }

    fun isLikelyConferenceBridge(
        rawNumber: String,
        knownMeetingBridgeNumbers: Set<String> = emptySet(),
        defaultCountryIso: String = "IN",
    ): Boolean {
        if (rawNumber.contains(',') || rawNumber.contains(';')) return true
        val base = rawNumber.substringBefore(';').substringBefore(',')
        return knownMeetingBridgeNumbers.any { bridge ->
            bridge.isNotBlank() && PhoneNumberNormalizer.numbersMatch(base, bridge, defaultCountryIso)
        }
    }

    fun isLikelyHelplineOrTollFree(
        rawNumber: String,
        knownHelplineNumbers: Set<String> = emptySet(),
        defaultCountryIso: String = "IN",
    ): Boolean {
        val base = rawNumber.substringBefore(';').substringBefore(',')
        val digits = base.filter { it.isDigit() }
        if (digits.length < 4) return false
        val trimmedBase = base.trim()
        val stripped = when {
            (trimmedBase.startsWith("+91") || digits.length >= 12) && digits.startsWith("91") -> digits.drop(2)
            digits.startsWith("1") && digits.length == 11 -> digits.drop(1)
            else -> digits
        }
        if (TOLL_FREE_PREFIXES.any { stripped.startsWith(it) || digits.startsWith(it) }) {
            return true
        }
        return knownHelplineNumbers.any { helpline ->
            helpline.isNotBlank() && PhoneNumberNormalizer.numbersMatch(base, helpline, defaultCountryIso)
        }
    }
}
