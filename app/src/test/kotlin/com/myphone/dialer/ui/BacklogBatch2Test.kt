package com.myphone.dialer.ui

import android.app.UiModeManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.CallSuggestion
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.telecom.DrivingDetector
import com.myphone.dialer.ui.tabs.FavoritesScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Backlog batch 2: "Usually around now" on Favorites, text several missed calls, driving auto-reply. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BacklogBatch2Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `favorites shows who you usually call around now, one tap to call`() {
        val called = mutableListOf<String>()
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                FavoritesScreen(
                    contacts = listOf(PhoneContact(id = 1, displayName = "Mom", phones = listOf(ContactPhone("+919822200011")), isFavorite = true)),
                    frequentContacts = emptyList(),
                    onCallNumber = { called += it },
                    onToggleFavorite = {},
                    onOpenContactDetail = {},
                    defaultCountryIso = "IN",
                    callSuggestions = listOf(CallSuggestion("+919820011223", "Aarav Mehta", 3.2)),
                )
            }
        }
        composeRule.onNodeWithText("Usually around now").assertIsDisplayed()
        composeRule.onNodeWithTag("favorites_suggested_+919820011223").performClick()
        assertEquals(listOf("+919820011223"), called)
    }

    private val now = System.currentTimeMillis()
    private val calls = listOf(
        CallLogEntry(id = 1, number = "+919820011223", cachedName = "Aarav", type = CallDirectionType.MISSED, timestampMillis = now - 60_000L),
        CallLogEntry(id = 2, number = "+919811144556", cachedName = "Diya", type = CallDirectionType.MISSED, timestampMillis = now - 120_000L),
        CallLogEntry(id = 3, number = "+911408889999", type = CallDirectionType.BLOCKED, timestampMillis = now - 180_000L),
    )

    @Test
    fun `long-press selects missed calls and texts them all, each their own SMS`() {
        var sent: Pair<List<String>, String>? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = CallLogGrouper.group(calls),
                    activeFilter = RecentsFilter.ALL,
                    onSelectFilter = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    defaultCountryIso = "IN",
                    quickResponses = listOf("Sorry I missed you, calling back soon."),
                    onSendBatchText = { numbers, message -> sent = numbers to message },
                )
            }
        }
        composeRule.onNodeWithTag("recent_row_1").performTouchInput { longClick() }
        composeRule.onNodeWithText("1 selected").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_row_2").performClick()
        composeRule.onNodeWithText("2 selected").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_row_3").performClick()
        composeRule.onNodeWithText("2 selected").assertIsDisplayed() // Blocked numbers aren't texted.

        composeRule.onNodeWithTag("recents_selection_text").performClick()
        composeRule.onNodeWithText("Text 2 people").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_batch_send").performClick()
        assertEquals(listOf("+919820011223", "+919811144556") to "Sorry I missed you, calling back soon.", sent)
        composeRule.onNodeWithTag("recents_filter_row").assertIsDisplayed() // Selection cleared.
    }

    @Test
    fun `select all picks every textable call and clear leaves selection`() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = CallLogGrouper.group(calls),
                    activeFilter = RecentsFilter.ALL,
                    onSelectFilter = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    defaultCountryIso = "IN",
                    onSendBatchText = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithTag("recent_row_2").performTouchInput { longClick() }
        composeRule.onNodeWithTag("recents_selection_all").performClick()
        composeRule.onNodeWithText("2 selected").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_selection_clear").performClick()
        composeRule.onNodeWithTag("recents_selection_bar").assertDoesNotExist()
    }

    @Test
    fun `driving is Android Auto or a car's Bluetooth, never a headset`() {
        assertTrue(DrivingDetector.looksLikeCar("Toyota Corolla"))
        assertTrue(DrivingDetector.looksLikeCar("MY CAR"))
        assertTrue(DrivingDetector.looksLikeCar("Uconnect 4C"))
        assertTrue(DrivingDetector.looksLikeCar("Maruti Suzuki SmartPlay"))
        assertFalse(DrivingDetector.looksLikeCar("Pixel Buds Pro"))
        assertFalse(DrivingDetector.looksLikeCar("boAt Rockerz 450"))
        assertFalse("'card' is not 'car'", DrivingDetector.looksLikeCar("Sound Card"))
        assertFalse(DrivingDetector.looksLikeCar(null))

        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        assertFalse(DrivingDetector.isDriving(app))
        app.getSystemService(UiModeManager::class.java).enableCarMode(0)
        assertTrue("Android Auto / car mode", DrivingDetector.isDriving(app))
        app.getSystemService(UiModeManager::class.java).disableCarMode(0)
        assertFalse(app.container.settingsRepository.currentSettings.drivingAutoReplyEnabled)
        assertNull(null)
    }
}
