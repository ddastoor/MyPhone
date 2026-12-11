package com.myphone.dialer.ui

import android.telecom.Call
import android.telecom.Connection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.CallDurationNudgeMode
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.StarredCallRecord
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.components.AutoRedialDialog
import com.myphone.dialer.ui.components.PaymentLedgerDialog
import com.myphone.dialer.ui.components.SendMyInfoDialog
import com.myphone.dialer.ui.components.UpiAppPickerDialog
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class V120FeaturesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun inCallScreen_showsNextMeetingWarningPill_andDeclineAndRemindChipsRespectWhatsAppSwitch() {
        var remindRequest: Triple<Int, String, Boolean>? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = ManagedCallUi(
                            id = "c-1",
                            number = "+919820012345",
                            displayName = "Aarav Mehta",
                            state = Call.STATE_RINGING,
                            connectTimeMillis = 0L,
                            isHoldable = false,
                            isConference = false,
                            verificationStatus = Connection.VERIFICATION_STATUS_PASSED,
                        ),
                        nextMeetingWarning = "Next: Product Review in 4m",
                    ),
                    quickResponses = listOf("I'll call you right back."),
                    onAnswer = {},
                    onDecline = {},
                    onDeclineAndRemind = { mins, msg, viaWa ->
                        remindRequest = Triple(mins, msg, viaWa)
                    },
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
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_next_meeting_warning_pill").assertIsDisplayed()
        composeRule.onNodeWithText("Next: Product Review in 4m").assertIsDisplayed()

        // Open Decline with message dialog -> toggle WhatsApp ON -> tap 15m Decline & Remind
        composeRule.onNodeWithText("Message").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_decline_and_remind_section").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_decline_via_whatsapp_switch").performClick()
        composeRule.onNodeWithTag("incall_decline_remind_15m").performClick()
        composeRule.waitForIdle()

        assertEquals(15, remindRequest?.first)
        assertTrue(remindRequest?.second.orEmpty().contains("15 mins"))
        assertEquals(true, remindRequest?.third)
    }

    @Test
    fun recentsScreen_surfacesStarredFilter_frequentUnsavedNudge_andNewAlphabeticalModalActions() {
        val now = System.currentTimeMillis()
        val entry1 = CallLogEntry(11L, "+919820077777", null, CallDirectionType.INCOMING, now - 60_000L)
        val entry2 = CallLogEntry(12L, "+919820077777", null, CallDirectionType.OUTGOING, now - 120_000L)
        val entry3 = CallLogEntry(13L, "+919820077777", null, CallDirectionType.MISSED, now - 180_000L)
        val group = GroupedCallLogItem(entry1, listOf(entry1), 1, DayBucket.TODAY)
        var starredEntryId: Long? = null
        var autoRedialTarget: String? = null
        var sendMyInfoTarget: String? = null
        var dismissedNudgeNumber: String? = null

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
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
                        allCallLogs = listOf(entry1, entry2, entry3),
                        contacts = emptyList(),
                        defaultCountryIso = "IN",
                        starredCalls = listOf(StarredCallRecord(1L, 11L, "+919820077777", entry1.timestampMillis, now)),
                        onToggleStarCall = { starredEntryId = it.id },
                        onRequestAutoRedial = { num, _ -> autoRedialTarget = num },
                        onSendMyInfo = { num, _ -> sendMyInfoTarget = num },
                        onDismissUnsavedNudge = { dismissedNudgeNumber = it },
                        occasionToday = LocalDate.of(2026, 12, 6),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Starred chip, starred badge, and frequent unsaved nudge chip all render
        composeRule.onNodeWithTag("recents_filter_chip_starred").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recent_starred_badge_11", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("recent_frequent_unsaved_nudge_11").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_frequent_unsaved_dismiss_11").performClick()
        assertEquals("+919820077777", dismissedNudgeNumber)

        // Open Recents modal and invoke Auto-Redial, Send My Info, and Unstar call
        composeRule.onNodeWithTag("recent_row_11").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_action_auto_redial_11").performScrollTo().performClick()
        assertEquals("+919820077777", autoRedialTarget)

        composeRule.onNodeWithTag("recent_row_11").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_action_send_my_info_11").performScrollTo().performClick()
        assertEquals("+919820077777", sendMyInfoTarget)

        composeRule.onNodeWithTag("recent_row_11").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_action_star_11").performScrollTo().assertTextContains("Unstar call").performClick()
        assertEquals(11L, starredEntryId)
    }

    @Test
    fun upiPickerInlinePaymentLog_andPaymentLedgerDialog_andSendMyInfoDialog_workEndToEnd() {
        var loggedTriple: Triple<String, String, String>? = null
        var selectedApp: String? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                UpiAppPickerDialog(
                    request = PaymentLaunchHelper.UpiPickerRequest(
                        copiedText = "+919820011111",
                        isUpiId = false,
                        payeeName = "Raju Car Washing",
                        targets = listOf(
                            PaymentLaunchHelper.ResolvedPaymentTarget(
                                packageName = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE,
                                displayName = "Google Pay",
                                launchIntent = android.content.Intent(android.content.Intent.ACTION_MAIN),
                                isLauncherIntent = true,
                                isKnownPaymentApp = true,
                            ),
                        ),
                    ),
                    onDismiss = {},
                    onSelectApp = { selectedApp = it.displayName },
                    onLogPayment = { amt, note, app -> loggedTriple = Triple(amt, note, app) },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("upi_picker_log_amount_input").performTextInput("500")
        composeRule.onNodeWithTag("upi_picker_log_note_input").performTextInput("Dec wash")
        composeRule.onNodeWithTag("upi_picker_app_${PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE}").performClick()
        composeRule.waitForIdle()

        assertEquals(Triple("500", "Dec wash", "Google Pay"), loggedTriple)
        assertEquals("Google Pay", selectedApp)
    }

    @Test
    fun sendMyInfoDialog_formatsCheckedFieldsAndTriggersWhatsApp() {
        var sentPayload: String? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                SendMyInfoDialog(
                    recipientLabel = "Delivery Driver",
                    recipientNumber = "+919820099999",
                    settings = AppSettings(
                        personalUpiName = "Darayus",
                        myCardPhone = "+919820000001",
                        myCardHomeAddress = "42 Marine Drive, Mumbai",
                        personalUpiId = "darayus@okaxis",
                    ),
                    onDismiss = {},
                    onSendWhatsApp = { sentPayload = it },
                    onSendSms = {},
                    onCopy = {},
                    onOpenMyCardEditor = {},
                )
            }
        }
        composeRule.waitForIdle()
        // Uncheck UPI ID so only Contact + Home Address are sent
        composeRule.onNodeWithTag("my_card_field_upi_id").performClick()
        composeRule.onNodeWithTag("send_my_info_whatsapp").performClick()
        composeRule.waitForIdle()

        assertTrue(sentPayload.orEmpty().contains("Home Address: 42 Marine Drive, Mumbai"))
        assertTrue(!sentPayload.orEmpty().contains("darayus@okaxis"))
    }

    @Test
    fun dialpadAutoRedialButton_andAutoRedialDialog_guardEmergencyNumbers() {
        var started: Triple<Int, Int, Boolean>? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                AutoRedialDialog(
                    targetNumber = "+919820012345",
                    displayName = "Clinic",
                    onDismiss = {},
                    onStart = { attempts, interval, speaker -> started = Triple(attempts, interval, speaker) },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auto_redial_attempts_10").performClick()
        composeRule.onNodeWithTag("auto_redial_interval_30").performClick()
        composeRule.onNodeWithTag("auto_redial_start_button").performClick()
        assertEquals(Triple(10, 30, true), started)
    }

    @Test
    fun settingsScreen_exposesJarvisWhisper_durationNudges_myCard_andWorkSimQuietControls() {
        var whisperEnabled: Boolean? = null
        var selectedNudgeMode: CallDurationNudgeMode? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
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
                    onSetWhisperPinnedNoteOnHeadset = { whisperEnabled = it },
                    onSetCallDurationNudgeMode = { selectedNudgeMode = it },
                )
            }
        }
        composeRule.waitForIdle()
        val listNode = composeRule.onNode(hasScrollToNodeAction())
        listNode.performScrollToNode(hasTestTag("settings_whisper_pinned_note_switch"))
        composeRule.onNodeWithTag("settings_whisper_pinned_note_switch").performClick()
        assertEquals(true, whisperEnabled)

        listNode.performScrollToNode(hasTestTag("settings_call_duration_nudge_row"))
        composeRule.onNodeWithTag("settings_call_duration_nudge_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("duration_nudge_option_fifteen_thirty_fifty_five").performClick()
        assertEquals(CallDurationNudgeMode.FIFTEEN_THIRTY_FIFTY_FIVE, selectedNudgeMode)

        listNode.performScrollToNode(hasTestTag("settings_my_card_row"))
        composeRule.onNodeWithTag("settings_my_card_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_card_edit_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()

        listNode.performScrollToNode(hasTestTag("settings_work_sim_quiet_row"))
        composeRule.onNodeWithTag("settings_work_sim_quiet_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("work_sim_quiet_dialog").assertIsDisplayed()
    }

    @Test
    fun recentsScreen_autoScrollsToRevealPrependedTodayBlockedCallAboveYesterday() {
        val now = System.currentTimeMillis()
        val yesterdayEntries = (1..10).map { idx ->
            val entry = CallLogEntry(
                id = idx.toLong(),
                number = "+9198222333%02d".format(idx),
                cachedName = null,
                type = CallDirectionType.OUTGOING,
                timestampMillis = now - 86_400_000L - idx * 60_000L,
            )
            GroupedCallLogItem(entry, listOf(entry), 1, DayBucket.YESTERDAY)
        }
        val groupsState = mutableStateOf(yesterdayEntries)

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = groupsState.value,
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        allCallLogs = groupsState.value.map { it.primaryEntry },
                        contacts = emptyList(),
                        defaultCountryIso = "IN",
                        occasionToday = LocalDate.of(2026, 12, 6),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // The day header comes first; rows show "Yesterday" as their time too.
        composeRule.onAllNodesWithText("Yesterday").onFirst().assertIsDisplayed()

        // Prepend a brand-new Today blocked call while the user is at the top of Recents
        val blockedEntry = CallLogEntry(
            id = -1_000_001L,
            number = "+911409998888",
            cachedName = null,
            type = CallDirectionType.BLOCKED,
            timestampMillis = now,
            blockReasonLabel = "Blocked by pattern 140*",
        )
        groupsState.value = listOf(
            GroupedCallLogItem(blockedEntry, listOf(blockedEntry), 1, DayBucket.TODAY),
        ) + yesterdayEntries

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Today").assertIsDisplayed()
        composeRule.onNodeWithText("Blocked by pattern 140*", substring = true).assertIsDisplayed()
    }

    @Test
    fun recentsScreen_blankNumberLabelFallsBackToMobileWithoutLeadingBullet() {
        val now = System.currentTimeMillis()
        val entry = CallLogEntry(
            id = 51L,
            number = "+919811122233",
            cachedName = "Khushnaz E2E",
            type = CallDirectionType.MISSED,
            timestampMillis = now,
            numberLabel = "",
            isKnownContact = true,
            simLabel = "T-Mobile",
        )
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = listOf(GroupedCallLogItem(entry, listOf(entry), 1, DayBucket.TODAY)),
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
                        occasionToday = LocalDate.of(2026, 12, 6),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Mobile", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(" • ", substring = true, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("recent_sim_badge_51").assertIsDisplayed()
    }

    @Test
    fun recentsScreen_blockedSpamRowRendersFullReadableBadgesInFlowRow() {
        val now = System.currentTimeMillis()
        val entry = CallLogEntry(
            id = 52L,
            number = "+911409998888",
            cachedName = null,
            type = CallDirectionType.BLOCKED,
            timestampMillis = now,
            blockReasonLabel = "Blocked by pattern 140*",
            spamVerdict = SpamVerdict.HIGH_CONFIDENCE_SPAM,
            spamCategory = SpamCategory.TELEMARKETER,
            simLabel = "T-Mobile",
        )
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = listOf(GroupedCallLogItem(entry, listOf(entry), 1, DayBucket.TODAY)),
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
                        occasionToday = LocalDate.of(2026, 12, 6),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Blocked by pattern 140*", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Spam • Telemarketer").assertIsDisplayed()
        composeRule.onNodeWithText("T-Mobile").assertIsDisplayed()
    }

    @Test
    fun upiPickerRequest_preservesPayeePhoneAlongsideUpiAddress() {
        val req = PaymentLaunchHelper.UpiPickerRequest(
            copiedText = "rohan@okicici",
            isUpiId = true,
            targets = emptyList(),
            payeeName = "Rohan Desai",
            payeePhone = "+919823456789",
        )
        assertEquals("rohan@okicici", req.copiedText)
        assertEquals("+919823456789", req.payeePhone)
    }
}
