package com.myphone.dialer.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.sim.SimCheck
import com.myphone.dialer.domain.sim.SimUssdCodes
import com.myphone.dialer.domain.telecom.CallQueueItemStatus
import com.myphone.dialer.domain.telecom.CallQueueReducer
import com.myphone.dialer.domain.telecom.QueueOutcome
import com.myphone.dialer.telecom.FlashCallController
import com.myphone.dialer.telecom.SimInfo
import com.myphone.dialer.telecom.SimToolbox
import com.myphone.dialer.ui.components.CallQueueBanner
import com.myphone.dialer.ui.components.SimCheckResult
import com.myphone.dialer.ui.components.SimToolboxDialog
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Backlog batch 3: call list mode, flash call, SIM toolbox. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BacklogBatch3Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: MyPhoneApplication
        get() = ApplicationProvider.getApplicationContext()

    // --- Call list mode -------------------------------------------------------------------------

    private fun queue() = CallQueueReducer.start(
        "Vendors",
        listOf("+919820011223" to "Aarav", "+919811144556" to "Diya", "+919867712345" to "Rahul"),
    )!!

    @Test
    fun `each call asks how it went, and no answer goes to the back of the list twice at most`() {
        var state = CallQueueReducer.markCalledAwaitingOutcome(queue(), nowMillis = 1_000L)!!
        assertEquals("Aarav", state.awaitingOutcomeItem?.displayName)
        assertEquals("Diya", state.currentItem?.displayName)

        state = CallQueueReducer.recordOutcome(state, QueueOutcome.NO_ANSWER)
        assertNull(state.awaitingOutcomeIndex)
        assertEquals(listOf("Diya", "Rahul", "Aarav"), state.items.map { it.displayName })
        assertEquals("Diya", state.currentItem?.displayName)

        state = CallQueueReducer.recordOutcome(CallQueueReducer.markCalledAwaitingOutcome(state)!!, QueueOutcome.DONE, "Sent quote")
        state = CallQueueReducer.recordOutcome(CallQueueReducer.markCalledAwaitingOutcome(state)!!, QueueOutcome.CALL_BACK)
        // Aarav again (second try), still no answer: stays "no answer" this time.
        state = CallQueueReducer.recordOutcome(CallQueueReducer.markCalledAwaitingOutcome(state)!!, QueueOutcome.NO_ANSWER)
        assertTrue(state.isComplete)
        assertEquals("1 done · 1 to call back · 1 no answer", state.summaryLine())
        val share = state.shareableSummary()
        assertTrue(share, share.startsWith("Vendors: 1 done · 1 to call back · 1 no answer"))
        assertTrue(share, share.contains("• Diya: Done – Sent quote"))
    }

    @Test
    fun `the banner asks for the outcome, then shows the summary`() {
        var outcome: Pair<QueueOutcome, String>? = null
        val awaiting = CallQueueReducer.markCalledAwaitingOutcome(queue())!!
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                CallQueueBanner(
                    state = awaiting,
                    onCallNext = {},
                    onSkip = {},
                    onRemindOneHour = {},
                    onEndQueue = {},
                    onRecordOutcome = { o, note -> outcome = o to note },
                    onShareSummary = {},
                )
            }
        }
        composeRule.onNodeWithText("How did it go with Aarav?").assertIsDisplayed()
        composeRule.onNodeWithTag("call_queue_outcome_note_toggle").performClick()
        composeRule.onNodeWithTag("call_queue_outcome_note").performTextReplacement("Call after 5")
        composeRule.onNodeWithTag("call_queue_outcome_call_back").performClick()
        assertEquals(QueueOutcome.CALL_BACK to "Call after 5", outcome)
        composeRule.onNodeWithTag("call_queue_call_next_button").assertIsDisplayed()
    }

    @Test
    fun `call back from the list sets a reminder and the note is kept`() {
        val vm = MainViewModel(app)
        vm.startCallQueue("Vendors", listOf("+919820011223" to "Aarav"))
        vm.callNextInQueue { true }
        vm.recordQueueOutcome(QueueOutcome.CALL_BACK, "Wants revised quote")
        val reminder = app.container.callbackRemindersRepository.getActiveRemindersSnapshot()
            .firstOrNull { it.phoneNumber.endsWith("9820011223") }
        assertNotNull(reminder)
        assertEquals("Wants revised quote", reminder!!.noteText)
        val state = vm.callQueueStateFlow.value!!
        assertTrue("the summary stays up", state.isComplete && state.active)
        assertEquals(CallQueueItemStatus.CALLED, state.items.single().status)
    }

    // --- Flash call -----------------------------------------------------------------------------

    @Test
    fun `a flash mark applies once to the next call to that number`() {
        FlashCallController.markNext("+91 98200 11223", "IN", nowMillis = 1_000L)
        assertFalse("other number", FlashCallController.consumeIfFlash("+919811144556", "IN", nowMillis = 2_000L))
        assertTrue(FlashCallController.consumeIfFlash("09820011223", "IN", nowMillis = 2_000L))
        assertFalse("only once", FlashCallController.consumeIfFlash("09820011223", "IN", nowMillis = 3_000L))
        FlashCallController.markNext("+919820011223", "IN", nowMillis = 1_000L)
        assertFalse("expired", FlashCallController.consumeIfFlash("+919820011223", "IN", nowMillis = 120_000L))
    }

    // --- SIM toolbox ----------------------------------------------------------------------------

    @Test
    fun `carrier codes start from known defaults and must look like USSD`() {
        assertEquals("*333#", SimUssdCodes.defaultsFor("Jio 4G")[SimCheck.BALANCE])
        assertEquals("*282#", SimUssdCodes.defaultsFor("airtel")[SimCheck.OWN_NUMBER])
        assertEquals("*199#", SimUssdCodes.defaultsFor("Vi India")[SimCheck.DATA])
        assertEquals("*888#", SimUssdCodes.defaultsFor("BSNL Mobile")[SimCheck.OWN_NUMBER])
        assertTrue(SimUssdCodes.defaultsFor("T-Mobile").isEmpty())
        assertTrue(SimUssdCodes.isValidCode("*121*2#"))
        assertFalse(SimUssdCodes.isValidCode("12345"))
        assertFalse(SimUssdCodes.isValidCode("*123"))

        val sim = SimInfo(subscriptionId = 3, label = "Work", carrierName = "Airtel", slotIndex = 1)
        assertEquals("*123#", SimToolbox.codeFor(app, sim, SimCheck.BALANCE))
        SimToolbox.saveCode(app, sim, SimCheck.BALANCE, "*121*1#")
        assertEquals("your edit wins", "*121*1#", SimToolbox.codeFor(app, sim, SimCheck.BALANCE))
    }

    @Test
    fun `sim toolbox runs a check per SIM and shows the carrier's reply`() {
        val sims = listOf(
            SimInfo(1, "SIM 1", "Jio", 0, phoneNumber = "+919820011223"),
            SimInfo(2, "SIM 2", "Unknown Net", 1),
        )
        val runs = mutableListOf<Pair<Int, SimCheck>>()
        var saved: Map<SimCheck, String>? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SimToolboxDialog(
                    sims = sims,
                    hasPhoneStatePermission = true,
                    codeFor = { sim, check -> SimUssdCodes.defaultsFor(sim.carrierName)[check].orEmpty() },
                    running = setOf(1 to SimCheck.DATA),
                    results = mapOf(1 to SimCheckResult(true, "Main balance Rs 245.60, valid till 31-12-2026")),
                    onRun = { sim, check -> runs += sim.subscriptionId to check },
                    onSaveCodes = { _, codes -> saved = codes },
                    onRequestPermission = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithText("SIM 1 · Jio").assertIsDisplayed()
        composeRule.onNodeWithText("+91 98200 11223").assertIsDisplayed()
        composeRule.onNodeWithText("Main balance Rs 245.60, valid till 31-12-2026").assertIsDisplayed()
        composeRule.onNodeWithTag("sim_toolbox_0_balance").performClick()
        assertEquals(listOf(1 to SimCheck.BALANCE), runs)
        composeRule.onNodeWithTag("sim_toolbox_0_data").assertIsNotEnabled() // running

        // Unknown carrier: buttons ask for a code; editing validates it.
        composeRule.onNodeWithText("Balance & validity: set code").performScrollTo().performClick()
        composeRule.onNodeWithTag("sim_toolbox_edit_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("sim_toolbox_code_balance").performTextReplacement("123")
        composeRule.onNodeWithTag("sim_toolbox_codes_save").assertIsNotEnabled()
        composeRule.onNodeWithTag("sim_toolbox_code_balance").performTextReplacement("*123#")
        composeRule.onNodeWithTag("sim_toolbox_codes_save").performClick()
        assertEquals("*123#", saved?.get(SimCheck.BALANCE))
    }
}
