package com.myphone.dialer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.provider.CalendarContract
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.AddTempAllowlistResult
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallNotesRepository
import com.myphone.dialer.data.CallbackReminderRecurrence
import com.myphone.dialer.data.CallbackReminderStatus
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.IvrShortcutsRepository
import com.myphone.dialer.data.PreferredSimRepository
import com.myphone.dialer.data.QuickAlias
import com.myphone.dialer.data.QuickAliasReminderCadence
import com.myphone.dialer.data.QuickAliasesRepository
import com.myphone.dialer.data.ReminderDestination
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.SpeedDialRepository
import com.myphone.dialer.data.StayInTouchRepository
import com.myphone.dialer.data.TempAllowlistDuration
import com.myphone.dialer.data.TempAllowlistRepository
import com.myphone.dialer.data.VaultBackupRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.BlockingSettings
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.notes.SmartNoteActionExtractor
import com.myphone.dialer.domain.telecom.CountryTimeZoneResolver
import com.myphone.dialer.domain.telecom.ParsedBusinessCard
import com.myphone.dialer.domain.telecom.SmartDialClipParser
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.components.CallbackPresetCalculator
import com.myphone.dialer.ui.components.CallbackReminderDialog
import com.myphone.dialer.ui.components.ClipboardMultiNumberPickerDialog
import com.myphone.dialer.ui.components.InternationalQuietHoursDialog
import com.myphone.dialer.ui.components.QuickAliasDialog
import com.myphone.dialer.ui.components.QuickAliasReviewDialog
import com.myphone.dialer.ui.components.SharedContactImportDialog
import com.myphone.dialer.ui.components.TempAllowlistDialog
import com.myphone.dialer.ui.incall.InCallScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V128ProductivitySuiteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun newDbHelper(name: String): AppDatabaseHelper {
        context.deleteDatabase(name)
        return AppDatabaseHelper(context, dbName = name)
    }

    // -------------------------------------------------------------------------
    // Feature #2: "Don't Wake Them Up!" International Quiet-Hours Guard
    // -------------------------------------------------------------------------

    @Test
    fun feature2_countryTimeZoneResolverComputesNextNineAmMillisAndOffHours() {
        val ukZone = ZoneId.of("Europe/London")
        val istZone = ZoneId.of("Asia/Kolkata")
        // 2:30 AM in London -> off-hours! Next 9:00 AM London is same day 9:00 AM London
        val london230Am = ZonedDateTime.of(2026, 6, 15, 2, 30, 0, 0, ukZone).toInstant().toEpochMilli()
        val status = CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = "+44 20 7946 0958",
            defaultCountryIso = "IN",
            nowMillis = london230Am,
            userZoneId = istZone,
        )
        assertNotNull(status)
        assertTrue(status!!.isForeignZone)
        assertTrue(status.isOffHours)
        val expectedNineAm = ZonedDateTime.of(2026, 6, 15, 9, 0, 0, 0, ukZone).toInstant().toEpochMilli()
        assertEquals(expectedNineAm, status.nextNineAmMillis)

        // 2:30 PM in London -> NOT off-hours
        val london230Pm = ZonedDateTime.of(2026, 6, 15, 14, 30, 0, 0, ukZone).toInstant().toEpochMilli()
        val daytime = CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = "+44 20 7946 0958",
            defaultCountryIso = "IN",
            nowMillis = london230Pm,
            userZoneId = istZone,
        )
        assertNotNull(daytime)
        assertFalse(daytime!!.isOffHours)
    }

    @Test
    fun feature2_internationalQuietHoursDialogActionsAndCalendarLabel() {
        val ukZone = ZoneId.of("Europe/London")
        val istZone = ZoneId.of("Asia/Kolkata")
        val london230Am = ZonedDateTime.of(2026, 6, 15, 2, 30, 0, 0, ukZone).toInstant().toEpochMilli()
        val status = CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = "+44 20 7946 0958",
            defaultCountryIso = "IN",
            nowMillis = london230Am,
            userZoneId = istZone,
        )!!

        var calledAnyway = false
        var scheduled = false
        composeRule.setContent {
            InternationalQuietHoursDialog(
                phoneNumber = "+44 20 7946 0958",
                displayName = "Alice UK",
                status = status,
                defaultReminderDestination = ReminderDestination.DEFAULT_CALENDAR,
                onDismiss = {},
                onCallAnyway = { calledAnyway = true },
                onScheduleNineAm = { scheduled = true },
            )
        }

        composeRule.onNodeWithTag("intl_quiet_hours_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Add to Calendar for 9:00 AM their time").assertIsDisplayed()
        composeRule.onNodeWithTag("intl_quiet_schedule_button").performClick()
        assertTrue(scheduled)
        composeRule.onNodeWithTag("intl_quiet_call_anyway_button").performClick()
        assertTrue(calledAnyway)
    }

    // -------------------------------------------------------------------------
    // Feature #3: Smart Clipboard Multi-Number Picker on Dialpad
    // -------------------------------------------------------------------------

    @Test
    fun feature3_smartDialClipParserParseAllExtractsLabeledMultiNumbers() {
        val clipboard = """
            Meeting notes 2026:
            Rajesh • 98200 11223
            Office: 022-2411 8899
            Support - +1 800 555 0199 ext 42
            Duplicate Rajesh: 98200-11223
        """.trimIndent()

        val parsed = SmartDialClipParser.parseAll(clipboard)
        assertEquals(3, parsed.size)
        assertEquals("Rajesh", parsed[0].label)
        assertEquals("9820011223", parsed[0].parsed.dialableString)
        assertEquals("Office", parsed[1].label)
        assertEquals("02224118899", parsed[1].parsed.dialableString)
        assertEquals("Support", parsed[2].label)
        assertEquals("+18005550199;42", parsed[2].parsed.dialableString)
        assertTrue(parsed[2].parsed.hasExtension)
    }

    @Test
    fun feature3_clipboardMultiNumberPickerDialogActions() {
        val candidates = SmartDialClipParser.parseAll("Rajesh: 98200 11223\nOffice: 022-2411 8899")
        assertEquals(2, candidates.size)

        var dialed = ""
        var remindedPair: Pair<String, String>? = null
        composeRule.setContent {
            ClipboardMultiNumberPickerDialog(
                candidates = candidates,
                onDismiss = {},
                onFillDialpad = {},
                onCall = { dialed = it },
                onCallLater = { num, label -> remindedPair = num to label },
            )
        }

        composeRule.onNodeWithTag("dialpad_multi_clip_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Rajesh").assertIsDisplayed()
        composeRule.onNodeWithText("Office").assertIsDisplayed()
        composeRule.onNodeWithTag("multi_clip_remind_0").performClick()
        assertEquals("9820011223" to "Rajesh", remindedPair)
        composeRule.onNodeWithTag("multi_clip_call_1").performClick()
        assertEquals("02224118899", dialed)
    }

    // -------------------------------------------------------------------------
    // Feature #4: 1-Tap Quick Alias + Weekly/Monthly Promotion Reminder
    // -------------------------------------------------------------------------

    @Test
    fun feature4_quickAliasesRepositoryLifecycleAndCadence() {
        val dbHelper = newDbHelper("test_quick_aliases.db")
        val baseNow = 1_700_000_000_000L
        val repo = QuickAliasesRepository(dbHelper, nowProvider = { baseNow })

        val saved = repo.upsertAlias(
            rawNumber = "+91 98200 77889",
            aliasName = "Plumber Ramesh",
            cadence = QuickAliasReminderCadence.WEEKLY,
            defaultCountryIso = "IN",
            nowMillis = baseNow,
        )
        assertNotNull(saved)
        assertEquals("Plumber Ramesh", saved!!.aliasName)
        assertEquals(QuickAliasReminderCadence.WEEKLY, saved.reminderCadence)
        assertEquals(baseNow + 7L * 24L * 3_600_000L, saved.nextRemindAtMillis)

        // Normalized lookup works regardless of spacing/country code
        val found = repo.lookupAliasForNumber("9820077889", defaultCountryIso = "IN")
        assertEquals("Plumber Ramesh", found?.aliasName)

        // Not due yet at +3 days, due at +8 days
        assertTrue(repo.getDueAliases(baseNow + 3L * 24L * 3_600_000L).isEmpty())
        val dueAt8d = repo.getDueAliases(baseNow + 8L * 24L * 3_600_000L)
        assertEquals(1, dueAt8d.size)

        // Snooze pushes reminder out another 7 days
        val snoozedAt = baseNow + 8L * 24L * 3_600_000L
        val snoozed = repo.snoozeAliasReminder(saved.phoneKey, nowMillis = snoozedAt)
        assertNotNull(snoozed)
        assertEquals(snoozedAt + 7L * 24L * 3_600_000L, snoozed!!.nextRemindAtMillis)
        assertTrue(repo.getDueAliases(snoozedAt + 1_000L).isEmpty())

        // Keep local clears reminder cadence while retaining alias
        val localOnly = repo.keepLocalWithoutReminder(saved.phoneKey, nowMillis = snoozedAt + 1_000L)
        assertEquals(QuickAliasReminderCadence.NONE, localOnly?.reminderCadence)
        assertNull(localOnly?.nextRemindAtMillis)
        assertNotNull(repo.lookupAliasForNumber("9820077889", defaultCountryIso = "IN"))
        dbHelper.close()
    }

    @Test
    fun feature4_quickAliasDialogAndReviewDialogInteractions() {
        var savedName = ""
        var savedCadence: QuickAliasReminderCadence? = null

        composeRule.setContent {
            QuickAliasDialog(
                phoneNumber = "+91 98200 77889",
                defaultCadence = QuickAliasReminderCadence.MONTHLY,
                onDismiss = {},
                onSave = { name, cadence ->
                    savedName = name
                    savedCadence = cadence
                },
            )
        }

        composeRule.onNodeWithTag("quick_alias_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_alias_name_input").performTextInput("AC Technician")
        composeRule.onNodeWithTag("quick_alias_cadence_weekly").performClick()
        composeRule.onNodeWithTag("quick_alias_save_button").performClick()

        assertEquals("AC Technician", savedName)
        assertEquals(QuickAliasReminderCadence.WEEKLY, savedCadence)
    }

    @Test
    fun feature4_quickAliasReviewDialogPromoteSnoozeKeepLocal() {
        val alias = QuickAlias(
            phoneKey = "9820077889",
            displayNumber = "+91 98200 77889",
            aliasName = "Plumber Ramesh",
            reminderCadence = QuickAliasReminderCadence.MONTHLY,
            nextRemindAtMillis = 1_000L,
            createdAtMillis = 500L,
            updatedAtMillis = 500L,
        )
        var promoted = false
        var snoozed = false
        var keptLocal = false

        composeRule.setContent {
            QuickAliasReviewDialog(
                aliases = listOf(alias),
                onDismiss = {},
                onPromoteToContact = { promoted = true },
                onSnooze = { snoozed = true },
                onKeepLocal = { keptLocal = true },
                onDelete = {},
            )
        }

        composeRule.onNodeWithTag("quick_alias_review_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_alias_promote_0").performClick()
        composeRule.onNodeWithTag("quick_alias_snooze_0").performClick()
        composeRule.onNodeWithTag("quick_alias_keep_local_0").performClick()
        assertTrue(promoted)
        assertTrue(snoozed)
        assertTrue(keptLocal)
    }

    // -------------------------------------------------------------------------
    // Feature #5: Targeted "Expecting a Call" Temporary Allowlist VIP Pass
    // -------------------------------------------------------------------------

    @Test
    fun feature5_tempAllowlistPrefixMatchingExpiryAndScreeningBreakthrough() {
        val dbHelper = newDbHelper("test_temp_allowlist.db")
        val now = 1_700_000_000_000L
        val repo = TempAllowlistRepository(dbHelper, nowProvider = { now })

        val addRes = repo.addEntry(
            rawPattern = "022-6123*",
            label = "Hospital Desk",
            breakThroughSilent = true,
            expiresAtMillis = now + 2L * 3_600_000L,
            nowMillis = now,
        )
        assertTrue(addRes is AddTempAllowlistResult.Success)

        // Matches wildcard prefix while active
        val activeMatch = repo.findActiveMatch("02261239999", defaultCountryIso = "IN", nowMillis = now + 60_000L)
        assertNotNull(activeMatch)
        assertTrue(activeMatch!!.breakThroughSilent)

        // Does NOT match unrelated number
        assertNull(repo.findActiveMatch("02299991111", defaultCountryIso = "IN", nowMillis = now + 60_000L))

        // Does NOT match after expiry
        assertNull(repo.findActiveMatch("02261239999", defaultCountryIso = "IN", nowMillis = now + 3L * 3_600_000L))

        // Evaluator allows allowlisted caller even against exact block + Focus Shield + Block Unknown
        val exactBlockRule = BlockRule(
            id = 1L,
            rawPattern = "02261239999",
            normalizedPattern = "02261239999",
            kind = RuleKind.EXACT,
        )
        val decisionAllowed = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "02261239999",
                isIncoming = true,
                isSavedContact = false,
                defaultCountryIso = "IN",
                isTempAllowlisted = true,
            ),
            rules = listOf(exactBlockRule),
            settings = BlockingSettings(
                blockUnknownPrivate = true,
                strictFocusShieldActive = true,
            ),
            nowMillis = now,
        )
        assertEquals(BlockDecision.Allowed, decisionAllowed)

        val decisionBlockedWithoutPass = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "02261239999",
                isIncoming = true,
                isSavedContact = false,
                defaultCountryIso = "IN",
                isTempAllowlisted = false,
            ),
            rules = listOf(exactBlockRule),
            settings = BlockingSettings(
                blockUnknownPrivate = true,
                strictFocusShieldActive = true,
            ),
            nowMillis = now,
        )
        assertTrue(decisionBlockedWithoutPass is BlockDecision.Blocked)
        dbHelper.close()
    }

    @Test
    fun feature5_tempAllowlistDialogEmitsPatternDurationAndSilentFlag() {
        var capturedPattern = ""
        var capturedDuration: TempAllowlistDuration? = null
        var capturedBreakthrough = false

        composeRule.setContent {
            TempAllowlistDialog(
                initialPattern = "022-6123*",
                onDismiss = {},
                onConfirm = { pat, _, dur, breakthrough ->
                    capturedPattern = pat
                    capturedDuration = dur
                    capturedBreakthrough = breakthrough
                },
            )
        }

        composeRule.onNodeWithTag("temp_allowlist_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("temp_allowlist_dur_rest_of_today").performScrollTo().performClick()
        composeRule.onNodeWithTag("temp_allowlist_save_button").performClick()

        assertEquals("022-6123*", capturedPattern)
        assertEquals(TempAllowlistDuration.REST_OF_TODAY, capturedDuration)
        assertTrue(capturedBreakthrough)
    }

    // -------------------------------------------------------------------------
    // Feature #6: Automatic Smart Extraction (Zero STT, No Timestamp Clutter)
    // -------------------------------------------------------------------------

    @Test
    fun feature6_smartNoteExtractorExtractsPhonesEmailsSupportIdsAndIgnoresUpiAsEmail() {
        val note = "Ticket #48219 PNR: ZX89K2 Ref INV-2049 SR 774120 email support@acme.co upi shop@okicici call +91 98200 11223 tomorrow 4pm Paid ₹500"
        val actions = SmartNoteActionExtractor.extract(note)

        assertNotNull(actions.reminderAction)
        assertNotNull(actions.paymentAction)
        assertEquals(listOf("+919820011223"), actions.phoneNumbers.map { it.dialableNumber })
        assertEquals(listOf("support@acme.co"), actions.emails.map { it.email })
        assertEquals(listOf("48219", "ZX89K2", "INV-2049", "774120"), actions.referenceCodes.map { it.code })

        val bookingNote = "Booking ABCDE Complaint #99812"
        val bookingActions = SmartNoteActionExtractor.extract(bookingNote)
        assertEquals(listOf("ABCDE", "99812"), bookingActions.referenceCodes.map { it.code })
    }

    @Test
    fun feature6_inCallNoteDialogShowsSmartHintAndAutomaticExtractionWithoutTimestampButton() {
        val activeState = InCallUiState(
            primaryCall = ManagedCallUi(
                id = "call_1",
                number = "+1 555 0100",
                displayName = "Support Desk",
                state = android.telecom.Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis() - 252_000L,
                isHoldable = true,
                isConference = false,
                verificationStatus = android.telecom.Connection.VERIFICATION_STATUS_NOT_VERIFIED,
            ),
            elapsedSeconds = 252L,
            audioRoute = AudioRouteOption.EARPIECE,
        )

        composeRule.setContent {
            InCallScreen(
                state = activeState,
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
                currentNote = "",
                onSaveNote = {},
            )
        }

        composeRule.onNodeWithTag("incall_action_note").performClick()
        composeRule.onNodeWithTag("incall_note_dialog").assertIsDisplayed()
        // Timestamp button must be removed
        composeRule.onNodeWithTag("incall_note_mark_timestamp_button").assertDoesNotExist()
        // Helpful discoverability hint displays when note has no smart tokens yet
        composeRule.onNodeWithTag("incall_note_smart_hint").assertIsDisplayed()

        // Typing naturally surfaces automatic 1-tap Copy chips and hides hint
        composeRule.onNodeWithTag("incall_note_input")
            .performTextInput("Ticket #48219 claims@hdfc.com +91 98200 11223")
        composeRule.onNodeWithTag("incall_note_smart_hint").assertDoesNotExist()
        composeRule.onNodeWithTag("incall_note_action_ref_0").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("incall_note_action_email_0").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_note_action_phone_0").assertIsDisplayed()

        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
        assertEquals("48219", cm?.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun feature6_postCallSmartNoteActionChipsRowCopiesExtractedRefEmailAndPhone() {
        val actions = SmartNoteActionExtractor.extract(
            "Complaint #99812 email claims@hdfc.com call +91 98200 11223",
        )
        composeRule.setContent {
            com.myphone.dialer.ui.components.SmartNoteActionChipsRow(
                actions = actions,
            )
        }

        composeRule.onNodeWithText("Copy Complaint 99812").assertIsDisplayed()
        composeRule.onNodeWithTag("smart_note_action_ref_0").performClick()
        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
        assertEquals("99812", cm?.primaryClip?.getItemAt(0)?.text?.toString())

        composeRule.onNodeWithTag("smart_note_action_email_0").performClick()
        assertEquals("claims@hdfc.com", cm?.primaryClip?.getItemAt(0)?.text?.toString())

        composeRule.onNodeWithTag("smart_note_action_phone_0").performClick()
        assertEquals("+919820011223", cm?.primaryClip?.getItemAt(0)?.text?.toString())
    }

    // -------------------------------------------------------------------------
    // Feature #7: Recurring Call Reminders (In-App Auto-Advance + Calendar RRULE)
    // -------------------------------------------------------------------------

    @Test
    fun feature7_recurringCallbackReminderAutoAdvancesAndSetsCalendarRrule() {
        val dbHelper = newDbHelper("test_recurring_reminders.db")
        val utc = ZoneId.of("UTC")
        val baseTime = LocalDateTime.of(2026, 1, 31, 10, 0).atZone(utc).toInstant().toEpochMilli()
        val repo = CallbackRemindersRepository(dbHelper, nowProvider = { baseTime })

        val weekly = repo.scheduleReminder(
            phoneNumber = "+1 555 0199",
            displayName = "Weekly Sync",
            noteText = "Check status",
            remindAtMillis = baseTime + 60_000L,
            nowMillis = baseTime,
            recurrence = CallbackReminderRecurrence.WEEKLY,
        )
        assertNotNull(weekly)
        assertEquals(CallbackReminderRecurrence.WEEKLY, weekly!!.recurrence)

        // Completing a weekly reminder advances it by 7 days and keeps it PENDING
        val advanced = repo.completeOrAdvanceReminder(
            reminderId = weekly.id,
            nowMillis = baseTime + 120_000L,
            zoneId = utc,
        )
        assertNotNull(advanced)
        assertEquals(CallbackReminderStatus.PENDING, advanced!!.status)
        assertEquals(weekly.remindAtMillis + 7L * 24L * 3_600_000L, advanced.remindAtMillis)

        // Monthly recurrence handles Jan 31 -> Feb 28 safely via ZonedDateTime.plusMonths(1)
        val nextMonthly = CallbackReminderRecurrence.MONTHLY.computeNextOccurrenceMillis(
            currentRemindAtMillis = baseTime,
            nowMillis = baseTime,
            zoneId = utc,
        )
        val expectedFeb28 = LocalDateTime.of(2026, 2, 28, 10, 0).atZone(utc).toInstant().toEpochMilli()
        assertEquals(expectedFeb28, nextMonthly)

        // Calendar intent attaches RRULE when recurring and omits it when NONE
        val weeklyIntent = CallbackPresetCalculator.buildCalendarInsertIntent(
            phoneNumber = "+1 555 0199",
            displayName = "Weekly Sync",
            noteText = "Check status",
            remindAtMillis = baseTime + 60_000L,
            recurrence = CallbackReminderRecurrence.BIWEEKLY,
        )
        assertEquals("FREQ=WEEKLY;INTERVAL=2", weeklyIntent.getStringExtra(CalendarContract.Events.RRULE))

        val oneShotIntent = CallbackPresetCalculator.buildCalendarInsertIntent(
            phoneNumber = "+1 555 0199",
            displayName = "Once",
            noteText = "",
            remindAtMillis = baseTime + 60_000L,
            recurrence = CallbackReminderRecurrence.NONE,
        )
        assertNull(oneShotIntent.getStringExtra(CalendarContract.Events.RRULE))
        dbHelper.close()
    }

    @Test
    fun feature7_callbackReminderDialogRepeatChipPassesRecurrence() {
        var capturedRecurrence: CallbackReminderRecurrence? = null
        composeRule.setContent {
            CallbackReminderDialog(
                phoneNumber = "+1 555 0199",
                displayName = "Mom",
                onDismiss = {},
                onConfirm = { _, _ -> },
                onConfirmWithRecurrence = { _, _, rec -> capturedRecurrence = rec },
            )
        }

        composeRule.onNodeWithTag("callback_repeat_weekly").performScrollTo().performClick()
        composeRule.onNodeWithTag("callback_reminder_save_button").performClick()
        assertEquals(CallbackReminderRecurrence.WEEKLY, capturedRecurrence)
    }

    // -------------------------------------------------------------------------
    // Feature #8: Share-to-"Call Later" From Any App (Without Saving Contact)
    // -------------------------------------------------------------------------

    @Test
    fun feature8_processTextCallLaterExtractsNumberLabelAndNote() {
        val result = ProcessTextCallLaterActivity.extractCallLaterTarget(
            "Dr. Rao • +91 98200 55443 regarding blood test report",
        )
        assertNotNull(result)
        val (number, label, note) = result!!
        assertEquals("+919820055443", number)
        assertEquals("Dr. Rao", label)
        assertTrue(note.contains("blood test report"))

        assertNull(ProcessTextCallLaterActivity.extractCallLaterTarget("Hello world no phone number here"))
    }

    @Test
    fun feature8_sharedContactImportDialogCallLaterSkipsSavingContact() {
        var savedContact = false
        var callLaterTriple: Triple<String, String, String>? = null

        composeRule.setContent {
            SharedContactImportDialog(
                initialCard = ParsedBusinessCard(
                    displayName = "Dr. Rao",
                    primaryPhone = "+91 98200 55443",
                    notes = "Lab results follow-up",
                ),
                onDismiss = {},
                onSave = { _, _, _, _, _, _ -> savedContact = true },
                onDial = {},
                onWhatsApp = {},
                onCallLater = { phone, name, notes -> callLaterTriple = Triple(phone, name, notes) },
            )
        }

        composeRule.onNodeWithTag("shared_import_call_later_button").performScrollTo().assertIsDisplayed().performClick()
        assertFalse(savedContact)
        assertEquals(Triple("+91 98200 55443", "Dr. Rao", "Lab results follow-up"), callLaterTriple)
    }

    // -------------------------------------------------------------------------
    // Cross-Cutting: SQLite v8 -> v9 Migration & Vault Backup Round-Trip
    // -------------------------------------------------------------------------

    @Test
    fun migration_v8ToV9PreservesExistingCallbackRemindersAndCreatesNewTables() {
        val dbName = "test_v8_to_v9_migration.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create a v8-like database with callback_reminders lacking recurrence column
        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL(
            """
            CREATE TABLE callback_reminders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                phone_key TEXT NOT NULL,
                display_number TEXT NOT NULL,
                display_name TEXT NOT NULL DEFAULT '',
                note_text TEXT NOT NULL DEFAULT '',
                remind_at_millis INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'PENDING',
                created_at_millis INTEGER NOT NULL,
                updated_at_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        rawDb.execSQL(
            """
            INSERT INTO callback_reminders
                (phone_key, display_number, display_name, note_text, remind_at_millis, status, created_at_millis, updated_at_millis)
            VALUES
                ('5550101', '555-0101', 'Legacy Bob', 'Old note', 2000000000000, 'PENDING', 1000, 1000)
            """.trimIndent(),
        )
        rawDb.version = 8
        rawDb.close()

        val upgradedHelper = AppDatabaseHelper(context, dbName = dbName)
        val remRepo = CallbackRemindersRepository(upgradedHelper)
        val reminders = remRepo.getAllRemindersSnapshot()
        assertEquals(1, reminders.size)
        assertEquals("Legacy Bob", reminders[0].displayName)
        assertEquals(CallbackReminderRecurrence.NONE, reminders[0].recurrence)

        val aliasRepo = QuickAliasesRepository(upgradedHelper)
        assertNotNull(aliasRepo.upsertAlias("555-0199", "Electrician", QuickAliasReminderCadence.WEEKLY))

        val allowRepo = TempAllowlistRepository(upgradedHelper)
        val allowRes = allowRepo.addEntry(
            rawPattern = "022-6123*",
            label = "Courier",
            expiresAtMillis = System.currentTimeMillis() + 3_600_000L,
        )
        assertTrue(allowRes is AddTempAllowlistResult.Success)
        upgradedHelper.close()
    }

    @Test
    fun vaultBackupRoundTripPreservesV128DataAndSettings() = runBlocking {
        val dbA = newDbHelper("test_vault_v128_a.db")
        val dbB = newDbHelper("test_vault_v128_b.db")
        val settingsA = SettingsRepository(context)
        val settingsB = SettingsRepository(context)
        val now = System.currentTimeMillis()

        settingsA.setInternationalQuietHoursGuardEnabled(false)
        settingsA.setDefaultQuickAliasCadence(QuickAliasReminderCadence.WEEKLY)

        val remindersA = CallbackRemindersRepository(dbA)
        remindersA.scheduleReminder(
            phoneNumber = "+1 555 0144",
            displayName = "Recurring Rent",
            noteText = "Call landlord",
            remindAtMillis = now + 3_600_000L,
            recurrence = CallbackReminderRecurrence.MONTHLY,
        )
        val aliasesA = QuickAliasesRepository(dbA)
        aliasesA.upsertAlias("+91 98200 44556", "Carpenter", QuickAliasReminderCadence.WEEKLY, "IN", now)
        val allowA = TempAllowlistRepository(dbA)
        allowA.addEntry("022-6123*", "Clinic", true, now + 7_200_000L, now)

        val vaultA = VaultBackupRepository(
            settingsRepository = settingsA,
            blockedNumbersRepository = BlockedNumbersRepository(context, dbA, settingsA),
            ivrShortcutsRepository = IvrShortcutsRepository(dbA),
            callNotesRepository = CallNotesRepository(dbA),
            speedDialRepository = SpeedDialRepository(dbA),
            preferredSimRepository = PreferredSimRepository(dbA),
            spamReputationRepository = SpamReputationRepository(dbA, settingsA),
            stayInTouchRepository = StayInTouchRepository(dbA),
            callbackRemindersRepository = remindersA,
            contactsRepository = ContactsRepository(context, dbA),
            dbHelper = dbA,
            quickAliasesRepository = aliasesA,
            tempAllowlistRepository = allowA,
        )
        val exported = vaultA.exportVaultJson(nowMillis = now)

        val remindersB = CallbackRemindersRepository(dbB)
        val aliasesB = QuickAliasesRepository(dbB)
        val allowB = TempAllowlistRepository(dbB)
        val vaultB = VaultBackupRepository(
            settingsRepository = settingsB,
            blockedNumbersRepository = BlockedNumbersRepository(context, dbB, settingsB),
            ivrShortcutsRepository = IvrShortcutsRepository(dbB),
            callNotesRepository = CallNotesRepository(dbB),
            speedDialRepository = SpeedDialRepository(dbB),
            preferredSimRepository = PreferredSimRepository(dbB),
            spamReputationRepository = SpamReputationRepository(dbB, settingsB),
            stayInTouchRepository = StayInTouchRepository(dbB),
            callbackRemindersRepository = remindersB,
            contactsRepository = ContactsRepository(context, dbB),
            dbHelper = dbB,
            quickAliasesRepository = aliasesB,
            tempAllowlistRepository = allowB,
        )

        val importRes = vaultB.importVaultJson(exported).getOrThrow()
        assertEquals(1, importRes.callbackRemindersRestored)
        assertEquals(1, importRes.quickAliasesRestored)
        assertEquals(1, importRes.tempAllowlistRestored)

        assertEquals(
            CallbackReminderRecurrence.MONTHLY,
            remindersB.getAllRemindersSnapshot().first().recurrence,
        )
        assertEquals("Carpenter", aliasesB.getAllAliasesSnapshot().first().aliasName)
        assertEquals(QuickAliasReminderCadence.WEEKLY, aliasesB.getAllAliasesSnapshot().first().reminderCadence)
        assertEquals("Clinic", allowB.getAllActiveSnapshot(now).first().label)

        // Reset shared DataStore prefs back to defaults so other tests remain isolated
        settingsA.setInternationalQuietHoursGuardEnabled(true)
        settingsA.setDefaultQuickAliasCadence(QuickAliasReminderCadence.MONTHLY)
        dbA.close()
        dbB.close()
    }
}
