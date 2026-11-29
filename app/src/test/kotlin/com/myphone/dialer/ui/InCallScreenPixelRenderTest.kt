package com.myphone.dialer.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Looper
import android.telecom.Call
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.SimAccountOption
import com.myphone.dialer.ui.incall.InCallActivity
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.theme.GoogleSurfaceDark
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pixel-level Robolectric Native Graphics tests verifying the rendered call screen root surface
 * displays a genuine pure white `#FFFFFF` background (never black or dark navy) across incoming,
 * outgoing, active, hold, IVR keypad, and ended states—even when the app theme is set to Dark,
 * and that `LocalView.current.isForceDarkAllowed == false`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InCallScreenPixelRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var hostView: View? = null

    @Test
    fun `incoming call states render pure white background pixels in dark theme`() {
        var currentState by mutableStateOf(callUiState(Call.STATE_RINGING, "Mom"))
        setInCallContent { currentState }

        assertRenderedRootPixelsArePureWhite("incoming STATE_RINGING")

        currentState = callUiState(Call.STATE_SIMULATED_RINGING, "Mom")
        composeRule.waitForIdle()
        assertRenderedRootPixelsArePureWhite("incoming STATE_SIMULATED_RINGING")
    }

    @Test
    fun `outgoing call states render pure white background pixels in dark theme`() {
        var currentState by mutableStateOf(callUiState(Call.STATE_DIALING, "Alex Mercer"))
        setInCallContent { currentState }

        assertRenderedRootPixelsArePureWhite("outgoing STATE_DIALING")

        currentState = callUiState(Call.STATE_CONNECTING, "Alex Mercer")
        composeRule.waitForIdle()
        assertRenderedRootPixelsArePureWhite("outgoing STATE_CONNECTING")

        currentState = callUiState(Call.STATE_SELECT_PHONE_ACCOUNT, "Alex Mercer")
        composeRule.waitForIdle()
        assertRenderedRootPixelsArePureWhite("outgoing STATE_SELECT_PHONE_ACCOUNT")

        currentState = callUiState(Call.STATE_SELECT_PHONE_ACCOUNT, "Alex Mercer").copy(
            pendingSimAccounts = listOf(
                SimAccountOption(index = 0, label = "SIM 1", description = "+14155550001"),
                SimAccountOption(index = 1, label = "SIM 2", description = "+14155550002"),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Choose SIM for this call").assertIsDisplayed()
        assertRenderedRootPixelsArePureWhite("outgoing STATE_SELECT_PHONE_ACCOUNT Dual-SIM")
    }

    @Test
    fun `active, holding, IVR keypad, and ended states render pure white background pixels in dark theme`() {
        var currentState by mutableStateOf(callUiState(Call.STATE_ACTIVE, "Bank Support"))
        setInCallContent { currentState }

        // Active
        assertRenderedRootPixelsArePureWhite("active")

        // IVR keypad open on active call
        composeRule.onNodeWithTag("incall_action_keypad").performClick()
        composeRule.onNodeWithTag("incall_ivr_keypad").assertIsDisplayed()
        assertRenderedRootPixelsArePureWhite("ivr_keypad")

        composeRule.onNodeWithTag("incall_hide_keypad_button").performClick()
        composeRule.onNodeWithTag("incall_action_keypad").assertIsDisplayed()

        // Holding
        currentState = callUiState(Call.STATE_HOLDING, "Bank Support")
        composeRule.waitForIdle()
        assertRenderedRootPixelsArePureWhite("holding")

        // Ended
        currentState = InCallUiState(primaryCall = null)
        composeRule.waitForIdle()
        assertRenderedRootPixelsArePureWhite("ended")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h914dp-night-xxhdpi")
    fun `InCallActivity renders pure white pixels for incoming and outgoing calls in night mode with dark user setting`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        runBlocking {
            withTimeout(5_000L) {
                app.container.settingsRepository.setThemeMode(ThemeMode.DARK)
                app.container.settingsRepository.setDynamicColorEnabled(true)
                app.container.settingsRepository.settingsFlow.first {
                    it.themeMode == ThemeMode.DARK && it.dynamicColorEnabled
                }
            }
        }

        val uiStateField = CallManager::class.java.getDeclaredField("_uiState").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val mutableCallUiState = uiStateField.get(CallManager) as MutableStateFlow<InCallUiState>
        val previousUiState = mutableCallUiState.value

        var controller: org.robolectric.android.controller.ActivityController<InCallActivity>? = null
        try {
            mutableCallUiState.value = callUiState(Call.STATE_RINGING, "Dinshaw - Work Phone")
            controller = Robolectric.buildActivity(InCallActivity::class.java).setup()
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            val activity = controller.get()
            assertFalse("InCallActivity must remain active while incoming call is present", activity.isFinishing)
            val decorView = activity.window.decorView
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse("InCallActivity decorView.isForceDarkAllowed must be false", decorView.isForceDarkAllowed)
            }
            val composeHost = findViewByClassNameContains(decorView, "AndroidComposeView")
            assertNotNull("InCallActivity must host an AndroidComposeView", composeHost)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse("InCallActivity LocalView.current.isForceDarkAllowed must be false", composeHost!!.isForceDarkAllowed)
            }

            assertPureWhiteViewPixels(decorView, "InCallActivity night incoming STATE_RINGING", checkInteriorMargins = true)

            mutableCallUiState.value = callUiState(Call.STATE_DIALING, "Khushnaz")
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            assertFalse("InCallActivity must remain active while outgoing call is present", activity.isFinishing)

            assertPureWhiteViewPixels(decorView, "InCallActivity night outgoing STATE_DIALING", checkInteriorMargins = true)
        } finally {
            controller?.pause()?.stop()?.destroy()
            mutableCallUiState.value = previousUiState
            runBlocking {
                withTimeout(5_000L) {
                    app.container.settingsRepository.setThemeMode(ThemeMode.SYSTEM)
                    app.container.settingsRepository.setDynamicColorEnabled(true)
                }
            }
        }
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

    private fun assertRenderedRootPixelsArePureWhite(label: String) {
        composeRule.onNodeWithTag("incall_screen_root").assertIsDisplayed()

        composeRule.runOnUiThread {
            val view = requireNotNull(hostView) { "Host Compose view was not attached" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse(
                    "$label LocalView.current.isForceDarkAllowed must be false",
                    view.isForceDarkAllowed,
                )
            }
            assertTrue("$label host view must have non-trivial size", view.width >= 200 && view.height >= 400)
            assertPureWhiteViewPixels(view, label)
        }
    }

    private fun assertPureWhiteViewPixels(
        view: View,
        label: String,
        checkInteriorMargins: Boolean = false,
    ) {
        assertTrue("$label view must have non-trivial size", view.width >= 200 && view.height >= 400)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(bitmap))
            val sampleCoords = buildList {
                add("top-left" to (4 to 4))
                add("top-right" to ((bitmap.width - 5) to 4))
                add("mid-left" to (4 to (bitmap.height / 2)))
                add("mid-right" to ((bitmap.width - 5) to (bitmap.height / 2)))
                add("bottom-left" to (4 to (bitmap.height - 5)))
                add("bottom-right" to ((bitmap.width - 5) to (bitmap.height - 5)))
                if (checkInteriorMargins) {
                    add("interior-upper-left" to (20 to (bitmap.height / 3)))
                    add("interior-upper-right" to ((bitmap.width - 21) to (bitmap.height / 3)))
                    add("interior-lower-left" to (20 to ((bitmap.height * 2) / 3)))
                    add("interior-lower-right" to ((bitmap.width - 21) to ((bitmap.height * 2) / 3)))
                }
            }
            sampleCoords.forEach { (posName, coord) ->
                val color = Color(bitmap.getPixel(coord.first, coord.second))
                assertPureWhiteRenderedPixel(color, "$label[$posName]")
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun assertPureWhiteRenderedPixel(color: Color, label: String) {
        val lum = color.luminance()
        assertTrue("$label must be opaque, alpha was ${color.alpha}", color.alpha >= 0.99f)
        assertTrue(
            "$label must render pure white (luminance >= 0.98), was lum=$lum color=$color",
            lum >= 0.98f,
        )
        assertTrue(
            "$label RGB channels must be pure white (R>=0.99, G>=0.99, B>=0.99), was $color",
            color.red >= 0.99f && color.green >= 0.99f && color.blue >= 0.99f,
        )
        assertEquals("$label must render exact pure white #FFFFFF", Color.White, color)
        assertNotEquals("$label must not be black", Color.Black, color)
        assertNotEquals("$label must not be GoogleSurfaceDark #131314", GoogleSurfaceDark, color)
        assertNotEquals("$label must not be inverted dark navy #101926", Color(0xFF101926), color)
        assertNotEquals("$label must not be dark navy #0E1A2B", Color(0xFF0E1A2B), color)
    }

    private fun findViewByClassNameContains(root: View, nameFragment: String): View? {
        if (root.javaClass.name.contains(nameFragment)) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findViewByClassNameContains(root.getChildAt(i), nameFragment)?.let { return it }
            }
        }
        return null
    }
}
