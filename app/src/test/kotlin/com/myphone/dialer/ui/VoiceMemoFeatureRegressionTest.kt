package com.myphone.dialer.ui

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CompletedCallFollowUp
import com.myphone.dialer.telecom.VoiceNoteRecorderController
import com.myphone.dialer.telecom.VoicePlayerBackend
import com.myphone.dialer.telecom.VoiceRecorderBackend
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * Spec-anchored regression suite for Voice Memos (v1.16.3):
 * - Private M4A storage validation & target attribution in VoiceNoteRecorderController
 * - FileProvider audio/mp4 export via DocumentShareHelper.launchShareVoiceNote
 * - Post-Call Follow-Up inline Voice Memo playback/share/delete
 * - Overflow -> Voice memos hub across saved and unsaved callers
 * - Recents inline Voice Memo badge + expanded player/share/delete + Voice Memo action chip
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class VoiceMemoFeatureRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun assertNoEmojisInSemanticsTree() {
        val emojiRanges = listOf(
            0x1F300..0x1FAFF,
            0x2600..0x27BF,
        )
        composeRule.onAllNodes(isRoot()).fetchSemanticsNodes().forEach { root ->
            val queue = ArrayDeque<androidx.compose.ui.semantics.SemanticsNode>()
            queue.add(root)
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                val texts = buildList {
                    node.config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { add(it) }
                }
                texts.forEach { text ->
                    text.codePoints().forEach { cp ->
                        assertFalse(
                            "Forbidden emoji U+${cp.toString(16)} found in UI text: '$text'",
                            emojiRanges.any { cp in it },
                        )
                    }
                }
                queue.addAll(node.children)
            }
        }
    }

    @Test
    fun `VoiceNoteRecorderController rejects 0-byte or failed stop recordings and tracks active target`() {
        val context = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        var nowMillis = 50_000L
        var stopResult = false
        var writeBytesOnStop = false

        val controller = VoiceNoteRecorderController(
            context = context,
            recorderFactory = {
                object : VoiceRecorderBackend {
                    private var targetFile: File? = null
                    override fun start(outputFile: File): Boolean {
                        targetFile = outputFile
                        outputFile.writeBytes(byteArrayOf()) // 0 bytes initially
                        return true
                    }

                    override fun stop(): Boolean {
                        if (writeBytesOnStop) {
                            targetFile?.writeBytes(byteArrayOf(1, 2, 3, 4))
                        }
                        return stopResult
                    }

                    override fun release() = Unit
                }
            },
            playerFactory = {
                object : VoicePlayerBackend {
                    override fun start(filePath: String, onCompletion: () -> Unit): Boolean {
                        val file = File(filePath)
                        return file.exists() && file.length() > 0L
                    }

                    override fun stop() = Unit
                    override fun release() = Unit
                }
            },
            nowProvider = { nowMillis },
        )

        val dir = File(context.filesDir, "voice_notes_test").apply { mkdirs() }
        val failedStopFile = File(dir, "failed_stop.m4a")
        assertTrue(controller.startRecording("+14155550101", failedStopFile))
        assertEquals("+14155550101", controller.recordingTargetNumberFlow.value)
        nowMillis += 2_000L
        assertNull(controller.stopRecording())
        assertFalse("Failed recorder stop must clean up file", failedStopFile.exists())
        assertNull(controller.recordingTargetNumberFlow.value)

        // Now backend stop() succeeds, but file is still 0 bytes -> rejected & deleted
        stopResult = true
        writeBytesOnStop = false
        val emptyFile = File(dir, "empty.m4a")
        assertTrue(controller.startRecording("+14155550101", emptyFile))
        nowMillis += 3_000L
        assertNull(controller.stopRecording())
        assertFalse("Empty 0-byte file must be deleted", emptyFile.exists())

        // Now valid non-empty audio file -> accepted
        writeBytesOnStop = true
        val validFile = File(dir, "valid.m4a")
        assertTrue(controller.startRecording("+14155550999", validFile))
        assertEquals("+14155550999", controller.recordingTargetNumberFlow.value)
        nowMillis += 4_200L
        val saved = controller.stopRecording()
        assertNotNull(saved)
        assertEquals(validFile.absolutePath, saved!!.first.absolutePath)
        assertEquals(4, saved.second)
        assertTrue(validFile.exists())

        assertFalse(controller.togglePlayback(99L, File(dir, "missing.m4a").absolutePath))
        assertNull(controller.playingNoteIdFlow.value)
        assertTrue(controller.togglePlayback(100L, validFile.absolutePath))
        assertEquals(100L, controller.playingNoteIdFlow.value)

        controller.release()
        dir.deleteRecursively()
    }

    @Test
    fun `DocumentShareHelper launchShareVoiceNote shares M4A via FileProvider and guards missing files`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val voiceDir = File(app.filesDir, "voice_notes").apply { mkdirs() }
        val validFile = File(voiceDir, "vn_share_test.m4a").apply {
            writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))
        }
        val validNote = VoiceCallNote(
            id = 11L,
            normalizedNumber = "+14155550123",
            filePath = validFile.absolutePath,
            durationSeconds = 9,
            createdAtMillis = 1_700_000_000_000L,
        )

        var feedback: String? = null
        val launched = DocumentShareHelper.launchShareVoiceNote(
            context = app,
            note = validNote,
            callerLabel = "Khushnaz",
            onFeedback = { feedback = it },
        )
        assertTrue("Valid voice note must launch share chooser", launched)
        val startedIntent = shadowOf(app).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Intent.ACTION_CHOOSER, startedIntent.action)
        @Suppress("DEPRECATION")
        val targetIntent = startedIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(targetIntent)
        assertEquals(Intent.ACTION_SEND, targetIntent!!.action)
        assertEquals("audio/mp4", targetIntent.type)
        assertTrue((targetIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        @Suppress("DEPRECATION")
        val streamUri = targetIntent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
        assertNotNull(streamUri)
        assertTrue(streamUri.toString().contains("com.myphone.dialer.fileprovider/voice_notes/vn_share_test.m4a"))

        val missingNote = validNote.copy(id = 12L, filePath = File(voiceDir, "missing.m4a").absolutePath)
        val missingLaunched = DocumentShareHelper.launchShareVoiceNote(
            context = app,
            note = missingNote,
            callerLabel = "Khushnaz",
            onFeedback = { feedback = it },
        )
        assertFalse(missingLaunched)
        assertEquals("Voice memo audio file not found", feedback)

        validFile.delete()
    }

    @Test
    fun `FollowUp card inline Voice Memo row and Overflow Voice memos hub display, call, and delete memos`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val vm = MainViewModel(app)
        val voiceRepo = app.container.voiceNotesRepository
        val file1 = voiceRepo.allocateOutputFile("+14155550101").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        }
        val file2 = voiceRepo.allocateOutputFile("+14155550999").apply {
            writeBytes(byteArrayOf(6, 7, 8, 9, 10))
        }
        val note1 = voiceRepo.saveVoiceNote("+14155550101", file1.absolutePath, durationSeconds = 7, defaultCountryIso = "US")
        val note2 = voiceRepo.saveVoiceNote("+14155550999", file2.absolutePath, durationSeconds = 12, defaultCountryIso = "US")

        val lastCallField = CallManager::class.java.getDeclaredField("_lastCompletedCall").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val mutableFollowUp = lastCallField.get(CallManager) as MutableStateFlow<CompletedCallFollowUp?>
        val prevFollowUp = mutableFollowUp.value

        try {
            mutableFollowUp.value = CompletedCallFollowUp(
                number = "+14155550101",
                displayName = "Khushnaz",
                direction = CallDirectionType.OUTGOING,
                durationSeconds = 42L,
                endedAtMillis = System.currentTimeMillis(),
            )

            composeRule.setContent {
                MyPhoneTheme(dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }
            composeRule.waitForIdle()

            // Follow-up card shows Khushnaz's recorded voice memo inline right below the chips
            composeRule.onNodeWithTag("post_call_followup_card").assertIsDisplayed()
            composeRule.onNodeWithTag("followup_voice_note_row_${note1.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("followup_voice_note_play_${note1.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("followup_voice_note_share_${note1.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("followup_voice_note_delete_${note1.id}").assertIsDisplayed()
            composeRule.onNodeWithText("Voice memo (7s)").assertIsDisplayed()
            assertNoEmojisInSemanticsTree()

            // Overflow -> Voice memos hub shows BOTH notes (including unsaved number) + storage explanation
            composeRule.onNodeWithContentDescription("More options").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("overflow_voice_memos").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("voice_memos_hub_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("hub_voice_note_card_${note1.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("hub_voice_note_card_${note2.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("hub_voice_note_play_${note1.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("hub_voice_note_share_${note1.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("hub_voice_note_call_${note1.id}").assertIsDisplayed()
            assertNoEmojisInSemanticsTree()

            // Delete both memos from the hub -> empty state renders and .m4a files are deleted
            composeRule.onNodeWithTag("hub_voice_note_delete_${note1.id}").performClick()
            composeRule.onNodeWithTag("hub_voice_note_delete_${note2.id}").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("voice_memos_empty_state").assertIsDisplayed()
            assertFalse(file1.exists())
            assertFalse(file2.exists())
        } finally {
            mutableFollowUp.value = prevFollowUp
            voiceRepo.deleteVoiceNote(note1.id)
            voiceRepo.deleteVoiceNote(note2.id)
            file1.delete()
            file2.delete()
        }
    }

    @Test
    fun `RecentsScreen shows inline Voice Memo badge and expanded player, share, delete, and record controls for unsaved callers`() {
        val note = VoiceCallNote(
            id = 55L,
            normalizedNumber = "+14155550888",
            filePath = "/data/user/0/com.myphone.dialer/files/voice_notes/vn_test_55.m4a",
            durationSeconds = 15,
            createdAtMillis = 1_700_000_000_000L,
        )
        val entry = CallLogEntry(
            id = 301L,
            number = "+1 415 555 0888",
            cachedName = null,
            type = CallDirectionType.INCOMING,
            timestampMillis = System.currentTimeMillis(),
            durationSeconds = 48L,
        )
        val group = GroupedCallLogItem(
            primaryEntry = entry,
            entries = listOf(entry),
            count = 1,
            dayBucket = DayBucket.TODAY,
        )

        var playingId by mutableStateOf<Long?>(null)
        var toggledRecordNumber: String? = null
        var sharedNoteId: Long? = null
        var deletedNoteId: Long? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = listOf(group),
                    activeFilter = RecentsFilter.ALL,
                    onSelectFilter = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    contacts = emptyList<PhoneContact>(),
                    defaultCountryIso = "US",
                    voiceNotes = listOf(note),
                    playingVoiceNoteId = playingId,
                    isRecordingVoiceNote = false,
                    recordingVoiceTargetNumber = null,
                    recordingVoiceSeconds = 0,
                    onToggleRecordVoiceNote = { toggledRecordNumber = it },
                    onTogglePlayVoiceNote = { n -> playingId = if (playingId == n.id) null else n.id },
                    onShareVoiceNote = { n, _ -> sharedNoteId = n.id },
                    onDeleteVoiceNote = { n -> deletedNoteId = n.id },
                )
            }
        }
        composeRule.waitForIdle()

        // Inline badge visible on collapsed Recents row for unsaved number
        composeRule.onNodeWithTag("recent_voice_note_badge_301").assertIsDisplayed()
        assertNoEmojisInSemanticsTree()

        // Tapping inline badge toggles playback
        composeRule.onNodeWithTag("recent_voice_note_badge_301").performClick()
        composeRule.waitForIdle()
        assertEquals(55L, playingId)

        // Expand row to access Voice Memo record action chip + Play / Share / Delete card
        composeRule.onNodeWithText("0888", substring = true).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("recent_voice_note_card_55").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_voice_note_play_55").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_voice_note_share_55").performClick()
        composeRule.onNodeWithTag("recent_voice_note_delete_55").performClick()
        composeRule.onNodeWithTag("recent_action_voice_memo_301").performClick()
        composeRule.waitForIdle()

        assertEquals(55L, sharedNoteId)
        assertEquals(55L, deletedNoteId)
        assertEquals("+1 415 555 0888", toggledRecordNumber)
    }
}
