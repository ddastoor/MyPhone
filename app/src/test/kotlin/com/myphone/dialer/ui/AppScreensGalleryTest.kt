package com.myphone.dialer.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Golden screenshots of every main screen with everyday data (the layout audit covers the extreme
 * cases): what the app looks like, so visual changes are reviewed on purpose.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class AppScreensGalleryTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: MyPhoneApplication
        get() = ApplicationProvider.getApplicationContext()

    private val roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f),
    )

    private var savedZone: java.util.TimeZone? = null

    /**
     * The seeded calls are a few hours before "now": pin the local time to 18:xx so they always fall
     * in "Today" (at 3 AM most of them would be "Yesterday" and the screenshots would differ).
     */
    @org.junit.Before
    fun pinLocalTimeToEvening() {
        savedZone = java.util.TimeZone.getDefault()
        val utcHour = java.time.Instant.now().atZone(java.time.ZoneOffset.UTC).hour
        val offsetHours = ((18 - utcHour + 12).mod(24)) - 12
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(java.time.ZoneOffset.ofHours(offsetHours)))
    }

    @org.junit.After
    fun restoreTimeZone() {
        savedZone?.let { java.util.TimeZone.setDefault(it) }
    }

    private fun screenshotPath(fileName: String): String {
        val baseDir = if (File("app/src/test").exists()) File("app/src/test/screenshots") else File("src/test/screenshots")
        baseDir.mkdirs()
        return File(baseDir, fileName).path
    }

    private fun seed() {
        val container = app.container
        listOf(
            Triple("Aarav Mehta", "+919820011223", true),
            Triple("Diya Sharma", "+919811144556", true),
            Triple("Mom", "+919822200011", true),
            Triple("Rahul Verma", "+919867712345", false),
            Triple("Priya Raman", "+919845098450", false),
            Triple("Karan Kapoor", "+919999012345", false),
            Triple("Neha Iyer", "+919833344455", false),
            Triple("Dr. Venkataraman", "+914428293333", false),
        ).forEach { (name, number, fav) ->
            container.contactsRepository.saveContact(displayName = name, phoneNumber = number, isFavorite = fav)
        }
        val now = System.currentTimeMillis()
        listOf(
            Triple("+919820011223", CallDirectionType.INCOMING, 312L),
            Triple("+919811144556", CallDirectionType.MISSED, 0L),
            Triple("+911408889999", CallDirectionType.BLOCKED, 0L),
            Triple("+919867712345", CallDirectionType.OUTGOING, 95L),
            Triple("+919845098450", CallDirectionType.OUTGOING, 0L),
            Triple("+919822200011", CallDirectionType.INCOMING, 1_240L),
            Triple("+914428293333", CallDirectionType.OUTGOING, 180L),
        ).forEachIndexed { index, (number, type, duration) ->
            container.callLogRepository.recordLocalCall(
                number = number,
                type = type,
                durationSeconds = duration,
                timestampMillis = now - (index * 4 + 1) * 3_600_000L,
                blockReasonLabel = if (type == CallDirectionType.BLOCKED) "Telemarketer series 140* (TRAI)" else null,
                simLabel = if (index % 2 == 0) "Jio" else "Airtel",
            )
        }
        container.contactsRepository.refresh()
        container.callLogRepository.refresh()
    }

    private fun capture(name: String, dark: Boolean = false, navigate: (MainViewModel) -> Unit) {
        seed()
        val vm = MainViewModel(app)
        composeRule.setContent {
            MyPhoneTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColor = false) {
                MainPhoneScreen(viewModel = vm, onRequestDefaultDialer = {}, onRequestCallScreeningRole = {})
            }
        }
        composeRule.waitUntil(10_000) { vm.contactsFlow.value.isNotEmpty() && vm.callLogsFlow.value.isNotEmpty() }
        composeRule.runOnIdle { navigate(vm) }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(filePath = screenshotPath(name), roborazziOptions = roborazziOptions)
    }

    @Test fun favorites() = capture("gallery_favorites.png") { it.selectTab(PhoneTab.FAVORITES) }

    @Test fun recents() = capture("gallery_recents.png") { it.selectTab(PhoneTab.RECENTS) }

    @Test fun recentsDark() = capture("gallery_recents_dark.png", dark = true) { it.selectTab(PhoneTab.RECENTS) }

    @Test fun contacts() = capture("gallery_contacts.png") { it.selectTab(PhoneTab.CONTACTS) }

    @Test fun contactsDark() = capture("gallery_contacts_dark.png", dark = true) { it.selectTab(PhoneTab.CONTACTS) }

    @Test fun dialpad() = capture("gallery_dialpad.png") { it.openDialpad("98") }

    @Test fun settings() = capture("gallery_settings.png") { it.openSubDestination(SubDestination.SETTINGS) }

    @Test fun blockedNumbers() = capture("gallery_blocked.png") { it.openSubDestination(SubDestination.BLOCKED_NUMBERS) }

    @Test fun insights() = capture("gallery_insights.png") { it.openSubDestination(SubDestination.CALL_INSIGHTS) }
}
