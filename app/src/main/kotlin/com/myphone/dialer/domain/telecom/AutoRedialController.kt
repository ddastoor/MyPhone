package com.myphone.dialer.domain.telecom

import android.content.Context
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.telecom.AutoRedialAlarmScheduler
import com.myphone.dialer.telecom.DialerCallController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.myphone.dialer.system.runCatchingLogged

data class AutoRedialState(
    val targetNumber: String,
    val displayName: String,
    val currentAttempt: Int,
    val maxAttempts: Int,
    val intervalSeconds: Int,
    val autoSpeakerOnConnect: Boolean,
    val secondsUntilNextAttempt: Int = 0,
    val isDialing: Boolean = true,
    val nextAttemptAtMillis: Long = 0L,
)

/**
 * Coordinates automatic redialing until a busy/unanswered call connects (`STATE_ACTIVE`).
 * Backed by [AutoRedialAlarmScheduler] (`AlarmManager.setAlarmClock` / `setExactAndAllowWhileIdle`)
 * and wall-clock timestamps when an Android [Context] is supplied so retries survive screen-off Doze
 * and Android 14+ Cached App Freezer reliably.
 * Hard-blocks emergency numbers and automatically cancels on connect or manual user cancel.
 */
object AutoRedialController {
    private const val BUSY_POSTPONE_MILLIS = 30_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<AutoRedialState?>(null)
    val state: StateFlow<AutoRedialState?> = _state.asStateFlow()

    private var countdownJob: Job? = null
    private var dialInvoker: ((String) -> Unit)? = null
    private var pendingAutoSpeakerForNumber: String? = null
    private var appContext: Context? = null

    fun start(
        rawNumber: String,
        displayName: String = "",
        maxAttempts: Int = 5,
        intervalSeconds: Int = 20,
        autoSpeakerOnConnect: Boolean = true,
        context: Context? = null,
        onDial: (String) -> Unit,
    ): Boolean {
        val clean = rawNumber.trim()
        if (clean.isEmpty() || PhoneNumberNormalizer.isEmergencyNumber(clean)) {
            return false
        }
        val clampedAttempts = maxAttempts.coerceIn(2, 10)
        val clampedInterval = intervalSeconds.coerceIn(5, 120)
        val resolvedCtx = context?.applicationContext
        cancel(resolvedCtx)
        appContext = resolvedCtx
        dialInvoker = onDial
        pendingAutoSpeakerForNumber = if (autoSpeakerOnConnect) clean else null
        val initial = AutoRedialState(
            targetNumber = clean,
            displayName = displayName.trim().ifBlank { clean },
            currentAttempt = 1,
            maxAttempts = clampedAttempts,
            intervalSeconds = clampedInterval,
            autoSpeakerOnConnect = autoSpeakerOnConnect,
            secondsUntilNextAttempt = 0,
            isDialing = true,
            nextAttemptAtMillis = 0L,
        )
        _state.value = initial
        if (resolvedCtx != null) {
            AutoRedialAlarmScheduler.persistState(resolvedCtx, initial)
            AutoRedialAlarmScheduler.showStatusNotification(resolvedCtx, initial)
        }
        runCatchingLogged { onDial(clean) }
        return true
    }

    /**
     * Called when an outgoing call enters STATE_ACTIVE.
     * Stops further retries and returns true if speakerphone should be enabled automatically.
     */
    fun onCallConnected(
        connectedNumber: String?,
        defaultCountryIso: String = "IN",
        context: Context? = null,
    ): Boolean {
        val resolvedCtx = context?.applicationContext ?: appContext
        val active = _state.value ?: resolvedCtx?.let { AutoRedialAlarmScheduler.readPersistedState(it) }
            ?: return false
        val matches = if (connectedNumber.isNullOrBlank()) {
            active.isDialing
        } else {
            PhoneNumberNormalizer.numbersMatch(active.targetNumber, connectedNumber, defaultCountryIso)
        }
        if (!matches) return false
        val enableSpeaker = active.autoSpeakerOnConnect &&
            (pendingAutoSpeakerForNumber != null || active.autoSpeakerOnConnect)
        cancel(resolvedCtx)
        return enableSpeaker
    }

    /**
     * Called when a call disconnects. If the call never connected and attempts remain,
     * schedules the next retry via AlarmManager + wall-clock ticker; otherwise finishes cleanly.
     */
    fun onCallDisconnected(
        disconnectedNumber: String?,
        wasEverConnected: Boolean,
        defaultCountryIso: String = "IN",
        context: Context? = null,
    ) {
        val resolvedCtx = context?.applicationContext ?: appContext
        val active = _state.value ?: resolvedCtx?.let { AutoRedialAlarmScheduler.readPersistedState(it) }
            ?: return
        if (!active.isDialing) return
        val matches = if (disconnectedNumber.isNullOrBlank()) {
            true
        } else {
            PhoneNumberNormalizer.numbersMatch(active.targetNumber, disconnectedNumber, defaultCountryIso)
        }
        if (!matches) return

        if (wasEverConnected || active.currentAttempt >= active.maxAttempts) {
            cancel(resolvedCtx)
            return
        }

        val triggerAt = System.currentTimeMillis() + active.intervalSeconds * 1_000L
        val waitingState = active.copy(
            isDialing = false,
            secondsUntilNextAttempt = active.intervalSeconds,
            nextAttemptAtMillis = triggerAt,
        )
        _state.value = waitingState
        if (resolvedCtx != null) {
            appContext = resolvedCtx
            AutoRedialAlarmScheduler.persistState(resolvedCtx, waitingState)
            AutoRedialAlarmScheduler.scheduleNextAttempt(resolvedCtx, triggerAt)
            AutoRedialAlarmScheduler.showStatusNotification(resolvedCtx, waitingState)
        }
        startCountdownTicker(expectedTriggerAt = triggerAt, context = resolvedCtx)
    }

    /**
     * Called by [com.myphone.dialer.telecom.AutoRedialAlarmReceiver] when the OS wakeup alarm fires.
     */
    fun onAlarmTriggered(context: Context) {
        val resolvedCtx = context.applicationContext
        appContext = resolvedCtx
        val active = _state.value ?: AutoRedialAlarmScheduler.readPersistedState(resolvedCtx) ?: run {
            AutoRedialAlarmScheduler.cancelStatusNotification(resolvedCtx)
            return
        }
        if (active.isDialing) return
        executeNextAttempt(expectedTriggerAt = active.nextAttemptAtMillis, context = resolvedCtx)
    }

    /**
     * Restores an active waiting Auto-Redial schedule on app startup/boot if the process was killed
     * mid-countdown. Ignores stale (>5 min old) sessions so old retries never fire unexpectedly.
     */
    fun restorePendingIfNeeded(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val resolvedCtx = context.applicationContext
        if (_state.value != null) return true
        val persisted = AutoRedialAlarmScheduler.readPersistedState(resolvedCtx) ?: return false
        if (persisted.isDialing || persisted.nextAttemptAtMillis <= 0L) {
            cancel(resolvedCtx)
            return false
        }
        val overdueMs = nowMillis - persisted.nextAttemptAtMillis
        if (overdueMs > STALE_RESTORE_CUTOFF_MS) {
            cancel(resolvedCtx)
            return false
        }
        appContext = resolvedCtx
        pendingAutoSpeakerForNumber = if (persisted.autoSpeakerOnConnect) persisted.targetNumber else null
        // An attempt missed while MyPhone wasn't running (reboot, force-stop) is not dialled the
        // moment it starts again: it is put back a little later, with the countdown notification
        // (and its Cancel button) showing first.
        val restored = if (overdueMs >= 0L) {
            persisted.copy(nextAttemptAtMillis = nowMillis + RESTORE_GRACE_MS)
        } else {
            persisted
        }
        _state.value = restored
        AutoRedialAlarmScheduler.persistState(resolvedCtx, restored)
        AutoRedialAlarmScheduler.scheduleNextAttempt(resolvedCtx, restored.nextAttemptAtMillis)
        AutoRedialAlarmScheduler.showStatusNotification(resolvedCtx, restored)
        startCountdownTicker(expectedTriggerAt = restored.nextAttemptAtMillis, context = resolvedCtx)
        return true
    }

    private fun startCountdownTicker(expectedTriggerAt: Long, context: Context?) {
        countdownJob?.cancel()
        countdownJob = scope.launch {
            while (true) {
                val cur = _state.value ?: return@launch
                if (cur.isDialing || cur.nextAttemptAtMillis != expectedTriggerAt) {
                    return@launch
                }
                val remaining = (((expectedTriggerAt - System.currentTimeMillis()) + 999L) / 1_000L)
                    .toInt()
                    .coerceAtLeast(0)
                if (remaining <= 0) {
                    break
                }
                if (cur.secondsUntilNextAttempt != remaining) {
                    val updated = cur.copy(secondsUntilNextAttempt = remaining)
                    _state.value = updated
                }
                delay(1_000L)
            }
            executeNextAttempt(expectedTriggerAt = expectedTriggerAt, context = context)
        }
    }

    private fun executeNextAttempt(expectedTriggerAt: Long, context: Context?) {
        val resolvedCtx = context?.applicationContext ?: appContext
        val cur = _state.value ?: resolvedCtx?.let { AutoRedialAlarmScheduler.readPersistedState(it) }
            ?: return
        if (cur.isDialing) return
        if (expectedTriggerAt > 0L && cur.nextAttemptAtMillis != expectedTriggerAt) return

        val nextAttempt = cur.currentAttempt + 1
        if (nextAttempt > cur.maxAttempts) {
            cancel(resolvedCtx)
            return
        }
        // The user answered or placed another call meanwhile: dialing now would put that conversation
        // on hold (or bump a ringing call). Postpone this attempt instead of spending it.
        if (com.myphone.dialer.telecom.CallManager.uiState.value.hasActiveOrRingingCall) {
            val postponedAt = System.currentTimeMillis() + BUSY_POSTPONE_MILLIS
            val postponed = cur.copy(nextAttemptAtMillis = postponedAt)
            _state.value = postponed
            if (resolvedCtx != null) {
                AutoRedialAlarmScheduler.persistState(resolvedCtx, postponed)
                AutoRedialAlarmScheduler.scheduleNextAttempt(resolvedCtx, postponedAt)
            }
            startCountdownTicker(expectedTriggerAt = postponedAt, context = resolvedCtx)
            return
        }
        countdownJob?.cancel()
        countdownJob = null
        val dialingState = cur.copy(
            currentAttempt = nextAttempt,
            isDialing = true,
            secondsUntilNextAttempt = 0,
            nextAttemptAtMillis = 0L,
        )
        _state.value = dialingState
        if (resolvedCtx != null) {
            AutoRedialAlarmScheduler.cancelScheduledAlarm(resolvedCtx)
            AutoRedialAlarmScheduler.persistState(resolvedCtx, dialingState)
            AutoRedialAlarmScheduler.showStatusNotification(resolvedCtx, dialingState)
        }
        val invoker = dialInvoker
        if (invoker != null) {
            runCatchingLogged { invoker.invoke(dialingState.targetNumber) }
        } else if (resolvedCtx != null) {
            val placed = runCatchingLogged {
                DialerCallController.placeCall(resolvedCtx, dialingState.targetNumber)
            }.getOrDefault(false)
            if (!placed) {
                cancel(resolvedCtx)
            }
        }
    }

    fun cancel(context: Context? = null) {
        val resolvedCtx = context?.applicationContext ?: appContext
        countdownJob?.cancel()
        countdownJob = null
        dialInvoker = null
        pendingAutoSpeakerForNumber = null
        appContext = null
        _state.value = null
        if (resolvedCtx != null) {
            AutoRedialAlarmScheduler.cancelScheduledAlarm(resolvedCtx)
            AutoRedialAlarmScheduler.clearPersistedState(resolvedCtx)
            AutoRedialAlarmScheduler.cancelStatusNotification(resolvedCtx)
        }
    }

    private const val STALE_RESTORE_CUTOFF_MS = 5L * 60L * 1_000L
    private const val RESTORE_GRACE_MS = 30_000L
}
