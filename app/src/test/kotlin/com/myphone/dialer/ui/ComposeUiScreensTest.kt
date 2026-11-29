package com.myphone.dialer.ui

import android.telecom.Call
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.PatternValidationResult
import com.myphone.dialer.domain.blocking.WildcardPhoneMatcher
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.blocking.BlockedNumbersScreen
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class ComposeUiScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `BlockedNumbersScreen renders wildcard rules, toggles rule state, and updates live tester verdict`() {
        val valid = WildcardPhoneMatcher.validateAndNormalizePattern("1800*") as PatternValidationResult.Valid
        val rules = mutableStateListOf(
            BlockRule(
                id = 1L,
                rawPattern = "1800*",
                normalizedPattern = valid.normalizedPattern,
                kind = valid.kind,
                label = "Telemarketers",
                enabled = true,
            )
        )
        val settings = AppSettings()

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                BlockedNumbersScreen(
                    rules = rules,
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
                    onToggleRule = { id, enabled ->
                        val idx = rules.indexOfFirst { it.id == id }
                        if (idx >= 0) rules[idx] = rules[idx].copy(enabled = enabled)
                    },
                    onDeleteRule = {},
                    onClearBlockedHistory = {},
                    onEvaluateTestNumber = { number, isSaved ->
                        CallBlockingEvaluator.evaluate(
                            context = IncomingCallContext(
                                rawHandle = number,
                                isSavedContact = isSaved,
                                defaultCountryIso = "US",
                            ),
                            rules = rules.toList(),
                            settings = settings.toBlockingSettings(),
                        )
                    },
                    onExportRulesJson = { "{}" },
                    onImportRulesJson = { BlockedNumbersRepository.ImportResult(0, 0, 0) },
                    onBack = {},
                )
            }
        }

        // Rule and wildcard badge appear on screen
        composeRule.onNodeWithText("1800*").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("WILDCARD").assertIsDisplayed()

        // Live tester evaluates matching vs non-matching numbers
        composeRule.onNodeWithText("Test a phone number").performScrollTo()
        composeRule.onNodeWithText("Test a phone number").performTextReplacement("+18005559999")
        composeRule.onNodeWithText("BLOCKED — wildcard pattern (1800*)").assertIsDisplayed()

        composeRule.onNodeWithText("Test a phone number").performTextReplacement("+14155550101")
        composeRule.onNodeWithText("ALLOWED — this call would ring normally").assertIsDisplayed()

        // Switch to Blocked calls tab and verify empty state
        composeRule.onNodeWithText("Blocked calls (0)").performClick()
        composeRule.onNodeWithText("No blocked calls recorded").assertIsDisplayed()
    }

    @Test
    fun `MainPhoneScreen displays Google Phone tabs, search bar, and default phone banner`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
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

        composeRule.onNodeWithText("Search contacts & places").assertIsDisplayed()
        composeRule.onNodeWithText("v${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        composeRule.onNodeWithText("Set default").assertIsDisplayed()
        composeRule.onNodeWithText("Favorites").assertIsDisplayed()
        composeRule.onNodeWithText("Recents").assertIsDisplayed()
        composeRule.onAllNodesWithText("Contacts").assertCountEquals(2)
        composeRule.onNodeWithText("Voicemail").assertIsDisplayed()
    }

    @Test
    fun `DialpadSheet enters digits and enables Call button on Pixel 7 viewport`() {
        var calledNumber: String? = null
        composeRule.setContent {
            var input by mutableStateOf("")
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
                )
            }
        }

        composeRule.onNodeWithText("8").performClick()
        composeRule.onNodeWithText("0").performClick()
        composeRule.onNodeWithText("0").performClick()

        composeRule.onNodeWithText("800").assertIsDisplayed()
        composeRule.onNodeWithText("Call").assertIsEnabled().performClick()
        assertEquals("800", calledNumber)
    }

    private fun ringingCallState() = InCallUiState(
        primaryCall = ManagedCallUi(
            id = "ring1",
            number = "+14155550101",
            displayName = "Mom",
            state = Call.STATE_RINGING,
            connectTimeMillis = 0L,
            isHoldable = false,
            isConference = false,
            verificationStatus = 0,
        )
    )

    @Test
    fun `tapping or short-brushing incoming call bar never answers or declines`() {
        var answered = 0
        var declined = 0
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = ringingCallState(),
                    quickResponses = listOf("I'll call you right back."),
                    onAnswer = { answered++ },
                    onDecline = { declined++ },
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

        // Single taps anywhere on the swipe bar must NOT pick up or decline
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performClick()
        composeRule.onNodeWithText("Answer").performClick()
        composeRule.onNodeWithText("Decline").performClick()

        // Short pocket horizontal brush and vertical rub must NOT pick up or decline
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            down(center)
            moveBy(Offset(35f, 0f))
            up()
        }
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            swipeUp()
        }

        assertEquals(0, answered)
        assertEquals(0, declined)
    }

    @Test
    fun `swiping left to right answers incoming call and right to left declines`() {
        var answered = 0
        var declined = 0
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = ringingCallState(),
                    quickResponses = listOf("I'll call you right back."),
                    onAnswer = { answered++ },
                    onDecline = { declined++ },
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

        // Full left-to-right swipe across bar answers
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            swipeRight()
        }
        assertEquals(1, answered)
        assertEquals(0, declined)

        // Dragging specifically from center puck to right edge also answers
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            down(center)
            moveTo(Offset(right - 8f, centerY))
            up()
        }
        assertEquals(2, answered)
        assertEquals(0, declined)

        // Full right-to-left swipe declines
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            swipeLeft()
        }
        assertEquals(2, answered)
        assertEquals(1, declined)
    }

    @Test
    fun `declining with quick SMS message still works alongside swipe bar`() {
        var declinedMsg: String? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = ringingCallState(),
                    quickResponses = listOf("I'll call you right back."),
                    onAnswer = {},
                    onDecline = { msg -> declinedMsg = msg },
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

        composeRule.onNodeWithText("Message").performClick()
        composeRule.onNodeWithText("I'll call you right back.").performClick()
        assertEquals("I'll call you right back.", declinedMsg)
    }
}
