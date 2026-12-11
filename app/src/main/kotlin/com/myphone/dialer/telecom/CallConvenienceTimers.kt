package com.myphone.dialer.telecom

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import com.myphone.dialer.system.runCatchingLogged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** "Hang up in 10 min": the call ends by itself at [endAtMillis], with a buzz 30 seconds before. */
data class ScheduledHangUp(
    val callId: String,
    val endAtMillis: Long,
)

/** Someone has been waiting on hold for a while ("Priya is still on hold · 2:00"). */
data class HoldReminder(
    val callId: String,
    val heldSinceMillis: Long,
)

/**
 * Two small in-call timers: the "Hang up in…" timer and the on-hold reminder. Both live only as long
 * as the call; nothing is stored.
 */
object CallConvenienceTimers {

    const val HANG_UP_WARNING_MILLIS = 30_000L
    const val FIRST_HOLD_REMINDER_MILLIS = 2 * 60_000L
    const val REPEAT_HOLD_REMINDER_MILLIS = 3 * 60_000L
    const val MAX_HOLD_REMINDERS = 3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _scheduledHangUp = MutableStateFlow<ScheduledHangUp?>(null)
    val scheduledHangUp: StateFlow<ScheduledHangUp?> = _scheduledHangUp.asStateFlow()
    private var hangUpJob: Job? = null

    private val _holdReminder = MutableStateFlow<HoldReminder?>(null)
    val holdReminder: StateFlow<HoldReminder?> = _holdReminder.asStateFlow()
    private val holdJobs = mutableMapOf<String, Job>()

    /** Ends [callId] after [minutes] (replacing any earlier timer); disconnect is injected for tests. */
    fun scheduleHangUp(
        context: Context,
        callId: String,
        minutes: Int,
        nowMillis: Long = System.currentTimeMillis(),
        disconnect: (String) -> Boolean = CallManager::disconnectCallById,
    ) {
        cancelHangUp()
        val appContext = context.applicationContext
        val endAt = nowMillis + minutes.coerceIn(1, 24 * 60) * 60_000L
        _scheduledHangUp.value = ScheduledHangUp(callId, endAt)
        hangUpJob = scope.launch {
            val untilWarning = endAt - HANG_UP_WARNING_MILLIS - System.currentTimeMillis()
            if (untilWarning > 0L) {
                delay(untilWarning)
                gentleBuzz(appContext, longArrayOf(0L, 180L, 140L, 180L, 140L, 180L))
            }
            delay((endAt - System.currentTimeMillis()).coerceAtLeast(0L))
            if (_scheduledHangUp.value?.callId == callId) {
                _scheduledHangUp.value = null
                disconnect(callId)
            }
        }
    }

    fun cancelHangUp() {
        hangUpJob?.cancel()
        hangUpJob = null
        _scheduledHangUp.value = null
    }

    /**
     * Called on every call state change: starts the reminder when [callId] goes on hold and stops it
     * when it comes back (or ends).
     */
    fun onHoldStateChanged(
        context: Context,
        callId: String,
        isHolding: Boolean,
        heldSinceMillis: Long,
        enabled: Boolean,
    ) {
        if (!isHolding || !enabled) {
            clearHold(callId)
            return
        }
        if (holdJobs[callId]?.isActive == true) return
        val appContext = context.applicationContext
        holdJobs[callId] = scope.launch {
            var wait = FIRST_HOLD_REMINDER_MILLIS - (System.currentTimeMillis() - heldSinceMillis)
            repeat(MAX_HOLD_REMINDERS) {
                delay(wait.coerceAtLeast(0L))
                _holdReminder.value = HoldReminder(callId, heldSinceMillis)
                gentleBuzz(appContext, longArrayOf(0L, 120L, 160L, 120L))
                wait = REPEAT_HOLD_REMINDER_MILLIS
            }
        }
    }

    /** The user dealt with it (switched back, resumed or dismissed): no more reminders for this hold. */
    fun dismissHoldReminder() {
        val current = _holdReminder.value ?: return
        holdJobs.remove(current.callId)?.cancel()
        _holdReminder.value = null
    }

    fun onCallEnded(callId: String) {
        clearHold(callId)
        if (_scheduledHangUp.value?.callId == callId) cancelHangUp()
    }

    fun reset() {
        cancelHangUp()
        holdJobs.values.forEach { it.cancel() }
        holdJobs.clear()
        _holdReminder.value = null
    }

    private fun clearHold(callId: String) {
        holdJobs.remove(callId)?.cancel()
        if (_holdReminder.value?.callId == callId) _holdReminder.value = null
    }

    private fun gentleBuzz(context: Context, timings: LongArray) {
        runCatchingLogged {
            val vibrator = context.getSystemService(Vibrator::class.java)
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            }
        }
    }
}
