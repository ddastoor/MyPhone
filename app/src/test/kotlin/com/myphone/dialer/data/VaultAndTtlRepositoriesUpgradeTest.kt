package com.myphone.dialer.data

import android.Manifest
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Build
import android.telecom.TelecomManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.R
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.telecom.CallbackReminderReceiver
import com.myphone.dialer.telecom.PhoneInCallService
import com.myphone.dialer.telecom.SimAccountOption
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultAndTtlRepositoriesUpgradeTest {

    private lateinit var context: Context
    private lateinit var dbName: String
    private lateinit var dbHelper: AppDatabaseHelper
    private lateinit var dsFile: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var spamRepo: SpamReputationRepository
    private lateinit var blockedRepo: BlockedNumbersRepository
    private lateinit var contactsRepo: ContactsRepository
    private lateinit var ivrRepo: IvrShortcutsRepository
    private lateinit var callNotesRepo: CallNotesRepository
    private lateinit var speedDialRepo: SpeedDialRepository
    private lateinit var preferredSimRepo: PreferredSimRepository
    private lateinit var callbackRemindersRepo: CallbackRemindersRepository
    private lateinit var stayInTouchRepo: StayInTouchRepository
    private var fakeNowMillis: Long = 1_700_000_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "test_vault_ttl_${System.nanoTime()}.db"
        dbHelper = AppDatabaseHelper(context, dbName = dbName)
        dsFile = File(context.filesDir, "test_vault_settings_${System.nanoTime()}.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create { dsFile }
        settingsRepo = SettingsRepository(context, dataStore)
        spamRepo = SpamReputationRepository(dbHelper, settingsRepo)
        blockedRepo = BlockedNumbersRepository(context, dbHelper, settingsRepo, spamRepo)
        contactsRepo = ContactsRepository(context, dbHelper) { fakeNowMillis }
        ivrRepo = IvrShortcutsRepository(dbHelper)
        callNotesRepo = CallNotesRepository(dbHelper)
        speedDialRepo = SpeedDialRepository(dbHelper)
        preferredSimRepo = PreferredSimRepository(dbHelper)
        callbackRemindersRepo = CallbackRemindersRepository(dbHelper) { fakeNowMillis }
        stayInTouchRepo = StayInTouchRepository(dbHelper) { fakeNowMillis }
    }

    @After
    fun tearDown() {
        dbHelper.close()
        context.deleteDatabase(dbName)
        dsFile.delete()
    }

    @Test
    fun `AppDatabaseHelper upgrades non-destructively from v3 to v4 preserving all rows including spam_reputation`() {
        val upgradeDbName = "test_v3_to_v4_${System.nanoTime()}.db"
        try {
            val v3Helper = object : SQLiteOpenHelper(context, upgradeDbName, null, 3) {
                override fun onCreate(db: SQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE block_rules (id INTEGER PRIMARY KEY AUTOINCREMENT, raw_pattern TEXT NOT NULL, normalized_pattern TEXT NOT NULL UNIQUE, kind TEXT NOT NULL, label TEXT NOT NULL DEFAULT '', enabled INTEGER NOT NULL DEFAULT 1, match_count INTEGER NOT NULL DEFAULT 0, created_at_millis INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE blocked_call_logs (id INTEGER PRIMARY KEY AUTOINCREMENT, raw_number TEXT NOT NULL, normalized_number TEXT NOT NULL, matched_rule_id INTEGER, matched_pattern TEXT, reason TEXT NOT NULL, timestamp_millis INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE local_contacts (id INTEGER PRIMARY KEY AUTOINCREMENT, display_name TEXT NOT NULL, phone_number TEXT NOT NULL, number_type TEXT NOT NULL DEFAULT 'Mobile', is_favorite INTEGER NOT NULL DEFAULT 0, email TEXT NOT NULL DEFAULT '', notes TEXT NOT NULL DEFAULT '', created_at_millis INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE local_call_logs (id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT NOT NULL, cached_name TEXT, call_type TEXT NOT NULL, timestamp_millis INTEGER NOT NULL, duration_seconds INTEGER NOT NULL DEFAULT 0, block_reason_label TEXT, sim_label TEXT)"
                    )
                    db.execSQL(
                        "CREATE TABLE local_voicemails (id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT NOT NULL, sender_name TEXT, timestamp_millis INTEGER NOT NULL, duration_seconds INTEGER NOT NULL DEFAULT 0, transcription TEXT NOT NULL DEFAULT '', is_read INTEGER NOT NULL DEFAULT 0)"
                    )
                    db.execSQL(
                        "CREATE TABLE ivr_shortcuts (id INTEGER PRIMARY KEY AUTOINCREMENT, phone_key TEXT NOT NULL, display_number TEXT NOT NULL, label TEXT NOT NULL, dtmf_sequence TEXT NOT NULL, sort_order INTEGER NOT NULL DEFAULT 0, created_at_millis INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE call_notes (id INTEGER PRIMARY KEY AUTOINCREMENT, call_log_id INTEGER, session_key TEXT, phone_key TEXT NOT NULL, display_number TEXT NOT NULL, note_text TEXT NOT NULL, call_timestamp_millis INTEGER NOT NULL, updated_at_millis INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE speed_dials (digit INTEGER PRIMARY KEY, phone_number TEXT NOT NULL, display_label TEXT NOT NULL DEFAULT '', updated_at_millis INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE preferred_sim_accounts (phone_key TEXT PRIMARY KEY, display_number TEXT NOT NULL, account_id TEXT NOT NULL, component_name TEXT NOT NULL, sim_label TEXT NOT NULL, updated_at_millis INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE spam_reputation (phone_key TEXT PRIMARY KEY, display_number TEXT NOT NULL, verdict TEXT NOT NULL, category TEXT NOT NULL DEFAULT 'NONE', reason TEXT NOT NULL DEFAULT '', report_count INTEGER NOT NULL DEFAULT 1, updated_at_millis INTEGER NOT NULL)"
                    )
                }

                override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }

            v3Helper.writableDatabase.use { db ->
                db.insert("block_rules", null, ContentValues().apply {
                    put("raw_pattern", "+91140*")
                    put("normalized_pattern", "+91140*")
                    put("kind", "WILDCARD")
                    put("label", "Telemarketer")
                    put("created_at_millis", 1000L)
                })
                db.insert("local_contacts", null, ContentValues().apply {
                    put("display_name", "Rohan")
                    put("phone_number", "+919876543210")
                    put("created_at_millis", 1000L)
                })
                db.insert("local_call_logs", null, ContentValues().apply {
                    put("number", "+919876543210")
                    put("call_type", "INCOMING")
                    put("timestamp_millis", 2000L)
                    put("duration_seconds", 45L)
                    put("sim_label", "SIM 1 - Jio")
                })
                db.insert("spam_reputation", null, ContentValues().apply {
                    put("phone_key", "+911409123456")
                    put("display_number", "+911409123456")
                    put("verdict", "USER_REPORTED_SPAM")
                    put("category", "SCAM_FRAUD")
                    put("reason", "Loan scam")
                    put("report_count", 2)
                    put("updated_at_millis", 3000L)
                })
                db.insert("speed_dials", null, ContentValues().apply {
                    put("digit", 2)
                    put("phone_number", "+919876543210")
                    put("display_label", "Rohan")
                    put("updated_at_millis", 3000L)
                })
            }
            v3Helper.close()

            AppDatabaseHelper(context, upgradeDbName).use { upgraded ->
                val db = upgraded.readableDatabase
                assertTrue(db.version >= 4)
                assertEquals(AppDatabaseHelper.DATABASE_VERSION, db.version)

                val tables = mutableSetOf<String>()
                db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                    while (c.moveToNext()) tables.add(c.getString(0))
                }
                assertTrue(AppDatabaseHelper.TABLE_CALLBACK_REMINDERS in tables)
                assertTrue(AppDatabaseHelper.TABLE_STAY_IN_TOUCH_CADENCES in tables)

                val blockCols = mutableSetOf<String>()
                db.rawQuery("PRAGMA table_info(${AppDatabaseHelper.TABLE_BLOCK_RULES})", null).use { c ->
                    val nameIdx = c.getColumnIndex("name")
                    while (c.moveToNext()) blockCols.add(c.getString(nameIdx))
                }
                assertTrue("expires_at_millis" in blockCols)

                val contactCols = mutableSetOf<String>()
                db.rawQuery("PRAGMA table_info(${AppDatabaseHelper.TABLE_LOCAL_CONTACTS})", null).use { c ->
                    val nameIdx = c.getColumnIndex("name")
                    while (c.moveToNext()) contactCols.add(c.getString(nameIdx))
                }
                assertTrue("expires_at_millis" in contactCols)

                db.rawQuery("SELECT raw_pattern, expires_at_millis FROM block_rules", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("+91140*", c.getString(0))
                    assertTrue(c.isNull(1))
                }
                db.rawQuery("SELECT display_name, expires_at_millis FROM local_contacts", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("Rohan", c.getString(0))
                    assertTrue(c.isNull(1))
                }
                db.rawQuery("SELECT verdict, category, report_count FROM spam_reputation WHERE phone_key = ?", arrayOf("+911409123456")).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("USER_REPORTED_SPAM", c.getString(0))
                    assertEquals("SCAM_FRAUD", c.getString(1))
                    assertEquals(2, c.getInt(2))
                }
            }
        } finally {
            context.deleteDatabase(upgradeDbName)
        }
    }

    @Test
    fun `Feature 3 CallbackRemindersRepository supports schedule, snooze, complete, dismiss, delete, and idempotent restore`() {
        val created1 = callbackRemindersRepo.scheduleReminder(
            phoneNumber = "9876543210",
            displayName = "Vendor",
            noteText = "Confirm invoice #402",
            remindAtMillis = fakeNowMillis + 3_600_000L,
            defaultCountryIso = "IN",
        )
        val created2 = callbackRemindersRepo.scheduleReminder(
            phoneNumber = "+14155550100",
            displayName = "Alex",
            noteText = "",
            remindAtMillis = fakeNowMillis + 900_000L,
            defaultCountryIso = "US",
        )
        assertNull(callbackRemindersRepo.scheduleReminder("   ", "Blank", "", fakeNowMillis + 60_000L))
        assertNotNull(created1)
        assertNotNull(created2)
        assertEquals("+919876543210", created1!!.phoneKey)
        assertEquals(CallbackReminderStatus.PENDING, created1.status)

        // Sorted ascending by remindAtMillis
        val active = callbackRemindersRepo.getActiveRemindersSnapshot()
        assertEquals(listOf(created2!!.id, created1.id), active.map { it.id })

        // Snooze moves remindAtMillis forward and keeps PENDING status
        fakeNowMillis += 1_000_000L
        val snoozed = callbackRemindersRepo.snoozeReminder(created2.id, snoozeMinutes = 15)
        assertNotNull(snoozed)
        assertEquals(fakeNowMillis + 15 * 60_000L, snoozed!!.remindAtMillis)
        assertEquals(CallbackReminderStatus.PENDING, snoozed.status)

        // Complete & dismiss filter out from active list while staying in all-list
        assertTrue(callbackRemindersRepo.markCompleted(created1.id))
        assertTrue(callbackRemindersRepo.dismissReminder(created2.id))
        assertTrue(callbackRemindersRepo.getActiveRemindersSnapshot().isEmpty())
        assertEquals(2, callbackRemindersRepo.getAllRemindersSnapshot().size)

        // Delete removes row permanently
        callbackRemindersRepo.deleteReminder(created2.id)
        assertEquals(1, callbackRemindersRepo.getAllRemindersSnapshot().size)

        // Idempotent restore avoids duplicating existing signature while adding new items
        callbackRemindersRepo.restoreReminders(
            listOf(
                created1,
                CallbackReminder(
                    id = 0L,
                    phoneKey = "+919820417392",
                    phoneNumber = "+919820417392",
                    displayName = "Priya",
                    noteText = "Follow up",
                    remindAtMillis = fakeNowMillis + 1_800_000L,
                    status = CallbackReminderStatus.PENDING,
                    createdAtMillis = fakeNowMillis,
                    updatedAtMillis = fakeNowMillis,
                ),
            )
        )
        assertEquals(2, callbackRemindersRepo.getAllRemindersSnapshot().size)
    }

    @Test
    fun `Feature 4 ContactsRepository persists temporary contacts locally, filters expired entries, and purges expired rows`() {
        val permOk = contactsRepo.saveContact(
            displayName = "Permanent Friend",
            phoneNumber = "+919820417392",
            expiresAtMillis = null,
        )
        val tempExpiry = fakeNowMillis + 24L * 3_600_000L
        val tempOk = contactsRepo.saveContact(
            displayName = "Delivery Courier",
            phoneNumber = "+919876543210",
            isFavorite = false,
            expiresAtMillis = tempExpiry,
        )
        assertTrue(permOk)
        assertTrue(tempOk)

        // Before expiry: both are visible and lookup succeeds
        assertEquals(2, contactsRepo.contactsFlow.value.size)
        assertTrue(contactsRepo.isSavedPhoneNumber("+91 98765 43210"))
        assertEquals("Delivery Courier", contactsRepo.lookupDisplayName("+919876543210"))

        // Advance time to expiry boundary -> temporary contact excluded automatically
        fakeNowMillis = tempExpiry
        contactsRepo.refresh(fakeNowMillis)
        assertEquals(1, contactsRepo.contactsFlow.value.size)
        assertEquals("Permanent Friend", contactsRepo.contactsFlow.value.single().displayName)
        assertFalse(contactsRepo.isSavedPhoneNumber("+919876543210", fakeNowMillis))
        assertNull(contactsRepo.lookupDisplayName("+919876543210", fakeNowMillis))
        assertTrue(contactsRepo.isSavedPhoneNumber("+919820417392", fakeNowMillis))

        // Row still in raw table until purged, then purge removes only expired row
        assertEquals(2, contactsRepo.getLocalContactsSnapshot(includeExpired = true).size)
        assertEquals(1, contactsRepo.purgeExpiredLocalContacts(fakeNowMillis))
        assertEquals(1, contactsRepo.getLocalContactsSnapshot(includeExpired = true).size)
    }

    @Test
    fun `Feature 4 BlockedNumbersRepository persists TTL on add and update, honors expiry, and keeps standalone rules export intact`() {
        val t0 = 1_700_000_000_000L
        val expiry = t0 + 3_600_000L
        val res = blockedRepo.addRule(
            rawPattern = "+919811112222",
            label = "Temporary block",
            createdAtMillis = t0,
            expiresAtMillis = expiry,
        )
        assertTrue(res is AddRuleResult.Success)
        val rule = (res as AddRuleResult.Success).rule
        assertEquals(expiry, rule.expiresAtMillis)

        assertTrue(blockedRepo.isExactNumberBlocked("+919811112222", nowMillis = t0 + 1_000L))
        assertFalse(blockedRepo.isExactNumberBlocked("+919811112222", nowMillis = expiry))

        val beforeEval = blockedRepo.evaluateIncomingWithSpam(
            rawNumber = "9811112222",
            defaultCountryIso = "IN",
            currentMinuteOfDay = 12 * 60,
            nowMillis = t0 + 1_000L,
        )
        assertTrue(beforeEval.first is BlockDecision.Blocked)
        assertEquals(BlockReason.EXACT_RULE, (beforeEval.first as BlockDecision.Blocked).reason)

        val afterEval = blockedRepo.evaluateIncomingWithSpam(
            rawNumber = "9811112222",
            defaultCountryIso = "IN",
            currentMinuteOfDay = 12 * 60,
            nowMillis = expiry,
        )
        assertEquals(BlockDecision.Allowed, afterEval.first)

        // Update TTL to permanent (null) -> blocks again
        val updated = blockedRepo.updateRule(rule.id, "+919811112222", "Permanent now", true, expiresAtMillis = null)
        assertTrue(updated is AddRuleResult.Success)
        assertNull((updated as AddRuleResult.Success).rule.expiresAtMillis)
        assertTrue(blockedRepo.isExactNumberBlocked("+919811112222", nowMillis = expiry + 10_000L))

        // Existing standalone rules JSON export/import remains completely intact
        val rulesJson = blockedRepo.exportRulesJson()
        blockedRepo.deleteRule(rule.id)
        val importResult = blockedRepo.importRulesJson(rulesJson)
        assertEquals(1, importResult.imported)
    }

    @Test
    fun `Feature 5 SettingsRepository defaults and persists vibrateOnCallConnected and autoSpeakerWhenFlatEnabled`() = runTest {
        val defaults = AppSettings()
        assertTrue(defaults.vibrateOnCallConnected)
        assertFalse(defaults.autoSpeakerWhenFlatEnabled)

        settingsRepo.setVibrateOnCallConnected(false)
        settingsRepo.setAutoSpeakerWhenFlatEnabled(true)

        val snap = settingsRepo.readSnapshotBlocking()
        assertFalse(snap.vibrateOnCallConnected)
        assertTrue(snap.autoSpeakerWhenFlatEnabled)
    }

    @Test
    fun `Feature 7 StayInTouchRepository persists cadences and computes overdue status ignoring blocked calls`() {
        val contact = PhoneContact(
            id = -10L,
            displayName = "Mom",
            phones = listOf(ContactPhone("+919876543210")),
        )
        assertEquals(StayInTouchCadence.OFF, stayInTouchRepo.getCadenceForContact(contact, "IN"))

        stayInTouchRepo.setCadenceForContact(contact, StayInTouchCadence.EVERY_7_DAYS, "IN")
        assertEquals(StayInTouchCadence.EVERY_7_DAYS, stayInTouchRepo.getCadenceForContact(contact, "IN"))

        val dayMillis = 24L * 60L * 60L * 1000L
        // Blocked call yesterday does NOT count as staying in touch; real call 8 days ago makes it overdue
        val logsWithOldRealAndRecentBlocked = listOf(
            CallLogEntry(
                id = 1L,
                number = "+919876543210",
                type = CallDirectionType.BLOCKED,
                timestampMillis = fakeNowMillis - 1L * dayMillis,
            ),
            CallLogEntry(
                id = 2L,
                number = "09876543210",
                type = CallDirectionType.OUTGOING,
                timestampMillis = fakeNowMillis - 8L * dayMillis,
                durationSeconds = 90L,
            ),
        )
        val overdueStatus = stayInTouchRepo.computeStatusForContact(contact, logsWithOldRealAndRecentBlocked, "IN", fakeNowMillis)
        assertTrue(overdueStatus.isOverdue)
        assertEquals(8, overdueStatus.daysSinceLastCall)

        // Real incoming call 6 days ago on 7-day cadence is NOT overdue
        val recentLogs = listOf(
            CallLogEntry(
                id = 3L,
                number = "9876543210",
                type = CallDirectionType.INCOMING,
                timestampMillis = fakeNowMillis - 6L * dayMillis,
                durationSeconds = 30L,
            )
        )
        val onTrackStatus = stayInTouchRepo.computeStatusForContact(contact, recentLogs, "IN", fakeNowMillis)
        assertFalse(onTrackStatus.isOverdue)
        assertEquals(6, onTrackStatus.daysSinceLastCall)

        // Turning cadence OFF clears record and is never overdue
        stayInTouchRepo.setCadenceForContact(contact, StayInTouchCadence.OFF, "IN")
        val offStatus = stayInTouchRepo.computeStatusForContact(contact, logsWithOldRealAndRecentBlocked, "IN", fakeNowMillis)
        assertEquals(StayInTouchCadence.OFF, offStatus.cadence)
        assertFalse(offStatus.isOverdue)
    }

    @Test
    fun `Feature 8 VaultBackupRepository round-trips all 10 categories via SAF URI and file URI and skips expired TTL entries`() = runTest {
        val futureExpiry = System.currentTimeMillis() + 72L * 3_600_000L
        val pastExpiry = System.currentTimeMillis() - 60_000L

        // 1. Settings
        settingsRepo.setDefaultCountryIsoOverride("IN")
        settingsRepo.setThemeMode(ThemeMode.DARK)
        settingsRepo.setVibrateOnCallConnected(false)
        settingsRepo.setAutoSpeakerWhenFlatEnabled(true)
        settingsRepo.setQuickResponses(listOf("In meeting", "Call later"))

        // 2. Block rules (permanent + active TTL + already expired TTL)
        blockedRepo.addRule("+91140*", "Telemarketer", enabled = true, expiresAtMillis = null)
        blockedRepo.addRule("+919899990000", "24h block", enabled = true, expiresAtMillis = futureExpiry)
        blockedRepo.addRule("+919800000001", "Expired block", enabled = true, expiresAtMillis = pastExpiry)

        // 3. IVR shortcuts
        ivrRepo.saveShortcut("+918040001234", "Agent", ",1,,0#")

        // 4. Call notes
        callNotesRepo.saveInCallNote("vault-sess-1", "+919876543210", "Confirm invoice #402", 1_700_000_050_000L)

        // 5. Speed dials 2-9
        speedDialRepo.assign(2, "+919876543210", "Home")
        speedDialRepo.assign(9, "+14155550199", "Office")

        // 6. Preferred SIMs
        preferredSimRepo.setPreferredSim(
            "+919876543210",
            SimAccountOption(index = 0, label = "SIM 1 - Jio", accountId = "sim1", componentName = "comp/svc"),
        )

        // 7. Spam reputation
        spamRepo.reportSpam("+911409123456", SpamCategory.LOAN_PROMO, "Promo bot", defaultCountryIso = "IN")

        // 8. Stay-in-touch cadences
        val momContact = PhoneContact(-1L, "Mom", listOf(ContactPhone("+919876543210")))
        stayInTouchRepo.setCadenceForContact(momContact, StayInTouchCadence.EVERY_14_DAYS, "IN")

        // 9. Callback reminders
        callbackRemindersRepo.scheduleReminder("+919820417392", "Priya", "Send PDF", futureExpiry, "IN")

        // 10. Local contacts (permanent + active TTL)
        contactsRepo.saveContact("Mom", "+919876543210", isFavorite = true, expiresAtMillis = null)
        contactsRepo.saveContact("Temp Plumber", "+919811110000", expiresAtMillis = futureExpiry)

        val sourceVault = VaultBackupRepository(
            settingsRepository = settingsRepo,
            blockedNumbersRepository = blockedRepo,
            ivrShortcutsRepository = ivrRepo,
            callNotesRepository = callNotesRepo,
            speedDialRepository = speedDialRepo,
            preferredSimRepository = preferredSimRepo,
            spamReputationRepository = spamRepo,
            stayInTouchRepository = stayInTouchRepo,
            callbackRemindersRepository = callbackRemindersRepo,
            contactsRepository = contactsRepo,
        )

        val contentUri = Uri.parse("content://com.myphone.test/vault_${System.nanoTime()}.json")
        val outStream = ByteArrayOutputStream()
        val shadowResolver = Shadows.shadowOf(context.contentResolver)
        shadowResolver.registerOutputStream(contentUri, outStream)

        val exportSummary = sourceVault.exportVaultToUri(context.contentResolver, contentUri).getOrThrow()
        assertEquals(3, exportSummary.blockRulesCount)
        assertEquals(1, exportSummary.ivrShortcutsCount)
        assertEquals(1, exportSummary.callNotesCount)
        assertEquals(2, exportSummary.speedDialsCount)
        assertEquals(1, exportSummary.preferredSimsCount)
        assertEquals(1, exportSummary.spamReputationsCount)
        assertEquals(1, exportSummary.stayInTouchCount)
        assertEquals(1, exportSummary.callbackRemindersCount)
        assertEquals(2, exportSummary.localContactsCount)

        // Restore into a completely fresh DB + DataStore target
        val targetDbName = "test_vault_restore_${System.nanoTime()}.db"
        val targetDsFile = File(context.filesDir, "test_vault_restore_${System.nanoTime()}.preferences_pb")
        val targetDb = AppDatabaseHelper(context, targetDbName)
        try {
            val targetDs = PreferenceDataStoreFactory.create { targetDsFile }
            val targetSettings = SettingsRepository(context, targetDs)
            val targetSpam = SpamReputationRepository(targetDb, targetSettings)
            val targetBlocked = BlockedNumbersRepository(context, targetDb, targetSettings, targetSpam)
            val targetContacts = ContactsRepository(context, targetDb)
            val targetIvr = IvrShortcutsRepository(targetDb)
            val targetNotes = CallNotesRepository(targetDb)
            val targetSpeedDial = SpeedDialRepository(targetDb)
            val targetPrefSim = PreferredSimRepository(targetDb)
            val targetSit = StayInTouchRepository(targetDb)
            val targetReminders = CallbackRemindersRepository(targetDb)

            val targetVault = VaultBackupRepository(
                settingsRepository = targetSettings,
                blockedNumbersRepository = targetBlocked,
                ivrShortcutsRepository = targetIvr,
                callNotesRepository = targetNotes,
                speedDialRepository = targetSpeedDial,
                preferredSimRepository = targetPrefSim,
                spamReputationRepository = targetSpam,
                stayInTouchRepository = targetSit,
                callbackRemindersRepository = targetReminders,
                contactsRepository = targetContacts,
            )

            shadowResolver.registerInputStream(contentUri, ByteArrayInputStream(outStream.toByteArray()))
            val importSummary = targetVault.importVaultFromUri(context.contentResolver, contentUri).getOrThrow()
            // Already-expired rule is skipped (only 2 restored)
            assertEquals(2, importSummary.blockRulesRestored)
            assertEquals(1, importSummary.ivrShortcutsRestored)
            assertEquals(1, importSummary.callNotesRestored)
            assertEquals(2, importSummary.speedDialsRestored)
            assertEquals(1, importSummary.preferredSimsRestored)
            assertEquals(1, importSummary.spamReputationsRestored)
            assertEquals(1, importSummary.stayInTouchRestored)
            assertEquals(1, importSummary.callbackRemindersRestored)
            assertEquals(2, importSummary.localContactsRestored)

            // Verify restored settings & TTL details
            val restoredSettings = targetSettings.readSnapshotBlocking()
            assertEquals("IN", restoredSettings.defaultCountryIsoOverride)
            assertEquals(ThemeMode.DARK, restoredSettings.themeMode)
            assertFalse(restoredSettings.vibrateOnCallConnected)
            assertTrue(restoredSettings.autoSpeakerWhenFlatEnabled)
            assertEquals(listOf("In meeting", "Call later"), restoredSettings.quickResponses)

            val restoredRules = targetBlocked.getRulesSnapshot().associateBy { it.normalizedPattern }
            assertEquals(futureExpiry, restoredRules["+919899990000"]?.expiresAtMillis)
            assertNull(restoredRules["+91140*"]?.expiresAtMillis)
            assertNull(restoredRules["+919800000001"])

            val restoredContacts = targetContacts.getLocalContactsSnapshot().associateBy { it.displayName }
            assertEquals(futureExpiry, restoredContacts["Temp Plumber"]?.expiresAtMillis)
            assertTrue(restoredContacts["Mom"]?.isFavorite == true)

            assertEquals("Home", targetSpeedDial.getSpeedDialsSnapshot()[2]?.displayLabel)
            assertEquals("+14155550199", targetSpeedDial.getSpeedDialsSnapshot()[9]?.phoneNumber)
            assertEquals("SIM 1 - Jio", targetPrefSim.getPreferredSimForNumber("09876543210", "IN")?.simLabel)
            assertEquals(StayInTouchCadence.EVERY_14_DAYS, targetSit.getCadenceForContact(momContact, "IN"))
            assertEquals("Send PDF", targetReminders.getActiveRemindersSnapshot().single().noteText)

            // Idempotent second import creates no duplicate rules/notes/shortcuts/reminders/contacts
            val tempFile = File(context.cacheDir, "vault_file_${System.nanoTime()}.json")
            try {
                sourceVault.exportVaultToFile(tempFile).getOrThrow()
                val second = targetVault.importVaultFromUri(context.contentResolver, Uri.fromFile(tempFile)).getOrThrow()
                assertEquals(0, second.blockRulesRestored)
                assertEquals(0, second.ivrShortcutsRestored)
                assertEquals(0, second.callNotesRestored)
                assertEquals(0, second.localContactsRestored)
                assertEquals(2, targetContacts.getLocalContactsSnapshot().size)
                assertEquals(1, targetReminders.getAllRemindersSnapshot().size)
            } finally {
                tempFile.delete()
            }
        } finally {
            targetDb.close()
            context.deleteDatabase(targetDbName)
            targetDsFile.delete()
        }
    }

    @Test
    fun `Feature 8 VaultBackupRepository handles UTF-8 BOM and rejects oversized, empty, corrupt, or unsupported-version files`() {
        val vault = VaultBackupRepository(
            settingsRepository = settingsRepo,
            blockedNumbersRepository = blockedRepo,
            ivrShortcutsRepository = ivrRepo,
            callNotesRepository = callNotesRepo,
            speedDialRepository = speedDialRepo,
            preferredSimRepository = preferredSimRepo,
            spamReputationRepository = spamRepo,
            stayInTouchRepository = stayInTouchRepo,
            callbackRemindersRepository = callbackRemindersRepo,
            contactsRepository = contactsRepo,
        )

        val validJsonWithBom = "\uFEFF" + vault.exportVaultJson()
        val bomRes = vault.importVaultFromStream(ByteArrayInputStream(validJsonWithBom.toByteArray(Charsets.UTF_8)))
        assertTrue(bomRes.isSuccess)

        val oversizedBytes = ByteArray(VaultBackupRepository.MAX_IMPORT_BYTES + 1) { ' '.code.toByte() }
        val oversizedRes = vault.importVaultFromStream(ByteArrayInputStream(oversizedBytes))
        assertTrue(oversizedRes.isFailure)
        assertTrue(oversizedRes.exceptionOrNull()?.message?.contains("too large") == true)

        assertTrue(vault.importVaultFromStream(ByteArrayInputStream(ByteArray(0))).isFailure)
        assertTrue(vault.importVaultJson("{corrupt json").isFailure)
        assertTrue(vault.importVaultJson("""{"version":99}""").isFailure)
    }

    @Test
    fun `Non-regression AndroidManifest keeps zero INTERNET permission, MyPhone label, OS ringing, and non-exported CallbackReminderReceiver`() {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse("Manifest must never request INTERNET permission", Manifest.permission.INTERNET in requested)

        assertEquals("MyPhone", context.getString(R.string.app_name))

        val serviceInfo = context.packageManager.getServiceInfo(
            ComponentName(context, PhoneInCallService::class.java),
            PackageManager.GET_META_DATA,
        )
        assertFalse(serviceInfo.metaData.getBoolean(TelecomManager.METADATA_IN_CALL_SERVICE_RINGING, true))

        val receiverInfo = context.packageManager.getReceiverInfo(
            ComponentName(context, CallbackReminderReceiver::class.java),
            0,
        )
        assertFalse("CallbackReminderReceiver must have exported=false", receiverInfo.exported)
    }
}
