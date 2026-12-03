package com.myphone.dialer.telecom

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Vibrator
import android.provider.CalendarContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.CallbackReminderStatus
import com.myphone.dialer.ui.components.CallbackPresetCalculator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import org.robolectric.util.ReflectionHelpers
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeskAutoSpeakerAndReminderTest {

    @Test
    fun `Feature 3 CallbackPresetCalculator computes Tonight 8 PM and builds Calendar insert intent`() {
        val zone = ZoneId.of("UTC")
        val morning = Instant.parse("2026-12-03T10:15:00Z").toEpochMilli()
        val expectedSameDayEvening = Instant.parse("2026-12-03T20:00:00Z").toEpochMilli()
        assertEquals(expectedSameDayEvening, CallbackPresetCalculator.computeTonightMillis(morning, zone))

        val lateNight = Instant.parse("2026-12-03T21:00:00Z").toEpochMilli()
        val expectedNextDayEvening = Instant.parse("2026-12-04T20:00:00Z").toEpochMilli()
        assertEquals(expectedNextDayEvening, CallbackPresetCalculator.computeTonightMillis(lateNight, zone))

        val calendarIntent = CallbackPresetCalculator.buildCalendarInsertIntent(
            phoneNumber = "+919876543210",
            displayName = "Aarav",
            noteText = "Invoice #402",
            remindAtMillis = expectedSameDayEvening,
        )
        assertEquals(Intent.ACTION_INSERT, calendarIntent.action)
        assertEquals(CalendarContract.Events.CONTENT_URI, calendarIntent.data)
        assertEquals("Call back Aarav", calendarIntent.getStringExtra(CalendarContract.Events.TITLE))
        assertTrue(calendarIntent.getStringExtra(CalendarContract.Events.DESCRIPTION)!!.contains("Invoice #402"))
        assertEquals(expectedSameDayEvening, calendarIntent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1L))
        assertEquals(
            expectedSameDayEvening + 15L * 60_000L,
            calendarIntent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, -1L),
        )
    }

    @Test
    fun `Feature 3 CallbackReminderScheduler schedules via AlarmManager fallback safely and cancels cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val triggerAt = System.currentTimeMillis() + 600_000L
        val reminder = CallbackReminder(
            id = 42L,
            phoneKey = "+919876543210",
            phoneNumber = "+919876543210",
            displayName = "Priya",
            noteText = "Discuss contract",
            remindAtMillis = triggerAt,
            createdAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis(),
        )

        assertTrue(CallbackReminderScheduler.schedule(context, reminder))
        val scheduled = shadowOf(alarmManager).scheduledAlarms
        assertTrue(scheduled.isNotEmpty())
        val lastAlarm = scheduled.last()
        assertEquals(triggerAt, lastAlarm.triggerAtMs)
        val savedIntent = shadowOf(lastAlarm.operation).savedIntent
        assertEquals(CallbackReminderReceiver.ACTION_TRIGGER_REMINDER, savedIntent.action)
        assertEquals(42L, savedIntent.getLongExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, -1L))

        CallbackReminderScheduler.cancel(context, 42L)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    @Test
    fun `Feature 3 CallNotificationManager builds reminder channel and notification with Call Now and Snooze 15m`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nm = context.getSystemService(NotificationManager::class.java)
        CallNotificationManager.ensureChannels(context)

        val channel = nm.getNotificationChannel(CallNotificationManager.CHANNEL_REMINDERS)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)

        val reminder = CallbackReminder(
            id = 7L,
            phoneKey = "+919876543210",
            phoneNumber = "+919876543210",
            displayName = "Rohan",
            noteText = "Send GST bill",
            remindAtMillis = System.currentTimeMillis() + 900_000L,
            createdAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis(),
        )
        val notification = CallNotificationManager.buildCallbackReminderNotification(context, reminder)
        assertEquals(CallNotificationManager.CHANNEL_REMINDERS, notification.channelId)
        assertEquals("Call back Rohan", notification.extras.getString("android.title"))
        assertEquals("Send GST bill", notification.extras.getString("android.text"))

        val actionTitles = notification.actions.map { it.title.toString() }
        assertEquals(listOf("Call Now", "Snooze 15m"), actionTitles)
    }

    @Test
    fun `Feature 3 CallbackReminderReceiver handles trigger, snooze 15m, call now, and dismiss actions`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val nm = app.getSystemService(NotificationManager::class.java)
        val alarmManager = app.getSystemService(AlarmManager::class.java)
        val telecomManager = app.getSystemService(TelecomManager::class.java)
        val repo = app.container.callbackRemindersRepository
        val receiver = CallbackReminderReceiver()

        val initialTarget = System.currentTimeMillis() + 60_000L
        val r1 = repo.scheduleReminder("+919876543210", "Rohan", "Callback note", initialTarget, "IN")!!
        val r2 = repo.scheduleReminder("+14155550101", "Alice", "Second note", initialTarget + 60_000L, "US")!!
        try {
            // 1. Trigger shows notification
            receiver.onReceive(
                app,
                Intent(app, CallbackReminderReceiver::class.java).apply {
                    action = CallbackReminderReceiver.ACTION_TRIGGER_REMINDER
                    putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, r1.id)
                },
            )
            assertTrue(shadowOf(nm).allNotifications.isNotEmpty())

            // 2. Snooze 15m cancels notification, pushes remindAtMillis forward, and reschedules alarm
            receiver.onReceive(
                app,
                Intent(app, CallbackReminderReceiver::class.java).apply {
                    action = CallbackReminderReceiver.ACTION_SNOOZE_15M
                    putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, r1.id)
                },
            )
            val snoozed = repo.getReminderById(r1.id)!!
            assertTrue(snoozed.remindAtMillis >= initialTarget + 14 * 60_000L)
            assertEquals(CallbackReminderStatus.PENDING, snoozed.status)
            assertTrue(shadowOf(alarmManager).scheduledAlarms.isNotEmpty())

            // 3. Call Now marks completed and places call
            shadowOf(app as Application).grantPermissions(Manifest.permission.CALL_PHONE)
            val beforeCalls = shadowOf(telecomManager).allOutgoingCalls.size
            receiver.onReceive(
                app,
                Intent(app, CallbackReminderReceiver::class.java).apply {
                    action = CallbackReminderReceiver.ACTION_CALL_NOW
                    putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, r1.id)
                },
            )
            assertEquals(CallbackReminderStatus.COMPLETED, repo.getReminderById(r1.id)?.status)
            assertEquals(beforeCalls + 1, shadowOf(telecomManager).allOutgoingCalls.size)

            // 4. Dismiss marks DISMISSED
            receiver.onReceive(
                app,
                Intent(app, CallbackReminderReceiver::class.java).apply {
                    action = CallbackReminderReceiver.ACTION_DISMISS
                    putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, r2.id)
                },
            )
            assertEquals(CallbackReminderStatus.DISMISSED, repo.getReminderById(r2.id)?.status)
        } finally {
            CallbackReminderScheduler.cancel(app, r1.id)
            CallbackReminderScheduler.cancel(app, r2.id)
            CallNotificationManager.cancelCallbackReminderNotification(app, r1.id)
            CallNotificationManager.cancelCallbackReminderNotification(app, r2.id)
            repo.deleteReminder(r1.id)
            repo.deleteReminder(r2.id)
            app.container.callLogRepository.clearAll()
        }
    }

    @Test
    fun `Feature 5 CallHapticTransitionEvaluator evaluates transitions and runs triggerPulse safely`() {
        assertEquals(
            CallHapticPulse.CONNECTED,
            CallHapticTransitionEvaluator.evaluateTransition(Call.STATE_DIALING, Call.STATE_ACTIVE),
        )
        assertEquals(
            CallHapticPulse.CONNECTED,
            CallHapticTransitionEvaluator.evaluateTransition(Call.STATE_CONNECTING, Call.STATE_ACTIVE),
        )
        assertEquals(
            CallHapticPulse.DISCONNECTED,
            CallHapticTransitionEvaluator.evaluateTransition(Call.STATE_ACTIVE, Call.STATE_DISCONNECTED),
        )
        assertEquals(
            CallHapticPulse.DISCONNECTED,
            CallHapticTransitionEvaluator.evaluateTransition(Call.STATE_HOLDING, Call.STATE_DISCONNECTED),
        )
        assertEquals(
            CallHapticPulse.NONE,
            CallHapticTransitionEvaluator.evaluateTransition(Call.STATE_RINGING, Call.STATE_ACTIVE),
        )
        assertEquals(
            CallHapticPulse.NONE,
            CallHapticTransitionEvaluator.evaluateTransition(Call.STATE_RINGING, Call.STATE_DISCONNECTED),
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val vibrator = context.getSystemService(Vibrator::class.java)
        shadowOf(vibrator).setHasVibrator(true)
        assertFalse(CallHapticTransitionEvaluator.triggerPulse(context, CallHapticPulse.NONE))
        assertTrue(CallHapticTransitionEvaluator.triggerPulse(context, CallHapticPulse.CONNECTED))
        assertTrue(CallHapticTransitionEvaluator.triggerPulse(context, CallHapticPulse.DISCONNECTED))
    }

    @Test
    fun `Feature 5 DeskAutoSpeakerDetector switches to Speaker when flat face-up and back to Earpiece when lifted or near ear`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val accelSensor = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
        val proxSensor = ShadowSensor.newInstance(Sensor.TYPE_PROXIMITY)
        shadowOf(sensorManager).addSensor(accelSensor)
        shadowOf(sensorManager).addSensor(proxSensor)

        val detector = DeskAutoSpeakerDetector(context)
        val routes = mutableListOf<AudioRouteOption>()

        assertTrue(detector.start { routes += it })
        assertTrue(detector.isListening)

        // 1st flat face-up sample -> debounced, nothing emitted yet
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(accelSensor)
                .setValues(floatArrayOf(0.2f, 0.3f, 9.7f))
                .build()
        )
        assertTrue(routes.isEmpty())

        // 2nd consecutive flat face-up sample -> SPEAKER
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(accelSensor)
                .setValues(floatArrayOf(0.1f, 0.1f, 9.6f))
                .build()
        )
        assertEquals(listOf(AudioRouteOption.SPEAKER), routes)

        // Near proximity -> immediate EARPIECE
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(proxSensor)
                .setValues(floatArrayOf(0.0f))
                .build()
        )
        assertEquals(listOf(AudioRouteOption.SPEAKER, AudioRouteOption.EARPIECE), routes)

        // While still near, flat accelerometer samples must NOT activate speaker
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(accelSensor)
                .setValues(floatArrayOf(0f, 0f, 9.8f))
                .build()
        )
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(accelSensor)
                .setValues(floatArrayOf(0f, 0f, 9.8f))
                .build()
        )
        assertEquals(2, routes.size)

        // Move far from proximity, re-enter flat speaker, then lift (z <= 6.5f twice) -> EARPIECE
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(proxSensor)
                .setValues(floatArrayOf(5.0f))
                .build()
        )
        repeat(2) {
            shadowOf(sensorManager).sendSensorEventToListeners(
                SensorEventBuilder.newBuilder()
                    .setSensor(accelSensor)
                    .setValues(floatArrayOf(0f, 0f, 9.5f))
                    .build()
            )
        }
        assertEquals(AudioRouteOption.SPEAKER, routes.last())

        repeat(2) {
            shadowOf(sensorManager).sendSensorEventToListeners(
                SensorEventBuilder.newBuilder()
                    .setSensor(accelSensor)
                    .setValues(floatArrayOf(1.0f, 6.0f, 4.0f))
                    .build()
            )
        }
        assertEquals(AudioRouteOption.EARPIECE, routes.last())

        detector.stop()
        assertFalse(detector.isListening)
    }

    @Test
    fun `Feature 5 PhoneInCallService activates DeskAutoSpeakerDetector only during STATE_ACTIVE without headset and cleans up on call end`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val sensorManager = app.getSystemService(SensorManager::class.java)
        shadowOf(sensorManager).addSensor(ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER))
        shadowOf(sensorManager).addSensor(ShadowSensor.newInstance(Sensor.TYPE_PROXIMITY))

        val uiStateField = CallManager::class.java.getDeclaredField("_uiState").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val mutableCallUiState = uiStateField.get(CallManager) as kotlinx.coroutines.flow.MutableStateFlow<InCallUiState>
        val previousUiState = mutableCallUiState.value

        val controller = Robolectric.buildService(PhoneInCallService::class.java).create()
        val service = controller.get()
        try {
            val detector = ReflectionHelpers.getField<DeskAutoSpeakerDetector>(service, "deskAutoSpeakerDetector")

            // Default (autoSpeakerWhenFlatEnabled = false) -> does NOT listen even on STATE_ACTIVE
            runBlocking {
                withTimeout(5_000L) {
                    app.container.settingsRepository.setAutoSpeakerWhenFlatEnabled(false)
                    app.container.settingsRepository.setVibrateOnCallConnected(true)
                    app.container.settingsRepository.settingsFlow.first {
                        !it.autoSpeakerWhenFlatEnabled && it.vibrateOnCallConnected
                    }
                }
            }

            val dialingCall = ManagedCallUi(
                id = "ergo-1",
                number = "+919876543210",
                displayName = "Aarav",
                state = Call.STATE_DIALING,
                connectTimeMillis = 0L,
                isHoldable = true,
                isConference = false,
                verificationStatus = 0,
            )
            mutableCallUiState.value = InCallUiState(primaryCall = dialingCall)
            service.onCallStateUpdated(dialingCall)
            assertFalse(detector.isListening)

            val activeCall = dialingCall.copy(
                state = Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis(),
            )
            mutableCallUiState.value = InCallUiState(primaryCall = activeCall)
            service.onCallStateUpdated(activeCall)
            assertFalse(detector.isListening)

            // Enable autoSpeakerWhenFlatEnabled -> active call without headset starts detector
            runBlocking {
                withTimeout(5_000L) {
                    app.container.settingsRepository.setAutoSpeakerWhenFlatEnabled(true)
                    app.container.settingsRepository.settingsFlow.first { it.autoSpeakerWhenFlatEnabled }
                }
            }
            @Suppress("DEPRECATION")
            CallManager.onAudioStateChanged(
                CallAudioState(false, CallAudioState.ROUTE_EARPIECE, CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER)
            )
            service.onCallStateUpdated(activeCall)
            assertTrue("Detector must listen during active earpiece call when enabled", detector.isListening)

            // Switching to Bluetooth pauses/stops desk auto-speaker
            @Suppress("DEPRECATION")
            CallManager.onAudioStateChanged(
                CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH, CallAudioState.ROUTE_BLUETOOTH or CallAudioState.ROUTE_EARPIECE)
            )
            service.updateProximityWakeLock()
            assertFalse("Detector must stop when Bluetooth route is active", detector.isListening)

            // Returning to earpiece re-arms; onAllCallsEnded immediately unregisters
            @Suppress("DEPRECATION")
            CallManager.onAudioStateChanged(
                CallAudioState(false, CallAudioState.ROUTE_EARPIECE, CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER)
            )
            service.updateProximityWakeLock()
            assertTrue(detector.isListening)

            service.onAllCallsEnded()
            assertFalse("Detector must unregister immediately when call ends", detector.isListening)
        } finally {
            mutableCallUiState.value = previousUiState
            runBlocking {
                withTimeout(5_000L) {
                    app.container.settingsRepository.setAutoSpeakerWhenFlatEnabled(false)
                    app.container.settingsRepository.setVibrateOnCallConnected(true)
                    app.container.settingsRepository.settingsFlow.first {
                        !it.autoSpeakerWhenFlatEnabled && it.vibrateOnCallConnected
                    }
                }
            }
            CallManager.detachService(service)
            controller.destroy()
        }
    }
}
