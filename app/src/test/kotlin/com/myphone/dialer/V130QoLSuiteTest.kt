package com.myphone.dialer

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.AccidentalDialGuardMode
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallLogRepository
import com.myphone.dialer.data.CallNotesRepository
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.IvrShortcutsRepository
import com.myphone.dialer.data.PreferredSimRepository
import com.myphone.dialer.data.ReminderDestination
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.SpeedDialRepository
import com.myphone.dialer.data.StayInTouchRepository
import com.myphone.dialer.data.VaultBackupRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.telecom.CountryTimeZoneResolver
import com.myphone.dialer.domain.telecom.MissedCallTriageEvaluator
import com.myphone.dialer.domain.telecom.PolitePingHelper
import com.myphone.dialer.domain.telecom.PrivateDialSessionTracker
import com.myphone.dialer.domain.telecom.SmartCopyFormatter
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.components.CallbackPresetCalculator
import com.myphone.dialer.ui.components.CallbackReminderDialog
import com.myphone.dialer.ui.components.InternationalQuietHoursDialog
import com.myphone.dialer.ui.components.MissedCallTriageDialog
import com.myphone.dialer.ui.components.SmartCopyDialog
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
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
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp")
class V130QoLSuiteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        PrivateDialSessionTracker.clearAll()
    }

    private fun newDbHelper(name: String): AppDatabaseHelper {
        context.deleteDatabase(name)
        return AppDatabaseHelper(context, dbName = name)
    }

    // -------------------------------------------------------------------------
    // Feature #1 & #5: Accidental Dial Guard & Keep Screen Awake Settings + Vault Sync
    // -------------------------------------------------------------------------

    @Test
    fun feature1And5_settingsAndVaultRoundTripPreserveGuardPingAndKeepAwake() = runBlocking {
        val dbA = newDbHelper("test_v130_vault_a.db")
        val dbB = newDbHelper("test_v130_vault_b.db")
        val settings = SettingsRepository(context)

        settings.setAccidentalDialGuardMode(AccidentalDialGuardMode.CONFIRM_DIALOG)
        settings.setPolitePingMessage("Free for 2 mins?")
        settings.setKeepScreenAwakeOnKeypadOrHold(false)

        val snap = settings.readSnapshotBlocking()
        assertEquals(AccidentalDialGuardMode.CONFIRM_DIALOG, snap.accidentalDialGuardMode)
        assertEquals("Free for 2 mins?", snap.politePingMessage)
        assertFalse(snap.keepScreenAwakeOnKeypadOrHold)

        val vaultA = VaultBackupRepository(
            settingsRepository = settings,
            blockedNumbersRepository = BlockedNumbersRepository(context, dbA, settings),
            ivrShortcutsRepository = IvrShortcutsRepository(dbA),
            callNotesRepository = CallNotesRepository(dbA),
            speedDialRepository = SpeedDialRepository(dbA),
            preferredSimRepository = PreferredSimRepository(dbA),
            spamReputationRepository = SpamReputationRepository(dbA, settings),
            stayInTouchRepository = StayInTouchRepository(dbA),
            callbackRemindersRepository = CallbackRemindersRepository(dbA),
            contactsRepository = ContactsRepository(context, dbA),
            dbHelper = dbA,
        )
        val exported = vaultA.exportVaultJson()
        assertTrue(exported.contains("CONFIRM_DIALOG"))
        assertTrue(exported.contains("Free for 2 mins?"))

        // Flip settings before restoring from exported vault
        settings.setAccidentalDialGuardMode(AccidentalDialGuardMode.OFF)
        settings.setPolitePingMessage("Changed")
        settings.setKeepScreenAwakeOnKeypadOrHold(true)

        val vaultB = VaultBackupRepository(
            settingsRepository = settings,
            blockedNumbersRepository = BlockedNumbersRepository(context, dbB, settings),
            ivrShortcutsRepository = IvrShortcutsRepository(dbB),
            callNotesRepository = CallNotesRepository(dbB),
            speedDialRepository = SpeedDialRepository(dbB),
            preferredSimRepository = PreferredSimRepository(dbB),
            spamReputationRepository = SpamReputationRepository(dbB, settings),
            stayInTouchRepository = StayInTouchRepository(dbB),
            callbackRemindersRepository = CallbackRemindersRepository(dbB),
            contactsRepository = ContactsRepository(context, dbB),
            dbHelper = dbB,
        )
        vaultB.importVaultJson(exported).getOrThrow()
        val restored = settings.readSnapshotBlocking()
        assertEquals(AccidentalDialGuardMode.CONFIRM_DIALOG, restored.accidentalDialGuardMode)
        assertEquals("Free for 2 mins?", restored.politePingMessage)
        assertFalse(restored.keepScreenAwakeOnKeypadOrHold)

        // Restore defaults for test isolation
        settings.setAccidentalDialGuardMode(AccidentalDialGuardMode.UNDO_2S)
        settings.setPolitePingMessage(com.myphone.dialer.data.AppSettings.DEFAULT_POLITE_PING_MESSAGE)
        settings.setKeepScreenAwakeOnKeypadOrHold(true)
        dbA.close()
        dbB.close()
    }

    // -------------------------------------------------------------------------
    // Feature #2: "Just Came Out of a Meeting" Missed-Call Batch Triage
    // -------------------------------------------------------------------------

    @Test
    fun feature2_missedCallTriageEvaluatorGroupsUnreturnedAndExcludesReturnedAndOld() {
        val now = 1_750_000_000_000L
        val logs = listOf(
            // Alice missed twice recently -> should appear once with count 2
            CallLogEntry(1, "+919820011111", "Alice", CallDirectionType.MISSED, now - 10 * 60_000L, 0),
            CallLogEntry(2, "9820011111", "Alice", CallDirectionType.MISSED, now - 30 * 60_000L, 0),
            // Bob missed then was called back -> MUST be excluded
            CallLogEntry(3, "+919820022222", "Bob", CallDirectionType.MISSED, now - 40 * 60_000L, 0),
            CallLogEntry(4, "+919820022222", "Bob", CallDirectionType.OUTGOING, now - 20 * 60_000L, 45),
            // Carol missed once recently -> should appear
            CallLogEntry(5, "+919820033333", "Carol", CallDirectionType.MISSED, now - 15 * 60_000L, 0),
            // Dave missed 15 hours ago -> outside 12h window -> MUST be excluded
            CallLogEntry(6, "+919820044444", "Dave", CallDirectionType.MISSED, now - 15 * 3_600_000L, 0),
        )

        val items = MissedCallTriageEvaluator.evaluate(
            callLogs = logs,
            defaultCountryIso = "IN",
            nowMillis = now,
        )
        assertEquals(2, items.size)
        assertEquals("Alice", items[0].displayName)
        assertEquals(2, items[0].missedCount)
        assertEquals("Carol", items[1].displayName)
        assertEquals(1, items[1].missedCount)
    }

    @Test
    fun feature2_missedCallTriageDialogInvokesAllFourActions() {
        val now = System.currentTimeMillis()
        val items = MissedCallTriageEvaluator.evaluate(
            callLogs = listOf(
                CallLogEntry(1, "+919820011111", "Alice", CallDirectionType.MISSED, now - 60_000L, 0),
                CallLogEntry(2, "+919820022222", "Bob", CallDirectionType.MISSED, now - 120_000L, 0),
            ),
            defaultCountryIso = "IN",
            nowMillis = now,
        )
        var called = ""
        var pinged = ""
        var reminded = ""
        var handled = ""

        composeRule.setContent {
            MissedCallTriageDialog(
                items = items,
                onDismiss = {},
                onCallBack = { called = it.displayName },
                onPolitePing = { pinged = it.displayName },
                onRemindLater = { reminded = it.displayName },
                onMarkHandled = { handled = it.displayName },
            )
        }

        composeRule.onNodeWithTag("missed_call_triage_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("missed_triage_call_0").performClick()
        composeRule.onNodeWithTag("missed_triage_ping_0").performClick()
        composeRule.onNodeWithTag("missed_triage_remind_1").performClick()
        composeRule.onNodeWithTag("missed_triage_done_1").performClick()

        assertEquals("Alice", called)
        assertEquals("Alice", pinged)
        assertEquals("Bob", reminded)
        assertEquals("Bob", handled)
    }

    // -------------------------------------------------------------------------
    // Feature #3: 1-Tap "Free to Talk?" Polite Ping
    // -------------------------------------------------------------------------

    @Test
    fun feature3_politePingBuildsSmsFallbackIntentAndWorksInQuietHoursDialog() {
        val smsIntent = PolitePingHelper.buildSmsPingIntent("+91 98200 11111", "Free for a quick call?")
        assertEquals(Intent.ACTION_SENDTO, smsIntent.action)
        assertEquals("smsto:%2B91%2098200%2011111", smsIntent.dataString)
        assertEquals("Free for a quick call?", smsIntent.getStringExtra("sms_body"))

        val ukZone = ZoneId.of("Europe/London")
        val london230Am = ZonedDateTime.of(2026, 6, 15, 2, 30, 0, 0, ukZone).toInstant().toEpochMilli()
        val status = CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = "+44 20 7946 0958",
            defaultCountryIso = "IN",
            nowMillis = london230Am,
            userZoneId = ZoneId.of("Asia/Kolkata"),
        )!!
        var pinged = false
        composeRule.setContent {
            InternationalQuietHoursDialog(
                phoneNumber = "+44 20 7946 0958",
                displayName = "Alice UK",
                status = status,
                defaultReminderDestination = ReminderDestination.IN_APP,
                onDismiss = {},
                onCallAnyway = {},
                onScheduleNineAm = {},
                onPolitePing = { pinged = true },
            )
        }
        composeRule.onNodeWithTag("intl_quiet_polite_ping_button").assertIsDisplayed().performClick()
        assertTrue(pinged)
    }

    // -------------------------------------------------------------------------
    // Feature #4: In-Call "Privacy Drop" (1-Tap Mute + Speaker -> Earpiece)
    // -------------------------------------------------------------------------

    @Test
    fun feature4_inCallPrivacyDropMutesDropsToEarpieceAndRestoresSpeaker() {
        var isMuted by mutableStateOf(false)
        var route by mutableStateOf(AudioRouteOption.SPEAKER)

        composeRule.setContent {
            InCallScreen(
                state = InCallUiState(
                    primaryCall = ManagedCallUi(
                        id = "call_priv",
                        number = "+1 555 0100",
                        displayName = "Alex",
                        state = android.telecom.Call.STATE_ACTIVE,
                        connectTimeMillis = System.currentTimeMillis() - 15_000L,
                        isHoldable = true,
                        isConference = false,
                        verificationStatus = android.telecom.Connection.VERIFICATION_STATUS_NOT_VERIFIED,
                    ),
                    elapsedSeconds = 15L,
                    isMuted = isMuted,
                    audioRoute = route,
                ),
                quickResponses = emptyList(),
                onAnswer = {},
                onDecline = {},
                onHangUp = {},
                onToggleMute = { isMuted = !isMuted },
                onSelectAudioRoute = { route = it },
                onToggleHold = {},
                onSwapCalls = {},
                onMergeCalls = {},
                onAddCall = {},
                onPlayDtmf = {},
            )
        }

        // Visible on Speaker -> tap drops to Earpiece + Mutes
        composeRule.onNodeWithTag("incall_privacy_drop_button").assertIsDisplayed().performClick()
        assertTrue(isMuted)
        assertEquals(AudioRouteOption.EARPIECE, route)

        // Tap again -> restores Speaker + Unmutes
        composeRule.onNodeWithText("Restore Speaker").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_privacy_drop_button").performClick()
        assertFalse(isMuted)
        assertEquals(AudioRouteOption.SPEAKER, route)
    }

    // -------------------------------------------------------------------------
    // Feature #6: Smart Copy Micro-Menu (Name+Number / 10-Digit Clean / E.164)
    // -------------------------------------------------------------------------

    @Test
    fun feature6_smartCopyFormatterAndDialogEmitExactFormats() {
        val inOpts = SmartCopyFormatter.buildOptions("+91 98200 11223", "Rajesh", "IN")
        assertTrue(inOpts.nameAndNumber.startsWith("Rajesh:"))
        assertEquals("9820011223", inOpts.cleanDigitsForForms)
        assertEquals("+919820011223", inOpts.e164International)

        val usOpts = SmartCopyFormatter.buildOptions("+1 (415) 555-0199", "Sam", "US")
        assertEquals("4155550199", usOpts.cleanDigitsForForms)
        assertEquals("+14155550199", usOpts.e164International)

        var copiedValue = ""
        composeRule.setContent {
            SmartCopyDialog(
                rawNumber = "+91 98200 11223",
                displayName = "Rajesh",
                defaultCountryIso = "IN",
                onDismiss = {},
                onCopyOption = { _, value -> copiedValue = value },
            )
        }
        composeRule.onNodeWithTag("smart_copy_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("smart_copy_digits_clean").performClick()
        assertEquals("9820011223", copiedValue)
    }

    // -------------------------------------------------------------------------
    // Feature #7: "Dial Privately" (No Recents Trail)
    // -------------------------------------------------------------------------

    @Test
    fun feature7_privateDialTrackerPurgesLocalCallLogsAndTriggersFromDialpadLongPress() {
        val now = System.currentTimeMillis()
        PrivateDialSessionTracker.markNextCallPrivate("+91 98200 55555", "IN", now)
        assertTrue(PrivateDialSessionTracker.isMarkedPrivate("9820055555", "IN", now + 5_000L))
        assertNotNull(PrivateDialSessionTracker.consumeIfPrivate("9820055555", "IN", now + 5_000L))
        // Consumed once -> second consume returns null
        assertNull(PrivateDialSessionTracker.consumeIfPrivate("9820055555", "IN", now + 6_000L))

        // Verify CallLogRepository deletes recent private calls while keeping other callers intact
        val dbHelper = newDbHelper("test_private_dial_purge.db")
        val settings = SettingsRepository(context)
        val blocked = BlockedNumbersRepository(context, dbHelper, settings)
        val contacts = ContactsRepository(context, dbHelper)
        val callLogsRepo = CallLogRepository(context, dbHelper, contacts, blocked, settingsRepository = settings)

        callLogsRepo.recordCompletedCall("+919820055555", CallDirectionType.OUTGOING, 30, now)
        callLogsRepo.recordCompletedCall("+919820099999", CallDirectionType.OUTGOING, 45, now)
        assertEquals(2, callLogsRepo.callLogsFlow.value.size)

        val deleted = callLogsRepo.deleteRecentCallsForNumber("9820055555", sinceMillis = now - 1_000L, defaultCountryIso = "IN")
        assertEquals(1, deleted)
        assertEquals(listOf("+919820099999"), callLogsRepo.callLogsFlow.value.map { it.number })
        dbHelper.close()

        // Dialpad long-press Call button triggers onDialPrivately & long-press display triggers onSmartCopy
        var privateDialed = ""
        var smartCopied = ""
        composeRule.setContent {
            DialpadSheet(
                input = "9820055555",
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
                onDialPrivately = { privateDialed = it },
                onSmartCopy = { smartCopied = it },
            )
        }
        composeRule.onNodeWithTag("dialpad_call_button").performTouchInput { longClick() }
        assertEquals("9820055555", privateDialed)
        composeRule.onNodeWithTag("dialpad_number_display").performTouchInput { longClick() }
        assertEquals("9820055555", smartCopied)
    }

    // -------------------------------------------------------------------------
    // Feature #8: Smart Business-Hours Presets in Callback Reminders
    // -------------------------------------------------------------------------

    @Test
    fun feature8_businessHoursPresetsSkipWeekendsAndSelectInDialog() {
        val utc = ZoneId.of("UTC")
        // Friday 2026-06-12 at 18:30 -> Next Business Day MUST be Monday 2026-06-15 09:30
        val fridayEvening = LocalDateTime.of(2026, 6, 12, 18, 30).atZone(utc).toInstant().toEpochMilli()
        val nextBiz = CallbackPresetCalculator.computeNextBusinessDayNineThirtyMillis(fridayEvening, utc)
        val nextBizZoned = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nextBiz), utc)
        assertEquals(DayOfWeek.MONDAY, nextBizZoned.dayOfWeek)
        assertEquals(9, nextBizZoned.hour)
        assertEquals(30, nextBizZoned.minute)

        // Tomorrow 2:00 PM from Friday -> Saturday 14:00
        val tmrw2pm = CallbackPresetCalculator.computeTomorrowAtMillis(14, 0, fridayEvening, utc)
        val tmrw2pmZoned = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(tmrw2pm), utc)
        assertEquals(DayOfWeek.SATURDAY, tmrw2pmZoned.dayOfWeek)
        assertEquals(14, tmrw2pmZoned.hour)
        assertEquals(0, tmrw2pmZoned.minute)

        // Dialog chip selection works end-to-end
        var confirmedAt = 0L
        composeRule.setContent {
            CallbackReminderDialog(
                phoneNumber = "+919820011223",
                displayName = "HDFC Bank",
                nowProvider = { fridayEvening },
                onDismiss = {},
                onConfirm = { _, millis -> confirmedAt = millis },
            )
        }
        composeRule.onNodeWithTag("callback_preset_next_biz_day").performScrollTo().performClick()
        composeRule.onNodeWithTag("callback_reminder_save_button").performClick()
        assertTrue(confirmedAt > fridayEvening)
    }
}
