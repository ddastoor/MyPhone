package com.myphone.dialer.telecom

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import com.myphone.dialer.system.runCatchingLogged

/**
 * Detects a deliberate face-up/tilted -> flat face-down flip using [Sensor.TYPE_ACCELEROMETER]
 * during an incoming ringing call (zero extra permissions required).
 */
class FlipToSilenceDetector(private val context: Context) {

    private var sensorManager: SensorManager? = null
    private var sensorListener: SensorEventListener? = null

    @Volatile
    private var listening: Boolean = false

    private var sawFaceUpOrTilted: Boolean = false
    private var consecutiveFaceDownSamples: Int = 0
    private var triggered: Boolean = false

    val isListening: Boolean
        get() = listening

    fun reset() {
        sawFaceUpOrTilted = false
        consecutiveFaceDownSamples = 0
        triggered = false
    }

    fun processAccelerometerSample(x: Float, y: Float, z: Float): Boolean {
        if (triggered) return false

        if (!sawFaceUpOrTilted) {
            if (z > FACE_UP_OR_TILTED_Z_MIN) {
                sawFaceUpOrTilted = true
            }
            return false
        }

        val isFaceDown = z < FACE_DOWN_Z_MAX &&
            abs(x) < FACE_DOWN_XY_MAX &&
            abs(y) < FACE_DOWN_XY_MAX

        if (isFaceDown) {
            consecutiveFaceDownSamples++
            if (consecutiveFaceDownSamples >= REQUIRED_CONSECUTIVE_SAMPLES) {
                triggered = true
                return true
            }
        } else {
            consecutiveFaceDownSamples = 0
        }
        return false
    }

    fun start(onFlipDetected: () -> Unit): Boolean {
        if (listening) return true
        reset()

        val manager = context.getSystemService(SensorManager::class.java) ?: return false
        val accel = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type != Sensor.TYPE_ACCELEROMETER || event.values.size < 3) return
                val fired = processAccelerometerSample(
                    x = event.values[0],
                    y = event.values[1],
                    z = event.values[2],
                )
                if (fired) {
                    stop()
                    onFlipDetected()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val registered = runCatchingLogged {
            manager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
        }.getOrDefault(false)

        if (registered) {
            sensorManager = manager
            sensorListener = listener
            listening = true
        }
        return registered
    }

    fun stop() {
        val listener = sensorListener
        val manager = sensorManager
        sensorListener = null
        sensorManager = null
        listening = false
        if (listener != null && manager != null) {
            runCatchingLogged { manager.unregisterListener(listener) }
        }
    }

    companion object {
        private const val FACE_UP_OR_TILTED_Z_MIN = -4.0f
        private const val FACE_DOWN_Z_MAX = -7.5f
        private const val FACE_DOWN_XY_MAX = 4.5f
        private const val REQUIRED_CONSECUTIVE_SAMPLES = 2
    }
}
