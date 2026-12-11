package com.myphone.dialer.ui

import android.app.Application
import android.content.Context
import android.provider.CalendarContract
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CompletedCallFollowUp
import com.myphone.dialer.ui.components.ActionPopupItem
import kotlinx.coroutines.flow.MutableStateFlow
import com.myphone.dialer.ui.components.sortActionPopupItemsAlphabetically
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class ActionPopupCardModalTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sortActionPopupItemsAlphabetically_isCaseInsensitiveAndAnchorsVoiceMemoAtV() {
        val raw = listOf(
            ActionPopupItem(label = "Stop (12s)", sortKey = "Voice Memo", icon = Icons.Rounded.Stop, onClick = {}),
            ActionPopupItem(label = "Delete", icon = Icons.Rounded.DeleteOutline, onClick = {}),
            ActionPopupItem(label = "add contact", icon = Icons.Rounded.PersonAdd, onClick = {}),
            ActionPopupItem(label = "Block / Pattern", icon = Icons.Rounded.Block, onClick = {}),
            ActionPopupItem(label = "Unblock", icon = Icons.Rounded.Mic, onClick = {}),
        )
        val sortedLabels = sortActionPopupItemsAlphabetically(raw).map { it.label }
        assertEquals(
            listOf("add contact", "Block / Pattern", "Delete", "Unblock", "Stop (12s)"),
            sortedLabels,
        )
    }

    @Test
    fun recentsModal_showsOnlyRecentsActionsSortedAZ_withVisibleScrollbar_dismissAndVoiceMemoStayOpen() {
        val now = System.currentTimeMillis()
        val unsavedEntry = CallLogEntry(
            id = 901L,
            number = "+919820012345",
            cachedName = null,
            type = CallDirectionType.INCOMING,
            timestampMillis = now - 60_000L,
            durationSeconds = 35L,
            simLabel = "Jio",
        )
        val group = GroupedCallLogItem(
            primaryEntry = unsavedEntry,
            entries = listOf(unsavedEntry),
            count = 1,
            dayBucket = DayBucket.TODAY,
        )
        val savedVoiceNote = VoiceCallNote(
            id = 77L,
            normalizedNumber = "+919820012345",
            filePath = "/tmp/memo_901.m4a",
            durationSeconds = 8,
            createdAtMillis = now - 30_000L,
            callLogId = 901L,
            callTimestampMillis = unsavedEntry.timestampMillis,
        )

        var recording by mutableStateOf(false)
        var recSeconds by mutableIntStateOf(0)
        var messageClickedCount = 0
        var recordTapCount = 0

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = listOf(group),
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = { messageClickedCount++ },
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        allCallLogs = listOf(unsavedEntry),
                        contacts = emptyList(),
                        defaultCountryIso = "IN",
                        onSaveCallNote = { _, _ -> },
                        onReportSpam = { _, _, _ -> },
                        onScheduleReminder = { _, _, _, _ -> },
                        onCalendarAction = {},
                        onDictateNoteForEntry = {},
                        onEmailCallRecap = { _, _ -> },
                        voiceNotes = listOf(savedVoiceNote),
                        isRecordingVoiceNote = recording,
                        recordingVoiceSeconds = recSeconds,
                        recordingVoiceTargetCallLogId = if (recording) 901L else null,
                        onToggleRecordVoiceNoteForEntry = {
                            recordTapCount++
                            recording = !recording
                            recSeconds = if (recording) 5 else 0
                        },
                        onTogglePlayVoiceNote = {},
                        onShareVoiceNote = { _, _ -> },
                        onSaveVoiceNoteToDrive = { _, _ -> },
                        onDeleteVoiceNote = {},
                        occasionToday = LocalDate.of(2026, 12, 6),
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Modal is closed initially (no inline horizontal action bar)
        composeRule.onNodeWithTag("recents_actions_modal_card").assertDoesNotExist()
        composeRule.onNodeWithTag("recent_action_call_with_context").assertDoesNotExist()

        // Tap row -> opens modal pop-up card
        composeRule.onNodeWithTag("recent_row_901").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recents_actions_modal_card").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_actions_modal_scrollbar").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_voice_note_card_77").assertIsDisplayed()

        // Strictly NO Follow-Up-only actions mixed into Recents modal
        listOf("Add to Tasks", "Draft with Gemini", "Pay Number", "Save to Keep", "Try on WhatsApp").forEach { forbidden ->
            composeRule.onNodeWithText(forbidden).assertDoesNotExist()
        }

        // Quick-Actions top bar & separated destructive Delete footer are displayed
        composeRule.onNodeWithTag("action_popup_quick_actions_row").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_quick_call_901").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_quick_chat_901").assertIsDisplayed()
        composeRule.onNodeWithTag("action_popup_destructive_footer").assertIsDisplayed()

        // Verify strict A-Z vertical ordering across all 18 non-destructive Recents actions
        val expectedOrderedLabels = listOf(
            "Add contact",
            "Block / Pattern",
            "Calendar",
            "Call with Context",
            "Check Scam in Gemini",
            "Copy",
            "Details",
            "Dictate",
            "Direct Chat",
            "Edit",
            "Email",
            "Meet Video",
            "Message",
            "Note & photos",
            "Remind",
            "Report spam",
            "Search Google",
            "Voice Memo",
        )
        val renderedNodes = composeRule
            .onNodeWithTag("recents_actions_modal_list")
            .fetchSemanticsNode()
            .children
        val renderedLabels = renderedNodes.map { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.joinToString("").orEmpty()
        }
        assertEquals(expectedOrderedLabels, renderedLabels)
        // Delete sits cleanly separated in the footer below the scrollable list
        assertTrue(
            "Delete footer must appear below the scrollable actions list",
            composeRule.onNodeWithTag("recents_actions_modal_list").getBoundsInRoot().bottom <=
                composeRule.onNodeWithTag("action_popup_destructive_footer").getBoundsInRoot().top + 16.dp,
        )
        val unclippedY = renderedNodes.map { it.positionInRoot.y }
        for (i in 0 until unclippedY.lastIndex) {
            assertTrue(
                "Expected '${renderedLabels[i]}' (y=${unclippedY[i]}) above '${renderedLabels[i + 1]}' (y=${unclippedY[i + 1]})",
                unclippedY[i] < unclippedY[i + 1],
            )
        }

        // Tapping Voice Memo keeps the modal open while recording and keeps Stop (5s) anchored at V
        composeRule.onNodeWithTag("recent_action_voice_memo_901").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, recordTapCount)
        composeRule.onNodeWithTag("recents_actions_modal_card").assertIsDisplayed()
        composeRule.onNodeWithText("Stop (5s)").assertIsDisplayed()
        assertTrue(
            "Stop (5s) must remain anchored below Search Google at V",
            composeRule.onNodeWithText("Search Google").getBoundsInRoot().top <
                composeRule.onNodeWithText("Stop (5s)").getBoundsInRoot().top,
        )

        // Tapping Close dismisses the modal
        composeRule.onNodeWithTag("recents_actions_modal_close").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recents_actions_modal_card").assertDoesNotExist()

        // Re-open and tap standard action (Message) -> invokes action AND auto-dismisses modal
        composeRule.onNodeWithTag("recent_row_901").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Message").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, messageClickedCount)
        composeRule.onNodeWithTag("recents_actions_modal_card").assertDoesNotExist()
    }

    @Test
    fun followUpModal_showsOnlyFollowUpActionsSortedAZ_withNoRecentsActionsMixedIn() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val vm = MainViewModel(app)
        val now = System.currentTimeMillis()
        try {
            composeRule.setContent {
                MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }
            val field = CallManager::class.java.getDeclaredField("_lastCompletedCall").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val mutableLastCompleted = field.get(CallManager) as MutableStateFlow<CompletedCallFollowUp?>
            mutableLastCompleted.value = CompletedCallFollowUp(
                number = "+919820099887",
                displayName = "Priya Sharma",
                direction = CallDirectionType.OUTGOING,
                durationSeconds = 90L,
                endedAtMillis = now,
                latestNote = "Share Q3 proposal",
                contactEmail = "priya@example.com",
            )
            composeRule.waitForIdle()

            // Banner is compact and does not show Follow-Up action list inline before tapping
            composeRule.onNodeWithTag("post_call_followup_card").assertIsDisplayed()
            composeRule.onNodeWithTag("followup_actions_modal_card").assertDoesNotExist()
            composeRule.onNodeWithTag("followup_action_google_tasks").assertDoesNotExist()

            // Tap banner cue -> opens Follow-Up modal pop-up card
            composeRule.onNodeWithTag("post_call_followup_open_actions").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("followup_actions_modal_card").assertIsDisplayed()

            // Strictly NO Recents-only actions mixed into Follow-Up modal
            listOf(
                "Add contact",
                "Block / Pattern",
                "Call with Context",
                "Check Scam in Gemini",
                "Delete",
                "Direct Chat",
                "Meet Video",
                "Report spam",
                "Search Google",
            ).forEach { forbidden ->
                composeRule.onNodeWithText(forbidden).assertDoesNotExist()
            }

            // Verify strict A-Z vertical ordering of all 9 Follow-Up actions
            val expectedFollowUpLabels = listOf(
                "Add to Tasks",
                "Calendar",
                "Dictate",
                "Draft with Gemini",
                "Email",
                "Pay Number",
                "Save to Keep",
                "Send My Info",
                "Try on WhatsApp",
                "Voice Memo",
            )
            val followUpNodes = composeRule
                .onNodeWithTag("followup_actions_modal_list")
                .fetchSemanticsNode()
                .children
            val followUpRenderedLabels = followUpNodes.map { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString("").orEmpty()
            }
            assertEquals(expectedFollowUpLabels, followUpRenderedLabels)
            val followUpY = followUpNodes.map { it.positionInRoot.y }
            for (i in 0 until followUpY.lastIndex) {
                assertTrue(
                    "Expected '${followUpRenderedLabels[i]}' (y=${followUpY[i]}) above '${followUpRenderedLabels[i + 1]}' (y=${followUpY[i + 1]})",
                    followUpY[i] < followUpY[i + 1],
                )
            }

            // Close button dismisses modal without dismissing the banner
            composeRule.onNodeWithTag("followup_actions_modal_close").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("followup_actions_modal_card").assertDoesNotExist()
            composeRule.onNodeWithTag("post_call_followup_card").assertIsDisplayed()

            // Re-open and click a standard action (Calendar) -> opens Calendar dialog & auto-dismisses modal
            composeRule.onNodeWithTag("post_call_followup_open_actions").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("followup_action_calendar").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("followup_actions_modal_card").assertDoesNotExist()
            composeRule.onNodeWithTag("call_calendar_action_dialog").assertIsDisplayed()
        } finally {
            CallManager.clearLastCompletedCall()
        }
    }

    @Test
    fun recentsModal_remainsScrollableWithVisibleScrollbarOnCompact360x640At150FontScale() {
        val now = System.currentTimeMillis()
        val entry = CallLogEntry(
            id = 902L,
            number = "+919820055443",
            cachedName = null,
            type = CallDirectionType.MISSED,
            timestampMillis = now - 45_000L,
            durationSeconds = 0L,
        )
        val group = GroupedCallLogItem(
            primaryEntry = entry,
            entries = listOf(entry),
            count = 1,
            dayBucket = DayBucket.TODAY,
        )
        var voiceClicked = false

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 640.dp)) then
                    DeviceConfigurationOverride.FontScale(1.5f),
            ) {
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    Surface(color = MaterialTheme.colorScheme.background) {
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
                            allCallLogs = listOf(entry),
                            contacts = emptyList(),
                            defaultCountryIso = "IN",
                            onSaveCallNote = { _, _ -> },
                            onReportSpam = { _, _, _ -> },
                            onScheduleReminder = { _, _, _, _ -> },
                            onCalendarAction = {},
                            onDictateNoteForEntry = {},
                            onEmailCallRecap = { _, _ -> },
                            onToggleRecordVoiceNoteForEntry = { voiceClicked = true },
                            occasionToday = LocalDate.of(2026, 12, 6),
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_row_902").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recents_actions_modal_card").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_actions_modal_scrollbar").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_action_voice_memo_902").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(voiceClicked)
    }
}
