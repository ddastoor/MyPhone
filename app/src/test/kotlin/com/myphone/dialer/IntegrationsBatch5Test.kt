package com.myphone.dialer

import android.content.Intent
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ContactTagsRepository
import com.myphone.dialer.domain.calendar.RunningLate
import com.myphone.dialer.telecom.ClientCallCalendarLogger
import com.myphone.dialer.ui.components.RunningLateBanner
import com.myphone.dialer.ui.components.RunningLateDialog
import com.myphone.dialer.ui.components.SendToContactDialog
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Integrations batch 5: "Send to contact" share target and "Running late" for meetings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp")
class IntegrationsBatch5Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: MyPhoneApplication
        get() = ApplicationProvider.getApplicationContext()

    private val aarav = PhoneContact(1, "Aarav Shah", listOf(ContactPhone("+919820011223")), email = "aarav@example.com")
    private val diya = PhoneContact(2, "Diya Rao", listOf(ContactPhone("+919811144556")), nicknames = listOf("Didi"))
    private val noPhone = PhoneContact(3, "Kabir Mehta", emptyList(), email = "kabir@example.com")

    // --- Send to contact ---------------------------------------------------------------------------

    @Test
    fun `shared text goes to the main screen with the text`() {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "  Flat 4B, Sea View, Bandra West  ")
        }
        val activity = Robolectric.buildActivity(SendToContactActivity::class.java, share).create().get()
        val forwarded = shadowOf(activity).nextStartedActivity
        assertEquals(MainActivity.ACTION_SEND_TEXT_TO_CONTACT, forwarded.action)
        assertEquals("Flat 4B, Sea View, Bandra West", forwarded.getStringExtra(MainActivity.EXTRA_SHARED_TEXT))
        assertEquals(MainActivity::class.java.name, forwarded.component?.className)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `an empty share opens nothing`() {
        val share = Intent(Intent.ACTION_SEND).apply { type = "text/plain" }
        val activity = Robolectric.buildActivity(SendToContactActivity::class.java, share).create().get()
        assertNull(shadowOf(activity).nextStartedActivity)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `the share target is in the manifest for plain text`() {
        val pm = app.packageManager
        val matches = pm.queryIntentActivities(
            Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(app.packageName),
            0,
        )
        assertTrue(matches.any { it.activityInfo.name == SendToContactActivity::class.java.name })
    }

    @Test
    fun `the dialog finds people by name, nickname or number and hands back the number`() {
        val sms = mutableListOf<String>()
        val whatsApp = mutableListOf<String>()
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SendToContactDialog(
                    text = "Flat 4B, Sea View, Bandra West",
                    contacts = listOf(aarav, diya, noPhone),
                    onSendSms = { sms += it },
                    onSendWhatsApp = { whatsApp += it },
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("send_to_contact_preview").assertIsDisplayed()
        composeRule.onNodeWithText("Kabir Mehta").assertDoesNotExist()

        composeRule.onNodeWithTag("send_to_contact_search").performTextInput("didi")
        composeRule.onNodeWithTag("send_to_contact_1").assertDoesNotExist()
        composeRule.onNodeWithTag("send_to_contact_2_whatsapp").performClick()
        assertEquals(listOf("+919811144556"), whatsApp)
    }

    @Test
    fun `a typed number can be used directly`() {
        val sms = mutableListOf<String>()
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SendToContactDialog(
                    text = "Hello",
                    contacts = listOf(aarav),
                    onSendSms = { sms += it },
                    onSendWhatsApp = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("send_to_contact_search").performTextInput("98765 43210")
        composeRule.onNodeWithTag("send_to_contact_typed_sms").performClick()
        assertEquals(listOf("98765 43210"), sms)
    }

    // --- Running late -----------------------------------------------------------------------------

    private val now = 1_800_000_000_000L
    private fun meeting(id: Long, minutesFromNow: Long, emails: List<String> = listOf("aarav@example.com"), names: List<String> = emptyList(), allDay: Boolean = false) =
        CalendarEventSnapshot(
            eventId = id,
            title = "Design review",
            beginMillis = now + minutesFromNow * 60_000L,
            endMillis = now + (minutesFromNow + 60) * 60_000L,
            attendeeEmails = emails,
            attendeeNames = names,
            isAllDay = allDay,
        )

    @Test
    fun `the meeting about to start, or just started, is the one offered`() {
        assertEquals(1L, RunningLate.findSoonMeeting(listOf(meeting(1, 20), meeting(2, 90)), now)?.eventId)
        assertEquals(3L, RunningLate.findSoonMeeting(listOf(meeting(3, -10)), now)?.eventId)
        assertNull(RunningLate.findSoonMeeting(listOf(meeting(4, -20)), now))
        assertNull(RunningLate.findSoonMeeting(listOf(meeting(5, 45)), now))
        assertNull(RunningLate.findSoonMeeting(listOf(meeting(6, 10, allDay = true)), now))
        // No one to tell: just a block of time on your own calendar.
        assertNull(RunningLate.findSoonMeeting(listOf(meeting(7, 10, emails = emptyList())), now))
        // The closest start wins.
        assertEquals(9L, RunningLate.findSoonMeeting(listOf(meeting(8, 25), meeting(9, -5)), now)?.eventId)
    }

    @Test
    fun `attendees are matched to contacts with a phone number`() {
        val event = meeting(1, 10, emails = listOf("AARAV@example.com ", "kabir@example.com"), names = listOf("diya rao"))
        val people = RunningLate.recipients(event, listOf(aarav, diya, noPhone))
        assertEquals(listOf(1L, 2L), people.map { it.id })
    }

    @Test
    fun `the message says how late and for what`() {
        assertEquals("Running about 10 minutes late for \"Design review\". Sorry!", RunningLate.message(10, " Design review "))
        assertEquals("Running about 5 minutes late. Sorry!", RunningLate.message(5, ""))
    }

    @Test
    fun `the dialog sends to the ticked people with the chosen delay`() {
        var sent: Pair<List<String>, String>? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RunningLateDialog(
                    meetingTitle = "Design review",
                    recipients = listOf(aarav, diya),
                    onSend = { numbers, message -> sent = numbers to message },
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("running_late_15m").performClick()
        composeRule.onNodeWithTag("running_late_recipient_2").performClick()
        composeRule.onNodeWithText("Send SMS").assertIsDisplayed()
        composeRule.onNodeWithTag("running_late_send").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("+919820011223"), sent?.first)
        assertEquals("Running about 15 minutes late for \"Design review\". Sorry!", sent?.second)
    }

    // --- Client calls in the calendar ----------------------------------------------------------------

    @Test
    fun `only contacts tagged Client are logged, and Client is a ready-made tag`() {
        assertTrue(ClientCallCalendarLogger.isClient(setOf("VIP", " client ")))
        assertFalse(ClientCallCalendarLogger.isClient(setOf("VIP", "Work")))
        assertTrue("Client" in ContactTagsRepository.PREDEFINED_TAGS)
    }

    @Test
    fun `a connected call becomes an entry with its length and notes`() {
        val start = 1_800_000_000_000L
        val entry = ClientCallCalendarLogger.entryFor("Aarav Shah", "+919820011223", true, start, start + 12 * 60_000L + 5_000L, "  Send revised quote  ")!!
        assertEquals("Call with Aarav Shah", entry.title)
        assertEquals(start, entry.beginMillis)
        assertEquals(
            "Incoming call · 13 min · +919820011223\n\nNotes:\nSend revised quote\n\nLogged by MyPhone",
            entry.description,
        )
        val long = ClientCallCalendarLogger.entryFor(null, "+919820011223", false, start, start + 75 * 60_000L, null)!!
        assertEquals("Call with +919820011223", long.title)
        assertEquals("Outgoing call · 1 h 15 min\n\nLogged by MyPhone", long.description)
    }

    @Test
    fun `calls that never connected are not offered`() {
        val start = 1_800_000_000_000L
        assertNull(ClientCallCalendarLogger.entryFor("Aarav", "+919820011223", true, 0L, start, null))
        assertNull(ClientCallCalendarLogger.entryFor("Aarav", "+919820011223", true, start, start + 4_000L, null))
    }

    @Test
    fun `the calendar app opens filled in and marked free, without calendar write access`() {
        val start = 1_800_000_000_000L
        val entry = ClientCallCalendarLogger.entryFor("Aarav Shah", "+919820011223", false, start, start + 300_000L, "Quote")!!
        val intent = ClientCallCalendarLogger.insertIntent(entry)
        assertEquals(Intent.ACTION_INSERT, intent.action)
        assertEquals(android.provider.CalendarContract.Events.CONTENT_URI, intent.data)
        assertEquals("Call with Aarav Shah", intent.getStringExtra(android.provider.CalendarContract.Events.TITLE))
        assertEquals(start, intent.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0L))
        assertEquals(start + 300_000L, intent.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, 0L))
        assertEquals(
            android.provider.CalendarContract.Events.AVAILABILITY_FREE,
            intent.getIntExtra(android.provider.CalendarContract.Events.AVAILABILITY, -1),
        )
        // No Calendar app on this test device: nothing is posted.
        assertFalse(ClientCallCalendarLogger.notify(app, entry))
        val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.isFile }.readText()
        assertFalse(manifest.contains("android.permission.WRITE_CALENDAR"))
    }

    @Test
    fun `with a Calendar app, the notification offers Add to calendar`() {
        val start = 1_800_000_000_000L
        val entry = ClientCallCalendarLogger.entryFor("Aarav Shah", "+919820011223", true, start, start + 300_000L, null)!!
        val calendarApp = android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = "com.example.calendar"
                name = "com.example.calendar.EditEvent"
                applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "com.example.calendar" }
            }
        }
        shadowOf(app.packageManager).addResolveInfoForIntent(ClientCallCalendarLogger.insertIntent(entry), calendarApp)
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(ClientCallCalendarLogger.notify(app, entry))
        val posted = shadowOf(app.getSystemService(android.app.NotificationManager::class.java)).allNotifications.single()
        assertEquals("Add \"Call with Aarav Shah\" to your calendar?", posted.extras.getString(androidx.core.app.NotificationCompat.EXTRA_TITLE))
        assertEquals("Add to calendar", posted.actions.single().title.toString())
    }

    // --- Screenshots ---------------------------------------------------------------------------------

    private val roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f))

    private fun screenshotPath(fileName: String): String {
        val baseDir = if (File("app/src/test").exists()) File("app/src/test/screenshots") else File("src/test/screenshots")
        baseDir.mkdirs()
        return File(baseDir, fileName).path
    }

    @Test
    fun sendToContactScreenshot() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SendToContactDialog(
                    text = "Flat 4B, Sea View Apartments, Carter Road, Bandra West, Mumbai 400050",
                    contacts = listOf(aarav, diya),
                    onSendSms = {},
                    onSendWhatsApp = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(isDialog()).captureRoboImage(screenshotPath("send_to_contact_dialog.png"), roborazziOptions = roborazziOptions)
    }

    @Test
    fun runningLateScreenshots() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                Column {
                    RunningLateBanner(title = "Design review", timeLabel = "4:30 PM", onTellThem = {}, onDismiss = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("running_late_banner").captureRoboImage(screenshotPath("running_late_banner.png"), roborazziOptions = roborazziOptions)
    }

    @Test
    fun runningLateDialogScreenshot() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RunningLateDialog(meetingTitle = "Design review", recipients = listOf(aarav, diya), onSend = { _, _ -> }, onDismiss = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(isDialog()).captureRoboImage(screenshotPath("running_late_dialog.png"), roborazziOptions = roborazziOptions)
    }
}
