package com.myphone.dialer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.search.AppQuickActionId
import com.myphone.dialer.domain.search.UniversalSearchEngine
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class UnifiedActionSearchTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun universalSearchEngine_matchesGuestDialerAndAllCoreAppActionsByKeyword() {
        val guestHits = UniversalSearchEngine.matchQuickActions("guest")
        assertTrue(guestHits.isNotEmpty())
        assertEquals(AppQuickActionId.GUEST_DIALER, guestHits.first().id)

        assertTrue(UniversalSearchEngine.matchQuickActions("guest dialer").any { it.id == AppQuickActionId.GUEST_DIALER })
        assertTrue(UniversalSearchEngine.matchQuickActions("ledger").any { it.id == AppQuickActionId.PAYMENT_LEDGER })
        assertTrue(UniversalSearchEngine.matchQuickActions("gstin").any { it.id == AppQuickActionId.QUICK_SNIPPETS })
        assertTrue(UniversalSearchEngine.matchQuickActions("queue").any { it.id == AppQuickActionId.CALL_QUEUE })
        assertTrue(UniversalSearchEngine.matchQuickActions("swiggy").any { it.id == AppQuickActionId.DELIVERY_PASS })
        assertTrue(UniversalSearchEngine.matchQuickActions("flash").any { it.id == AppQuickActionId.SETTINGS })
        assertTrue(UniversalSearchEngine.matchQuickActions("vault").any { it.id == AppQuickActionId.VAULT_BACKUP })
        assertTrue(UniversalSearchEngine.matchQuickActions("140").any { it.id == AppQuickActionId.BLOCKED_NUMBERS })
        assertTrue(UniversalSearchEngine.matchQuickActions("lens").any { it.id == AppQuickActionId.LENS_SCAN })
        assertTrue(UniversalSearchEngine.matchQuickActions("1800").any { it.id == AppQuickActionId.HELPLINES_IVR })

        assertTrue(UniversalSearchEngine.matchQuickActions("").isEmpty())
        assertTrue(UniversalSearchEngine.matchQuickActions("g").isEmpty())
        assertTrue(UniversalSearchEngine.matchQuickActions("zzzzzz").isEmpty())
    }

    @Test
    fun universalSearchEngine_combinesQuickActionsWithPaymentsAndContacts() {
        val payment = PaymentLedgerEntry(
            id = 1L,
            phoneKey = "+919820011223",
            rawNumber = "+919820011223",
            displayName = "Plumber Raju",
            amountText = "500",
            amountValue = 500.0,
            currencySymbol = "₹",
            upiAppLabel = "Google Pay UPI",
            note = "Pipe fix",
            paidAtMillis = 1_700_000_000_000L,
        )
        val results = UniversalSearchEngine.search(
            query = "upi",
            contacts = emptyList(),
            contactTagsByPhoneKey = emptyMap(),
            callNotes = emptyList(),
            voiceMemos = emptyList(),
            callLogs = emptyList(),
            payments = listOf(payment),
        )
        assertFalse(results.isEmpty)
        assertTrue(results.actions.any { it.id == AppQuickActionId.PAYMENT_LEDGER })
        assertTrue(results.actions.any { it.id == AppQuickActionId.RECEIVE_UPI_QR })
        assertEquals(1, results.payments.size)
    }

    @Test
    fun googlePhoneSearchBar_displaysUnifiedSearchPlaceholder() {
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    GooglePhoneSearchBar(
                        query = "",
                        onQueryChange = {},
                        onOpenCallHistory = {},
                        onOpenCallInsights = {},
                        onOpenBlockedNumbers = {},
                        onOpenSettings = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Search all & actions").assertIsDisplayed()
        composeRule.onNodeWithText("Search contacts & places").assertDoesNotExist()
    }

    @Test
    fun searchResultsOverlay_typingGuestShowsQuickActionAndTriggersCallback() {
        var executed: AppQuickActionId? = null
        val results = UniversalSearchEngine.search(
            query = "guest",
            contacts = emptyList(),
            contactTagsByPhoneKey = emptyMap(),
            callNotes = emptyList(),
            voiceMemos = emptyList(),
            callLogs = emptyList(),
            payments = emptyList(),
        )
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SearchResultsOverlay(
                        query = "guest",
                        matches = emptyList(),
                        universalResults = results,
                        onCallNumber = {},
                        onOpenContact = {},
                        onExecuteQuickAction = { executed = it },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_actions_section").assertIsDisplayed()
        composeRule.onNodeWithText("Guest Dialer Mode").assertIsDisplayed()
        composeRule.onNodeWithTag("search_action_guest_dialer").performClick()
        assertEquals(AppQuickActionId.GUEST_DIALER, executed)
    }
}
