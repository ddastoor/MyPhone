package com.myphone.dialer.data

import android.Manifest
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Build
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockingScheduleMode
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.telecom.DialerCallController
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeatureRepositoriesUpgradeTest {

    private lateinit var context: Context
    private lateinit var dbName: String
    private lateinit var dbHelper: AppDatabaseHelper
    private lateinit var dsFile: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var blockedRepo: BlockedNumbersRepository
    private lateinit var contactsRepo: ContactsRepository
    private lateinit var ivrRepo: IvrShortcutsRepository
    private lateinit var callNotesRepo: CallNotesRepository
    private lateinit var speedDialRepo: SpeedDialRepository
    private lateinit var preferredSimRepo: PreferredSimRepository
    private lateinit var callLogRepo: CallLogRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "test_features_${System.nanoTime()}.db"
        dbHelper = AppDatabaseHelper(context, dbName = dbName)
        dsFile = File(context.filesDir, "test_features_settings_${System.nanoTime()}.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create { dsFile }
        settingsRepo = SettingsRepository(context, dataStore)
        blockedRepo = BlockedNumbersRepository(context, dbHelper, settingsRepo)
        contactsRepo = ContactsRepository(context, dbHelper)
        ivrRepo = IvrShortcutsRepository(dbHelper)
        callNotesRepo = CallNotesRepository(dbHelper)
        speedDialRepo = SpeedDialRepository(dbHelper)
        preferredSimRepo = PreferredSimRepository(dbHelper)
        callLogRepo = CallLogRepository(context, dbHelper, contactsRepo, blockedRepo, callNotesRepo)
    }

    @After
    fun tearDown() {
        dbHelper.close()
        context.deleteDatabase(dbName)
        dsFile.delete()
    }

    @Test
    fun `AppDatabaseHelper upgrades non-destructively from v1 to v2 preserving existing rows and creating new tables`() {
        val upgradeDbName = "test_v1_to_v2_${System.nanoTime()}.db"
        try {
            val v1Helper = object : SQLiteOpenHelper(context, upgradeDbName, null, 1) {
                override fun onCreate(db: SQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE block_rules (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            raw_pattern TEXT NOT NULL,
                            normalized_pattern TEXT NOT NULL UNIQUE,
                            kind TEXT NOT NULL,
                            label TEXT NOT NULL DEFAULT '',
                            enabled INTEGER NOT NULL DEFAULT 1,
                            match_count INTEGER NOT NULL DEFAULT 0,
                            created_at_millis INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE blocked_call_logs (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            raw_number TEXT NOT NULL,
                            normalized_number TEXT NOT NULL,
                            matched_rule_id INTEGER,
                            matched_pattern TEXT,
                            reason TEXT NOT NULL,
                            timestamp_millis INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE local_contacts (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            display_name TEXT NOT NULL,
                            phone_number TEXT NOT NULL,
                            number_type TEXT NOT NULL DEFAULT 'Mobile',
                            is_favorite INTEGER NOT NULL DEFAULT 0,
                            email TEXT NOT NULL DEFAULT '',
                            notes TEXT NOT NULL DEFAULT '',
                            created_at_millis INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE local_call_logs (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            number TEXT NOT NULL,
                            cached_name TEXT,
                            call_type TEXT NOT NULL,
                            timestamp_millis INTEGER NOT NULL,
                            duration_seconds INTEGER NOT NULL DEFAULT 0,
                            block_reason_label TEXT
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE local_voicemails (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            number TEXT NOT NULL,
                            sender_name TEXT,
                            timestamp_millis INTEGER NOT NULL,
                            duration_seconds INTEGER NOT NULL DEFAULT 0,
                            transcription TEXT NOT NULL DEFAULT '',
                            is_read INTEGER NOT NULL DEFAULT 0
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }

            v1Helper.writableDatabase.use { db ->
                db.insert("block_rules", null, ContentValues().apply {
                    put("raw_pattern", "+1800*")
                    put("normalized_pattern", "+1800*")
                    put("kind", "WILDCARD")
                    put("label", "Toll free")
                    put("enabled", 1)
                    put("match_count", 3)
                    put("created_at_millis", 1000L)
                })
                db.insert("local_contacts", null, ContentValues().apply {
                    put("display_name", "Mom")
                    put("phone_number", "+919876543210")
                    put("created_at_millis", 1000L)
                })
                db.insert("local_call_logs", null, ContentValues().apply {
                    put("number", "+919876543210")
                    put("call_type", "OUTGOING")
                    put("timestamp_millis", 2000L)
                    put("duration_seconds", 30L)
                })
            }
            v1Helper.close()

            // Reopen with current AppDatabaseHelper (v3)
            AppDatabaseHelper(context, upgradeDbName).use { upgraded ->
                val db = upgraded.readableDatabase
                assertEquals(AppDatabaseHelper.DATABASE_VERSION, db.version)

                // Existing v1 rows preserved
                db.rawQuery("SELECT raw_pattern, match_count FROM block_rules", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("+1800*", c.getString(0))
                    assertEquals(3, c.getInt(1))
                }
                db.rawQuery("SELECT display_name FROM local_contacts", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("Mom", c.getString(0))
                }
                db.rawQuery("SELECT number FROM local_call_logs", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("+919876543210", c.getString(0))
                }

                // sim_label column added safely
                val columns = mutableSetOf<String>()
                db.rawQuery("PRAGMA table_info(local_call_logs)", null).use { c ->
                    val nameIdx = c.getColumnIndex("name")
                    while (c.moveToNext()) columns.add(c.getString(nameIdx))
                }
                assertTrue("sim_label" in columns)

                // All 4 new tables exist
                val tables = mutableSetOf<String>()
                db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                    while (c.moveToNext()) tables.add(c.getString(0))
                }
                assertTrue(AppDatabaseHelper.TABLE_IVR_SHORTCUTS in tables)
                assertTrue(AppDatabaseHelper.TABLE_CALL_NOTES in tables)
                assertTrue(AppDatabaseHelper.TABLE_SPEED_DIALS in tables)
                assertTrue(AppDatabaseHelper.TABLE_PREFERRED_SIMS in tables)
                assertTrue(AppDatabaseHelper.TABLE_SPAM_REPUTATION in tables)
            }
        } finally {
            context.deleteDatabase(upgradeDbName)
        }
    }

    @Test
    fun `IvrShortcutsRepository supports CRUD and normalized India and global number matching`() {
        val s1 = ivrRepo.saveShortcut("+91 98765 43210", "Speak to Agent", " ,1,,0# ")
        val s2 = ivrRepo.saveShortcut("+91 98765 43210", "Meeting PIN", "492018#")
        assertNotNull(s1)
        assertNotNull(s2)
        assertEquals(",1,,0#", s1!!.dtmfSequence)
        assertEquals(2, ivrRepo.shortcutsFlow.value.size)

        val edited = ivrRepo.saveShortcut(
            phoneNumber = "+919876543210",
            label = "Talk to Advisor",
            dtmfSequence = ",2,,0#",
            existingId = s1.id,
        )
        assertEquals(s1.id, edited?.id)
        assertEquals("Talk to Advisor", edited?.label)

        val matchedIndia = ivrRepo.shortcutsForNumber("09876543210", defaultCountryIso = "IN")
        assertEquals(2, matchedIndia.size)
        assertEquals(listOf("Talk to Advisor", "Meeting PIN"), matchedIndia.map { it.label })

        ivrRepo.deleteShortcut(s2!!.id)
        assertEquals(1, ivrRepo.getShortcutsSnapshot().size)
        assertNull(ivrRepo.saveShortcut("+919876543210", "EmptySeq", "abc"))
    }

    @Test
    fun `CallNotesRepository pins in-call notes to CallLogRepository entries, supports 1-to-1 matching, and searches notes`() {
        val t1 = 1_700_000_100_000L
        val t2 = t1 + 3_600_000L // 1 hour later

        // In-call session note pinned to first call
        val sessionNote = callNotesRepo.saveInCallNote(
            sessionKey = "session-1",
            rawNumber = "+919876543210",
            noteText = "Confirm UPI ref 8841",
            callTimestampMillis = t1,
        )
        assertNotNull(sessionNote)
        assertEquals("Confirm UPI ref 8841", callNotesRepo.getNoteForInCallSession("session-1", "+919876543210")?.noteText)

        callLogRepo.recordLocalCall(
            number = "+919876543210",
            type = CallDirectionType.INCOMING,
            durationSeconds = 95L,
            timestampMillis = t1 + 2_000L,
            simLabel = "SIM 1 - Jio",
        )
        callLogRepo.recordLocalCall(
            number = "+919876543210",
            type = CallDirectionType.OUTGOING,
            durationSeconds = 40L,
            timestampMillis = t2,
            simLabel = "SIM 2 - Airtel",
        )

        val entries = callLogRepo.callLogsFlow.value
        assertEquals(2, entries.size)
        val olderEntry = entries.minBy { it.timestampMillis }
        val newerEntry = entries.maxBy { it.timestampMillis }
        assertEquals("SIM 1 - Jio", olderEntry.simLabel)
        assertEquals("Confirm UPI ref 8841", olderEntry.note)
        assertEquals("SIM 2 - Airtel", newerEntry.simLabel)
        assertNull(newerEntry.note)

        // Add note directly to newer call log entry and search
        callNotesRepo.saveCallLogNote(newerEntry, "Follow up Mumbai quote")
        callLogRepo.refresh()
        assertEquals("Follow up Mumbai quote", callLogRepo.callLogsFlow.value.first { it.id == newerEntry.id }.note)

        val searchByWord = callNotesRepo.searchNotes("Mumbai")
        assertEquals(1, searchByWord.size)
        assertEquals("Follow up Mumbai quote", searchByWord.first().noteText)

        val searchByNumber = callNotesRepo.searchNotes("9876543210")
        assertEquals(2, searchByNumber.size)

        // Saving empty in-call note clears it
        assertNull(callNotesRepo.saveInCallNote("session-1", "+919876543210", "   "))
        callNotesRepo.deleteNote(searchByWord.first().id)
        assertTrue(callNotesRepo.getNotesSnapshot().isEmpty())
    }

    @Test
    fun `SpeedDialRepository manages slots 2 to 9 and rejects invalid digits`() {
        assertFalse(speedDialRepo.assign(1, "*86", "Voicemail"))
        assertFalse(speedDialRepo.assign(0, "+18005550199", "Invalid"))
        assertFalse(speedDialRepo.assign(10, "+18005550199", "Invalid"))

        assertTrue(speedDialRepo.assign(2, "+919876543210", "Home"))
        assertTrue(speedDialRepo.assign(9, "+14155550199", "Office"))
        assertEquals(2, speedDialRepo.speedDialsFlow.value.size)
        assertEquals("+919876543210", speedDialRepo.getSpeedDialsSnapshot()[2]?.phoneNumber)

        // Overwrite slot 2
        assertTrue(speedDialRepo.assign(2, "+919876500000", "Home 2"))
        assertEquals("+919876500000", speedDialRepo.speedDialsFlow.value[2]?.phoneNumber)

        speedDialRepo.clear(2)
        assertNull(speedDialRepo.getSpeedDialsSnapshot()[2])
        assertEquals(1, speedDialRepo.speedDialsFlow.value.size)
    }

    @Test
    fun `PreferredSimRepository and DialerCallController route call with contact preferred SIM`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val telecomManager = app.getSystemService(TelecomManager::class.java)
        val sim1Handle = PhoneAccountHandle(ComponentName(app, PhoneInCallService::class.java), "sim-1")
        val sim2Handle = PhoneAccountHandle(ComponentName(app, PhoneInCallService::class.java), "sim-2")

        try {
            val acc1 = PhoneAccount.builder(sim1Handle, "SIM 1 - Airtel")
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                .build()
            val acc2 = PhoneAccount.builder(sim2Handle, "SIM 2 - Jio")
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                .build()
            telecomManager.registerPhoneAccount(acc1)
            telecomManager.registerPhoneAccount(acc2)
            shadowOf(telecomManager).enablePhoneAccount(sim1Handle, true)
            shadowOf(telecomManager).enablePhoneAccount(sim2Handle, true)

            // Isolated repo normalized lookup
            val option2 = SimAccountOption(
                index = 1,
                label = "SIM 2 - Jio",
                accountId = sim2Handle.id,
                componentName = sim2Handle.componentName.flattenToString(),
            )
            assertTrue(preferredSimRepo.setPreferredSim("(415) 555-0101", option2))
            assertEquals("SIM 2 - Jio", preferredSimRepo.getPreferredSimForNumber("+14155550101", "US")?.simLabel)
            preferredSimRepo.clearPreferredSimForNumbers(listOf("+14155550101"))
            assertNull(preferredSimRepo.getPreferredSimForNumber("+14155550101", "US"))

            // End-to-end DialerCallController with MyPhoneApplication container
            shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)
            val simOptions = app.container.preferredSimRepository.getAvailableSimOptions(app)
            val jioOption = simOptions.first { it.label == "SIM 2 - Jio" }
            assertTrue(app.container.preferredSimRepository.setPreferredSim("+919876543210", jioOption))

            DialerCallController.placeCall(app, "+919876543210")

            val placed = shadowOf(telecomManager).allOutgoingCalls.lastOrNull()
            assertNotNull("Expected outgoing call placed through TelecomManager", placed)
            assertEquals("tel:%2B919876543210", placed!!.address.toString())
            @Suppress("DEPRECATION")
            val attachedHandle = placed.extras.getParcelable<PhoneAccountHandle>(
                TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE
            )
            assertEquals(sim2Handle, attachedHandle)

            val localCall = app.container.callLogRepository.callLogsFlow.value.firstOrNull {
                it.number == "+919876543210"
            }
            assertNotNull(localCall)
            assertEquals("SIM 2 - Jio", localCall?.simLabel)
        } finally {
            app.container.preferredSimRepository.clearPreferredSimForNumbers(listOf("+919876543210"))
            app.container.callLogRepository.clearAll()
            telecomManager.unregisterPhoneAccount(sim1Handle)
            telecomManager.unregisterPhoneAccount(sim2Handle)
        }
    }

    @Test
    fun `SettingsRepository defaults and persists new Feature 2 and 4 toggles and AndroidManifest has no INTERNET permission`() = runTest {
        val defaults = AppSettings()
        assertFalse(defaults.allowRepeatCallerBreakthrough)
        assertEquals(BlockingScheduleMode.STRICTLY_ALL, defaults.blockingScheduleMode)
        assertTrue(defaults.flipToSilenceEnabled)
        assertEquals(CallerIdAnnouncerMode.NEVER, defaults.callerIdAnnouncerMode)

        settingsRepo.setFlipToSilenceEnabled(false)
        settingsRepo.setCallerIdAnnouncerMode(CallerIdAnnouncerMode.HEADSET_ONLY)
        val snap = settingsRepo.readSnapshotBlocking()
        assertFalse(snap.flipToSilenceEnabled)
        assertEquals(CallerIdAnnouncerMode.HEADSET_ONLY, snap.callerIdAnnouncerMode)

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
        assertFalse("Manifest must not request INTERNET permission", Manifest.permission.INTERNET in requested)
    }
}
