package com.myphone.dialer.ui

import android.os.Build
import android.telecom.Call
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.SimAccountOption
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.theme.InCallOnBackground
import com.myphone.dialer.ui.theme.InCallStatusAccent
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

/**
 * Verifies compact non-Pixel 16:9 screens (360dp x 640dp) and Dual-SIM InCall UI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
class NonPixelCompatibilityUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `DialpadSheet fits and remains clickable on compact 360x640 non-Pixel screen`() {
        var called: String? = null
        composeRule.setContent {
            var input by remember { mutableStateOf("") }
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
                    onCall = { called = it },
                    onCreateContact = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText("9").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("1").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("1").performClick()
        composeRule.onNodeWithText("Call").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals("911", called)
    }

    @Test
    fun `MainPhoneScreen renders cleanly on compact 360x640 viewport`() {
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

        composeRule.onNodeWithText("Search all & actions").assertIsDisplayed()
        composeRule.onNodeWithText("v${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        composeRule.onNodeWithText("Favorites").assertIsDisplayed()
        composeRule.onNodeWithText("Recents").assertIsDisplayed()
        composeRule.onAllNodesWithText("Contacts").assertCountEquals(2)
        composeRule.onNodeWithText("Voicemail").assertIsDisplayed()
    }

    @Test
    fun `InCallScreen displays Dual-SIM chooser and invokes selection callback`() {
        var selectedSimIdx = -1
        var selectedDefault = false

        val state = InCallUiState(
            primaryCall = ManagedCallUi(
                id = "1",
                number = "+18005550199",
                displayName = null,
                state = Call.STATE_SELECT_PHONE_ACCOUNT,
                connectTimeMillis = 0L,
                isHoldable = false,
                isConference = false,
                verificationStatus = 0,
            ),
            pendingSimAccounts = listOf(
                SimAccountOption(index = 0, label = "SIM 1 - Carrier A", description = "+14155550001"),
                SimAccountOption(index = 1, label = "SIM 2 - Carrier B", description = "+14155550002"),
            ),
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = state,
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
                    onSelectSimAccount = { idx, setDefault ->
                        selectedSimIdx = idx
                        selectedDefault = setDefault
                    },
                    onCancelSimSelection = {},
                )
            }
        }

        composeRule.onNodeWithText("Choose SIM for this call").assertIsDisplayed()
        composeRule.onNodeWithText("SIM 1 - Carrier A").assertIsDisplayed()
        composeRule.onNodeWithText("SIM 2 - Carrier B").assertIsDisplayed().performClick()

        assertEquals(1, selectedSimIdx)
        assertEquals(false, selectedDefault)
    }

    @Test
    fun `InCallScreen IVR keypad keeps Mute and Speaker accessible and emits ordered DTMF tones`() {
        val sentDigits = mutableListOf<Char>()
        var keypadOpenState = false

        val state = InCallUiState(
            primaryCall = ManagedCallUi(
                id = "1",
                number = "+18005550199",
                displayName = "Bank Support",
                state = Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis() - 5000L,
                isHoldable = true,
                isConference = false,
                verificationStatus = 0,
            ),
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = state,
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
                    onPlayDtmf = { sentDigits.add(it) },
                    onKeypadVisibilityChanged = { keypadOpenState = it },
                )
            }
        }

        composeRule.onNodeWithText("Keypad").performClick()
        assertEquals(true, keypadOpenState)

        // Dial-by-name sublabels and concurrent Mute/Audio controls remain visible
        composeRule.onNodeWithText("ABC").assertIsDisplayed()
        composeRule.onNodeWithText("WXYZ").assertIsDisplayed()
        composeRule.onNodeWithText("Mute").assertIsDisplayed()
        composeRule.onNodeWithText("Phone").assertIsDisplayed()

        composeRule.onNodeWithText("1").performClick()
        composeRule.onNodeWithText("2").performClick()
        composeRule.onNodeWithText("#").performClick()

        composeRule.onNodeWithText("12#").assertIsDisplayed()
        assertEquals(listOf('1', '2', '#'), sentDigits)
    }

    @Test
    fun `InCallScreen displays post-dial IVR wait prompt and sends tones on confirmation`() {
        var continued: Boolean? = null

        val state = InCallUiState(
            primaryCall = ManagedCallUi(
                id = "1",
                number = "+18005550199",
                displayName = null,
                state = Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis(),
                isHoldable = true,
                isConference = false,
                verificationStatus = 0,
            ),
            pendingPostDialWait = "1234#",
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = state,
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
                    onContinuePostDial = { continued = it },
                )
            }
        }

        composeRule.onNodeWithText("Send IVR tones?").assertIsDisplayed()
        composeRule.onNodeWithText("Send").performClick()
        assertEquals(true, continued)
    }

    @Test
    fun `DialpadSheet tapping Call when empty populates last outgoing number`() {
        var populated: String? = null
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
                    lastOutgoingNumber = "+14155550199",
                    onPopulateInput = { populated = it },
                )
            }
        }

        composeRule.onNodeWithText("Call").assertIsEnabled().performClick()
        assertEquals("+14155550199", populated)
    }

    @Test
    fun `IncomingCallSwipeBar works on compact 360x640 non-Pixel viewport`() {
        var answered = 0
        val state = InCallUiState(
            primaryCall = ManagedCallUi(
                id = "compact1",
                number = "+18005550199",
                displayName = "Alex",
                state = Call.STATE_RINGING,
                connectTimeMillis = 0L,
                isHoldable = false,
                isConference = false,
                verificationStatus = 0,
            )
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = state,
                    quickResponses = emptyList(),
                    onAnswer = { answered++ },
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

        composeRule.onNodeWithTag("incoming_call_swipe_bar").assertIsDisplayed().performClick()
        assertEquals(0, answered)

        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            swipeRight()
        }
        assertEquals(1, answered)
    }

    @Test
    fun `InCallScreen renders pure white background and clickable controls for outgoing call on compact 360x640 viewport`() {
        var hangUpClicks = 0
        var muteClicks = 0
        var hostView: View? = null
        val state = InCallUiState(
            primaryCall = ManagedCallUi(
                id = "compact-dialing",
                number = "+18005550199",
                displayName = "Alex",
                state = Call.STATE_DIALING,
                connectTimeMillis = 0L,
                isHoldable = true,
                isConference = false,
                verificationStatus = 0,
            )
        )

        withCompactInspector {
            composeRule.setContent {
                hostView = LocalView.current
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = state,
                        quickResponses = emptyList(),
                        onAnswer = {},
                        onDecline = {},
                        onHangUp = { hangUpClicks++ },
                        onToggleMute = { muteClicks++ },
                        onSelectAudioRoute = {},
                        onToggleHold = {},
                        onSwapCalls = {},
                        onMergeCalls = {},
                        onAddCall = {},
                        onPlayDtmf = {},
                    )
                }
            }

            assertCompactRootHasPureWhiteBackground()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse("LocalView.current.isForceDarkAllowed must be false", hostView!!.isForceDarkAllowed)
            }
            assertEquals(
                InCallStatusAccent,
                composeRule.onNodeWithTag("incall_status_label", useUnmergedTree = true).compactTextColor(),
            )
            assertEquals(
                InCallOnBackground,
                composeRule.onNodeWithTag("incall_caller_title", useUnmergedTree = true).compactTextColor(),
            )

            composeRule.onNodeWithTag("incall_action_mute").assertIsDisplayed().performClick()
            composeRule.onNodeWithTag("incall_action_keypad").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_action_audio").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_action_add_call").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_action_hold").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_end_call_button").assertIsDisplayed().performClick()

            assertEquals(1, muteClicks)
            assertEquals(1, hangUpClicks)
        }
    }

    @Test
    fun `InCallScreen renders pure white background for Dual-SIM outgoing call on compact 360x640 viewport`() {
        var hostView: View? = null
        val state = InCallUiState(
            primaryCall = ManagedCallUi(
                id = "compact-sim",
                number = "+18005550199",
                displayName = null,
                state = Call.STATE_SELECT_PHONE_ACCOUNT,
                connectTimeMillis = 0L,
                isHoldable = false,
                isConference = false,
                verificationStatus = 0,
            ),
            pendingSimAccounts = listOf(
                SimAccountOption(index = 0, label = "SIM 1", description = "+14155550001"),
                SimAccountOption(index = 1, label = "SIM 2", description = "+14155550002"),
            ),
        )

        withCompactInspector {
            composeRule.setContent {
                hostView = LocalView.current
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = state,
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

            assertCompactRootHasPureWhiteBackground()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse("LocalView.current.isForceDarkAllowed must be false", hostView!!.isForceDarkAllowed)
            }
            composeRule.onNodeWithText("Choose SIM for this call").assertIsDisplayed()
            assertEquals(
                InCallOnBackground,
                composeRule.onNodeWithText("Choose SIM for this call", useUnmergedTree = true).compactTextColor(),
            )
        }
    }

    @Test
    fun `InCallScreen renders pure white background and swipe bar for incoming call on compact 360x640 viewport in dark theme`() {
        var answered = 0
        var hostView: View? = null
        var incomingState by mutableStateOf(Call.STATE_RINGING)

        withCompactInspector {
            composeRule.setContent {
                hostView = LocalView.current
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = InCallUiState(
                            primaryCall = ManagedCallUi(
                                id = "compact-incoming-$incomingState",
                                number = "+18005550199",
                                displayName = "Dinshaw",
                                state = incomingState,
                                connectTimeMillis = 0L,
                                isHoldable = false,
                                isConference = false,
                                verificationStatus = 0,
                            )
                        ),
                        quickResponses = listOf("Can't talk now."),
                        onAnswer = { answered++ },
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

            listOf(Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING).forEachIndexed { idx, callState ->
                incomingState = callState
                composeRule.waitForIdle()

                assertCompactRootHasPureWhiteBackground()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    assertFalse("LocalView.current.isForceDarkAllowed must be false", hostView!!.isForceDarkAllowed)
                }
                assertEquals(
                    InCallStatusAccent,
                    composeRule.onNodeWithTag("incall_status_label", useUnmergedTree = true).compactTextColor(),
                )
                assertEquals(
                    InCallOnBackground,
                    composeRule.onNodeWithTag("incall_caller_title", useUnmergedTree = true).compactTextColor(),
                )
                composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput { swipeRight() }
                assertEquals(idx + 1, answered)
            }
        }
    }

    private inline fun withCompactInspector(block: () -> Unit) {
        val prev = isDebugInspectorInfoEnabled
        isDebugInspectorInfoEnabled = true
        try {
            block()
        } finally {
            isDebugInspectorInfoEnabled = prev
        }
    }

    private fun SemanticsNodeInteraction.compactTextColor(): Color {
        val results = mutableListOf<TextLayoutResult>()
        val action = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        assertTrue(action.action?.invoke(results) == true && results.isNotEmpty())
        return results.first().layoutInput.style.color
    }

    private fun assertCompactRootHasPureWhiteBackground() {
        val root = composeRule.onNodeWithTag("incall_screen_root").assertIsDisplayed().fetchSemanticsNode()
        val bgModifier = root.layoutInfo.getModifierInfo()
            .mapNotNull { it.modifier as? InspectableValue }
            .firstOrNull { it.nameFallback == "background" }
        assertNotNull("Expected background modifier on incall_screen_root", bgModifier)

        val props = bgModifier!!.inspectableElements.associate { it.name to it.value }
        val brush = props["brush"] as? Brush
        val color = props["color"] as? Color
        assertTrue("Expected Brush or Color on incall_screen_root", brush != null || color != null)

        val resolved = when {
            brush is SolidColor -> brush.value
            brush != null -> throw AssertionError("Expected solid pure white background on incall_screen_root, found $brush")
            else -> color!!
        }
        assertTrue("Expected luminance >= 0.98f, was ${resolved.luminance()}", resolved.luminance() >= 0.98f)
        assertTrue(
            "Expected pure white RGB >= 0.99f, was $resolved",
            resolved.red >= 0.99f && resolved.green >= 0.99f && resolved.blue >= 0.99f,
        )
        assertEquals(Color.White, resolved)
    }
}
