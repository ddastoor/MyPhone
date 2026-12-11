package com.myphone.dialer.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CompletedCallFollowUp
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Spec-anchored regression suite for retroactive block-rule application and immediate section
 * routing across All / Missed / Contacts / Non-spam / Spam / Blocked and Blocked call history.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class RetroactiveBlockRoutingRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun clearAllTestState(app: MyPhoneApplication) {
        app.container.callLogRepository.clearAll()
        val blockedRepo = app.container.blockedNumbersRepository
        blockedRepo.clearBlockedLogs()
        blockedRepo.getRulesSnapshot().forEach { blockedRepo.deleteRule(it.id) }
        app.container.spamReputationRepository.let { repo ->
            listOf("+919820055555", "+911408880001", "+911408889999", "+919899912345").forEach {
                repo.clearReputation(it, "IN")
            }
        }
    }

    @Test
    fun `adding exact block rule retroactively blocks incoming and missed calls from that number, routes to Blocked immediately without duplicates, leaves Outgoing untouched, and clears Follow-Up`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val lastCallField = CallManager::class.java.getDeclaredField("_lastCompletedCall").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val mutableFollowUp = lastCallField.get(CallManager) as MutableStateFlow<CompletedCallFollowUp?>
        val prevFollowUp = mutableFollowUp.value

        try {
            runBlocking {
                app.container.settingsRepository.setDefaultCountryIsoOverride("IN")
                app.container.settingsRepository.setHideBlockedAndSpamInAllRecents(true)
            }
            clearAllTestState(app)
            val now = System.currentTimeMillis()
            // Incoming + Missed + Outgoing for the target number, plus another normal incoming caller
            app.container.callLogRepository.recordLocalCall(
                number = "+919820055555",
                type = CallDirectionType.INCOMING,
                durationSeconds = 18L,
                timestampMillis = now - 30_000L,
            )
            app.container.callLogRepository.recordLocalCall(
                number = "+919820055555",
                type = CallDirectionType.MISSED,
                durationSeconds = 0L,
                timestampMillis = now - 20_000L,
            )
            app.container.callLogRepository.recordLocalCall(
                number = "+919820055555",
                type = CallDirectionType.OUTGOING,
                durationSeconds = 10L,
                timestampMillis = now - 10_000L,
            )
            app.container.callLogRepository.recordLocalCall(
                number = "+919820011111",
                type = CallDirectionType.INCOMING,
                durationSeconds = 25L,
                timestampMillis = now - 5_000L,
            )
            mutableFollowUp.value = CompletedCallFollowUp(
                number = "+919820055555",
                displayName = "+919820055555",
                direction = CallDirectionType.INCOMING,
                durationSeconds = 18L,
                endedAtMillis = now,
            )

            val vm = MainViewModel(app)
            val res = vm.addBlockRule("+919820055555", "Blocked number")
            assertTrue(res is AddRuleResult.Success)

            val logs = app.container.callLogRepository.callLogsFlow.value
            val blockedEntries = CallLogGrouper.filterEntries(logs, RecentsFilter.BLOCKED)
            val allVisible = CallLogGrouper.filterEntries(
                logs,
                RecentsFilter.ALL,
                hideBlockedAndSpamInAll = true,
            )
            val missedVisible = CallLogGrouper.filterEntries(logs, RecentsFilter.MISSED)
            val nonSpamVisible = CallLogGrouper.filterEntries(logs, RecentsFilter.NON_SPAM)

            // Both incoming & missed calls from +919820055555 immediately become BLOCKED with zero duplicates
            assertEquals(2, blockedEntries.size)
            assertTrue(blockedEntries.all { it.number == "+919820055555" && it.blockReasonLabel == "Blocked number" })

            // Outgoing call to +919820055555 and unrelated incoming +919820011111 remain in All / Non-spam
            assertEquals(
                setOf("+919820055555:${CallDirectionType.OUTGOING}", "+919820011111:${CallDirectionType.INCOMING}"),
                allVisible.map { "${it.number}:${it.type}" }.toSet(),
            )
            assertTrue(missedVisible.none { it.number == "+919820055555" })
            assertEquals(allVisible.map { it.id }, nonSpamVisible.map { it.id })

            // Blocked call history & rule matchCount reflect the 2 blocked incoming calls
            val blockedHistory = app.container.blockedNumbersRepository.getBlockedLogsSnapshot()
            assertEquals(2, blockedHistory.size)
            val storedRule = app.container.blockedNumbersRepository.getRulesSnapshot().first { it.normalizedPattern == "+919820055555" }
            assertEquals(2, storedRule.matchCount)

            // Post-call Follow-Up for the blocked number is dismissed immediately
            assertEquals(null, CallManager.lastCompletedCall.value)
        } finally {
            mutableFollowUp.value = prevFollowUp
            clearAllTestState(app)
        }
    }

    @Test
    fun `wildcard rule retroactively blocks all matching unknown incoming calls immediately while respecting saved contact bypass`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        try {
            runBlocking {
                app.container.settingsRepository.setDefaultCountryIsoOverride("IN")
                app.container.settingsRepository.setAllowContactsBypassPatterns(true)
            }
            clearAllTestState(app)
            // Seed a saved contact under +91140* to verify contact bypass
            assertTrue(
                app.container.contactsRepository.saveContact(
                    displayName = "Bank RM",
                    phoneNumber = "+911407771234",
                )
            )
            val savedContact = app.container.contactsRepository.contactsFlow.value.firstOrNull { it.displayName == "Bank RM" }
            val now = System.currentTimeMillis()
            app.container.callLogRepository.recordLocalCall("+911408880001", CallDirectionType.INCOMING, 0L, now - 30_000L)
            app.container.callLogRepository.recordLocalCall("+911408889999", CallDirectionType.MISSED, 0L, now - 20_000L)
            app.container.callLogRepository.recordLocalCall("+911407771234", CallDirectionType.INCOMING, 15L, now - 10_000L)

            val vm = MainViewModel(app)
            val res = vm.addBlockRule("+91140*", "Telemarketer series")
            assertTrue(res is AddRuleResult.Success)

            val logs = app.container.callLogRepository.callLogsFlow.value
            val blocked = CallLogGrouper.filterEntries(logs, RecentsFilter.BLOCKED)
            val contactsFilter = CallLogGrouper.filterEntries(logs, RecentsFilter.CONTACTS)

            assertEquals(setOf("+911408880001", "+911408889999"), blocked.map { it.number }.toSet())
            assertTrue(blocked.all { it.blockReasonLabel == "Blocked by pattern +91140*" })
            // Saved contact bypasses wildcard rule and stays in CONTACTS / unblocked
            assertEquals(listOf("+911407771234"), contactsFilter.map { it.number })
            assertEquals(2, app.container.blockedNumbersRepository.getBlockedLogsSnapshot().size)

            if (savedContact != null) {
                app.container.contactsRepository.deleteContact(savedContact)
            }
        } finally {
            clearAllTestState(app)
        }
    }

    @Test
    fun `reportSpam with alsoBlock routes existing call to both Blocked and Spam sections, and re-blocking or unblocking transitions cleanly`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        try {
            runBlocking {
                app.container.settingsRepository.setDefaultCountryIsoOverride("IN")
                app.container.settingsRepository.setHideBlockedAndSpamInAllRecents(true)
            }
            clearAllTestState(app)
            val now = System.currentTimeMillis()
            app.container.callLogRepository.recordLocalCall("+919899912345", CallDirectionType.INCOMING, 5L, now - 10_000L)

            val vm = MainViewModel(app)
            vm.reportSpam("+919899912345", category = SpamCategory.SCAM_FRAUD, alsoBlock = true)

            var logs = app.container.callLogRepository.callLogsFlow.value
            assertEquals(listOf("+919899912345"), CallLogGrouper.filterEntries(logs, RecentsFilter.BLOCKED).map { it.number })
            assertEquals(listOf("+919899912345"), CallLogGrouper.filterEntries(logs, RecentsFilter.SPAM).map { it.number })
            assertTrue(CallLogGrouper.filterEntries(logs, RecentsFilter.ALL, hideBlockedAndSpamInAll = true).isEmpty())

            // Disable the rule -> historical call immediately restores out of Blocked
            val rule = app.container.blockedNumbersRepository.getRulesSnapshot().first()
            vm.toggleBlockRule(rule.id, enabled = false)
            logs = app.container.callLogRepository.callLogsFlow.value
            assertTrue(CallLogGrouper.filterEntries(logs, RecentsFilter.BLOCKED).isEmpty())
            assertTrue(app.container.blockedNumbersRepository.getBlockedLogsSnapshot().isEmpty())

            // Re-adding exact rule for the disabled pattern re-activates it cleanly instead of failing Duplicate
            val reAdded = vm.addBlockRule("+919899912345", "Spam (Scam / Fraud)")
            assertTrue("Re-blocking disabled rule must succeed", reAdded is AddRuleResult.Success)
            logs = app.container.callLogRepository.callLogsFlow.value
            assertEquals(listOf("+919899912345"), CallLogGrouper.filterEntries(logs, RecentsFilter.BLOCKED).map { it.number })

            // Unblocking restores the historical incoming call back out of Blocked cleanly with zero phantoms
            vm.unblockNumber("+919899912345")
            logs = app.container.callLogRepository.callLogsFlow.value
            assertTrue(CallLogGrouper.filterEntries(logs, RecentsFilter.BLOCKED).isEmpty())
            assertTrue(app.container.blockedNumbersRepository.getBlockedLogsSnapshot().isEmpty())
            assertEquals(CallDirectionType.INCOMING, logs.single { it.number == "+919899912345" }.type)
        } finally {
            clearAllTestState(app)
        }
    }

    @Test
    fun `RecentsScreen UI immediately routes newly blocked incoming call from All into Blocked and Unblock restores it`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        try {
            runBlocking {
                app.container.settingsRepository.setDefaultCountryIsoOverride("IN")
                app.container.settingsRepository.setHideBlockedAndSpamInAllRecents(true)
            }
            clearAllTestState(app)
            val now = System.currentTimeMillis()
            app.container.callLogRepository.recordLocalCall(
                number = "+919820055555",
                type = CallDirectionType.INCOMING,
                durationSeconds = 12L,
                timestampMillis = now - 5_000L,
            )

            val vm = MainViewModel(app)
            composeRule.setContent {
                val grouped by vm.groupedCallLogs.collectAsState()
                val filter by vm.recentsFilter.collectAsState()
                val logs by vm.callLogsFlow.collectAsState()
                MyPhoneTheme(dynamicColor = false) {
                    RecentsScreen(
                        groupedCalls = grouped,
                        activeFilter = filter,
                        onSelectFilter = vm::setRecentsFilter,
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = vm::deleteCallEntry,
                        allCallLogs = logs,
                        defaultCountryIso = "IN",
                        onAddBlockRule = vm::addBlockRule,
                        onAddBlockRuleWithExpiry = vm::addBlockRule,
                        onUnblockNumber = vm::unblockNumber,
                    )
                }
            }

            composeRule.waitUntil(3_000L) {
                runCatching {
                    composeRule.onNodeWithText("+91 98200 55555").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }

            // Expand call row -> Block / Pattern -> Confirm Block
            composeRule.onNodeWithText("+91 98200 55555").performClick()
            composeRule.onNodeWithText("Block / Pattern").performScrollTo().performClick()
            composeRule.onNodeWithTag("smart_blocker_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("smart_blocker_confirm_button").performClick()

            // Immediately removed from All (when hideBlockedAndSpamInAllRecents is true)
            composeRule.waitUntil(3_000L) {
                runCatching {
                    composeRule.onNodeWithText("+91 98200 55555").assertDoesNotExist()
                    true
                }.getOrDefault(false)
            }

            // Switching to Blocked shows the newly blocked call immediately
            composeRule.onNodeWithTag("recents_filter_chip_blocked").performScrollTo().performClick()
            composeRule.onNodeWithText("+91 98200 55555").assertIsDisplayed()
            composeRule.onNodeWithText("Blocked number", substring = true).assertIsDisplayed()

            // Expanding in Blocked exposes Unblock chip -> tapping Unblock removes from Blocked & restores to All
            val blockedEntry = app.container.callLogRepository.callLogsFlow.value.first { it.number == "+919820055555" }
            composeRule.onNodeWithText("+91 98200 55555").performClick()
            composeRule.onNodeWithTag("recent_action_unblock_${blockedEntry.id}").performScrollTo().performClick()

            composeRule.waitUntil(3_000L) {
                runCatching {
                    composeRule.onNodeWithText("No blocked calls yet").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            composeRule.onNodeWithTag("recents_filter_chip_all").performScrollTo().performClick()
            composeRule.onNodeWithText("+91 98200 55555").assertIsDisplayed()
        } finally {
            clearAllTestState(app)
        }
    }
}
