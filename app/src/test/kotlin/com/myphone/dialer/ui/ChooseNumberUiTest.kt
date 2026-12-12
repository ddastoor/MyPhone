package com.myphone.dialer.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.ui.components.ChooseNumberDialog
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.ContactsScreen
import com.myphone.dialer.data.ContactSortOrder
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private val zara = PhoneContact(
    id = 7L,
    displayName = "Zara Khan",
    phones = listOf(
        ContactPhone("+919820011223", "Mobile"),
        ContactPhone("+912226001234", "Work"),
        ContactPhone("+447946095812", "Home (London)"),
    ),
)

private fun screenshotPath(fileName: String): String {
    val baseDir = if (File("app/src/test").exists()) File("app/src/test/screenshots") else File("src/test/screenshots")
    baseDir.mkdirs()
    return File(baseDir, fileName).path
}

private val roborazziOptions = RoborazziOptions(
    compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f),
)

/** "Choose number" for contacts with several numbers, and the default number in the contact sheet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class ChooseNumberUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pickingANumber_callsIt_andRemembersByDefault() {
        var called: Pair<ContactPhone, Boolean>? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ChooseNumberDialog(contact = zara, onCall = { phone, remember -> called = phone to remember }, onDismiss = {})
            }
        }
        composeRule.onNodeWithText("Choose number").assertIsDisplayed()
        composeRule.onNodeWithTag("choose_number_remember").assertIsOn()
        composeRule.onNodeWithTag("choose_number_option_1").performClick()
        assertEquals(zara.phones[1] to true, called)
        composeRule.onNode(isDialog()).captureRoboImage(screenshotPath("choose_number_dialog.png"), roborazziOptions = roborazziOptions)
    }

    @Test
    fun untickingRemember_callsOnce() {
        var called: Pair<ContactPhone, Boolean>? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ChooseNumberDialog(contact = zara, onCall = { phone, remember -> called = phone to remember }, onDismiss = {})
            }
        }
        composeRule.onNodeWithTag("choose_number_remember").performClick().assertIsOff()
        composeRule.onNodeWithTag("choose_number_option_2").performClick()
        assertEquals(zara.phones[2] to false, called)
    }

    @Test
    fun contactsList_callButton_callsTheContactNotItsFirstNumber() {
        var calledContact: PhoneContact? = null
        var calledNumber: String? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactsScreen(
                    contacts = listOf(zara),
                    sortOrder = ContactSortOrder.FIRST_NAME,
                    onCreateContact = {},
                    onOpenContactDetail = {},
                    onCallNumber = { calledNumber = it },
                    onCallContact = { calledContact = it },
                )
            }
        }
        composeRule.onNodeWithContentDescriptionCall()
        assertEquals(zara, calledContact)
        assertEquals(null, calledNumber)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onNodeWithContentDescriptionCall() {
        onNode(androidx.compose.ui.test.hasContentDescription("Call Zara Khan")).performClick()
    }

    @Test
    fun contactSheet_showsTheDefault_andClearsItInOneTap() {
        var cleared = false
        val withDefault = zara.copy(phones = zara.phones.mapIndexed { i, p -> p.copy(isDefault = i == 1) })
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactDetailSheet(
                    contact = withDefault,
                    recentCalls = emptyList(),
                    isBlocked = false,
                    onDismiss = {},
                    onToggleFavorite = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEdit = {},
                    onBlockOrUnblock = {},
                    onDelete = {},
                    onSetDefaultNumber = {},
                    onClearDefaultNumber = { cleared = true },
                )
            }
        }
        composeRule.onNodeWithTag("contact_number_default_badge_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Calls to this contact use the work number.").assertIsDisplayed()
        composeRule.onNode(isDialog()).captureRoboImage(screenshotPath("contact_detail_default_number.png"), roborazziOptions = roborazziOptions)
        composeRule.onNodeWithTag("contact_clear_default_number").performClick()
        assertTrue(cleared)
    }

    @Test
    fun contactSheet_longPressANumber_setsItAsDefault() {
        var chosen: ContactPhone? = null
        var called: String? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactDetailSheet(
                    contact = zara,
                    recentCalls = emptyList(),
                    isBlocked = false,
                    onDismiss = {},
                    onToggleFavorite = {},
                    onCallNumber = { called = it },
                    onMessageNumber = {},
                    onEdit = {},
                    onBlockOrUnblock = {},
                    onDelete = {},
                    onSetDefaultNumber = { chosen = it },
                    onClearDefaultNumber = {},
                )
            }
        }
        composeRule.onNodeWithText("Calls to this contact ask which number. Long-press a number to make it the default.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("contact_number_row_2").performTouchInput { longClick() }
        composeRule.onNodeWithTag("contact_number_set_default_2").performClick()
        assertEquals(zara.phones[2], chosen)
        assertEquals(null, called)
        // A plain tap on a number row calls that number.
        composeRule.onNodeWithTag("contact_number_row_0").performClick()
        assertEquals(zara.phones[0].number, called)
    }

    @Test
    fun oneNumber_noDefaultBadgeOrHint() {
        val single = zara.copy(phones = listOf(ContactPhone("+919820011223", "Mobile", isDefault = true)))
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactDetailSheet(
                    contact = single,
                    recentCalls = emptyList(),
                    isBlocked = false,
                    onDismiss = {},
                    onToggleFavorite = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEdit = {},
                    onBlockOrUnblock = {},
                    onDelete = {},
                    onSetDefaultNumber = {},
                    onClearDefaultNumber = {},
                )
            }
        }
        assertEquals(0, composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("contact_number_default_badge_0"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("contact_default_number_hint")).fetchSemanticsNodes().size)
    }
}

/** The same dialog on a small phone at 130% font: rows stay full-width and tappable, nothing clipped. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi", fontScale = 1.3f)
class ChooseNumberCompactLargeFontUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun manyLongNumbers_fitAndScroll() {
        val crowded = zara.copy(
            displayName = "Dr. Anantharaman Venkatasubramanian (Family physician)",
            phones = zara.phones + listOf(
                ContactPhone("+12025550147", "Assistant (front desk, extension 4471)"),
                ContactPhone("+919811144556", "Other"),
                ContactPhone("+919833322110", "Pager"),
            ),
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ChooseNumberDialog(contact = crowded, onCall = { _, _ -> }, onDismiss = {})
            }
        }
        // Bounds are in the dialog window; the screen is 640dp tall.
        val dialog = composeRule.onNodeWithTag("choose_number_dialog").getBoundsInRoot()
        assertTrue("dialog fits the screen", dialog.height <= 640.dp)
        for (i in crowded.phones.indices) {
            val option = composeRule.onNodeWithTag("choose_number_option_$i").performScrollTo().assertIsDisplayed().getBoundsInRoot()
            assertTrue("option $i is a full-width row", option.width > option.height * 2f)
            assertTrue("option $i is easy to tap", option.height >= 56.dp)
        }
        val remember = composeRule.onNodeWithTag("choose_number_remember").performScrollTo().assertIsDisplayed().getBoundsInRoot()
        assertTrue("remember row is easy to tap", remember.height >= 48.dp)
        val cancel = composeRule.onNodeWithTag("choose_number_cancel").assertIsDisplayed().getBoundsInRoot()
        assertTrue("cancel stays inside the dialog", cancel.bottom <= dialog.bottom)
        composeRule.onNode(isDialog()).captureRoboImage(
            screenshotPath("choose_number_dialog_compact_large_font.png"),
            roborazziOptions = roborazziOptions,
        )
    }
}
