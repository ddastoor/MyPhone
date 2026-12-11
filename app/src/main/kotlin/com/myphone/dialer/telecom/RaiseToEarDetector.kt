package com.myphone.dialer.telecom

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.myphone.dialer.system.runCatchingLogged

/**
 * Pure-sensor raise-to-ear detector using [Sensor.TYPE_PROXIMITY] and [Sensor.TYPE_ACCELEROMETER]
 * to switch active speakerphone calls back to the earpiece when raised to the ear.
 */
class RaiseToEarDetector(private val context: Context) {

    private var sensorManager: SensorManager? = null
    private var sensorListener: SensorEventListener? = null

    @Volatile
    private var listening: Boolean = false

    private var lastAccelY: Float = 0f
    private var wasProximityNear: Boolean = false
    private var triggeredDuringNear: Boolean = false

    val isListening: Boolean
        get() = listening

    fun reset() {
        lastAccelY = 0f
        wasProximityNear = false
        triggeredDuringNear = false
    }

    fun processAccelerometerSample(x: Float, y: Float, z: Float) {
        lastAccelY = y
    }

    fun processAccelerometerSample(
        x: Float,
        y: Float,
        z: Float,
        currentRoute: AudioRouteOption,
    ): AudioRouteOption? {
        lastAccelY = y
        if (wasProximityNear && !triggeredDuringNear && currentRoute == AudioRouteOption.SPEAKER && y > UPRIGHT_Y_MIN) {
            triggeredDuringNear = true
            return AudioRouteOption.EARPIECE
        }
        return null
    }

    fun processProximitySample(
        distanceCm: Float,
        maxRangeCm: Float,
        currentRoute: AudioRouteOption = AudioRouteOption.SPEAKER,
    ): AudioRouteOption? {
        val threshold = if (maxRangeCm > 0f) minOf(maxRangeCm, PROXIMITY_NEAR_MAX_CM) else PROXIMITY_NEAR_MAX_CM
        val isNear = distanceCm < threshold
        val shouldSwitch = shouldSwitchToEarpiece(
            accelY = lastAccelY,
            proximityIsNear = isNear,
            wasProximityNear = wasProximityNear,
            currentRoute = currentRoute,
        )
        wasProximityNear = isNear
        if (!isNear) {
            triggeredDuringNear = false
        } else if (shouldSwitch) {
            triggeredDuringNear = true
        }
        return if (shouldSwitch) AudioRouteOption.EARPIECE else null
    }

    fun start(
        currentRouteProvider: () -> AudioRouteOption = { CallManager.uiState.value.audioRoute },
        onSwitchToEarpiece: () -> Unit,
    ): Boolean {
        if (listening) return true
        reset()

        val manager = context.getSystemService(SensorManager::class.java) ?: return false
        val proximity = manager.getDefaultSensor(Sensor.TYPE_PROXIMITY) ?: return false
        val accel = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        if (event.values.size >= 3) {
                            val suggestion = processAccelerometerSample(
                                x = event.values[0],
                                y = event.values[1],
                                z = event.values[2],
                                currentRoute = currentRouteProvider(),
                            )
                            if (suggestion == AudioRouteOption.EARPIECE) {
                                onSwitchToEarpiece()
                            }
                        }
                    }

                    Sensor.TYPE_PROXIMITY -> {
                        val distance = event.values.firstOrNull() ?: return
                        val suggestion = processProximitySample(
                            distanceCm = distance,
                            maxRangeCm = event.sensor.maximumRange,
                            currentRoute = currentRouteProvider(),
                        )
                        if (suggestion == AudioRouteOption.EARPIECE) {
                            onSwitchToEarpiece()
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val registeredProx = runCatchingLogged {
            manager.registerListener(listener, proximity, SensorManager.SENSOR_DELAY_UI)
        }.getOrDefault(false)
        if (!registeredProx) return false

        val registeredAccel = runCatchingLogged {
            manager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
        }.getOrDefault(false)
        if (!registeredAccel) {
            runCatchingLogged { manager.unregisterListener(listener) }
            return false
        }

        sensorManager = manager
        sensorListener = listener
        listening = true
        return true
    }

    fun stop() {
        val manager = sensorManager
        val listener = sensorListener
        if (manager != null && listener != null) {
            runCatchingLogged { manager.unregisterListener(listener) }
        }
        sensorManager = null
        sensorListener = null
        listening = false
        reset()
    }

    companion object {
        const val UPRIGHT_Y_MIN = 6.5f
        private const val PROXIMITY_NEAR_MAX_CM = 3.0f

        fun shouldSwitchToEarpiece(
            accelY: Float,
            proximityIsNear: Boolean,
            wasProximityNear: Boolean,
            currentRoute: AudioRouteOption,
        ): Boolean {
            return currentRoute == AudioRouteOption.SPEAKER &&
                !wasProximityNear &&
                proximityIsNear &&
                accelY > UPRIGHT_Y_MIN
        }
    }
}
