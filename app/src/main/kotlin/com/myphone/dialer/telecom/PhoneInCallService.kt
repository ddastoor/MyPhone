package com.myphone.dialer.telecom

import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.InCallService
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.ui.incall.InCallActivity

/**
 * Default Phone App [InCallService] implementation.
 * Also performs defense-in-depth wildcard/exact call blocking on ringing calls in case
 * the OS skipped [PhoneCallScreeningService] (for example, saved contacts when configured).
 */
class PhoneInCallService : InCallService() {

    private var activeRingtone: Ringtone? = null
    private var proximityWakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        CallManager.attachService(this)
    }

    override fun onDestroy() {
        releaseProximityWakeLock()
        stopRingtone()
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

        CallManager.onCallAdded(call, applicationContext)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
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
        silenceIncomingRinger()
    }

    fun silenceIncomingRinger() {
        stopRingtone()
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
        val isRinging = primaryCall.state == Call.STATE_RINGING ||
            primaryCall.state == Call.STATE_SIMULATED_RINGING
        if (isRinging) {
            startRingtone()
        } else {
            stopRingtone()
        }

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

        launchInCallUi()
        updateProximityWakeLock()
    }

    fun onAllCallsEnded() {
        releaseProximityWakeLock()
        stopRingtone()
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

    private fun startRingtone() {
        if (activeRingtone?.isPlaying == true) return
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = RingtoneManager.getRingtone(this, uri)
            ringtone?.play()
            activeRingtone = ringtone
        }
    }

    private fun stopRingtone() {
        runCatching {
            activeRingtone?.stop()
        }
        activeRingtone = null
    }
}
