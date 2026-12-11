package com.myphone.dialer.ui

import android.telecom.Call
import android.telecom.Connection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.calllog.BestTimeToReach
import com.myphone.dialer.domain.dialing.WrongNumberCheck
import com.myphone.dialer.telecom.HoldReminder
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.components.BestTimeFollowUpRow
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.dialpad.WrongNumberDialog
import com.myphone.dialer.ui.incall.BatteryStatus
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.incall.LOW_BATTERY_TEXT_MESSAGE
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/** The convenience features on screen: wrong-number dialog, in-call notices, best-time reminder. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class ConvenienceFeaturesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f),
    )

    private fun screenshotPath(fileName: String): String {
        val baseDir = if (File("app/src/test").exists()) File("app/src/test/screenshots") else File("src/test/screenshots")
        baseDir.mkdirs()
        return File(baseDir, fileName).path
    }

    private val mom = PhoneContact(id = 1L, displayName = "Mom", phones = listOf(ContactPhone("+919820417392")))

    private fun dialpad(
        input: String,
        enabled: Boolean,
        onCall: (String) -> Unit,
    ) {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                DialpadSheet(
                    input = input,
                    t9Matches = emptyList(),
                    tonesEnabled = false,
                    vibrateEnabled = false,
                    voicemailNumber = "",
                    onDigitClick = {},
                    onBackspace = {},
                    onClearAll = {},
                    onCall = onCall,
                    onCreateContact = {},
                    onDismiss = {},
                    contacts = listOf(mom),
                    defaultCountryIso = "IN",
                    wrongNumberCheckEnabled = enabled,
                )
            }
        }
    }

    @Test
    fun `typing Mom's number with one wrong digit asks before calling`() {
        val called = mutableListOf<String>()
        dialpad("9820417329", enabled = true) { called += it }
        composeRule.onNodeWithTag("dialpad_call_button").performClick()
        composeRule.onNodeWithTag("wrong_number_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Did you mean Mom?").assertIsDisplayed()
        assertTrue("nothing is dialled until a choice is made", called.isEmpty())

        val callContact = composeRule.onNodeWithTag("wrong_number_call_contact")
        val bounds = callContact.getUnclippedBoundsInRoot()
        assertTrue("button keeps its height", bounds.height >= 47.5.dp)
        assertTrue("button is a wide pill", bounds.width > bounds.height * 2f)
        callContact.performClick()
        assertEquals(listOf("+919820417392"), called)
    }

    @Test
    fun `call anyway dials what was typed, and the check can be switched off`() {
        val called = mutableListOf<String>()
        dialpad("9820417329", enabled = true) { called += it }
        composeRule.onNodeWithTag("dialpad_call_button").performClick()
        composeRule.onNodeWithTag("wrong_number_call_typed").performClick()
        assertEquals(listOf("9820417329"), called)
    }

    @Test
    fun `with the check off the number is dialled straight away`() {
        val called = mutableListOf<String>()
        dialpad("9820417329", enabled = false) { called += it }
        composeRule.onNodeWithTag("dialpad_call_button").performClick()
        assertEquals(listOf("9820417329"), called)
        composeRule.onNodeWithTag("wrong_number_dialog").assertDoesNotExist()
    }

    @Test
    fun wrongNumberDialogScreenshot() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                WrongNumberDialog(
                    typedNumber = "98204 17329",
                    suggestion = WrongNumberCheck.Suggestion("Mom", "+91 98204 17392"),
                    onCallSuggestion = {},
                    onCallTyped = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wrong_number_dialog").captureRoboImage(
            filePath = screenshotPath("dialpad_wrong_number_dialog.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    private fun call(id: String, state: Int, name: String) = ManagedCallUi(
        id = id,
        number = "+919820417392",
        displayName = name,
        state = state,
        connectTimeMillis = System.currentTimeMillis() - 754_000L,
        isHoldable = true,
        isConference = false,
        verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
    )

    private class InCallCallbacks {
        var swapped = 0
        var dismissedHold = 0
        var cancelledTimer = 0
        val scheduled = mutableListOf<Int>()
        val texts = mutableListOf<Pair<String, String>>()
    }

    private fun inCall(
        battery: BatteryStatus,
        hangUpAt: Long? = System.currentTimeMillis() + 272_000L,
        holdReminder: HoldReminder? = HoldReminder("c2", System.currentTimeMillis() - 134_000L),
    ): InCallCallbacks {
        val callbacks = InCallCallbacks()
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = call("c1", Call.STATE_ACTIVE, "Priya Raman"),
                        secondaryCall = call("c2", Call.STATE_HOLDING, "Rahul Verma"),
                        elapsedSeconds = 754L,
                    ),
                    quickResponses = emptyList(),
                    onAnswer = {},
                    onDecline = {},
                    onHangUp = {},
                    onToggleMute = {},
                    onSelectAudioRoute = {},
                    onToggleHold = {},
                    onSwapCalls = { callbacks.swapped++ },
                    onMergeCalls = {},
                    onAddCall = {},
                    onPlayDtmf = {},
                    scheduledHangUpAtMillis = hangUpAt,
                    onScheduleHangUp = { callbacks.scheduled += it },
                    onCancelScheduledHangUp = { callbacks.cancelledTimer++ },
                    holdReminder = holdReminder,
                    onDismissHoldReminder = { callbacks.dismissedHold++ },
                    lowBatteryHelperEnabled = true,
                    onSendLowBatteryText = { number, message -> callbacks.texts += number to message },
                    batteryStatusOverride = battery,
                )
            }
        }
        return callbacks
    }

    @Test
    fun `in-call notices act on the right call and never squeeze the hang-up button`() {
        val callbacks = inCall(BatteryStatus(percent = 4, isCharging = false))
        composeRule.onNodeWithTag("incall_hangup_timer_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_hold_reminder_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Rahul on hold", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("incall_low_battery_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Battery 4%. Text Priya you'll call back?").assertIsDisplayed()

        for (tag in listOf("incall_hangup_timer_cancel", "incall_hold_reminder_action", "incall_low_battery_send")) {
            val b = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag keeps a 40dp touch target", b.height >= 39.5.dp) // float rounding
            assertTrue("$tag stays a horizontal pill", b.width > b.height)
        }
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val endCall = composeRule.onNodeWithTag("incall_end_call_button").getUnclippedBoundsInRoot()
        assertTrue("hang-up button is never squeezed", endCall.height >= 59.5.dp)
        assertTrue("hang-up button stays on screen", endCall.bottom <= root.bottom)

        composeRule.onNodeWithTag("incall_hold_reminder_action").performClick()
        assertEquals("Switch swaps to the held call", 1, callbacks.swapped)
        assertEquals(1, callbacks.dismissedHold)

        composeRule.onNodeWithTag("incall_low_battery_send").performClick()
        assertEquals(listOf("+919820417392" to LOW_BATTERY_TEXT_MESSAGE), callbacks.texts)
        composeRule.onNodeWithTag("incall_low_battery_banner").assertDoesNotExist()

        composeRule.onNodeWithTag("incall_hangup_timer_cancel").performClick()
        assertEquals(1, callbacks.cancelledTimer)
    }

    @Test
    fun `hang up in opens the minutes and sets the timer`() {
        val callbacks = inCall(BatteryStatus(percent = 80, isCharging = false), hangUpAt = null, holdReminder = null)
        composeRule.onNodeWithTag("incall_low_battery_banner").assertDoesNotExist()
        composeRule.onNodeWithTag("incall_hangup_timer_banner").assertDoesNotExist()
        composeRule.onNodeWithTag("incall_action_hangup_timer").performClick()
        composeRule.onNodeWithTag("incall_hangup_timer_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_hangup_timer_10m").performClick()
        assertEquals(listOf(10), callbacks.scheduled)
    }

    @Test
    fun `no battery offer while charging`() {
        inCall(BatteryStatus(percent = 3, isCharging = true))
        composeRule.onNodeWithTag("incall_low_battery_banner").assertDoesNotExist()
    }

    @Test
    fun inCallNoticesScreenshot() {
        inCall(BatteryStatus(percent = 4, isCharging = false))
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = screenshotPath("incall_convenience_notices.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun `no answer suggests the next good time and sets a reminder for it`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = LocalDateTime.of(2026, 12, 10, 14, 0).atZone(zone).toInstant().toEpochMilli()
        val window = BestTimeToReach.Window(
            dayKind = BestTimeToReach.DayKind.WEEKDAY,
            partOfDay = BestTimeToReach.PartOfDay.EVENING,
            reachedCount = 4.0,
            pickUpRate = 0.8,
        )
        var remindAt: Long? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                BestTimeFollowUpRow(
                    who = "Priya",
                    window = window,
                    onRemind = { at, _ -> remindAt = at },
                    nowMillis = now,
                    zone = zone,
                )
            }
        }
        composeRule.onNodeWithText("No answer. Priya usually picks up weekday evenings (5–9 pm).").assertIsDisplayed()
        assertNull(remindAt)
        composeRule.onNodeWithTag("followup_best_time_remind").performClick()
        assertEquals(window.nextStartMillis(now, zone), remindAt)
    }
}
