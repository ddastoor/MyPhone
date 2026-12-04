package com.myphone.dialer.telecom

import android.os.Handler
import android.os.Looper
import com.myphone.dialer.data.HeadsetAutoAnswerMode

interface AutoAnswerTimerHandle {
    fun cancel()
}

/**
 * Coordinates delayed hands-free auto-answer when an eligible incoming call rings over Bluetooth
 * or wired headset, cancelling immediately on state change, disconnect, route loss, or ringer silence.
 */
class HeadsetAutoAnswerController(
    private val onAutoAnswer: (callId: String) -> Unit,
    private val scheduleDelayed: (delayMillis: Long, task: () -> Unit) -> AutoAnswerTimerHandle = { delayMs, task ->
        val handler = Handler(Looper.getMainLooper())
        val runnable = Runnable { task() }
        handler.postDelayed(runnable, delayMs)
        object : AutoAnswerTimerHandle {
            override fun cancel() {
                handler.removeCallbacks(runnable)
            }
        }
    },
) {
    private var scheduledCallId: String? = null
    private var activeHandle: AutoAnswerTimerHandle? = null

    val isPending: Boolean
        get() = scheduledCallId != null

    val pendingCallId: String?
        get() = scheduledCallId

    fun evaluateAndSchedule(
        callId: String,
        mode: HeadsetAutoAnswerMode,
        delaySeconds: Int,
        isIncomingRinging: Boolean,
        audioRoute: AudioRouteOption,
        isSpam: Boolean,
        isSavedContact: Boolean,
        isFavoriteOrVip: Boolean,
    ): Boolean {
        if (!isEligible(
                mode = mode,
                isIncomingRinging = isIncomingRinging,
                audioRoute = audioRoute,
                isSpam = isSpam,
                isSavedContact = isSavedContact,
                isFavoriteOrVip = isFavoriteOrVip,
            )
        ) {
            if (scheduledCallId == callId || !isIncomingRinging ||
                (audioRoute != AudioRouteOption.BLUETOOTH && audioRoute != AudioRouteOption.WIRED_HEADSET)
            ) {
                cancel("ineligible")
            }
            return false
        }

        if (scheduledCallId == callId && activeHandle != null) {
            return true
        }

        cancel("reschedule")
        scheduledCallId = callId
        val delayMs = delaySeconds.coerceIn(1, 30) * 1000L
        activeHandle = scheduleDelayed(delayMs) {
            if (scheduledCallId == callId) {
                scheduledCallId = null
                activeHandle = null
                onAutoAnswer(callId)
            }
        }
        return true
    }

    fun cancel(reason: String = "") {
        activeHandle?.cancel()
        activeHandle = null
        scheduledCallId = null
    }

    companion object {
        fun isEligible(
            mode: HeadsetAutoAnswerMode,
            isIncomingRinging: Boolean,
            audioRoute: AudioRouteOption,
            isSpam: Boolean,
            isSavedContact: Boolean,
            isFavoriteOrVip: Boolean,
        ): Boolean {
            if (!isIncomingRinging || isSpam) return false
            if (audioRoute != AudioRouteOption.BLUETOOTH && audioRoute != AudioRouteOption.WIRED_HEADSET) {
                return false
            }
            return when (mode) {
                HeadsetAutoAnswerMode.OFF -> false
                HeadsetAutoAnswerMode.FAVORITES_AND_VIP -> isFavoriteOrVip
                HeadsetAutoAnswerMode.CONTACTS_ONLY -> isSavedContact
                HeadsetAutoAnswerMode.ALL_NON_SPAM -> true
            }
        }
    }
}
