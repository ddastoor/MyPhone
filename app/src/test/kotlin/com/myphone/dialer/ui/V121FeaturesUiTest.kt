package com.myphone.dialer.ui

import android.telecom.Call
import android.telecom.Connection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.FlashOnRingMode
import com.myphone.dialer.data.QuickSnippet
import com.myphone.dialer.data.TalkingPointItem
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.calendar.CalendarCallbackSuggestion
import com.myphone.dialer.domain.calllog.CallInsightsReport
import com.myphone.dialer.domain.calllog.CarrierQualityTier
import com.myphone.dialer.domain.calllog.SimDropMetrics
import com.myphone.dialer.domain.telecom.CallQueueReducer
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.components.CallQueueBanner
import com.myphone.dialer.ui.components.GuestDialerOverlayScreen
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.insights.CallInsightsScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class V121FeaturesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun inCallScreen_showsMaskedSnippetsWithReveal_talkingPointsChecklist_autoMuteChip_andCalendarDecline() {
        var toggledPoint: Pair<Long, Boolean>? = null
        var calRemindAt: Long? = null
        val snippet = QuickSnippet(1L, "GSTIN", "27AABCU9603R1ZM", sensitive = true)
        val point = TalkingPointItem(7L, "+919820012345", "Ask about GST invoice", checked = false)
        val calSuggestion = CalendarCallbackSuggestion("after_current_meeting", "After Product Sync (4:32 PM)", 1_800_000_000_000L)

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
                        autoMuteBannerText = "Auto-muted (conference)",
                    ),
                    quickResponses = listOf("I'll call you right back."),
                    onAnswer = {},
                    onDecline = {},
                    onDeclineAndRemind = { _, _, _ -> },
                    onDeclineAndRemindAt = { ms, _, _ -> calRemindAt = ms },
                    calendarCallbackSuggestions = listOf(calSuggestion),
                    quickSnippets = listOf(snippet),
                    talkingPoints = listOf(point),
                    onToggleTalkingPoint = { id, checked -> toggledPoint = id to checked },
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
        composeRule.onNodeWithTag("incall_auto_mute_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_talking_points_card").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_talking_point_7").performClick()
        assertEquals(7L to true, toggledPoint)

        // Open Quick Reference Snippets -> masked by default -> reveal shows full value
        composeRule.onNodeWithTag("incall_action_snippets").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_snippets_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("••••R1ZM").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_snippet_reveal_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("27AABCU9603R1ZM").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.waitForIdle()

        // Decline with message shows dynamic calendar callback chip
        composeRule.onNodeWithText("Message").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_decline_remind_cal_after_current_meeting").assertIsDisplayed().performClick()
        assertEquals(1_800_000_000_000L, calRemindAt)
    }

    @Test
    fun dialpadSheet_showsOfflineAreaInspector_andConfirmsBeforeDialingPremiumPrefix() {
        var dialed: String? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    DialpadSheet(
                        input = "+88191234567",
                        t9Matches = emptyList(),
                        tonesEnabled = false,
                        vibrateEnabled = false,
                        voicemailNumber = "*86",
                        defaultCountryIso = "IN",
                        onDigitClick = {},
                        onBackspace = {},
                        onClearAll = {},
                        onCall = { dialed = it },
                        onCreateContact = {},
                        onDismiss = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialpad_inspector_chip").assertIsDisplayed()
        composeRule.onNodeWithText("Call").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialpad_premium_warning_dialog").assertIsDisplayed()
        assertEquals(null, dialed)
        composeRule.onNodeWithTag("dialpad_premium_call_anyway").performClick()
        assertEquals("+88191234567", dialed)
    }

    @Test
    fun callInsights_rendersDualSimCallDropAndCarrierQualityCard() {
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    CallInsightsScreen(
                        report = CallInsightsReport(
                            totalCalls = 12,
                            totalTalkSeconds = 600L,
                            totalProbableDrops = 1,
                            simDropMetrics = listOf(
                                SimDropMetrics("Jio", 10, 0, 0.0, CarrierQualityTier.EXCELLENT),
                                SimDropMetrics("Airtel", 10, 1, 10.0, CarrierQualityTier.POOR),
                            ),
                        ),
                        onCallNumber = {},
                        onBack = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("insights_call_drop_card").assertIsDisplayed()
        composeRule.onNodeWithText("Excellent").assertIsDisplayed()
        composeRule.onNodeWithText("Poor").assertIsDisplayed()
    }

    @Test
    fun callQueueBanner_triggersCallNextAction() {
        var callNextClicked = false
        val queue = CallQueueReducer.start("Missed Calls", listOf("+919820011223" to "Aarav"))!!

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    CallQueueBanner(
                        state = queue,
                        onCallNext = { callNextClicked = true },
                        onSkip = {},
                        onRemindOneHour = {},
                        onEndQueue = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("call_queue_call_next_button").performClick()
        assertTrue(callNextClicked)
    }

    @Test
    fun guestDialerOverlay_dialsNumberAndRequestsUnlock() {
        var unlockClicked = false
        var guestDialed: String? = null

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                GuestDialerOverlayScreen(
                    onPlaceCall = { guestDialed = it },
                    onRequestUnlock = { unlockClicked = true },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guest_dialer_key_1").performClick()
        composeRule.onNodeWithTag("guest_dialer_key_1").performClick()
        composeRule.onNodeWithTag("guest_dialer_key_2").performClick()
        composeRule.onNodeWithTag("guest_dialer_call_button").performClick()
        assertEquals("112", guestDialed)
        composeRule.onNodeWithTag("guest_dialer_unlock_button").performClick()
        assertTrue(unlockClicked)
    }

    @Test
    fun settingsScreen_exposesV121AutomationAlertsAndPrivacyLockControls() {
        var autoMute = false
        var flashMode: FlashOnRingMode? = null
        var guestClicked = false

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
                    onSetAutoMuteConferenceBridges = { autoMute = it },
                    onSetFlashOnRingMode = { flashMode = it },
                    onEnableGuestDialerMode = { guestClicked = true },
                )
            }
        }
        composeRule.waitForIdle()
        val list = composeRule.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasTestTag("settings_auto_mute_conference_switch"))
        composeRule.onNodeWithTag("settings_auto_mute_conference_switch").performClick()
        assertTrue(autoMute)

        list.performScrollToNode(hasTestTag("settings_flash_on_ring_row"))
        composeRule.onNodeWithTag("settings_flash_on_ring_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("flash_mode_option_vip_only").performClick()
        assertEquals(FlashOnRingMode.VIP_ONLY, flashMode)

        list.performScrollToNode(hasTestTag("settings_guest_dialer_mode_row"))
        composeRule.onNodeWithTag("settings_guest_dialer_mode_row").performClick()
        assertTrue(guestClicked)
    }
}
