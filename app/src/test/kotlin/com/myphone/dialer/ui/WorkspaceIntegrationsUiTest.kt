package com.myphone.dialer.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.Settings
import android.telecom.Call
import android.view.View
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.UpcomingMeetingDialIn
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.calendar.ParsedConferenceBridge
import com.myphone.dialer.domain.calllog.CallContextSummary
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallInsightsReport
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.export.CallLogCsvExporter
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CompletedCallFollowUp
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.blocking.BlockedNumbersScreen
import com.myphone.dialer.ui.components.DirectChatChooserDialog
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.insights.CallInsightsScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class WorkspaceIntegrationsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeUiCalendarProvider : ContentProvider() {
        val events = CopyOnWriteArrayList<ContentValues>()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            if (uri.toString().startsWith(CalendarContract.Instances.CONTENT_URI.toString())) {
                val cols = projection ?: arrayOf(
                    CalendarContract.Instances.EVENT_ID,
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.AVAILABILITY,
                    CalendarContract.Instances.EVENT_LOCATION,
                    CalendarContract.Instances.DESCRIPTION,
                    CalendarContract.Instances.ALL_DAY,
                )
                val cursor = MatrixCursor(cols)
                events.forEach { row ->
                    cursor.addRow(cols.map { col -> row.get(col) }.toTypedArray())
                }
                return cursor
            }
            return MatrixCursor(projection ?: emptyArray())
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    @Test
    fun `Items 1, 2, 7, 9 InCallScreen renders calendar context, busy decline SMS, address navigate, Meet video, and timebox timer preserving pure white`() {
        var callState by mutableStateOf(Call.STATE_RINGING)
        var declinedWith: String? = null
        var meetEscalated = false
        var timerMinutes: Int? = null
        var navigatedAddress: String? = null
        var hostView: View? = null

        val prevInspector = isDebugInspectorInfoEnabled
        isDebugInspectorInfoEnabled = true
        try {
            composeRule.setContent {
                hostView = LocalView.current
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = InCallUiState(
                            primaryCall = ManagedCallUi(
                                id = "ws-call-1",
                                number = "+14155550101",
                                displayName = "Priya Sharma",
                                state = callState,
                                connectTimeMillis = if (callState == Call.STATE_ACTIVE) System.currentTimeMillis() - 5_000L else 0L,
                                isHoldable = true,
                                isConference = false,
                                verificationStatus = 0,
                            ),
                            callContext = CallContextSummary(
                                calendarContext = "Today 3:00 PM • Design Review",
                                contactAddress = "221B Baker St, London",
                            ),
                            busyDeclineMessage = "In a meeting until 4:00 PM — I'll call you right back.",
                        ),
                        quickResponses = listOf("Can't talk now."),
                        onAnswer = {},
                        onDecline = { declinedWith = it },
                        onHangUp = {},
                        onToggleMute = {},
                        onSelectAudioRoute = {},
                        onToggleHold = {},
                        onSwapCalls = {},
                        onMergeCalls = {},
                        onAddCall = {},
                        onPlayDtmf = {},
                        onEscalateToMeet = { meetEscalated = true },
                        onStartTimer = { timerMinutes = it },
                        onNavigateToAddress = { navigatedAddress = it },
                    )
                }
            }

            // Pure white background & force-dark disabled even under ThemeMode.DARK
            val nonNullHost = hostView ?: error("Expected LocalView")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse(nonNullHost.isForceDarkAllowed)
            }
            val bgColors = ancestorBackgroundColors(composeRule.onNodeWithTag("incall_caller_title"))
            assertTrue("Expected Color.White root background, got $bgColors", Color.White in bgColors)

            // Calendar & Address chips displayed; Meet & Timer hidden while ringing
            composeRule.onNodeWithTag("incall_calendar_context_chip").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_address_navigate_chip").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_action_meet_video").assertDoesNotExist()
            composeRule.onNodeWithTag("incall_action_set_timer").assertDoesNotExist()

            // Busy-aware Smart Decline SMS option prepended above regular quick responses
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("incall_quick_reply_button").performClick()
                composeRule.onNodeWithTag("incall_busy_decline_option").assertIsDisplayed()
                composeRule.onNodeWithText("Can't talk now.").assertIsDisplayed()
                composeRule.onNodeWithTag("incall_busy_decline_option").performClick()
            }
            assertEquals("In a meeting until 4:00 PM — I'll call you right back.", declinedWith)

            // Active state reveals Meet / Video & Timer pills + address navigation
            callState = Call.STATE_ACTIVE
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("incall_address_navigate_chip").performClick()
            assertEquals("221B Baker St, London", navigatedAddress)

            composeRule.onNodeWithTag("incall_action_meet_video").assertIsDisplayed().performClick()
            assertTrue(meetEscalated)

            composeRule.onNodeWithTag("incall_action_set_timer").assertIsDisplayed()
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("incall_action_set_timer").performClick()
                composeRule.onNodeWithTag("incall_timer_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("incall_timer_preset_5m").assertIsDisplayed()
                composeRule.onNodeWithTag("incall_timer_preset_10m").assertIsDisplayed()
                composeRule.onNodeWithTag("incall_timer_preset_15m").assertIsDisplayed()
                composeRule.onNodeWithTag("incall_timer_preset_30m").assertIsDisplayed()
                composeRule.onNodeWithTag("incall_timer_preset_15m").performClick()
            }
            assertEquals(15, timerMinutes)
        } finally {
            isDebugInspectorInfoEnabled = prevInspector
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `Items 1, 2, 7, 9 InCallScreen keeps all action buttons visible on compact 360x640 viewport`() {
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = ManagedCallUi(
                            id = "compact-ws-1",
                            number = "+14155550101",
                            displayName = "Priya Sharma",
                            state = Call.STATE_ACTIVE,
                            connectTimeMillis = System.currentTimeMillis() - 10_000L,
                            isHoldable = true,
                            isConference = false,
                            verificationStatus = 0,
                        ),
                        callContext = CallContextSummary(
                            calendarContext = "Today 3:00 PM • Standup",
                            contactAddress = "221B Baker St",
                        ),
                    ),
                    quickResponses = emptyList(),
                    onAnswer = {},
                    onDecline = {},
                    onHangUp = {},
                    onToggleMute = {},
                    onSelectAudioRoute = {},
                    onToggleHold = {},
                    onSwapCalls = {},
                    onMergeCalls = {},
                    onAddCall = {},
                    onPlayDtmf = {},
                )
            }
        }

        composeRule.onNodeWithTag("incall_calendar_context_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_address_navigate_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_meet_video").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_set_timer").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_mute").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_end_call_button").assertIsDisplayed()
    }

    @Test
    fun `Items 1, 3, 8, 10 MainPhoneScreen surfaces next_meeting_dialin_card and post_call_followup_card with dismiss and preserves Contacts count`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val fakeCalendar = FakeUiCalendarProvider()
        val previousCalendarProvider = ShadowContentResolver.getProvider(CalendarContract.Instances.CONTENT_URI)
        val lastCallField = CallManager::class.java.getDeclaredField("_lastCompletedCall").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val mutableLastCompleted = lastCallField.get(CallManager) as MutableStateFlow<CompletedCallFollowUp?>

        try {
            CallManager.clearLastCompletedCall()
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, fakeCalendar)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR)

            val vm = MainViewModel(app)
            composeRule.setContent {
                MyPhoneTheme(dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }

            // Default state: cards omitted & Contacts node count == 2
            composeRule.onNodeWithTag("next_meeting_dialin_card").assertDoesNotExist()
            composeRule.onNodeWithTag("post_call_followup_card").assertDoesNotExist()
            composeRule.onAllNodesWithText("Contacts").assertCountEquals(2)

            // Upcoming meeting within 60 minutes -> next_meeting_dialin_card appears and dismisses
            val now = System.currentTimeMillis()
            fakeCalendar.events += ContentValues().apply {
                put(CalendarContract.Instances.EVENT_ID, 701L)
                put(CalendarContract.Instances.TITLE, "Quarterly Sync")
                put(CalendarContract.Instances.BEGIN, now + 15 * 60_000L)
                put(CalendarContract.Instances.END, now + 45 * 60_000L)
                put(CalendarContract.Instances.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
                put(CalendarContract.Instances.EVENT_LOCATION, "https://meet.google.com/aaa-bbbb-ccc")
                put(CalendarContract.Instances.DESCRIPTION, "Dial-in: +1 650-555-0199 PIN: 123456#")
                put(CalendarContract.Instances.ALL_DAY, 0)
            }
            shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
            vm.refreshCalendarContext()

            val deadline = System.currentTimeMillis() + 15_000L
            while (vm.upcomingMeetingDialIn.value == null && System.currentTimeMillis() < deadline) {
                Thread.sleep(20L)
            }
            org.junit.Assert.assertNotNull("Timed out waiting for the meeting dial-in to load", vm.upcomingMeetingDialIn.value)
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("next_meeting_dialin_card").assertIsDisplayed()
            composeRule.onNodeWithTag("next_meeting_dialin_join_button").assertIsDisplayed()
            composeRule.onNodeWithTag("next_meeting_dialin_dismiss_button").performClick()
            composeRule.onNodeWithTag("next_meeting_dialin_card").assertDoesNotExist()

            // Post-call follow-up card appears when CallManager.lastCompletedCall is populated
            mutableLastCompleted.value = CompletedCallFollowUp(
                number = "+14155550101",
                displayName = "Priya Sharma",
                direction = CallDirectionType.INCOMING,
                durationSeconds = 90L,
                endedAtMillis = now,
                latestNote = "Send revised quote",
                contactEmail = "priya@acme.com",
            )
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("post_call_followup_card").assertIsDisplayed()
            composeRule.onNodeWithTag("post_call_followup_open_actions").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("followup_actions_modal_card").assertIsDisplayed()
            composeRule.onNodeWithTag("followup_action_google_tasks").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("followup_action_google_keep").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("followup_action_email").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("action_pay_number").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("followup_actions_modal_close").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("post_call_followup_dismiss").performClick()
            composeRule.onNodeWithTag("post_call_followup_card").assertDoesNotExist()
        } finally {
            CallManager.clearLastCompletedCall()
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, previousCalendarProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR)
        }
    }

    @Test
    fun `Item 1 DialpadSheet renders dialpad_meeting_dialin_chip when input and clipboard are empty and joins on click`() {
        val context = RuntimeEnvironment.getApplication()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("text", ""))

        val meeting = UpcomingMeetingDialIn(
            eventId = 10L,
            title = "Standup",
            beginMillis = System.currentTimeMillis() + 600_000L,
            endMillis = System.currentTimeMillis() + 1_800_000L,
            bridge = ParsedConferenceBridge(
                phoneNumber = "+16505550199",
                pinCode = "123456#",
                providerLabel = "Google Meet",
                dialableString = "+16505550199,123456#",
            ),
        )
        var joinedMeeting: UpcomingMeetingDialIn? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                DialpadSheet(
                    input = "",
                    t9Matches = emptyList(),
                    tonesEnabled = false,
                    vibrateEnabled = false,
                    voicemailNumber = "*86",
                    onDigitClick = {},
                    onBackspace = {},
                    onClearAll = {},
                    onCall = {},
                    onCreateContact = {},
                    onDismiss = {},
                    upcomingMeetingDialIn = meeting,
                    onJoinMeetingDialIn = { joinedMeeting = it },
                )
            }
        }

        composeRule.onNodeWithTag("dialpad_meeting_dialin_chip").assertIsDisplayed().performClick()
        assertEquals(meeting, joinedMeeting)
    }

    @Test
    fun `Items 2, 3, 4, 7, 8, 10 ContactDetailSheet exposes Meet, Tasks, Keep, Pay, Maps, Follow-Up Email, and Docs SAF export`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exportFile = File(context.cacheDir, "ui_dossier_${System.nanoTime()}.md")
        val contact = PhoneContact(
            id = 42L,
            displayName = "Priya Sharma",
            phones = listOf(ContactPhone("+919876543210", "Mobile")),
            email = "priya@acme.com",
            notes = "Key account",
            postalAddress = "100 MG Road, Bengaluru",
        )
        val calls = listOf(
            CallLogEntry(
                id = 1L,
                number = "+919876543210",
                cachedName = "Priya Sharma",
                type = CallDirectionType.OUTGOING,
                timestampMillis = System.currentTimeMillis() - 3_600_000L,
                durationSeconds = 120L,
                note = "Confirmed delivery",
            )
        )
        val notes = listOf(
            CallNote(
                id = 5L,
                phoneNumber = "+919876543210",
                noteText = "Confirmed delivery",
                callTimestampMillis = System.currentTimeMillis() - 3_600_000L,
                updatedAtMillis = System.currentTimeMillis() - 3_500_000L,
            )
        )

        var meetClicked = false
        var taskClicked = false
        var keepClicked = false
        var payClickedNumber: String? = null
        var mapsClickedAddr: String? = null
        var emailClickedNote: String? = null
        val launchedIntents = mutableListOf<Intent>()

        val fakeOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    launchedIntents += contract.createIntent(context, input)
                    dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(exportFile)))
                }
            }
        }

        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides fakeOwner) {
                    MyPhoneTheme(dynamicColor = false) {
                        ContactDetailSheet(
                            contact = contact,
                            recentCalls = calls,
                            isBlocked = false,
                            onDismiss = {},
                            onToggleFavorite = {},
                            onCallNumber = {},
                            onMessageNumber = {},
                            onEdit = {},
                            onBlockOrUnblock = {},
                            onDelete = {},
                            contactCallNotes = notes,
                            onMeetVideoCall = { meetClicked = true },
                            onAddGoogleTask = { taskClicked = true },
                            onSaveGoogleKeep = { keepClicked = true },
                            onNavigateAddress = { mapsClickedAddr = it },
                            onFollowUpEmail = { _, note -> emailClickedNote = note },
                            onPayNumber = { payClickedNumber = it },
                            onSaveDossierMarkdownToUri = { uri, md ->
                                DocumentShareHelper.writeTextToUri(context.contentResolver, uri, md)
                            },
                        )
                    }
                }
            }

            composeRule.onNodeWithTag("contact_action_navigate_maps").performScrollTo().assertIsDisplayed().performClick()
            assertEquals("100 MG Road, Bengaluru", mapsClickedAddr)

            composeRule.onNodeWithTag("contact_action_meet_video").performScrollTo().assertIsDisplayed().performClick()
            assertTrue(meetClicked)

            composeRule.onNodeWithTag("contact_action_google_tasks").performScrollTo().assertIsDisplayed().performClick()
            assertTrue(taskClicked)

            composeRule.onNodeWithTag("contact_action_google_keep").performScrollTo().assertIsDisplayed().performClick()
            assertTrue(keepClicked)

            composeRule.onNodeWithTag("action_pay_number").performScrollTo().assertIsDisplayed().performClick()
            assertEquals("+919876543210", payClickedNumber)

            composeRule.onNodeWithTag("contact_action_followup_email").performScrollTo().assertIsDisplayed().performClick()
            assertEquals("Confirmed delivery", emailClickedNote)

            composeRule.mainClock.autoAdvance = false
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("contact_action_export_docs").performScrollTo().assertIsDisplayed().performClick()
                composeRule.mainClock.advanceTimeBy(200L)
                composeRule.onNodeWithTag("contact_export_docs_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("contact_export_open_docs").assertIsDisplayed()
                composeRule.onNodeWithTag("contact_export_save_md").assertIsDisplayed().performClick()
                composeRule.mainClock.advanceTimeBy(250L)
            }

            assertEquals(Intent.ACTION_CREATE_DOCUMENT, launchedIntents.last().action)
            assertEquals("text/markdown", launchedIntents.last().type)
            assertTrue(exportFile.exists())
            val savedMd = exportFile.readText(Charsets.UTF_8)
            assertTrue(savedMd.contains("# Contact Call Dossier: Priya Sharma"))
            assertTrue(savedMd.contains("Confirmed delivery"))
        } finally {
            composeRule.mainClock.autoAdvance = true
            exportFile.delete()
        }
    }

    @Test
    fun `Items 2 and 10 RecentsScreen Meet action and DirectChatChooserDialog Pay Number action invoke callbacks`() {
        var meetNumber: String? = null
        var payNumber: String? = null
        var showDirectChat by mutableStateOf(false)

        val now = System.currentTimeMillis()
        val entries = listOf(
            CallLogEntry(
                id = 1L,
                number = "+14155550101",
                cachedName = "Alice",
                type = CallDirectionType.INCOMING,
                timestampMillis = now,
            )
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(entries),
                    activeFilter = RecentsFilter.ALL,
                    onSelectFilter = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    onMeetVideoCall = { meetNumber = it },
                )
                if (showDirectChat) {
                    DirectChatChooserDialog(
                        rawNumber = "+919876543210",
                        defaultCountryIso = "IN",
                        onDismiss = { showDirectChat = false },
                        onSelectPlatform = { _, _ -> },
                        onPayNumber = { payNumber = it },
                    )
                }
            }
        }

        composeRule.onNodeWithText("Alice").performClick()
        composeRule.onNodeWithTag("recent_action_meet_video_1").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("+14155550101", meetNumber)

        showDirectChat = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("action_pay_number").assertIsDisplayed().performClick()
        assertEquals("+919876543210", payNumber)
    }

    @Test
    fun `Item 5 CallInsightsScreen opens CallLogCsvExportDialog, filters by Last 7d, and saves RFC-4180 CSV via SAF`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val csvFile = File(context.cacheDir, "ui_call_log_${System.nanoTime()}.csv")
        val now = System.currentTimeMillis()
        val logs = listOf(
            CallLogEntry(
                id = 1L,
                number = "+14155550101",
                cachedName = "Recent Client",
                type = CallDirectionType.OUTGOING,
                timestampMillis = now - 2L * 24 * 3_600_000L,
                durationSeconds = 95L,
            ),
            CallLogEntry(
                id = 2L,
                number = "+14155550202",
                cachedName = "Older Client",
                type = CallDirectionType.INCOMING,
                timestampMillis = now - 20L * 24 * 3_600_000L,
                durationSeconds = 60L,
            ),
        )
        val launchedIntents = mutableListOf<Intent>()
        val fakeOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    launchedIntents += contract.createIntent(context, input)
                    dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(csvFile)))
                }
            }
        }

        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides fakeOwner) {
                    MyPhoneTheme(dynamicColor = false) {
                        CallInsightsScreen(
                            report = CallInsightsReport(totalCalls = 2, totalTalkSeconds = 155L),
                            onCallNumber = {},
                            onBack = {},
                            callLogs = logs,
                        )
                    }
                }
            }

            composeRule.mainClock.autoAdvance = false
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("export_call_log_sheets_button").assertIsDisplayed().performClick()
                composeRule.mainClock.advanceTimeBy(200L)

                composeRule.onNodeWithTag("csv_export_dialog").assertIsDisplayed()
                composeRule.onNodeWithText("2 matching calls ready to export").assertIsDisplayed()

                composeRule.onNodeWithTag("csv_export_range_all").assertIsDisplayed()
                composeRule.onNodeWithTag("csv_export_range_30d").assertIsDisplayed()
                composeRule.onNodeWithTag("csv_export_range_7d").assertIsDisplayed().performClick()
                composeRule.mainClock.advanceTimeBy(100L)
                composeRule.onNodeWithText("1 matching calls ready to export").assertIsDisplayed()

                composeRule.onNodeWithTag("csv_export_open_sheets").assertIsDisplayed()
                composeRule.onNodeWithTag("csv_export_save_file").assertIsDisplayed().performClick()
                composeRule.mainClock.advanceTimeBy(250L)
            }

            assertEquals(Intent.ACTION_CREATE_DOCUMENT, launchedIntents.last().action)
            assertEquals("text/csv", launchedIntents.last().type)
            assertTrue(csvFile.exists())
            val content = csvFile.readText(Charsets.UTF_8)
            assertTrue(content.startsWith(CallLogCsvExporter.CSV_HEADER))
            assertTrue(content.contains("Recent Client"))
            assertFalse(content.contains("Older Client"))
        } finally {
            composeRule.mainClock.autoAdvance = true
            csvFile.delete()
        }
    }

    @Test
    fun `Items 1, 5, 11 SettingsScreen and BlockedNumbersScreen expose Strict Focus Shield, Calendar row, and Sheets CSV button`() {
        var settings by mutableStateOf(AppSettings())
        var calendarRequested = false

        composeRule.setContent {
            var showBlocked by remember { mutableStateOf(false) }
            MyPhoneTheme(dynamicColor = false) {
                if (!showBlocked) {
                    SettingsScreen(
                        settings = settings,
                        isDefaultDialer = true,
                        isCallScreeningHeld = true,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                        onOpenBlockedNumbers = { showBlocked = true },
                        onSetFilterSpam = {},
                        onSetCallerIdSpam = {},
                        onSetThemeMode = {},
                        onSetDynamicColor = {},
                        onSetSortOrder = {},
                        onSetDialpadTones = {},
                        onSetVibrateActions = {},
                        onSetVoicemailNumber = {},
                        onSetQuickResponses = {},
                        onBack = {},
                        hasCalendarPermission = false,
                        onRequestCalendarPermission = { calendarRequested = true },
                        onToggleStrictFocusShield = { enabled ->
                            settings = settings.copy(strictFocusShieldEnabled = enabled)
                        },
                    )
                } else {
                    BlockedNumbersScreen(
                        rules = emptyList(),
                        blockedLogs = emptyList(),
                        settings = settings,
                        isDefaultDialer = true,
                        isCallScreeningHeld = true,
                        prefillPattern = null,
                        onConsumePrefillPattern = {},
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                        onToggleBlockUnknown = {},
                        onToggleAllowContactsBypass = {},
                        onAddRule = { _, _ -> throw AssertionError("Unused") },
                        onUpdateRule = { _, _, _, _ -> throw AssertionError("Unused") },
                        onToggleRule = { _, _ -> },
                        onDeleteRule = {},
                        onClearBlockedHistory = {},
                        onEvaluateTestNumber = { _, _ -> BlockDecision.Allowed },
                        onExportRulesToUri = { Result.success(0) },
                        onImportRulesFromUri = { throw AssertionError("Unused") },
                        onBack = { showBlocked = false },
                        onToggleStrictFocusShield = { enabled ->
                            settings = settings.copy(strictFocusShieldEnabled = enabled)
                        },
                    )
                }
            }
        }

        // Strict Focus Shield toggle in Settings
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("strict_focus_shield_toggle"))
        composeRule.onNodeWithTag("strict_focus_shield_toggle").assertIsOff().performClick()
        assertTrue(settings.strictFocusShieldEnabled)
        composeRule.onNodeWithTag("strict_focus_shield_toggle").assertIsOn()

        // Opt-in Calendar context row in Settings
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_calendar_context_row"))
        composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
        assertTrue(calendarRequested)
        composeRule.onNodeWithTag("settings_calendar_context_dialog").assertDoesNotExist()

        // Export Call Log (Sheets / CSV) row in Settings opens dialog
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("export_call_log_sheets_button"))
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("export_call_log_sheets_button").performClick()
            composeRule.onNodeWithTag("csv_export_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("Close").performClick()
        }

        // Navigate into BlockedNumbersScreen and verify compact shield chip + preserved header
        composeRule.onNode(hasScrollAction()).performScrollToNode(
            androidx.compose.ui.test.hasText("Blocked numbers & wildcard rules")
        )
        composeRule.onNodeWithText("Blocked numbers & wildcard rules").performClick()
        composeRule.onNodeWithText("Blocked numbers & patterns").assertIsDisplayed()
        composeRule.onNodeWithTag("blocked_focus_shield_chip").assertIsDisplayed().performClick()
        assertFalse(settings.strictFocusShieldEnabled)
    }

    @Test
    fun `Calendar context row opens status dialog and action intents when permission is granted`() {
        val app = RuntimeEnvironment.getApplication()
        val appShadow = shadowOf(app)
        while (appShadow.nextStartedActivity != null) { /* drain */ }
        var hostContext: Context? = null

        val now = System.currentTimeMillis()
        val activeBusyEvent = CalendarEventSnapshot(
            eventId = 101L,
            title = "Architecture Sync",
            beginMillis = now - 300_000L,
            endMillis = now + 900_000L,
            availability = CalendarContract.Events.AVAILABILITY_BUSY,
        )
        val upcomingMeeting = UpcomingMeetingDialIn(
            eventId = 102L,
            title = "Design Review",
            beginMillis = now + 1_200_000L,
            endMillis = now + 3_000_000L,
            bridge = ParsedConferenceBridge(
                phoneNumber = "+16505550199",
                pinCode = "123456#",
                providerLabel = "Google Meet",
                dialableString = "+16505550199,123456#",
            ),
        )
        val expectedBusySms = CalendarRepository.buildBusySmartDeclineMessage(activeBusyEvent)
        var calendarRequested = false

        composeRule.setContent {
            hostContext = LocalContext.current
            MyPhoneTheme(dynamicColor = false) {
                SettingsScreen(
                    settings = AppSettings(),
                    isDefaultDialer = true,
                    isCallScreeningHeld = true,
                    onRequestDefaultDialer = {},
                    onRequestCallScreeningRole = {},
                    onOpenBlockedNumbers = {},
                    onSetFilterSpam = {},
                    onSetCallerIdSpam = {},
                    onSetThemeMode = {},
                    onSetDynamicColor = {},
                    onSetSortOrder = {},
                    onSetDialpadTones = {},
                    onSetVibrateActions = {},
                    onSetVoicemailNumber = {},
                    onSetQuickResponses = {},
                    onBack = {},
                    hasCalendarPermission = true,
                    onRequestCalendarPermission = { calendarRequested = true },
                    upcomingMeetingDialIn = upcomingMeeting,
                    todayCalendarEvents = listOf(activeBusyEvent),
                )
            }
        }
        (hostContext as? Activity)?.let { act ->
            while (shadowOf(act).nextStartedActivity != null) { /* drain */ }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_calendar_context_row"))
        composeRule.onNodeWithText("Enabled — shows caller meeting context, busy SMS, & dial-in bridge").assertIsDisplayed()

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
            assertFalse(calendarRequested)

            composeRule.onNodeWithTag("settings_calendar_context_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("Calendar meeting context").assertIsDisplayed()
            composeRule.onNodeWithText("Permission: Granted (read-only Calendar access)").assertIsDisplayed()
            composeRule.onNodeWithText("Today's events: 1 synced").assertIsDisplayed()
            composeRule.onNodeWithText(
                "Caller meeting context: Active — matching caller names, numbers, or emails appear during calls and in contact details."
            ).assertIsDisplayed()
            composeRule.onNodeWithText("Busy SMS: Active — \"$expectedBusySms\"").assertIsDisplayed()
            composeRule.onNodeWithText("Next dial-in bridge: Design Review (+16505550199,123456#)").assertIsDisplayed()

            composeRule.onNodeWithTag("settings_calendar_open_app_button").performClick()
        }
        composeRule.onNodeWithTag("settings_calendar_context_dialog").assertDoesNotExist()
        val calendarIntent = (hostContext as? Activity)?.let { shadowOf(it).nextStartedActivity }
            ?: appShadow.nextStartedActivity
        assertEquals(Intent.ACTION_MAIN, calendarIntent.action)
        assertTrue(calendarIntent.hasCategory(Intent.CATEGORY_APP_CALENDAR))

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
            composeRule.onNodeWithTag("settings_calendar_context_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_calendar_permissions_button").performClick()
        }
        composeRule.onNodeWithTag("settings_calendar_context_dialog").assertDoesNotExist()
        val permissionsIntent = (hostContext as? Activity)?.let { shadowOf(it).nextStartedActivity }
            ?: appShadow.nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, permissionsIntent.action)
        assertEquals(app.packageName, permissionsIntent.data?.schemeSpecificPart)

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
            composeRule.onNodeWithTag("settings_calendar_context_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("Done").performClick()
        }
        composeRule.onNodeWithTag("settings_calendar_context_dialog").assertDoesNotExist()
        assertFalse(calendarRequested)
    }

    @Test
    fun `Calendar context row requests permission when denied and opens empty-state dialog once granted or closes on revocation`() {
        var hasCalendarPermission by mutableStateOf(false)
        var requestCount = 0

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SettingsScreen(
                    settings = AppSettings(),
                    isDefaultDialer = true,
                    isCallScreeningHeld = true,
                    onRequestDefaultDialer = {},
                    onRequestCallScreeningRole = {},
                    onOpenBlockedNumbers = {},
                    onSetFilterSpam = {},
                    onSetCallerIdSpam = {},
                    onSetThemeMode = {},
                    onSetDynamicColor = {},
                    onSetSortOrder = {},
                    onSetDialpadTones = {},
                    onSetVibrateActions = {},
                    onSetVoicemailNumber = {},
                    onSetQuickResponses = {},
                    onBack = {},
                    hasCalendarPermission = hasCalendarPermission,
                    onRequestCalendarPermission = { requestCount++ },
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_calendar_context_row"))
        composeRule.onNodeWithText("Calendar meeting context & dial-in").assertIsDisplayed()
        composeRule.onNodeWithText("Optional — tap to grant Calendar access for meeting context").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
        assertEquals(1, requestCount)
        composeRule.onNodeWithTag("settings_calendar_context_dialog").assertDoesNotExist()

        hasCalendarPermission = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Enabled — shows caller meeting context, busy SMS, & dial-in bridge").assertIsDisplayed()

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
            assertEquals(1, requestCount)
            composeRule.onNodeWithTag("settings_calendar_context_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("Calendar meeting context").assertIsDisplayed()
            composeRule.onNodeWithText("Permission: Granted (read-only Calendar access)").assertIsDisplayed()
            composeRule.onNodeWithText("Today's events: No events found in the next 24 hours").assertIsDisplayed()
            composeRule.onNodeWithText(
                "Caller meeting context: Active — matching caller names, numbers, or emails appear during calls and in contact details."
            ).assertIsDisplayed()
            composeRule.onNodeWithText(
                "Busy SMS: Ready — suggests your meeting end time while a busy calendar event is active."
            ).assertIsDisplayed()
            composeRule.onNodeWithText(
                "Next dial-in bridge: No conference bridge detected in the next 60 minutes."
            ).assertIsDisplayed()
        }

        hasCalendarPermission = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_calendar_context_dialog").assertDoesNotExist()
    }

    @Test
    fun `Calendar context dialog supports Calendar fallback intent and missing-app snackbars without hanging`() {
        val launchedIntents = mutableListOf<Intent>()
        var failMode = 1 // 1 = primary calendar fails (fallback succeeds), 2 = all startActivity calls fail

        composeRule.setContent {
            val baseContext = LocalContext.current
            val wrappedContext = object : ContextWrapper(baseContext) {
                override fun startActivity(intent: Intent) {
                    if (failMode == 2) throw ActivityNotFoundException("Unavailable")
                    if (failMode == 1 &&
                        intent.action == Intent.ACTION_MAIN &&
                        intent.hasCategory(Intent.CATEGORY_APP_CALENDAR)
                    ) {
                        throw ActivityNotFoundException("No primary calendar app")
                    }
                    launchedIntents += intent
                }

                override fun startActivity(intent: Intent, options: Bundle?) {
                    startActivity(intent)
                }
            }
            CompositionLocalProvider(LocalContext provides wrappedContext) {
                MyPhoneTheme(dynamicColor = false) {
                    SettingsScreen(
                        settings = AppSettings(),
                        isDefaultDialer = true,
                        isCallScreeningHeld = true,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                        onOpenBlockedNumbers = {},
                        onSetFilterSpam = {},
                        onSetCallerIdSpam = {},
                        onSetThemeMode = {},
                        onSetDynamicColor = {},
                        onSetSortOrder = {},
                        onSetDialpadTones = {},
                        onSetVibrateActions = {},
                        onSetVoicemailNumber = {},
                        onSetQuickResponses = {},
                        onBack = {},
                        hasCalendarPermission = true,
                    )
                }
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_calendar_context_row"))

        // Phase 1: primary CATEGORY_APP_CALENDAR fails -> falls back to ACTION_VIEW CalendarContract time URI
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
            composeRule.onNodeWithTag("settings_calendar_context_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_calendar_open_app_button").performClick()
        }
        composeRule.onNodeWithTag("settings_calendar_context_dialog").assertDoesNotExist()
        assertEquals(Intent.ACTION_VIEW, launchedIntents.last().action)
        assertTrue(
            launchedIntents.last().data?.toString()?.startsWith("${CalendarContract.CONTENT_URI}/time/") == true
        )

        // Phase 2: all intents fail -> snackbars appear for both action buttons without hanging
        failMode = 2
        composeRule.mainClock.autoAdvance = false
        try {
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
                composeRule.mainClock.advanceTimeBy(200L)
                composeRule.onNodeWithTag("settings_calendar_context_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("settings_calendar_open_app_button").performClick()
                composeRule.mainClock.advanceTimeBy(250L)
                composeRule.onNodeWithText("No calendar app found on this device").assertIsDisplayed()
                composeRule.mainClock.advanceTimeBy(5_000L)

                composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
                composeRule.mainClock.advanceTimeBy(200L)
                composeRule.onNodeWithTag("settings_calendar_context_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("settings_calendar_permissions_button").performClick()
                composeRule.mainClock.advanceTimeBy(250L)
                composeRule.onNodeWithText("Unable to open app permissions").assertIsDisplayed()
                composeRule.mainClock.advanceTimeBy(5_000L)
            }
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun `MainPhoneScreen Settings Calendar context row launches READ_CALENDAR permission and displays synced meeting context once granted`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val fakeCalendar = FakeUiCalendarProvider()
        val previousCalendarProvider = ShadowContentResolver.getProvider(CalendarContract.Instances.CONTENT_URI)
        val requestedPermissions = mutableListOf<String>()

        try {
            CallManager.clearLastCompletedCall()
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, fakeCalendar)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR)

            val now = System.currentTimeMillis()
            val activeEndMillis = now + 900_000L
            fakeCalendar.events += ContentValues().apply {
                put(CalendarContract.Instances.EVENT_ID, 801L)
                put(CalendarContract.Instances.TITLE, "Exec Standup")
                put(CalendarContract.Instances.BEGIN, now - 300_000L)
                put(CalendarContract.Instances.END, activeEndMillis)
                put(CalendarContract.Instances.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
                put(CalendarContract.Instances.EVENT_LOCATION, "")
                put(CalendarContract.Instances.DESCRIPTION, "")
                put(CalendarContract.Instances.ALL_DAY, 0)
            }
            fakeCalendar.events += ContentValues().apply {
                put(CalendarContract.Instances.EVENT_ID, 802L)
                put(CalendarContract.Instances.TITLE, "Product Review")
                put(CalendarContract.Instances.BEGIN, now + 1_200_000L)
                put(CalendarContract.Instances.END, now + 3_000_000L)
                put(CalendarContract.Instances.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
                put(CalendarContract.Instances.EVENT_LOCATION, "https://meet.google.com/aaa-bbbb-ccc")
                put(CalendarContract.Instances.DESCRIPTION, "Dial-in: +1 650-555-0199 PIN: 123456#")
                put(CalendarContract.Instances.ALL_DAY, 0)
            }
            val expectedBusySms = CalendarRepository.buildBusySmartDeclineMessage(
                CalendarEventSnapshot(
                    eventId = 801L,
                    title = "Exec Standup",
                    beginMillis = now - 300_000L,
                    endMillis = activeEndMillis,
                    availability = CalendarContract.Events.AVAILABILITY_BUSY,
                )
            )

            val vm = MainViewModel(app)
            val fakeOwner = object : ActivityResultRegistryOwner {
                override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?,
                    ) {
                        val perm = input as? String
                        if (perm != null) requestedPermissions += perm
                        if (perm == Manifest.permission.READ_CALENDAR) {
                            shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
                        }
                        @Suppress("UNCHECKED_CAST")
                        dispatchResult(requestCode, true as O)
                    }
                }
            }

            composeRule.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides fakeOwner) {
                    MyPhoneTheme(dynamicColor = false) {
                        MainPhoneScreen(
                            viewModel = vm,
                            onRequestDefaultDialer = {},
                            onRequestCallScreeningRole = {},
                        )
                    }
                }
            }

            composeRule.onNodeWithContentDescription("More options").performClick()
            composeRule.onNodeWithText("Settings").performClick()

            composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_calendar_context_row"))
            composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
            assertEquals(listOf(Manifest.permission.READ_CALENDAR), requestedPermissions)
            composeRule.onNodeWithTag("settings_calendar_context_dialog").assertDoesNotExist()

            val deadline = System.currentTimeMillis() + 15_000L
            while ((!vm.hasCalendarPermission.value ||
                    vm.todayCalendarEvents.value.size < 2 ||
                    vm.upcomingMeetingDialIn.value == null) &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(20L)
            }
            org.junit.Assert.assertNotNull("Timed out waiting for calendar context to load", vm.upcomingMeetingDialIn.value)
            composeRule.waitForIdle()

            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("settings_calendar_context_row").performClick()
                assertEquals(1, requestedPermissions.size)
                composeRule.onNodeWithTag("settings_calendar_context_dialog").assertIsDisplayed()
                composeRule.onNodeWithText("Permission: Granted (read-only Calendar access)").assertIsDisplayed()
                composeRule.onNodeWithText("Today's events: 2 synced").assertIsDisplayed()
                composeRule.onNodeWithText("Busy SMS: Active — \"$expectedBusySms\"").assertIsDisplayed()
                composeRule.onNodeWithText("Next dial-in bridge: Product Review (+16505550199,123456#)").assertIsDisplayed()
                composeRule.onNodeWithText("Done").performClick()
            }
            composeRule.onNodeWithTag("settings_calendar_context_dialog").assertDoesNotExist()
        } finally {
            CallManager.clearLastCompletedCall()
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, previousCalendarProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR)
        }
    }

    private fun ancestorBackgroundColors(nodeInteraction: SemanticsNodeInteraction): List<Color> {
        val colors = mutableListOf<Color>()
        var current: LayoutInfo? = nodeInteraction.fetchSemanticsNode().layoutInfo
        while (current != null) {
            current.getModifierInfo()
                .mapNotNull { it.modifier as? InspectableValue }
                .filter { it.nameFallback == "background" }
                .forEach { bgModifier ->
                    val props = bgModifier.inspectableElements.associate { it.name to it.value }
                    (props["color"] as? Color)?.let { colors += it }
                    (props["brush"] as? SolidColor)?.let { colors += it.value }
                }
            current = current.parentInfo
        }
        return colors
    }

    private inline fun withShortDialogIdleTimeout(
        seconds: Long = 10L,
        block: () -> Unit,
    ) {
        val setTimeout = Class.forName("androidx.test.espresso.IdlingPolicies").getMethod(
            "setMasterPolicyTimeout",
            Long::class.javaPrimitiveType,
            java.util.concurrent.TimeUnit::class.java,
        )
        setTimeout.invoke(null, seconds, java.util.concurrent.TimeUnit.SECONDS)
        try {
            block()
        } finally {
            setTimeout.invoke(null, 60L, java.util.concurrent.TimeUnit.SECONDS)
        }
    }
}
