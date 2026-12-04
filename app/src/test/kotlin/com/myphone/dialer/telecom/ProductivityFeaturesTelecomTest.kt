package com.myphone.dialer.telecom

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.telecom.Call
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.HeadsetAutoAnswerMode
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.telecom.SimRoutingRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import org.robolectric.util.ReflectionHelpers
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProductivityFeaturesTelecomTest {

    private class FakeTimerHandle(val delayMs: Long, val task: () -> Unit) : AutoAnswerTimerHandle {
        var cancelled = false
        override fun cancel() {
            cancelled = true
        }
    }

    @Test
    fun `Feature 3 HeadsetAutoAnswerController enforces modes, headset routes, spam safety, delay, and cancellation`() {
        // Eligibility matrix
        assertFalse(
            HeadsetAutoAnswerController.isEligible(
                mode = HeadsetAutoAnswerMode.OFF,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.BLUETOOTH,
                isSpam = false,
                isSavedContact = true,
                isFavoriteOrVip = true,
            ),
        )
        assertFalse(
            HeadsetAutoAnswerController.isEligible(
                mode = HeadsetAutoAnswerMode.ALL_NON_SPAM,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.EARPIECE,
                isSpam = false,
                isSavedContact = true,
                isFavoriteOrVip = true,
            ),
        )
        assertFalse(
            HeadsetAutoAnswerController.isEligible(
                mode = HeadsetAutoAnswerMode.ALL_NON_SPAM,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.SPEAKER,
                isSpam = false,
                isSavedContact = true,
                isFavoriteOrVip = true,
            ),
        )
        assertFalse(
            HeadsetAutoAnswerController.isEligible(
                mode = HeadsetAutoAnswerMode.ALL_NON_SPAM,
                isIncomingRinging = false,
                audioRoute = AudioRouteOption.BLUETOOTH,
                isSpam = false,
                isSavedContact = true,
                isFavoriteOrVip = true,
            ),
        )
        // Spam NEVER auto-answered even in ALL_NON_SPAM or FAVORITES_AND_VIP
        HeadsetAutoAnswerMode.entries.forEach { mode ->
            assertFalse(
                HeadsetAutoAnswerController.isEligible(
                    mode = mode,
                    isIncomingRinging = true,
                    audioRoute = AudioRouteOption.BLUETOOTH,
                    isSpam = true,
                    isSavedContact = true,
                    isFavoriteOrVip = true,
                ),
            )
        }

        // Mode-specific checks
        assertTrue(
            HeadsetAutoAnswerController.isEligible(
                mode = HeadsetAutoAnswerMode.FAVORITES_AND_VIP,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.WIRED_HEADSET,
                isSpam = false,
                isSavedContact = true,
                isFavoriteOrVip = true,
            ),
        )
        assertFalse(
            HeadsetAutoAnswerController.isEligible(
                mode = HeadsetAutoAnswerMode.FAVORITES_AND_VIP,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.WIRED_HEADSET,
                isSpam = false,
                isSavedContact = true,
                isFavoriteOrVip = false,
            ),
        )
        assertTrue(
            HeadsetAutoAnswerController.isEligible(
                mode = HeadsetAutoAnswerMode.CONTACTS_ONLY,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.BLUETOOTH,
                isSpam = false,
                isSavedContact = true,
                isFavoriteOrVip = false,
            ),
        )
        assertFalse(
            HeadsetAutoAnswerController.isEligible(
                mode = HeadsetAutoAnswerMode.CONTACTS_ONLY,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.BLUETOOTH,
                isSpam = false,
                isSavedContact = false,
                isFavoriteOrVip = false,
            ),
        )
        assertTrue(
            HeadsetAutoAnswerController.isEligible(
                mode = HeadsetAutoAnswerMode.ALL_NON_SPAM,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.BLUETOOTH,
                isSpam = false,
                isSavedContact = false,
                isFavoriteOrVip = false,
            ),
        )

        // Delay & cancellation lifecycle
        val answered = mutableListOf<String>()
        val scheduled = mutableListOf<FakeTimerHandle>()
        val controller = HeadsetAutoAnswerController(
            onAutoAnswer = { answered += it },
            scheduleDelayed = { delayMs, task ->
                FakeTimerHandle(delayMs, task).also { scheduled += it }
            },
        )

        assertTrue(
            controller.evaluateAndSchedule(
                callId = "call-1",
                mode = HeadsetAutoAnswerMode.CONTACTS_ONLY,
                delaySeconds = 5,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.BLUETOOTH,
                isSpam = false,
                isSavedContact = true,
                isFavoriteOrVip = false,
            ),
        )
        assertTrue(controller.isPending)
        assertEquals(5000L, scheduled.last().delayMs)
        assertTrue(answered.isEmpty())

        // Disconnect headset before timer fires -> cancels immediately
        assertFalse(
            controller.evaluateAndSchedule(
                callId = "call-1",
                mode = HeadsetAutoAnswerMode.CONTACTS_ONLY,
                delaySeconds = 5,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.EARPIECE,
                isSpam = false,
                isSavedContact = true,
                isFavoriteOrVip = false,
            ),
        )
        assertFalse(controller.isPending)
        assertTrue(scheduled.last().cancelled)
        scheduled.last().task.invoke() // stale runnable must NOT answer
        assertTrue(answered.isEmpty())

        // Re-schedule with delay 3s and execute timer -> answers call-2
        assertTrue(
            controller.evaluateAndSchedule(
                callId = "call-2",
                mode = HeadsetAutoAnswerMode.ALL_NON_SPAM,
                delaySeconds = 3,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.WIRED_HEADSET,
                isSpam = false,
                isSavedContact = false,
                isFavoriteOrVip = false,
            ),
        )
        assertEquals(3000L, scheduled.last().delayMs)
        scheduled.last().task.invoke()
        assertEquals(listOf("call-2"), answered)
        assertFalse(controller.isPending)

        // PhoneInCallService.onSilenceRinger cancels pending HeadsetAutoAnswerController
        val serviceController = Robolectric.buildService(PhoneInCallService::class.java).create()
        val service = serviceController.get()
        try {
            val svcAutoAnswer = ReflectionHelpers.getField<HeadsetAutoAnswerController>(
                service,
                "headsetAutoAnswerController",
            )
            svcAutoAnswer.evaluateAndSchedule(
                callId = "call-ring",
                mode = HeadsetAutoAnswerMode.ALL_NON_SPAM,
                delaySeconds = 10,
                isIncomingRinging = true,
                audioRoute = AudioRouteOption.BLUETOOTH,
                isSpam = false,
                isSavedContact = false,
                isFavoriteOrVip = false,
            )
            assertTrue(svcAutoAnswer.isPending)
            service.onSilenceRinger()
            assertFalse(svcAutoAnswer.isPending)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun `Feature 3 RaiseToEarDetector switches SPEAKER to EARPIECE only when upright and proximity becomes near, and cleans up on stop`() {
        assertFalse(
            RaiseToEarDetector.shouldSwitchToEarpiece(
                accelY = 2.0f,
                proximityIsNear = true,
                wasProximityNear = false,
                currentRoute = AudioRouteOption.SPEAKER,
            ),
        )
        assertFalse(
            RaiseToEarDetector.shouldSwitchToEarpiece(
                accelY = 8.0f,
                proximityIsNear = true,
                wasProximityNear = true,
                currentRoute = AudioRouteOption.SPEAKER,
            ),
        )
        assertFalse(
            RaiseToEarDetector.shouldSwitchToEarpiece(
                accelY = 8.0f,
                proximityIsNear = true,
                wasProximityNear = false,
                currentRoute = AudioRouteOption.EARPIECE,
            ),
        )
        assertTrue(
            RaiseToEarDetector.shouldSwitchToEarpiece(
                accelY = 8.0f,
                proximityIsNear = true,
                wasProximityNear = false,
                currentRoute = AudioRouteOption.SPEAKER,
            ),
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val accelSensor = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
        val proxSensor = ShadowSensor.newInstance(Sensor.TYPE_PROXIMITY)
        shadowOf(sensorManager).addSensor(accelSensor)
        shadowOf(sensorManager).addSensor(proxSensor)

        var currentRoute = AudioRouteOption.SPEAKER
        var switchCount = 0
        val detector = RaiseToEarDetector(context)
        assertTrue(
            detector.start(
                currentRouteProvider = { currentRoute },
                onSwitchToEarpiece = {
                    switchCount++
                    currentRoute = AudioRouteOption.EARPIECE
                },
            ),
        )
        assertTrue(detector.isListening)

        // Flat (y = 1.0f) + near proximity -> NO switch
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(accelSensor)
                .setValues(floatArrayOf(0.0f, 1.0f, 9.7f))
                .build(),
        )
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(proxSensor)
                .setValues(floatArrayOf(0.0f))
                .build(),
        )
        assertEquals(0, switchCount)

        // Move far first, lift upright (y = 8.4f), then bring near -> switches SPEAKER -> EARPIECE
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(proxSensor)
                .setValues(floatArrayOf(5.0f))
                .build(),
        )
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(accelSensor)
                .setValues(floatArrayOf(0.5f, 8.4f, 4.0f))
                .build(),
        )
        shadowOf(sensorManager).sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(proxSensor)
                .setValues(floatArrayOf(0.0f))
                .build(),
        )
        assertEquals(1, switchCount)
        assertEquals(AudioRouteOption.EARPIECE, currentRoute)

        detector.stop()
        assertFalse(detector.isListening)

        // PhoneInCallService stops raiseToEarDetector on onAllCallsEnded & onDestroy
        val serviceController = Robolectric.buildService(PhoneInCallService::class.java).create()
        val service = serviceController.get()
        try {
            val svcDetector = ReflectionHelpers.getField<RaiseToEarDetector>(service, "raiseToEarDetector")
            svcDetector.start(onSwitchToEarpiece = {})
            assertTrue(svcDetector.isListening)
            service.onAllCallsEnded()
            assertFalse(svcDetector.isListening)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun `Features 4 and 9 FocusShieldReplyHelper and PhoneCallScreeningService reply ONLY for saved non-VIP non-spam callers`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val nm = app.getSystemService(NotificationManager::class.java)

        assertFalse(FocusShieldReplyHelper.isEligibleForReply(false, true, true, false, false))
        assertFalse(FocusShieldReplyHelper.isEligibleForReply(true, false, true, false, false))
        assertFalse(FocusShieldReplyHelper.isEligibleForReply(true, true, false, false, false))
        assertFalse(FocusShieldReplyHelper.isEligibleForReply(true, true, true, true, false))
        assertFalse(FocusShieldReplyHelper.isEligibleForReply(true, true, true, false, true))
        assertTrue(FocusShieldReplyHelper.isEligibleForReply(true, true, true, false, false))

        // Unknown caller -> null (never auto-replies to unknown/spam)
        assertNull(
            FocusShieldReplyHelper.handleShieldedSavedContactCall(
                context = app,
                rawNumber = "+14155550199",
                displayName = null,
                replyMessage = "In Focus Mode",
                strictFocusShieldActive = true,
                autoReplyEnabled = true,
                isSavedContact = false,
                isSpam = false,
                isVipContact = false,
            ),
        )

        // Direct hook path
        val sentPairs = mutableListOf<Pair<String, String>>()
        val hooked = FocusShieldReplyHelper.handleShieldedSavedContactCall(
            context = app,
            rawNumber = "+14155550101",
            displayName = "Mom",
            replyMessage = "In Focus Mode right now",
            strictFocusShieldActive = true,
            autoReplyEnabled = true,
            isSavedContact = true,
            isSpam = false,
            isVipContact = false,
            directSendHook = { num, msg ->
                sentPairs += num to msg
                true
            },
        )
        assertNotNull(hooked)
        assertTrue(hooked!!.triggered)
        assertTrue(hooked.sentDirectly)
        assertFalse(hooked.postedNotification)
        assertEquals(listOf("+14155550101" to "In Focus Mode right now"), sentPairs)

        // PhoneCallScreeningService end-to-end under Strict Focus Shield
        val savedNumber = "+14155550211"
        val vipNumber = "+14155550222"
        val unknownNumber = "+14155550233"

        val serviceController = Robolectric.buildService(PhoneCallScreeningService::class.java).create()
        val service = serviceController.get()
        try {
            runBlocking {
                app.container.settingsRepository.setStrictFocusShield(true, durationMillis = 3_600_000L)
                app.container.settingsRepository.setFocusShieldAutoReplyEnabled(true)
                app.container.settingsRepository.setFocusShieldAutoReplyMessage("Focus mode: text me.")
            }
            app.container.contactsRepository.saveContact("Regular Saved", savedNumber)
            app.container.contactsRepository.saveContact("VIP Contact", vipNumber)
            app.container.contactTagsRepository.addTag(vipNumber, "VIP", "US")

            nm.cancelAll()

            // 1. Saved non-VIP -> Allowed, silenced, notification posted
            val (savedDecision, savedResponse) = service.screenCallValues(
                rawHandle = savedNumber,
                isIncoming = true,
                presentation = TelecomManager.PRESENTATION_ALLOWED,
                verificationStatus = android.telecom.Connection.VERIFICATION_STATUS_NOT_VERIFIED,
            )
            assertEquals(BlockDecision.Allowed, savedDecision)
            assertFalse(savedResponse.disallowCall)
            assertTrue(savedResponse.silenceCall)
            val postedNotifs = shadowOf(nm).allNotifications
            assertTrue(postedNotifs.any { it.actions?.any { a -> a.title == "Send SMS Reply" } == true })

            nm.cancelAll()

            // 2. Saved VIP -> Allowed, NOT silenced (first-ring breakthrough!), NO Focus reply notification
            val (vipDecision, vipResponse) = service.screenCallValues(
                rawHandle = vipNumber,
                isIncoming = true,
                presentation = TelecomManager.PRESENTATION_ALLOWED,
                verificationStatus = android.telecom.Connection.VERIFICATION_STATUS_NOT_VERIFIED,
            )
            assertEquals(BlockDecision.Allowed, vipDecision)
            assertFalse(vipResponse.disallowCall)
            assertFalse(vipResponse.silenceCall)
            assertTrue(shadowOf(nm).allNotifications.isEmpty())

            // 3. Unknown caller -> Blocked, NO Focus reply notification
            val (unknownDecision, unknownResponse) = service.screenCallValues(
                rawHandle = unknownNumber,
                isIncoming = true,
                presentation = TelecomManager.PRESENTATION_ALLOWED,
                verificationStatus = android.telecom.Connection.VERIFICATION_STATUS_NOT_VERIFIED,
            )
            assertTrue(unknownDecision is BlockDecision.Blocked)
            assertTrue(unknownResponse.disallowCall)
            assertTrue(shadowOf(nm).allNotifications.isEmpty())
        } finally {
            nm.cancelAll()
            app.container.contactTagsRepository.removeTag(vipNumber, "VIP", "US")
            app.container.contactsRepository.getLocalContactsSnapshot(includeExpired = true)
                .filter { it.primaryNumber == savedNumber || it.primaryNumber == vipNumber }
                .forEach { app.container.contactsRepository.deleteContact(it) }
            runBlocking {
                app.container.settingsRepository.setStrictFocusShield(false)
                app.container.settingsRepository.setFocusShieldAutoReplyEnabled(false)
            }
        }
    }

    @Test
    fun `Feature 7 DialerCallController applies SimRoutingEvaluator rules and respects explicit PreferredSim override`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val telecomManager = app.getSystemService(TelecomManager::class.java)
        val sim1Handle = PhoneAccountHandle(ComponentName(app, PhoneInCallService::class.java), "route-sim-1")
        val sim2Handle = PhoneAccountHandle(ComponentName(app, PhoneInCallService::class.java), "route-sim-2")
        val targetNumber = "+919876501234"

        try {
            telecomManager.registerPhoneAccount(
                PhoneAccount.builder(sim1Handle, "SIM 1 - Personal")
                    .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                    .build(),
            )
            telecomManager.registerPhoneAccount(
                PhoneAccount.builder(sim2Handle, "SIM 2 - Work")
                    .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                    .build(),
            )
            shadowOf(telecomManager).enablePhoneAccount(sim1Handle, true)
            shadowOf(telecomManager).enablePhoneAccount(sim2Handle, true)
            shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)

            app.container.contactTagsRepository.addTag(targetNumber, "Work", "IN")
            runBlocking {
                app.container.settingsRepository.setSimRoutingRules(
                    listOf(
                        SimRoutingRule(
                            id = "work-sim-2",
                            label = "Work tag -> SIM 2",
                            contactTag = "Work",
                            simSlotIndex = 1,
                            accountId = sim2Handle.id,
                            enabled = true,
                        ),
                    ),
                )
            }

            // No explicit preferred SIM -> SimRoutingEvaluator selects SIM 2
            DialerCallController.placeCall(app, targetNumber)
            val firstCall = shadowOf(telecomManager).allOutgoingCalls.last()
            @Suppress("DEPRECATION")
            val firstHandle = firstCall.extras.getParcelable<PhoneAccountHandle>(
                TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE,
            )
            assertEquals(sim2Handle, firstHandle)

            // Explicit per-contact PreferredSim -> overrides smart rule and selects SIM 1
            val sim1Opt = app.container.preferredSimRepository.getAvailableSimOptions(app)
                .first { it.accountId == sim1Handle.id }
            assertTrue(app.container.preferredSimRepository.setPreferredSim(targetNumber, sim1Opt))

            DialerCallController.placeCall(app, targetNumber)
            val secondCall = shadowOf(telecomManager).allOutgoingCalls.last()
            @Suppress("DEPRECATION")
            val secondHandle = secondCall.extras.getParcelable<PhoneAccountHandle>(
                TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE,
            )
            assertEquals(sim1Handle, secondHandle)
        } finally {
            app.container.preferredSimRepository.clearPreferredSimForNumbers(listOf(targetNumber))
            app.container.contactTagsRepository.removeTag(targetNumber, "Work", "IN")
            app.container.callLogRepository.clearAll()
            runBlocking { app.container.settingsRepository.setSimRoutingRules(emptyList()) }
            telecomManager.unregisterPhoneAccount(sim1Handle)
            telecomManager.unregisterPhoneAccount(sim2Handle)
        }
    }

    @Test
    fun `Feature 8 VoiceNoteRecorderController records safely, caps at 60s, handles failures, and toggles playback`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var fakeNow = 10_000L
        var recorderStarted = false
        var recorderStopped = false
        var playerStopped = false
        var completionCallback: (() -> Unit)? = null

        val fakeRecorder = object : VoiceRecorderBackend {
            override fun start(outputFile: File): Boolean {
                recorderStarted = true
                outputFile.writeBytes(byteArrayOf(7, 8))
                return true
            }

            override fun stop(): Boolean {
                recorderStopped = true
                return true
            }

            override fun release() = Unit
        }
        val fakePlayer = object : VoicePlayerBackend {
            override fun start(filePath: String, onCompletion: () -> Unit): Boolean {
                completionCallback = onCompletion
                return true
            }

            override fun stop() {
                playerStopped = true
            }

            override fun release() = Unit
        }

        val outFile = File(context.cacheDir, "test_vn_${System.nanoTime()}.m4a")
        try {
            val controller = VoiceNoteRecorderController(
                context = context,
                recorderFactory = { fakeRecorder },
                playerFactory = { fakePlayer },
                nowProvider = { fakeNow },
            )
            assertTrue(controller.startRecording("+14155550101", outFile))
            assertTrue(recorderStarted)
            assertTrue(controller.isRecordingFlow.value)

            // Advance 95 seconds -> duration clamped to MAX_DURATION_SECONDS (60)
            fakeNow += 95_000L
            val result = controller.stopRecording()
            assertNotNull(result)
            assertTrue(recorderStopped)
            assertFalse(controller.isRecordingFlow.value)
            assertEquals(VoiceNoteRecorderController.MAX_DURATION_SECONDS, result!!.second)

            // Playback start + completion + stop
            assertTrue(controller.togglePlayback(12L, outFile.absolutePath))
            assertEquals(12L, controller.playingNoteIdFlow.value)
            completionCallback?.invoke()
            assertNull(controller.playingNoteIdFlow.value)

            assertTrue(controller.togglePlayback(12L, outFile.absolutePath))
            assertFalse(controller.togglePlayback(12L, outFile.absolutePath))
            assertTrue(playerStopped)
            assertNull(controller.playingNoteIdFlow.value)
            controller.release()

            // Failing backend must return false safely without throwing
            val brokenController = VoiceNoteRecorderController(
                context = context,
                recorderFactory = { throw IllegalStateException("No mic hardware") },
                playerFactory = { throw IllegalStateException("No audio sink") },
            )
            assertFalse(brokenController.startRecording("+14155550101", outFile))
            assertFalse(brokenController.togglePlayback(1L, outFile.absolutePath))
            brokenController.release()
        } finally {
            outFile.delete()
        }
    }

    @Test
    fun `Feature 10 CallManager tracks cumulative hold duration across multiple hold intervals`() {
        val session = CallManager.CallSessionRecord(
            id = "s-hold-1",
            number = "+14155550101",
            simLabel = null,
            wasIncoming = true,
            wasAnswered = true,
            answerRequested = true,
            wasRejectedLocally = false,
            startedAtMillis = 0L,
            connectTimeMillis = 500L,
            activeEnteredAtMillis = 500L,
            disconnectCauseCode = null,
        )

        assertEquals(0L, CallManager.computeTotalHoldDurationSeconds(session, 5_000L))

        // Hold #1: 1,000 -> 16,000 (15s)
        CallManager.updateHoldTracking(session, Call.STATE_HOLDING, nowMillis = 1_000L)
        CallManager.updateHoldTracking(session, Call.STATE_ACTIVE, nowMillis = 16_000L)
        assertEquals(15L, CallManager.computeTotalHoldDurationSeconds(session, 20_000L))

        // Hold #2: 30,000 -> disconnect at 40,000 (10s) -> total 25s
        CallManager.updateHoldTracking(session, Call.STATE_HOLDING, nowMillis = 30_000L)
        CallManager.updateHoldTracking(session, Call.STATE_DISCONNECTED, nowMillis = 40_000L)
        assertEquals(25L, CallManager.computeTotalHoldDurationSeconds(session, 40_000L))

        val followUpDefault = CompletedCallFollowUp(
            number = "+14155550101",
            direction = com.myphone.dialer.domain.calllog.CallDirectionType.INCOMING,
            durationSeconds = 120L,
            endedAtMillis = 40_000L,
        )
        assertEquals(0L, followUpDefault.holdDurationSeconds)
    }
}
