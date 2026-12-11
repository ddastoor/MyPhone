package com.myphone.dialer.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telecom.Call
import android.view.View
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallNotesRepository
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.ContactSortOrder
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.IvrShortcutsRepository
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.PreferredSimRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.SpeedDialRepository
import com.myphone.dialer.data.StayInTouchCadence
import com.myphone.dialer.data.StayInTouchRepository
import com.myphone.dialer.data.StayInTouchStatus
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.VaultBackupRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.calllog.CallContextSummary
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallInsightsReport
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.HourSpamCount
import com.myphone.dialer.domain.calllog.PatternSpamCount
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.calllog.SimCallMetrics
import com.myphone.dialer.domain.calllog.TopContactTalkStat
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.blocking.BlockedNumbersScreen
import com.myphone.dialer.ui.blocking.SmartSeriesBlockerDialog
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.insights.CallInsightsScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.ContactsScreen
import com.myphone.dialer.ui.tabs.CreateEditContactDialog
import com.myphone.dialer.ui.tabs.FavoritesScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class ConvenienceFeatures1To8UiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Feature 1 InCallScreen renders incall_context_card only when non-null and not keypad while preserving pure white and isForceDarkAllowed false`() {
        var callContext by mutableStateOf<CallContextSummary?>(null)
        var hostView: View? = null

        val prevInspector = isDebugInspectorInfoEnabled
        isDebugInspectorInfoEnabled = true
        try {
            composeRule.setContent {
                hostView = LocalView.current
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = InCallUiState(
                            primaryCall = ManagedCallUi(
                                id = "ctx-1",
                                number = "+919876543210",
                                displayName = "Vendor Desk",
                                state = Call.STATE_ACTIVE,
                                connectTimeMillis = System.currentTimeMillis() - 10_000L,
                                isHoldable = true,
                                isConference = false,
                                verificationStatus = 0,
                            ),
                            callContext = callContext,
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
                    )
                }
            }

            // Null context -> card omitted cleanly
            composeRule.onNodeWithTag("incall_context_card").assertDoesNotExist()
            val nonNullHost = hostView ?: error("Expected LocalView")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse(nonNullHost.isForceDarkAllowed)
            }
            val bgColors = ancestorBackgroundColors(composeRule.onNodeWithTag("incall_caller_title"))
            assertTrue("Expected Color.White root background, got $bgColors", Color.White in bgColors)

            // Non-null context -> card shows note + last-call summary + missed today
            callContext = CallContextSummary(
                lastCallSummary = "Last call: Incoming • Dec 3, 10:15 AM (2:30)",
                latestNoteText = "Ask about invoice #402",
                missedTodayCount = 1,
            )
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("incall_context_card").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_context_note", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertTextContains("Ask about invoice #402", substring = true)
            composeRule.onNodeWithTag("incall_context_last_call", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertTextContains("1 missed today", substring = true)

            // Opening IVR keypad hides context card cleanly; hiding keypad restores it
            composeRule.onNodeWithTag("incall_action_keypad").performClick()
            composeRule.onNodeWithTag("incall_context_card").assertDoesNotExist()
            composeRule.onNodeWithTag("incall_hide_keypad_button").performClick()
            composeRule.onNodeWithTag("incall_context_card").assertIsDisplayed()
        } finally {
            isDebugInspectorInfoEnabled = prevInspector
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `Feature 1 InCallScreen keeps incall_context_card and incoming or active controls visible on 360x640`() {
        var callState by mutableStateOf(Call.STATE_RINGING)
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = ManagedCallUi(
                            id = "compact-ctx",
                            number = "+919876543210",
                            displayName = "Aarav",
                            state = callState,
                            connectTimeMillis = if (callState == Call.STATE_ACTIVE) System.currentTimeMillis() else 0L,
                            isHoldable = true,
                            isConference = false,
                            verificationStatus = 0,
                        ),
                        callContext = CallContextSummary(
                            lastCallSummary = "Last call: Outgoing • Dec 2, 4:00 PM (1:10)",
                            latestNoteText = "Ask about invoice #402",
                            missedTodayCount = 0,
                        ),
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
                )
            }
        }

        composeRule.onNodeWithTag("incall_context_card").assertIsDisplayed()
        composeRule.onNodeWithTag("incoming_call_swipe_bar").assertIsDisplayed()

        callState = Call.STATE_ACTIVE
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_context_card").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_mute").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_end_call_button").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `Feature 2 and 6 DialpadSheet renders smart paste chip for extension and direct chat chooser on 360x640`() {
        val context = RuntimeEnvironment.getApplication()
        val clipboardManager = context.getSystemService(ClipboardManager::class.java)
        clipboardManager.setPrimaryClip(ClipData.newPlainText("dial", "+91 80-4000-1234 ext. 209"))

        var input by mutableStateOf("")
        var launchedChat by mutableStateOf<Pair<DirectChatPlatform, String>?>(null)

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
                    onCall = {},
                    onCreateContact = {},
                    onDismiss = {},
                    onPopulateInput = { input = it },
                    defaultCountryIso = "IN",
                    onLaunchDirectChat = { platform, number -> launchedChat = platform to number },
                )
            }
        }

        // Empty input -> smart paste chip visible, direct chat button hidden
        composeRule.onNodeWithTag("dialpad_smart_paste_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_direct_chat_button").assertDoesNotExist()
        composeRule.onNodeWithTag("dialpad_smart_paste_chip").performClick()

        assertEquals("+918040001234;209", input)

        // Non-blank input -> direct chat button visible, 0-9 keypad and Call button still visible on 360x640
        composeRule.onNodeWithTag("dialpad_direct_chat_button").assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_key_1").assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_key_0").assertIsDisplayed()
        composeRule.onNodeWithText("Call").assertIsDisplayed()

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("dialpad_direct_chat_button").performClick()
            composeRule.onNodeWithTag("direct_chat_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("direct_chat_option_whatsapp").assertIsDisplayed()
            composeRule.onNodeWithTag("direct_chat_option_signal").assertIsDisplayed()
            composeRule.onNodeWithTag("direct_chat_option_telegram").assertIsDisplayed()
            composeRule.onNodeWithTag("direct_chat_option_sms").assertIsDisplayed()
            composeRule.onNodeWithTag("direct_chat_option_whatsapp").performClick()
        }

        assertEquals(DirectChatPlatform.WHATSAPP to "+918040001234;209", launchedChat)
    }

    @Test
    fun `Feature 2 and 3 RecentsScreen supports Direct Chat, CallbackReminderDialog, and Active Reminders section`() {
        val now = System.currentTimeMillis()
        val entry = CallLogEntry(
            id = 1L,
            number = "9876543210",
            cachedName = null,
            type = CallDirectionType.MISSED,
            timestampMillis = now,
            note = "Call back about invoice",
            simLabel = "SIM 1",
        )

        var reminders by mutableStateOf<List<CallbackReminder>>(emptyList())
        var launchedChat by mutableStateOf<Pair<DirectChatPlatform, String>?>(null)
        var scheduledCall by mutableStateOf<Triple<String, String, Long>?>(null)
        var snoozedId by mutableStateOf<Long?>(null)
        var completedId by mutableStateOf<Long?>(null)
        var calledNumber by mutableStateOf<String?>(null)

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(listOf(entry)),
                    activeFilter = RecentsFilter.ALL,
                    onSelectFilter = {},
                    onCallNumber = { calledNumber = it },
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    defaultCountryIso = "IN",
                    onLaunchDirectChat = { p, n -> launchedChat = p to n },
                    activeReminders = reminders,
                    onScheduleReminder = { num, _, note, atMillis ->
                        scheduledCall = Triple(num, note, atMillis)
                        reminders = listOf(
                            CallbackReminder(
                                id = 55L,
                                phoneKey = "+919876543210",
                                phoneNumber = num,
                                displayName = "Vendor",
                                noteText = note,
                                remindAtMillis = atMillis,
                                createdAtMillis = now,
                                updatedAtMillis = now,
                            )
                        )
                    },
                    onSnoozeReminder = { snoozedId = it },
                    onCompleteReminder = { completedId = it },
                )
            }
        }

        // Active reminders section omitted when empty
        composeRule.onNodeWithTag("recents_active_reminders_section").assertDoesNotExist()

        // Expand row and launch Direct Chat
        composeRule.onNodeWithTag("recent_sim_badge_1", useUnmergedTree = true).performClick()
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("recent_direct_chat_button").performScrollTo().performClick()
            composeRule.onNodeWithTag("direct_chat_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("direct_chat_option_telegram").performClick()
            assertEquals(DirectChatPlatform.TELEGRAM to "9876543210", launchedChat)

            // Re-open Recents modal and open CallbackReminderDialog prefilled with call note & verify presets + calendar button
            composeRule.onNodeWithTag("recent_sim_badge_1", useUnmergedTree = true).performClick()
            composeRule.onNodeWithTag("recent_remind_button").performScrollTo().performClick()
            composeRule.onNodeWithTag("callback_reminder_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("callback_reminder_note_input").assertTextContains("Call back about invoice")
            composeRule.onNodeWithTag("callback_preset_15m").assertIsDisplayed()
            composeRule.onNodeWithTag("callback_preset_1h").assertIsDisplayed()
            composeRule.onNodeWithTag("callback_preset_tonight").assertIsDisplayed()
            composeRule.onNodeWithTag("callback_preset_custom").performClick()
            composeRule.onNodeWithTag("callback_custom_minutes_input").assertIsDisplayed()
            composeRule.onNodeWithTag("callback_add_calendar_button").assertIsDisplayed()
            composeRule.onNodeWithTag("callback_preset_1h").performClick()
            composeRule.onNodeWithTag("callback_reminder_save_button").performClick()
        }

        assertNotNull(scheduledCall)
        assertEquals("9876543210", scheduledCall!!.first)
        assertEquals("Call back about invoice", scheduledCall!!.second)
        assertTrue(scheduledCall!!.third > now + 45L * 60_000L)

        // Active reminders section now visible with Call / Snooze / Done actions
        composeRule.onNodeWithTag("recents_active_reminders_section").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_reminder_item_55").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_reminder_snooze_55").performClick()
        assertEquals(55L, snoozedId)
        composeRule.onNodeWithTag("recents_reminder_call_55").performClick()
        assertEquals("9876543210", calledNumber)
        assertEquals(55L, completedId)
    }

    @Test
    fun `Feature 4, 3, and 7 ContactsScreen, CreateEditContactDialog, and ContactDetailSheet support TTL, reminders, and cadence`() {
        val futureExpiry = System.currentTimeMillis() + 24L * 3_600_000L
        val tempContact = PhoneContact(
            id = -101L,
            displayName = "Temp Electrician",
            phones = listOf(ContactPhone("+919811110000")),
            isLocalOnly = true,
            expiresAtMillis = futureExpiry,
        )
        val permContact = PhoneContact(
            id = -102L,
            displayName = "Permanent Alice",
            phones = listOf(ContactPhone("+14155550101")),
            isLocalOnly = true,
            expiresAtMillis = null,
        )
        val recentCalls = listOf(
            CallLogEntry(
                id = 9L,
                number = "+919811110000",
                type = CallDirectionType.INCOMING,
                timestampMillis = System.currentTimeMillis() - 10_000L,
                note = "Bring spare switch",
            )
        )

        var mode by mutableStateOf("list_and_create")
        var showCreateDialog by mutableStateOf(true)
        var savedExpiry: Long? = null
        var selectedCadence by mutableStateOf(StayInTouchCadence.OFF)
        var scheduledReminderNote: String? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                when (mode) {
                    "list_and_create" -> {
                        ContactsScreen(
                            contacts = listOf(tempContact, permContact),
                            sortOrder = ContactSortOrder.FIRST_NAME,
                            onCreateContact = {},
                            onOpenContactDetail = {},
                            onCallNumber = {},
                        )
                        if (showCreateDialog) {
                            CreateEditContactDialog(
                                onDismiss = { showCreateDialog = false },
                                onSave = { _, _, _, _, _ -> showCreateDialog = false },
                                onSaveWithExpiry = { _, _, _, _, _, exp ->
                                    savedExpiry = exp
                                    showCreateDialog = false
                                },
                            )
                        }
                    }

                    "detail" -> {
                        ContactDetailSheet(
                            contact = tempContact,
                            recentCalls = recentCalls,
                            isBlocked = false,
                            onDismiss = {},
                            onToggleFavorite = {},
                            onCallNumber = {},
                            onMessageNumber = {},
                            onEdit = {},
                            onBlockOrUnblock = {},
                            onDelete = {},
                            onScheduleReminder = { _, _, note, _ -> scheduledReminderNote = note },
                            stayInTouchCadence = selectedCadence,
                            onSelectStayInTouchCadence = { selectedCadence = it },
                        )
                    }
                }
            }
        }

        // CreateEditContactDialog TTL chips
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("contact_ttl_permanent").assertIsSelected()
            composeRule.onNodeWithTag("contact_ttl_3d").assertIsDisplayed()
            composeRule.onNodeWithTag("contact_ttl_7d").assertIsDisplayed()
            composeRule.onNodeWithTag("contact_ttl_24h").performClick()

            composeRule.onNode(hasAnyAncestor(isDialog()) and hasSetTextAction() and hasText("Name"))
                .performTextInput("Temp Electrician")
            composeRule.onNode(hasAnyAncestor(isDialog()) and hasSetTextAction() and hasText("Phone number"))
                .performTextInput("+919811110000")
            composeRule.onNode(hasAnyAncestor(isDialog()) and hasText("Save")).performClick()
        }
        assertNotNull(savedExpiry)
        assertTrue(savedExpiry!! > System.currentTimeMillis() + 20L * 3_600_000L)

        // Contact list expiry badge appears only on temporary contact
        composeRule.waitForIdle()
        composeRule.onNode(
            hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        ).performScrollToNode(hasText("Temp Electrician"))
        composeRule.onNodeWithTag("contact_expiry_badge_-101", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("contact_expiry_badge_-102", useUnmergedTree = true).assertDoesNotExist()

        // ContactDetailSheet expiry badge + stay-in-touch cadence + reminder button prefilled with note
        mode = "detail"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contact_detail_expiry_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("contact_stay_in_touch_row").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("contact_cadence_chip_off").assertIsSelected()
        composeRule.onNodeWithTag("contact_cadence_chip_7").assertIsDisplayed()
        composeRule.onNodeWithTag("contact_cadence_chip_30").assertIsDisplayed()
        composeRule.onNodeWithTag("contact_cadence_chip_14").performScrollTo().performClick()
        assertEquals(StayInTouchCadence.EVERY_14_DAYS, selectedCadence)

        composeRule.onNodeWithTag("contact_remind_button").performScrollTo().performClick()
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("callback_reminder_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("callback_reminder_note_input").assertTextContains("Bring spare switch")
            composeRule.onNodeWithTag("callback_reminder_save_button").performClick()
        }
        assertEquals("Bring spare switch", scheduledReminderNote)
    }

    @Test
    fun `Feature 4 BlockedNumbersScreen and SmartSeriesBlockerDialog support timed rule TTL while keeping Tab 0 and standalone JSON export intact`() {
        val futureExpiry = System.currentTimeMillis() + 3_600_000L
        val timedRule = BlockRule(
            id = 11L,
            rawPattern = "+919899*",
            normalizedPattern = "+919899*",
            kind = RuleKind.WILDCARD,
            label = "Temp filter",
            expiresAtMillis = futureExpiry,
        )
        val permRule = BlockRule(
            id = 12L,
            rawPattern = "+1800*",
            normalizedPattern = "+1800*",
            kind = RuleKind.WILDCARD,
            label = "Permanent",
            expiresAtMillis = null,
        )

        var addedWithExpiry: Triple<String, String, Long?>? = null
        var smartBlockerWithExpiry: Triple<String, String, Long?>? = null
        var showSmartBlocker by mutableStateOf(false)

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                BlockedNumbersScreen(
                    rules = listOf(timedRule, permRule),
                    blockedLogs = emptyList(),
                    settings = AppSettings(),
                    isDefaultDialer = true,
                    isCallScreeningHeld = true,
                    prefillPattern = null,
                    onConsumePrefillPattern = {},
                    onRequestDefaultDialer = {},
                    onRequestCallScreeningRole = {},
                    onToggleBlockUnknown = {},
                    onToggleAllowContactsBypass = {},
                    onAddRule = { p, l ->
                        AddRuleResult.Success(BlockRule(1L, p, p, RuleKind.WILDCARD, l))
                    },
                    onUpdateRule = { id, p, l, e ->
                        AddRuleResult.Success(BlockRule(id, p, p, RuleKind.WILDCARD, l, enabled = e))
                    },
                    onToggleRule = { _, _ -> },
                    onDeleteRule = {},
                    onClearBlockedHistory = {},
                    onEvaluateTestNumber = { _, _ -> BlockDecision.Allowed },
                    onExportRulesToUri = { Result.success(2) },
                    onImportRulesFromUri = { Result.success(BlockedNumbersRepository.ImportResult(0, 0, 0)) },
                    onBack = {},
                    onAddRuleWithExpiry = { p, l, exp ->
                        addedWithExpiry = Triple(p, l, exp)
                        AddRuleResult.Success(BlockRule(20L, p, p, RuleKind.WILDCARD, l, expiresAtMillis = exp))
                    },
                )
                if (showSmartBlocker) {
                    SmartSeriesBlockerDialog(
                        rawNumber = "+911409123456",
                        callLogs = emptyList(),
                        contacts = emptyList(),
                        defaultCountryIso = "IN",
                        onDismiss = { showSmartBlocker = false },
                        onSaveRule = { p, l -> AddRuleResult.Success(BlockRule(1L, p, p, RuleKind.EXACT, l)) },
                        onSaveRuleWithExpiry = { p, l, exp ->
                            smartBlockerWithExpiry = Triple(p, l, exp)
                            AddRuleResult.Success(BlockRule(21L, p, p, RuleKind.EXACT, l, expiresAtMillis = exp))
                        },
                    )
                }
            }
        }

        // Tab 0 preserves standalone rules export/import controls + rule rows + timed rule badge
        composeRule.onNodeWithContentDescription("Export rules to file").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Import rules from file").assertIsDisplayed()
        val verticalListMatcher = hasScrollAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        composeRule.onNode(verticalListMatcher).performScrollToNode(hasText("Blocked numbers & patterns"))
        composeRule.onNodeWithText("Blocked numbers & patterns").assertIsDisplayed()
        composeRule.onNode(verticalListMatcher).performScrollToNode(hasTestTag("block_rule_expiry_badge_11"))
        composeRule.onNodeWithTag("block_rule_expiry_badge_11").assertIsDisplayed()
        composeRule.onNodeWithTag("block_rule_expiry_badge_12").assertDoesNotExist()

        // AddOrEditBlockRuleDialog TTL chips
        withShortDialogIdleTimeout {
            composeRule.onNodeWithContentDescription("Add blocking rule").performClick()
            composeRule.onNodeWithTag("block_rule_ttl_permanent").assertIsSelected()
            composeRule.onNodeWithTag("block_rule_ttl_24h").assertIsDisplayed()
            composeRule.onNodeWithTag("block_rule_ttl_7d").assertIsDisplayed()
            composeRule.onNodeWithTag("block_rule_ttl_1h").performClick()
            composeRule.onNode(hasAnyAncestor(isDialog()) and hasText("Number or * / ? pattern"))
                .performTextReplacement("+91140*")
            composeRule.onNode(hasAnyAncestor(isDialog()) and hasText("Block")).performClick()
        }
        assertNotNull(addedWithExpiry)
        assertEquals("+91140*", addedWithExpiry!!.first)
        assertNotNull(addedWithExpiry!!.third)

        // SmartSeriesBlockerDialog TTL chips
        showSmartBlocker = true
        composeRule.waitForIdle()
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("smart_blocker_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("smart_blocker_ttl_permanent").assertIsSelected()
            composeRule.onNodeWithTag("smart_blocker_ttl_1h").assertIsDisplayed()
            composeRule.onNodeWithTag("smart_blocker_ttl_24h").assertIsDisplayed()
            composeRule.onNodeWithTag("smart_blocker_ttl_7d").performClick()
            composeRule.onNodeWithTag("smart_blocker_confirm_button").performClick()
        }
        assertNotNull(smartBlockerWithExpiry)
        assertNotNull(smartBlockerWithExpiry!!.third)
    }

    @Test
    fun `Feature 7 FavoritesScreen displays overdue badges and cadence picker, CallInsightsScreen renders analytics, and MainPhoneScreen navigates to Call Insights`() {
        val fav1 = PhoneContact(1L, "Mom", listOf(ContactPhone("+919876543210")), isFavorite = true)
        val fav2 = PhoneContact(2L, "Dad", listOf(ContactPhone("+919820417392")), isFavorite = true)
        val statuses = mapOf(
            1L to StayInTouchStatus(
                cadence = StayInTouchCadence.EVERY_7_DAYS,
                lastContactedMillis = 1_000L,
                daysSinceLastCall = 9,
                isOverdue = true,
            ),
            2L to StayInTouchStatus(
                cadence = StayInTouchCadence.EVERY_14_DAYS,
                lastContactedMillis = 1_000L,
                daysSinceLastCall = 2,
                isOverdue = false,
            ),
        )

        var pickedCadence by mutableStateOf<Pair<Long, StayInTouchCadence>?>(null)
        var screenMode by mutableStateOf("favorites")
        var calledFromInsights by mutableStateOf<String?>(null)
        var backFromInsights by mutableStateOf(false)

        val report = CallInsightsReport(
            totalCalls = 5,
            totalTalkSeconds = 600L,
            totalBlockedOrSpam = 2,
            simMetrics = listOf(
                SimCallMetrics("SIM 1 - Jio", 3, 2, 1, 0, 420L),
                SimCallMetrics("SIM 2 - Airtel", 2, 1, 0, 1, 180L),
            ),
            topContacts = listOf(
                TopContactTalkStat("Mom", "+919876543210", 3, 420L),
            ),
            spamByPattern = listOf(PatternSpamCount("+91140*", 2)),
            spamByHour = listOf(HourSpamCount(14, 2)),
        )

        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val vm = MainViewModel(app)

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                when (screenMode) {
                    "favorites" -> FavoritesScreen(
                        contacts = listOf(fav1, fav2),
                        frequentContacts = emptyList(),
                        onCallNumber = {},
                        onToggleFavorite = {},
                        onOpenContactDetail = {},
                        stayInTouchStatuses = statuses,
                        onSelectStayInTouchCadence = { contact, cadence ->
                            pickedCadence = contact.id to cadence
                        },
                    )

                    "insights" -> CallInsightsScreen(
                        report = report,
                        onCallNumber = { calledFromInsights = it },
                        onBack = { backFromInsights = true },
                    )

                    "main" -> MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }
        }

        // FavoritesScreen overdue badge + cadence dialog
        composeRule.onNodeWithTag("favorite_overdue_badge_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("9d ago", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_overdue_badge_2", useUnmergedTree = true).assertDoesNotExist()

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("favorite_cadence_button_1").performClick()
            composeRule.onNodeWithTag("favorite_cadence_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("favorite_cadence_option_off").assertIsDisplayed()
            composeRule.onNodeWithTag("favorite_cadence_option_14").assertIsDisplayed()
            composeRule.onNodeWithTag("favorite_cadence_option_30").assertIsDisplayed()
            composeRule.onNodeWithTag("favorite_cadence_option_7").performClick()
        }
        assertEquals(1L to StayInTouchCadence.EVERY_7_DAYS, pickedCadence)

        // CallInsightsScreen sections & interaction
        screenMode = "insights"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("call_insights_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("insights_sim_section").assertIsDisplayed()
        composeRule.onNodeWithText("SIM 1 - Jio").assertIsDisplayed()
        composeRule.onNodeWithText("SIM 2 - Airtel").assertIsDisplayed()
        composeRule.onNodeWithTag("insights_spam_section").assertIsDisplayed()
        composeRule.onNodeWithText("+91140*").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("insights_top_contacts_section"))
        composeRule.onNodeWithTag("insights_top_contacts_section").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Call Mom").performClick()
        assertEquals("+919876543210", calledFromInsights)
        composeRule.onNodeWithTag("call_insights_back_button").performClick()
        assertTrue(backFromInsights)

        // MainPhoneScreen overflow menu -> Call Insights -> back
        screenMode = "main"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("v${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithTag("menu_call_insights").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("call_insights_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("call_insights_back_button").performClick()
        composeRule.onNodeWithTag("call_insights_screen").assertDoesNotExist()
    }

    @Test
    fun `Feature 5 and 8 SettingsScreen toggles ergonomic switches, opens Call Insights, and exports and imports MyPhone Vault via SAF`() {
        val context = RuntimeEnvironment.getApplication()
        val dbName = "ui_vault_test_${System.nanoTime()}.db"
        val dbHelper = AppDatabaseHelper(context, dbName = dbName)
        val dsFile = File(context.filesDir, "ui_vault_settings_${System.nanoTime()}.preferences_pb")
        val exportFile = File(context.cacheDir, "ui_vault_export_${System.nanoTime()}.json")

        try {
            val dataStore = PreferenceDataStoreFactory.create { dsFile }
            val settingsRepo = SettingsRepository(context, dataStore)
            val spamRepo = SpamReputationRepository(dbHelper, settingsRepo)
            val blockedRepo = BlockedNumbersRepository(context, dbHelper, settingsRepo, spamRepo)
            val contactsRepo = ContactsRepository(context, dbHelper)
            val ivrRepo = IvrShortcutsRepository(dbHelper)
            val callNotesRepo = CallNotesRepository(dbHelper)
            val speedDialRepo = SpeedDialRepository(dbHelper)
            val preferredSimRepo = PreferredSimRepository(dbHelper)
            val stayInTouchRepo = StayInTouchRepository(dbHelper)
            val remindersRepo = CallbackRemindersRepository(dbHelper)
            val vaultRepo = VaultBackupRepository(
                settingsRepository = settingsRepo,
                blockedNumbersRepository = blockedRepo,
                ivrShortcutsRepository = ivrRepo,
                callNotesRepository = callNotesRepo,
                speedDialRepository = speedDialRepo,
                preferredSimRepository = preferredSimRepo,
                spamReputationRepository = spamRepo,
                stayInTouchRepository = stayInTouchRepo,
                callbackRemindersRepository = remindersRepo,
                contactsRepository = contactsRepo,
            )

            blockedRepo.addRule("+91140*", "Telemarketer")
            speedDialRepo.assign(2, "+919876543210", "Home")

            var settings by mutableStateOf(AppSettings())
            var insightsOpened = false
            val launchedIntents = mutableListOf<Intent>()
            var nextResultCode = Activity.RESULT_OK
            var nextUri: Uri? = Uri.fromFile(exportFile)

            val fakeOwner = object : ActivityResultRegistryOwner {
                override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?,
                    ) {
                        launchedIntents += contract.createIntent(context, input)
                        val dataIntent = nextUri?.let { Intent().setData(it) }
                        dispatchResult(requestCode, nextResultCode, dataIntent)
                    }
                }
            }

            composeRule.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides fakeOwner) {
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
                            onSetVibrateOnCallConnected = { enabled ->
                                settings = settings.copy(vibrateOnCallConnected = enabled)
                            },
                            onSetAutoSpeakerWhenFlat = { enabled ->
                                settings = settings.copy(autoSpeakerWhenFlatEnabled = enabled)
                            },
                            onOpenCallInsights = { insightsOpened = true },
                            onExportVaultToUri = { uri -> vaultRepo.exportVaultToUri(context.contentResolver, uri) },
                            onImportVaultFromUri = { uri -> vaultRepo.importVaultFromUri(context.contentResolver, uri) },
                        )
                    }
                }
            }

            // Feature 5 switches
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_vibrate_connected_switch"))
            composeRule.onNodeWithTag("settings_vibrate_connected_switch").assertIsOn().performClick()
            assertFalse(settings.vibrateOnCallConnected)

            composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_auto_speaker_flat_switch"))
            composeRule.onNodeWithTag("settings_auto_speaker_flat_switch").assertIsOff().performClick()
            assertTrue(settings.autoSpeakerWhenFlatEnabled)

            // Feature 7 navigation row
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_call_insights_row"))
            composeRule.onNodeWithTag("settings_call_insights_row").performClick()
            assertTrue(insightsOpened)

            // Feature 8 SAF Vault export & import via unified Google Drive Backup & Restore Hub
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_google_drive_backup_hub_row"))
            composeRule.onNodeWithTag("settings_google_drive_backup_hub_row").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drive_hub_encrypt_switch").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drive_hub_save_saf_button").performScrollTo()
            composeRule.mainClock.autoAdvance = false

            nextResultCode = Activity.RESULT_OK
            nextUri = Uri.fromFile(exportFile)
            composeRule.onNodeWithTag("drive_hub_save_saf_button").performClick()
            composeRule.mainClock.advanceTimeBy(250L)

            assertEquals(Intent.ACTION_CREATE_DOCUMENT, launchedIntents.last().action)
            val launchedTitle = launchedIntents.last().getStringExtra(Intent.EXTRA_TITLE).orEmpty()
            assertTrue("Expected timestamped .json filename, got $launchedTitle", launchedTitle.endsWith(".json"))
            assertTrue(exportFile.exists() && exportFile.length() > 0L)
            composeRule.onNodeWithText("Saved MyPhone Vault (2 items)").assertIsDisplayed()
            composeRule.mainClock.advanceTimeBy(5_000L)

            // Clear rules & speed dials, then import back via SAF OpenDocument
            composeRule.runOnIdle {
                blockedRepo.getRulesSnapshot().forEach { blockedRepo.deleteRule(it.id) }
                speedDialRepo.clear(2)
            }
            composeRule.mainClock.autoAdvance = true
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_google_drive_backup_hub_row"))
            composeRule.onNodeWithTag("settings_google_drive_backup_hub_row").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drive_hub_restore_button").performScrollTo()
            composeRule.mainClock.autoAdvance = false
            nextResultCode = Activity.RESULT_OK
            nextUri = Uri.fromFile(exportFile)
            composeRule.onNodeWithTag("drive_hub_restore_button").performClick()
            composeRule.mainClock.advanceTimeBy(250L)

            assertEquals(Intent.ACTION_OPEN_DOCUMENT, launchedIntents.last().action)
            composeRule.onNodeWithText("Restored MyPhone Vault (2 items)").assertIsDisplayed()
            assertEquals(1, blockedRepo.getRulesSnapshot().size)
            assertEquals("+919876543210", speedDialRepo.getSpeedDialsSnapshot()[2]?.phoneNumber)
        } finally {
            composeRule.mainClock.autoAdvance = true
            exportFile.delete()
            dbHelper.close()
            context.deleteDatabase(dbName)
            dsFile.delete()
        }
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
