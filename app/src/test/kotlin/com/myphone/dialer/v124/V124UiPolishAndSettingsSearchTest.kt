package com.myphone.dialer.v124

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.settings.matchesSettingsSection
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class V124UiPolishAndSettingsSearchTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun matchesSettingsSection_supportsMultiTokenCaseInsensitiveMatching() {
        assertTrue(matchesSettingsSection("Insights & Vault backup", "encrypted myphone json drive", ""))
        assertTrue(matchesSettingsSection("Insights & Vault backup", "encrypted myphone json drive", "   "))
        assertTrue(matchesSettingsSection("Insights & Vault backup", "encrypted myphone json drive", "VAULT drive"))
        assertTrue(matchesSettingsSection("VIP & call priority", "urgent ring escalation", "vip ring"))
        assertFalse(matchesSettingsSection("VIP & call priority", "urgent ring escalation", "vault"))
        assertFalse(matchesSettingsSection("Display options", "theme dark light", "theme vault"))
    }

    @Test
    fun settingsScreen_searchBarFiltersSectionsAndShowsEmptyStateAndClears() {
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        settings = AppSettings(),
                        isDefaultDialer = true,
                        isCallScreeningHeld = true,
                        onBack = {},
                        onOpenBlockedNumbers = {},
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                        onSetCallerIdSpam = {},
                        onSetFilterSpam = {},
                        onSetThemeMode = {},
                        onSetDynamicColor = {},
                        onSetSortOrder = {},
                        onSetDialpadTones = {},
                        onSetVibrateActions = {},
                        onSetVoicemailNumber = {},
                        onSetQuickResponses = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("settings_search_input").assertIsDisplayed()
        composeRule.onNodeWithText("Call screening & blocking").assertIsDisplayed()

        // Filter to Vault
        composeRule.onNodeWithTag("settings_search_input").performTextInput("vault")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Insights & Vault backup").assertIsDisplayed()
        composeRule.onNodeWithText("Call screening & blocking").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_search_clear").assertIsDisplayed()

        // Clear restores all sections
        composeRule.onNodeWithTag("settings_search_clear").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Call screening & blocking").assertIsDisplayed()

        // Non-matching query displays empty state card
        composeRule.onNodeWithTag("settings_search_input").performTextInput("zzzznonexistent")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_search_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("No matching settings").assertIsDisplayed()
    }

    @Test
    fun recentsActionModal_quickActionCallAndFooterDeleteWorkCleanly() {
        val now = System.currentTimeMillis()
        val entry = CallLogEntry(
            id = 555L,
            number = "+919820055555",
            cachedName = "Neha Kapoor",
            type = CallDirectionType.INCOMING,
            timestampMillis = now - 120_000L,
            durationSeconds = 45L,
            simLabel = "Jio",
        )
        val group = GroupedCallLogItem(
            primaryEntry = entry,
            entries = listOf(entry),
            count = 1,
            dayBucket = DayBucket.TODAY,
        )
        var calledNumber: String? = null
        var deletedId: Long? = null

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = listOf(group),
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = { calledNumber = it },
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = { deletedId = it.id },
                        allCallLogs = listOf(entry),
                        contacts = emptyList(),
                        defaultCountryIso = "IN",
                        onSaveCallNote = { _, _ -> },
                        onScheduleReminder = { _, _, _, _ -> },
                        occasionToday = LocalDate.of(2026, 12, 7),
                    )
                }
            }
        }

        // Open modal and tap Quick Call tile
        composeRule.onNodeWithTag("recent_row_555").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recents_quick_call_555").performClick()
        composeRule.waitForIdle()
        assertEquals("+919820055555", calledNumber)
        composeRule.onNodeWithTag("recents_actions_modal_card").assertDoesNotExist()

        // Re-open modal and tap separated Delete footer
        composeRule.onNodeWithTag("recent_row_555").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("action_popup_destructive_footer").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.waitForIdle()
        assertEquals(555L, deletedId)
    }
}
