package com.myphone.dialer.v125

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.ShareImportActivity
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.VaultCryptoCodec
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.data.VoiceNotesRepository
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calendar.CalendarFreeSlotResolver
import com.myphone.dialer.domain.calendar.ConferenceBridgeParser
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.domain.export.VaultBackupCategory
import com.myphone.dialer.domain.export.VaultBackupNudgeStatus
import com.myphone.dialer.domain.export.VaultDeviceCapabilities
import com.myphone.dialer.domain.export.VaultInventorySnapshot
import com.myphone.dialer.domain.notes.SmartNoteActionExtractor
import com.myphone.dialer.domain.search.UniversalSearchEngine
import com.myphone.dialer.domain.search.UniversalSearchResults
import com.myphone.dialer.domain.spam.SpamProtectionEngine
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.BusinessCardOcrParser
import com.myphone.dialer.domain.telecom.CallAudioAutomationEvaluator
import com.myphone.dialer.domain.telecom.ClipboardOtpExtractor
import com.myphone.dialer.domain.telecom.DialpadNumberInspector
import com.myphone.dialer.domain.telecom.NumberRiskLevel
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.CallerIdAnnouncer
import com.myphone.dialer.telecom.FocusShieldReplyHelper
import com.myphone.dialer.telecom.RaiseToEarDetector
import com.myphone.dialer.ui.SearchResultsOverlay
import com.myphone.dialer.ui.components.GoogleDriveBackupHubDialog
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class ExhaustiveBugHuntV1251Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: MyPhoneApplication
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun vaultReplaceModeRestoresStarredCallsAndClearsDeviceSpecificCallLogId() = runBlocking {
        val container = app.container
        val starredRepo = container.starredCallsRepository
        val vaultRepo = container.vaultBackupRepository

        starredRepo.clearAll()
        val entry = CallLogEntry(
            id = 4242L,
            number = "+919876543210",
            cachedName = "Aarav",
            type = CallDirectionType.INCOMING,
            timestampMillis = 1_735_000_000_000L,
            durationSeconds = 95L,
        )
        assertTrue(starredRepo.toggleStar(entry, defaultCountryIso = "IN"))
        assertEquals(1, starredRepo.readAll().size)

        val exportedJson = vaultRepo.exportVaultJson(
            selectedCategories = setOf(VaultBackupCategory.CALL_MEMORY_AND_REMINDERS),
        )
        // Mutate local state with a different starred call, then restore in Replace mode
        starredRepo.clearAll()
        starredRepo.toggleStar(
            entry.copy(id = 9999L, number = "+919111111111", cachedName = "LocalOnly"),
            defaultCountryIso = "IN",
        )
        assertEquals(1, starredRepo.readAll().size)

        val preview = vaultRepo.inspectVaultJson(exportedJson, null, VaultDeviceCapabilities()).getOrThrow()
        val summary = vaultRepo.applyVaultPreview(
            preview = preview,
            selectedCategories = setOf(VaultBackupCategory.CALL_MEMORY_AND_REMINDERS),
            replaceExisting = true,
            deviceCapabilities = VaultDeviceCapabilities(),
        ).getOrThrow()

        assertEquals(1, summary.starredCallsRestored)
        val restored = starredRepo.readAll()
        assertEquals(1, restored.size)
        assertEquals("+919876543210", restored.first().normalizedNumber)
        assertNull("Cross-device safety: restored starred calls must clear device-local callLogId", restored.first().callLogId)
        starredRepo.clearAll()
    }

    @Test
    fun vaultMergeModeDeduplicatesPaymentLedgerEntriesOnRepeatRestore() = runBlocking {
        val container = app.container
        val paymentRepo = container.paymentLedgerRepository
        val vaultRepo = container.vaultBackupRepository

        paymentRepo.clearAll()
        paymentRepo.addPayment(
            rawNumber = "+919876500001",
            displayName = "Electrician",
            amountRaw = "450",
            note = "Fan repair",
            paidAtMillis = 1_735_100_000_000L,
            defaultCountryIso = "IN",
        )
        paymentRepo.addPayment(
            rawNumber = "+919876500002",
            displayName = "Plumber",
            amountRaw = "800",
            note = "Tap fix",
            paidAtMillis = 1_735_200_000_000L,
            defaultCountryIso = "IN",
        )
        val exportedJson = vaultRepo.exportVaultJson(
            selectedCategories = setOf(VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS),
        )
        val preview = vaultRepo.inspectVaultJson(exportedJson, null, VaultDeviceCapabilities()).getOrThrow()

        // Merge restore over identical existing ledger should insert 0 duplicates
        val firstMerge = vaultRepo.applyVaultPreview(
            preview = preview,
            selectedCategories = setOf(VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS),
            replaceExisting = false,
            deviceCapabilities = VaultDeviceCapabilities(),
        ).getOrThrow()
        assertEquals(0, firstMerge.paymentLedgerRestored)
        assertEquals(2, paymentRepo.readAll().size)

        // Replace restore should recreate exact 2 entries
        val replace = vaultRepo.applyVaultPreview(
            preview = preview,
            selectedCategories = setOf(VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS),
            replaceExisting = true,
            deviceCapabilities = VaultDeviceCapabilities(),
        ).getOrThrow()
        assertEquals(2, replace.paymentLedgerRestored)
        assertEquals(2, paymentRepo.readAll().size)
        paymentRepo.clearAll()
    }

    @Test
    fun vaultCryptoCodecIsEncryptedEnvelopeChecksTopLevelFormatNotArbitrarySubstring() {
        val plainWithMarkerInNote = """{"schemaVersion":6,"callNotes":[{"noteText":"Mentioned myphone-vault-encrypted-v1 in text"}]}"""
        assertFalse(VaultCryptoCodec.isEncryptedEnvelope(plainWithMarkerInNote))

        val realEncrypted = VaultCryptoCodec.encrypt("""{"schemaVersion":6}""", "StrongPass!123").getOrThrow()
        assertTrue(VaultCryptoCodec.isEncryptedEnvelope(realEncrypted))
    }

    @Test
    fun voiceNotesContactScopedSentinelDoesNotCollideWithNegativeOneLocalCallLogId() {
        assertNotEquals(-1L, VoiceNotesRepository.CONTACT_SCOPED_CALL_LOG_ID)
        assertEquals(Long.MIN_VALUE, VoiceNotesRepository.CONTACT_SCOPED_CALL_LOG_ID)
    }

    @Test
    fun indiaRulesDoNotFalsePositiveOnForeignInternationalNumbers() {
        // US +1-408 (California) in India context must NOT be flagged as India 140 Telemarketer
        val usInsight = DialpadNumberInspector.inspect("+14085550199", defaultCountryIso = "IN")
        assertNotNull(usInsight)
        assertFalse("US +1-408 must not be labeled India Telemarketer", usInsight!!.regionLabel.contains("140"))
        assertNotEquals(NumberRiskLevel.TELEMARKETER, usInsight.riskLevel)

        // Singapore +65 9123 4567 in India context must NOT be labeled India Mobile
        val sgInsight = DialpadNumberInspector.inspect("+6591234567", defaultCountryIso = "IN")
        assertNotNull(sgInsight)
        assertFalse("Singapore +65 must not be labeled India Mobile", sgInsight!!.regionLabel.contains("India"))

        // SpamProtectionEngine TRAI 140 regex must NOT match 11-digit North American 1-408-555-0199
        val usSpam = SpamProtectionEngine.assess(
            rawNumber = "14085550199",
            isSavedContact = false,
            defaultCountryIso = "IN",
            strictTelemarketerScreening = true,
        )
        assertEquals(SpamVerdict.NONE, usSpam.verdict)

        // Genuine 10-digit India 140 telemarketer still caught
        val indiaTelemarketer = SpamProtectionEngine.assess(
            rawNumber = "+911401234567",
            isSavedContact = false,
            defaultCountryIso = "IN",
            strictTelemarketerScreening = true,
        )
        assertTrue(indiaTelemarketer.isSpam)
    }

    @Test
    fun phoneNumberNormalizerHandlesDoubleZeroIddPrefix() {
        assertEquals(
            "+442079460123",
            PhoneNumberNormalizer.normalizeLookupKey("00442079460123", defaultCountryIso = "IN"),
        )
        assertTrue(
            PhoneNumberNormalizer.numbersMatch("0044 20 7946 0123", "+442079460123", defaultCountryIso = "IN"),
        )
    }

    @Test
    fun businessCardOcrParserDoesNotMisclassifyHonorificNamesAsAddresses() {
        val card = BusinessCardOcrParser.parse("Dr. Rajesh Sharma\nCardiologist\n+91 98765 43210")
        assertNotNull(card)
        assertEquals("Dr. Rajesh Sharma", card!!.displayName)
        assertEquals("", card.postalAddress)
        assertEquals("+919876543210", card.primaryPhone)
    }

    @Test
    fun callAudioAutomationDoesNotTreatTenDigit911800MobileAsTollFree1800() {
        val settings = AppSettings(autoSpeakerHelplines = true)
        val mobileDecision = CallAudioAutomationEvaluator.evaluateOnConnect(
            rawNumber = "9118004321",
            settings = settings,
            contactStartMuted = false,
            isHeadsetOrBluetoothConnected = false,
            defaultCountryIso = "IN",
        )
        assertFalse("10-digit Indian mobile 9118004321 must not auto-speaker", mobileDecision.shouldAutoSpeaker)

        val tollFreeDecision = CallAudioAutomationEvaluator.evaluateOnConnect(
            rawNumber = "+911800123456",
            settings = settings,
            contactStartMuted = false,
            isHeadsetOrBluetoothConnected = false,
            defaultCountryIso = "IN",
        )
        assertTrue("True +91 1800 toll-free helpline must auto-speaker", tollFreeDecision.shouldAutoSpeaker)
    }

    @Test
    fun conferenceBridgeParserDoesNotJoinDigitsAcrossNewlines() {
        val bridge = ConferenceBridgeParser.parse(
            location = "",
            description = "Dial in: +1 415 555 0199\n2026 Q3 Standup",
        )
        assertNotNull(bridge)
        assertEquals("+14155550199", bridge!!.phoneNumber)
    }

    @Test
    fun smartNoteActionExtractorSupportsNinetyMinutesTonightPmAndExplicitTomorrowTime() {
        val zone = ZoneId.of("Asia/Kolkata")
        val baseNow = LocalDateTime.of(2026, 6, 10, 11, 0).atZone(zone).toInstant().toEpochMilli()

        val ninetyMin = SmartNoteActionExtractor.extract("call back in 90 min", nowMillis = baseNow, zoneId = zone)
        assertNotNull("90 minutes must be supported", ninetyMin.reminderAction)
        assertEquals(baseNow + 90 * 60_000L, ninetyMin.reminderAction!!.triggerAtMillis)

        val tonight8 = SmartNoteActionExtractor.extract("call tonight 8", nowMillis = baseNow, zoneId = zone)
        assertNotNull(tonight8.reminderAction)
        val tonightZdt = Instant.ofEpochMilli(tonight8.reminderAction!!.triggerAtMillis).atZone(zone)
        assertEquals(20, tonightZdt.hour)

        val tomorrow3pm = SmartNoteActionExtractor.extract("follow up tomorrow at 3pm", nowMillis = baseNow, zoneId = zone)
        assertNotNull(tomorrow3pm.reminderAction)
        val tomorrowZdt = Instant.ofEpochMilli(tomorrow3pm.reminderAction!!.triggerAtMillis).atZone(zone)
        assertEquals(11, tomorrowZdt.dayOfMonth)
        assertEquals(15, tomorrowZdt.hour)
    }

    @Test
    fun calendarFreeSlotResolverIgnoresFreeAvailabilityEvents() {
        val zone = ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 6, 10, 10, 0).atZone(zone).toInstant().toEpochMilli()
        val freeAllDay = CalendarEventSnapshot(
            eventId = 1L,
            title = "Public Holiday",
            beginMillis = now - 3_600_000L,
            endMillis = now + 8 * 3_600_000L,
            availability = CalendarContract.Events.AVAILABILITY_FREE,
        )
        val suggestions = CalendarFreeSlotResolver.resolveSuggestions(
            events = listOf(freeAllDay),
            nowMillis = now,
            zoneId = zone,
        )
        assertTrue("Free availability events must not block callback suggestions", suggestions.isEmpty())
    }

    @Test
    fun clipboardOtpExtractorPrefersLeadingBankOtpOverTrailingShortcode() {
        val sms = "849201 is your OTP for Rs 500 transaction at Merchant. If not done by you, SMS BLOCK to 56767."
        assertEquals("849201", ClipboardOtpExtractor.extractOtp(sms))
    }

    @Test
    fun universalSearchEngineDoesNotFloodVoiceMemosOnTwoCharQuery() {
        val memo = VoiceCallNote(
            id = 1L,
            normalizedNumber = "+919876543210",
            filePath = "/tmp/memo.m4a",
            durationSeconds = 12,
            createdAtMillis = 1_735_000_000_000L,
        )
        val results = UniversalSearchEngine.search(
            query = "mo",
            contacts = emptyList(),
            contactTagsByPhoneKey = emptyMap(),
            callLogs = emptyList(),
            callNotes = emptyList(),
            voiceMemos = listOf(memo),
            payments = emptyList(),
            defaultCountryIso = "IN",
        )
        assertTrue("2-char query 'mo' must not match unrelated voice memos via 'voice memo'", results.voiceMemos.isEmpty())
    }

    @Test
    fun callerIdAnnouncerExcludesBleSpeakerAndHdmiFromHeadsetDetection() {
        assertTrue(CallerIdAnnouncer.isHeadsetDeviceType(23)) // TYPE_HEARING_AID
        assertTrue(CallerIdAnnouncer.isHeadsetDeviceType(26)) // TYPE_BLE_HEADSET
        assertFalse(CallerIdAnnouncer.isHeadsetDeviceType(27)) // TYPE_BLE_SPEAKER
        assertFalse(CallerIdAnnouncer.isHeadsetDeviceType(29)) // TYPE_HDMI_EARC
        assertFalse(CallerIdAnnouncer.isHeadsetDeviceType(30)) // TYPE_BLE_BROADCAST
    }

    @Test
    fun raiseToEarDetectorTriggersWhenAccelerometerBecomesUprightAfterProximityNear() {
        val detector = RaiseToEarDetector(app)
        detector.processAccelerometerSample(0f, 1.0f, 9.8f)
        assertNull(detector.processProximitySample(distanceCm = 0f, maxRangeCm = 5f, currentRoute = AudioRouteOption.SPEAKER))
        assertEquals(
            AudioRouteOption.EARPIECE,
            detector.processAccelerometerSample(0f, 8.5f, 2.0f, currentRoute = AudioRouteOption.SPEAKER),
        )
        assertNull(
            detector.processAccelerometerSample(0f, 9.0f, 1.0f, currentRoute = AudioRouteOption.SPEAKER),
        )
    }

    @Test
    fun focusShieldReplyHelperDeduplicatesRepeatedTriggerWithinWindow() {
        FocusShieldReplyHelper.clearRecentReplies()
        val now = 1_735_000_000_000L
        val first = FocusShieldReplyHelper.handleShieldedSavedContactCall(
            context = app,
            rawNumber = "+14155550999",
            displayName = "Alex",
            replyMessage = "Busy right now",
            strictFocusShieldActive = true,
            autoReplyEnabled = true,
            isSavedContact = true,
            isSpam = false,
            isVipContact = false,
            defaultCountryIso = "US",
            nowMillis = now,
        )
        assertNotNull(first)
        assertTrue(first!!.triggered)

        val duplicateWithinWindow = FocusShieldReplyHelper.handleShieldedSavedContactCall(
            context = app,
            rawNumber = "(415) 555-0999",
            displayName = "Alex",
            replyMessage = "Busy right now",
            strictFocusShieldActive = true,
            autoReplyEnabled = true,
            isSavedContact = true,
            isSpam = false,
            isVipContact = false,
            defaultCountryIso = "US",
            nowMillis = now + 5_000L,
        )
        assertNull("Duplicate trigger within dedup window must be suppressed", duplicateWithinWindow)
        FocusShieldReplyHelper.clearRecentReplies()
    }

    @Test
    fun shareImportActivityRejectsFileSchemeAndOwnFileProviderUris() {
        val fileUri = Uri.parse("file:///data/data/${app.packageName}/databases/myphone.db")
        val ownProviderUri = Uri.parse("content://${app.packageName}.fileprovider/exports/vault.json")
        val externalContentUri = Uri.parse("content://com.external.contacts.provider/vcard/1")

        assertFalse(ShareImportActivity.isAllowedImportUri(app, fileUri))
        assertFalse(ShareImportActivity.isAllowedImportUri(app, ownProviderUri))
        assertTrue(ShareImportActivity.isAllowedImportUri(app, externalContentUri))
    }

    @Test
    fun documentShareHelperPrunesStaleExportsAndSetsClipDataOnDriveIntent() {
        val exportsDir = File(app.cacheDir, "exports").apply { mkdirs() }
        val staleFile = File(exportsDir, "stale-old-export.json").apply {
            writeText("old", Charsets.UTF_8)
            setLastModified(System.currentTimeMillis() - 2L * 3_600_000L)
        }
        assertTrue(staleFile.exists())

        val uri = DocumentShareHelper.writeExportFileAndGetUri(app, "fresh.json", "{}")
        assertNotNull(uri)
        assertFalse("Stale export cache files older than 1 hour must be pruned", staleFile.exists())

        val driveIntent = DocumentShareHelper.buildSaveToDriveIntent(
            uri = uri!!,
            mimeType = "application/json",
            title = "Vault Backup",
        )
        assertNotNull("ACTION_SEND with EXTRA_STREAM must attach ClipData for URI grants", driveIntent.clipData)
        assertTrue((driveIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    @Test
    fun uiRegressions_driveHubKeepsSelectionsAcrossInventoryUpdates() {
        val inventoryState = mutableStateOf(
            VaultInventorySnapshot(
                countsByCategory = mapOf(
                    VaultBackupCategory.BLOCKING_AND_SPAM to 3,
                    VaultBackupCategory.CONTACTS_AND_ORGANIZATION to 4,
                    VaultBackupCategory.CALL_MEMORY_AND_REMINDERS to 2,
                    VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS to 1,
                    VaultBackupCategory.APP_SETTINGS to 1,
                ),
            ),
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                GoogleDriveBackupHubDialog(
                    inventory = inventoryState.value,
                    backupStatus = VaultBackupNudgeStatus(
                        shouldNudge = false,
                        daysSinceLastBackup = 1,
                        statusLabel = "Backed up 1d ago",
                    ),
                    onBackUpToGoogleDrive = { _, _ -> },
                    onSaveViaSaf = { _, _ -> },
                    onRestoreFromDriveOrFiles = {},
                    onDismiss = {},
                )
            }
        }

        // Uncheck PRODUCTIVITY_AND_PAYMENTS
        composeRule.onNodeWithTag("backup_category_checkbox_PRODUCTIVITY_AND_PAYMENTS").performClick()
        composeRule.onNodeWithTag("backup_category_checkbox_PRODUCTIVITY_AND_PAYMENTS").assertIsOff()

        // Mutate inventory (e.g. background refresh) — user's unchecked selection must persist!
        inventoryState.value = inventoryState.value.copy(
            countsByCategory = inventoryState.value.countsByCategory + (VaultBackupCategory.BLOCKING_AND_SPAM to 5),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backup_category_checkbox_PRODUCTIVITY_AND_PAYMENTS").assertIsOff()
    }

    @Test
    fun uiRegression_searchResultsOverlayRedactsLockedPaymentsAndVoiceMemos() {
        val secretPayment = PaymentLedgerEntry(
            id = 7L,
            phoneKey = "+919876543210",
            rawNumber = "+919876543210",
            displayName = "Landlord",
            amountText = "45000",
            amountValue = 45000.0,
            currencySymbol = "₹",
            note = "Secret rent transfer",
            paidAtMillis = 1_735_000_000_000L,
        )
        val secretMemo = VoiceCallNote(
            id = 9L,
            normalizedNumber = "+919876543210",
            filePath = "/tmp/secret.m4a",
            durationSeconds = 30,
            createdAtMillis = 1_735_000_000_000L,
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SearchResultsOverlay(
                    query = "rent",
                    matches = emptyList(),
                    universalResults = UniversalSearchResults(
                        payments = listOf(secretPayment),
                        voiceMemos = listOf(secretMemo),
                    ),
                    isVoiceMemosLocked = true,
                    isPaymentLedgerLocked = true,
                    onCallNumber = {},
                    onOpenContact = {},
                    onTogglePlayVoiceNote = {},
                    onUnlockVoiceMemos = {},
                    onOpenPaymentLedger = {},
                )
            }
        }

        composeRule.onNodeWithTag("search_voice_memos_locked").assertIsDisplayed()
        composeRule.onNodeWithTag("search_payments_locked").assertIsDisplayed()
        composeRule.onNodeWithText("Secret rent transfer", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("45000", substring = true).assertDoesNotExist()
    }
}
