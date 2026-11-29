package com.myphone.dialer.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.telecom.Call
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.theme.GoogleSurfaceDark
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pixel-level Robolectric Native Graphics tests verifying the rendered call screen root surface
 * displays a genuine off-white background (never black or dark navy) across incoming, outgoing,
 * active, hold, IVR keypad, and ended states—even when the app theme is set to Dark.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InCallScreenPixelRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var hostView: View? = null

    @Test
    fun `incoming call states render genuine off-white background pixels in dark theme`() {
        var currentState by mutableStateOf(callUiState(Call.STATE_RINGING, "Mom"))
        setInCallContent { currentState }

        assertRenderedRootPixelsAreOffWhite("incoming STATE_RINGING")

        currentState = callUiState(Call.STATE_SIMULATED_RINGING, "Mom")
        composeRule.waitForIdle()
        assertRenderedRootPixelsAreOffWhite("incoming STATE_SIMULATED_RINGING")
    }

    @Test
    fun `outgoing call states render genuine off-white background pixels in dark theme`() {
        var currentState by mutableStateOf(callUiState(Call.STATE_DIALING, "Alex Mercer"))
        setInCallContent { currentState }

        assertRenderedRootPixelsAreOffWhite("outgoing STATE_DIALING")

        currentState = callUiState(Call.STATE_CONNECTING, "Alex Mercer")
        composeRule.waitForIdle()
        assertRenderedRootPixelsAreOffWhite("outgoing STATE_CONNECTING")
    }

    @Test
    fun `active, holding, IVR keypad, and ended states render genuine off-white background pixels in dark theme`() {
        var currentState by mutableStateOf(callUiState(Call.STATE_ACTIVE, "Bank Support"))
        setInCallContent { currentState }

        // Active
        assertRenderedRootPixelsAreOffWhite("active")

        // IVR keypad open on active call
        composeRule.onNodeWithTag("incall_action_keypad").performClick()
        composeRule.onNodeWithTag("incall_ivr_keypad").assertIsDisplayed()
        assertRenderedRootPixelsAreOffWhite("ivr_keypad")

        // Holding
        currentState = callUiState(Call.STATE_HOLDING, "Bank Support")
        composeRule.waitForIdle()
        assertRenderedRootPixelsAreOffWhite("holding")

        // Ended
        currentState = InCallUiState(primaryCall = null)
        composeRule.waitForIdle()
        assertRenderedRootPixelsAreOffWhite("ended")
    }

    private fun setInCallContent(stateProvider: () -> InCallUiState) {
        composeRule.setContent {
            hostView = LocalView.current
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                InCallScreen(
                    state = stateProvider(),
                    quickResponses = listOf("I'll call you right back."),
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
        composeRule.waitForIdle()
    }

    private fun callUiState(callState: Int, displayName: String?) = InCallUiState(
        primaryCall = ManagedCallUi(
            id = "pixel-$callState",
            number = "+14155550101",
            displayName = displayName,
            state = callState,
            connectTimeMillis = if (callState == Call.STATE_ACTIVE) System.currentTimeMillis() - 15_000L else 0L,
            isHoldable = true,
            isConference = false,
            verificationStatus = 0,
        ),
        elapsedSeconds = 15L,
    )

    private fun assertRenderedRootPixelsAreOffWhite(label: String) {
        composeRule.onNodeWithTag("incall_screen_root").assertIsDisplayed()

        val sampledColors = mutableMapOf<String, Color>()
        composeRule.runOnUiThread {
            val view = requireNotNull(hostView) { "Host Compose view was not attached" }
            assertTrue("$label host view must have non-trivial size", view.width >= 200 && view.height >= 400)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                // Outer 24dp x 20dp padding border around incall_screen_root is unobstructed background gradient
                val sampleCoords = listOf(
                    "top-left" to (4 to 4),
                    "top-right" to ((bitmap.width - 5) to 4),
                    "mid-left" to (4 to (bitmap.height / 2)),
                    "mid-right" to ((bitmap.width - 5) to (bitmap.height / 2)),
                    "bottom-left" to (4 to (bitmap.height - 5)),
                    "bottom-right" to ((bitmap.width - 5) to (bitmap.height - 5)),
                )
                sampleCoords.forEach { (posName, coord) ->
                    val color = Color(bitmap.getPixel(coord.first, coord.second))
                    assertOffWhiteRenderedPixel(color, "$label[$posName]")
                    sampledColors[posName] = color
                }
            } finally {
                bitmap.recycle()
            }
        }

        val topLum = sampledColors.getValue("top-left").luminance()
        val bottomLum = sampledColors.getValue("bottom-left").luminance()
        assertTrue(
            "$label top pixel luminance ($topLum) must be >= bottom pixel luminance ($bottomLum)",
            topLum >= bottomLum,
        )
    }

    private fun assertOffWhiteRenderedPixel(color: Color, label: String) {
        val lum = color.luminance()
        assertTrue("$label must be opaque, alpha was ${color.alpha}", color.alpha >= 0.99f)
        assertTrue(
            "$label must render off-white (luminance in 0.85..0.99), was lum=$lum color=$color",
            lum in 0.85f..0.99f,
        )
        assertTrue(
            "$label RGB channels must be off-white (R>=0.88, G>=0.90, B>=0.93), was $color",
            color.red >= 0.88f && color.green >= 0.90f && color.blue >= 0.93f,
        )
        assertNotEquals("$label must not be black", Color.Black, color)
        assertNotEquals("$label must not be GoogleSurfaceDark #131314", GoogleSurfaceDark, color)
        assertNotEquals("$label must not be dark navy #0E1A2B", Color(0xFF0E1A2B), color)
    }
}
