package com.myphone.dialer.ui

import android.telecom.Call
import android.telecom.Connection
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.dialing.DoubleCallGuard
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.runBlocking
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

/** Backlog batch 1: one-tap call back, meeting-end reminder, double-call guard, auto-tidy Recents. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BacklogBatch1Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: MyPhoneApplication
        get() = ApplicationProvider.getApplicationContext()

    // --- Double-call guard ----------------------------------------------------------------------

    private fun outgoing(id: Long, number: String, at: Long, seconds: Long = 0L) =
        CallLogEntry(id = id, number = number, type = CallDirectionType.OUTGOING, timestampMillis = at, durationSeconds = seconds)

    @Test
    fun `calling the same number again within seconds asks once`() {
        val now = 1_700_000_000_000L
        DoubleCallGuard.recordPlaced("+91 98200 11223", "IN", nowMillis = now)
        val warning = DoubleCallGuard.check("09820011223", emptyList(), "IN", nowMillis = now + 4_000L)
        assertEquals(DoubleCallGuard.Reason.JUST_CALLED, warning?.reason)
        assertEquals("You called Aarav a few seconds ago.", DoubleCallGuard.message(warning!!, "Aarav"))
        assertNull("after 10 s it's a real retry", DoubleCallGuard.check("09820011223", emptyList(), "IN", nowMillis = now + 11_000L))
        assertNull("another number", DoubleCallGuard.check("+919811144556", emptyList(), "IN", nowMillis = now + 1_000L))
    }

    @Test
    fun `a fourth try without an answer in 10 minutes asks once, emergency and codes never do`() {
        val now = 1_700_000_000_000L
        val tries = (1..3).map { outgoing(it.toLong(), "+919820011223", now - it * 2 * 60_000L) }
        val warning = DoubleCallGuard.check("+919820011223", tries, "IN", nowMillis = now)
        assertEquals(DoubleCallGuard.Reason.MANY_UNANSWERED, warning?.reason)
        assertEquals(3, warning?.unansweredCount)
        assertNull("two tries is normal", DoubleCallGuard.check("+919820011223", tries.take(2), "IN", nowMillis = now))
        val answered = tries.take(2) + outgoing(9, "+919820011223", now - 60_000L, seconds = 40)
        assertNull("one was answered", DoubleCallGuard.check("+919820011223", answered, "IN", nowMillis = now))
        DoubleCallGuard.recordPlaced("112", "IN", nowMillis = now)
        assertNull(DoubleCallGuard.check("112", emptyList(), "IN", nowMillis = now + 1_000L))
        DoubleCallGuard.recordPlaced("*121#", "IN", nowMillis = now)
        assertNull(DoubleCallGuard.check("*121#", emptyList(), "IN", nowMillis = now + 1_000L))
    }

    // --- Incoming call: one tap and meeting end -------------------------------------------------

    private fun ringing() = ManagedCallUi(
        id = "c1",
        number = "+919820011223",
        displayName = "Aarav Mehta",
        state = Call.STATE_RINGING,
        connectTimeMillis = 0L,
        isHoldable = false,
        isConference = false,
        verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
    )

    @Test
    fun `one tap declines with I'll call you back in 30 mins and sets the reminder`() {
        var declined: Triple<Int, String, Boolean>? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(primaryCall = ringing()),
                    quickResponses = emptyList(),
                    onAnswer = {}, onDecline = {}, onHangUp = {}, onToggleMute = {}, onSelectAudioRoute = {},
                    onToggleHold = {}, onSwapCalls = {}, onMergeCalls = {}, onAddCall = {}, onPlayDtmf = {},
                    onDeclineAndRemind = { mins, msg, viaWhatsApp -> declined = Triple(mins, msg, viaWhatsApp) },
                )
            }
        }
        composeRule.onNodeWithTag("incall_one_tap_callback_button").assertIsDisplayed().performClick()
        assertEquals(Triple(30, "Can't talk right now, I'll call you back in 30 mins.", false), declined)
    }

    @Test
    fun `declining as in a meeting sets the call-back reminder for when the meeting ends`() {
        val meetingEnds = 1_765_456_200_000L
        var remindAt: Long? = null
        var message: String? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = ringing(),
                        busyDeclineMessage = "In a meeting until 4:30 PM, I'll call you back.",
                        busyUntilMillis = meetingEnds,
                    ),
                    quickResponses = emptyList(),
                    onAnswer = {}, onDecline = {}, onHangUp = {}, onToggleMute = {}, onSelectAudioRoute = {},
                    onToggleHold = {}, onSwapCalls = {}, onMergeCalls = {}, onAddCall = {}, onPlayDtmf = {},
                    onDeclineAndRemindAt = { at, msg, _ ->
                        remindAt = at
                        message = msg
                    },
                )
            }
        }
        composeRule.onNodeWithTag("incall_quick_reply_button").performClick()
        composeRule.onNodeWithTag("incall_busy_decline_option").performClick()
        assertEquals("2 minutes after the meeting", meetingEnds + 2 * 60_000L, remindAt)
        assertEquals("In a meeting until 4:30 PM, I'll call you back.", message)
    }

    // --- Auto-tidy Recents ----------------------------------------------------------------------

    /** Settings and lists update on other threads: let the main thread run until [condition] holds. */
    private fun waitFor(condition: () -> Boolean) {
        composeRule.waitUntil(10_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            condition()
        }
    }

    @Test
    fun `auto-tidy hides old one-off numbers from All until shown`() {
        val repo = app.container.callLogRepository
        val now = System.currentTimeMillis()
        repo.recordLocalCall("+919811100001", CallDirectionType.INCOMING, 20L, timestampMillis = now - 5 * 86_400_000L)
        repo.recordLocalCall("+919811100002", CallDirectionType.MISSED, 0L, timestampMillis = now - 3_600_000L)
        repo.refresh()
        val vm = MainViewModel(app)
        // The lists are only computed while someone watches them, as the screen does.
        composeRule.setContent {
            val grouped by vm.groupedCallLogs.collectAsState()
            val tidied by vm.tidiedRecentsCount.collectAsState()
            androidx.compose.material3.Text("rows=${grouped.size} tidied=$tidied")
        }
        waitFor { vm.groupedCallLogs.value.size == 2 }

        runBlocking { app.container.settingsRepository.setAutoTidyRecentsEnabled(true) }
        waitFor { vm.groupedCallLogs.value.size == 1 && vm.tidiedRecentsCount.value == 1 }
        assertEquals("+919811100002", vm.groupedCallLogs.value.single().primaryEntry.number)

        vm.setRecentsFilter(RecentsFilter.MISSED)
        waitFor { vm.tidiedRecentsCount.value == 0 }
        vm.setRecentsFilter(RecentsFilter.ALL)

        vm.setShowTidiedRecents(true)
        waitFor { vm.groupedCallLogs.value.size == 2 }
        assertEquals("the footer can hide them again", 1, vm.tidiedRecentsCount.value)
    }

    @Test
    fun `the tidy footer says how many calls are hidden and shows them`() {
        var shown: Boolean? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = com.myphone.dialer.domain.calllog.CallLogGrouper.group(
                        listOf(CallLogEntry(id = 1, number = "+919811100002", type = CallDirectionType.MISSED, timestampMillis = System.currentTimeMillis())),
                    ),
                    activeFilter = RecentsFilter.ALL,
                    onSelectFilter = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    defaultCountryIso = "IN",
                    tidiedHiddenCount = 4,
                    showingTidied = false,
                    onToggleShowTidied = { shown = it },
                )
            }
        }
        composeRule.onNodeWithText("4 one-off calls tidied away · Show").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_tidy_footer").performClick()
        assertTrue(shown == true)
        assertFalse(app.container.settingsRepository.currentSettings.autoTidyRecentsEnabled)
        assertNotNull(shown)
    }
}
