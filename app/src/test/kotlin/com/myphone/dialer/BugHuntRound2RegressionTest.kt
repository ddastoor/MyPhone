package com.myphone.dialer

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallbackReminderRecurrence
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.TempAllowlistEntry
import com.myphone.dialer.data.TempAllowlistRepository
import com.myphone.dialer.data.VaultQuickSnippetDto
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.blocking.WildcardPhoneMatcher
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallInsightsCalculator
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.export.CallLogCsvExporter
import com.myphone.dialer.domain.export.VCardCodec
import com.myphone.dialer.domain.search.NumberSearchMatcher
import com.myphone.dialer.domain.search.SearchableContact
import com.myphone.dialer.domain.search.T9DialerSearchEngine
import com.myphone.dialer.domain.spam.SpamReputationRecord
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.telecom.CallbackReminderReceiver
import com.myphone.dialer.ui.ExternalActivityLaunchTracker
import com.myphone.dialer.ui.settings.SettingsSearchKeywords
import com.myphone.dialer.ui.settings.matchesSettingsSection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Regression tests for the second bug-hunt sweep (backup/restore, search, reminders, in-call).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BugHuntRound2RegressionTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `temporary block rules stay temporary through export and import`() = runBlocking {
        val db = AppDatabaseHelper(context, dbName = null)
        try {
            val repo = BlockedNumbersRepository(context, db, SettingsRepository(context))
            val now = System.currentTimeMillis()
            val inOneHour = now + 3_600_000L
            repo.addRule("+919811112222", "Pushy seller", expiresAtMillis = inOneHour)
            repo.addRule("+919833334444", "Old", expiresAtMillis = now - 1_000L)
            repo.addRule("+919855556666", "Permanent")

            val json = repo.exportRulesJson()
            assertFalse("Expired temporary blocks are not exported", json.contains("+919833334444"))

            repo.getRulesSnapshot().forEach { repo.deleteRule(it.id) }
            val result = repo.importRulesJson(json)
            assertEquals(2, result.imported)

            val temp = repo.getRulesSnapshot().single { it.rawPattern == "+919811112222" }
            assertEquals(inOneHour, temp.expiresAtMillis)
            assertNull(repo.getRulesSnapshot().single { it.rawPattern == "+919855556666" }.expiresAtMillis)
        } finally {
            db.close()
        }
    }

    @Test
    fun `vault merge keeps a newer local not-spam verdict instead of the backup's older spam report`() {
        val db = AppDatabaseHelper(context, dbName = null)
        try {
            val repo = SpamReputationRepository(db, SettingsRepository(context))
            val backupTime = 1_700_000_000_000L
            repo.restoreReputations(
                listOf(
                    SpamReputationRecord(
                        phoneKey = "+919800000001",
                        displayNumber = "+919800000001",
                        verdict = SpamVerdict.VERIFIED_SAFE,
                        updatedAtMillis = backupTime + 60_000L,
                    ),
                ),
            )
            val restored = repo.restoreReputations(
                listOf(
                    SpamReputationRecord(
                        phoneKey = "+919800000001",
                        displayNumber = "+919800000001",
                        verdict = SpamVerdict.USER_REPORTED_SPAM,
                        updatedAtMillis = backupTime,
                    ),
                ),
            )
            assertEquals(0, restored)
            assertEquals(SpamVerdict.VERIFIED_SAFE, repo.reputationFlow.value["+919800000001"]?.verdict)
        } finally {
            db.close()
        }
    }

    @Test
    fun `a backup file cannot restore a catch-all or week-long VIP pass`() {
        val db = AppDatabaseHelper(context, dbName = null)
        try {
            val now = 1_750_000_000_000L
            val repo = TempAllowlistRepository(db, nowProvider = { now })
            fun entry(pattern: String, expires: Long) = TempAllowlistEntry(
                rawPattern = pattern,
                normalizedPattern = "",
                kind = RuleKind.EXACT,
                expiresAtMillis = expires,
                createdAtMillis = now,
            )
            assertEquals(0, repo.restoreEntries(listOf(entry("*", now + 9_000_000_000L)), nowMillis = now))
            assertEquals(1, repo.restoreEntries(listOf(entry("+919820011223", now + 7L * 86_400_000L)), nowMillis = now))
            val saved = repo.getAllActiveSnapshot(now).single()
            assertEquals(now + TempAllowlistRepository.MAX_PASS_DURATION_MILLIS, saved.expiresAtMillis)
        } finally {
            db.close()
        }
    }

    @Test
    fun `calls answered before the number was blocked still count as talk time and billable minutes`() {
        val answered = CallLogEntry(
            id = 1L,
            number = "+919811112222",
            cachedName = "Ex-client",
            type = CallDirectionType.BLOCKED,
            timestampMillis = 1_750_000_000_000L,
            durationSeconds = 600L,
            blockReasonLabel = "Blocked number",
            reclassifiedFromType = CallDirectionType.INCOMING,
        )
        val report = CallInsightsCalculator.compute(
            callLogs = listOf(answered),
            blockedLogs = emptyList(),
            contacts = emptyList(),
            defaultCountryIso = "IN",
        )
        assertEquals(1, report.totalCalls)
        assertEquals(600L, report.totalTalkSeconds)
        assertEquals(0, report.totalBlockedOrSpam)

        val csv = CallLogCsvExporter.exportCsv(listOf(answered), nowMillis = 1_750_000_100_000L)
        val row = csv.lines()[1]
        assertTrue(row, row.contains(",INCOMING,600,10,"))
    }

    @Test
    fun `restoring a backup does not duplicate a repeating reminder that has moved on`() {
        val db = AppDatabaseHelper(context, dbName = null)
        try {
            val repo = CallbackRemindersRepository(db)
            val created = 1_750_000_000_000L
            val local = repo.scheduleReminder(
                phoneNumber = "+919876543210",
                noteText = "Weekly check-in",
                remindAtMillis = created + 14L * 86_400_000L,
                defaultCountryIso = "IN",
                nowMillis = created,
                recurrence = CallbackReminderRecurrence.WEEKLY,
            )!!
            repo.restoreReminders(
                listOf(local.copy(id = 0L, remindAtMillis = created + 7L * 86_400_000L)),
            )
            assertEquals(1, repo.getAllRemindersSnapshot().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun `masked snippet values from a redacted backup are recognised`() {
        assertTrue(VaultQuickSnippetDto(label = "GSTIN", value = "masked", redacted = true).isMaskedValue())
        assertTrue(VaultQuickSnippetDto(label = "GSTIN", value = "••••1234", sensitive = true).isMaskedValue())
        assertFalse(VaultQuickSnippetDto(label = "GSTIN", value = "27AAPFU0939F1ZV", sensitive = true).isMaskedValue())
    }

    @Test
    fun `number search matches with or without country code and trunk zero`() {
        assertTrue(NumberSearchMatcher.matches("022 2345 6789", "+912223456789"))
        assertTrue(NumberSearchMatcher.matches("+91 98765 43210", "09876543210"))
        assertTrue(NumberSearchMatcher.matches("09876543210", "+91 98765 43210"))
        assertFalse("A lone 0 is not a national number", NumberSearchMatcher.matches("0", "+919876543211"))

        val contacts = listOf(
            SearchableContact(id = 1L, displayName = "José Pereira", phoneNumbers = listOf("+912223456789")),
        )
        assertEquals(1, T9DialerSearchEngine.filterContactsByText("jose", contacts).size)
        assertEquals(1, T9DialerSearchEngine.filterContactsByText("022 2345 6789", contacts).size)
        assertEquals(1, T9DialerSearchEngine.search("02223456789", contacts).size)
        assertTrue("USSD codes match no contact", T9DialerSearchEngine.search("*123#", contacts).isEmpty())
    }

    @Test
    fun `settings search finds rows by their titles and hyphenated words`() {
        val sections = listOf(
            "Call screening & blocking" to SettingsSearchKeywords.SCREENING,
            "Display options" to SettingsSearchKeywords.DISPLAY,
            "Sounds & calling" to SettingsSearchKeywords.SOUNDS,
            "Device & background reliability" to SettingsSearchKeywords.DEVICE,
            "Insights & Vault backup" to SettingsSearchKeywords.INSIGHTS_VAULT,
            "Privacy & Guest Lock" to SettingsSearchKeywords.PRIVACY,
            "Daily Digest & Safe Exit" to SettingsSearchKeywords.DIGEST_SAFE_EXIT,
            "Payments & contact hygiene" to SettingsSearchKeywords.PAYMENTS_HYGIENE,
            "VIP & call priority" to SettingsSearchKeywords.VIP,
            "About" to SettingsSearchKeywords.ABOUT,
        )
        for (query in listOf(
            "blocked numbers", "voicemail number", "spam protection", "haptic feedback",
            "breakthrough", "dual-sim", "suspected",
        )) {
            assertTrue(query, sections.any { (title, keywords) -> matchesSettingsSection(title, keywords, query) })
        }
        assertFalse(sections.any { (title, keywords) -> matchesSettingsSection(title, keywords, "zebra") })
    }

    @Test
    fun `vCard 2_1 quoted-printable names and vCard 4 tel URIs are decoded`() {
        val card = """
            BEGIN:VCARD
            VERSION:2.1
            FN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:=E0=A4=B0=E0=A4=BE=E0=A4=AE =E0=A4=B6=
            =E0=A4=B0=E0=A5=8D=E0=A4=AE=E0=A4=BE
            TEL;CELL:+91 98765 43210
            END:VCARD
            BEGIN:VCARD
            VERSION:4.0
            FN:Ana
            TEL;VALUE=uri;TYPE=cell:tel:+1-555-0100
            END:VCARD
        """.trimIndent()
        val parsed = VCardCodec.parseVCards(card)
        assertEquals(2, parsed.size)
        assertEquals("राम शर्मा", parsed[0].displayName)
        assertEquals("+1-555-0100", parsed[1].phones.single().number)
    }

    @Test
    fun `country wildcards match and home numbers stay local while roaming`() {
        assertTrue(WildcardPhoneMatcher.matchesPhoneNumber("92*", "+923001234567", defaultCountryIso = "IN"))
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("140*", "+14045551234", defaultCountryIso = "IN"))
        assertTrue(
            WildcardPhoneMatcher.matchesPhoneNumber(
                "1800*",
                "+18005551234",
                defaultCountryIso = "GB",
                homeCountryIso = "US",
            ),
        )
    }

    @Test
    fun `an alarm for a reminder occurrence already handled at start-up does not alert or advance again`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val repo = app.container.callbackRemindersRepository
        val nm = app.getSystemService(NotificationManager::class.java)
        val now = System.currentTimeMillis()
        val reminder = repo.scheduleReminder(
            phoneNumber = "+919876543210",
            displayName = "Daily standup",
            remindAtMillis = now + 86_400_000L,
            defaultCountryIso = "IN",
            recurrence = CallbackReminderRecurrence.DAILY,
        )!!
        try {
            CallbackReminderReceiver().onReceive(
                app,
                Intent(app, CallbackReminderReceiver::class.java).apply {
                    action = CallbackReminderReceiver.ACTION_TRIGGER_REMINDER
                    putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
                    // The alarm was set for yesterday's occurrence; the start-up sync already moved on.
                    putExtra(CallbackReminderReceiver.EXTRA_REMIND_AT_MILLIS, reminder.remindAtMillis - 86_400_000L)
                },
            )
            assertTrue(shadowOf(nm).allNotifications.none { it.extras.getString("android.title")?.contains("Daily standup") == true })
            assertEquals(reminder.remindAtMillis, repo.getReminderById(reminder.id)?.remindAtMillis)
        } finally {
            repo.deleteReminder(reminder.id)
        }
    }

    @Test
    fun `a launch that never opened clears the external-launch mark`() {
        ExternalActivityLaunchTracker.markLaunched()
        assertTrue(ExternalActivityLaunchTracker.isLaunchInFlight())
        ExternalActivityLaunchTracker.clear()
        assertFalse(ExternalActivityLaunchTracker.isLaunchInFlight())
    }

    @Test
    fun `voicemail uses the number on the SIM unless the user set their own`() {
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.READ_PHONE_STATE)
        val tm = context.getSystemService(android.telephony.TelephonyManager::class.java)
        shadowOf(tm).setVoiceMailNumber("+919810000000")
        assertEquals("+919810000000", com.myphone.dialer.telecom.VoicemailNumberResolver.resolve(context, ""))
        assertEquals(
            "The old built-in Verizon default gives way to the SIM's number",
            "+919810000000",
            com.myphone.dialer.telecom.VoicemailNumberResolver.resolve(context, "*86"),
        )
        assertEquals("121", com.myphone.dialer.telecom.VoicemailNumberResolver.resolve(context, "121"))
        shadowOf(tm).setVoiceMailNumber(null)
        assertNull(com.myphone.dialer.telecom.VoicemailNumberResolver.resolve(context, ""))
    }

    @Test
    fun `SIM card contact accounts are never chosen for new contacts`() {
        assertTrue(com.myphone.dialer.data.ContactsRepository.isSimAccountType("vnd.sec.contact.sim"))
        assertTrue(com.myphone.dialer.data.ContactsRepository.isSimAccountType("com.android.contacts.sim2"))
        assertTrue(com.myphone.dialer.data.ContactsRepository.isSimAccountType("USIM Account"))
        assertFalse(com.myphone.dialer.data.ContactsRepository.isSimAccountType("com.google"))
        assertTrue(com.myphone.dialer.data.ContactsRepository.isDeviceLocalAccountType("vnd.sec.contact.phone"))
    }

    @Test
    fun `an SMS the phone fails to send posts a tap-to-send notification`() {
        val nm = context.getSystemService(NotificationManager::class.java)
        val before = shadowOf(nm).allNotifications.size
        val intent = Intent(context, com.myphone.dialer.telecom.SmsSentReceiver::class.java).apply {
            action = com.myphone.dialer.telecom.SmsSendReporter.ACTION_SMS_SENT_RESULT
            putExtra(com.myphone.dialer.telecom.SmsSendReporter.EXTRA_DESTINATION, "+919876543210")
            putExtra(com.myphone.dialer.telecom.SmsSendReporter.EXTRA_BODY, "In a meeting, will call back")
            putExtra(com.myphone.dialer.telecom.SmsSendReporter.EXTRA_SEND_ID, 424_242)
        }
        com.myphone.dialer.telecom.SmsSendReporter.onSendResult(context, android.app.Activity.RESULT_OK, intent)
        assertEquals(before, shadowOf(nm).allNotifications.size)
        com.myphone.dialer.telecom.SmsSendReporter.onSendResult(context, android.telephony.SmsManager.RESULT_ERROR_GENERIC_FAILURE, intent)
        com.myphone.dialer.telecom.SmsSendReporter.onSendResult(context, android.telephony.SmsManager.RESULT_ERROR_GENERIC_FAILURE, intent)
        assertEquals("One notification per failed message, not per part", before + 1, shadowOf(nm).allNotifications.size)
        assertTrue(
            shadowOf(nm).allNotifications.any {
                it.extras.getString("android.title")?.contains("wasn't sent") == true && it.contentIntent != null
            },
        )
    }
}
