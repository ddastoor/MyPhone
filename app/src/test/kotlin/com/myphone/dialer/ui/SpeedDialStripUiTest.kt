package com.myphone.dialer.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.myphone.dialer.data.SpeedDialEntry
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp")
class SpeedDialStripUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleSpeedDials = mapOf(
        2 to SpeedDialEntry(digit = 2, phoneNumber = "+919820011111", displayLabel = "Mom"),
        3 to SpeedDialEntry(digit = 3, phoneNumber = "+919820022222", displayLabel = "Office"),
        4 to SpeedDialEntry(digit = 4, phoneNumber = "+919820033333", displayLabel = "Aban"),
    )

    @Test
    fun speedDialStripShowsWhenIdleHidesWhenTypingAndCallsOnTapOrKeypadLongPress() {
        var input by mutableStateOf("")
        val calledNumbers = mutableListOf<String>()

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
                    onCall = { calledNumbers.add(it) },
                    onCreateContact = {},
                    onDismiss = {},
                    speedDials = sampleSpeedDials,
                    onAssignSpeedDial = { _, _, _ -> },
                    onClearSpeedDial = {},
                )
            }
        }

        // Visible when idle with assigned speed dials
        composeRule.onNodeWithTag("dialpad_speed_dial_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_speed_dial_pill_2").assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_speed_dial_pill_3").assertIsDisplayed()
        composeRule.onNodeWithText("Mom").assertIsDisplayed()
        composeRule.onNodeWithText("Office").assertIsDisplayed()

        // 1-tap pill calls immediately
        composeRule.onNodeWithTag("dialpad_speed_dial_pill_2").performClick()
        assertEquals(listOf("+919820011111"), calledNumbers)

        // Long-pressing keypad digit 3 STILL calls speed dial 3 directly
        composeRule.onNodeWithTag("dialpad_key_3").performTouchInput { longClick() }
        assertEquals(listOf("+919820011111", "+919820022222"), calledNumbers)

        // Typing a digit hides the strip immediately
        composeRule.runOnIdle { input = "9" }
        composeRule.onNodeWithTag("dialpad_speed_dial_strip").assertDoesNotExist()
    }

    @Test
    fun speedDialPillLongPressOpensEditDialogAndManageChipOpensFullDirectory() {
        val calledNumbers = mutableListOf<String>()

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
                    onCall = { calledNumbers.add(it) },
                    onCreateContact = {},
                    onDismiss = {},
                    speedDials = sampleSpeedDials,
                    onAssignSpeedDial = { _, _, _ -> },
                    onClearSpeedDial = {},
                )
            }
        }

        // Long-press pill 2 opens SpeedDialAssignDialog for slot 2
        composeRule.onNodeWithTag("dialpad_speed_dial_pill_2").performTouchInput { longClick() }
        composeRule.onNodeWithTag("speed_dial_assign_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Speed dial 2").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()

        // Tap trailing 2–9 chip opens full SpeedDialDirectoryDialog with names + phone numbers
        composeRule.onNodeWithTag("dialpad_speed_dial_manage_chip").performScrollTo().performClick()
        composeRule.onNodeWithTag("speed_dial_directory_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("speed_dial_dir_slot_2").assertIsDisplayed()
        composeRule.onNodeWithTag("speed_dial_dir_slot_3").assertIsDisplayed()
        composeRule.onNodeWithTag("speed_dial_dir_slot_5").performScrollTo().assertIsDisplayed()

        // Tap Call icon on slot 3 inside directory calls Office
        composeRule.onNodeWithTag("speed_dial_dir_call_3").performScrollTo().performClick()
        assertEquals(listOf("+919820022222"), calledNumbers)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp")
    fun speedDialStripFitsCompact360x640ViewportWithoutClippingKeypadOrCallButton() {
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
                    speedDials = sampleSpeedDials,
                    onAssignSpeedDial = { _, _, _ -> },
                    onClearSpeedDial = {},
                )
            }
        }

        composeRule.onNodeWithTag("dialpad_speed_dial_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_key_1").assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_key_0").assertIsDisplayed()
        composeRule.onNodeWithText("Call").assertIsDisplayed()
    }
}
