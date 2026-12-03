package com.myphone.dialer.telecom

import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.InCallService
import android.telecom.TelecomManager
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.ui.incall.InCallActivity

/**
 * Default Phone App [InCallService] implementation.
 * Also performs defense-in-depth wildcard/exact call blocking on ringing calls in case
 * the OS skipped [PhoneCallScreeningService] (for example, saved contacts when configured).
 */
class PhoneInCallService : InCallService() {

    private var proximityWakeLock: PowerManager.WakeLock? = null
    private var lastAutoLaunchedKey: String? = null
    private var flipToSilenceDetector: FlipToSilenceDetector? = null
    private var callerIdAnnouncer: CallerIdAnnouncer? = null
    private var deskAutoSpeakerDetector: DeskAutoSpeakerDetector? = null
    private val trackedCallStates = mutableMapOf<String, Int>()

    override fun onCreate() {
        super.onCreate()
        flipToSilenceDetector = FlipToSilenceDetector(this)
        callerIdAnnouncer = CallerIdAnnouncer(this)
        deskAutoSpeakerDetector = DeskAutoSpeakerDetector(this)
        CallManager.attachService(this)
    }

    override fun onDestroy() {
        lastAutoLaunchedKey = null
        trackedCallStates.clear()
        stopRingingHelpers()
        deskAutoSpeakerDetector?.stop()
        releaseProximityWakeLock()
        CallManager.detachService(this)
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)

        if (call.state == Call.STATE_RINGING && shouldRejectIncomingAtInCallLayer(call)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                call.reject(Call.REJECT_REASON_UNWANTED)
            } else {
                @Suppress("DEPRECATION")
                call.reject(false, null)
            }
            return
        }

        trackedCallStates[System.identityHashCode(call).toString()] = call.state
        CallManager.onCallAdded(call, applicationContext)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        val id = System.identityHashCode(call).toString()
        val prevState = trackedCallStates.remove(id)
        val settings = (application as? MyPhoneApplication)?.container?.settingsRepository?.readSnapshotBlocking()
        if (settings?.vibrateOnCallConnected != false) {
            val pulse = CallHapticTransitionEvaluator.evaluateTransition(prevState, Call.STATE_DISCONNECTED)
            if (pulse != CallHapticPulse.NONE) {
                CallHapticTransitionEvaluator.triggerPulse(this, pulse)
            }
        }
        CallManager.onCallRemoved(call, applicationContext)
    }

    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        if (audioState != null) {
            CallManager.onAudioStateChanged(audioState)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34CallEndpointHelper.onCallEndpointChanged(callEndpoint)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onAvailableCallEndpointsChanged(availableEndpoints: MutableList<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34CallEndpointHelper.onAvailableCallEndpointsChanged(availableEndpoints)
        }
    }

    override fun onSilenceRinger() {
        super.onSilenceRinger()
        stopRingingHelpers()
    }

    private fun stopRingingHelpers() {
        flipToSilenceDetector?.stop()
        callerIdAnnouncer?.stopAndShutdown()
    }

    private fun handleRingingHelpers(primaryCall: ManagedCallUi) {
        val isRinging = primaryCall.state == Call.STATE_RINGING ||
            primaryCall.state == Call.STATE_SIMULATED_RINGING
        if (!isRinging) {
            stopRingingHelpers()
            return
        }

        val app = application as? MyPhoneApplication
        val settings = app?.container?.settingsRepository?.readSnapshotBlocking()
            ?: com.myphone.dialer.data.AppSettings()

        if (primaryCall.isSpam && settings.spamProtectionMode == SpamProtectionMode.SILENCE_SPAM_RINGER) {
            runCatching {
                @Suppress("DEPRECATION")
                getSystemService(TelecomManager::class.java)?.silenceRinger()
            }
            stopRingingHelpers()
            return
        }

        if (settings.flipToSilenceEnabled) {
            flipToSilenceDetector?.start {
                runCatching {
                    @Suppress("DEPRECATION")
                    getSystemService(TelecomManager::class.java)?.silenceRinger()
                }
                callerIdAnnouncer?.stopAndShutdown()
            }
        } else {
            flipToSilenceDetector?.stop()
        }

        callerIdAnnouncer?.announceIfEligible(
            callId = primaryCall.id,
            displayName = primaryCall.displayName,
            number = primaryCall.number,
            mode = settings.callerIdAnnouncerMode,
            audioRoute = CallManager.uiState.value.audioRoute,
        )
    }

    fun updateProximityWakeLock() {
        val state = CallManager.uiState.value
        val callState = state.primaryCall?.state
        val isActiveEarCall = callState == Call.STATE_DIALING ||
            callState == Call.STATE_CONNECTING ||
            callState == Call.STATE_ACTIVE
        val shouldAcquire = isActiveEarCall &&
            state.audioRoute == AudioRouteOption.EARPIECE &&
            !state.isInCallKeypadOpen

        if (shouldAcquire) {
            acquireProximityWakeLock()
        } else {
            releaseProximityWakeLock()
        }
        updateDeskAutoSpeaker(state.primaryCall)
    }

    private fun updateDeskAutoSpeaker(primaryCall: ManagedCallUi?) {
        val app = application as? MyPhoneApplication
        val settings = app?.container?.settingsRepository?.readSnapshotBlocking()
            ?: com.myphone.dialer.data.AppSettings()
        val state = CallManager.uiState.value
        val hasHeadsetOrBt = state.audioRoute == AudioRouteOption.BLUETOOTH ||
            state.audioRoute == AudioRouteOption.WIRED_HEADSET
        val shouldListen = settings.autoSpeakerWhenFlatEnabled &&
            primaryCall?.state == Call.STATE_ACTIVE &&
            !hasHeadsetOrBt

        if (shouldListen) {
            deskAutoSpeakerDetector?.start { suggestedRoute ->
                CallManager.setAudioRoute(suggestedRoute)
            }
        } else {
            deskAutoSpeakerDetector?.stop()
        }
    }

    private fun acquireProximityWakeLock() {
        runCatching {
            val pm = getSystemService(PowerManager::class.java) ?: return
            if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
            val wl = proximityWakeLock ?: pm.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "myphone:incall_proximity",
            ).apply {
                setReferenceCounted(false)
                proximityWakeLock = this
            }
            if (!wl.isHeld) {
                wl.acquire(4 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseProximityWakeLock() {
        runCatching {
            val wl = proximityWakeLock
            if (wl != null && wl.isHeld) {
                wl.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
            }
        }
    }

    fun onCallStateUpdated(primaryCall: ManagedCallUi) {
        val notification = CallNotificationManager.buildCallNotification(this, primaryCall)
        val startedForeground = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    CallNotificationManager.CALL_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
                )
            } else {
                startForeground(CallNotificationManager.CALL_NOTIFICATION_ID, notification)
            }
        }.isSuccess

        if (!startedForeground) {
            runCatching {
                NotificationManagerCompat.from(this).notify(
                    CallNotificationManager.CALL_NOTIFICATION_ID,
                    notification,
                )
            }
        }

        val shouldAutoLaunch = primaryCall.state == Call.STATE_RINGING ||
            primaryCall.state == Call.STATE_SIMULATED_RINGING ||
            primaryCall.state == Call.STATE_SELECT_PHONE_ACCOUNT ||
            primaryCall.state == Call.STATE_DIALING ||
            primaryCall.state == Call.STATE_CONNECTING
        if (shouldAutoLaunch) {
            val phase = if (primaryCall.state == Call.STATE_RINGING ||
                primaryCall.state == Call.STATE_SIMULATED_RINGING
            ) "ringing" else "dialing"
            val key = "${primaryCall.id}:$phase"
            if (key != lastAutoLaunchedKey) {
                lastAutoLaunchedKey = key
                launchInCallUi()
            }
        }
        val prevState = trackedCallStates[primaryCall.id]
        trackedCallStates[primaryCall.id] = primaryCall.state
        val settings = (application as? MyPhoneApplication)?.container?.settingsRepository?.readSnapshotBlocking()
        if (settings?.vibrateOnCallConnected != false) {
            val pulse = CallHapticTransitionEvaluator.evaluateTransition(prevState, primaryCall.state)
            if (pulse != CallHapticPulse.NONE) {
                CallHapticTransitionEvaluator.triggerPulse(this, pulse)
            }
        }

        updateProximityWakeLock()
        handleRingingHelpers(primaryCall)
    }

    fun onAllCallsEnded() {
        lastAutoLaunchedKey = null
        trackedCallStates.clear()
        stopRingingHelpers()
        deskAutoSpeakerDetector?.stop()
        releaseProximityWakeLock()
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        CallNotificationManager.cancelCallNotification(this)
    }

    private fun shouldRejectIncomingAtInCallLayer(call: Call): Boolean {
        val app = application as? MyPhoneApplication ?: return false
        val details = call.details ?: return false
        val rawHandle = details.handle?.schemeSpecificPart ?: details.handle?.toString()
        val isSavedContact = app.container.contactsRepository.isSavedPhoneNumber(rawHandle)

        val decision = app.container.blockedNumbersRepository.evaluateIncomingNumber(
            rawNumber = rawHandle,
            isSavedContact = isSavedContact,
            presentation = details.handlePresentation,
            verificationStatus = details.callerNumberVerificationStatus,
        )

        if (decision is BlockDecision.Blocked) {
            if (!app.container.blockedNumbersRepository.wasRecentlyBlocked(rawHandle)) {
                app.container.blockedNumbersRepository.recordBlockedCall(rawHandle, decision)
                app.container.callLogRepository.refresh()
            }
            return true
        }
        return false
    }

    private fun launchInCallUi() {
        val intent = Intent(this, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        runCatching { startActivity(intent) }
    }
}
