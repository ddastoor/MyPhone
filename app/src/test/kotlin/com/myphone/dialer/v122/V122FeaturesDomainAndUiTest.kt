package com.myphone.dialer.v122

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.CallbackReminderStatus
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.TalkingPointItem
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.contacts.ContactRelationshipTimelineBuilder
import com.myphone.dialer.domain.contacts.TimelineFilter
import com.myphone.dialer.domain.digest.DailyDigestEvaluator
import com.myphone.dialer.domain.digest.DailyDigestSummary
import com.myphone.dialer.domain.search.AppQuickActionId
import com.myphone.dialer.domain.search.UniversalSearchEngine
import com.myphone.dialer.system.SafeExitTileService
import com.myphone.dialer.telecom.DailyDigestReceiver
import com.myphone.dialer.telecom.DailyDigestScheduler
import com.myphone.dialer.telecom.SafeExitCallReceiver
import com.myphone.dialer.telecom.SafeExitCallScheduler
import com.myphone.dialer.ui.components.ContactRelationshipTimelineSection
import com.myphone.dialer.ui.components.DailyDigestPreviewDialog
import com.myphone.dialer.ui.components.SafeExitCallDialog
import com.myphone.dialer.ui.incall.FakeIncomingCallActivity
import com.myphone.dialer.ui.incall.FakeIncomingCallScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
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
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class V122FeaturesDomainAndUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dailyDigestEvaluator_excludesReturnedMissedCallsAndSpam_andSuppressesQuietDays() {
        val zone = ZoneId.of("Asia/Kolkata")
        val nowMs = LocalDateTime.of(2026, 12, 6, 19, 30).atZone(zone).toInstant().toEpochMilli()
        val morningMs = LocalDateTime.of(2026, 12, 6, 10, 0).atZone(zone).toInstant().toEpochMilli()
        val noonMs = LocalDateTime.of(2026, 12, 6, 12, 0).atZone(zone).toInstant().toEpochMilli()

        val logs = listOf(
            // Missed & later returned -> MUST be excluded
            CallLogEntry(1L, "+919820011111", "Returned Caller", CallDirectionType.MISSED, morningMs, 0L),
            CallLogEntry(2L, "+919820011111", "Returned Caller", CallDirectionType.OUTGOING, noonMs, 60L),
            // Missed & NOT returned -> MUST be included
            CallLogEntry(3L, "+919820022222", "Aarav Pending", CallDirectionType.MISSED, noonMs, 0L),
            // Spam missed -> MUST be excluded
            CallLogEntry(4L, "+911409998888", null, CallDirectionType.MISSED, noonMs, 0L, spamVerdict = SpamVerdict.SUSPECTED_SPAM),
        )
        val talkingPoints = listOf(
            TalkingPointItem(10L, "+919820022222", "Ask about GST receipt", checked = false, createdAtMillis = morningMs),
            TalkingPointItem(11L, "+919820022222", "Already discussed", checked = true, createdAtMillis = morningMs),
        )
        val reminders = listOf(
            CallbackReminder(
                id = 20L,
                phoneKey = "+919820033333",
                phoneNumber = "+919820033333",
                displayName = "Dr. Sen",
                noteText = "Lab report",
                remindAtMillis = noonMs,
                status = CallbackReminderStatus.PENDING,
                createdAtMillis = morningMs,
                updatedAtMillis = morningMs,
            ),
        )

        val summary = DailyDigestEvaluator.evaluate(
            callLogs = logs,
            talkingPoints = talkingPoints,
            reminders = reminders,
            nowMillis = nowMs,
            defaultCountryIso = "IN",
            zoneId = zone,
        )
        assertTrue(summary.hasPendingItems)
        assertEquals(1, summary.unreturnedMissedCalls.size)
        assertEquals("+919820022222", summary.unreturnedMissedCalls.first().number)
        assertEquals(1, summary.pendingTalkingPoints.size)
        assertEquals(1, summary.dueReminders.size)
        assertEquals(2, summary.buildCallQueueTargets("IN").size)

        val quiet = DailyDigestEvaluator.evaluate(
            callLogs = emptyList(),
            talkingPoints = emptyList(),
            reminders = emptyList(),
            nowMillis = nowMs,
            zoneId = zone,
        )
        assertFalse(quiet.hasPendingItems)
    }

    @Test
    fun dailyDigestScheduler_computesNextTriggerAndSkipsQuietNotification() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val zone = ZoneId.of("Asia/Kolkata")
        val afternoonMs = LocalDateTime.of(2026, 12, 6, 14, 0).atZone(zone).toInstant().toEpochMilli()
        val nightMs = LocalDateTime.of(2026, 12, 6, 21, 0).atZone(zone).toInstant().toEpochMilli()

        val sameDayTarget = DailyDigestScheduler.computeNextTriggerMillis(19, 30, afternoonMs, zone)
        val expectedSameDay = LocalDateTime.of(2026, 12, 6, 19, 30).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedSameDay, sameDayTarget)

        val nextDayTarget = DailyDigestScheduler.computeNextTriggerMillis(19, 30, nightMs, zone)
        val expectedNextDay = LocalDateTime.of(2026, 12, 7, 19, 30).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedNextDay, nextDayTarget)

        assertFalse(DailyDigestScheduler.showDigestNotificationIfNeeded(context, DailyDigestSummary()))
    }

    @Test
    fun contactRelationshipTimelineBuilder_mergesEventsChronologicallyAndComputesFollowUpDebt() {
        val contact = PhoneContact(
            id = 1L,
            displayName = "Plumber Rajesh",
            phones = listOf(ContactPhone("+919820055555", "Mobile")),
        )
        val t1 = 1_700_000_100_000L
        val t2 = 1_700_000_200_000L
        val t3 = 1_700_000_300_000L
        val t4 = 1_700_000_400_000L
        val t5 = 1_700_000_500_000L

        val timeline = ContactRelationshipTimelineBuilder.build(
            contact = contact,
            callLogs = listOf(
                CallLogEntry(1L, "+919820055555", "Plumber Rajesh", CallDirectionType.OUTGOING, t1, 90L),
                CallLogEntry(2L, "+919820055555", "Plumber Rajesh", CallDirectionType.MISSED, t5, 0L),
                CallLogEntry(3L, "+919999900000", "Unrelated", CallDirectionType.MISSED, t5, 0L),
            ),
            callNotes = listOf(
                CallNote(
                    id = 10L,
                    phoneNumber = "+919820055555",
                    noteText = "Quoted ₹800 for tap",
                    callTimestampMillis = t2,
                    updatedAtMillis = t2,
                ),
            ),
            voiceMemos = listOf(
                VoiceCallNote(
                    id = 20L,
                    normalizedNumber = "+919820055555",
                    filePath = "/tmp/m.m4a",
                    durationSeconds = 15,
                    createdAtMillis = t3,
                ),
            ),
            talkingPoints = listOf(
                TalkingPointItem(30L, "+919820055555", "Check warranty card", checked = false, createdAtMillis = t4),
            ),
            payments = listOf(
                PaymentLedgerEntry(
                    id = 40L,
                    phoneKey = "+919820055555",
                    rawNumber = "+919820055555",
                    displayName = "Plumber Rajesh",
                    amountText = "800",
                    amountValue = 800.0,
                    currencySymbol = "₹",
                    upiAppLabel = "Google Pay",
                    note = "Kitchen tap",
                    paidAtMillis = t4 + 5_000L,
                ),
            ),
            reminders = listOf(
                CallbackReminder(
                    id = 50L,
                    phoneKey = "+919820055555",
                    phoneNumber = "+919820055555",
                    displayName = "Plumber Rajesh",
                    noteText = "Confirm arrival",
                    remindAtMillis = t4,
                    status = CallbackReminderStatus.PENDING,
                    createdAtMillis = t3,
                    updatedAtMillis = t3,
                ),
            ),
            nowMillis = t5 + 60_000L,
            defaultCountryIso = "IN",
        )

        assertEquals(6, timeline.events.size)
        // Strict descending chronological order
        assertTrue(timeline.events.zipWithNext().all { (a, b) -> a.timestampMillis >= b.timestampMillis })
        assertEquals(2, timeline.filtered(TimelineFilter.CALLS).size)
        assertEquals(3, timeline.filtered(TimelineFilter.NOTES).size)
        assertEquals(1, timeline.filtered(TimelineFilter.PAYMENTS).size)

        assertTrue(timeline.debt.hasDebt)
        assertEquals(1, timeline.debt.unreturnedMissedCalls)
        assertEquals(1, timeline.debt.pendingTalkingPoints)
        assertEquals(1, timeline.debt.dueReminders)
    }

    @Test
    fun safeExitCallScheduler_schedulesPersistsAndCancelsCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = 1_800_000_000_000L

        val armed = SafeExitCallScheduler.schedule(
            context = context,
            callerName = "Mom",
            callerSubtitle = "Home",
            delaySeconds = 60,
            nowMillis = now,
        )
        assertNotNull(armed)
        assertEquals("Mom", armed!!.callerName)
        assertEquals(60, armed.remainingSeconds(now))

        val persisted = SafeExitCallScheduler.getScheduledState(context, now + 10_000L)
        assertNotNull(persisted)
        assertEquals(50, persisted!!.remainingSeconds(now + 10_000L))

        SafeExitCallScheduler.cancel(context)
        assertNull(SafeExitCallScheduler.getScheduledState(context, now + 10_000L))
    }

    @Test
    fun manifest_registersV122ComponentsSecurely_andNeverRequestsInternet() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val fakeActivityInfo = pm.getActivityInfo(ComponentName(context, FakeIncomingCallActivity::class.java), 0)
        assertFalse("FakeIncomingCallActivity must be non-exported", fakeActivityInfo.exported)

        val digestReceiverInfo = pm.getReceiverInfo(ComponentName(context, DailyDigestReceiver::class.java), 0)
        assertFalse("DailyDigestReceiver must be non-exported", digestReceiverInfo.exported)

        val safeExitReceiverInfo = pm.getReceiverInfo(ComponentName(context, SafeExitCallReceiver::class.java), 0)
        assertFalse("SafeExitCallReceiver must be non-exported", safeExitReceiverInfo.exported)

        val tileServiceInfo = pm.getServiceInfo(ComponentName(context, SafeExitTileService::class.java), 0)
        assertEquals(Manifest.permission.BIND_QUICK_SETTINGS_TILE, tileServiceInfo.permission)

        @Suppress("DEPRECATION")
        val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse(Manifest.permission.INTERNET in pkgInfo.requestedPermissions.orEmpty())
    }

    @Test
    fun unifiedActionSearch_matchesDailyDigestAndSafeExitKeywords() {
        assertTrue(UniversalSearchEngine.matchQuickActions("digest").any { it.id == AppQuickActionId.DAILY_DIGEST })
        assertTrue(UniversalSearchEngine.matchQuickActions("end of day").any { it.id == AppQuickActionId.DAILY_DIGEST })
        assertTrue(UniversalSearchEngine.matchQuickActions("safe exit").any { it.id == AppQuickActionId.SAFE_EXIT_CALL })
        assertTrue(UniversalSearchEngine.matchQuickActions("fake call").any { it.id == AppQuickActionId.SAFE_EXIT_CALL })
    }

    @Test
    fun dailyDigestPreviewDialog_rendersBreakdownAndStartsCallQueue() {
        var queueStarted = false
        val summary = DailyDigestEvaluator.evaluate(
            callLogs = listOf(
                CallLogEntry(1L, "+919820012345", "Meera", CallDirectionType.MISSED, System.currentTimeMillis() - 60_000L, 0L),
            ),
            talkingPoints = listOf(
                TalkingPointItem(1L, "+919820012345", "Confirm invoice", checked = false),
            ),
            reminders = emptyList(),
        )

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                DailyDigestPreviewDialog(
                    summary = summary,
                    digestEnabled = true,
                    digestHour = 19,
                    digestMinute = 30,
                    onStartCallQueue = { queueStarted = true },
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("daily_digest_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("daily_digest_start_queue_button").assertIsDisplayed().performClick()
        assertTrue(queueStarted)
    }

    @Test
    fun contactRelationshipTimelineSection_displaysDebtBadgeFiltersAndPlaysVoiceMemo() {
        var playedMemoId: Long? = null
        val contact = PhoneContact(1L, "Dr. Rao", listOf(ContactPhone("+919820077777", "Mobile")))
        val now = 1_700_000_500_000L
        val timeline = ContactRelationshipTimelineBuilder.build(
            contact = contact,
            callLogs = listOf(CallLogEntry(1L, "+919820077777", "Dr. Rao", CallDirectionType.MISSED, now, 0L)),
            callNotes = emptyList(),
            voiceMemos = listOf(
                VoiceCallNote(
                    id = 99L,
                    normalizedNumber = "+919820077777",
                    filePath = "/tmp/memo.m4a",
                    durationSeconds = 12,
                    createdAtMillis = now - 10_000L,
                ),
            ),
            talkingPoints = listOf(TalkingPointItem(1L, "+919820077777", "Ask dosage", checked = false, createdAtMillis = now - 20_000L)),
            payments = listOf(
                PaymentLedgerEntry(
                    id = 5L,
                    phoneKey = "+919820077777",
                    rawNumber = "+919820077777",
                    displayName = "Dr. Rao",
                    amountText = "1200",
                    amountValue = 1200.0,
                    currencySymbol = "₹",
                    upiAppLabel = "PhonePe",
                    note = "Consultation",
                    paidAtMillis = now - 30_000L,
                ),
            ),
            reminders = emptyList(),
            nowMillis = now + 10_000L,
        )

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ContactRelationshipTimelineSection(
                        timeline = timeline,
                        playingVoiceNoteId = null,
                        onTogglePlayVoiceNote = { playedMemoId = it.id },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contact_relationship_timeline_card").assertIsDisplayed()
        composeRule.onNodeWithTag("contact_followup_debt_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("timeline_filter_payments").performClick()
        composeRule.onNodeWithText("Paid ₹1200").assertIsDisplayed()
        composeRule.onNodeWithTag("timeline_filter_all").performClick()
        composeRule.onNodeWithTag("timeline_event_memo_99").performClick()
        assertEquals(99L, playedMemoId)
    }

    @Test
    fun safeExitCallDialog_selectsPresetAndSchedulesDelay() {
        var scheduled: Triple<String, String, Int>? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                SafeExitCallDialog(
                    defaultCallerName = "Office",
                    defaultDelaySeconds = 30,
                    activeSchedule = null,
                    onSchedule = { n, s, d -> scheduled = Triple(n, s, d) },
                    onRingNow = { _, _ -> },
                    onCancelScheduled = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("safe_exit_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("safe_exit_preset_mom").performClick()
        composeRule.onNodeWithTag("safe_exit_delay_60").performClick()
        composeRule.onNodeWithTag("safe_exit_schedule_button").performClick()
        assertEquals(Triple("Mom", "Mobile", 60), scheduled)
    }

    @Test
    fun fakeIncomingCallScreen_answersToActiveStateAndEndsCleanly() {
        var answered = false
        var dismissed = false
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                FakeIncomingCallScreen(
                    callerName = "Office",
                    callerSubtitle = "Mobile",
                    onAnswered = { answered = true },
                    onDismissed = { dismissed = true },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fake_incoming_call_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Incoming call").assertIsDisplayed()
        composeRule.onNodeWithText("Office").assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.onNodeWithTag("fake_call_answer_button").performClick()
            composeRule.mainClock.advanceTimeBy(1_100L)
            composeRule.waitForIdle()
            assertTrue(answered)
            composeRule.onNodeWithText("00:01").assertIsDisplayed()
            composeRule.onNodeWithTag("fake_call_end_button").assertIsDisplayed().performClick()
            composeRule.mainClock.advanceTimeBy(100L)
            assertTrue(dismissed)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }
}
