package com.myphone.dialer.telecom

import android.content.Context
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.InCallService
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import androidx.core.os.BundleCompat
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.domain.calllog.CallContextSummarizer
import com.myphone.dialer.domain.calllog.CallContextSummary
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.AutoRedialController
import com.myphone.dialer.domain.telecom.SimRoutingEvaluator
import com.myphone.dialer.domain.telecom.UnansweredOutgoingNotePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.myphone.dialer.system.runCatchingLogged

enum class AudioRouteOption(val label: String) {
    EARPIECE("Phone"),
    SPEAKER("Speaker"),
    BLUETOOTH("Bluetooth"),
    WIRED_HEADSET("Headset"),
}

data class SimAccountOption(
    val index: Int,
    val label: String,
    val description: String = "",
    val accountId: String = "",
    val componentName: String = "",
)

data class ManagedCallUi(
    val id: String,
    val number: String,
    val displayName: String?,
    val state: Int,
    val connectTimeMillis: Long,
    val isHoldable: Boolean,
    val isConference: Boolean,
    val verificationStatus: Int,
    val simLabel: String? = null,
    val accountId: String? = null,
    val addedAtMillis: Long = System.currentTimeMillis(),
    val spamVerdict: SpamVerdict = SpamVerdict.NONE,
    val spamCategory: SpamCategory = SpamCategory.NONE,
    val spamReason: String? = null,
) {
    val isSpam: Boolean
        get() = spamVerdict.isSpam
}

data class CompletedCallFollowUp(
    val number: String,
    val displayName: String? = null,
    val direction: CallDirectionType,
    val durationSeconds: Long,
    val endedAtMillis: Long,
    val latestNote: String? = null,
    val contactEmail: String? = null,
    val holdDurationSeconds: Long = 0L,
)

data class UnansweredOutgoingNotePrompt(
    val sessionId: String,
    val number: String,
    val displayName: String? = null,
    val callStartedAtMillis: Long,
    val endedAtMillis: Long,
    val disconnectCauseCode: Int? = null,
    val simLabel: String? = null,
    val subscriptionId: Int? = null,
) {
    val statusLabel: String
        get() = when (disconnectCauseCode) {
            DisconnectCause.BUSY -> "Line busy"
            DisconnectCause.REJECTED -> "Call declined"
            DisconnectCause.MISSED -> "No answer"
            else -> "No answer"
        }
}

data class InCallUiState(
    val primaryCall: ManagedCallUi? = null,
    val secondaryCall: ManagedCallUi? = null,
    val pendingSimAccounts: List<SimAccountOption> = emptyList(),
    val pendingPostDialWait: String? = null,
    val isInCallKeypadOpen: Boolean = false,
    val isMuted: Boolean = false,
    val audioRoute: AudioRouteOption = AudioRouteOption.EARPIECE,
    val availableRoutes: List<AudioRouteOption> = listOf(AudioRouteOption.EARPIECE, AudioRouteOption.SPEAKER),
    val canAddCall: Boolean = true,
    val canMergeConference: Boolean = false,
    val elapsedSeconds: Long = 0L,
    val callContext: CallContextSummary? = null,
    val busyDeclineMessage: String? = null,
    /** When the meeting behind [busyDeclineMessage] ends: the "call back" reminder is set for then. */
    val busyUntilMillis: Long? = null,
    val nextMeetingWarning: String? = null,
    val autoMuteBannerText: String? = null,
    val autoSpeakerBannerText: String? = null,
) {
    val hasActiveOrRingingCall: Boolean
        get() = primaryCall != null
}

/**
 * Central state coordinator bridging [PhoneInCallService], [CallNotificationManager],
 * Dual-SIM selection, and [com.myphone.dialer.ui.incall.InCallActivity].
 */
object CallManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val VALID_DTMF_CHARS = setOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '#', 'A', 'B', 'C', 'D')
    private val dtmfChannel = Channel<Char>(Channel.UNLIMITED)

    internal data class CallSessionRecord(
        val id: String,
        var number: String,
        var simLabel: String?,
        var wasIncoming: Boolean,
        var wasAnswered: Boolean,
        var answerRequested: Boolean,
        var wasRejectedLocally: Boolean,
        var startedAtMillis: Long,
        var connectTimeMillis: Long,
        var activeEnteredAtMillis: Long,
        var disconnectCauseCode: Int?,
        var spamAssessment: SpamAssessment? = null,
        var holdStartedAtMillis: Long = 0L,
        var accumulatedHoldMillis: Long = 0L,
        var isPrivateDial: Boolean = false,
        var privateMarkedAtMillis: Long = 0L,
        /** Flash call: rings briefly and hangs up by itself (see [FlashCallController]). */
        var isFlashCall: Boolean = false,
    )

    internal fun updateHoldTracking(
        session: CallSessionRecord,
        newState: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        if (newState == Call.STATE_HOLDING) {
            if (session.holdStartedAtMillis == 0L) {
                session.holdStartedAtMillis = nowMillis
            }
        } else if (session.holdStartedAtMillis > 0L) {
            session.accumulatedHoldMillis += (nowMillis - session.holdStartedAtMillis).coerceAtLeast(0L)
            session.holdStartedAtMillis = 0L
        }
    }

    internal fun computeTotalHoldDurationSeconds(
        session: CallSessionRecord,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        val openHold = if (session.holdStartedAtMillis > 0L) {
            (nowMillis - session.holdStartedAtMillis).coerceAtLeast(0L)
        } else {
            0L
        }
        return ((session.accumulatedHoldMillis + openHold) / 1000L).coerceAtLeast(0L)
    }

    private var inCallService: InCallService? = null
    private val trackedCalls = linkedMapOf<String, Call>()

    /** Calls paused on a "w" in their dialled number, with the digits still to send. */
    private val postDialWaits = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val flashHangUpJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private val callCallbacks = mutableMapOf<String, Call.Callback>()
    private val callAddedTimes = mutableMapOf<String, Long>()
    private val callSessions = mutableMapOf<String, CallSessionRecord>()
    private var pendingAccountHandles: List<PhoneAccountHandle> = emptyList()
    private var timerJob: Job? = null
    private var timerCallId: String? = null
    private var timerBaseMillis: Long = 0L

    private fun drainDtmfQueue() {
        while (dtmfChannel.tryReceive().isSuccess) {
            // discard stale queued tones from previous/ended call
        }
    }

    private val _uiState = MutableStateFlow(InCallUiState())
    val uiState: StateFlow<InCallUiState> = _uiState.asStateFlow()

    private val _lastCompletedCall = MutableStateFlow<CompletedCallFollowUp?>(null)
    val lastCompletedCall: StateFlow<CompletedCallFollowUp?> = _lastCompletedCall.asStateFlow()

    private val _unansweredOutgoingNotePrompt = MutableStateFlow<UnansweredOutgoingNotePrompt?>(null)
    val unansweredOutgoingNotePrompt: StateFlow<UnansweredOutgoingNotePrompt?> =
        _unansweredOutgoingNotePrompt.asStateFlow()

    fun clearLastCompletedCall() {
        _lastCompletedCall.value = null
    }

    fun clearUnansweredOutgoingNotePrompt() {
        _unansweredOutgoingNotePrompt.value = null
    }

    internal fun setUnansweredOutgoingNotePromptForTest(prompt: UnansweredOutgoingNotePrompt?) {
        _unansweredOutgoingNotePrompt.value = prompt
    }

    init {
        scope.launch {
            for (ch in dtmfChannel) {
                if (ch == ',') {
                    delay(2000L)
                    continue
                }
                val call = findPrimaryCall() ?: continue
                if (ch in VALID_DTMF_CHARS) {
                    runCatchingLogged { call.playDtmfTone(ch) }
                    delay(150L)
                    runCatchingLogged { call.stopDtmfTone() }
                    delay(65L)
                }
            }
        }
    }

    /**
     * True while Telecom is unbinding MyPhone's InCallService (Android Auto or another in-call UI took
     * over, or the default dialer changed mid-call). Telecom then marks every live call DISCONNECTED
     * locally, although the calls continue; none of that may be treated as a real hang-up.
     */
    @Volatile
    private var serviceUnbinding = false

    /** Marks of calls that were live when Telecom unbound MyPhone, until the same call is handed back. */
    private data class CarriedSession(
        val isPrivateDial: Boolean,
        val privateMarkedAtMillis: Long,
        val isFlashCall: Boolean,
        val savedAtMillis: Long,
    )

    private val carriedSessions = java.util.concurrent.ConcurrentHashMap<String, CarriedSession>()
    private const val CARRY_MAX_AGE_MILLIS = 12L * 60L * 60L * 1000L

    /** The same Telecom call keeps its number and creation time across Call objects (rebinds). */
    private fun carryKeyFor(call: Call): String? {
        val details = call.details ?: return null
        val created = details.creationTimeMillis.takeIf { it > 0L } ?: return null
        return "${details.handle?.schemeSpecificPart.orEmpty()}|$created"
    }

    fun onServiceUnbinding() {
        serviceUnbinding = true
    }

    fun attachService(service: InCallService) {
        serviceUnbinding = false
        inCallService = service
        @Suppress("DEPRECATION")
        service.callAudioState?.let { onAudioStateChanged(it) }
    }

    fun silenceUrgentRinger() {
        (inCallService as? PhoneInCallService)?.silenceUrgentRinger()
    }

    fun detachService(service: InCallService) {
        if (inCallService === service) {
            inCallService = null
        }
        // Calls still tracked here were not ended by the user or network (genuine disconnects already
        // went through onCallRemoved); recording them now would log a live call as finished and, after
        // a rebind, log it a second time.
        trackedCalls.forEach { (id, call) ->
            callCallbacks[id]?.let { cb -> runCatchingLogged { call.unregisterCallback(cb) } }
        }
        trackedCalls.clear()
        callCallbacks.clear()
        callAddedTimes.clear()
        callSessions.clear()
        callerContextCache.clear()
        callerNameCache.clear()
        pendingAccountHandles = emptyList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34CallEndpointHelper.clear()
        }
        stopTimer()
        drainDtmfQueue()
        postDialWaits.clear()
        _uiState.value = InCallUiState()
    }

    /** Forgets every call and published state (tests: one test's calls must not leak into the next). */
    @androidx.annotation.VisibleForTesting
    internal fun resetForTest() {
        inCallService = null
        trackedCalls.clear()
        callCallbacks.clear()
        callAddedTimes.clear()
        callSessions.clear()
        callerContextCache.clear()
        callerContextInFlight.clear()
        callerNameCache.clear()
        postDialWaits.clear()
        pendingAccountHandles = emptyList()
        serviceUnbinding = false
        carriedSessions.clear()
        stopTimer()
        drainDtmfQueue()
        CallConvenienceTimers.reset()
        _uiState.value = InCallUiState()
        _lastCompletedCall.value = null
        _unansweredOutgoingNotePrompt.value = null
    }

    fun onCallAdded(call: Call, context: Context) {
        _unansweredOutgoingNotePrompt.value = null
        val id = callIdFor(call)
        trackedCalls[id] = call
        val now = System.currentTimeMillis()
        callAddedTimes.putIfAbsent(id, now)

        val details = call.details
        val rawNumber = details?.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: "Unknown"
        val isIncoming = details?.callDirection == Call.Details.DIRECTION_INCOMING ||
            call.state == Call.STATE_RINGING ||
            call.state == Call.STATE_SIMULATED_RINGING
        val connectTime = details?.connectTimeMillis ?: 0L
        val isAnswered = call.state == Call.STATE_ACTIVE || call.state == Call.STATE_HOLDING || connectTime > 0L
        val startedAt = details?.creationTimeMillis?.takeIf { it > 0L } ?: now
        val simLabel = resolveSimLabel(details?.accountHandle, context)
        if (!isIncoming && DialerCallController.isEmergencyDialNumber(context, rawNumber)) {
            EmergencyCallGuard.recordOutgoingEmergencyCall(context, now)
        }
        val initialSpam = evaluateSpamForCall(call, context, isIncoming)
        val defaultIso = (context.applicationContext as? MyPhoneApplication)
            ?.container?.settingsRepository?.resolveDefaultCountryIso() ?: "US"
        // The same call handed back after Telecom unbound MyPhone (Android Auto, a restart): it keeps
        // its marks. Its "dial privately" / flash marks were used up when it was first added.
        val carried = carryKeyFor(call)?.let { carriedSessions.remove(it) }
        val privateMarkedAt = when {
            carried != null -> carried.privateMarkedAtMillis.takeIf { carried.isPrivateDial }
            !isIncoming && rawNumber.isNotBlank() -> com.myphone.dialer.domain.telecom.PrivateDialSessionTracker.consumeIfPrivate(
                rawNumber = rawNumber,
                defaultCountryIso = defaultIso,
            )
            else -> null
        }
        val isFlashCall = carried?.isFlashCall ?: (
            !isIncoming && rawNumber.isNotBlank() && FlashCallController.consumeIfFlash(rawNumber, defaultIso)
            )

        callSessions[id] = CallSessionRecord(
            id = id,
            number = rawNumber,
            simLabel = simLabel,
            wasIncoming = isIncoming,
            wasAnswered = isAnswered,
            answerRequested = false,
            wasRejectedLocally = false,
            startedAtMillis = startedAt,
            connectTimeMillis = connectTime,
            activeEnteredAtMillis = if (call.state == Call.STATE_ACTIVE) now else 0L,
            disconnectCauseCode = details?.disconnectCause?.code,
            spamAssessment = initialSpam,
            holdStartedAtMillis = if (call.state == Call.STATE_HOLDING) now else 0L,
            isPrivateDial = privateMarkedAt != null,
            privateMarkedAtMillis = privateMarkedAt ?: 0L,
            isFlashCall = isFlashCall,
        )
        // The flash timer starts once the call is actually dialling: time spent choosing a SIM in
        // Android's picker doesn't count (it used to, cutting the ring short or ending the call before
        // it went out).
        if (isFlashCall && call.state != Call.STATE_SELECT_PHONE_ACCOUNT) {
            startFlashHangUpTimer(id)
        }

        val callback = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                val nowStateMillis = System.currentTimeMillis()
                val session = callSessions[id]
                if (session != null) {
                    updateHoldTracking(session, state, nowStateMillis)
                    // A flash call that gets picked up ends at once: it was only meant to ring.
                    if (session.isFlashCall && state == Call.STATE_ACTIVE) {
                        call.disconnect()
                    }
                    if (session.isFlashCall && state != Call.STATE_SELECT_PHONE_ACCOUNT &&
                        state != Call.STATE_DISCONNECTED && state != Call.STATE_DISCONNECTING
                    ) {
                        startFlashHangUpTimer(id)
                    }
                    if (call.parent == null) {
                        CallConvenienceTimers.onHoldStateChanged(
                            context = context,
                            callId = id,
                            isHolding = state == Call.STATE_HOLDING,
                            heldSinceMillis = session.holdStartedAtMillis.takeIf { it > 0L } ?: nowStateMillis,
                            enabled = (context.applicationContext as? MyPhoneApplication)
                                ?.container?.settingsRepository?.currentSettings?.holdReminderEnabled ?: true,
                        )
                    }
                    if (state == Call.STATE_RINGING || state == Call.STATE_SIMULATED_RINGING) {
                        session.wasIncoming = true
                    }
                    if (state == Call.STATE_ACTIVE || state == Call.STATE_HOLDING) {
                        session.wasAnswered = true
                        if (session.activeEnteredAtMillis == 0L) {
                            session.activeEnteredAtMillis = nowStateMillis
                        }
                        if (state == Call.STATE_ACTIVE) {
                            val defaultIso = (context.applicationContext as? MyPhoneApplication)
                                ?.container?.settingsRepository?.resolveDefaultCountryIso() ?: "IN"
                            if (AutoRedialController.onCallConnected(session.number, defaultIso, context.applicationContext)) {
                                setAudioRoute(AudioRouteOption.SPEAKER)
                            }
                        }
                    }
                    val dtConnect = call.details?.connectTimeMillis ?: 0L
                    if (dtConnect > 0L) {
                        session.connectTimeMillis = dtConnect
                    }
                    if (session.spamAssessment == null && session.wasIncoming) {
                        session.spamAssessment = evaluateSpamForCall(call, context, true)
                    }
                }
                if (state == Call.STATE_DISCONNECTED) {
                    onCallRemoved(call, context)
                } else {
                    refreshState(context)
                }
            }

            override fun onParentChanged(call: Call, parent: Call?) {
                refreshState(context)
            }

            override fun onChildrenChanged(call: Call, children: MutableList<Call>) {
                refreshState(context)
            }

            override fun onDetailsChanged(call: Call, details: Call.Details) {
                val session = callSessions[id]
                if (session != null) {
                    details.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() }?.let { updatedNum ->
                        if (updatedNum != session.number) {
                            session.number = updatedNum
                            session.spamAssessment = null
                        }
                    }
                    resolveSimLabel(details.accountHandle, context)?.let { session.simLabel = it }
                    if (details.callDirection == Call.Details.DIRECTION_INCOMING) {
                        session.wasIncoming = true
                    }
                    if (details.connectTimeMillis > 0L) {
                        session.connectTimeMillis = details.connectTimeMillis
                        session.wasAnswered = true
                    }
                    if (session.wasIncoming && session.spamAssessment == null) {
                        session.spamAssessment = evaluateSpamForCall(call, context, true)
                    }
                }
                refreshState(context)
            }

            override fun onPostDialWait(call: Call, remainingPostDialSequence: String) {
                // Remember which call is waiting: the prompt is shown (and answered) only while that
                // call is the one on screen, so a call-waiting ring can't take it over.
                if (remainingPostDialSequence.isBlank()) {
                    postDialWaits.remove(id)
                } else {
                    postDialWaits[id] = remainingPostDialSequence
                }
                _uiState.value = _uiState.value.copy(
                    pendingPostDialWait = _uiState.value.primaryCall?.id?.let { postDialWaits[it] },
                )
            }
        }
        callCallbacks[id] = callback
        call.registerCallback(callback)
        refreshState(context)
    }

    fun onCallRemoved(call: Call, context: Context) {
        val id = callIdFor(call)
        if (_uiState.value.primaryCall?.id == id) {
            drainDtmfQueue()
        }
        callerContextCache.remove(id)
        callerNameCache.remove(id)
        postDialWaits.remove(id)
        flashHangUpJobs.remove(id)?.cancel()
        CallConvenienceTimers.onCallEnded(id)
        if (serviceUnbinding) {
            // Not a hang-up: skip call-log recording, follow-up cards, "no answer" note prompts,
            // auto-redial and Focus Shield auto-replies. The call is re-added if Telecom rebinds:
            // keep its "dial privately" and flash marks for then.
            callSessions[id]?.let { session ->
                carryKeyFor(call)?.let { key ->
                    val nowMillis = System.currentTimeMillis()
                    carriedSessions.entries.removeIf { nowMillis - it.value.savedAtMillis > CARRY_MAX_AGE_MILLIS }
                    carriedSessions[key] = CarriedSession(
                        isPrivateDial = session.isPrivateDial,
                        privateMarkedAtMillis = session.privateMarkedAtMillis.takeIf { it > 0L } ?: session.startedAtMillis,
                        isFlashCall = session.isFlashCall,
                        savedAtMillis = nowMillis,
                    )
                }
            }
            callSessions.remove(id)
            callCallbacks.remove(id)?.let { cb -> runCatchingLogged { call.unregisterCallback(cb) } }
            trackedCalls.remove(id)
            callAddedTimes.remove(id)
            refreshState(context)
            return
        }
        val removedSession = callSessions[id]
        finalizeAndRecordCall(call, context)
        (inCallService as? PhoneInCallService)?.handleCallDisconnected(
            call = call,
            callId = id,
            removedSession = removedSession,
        )
        if (removedSession != null) {
            val defaultIso = (context.applicationContext as? MyPhoneApplication)
                ?.container?.settingsRepository?.resolveDefaultCountryIso() ?: "IN"
            AutoRedialController.onCallDisconnected(
                disconnectedNumber = removedSession.number,
                wasEverConnected = removedSession.wasAnswered,
                defaultCountryIso = defaultIso,
                context = context.applicationContext,
            )
        }
        callCallbacks.remove(id)?.let { cb -> runCatchingLogged { call.unregisterCallback(cb) } }
        trackedCalls.remove(id)
        callAddedTimes.remove(id)
        refreshState(context)
    }

    internal fun isCallSpam(callId: String): Boolean =
        callSessions[callId]?.spamAssessment?.isSpam == true ||
            (_uiState.value.primaryCall?.id == callId && _uiState.value.primaryCall?.isSpam == true)

    @Suppress("DEPRECATION")
    fun onAudioStateChanged(audioState: CallAudioState) {
        val currentRoute = when (audioState.route) {
            CallAudioState.ROUTE_SPEAKER -> AudioRouteOption.SPEAKER
            CallAudioState.ROUTE_BLUETOOTH -> AudioRouteOption.BLUETOOTH
            CallAudioState.ROUTE_WIRED_HEADSET -> AudioRouteOption.WIRED_HEADSET
            else -> AudioRouteOption.EARPIECE
        }

        val supported = buildList {
            if ((audioState.supportedRouteMask and CallAudioState.ROUTE_EARPIECE) != 0) add(AudioRouteOption.EARPIECE)
            if ((audioState.supportedRouteMask and CallAudioState.ROUTE_SPEAKER) != 0) add(AudioRouteOption.SPEAKER)
            if ((audioState.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH) != 0) add(AudioRouteOption.BLUETOOTH)
            if ((audioState.supportedRouteMask and CallAudioState.ROUTE_WIRED_HEADSET) != 0) add(AudioRouteOption.WIRED_HEADSET)
        }.ifEmpty { listOf(AudioRouteOption.EARPIECE, AudioRouteOption.SPEAKER) }

        _uiState.value = _uiState.value.copy(
            isMuted = audioState.isMuted,
            audioRoute = currentRoute,
            availableRoutes = supported,
            autoSpeakerBannerText = if (currentRoute == AudioRouteOption.SPEAKER) {
                _uiState.value.autoSpeakerBannerText
            } else {
                null
            },
        )
        (inCallService as? PhoneInCallService)?.onAudioRouteChanged(currentRoute)
    }

    fun onEndpointsUpdated(
        currentRoute: AudioRouteOption?,
        supportedRoutes: List<AudioRouteOption>,
    ) {
        val effectiveRoute = currentRoute ?: _uiState.value.audioRoute
        _uiState.value = _uiState.value.copy(
            audioRoute = effectiveRoute,
            availableRoutes = supportedRoutes.ifEmpty { _uiState.value.availableRoutes },
            autoSpeakerBannerText = if (effectiveRoute == AudioRouteOption.SPEAKER) {
                _uiState.value.autoSpeakerBannerText
            } else {
                null
            },
        )
        (inCallService as? PhoneInCallService)?.onAudioRouteChanged(effectiveRoute)
    }

    fun selectSimAccount(optionIndex: Int, setDefault: Boolean = false) {
        val call = trackedCalls.values.firstOrNull { it.state == Call.STATE_SELECT_PHONE_ACCOUNT }
            ?: findPrimaryCall()
            ?: return
        val handle = pendingAccountHandles.getOrNull(optionIndex) ?: return
        pendingAccountHandles = emptyList()
        _uiState.value = _uiState.value.copy(pendingSimAccounts = emptyList())
        call.phoneAccountSelected(handle, setDefault)
    }

    fun cancelSimSelection() {
        val call = trackedCalls.values.firstOrNull { it.state == Call.STATE_SELECT_PHONE_ACCOUNT }
            ?: findPrimaryCall()
        pendingAccountHandles = emptyList()
        _uiState.value = _uiState.value.copy(pendingSimAccounts = emptyList())
        call?.disconnect()
    }

    fun answerPrimaryCall(context: Context? = null) {
        val ringing = findRingingCall() ?: findPrimaryCall() ?: return
        callSessions[callIdFor(ringing)]?.answerRequested = true
        ringing.answer(android.telecom.VideoProfile.STATE_AUDIO_ONLY)
        if (context != null) {
            refreshState(context)
        }
    }

    fun rejectPrimaryCall(message: String? = null, context: Context? = null) {
        val call = findRingingCall() ?: return
        callSessions[callIdFor(call)]?.wasRejectedLocally = true
        if (!message.isNullOrBlank()) {
            call.reject(true, message)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            call.reject(Call.REJECT_REASON_DECLINED)
        } else {
            @Suppress("DEPRECATION")
            call.reject(false, null)
        }
        if (context != null) {
            refreshState(context)
        }
    }

    fun disconnectPrimaryCall(context: Context? = null) {
        val call = findPrimaryCall() ?: return
        if (call.state == Call.STATE_RINGING || call.state == Call.STATE_SIMULATED_RINGING) {
            rejectPrimaryCall(context = context)
        } else {
            call.disconnect()
        }
    }

    /** Ends one call by id (the "Hang up in…" timer); false when it is already gone. */
    /** Hangs a flash call up [FlashCallController.RING_MILLIS] after it starts dialling (once per call). */
    private fun startFlashHangUpTimer(id: String) {
        flashHangUpJobs.computeIfAbsent(id) {
            scope.launch {
                kotlinx.coroutines.delay(FlashCallController.RING_MILLIS)
                disconnectCallById(id)
            }
        }
    }

    fun disconnectCallById(callId: String): Boolean {
        val call = trackedCalls[callId]?.takeIf { it.state != Call.STATE_DISCONNECTED } ?: return false
        call.disconnect()
        return true
    }

    fun toggleHoldPrimaryCall() {
        val call = findPrimaryCall() ?: return
        if (call.state == Call.STATE_HOLDING) {
            call.unhold()
        } else if (call.state == Call.STATE_ACTIVE) {
            call.hold()
        }
    }

    fun swapCalls() {
        val calls = trackedCalls.values.filter {
            it.parent == null && it.state != Call.STATE_DISCONNECTED
        }
        val holding = calls.firstOrNull { it.state == Call.STATE_HOLDING }
        val active = calls.firstOrNull { it.state == Call.STATE_ACTIVE }
        if (holding != null) {
            holding.unhold()
        } else {
            active?.hold()
        }
    }

    fun mergeCalls() {
        val primary = findPrimaryCall() ?: return
        val conferenceable = primary.conferenceableCalls
        if (conferenceable.isNotEmpty()) {
            primary.conference(conferenceable.first())
        } else {
            primary.mergeConference()
        }
    }

    fun onMuteStateChanged(isMuted: Boolean) {
        _uiState.value = _uiState.value.copy(
            isMuted = isMuted,
            autoMuteBannerText = if (isMuted) _uiState.value.autoMuteBannerText else null,
        )
    }

    fun toggleMute() {
        val service = inCallService ?: return
        val nextMuted = !_uiState.value.isMuted
        service.setMuted(nextMuted)
        if (!nextMuted && _uiState.value.autoMuteBannerText != null) {
            _uiState.value = _uiState.value.copy(autoMuteBannerText = null)
        }
    }

    fun setMuted(muted: Boolean) {
        val service = inCallService ?: return
        service.setMuted(muted)
        _uiState.value = _uiState.value.copy(
            isMuted = muted,
            autoMuteBannerText = if (muted) _uiState.value.autoMuteBannerText else null,
        )
    }

    fun setAudioAutomationBanners(muteBanner: String?, speakerBanner: String?) {
        _uiState.value = _uiState.value.copy(
            autoMuteBannerText = muteBanner,
            autoSpeakerBannerText = speakerBanner,
        )
    }

    fun toggleSpeaker() {
        val current = _uiState.value
        val next = if (current.audioRoute == AudioRouteOption.SPEAKER) {
            current.availableRoutes.firstOrNull { it != AudioRouteOption.SPEAKER }
                ?: AudioRouteOption.EARPIECE
        } else {
            AudioRouteOption.SPEAKER
        }
        setAudioRoute(next)
    }

    fun setAudioRoute(route: AudioRouteOption) {
        val service = inCallService ?: return
        if (route != AudioRouteOption.SPEAKER && _uiState.value.autoSpeakerBannerText != null) {
            _uiState.value = _uiState.value.copy(autoSpeakerBannerText = null)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34CallEndpointHelper.requestAudioRoute(service, route)
        } else {
            @Suppress("DEPRECATION")
            val mask = when (route) {
                AudioRouteOption.EARPIECE -> CallAudioState.ROUTE_WIRED_OR_EARPIECE
                AudioRouteOption.SPEAKER -> CallAudioState.ROUTE_SPEAKER
                AudioRouteOption.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
                AudioRouteOption.WIRED_HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
            }
            @Suppress("DEPRECATION")
            service.setAudioRoute(mask)
        }
    }

    fun playDtmf(digit: Char) {
        dtmfChannel.trySend(digit.uppercaseChar())
    }

    fun sanitizeDtmfSequence(rawSequence: String): String =
        rawSequence.filter { it in '0'..'9' || it == '*' || it == '#' || it == ',' }

    fun sendDtmfSequence(rawSequence: String): String {
        val sanitized = sanitizeDtmfSequence(rawSequence)
        for (ch in sanitized) {
            dtmfChannel.trySend(ch)
        }
        return sanitized
    }

    fun continuePostDial(proceed: Boolean) {
        val waitingId = _uiState.value.primaryCall?.id?.takeIf { postDialWaits.containsKey(it) }
        _uiState.value = _uiState.value.copy(pendingPostDialWait = null)
        val waitingCall = waitingId?.let { postDialWaits.remove(it); trackedCalls[it] }
        (waitingCall ?: findPrimaryCall())?.postDialContinue(proceed)
    }

    fun setKeypadOpen(open: Boolean) {
        _uiState.value = _uiState.value.copy(isInCallKeypadOpen = open)
        (inCallService as? PhoneInCallService)?.updateProximityWakeLock()
    }

    /** True when Telecom flags the tracked call as an emergency callback / network emergency call. */
    fun isEmergencyRelatedCall(callId: String): Boolean =
        EmergencyCallGuard.hasEmergencyProperty(trackedCalls[callId]?.details)

    private data class CallerNameEntry(val number: String, val contactName: String?, val aliasName: String?)

    private val callerNameCache = java.util.concurrent.ConcurrentHashMap<String, CallerNameEntry>()

    private data class CallerContextSnapshot(
        val number: String,
        val callContext: CallContextSummary?,
        val busyDeclineMessage: String?,
        val busyUntilMillis: Long? = null,
        /** Today's events, kept so "Next: X in 5m" is worked out again at each call event. */
        val meetingEvents: List<CalendarEventSnapshot> = emptyList(),
    ) {
        fun nextMeetingWarning(): String? =
            if (meetingEvents.isEmpty()) null else CalendarRepository.findImminentMeetingWarningLabel(meetingEvents)
    }

    private val callerContextCache = java.util.concurrent.ConcurrentHashMap<String, CallerContextSnapshot>()
    private val callerContextInFlight: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val callerContextScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** True once the background caller context for [callId] is available (used to time the announcer). */
    fun isCallerContextReady(callId: String): Boolean = callerContextCache.containsKey(callId)

    private fun requestCallerContext(appContext: Context, primaryUi: ManagedCallUi) {
        val key = primaryUi.id + "|" + primaryUi.number
        if (!callerContextInFlight.add(key)) return
        callerContextScope.launch {
            val snapshot = runCatchingLogged { computeCallerContext(appContext, primaryUi) }.getOrNull()
                ?: CallerContextSnapshot(primaryUi.number, null, null)
            withContext(Dispatchers.Main) {
                callerContextInFlight.remove(key)
                if (!trackedCalls.containsKey(primaryUi.id)) return@withContext
                callerContextCache[primaryUi.id] = snapshot
                val current = _uiState.value
                val currentPrimary = current.primaryCall
                if (currentPrimary?.id == primaryUi.id && currentPrimary.number == snapshot.number) {
                    val ringing = currentPrimary.state == Call.STATE_RINGING ||
                        currentPrimary.state == Call.STATE_SIMULATED_RINGING
                    _uiState.value = current.copy(
                        callContext = snapshot.callContext,
                        busyDeclineMessage = if (ringing) snapshot.busyDeclineMessage else null,
                        busyUntilMillis = if (ringing) snapshot.busyUntilMillis else null,
                        nextMeetingWarning = snapshot.nextMeetingWarning(),
                    )
                    (inCallService as? PhoneInCallService)?.onCallStateUpdated(currentPrimary)
                }
            }
        }
    }

    private fun computeCallerContext(appContext: Context, primaryUi: ManagedCallUi): CallerContextSnapshot {
        val app = appContext as? MyPhoneApplication
        val matchedContact = if (app != null) {
            runCatchingLogged { app.container.contactsRepository.lookupContactByNumber(primaryUi.number) }.getOrNull()
        } else {
            null
        }
        val contactAddress = matchedContact?.postalAddress?.takeIf { it.isNotBlank() }
        val occasionLabel = ContactOccasionEvaluator.evaluateContact(matchedContact)?.label

        var calendarContext: String? = null
        var busyDeclineMessage: String? = null
        var busyUntilMillis: Long? = null
        var meetingEvents: List<CalendarEventSnapshot> = emptyList()
        if (app != null && app.container.calendarRepository.hasReadCalendarPermission()) {
            val events = runCatchingLogged {
                app.container.calendarRepository.queryTodayAndUpcomingEvents()
            }.getOrDefault(emptyList())
            if (events.isNotEmpty()) {
                if (app.container.settingsRepository.currentSettings.showCalendarContextOnInCall) {
                    val matchedEvent = CalendarRepository.findMatchingCallerEvent(
                        events = events,
                        callerName = primaryUi.displayName ?: matchedContact?.displayName,
                        callerNumber = primaryUi.number,
                        callerEmail = matchedContact?.email,
                    )
                    calendarContext = matchedEvent?.let { CalendarRepository.formatEventContextLabel(it) }
                }
                val busyEvent = CalendarRepository.findActiveBusyEvent(events)
                busyDeclineMessage = busyEvent?.let { CalendarRepository.buildBusySmartDeclineMessage(it) }
                busyUntilMillis = busyEvent?.endMillis
                // Meeting titles are calendar context: only shown when that setting is on.
                if (app.container.settingsRepository.currentSettings.showCalendarContextOnInCall) {
                    meetingEvents = events
                }
            }
        }

        val callContext = if (app != null) {
            val baseSummary = runCatchingLogged {
                CallContextSummarizer.summarize(
                    rawNumber = primaryUi.number,
                    callLogs = app.container.callLogRepository.also { it.ensureLoaded() }.callLogsFlow.value,
                    notes = app.container.callNotesRepository.getNotesSnapshot(),
                    defaultCountryIso = app.container.settingsRepository.resolveDefaultCountryIso(),
                    excludeSessionKey = primaryUi.id,
                    excludeCallStartedAtMillis = primaryUi.addedAtMillis,
                    occasionLabel = occasionLabel,
                )
            }.getOrNull()
            if (baseSummary != null) {
                baseSummary.copy(
                    calendarContext = calendarContext,
                    contactAddress = contactAddress,
                    occasionLabel = baseSummary.occasionLabel ?: occasionLabel,
                )
            } else if (!calendarContext.isNullOrBlank() || !contactAddress.isNullOrBlank() || !occasionLabel.isNullOrBlank()) {
                CallContextSummary(
                    calendarContext = calendarContext,
                    contactAddress = contactAddress,
                    occasionLabel = occasionLabel,
                )
            } else {
                null
            }
        } else {
            null
        }

        return CallerContextSnapshot(
            number = primaryUi.number,
            callContext = callContext,
            busyDeclineMessage = busyDeclineMessage,
            busyUntilMillis = busyUntilMillis,
            meetingEvents = meetingEvents,
        )
    }

    private fun refreshState(context: Context) {
        val activeList = trackedCalls.values.filter {
            it.parent == null && it.state != Call.STATE_DISCONNECTED
        }
        if (activeList.isEmpty()) {
            pendingAccountHandles = emptyList()
            stopTimer()
            drainDtmfQueue()
            _uiState.value = _uiState.value.copy(
                primaryCall = null,
                secondaryCall = null,
                pendingSimAccounts = emptyList(),
                pendingPostDialWait = null,
                isInCallKeypadOpen = false,
                canMergeConference = false,
                elapsedSeconds = 0L,
                callContext = null,
                busyDeclineMessage = null,
                nextMeetingWarning = null,
                autoMuteBannerText = null,
                autoSpeakerBannerText = null,
            )
            (inCallService as? PhoneInCallService)?.onAllCallsEnded()
            return
        }

        val sorted = activeList.sortedBy { callPriority(it.state) }
        val primary = sorted.first()
        val secondary = sorted.getOrNull(1)

        val simOptions = resolveSimOptionsIfNeeded(primary, context)

        val primaryUi = toManagedCallUi(primary, context)
        val secondaryUi = secondary?.let { toManagedCallUi(it, context) }
        val canMerge = primary.conferenceableCalls.isNotEmpty() ||
            ((primary.details.callCapabilities and Call.Details.CAPABILITY_MERGE_CONFERENCE) != 0)

        val elapsed = if (primary.state == Call.STATE_ACTIVE && primaryUi.connectTimeMillis > 0L) {
            ((System.currentTimeMillis() - primaryUi.connectTimeMillis) / 1000L).coerceAtLeast(0L)
        } else {
            0L
        }

        val isRinging = primary.state == Call.STATE_RINGING || primary.state == Call.STATE_SIMULATED_RINGING
        // Caller context (contact address/occasion, calendar, call history, notes) needs contacts,
        // calendar and database reads: compute it once per call on a background thread and reuse it
        // for every later call event instead of redoing it on the main thread each time.
        val cachedContext = callerContextCache[primaryUi.id]?.takeIf { it.number == primaryUi.number }
        if (cachedContext == null) {
            requestCallerContext(context.applicationContext, primaryUi)
        }
        val callContext = cachedContext?.callContext
        val busyDeclineMessage = if (isRinging) cachedContext?.busyDeclineMessage else null
        val nextMeetingWarning = cachedContext?.nextMeetingWarning()

        val previousPrimaryId = _uiState.value.primaryCall?.id
        val primaryChanged = previousPrimaryId != null && previousPrimaryId != primaryUi.id
        if (primaryChanged) {
            drainDtmfQueue()
        }

        _uiState.value = _uiState.value.copy(
            primaryCall = primaryUi,
            secondaryCall = secondaryUi,
            pendingSimAccounts = simOptions,
            isInCallKeypadOpen = if (primaryChanged || isRinging) false else _uiState.value.isInCallKeypadOpen,
            canAddCall = inCallService?.canAddCall() ?: true,
            canMergeConference = canMerge,
            pendingPostDialWait = postDialWaits[primaryUi.id],
            elapsedSeconds = elapsed,
            callContext = callContext,
            busyDeclineMessage = busyDeclineMessage,
            busyUntilMillis = if (isRinging) cachedContext?.busyUntilMillis else null,
            nextMeetingWarning = nextMeetingWarning,
            autoMuteBannerText = if (primaryChanged) null else _uiState.value.autoMuteBannerText,
            autoSpeakerBannerText = if (primaryChanged) null else _uiState.value.autoSpeakerBannerText,
        )

        if (primary.state == Call.STATE_ACTIVE) {
            startTimer(primaryUi.id, primaryUi.connectTimeMillis)
        } else {
            stopTimer()
        }

        (inCallService as? PhoneInCallService)?.onCallStateUpdated(primaryUi)
    }

    private fun resolveSimOptionsIfNeeded(primary: Call, context: Context): List<SimAccountOption> {
        if (primary.state != Call.STATE_SELECT_PHONE_ACCOUNT) {
            pendingAccountHandles = emptyList()
            return emptyList()
        }

        val telecomManager = context.getSystemService(TelecomManager::class.java)
        val extras = primary.details?.intentExtras
        val fromExtras = if (extras != null) {
            runCatchingLogged {
                BundleCompat.getParcelableArrayList(
                    extras,
                    Call.AVAILABLE_PHONE_ACCOUNTS,
                    PhoneAccountHandle::class.java,
                )
            }.getOrNull()
        } else {
            null
        }

        val handles = fromExtras?.takeIf { it.isNotEmpty() }
            ?: try {
                telecomManager?.callCapablePhoneAccounts.orEmpty()
            } catch (_: SecurityException) {
                emptyList()
            }

        if (handles.size == 1) {
            pendingAccountHandles = emptyList()
            primary.phoneAccountSelected(handles.first(), false)
            return emptyList()
        }

        if (handles.isEmpty()) {
            pendingAccountHandles = emptyList()
            return emptyList()
        }

        val rawNumber = primary.details?.handle?.schemeSpecificPart
        val app = context.applicationContext as? MyPhoneApplication
        val defaultIso = app?.container?.settingsRepository?.resolveDefaultCountryIso() ?: "US"
        val preferredHandle = app?.container?.preferredSimRepository?.resolvePreferredPhoneAccountHandle(
            context = context,
            rawNumber = rawNumber,
            defaultCountryIso = defaultIso,
        )
        if (preferredHandle != null) {
            val matchedHandle = handles.firstOrNull { candidate ->
                candidate.id == preferredHandle.id &&
                    candidate.componentName == preferredHandle.componentName
            }
            if (matchedHandle != null) {
                pendingAccountHandles = emptyList()
                primary.phoneAccountSelected(matchedHandle, false)
                return emptyList()
            }
        }

        val simOptionsList = handles.mapIndexed { idx, handle ->
            val account = runCatchingLogged { telecomManager?.getPhoneAccount(handle) }.getOrNull()
            val label = account?.label?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${idx + 1}"
            val desc = account?.shortDescription?.toString()?.takeIf { it.isNotBlank() }
                ?: account?.address?.schemeSpecificPart?.takeIf { it.isNotBlank() }
                ?: ""
            SimAccountOption(
                index = idx,
                label = label,
                description = desc,
                accountId = handle.id,
                componentName = handle.componentName.flattenToString(),
            )
        }
        if (app != null && !rawNumber.isNullOrBlank()) {
            val rules = app.container.settingsRepository.readSnapshotBlocking().simRoutingRules
            if (rules.isNotEmpty()) {
                val tags = app.container.contactTagsRepository.getTagsForNumber(rawNumber, defaultIso)
                val routed = SimRoutingEvaluator.selectTargetSim(
                    rawNumber = rawNumber,
                    contactTags = tags,
                    rules = rules,
                    availableSims = simOptionsList,
                    defaultCountryIso = defaultIso,
                )
                val routedHandle = routed?.let { opt ->
                    handles.firstOrNull { candidate ->
                        candidate.id == opt.accountId &&
                            candidate.componentName.flattenToString() == opt.componentName
                    } ?: handles.getOrNull(opt.index)
                }
                if (routedHandle != null) {
                    pendingAccountHandles = emptyList()
                    primary.phoneAccountSelected(routedHandle, false)
                    return emptyList()
                }
            }
        }

        pendingAccountHandles = handles
        return simOptionsList
    }

    private fun startTimer(callId: String, connectTimeMillis: Long) {
        if (timerJob?.isActive == true &&
            timerCallId == callId &&
            (connectTimeMillis <= 0L || timerBaseMillis == connectTimeMillis)
        ) {
            return
        }
        timerJob?.cancel()
        val base = if (connectTimeMillis > 0L) connectTimeMillis else System.currentTimeMillis()
        timerCallId = callId
        timerBaseMillis = base
        timerJob = scope.launch {
            while (isActive) {
                val secs = ((System.currentTimeMillis() - base) / 1000L).coerceAtLeast(0L)
                _uiState.value = _uiState.value.copy(elapsedSeconds = secs)
                val activeId = _uiState.value.primaryCall?.id
                if (activeId != null) {
                    (inCallService as? PhoneInCallService)?.onCallDurationTick(activeId, secs)
                }
                delay(1000L)
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
        timerCallId = null
        timerBaseMillis = 0L
    }

    private fun toManagedCallUi(call: Call, context: Context): ManagedCallUi {
        val details = call.details
        val rawNumber = details.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: "Unknown"
        val app = context.applicationContext as? MyPhoneApplication
        val callKey = callIdFor(call)
        // Resolve the caller's name once per call; every later call event reuses it.
        val names = callerNameCache[callKey]?.takeIf { it.number == rawNumber } ?: run {
            val resolvedContactName = app?.container?.contactsRepository?.lookupDisplayName(rawNumber)
            val aliasIso = app?.container?.settingsRepository?.resolveDefaultCountryIso() ?: "US"
            val alias = if (resolvedContactName.isNullOrBlank()) {
                app?.container?.quickAliasesRepository?.lookupAliasForNumber(rawNumber, aliasIso)?.aliasName
            } else {
                null
            }
            CallerNameEntry(rawNumber, resolvedContactName, alias).also { callerNameCache[callKey] = it }
        }
        val contactName = names.contactName
        val quickAliasName = names.aliasName
        val callerDisplayName = details.callerDisplayName?.takeIf { it.isNotBlank() }
        val isConference = (details.callProperties and Call.Details.PROPERTY_CONFERENCE) != 0

        val displayName = when {
            isConference -> "Conference call"
            !contactName.isNullOrBlank() -> contactName
            !quickAliasName.isNullOrBlank() -> "$quickAliasName (Alias)"
            !callerDisplayName.isNullOrBlank() -> callerDisplayName
            details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED -> "Private number"
            else -> null
        }

        val id = callIdFor(call)
        val simLabel = resolveSimLabel(details.accountHandle, context)
        val session = callSessions[id]
        val isIncoming = session?.wasIncoming == true ||
            details.callDirection == Call.Details.DIRECTION_INCOMING ||
            call.state == Call.STATE_RINGING ||
            call.state == Call.STATE_SIMULATED_RINGING
        val spamAssessment = session?.spamAssessment
            ?: evaluateSpamForCall(call, context, isIncoming)?.also {
                session?.spamAssessment = it
            }

        return ManagedCallUi(
            id = id,
            number = rawNumber,
            displayName = displayName,
            state = call.state,
            connectTimeMillis = details.connectTimeMillis,
            isHoldable = (details.callCapabilities and Call.Details.CAPABILITY_SUPPORT_HOLD) != 0 ||
                (details.callCapabilities and Call.Details.CAPABILITY_HOLD) != 0,
            isConference = isConference,
            verificationStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                details.callerNumberVerificationStatus
            } else {
                android.telecom.Connection.VERIFICATION_STATUS_NOT_VERIFIED
            },
            simLabel = simLabel,
            accountId = details.accountHandle?.id,
            addedAtMillis = callAddedTimes[id] ?: System.currentTimeMillis(),
            spamVerdict = spamAssessment?.verdict ?: SpamVerdict.NONE,
            spamCategory = spamAssessment?.category ?: SpamCategory.NONE,
            spamReason = spamAssessment?.primaryReason,
        )
    }

    private fun finalizeAndRecordCall(call: Call, context: Context) {
        val id = callIdFor(call)
        val session = callSessions.remove(id) ?: return

        val nowFinalize = System.currentTimeMillis()
        updateHoldTracking(session, Call.STATE_DISCONNECTED, nowFinalize)
        val holdDurationSeconds = computeTotalHoldDurationSeconds(session, nowFinalize)

        val details = call.details
        details?.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() }?.let { session.number = it }
        resolveSimLabel(details?.accountHandle, context)?.let { session.simLabel = it }
        if (details != null) {
            if (details.connectTimeMillis > 0L) {
                session.connectTimeMillis = details.connectTimeMillis
                session.wasAnswered = true
            }
            session.disconnectCauseCode = details.disconnectCause?.code
            if (details.callDirection == Call.Details.DIRECTION_INCOMING) {
                session.wasIncoming = true
            }
        }

        // Android does not log a conference host call (its participants are logged) nor a call that
        // was canceled before it was placed (e.g. dismissed SIM picker); local entries for those never
        // de-duplicate against the system log and show up as phantom "Unknown"/outgoing calls.
        val isConferenceHost = details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true
        val wasCanceledBeforePlacing = session.disconnectCauseCode == DisconnectCause.CANCELED &&
            !session.wasAnswered && session.connectTimeMillis <= 0L
        if (isConferenceHost || wasCanceledBeforePlacing) return

        val app = context.applicationContext as? MyPhoneApplication ?: return
        val connected = session.wasAnswered ||
            session.connectTimeMillis > 0L ||
            session.activeEnteredAtMillis > 0L

        if (session.wasIncoming && !connected &&
            app.container.blockedNumbersRepository.wasRecentlyBlocked(session.number, windowMillis = 5_000L)
        ) {
            app.container.callLogRepository.schedulePostDisconnectRefresh()
            return
        }

        val directionType = when {
            !session.wasIncoming -> CallDirectionType.OUTGOING
            connected -> CallDirectionType.INCOMING
            session.wasRejectedLocally || session.disconnectCauseCode == DisconnectCause.REJECTED ->
                CallDirectionType.REJECTED
            else -> CallDirectionType.MISSED
        }

        val effectiveConnectMillis = when {
            session.connectTimeMillis > 0L -> session.connectTimeMillis
            session.activeEnteredAtMillis > 0L -> session.activeEnteredAtMillis
            else -> 0L
        }
        val durationSeconds = if (
            (directionType == CallDirectionType.INCOMING || directionType == CallDirectionType.OUTGOING) &&
            effectiveConnectMillis > 0L
        ) {
            ((System.currentTimeMillis() - effectiveConnectMillis) / 1000L).coerceAtLeast(0L)
        } else {
            0L
        }

        val defaultIso = app.container.settingsRepository.resolveDefaultCountryIso()
        val privateMarkedAt = if (!session.wasIncoming) {
            if (session.isPrivateDial) {
                session.privateMarkedAtMillis.takeIf { it > 0L } ?: session.startedAtMillis
            } else {
                com.myphone.dialer.domain.telecom.PrivateDialSessionTracker.consumeIfPrivate(
                    rawNumber = session.number,
                    defaultCountryIso = defaultIso,
                )?.also {
                    session.isPrivateDial = true
                    session.privateMarkedAtMillis = it
                }
            }
        } else {
            null
        }
        if (privateMarkedAt != null) {
            runCatchingLogged {
                app.container.callLogRepository.schedulePrivateCallPurge(
                    rawNumber = session.number,
                    sinceMillis = minOf(privateMarkedAt, session.startedAtMillis),
                    defaultCountryIso = defaultIso,
                )
            }
            return
        }

        runCatchingLogged {
            app.container.callLogRepository.recordCompletedCall(
                number = session.number,
                type = directionType,
                durationSeconds = durationSeconds,
                timestampMillis = session.startedAtMillis,
                simLabel = session.simLabel,
            )
            app.container.callLogRepository.schedulePostDisconnectRefresh()
        }

        if (session.number.isNotBlank() && session.number != "Unknown") {
            val matchedContact = runCatchingLogged {
                app.container.contactsRepository.lookupContactByNumber(session.number)
            }.getOrNull()
            val isSpamCall = session.spamAssessment?.isSpam == true ||
                (session.wasIncoming && runCatchingLogged {
                    app.container.blockedNumbersRepository.evaluateIncomingWithSpam(
                        rawNumber = session.number,
                        isSavedContact = matchedContact != null,
                    ).second.isSpam
                }.getOrDefault(false))
            // A flash call meant to go unanswered: no follow-up card or "send a note" prompt.
            if (!isSpamCall &&
                !session.isFlashCall &&
                directionType != CallDirectionType.BLOCKED &&
                directionType != CallDirectionType.REJECTED
            ) {
                val latestNote = runCatchingLogged {
                    app.container.callNotesRepository.getNotesSnapshot()
                        .firstOrNull { it.sessionKey == session.id }
                        ?.noteText
                        ?.takeIf { it.isNotBlank() }
                }.getOrNull()
                _lastCompletedCall.value = CompletedCallFollowUp(
                    number = session.number,
                    displayName = matchedContact?.displayName
                        ?: app.container.contactsRepository.lookupDisplayName(session.number),
                    direction = directionType,
                    durationSeconds = durationSeconds,
                    endedAtMillis = System.currentTimeMillis(),
                    latestNote = latestNote,
                    contactEmail = matchedContact?.email?.takeIf { it.isNotBlank() },
                    holdDurationSeconds = holdDurationSeconds,
                )

                val currentSettings = app.container.settingsRepository.currentSettings
                val ringDurationMillis = (nowFinalize - session.startedAtMillis).coerceAtLeast(0L)
                val autoRedialActive = AutoRedialController.state.value != null
                if (!autoRedialActive && UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                        wasIncoming = session.wasIncoming,
                        wasConnected = connected,
                        rawNumber = session.number,
                        disconnectCauseCode = session.disconnectCauseCode,
                        ringDurationMillis = ringDurationMillis,
                        isPrivateDial = session.isPrivateDial,
                        isGuestMode = currentSettings.guestDialerModeEnabled,
                        featureEnabled = currentSettings.unansweredCallSendNoteEnabled,
                    )
                ) {
                    _unansweredOutgoingNotePrompt.value = UnansweredOutgoingNotePrompt(
                        sessionId = session.id,
                        number = session.number,
                        displayName = matchedContact?.displayName
                            ?: app.container.contactsRepository.lookupDisplayName(session.number),
                        callStartedAtMillis = session.startedAtMillis,
                        endedAtMillis = nowFinalize,
                        disconnectCauseCode = session.disconnectCauseCode,
                        simLabel = session.simLabel,
                        subscriptionId = resolveSubscriptionId(details?.accountHandle, context),
                    )
                }
            }
        }
    }

    internal fun resolveSubscriptionId(handle: PhoneAccountHandle?, context: Context): Int? {
        if (handle == null) return null
        // Android 11+ maps a call's phone account to its SIM directly; the account id is an ICCID on
        // many phones, which apps can no longer read from SubscriptionInfo.
        val canReadPhoneState = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_PHONE_STATE,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && canReadPhoneState) {
            runCatchingLogged {
                context.getSystemService(android.telephony.TelephonyManager::class.java)
                    ?.getSubscriptionId(handle)
            }.getOrNull()?.takeIf { it != SubscriptionManager.INVALID_SUBSCRIPTION_ID }?.let { return it }
        }
        val rawId = handle.id?.trim().orEmpty()
        rawId.toIntOrNull()?.takeIf { it >= 0 }?.let { return it }
        return runCatchingLogged {
            val sm = context.getSystemService(SubscriptionManager::class.java) ?: return@runCatchingLogged null
            @Suppress("MissingPermission")
            val activeSubs = sm.activeSubscriptionInfoList.orEmpty()
            activeSubs.firstOrNull { sub ->
                rawId.equals(sub.iccId, ignoreCase = true) ||
                    rawId.equals(sub.subscriptionId.toString(), ignoreCase = true)
            }?.subscriptionId
        }.getOrNull()
    }

    private fun evaluateSpamForCall(
        call: Call,
        context: Context,
        isIncoming: Boolean,
    ): SpamAssessment? {
        if (!isIncoming) return null
        val details = call.details ?: return null
        val app = context.applicationContext as? MyPhoneApplication ?: return null
        val rawNumber = details.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: return null
        val isSavedContact = app.container.contactsRepository.isSavedPhoneNumber(rawNumber)
        return app.container.blockedNumbersRepository.evaluateIncomingWithSpam(
            rawNumber = rawNumber,
            isSavedContact = isSavedContact,
            presentation = details.handlePresentation,
            verificationStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                details.callerNumberVerificationStatus
            } else {
                android.telecom.Connection.VERIFICATION_STATUS_NOT_VERIFIED
            },
        ).second
    }

    private fun resolveSimLabel(handle: PhoneAccountHandle?, context: Context): String? {
        if (handle == null) return null
        return runCatchingLogged {
            context.getSystemService(TelecomManager::class.java)
                ?.getPhoneAccount(handle)
                ?.label
                ?.toString()
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun findRingingCall(): Call? =
        trackedCalls.values.firstOrNull {
            it.parent == null && (it.state == Call.STATE_RINGING || it.state == Call.STATE_SIMULATED_RINGING)
        }

    private fun findPrimaryCall(): Call? =
        trackedCalls.values
            .filter { it.parent == null && it.state != Call.STATE_DISCONNECTED }
            .minByOrNull { callPriority(it.state) }

    private fun callPriority(state: Int): Int = when (state) {
        Call.STATE_SELECT_PHONE_ACCOUNT -> 0
        Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> 1
        Call.STATE_ACTIVE -> 2
        Call.STATE_DIALING, Call.STATE_CONNECTING -> 3
        Call.STATE_HOLDING -> 4
        else -> 5
    }

    private fun callIdFor(call: Call): String = System.identityHashCode(call).toString()
}
