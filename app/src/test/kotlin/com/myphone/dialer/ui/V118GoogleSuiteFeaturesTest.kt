package com.myphone.dialer.ui

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.domain.export.DocxWriter
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.system.AppShortcutsPublisher
import com.myphone.dialer.ui.components.CallCalendarActionDialog
import com.myphone.dialer.ui.components.CallCalendarActionRequest
import com.myphone.dialer.ui.components.VoiceMemosDialog
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Spec-anchored verification suite for the 8 Google Suite & productivity features in v1.18.0.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class V118GoogleSuiteFeaturesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun recordingContext(base: Context, launched: MutableList<Intent>): Context =
        object : ContextWrapper(base) {
            override fun startActivity(intent: Intent) {
                launched += intent
            }
        }

    private fun registerPackageHandler(base: Context, intent: Intent, pkg: String) {
        val ri = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = "$pkg.HandlerActivity"
                enabled = true
                exported = true
            }
        }
        @Suppress("DEPRECATION")
        shadowOf(base.packageManager).addResolveInfoForIntent(intent, ri)
    }

    @Test
    fun `Feature 1 Google Calendar Schedule Follow-Up and Log Call intents pre-fill fields and CallCalendarActionDialog triggers callbacks`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val evening = ZonedDateTime.of(2026, 12, 6, 18, 20, 0, 0, zone).toInstant().toEpochMilli()
        val nextMorning = WorkspaceActionsHelper.defaultFollowUpSlotMillis(evening, zone)
        val nextMorningZoned = java.time.Instant.ofEpochMilli(nextMorning).atZone(zone)
        assertEquals(7, nextMorningZoned.dayOfMonth)
        assertEquals(10, nextMorningZoned.hour)
        assertEquals(0, nextMorningZoned.minute)

        val followUpIntent = WorkspaceActionsHelper.buildScheduleFollowUpCalendarIntent(
            callerLabel = "Priya Sharma",
            phoneNumber = "+919820012345",
            email = "priya@acme.in",
            latestNote = "Send revised invoice",
            startMillis = nextMorning,
            durationMinutes = 30,
        )
        assertEquals(Intent.ACTION_INSERT, followUpIntent.action)
        assertEquals(CalendarContract.Events.CONTENT_URI, followUpIntent.data)
        assertEquals("Follow up with Priya Sharma", followUpIntent.getStringExtra(CalendarContract.Events.TITLE))
        assertEquals("priya@acme.in", followUpIntent.getStringExtra(Intent.EXTRA_EMAIL))
        assertEquals(nextMorning, followUpIntent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1L))
        assertEquals(nextMorning + 30 * 60_000L, followUpIntent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, -1L))
        assertTrue(followUpIntent.getStringExtra(CalendarContract.Events.DESCRIPTION).orEmpty().contains("Send revised invoice"))

        val logIntent = WorkspaceActionsHelper.buildLogCallCalendarIntent(
            callerLabel = "Priya Sharma",
            phoneNumber = "+919820012345",
            directionLabel = "Incoming",
            callStartMillis = evening,
            durationSeconds = 185L,
            simLabel = "Jio",
            latestNote = "Discussed delivery",
        )
        assertEquals("Call: Priya Sharma", logIntent.getStringExtra(CalendarContract.Events.TITLE))
        assertEquals(evening, logIntent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1L))
        assertEquals(evening + 185_000L, logIntent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, -1L))
        assertTrue(logIntent.getStringExtra(CalendarContract.Events.DESCRIPTION).orEmpty().contains("SIM: Jio"))

        var scheduled = false
        var logged = false
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                CallCalendarActionDialog(
                    request = CallCalendarActionRequest(
                        callerLabel = "Priya Sharma",
                        phoneNumber = "+919820012345",
                        email = "priya@acme.in",
                        callStartMillis = evening,
                        durationSeconds = 185L,
                    ),
                    onDismiss = {},
                    onScheduleFollowUp = { scheduled = true },
                    onLogCallTimeBlock = { logged = true },
                )
            }
        }
        composeRule.onNodeWithTag("call_calendar_action_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_action_schedule_followup").performClick()
        composeRule.onNodeWithTag("calendar_action_log_call").performClick()
        assertTrue(scheduled)
        assertTrue(logged)
    }

    @Test
    fun `Feature 2 Calendar auto-silence silences only unknown non-VIP callers during non-all-day busy meetings`() {
        val now = 1_700_000_000_000L
        val busyMeeting = CalendarEventSnapshot(
            eventId = 1L,
            title = "Client Standup",
            beginMillis = now - 10 * 60_000L,
            endMillis = now + 20 * 60_000L,
            availability = CalendarContract.Events.AVAILABILITY_BUSY,
            isAllDay = false,
        )
        val allDayEvent = busyMeeting.copy(eventId = 2L, isAllDay = true)
        val freeEvent = busyMeeting.copy(eventId = 3L, availability = CalendarContract.Events.AVAILABILITY_FREE)

        // Opt-in disabled -> false
        assertFalse(
            CalendarRepository.shouldSilenceCallerForBusyMeeting(
                autoSilenceEnabled = false,
                isSavedContact = false,
                isVipContact = false,
                isEmergencyNumber = false,
                deliveryPassActive = false,
                events = listOf(busyMeeting),
                nowMillis = now,
            )
        )
        // Unknown non-VIP during active busy meeting -> silenced
        assertTrue(
            CalendarRepository.shouldSilenceCallerForBusyMeeting(
                autoSilenceEnabled = true,
                isSavedContact = false,
                isVipContact = false,
                isEmergencyNumber = false,
                deliveryPassActive = false,
                events = listOf(busyMeeting),
                nowMillis = now,
            )
        )
        // Saved contact, VIP, emergency, or Delivery Pass active -> NEVER silenced
        assertFalse(
            CalendarRepository.shouldSilenceCallerForBusyMeeting(
                autoSilenceEnabled = true,
                isSavedContact = true,
                isVipContact = false,
                isEmergencyNumber = false,
                deliveryPassActive = false,
                events = listOf(busyMeeting),
                nowMillis = now,
            )
        )
        assertFalse(
            CalendarRepository.shouldSilenceCallerForBusyMeeting(
                autoSilenceEnabled = true,
                isSavedContact = false,
                isVipContact = true,
                isEmergencyNumber = false,
                deliveryPassActive = false,
                events = listOf(busyMeeting),
                nowMillis = now,
            )
        )
        assertFalse(
            CalendarRepository.shouldSilenceCallerForBusyMeeting(
                autoSilenceEnabled = true,
                isSavedContact = false,
                isVipContact = false,
                isEmergencyNumber = true,
                deliveryPassActive = false,
                events = listOf(busyMeeting),
                nowMillis = now,
            )
        )
        assertFalse(
            CalendarRepository.shouldSilenceCallerForBusyMeeting(
                autoSilenceEnabled = true,
                isSavedContact = false,
                isVipContact = false,
                isEmergencyNumber = false,
                deliveryPassActive = true,
                events = listOf(busyMeeting),
                nowMillis = now,
            )
        )
        // All-day or Free events do NOT trigger auto-silence
        assertFalse(
            CalendarRepository.shouldSilenceCallerForBusyMeeting(
                autoSilenceEnabled = true,
                isSavedContact = false,
                isVipContact = false,
                isEmergencyNumber = false,
                deliveryPassActive = false,
                events = listOf(allDayEvent, freeEvent),
                nowMillis = now,
            )
        )
    }

    @Test
    fun `Feature 3 Dictate Note builds RecognizerIntent and appends spoken text cleanly`() {
        val intent = WorkspaceActionsHelper.buildDictateNoteIntent("Speak your call note")
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, intent.action)
        assertEquals(
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL),
        )

        val result = Intent().apply {
            putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf("  Call back with quote  "))
        }
        assertEquals("Call back with quote", WorkspaceActionsHelper.extractDictatedText(result))
        assertEquals(
            "Asked for invoice\nCall back with quote",
            WorkspaceActionsHelper.appendDictatedNote("Asked for invoice", "Call back with quote"),
        )
        assertEquals(
            "Call back with quote",
            WorkspaceActionsHelper.appendDictatedNote("  ", "Call back with quote"),
        )
    }

    @Test
    fun `Feature 4 Search Unknown Number builds Google URL and RecentsScreen shows Search Google only for unsaved callers`() {
        val searchUri = WorkspaceActionsHelper.buildGoogleNumberSearchUri("+91 98200-12345", "IN")
        assertNotNull(searchUri)
        assertEquals("https", searchUri!!.scheme)
        assertEquals("www.google.com", searchUri.host)
        assertEquals("\"+919820012345\"", searchUri.getQueryParameter("q"))

        val now = System.currentTimeMillis()
        val unknownEntry = CallLogEntry(601L, "+919820099999", null, CallDirectionType.INCOMING, now, 12L)
        val savedEntry = CallLogEntry(602L, "+919820012345", "Priya Sharma", CallDirectionType.INCOMING, now - 60_000L, 25L)

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = listOf(
                        GroupedCallLogItem(unknownEntry, listOf(unknownEntry), 1, DayBucket.TODAY),
                        GroupedCallLogItem(savedEntry, listOf(savedEntry), 1, DayBucket.TODAY),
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
                    onCalendarAction = {},
                    onDictateNoteForEntry = {},
                    onEmailCallRecap = { _, _ -> },
                )
            }
        }

        // Expand unknown caller -> Search Google, Calendar, Dictate, Email chips appear
        composeRule.onNodeWithTag("recent_row_601").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_action_dictate_601").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recent_action_calendar_601").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recent_action_email_601").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recent_action_search_google_601").performScrollTo().assertIsDisplayed()

        // Expand saved contact -> Search Google MUST NOT appear
        composeRule.onNodeWithTag("recent_row_602").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_action_search_google_602").assertDoesNotExist()
        composeRule.onNodeWithTag("recent_action_calendar_602").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `Feature 5 DocxWriter produces valid OOXML docx and DocumentShareHelper exports docx and saves memos or Vault to Google Drive`() {
        val bytes = DocxWriter.fromMarkdown(
            title = "R&D Call Dossier <Priya>",
            markdownContent = "# Call Dossier: Priya & Co\n\n## Notes\n- Send **invoice** <5000>\n",
        )
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = String(zis.readBytes(), StandardCharsets.UTF_8)
                entry = zis.nextEntry
            }
        }
        assertTrue("[Content_Types].xml" in entries)
        assertTrue("_rels/.rels" in entries)
        assertTrue("word/document.xml" in entries)
        val docXml = entries["word/document.xml"]!!
        assertTrue(docXml.contains("Priya &amp; Co"))
        assertTrue(docXml.contains("Send invoice &lt;5000&gt;"))

        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val launched = mutableListOf<Intent>()
        val recCtx = recordingContext(app, launched)

        assertTrue(
            DocumentShareHelper.launchOpenInDocs(
                context = recCtx,
                fileName = "priya-dossier.md",
                content = "# Priya\n- Follow up",
                title = "Priya Dossier",
            )
        )
        val docsIntent = launched.single()
        val innerDocs = if (docsIntent.action == Intent.ACTION_CHOOSER) {
            @Suppress("DEPRECATION")
            docsIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        } else {
            docsIntent
        }
        assertEquals(DocxWriter.DOCX_MIME_TYPE, innerDocs.type)

        // Save voice memo & Vault backup to Google Drive
        val voiceDir = File(app.filesDir, "voice_notes").apply { mkdirs() }
        val memoFile = File(voiceDir, "vn_drive_test.m4a").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val memo = VoiceCallNote(99L, "+919820012345", memoFile.absolutePath, 8, 1_700_000_000_000L)

        launched.clear()
        val driveAudioProbe = DocumentShareHelper.buildSaveToDriveIntent(
            Uri.parse("content://com.myphone.dialer.fileprovider/voice_notes/vn_drive_test.m4a"),
            "audio/mp4",
            "Voice memo",
        )
        registerPackageHandler(app, driveAudioProbe, DocumentShareHelper.GOOGLE_DRIVE_PACKAGE)
        assertTrue(DocumentShareHelper.launchSaveVoiceNoteToDrive(recCtx, memo, "Priya"))
        assertEquals("audio/mp4", launched.single().type)

        launched.clear()
        assertTrue(DocumentShareHelper.launchSaveVaultToDrive(recCtx, """{"version":1}"""))
        val vaultIntent = launched.single()
        val innerVault = if (vaultIntent.action == Intent.ACTION_CHOOSER) {
            @Suppress("DEPRECATION")
            vaultIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        } else {
            vaultIntent
        }
        assertEquals("application/json", innerVault.type)
        memoFile.delete()
    }

    @Test
    fun `Feature 6 launchCallRecapEmail attaches voice memo m4a via FileProvider when present and falls back cleanly otherwise`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val voiceDir = File(app.filesDir, "voice_notes").apply { mkdirs() }
        val memoFile = File(voiceDir, "vn_gmail_test.m4a").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        val memo = VoiceCallNote(88L, "+919820012345", memoFile.absolutePath, 11, 1_700_000_000_000L)

        val launched = mutableListOf<Intent>()
        val recCtx = recordingContext(app, launched)

        assertTrue(
            WorkspaceActionsHelper.launchCallRecapEmail(
                context = recCtx,
                email = "priya@acme.in",
                callerLabel = "Priya Sharma",
                phoneNumber = "+919820012345",
                latestNote = "Confirm shipment",
                voiceNote = memo,
                callTimestampMillis = 1_700_000_000_000L,
                durationSeconds = 95L,
                simLabel = "Jio",
            )
        )
        val first = launched.single()
        val inner = if (first.action == Intent.ACTION_CHOOSER) {
            @Suppress("DEPRECATION")
            first.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        } else {
            first
        }
        assertEquals(Intent.ACTION_SEND, inner.action)
        assertEquals("audio/mp4", inner.type)
        assertTrue((inner.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        @Suppress("DEPRECATION")
        assertNotNull(inner.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertTrue(inner.getStringExtra(Intent.EXTRA_TEXT).orEmpty().contains("Confirm shipment"))

        // Without memo -> mailto ACTION_SENDTO
        launched.clear()
        assertTrue(
            WorkspaceActionsHelper.launchCallRecapEmail(
                context = recCtx,
                email = "priya@acme.in",
                callerLabel = "Priya Sharma",
                phoneNumber = "+919820012345",
                latestNote = "Confirm shipment",
                voiceNote = null,
            )
        )
        assertEquals(Intent.ACTION_SENDTO, launched.single().action)
        assertTrue(launched.single().dataString.orEmpty().startsWith("mailto:priya%40acme.in"))
        memoFile.delete()
    }

    @Test
    fun `Features 7 and 8 Shortcuts, VoiceMemosDialog, ContactDetailSheet, SettingsScreen, and Manifest obey offline zero-INTERNET rules`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication

        // Feature 7 shortcuts
        val contactShortcut = AppShortcutsPublisher.buildPinnedContactShortcut(app, 42L, "Priya Sharma", "+919820012345")
        assertNotNull(contactShortcut)
        assertEquals("Priya Sharma", contactShortcut!!.shortLabel.toString())
        val hubShortcut = AppShortcutsPublisher.buildPinnedVoiceMemosShortcut(app)
        assertEquals(MainActivity.ACTION_OPEN_VOICE_MEMOS, hubShortcut.intent.action)

        // Feature 8 Google Contacts intent & Maps Pin text
        val contactsIntent = WorkspaceActionsHelper.buildOpenInGoogleContactsIntent(42L)
        assertNotNull(contactsIntent)
        assertEquals(Intent.ACTION_VIEW, contactsIntent!!.action)
        assertEquals(
            android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, 42L),
            contactsIntent.data,
        )
        val pinText = WorkspaceActionsHelper.buildMapsPinShareText("Priya Sharma", "MG Road, Bengaluru")
        assertTrue(pinText.contains("Priya Sharma"))
        assertTrue(pinText.contains("https://maps.google.com/?q=MG%20Road%2C%20Bengaluru"))

        // UI checks: ContactDetailSheet shows Open in Google Contacts, Send Map Pin, Pin to Home
        val syncedContact = PhoneContact(
            id = 42L,
            displayName = "Priya Sharma",
            phones = listOf(ContactPhone("+919820012345", "Mobile")),
            email = "priya@acme.in",
            postalAddress = "MG Road, Bengaluru",
            isLocalOnly = false,
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactDetailSheet(
                    contact = syncedContact,
                    recentCalls = emptyList(),
                    isBlocked = false,
                    onDismiss = {},
                    onToggleFavorite = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEdit = {},
                    onBlockOrUnblock = {},
                    onDelete = {},
                )
            }
        }
        composeRule.onNodeWithTag("contact_action_send_map_pin").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("contact_action_open_google_contacts").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("contact_action_pin_home").performScrollTo().assertIsDisplayed()

        // Manifest verification: DeliveryPassTileService declared, ZERO INTERNET / WRITE_CALENDAR / QUERY_ALL_PACKAGES
        val manifestFile = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml"))
            .first { it.isFile }
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(manifestFile)
        val permNodes = doc.getElementsByTagName("uses-permission")
        val perms = (0 until permNodes.length).mapNotNull { idx ->
            val el = permNodes.item(idx) as? Element ?: return@mapNotNull null
            el.getAttributeNS("http://schemas.android.com/apk/res/android", "name")
                .ifBlank { el.getAttribute("android:name") }
        }.toSet()
        assertFalse("Manifest must NEVER declare INTERNET", Manifest.permission.INTERNET in perms)
        assertFalse("Manifest must NEVER declare WRITE_CALENDAR", Manifest.permission.WRITE_CALENDAR in perms)
        assertFalse("Manifest must NEVER declare QUERY_ALL_PACKAGES", "android.permission.QUERY_ALL_PACKAGES" in perms)

        val serviceNodes = doc.getElementsByTagName("service")
        val serviceNames = (0 until serviceNodes.length).mapNotNull { idx ->
            val el = serviceNodes.item(idx) as? Element ?: return@mapNotNull null
            el.getAttributeNS("http://schemas.android.com/apk/res/android", "name")
                .ifBlank { el.getAttribute("android:name") }
        }.toSet()
        assertTrue(".system.DeliveryPassTileService" in serviceNames)
    }

    @Test
    fun `VoiceMemosDialog and SettingsScreen render Google Drive backup, Pin to Home, and Auto-Silence Meetings controls`() {
        val memo = VoiceCallNote(501L, "+919820012345", "/tmp/a.m4a", 12, 1_700_000_000_000L)
        var driveSaved = false
        var pinned = false

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                VoiceMemosDialog(
                    voiceNotes = listOf(memo),
                    contacts = emptyList(),
                    playingVoiceNoteId = null,
                    onDismiss = {},
                    onTogglePlayVoiceNote = {},
                    onShareVoiceNote = { _, _ -> },
                    onCallNumber = {},
                    onDeleteVoiceNote = {},
                    onSaveToDrive = { _, _ -> driveSaved = true },
                    onPinHubToHome = { pinned = true },
                )
            }
        }
        composeRule.onNodeWithTag("hub_voice_note_drive_501").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("hub_pin_voice_memos_home").assertIsDisplayed().performClick()
        assertTrue(driveSaved)
        assertTrue(pinned)
    }

    @Test
    fun `SettingsScreen renders Auto-silence during meetings switch and Save Vault to Google Drive row`() {
        var autoSilenceToggled = false
        var driveVaultClicked = false
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SettingsScreen(
                    settings = AppSettings(),
                    isDefaultDialer = true,
                    isCallScreeningHeld = true,
                    onBack = {},
                    onOpenBlockedNumbers = {},
                    onRequestDefaultDialer = {},
                    onRequestCallScreeningRole = {},
                    onSetThemeMode = {},
                    onSetDynamicColor = {},
                    onSetSortOrder = {},
                    onSetDialpadTones = {},
                    onSetVibrateActions = {},
                    onSetVoicemailNumber = {},
                    onSetQuickResponses = {},
                    onSetCallerIdSpam = {},
                    onSetFilterSpam = {},
                    onSetAutoSilenceDuringMeetings = { autoSilenceToggled = it },
                    onSaveVaultToDrive = { driveVaultClicked = true },
                )
            }
        }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_auto_silence_meetings_switch"))
        composeRule.onNodeWithTag("settings_auto_silence_meetings_switch").assertIsDisplayed().performClick()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_google_drive_backup_hub_row"))
        composeRule.onNodeWithTag("settings_google_drive_backup_hub_row").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("google_drive_backup_hub_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("drive_hub_encrypt_switch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drive_hub_backup_to_drive_button").performClick()
        assertTrue(autoSilenceToggled)
        assertTrue(driveVaultClicked)
    }
}
