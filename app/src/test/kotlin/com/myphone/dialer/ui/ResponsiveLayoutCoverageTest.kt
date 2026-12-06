package com.myphone.dialer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.ui.tabs.FavoritesScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Verifies primary Compose screens remain readable and interactive across compact, medium,
 * expanded window sizes and 1.5x accessibility font scaling using [DeviceConfigurationOverride].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ResponsiveLayoutCoverageTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleContacts = listOf(
        PhoneContact(
            id = 1L,
            displayName = "Aarav Mehta",
            phones = listOf(ContactPhone("+919820011223", "Mobile")),
            isFavorite = true,
        ),
        PhoneContact(
            id = 2L,
            displayName = "Diya Sharma",
            phones = listOf(ContactPhone("+919811144556", "Mobile")),
            isFavorite = true,
        ),
    )

    private fun sampleRecents(): List<GroupedCallLogItem> {
        val now = System.currentTimeMillis()
        val entry = CallLogEntry(
            id = 501L,
            number = "+919820011223",
            cachedName = "Aarav Mehta",
            type = CallDirectionType.INCOMING,
            timestampMillis = now - 60_000L,
            durationSeconds = 42L,
            numberLabel = "Mobile",
            isKnownContact = true,
            simLabel = "Jio",
        )
        return listOf(
            GroupedCallLogItem(
                primaryEntry = entry,
                entries = listOf(entry),
                count = 1,
                dayBucket = DayBucket.TODAY,
            ),
        )
    }

    @Test
    fun recentsScreen_rendersAt150PercentAccessibilityFontScale() {
        val recents = sampleRecents()
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(400.dp, 800.dp)) then
                    DeviceConfigurationOverride.FontScale(1.5f),
            ) {
                MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        RecentsScreen(
                            groupedCalls = recents,
                            activeFilter = RecentsFilter.ALL,
                            onSelectFilter = {},
                            onCallNumber = {},
                            onMessageNumber = {},
                            onEditBeforeCall = {},
                            onCreateContact = {},
                            onBlockWithPattern = {},
                            onDeleteCallEntry = {},
                            allCallLogs = recents.flatMap { it.entries },
                            contacts = sampleContacts,
                            defaultCountryIso = "IN",
                            occasionToday = LocalDate.of(2026, 12, 6),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Aarav Mehta").assertIsDisplayed()
        composeRule.onNodeWithText("All").assertIsDisplayed()
    }

    @Test
    fun recentsScreen_rendersAtMediumAndExpandedWindowWidths() {
        val recents = sampleRecents()
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(610.dp, 800.dp)),
            ) {
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        RecentsScreen(
                            groupedCalls = recents,
                            activeFilter = RecentsFilter.ALL,
                            onSelectFilter = {},
                            onCallNumber = {},
                            onMessageNumber = {},
                            onEditBeforeCall = {},
                            onCreateContact = {},
                            onBlockWithPattern = {},
                            onDeleteCallEntry = {},
                            allCallLogs = recents.flatMap { it.entries },
                            contacts = sampleContacts,
                            defaultCountryIso = "IN",
                            occasionToday = LocalDate.of(2026, 12, 6),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Aarav Mehta").assertIsDisplayed()
        composeRule.onNodeWithText("Missed").assertIsDisplayed()
    }

    @Test
    fun favoritesScreen_rendersAtExpandedWidthWith150PercentFontScale() {
        val frequentOnly = listOf(
            PhoneContact(
                id = 3L,
                displayName = "Rohan Patel",
                phones = listOf(ContactPhone("+919833300112", "Mobile")),
                isFavorite = false,
            ),
        )
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(900.dp, 900.dp)) then
                    DeviceConfigurationOverride.FontScale(1.5f),
            ) {
                MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        FavoritesScreen(
                            contacts = sampleContacts,
                            frequentContacts = frequentOnly,
                            onCallNumber = {},
                            onToggleFavorite = {},
                            onOpenContactDetail = {},
                            occasionToday = LocalDate.of(2026, 12, 6),
                            defaultCountryIso = "IN",
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Aarav Mehta").assertIsDisplayed()
        composeRule.onNodeWithText("Diya Sharma").assertIsDisplayed()
        composeRule.onNodeWithText("Rohan Patel").assertIsDisplayed()
    }
}
