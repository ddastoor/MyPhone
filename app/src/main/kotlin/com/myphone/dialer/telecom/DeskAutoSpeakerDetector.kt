package com.myphone.dialer.telecom

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call
import kotlin.math.abs
import com.myphone.dialer.system.runCatchingLogged

enum class CallHapticPulse {
    NONE,
    CONNECTED,
    DISCONNECTED,
}

object CallHapticTransitionEvaluator {

    fun evaluateTransition(previousState: Int?, newState: Int): CallHapticPulse {
        return when {
            (previousState == Call.STATE_DIALING || previousState == Call.STATE_CONNECTING) &&
                newState == Call.STATE_ACTIVE -> CallHapticPulse.CONNECTED
            (previousState == Call.STATE_ACTIVE || previousState == Call.STATE_HOLDING) &&
                newState == Call.STATE_DISCONNECTED -> CallHapticPulse.DISCONNECTED
            else -> CallHapticPulse.NONE
        }
    }

    fun triggerPulse(context: Context, pulse: CallHapticPulse): Boolean {
        if (pulse == CallHapticPulse.NONE) return false
        val durationMs = when (pulse) {
            CallHapticPulse.CONNECTED -> 45L
            CallHapticPulse.DISCONNECTED -> 28L
            CallHapticPulse.NONE -> return false
        }
        return runCatchingLogged {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
            if (vibrator == null || !vibrator.hasVibrator()) return false
            vibrator.vibrate(
                VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
            )
            true
        }.getOrDefault(false)
    }
}

/**
 * Pure-sensor desk auto-speakerphone detector using [Sensor.TYPE_ACCELEROMETER] and
 * [Sensor.TYPE_PROXIMITY] during active calls (zero extra permissions).
 */
class DeskAutoSpeakerDetector(private val context: Context) {

    private var sensorManager: SensorManager? = null
    private var sensorListener: SensorEventListener? = null

    @Volatile
    private var listening: Boolean = false

    private var isNear: Boolean = false
    private var isSpeakerAutoActivated: Boolean = false
    private var consecutiveFlatSamples: Int = 0
    private var consecutiveLiftedSamples: Int = 0

    val isListening: Boolean
        get() = listening

    fun reset() {
        isNear = false
        isSpeakerAutoActivated = false
        consecutiveFlatSamples = 0
        consecutiveLiftedSamples = 0
    }

    fun processProximitySample(distanceCm: Float, maxRangeCm: Float): AudioRouteOption? {
        val threshold = if (maxRangeCm > 0f) minOf(maxRangeCm, PROXIMITY_NEAR_MAX_CM) else PROXIMITY_NEAR_MAX_CM
        isNear = distanceCm < threshold
        if (isNear && isSpeakerAutoActivated) {
            isSpeakerAutoActivated = false
            consecutiveFlatSamples = 0
            consecutiveLiftedSamples = 0
            return AudioRouteOption.EARPIECE
        }
        return null
    }

    fun processAccelerometerSample(x: Float, y: Float, z: Float): AudioRouteOption? {
        val flatFaceUp = !isNear &&
            z > FLAT_FACE_UP_Z_MIN &&
            abs(x) < FLAT_XY_MAX &&
            abs(y) < FLAT_XY_MAX

        if (!isSpeakerAutoActivated) {
            if (flatFaceUp) {
                consecutiveFlatSamples++
                if (consecutiveFlatSamples >= REQUIRED_CONSECUTIVE_SAMPLES) {
                    isSpeakerAutoActivated = true
                    consecutiveLiftedSamples = 0
                    return AudioRouteOption.SPEAKER
                }
            } else {
                consecutiveFlatSamples = 0
            }
            return null
        }

        val liftedOrNear = isNear || z <= LIFTED_Z_MAX
        if (liftedOrNear) {
            consecutiveLiftedSamples++
            if (isNear || consecutiveLiftedSamples >= REQUIRED_CONSECUTIVE_SAMPLES) {
                isSpeakerAutoActivated = false
                consecutiveFlatSamples = 0
                consecutiveLiftedSamples = 0
                return AudioRouteOption.EARPIECE
            }
        } else {
            consecutiveLiftedSamples = 0
        }
        return null
    }

    fun start(onRouteSuggested: (AudioRouteOption) -> Unit): Boolean {
        if (listening) return true
        reset()

        val manager = context.getSystemService(SensorManager::class.java) ?: return false
        val accel = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return false
        val proximity = manager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_PROXIMITY -> {
                        val distance = event.values.firstOrNull() ?: return
                        val suggestion = processProximitySample(distance, event.sensor.maximumRange)
                        if (suggestion != null) {
                            onRouteSuggested(suggestion)
                        }
                    }

                    Sensor.TYPE_ACCELEROMETER -> {
                        if (event.values.size < 3) return
                        val suggestion = processAccelerometerSample(
                            x = event.values[0],
                            y = event.values[1],
                            z = event.values[2],
                        )
                        if (suggestion != null) {
                            onRouteSuggested(suggestion)
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val accelRegistered = runCatchingLogged {
            manager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
        }.getOrDefault(false)

        if (accelRegistered) {
            if (proximity != null) {
                runCatchingLogged {
                    manager.registerListener(listener, proximity, SensorManager.SENSOR_DELAY_UI)
                }
            }
            sensorManager = manager
            sensorListener = listener
            listening = true
        }
        return accelRegistered
    }

    fun stop() {
        val listener = sensorListener
        val manager = sensorManager
        sensorListener = null
        sensorManager = null
        listening = false
        reset()
        if (listener != null && manager != null) {
            runCatchingLogged { manager.unregisterListener(listener) }
        }
    }

    companion object {
        private const val FLAT_FACE_UP_Z_MIN = 8.0f
        private const val LIFTED_Z_MAX = 6.5f
        private const val FLAT_XY_MAX = 3.5f
        private const val PROXIMITY_NEAR_MAX_CM = 5.0f
        private const val REQUIRED_CONSECUTIVE_SAMPLES = 2
    }
}
