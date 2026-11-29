package com.myphone.dialer.telecom

import android.content.Context
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.core.os.BundleCompat
import com.myphone.dialer.MyPhoneApplication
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
    val addedAtMillis: Long = System.currentTimeMillis(),
)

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

    private var inCallService: InCallService? = null
    private val trackedCalls = linkedMapOf<String, Call>()
    private val callCallbacks = mutableMapOf<String, Call.Callback>()
    private val callAddedTimes = mutableMapOf<String, Long>()
    private var pendingAccountHandles: List<PhoneAccountHandle> = emptyList()
    private var timerJob: Job? = null

    private val _uiState = MutableStateFlow(InCallUiState())
    val uiState: StateFlow<InCallUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            for (ch in dtmfChannel) {
                if (ch == ',') {
                    delay(2000L)
                    continue
                }
                val call = findPrimaryCall() ?: continue
                if (ch in VALID_DTMF_CHARS) {
                    runCatching { call.playDtmfTone(ch) }
                    delay(150L)
                    runCatching { call.stopDtmfTone() }
                    delay(65L)
                }
            }
        }
    }

    fun attachService(service: InCallService) {
        inCallService = service
        @Suppress("DEPRECATION")
        service.callAudioState?.let { onAudioStateChanged(it) }
    }

    fun detachService(service: InCallService) {
        if (inCallService === service) {
            inCallService = null
        }
        trackedCalls.forEach { (id, call) ->
            callCallbacks[id]?.let { cb -> runCatching { call.unregisterCallback(cb) } }
        }
        trackedCalls.clear()
        callCallbacks.clear()
        callAddedTimes.clear()
        pendingAccountHandles = emptyList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34CallEndpointHelper.clear()
        }
        stopTimer()
        _uiState.value = InCallUiState()
    }

    fun onCallAdded(call: Call, context: Context) {
        val id = callIdFor(call)
        trackedCalls[id] = call
        callAddedTimes.putIfAbsent(id, System.currentTimeMillis())

        val callback = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                refreshState(context)
                if (state == Call.STATE_DISCONNECTED) {
                    onCallRemoved(call, context)
                }
            }

            override fun onDetailsChanged(call: Call, details: Call.Details) {
                refreshState(context)
            }

            override fun onPostDialWait(call: Call, remainingPostDialSequence: String) {
                _uiState.value = _uiState.value.copy(
                    pendingPostDialWait = remainingPostDialSequence.ifBlank { null },
                )
            }
        }
        callCallbacks[id] = callback
        call.registerCallback(callback)
        refreshState(context)
    }

    fun onCallRemoved(call: Call, context: Context) {
        val id = callIdFor(call)
        callCallbacks.remove(id)?.let { cb -> runCatching { call.unregisterCallback(cb) } }
        trackedCalls.remove(id)
        callAddedTimes.remove(id)
        refreshState(context)
    }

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
        )
        (inCallService as? PhoneInCallService)?.updateProximityWakeLock()
    }

    fun onEndpointsUpdated(
        currentRoute: AudioRouteOption?,
        supportedRoutes: List<AudioRouteOption>,
    ) {
        _uiState.value = _uiState.value.copy(
            audioRoute = currentRoute ?: _uiState.value.audioRoute,
            availableRoutes = supportedRoutes.ifEmpty { _uiState.value.availableRoutes },
        )
        (inCallService as? PhoneInCallService)?.updateProximityWakeLock()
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

    fun answerPrimaryCall() {
        val ringing = findRingingCall() ?: findPrimaryCall() ?: return
        ringing.answer(android.telecom.VideoProfile.STATE_AUDIO_ONLY)
    }

    fun rejectPrimaryCall(message: String? = null) {
        val call = findRingingCall() ?: return
        if (!message.isNullOrBlank()) {
            call.reject(true, message)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            call.reject(Call.REJECT_REASON_DECLINED)
        } else {
            @Suppress("DEPRECATION")
            call.reject(false, null)
        }
    }

    fun disconnectPrimaryCall() {
        val call = findPrimaryCall() ?: return
        if (call.state == Call.STATE_RINGING) {
            rejectPrimaryCall()
        } else {
            call.disconnect()
        }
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
        val calls = trackedCalls.values.toList()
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

    fun toggleMute() {
        val service = inCallService ?: return
        service.setMuted(!_uiState.value.isMuted)
    }

    fun toggleSpeaker() {
        val next = if (_uiState.value.audioRoute == AudioRouteOption.SPEAKER) {
            AudioRouteOption.EARPIECE
        } else {
            AudioRouteOption.SPEAKER
        }
        setAudioRoute(next)
    }

    fun setAudioRoute(route: AudioRouteOption) {
        val service = inCallService ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34CallEndpointHelper.requestAudioRoute(service, route)
        } else {
            @Suppress("DEPRECATION")
            val mask = when (route) {
                AudioRouteOption.EARPIECE -> CallAudioState.ROUTE_EARPIECE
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
        _uiState.value = _uiState.value.copy(pendingPostDialWait = null)
        findPrimaryCall()?.postDialContinue(proceed)
    }

    fun setKeypadOpen(open: Boolean) {
        _uiState.value = _uiState.value.copy(isInCallKeypadOpen = open)
        (inCallService as? PhoneInCallService)?.updateProximityWakeLock()
    }

    private fun refreshState(context: Context) {
        val activeList = trackedCalls.values.filter {
            it.state != Call.STATE_DISCONNECTED
        }
        if (activeList.isEmpty()) {
            pendingAccountHandles = emptyList()
            stopTimer()
            _uiState.value = _uiState.value.copy(
                primaryCall = null,
                secondaryCall = null,
                pendingSimAccounts = emptyList(),
                pendingPostDialWait = null,
                isInCallKeypadOpen = false,
                canMergeConference = false,
                elapsedSeconds = 0L,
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

        _uiState.value = _uiState.value.copy(
            primaryCall = primaryUi,
            secondaryCall = secondaryUi,
            pendingSimAccounts = simOptions,
            canAddCall = inCallService?.canAddCall() ?: true,
            canMergeConference = canMerge,
            elapsedSeconds = elapsed,
        )

        if (primary.state == Call.STATE_ACTIVE) {
            startTimer(primaryUi.connectTimeMillis)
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
            runCatching {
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
            ?: runCatching { telecomManager?.callCapablePhoneAccounts }.getOrNull().orEmpty()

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
        val preferredHandle = app?.container?.preferredSimRepository?.resolvePreferredPhoneAccountHandle(
            context = context,
            rawNumber = rawNumber,
            defaultCountryIso = app.container.settingsRepository.resolveDefaultCountryIso(),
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

        pendingAccountHandles = handles
        return handles.mapIndexed { idx, handle ->
            val account = runCatching { telecomManager?.getPhoneAccount(handle) }.getOrNull()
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
    }

    private fun startTimer(connectTimeMillis: Long) {
        if (timerJob?.isActive == true) return
        val base = if (connectTimeMillis > 0L) connectTimeMillis else System.currentTimeMillis()
        timerJob = scope.launch {
            while (isActive) {
                val secs = ((System.currentTimeMillis() - base) / 1000L).coerceAtLeast(0L)
                _uiState.value = _uiState.value.copy(elapsedSeconds = secs)
                delay(1000L)
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    private fun toManagedCallUi(call: Call, context: Context): ManagedCallUi {
        val details = call.details
        val rawNumber = details.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: "Unknown"
        val app = context.applicationContext as? MyPhoneApplication
        val contactName = app?.container?.contactsRepository?.lookupDisplayName(rawNumber)
        val callerDisplayName = details.callerDisplayName?.takeIf { it.isNotBlank() }
        val isConference = (details.callProperties and Call.Details.PROPERTY_CONFERENCE) != 0

        val displayName = when {
            isConference -> "Conference call"
            !contactName.isNullOrBlank() -> contactName
            !callerDisplayName.isNullOrBlank() -> callerDisplayName
            details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED -> "Private number"
            else -> null
        }

        val id = callIdFor(call)
        val simLabel = details.accountHandle?.let { handle ->
            runCatching {
                context.getSystemService(TelecomManager::class.java)
                    ?.getPhoneAccount(handle)
                    ?.label
                    ?.toString()
                    ?.takeIf { it.isNotBlank() }
            }.getOrNull()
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
            verificationStatus = details.callerNumberVerificationStatus,
            simLabel = simLabel,
            addedAtMillis = callAddedTimes[id] ?: System.currentTimeMillis(),
        )
    }

    private fun findRingingCall(): Call? =
        trackedCalls.values.firstOrNull {
            it.state == Call.STATE_RINGING || it.state == Call.STATE_SIMULATED_RINGING
        }

    private fun findPrimaryCall(): Call? =
        trackedCalls.values
            .filter { it.state != Call.STATE_DISCONNECTED }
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
