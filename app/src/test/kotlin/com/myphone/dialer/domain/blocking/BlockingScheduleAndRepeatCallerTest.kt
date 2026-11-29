package com.myphone.dialer.domain.blocking

import android.content.Context
import android.telecom.Connection
import android.telecom.TelecomManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallLogRepository
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.calllog.CallDirectionType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlockingScheduleAndRepeatCallerTest {

    private lateinit var context: Context
    private lateinit var dbHelper: AppDatabaseHelper
    private lateinit var dsFile: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var blockedRepo: BlockedNumbersRepository
    private lateinit var contactsRepo: ContactsRepository
    private lateinit var callLogRepo: CallLogRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbHelper = AppDatabaseHelper(context, dbName = "test_schedule_repeat_${System.nanoTime()}.db")
        dsFile = File(context.filesDir, "test_schedule_repeat_${System.nanoTime()}.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create { dsFile }
        settingsRepo = SettingsRepository(context, dataStore)
        blockedRepo = BlockedNumbersRepository(context, dbHelper, settingsRepo)
        contactsRepo = ContactsRepository(context, dbHelper)
        callLogRepo = CallLogRepository(context, dbHelper, contactsRepo, blockedRepo)
    }

    @After
    fun tearDown() {
        dbHelper.close()
        dsFile.delete()
    }

    private fun rule(pattern: String, id: Long = 1L): BlockRule {
        val valid = WildcardPhoneMatcher.validateAndNormalizePattern(pattern) as PatternValidationResult.Valid
        return BlockRule(
            id = id,
            rawPattern = pattern,
            normalizedPattern = valid.normalizedPattern,
            kind = valid.kind,
        )
    }

    @Test
    fun `default settings disable repeat-caller breakthrough and default schedule to STRICTLY_ALL`() {
        val appDefaults = AppSettings()
        val blockingDefaults = BlockingSettings()

        assertFalse(appDefaults.allowRepeatCallerBreakthrough)
        assertEquals(BlockingScheduleMode.STRICTLY_ALL, appDefaults.blockingScheduleMode)
        assertEquals("Strictly All", appDefaults.blockingScheduleMode.displayName)

        assertFalse(blockingDefaults.allowRepeatCallerBreakthrough)
        assertEquals(BlockingScheduleMode.STRICTLY_ALL, blockingDefaults.blockingScheduleMode)
    }

    @Test
    fun `repeat-caller breakthrough OFF blocks repeat calls while ON allows wildcard, unknown, and spam within 3 min`() {
        val wildcardRule = listOf(rule("+1800*", id = 1L))
        val exactAndWildcard = listOf(rule("+1800*", id = 1L), rule("+18005551234", id = 2L))

        // OFF (default) -> recent repeat caller is still blocked
        val blockedWhenOff = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+18005551234", isRepeatCallerRecent = true),
            rules = wildcardRule,
            settings = BlockingSettings(allowRepeatCallerBreakthrough = false),
            currentMinuteOfDay = 12 * 60,
        )
        assertTrue(blockedWhenOff is BlockDecision.Blocked)

        // ON + not recent -> still blocked
        val blockedWhenNotRecent = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+18005551234", isRepeatCallerRecent = false),
            rules = wildcardRule,
            settings = BlockingSettings(allowRepeatCallerBreakthrough = true),
            currentMinuteOfDay = 12 * 60,
        )
        assertTrue(blockedWhenNotRecent is BlockDecision.Blocked)

        // ON + recent -> bypasses wildcard, unknown/private, and suspected spam
        val allowedWildcard = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+18005551234", isRepeatCallerRecent = true),
            rules = wildcardRule,
            settings = BlockingSettings(allowRepeatCallerBreakthrough = true),
            currentMinuteOfDay = 12 * 60,
        )
        assertEquals(BlockDecision.Allowed, allowedWildcard)

        val allowedUnknown = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "",
                presentation = TelecomManager.PRESENTATION_RESTRICTED,
                isRepeatCallerRecent = true,
            ),
            rules = emptyList(),
            settings = BlockingSettings(blockUnknownPrivate = true, allowRepeatCallerBreakthrough = true),
            currentMinuteOfDay = 12 * 60,
        )
        assertEquals(BlockDecision.Allowed, allowedUnknown)

        val allowedSpam = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "+14155550100",
                verificationStatus = Connection.VERIFICATION_STATUS_FAILED,
                isRepeatCallerRecent = true,
            ),
            rules = emptyList(),
            settings = BlockingSettings(filterSuspectedSpam = true, allowRepeatCallerBreakthrough = true),
            currentMinuteOfDay = 12 * 60,
        )
        assertEquals(BlockDecision.Allowed, allowedSpam)

        // Exact number block STILL blocks even when repeat-caller breakthrough is ON
        val blockedByExact = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+18005551234", isRepeatCallerRecent = true),
            rules = exactAndWildcard,
            settings = BlockingSettings(allowRepeatCallerBreakthrough = true),
            currentMinuteOfDay = 12 * 60,
        )
        assertTrue(blockedByExact is BlockDecision.Blocked)
        assertEquals(BlockReason.EXACT_RULE, (blockedByExact as BlockDecision.Blocked).reason)

        // Emergency numbers and outgoing calls remain always allowed
        val emergencyDecision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "112", isRepeatCallerRecent = false),
            rules = listOf(rule("*")),
            settings = BlockingSettings(blockUnknownPrivate = true, allowRepeatCallerBreakthrough = false),
            currentMinuteOfDay = 12 * 60,
        )
        assertEquals(BlockDecision.Allowed, emergencyDecision)

        val outgoingDecision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+18005551234", isIncoming = false),
            rules = exactAndWildcard,
            settings = BlockingSettings(allowRepeatCallerBreakthrough = false),
            currentMinuteOfDay = 12 * 60,
        )
        assertEquals(BlockDecision.Allowed, outgoingDecision)
    }

    @Test
    fun `blocking schedule modes STRICTLY_ALL, NIGHT_HOURS, WORK_HOURS, and CUSTOM evaluate deterministically`() {
        val rules = listOf(rule("+91140*"))

        // STRICTLY_ALL enforces 24/7
        val strictlyAll = BlockingSettings(blockingScheduleMode = BlockingScheduleMode.STRICTLY_ALL)
        for (minute in listOf(0, 540, 720, 1380)) {
            assertTrue(
                "STRICTLY_ALL must block at minute $minute",
                CallBlockingEvaluator.evaluate(
                    context = IncomingCallContext(rawHandle = "+911409123456", defaultCountryIso = "IN"),
                    rules = rules,
                    settings = strictlyAll,
                    currentMinuteOfDay = minute,
                ) is BlockDecision.Blocked,
            )
        }

        // NIGHT_HOURS (22:00 - 07:00 midnight wrap)
        val night = BlockingSettings(blockingScheduleMode = BlockingScheduleMode.NIGHT_HOURS)
        for (inside in listOf(22 * 60, 23 * 60 + 59, 0, 6 * 60 + 59)) {
            assertTrue(
                "NIGHT_HOURS must block at $inside",
                CallBlockingEvaluator.evaluate(
                    context = IncomingCallContext(rawHandle = "+911409123456", defaultCountryIso = "IN"),
                    rules = rules,
                    settings = night,
                    currentMinuteOfDay = inside,
                ) is BlockDecision.Blocked,
            )
        }
        for (outside in listOf(7 * 60, 12 * 60, 21 * 60 + 59)) {
            assertEquals(
                "NIGHT_HOURS must allow at $outside",
                BlockDecision.Allowed,
                CallBlockingEvaluator.evaluate(
                    context = IncomingCallContext(rawHandle = "+911409123456", defaultCountryIso = "IN"),
                    rules = rules,
                    settings = night,
                    currentMinuteOfDay = outside,
                ),
            )
        }

        // WORK_HOURS (09:00 - 18:00)
        val work = BlockingSettings(blockingScheduleMode = BlockingScheduleMode.WORK_HOURS)
        assertTrue(
            CallBlockingEvaluator.evaluate(
                IncomingCallContext("+911409123456", defaultCountryIso = "IN"),
                rules,
                work,
                currentMinuteOfDay = 9 * 60,
            ) is BlockDecision.Blocked
        )
        assertTrue(
            CallBlockingEvaluator.evaluate(
                IncomingCallContext("+911409123456", defaultCountryIso = "IN"),
                rules,
                work,
                currentMinuteOfDay = 17 * 60 + 59,
            ) is BlockDecision.Blocked
        )
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext("+911409123456", defaultCountryIso = "IN"),
                rules,
                work,
                currentMinuteOfDay = 8 * 60 + 59,
            ),
        )
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext("+911409123456", defaultCountryIso = "IN"),
                rules,
                work,
                currentMinuteOfDay = 18 * 60,
            ),
        )

        // CUSTOM same-day window (10:00 - 12:00)
        val customSameDay = BlockingSettings(
            blockingScheduleMode = BlockingScheduleMode.CUSTOM,
            customScheduleStartMinute = 10 * 60,
            customScheduleEndMinute = 12 * 60,
        )
        assertTrue(
            CallBlockingEvaluator.evaluate(
                IncomingCallContext("+911409123456", defaultCountryIso = "IN"),
                rules,
                customSameDay,
                currentMinuteOfDay = 10 * 60 + 30,
            ) is BlockDecision.Blocked
        )
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext("+911409123456", defaultCountryIso = "IN"),
                rules,
                customSameDay,
                currentMinuteOfDay = 12 * 60,
            ),
        )

        // CUSTOM wrap-around window (23:00 - 05:00) and start==end (24/7)
        val customWrap = BlockingSettings(
            blockingScheduleMode = BlockingScheduleMode.CUSTOM,
            customScheduleStartMinute = 23 * 60,
            customScheduleEndMinute = 5 * 60,
        )
        assertTrue(CallBlockingEvaluator.isWithinBlockingSchedule(customWrap, 2 * 60))
        assertFalse(CallBlockingEvaluator.isWithinBlockingSchedule(customWrap, 15 * 60))

        val fullDayCustom = BlockingSettings(
            blockingScheduleMode = BlockingScheduleMode.CUSTOM,
            customScheduleStartMinute = 8 * 60,
            customScheduleEndMinute = 8 * 60,
        )
        assertTrue(CallBlockingEvaluator.isWithinBlockingSchedule(fullDayCustom, 14 * 60))
    }

    @Test
    fun `BlockedNumbersRepository persists repeat-caller and schedule modes and enforces 3-minute window`() = runTest {
        settingsRepo.setDefaultCountryIsoOverride("IN")
        val ruleResult = blockedRepo.addRule("+91140*", "Telemarketer") as AddRuleResult.Success

        val t0 = 1_700_000_000_000L
        val firstDecision = blockedRepo.evaluateIncomingNumber(
            rawNumber = "+911409123456",
            defaultCountryIso = "IN",
            currentMinuteOfDay = 13 * 60,
            nowMillis = t0,
        )
        assertTrue(firstDecision is BlockDecision.Blocked)
        blockedRepo.recordBlockedCall("+911409123456", firstDecision as BlockDecision.Blocked, timestampMillis = t0)

        // Repeat call 60s later is STILL blocked while toggle is false (default)
        assertTrue(
            blockedRepo.evaluateIncomingNumber(
                rawNumber = "01409123456",
                defaultCountryIso = "IN",
                currentMinuteOfDay = 13 * 60,
                nowMillis = t0 + 60_000L,
            ) is BlockDecision.Blocked
        )

        // Enable Repeat-Caller Breakthrough -> 2nd call within 3 minutes (180_000 ms) is allowed
        settingsRepo.setAllowRepeatCallerBreakthrough(true)
        assertTrue(settingsRepo.readSnapshotBlocking().allowRepeatCallerBreakthrough)
        assertTrue(
            blockedRepo.isRecentRepeatCaller(
                rawNumber = "01409123456",
                nowMillis = t0 + 120_000L,
                defaultCountryIso = "IN",
            )
        )
        assertEquals(
            BlockDecision.Allowed,
            blockedRepo.evaluateIncomingNumber(
                rawNumber = "01409123456",
                defaultCountryIso = "IN",
                currentMinuteOfDay = 13 * 60,
                nowMillis = t0 + 120_000L,
            ),
        )

        // After > 3 minutes (181s), repeat call is blocked again
        assertFalse(
            blockedRepo.isRecentRepeatCaller(
                rawNumber = "+911409123456",
                nowMillis = t0 + 181_000L,
                defaultCountryIso = "IN",
            )
        )
        assertTrue(
            blockedRepo.evaluateIncomingNumber(
                rawNumber = "+911409123456",
                defaultCountryIso = "IN",
                currentMinuteOfDay = 13 * 60,
                nowMillis = t0 + 181_000L,
            ) is BlockDecision.Blocked
        )

        // EXACT_RULE entries in blocked_call_logs must NOT trigger repeat-caller breakthrough
        blockedRepo.clearBlockedLogs()
        val exactRule = (blockedRepo.addRule("+919999900000", "Exact") as AddRuleResult.Success).rule
        blockedRepo.recordBlockedCall(
            rawNumber = "+919999900000",
            decision = BlockDecision.Blocked(BlockReason.EXACT_RULE, exactRule),
            timestampMillis = t0,
        )
        assertFalse(
            blockedRepo.isRecentRepeatCaller(
                rawNumber = "+919999900000",
                nowMillis = t0 + 30_000L,
                defaultCountryIso = "IN",
            )
        )

        // Missed local call within 3 minutes DOES trigger repeat-caller breakthrough for wildcard/unknown
        callLogRepo.recordLocalCall(
            number = "09876543210",
            type = CallDirectionType.MISSED,
            timestampMillis = t0,
        )
        assertTrue(
            blockedRepo.isRecentRepeatCaller(
                rawNumber = "+919876543210",
                nowMillis = t0 + 90_000L,
                defaultCountryIso = "IN",
            )
        )

        // Schedule mode persistence: NIGHT_HOURS allows daytime (13:00), blocks night (23:00), STRICTLY_ALL blocks both
        settingsRepo.setAllowRepeatCallerBreakthrough(false)
        settingsRepo.setBlockingScheduleMode(BlockingScheduleMode.NIGHT_HOURS)
        settingsRepo.setCustomScheduleWindow(23 * 60, 6 * 60)
        val snap = settingsRepo.readSnapshotBlocking()
        assertEquals(BlockingScheduleMode.NIGHT_HOURS, snap.blockingScheduleMode)
        assertEquals(23 * 60, snap.customScheduleStartMinute)
        assertEquals(6 * 60, snap.customScheduleEndMinute)

        assertEquals(
            BlockDecision.Allowed,
            blockedRepo.evaluateIncomingNumber(
                rawNumber = "+911409123456",
                defaultCountryIso = "IN",
                currentMinuteOfDay = 13 * 60,
                nowMillis = t0 + 500_000L,
            ),
        )
        assertTrue(
            blockedRepo.evaluateIncomingNumber(
                rawNumber = "+911409123456",
                defaultCountryIso = "IN",
                currentMinuteOfDay = 23 * 60,
                nowMillis = t0 + 500_000L,
            ) is BlockDecision.Blocked
        )

        settingsRepo.setBlockingScheduleMode(BlockingScheduleMode.STRICTLY_ALL)
        assertTrue(
            blockedRepo.evaluateIncomingNumber(
                rawNumber = "+911409123456",
                defaultCountryIso = "IN",
                currentMinuteOfDay = 13 * 60,
                nowMillis = t0 + 500_000L,
            ) is BlockDecision.Blocked
        )
        assertEquals("+91140*", ruleResult.rule.normalizedPattern)
    }
}
