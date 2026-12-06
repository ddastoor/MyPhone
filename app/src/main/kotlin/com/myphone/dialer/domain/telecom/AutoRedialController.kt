package com.myphone.dialer.domain.telecom

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AutoRedialState(
    val targetNumber: String,
    val displayName: String,
    val currentAttempt: Int,
    val maxAttempts: Int,
    val intervalSeconds: Int,
    val autoSpeakerOnConnect: Boolean,
    val secondsUntilNextAttempt: Int = 0,
    val isDialing: Boolean = true,
)

/**
 * Coordinates automatic redialing until a busy/unanswered call connects (`STATE_ACTIVE`).
 * Hard-blocks emergency numbers and automatically cancels on connect or manual user cancel.
 */
object AutoRedialController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<AutoRedialState?>(null)
    val state: StateFlow<AutoRedialState?> = _state.asStateFlow()

    private var countdownJob: Job? = null
    private var dialInvoker: ((String) -> Unit)? = null
    private var pendingAutoSpeakerForNumber: String? = null

    fun start(
        rawNumber: String,
        displayName: String = "",
        maxAttempts: Int = 5,
        intervalSeconds: Int = 20,
        autoSpeakerOnConnect: Boolean = true,
        onDial: (String) -> Unit,
    ): Boolean {
        val clean = rawNumber.trim()
        if (clean.isEmpty() || PhoneNumberNormalizer.isEmergencyNumber(clean)) {
            return false
        }
        val clampedAttempts = maxAttempts.coerceIn(2, 10)
        val clampedInterval = intervalSeconds.coerceIn(5, 120)
        cancel()
        dialInvoker = onDial
        pendingAutoSpeakerForNumber = if (autoSpeakerOnConnect) clean else null
        _state.value = AutoRedialState(
            targetNumber = clean,
            displayName = displayName.trim().ifBlank { clean },
            currentAttempt = 1,
            maxAttempts = clampedAttempts,
            intervalSeconds = clampedInterval,
            autoSpeakerOnConnect = autoSpeakerOnConnect,
            secondsUntilNextAttempt = 0,
            isDialing = true,
        )
        runCatching { onDial(clean) }
        return true
    }

    /**
     * Called when an outgoing call enters STATE_ACTIVE.
     * Stops further retries and returns true if speakerphone should be enabled automatically.
     */
    fun onCallConnected(connectedNumber: String?, defaultCountryIso: String = "IN"): Boolean {
        val active = _state.value ?: return false
        val matches = connectedNumber.isNullOrBlank() ||
            PhoneNumberNormalizer.numbersMatch(active.targetNumber, connectedNumber, defaultCountryIso)
        if (!matches) return false
        val enableSpeaker = active.autoSpeakerOnConnect && pendingAutoSpeakerForNumber != null
        cancel()
        return enableSpeaker
    }

    /**
     * Called when a call disconnects. If the call never connected and attempts remain,
     * schedules the next retry countdown; otherwise finishes cleanly.
     */
    fun onCallDisconnected(
        disconnectedNumber: String?,
        wasEverConnected: Boolean,
        defaultCountryIso: String = "IN",
    ) {
        val active = _state.value ?: return
        val matches = disconnectedNumber.isNullOrBlank() ||
            PhoneNumberNormalizer.numbersMatch(active.targetNumber, disconnectedNumber, defaultCountryIso)
        if (!matches) return

        if (wasEverConnected || active.currentAttempt >= active.maxAttempts) {
            cancel()
            return
        }

        countdownJob?.cancel()
        countdownJob = scope.launch {
            var remaining = active.intervalSeconds
            while (remaining > 0) {
                val cur = _state.value ?: return@launch
                _state.value = cur.copy(
                    isDialing = false,
                    secondsUntilNextAttempt = remaining,
                )
                delay(1_000L)
                remaining--
            }
            val cur = _state.value ?: return@launch
            val nextAttempt = cur.currentAttempt + 1
            if (nextAttempt > cur.maxAttempts) {
                cancel()
                return@launch
            }
            _state.value = cur.copy(
                currentAttempt = nextAttempt,
                isDialing = true,
                secondsUntilNextAttempt = 0,
            )
            runCatching { dialInvoker?.invoke(cur.targetNumber) }
        }
    }

    fun cancel() {
        countdownJob?.cancel()
        countdownJob = null
        dialInvoker = null
        pendingAutoSpeakerForNumber = null
        _state.value = null
    }
}
