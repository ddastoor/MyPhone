package com.myphone.dialer.telecom

import android.os.Build
import android.os.OutcomeReceiver
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import androidx.annotation.RequiresApi

/**
 * Isolated API 34+ (Android 14–17+) CallEndpoint helper so devices running Android 10–13 (API 29–33)
 * never load `android.telecom.CallEndpoint` during class verification, while Android 14+ and
 * future releases use native [CallEndpoint] routing (including Bluetooth LE Audio).
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
object Api34CallEndpointHelper {

    @Volatile
    private var currentEndpoint: CallEndpoint? = null

    @Volatile
    private var availableEndpoints: List<CallEndpoint> = emptyList()

    fun clear() {
        currentEndpoint = null
        availableEndpoints = emptyList()
    }

    fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        currentEndpoint = callEndpoint
        syncToCallManager()
    }

    fun onAvailableCallEndpointsChanged(endpoints: List<CallEndpoint>) {
        availableEndpoints = endpoints.toList()
        syncToCallManager()
    }

    fun requestAudioRoute(
        service: InCallService,
        route: AudioRouteOption,
    ): Boolean {
        val current = currentEndpoint ?: service.currentCallEndpoint
        val targetType = toEndpointType(route)
        if (current != null && current.endpointType == targetType) {
            return true
        }

        val matchingEndpoint = availableEndpoints.firstOrNull { it.endpointType == targetType }
        if (matchingEndpoint != null) {
            val dispatched = runCatching {
                service.requestCallEndpointChange(
                    matchingEndpoint,
                    service.mainExecutor,
                    object : OutcomeReceiver<Void, CallEndpointException> {
                        override fun onResult(result: Void?) {
                            currentEndpoint = matchingEndpoint
                            syncToCallManager()
                        }

                        override fun onError(error: CallEndpointException) {
                            // Telecom invokes onCallEndpointChanged with authoritative state
                        }
                    },
                )
                true
            }.getOrDefault(false)
            if (dispatched) return true
        }

        // Fallback when endpoint list hasn't populated yet
        @Suppress("DEPRECATION")
        val legacyRoute = when (route) {
            AudioRouteOption.EARPIECE -> CallAudioState.ROUTE_WIRED_OR_EARPIECE
            AudioRouteOption.SPEAKER -> CallAudioState.ROUTE_SPEAKER
            AudioRouteOption.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
            AudioRouteOption.WIRED_HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
        }
        @Suppress("DEPRECATION")
        service.setAudioRoute(legacyRoute)
        return true
    }

    private fun syncToCallManager() {
        val currentOpt = currentEndpoint?.let { toAudioRouteOption(it.endpointType) }
        val supportedOpts = availableEndpoints
            .mapNotNull { toAudioRouteOption(it.endpointType) }
            .distinct()
        CallManager.onEndpointsUpdated(currentOpt, supportedOpts)
    }

    private fun toEndpointType(route: AudioRouteOption): Int = when (route) {
        AudioRouteOption.EARPIECE -> CallEndpoint.TYPE_EARPIECE
        AudioRouteOption.SPEAKER -> CallEndpoint.TYPE_SPEAKER
        AudioRouteOption.BLUETOOTH -> CallEndpoint.TYPE_BLUETOOTH
        AudioRouteOption.WIRED_HEADSET -> CallEndpoint.TYPE_WIRED_HEADSET
    }

    private fun toAudioRouteOption(endpointType: Int): AudioRouteOption? = when (endpointType) {
        CallEndpoint.TYPE_EARPIECE -> AudioRouteOption.EARPIECE
        CallEndpoint.TYPE_SPEAKER -> AudioRouteOption.SPEAKER
        CallEndpoint.TYPE_BLUETOOTH, CallEndpoint.TYPE_STREAMING -> AudioRouteOption.BLUETOOTH
        CallEndpoint.TYPE_WIRED_HEADSET -> AudioRouteOption.WIRED_HEADSET
        else -> null
    }
}
