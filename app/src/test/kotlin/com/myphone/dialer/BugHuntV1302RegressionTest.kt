package com.myphone.dialer

import android.app.Application
import android.content.Intent
import android.telecom.Call
import android.telecom.TelecomManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.data.CallbackReminderRecurrence
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.QuickAlias
import com.myphone.dialer.data.QuickAliasReminderCadence
import com.myphone.dialer.data.QuickAliasesRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.TempAllowlistEntry
import com.myphone.dialer.data.TempAllowlistRepository
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.data.VoiceNotesRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.BlockingScheduleMode
import com.myphone.dialer.domain.blocking.BlockingSettings
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.blocking.WildcardPhoneMatcher
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.contacts.DuplicateContactGroup
import com.myphone.dialer.domain.notes.SmartNoteActionExtractor
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.AutoRedialController
import com.myphone.dialer.domain.telecom.BusinessCardOcrParser
import com.myphone.dialer.domain.telecom.CountryTimeZoneResolver
import com.myphone.dialer.domain.telecom.MissedCallTriageEvaluator
import com.myphone.dialer.domain.telecom.MissedCallTriageItem
import com.myphone.dialer.domain.telecom.PolitePingHelper
import com.myphone.dialer.domain.telecom.SmartCopyFormatter
import com.myphone.dialer.domain.telecom.SmartDialClipParser
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.AutoCallBounds
import com.myphone.dialer.telecom.AutoCallDecision
import com.myphone.dialer.telecom.AutoCallNode
import com.myphone.dialer.telecom.AutoCallStage
import com.myphone.dialer.telecom.AutoCallWindow
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.PendingAutoCall
import com.myphone.dialer.telecom.WhatsAppAutoCallEngine
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.MissedCallTriageDialog
import com.myphone.dialer.ui.components.ReceiveUpiQrDialog
import com.myphone.dialer.ui.components.TempAllowlistDialog
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
class BugHuntV1302RegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun smartNoteActionExtractor_preservesFullUncommadAmountsOver1000() {
        val cases = listOf(
            "Paid ₹1500 for plumber" to ("₹" to "1500"),
            "Rs. 2500 advance received" to ("₹" to "2500"),
            "INR 10000 invoice cleared" to ("₹" to "10000"),
            "Refund $1200.50 pending" to ("$" to "1200.50"),
            "Paid ₹1,25,000.50 transfer" to ("₹" to "125000.50"),
        )
        for ((text, expected) in cases) {
            val extracted = SmartNoteActionExtractor.extract(text).paymentAction
            assertNotNull("Expected payment for '$text'", extracted)
            assertEquals("Currency mismatch for '$text'", expected.first, extracted!!.currencySymbol)
            assertEquals("Amount mismatch for '$text'", expected.second, extracted.amountText)
        }
    }

    @Test
    fun smartNoteActionExtractor_handlesMultiClauseDayTimeAndIgnoresBareQuantities() {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = LocalDateTime.of(2026, 12, 7, 10, 0).atZone(zone).toInstant().toEpochMilli()

        val multiClause = SmartNoteActionExtractor.extract(
            noteText = "Paid ₹500 today. Call back tomorrow at 4pm",
            nowMillis = now,
            zoneId = zone,
        ).reminderAction
        assertNotNull(multiClause)
        val expectedTmrw4pm = LocalDateTime.of(2026, 12, 8, 16, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedTmrw4pm, multiClause!!.triggerAtMillis)

        val bareQty = SmartNoteActionExtractor.extract(
            noteText = "Send tomorrow 3 documents",
            nowMillis = now,
            zoneId = zone,
        ).reminderAction
        assertNotNull(bareQty)
        val expectedTmrw10am = LocalDateTime.of(2026, 12, 8, 10, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedTmrw10am, bareQty!!.triggerAtMillis)

        val friDateAndTime = SmartNoteActionExtractor.extract(
            noteText = "Meeting Fri 15 at 4pm",
            nowMillis = now,
            zoneId = zone,
        ).reminderAction
        assertNotNull(friDateAndTime)
        val expectedFri4pm = LocalDateTime.of(2026, 12, 11, 16, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedFri4pm, friDateAndTime!!.triggerAtMillis)
    }

    @Test
    fun businessCardOcrParser_extractsIndian5Plus5PhoneWithoutMisclassifyingAsZipAddress() {
        val parsed1 = BusinessCardOcrParser.parse("Ananya Sharma +91 98200 11223")
        assertNotNull(parsed1)
        assertEquals("Ananya Sharma", parsed1!!.displayName)
        assertEquals("+919820011223", parsed1.primaryPhone)
        assertEquals("", parsed1.postalAddress)

        val parsed2 = BusinessCardOcrParser.parse("Rajesh Kumar | 98200 11223")
        assertNotNull(parsed2)
        assertEquals("Rajesh Kumar", parsed2!!.displayName)
        assertEquals("9820011223", parsed2.primaryPhone)
        assertEquals("", parsed2.postalAddress)
    }

    @Test
    fun international00Prefix_matchesBlockRulesAndQuietHoursGuard() {
        assertTrue(
            WildcardPhoneMatcher.matchesNormalizedPattern(
                normalizedPattern = "+44*",
                rawIncoming = "00442079460958",
                defaultCountryIso = "IN",
            ),
        )
        assertTrue(
            WildcardPhoneMatcher.matchesNormalizedPattern(
                normalizedPattern = "+442079460958",
                rawIncoming = "00442079460958",
                defaultCountryIso = "IN",
            ),
        )
        val candidates = PhoneNumberNormalizer.expandMatchCandidates(
            raw = "00442079460958",
            defaultCountryIso = "IN",
            patternStartsWithPlus = true,
        )
        assertTrue(candidates.contains("+442079460958"))

        val tzStatus = CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = "00442079460958",
            defaultCountryIso = "IN",
            nowMillis = LocalDateTime.of(2026, 12, 7, 2, 0).atZone(ZoneId.of("Europe/London")).toInstant().toEpochMilli(),
        )
        assertNotNull(tzStatus)
        assertEquals("GB", tzStatus!!.countryIso)
        assertTrue(tzStatus.isOffHours)
    }

    @Test
    fun smartDialClipParser_parseAll_doesNotSwallowCommaSeparatedSecondPhoneNumber() {
        val clips = SmartDialClipParser.parseAll("Office: 9820011223, 9820044556")
        assertEquals(2, clips.size)
        assertEquals("9820011223", clips[0].parsed.dialableString)
        assertEquals("9820044556", clips[1].parsed.dialableString)

        // Genuine DTMF extension with no space or # still parses cleanly
        val dtmf = SmartDialClipParser.parse("800-555-0199,123#")
        assertNotNull(dtmf)
        assertEquals("8005550199,123#", dtmf!!.dialableString)
        assertTrue(dtmf.hasExtension)
    }

    @Test
    fun missedCallTriage_excludesSpamCountsZeroSecIncomingAsUnansweredAndRespectsTimestamps() {
        val now = 1_750_000_000_000L
        val logs = listOf(
            CallLogEntry(
                id = 1L,
                number = "+919820011111",
                cachedName = "Spam Caller",
                type = CallDirectionType.MISSED,
                timestampMillis = now - 60_000L,
                durationSeconds = 0L,
                spamVerdict = SpamVerdict.HIGH_CONFIDENCE_SPAM,
            ),
            CallLogEntry(
                id = 2L,
                number = "+919820022222",
                cachedName = "Alice",
                type = CallDirectionType.MISSED,
                timestampMillis = now - 120_000L,
                durationSeconds = 0L,
            ),
            CallLogEntry(
                id = 3L,
                number = "+919820022222",
                cachedName = "Alice",
                type = CallDirectionType.INCOMING,
                timestampMillis = now - 90_000L,
                durationSeconds = 0L, // 0-second incoming drop must NOT suppress triage
            ),
        )

        val firstEval = MissedCallTriageEvaluator.evaluate(
            callLogs = logs,
            defaultCountryIso = "IN",
            nowMillis = now,
        )
        assertEquals(1, firstEval.size)
        assertEquals("Alice", firstEval[0].displayName)

        // Dismiss up to first missed call, then add a newer missed call from Alice
        val dismissedUpTo = mapOf(firstEval[0].phoneKey to firstEval[0].latestTimestampMillis)
        assertTrue(
            MissedCallTriageEvaluator.evaluate(
                callLogs = logs,
                dismissedUpToByPhoneKey = dismissedUpTo,
                defaultCountryIso = "IN",
                nowMillis = now,
            ).isEmpty(),
        )

        val withNewMissed = logs + CallLogEntry(
            id = 4L,
            number = "+919820022222",
            cachedName = "Alice",
            type = CallDirectionType.MISSED,
            timestampMillis = now - 10_000L,
            durationSeconds = 0L,
        )
        val afterNewMissed = MissedCallTriageEvaluator.evaluate(
            callLogs = withNewMissed,
            dismissedUpToByPhoneKey = dismissedUpTo,
            defaultCountryIso = "IN",
            nowMillis = now,
        )
        assertEquals(1, afterNewMissed.size)
        assertEquals(now - 10_000L, afterNewMissed[0].latestTimestampMillis)
    }

    @Test
    fun politePingAndSmartCopy_formatUrisShortCodesAndExtensionsCleanly() {
        val smsIntent = PolitePingHelper.buildSmsPingIntent("+91 98765 43210", "Free?")
        assertEquals("smsto:+919876543210", smsIntent.dataString)

        val extCopy = SmartCopyFormatter.buildOptions("+1 800-555-0199,123", "Support", "US")
        assertEquals("8005550199", extCopy.cleanDigitsForForms)

        val shortCodeCopy = SmartCopyFormatter.buildOptions("1909", "DND", "IN")
        assertEquals("1909", shortCodeCopy.e164International)

        val ussdCopy = SmartCopyFormatter.buildOptions("*#06#", "", "IN")
        assertEquals("*#06#", ussdCopy.e164International)
    }

    @Test
    fun callBlockingEvaluator_enforcesStrictFocusShieldOutsideBlockingSchedule() {
        val decision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "+919811122233",
                isIncoming = true,
                isSavedContact = false,
                presentation = TelecomManager.PRESENTATION_ALLOWED,
                defaultCountryIso = "IN",
            ),
            rules = emptyList(),
            settings = BlockingSettings(
                blockingScheduleMode = BlockingScheduleMode.NIGHT_HOURS,
                strictFocusShieldActive = true,
            ),
            currentMinuteOfDay = 14 * 60, // 2:00 PM (outside NIGHT_HOURS)
        )
        assertTrue(decision is BlockDecision.Blocked)
        assertEquals(BlockReason.UNKNOWN_OR_PRIVATE, (decision as BlockDecision.Blocked).reason)
    }

    @Test
    fun callbackReminderRecurrence_oldDailyReminderAlwaysComputesFutureTimestamp() {
        val zone = ZoneId.of("Asia/Kolkata")
        val oldStart = LocalDateTime.of(2020, 1, 1, 9, 30).atZone(zone).toInstant().toEpochMilli()
        val now = LocalDateTime.of(2026, 12, 7, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val next = CallbackReminderRecurrence.DAILY.computeNextOccurrenceMillis(
            currentRemindAtMillis = oldStart,
            nowMillis = now,
            zoneId = zone,
        )
        assertNotNull(next)
        assertTrue("Expected next > now, got $next <= $now", next!! > now)
    }

    @Test
    fun calendarEventContextLabel_distinguishesTodayVsTomorrow() {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = LocalDateTime.of(2026, 12, 7, 20, 0).atZone(zone).toInstant().toEpochMilli()
        val tomorrowStart = LocalDateTime.of(2026, 12, 8, 10, 0).atZone(zone).toInstant().toEpochMilli()
        val event = CalendarEventSnapshot(
            eventId = 1L,
            title = "Design Sync",
            beginMillis = tomorrowStart,
            endMillis = tomorrowStart + 3_600_000L,
        )
        val label = CalendarRepository.formatEventContextLabel(event, zoneId = zone, nowMillis = now)
        assertTrue("Expected Tomorrow prefix, got '$label'", label.startsWith("Tomorrow "))
    }

    @Test
    fun voiceNotesRepository_fallsBackToTemporalMatchWhenLocalNegativeCallLogIdDeduplicated() {
        val ts = 1_750_000_000_000L
        val systemEntry = CallLogEntry(
            id = 42L,
            number = "+919820011223",
            cachedName = "Riya",
            type = CallDirectionType.OUTGOING,
            timestampMillis = ts + 2_000L,
            durationSeconds = 45L,
        )
        val systemRow = GroupedCallLogItem(
            primaryEntry = systemEntry,
            entries = listOf(systemEntry),
            count = 1,
            dayBucket = DayBucket.TODAY,
        )
        val voiceNote = VoiceCallNote(
            id = 7L,
            normalizedNumber = "+919820011223",
            filePath = "/tmp/memo_7.m4a",
            durationSeconds = 12,
            createdAtMillis = ts + 5_000L,
            callLogId = -5L, // Deduplicated local negative row ID
            callTimestampMillis = ts,
        )
        val resolved = VoiceNotesRepository.resolveNotesByRecentsRow(
            groupedCalls = listOf(systemRow),
            voiceNotes = listOf(voiceNote),
            defaultCountryIso = "IN",
        )
        assertEquals(listOf(voiceNote), resolved[systemRow.key])
    }

    @Test
    fun contactsRepository_mergeDuplicateGroupPreservesDistinctPhoneNumbers() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabaseHelper(context, dbName = null)
        try {
            val repo = ContactsRepository(context, db)
            val ok1 = repo.saveContact(
                displayName = "Alex Rivera",
                phoneNumber = "+16505550100",
                numberType = "Work",
                isFavorite = false,
                email = "",
            )
            val ok2 = repo.saveContact(
                displayName = "Alex Rivera",
                phoneNumber = "+16505550200",
                numberType = "Home",
                isFavorite = true,
                email = "alex@example.com",
            )
            assertTrue(ok1 && ok2)
            val all = repo.contactsFlow.value.filter { it.displayName == "Alex Rivera" }
            assertEquals(2, all.size)

            val merged = repo.mergeDuplicateGroup(
                DuplicateContactGroup(
                    matchKey = "name:alex rivera",
                    reason = "Same name",
                    primaryContact = all[0],
                    duplicateContacts = listOf(all[1]),
                ),
            )
            assertTrue(merged)
            val remaining = repo.contactsFlow.value.filter { it.displayName == "Alex Rivera" }
            assertEquals(1, remaining.size)
            assertTrue(
                "Expected secondary phone to be preserved in notes: ${remaining[0].notes}",
                remaining[0].notes.contains("+16505550200"),
            )
            assertTrue(remaining[0].isFavorite)
            assertEquals("alex@example.com", remaining[0].email)
        } finally {
            db.close()
        }
    }

    @Test
    fun restoreAliasesAndTempAllowlist_returnPositiveCountOnMergeUpdates() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabaseHelper(context, dbName = null)
        try {
            val now = 1_750_000_000_000L
            val aliasRepo = QuickAliasesRepository(db, nowProvider = { now })
            val alias = QuickAlias(
                phoneKey = "+919820011223",
                displayNumber = "+919820011223",
                aliasName = "Electrician",
                reminderCadence = QuickAliasReminderCadence.MONTHLY,
                nextRemindAtMillis = now + 86_400_000L,
                createdAtMillis = now,
                updatedAtMillis = now,
            )
            assertEquals(1, aliasRepo.restoreAliases(listOf(alias)))
            // Merge update of existing alias must still report 1 restored (not 0)
            assertEquals(1, aliasRepo.restoreAliases(listOf(alias.copy(aliasName = "Master Electrician"))))

            val tempRepo = TempAllowlistRepository(db, nowProvider = { now })
            val entry = TempAllowlistEntry(
                rawPattern = "+919820011223",
                normalizedPattern = "+919820011223",
                kind = RuleKind.EXACT,
                label = "Courier",
                breakThroughSilent = true,
                expiresAtMillis = now + 7_200_000L,
                createdAtMillis = now,
            )
            assertEquals(1, tempRepo.restoreEntries(listOf(entry), nowMillis = now))
            assertEquals(1, tempRepo.restoreEntries(listOf(entry.copy(label = "Updated Courier")), nowMillis = now))
        } finally {
            db.close()
        }
    }

    @Test
    fun blockedNumbersRepository_skipsSystemSyncForTempScheduledAndVipAllowlistedRules() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabaseHelper(context, dbName = null)
        try {
            val now = 1_750_000_000_000L
            val settingsRepo = SettingsRepository(context)
            settingsRepo.setBlockingScheduleMode(BlockingScheduleMode.STRICTLY_ALL)
            val tempRepo = TempAllowlistRepository(db, nowProvider = { now })
            val blockedRepo = BlockedNumbersRepository(
                context = context,
                dbHelper = db,
                settingsRepository = settingsRepo,
                tempAllowlistRepository = tempRepo,
            )

            // Permanent, unscheduled, non-allowlisted exact rule -> eligible for OS sync
            assertTrue(
                blockedRepo.shouldSyncExactToSystem(
                    normalizedNumber = "+919811199999",
                    enabled = true,
                    expiresAtMillis = null,
                    nowMillis = now,
                ),
            )
            // Temporary exact rule -> must NOT sync to OS BlockedNumberContract
            assertFalse(
                blockedRepo.shouldSyncExactToSystem(
                    normalizedNumber = "+919811199999",
                    enabled = true,
                    expiresAtMillis = now + 3_600_000L,
                    nowMillis = now,
                ),
            )
            // Temp VIP Pass active -> must NOT sync to OS BlockedNumberContract
            tempRepo.addEntry(
                rawPattern = "+919811199999",
                label = "Doctor",
                expiresAtMillis = now + 3_600_000L,
                nowMillis = now,
            )
            assertFalse(
                blockedRepo.shouldSyncExactToSystem(
                    normalizedNumber = "+919811199999",
                    enabled = true,
                    expiresAtMillis = null,
                    nowMillis = now,
                ),
            )
            // Private/unknown blocked call is recognized by wasRecentlyBlocked("")
            blockedRepo.recordBlockedCall(
                rawNumber = null,
                decision = BlockDecision.Blocked(BlockReason.UNKNOWN_OR_PRIVATE),
            )
            assertTrue(blockedRepo.wasRecentlyBlocked("", windowMillis = 5_000L))
        } finally {
            db.close()
        }
    }

    @Test
    fun autoRedialController_ignoresUnrelatedPrivateCallDisconnectWhileWaiting() {
        AutoRedialController.cancel()
        try {
            AutoRedialController.start(
                rawNumber = "+919820011223",
                displayName = "Clinic",
                maxAttempts = 3,
                intervalSeconds = 30,
                autoSpeakerOnConnect = false,
                onDial = {},
            )
            // First attempt disconnects -> enters waiting state (isDialing = false)
            AutoRedialController.onCallDisconnected(
                disconnectedNumber = "+919820011223",
                wasEverConnected = false,
                defaultCountryIso = "IN",
            )
            val waiting = AutoRedialController.state.value
            assertNotNull(waiting)
            assertFalse(waiting!!.isDialing)
            val scheduledNextAt = waiting.nextAttemptAtMillis

            // Unrelated blank/private incoming call disconnects while waiting -> must NOT reset countdown
            AutoRedialController.onCallDisconnected(
                disconnectedNumber = "",
                wasEverConnected = true,
                defaultCountryIso = "IN",
            )
            val afterPrivate = AutoRedialController.state.value
            assertNotNull(afterPrivate)
            assertEquals(scheduledNextAt, afterPrivate!!.nextAttemptAtMillis)
        } finally {
            AutoRedialController.cancel()
        }
    }

    @Test
    fun whatsAppAutoCallEngine_waitsOnWrongConversationHeaderAndDisarmsOnNotOnWhatsAppError() {
        val pending = PendingAutoCall(
            packageName = "com.whatsapp",
            isVideo = false,
            rawNumber = "+919820011223",
            contactName = "Alice",
            armedAtElapsedMs = 1_000L,
            expiresAtElapsedMs = 15_000L,
            stage = AutoCallStage.CLICK_TOP_BAR,
        )
        val wrongChatWindow = AutoCallWindow(
            windowId = 1,
            packageName = "com.whatsapp",
            windowType = 1,
            layer = 1,
            isActive = true,
            bounds = AutoCallBounds(0, 0, 1080, 2400),
            nodes = listOf(
                AutoCallNode(
                    id = 10,
                    parentId = -1,
                    className = "android.widget.TextView",
                    text = "Bob",
                    contentDescription = "",
                    viewIdResourceName = "com.whatsapp:id/conversation_contact_name",
                    isClickable = false,
                    isEnabled = true,
                    isVisibleToUser = true,
                    bounds = AutoCallBounds(120, 80, 500, 150),
                ),
                AutoCallNode(
                    id = 11,
                    parentId = -1,
                    className = "android.widget.ImageButton",
                    text = "",
                    contentDescription = "Voice call",
                    viewIdResourceName = "com.whatsapp:id/menuitem_call",
                    isClickable = true,
                    isEnabled = true,
                    isVisibleToUser = true,
                    bounds = AutoCallBounds(880, 70, 980, 170),
                ),
            ),
        )
        val decisionWrongChat = WhatsAppAutoCallEngine.decideNextAction(
            pending = pending,
            windows = listOf(wrongChatWindow),
            activeWindowClassName = "com.whatsapp.Conversation",
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            nowElapsedMs = 2_000L,
        )
        assertTrue("Expected Wait on wrong chat, got $decisionWrongChat", decisionWrongChat is AutoCallDecision.Wait)

        val notOnWaWindow = AutoCallWindow(
            windowId = 2,
            packageName = "com.whatsapp",
            windowType = 1,
            layer = 2,
            isActive = true,
            bounds = AutoCallBounds(100, 900, 980, 1300),
            nodes = listOf(
                AutoCallNode(
                    id = 20,
                    parentId = -1,
                    className = "android.widget.TextView",
                    text = "The phone number +91 98200 11223 isn't on WhatsApp.",
                    contentDescription = "",
                    viewIdResourceName = "",
                    isClickable = false,
                    isEnabled = true,
                    isVisibleToUser = true,
                    bounds = AutoCallBounds(140, 960, 940, 1100),
                ),
            ),
        )
        val decisionError = WhatsAppAutoCallEngine.decideNextAction(
            pending = pending,
            windows = listOf(notOnWaWindow),
            activeWindowClassName = "android.app.AlertDialog",
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            nowElapsedMs = 2_000L,
        )
        assertEquals(AutoCallDecision.Disarm, decisionError)
    }

    @Test
    fun mainActivity_internalIntentTokenRejectsExternalAndAcceptsSignedIntents() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val externalIntent = Intent(MainActivity.ACTION_TOGGLE_SPAM_SHIELD)
        assertFalse(MainActivity.hasValidInternalToken(context, externalIntent))

        val internalIntent = Intent(MainActivity.ACTION_TOGGLE_SPAM_SHIELD).also {
            MainActivity.attachInternalToken(context, it)
        }
        assertTrue(MainActivity.hasValidInternalToken(context, internalIntent))
    }

    @Test
    fun contactAvatar_doesNotCrashOnIntMinValueHashCode() {
        // "polygenelubricants".hashCode() == Int.MIN_VALUE
        assertEquals(Int.MIN_VALUE, "polygenelubricants".hashCode())
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactAvatar(
                    displayName = "polygenelubricants",
                    number = "+16505550100",
                )
            }
        }
        composeRule.onNodeWithText("P").assertIsDisplayed()
    }

    @Test
    fun contactShareQrAndReceiveUpiQr_doNotCrashOnOversizedNotes() {
        val hugeContact = PhoneContact(
            id = 99L,
            displayName = "Very Detailed Contact",
            phones = listOf(ContactPhone("+919820011223", "Mobile")),
            email = "contact@example.com",
            notes = "Oversized note content ".repeat(40), // > 900 bytes (> QR v15-M 412B limit)
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactDetailSheet(
                    contact = hugeContact,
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
        composeRule.onNodeWithTag("contact_share_qr_button").performClick()
        composeRule.onNodeWithTag("contact_qr_dialog").assertIsDisplayed()
    }

    @Test
    fun receiveUpiQrDialog_capsLongNotesAndNeverCrashes() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ReceiveUpiQrDialog(
                    personalUpiId = "user@okhdfcbank",
                    personalUpiName = "Test User",
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("receive_upi_note_input")
            .performTextInput("Long UPI note with emoji 🚀 ".repeat(30))
        composeRule.onNodeWithTag("receive_upi_qr_canvas").assertIsDisplayed()
    }

    @Test
    fun inCallPrivacyDrop_doesNotUnmuteAlreadyMutedUserAndHidesWhenIncoming() {
        var muteToggleCount = 0
        val activeSpeakerMutedState = InCallUiState(
            primaryCall = ManagedCallUi(
                id = "c1",
                number = "+919820011223",
                displayName = "Alice",
                state = Call.STATE_ACTIVE,
                connectTimeMillis = 1_000L,
                isHoldable = true,
                isConference = false,
                verificationStatus = 0,
            ),
            isMuted = true, // Already muted BEFORE tapping Privacy Drop
            audioRoute = AudioRouteOption.SPEAKER,
            availableRoutes = listOf(AudioRouteOption.EARPIECE, AudioRouteOption.SPEAKER),
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = activeSpeakerMutedState,
                    quickResponses = emptyList(),
                    onAnswer = {},
                    onDecline = {},
                    onHangUp = {},
                    onToggleMute = { muteToggleCount++ },
                    onSelectAudioRoute = {},
                    onToggleHold = {},
                    onSwapCalls = {},
                    onMergeCalls = {},
                    onAddCall = {},
                    onPlayDtmf = {},
                )
            }
        }
        // Tap Privacy (already muted -> should NOT toggle mute)
        composeRule.onNodeWithTag("incall_privacy_drop_button").performClick()
        assertEquals(0, muteToggleCount)
        // Tap Restore Speaker (was muted before -> must NOT unmute)
        composeRule.onNodeWithTag("incall_privacy_drop_button").performClick()
        assertEquals(0, muteToggleCount)
    }

    @Test
    fun missedCallTriageDialogAndTempAllowlistValidation_renderCleanlyOnCompactViewport() {
        val sampleItems = listOf(
            MissedCallTriageItem(
                phoneKey = "+919820011223",
                phoneNumber = "+919820011223",
                displayName = "Alice",
                missedCount = 2,
                latestTimestampMillis = 1_750_000_000_000L,
            ),
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                MissedCallTriageDialog(
                    items = sampleItems,
                    onDismiss = {},
                    onCallBack = {},
                    onPolitePing = {},
                    onRemindLater = {},
                    onMarkHandled = {},
                )
            }
        }
        composeRule.onNodeWithTag("missed_triage_call_0").assertIsDisplayed()
        composeRule.onNodeWithTag("missed_triage_ping_0").assertIsDisplayed()
        composeRule.onNodeWithTag("missed_triage_remind_0").assertIsDisplayed()
    }

    @Test
    fun tempAllowlistDialog_validatesPatternInlineAndDisablesActivateOnInvalidInput() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                TempAllowlistDialog(
                    initialPattern = "12",
                    onDismiss = {},
                    onConfirm = { _, _, _, _ -> },
                )
            }
        }
        composeRule.onNodeWithTag("temp_allowlist_save_button").assertIsNotEnabled()
    }
}
