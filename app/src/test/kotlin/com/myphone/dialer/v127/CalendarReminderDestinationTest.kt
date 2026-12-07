package com.myphone.dialer.v127

import android.content.Intent
import android.provider.CalendarContract
import android.telecom.Call
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.ReminderDestination
import com.myphone.dialer.domain.calendar.CalendarCallbackSuggestion
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.export.VaultBackupCategory
import com.myphone.dialer.domain.export.VaultDeviceCapabilities
import com.myphone.dialer.domain.telecom.CallQueueItem
import com.myphone.dialer.domain.telecom.CallQueueState
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.components.CallQueueBanner
import com.myphone.dialer.ui.components.CallbackPresetCalculator
import com.myphone.dialer.ui.components.CallbackReminderDialog
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class CalendarReminderDestinationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: MyPhoneApplication
        get() = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() = runBlocking {
        app.container.settingsRepository.setDefaultReminderDestination(ReminderDestination.IN_APP)
    }

    @Test
    fun settingsAndVaultRoundTripPersistDefaultReminderDestination() = runBlocking {
        val settingsRepo = app.container.settingsRepository
        val vaultRepo = app.container.vaultBackupRepository

        settingsRepo.setDefaultReminderDestination(ReminderDestination.DEFAULT_CALENDAR)
        assertEquals(ReminderDestination.DEFAULT_CALENDAR, settingsRepo.readSnapshotBlocking().defaultReminderDestination)

        val exported = vaultRepo.exportVaultJson(selectedCategories = setOf(VaultBackupCategory.APP_SETTINGS))
        settingsRepo.setDefaultReminderDestination(ReminderDestination.IN_APP)
        assertEquals(ReminderDestination.IN_APP, settingsRepo.readSnapshotBlocking().defaultReminderDestination)

        val preview = vaultRepo.inspectVaultJson(exported, null, VaultDeviceCapabilities()).getOrThrow()
        vaultRepo.applyVaultPreview(
            preview = preview,
            selectedCategories = setOf(VaultBackupCategory.APP_SETTINGS),
            replaceExisting = false,
            deviceCapabilities = VaultDeviceCapabilities(),
        ).getOrThrow()

        assertEquals(ReminderDestination.DEFAULT_CALENDAR, settingsRepo.readSnapshotBlocking().defaultReminderDestination)
    }

    @Test
    fun calendarInsertIntentTargetsSystemDefaultCalendarWithoutHardcodedPackage() {
        val targetMillis = 1_735_000_000_000L
        val intent = CallbackPresetCalculator.buildCalendarInsertIntent(
            phoneNumber = "+919876543210",
            displayName = "Priya",
            noteText = "Discuss contract",
            remindAtMillis = targetMillis,
        )
        assertEquals(Intent.ACTION_INSERT, intent.action)
        assertEquals(CalendarContract.Events.CONTENT_URI, intent.data)
        assertNull("Must not hardcode a package so system default Calendar handles it", intent.`package`)
        assertEquals("Call back Priya", intent.getStringExtra(CalendarContract.Events.TITLE))
        assertTrue(intent.getStringExtra(CalendarContract.Events.DESCRIPTION).orEmpty().contains("+919876543210"))
        assertTrue(intent.getStringExtra(CalendarContract.Events.DESCRIPTION).orEmpty().contains("Discuss contract"))
        assertEquals(targetMillis, intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0L))
        assertEquals(targetMillis + 15L * 60_000L, intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0L))
    }

    @Test
    fun callbackReminderDialogRespectsCalendarDestinationAndAvoidsDuplicateInAppSave() {
        var inAppSaved = false
        var calendarLaunchedWith: Triple<String, String, Long>? = null
        var talkingPointSaved: String? = null
        var dismissed = false

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                CallbackReminderDialog(
                    phoneNumber = "+919876543210",
                    displayName = "Priya",
                    initialNote = "Invoice review",
                    defaultDestination = ReminderDestination.DEFAULT_CALENDAR,
                    onDismiss = { dismissed = true },
                    onConfirm = { _, _ -> inAppSaved = true },
                    onAddTalkingPoint = { talkingPointSaved = it },
                    onLaunchCalendarReminder = { phone, _, note, atMillis ->
                        calendarLaunchedWith = Triple(phone, note, atMillis)
                        true
                    },
                )
            }
        }

        composeRule.onNodeWithTag("callback_calendar_destination_hint").assertIsDisplayed()
        composeRule.onNodeWithTag("callback_reminder_save_button").assertTextContains("Add to Calendar")
        composeRule.onNodeWithTag("callback_talking_point_input").performScrollTo().performTextInput("Ask for GST bill")
        composeRule.onNodeWithTag("callback_reminder_save_button").performClick()

        assertNotNull(calendarLaunchedWith)
        val launched = calendarLaunchedWith!!
        assertEquals("+919876543210", launched.first)
        assertEquals("Invoice review", launched.second)
        assertEquals("Ask for GST bill", talkingPointSaved)
        assertTrue("Dialog should dismiss after launching Calendar", dismissed)
        assertFalse("Must NOT create duplicate in-app reminder when Calendar succeeded", inAppSaved)
    }

    @Test
    fun callbackReminderDialogFallsBackToInAppWhenCalendarUnavailable() {
        var inAppSaved = false
        var dismissed = false

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                CallbackReminderDialog(
                    phoneNumber = "+919876543210",
                    displayName = "Priya",
                    defaultDestination = ReminderDestination.DEFAULT_CALENDAR,
                    onDismiss = { dismissed = true },
                    onConfirm = { _, _ -> inAppSaved = true },
                    onLaunchCalendarReminder = { _, _, _, _ -> false },
                )
            }
        }

        composeRule.onNodeWithTag("callback_reminder_save_button").performClick()
        assertTrue("Must fall back to in-app reminder if no Calendar app exists", inAppSaved)
        assertFalse(dismissed)
    }

    @Test
    fun callQueueBannerOffersCalendarAndInAppRespectingDefaultDestination() {
        var inAppCount = 0
        var calendarCount = 0
        val queueState = CallQueueState(
            title = "Missed Calls",
            items = listOf(CallQueueItem(phoneNumber = "+919876543210", displayName = "Priya")),
            currentIndex = 0,
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                CallQueueBanner(
                    state = queueState,
                    onCallNext = {},
                    onSkip = {},
                    onRemindOneHour = { inAppCount++ },
                    onEndQueue = {},
                    defaultReminderDestination = ReminderDestination.DEFAULT_CALENDAR,
                    onRemindOneHourCalendar = { calendarCount++ },
                )
            }
        }

        composeRule.onNodeWithTag("call_queue_remind_button").assertTextContains("Calendar 1h").performClick()
        assertEquals(1, calendarCount)
        assertEquals(0, inAppCount)

        composeRule.onNodeWithTag("call_queue_remind_in_app_button").assertTextContains("In-app 1h").performClick()
        assertEquals(1, inAppCount)
    }

    @Test
    fun inCallScreenDeclineCalendarSwitchAndNoteCalendarChipWorkEndToEnd() {
        var declinedInApp = false
        var declinedCalMins: Int? = null
        var declinedCalAt: Long? = null
        var noteCalAt: Long? = null

        val callStateHolder = androidx.compose.runtime.mutableStateOf(
            ManagedCallUi(
                id = "call-1",
                number = "+919876543210",
                displayName = "Priya",
                state = Call.STATE_RINGING,
                connectTimeMillis = 0L,
                isHoldable = false,
                isConference = false,
                verificationStatus = 0,
            ),
        )
        val suggestionTime = System.currentTimeMillis() + 45L * 60_000L

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(primaryCall = callStateHolder.value),
                    quickResponses = listOf("I'll call you right back."),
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
                    onDeclineAndRemind = { _, _, _ -> declinedInApp = true },
                    onDeclineAndAddCalendar = { mins, _, _ -> declinedCalMins = mins },
                    onDeclineAndAddCalendarAt = { atMillis, _, _ -> declinedCalAt = atMillis },
                    calendarCallbackSuggestions = listOf(
                        CalendarCallbackSuggestion(
                            id = "after_meeting",
                            label = "After standup (4:00 PM)",
                            remindAtMillis = suggestionTime,
                        ),
                    ),
                    onScheduleNoteReminder = { _, _ -> },
                    onAddNoteReminderToCalendar = { atMillis, _ -> noteCalAt = atMillis },
                    defaultReminderDestination = ReminderDestination.IN_APP,
                )
            }
        }

        // Open Decline Quick Replies, toggle Calendar ON, tap 15m
        composeRule.onNodeWithTag("incall_quick_reply_button").performClick()
        composeRule.onNodeWithTag("incall_decline_use_calendar_switch").performClick()
        composeRule.onNodeWithTag("incall_decline_remind_15m").performClick()
        assertEquals(15, declinedCalMins)
        assertFalse(declinedInApp)

        // Re-open Quick Replies, toggle Calendar ON, tap free-slot suggestion
        composeRule.onNodeWithTag("incall_quick_reply_button").performClick()
        composeRule.onNodeWithTag("incall_decline_use_calendar_switch").performClick()
        composeRule.onNodeWithTag("incall_decline_remind_cal_after_meeting").performClick()
        assertEquals(suggestionTime, declinedCalAt)

        // Transition to ACTIVE call, open In-Call Note dialog, enter time phrase, verify Calendar chip works
        callStateHolder.value = callStateHolder.value.copy(state = Call.STATE_ACTIVE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_action_note").performClick()
        composeRule.onNodeWithTag("incall_note_input").performTextInput("call back in 30 min")
        composeRule.onNodeWithTag("incall_note_action_remind").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_note_action_calendar").assertIsDisplayed().performClick()
        assertNotNull(noteCalAt)
    }

    @Test
    fun recentsActiveReminderHasAddToCalendarIconThatLaunchesDefaultCalendarIntent() {
        val futureTime = System.currentTimeMillis() + 30L * 60_000L
        val reminder = CallbackReminder(
            id = 77L,
            phoneKey = "+919876543210",
            phoneNumber = "+919876543210",
            displayName = "Priya",
            noteText = "Follow up quote",
            remindAtMillis = futureTime,
            createdAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis(),
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = emptyList(),
                    activeFilter = RecentsFilter.ALL,
                    onSelectFilter = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    activeReminders = listOf(reminder),
                )
            }
        }

        composeRule.onNodeWithTag("recents_reminder_calendar_77").assertIsDisplayed().performClick()
        val launched = shadowOf(app).nextStartedActivity
        assertNotNull("Expected default Calendar ACTION_INSERT intent", launched)
        assertEquals(Intent.ACTION_INSERT, launched.action)
        assertEquals(CalendarContract.Events.CONTENT_URI, launched.data)
        assertNull(launched.`package`)
        assertEquals("Call back Priya", launched.getStringExtra(CalendarContract.Events.TITLE))
    }

    @Test
    fun settingsScreenAllowsSwitchingDefaultReminderDestination() {
        var selectedDestination: ReminderDestination? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SettingsScreen(
                    settings = AppSettings(defaultReminderDestination = ReminderDestination.IN_APP),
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
                    onSetDefaultReminderDestination = { selectedDestination = it },
                )
            }
        }

        // Filter Settings to bring the Default reminder destination row into view cleanly
        composeRule.onNodeWithTag("settings_search_input").performTextInput("reminder destination")
        composeRule.onNodeWithTag("settings_reminder_destination_row").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_reminder_destination_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_reminder_dest_default_calendar").performClick()
        assertEquals(ReminderDestination.DEFAULT_CALENDAR, selectedDestination)
    }
}
