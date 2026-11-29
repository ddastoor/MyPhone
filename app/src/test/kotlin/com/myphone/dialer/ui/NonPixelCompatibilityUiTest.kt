package com.myphone.dialer.ui

import android.telecom.Call
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.SimAccountOption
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

        composeRule.onNodeWithText("Search contacts & places").assertIsDisplayed()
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
}
