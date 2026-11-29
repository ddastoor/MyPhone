package com.myphone.dialer.telecom

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.telecom.Call
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.CallerIdAnnouncerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FlipToSilenceAndCallerIdAnnouncerTest {

    @Test
    fun `FlipToSilenceDetector state machine requires face-up to flat face-down transition and fires once`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val detector = FlipToSilenceDetector(context)

        // Already lying flat face-down in pocket/desk must NOT silence immediately
        assertFalse(detector.processAccelerometerSample(0f, 0f, -9.6f))
        assertFalse(detector.processAccelerometerSample(0.2f, 0.1f, -9.7f))

        // Transition: face-up -> jitter -> 2 consecutive flat face-down samples
        assertFalse(detector.processAccelerometerSample(0f, 0f, 9.8f))
        assertFalse(detector.processAccelerometerSample(0.1f, 0.2f, -9.2f)) // 1st sample
        assertFalse(detector.processAccelerometerSample(6.0f, 0.2f, -5.0f)) // jitter resets count
        assertFalse(detector.processAccelerometerSample(0.3f, 0.4f, -9.3f)) // 1st sample again
        assertTrue(detector.processAccelerometerSample(0.2f, 0.1f, -9.5f))  // 2nd sample -> fires!

        // Subsequent samples in same call must NOT re-fire
        assertFalse(detector.processAccelerometerSample(0f, 0f, -9.8f))

        // Reset re-arms for next ringing call
        detector.reset()
        assertFalse(detector.processAccelerometerSample(0f, 0f, 9.8f))
        assertFalse(detector.processAccelerometerSample(0f, 0f, -9.5f))
        assertTrue(detector.processAccelerometerSample(0f, 0f, -9.6f))
    }

    @Test
    fun `FlipToSilenceDetector registers accelerometer listener, fires callback on flip, and unregisters immediately`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val accelSensor = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
        shadowOf(sensorManager).addSensor(accelSensor)

        val detector = FlipToSilenceDetector(context)
        var silencedCount = 0
        assertTrue(detector.start { silencedCount++ })
        assertTrue(detector.isListening)

        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(accelSensor)
                .setValues(floatArrayOf(0f, 0f, 9.8f))
                .build()
        )
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(accelSensor)
                .setValues(floatArrayOf(0.1f, 0.1f, -9.5f))
                .build()
        )
        assertEquals(0, silencedCount)
        assertTrue(detector.isListening)

        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(accelSensor)
                .setValues(floatArrayOf(0.1f, 0.1f, -9.6f))
                .build()
        )
        assertEquals(1, silencedCount)
        assertFalse("Detector must unregister immediately after firing", detector.isListening)

        // Manual start + stop unregisters cleanly
        assertTrue(detector.start { silencedCount++ })
        assertTrue(detector.isListening)
        detector.stop()
        assertFalse(detector.isListening)
    }

    @Test
    fun `CallerIdAnnouncer honors modes, audio routes, ringer modes, and builds expected text`() {
        assertEquals("Incoming call from Priya", CallerIdAnnouncer.buildAnnouncementText("Priya", "+919876543210"))
        assertEquals("Incoming call from +919876543210", CallerIdAnnouncer.buildAnnouncementText(null, "+919876543210"))
        assertEquals("Incoming call from unknown caller", CallerIdAnnouncer.buildAnnouncementText("", ""))

        // NEVER never announces
        assertFalse(
            CallerIdAnnouncer.shouldAnnounce(
                CallerIdAnnouncerMode.NEVER,
                AudioManager.RINGER_MODE_NORMAL,
                AudioRouteOption.BLUETOOTH,
                hasHeadsetConnected = true,
            )
        )

        // SILENT and VIBRATE suppress even ALWAYS
        assertFalse(
            CallerIdAnnouncer.shouldAnnounce(
                CallerIdAnnouncerMode.ALWAYS,
                AudioManager.RINGER_MODE_SILENT,
                AudioRouteOption.SPEAKER,
                hasHeadsetConnected = true,
            )
        )
        assertFalse(
            CallerIdAnnouncer.shouldAnnounce(
                CallerIdAnnouncerMode.ALWAYS,
                AudioManager.RINGER_MODE_VIBRATE,
                AudioRouteOption.BLUETOOTH,
                hasHeadsetConnected = true,
            )
        )

        // HEADSET_ONLY requires bluetooth/wired route or connected headset
        assertFalse(
            CallerIdAnnouncer.shouldAnnounce(
                CallerIdAnnouncerMode.HEADSET_ONLY,
                AudioManager.RINGER_MODE_NORMAL,
                AudioRouteOption.EARPIECE,
                hasHeadsetConnected = false,
            )
        )
        assertTrue(
            CallerIdAnnouncer.shouldAnnounce(
                CallerIdAnnouncerMode.HEADSET_ONLY,
                AudioManager.RINGER_MODE_NORMAL,
                AudioRouteOption.BLUETOOTH,
                hasHeadsetConnected = false,
            )
        )
        assertTrue(
            CallerIdAnnouncer.shouldAnnounce(
                CallerIdAnnouncerMode.HEADSET_ONLY,
                AudioManager.RINGER_MODE_NORMAL,
                AudioRouteOption.EARPIECE,
                hasHeadsetConnected = true,
            )
        )

        // ALWAYS speaks in normal ringer mode regardless of headset
        assertTrue(
            CallerIdAnnouncer.shouldAnnounce(
                CallerIdAnnouncerMode.ALWAYS,
                AudioManager.RINGER_MODE_NORMAL,
                AudioRouteOption.EARPIECE,
                hasHeadsetConnected = false,
            )
        )
    }

    @Test
    fun `CallerIdAnnouncer speaks via TtsBackend once per call, shuts down cleanly, and handles Robolectric TTS safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(AudioManager::class.java)
        val spoken = mutableListOf<String>()
        var stopCount = 0
        var shutdownCount = 0
        var triggerReady: (() -> Unit)? = null

        val announcer = CallerIdAnnouncer(context) { _, onReady ->
            triggerReady = onReady
            object : TtsBackend {
                override fun speak(text: String) {
                    spoken += text
                }

                override fun stop() {
                    stopCount++
                }

                override fun shutdown() {
                    shutdownCount++
                }
            }
        }

        // Silent ringer suppresses announcement
        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
        announcer.announceIfEligible("c1", "Priya", "+919876543210", CallerIdAnnouncerMode.ALWAYS, AudioRouteOption.EARPIECE)
        assertTrue(spoken.isEmpty())

        // Normal mode + HEADSET_ONLY with connected Bluetooth output device
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        val btDevice = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BLUETOOTH_SCO).build()
        shadowOf(audioManager).setOutputDevices(listOf(btDevice))

        announcer.announceIfEligible("c1", "Priya", "+919876543210", CallerIdAnnouncerMode.HEADSET_ONLY, AudioRouteOption.EARPIECE)
        assertTrue("Queued until TTS ready", spoken.isEmpty())
        triggerReady?.invoke()
        assertEquals(listOf("Incoming call from Priya"), spoken)

        // Duplicate callId does not repeat
        announcer.announceIfEligible("c1", "Priya", "+919876543210", CallerIdAnnouncerMode.HEADSET_ONLY, AudioRouteOption.EARPIECE)
        assertEquals(1, spoken.size)

        // New callId announces immediately once backend is ready
        announcer.announceIfEligible("c2", null, "+919876500000", CallerIdAnnouncerMode.ALWAYS, AudioRouteOption.EARPIECE)
        assertEquals(listOf("Incoming call from Priya", "Incoming call from +919876500000"), spoken)

        announcer.stopAndShutdown()
        assertEquals(1, stopCount)
        assertEquals(1, shutdownCount)

        // Default AndroidTtsBackend in Robolectric never throws
        val defaultAnnouncer = CallerIdAnnouncer(context)
        defaultAnnouncer.announceIfEligible("c3", "Mom", "+14155550101", CallerIdAnnouncerMode.ALWAYS, AudioRouteOption.EARPIECE)
        defaultAnnouncer.stopAndShutdown()
    }

    @Test
    fun `PhoneInCallService manages ringing helpers cleanly across ringing, active, silence, and end`() {
        val controller = Robolectric.buildService(PhoneInCallService::class.java).create()
        val service = controller.get()
        try {
            val ringing = ManagedCallUi(
                id = "ring-helper-1",
                number = "+919876543210",
                displayName = "Priya",
                state = Call.STATE_RINGING,
                connectTimeMillis = 0L,
                isHoldable = false,
                isConference = false,
                verificationStatus = 0,
            )
            service.onCallStateUpdated(ringing)
            service.onSilenceRinger()
            service.onCallStateUpdated(ringing.copy(state = Call.STATE_ACTIVE, connectTimeMillis = System.currentTimeMillis()))
            service.onAllCallsEnded()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `VoicemailAudioPlayer falls back safely when URI is null or unplayable and toggles speaker route`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(AudioManager::class.java)
        val player = VoicemailAudioPlayer(context)

        var fallbackCount = 0
        player.play(
            contentUriString = null,
            useSpeaker = true,
            onProgress = {},
            onCompleted = {},
            onFallbackToSimulated = { fallbackCount++ },
        )
        assertEquals(1, fallbackCount)

        player.play(
            contentUriString = "content://com.myphone.invalid/voicemail/999",
            useSpeaker = false,
            onProgress = {},
            onCompleted = {},
            onFallbackToSimulated = { fallbackCount++ },
        )
        assertEquals(2, fallbackCount)

        player.setSpeakerEnabled(true)
        @Suppress("DEPRECATION")
        assertTrue(audioManager.isSpeakerphoneOn)
        assertEquals(AudioManager.MODE_NORMAL, audioManager.mode)

        player.setSpeakerEnabled(false)
        @Suppress("DEPRECATION")
        assertFalse(audioManager.isSpeakerphoneOn)
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, audioManager.mode)

        player.release()
        assertEquals(AudioManager.MODE_NORMAL, audioManager.mode)
    }
}
