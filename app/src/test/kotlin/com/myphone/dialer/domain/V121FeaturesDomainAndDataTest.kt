package com.myphone.dialer.domain

import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.CallNotesRepository
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.data.ContactCallPrefsRepository
import com.myphone.dialer.data.ContactTagsRepository
import com.myphone.dialer.data.ContactUpiRepository
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.FlashOnRingMode
import com.myphone.dialer.data.IvrShortcutsRepository
import com.myphone.dialer.data.PaymentLedgerRepository
import com.myphone.dialer.data.PreferredSimRepository
import com.myphone.dialer.data.QuickSnippetsRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.SpeedDialRepository
import com.myphone.dialer.data.StarredCallsRepository
import com.myphone.dialer.data.StayInTouchRepository
import com.myphone.dialer.data.TalkingPointsRepository
import com.myphone.dialer.data.VaultBackupRepository
import com.myphone.dialer.data.VibrationPatternType
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.calendar.CalendarFreeSlotResolver
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallInsightsCalculator
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CarrierQualityTier
import com.myphone.dialer.domain.notes.SmartNoteActionExtractor
import com.myphone.dialer.domain.telecom.CallAudioAutomationEvaluator
import com.myphone.dialer.domain.telecom.CallQueueItemStatus
import com.myphone.dialer.domain.telecom.CallQueueReducer
import com.myphone.dialer.domain.telecom.DialpadNumberInspector
import com.myphone.dialer.domain.telecom.NumberRiskLevel
import com.myphone.dialer.telecom.IncomingAlertController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V121FeaturesDomainAndDataTest {

    @Test
    fun quickSnippetsRepository_masksSensitiveValues_andVaultRespectsRedactionToggle() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabaseHelper(context, "v121_snippets_${System.nanoTime()}.db")
        val snippetsRepo = QuickSnippetsRepository(db)

        val gstin = snippetsRepo.addOrUpdateSnippet(label = "GSTIN", value = "27AABCU9603R1ZM", sensitive = true)
        val addr = snippetsRepo.addOrUpdateSnippet(label = "Office", value = "42 MG Road", sensitive = false)
        assertNotNull(gstin)
        assertEquals("••••R1ZM", gstin!!.maskedValue())
        assertEquals("42 MG Road", addr!!.maskedValue())

        val settingsRepo = SettingsRepository(context)
        runBlocking { settingsRepo.setRedactSensitiveSnippetsOnVaultExport(true) }
        val vault = VaultBackupRepository(
            settingsRepository = settingsRepo,
            blockedNumbersRepository = BlockedNumbersRepository(context, db, settingsRepo),
            ivrShortcutsRepository = IvrShortcutsRepository(db),
            callNotesRepository = CallNotesRepository(db),
            speedDialRepository = SpeedDialRepository(db),
            preferredSimRepository = PreferredSimRepository(db),
            spamReputationRepository = SpamReputationRepository(db, settingsRepo),
            stayInTouchRepository = StayInTouchRepository(db),
            callbackRemindersRepository = CallbackRemindersRepository(db),
            contactsRepository = ContactsRepository(context, db),
            contactUpiRepository = ContactUpiRepository(db),
            contactTagsRepository = ContactTagsRepository(db),
            starredCallsRepository = StarredCallsRepository(db),
            paymentLedgerRepository = PaymentLedgerRepository(db),
            quickSnippetsRepository = snippetsRepo,
            talkingPointsRepository = TalkingPointsRepository(db),
            contactCallPrefsRepository = ContactCallPrefsRepository(db),
        )
        val exported = vault.exportVaultJson()
        assertTrue(exported.contains("••••R1ZM"))
        assertFalse(exported.contains("27AABCU9603R1ZM"))
        assertTrue(exported.contains("42 MG Road"))
        db.close()
    }

    @Test
    fun talkingPointsRepository_archivesCheckedItemsAndKeepsUncheckedPending() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabaseHelper(context, "v121_tp_${System.nanoTime()}.db")
        val repo = TalkingPointsRepository(db)

        val p1 = repo.addItem("+919820011223", "Ask about GST invoice", "IN")!!
        val p2 = repo.addItem("+919820011223", "Confirm Friday delivery", "IN")!!
        repo.setChecked(p1.id, true)

        val archived = repo.archiveCheckedForNumber("+919820011223", "IN")
        assertEquals("Discussed: [done] Ask about GST invoice", archived)

        val remaining = repo.getForNumber("+919820011223", "IN")
        assertEquals(1, remaining.size)
        assertEquals(p2.text, remaining.first().text)
        assertFalse(remaining.first().checked)
        db.close()
    }

    @Test
    fun callAudioAutomationEvaluator_enforcesConferenceAutoMute_helplineAutoSpeaker_andSafetyGuards() {
        val settings = AppSettings(
            autoMuteConferenceBridges = true,
            autoSpeakerHelplines = true,
        )

        // Conference bridge with DTMF PIN triggers auto-mute
        val bridge = CallAudioAutomationEvaluator.evaluateOnConnect(
            rawNumber = "+16505550100,,123456#",
            settings = settings,
            contactStartMuted = false,
            isHeadsetOrBluetoothConnected = false,
        )
        assertTrue(bridge.shouldAutoMute)
        assertFalse(bridge.shouldAutoSpeaker)

        // Toll-free 1800 triggers auto-speaker when no headset, skipped when headset connected
        val helplineNoHeadset = CallAudioAutomationEvaluator.evaluateOnConnect(
            rawNumber = "18001234567",
            settings = settings,
            contactStartMuted = false,
            isHeadsetOrBluetoothConnected = false,
        )
        assertTrue(helplineNoHeadset.shouldAutoSpeaker)

        val helplineWithHeadset = CallAudioAutomationEvaluator.evaluateOnConnect(
            rawNumber = "18001234567",
            settings = settings,
            contactStartMuted = false,
            isHeadsetOrBluetoothConnected = true,
        )
        assertFalse(helplineWithHeadset.shouldAutoSpeaker)

        // Emergency numbers NEVER auto-muted or auto-rerouted
        val emergency = CallAudioAutomationEvaluator.evaluateOnConnect(
            rawNumber = "112",
            settings = settings,
            contactStartMuted = true,
            isHeadsetOrBluetoothConnected = false,
        )
        assertFalse(emergency.shouldAutoMute)
        assertFalse(emergency.shouldAutoSpeaker)
    }

    @Test
    fun contactCallPrefs_prioritizesDirectContactOverTag_andFlashModeEvaluatesCorrectly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabaseHelper(context, "v121_prefs_${System.nanoTime()}.db")
        val repo = ContactCallPrefsRepository(db)

        repo.setTagVibrationPattern("VIP", VibrationPatternType.LONG_URGENT)
        assertEquals(
            VibrationPatternType.LONG_URGENT,
            repo.resolveEffectiveVibrationPattern("+919811100001", listOf("VIP"), "IN"),
        )

        repo.setNumberPref(
            rawNumber = "+919811100001",
            startMuted = true,
            vibrationPattern = VibrationPatternType.HEARTBEAT,
            ringtoneUri = "content://media/internal/audio/media/42",
            defaultCountryIso = "IN",
        )
        assertEquals(
            VibrationPatternType.HEARTBEAT,
            repo.resolveEffectiveVibrationPattern("+919811100001", listOf("VIP"), "IN"),
        )
        assertTrue(repo.shouldStartMutedForNumber("+919811100001", "IN"))
        assertEquals("content://media/internal/audio/media/42", repo.resolveCustomRingtoneUri("+919811100001", "IN"))

        assertFalse(IncomingAlertController.shouldBlinkFlash(FlashOnRingMode.OFF, AudioManager.RINGER_MODE_SILENT, true))
        assertTrue(IncomingAlertController.shouldBlinkFlash(FlashOnRingMode.SILENT_AND_VIBRATE, AudioManager.RINGER_MODE_VIBRATE, false))
        assertFalse(IncomingAlertController.shouldBlinkFlash(FlashOnRingMode.SILENT_AND_VIBRATE, AudioManager.RINGER_MODE_NORMAL, true))
        assertTrue(IncomingAlertController.shouldBlinkFlash(FlashOnRingMode.VIP_ONLY, AudioManager.RINGER_MODE_NORMAL, true))
        assertFalse(IncomingAlertController.shouldBlinkFlash(FlashOnRingMode.VIP_ONLY, AudioManager.RINGER_MODE_NORMAL, false))
        assertTrue(IncomingAlertController.shouldBlinkFlash(FlashOnRingMode.ALL_CALLS, AudioManager.RINGER_MODE_NORMAL, false))
        db.close()
    }

    @Test
    fun calendarFreeSlotResolver_findsAfterCurrentMeetingAndNextFreeSlot_skippingAllDay() {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = LocalDateTime.of(2026, 12, 6, 16, 10).atZone(zone).toInstant().toEpochMilli()
        val events = listOf(
            CalendarEventSnapshot(
                eventId = 1L,
                title = "Holiday",
                beginMillis = now - 3_600_000L,
                endMillis = now + 10 * 3_600_000L,
                isAllDay = true,
            ),
            CalendarEventSnapshot(
                eventId = 2L,
                title = "Product Sync",
                beginMillis = now - 10 * 60_000L,
                endMillis = now + 20 * 60_000L, // 4:30 PM
                isAllDay = false,
            ),
            CalendarEventSnapshot(
                eventId = 3L,
                title = "Design Review",
                beginMillis = now + 20 * 60_000L,
                endMillis = now + 50 * 60_000L, // 5:00 PM
                isAllDay = false,
            ),
        )
        val suggestions = CalendarFreeSlotResolver.resolveSuggestions(events, now, zone)
        assertEquals(2, suggestions.size)
        assertTrue(suggestions[0].label.startsWith("After Product Sync"))
        assertEquals(now + 22 * 60_000L, suggestions[0].remindAtMillis)
        assertTrue(suggestions[1].label.startsWith("Next free slot"))
        assertEquals(now + 52 * 60_000L, suggestions[1].remindAtMillis)
    }

    @Test
    fun smartNoteActionExtractor_detectsRemindersAndPaymentsOffline() {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = LocalDateTime.of(2026, 12, 6, 14, 0).atZone(zone).toInstant().toEpochMilli()

        val res1 = SmartNoteActionExtractor.extract("Call back tomorrow 4pm and Paid ₹1,200 for tap fix", now, zone)
        assertNotNull(res1.reminderAction)
        assertTrue(res1.reminderAction!!.displayLabel.contains("Tomorrow"))
        assertNotNull(res1.paymentAction)
        assertEquals("1200", res1.paymentAction!!.amountText)
        assertEquals("₹", res1.paymentAction!!.currencySymbol)

        val res2 = SmartNoteActionExtractor.extract("Follow up in 30 mins about Rs. 450 refund", now, zone)
        assertEquals(now + 30 * 60_000L, res2.reminderAction?.triggerAtMillis)
        assertEquals("450", res2.paymentAction?.amountText)

        val empty = SmartNoteActionExtractor.extract("Discussed project scope", now, zone)
        assertFalse(empty.hasAny)
    }

    @Test
    fun callQueueReducer_deduplicatesAndAdvancesManually() {
        val initial = CallQueueReducer.start(
            "Missed Calls",
            listOf(
                "+919820011111" to "Aarav",
                "9820011111" to "Aarav Dup",
                "+919820022222" to "Diya",
            ),
        )!!
        assertEquals(2, initial.items.size)
        assertEquals("1 of 2", initial.positionLabel())
        assertEquals("Aarav", initial.currentItem?.displayName)

        val next = CallQueueReducer.markCurrentAndAdvance(initial, CallQueueItemStatus.CALLED)!!
        assertEquals("2 of 2", next.positionLabel())
        assertEquals("Diya", next.currentItem?.displayName)

        val finished = CallQueueReducer.markCurrentAndAdvance(next, CallQueueItemStatus.SKIPPED)
        assertNull(finished)
    }

    @Test
    fun dialpadNumberInspector_identifiesIndiaStd_tollFree_andPremiumWangiriRisks() {
        val pune = DialpadNumberInspector.inspect("02025551234", "IN")
        assertNotNull(pune)
        assertEquals("Pune, Maharashtra", pune!!.regionLabel)
        assertFalse(pune.requiresPremiumConfirmation)

        val tollFree = DialpadNumberInspector.inspect("18001234567", "IN")
        assertEquals(NumberRiskLevel.INFO_TOLL_FREE, tollFree?.riskLevel)

        val telemarketer = DialpadNumberInspector.inspect("+911409998888", "IN")
        assertEquals(NumberRiskLevel.TELEMARKETER, telemarketer?.riskLevel)

        val wangiri = DialpadNumberInspector.inspect("+88191234567", "IN")
        assertEquals(NumberRiskLevel.HIGH_RISK_PREMIUM, wangiri?.riskLevel)
        assertTrue(wangiri!!.requiresPremiumConfirmation)

        val domRep = DialpadNumberInspector.inspect("+18095551234", "IN")
        assertTrue(domRep!!.requiresPremiumConfirmation)
    }

    @Test
    fun callInsightsCalculator_detectsProbableDropsAndScoresPerSimCarrierQuality() {
        val t0 = 1_700_000_000_000L
        val logs = listOf(
            // Jio: 1 connected call followed 30s after end by an outgoing redial -> 1 drop out of 2 connected calls = 50% (POOR)
            CallLogEntry(1L, "+919820011223", "Aarav", CallDirectionType.OUTGOING, t0, durationSeconds = 40L, simLabel = "Jio"),
            CallLogEntry(2L, "+919820011223", "Aarav", CallDirectionType.OUTGOING, t0 + 70_000L, durationSeconds = 120L, simLabel = "Jio"),
            // Airtel: 2 clean connected calls with no rapid redial -> 0% drops (EXCELLENT)
            CallLogEntry(3L, "+919811122233", "Diya", CallDirectionType.INCOMING, t0 + 500_000L, durationSeconds = 90L, simLabel = "Airtel"),
            CallLogEntry(4L, "+919811122233", "Diya", CallDirectionType.OUTGOING, t0 + 900_000L, durationSeconds = 60L, simLabel = "Airtel"),
            // Missed 0s call followed by callback should NOT count as a dropped call
            CallLogEntry(5L, "+919833344455", "Rohan", CallDirectionType.MISSED, t0 + 1_200_000L, durationSeconds = 0L, simLabel = "Airtel"),
            CallLogEntry(6L, "+919833344455", "Rohan", CallDirectionType.OUTGOING, t0 + 1_220_000L, durationSeconds = 50L, simLabel = "Airtel"),
        )
        val report = CallInsightsCalculator.compute(logs, emptyList(), emptyList(), defaultCountryIso = "IN")
        assertEquals(1, report.totalProbableDrops)
        val jio = report.simDropMetrics.first { it.simLabel == "Jio" }
        val airtel = report.simDropMetrics.first { it.simLabel == "Airtel" }
        assertEquals(1, jio.probableDrops)
        assertEquals(CarrierQualityTier.POOR, jio.qualityTier)
        assertEquals(0, airtel.probableDrops)
        assertEquals(CarrierQualityTier.EXCELLENT, airtel.qualityTier)
    }
}
