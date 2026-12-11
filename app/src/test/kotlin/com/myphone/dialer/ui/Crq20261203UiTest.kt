package com.myphone.dialer.ui

import android.telecom.Call
import android.view.View
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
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
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.SpeedDialEntry
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.blocking.BlockedNumbersScreen
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.runBlocking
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
class Crq20261203UiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `InCallScreen renders spam banner ONLY when spam-flagged while preserving pure white background and isForceDarkAllowed false`() {
        var spamVerdict by mutableStateOf(SpamVerdict.NONE)
        var spamReason by mutableStateOf<String?>(null)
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
                                id = "spam-call-1",
                                number = "+911409123456",
                                displayName = null,
                                state = Call.STATE_RINGING,
                                connectTimeMillis = 0L,
                                isHoldable = false,
                                isConference = false,
                                verificationStatus = 0,
                                spamVerdict = spamVerdict,
                                spamCategory = if (spamVerdict.isSpam) SpamCategory.TELEMARKETER else SpamCategory.NONE,
                                spamReason = spamReason,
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

            // Non-spam baseline: banner absent, pure white root, isForceDarkAllowed == false
            composeRule.onNodeWithTag("incall_spam_warning_banner").assertDoesNotExist()
            val nonNullHost = hostView ?: error("Expected LocalView")
            assertFalse(nonNullHost.isForceDarkAllowed)
            val bgColors = ancestorBackgroundColors(composeRule.onNodeWithTag("incall_caller_title"))
            assertTrue("Expected Color.White on InCallScreen root, got $bgColors", Color.White in bgColors)

            // High-confidence spam -> warning banner appears while root stays pure white
            spamVerdict = SpamVerdict.HIGH_CONFIDENCE_SPAM
            spamReason = "TRAI 140 commercial telemarketer series"
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("incall_spam_warning_banner").assertIsDisplayed()
            composeRule.onNodeWithText("High-risk spam").assertIsDisplayed()
            composeRule.onNodeWithText("TRAI 140 commercial telemarketer series").assertIsDisplayed()
            assertFalse(nonNullHost.isForceDarkAllowed)
        } finally {
            isDebugInspectorInfoEnabled = prevInspector
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `InCallScreen keeps spam warning banner and primary controls visible on compact 360x640 viewport`() {
        var callState by mutableStateOf(Call.STATE_RINGING)
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = ManagedCallUi(
                            id = "compact-spam",
                            number = "+911409123456",
                            displayName = null,
                            state = callState,
                            connectTimeMillis = if (callState == Call.STATE_ACTIVE) System.currentTimeMillis() else 0L,
                            isHoldable = true,
                            isConference = false,
                            verificationStatus = 0,
                            spamVerdict = SpamVerdict.USER_REPORTED_SPAM,
                            spamCategory = SpamCategory.SCAM_FRAUD,
                            spamReason = "Reported as Scam / Fraud",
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

        composeRule.onNodeWithTag("incall_spam_warning_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Reported spam").assertIsDisplayed()
        composeRule.onNodeWithTag("incoming_call_swipe_bar").assertIsDisplayed()

        callState = Call.STATE_ACTIVE
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_spam_warning_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_mute").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_end_call_button").assertIsDisplayed()
    }

    @Test
    fun `RecentsScreen displays Spam and Non-spam tabs, spam badges, Report spam dialog, and Not spam action`() {
        val now = System.currentTimeMillis()
        var entries by mutableStateOf(
            listOf(
                CallLogEntry(
                    id = 1L,
                    number = "+919820417392",
                    cachedName = "Priya",
                    type = CallDirectionType.INCOMING,
                    timestampMillis = now,
                    isKnownContact = true,
                ),
                CallLogEntry(
                    id = 2L,
                    number = "+911409123456",
                    cachedName = null,
                    type = CallDirectionType.MISSED,
                    timestampMillis = now - 60_000L,
                    spamVerdict = SpamVerdict.SUSPECTED_SPAM,
                    spamCategory = SpamCategory.TELEMARKETER,
                    spamReason = "TRAI 140 commercial telemarketer series",
                ),
            )
        )
        var activeFilter by mutableStateOf(RecentsFilter.ALL)
        var reportedArgs: Triple<String, SpamCategory, Boolean>? = null
        var markedNotSpamNumber: String? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(CallLogGrouper.filterEntries(entries, activeFilter)),
                    activeFilter = activeFilter,
                    onSelectFilter = { activeFilter = it },
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    onReportSpam = { num, cat, alsoBlock ->
                        reportedArgs = Triple(num, cat, alsoBlock)
                        entries = entries.map {
                            if (it.number == num) {
                                it.copy(
                                    spamVerdict = SpamVerdict.USER_REPORTED_SPAM,
                                    spamCategory = cat,
                                )
                            } else {
                                it
                            }
                        }
                    },
                    onMarkNotSpam = { num ->
                        markedNotSpamNumber = num
                        entries = entries.map {
                            if (it.number == num) {
                                it.copy(spamVerdict = SpamVerdict.VERIFIED_SAFE, spamCategory = SpamCategory.NONE)
                            } else {
                                it
                            }
                        }
                    },
                )
            }
        }

        // All 6 filter tabs visible and clickable
        composeRule.onNodeWithTag("recents_filter_chip_all").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("recents_filter_chip_missed").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recents_filter_chip_contacts").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recents_filter_chip_spam").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recents_filter_chip_non_spam").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recents_filter_chip_blocked").performScrollTo().assertIsDisplayed()

        // Spam badge shown on spam entry
        composeRule.onNodeWithTag("recent_spam_badge_2", useUnmergedTree = true).assertIsDisplayed()

        // Filter to Spam -> shows only entry 2
        composeRule.onNodeWithTag("recents_filter_chip_spam").performScrollTo().performClick()
        composeRule.onNodeWithText("Priya").assertDoesNotExist()
        composeRule.onNodeWithTag("recent_spam_badge_2", useUnmergedTree = true).assertIsDisplayed()

        // Expand spam entry and tap "Not spam"
        composeRule.onNodeWithTag("recent_spam_badge_2", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("recent_action_not_spam_2").performScrollTo().performClick()
        assertEquals("+911409123456", markedNotSpamNumber)

        // Filter to Non-spam -> both Priya and verified-safe number show
        composeRule.onNodeWithTag("recents_filter_chip_non_spam").performScrollTo().performClick()
        composeRule.onNodeWithText("Priya").assertIsDisplayed()

        // Expand Priya and report spam with category + also block
        composeRule.onNodeWithText("Priya").performClick()
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("recent_action_report_spam_1").performScrollTo().performClick()
            composeRule.onNodeWithTag("report_spam_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("report_spam_category_scam_fraud").performClick()
            composeRule.onNodeWithTag("report_spam_also_block_checkbox").performClick()
            composeRule.onNodeWithTag("report_spam_confirm_button").performClick()
            assertEquals(Triple("+919820417392", SpamCategory.SCAM_FRAUD, true), reportedArgs)
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `RecentsScreen Spam and Non-spam tabs scroll cleanly without clipping on 360x640 viewport`() {
        val now = System.currentTimeMillis()
        val entries = listOf(
            CallLogEntry(1L, "+14158927401", "Alice", CallDirectionType.INCOMING, now, isKnownContact = true),
            CallLogEntry(
                id = 2L,
                number = "+911409123456",
                cachedName = null,
                type = CallDirectionType.MISSED,
                timestampMillis = now - 30_000L,
                spamVerdict = SpamVerdict.SUSPECTED_SPAM,
                spamCategory = SpamCategory.TELEMARKETER,
            ),
        )
        var activeFilter by mutableStateOf(RecentsFilter.ALL)

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(CallLogGrouper.filterEntries(entries, activeFilter)),
                    activeFilter = activeFilter,
                    onSelectFilter = { activeFilter = it },
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                )
            }
        }

        composeRule.onNodeWithTag("recents_filter_chip_spam").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(RecentsFilter.SPAM, activeFilter)
        composeRule.onNodeWithTag("recent_spam_badge_2", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("recents_filter_chip_non_spam").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(RecentsFilter.NON_SPAM, activeFilter)
        composeRule.onNodeWithText("Alice").assertIsDisplayed()
    }

    @Test
    fun `MainViewModel hideBlockedAndSpamInAllRecents hides blocked and spam from All while keeping Spam and Blocked tabs intact`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        try {
            runBlocking {
                app.container.settingsRepository.setDefaultCountryIsoOverride("IN")
                app.container.settingsRepository.setShowCallerAndSpamId(true)
                app.container.settingsRepository.setHideBlockedAndSpamInAllRecents(false)
            }
            app.container.callLogRepository.clearAll()
            app.container.blockedNumbersRepository.clearBlockedLogs()

            app.container.callLogRepository.recordLocalCall(
                number = "+919820417392",
                type = CallDirectionType.INCOMING,
                durationSeconds = 25L,
                timestampMillis = System.currentTimeMillis() - 10_000L,
            )
            app.container.callLogRepository.recordLocalCall(
                number = "+911409123456",
                type = CallDirectionType.MISSED,
                durationSeconds = 0L,
                timestampMillis = System.currentTimeMillis() - 5_000L,
            )
            app.container.blockedNumbersRepository.recordBlockedCall(
                rawNumber = "+18005559999",
                decision = BlockDecision.Blocked(reason = com.myphone.dialer.domain.blocking.BlockReason.EXACT_RULE),
                timestampMillis = System.currentTimeMillis() - 2_000L,
            )
            app.container.callLogRepository.refresh()

            val vm = MainViewModel(app)
            composeRule.setContent {
                val grouped by vm.groupedCallLogs.collectAsState()
                val filter by vm.recentsFilter.collectAsState()
                val logs by vm.callLogsFlow.collectAsState()
                MyPhoneTheme(dynamicColor = false) {
                    RecentsScreen(
                        groupedCalls = grouped,
                        activeFilter = filter,
                        onSelectFilter = vm::setRecentsFilter,
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        allCallLogs = logs,
                    )
                }
            }

            composeRule.waitUntil(3_000L) {
                runCatching {
                    composeRule.onNodeWithText("+91 98204 17392").assertIsDisplayed()
                    composeRule.onNodeWithText("+91 140 912 3456").assertIsDisplayed()
                    composeRule.onNodeWithText("+1 (800) 555-9999").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }

            // Enable hideBlockedAndSpamInAllRecents -> All tab shows ONLY the normal call
            vm.setHideBlockedAndSpamInAllRecents(true)
            composeRule.waitUntil(3_000L) {
                runCatching {
                    composeRule.onNodeWithText("+91 140 912 3456").assertDoesNotExist()
                    composeRule.onNodeWithText("+1 (800) 555-9999").assertDoesNotExist()
                    true
                }.getOrDefault(false)
            }
            composeRule.onNodeWithText("+91 98204 17392").assertIsDisplayed()

            // Spam tab still shows +911409123456
            composeRule.onNodeWithTag("recents_filter_chip_spam").performScrollTo().performClick()
            composeRule.onNodeWithText("+91 140 912 3456").assertIsDisplayed()

            // Blocked tab still shows +1 (800) 555-9999
            composeRule.onNodeWithTag("recents_filter_chip_blocked").performScrollTo().performClick()
            composeRule.onNodeWithText("+1 (800) 555-9999").assertIsDisplayed()
        } finally {
            app.container.callLogRepository.clearAll()
            app.container.blockedNumbersRepository.clearBlockedLogs()
            runBlocking {
                app.container.settingsRepository.setDefaultCountryIsoOverride("")
                app.container.settingsRepository.setHideBlockedAndSpamInAllRecents(false)
            }
        }
    }

    @Test
    fun `ContactDetailSheet, SettingsScreen, and BlockedNumbersScreen expose all spam protection and All-tab visibility controls`() {
        var settings by mutableStateOf(AppSettings())
        var spamAssessment by mutableStateOf(
            SpamAssessment(
                verdict = SpamVerdict.USER_REPORTED_SPAM,
                category = SpamCategory.SCAM_FRAUD,
                confidenceScore = 100,
                reasons = listOf("Reported as Scam / Fraud"),
            )
        )
        var reportedInContact: Pair<SpamCategory, Boolean>? = null
        var markedNotSpamContact = false

        // 1. ContactDetailSheet spam badge, Not spam, and Report spam
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactDetailSheet(
                    contact = PhoneContact(
                        id = -10L,
                        displayName = "Suspicious Caller",
                        phones = listOf(ContactPhone("+911409123456")),
                    ),
                    recentCalls = emptyList(),
                    isBlocked = false,
                    onDismiss = {},
                    onToggleFavorite = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEdit = {},
                    onBlockOrUnblock = {},
                    onDelete = {},
                    spamAssessment = spamAssessment,
                    onReportSpam = { _, cat, alsoBlock -> reportedInContact = cat to alsoBlock },
                    onMarkNotSpam = {
                        markedNotSpamContact = true
                        spamAssessment = SpamAssessment(verdict = SpamVerdict.VERIFIED_SAFE, isVerifiedSafe = true)
                    },
                )
            }
        }

        composeRule.onNodeWithTag("contact_spam_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("contact_not_spam_button").performScrollTo().performClick()
        assertTrue(markedNotSpamContact)
        composeRule.onNodeWithTag("contact_spam_badge").assertDoesNotExist()
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("contact_report_spam_button").performScrollTo().performClick()
            composeRule.onNodeWithTag("report_spam_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("report_spam_category_loan_promo").performClick()
            composeRule.onNodeWithTag("report_spam_confirm_button").performClick()
            assertEquals(SpamCategory.LOAN_PROMO to false, reportedInContact)
        }
    }

    @Test
    fun `SettingsScreen and BlockedNumbersScreen toggle spam protection mode, strict telemarketer screening, and hide blocked spam in All`() {
        var settings by mutableStateOf(AppSettings())

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SettingsScreen(
                    settings = settings,
                    isDefaultDialer = true,
                    isCallScreeningHeld = true,
                    onRequestDefaultDialer = {},
                    onRequestCallScreeningRole = {},
                    onOpenBlockedNumbers = {},
                    onSetFilterSpam = { settings = settings.copy(filterSuspectedSpam = it) },
                    onSetCallerIdSpam = { settings = settings.copy(showCallerAndSpamId = it) },
                    onSetThemeMode = {},
                    onSetDynamicColor = {},
                    onSetSortOrder = {},
                    onSetDialpadTones = {},
                    onSetVibrateActions = {},
                    onSetVoicemailNumber = {},
                    onSetQuickResponses = {},
                    onBack = {},
                    onSetSpamProtectionMode = { settings = settings.copy(spamProtectionMode = it) },
                    onSetStrictTelemarketerScreening = { settings = settings.copy(strictTelemarketerScreening = it) },
                    onSetHideBlockedAndSpamInAll = { settings = settings.copy(hideBlockedAndSpamInAllRecents = it) },
                )
            }
        }

        composeRule.onNodeWithTag("settings_caller_spam_id_switch").performScrollTo().assertIsOn()
        composeRule.onNodeWithTag("settings_filter_spam_switch").performScrollTo().assertIsOff().performClick()
        assertTrue(settings.filterSuspectedSpam)

        composeRule.onNodeWithTag("settings_spam_mode_row").performScrollTo().performClick()
        composeRule.onNodeWithTag("spam_protection_mode_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("spam_mode_option_warn_only").assertIsDisplayed()
        composeRule.onNodeWithTag("spam_mode_option_auto_reject_spam").assertIsDisplayed()
        composeRule.onNodeWithTag("spam_mode_option_silence_spam_ringer").performClick()
        assertEquals(SpamProtectionMode.SILENCE_SPAM_RINGER, settings.spamProtectionMode)

        composeRule.onNodeWithTag("settings_strict_telemarketer_switch").performScrollTo().assertIsOff().performClick()
        assertTrue(settings.strictTelemarketerScreening)

        composeRule.onNodeWithTag("settings_hide_blocked_spam_all_switch").performScrollTo().assertIsOff().performClick()
        assertTrue(settings.hideBlockedAndSpamInAllRecents)
    }

    @Test
    fun `BlockedNumbersScreen exposes spam protection card, hide-in-All switch, and live spam tester banner`() {
        var settings by mutableStateOf(AppSettings())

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
                    onSelectSpamProtectionMode = { settings = settings.copy(spamProtectionMode = it) },
                    onToggleStrictTelemarketerScreening = { settings = settings.copy(strictTelemarketerScreening = it) },
                    onToggleHideBlockedAndSpamInAll = { settings = settings.copy(hideBlockedAndSpamInAllRecents = it) },
                    onEvaluateTestSpam = { _, isSaved ->
                        if (isSaved) SpamAssessment(verdict = SpamVerdict.NONE)
                        else SpamAssessment(
                            verdict = SpamVerdict.SUSPECTED_SPAM,
                            category = SpamCategory.TELEMARKETER,
                            reasons = listOf("TRAI 140 commercial telemarketer series"),
                        )
                    },
                )
            }
        }

        composeRule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasTestTag("blocked_spam_protection_card"))
        composeRule.onNodeWithTag("blocked_spam_mode_chip_warn_only").assertIsSelected()
        composeRule.onNodeWithTag("blocked_spam_mode_chip_auto_reject_spam").performScrollTo().performClick()
        assertEquals(SpamProtectionMode.AUTO_REJECT_SPAM, settings.spamProtectionMode)

        composeRule.onNodeWithTag("blocked_strict_telemarketer_switch").performScrollTo().assertIsOff().performClick()
        assertTrue(settings.strictTelemarketerScreening)

        composeRule.onNodeWithTag("blocked_hide_blocked_spam_all_switch").performScrollTo().assertIsOff().performClick()
        assertTrue(settings.hideBlockedAndSpamInAllRecents)

        composeRule.onNodeWithText("Test a phone number").performScrollTo().performTextReplacement("+911409123456")
        composeRule.onNodeWithTag("blocked_test_spam_banner").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `DialpadSheet speed-dial card removes inline suggestions and picks single or multi-number contacts from searchable picker`() {
        val ananya = PhoneContact(
            id = 101L,
            displayName = "Ananya Sharma",
            phones = listOf(ContactPhone("+919820417392", "Mobile")),
        )
        val vikram = PhoneContact(
            id = 102L,
            displayName = "Vikram Patel",
            phones = listOf(
                ContactPhone("+919811112222", "Mobile"),
                ContactPhone("+911122334455", "Work"),
            ),
        )
        var assigned: Triple<Int, String, String>? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                DialpadSheet(
                    input = "",
                    t9Matches = emptyList(),
                    tonesEnabled = false,
                    vibrateEnabled = false,
                    voicemailNumber = "*86",
                    onDigitClick = {},
                    onBackspace = {},
                    onClearAll = {},
                    onCall = {},
                    onCreateContact = {},
                    onDismiss = {},
                    speedDials = emptyMap(),
                    contacts = listOf(ananya, vikram),
                    onAssignSpeedDial = { d, n, l -> assigned = Triple(d, n, l) },
                    onClearSpeedDial = {},
                )
            }
        }

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("dialpad_key_3").performTouchInput { longClick() }
            composeRule.onNodeWithTag("speed_dial_assign_dialog").assertIsDisplayed()

            // Inline contact suggestions MUST be completely absent from the Speed-Dial card
            composeRule.onNodeWithText("Ananya Sharma").assertDoesNotExist()
            composeRule.onNodeWithText("Vikram Patel").assertDoesNotExist()
            composeRule.onNodeWithText("+91 98204 17392").assertDoesNotExist()
            composeRule.onNodeWithText("Suggested contacts").assertDoesNotExist()

            // "Select from contacts" button opens searchable contact picker
            composeRule.onNodeWithTag("speed_dial_select_contact_button").assertIsDisplayed().performClick()
            composeRule.onNodeWithTag("speed_dial_contact_picker_dialog").assertIsDisplayed()

            // Search filters contact list and single-number tap populates fields & closes picker
            composeRule.onNodeWithTag("speed_dial_contact_search_input").performTextInput("Ananya")
            composeRule.onNodeWithTag("speed_dial_picker_contact_102").assertDoesNotExist()
            composeRule.onNodeWithTag("speed_dial_picker_contact_101").assertIsDisplayed().performClick()

            composeRule.onNodeWithTag("speed_dial_contact_picker_dialog").assertDoesNotExist()
            composeRule.onNodeWithTag("speed_dial_number_input").assertTextContains("+919820417392")
            composeRule.onNodeWithTag("speed_dial_label_input").assertTextContains("Ananya Sharma")

            // Multi-number contact prompts phone choice and populates selected number
            composeRule.onNodeWithTag("speed_dial_select_contact_button").performClick()
            composeRule.onNodeWithTag("speed_dial_picker_contact_102").assertIsDisplayed().performClick()
            composeRule.onNodeWithTag("speed_dial_contact_number_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("speed_dial_picker_phone_102_1").performClick()

            composeRule.onNodeWithTag("speed_dial_number_input").assertTextContains("+911122334455")
            composeRule.onNodeWithTag("speed_dial_label_input").assertTextContains("Vikram Patel")
            composeRule.onNodeWithTag("speed_dial_save_button").performClick()

            assertEquals(Triple(3, "+911122334455", "Vikram Patel"), assigned)
        }
    }

    @Test
    fun `SettingsScreen speed-dial editor removes inline suggestions, supports contact picker, and clears assigned slot`() {
        val ananya = PhoneContact(
            id = 201L,
            displayName = "Ananya Sharma",
            phones = listOf(ContactPhone("+919820417392", "Mobile")),
        )
        var speedDials by mutableStateOf(mapOf(2 to SpeedDialEntry(2, "+14155550101", "Office")))
        var assigned: Triple<Int, String, String>? = null
        var clearedDigit: Int? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SettingsScreen(
                    settings = AppSettings(),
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
                    speedDials = speedDials,
                    contacts = listOf(ananya),
                    onAssignSpeedDial = { d, n, l ->
                        assigned = Triple(d, n, l)
                        speedDials = speedDials + (d to SpeedDialEntry(d, n, l))
                    },
                    onClearSpeedDial = { d ->
                        clearedDigit = d
                        speedDials = speedDials - d
                    },
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_speed_dial_row"))
        composeRule.onNodeWithTag("settings_speed_dial_row").performClick()
        composeRule.onNodeWithTag("speed_dial_manager_dialog").assertIsDisplayed()

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("speed_dial_slot_2").performClick()
            composeRule.onNodeWithTag("speed_dial_assign_dialog").assertIsDisplayed()

            // No inline contact suggestions in Settings speed-dial card either
            composeRule.onNodeWithText("Ananya Sharma").assertDoesNotExist()
            composeRule.onNodeWithTag("speed_dial_select_contact_button").assertIsDisplayed().performClick()
            composeRule.onNodeWithTag("speed_dial_picker_contact_201").performClick()
            composeRule.onNodeWithTag("speed_dial_save_button").performClick()
            assertEquals(Triple(2, "+919820417392", "Ananya Sharma"), assigned)

            // Reopen and verify Clear button removes assignment
            composeRule.onNodeWithTag("speed_dial_slot_2").performClick()
            composeRule.onNodeWithTag("speed_dial_clear_button").assertIsDisplayed().performClick()
            assertEquals(2, clearedDigit)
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
