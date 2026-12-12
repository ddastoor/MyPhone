package com.myphone.dialer

import android.Manifest
import android.content.ContentProvider
import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import android.telecom.DisconnectCause
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.ContactsSyncStatus
import com.myphone.dialer.data.LocalContactsMigrationResult
import com.myphone.dialer.data.SyncContactAccount
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.telecom.SmartSmsEncoding
import com.myphone.dialer.domain.telecom.SmartSmsLengthAnalyzer
import com.myphone.dialer.domain.telecom.UnansweredCallNoteFormatter
import com.myphone.dialer.domain.telecom.UnansweredOutgoingNotePolicy
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.telecom.UnansweredOutgoingNotePrompt
import com.myphone.dialer.ui.components.ContactsSyncDialog
import com.myphone.dialer.ui.incall.UnansweredCallNoteOverlay
import com.myphone.dialer.ui.incall.UnansweredNoteFlowPhase
import com.myphone.dialer.ui.tabs.ContactsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UnansweredNoteAndContactsSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: MyPhoneApplication
    private lateinit var dbHelper: AppDatabaseHelper

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        dbHelper = AppDatabaseHelper(app)
        dbHelper.writableDatabase.delete(AppDatabaseHelper.TABLE_LOCAL_CONTACTS, null, null)
    }

    // -------------------------------------------------------------------------
    // Feature 1: Unanswered Outgoing Call "Send a note" Policy, Prefix & SMS
    // -------------------------------------------------------------------------

    @Test
    fun policy_triggersOnRejectedBusyTimeoutAndLongLocalHangup_skipsShortAndExcluded() {
        // Explicit remote decline / busy / timeout always triggers
        assertTrue(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.REJECTED,
                ringDurationMillis = 1_200L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )
        assertTrue(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.BUSY,
                ringDurationMillis = 800L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )
        assertTrue(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.MISSED,
                ringDurationMillis = 1_000L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )

        // Local hangup: skip < 3s accidental dial, allow >= 3s unanswered ring
        assertFalse(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.LOCAL,
                ringDurationMillis = 2_999L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )
        assertTrue(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.LOCAL,
                ringDurationMillis = 3_000L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )

        // Exclusions: answered, incoming, private dial, guest mode, disabled, emergency, USSD, CANCELED
        assertFalse(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = true,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.REMOTE,
                ringDurationMillis = 10_000L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )
        assertFalse(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = true,
                wasConnected = false,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.MISSED,
                ringDurationMillis = 10_000L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )
        assertFalse(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.REJECTED,
                ringDurationMillis = 5_000L,
                isPrivateDial = true,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )
        assertFalse(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.REJECTED,
                ringDurationMillis = 5_000L,
                isPrivateDial = false,
                isGuestMode = true,
                featureEnabled = true,
            ),
        )
        assertFalse(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.REJECTED,
                ringDurationMillis = 5_000L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = false,
            ),
        )
        assertFalse(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "112",
                disconnectCauseCode = DisconnectCause.REMOTE,
                ringDurationMillis = 5_000L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )
        assertFalse(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "*#06#",
                disconnectCauseCode = DisconnectCause.REMOTE,
                ringDurationMillis = 5_000L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )
        assertFalse(
            UnansweredOutgoingNotePolicy.shouldPromptForUnansweredOutgoing(
                wasIncoming = false,
                wasConnected = false,
                rawNumber = "+919820011223",
                disconnectCauseCode = DisconnectCause.CANCELED,
                ringDurationMillis = 5_000L,
                isPrivateDial = false,
                isGuestMode = false,
                featureEnabled = true,
            ),
        )
    }

    @Test
    fun noteFormatter_formatsExactCallDateAndTimePrefixWithoutDoublePrefixing() {
        val zone = ZoneId.of("Asia/Kolkata")
        val millis = ZonedDateTime.of(2026, 12, 9, 10, 11, 0, 0, zone).toInstant().toEpochMilli()
        val prefix = UnansweredCallNoteFormatter.formatPrefix(millis, zone)
        assertEquals("[Re. my call on 09122026 : 1011] => ", prefix)

        val formatted = UnansweredCallNoteFormatter.formatOutgoingNote(
            noteBody = "  Call me back when free  ",
            callStartedAtMillis = millis,
            zoneId = zone,
        )
        assertEquals("[Re. my call on 09122026 : 1011] => Call me back when free", formatted)

        // Calling again does not double-prefix
        assertEquals(
            formatted,
            UnansweredCallNoteFormatter.formatOutgoingNote(formatted, millis, zone),
        )
        assertEquals("", UnansweredCallNoteFormatter.formatOutgoingNote("   ", millis, zone))
    }

    @Test
    fun smartSmsLengthAnalyzer_normalizesSmartPunctuationAndCalculatesGsm7VsUnicodeAndTrims() {
        // Smart quotes/em-dash should normalize to GSM-7 so capacity stays 160 instead of 70!
        val withSmartQuotes = "[Re. my call on 09122026 : 1011] => Don\u2019t worry \u2014 I\u2019ll call \u201Clater\u201D\u2026"
        val analysis = SmartSmsLengthAnalyzer.analyze(withSmartQuotes)
        assertEquals(SmartSmsEncoding.GSM_7, analysis.encoding)
        assertEquals(1, analysis.partsCount)
        assertEquals(160, analysis.singlePartLimit)
        assertTrue(analysis.normalizedPunctuationCount >= 5)
        assertFalse(analysis.normalizedText.contains('\u2019'))
        assertFalse(analysis.isLongSms)

        // GSM-7 extended chars '[' and ']' cost 2 septets each:
        // "[Re. my call on 09122026 : 1011] => " is 36 chars + 2 extra septets for [ and ] = 38 septets.
        val prefixOnly = "[Re. my call on 09122026 : 1011] => "
        val prefixAnalysis = SmartSmsLengthAnalyzer.analyze(prefixOnly)
        assertEquals(SmartSmsEncoding.GSM_7, prefixAnalysis.encoding)
        assertEquals(38, prefixAnalysis.codeUnitCount)

        // Very long GSM-7 message (> 4 parts = > 612 septets) flags isLongSms and trims cleanly to 1 SMS
        val longBody = List(130) { "please" }.joinToString(" ")
        val fullLong = prefixOnly + longBody
        val longAnalysis = SmartSmsLengthAnalyzer.analyze(fullLong)
        assertTrue(longAnalysis.partsCount > 4)
        assertTrue(longAnalysis.isLongSms)

        val trimmed = SmartSmsLengthAnalyzer.trimToSingleSms(fullLong)
        assertTrue(trimmed.startsWith(prefixOnly))
        assertTrue(trimmed.endsWith("..."))
        assertEquals(1, SmartSmsLengthAnalyzer.analyze(trimmed).partsCount)

        // Emoji forces Unicode (70 single / 67 multipart)
        val unicodeText = "$prefixOnly Call me back when you get a chance please thank you! \uD83D\uDCDE"
        val unicodeAnalysis = SmartSmsLengthAnalyzer.analyze(unicodeText)
        assertEquals(SmartSmsEncoding.UNICODE, unicodeAnalysis.encoding)
        assertEquals(70, unicodeAnalysis.singlePartLimit)
        assertEquals(2, unicodeAnalysis.partsCount)
        val unicodeTrimmed = SmartSmsLengthAnalyzer.trimToSingleSms(unicodeText)
        assertEquals(1, SmartSmsLengthAnalyzer.analyze(unicodeTrimmed).partsCount)
    }

    @Test
    fun unansweredOverlay_pillEditAndChannelFlow_defaultsSmsOnWhatsAppOffAndHandlesLongSms() {
        val zone = ZoneId.systemDefault()
        val callMillis = ZonedDateTime.of(2026, 12, 9, 10, 11, 0, 0, zone).toInstant().toEpochMilli()
        val prompt = UnansweredOutgoingNotePrompt(
            sessionId = "s-101",
            number = "+919820011223",
            displayName = "Aarav",
            callStartedAtMillis = callMillis,
            endedAtMillis = callMillis + 8_000L,
            disconnectCauseCode = DisconnectCause.REJECTED,
            simLabel = "Jio 5G",
        )

        var phase by mutableStateOf(UnansweredNoteFlowPhase.PILL_COUNTDOWN)
        var draft by mutableStateOf("")
        var sendSms by mutableStateOf(true)
        var sendWhatsApp by mutableStateOf(false)
        var pillTapped = false
        var confirmTapped = false
        var cancelled = false

        composeRule.setContent {
            MyPhoneTheme {
                UnansweredCallNoteOverlay(
                    prompt = prompt,
                    phase = phase,
                    draftText = draft,
                    sendSms = sendSms,
                    sendWhatsApp = sendWhatsApp,
                    defaultCountryIso = "IN",
                    onDraftTextChange = { draft = it },
                    onSendSmsChange = { sendSms = it },
                    onSendWhatsAppChange = { sendWhatsApp = it },
                    onTapSendNotePill = {
                        pillTapped = true
                        draft = "Running 10 mins late"
                        phase = UnansweredNoteFlowPhase.EDIT_NOTE
                    },
                    onRedictate = {},
                    onProceedToChannels = { phase = UnansweredNoteFlowPhase.CHOOSE_CHANNEL },
                    onBackToEdit = { phase = UnansweredNoteFlowPhase.EDIT_NOTE },
                    onConfirmSend = { confirmTapped = true },
                    onCancelAll = { cancelled = true },
                )
            }
        }

        // 1. Pill is visible and tapping it advances to Edit Note
        composeRule.onNodeWithTag("unanswered_send_note_pill").assertIsDisplayed()
        composeRule.onNodeWithText("Send a note").performClick()
        assertTrue(pillTapped)

        // 2. Edit dialog shows dictated text and Next advances to channel selector
        composeRule.onNodeWithTag("unanswered_note_edit_input").assertIsDisplayed()
        composeRule.onNodeWithTag("unanswered_note_edit_next").assertIsEnabled().performClick()

        // 3. Channel dialog shows exact prefixed message, SMS ON by default, WhatsApp OFF by default
        composeRule.onNodeWithText("[Re. my call on 09122026 : 1011] => Running 10 mins late").assertIsDisplayed()
        assertTrue(sendSms)
        assertFalse(sendWhatsApp)

        // Enable WhatsApp too (both selected) and tap OK
        composeRule.onNodeWithTag("unanswered_note_channel_whatsapp").performClick()
        assertTrue(sendSms)
        assertTrue(sendWhatsApp)
        composeRule.onNodeWithTag("unanswered_note_channel_ok").assertIsEnabled().performClick()
        assertTrue(confirmTapped)

        // Unchecking both disables OK
        composeRule.onNodeWithTag("unanswered_note_channel_sms").performClick()
        composeRule.onNodeWithTag("unanswered_note_channel_whatsapp").performClick()
        composeRule.onNodeWithTag("unanswered_note_channel_ok").assertIsNotEnabled()

        // Long SMS warning appears for > 4 SMS parts and "Switch to WhatsApp" switches channels
        draft = List(130) { "important" }.joinToString(" ")
        sendSms = true
        sendWhatsApp = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unanswered_note_long_sms_warning").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("unanswered_note_switch_whatsapp").performScrollTo().performClick()
        assertFalse(sendSms)
        assertTrue(sendWhatsApp)

        // Cancel works at any time
        composeRule.onNodeWithTag("unanswered_note_channel_cancel").performClick()
        assertTrue(cancelled)
    }

    @Test
    fun unansweredOverlay_pillAutoDismissesAfterTwoSecondsWhenUntouched() {
        val prompt = UnansweredOutgoingNotePrompt(
            sessionId = "s-auto-dismiss",
            number = "+919820011223",
            displayName = "Aarav",
            callStartedAtMillis = 1_765_255_260_000L,
            endedAtMillis = 1_765_255_266_000L,
            disconnectCauseCode = DisconnectCause.MISSED,
        )
        var dismissed = false
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MyPhoneTheme {
                UnansweredCallNoteOverlay(
                    prompt = prompt,
                    phase = UnansweredNoteFlowPhase.PILL_COUNTDOWN,
                    draftText = "",
                    sendSms = true,
                    sendWhatsApp = false,
                    defaultCountryIso = "IN",
                    onDraftTextChange = {},
                    onSendSmsChange = {},
                    onSendWhatsAppChange = {},
                    onTapSendNotePill = {},
                    onRedictate = {},
                    onProceedToChannels = {},
                    onBackToEdit = {},
                    onConfirmSend = {},
                    onCancelAll = { dismissed = true },
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(1_000L)
        assertFalse(dismissed)
        composeRule.mainClock.advanceTimeBy(1_100L)
        composeRule.waitForIdle()
        assertTrue(dismissed)
    }

    // -------------------------------------------------------------------------
    // Feature 2: Optional Contacts Sync with Phone / Google Contacts
    // -------------------------------------------------------------------------

    @Test
    fun contactsRepository_strictIsolationWhenSyncOff_andGoogleAccountWriteAndMigrationWhenSyncOn() {
        val fakeProvider = FakeContactsContractProvider()
        Robolectric.buildContentProvider(FakeContactsContractProvider::class.java)
            .create(ContactsContract.AUTHORITY)
        // Register our test instance directly so we can inspect inserts/queries
        ShadowProviderRegistry.active = fakeProvider
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
        )

        val repo = ContactsRepository(context = app, dbHelper = dbHelper)

        // 1. Sync ON (default): sees Google system contact + discovers Google account (filtering WhatsApp)
        assertTrue(repo.isSyncEnabled())
        assertTrue(repo.contactsFlow.value.any { it.displayName == "Google Alice" })
        assertTrue(repo.isSavedPhoneNumber("+919800000001"))
        assertEquals("Google Alice", repo.lookupDisplayName("+919800000001"))

        val accounts = repo.discoverSystemContactAccounts()
        assertEquals(1, accounts.size)
        assertEquals("alice@gmail.com", accounts.first().accountName)
        assertEquals(ContactsRepository.GOOGLE_ACCOUNT_TYPE, accounts.first().accountType)
        assertTrue(accounts.first().isGoogleAccount)

        // Auto target resolves to Google account
        assertEquals("alice@gmail.com" to ContactsRepository.GOOGLE_ACCOUNT_TYPE, repo.resolveTargetSyncAccount(accounts))

        // Saving a permanent contact writes directly to the Google account (not account=null!)
        assertTrue(repo.saveContact(displayName = "New Google Bob", phoneNumber = "+919811112222"))
        assertNotNull(fakeProvider.lastInsertedAccountName)
        assertEquals("alice@gmail.com", fakeProvider.lastInsertedAccountName)
        assertEquals(ContactsRepository.GOOGLE_ACCOUNT_TYPE, fakeProvider.lastInsertedAccountType)

        // Saving a Temporary (TTL) contact ALWAYS stays local-only even when Sync is ON
        val futureExpiry = System.currentTimeMillis() + 86_400_000L
        fakeProvider.lastInsertedAccountName = null
        assertTrue(
            repo.saveContact(
                displayName = "Temp Delivery Guy",
                phoneNumber = "+919833334444",
                expiresAtMillis = futureExpiry,
            ),
        )
        assertNull(fakeProvider.lastInsertedAccountName)
        assertTrue(repo.contactsFlow.value.any { it.displayName == "Temp Delivery Guy" && it.isLocalOnly })

        // 2. Toggle Sync OFF -> STRICT ISOLATION: system contacts vanish from list AND Caller ID lookup!
        repo.setSyncConfig(enabled = false)
        assertFalse(repo.isSyncEnabled())
        assertFalse(repo.contactsFlow.value.any { it.displayName == "Google Alice" })
        assertFalse(repo.isSavedPhoneNumber("+919800000001"))
        assertNull(repo.lookupDisplayName("+919800000001"))
        assertNull(repo.lookupContactByNumber("+919800000001"))

        // Creating a contact while Sync is OFF stores it strictly in local_contacts
        assertTrue(repo.saveContact(displayName = "Private Local Priya", phoneNumber = "+919844445555"))
        assertTrue(repo.contactsFlow.value.any { it.displayName == "Private Local Priya" && it.isLocalOnly })
        assertEquals("Private Local Priya", repo.lookupDisplayName("+919844445555"))

        // 3. Re-enable Sync ON and run 1-tap migration: moves permanent local contact to Google, keeps TTL local!
        repo.setSyncConfig(enabled = true)
        assertEquals(1, repo.syncStatusFlow.value.permanentLocalCount)
        val migration = repo.migratePermanentLocalContactsToSystem()
        assertEquals(1, migration.migratedCount)
        assertEquals(0, migration.skippedDuplicateCount)
        assertEquals(0, migration.failedCount)
        assertEquals("alice@gmail.com", fakeProvider.lastInsertedAccountName)
        // Temporary contact remains untouched in local_contacts
        assertTrue(repo.getLocalContactsSnapshot().any { it.displayName == "Temp Delivery Guy" })
        assertFalse(repo.getLocalContactsSnapshot().any { it.displayName == "Private Local Priya" })

        // 4. Device-only override resolves target account to (null, null)
        repo.setSyncConfig(
            enabled = true,
            accountName = ContactsRepository.DEVICE_ONLY_ACCOUNT_SENTINEL,
            accountType = "",
        )
        assertEquals(null to null, repo.resolveTargetSyncAccount(accounts))
        ShadowProviderRegistry.active = null
    }

    @Test
    fun settingsAndVaultBackup_persistNewUnansweredNoteAndContactsSyncFields() = runBlocking {
        val settingsRepo = app.container.settingsRepository
        val vaultRepo = app.container.vaultBackupRepository
        try {
            settingsRepo.setUnansweredCallSendNoteEnabled(false)
            settingsRepo.setVoiceDictationLanguageTag("hi-IN")
            settingsRepo.setContactsSyncEnabled(false)
            settingsRepo.setContactsSyncAccount("work@gmail.com", ContactsRepository.GOOGLE_ACCOUNT_TYPE)

            val snap = settingsRepo.readSnapshotBlocking()
            assertFalse(snap.unansweredCallSendNoteEnabled)
            assertEquals("hi-IN", snap.voiceDictationLanguageTag)
            assertFalse(snap.contactsSyncEnabled)
            assertEquals("work@gmail.com", snap.contactsSyncAccountName)
            assertEquals(ContactsRepository.GOOGLE_ACCOUNT_TYPE, snap.contactsSyncAccountType)

            val json = vaultRepo.exportVaultJson()
            // Flip back to defaults then restore from Vault JSON
            settingsRepo.setUnansweredCallSendNoteEnabled(true)
            settingsRepo.setVoiceDictationLanguageTag(AppSettings.DEFAULT_VOICE_DICTATION_LANGUAGE)
            settingsRepo.setContactsSyncEnabled(true)
            settingsRepo.setContactsSyncAccount("", "")

            vaultRepo.importVaultJson(json)
            val restored = settingsRepo.readSnapshotBlocking()
            assertFalse(restored.unansweredCallSendNoteEnabled)
            assertEquals("hi-IN", restored.voiceDictationLanguageTag)
            assertFalse(restored.contactsSyncEnabled)
            assertEquals("work@gmail.com", restored.contactsSyncAccountName)
            assertEquals(ContactsRepository.GOOGLE_ACCOUNT_TYPE, restored.contactsSyncAccountType)
        } finally {
            settingsRepo.setUnansweredCallSendNoteEnabled(true)
            settingsRepo.setVoiceDictationLanguageTag(AppSettings.DEFAULT_VOICE_DICTATION_LANGUAGE)
            settingsRepo.setContactsSyncEnabled(true)
            settingsRepo.setContactsSyncAccount("", "")
        }
    }

    @Test
    fun voiceDictationLanguage_defaultsToIndiaEnglish_andBuildsRecognizerIntentProperly() {
        assertEquals("en-IN", AppSettings.DEFAULT_VOICE_DICTATION_LANGUAGE)
        assertEquals("English (India) · en-IN", WorkspaceActionsHelper.resolveVoiceDictationLanguageLabel("en-IN"))
        assertEquals("EN-IN", WorkspaceActionsHelper.resolveVoiceDictationShortCode("en-IN"))
        assertEquals("Auto", WorkspaceActionsHelper.resolveVoiceDictationShortCode(""))

        val defaultIntent = WorkspaceActionsHelper.buildDictateNoteIntent("Speak note")
        assertEquals("en-IN", defaultIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertEquals("en-IN", defaultIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE))

        val hindiIntent = WorkspaceActionsHelper.buildDictateNoteIntent("Speak note", "hi-IN")
        assertEquals("hi-IN", hindiIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertEquals("hi-IN", hindiIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE))

        val systemIntent = WorkspaceActionsHelper.buildDictateNoteIntent("Speak note", "")
        assertNull(systemIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertNull(systemIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE))

        assertTrue(WorkspaceActionsHelper.isValidBcp47Tag("en-IN"))
        assertTrue(WorkspaceActionsHelper.isValidBcp47Tag("ml-IN"))
        assertTrue(WorkspaceActionsHelper.isValidBcp47Tag(""))
        assertFalse(WorkspaceActionsHelper.isValidBcp47Tag("english India!"))
    }

    @Test
    fun editNoteDialog_keepsRedictateHorizontalWithLongSmsCounter_andSupportsClearAndLanguageSwitch() {
        val prompt = UnansweredOutgoingNotePrompt(
            sessionId = "s-polish",
            number = "+919820011223",
            displayName = "Khushnaz",
            callStartedAtMillis = 1_765_258_260_000L,
            endedAtMillis = 1_765_258_266_000L,
            disconnectCauseCode = DisconnectCause.MISSED,
        )
        var draft by mutableStateOf(
            "hello hello this is good this is good this is good this is good this is great I want you to listen carefully",
        )
        var selectedLang by mutableStateOf("en-IN")
        var redictateCount = 0

        composeRule.setContent {
            MyPhoneTheme {
                UnansweredCallNoteOverlay(
                    prompt = prompt,
                    phase = UnansweredNoteFlowPhase.EDIT_NOTE,
                    draftText = draft,
                    sendSms = true,
                    sendWhatsApp = false,
                    defaultCountryIso = "IN",
                    onDraftTextChange = { draft = it },
                    onSendSmsChange = {},
                    onSendWhatsAppChange = {},
                    onTapSendNotePill = {},
                    onRedictate = {
                        redictateCount++
                        draft = "Fresh replacement note"
                    },
                    onProceedToChannels = {},
                    onBackToEdit = {},
                    onConfirmSend = {},
                    onCancelAll = {},
                    voiceDictationLanguageTag = selectedLang,
                    onSelectVoiceDictationLanguage = { selectedLang = it },
                )
            }
        }

        // Re-dictate button must stay horizontal (wider than tall), never wrapped vertically!
        val redictateBounds = composeRule
            .onNodeWithTag("unanswered_note_redictate_button")
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val widthDp = redictateBounds.right - redictateBounds.left
        val heightDp = redictateBounds.bottom - redictateBounds.top
        assertTrue(
            "Expected horizontal Re-dictate pill (width=$widthDp > height=$heightDp)",
            widthDp > heightDp * 2f,
        )

        // Language chip shows EN-IN and lets user switch on the fly to Hindi (HI-IN)
        composeRule.onNodeWithTag("unanswered_note_language_chip").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("voice_lang_option_hi-in").performScrollTo().performClick()
        assertEquals("hi-IN", selectedLang)
        composeRule.onNodeWithText("HI-IN").assertIsDisplayed()

        // Re-dictate replaces text
        composeRule.onNodeWithTag("unanswered_note_redictate_button").performScrollTo().performClick()
        assertEquals(1, redictateCount)
        assertEquals("Fresh replacement note", draft)

        // Clear empties draft and disables Next
        composeRule.onNodeWithTag("unanswered_note_clear_button").performScrollTo().performClick()
        assertEquals("", draft)
        composeRule.onNodeWithTag("unanswered_note_edit_next").assertIsNotEnabled()
    }

    @Test
    fun contactsSyncUi_statusBarAndDialogRenderAndToggleCleanly() {
        var syncEnabled by mutableStateOf(true)
        var selectedName by mutableStateOf("")
        var selectedType by mutableStateOf("")
        var migratedCalled = false

        val googleAcc = SyncContactAccount(
            accountName = "me@gmail.com",
            accountType = ContactsRepository.GOOGLE_ACCOUNT_TYPE,
            displayLabel = "Google · me@gmail.com",
            contactCount = 42,
            isGoogleAccount = true,
        )

        composeRule.setContent {
            val status = ContactsSyncStatus(
                enabled = syncEnabled,
                hasReadPermission = true,
                hasWritePermission = true,
                availableAccounts = listOf(googleAcc),
                activeAccountName = if (syncEnabled) "me@gmail.com" else null,
                activeAccountType = if (syncEnabled) ContactsRepository.GOOGLE_ACCOUNT_TYPE else null,
                activeAccountLabel = if (syncEnabled) "Google · me@gmail.com" else "Off (local only)",
                permanentLocalCount = 2,
                systemContactsCount = 42,
            )
            MyPhoneTheme {
                ContactsSyncDialog(
                    syncStatus = status,
                    selectedAccountName = selectedName,
                    selectedAccountType = selectedType,
                    onToggleSync = { syncEnabled = it },
                    onSelectAccount = { name, type ->
                        selectedName = name
                        selectedType = type
                    },
                    onSyncNow = {},
                    onMigrateLocalContacts = {
                        migratedCalled = true
                        LocalContactsMigrationResult(2, 0, 0)
                    },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("contacts_sync_dialog_switch").assertIsOn()
        composeRule.onNodeWithTag("contacts_sync_account_me@gmail.com").performClick()
        assertEquals("me@gmail.com", selectedName)
        assertEquals(ContactsRepository.GOOGLE_ACCOUNT_TYPE, selectedType)

        composeRule.onNodeWithTag("contacts_sync_migrate_button").performScrollTo().performClick()
        assertTrue(migratedCalled)

        composeRule.onNodeWithTag("contacts_sync_dialog_switch").performScrollTo().performClick()
        assertFalse(syncEnabled)
        composeRule.onNodeWithTag("contacts_sync_dialog_switch").assertIsOff()
    }

    // -------------------------------------------------------------------------
    // Lightweight in-memory ContactsContract ContentProvider for Robolectric tests
    // -------------------------------------------------------------------------

    private object ShadowProviderRegistry {
        var active: FakeContactsContractProvider? = null
    }

    class FakeContactsContractProvider : ContentProvider() {
        var lastInsertedAccountName: String? = null
        var lastInsertedAccountType: String? = null
        private val systemPhoneRows = mutableListOf(
            arrayOf<Any?>(1L, "Google Alice", "+919800000001", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, 0, null, "lk1", 0),
        )

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? {
            val delegate = ShadowProviderRegistry.active ?: this
            return delegate.handleQuery(uri, projection)
        }

        private fun handleQuery(uri: Uri, projection: Array<out String>?): Cursor? {
            return when {
                uri.toString().startsWith(ContactsContract.CommonDataKinds.Phone.CONTENT_URI.toString()) -> {
                    val cols = projection ?: arrayOf(
                        ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        ContactsContract.CommonDataKinds.Phone.LABEL,
                        ContactsContract.CommonDataKinds.Phone.STARRED,
                        ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
                        ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                        ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
                    )
                    MatrixCursor(cols).apply {
                        systemPhoneRows.forEach { addRow(it) }
                    }
                }
                uri.toString().startsWith(ContactsContract.RawContacts.CONTENT_URI.toString()) -> {
                    MatrixCursor(
                        arrayOf(
                            ContactsContract.RawContacts.ACCOUNT_NAME,
                            ContactsContract.RawContacts.ACCOUNT_TYPE,
                        ),
                    ).apply {
                        addRow(arrayOf("alice@gmail.com", ContactsRepository.GOOGLE_ACCOUNT_TYPE))
                        addRow(arrayOf("alice@gmail.com", ContactsRepository.GOOGLE_ACCOUNT_TYPE))
                        // Read-only third-party account that MUST be filtered out
                        addRow(arrayOf("WhatsApp", "com.whatsapp"))
                    }
                }
                uri.toString().startsWith(ContactsContract.PhoneLookup.CONTENT_FILTER_URI.toString()) -> {
                    val target = uri.lastPathSegment.orEmpty()
                    val matched = systemPhoneRows.firstOrNull { (it[2] as? String) == target }
                    val cols = projection ?: arrayOf(ContactsContract.PhoneLookup._ID)
                    MatrixCursor(cols).apply {
                        if (matched != null) {
                            if (cols.firstOrNull() == ContactsContract.PhoneLookup.DISPLAY_NAME) {
                                addRow(arrayOf(matched[1]))
                            } else {
                                addRow(arrayOf(matched[0]))
                            }
                        }
                    }
                }
                else -> MatrixCursor(projection ?: arrayOf("_id"))
            }
        }

        override fun applyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> {
            val delegate = ShadowProviderRegistry.active ?: this
            return delegate.handleApplyBatch(operations)
        }

        private fun handleApplyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> {
            var insertedName = ""
            var insertedPhone = ""
            for (op in operations) {
                if (op.uri == ContactsContract.RawContacts.CONTENT_URI) {
                    // Inspect resolved values via reflection-free apply through insert
                    val values = extractValues(op)
                    lastInsertedAccountName = values?.getAsString(ContactsContract.RawContacts.ACCOUNT_NAME)
                    lastInsertedAccountType = values?.getAsString(ContactsContract.RawContacts.ACCOUNT_TYPE)
                } else if (op.uri == ContactsContract.Data.CONTENT_URI) {
                    val values = extractValues(op)
                    val mime = values?.getAsString(ContactsContract.Data.MIMETYPE)
                    if (mime == ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE) {
                        insertedName = values.getAsString(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME).orEmpty()
                    } else if (mime == ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE) {
                        insertedPhone = values.getAsString(ContactsContract.CommonDataKinds.Phone.NUMBER).orEmpty()
                    }
                }
            }
            if (insertedName.isNotEmpty() && insertedPhone.isNotEmpty()) {
                val nextId = (systemPhoneRows.size + 1).toLong()
                systemPhoneRows.add(
                    arrayOf(nextId, insertedName, insertedPhone, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null, 0, null, "lk$nextId", 0),
                )
            }
            return Array(operations.size) { ContentProviderResult(Uri.withAppendedPath(ContactsContract.RawContacts.CONTENT_URI, "1")) }
        }

        private fun extractValues(op: ContentProviderOperation): ContentValues? {
            return runCatching {
                op.resolveValueBackReferences(arrayOf(), 0)
            }.getOrNull()
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = uri
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
