package com.myphone.dialer.ui

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Looper
import android.telecom.DisconnectCause
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.telecom.VoiceMessageSender
import com.myphone.dialer.domain.telecom.VoiceMessageSender.AudioRoute
import com.myphone.dialer.telecom.UnansweredOutgoingNotePrompt
import com.myphone.dialer.telecom.VoiceNoteRecorderController
import com.myphone.dialer.telecom.VoicePlayerBackend
import com.myphone.dialer.telecom.VoiceRecorderBackend
import com.myphone.dialer.ui.incall.UnansweredCallNoteOverlay
import com.myphone.dialer.ui.incall.UnansweredNoteFlowPhase
import com.myphone.dialer.ui.incall.VoiceMessageDraft
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/** "Send a note" with the exact audio: record in MyPhone, then WhatsApp / another app, plus an SMS. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class VoiceMessageFeatureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f),
    )

    private fun screenshotPath(fileName: String): String {
        val baseDir = if (File("app/src/test").exists()) File("app/src/test/screenshots") else File("src/test/screenshots")
        baseDir.mkdirs()
        return File(baseDir, fileName).path
    }

    private val callMillis = ZonedDateTime.of(2026, 12, 9, 10, 11, 0, 0, ZoneId.systemDefault())
        .toInstant().toEpochMilli()
    private val prompt = UnansweredOutgoingNotePrompt(
        sessionId = "s-voice",
        number = "+919820011223",
        displayName = "Aarav",
        callStartedAtMillis = callMillis,
        endedAtMillis = callMillis + 30_000L,
        disconnectCauseCode = DisconnectCause.MISSED,
    )

    // --- Sending ---------------------------------------------------------------------------------

    @Test
    fun `the SMS says where the voice note is, or carries what was typed`() {
        assertEquals(
            "I tried calling you. I've sent you a voice message on WhatsApp.",
            VoiceMessageSender.smsBody("", AudioRoute.WHATSAPP),
        )
        assertEquals("I tried calling you. I've sent you a voice message.", VoiceMessageSender.smsBody(" ", AudioRoute.OTHER_APP))
        assertEquals("", VoiceMessageSender.smsBody("", AudioRoute.NONE))
        assertEquals("Call me back (Voice message on WhatsApp too.)", VoiceMessageSender.smsBody("Call me back", AudioRoute.WHATSAPP))
        assertEquals("Call me back", VoiceMessageSender.smsBody("Call me back", AudioRoute.NONE))
        assertEquals("919820011223@s.whatsapp.net", VoiceMessageSender.whatsAppJid("098200 11223", "IN"))
        assertNull(VoiceMessageSender.whatsAppJid("123", "IN"))
    }

    @Test
    fun `the clip opens in that person's WhatsApp chat, ready for you to send`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val pm = shadowOf(app.packageManager)
        val whatsApp = ComponentName("com.whatsapp", "com.whatsapp.ContactPicker")
        pm.addActivityIfNotPresent(whatsApp)
        pm.addIntentFilterForActivity(
            whatsApp,
            IntentFilter(Intent.ACTION_SEND).apply { addDataType(VoiceMessageSender.AUDIO_MIME) },
        )
        val clip = File(app.filesDir, "voice_notes/vm_test.m4a").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(2_048) { 1 })
        }

        assertTrue(VoiceMessageSender.openWhatsAppWithAudio(app, "+919820011223", clip, "IN"))
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(Intent.ACTION_SEND, started.action)
        assertEquals("com.whatsapp", started.`package`)
        assertEquals(VoiceMessageSender.AUDIO_MIME, started.type)
        assertEquals("919820011223@s.whatsapp.net", started.getStringExtra("jid"))
        @Suppress("DEPRECATION")
        val stream = started.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        assertEquals("content", stream?.scheme)
        assertEquals("${app.packageName}.fileprovider", stream?.authority)
        assertTrue(started.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertFalse("MyPhone never sends: no auto-send extras", started.hasExtra("send"))

        assertFalse("no recording, nothing opened", VoiceMessageSender.openWhatsAppWithAudio(app, "+919820011223", File(app.filesDir, "missing.m4a"), "IN"))
    }

    @Test
    fun `voice messages record for up to 2 minutes and report the microphone level`() {
        val context = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        var now = 1_000_000L
        val recorder = object : VoiceRecorderBackend {
            override fun start(outputFile: File): Boolean {
                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(ByteArray(512) { 2 })
                return true
            }
            override fun stop() = true
            override fun release() = Unit
            override fun maxAmplitude() = 6_000
        }
        val player = object : VoicePlayerBackend {
            override fun start(filePath: String, onCompletion: () -> Unit) = true
            override fun stop() = Unit
            override fun release() = Unit
        }
        val controller = VoiceNoteRecorderController(
            context = context,
            recorderFactory = { recorder },
            playerFactory = { player },
            nowProvider = { now },
            maxDurationSeconds = VoiceNoteRecorderController.VOICE_MESSAGE_MAX_SECONDS,
        )
        var autoStoppedSeconds: Int? = null
        val out = File(context.cacheDir, "vm_${System.nanoTime()}.m4a")
        assertTrue(controller.startRecording("+919820011223", out, onAutoCompleted = { _, _, s -> autoStoppedSeconds = s }))
        assertEquals(6_000, controller.currentAmplitude())

        now += 90_000L
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertTrue("still recording at 1:30 (memos stop at 1:00)", controller.isRecordingFlow.value)

        now += 40_000L
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertFalse(controller.isRecordingFlow.value)
        assertEquals(120, autoStoppedSeconds)
        assertEquals(0, controller.currentAmplitude())
        controller.release()
        out.delete()
    }

    // --- Screens ---------------------------------------------------------------------------------

    private class Callbacks {
        var stopped = 0
        var typedInstead = 0
        var played = 0
        var reRecorded = 0
        var deleted = 0
        var sent = 0
    }

    private fun overlay(
        initialPhase: UnansweredNoteFlowPhase,
        voice: VoiceMessageDraft?,
        whatsApp: Boolean = true,
        startRoute: AudioRoute = AudioRoute.WHATSAPP,
    ): Callbacks {
        val callbacks = Callbacks()
        composeRule.setContent {
            var phase by remember { mutableStateOf(initialPhase) }
            var draft by remember { mutableStateOf("") }
            var sendSms by remember { mutableStateOf(true) }
            var route by remember { mutableStateOf(startRoute) }
            MyPhoneTheme(dynamicColor = false) {
                UnansweredCallNoteOverlay(
                    prompt = prompt,
                    phase = phase,
                    draftText = draft,
                    sendSms = sendSms,
                    sendWhatsApp = false,
                    defaultCountryIso = "IN",
                    onDraftTextChange = { draft = it },
                    onSendSmsChange = { sendSms = it },
                    onSendWhatsAppChange = {},
                    onTapSendNotePill = {},
                    onRedictate = {},
                    onProceedToChannels = { phase = UnansweredNoteFlowPhase.CHOOSE_CHANNEL },
                    onBackToEdit = { phase = UnansweredNoteFlowPhase.EDIT_NOTE },
                    onConfirmSend = { callbacks.sent++ },
                    onCancelAll = {},
                    voiceMessage = voice,
                    recordingSeconds = 7,
                    recordingLevel = 0.6f,
                    audioRoute = route,
                    whatsAppAvailable = whatsApp,
                    onAudioRouteChange = { route = it },
                    onStopRecording = { callbacks.stopped++ },
                    onTypeInstead = { callbacks.typedInstead++ },
                    onTogglePlayVoiceMessage = { callbacks.played++ },
                    onReRecordVoiceMessage = { callbacks.reRecorded++ },
                    onDeleteVoiceMessage = { callbacks.deleted++ },
                )
            }
        }
        return callbacks
    }

    @Test
    fun `recording shows the timer against the 2-minute limit, with Stop and Type instead`() {
        val callbacks = overlay(UnansweredNoteFlowPhase.RECORDING, voice = null)
        composeRule.onNodeWithTag("unanswered_voice_recording_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("0:07 / 2:00").assertIsDisplayed()
        composeRule.onNodeWithTag("unanswered_voice_stop").performClick()
        assertEquals(1, callbacks.stopped)
        composeRule.onNodeWithTag("unanswered_voice_type_instead").performClick()
        assertEquals(1, callbacks.typedInstead)
    }

    @Test
    fun `a recorded clip can be played, re-recorded or deleted, and sent without typing`() {
        val callbacks = overlay(UnansweredNoteFlowPhase.EDIT_NOTE, voice = VoiceMessageDraft(durationSeconds = 23))
        composeRule.onNodeWithText("Voice note for Aarav").assertIsDisplayed()
        composeRule.onNodeWithText("Voice note · 0:23").assertIsDisplayed()
        composeRule.onNodeWithTag("unanswered_voice_play").performClick()
        composeRule.onNodeWithTag("unanswered_voice_rerecord").performClick()
        composeRule.onNodeWithTag("unanswered_voice_delete").performClick()
        assertEquals(listOf(1, 1, 1), listOf(callbacks.played, callbacks.reRecorded, callbacks.deleted))
        composeRule.onNodeWithTag("unanswered_note_edit_next").assertIsEnabled().performClick()

        // Channels: the clip goes to WhatsApp, the SMS says so.
        composeRule.onNodeWithText(
            "[Re. my call on 09122026 : 1011] => I tried calling you. I've sent you a voice message on WhatsApp.",
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("unanswered_note_channel_whatsapp").assertDoesNotExist()
        composeRule.onNodeWithText("Send").assertIsEnabled()

        composeRule.onNodeWithTag("unanswered_voice_route_other").performClick()
        composeRule.onNodeWithText(
            "[Re. my call on 09122026 : 1011] => I tried calling you. I've sent you a voice message.",
        ).assertIsDisplayed()

        // Keeping the clip and no SMS leaves nothing to send.
        composeRule.onNodeWithTag("unanswered_voice_route_none").performScrollTo().performClick()
        composeRule.onNodeWithTag("unanswered_note_channel_sms").performScrollTo().performClick()
        composeRule.onNodeWithTag("unanswered_note_channel_ok").assertIsNotEnabled()
        composeRule.onNodeWithTag("unanswered_voice_route_whatsapp").performScrollTo().performClick()
        composeRule.onNodeWithTag("unanswered_note_channel_ok").assertIsEnabled().performClick()
        assertEquals(1, callbacks.sent)
    }

    @Test
    fun `without WhatsApp the clip goes through another app`() {
        overlay(
            UnansweredNoteFlowPhase.CHOOSE_CHANNEL,
            voice = VoiceMessageDraft(durationSeconds = 41),
            whatsApp = false,
            startRoute = AudioRoute.OTHER_APP,
        )
        composeRule.onNodeWithTag("unanswered_voice_route_whatsapp").assertIsNotEnabled()
        composeRule.onNodeWithText("WhatsApp isn't installed").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 1.3f)
    fun `voice note controls keep their size on a small phone with large text`() {
        overlay(UnansweredNoteFlowPhase.EDIT_NOTE, voice = VoiceMessageDraft(durationSeconds = 118))
        val reRecord = composeRule.onNodeWithTag("unanswered_voice_rerecord").performScrollTo().getUnclippedBoundsInRoot()
        assertTrue("Re-record stays a horizontal pill", reRecord.width > reRecord.height * 2f)
        assertTrue(reRecord.height >= 39.5.dp)
        val play = composeRule.onNodeWithTag("unanswered_voice_play").getUnclippedBoundsInRoot()
        assertTrue("play keeps a 40dp+ target", play.height >= 39.5.dp && play.width >= 39.5.dp)
        composeRule.onNodeWithTag("unanswered_note_edit_next").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 1.3f)
    fun `the recording dialog fits a small phone with large text`() {
        overlay(UnansweredNoteFlowPhase.RECORDING, voice = null)
        val stop = composeRule.onNodeWithTag("unanswered_voice_stop").performScrollTo().getUnclippedBoundsInRoot()
        assertTrue(stop.height >= 47.5.dp)
        composeRule.onNodeWithTag("unanswered_voice_type_instead").assertIsDisplayed()
        composeRule.onNodeWithTag("unanswered_voice_cancel").assertIsDisplayed()
    }

    @Test
    fun voiceRecordingScreenshot() {
        overlay(UnansweredNoteFlowPhase.RECORDING, voice = null)
        composeRule.waitForIdle()
        composeRule.onNode(isDialog()).captureRoboImage(
            filePath = screenshotPath("unanswered_voice_recording.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun voiceChannelsScreenshot() {
        overlay(UnansweredNoteFlowPhase.CHOOSE_CHANNEL, voice = VoiceMessageDraft(durationSeconds = 23))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("How should this be sent?").assertIsDisplayed()
        composeRule.onNode(isDialog()).captureRoboImage(
            filePath = screenshotPath("unanswered_voice_channels.png"),
            roborazziOptions = roborazziOptions,
        )
    }
}
