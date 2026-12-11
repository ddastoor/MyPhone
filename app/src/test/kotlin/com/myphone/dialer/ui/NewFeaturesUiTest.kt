package com.myphone.dialer.ui

import android.telecom.Call
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.CallerIdAnnouncerMode
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.IvrShortcut
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.SpeedDialEntry
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.VoicemailItem
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.BlockingScheduleMode
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.SimAccountOption
import com.myphone.dialer.ui.blocking.BlockedNumbersScreen
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.tabs.VoicemailScreen
import com.myphone.dialer.ui.theme.GoogleSurfaceDark
import com.myphone.dialer.ui.theme.InCallOnBackground
import com.myphone.dialer.ui.theme.InCallStatusAccent
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class NewFeaturesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Feature 1 RecentsScreen opens SmartSeriesBlockerDialog with presets, live impact preview, contact warning, and custom edit`() {
        val now = System.currentTimeMillis()
        var entries by mutableStateOf(
            listOf(
                CallLogEntry(
                    id = 1L,
                    number = "+911409123456",
                    type = CallDirectionType.INCOMING,
                    timestampMillis = now,
                    simLabel = "Jio 4G",
                    note = "Promo call",
                ),
                CallLogEntry(
                    id = 2L,
                    number = "+911409129999",
                    type = CallDirectionType.MISSED,
                    timestampMillis = now - 60_000L,
                ),
            )
        )
        val contacts = listOf(
            PhoneContact(
                id = -1L,
                displayName = "Bank Desk",
                phones = listOf(ContactPhone("+911409128888")),
            )
        )
        var savedRule: Pair<String, String>? = null
        var savedNote: Pair<Long, String>? = null
        var deletedNoteId: Long? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(entries),
                    activeFilter = RecentsFilter.ALL,
                    onSelectFilter = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    allCallLogs = entries,
                    contacts = contacts,
                    defaultCountryIso = "IN",
                    onAddBlockRule = { pattern, label ->
                        savedRule = pattern to label
                        AddRuleResult.Success(
                            BlockRule(
                                id = 10L,
                                rawPattern = pattern,
                                normalizedPattern = pattern,
                                kind = RuleKind.WILDCARD,
                                label = label,
                            )
                        )
                    },
                    onSaveCallNote = { entry, text ->
                        savedNote = entry.id to text
                        entries = entries.map { if (it.id == entry.id) it.copy(note = text) else it }
                    },
                    onDeleteCallNote = { entry ->
                        deletedNoteId = entry.id
                        entries = entries.map { if (it.id == entry.id) it.copy(note = null) else it }
                    },
                )
            }
        }

        // Verify SIM badge and inline call note on Recents row
        composeRule.onNodeWithTag("recent_sim_badge_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("recent_call_note_1", useUnmergedTree = true).assertIsDisplayed()

        // Expand row and test Note editing & deleting
        composeRule.onNodeWithTag("recent_sim_badge_1", useUnmergedTree = true).performClick()
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("recent_action_note_1").performScrollTo().performClick()
            composeRule.onNodeWithTag("call_note_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("call_note_input").performTextReplacement("Updated call note")
            composeRule.onNodeWithTag("call_note_save_button").performClick()
            assertEquals(1L to "Updated call note", savedNote)

            composeRule.onNodeWithTag("recent_sim_badge_1", useUnmergedTree = true).performClick()
            composeRule.onNodeWithTag("recent_action_note_1").performScrollTo().performClick()
            composeRule.onNodeWithTag("call_note_delete_button").performClick()
            assertEquals(1L, deletedNoteId)

            // Re-open Recents modal and open SmartSeriesBlockerDialog via Block / Pattern
            composeRule.onNodeWithTag("recent_sim_badge_1", useUnmergedTree = true).performClick()
            composeRule.onNodeWithText("Block / Pattern").performScrollTo().performClick()
            composeRule.onNodeWithTag("smart_blocker_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("smart_blocker_preset_exact").assertIsDisplayed()
            composeRule.onNodeWithTag("smart_blocker_preset_last_4_wildcard").assertIsDisplayed()
            composeRule.onNodeWithTag("smart_blocker_preset_series_prefix").assertIsDisplayed()

            // Select series prefix (+91140*) -> matches 2 calls and 1 saved contact with warning
            composeRule.onNodeWithTag("smart_blocker_preset_series_prefix").performClick()
            composeRule.onNodeWithTag("smart_blocker_call_count").assertIsDisplayed()
            composeRule.onNodeWithText("Matches 2 recent call(s)").assertIsDisplayed()
            composeRule.onNodeWithText("Matches 1 saved contact(s)").assertIsDisplayed()
            composeRule.onNodeWithTag("smart_blocker_contact_warning").assertIsDisplayed()

            // Custom pattern edit -> 1 call, 0 contacts, warning gone -> save
            composeRule.onNodeWithTag("smart_blocker_pattern_input").performScrollTo().performTextReplacement("+9114091234??")
            composeRule.onNodeWithText("Matches 1 recent call(s)").assertIsDisplayed()
            composeRule.onNodeWithText("Matches 0 saved contact(s)").assertIsDisplayed()
            composeRule.onNodeWithTag("smart_blocker_contact_warning").assertDoesNotExist()
            composeRule.onNodeWithTag("smart_blocker_confirm_button").performClick()

            assertEquals("+9114091234??", savedRule?.first)
            composeRule.onNodeWithTag("smart_blocker_dialog").assertDoesNotExist()
        }
    }

    @Test
    fun `Feature 2 BlockedNumbersScreen exposes repeat-caller toggle and blocking schedule modes including Strictly All and Custom`() {
        var settings by mutableStateOf(AppSettings())
        var customStart = -1
        var customEnd = -1

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                BlockedNumbersScreen(
                    rules = emptyList(),
                    blockedLogs = emptyList(),
                    settings = settings,
                    isDefaultDialer = true,
                    isCallScreeningHeld = true,
                    prefillPattern = null,
                    onConsumePrefillPattern = {},
                    onRequestDefaultDialer = {},
                    onRequestCallScreeningRole = {},
                    onToggleBlockUnknown = {},
                    onToggleAllowContactsBypass = {},
                    onAddRule = { _, _ -> AddRuleResult.ValidationError("unused") },
                    onUpdateRule = { _, _, _, _ -> AddRuleResult.ValidationError("unused") },
                    onToggleRule = { _, _ -> },
                    onDeleteRule = {},
                    onClearBlockedHistory = {},
                    onEvaluateTestNumber = { _, _ -> BlockDecision.Allowed },
                    onExportRulesToUri = { Result.success(0) },
                    onImportRulesFromUri = { Result.success(com.myphone.dialer.data.BlockedNumbersRepository.ImportResult(0, 0, 0)) },
                    onBack = {},
                    onToggleRepeatCallerBreakthrough = { enabled ->
                        settings = settings.copy(allowRepeatCallerBreakthrough = enabled)
                    },
                    onSelectBlockingScheduleMode = { mode ->
                        settings = settings.copy(blockingScheduleMode = mode)
                    },
                    onSetCustomScheduleWindow = { s, e ->
                        customStart = s
                        customEnd = e
                        settings = settings.copy(customScheduleStartMinute = s, customScheduleEndMinute = e)
                    },
                )
            }
        }

        // Repeat-caller defaults OFF and toggles ON
        composeRule.onNodeWithTag("blocked_repeat_caller_switch").performScrollTo().assertIsOff()
        composeRule.onNodeWithTag("blocked_repeat_caller_row").performClick()
        composeRule.onNodeWithTag("blocked_repeat_caller_switch").assertIsOn()

        // Blocking schedule defaults to Strictly All
        composeRule.onNodeWithTag("blocked_schedule_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("blocked_schedule_chip_strictly_all").assertIsSelected()
        composeRule.onNodeWithTag("blocked_schedule_chip_night_hours").performClick()
        assertEquals(BlockingScheduleMode.NIGHT_HOURS, settings.blockingScheduleMode)

        composeRule.onNodeWithTag("blocked_schedule_chip_work_hours").performScrollTo().performClick()
        assertEquals(BlockingScheduleMode.WORK_HOURS, settings.blockingScheduleMode)

        composeRule.onNodeWithTag("blocked_schedule_chip_custom").performScrollTo().performClick()
        assertEquals(BlockingScheduleMode.CUSTOM, settings.blockingScheduleMode)
        composeRule.onNodeWithTag("schedule_custom_window_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_custom_start_plus").performClick() // 22:00 -> 23:00
        composeRule.onNodeWithTag("schedule_custom_end_minus").performClick()  // 07:00 -> 06:00
        composeRule.onNodeWithTag("schedule_custom_save_button").performClick()

        assertEquals(23 * 60, customStart)
        assertEquals(6 * 60, customEnd)
        composeRule.onNodeWithTag("blocked_schedule_custom_edit_button").assertIsDisplayed()
    }

    @Test
    fun `Feature 2, 4, and 6 SettingsScreen exposes repeat-caller, schedule, flip-to-silence, caller ID announcer, and speed-dial manager`() {
        var settings by mutableStateOf(AppSettings())
        val speedDials = mapOf(2 to SpeedDialEntry(2, "+919876543210", "Mom"))

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SettingsScreen(
                    settings = settings,
                    isDefaultDialer = true,
                    isCallScreeningHeld = true,
                    onRequestDefaultDialer = {},
                    onRequestCallScreeningRole = {},
                    onOpenBlockedNumbers = {},
                    onSetFilterSpam = {},
                    onSetCallerIdSpam = {},
                    onSetThemeMode = {},
                    onSetDynamicColor = {},
                    onSetSortOrder = {},
                    onSetDialpadTones = {},
                    onSetVibrateActions = {},
                    onSetVoicemailNumber = {},
                    onSetQuickResponses = {},
                    onBack = {},
                    onSetRepeatCallerBreakthrough = { settings = settings.copy(allowRepeatCallerBreakthrough = it) },
                    onSetBlockingScheduleMode = { settings = settings.copy(blockingScheduleMode = it) },
                    onSetFlipToSilence = { settings = settings.copy(flipToSilenceEnabled = it) },
                    onSetCallerIdAnnouncerMode = { settings = settings.copy(callerIdAnnouncerMode = it) },
                    speedDials = speedDials,
                )
            }
        }

        // Repeat-caller switch (default OFF -> ON)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_repeat_caller_switch"))
        composeRule.onNodeWithTag("settings_repeat_caller_switch").assertIsOff().performClick()
        assertTrue(settings.allowRepeatCallerBreakthrough)

        // Blocking schedule dialog includes Strictly All and switches to Work Hours
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_blocking_schedule_row"))
        composeRule.onNodeWithTag("settings_blocking_schedule_row").performClick()
        composeRule.onNodeWithTag("settings_blocking_schedule_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_schedule_option_strictly_all").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_schedule_option_night_hours").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_schedule_option_custom").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_schedule_option_work_hours").performClick()
        assertEquals(BlockingScheduleMode.WORK_HOURS, settings.blockingScheduleMode)

        // Flip to silence (default ON -> OFF)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_flip_to_silence_switch"))
        composeRule.onNodeWithTag("settings_flip_to_silence_switch").assertIsOn().performClick()
        assertFalse(settings.flipToSilenceEnabled)

        // Caller ID announcer mode selector (Never -> Headset only)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_caller_id_announcer_row"))
        composeRule.onNodeWithTag("settings_caller_id_announcer_row").performClick()
        composeRule.onNodeWithTag("caller_id_announcer_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("caller_id_announcer_option_never").assertIsDisplayed()
        composeRule.onNodeWithTag("caller_id_announcer_option_always").assertIsDisplayed()
        composeRule.onNodeWithTag("caller_id_announcer_option_headset_only").performClick()
        assertEquals(CallerIdAnnouncerMode.HEADSET_ONLY, settings.callerIdAnnouncerMode)

        // Speed dial manager dialog shows slots 2..9
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_speed_dial_row"))
        composeRule.onNodeWithTag("settings_speed_dial_row").performClick()
        composeRule.onNodeWithTag("speed_dial_manager_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("speed_dial_slot_2").assertIsDisplayed()
        composeRule.onNodeWithText("Done").performClick()
    }

    @Test
    fun `Feature 3, 5, and 6 InCallScreen displays SIM badge, IVR pills, and pure-white Note dialog in dark theme`() {
        var callState by mutableStateOf(Call.STATE_RINGING)
        var noteText by mutableStateOf("")
        var sentDtmf: String? = null
        val shortcuts = listOf(
            IvrShortcut(id = 10L, phoneNumber = "+911800123456", label = "Speak to Agent", dtmfSequence = ",1,,0#"),
            IvrShortcut(id = 11L, phoneNumber = "+911800123456", label = "Meeting PIN", dtmfSequence = "492018#"),
        )

        val prevInspector = isDebugInspectorInfoEnabled
        isDebugInspectorInfoEnabled = true
        try {
            composeRule.setContent {
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = InCallUiState(
                            primaryCall = ManagedCallUi(
                                id = "call-1",
                                number = "+911800123456",
                                displayName = "Bank Helpline",
                                state = callState,
                                connectTimeMillis = if (callState == Call.STATE_ACTIVE) System.currentTimeMillis() else 0L,
                                isHoldable = true,
                                isConference = false,
                                verificationStatus = 0,
                                simLabel = "Jio 4G",
                            )
                        ),
                        quickResponses = emptyList(),
                        onAnswer = {},
                        onDecline = {},
                        onHangUp = {},
                        onToggleMute = {},
                        onSelectAudioRoute = {},
                        onToggleHold = {},
                        onSwapCalls = {},
                        onMergeCalls = {},
                        onAddCall = {},
                        onPlayDtmf = {},
                        onSendDtmfSequence = { seq ->
                            sentDtmf = seq
                            seq
                        },
                        ivrShortcuts = shortcuts,
                        currentNote = noteText,
                        onSaveNote = { noteText = it },
                    )
                }
            }

            // SIM badge visible and IVR pills hidden while ringing
            composeRule.onNodeWithTag("incall_sim_badge").assertIsDisplayed()
            composeRule.onNodeWithText("Jio 4G").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_ivr_shortcuts_row").assertDoesNotExist()

            // Switch to ACTIVE -> IVR pills appear and trigger onSendDtmfSequence
            callState = Call.STATE_ACTIVE
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("incall_ivr_shortcuts_row").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_ivr_pill_10").assertIsDisplayed().performClick()
            assertEquals(",1,,0#", sentDtmf)

            // Open In-Call Note dialog and assert pure-white surface & dark ink even in ThemeMode.DARK
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("incall_action_note").assertIsDisplayed().performClick()
                composeRule.onNodeWithTag("incall_note_dialog").assertIsDisplayed()

                val titleNode = composeRule.onNode(
                    hasText("Call note") and hasAnyAncestor(isDialog()),
                    useUnmergedTree = true,
                )
                assertEquals(InCallOnBackground, titleNode.resolvedTextColor())
                val bgColors = ancestorBackgroundColors(titleNode)
                assertTrue("InCall note dialog must have Color.White container, found $bgColors", Color.White in bgColors)
                assertFalse("InCall note dialog must never use GoogleSurfaceDark", GoogleSurfaceDark in bgColors)

                val saveBtnNode = composeRule.onNode(
                    hasText("Save") and hasAnyAncestor(isDialog()),
                    useUnmergedTree = true,
                )
                assertEquals(InCallStatusAccent, saveBtnNode.resolvedTextColor())

                composeRule.onNodeWithTag("incall_note_input").performTextReplacement("Send KYC receipt")
                composeRule.onNodeWithTag("incall_note_save_button").performClick()
                assertEquals("Send KYC receipt", noteText)
                composeRule.onNodeWithText("Note saved").assertIsDisplayed()
            }
        } finally {
            isDebugInspectorInfoEnabled = prevInspector
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `InCallScreen keeps primary controls visible on compact 360x640 viewport with SIM badge, Note, and IVR pills`() {
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = ManagedCallUi(
                            id = "compact-1",
                            number = "+911800123456",
                            displayName = "Bank Support",
                            state = Call.STATE_ACTIVE,
                            connectTimeMillis = System.currentTimeMillis(),
                            isHoldable = true,
                            isConference = false,
                            verificationStatus = 0,
                            simLabel = "SIM 1",
                        )
                    ),
                    quickResponses = emptyList(),
                    onAnswer = {},
                    onDecline = {},
                    onHangUp = {},
                    onToggleMute = {},
                    onSelectAudioRoute = {},
                    onToggleHold = {},
                    onSwapCalls = {},
                    onMergeCalls = {},
                    onAddCall = {},
                    onPlayDtmf = {},
                    ivrShortcuts = listOf(
                        IvrShortcut(1L, "+911800123456", "Agent", ",1#"),
                        IvrShortcut(2L, "+911800123456", "PIN", "492018#"),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("incall_sim_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_note").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_ivr_shortcuts_row").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_mute").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_keypad").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_audio").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_add_call").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_hold").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_end_call_button").assertIsDisplayed()
    }

    @Test
    fun `Feature 3, 5, and 6 ContactDetailSheet manages IVR shortcuts, call notes, offline vCard QR, and preferred SIM`() {
        val contact = PhoneContact(
            id = -10L,
            displayName = "Priya Nair",
            phones = listOf(ContactPhone("+919876543210", "Mobile")),
            email = "priya@example.in",
        )
        val recentCalls = listOf(
            CallLogEntry(
                id = 55L,
                number = "+919876543210",
                cachedName = "Priya Nair",
                type = CallDirectionType.INCOMING,
                timestampMillis = System.currentTimeMillis(),
                note = "Existing contact note",
            )
        )
        val simOptions = listOf(
            SimAccountOption(0, "SIM 1 - Airtel", "+919800000001", "id1", "comp/a"),
            SimAccountOption(1, "SIM 2 - Jio", "+919800000002", "id2", "comp/b"),
        )
        var savedIvr: Triple<String, String, Long?>? = null
        var deletedIvrId: Long? = null
        var selectedSim: SimAccountOption? = null
        var updatedNote: String? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactDetailSheet(
                    contact = contact,
                    recentCalls = recentCalls,
                    isBlocked = false,
                    onDismiss = {},
                    onToggleFavorite = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEdit = {},
                    onBlockOrUnblock = {},
                    onDelete = {},
                    ivrShortcuts = listOf(
                        IvrShortcut(id = 77L, phoneNumber = "+919876543210", label = "Support", dtmfSequence = ",1#")
                    ),
                    onSaveIvrShortcut = { _, label, seq, existingId ->
                        savedIvr = Triple(label, seq, existingId)
                    },
                    onDeleteIvrShortcut = { deletedIvrId = it },
                    onSaveCallNote = { _, text -> updatedNote = text },
                    onDeleteCallNote = {},
                    availableSimOptions = simOptions,
                    preferredSimLabel = null,
                    onSelectPreferredSim = { selectedSim = it },
                )
            }
        }

        // 1. Offline vCard QR dialog
        composeRule.onNodeWithTag("contact_share_qr_button").performClick()
        composeRule.onNodeWithTag("contact_qr_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("contact_qr_canvas").assertIsDisplayed()
        composeRule.onNodeWithText("Scan to import contact offline (vCard 3.0)").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()

        // 2. Preferred SIM picker
        composeRule.onNodeWithTag("contact_preferred_sim_row").performScrollTo().performClick()
        composeRule.onNodeWithTag("contact_preferred_sim_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("contact_preferred_sim_option_1").performClick()
        assertEquals("SIM 2 - Jio", selectedSim?.label)

        // 3. IVR shortcuts add & delete
        composeRule.onNodeWithTag("contact_ivr_item_77").performScrollTo().assertIsDisplayed()
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("contact_add_ivr_button").performScrollTo().performClick()
            composeRule.onNodeWithTag("ivr_shortcut_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("ivr_shortcut_label_input").performTextInput("Speak to Agent")
            composeRule.onNodeWithTag("ivr_shortcut_sequence_input").performTextInput(",1,,0#")
            composeRule.onNodeWithTag("ivr_shortcut_save_button").performClick()
            assertEquals(Triple("Speak to Agent", ",1,,0#", null), savedIvr)

            composeRule.onNodeWithTag("contact_delete_ivr_77").performScrollTo().performClick()
            assertEquals(77L, deletedIvrId)

            // 4. Call note inline & edit dialog
            composeRule.onNodeWithTag("contact_call_note_55").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("contact_edit_call_note_55").performScrollTo().performClick()
            composeRule.onNodeWithTag("call_note_input").performTextReplacement("Revised note")
            composeRule.onNodeWithTag("call_note_save_button").performClick()
            assertEquals("Revised note", updatedNote)
        }
    }

    @Test
    fun `Feature 5 MainPhoneScreen search surfaces matching call notes`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        try {
            app.container.contactsRepository.saveContact("Rohan Mehta", "+919876543210")
            val savedNote = app.container.callNotesRepository.saveInCallNote(
                sessionKey = "search-note-1",
                rawNumber = "+919876543210",
                noteText = "Mumbai invoice 4920",
            )!!
            val vm = MainViewModel(app)

            composeRule.setContent {
                MyPhoneTheme(dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }

            composeRule.onNode(hasSetTextAction()).performTextReplacement("invoice")
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                runCatching {
                    composeRule.onNodeWithTag("search_call_notes_section").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            composeRule.onNodeWithTag("search_call_note_${savedNote.id}").assertIsDisplayed()
            composeRule.onNodeWithText("Mumbai invoice 4920").assertIsDisplayed()
        } finally {
            app.container.callNotesRepository.getNotesSnapshot().forEach {
                app.container.callNotesRepository.deleteNote(it.id)
            }
            app.container.contactsRepository.contactsFlow.value
                .filter { it.isLocalOnly }
                .forEach { app.container.contactsRepository.deleteContact(it) }
        }
    }

    @Test
    fun `Feature 6 DialpadSheet supports Speed-Dial 2-9 while preserving 1 Voicemail, 0 plus, star comma, and hash semicolon`() {
        var input by mutableStateOf("")
        var calledNumber: String? = null
        var assigned: Triple<Int, String, String>? = null
        val speedDials = mapOf(2 to SpeedDialEntry(2, "+14155550122", "Mom"))

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                DialpadSheet(
                    input = input,
                    t9Matches = emptyList(),
                    tonesEnabled = false,
                    vibrateEnabled = false,
                    voicemailNumber = "*86",
                    onDigitClick = { input += it },
                    onBackspace = { input = input.dropLast(1) },
                    onClearAll = { input = "" },
                    onCall = { calledNumber = it },
                    onCreateContact = {},
                    onDismiss = {},
                    speedDials = speedDials,
                    onAssignSpeedDial = { d, n, l -> assigned = Triple(d, n, l) },
                    onClearSpeedDial = {},
                )
            }
        }

        // Badge on assigned slot 2; long-press dials assigned number
        composeRule.onNodeWithTag("dialpad_speed_dial_badge_2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_key_2").performTouchInput { longClick() }
        assertEquals("+14155550122", calledNumber)

        // Long-press unassigned slot 3 -> opens SpeedDialAssignDialog -> save
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("dialpad_key_3").performTouchInput { longClick() }
            composeRule.onNodeWithTag("speed_dial_assign_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("speed_dial_number_input").performTextInput("+919876543210")
            composeRule.onNodeWithTag("speed_dial_label_input").performTextInput("Home")
            composeRule.onNodeWithTag("speed_dial_save_button").performClick()
            assertEquals(Triple(3, "+919876543210", "Home"), assigned)
        }

        // Preserved long-press behaviors: 1 -> Voicemail, 0 -> '+', * -> ',', # -> ';'
        calledNumber = null
        composeRule.onNodeWithTag("dialpad_key_1").performTouchInput { longClick() }
        assertEquals("*86", calledNumber)

        composeRule.onNodeWithTag("dialpad_key_0").performTouchInput { longClick() }
        composeRule.onNodeWithTag("dialpad_key_*").performTouchInput { longClick() }
        composeRule.onNodeWithTag("dialpad_key_#").performTouchInput { longClick() }
        assertEquals("+,;", input)
    }

    @Test
    fun `Feature 6 VoicemailScreen falls back to simulated scrubber cleanly and toggles Speaker and Earpiece`() {
        val vmItem = VoicemailItem(
            id = -1L,
            number = "+919876543210",
            senderName = "Airtel Voicemail",
            timestampMillis = System.currentTimeMillis(),
            durationSeconds = 25L,
            transcription = "Please call back regarding delivery.",
            isRead = false,
            isLocalOnly = true,
            contentUriString = null,
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                VoicemailScreen(
                    voicemails = listOf(vmItem),
                    voicemailNumber = "*86",
                    onCallVoicemail = {},
                    onCallNumber = {},
                    onMarkRead = {},
                    onDeleteVoicemail = {},
                )
            }
        }

        // Speaker -> Earpiece toggle
        composeRule.onNodeWithTag("voicemail_audio_route_toggle").assertIsDisplayed()
        composeRule.onNodeWithText("Speaker").assertIsDisplayed()
        composeRule.onNodeWithTag("voicemail_audio_route_toggle").performClick()
        composeRule.onNodeWithText("Earpiece").assertIsDisplayed()

        // Play local voicemail without URI -> falls back to simulated scrubber progress bar
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.onNodeWithTag("voicemail_play_button_-1").performClick()
            repeat(5) {
                composeRule.mainClock.advanceTimeByFrame()
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            }
            composeRule.mainClock.advanceTimeBy(300L)
            composeRule.onNodeWithTag("voicemail_progress_-1", useUnmergedTree = true).assertIsDisplayed()

            // Pause stops playback cleanly
            composeRule.onNodeWithTag("voicemail_play_button_-1").performClick()
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.onNodeWithTag("voicemail_progress_-1", useUnmergedTree = true).assertDoesNotExist()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    private fun SemanticsNodeInteraction.resolvedTextColor(): Color {
        val results = mutableListOf<TextLayoutResult>()
        val action = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        assertTrue("Expected GetTextLayoutResult action on text node", action.action?.invoke(results) == true)
        assertTrue("Expected non-empty TextLayoutResult list", results.isNotEmpty())
        return results.first().layoutInput.style.color
    }

    private fun ancestorBackgroundColors(nodeInteraction: SemanticsNodeInteraction): List<Color> {
        val colors = mutableListOf<Color>()
        var current: LayoutInfo? = nodeInteraction.fetchSemanticsNode().layoutInfo
        while (current != null) {
            current.getModifierInfo()
                .mapNotNull { it.modifier as? InspectableValue }
                .filter { it.nameFallback == "background" }
                .forEach { bgModifier ->
                    val props = bgModifier.inspectableElements.associate { it.name to it.value }
                    (props["color"] as? Color)?.let { colors += it }
                    (props["brush"] as? SolidColor)?.let { colors += it.value }
                }
            current = current.parentInfo
        }
        return colors
    }

    private inline fun withShortDialogIdleTimeout(
        seconds: Long = 10L,
        block: () -> Unit,
    ) {
        val setTimeout = Class.forName("androidx.test.espresso.IdlingPolicies").getMethod(
            "setMasterPolicyTimeout",
            Long::class.javaPrimitiveType,
            java.util.concurrent.TimeUnit::class.java,
        )
        setTimeout.invoke(null, seconds, java.util.concurrent.TimeUnit.SECONDS)
        try {
            block()
        } finally {
            setTimeout.invoke(null, 60L, java.util.concurrent.TimeUnit.SECONDS)
        }
    }
}
