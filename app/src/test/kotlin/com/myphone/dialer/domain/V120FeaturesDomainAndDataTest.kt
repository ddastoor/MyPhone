package com.myphone.dialer.domain

import android.content.Context
import android.media.AudioManager
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.CallDurationNudgeMode
import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.data.CallerIdAnnouncerMode
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PaymentLedgerRepository
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.StarredCallsRepository
import com.myphone.dialer.data.UnsavedNudgeRepository
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.FrequentUnsavedCallerEvaluator
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.search.UniversalSearchEngine
import com.myphone.dialer.domain.telecom.AutoRedialController
import com.myphone.dialer.domain.telecom.MyCardField
import com.myphone.dialer.domain.telecom.MyCardFormatter
import com.myphone.dialer.domain.telecom.WorkSimQuietEvaluator
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.CallerIdAnnouncer
import com.myphone.dialer.telecom.PhoneCallScreeningService
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V120FeaturesDomainAndDataTest {

    @After
    fun tearDown() {
        AutoRedialController.cancel()
    }

    @Test
    fun jarvisWhisper_readsPinnedNoteStrictlyOnHeadsetAndTruncatesTo120Chars() {
        val longNote = "Send revised invoice and warranty PDF before 5 PM today. ".repeat(4)

        // Headset connected + opt-in enabled -> appends truncated note
        val whispered = CallerIdAnnouncer.buildAnnouncementText(
            displayName = "Raju Car Washing",
            number = "+919820011111",
            pinnedNote = longNote,
            whisperPinnedNoteOnHeadset = true,
            hasHeadsetConnected = true,
        )
        assertTrue(whispered.startsWith("Incoming call from Raju Car Washing. Note: "))
        val spokenNote = whispered.substringAfter("Note: ")
        assertTrue("Note must be capped at 120 chars", spokenNote.length <= CallerIdAnnouncer.MAX_WHISPER_NOTE_CHARS)

        // No headset connected (speaker) -> NEVER speaks private note even when enabled
        val onSpeaker = CallerIdAnnouncer.buildAnnouncementText(
            displayName = "Raju Car Washing",
            number = "+919820011111",
            pinnedNote = "Confidential salary discussion",
            whisperPinnedNoteOnHeadset = true,
            hasHeadsetConnected = false,
        )
        assertEquals("Incoming call from Raju Car Washing", onSpeaker)

        // Opt-in disabled -> NEVER speaks note even on headset
        val disabled = CallerIdAnnouncer.buildAnnouncementText(
            displayName = "Raju Car Washing",
            number = "+919820011111",
            pinnedNote = "Confidential salary discussion",
            whisperPinnedNoteOnHeadset = false,
            hasHeadsetConnected = true,
        )
        assertEquals("Incoming call from Raju Car Washing", disabled)

        // Ringer mode silent still suppresses announcement
        assertFalse(
            CallerIdAnnouncer.shouldAnnounce(
                mode = CallerIdAnnouncerMode.HEADSET_ONLY,
                ringerMode = AudioManager.RINGER_MODE_SILENT,
                audioRoute = AudioRouteOption.BLUETOOTH,
                hasHeadsetConnected = true,
            ),
        )
    }

    @Test
    fun autoRedialController_blocksEmergencyNumbers_tracksAttempts_andStopsWithAutoSpeakerOnConnect() {
        val dialed = mutableListOf<String>()
        assertFalse(
            "Emergency numbers must never be auto-redialed",
            AutoRedialController.start("112", "Emergency", maxAttempts = 5, onDial = { dialed += it }),
        )
        assertFalse(
            AutoRedialController.start("911", "Emergency", maxAttempts = 5, onDial = { dialed += it }),
        )
        assertTrue(dialed.isEmpty())
        assertNull(AutoRedialController.state.value)

        assertTrue(
            AutoRedialController.start(
                rawNumber = "+919820012345",
                displayName = "Clinic Desk",
                maxAttempts = 3,
                intervalSeconds = 15,
                autoSpeakerOnConnect = true,
                onDial = { dialed += it },
            ),
        )
        assertEquals(listOf("+919820012345"), dialed)
        assertEquals(1, AutoRedialController.state.value?.currentAttempt)
        assertEquals(3, AutoRedialController.state.value?.maxAttempts)

        // Connecting stops retries and requests speakerphone
        val enableSpeaker = AutoRedialController.onCallConnected("+91 98200 12345", "IN")
        assertTrue(enableSpeaker)
        assertNull(AutoRedialController.state.value)
    }

    @Test
    fun imminentMeetingWarningLabel_surfacesEventsStartingWithin10MinutesOnly() {
        val now = 1_700_000_000_000L
        val events = listOf(
            CalendarEventSnapshot(
                eventId = 1L,
                title = "All Day Holiday",
                beginMillis = now + 2 * 60_000L,
                endMillis = now + 24 * 3600_000L,
                isAllDay = true,
            ),
            CalendarEventSnapshot(
                eventId = 2L,
                title = "Far Future Sync",
                beginMillis = now + 25 * 60_000L,
                endMillis = now + 55 * 60_000L,
            ),
            CalendarEventSnapshot(
                eventId = 3L,
                title = "Team Architecture Sync",
                beginMillis = now + 4 * 60_000L,
                endMillis = now + 34 * 60_000L,
            ),
        )
        assertEquals("Next: Team Architecture Sync in 4m", CalendarRepository.findImminentMeetingWarningLabel(events, nowMillis = now))
        assertNull(CalendarRepository.findImminentMeetingWarningLabel(events.take(2), nowMillis = now))
    }

    @Test
    fun starredCallsRepository_starsPerCallEntryAndFiltersRecentsByStarred() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabaseHelper(context, dbName = null)
        try {
            val repo = StarredCallsRepository(db)
            val now = System.currentTimeMillis()
            val entry1 = CallLogEntry(id = 101L, number = "+919820011223", cachedName = "Aarav", type = CallDirectionType.INCOMING, timestampMillis = now - 60_000L)
            val entry2 = CallLogEntry(id = 102L, number = "+919820011223", cachedName = "Aarav", type = CallDirectionType.INCOMING, timestampMillis = now - 300_000L)

            assertTrue(repo.toggleStar(entry1, defaultCountryIso = "IN"))
            val starredOnly = CallLogGrouper.filterEntries(
                entries = listOf(entry1, entry2),
                filter = RecentsFilter.STARRED,
                isStarred = { e -> repo.starredCallsFlow.value.any { StarredCallsRepository.matchesEntry(it, e, "IN") } },
            )
            assertEquals(listOf(101L), starredOnly.map { it.id })

            // Toggling again unstars cleanly
            assertFalse(repo.toggleStar(entry1, defaultCountryIso = "IN"))
            assertTrue(repo.starredCallsFlow.value.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun paymentLedgerRepository_logsTotalsExportsCsvAndRoundTripsThroughVaultBackup() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val container = app.container
        container.paymentLedgerRepository.clearAll()
        container.starredCallsRepository.clearAll()

        val p1 = container.paymentLedgerRepository.addPayment(
            rawNumber = "+91 98200 11111",
            displayName = "Raju Car Washing",
            amountRaw = "₹500",
            note = "November wash",
            upiAppLabel = "Google Pay",
            defaultCountryIso = "IN",
        )
        val p2 = container.paymentLedgerRepository.addPayment(
            rawNumber = "+91 98200 11111",
            displayName = "Raju Car Washing",
            amountRaw = "250.50",
            note = "Interior vacuum",
            upiAppLabel = "PhonePe",
            defaultCountryIso = "IN",
        )
        assertNotNull(p1)
        assertNotNull(p2)
        val forRaju = container.paymentLedgerRepository.paymentsForNumber("9820011111", "IN")
        assertEquals(2, forRaju.size)
        assertEquals("₹750.50", PaymentLedgerRepository.formatTotal(forRaju))

        val csv = PaymentLedgerRepository.exportToCsv(forRaju)
        assertTrue(csv.startsWith("Date,Payee,Phone,Currency,Amount,UPI App,Note"))
        assertTrue(csv.contains("Raju Car Washing"))
        assertTrue(csv.contains("500"))
        assertTrue(csv.contains("Google Pay"))

        // Configure My Card, Jarvis Whisper, Call Duration Nudges, Work SIM Quiet + Starred Call
        container.settingsRepository.setWhisperPinnedNoteOnHeadset(true)
        container.settingsRepository.setCallDurationNudgeMode(CallDurationNudgeMode.FIFTEEN_THIRTY_FIFTY_FIVE)
        container.settingsRepository.setMyCard(
            name = "Darayus",
            phone = "+919820000001",
            email = "me@example.com",
            homeAddress = "42 Marine Drive, Mumbai",
            officeAddress = "BKC Tower 2",
            mapLink = "https://maps.google.com/?q=18.94,72.82",
            upiId = "darayus@okaxis",
        )
        container.settingsRepository.setWorkSim("sim_work_2", "Airtel Work")
        container.settingsRepository.setWorkSimQuietSchedule(true, 19 * 60, 9 * 60, true)
        container.starredCallsRepository.toggleStar(
            CallLogEntry(id = 777L, number = "+919820011111", type = CallDirectionType.INCOMING, timestampMillis = 1_700_000_000_000L),
            defaultCountryIso = "IN",
        )

        val vaultJson = container.vaultBackupRepository.exportVaultJson()
        container.paymentLedgerRepository.clearAll()
        container.starredCallsRepository.clearAll()
        assertTrue(container.paymentLedgerRepository.readAll().isEmpty())
        assertTrue(container.starredCallsRepository.readAll().isEmpty())

        val importResult = container.vaultBackupRepository.importVaultJson(vaultJson)
        assertTrue(importResult.isSuccess)
        val summary = importResult.getOrThrow()
        assertEquals(2, summary.paymentLedgerRestored)
        assertEquals(1, summary.starredCallsRestored)
        val restoredSettings = container.settingsRepository.readSnapshotBlocking()
        assertTrue(restoredSettings.whisperPinnedNoteOnHeadset)
        assertEquals(CallDurationNudgeMode.FIFTEEN_THIRTY_FIFTY_FIVE, restoredSettings.callDurationNudgeMode)
        assertEquals("42 Marine Drive, Mumbai", restoredSettings.myCardHomeAddress)
        assertEquals("Airtel Work", restoredSettings.workSimLabel)
    }

    @Test
    fun universalSearchEngine_searchesContactsTagsNotesVoiceMemosRecentsAndPayments() {
        val now = System.currentTimeMillis()
        val contacts = listOf(
            PhoneContact(1L, "Raju Car Washing", listOf(ContactPhone("+919820011111", "Mobile"))),
            PhoneContact(2L, "Vikram Electrician", listOf(ContactPhone("+919820022222", "Mobile"))),
        )
        val tagsByPhoneKey = mapOf("+919820022222" to setOf("Plumber", "Vendor"))
        val notes = listOf(
            CallNote(10L, 100L, "+919820011111", "Bring microfiber cloth and invoice", now, now),
        )
        val memos = listOf(
            VoiceCallNote(20L, "+919820011111", "/tmp/raju.m4a", 11, now, callLogId = 100L),
        )
        val logs = listOf(
            CallLogEntry(100L, "+919820011111", "Raju Car Washing", CallDirectionType.INCOMING, now, note = "Bring microfiber cloth"),
        )
        val payments = listOf(
            com.myphone.dialer.data.PaymentLedgerEntry(
                id = 30L,
                phoneKey = "+919820011111",
                displayName = "Raju Car Washing",
                rawNumber = "+919820011111",
                amountText = "500",
                amountValue = 500.0,
                note = "Monthly car wash invoice",
                upiAppLabel = "Google Pay",
                paidAtMillis = now,
            ),
        )

        // Tag search finds Vikram
        val byTag = UniversalSearchEngine.search("plumber", contacts, tagsByPhoneKey, notes, memos, logs, payments, "IN")
        assertEquals(listOf("Vikram Electrician"), byTag.contacts.map { it.displayName })

        // Cross-surface search for "invoice" finds Note + Payment Ledger
        val byInvoice = UniversalSearchEngine.search("invoice", contacts, tagsByPhoneKey, notes, memos, logs, payments, "IN")
        assertEquals(1, byInvoice.callNotes.size)
        assertEquals(1, byInvoice.payments.size)

        // Amount search finds Payment Ledger entry
        val byAmount = UniversalSearchEngine.search("500", contacts, tagsByPhoneKey, notes, memos, logs, payments, "IN")
        assertEquals(1, byAmount.payments.size)

        // Caller search finds Contact + Voice Memo + Recent + Payment
        val byCaller = UniversalSearchEngine.search("Raju", contacts, tagsByPhoneKey, notes, memos, logs, payments, "IN")
        assertEquals(1, byCaller.contacts.size)
        assertEquals(1, byCaller.voiceMemos.size)
        assertEquals(1, byCaller.recentCalls.size)
        assertEquals(1, byCaller.payments.size)
    }

    @Test
    fun myCardFormatter_includesOnlyNonEmptySelectedFields() {
        val settings = AppSettings(
            personalUpiName = "Darayus",
            myCardPhone = "+919820000001",
            myCardHomeAddress = "42 Marine Drive, Mumbai",
            myCardOfficeAddress = "",
            myCardEmail = "me@example.com",
            personalUpiId = "darayus@okaxis",
        )
        val avail = MyCardFormatter.availableFields(settings)
        assertTrue(MyCardField.HOME_ADDRESS in avail)
        assertFalse(MyCardField.OFFICE_ADDRESS in avail)

        val formatted = MyCardFormatter.formatShareText(
            settings = settings,
            selectedFields = setOf(MyCardField.HOME_ADDRESS, MyCardField.UPI_ID),
        )
        assertEquals("Home Address: 42 Marine Drive, Mumbai\nUPI ID: darayus@okaxis", formatted)
    }

    @Test
    fun workSimQuietEvaluator_andCallScreeningService_silenceWorkSimAfterHoursButAllowVipAndEmergency() = runBlocking {
        val zone = ZoneId.of("Asia/Kolkata")
        val workSettings = AppSettings(
            workSimAccountId = "work_acc_2",
            workSimLabel = "Airtel Work",
            workSimQuietScheduleEnabled = true,
            workSimQuietStartMinute = 19 * 60,
            workSimQuietEndMinute = 9 * 60,
            workSimQuietWeekends = true,
        )
        val weekdayEvening = LocalDateTime.of(2026, 12, 7, 20, 30).atZone(zone).toInstant().toEpochMilli() // Mon 8:30 PM
        val weekdayNoon = LocalDateTime.of(2026, 12, 7, 13, 0).atZone(zone).toInstant().toEpochMilli() // Mon 1:00 PM
        val sundayNoon = LocalDateTime.of(2026, 12, 6, 13, 0).atZone(zone).toInstant().toEpochMilli() // Sun 1:00 PM

        // Silences Work SIM on weekday evening and Sunday noon
        assertTrue(WorkSimQuietEvaluator.shouldSilenceIncomingCall(workSettings, "work_acc_2", "Airtel Work", false, false, false, weekdayEvening, zone))
        assertTrue(WorkSimQuietEvaluator.shouldSilenceIncomingCall(workSettings, "work_acc_2", "Airtel Work", false, false, false, sundayNoon, zone))
        // Does NOT silence during work hours
        assertFalse(WorkSimQuietEvaluator.shouldSilenceIncomingCall(workSettings, "work_acc_2", "Airtel Work", false, false, false, weekdayNoon, zone))
        // Does NOT silence Personal SIM
        assertFalse(WorkSimQuietEvaluator.shouldSilenceIncomingCall(workSettings, "personal_acc_1", "Jio", false, false, false, weekdayEvening, zone))
        // VIP, Emergency, Delivery Pass always ring through
        assertFalse(WorkSimQuietEvaluator.shouldSilenceIncomingCall(workSettings, "work_acc_2", "Airtel Work", false, true, false, weekdayEvening, zone))
        assertFalse(WorkSimQuietEvaluator.shouldSilenceIncomingCall(workSettings, "work_acc_2", "Airtel Work", true, false, false, weekdayEvening, zone))
        assertFalse(WorkSimQuietEvaluator.shouldSilenceIncomingCall(workSettings, "work_acc_2", "Airtel Work", false, false, true, weekdayEvening, zone))

        // Verify PhoneCallScreeningService integration with manual Work SIM Quiet enabled
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        app.container.settingsRepository.setWorkSim("work_acc_2", "Airtel Work")
        app.container.settingsRepository.setWorkSimQuietManualEnabled(true)
        val service = Robolectric.setupService(PhoneCallScreeningService::class.java)
        val (_, silencedResponse) = service.screenCallValues(
            rawHandle = "+919811122233",
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = 0,
            incomingAccountId = "work_acc_2",
        )
        assertFalse(silencedResponse.disallowCall)
        assertTrue("Work SIM call should be silenced, not rejected", silencedResponse.silenceCall)

        val (_, personalResponse) = service.screenCallValues(
            rawHandle = "+919811122233",
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = 0,
            incomingAccountId = "personal_acc_1",
        )
        assertFalse(personalResponse.silenceCall)
        app.container.settingsRepository.setWorkSimQuietManualEnabled(false)
    }

    @Test
    fun frequentUnsavedCallerEvaluator_triggersAt3CallsIn7DaysAndRespectsDismissal() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabaseHelper(context, dbName = null)
        try {
            val nudgeRepo = UnsavedNudgeRepository(db)
            val now = System.currentTimeMillis()
            val logs = listOf(
                CallLogEntry(1L, "+919820077777", null, CallDirectionType.INCOMING, now - 1 * 3600_000L),
                CallLogEntry(2L, "+919820077777", null, CallDirectionType.OUTGOING, now - 24 * 3600_000L),
                CallLogEntry(3L, "+919820077777", null, CallDirectionType.MISSED, now - 48 * 3600_000L),
                // Only 2 calls -> must not trigger
                CallLogEntry(4L, "+919820088888", null, CallDirectionType.INCOMING, now - 2 * 3600_000L),
                CallLogEntry(5L, "+919820088888", null, CallDirectionType.INCOMING, now - 4 * 3600_000L),
                // Blocked calls -> must not trigger
                CallLogEntry(6L, "+911400001111", null, CallDirectionType.BLOCKED, now - 1 * 3600_000L),
                CallLogEntry(7L, "+911400001111", null, CallDirectionType.BLOCKED, now - 2 * 3600_000L),
                CallLogEntry(8L, "+911400001111", null, CallDirectionType.BLOCKED, now - 3 * 3600_000L),
            )
            val counts = FrequentUnsavedCallerEvaluator.evaluateCountsByPhoneKey(
                callLogs = logs,
                dismissedKeys = nudgeRepo.dismissedKeysFlow.value,
                defaultCountryIso = "IN",
                nowMillis = now,
            )
            assertEquals(3, FrequentUnsavedCallerEvaluator.frequentCountForEntry(logs[0], counts, "IN"))
            assertEquals(0, FrequentUnsavedCallerEvaluator.frequentCountForEntry(logs[3], counts, "IN"))
            assertEquals(0, FrequentUnsavedCallerEvaluator.frequentCountForEntry(logs[5], counts, "IN"))

            // Dismissing mutes future nudges for that number
            nudgeRepo.dismiss("+919820077777", "IN")
            val afterDismiss = FrequentUnsavedCallerEvaluator.evaluateCountsByPhoneKey(
                callLogs = logs,
                dismissedKeys = nudgeRepo.dismissedKeysFlow.value,
                defaultCountryIso = "IN",
                nowMillis = now,
            )
            assertEquals(0, FrequentUnsavedCallerEvaluator.frequentCountForEntry(logs[0], afterDismiss, "IN"))
        } finally {
            db.close()
        }
    }
}
