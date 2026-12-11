package com.myphone.dialer.data

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.provider.ContactsContract
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.contacts.ContactHygieneAnalyzer
import com.myphone.dialer.domain.telecom.SimRoutingRule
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProductivityFeaturesRepositoriesTest {

    private lateinit var context: Context
    private lateinit var dbName: String
    private lateinit var dbHelper: AppDatabaseHelper
    private lateinit var dsFile: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var contactUpiRepo: ContactUpiRepository
    private lateinit var contactTagsRepo: ContactTagsRepository
    private lateinit var voiceNotesRepo: VoiceNotesRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "test_prod_repos_${System.nanoTime()}.db"
        dbHelper = AppDatabaseHelper(context, dbName = dbName)
        dsFile = File(context.filesDir, "test_prod_settings_${System.nanoTime()}.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create { dsFile }
        settingsRepo = SettingsRepository(context, dataStore)
        contactUpiRepo = ContactUpiRepository(dbHelper)
        contactTagsRepo = ContactTagsRepository(dbHelper)
        voiceNotesRepo = VoiceNotesRepository(context, dbHelper)
    }

    @After
    fun tearDown() {
        dbHelper.close()
        context.deleteDatabase(dbName)
        dsFile.delete()
        File(context.filesDir, "voice_notes").deleteRecursively()
    }

    private class FakeContactsEventsProvider : ContentProvider() {
        val phones = CopyOnWriteArrayList<ContentValues>()
        val events = CopyOnWriteArrayList<ContentValues>()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            return when {
                uri == ContactsContract.CommonDataKinds.Phone.CONTENT_URI -> {
                    val cols = projection ?: arrayOf(
                        ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        ContactsContract.CommonDataKinds.Phone.LABEL,
                        ContactsContract.CommonDataKinds.Phone.STARRED,
                        ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
                        ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                    )
                    val cursor = MatrixCursor(cols)
                    phones.forEach { row ->
                        cursor.addRow(cols.map { col -> row.get(col) }.toTypedArray())
                    }
                    cursor
                }

                uri == ContactsContract.Data.CONTENT_URI &&
                    selectionArgs?.contains(ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE) == true -> {
                    val cols = projection ?: arrayOf(
                        ContactsContract.CommonDataKinds.Event.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Event.START_DATE,
                        ContactsContract.CommonDataKinds.Event.TYPE,
                    )
                    val cursor = MatrixCursor(cols)
                    events.forEach { row ->
                        cursor.addRow(cols.map { col -> row.get(col) }.toTypedArray())
                    }
                    cursor
                }

                else -> MatrixCursor(projection ?: emptyArray())
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    @Test
    fun `AppDatabaseHelper upgrades non-destructively from v4 to v5 preserving existing rows and adding new schema`() {
        val upgradeDbName = "test_v4_to_v5_${System.nanoTime()}.db"
        try {
            val v4Helper = object : SQLiteOpenHelper(context, upgradeDbName, null, 4) {
                override fun onCreate(db: SQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE block_rules (id INTEGER PRIMARY KEY AUTOINCREMENT, raw_pattern TEXT NOT NULL, normalized_pattern TEXT NOT NULL UNIQUE, kind TEXT NOT NULL, label TEXT NOT NULL DEFAULT '', enabled INTEGER NOT NULL DEFAULT 1, match_count INTEGER NOT NULL DEFAULT 0, created_at_millis INTEGER NOT NULL, expires_at_millis INTEGER)"
                    )
                    db.execSQL(
                        "CREATE TABLE blocked_call_logs (id INTEGER PRIMARY KEY AUTOINCREMENT, raw_number TEXT NOT NULL, normalized_number TEXT NOT NULL, matched_rule_id INTEGER, matched_pattern TEXT, reason TEXT NOT NULL, timestamp_millis INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE local_contacts (id INTEGER PRIMARY KEY AUTOINCREMENT, display_name TEXT NOT NULL, phone_number TEXT NOT NULL, number_type TEXT NOT NULL DEFAULT 'Mobile', is_favorite INTEGER NOT NULL DEFAULT 0, email TEXT NOT NULL DEFAULT '', notes TEXT NOT NULL DEFAULT '', created_at_millis INTEGER NOT NULL, expires_at_millis INTEGER, postal_address TEXT)"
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
                    db.execSQL(
                        "CREATE TABLE callback_reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, phone_key TEXT NOT NULL, display_number TEXT NOT NULL, display_name TEXT NOT NULL DEFAULT '', note_text TEXT NOT NULL DEFAULT '', remind_at_millis INTEGER NOT NULL, status TEXT NOT NULL DEFAULT 'PENDING', created_at_millis INTEGER NOT NULL, updated_at_millis INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE stay_in_touch_cadences (contact_key TEXT PRIMARY KEY, display_name TEXT NOT NULL DEFAULT '', phone_number TEXT NOT NULL DEFAULT '', cadence_days INTEGER NOT NULL, updated_at_millis INTEGER NOT NULL)"
                    )
                }

                override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }

            v4Helper.writableDatabase.use { db ->
                db.insert("block_rules", null, ContentValues().apply {
                    put("raw_pattern", "+1800*")
                    put("normalized_pattern", "+1800*")
                    put("kind", "WILDCARD")
                    put("label", "Toll free")
                    put("created_at_millis", 1000L)
                })
                db.insert("local_contacts", null, ContentValues().apply {
                    put("display_name", "Mom")
                    put("phone_number", "+919876543210")
                    put("postal_address", "MG Road")
                    put("created_at_millis", 2000L)
                })
                db.insert("spam_reputation", null, ContentValues().apply {
                    put("phone_key", "+14155550999")
                    put("display_number", "+14155550999")
                    put("verdict", "USER_REPORTED_SPAM")
                    put("updated_at_millis", 3000L)
                })
                db.insert("callback_reminders", null, ContentValues().apply {
                    put("phone_key", "+919876543210")
                    put("display_number", "+919876543210")
                    put("display_name", "Mom")
                    put("remind_at_millis", 5000L)
                    put("created_at_millis", 3000L)
                    put("updated_at_millis", 3000L)
                })
            }
            v4Helper.close()

            AppDatabaseHelper(context, upgradeDbName).use { upgraded ->
                val db = upgraded.readableDatabase
                assertTrue(db.version >= 6)
                assertEquals(AppDatabaseHelper.DATABASE_VERSION, db.version)

                val tables = mutableSetOf<String>()
                db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                    while (c.moveToNext()) tables.add(c.getString(0))
                }
                assertTrue(AppDatabaseHelper.TABLE_CONTACT_UPI_IDS in tables)
                assertTrue(AppDatabaseHelper.TABLE_CONTACT_TAGS in tables)
                assertTrue(AppDatabaseHelper.TABLE_VOICE_CALL_NOTES in tables)

                val voiceCols = mutableSetOf<String>()
                db.rawQuery("PRAGMA table_info(${AppDatabaseHelper.TABLE_VOICE_CALL_NOTES})", null).use { c ->
                    val nameIdx = c.getColumnIndex("name")
                    while (c.moveToNext()) voiceCols.add(c.getString(nameIdx))
                }
                assertTrue("call_log_id" in voiceCols)
                assertTrue("call_timestamp_millis" in voiceCols)

                val contactCols = mutableSetOf<String>()
                db.rawQuery("PRAGMA table_info(${AppDatabaseHelper.TABLE_LOCAL_CONTACTS})", null).use { c ->
                    val nameIdx = c.getColumnIndex("name")
                    while (c.moveToNext()) contactCols.add(c.getString(nameIdx))
                }
                assertTrue("birthday" in contactCols)

                db.rawQuery("SELECT raw_pattern FROM block_rules", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("+1800*", c.getString(0))
                }
                db.rawQuery("SELECT display_name, postal_address FROM local_contacts", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("Mom", c.getString(0))
                    assertEquals("MG Road", c.getString(1))
                }
                db.rawQuery("SELECT verdict FROM spam_reputation", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("USER_REPORTED_SPAM", c.getString(0))
                }
                db.rawQuery("SELECT display_name FROM callback_reminders", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("Mom", c.getString(0))
                }
            }
        } finally {
            context.deleteDatabase(upgradeDbName)
        }
    }

    @Test
    fun `Feature 1 ContactUpiRepository persists, normalizes, validates, and deletes VPAs`() {
        assertTrue(contactUpiRepo.setUpiId("+91 98765 43210", "rahul@okicici", defaultCountryIso = "IN"))
        assertEquals("rahul@okicici", contactUpiRepo.getUpiIdForNumber("09876543210", defaultCountryIso = "IN"))
        assertEquals(
            "rahul@okicici",
            contactUpiRepo.getUpiIdForPhones(listOf(ContactPhone("+919876543210")), defaultCountryIso = "IN"),
        )
        assertTrue(contactUpiRepo.upisFlow.value.isNotEmpty())

        // Invalid VPA without '@' is rejected
        assertFalse(contactUpiRepo.setUpiId("+91 98765 43210", "not-a-vpa", defaultCountryIso = "IN"))
        assertEquals("rahul@okicici", contactUpiRepo.getUpiIdForNumber("+919876543210", defaultCountryIso = "IN"))

        // Blank VPA clears existing mapping
        assertTrue(contactUpiRepo.setUpiId("09876543210", "   ", defaultCountryIso = "IN"))
        assertNull(contactUpiRepo.getUpiIdForNumber("+919876543210", defaultCountryIso = "IN"))

        assertTrue(contactUpiRepo.setUpiId("+1 (415) 555-0101", "alice@okaxis", defaultCountryIso = "US"))
        contactUpiRepo.deleteUpiId("+14155550101", defaultCountryIso = "US")
        assertNull(contactUpiRepo.getUpiIdForNumber("(415) 555-0101", defaultCountryIso = "US"))
    }

    @Test
    fun `Feature 4 ContactTagsRepository manages predefined VIP and custom tags across number formats`() {
        assertEquals(
            listOf("VIP", "Family", "Work", "Client", "Doctor", "Delivery"),
            ContactTagsRepository.PREDEFINED_TAGS,
        )

        assertTrue(contactTagsRepo.addTag("(415) 555-0101", "vip", defaultCountryIso = "US"))
        assertTrue(contactTagsRepo.isVipNumber("+14155550101", defaultCountryIso = "US"))

        val contact = PhoneContact(
            id = 1L,
            displayName = "Alice",
            phones = listOf(ContactPhone("+14155550101")),
        )
        assertTrue(contactTagsRepo.isVipContact(contact, defaultCountryIso = "US"))
        assertEquals(setOf("VIP"), contactTagsRepo.getTagsForContact(contact, defaultCountryIso = "US"))

        assertTrue(contactTagsRepo.addTag("+14155550101", "Neighbor", defaultCountryIso = "US"))
        val available = contactTagsRepo.allAvailableTags()
        assertTrue(available.containsAll(ContactTagsRepository.PREDEFINED_TAGS))
        assertTrue("Neighbor" in available)

        assertFalse(contactTagsRepo.toggleTag("+14155550101", "VIP", defaultCountryIso = "US"))
        assertFalse(contactTagsRepo.isVipNumber("+14155550101", defaultCountryIso = "US"))

        assertTrue(contactTagsRepo.toggleTag("+14155550101", "VIP", defaultCountryIso = "US"))
        assertTrue(contactTagsRepo.isVipNumber("+14155550101", defaultCountryIso = "US"))

        contactTagsRepo.removeTag("+14155550101", "Neighbor", defaultCountryIso = "US")
        assertEquals(setOf("VIP"), contactTagsRepo.getTagsForNumber("+14155550101", defaultCountryIso = "US"))
    }

    @Test
    fun `Feature 8 VoiceNotesRepository stores metadata in SQLite and deletes underlying private audio file`() {
        val dir = voiceNotesRepo.voiceNotesDir()
        assertEquals(File(context.filesDir, "voice_notes").absolutePath, dir.absolutePath)

        val outFile = voiceNotesRepo.allocateOutputFile("+91 98765 43210", nowMillis = 55_000L)
        assertEquals(dir.absolutePath, outFile.parentFile?.absolutePath)
        assertTrue(outFile.name.endsWith(".m4a"))
        outFile.writeBytes(byteArrayOf(1, 2, 3, 4))
        assertTrue(outFile.exists())

        val saved = voiceNotesRepo.saveVoiceNote(
            rawNumber = "+91 98765 43210",
            filePath = outFile.absolutePath,
            durationSeconds = 18,
            defaultCountryIso = "IN",
            createdAtMillis = 55_000L,
            callLogId = 801L,
            callTimestampMillis = 50_000L,
        )
        assertTrue(saved.id > 0L)
        assertEquals(18, saved.durationSeconds)
        assertEquals(801L, saved.callLogId)
        assertEquals(50_000L, saved.callTimestampMillis)

        // Second memo for the SAME contact attached to a different call entry
        val outFile2 = voiceNotesRepo.allocateOutputFile("+91 98765 43210", nowMillis = 99_000L)
        outFile2.writeBytes(byteArrayOf(5, 6, 7, 8))
        val saved2 = voiceNotesRepo.saveVoiceNote(
            rawNumber = "+91 98765 43210",
            filePath = outFile2.absolutePath,
            durationSeconds = 9,
            defaultCountryIso = "IN",
            createdAtMillis = 99_000L,
            callLogId = 802L,
            callTimestampMillis = 95_000L,
        )
        val reloaded = voiceNotesRepo.notesForNumber("09876543210", defaultCountryIso = "IN")
        assertEquals(2, reloaded.size)
        assertEquals(802L, reloaded.first { it.id == saved2.id }.callLogId)
        assertEquals(95_000L, reloaded.first { it.id == saved2.id }.callTimestampMillis)
        assertEquals(801L, reloaded.first { it.id == saved.id }.callLogId)
        assertEquals(50_000L, reloaded.first { it.id == saved.id }.callTimestampMillis)
        assertEquals(2, voiceNotesRepo.notesFlow.value.size)

        assertTrue(voiceNotesRepo.deleteVoiceNote(saved.id))
        assertTrue(voiceNotesRepo.deleteVoiceNote(saved2.id))
        assertTrue(voiceNotesRepo.notesForNumber("+919876543210", defaultCountryIso = "IN").isEmpty())
        assertFalse(outFile.exists())
        assertFalse(outFile2.exists())
    }

    @Test
    fun `Features 5 and 6 ContactsRepository loads birthday and anniversary events, merges duplicates, and normalizes to E164`() = runTest {
        val app = context as Application
        val fakeProvider = FakeContactsEventsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)

        try {
            fakeProvider.phones += ContentValues().apply {
                put(ContactsContract.CommonDataKinds.Phone.CONTACT_ID, 201L)
                put(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY, "Priya")
                put(ContactsContract.CommonDataKinds.Phone.NUMBER, "+919876543210")
                put(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                putNull(ContactsContract.CommonDataKinds.Phone.LABEL)
                put(ContactsContract.CommonDataKinds.Phone.STARRED, 1)
                putNull(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                put(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY, "k-201")
            }
            fakeProvider.events += ContentValues().apply {
                put(ContactsContract.CommonDataKinds.Event.CONTACT_ID, 201L)
                put(ContactsContract.CommonDataKinds.Event.START_DATE, "--12-06")
                put(ContactsContract.CommonDataKinds.Event.TYPE, ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY)
            }
            fakeProvider.events += ContentValues().apply {
                put(ContactsContract.CommonDataKinds.Event.CONTACT_ID, 201L)
                put(ContactsContract.CommonDataKinds.Event.START_DATE, "2020-12-05")
                put(ContactsContract.CommonDataKinds.Event.TYPE, ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY)
            }

            // Without READ_CONTACTS -> local only, no crash
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
            val contactsRepo = ContactsRepository(context, dbHelper)
            assertTrue(contactsRepo.contactsFlow.value.isEmpty())

            // Local birthday persistence across DB reopen
            assertTrue(
                contactsRepo.saveContact(
                    displayName = "Rohan",
                    phoneNumber = "09876500001",
                    email = "rohan@example.com",
                    birthday = "1995-12-06",
                )
            )
            assertTrue(
                contactsRepo.saveContact(
                    displayName = "Rohan",
                    phoneNumber = "+919876500001",
                    isFavorite = true,
                    notes = "Duplicate note",
                )
            )
            contactTagsRepo.addTag("+919876500001", "VIP", defaultCountryIso = "IN")
            contactUpiRepo.setUpiId("+919876500001", "rohan@okaxis", defaultCountryIso = "IN")

            val reportBefore = ContactHygieneAnalyzer.analyze(
                contacts = contactsRepo.getLocalContactsSnapshot(),
                defaultCountryIso = "IN",
            )
            assertEquals(1, reportBefore.duplicateGroups.size)
            assertEquals(1, reportBefore.unformattedNumbers.size)

            assertTrue(
                contactsRepo.mergeDuplicateGroup(
                    group = reportBefore.duplicateGroups.first(),
                    contactTagsRepository = contactTagsRepo,
                    contactUpiRepository = contactUpiRepo,
                )
            )
            val localAfterMerge = contactsRepo.getLocalContactsSnapshot()
            assertEquals(1, localAfterMerge.size)
            val merged = localAfterMerge.first()
            assertEquals("rohan@example.com", merged.email)
            assertEquals("1995-12-06", merged.birthday)
            assertTrue(merged.isFavorite)
            assertTrue(contactTagsRepo.isVipContact(merged, defaultCountryIso = "IN"))
            assertEquals("rohan@okaxis", contactUpiRepo.getUpiIdForPhones(merged.phones, defaultCountryIso = "IN"))

            val hygieneForE164 = ContactHygieneAnalyzer.analyze(localAfterMerge, defaultCountryIso = "IN")
            if (hygieneForE164.unformattedNumbers.isNotEmpty()) {
                val updated = contactsRepo.normalizeNumbersToE164(hygieneForE164.unformattedNumbers)
                assertTrue(updated >= 1)
                assertEquals("+919876500001", contactsRepo.getLocalContactsSnapshot().first().primaryNumber)
            }

            // Reopen DB to confirm birthday survived
            val reopenedHelper = AppDatabaseHelper(context, dbName)
            try {
                val reopenedRepo = ContactsRepository(context, reopenedHelper)
                assertEquals("1995-12-06", reopenedRepo.getLocalContactsSnapshot().first().birthday)
            } finally {
                reopenedHelper.close()
            }

            // Grant READ_CONTACTS -> system birthday & anniversary populated
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
            contactsRepo.refresh()
            val systemPriya = contactsRepo.contactsFlow.value.firstOrNull { !it.isLocalOnly && it.displayName == "Priya" }
            assertNotNull(systemPriya)
            assertEquals("--12-06", systemPriya?.birthday)
            assertEquals("2020-12-05", systemPriya?.anniversary)
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        }
    }

    @Test
    fun `VaultBackupRepository round-trips all productivity settings, tags, UPIs, birthdays, and stays v1 backward-compatible`() = runTest {
        settingsRepo.setPersonalUpi("dastoor@okicici", "Dastoor")
        settingsRepo.setHeadsetAutoAnswerMode(HeadsetAutoAnswerMode.FAVORITES_AND_VIP)
        settingsRepo.setHeadsetAutoAnswerDelaySeconds(10)
        settingsRepo.setRaiseToEarSwitchEnabled(true)
        settingsRepo.setSimRoutingRules(
            listOf(
                SimRoutingRule(
                    id = "r1",
                    label = "Work SIM",
                    contactTag = "Work",
                    dialPrefix = "+91",
                    workHoursOnly = true,
                    simSlotIndex = 1,
                    accountId = "sim-2",
                    enabled = true,
                )
            )
        )
        settingsRepo.setFocusShieldAutoReplyEnabled(true)
        settingsRepo.setFocusShieldAutoReplyMessage("Busy right now, text me.")

        val contactsRepo = ContactsRepository(context, dbHelper)
        contactsRepo.saveContact(
            displayName = "Kiran",
            phoneNumber = "+919876543210",
            birthday = "1994-05-12",
        )
        contactUpiRepo.setUpiId("+919876543210", "kiran@okhdfcbank", "IN")
        contactTagsRepo.addTag("+919876543210", "VIP", "IN")

        val blockedRepo = BlockedNumbersRepository(context, dbHelper, settingsRepo, contactTagsRepository = contactTagsRepo)
        val vaultRepo = VaultBackupRepository(
            settingsRepository = settingsRepo,
            blockedNumbersRepository = blockedRepo,
            ivrShortcutsRepository = IvrShortcutsRepository(dbHelper),
            callNotesRepository = CallNotesRepository(dbHelper),
            speedDialRepository = SpeedDialRepository(dbHelper),
            preferredSimRepository = PreferredSimRepository(dbHelper),
            spamReputationRepository = SpamReputationRepository(dbHelper, settingsRepo),
            stayInTouchRepository = StayInTouchRepository(dbHelper),
            callbackRemindersRepository = CallbackRemindersRepository(dbHelper),
            contactsRepository = contactsRepo,
            contactUpiRepository = contactUpiRepo,
            contactTagsRepository = contactTagsRepo,
        )

        val exportedJson = vaultRepo.exportVaultJson(nowMillis = 100_000L)

        // Import into a brand-new isolated DB & DataStore
        val restoreDbName = "test_restore_${System.nanoTime()}.db"
        val restoreDsFile = File(context.filesDir, "test_restore_${System.nanoTime()}.preferences_pb")
        val restoreDb = AppDatabaseHelper(context, restoreDbName)
        try {
            val restoreSettings = SettingsRepository(context, PreferenceDataStoreFactory.create { restoreDsFile })
            val restoreUpi = ContactUpiRepository(restoreDb)
            val restoreTags = ContactTagsRepository(restoreDb)
            val restoreContacts = ContactsRepository(context, restoreDb)
            val restoreBlocked = BlockedNumbersRepository(context, restoreDb, restoreSettings, contactTagsRepository = restoreTags)
            val restoreVault = VaultBackupRepository(
                settingsRepository = restoreSettings,
                blockedNumbersRepository = restoreBlocked,
                ivrShortcutsRepository = IvrShortcutsRepository(restoreDb),
                callNotesRepository = CallNotesRepository(restoreDb),
                speedDialRepository = SpeedDialRepository(restoreDb),
                preferredSimRepository = PreferredSimRepository(restoreDb),
                spamReputationRepository = SpamReputationRepository(restoreDb, restoreSettings),
                stayInTouchRepository = StayInTouchRepository(restoreDb),
                callbackRemindersRepository = CallbackRemindersRepository(restoreDb),
                contactsRepository = restoreContacts,
                contactUpiRepository = restoreUpi,
                contactTagsRepository = restoreTags,
            )

            val summary = restoreVault.importVaultJson(exportedJson).getOrThrow()
            assertEquals(1, summary.contactUpiIdsRestored)
            assertEquals(1, summary.contactTagsRestored)
            assertEquals(1, summary.localContactsRestored)

            val snap = restoreSettings.readSnapshotBlocking()
            assertEquals("dastoor@okicici", snap.personalUpiId)
            assertEquals("Dastoor", snap.personalUpiName)
            assertEquals(HeadsetAutoAnswerMode.FAVORITES_AND_VIP, snap.headsetAutoAnswerMode)
            assertEquals(10, snap.headsetAutoAnswerDelaySeconds)
            assertTrue(snap.raiseToEarSwitchEnabled)
            assertEquals(1, snap.simRoutingRules.size)
            assertEquals("Work", snap.simRoutingRules.first().contactTag)
            assertTrue(snap.focusShieldAutoReplyEnabled)
            assertEquals("Busy right now, text me.", snap.focusShieldAutoReplyMessage)

            assertEquals("kiran@okhdfcbank", restoreUpi.getUpiIdForNumber("+919876543210", "IN"))
            assertTrue(restoreTags.isVipNumber("+919876543210", "IN"))
            assertEquals("1994-05-12", restoreContacts.getLocalContactsSnapshot().first().birthday)

            // Legacy v1 JSON backup without any new fields must still import cleanly with safe defaults
            val legacyV1Json = """
                {
                  "version": 1,
                  "exportedAtMillis": 1000,
                  "settings": {
                    "blockUnknownPrivate": true
                  }
                }
            """.trimIndent()
            val legacySummary = restoreVault.importVaultJson(legacyV1Json).getOrThrow()
            assertEquals(0, legacySummary.contactUpiIdsRestored)
            assertEquals(0, legacySummary.contactTagsRestored)

            val legacySnap = restoreSettings.readSnapshotBlocking()
            assertTrue(legacySnap.blockUnknownPrivate)
            assertEquals("", legacySnap.personalUpiId)
            assertEquals(HeadsetAutoAnswerMode.OFF, legacySnap.headsetAutoAnswerMode)
            assertEquals(5, legacySnap.headsetAutoAnswerDelaySeconds)
            assertFalse(legacySnap.raiseToEarSwitchEnabled)
            assertTrue(legacySnap.simRoutingRules.isEmpty())
            assertFalse(legacySnap.focusShieldAutoReplyEnabled)
            assertEquals(AppSettings.DEFAULT_FOCUS_SHIELD_AUTO_REPLY_MESSAGE, legacySnap.focusShieldAutoReplyMessage)
        } finally {
            restoreDb.close()
            context.deleteDatabase(restoreDbName)
            restoreDsFile.delete()
        }
    }
}
