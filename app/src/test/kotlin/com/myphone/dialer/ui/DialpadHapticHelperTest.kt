package com.myphone.dialer.ui

import android.content.Context
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.ui.components.DialpadHapticHelper
import com.myphone.dialer.ui.dialpad.DialpadSheet
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DialpadHapticHelperTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun defaultVibrator(): Vibrator =
        context.getSystemService(VibratorManager::class.java).defaultVibrator

    @Test
    fun performKeyTapAndLongPressTriggerVibratorDirectlyWhenEnabledAndSkipWhenDisabled() {
        val vibrator = defaultVibrator()
        val shadow = shadowOf(vibrator)
        shadow.setHasVibrator(true)

        // Disabled -> must not vibrate
        assertFalse(DialpadHapticHelper.performKeyTap(context, view = null, enabled = false))
        assertFalse(shadow.isVibrating)
        assertFalse(DialpadHapticHelper.performLongPress(context, view = null, enabled = false))
        assertFalse(shadow.isVibrating)

        // Enabled -> vibrates directly even with view = null (independent of system touch-feedback toggle)
        assertTrue(DialpadHapticHelper.performKeyTap(context, view = null, enabled = true))
        assertTrue(shadow.isVibrating)

        vibrator.cancel()
        assertFalse(shadow.isVibrating)

        assertTrue(DialpadHapticHelper.performLongPress(context, view = null, enabled = true))
        assertTrue(shadow.isVibrating)
    }

    @Test
    fun dialpadKeyTapRespectsVibrateEnabledSetting() {
        val vibrator = defaultVibrator()
        val shadow = shadowOf(vibrator)
        shadow.setHasVibrator(true)
        vibrator.cancel()

        composeRule.setContent {
            DialpadSheet(
                input = "",
                t9Matches = emptyList(),
                tonesEnabled = false,
                vibrateEnabled = true,
                voicemailNumber = "*86",
                onDigitClick = {},
                onBackspace = {},
                onClearAll = {},
                onCall = {},
                onCreateContact = {},
                onDismiss = {},
            )
        }

        composeRule.onNodeWithTag("dialpad_key_5").performClick()
        assertTrue("Expected dialpad key tap to trigger vibrator when vibrateEnabled=true", shadow.isVibrating)
    }
}
