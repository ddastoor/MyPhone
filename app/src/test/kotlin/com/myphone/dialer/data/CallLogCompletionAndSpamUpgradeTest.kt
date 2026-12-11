package com.myphone.dialer.data

import kotlinx.coroutines.flow.first
import android.Manifest
import android.app.Notification
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Build
import android.provider.CallLog
import android.telecom.Call
import android.telecom.Connection
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CallNotificationActionReceiver
import com.myphone.dialer.telecom.CallNotificationManager
import com.myphone.dialer.telecom.DialerCallController
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.PhoneCallScreeningService
import com.myphone.dialer.telecom.PhoneInCallService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallLogCompletionAndSpamUpgradeTest {

    private class FakeCallLogProvider : ContentProvider() {
        val rows = CopyOnWriteArrayList<ContentValues>()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cols = projection ?: arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
                CallLog.Calls.CACHED_NUMBER_LABEL,
                CallLog.Calls.GEOCODED_LOCATION,
                CallLog.Calls.CACHED_PHOTO_URI,
                CallLog.Calls.PHONE_ACCOUNT_ID,
                CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
            )
            val cursor = MatrixCursor(cols)
            rows.sortedByDescending { it.getAsLong(CallLog.Calls.DATE) ?: 0L }.forEach { row ->
                cursor.addRow(cols.map { col -> row.get(col) }.toTypedArray())
            }
            return cursor
        }

        override fun getType(uri: Uri): String? = CallLog.Calls.CONTENT_TYPE
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private fun buildDetails(
        telecomCallId: String,
        state: Int,
        number: String,
        direction: Int,
        creationTimeMillis: Long,
        connectTimeMillis: Long = 0L,
        verificationStatus: Int = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        accountHandle: PhoneAccountHandle? = null,
        disconnectCause: DisconnectCause? = null,
    ): Call.Details {
        val details = Shadow.newInstanceOf(Call.Details::class.java)
        ReflectionHelpers.setField(details, "mTelecomCallId", telecomCallId)
        ReflectionHelpers.setField(details, "mState", state)
        ReflectionHelpers.setField(details, "mHandle", Uri.fromParts("tel", number, null))
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        ReflectionHelpers.setField(details, "mCallDirection", direction)
        ReflectionHelpers.setField(details, "mCreationTimeMillis", creationTimeMillis)
        ReflectionHelpers.setField(details, "mConnectTimeMillis", connectTimeMillis)
        ReflectionHelpers.setField(details, "mCallerNumberVerificationStatus", verificationStatus)
        ReflectionHelpers.setField(details, "mAccountHandle", accountHandle)
        ReflectionHelpers.setField(details, "mDisconnectCause", disconnectCause)
        return details
    }

    private fun buildTelecomCall(
        service: PhoneInCallService,
        telecomCallId: String,
        state: Int,
        details: Call.Details,
        recordedAdapterActions: MutableList<String>,
    ): Call {
        val phone = ReflectionHelpers.getField<Any>(service, "mPhone")
        val iInCallAdapterClass = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val proxy = Proxy.newProxyInstance(
            iInCallAdapterClass.classLoader,
            arrayOf(iInCallAdapterClass),
        ) { _, method, _ ->
            recordedAdapterActions.add(method.name)
            null
        }
        val inCallAdapter = ReflectionHelpers.callConstructor(
            Class.forName("android.telecom.InCallAdapter"),
            ReflectionHelpers.ClassParameter.from(iInCallAdapterClass, proxy),
        )
        val call = ReflectionHelpers.callConstructor(
            Call::class.java,
            ReflectionHelpers.ClassParameter.from(Class.forName("android.telecom.Phone"), phone),
            ReflectionHelpers.ClassParameter.from(String::class.java, telecomCallId),
            ReflectionHelpers.ClassParameter.from(Class.forName("android.telecom.InCallAdapter"), inCallAdapter),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, state),
            ReflectionHelpers.ClassParameter.from(String::class.java, service.packageName),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 34),
        )
        ReflectionHelpers.setField(call, "mDetails", details)
        return call
    }

    private fun dispatchStateChange(call: Call, newState: Int, updatedDetails: Call.Details) {
        ReflectionHelpers.setField(call, "mState", newState)
        ReflectionHelpers.setField(call, "mDetails", updatedDetails)
        val records = ReflectionHelpers.getField<List<Any>>(call, "mCallbackRecords")
        records.toList().forEach { record ->
            val cb = ReflectionHelpers.getField<Call.Callback>(record, "mCallback")
            cb.onStateChanged(call, newState)
        }
    }

    @Test
    fun `notification popup answer and hangup records completed incoming call immediately once even without READ_CALL_LOG`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val telecomManager = app.getSystemService(TelecomManager::class.java)
        val simHandle = PhoneAccountHandle(ComponentName(app, PhoneInCallService::class.java), "sim-jio")
        val serviceController = Robolectric.buildService(PhoneInCallService::class.java).create()
        val service = serviceController.get()

        try {
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALL_LOG)
            app.container.callLogRepository.clearAll()

            val acc = PhoneAccount.builder(simHandle, "SIM 1 - Jio")
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                .build()
            telecomManager.registerPhoneAccount(acc)
            shadowOf(telecomManager).enablePhoneAccount(simHandle, true)

            val adapterActions = mutableListOf<String>()
            val startedAt = System.currentTimeMillis() - 10_000L
            val ringingDetails = buildDetails(
                telecomCallId = "tc-popup-1",
                state = Call.STATE_RINGING,
                number = "+919820417392",
                direction = Call.Details.DIRECTION_INCOMING,
                creationTimeMillis = startedAt,
                accountHandle = simHandle,
            )
            val call = buildTelecomCall(service, "tc-popup-1", Call.STATE_RINGING, ringingDetails, adapterActions)
            service.onCallAdded(call)

            // Answer via heads-up notification popup broadcast receiver
            val receiver = CallNotificationActionReceiver()
            receiver.onReceive(app, Intent(CallNotificationManager.ACTION_ANSWER))
            assertTrue("Expected answerCall to be invoked", "answerCall" in adapterActions)

            // Transition to ACTIVE with connectTimeMillis 6s ago
            val connectAt = System.currentTimeMillis() - 6_000L
            val activeDetails = buildDetails(
                telecomCallId = "tc-popup-1",
                state = Call.STATE_ACTIVE,
                number = "+919820417392",
                direction = Call.Details.DIRECTION_INCOMING,
                creationTimeMillis = startedAt,
                connectTimeMillis = connectAt,
                accountHandle = simHandle,
            )
            dispatchStateChange(call, Call.STATE_ACTIVE, activeDetails)

            // Hang up via ongoing notification popup action
            receiver.onReceive(app, Intent(CallNotificationManager.ACTION_HANGUP))
            assertTrue("Expected disconnectCall to be invoked", "disconnectCall" in adapterActions)

            // Both STATE_DISCONNECTED and onCallRemoved fire -> must record exactly ONE entry
            val disconnectedDetails = buildDetails(
                telecomCallId = "tc-popup-1",
                state = Call.STATE_DISCONNECTED,
                number = "+919820417392",
                direction = Call.Details.DIRECTION_INCOMING,
                creationTimeMillis = startedAt,
                connectTimeMillis = connectAt,
                accountHandle = simHandle,
                disconnectCause = DisconnectCause(DisconnectCause.LOCAL),
            )
            dispatchStateChange(call, Call.STATE_DISCONNECTED, disconnectedDetails)
            service.onCallRemoved(call)

            val entries = app.container.callLogRepository.callLogsFlow.value
                .filter { it.number == "+919820417392" }
            assertEquals("Completed incoming call must appear once with zero duplicates", 1, entries.size)
            val entry = entries.first()
            assertEquals(CallDirectionType.INCOMING, entry.type)
            assertTrue("Expected duration >= 5s, got ${entry.durationSeconds}", entry.durationSeconds >= 5L)
            assertEquals("SIM 1 - Jio", entry.simLabel)
            assertEquals(startedAt, entry.timestampMillis)
        } finally {
            app.container.callLogRepository.clearAll()
            telecomManager.unregisterPhoneAccount(simHandle)
            serviceController.destroy()
        }
    }

    @Test
    fun `notification popup decline records REJECTED and unanswered disconnect records MISSED`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val serviceController = Robolectric.buildService(PhoneInCallService::class.java).create()
        val service = serviceController.get()

        try {
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALL_LOG)
            app.container.callLogRepository.clearAll()

            val actions = mutableListOf<String>()
            val receiver = CallNotificationActionReceiver()

            // 1. Declined via notification popup
            val declineDetails = buildDetails(
                telecomCallId = "tc-decline-1",
                state = Call.STATE_RINGING,
                number = "+14158927401",
                direction = Call.Details.DIRECTION_INCOMING,
                creationTimeMillis = System.currentTimeMillis() - 3_000L,
            )
            val declineCall = buildTelecomCall(service, "tc-decline-1", Call.STATE_RINGING, declineDetails, actions)
            service.onCallAdded(declineCall)
            receiver.onReceive(app, Intent(CallNotificationManager.ACTION_DECLINE))
            assertTrue(actions.any { it.startsWith("rejectCall") })

            dispatchStateChange(
                declineCall,
                Call.STATE_DISCONNECTED,
                buildDetails(
                    telecomCallId = "tc-decline-1",
                    state = Call.STATE_DISCONNECTED,
                    number = "+14158927401",
                    direction = Call.Details.DIRECTION_INCOMING,
                    creationTimeMillis = declineDetails.creationTimeMillis,
                    disconnectCause = DisconnectCause(DisconnectCause.REJECTED),
                ),
            )

            // 2. Missed call (rings, never answered/declined, remote disconnects)
            val missedStart = System.currentTimeMillis() - 1_000L
            val missedDetails = buildDetails(
                telecomCallId = "tc-missed-1",
                state = Call.STATE_RINGING,
                number = "+14158927402",
                direction = Call.Details.DIRECTION_INCOMING,
                creationTimeMillis = missedStart,
            )
            val missedCall = buildTelecomCall(service, "tc-missed-1", Call.STATE_RINGING, missedDetails, actions)
            service.onCallAdded(missedCall)
            dispatchStateChange(
                missedCall,
                Call.STATE_DISCONNECTED,
                buildDetails(
                    telecomCallId = "tc-missed-1",
                    state = Call.STATE_DISCONNECTED,
                    number = "+14158927402",
                    direction = Call.Details.DIRECTION_INCOMING,
                    creationTimeMillis = missedStart,
                    disconnectCause = DisconnectCause(DisconnectCause.MISSED),
                ),
            )

            val logs = app.container.callLogRepository.callLogsFlow.value
            val rejected = logs.firstOrNull { it.number == "+14158927401" }
            val missed = logs.firstOrNull { it.number == "+14158927402" }
            assertNotNull(rejected)
            assertEquals(CallDirectionType.REJECTED, rejected?.type)
            assertEquals(0L, rejected?.durationSeconds)
            assertNotNull(missed)
            assertEquals(CallDirectionType.MISSED, missed?.type)
            assertEquals(0L, missed?.durationSeconds)
        } finally {
            app.container.callLogRepository.clearAll()
            serviceController.destroy()
        }
    }

    @Test
    fun `DialerCallController outgoing 0s local row is reconciled in-place on completion without duplicates`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val telecomManager = app.getSystemService(TelecomManager::class.java)
        val sim2Handle = PhoneAccountHandle(ComponentName(app, PhoneInCallService::class.java), "sim-airtel")

        try {
            shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALL_LOG)
            app.container.callLogRepository.clearAll()

            val acc2 = PhoneAccount.builder(sim2Handle, "SIM 2 - Airtel")
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                .build()
            telecomManager.registerPhoneAccount(acc2)
            shadowOf(telecomManager).enablePhoneAccount(sim2Handle, true)

            DialerCallController.placeCall(app, "+919820417392")

            val afterPlace = app.container.callLogRepository.callLogsFlow.value
                .filter { it.number == "+919820417392" }
            assertEquals(1, afterPlace.size)
            assertEquals(0L, afterPlace.first().durationSeconds)
            assertEquals(CallDirectionType.OUTGOING, afterPlace.first().type)

            // Completion updates existing 0s outgoing row rather than inserting a second row
            app.container.callLogRepository.recordCompletedCall(
                number = "+919820417392",
                type = CallDirectionType.OUTGOING,
                durationSeconds = 37L,
                simLabel = "SIM 2 - Airtel",
            )

            val afterComplete = app.container.callLogRepository.callLogsFlow.value
                .filter { it.number == "+919820417392" }
            assertEquals("Reconciled outgoing call must not duplicate", 1, afterComplete.size)
            assertEquals(37L, afterComplete.first().durationSeconds)
            assertEquals("SIM 2 - Airtel", afterComplete.first().simLabel)
        } finally {
            app.container.callLogRepository.clearAll()
            telecomManager.unregisterPhoneAccount(sim2Handle)
        }
    }

    @Test
    fun `CallLogRepository registers ContentObserver and schedulePostDisconnectRefresh reconciles delayed system CallLog row 1-to-1`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_lag_reconcile_${System.nanoTime()}.db"
        val dsFile = File(context.filesDir, "test_lag_reconcile_${System.nanoTime()}.preferences_pb")
        val fakeProvider = FakeCallLogProvider()
        val previousProvider = ShadowContentResolver.getProvider(CallLog.Calls.CONTENT_URI)
        val dbHelper = AppDatabaseHelper(context, dbName)
        try {
            shadowOf(context as android.app.Application).grantPermissions(Manifest.permission.READ_CALL_LOG)
            ShadowContentResolver.registerProviderInternal(CallLog.AUTHORITY, fakeProvider)

            val dataStore = PreferenceDataStoreFactory.create { dsFile }
            val settingsRepo = SettingsRepository(context, dataStore)
            runBlocking { settingsRepo.setDefaultCountryIsoOverride("IN") }
            val spamRepo = SpamReputationRepository(dbHelper, settingsRepo)
            val blockedRepo = BlockedNumbersRepository(context, dbHelper, settingsRepo, spamRepo)
            val contactsRepo = ContactsRepository(context, dbHelper)
            val callLogRepo = CallLogRepository(
                context = context,
                dbHelper = dbHelper,
                contactsRepository = contactsRepo,
                blockedNumbersRepository = blockedRepo,
                spamReputationRepository = spamRepo,
                settingsRepository = settingsRepo,
            )

            assertTrue(
                "ContentObserver must be registered when READ_CALL_LOG is held",
                shadowOf(context.contentResolver).getContentObservers(CallLog.Calls.CONTENT_URI).isNotEmpty(),
            )

            // Telecom has NOT written CallLog.Calls yet when call disconnects -> local fallback shows immediately
            val callStart = System.currentTimeMillis()
            callLogRepo.recordCompletedCall(
                number = "+919820417392",
                type = CallDirectionType.INCOMING,
                durationSeconds = 45L,
                timestampMillis = callStart,
                simLabel = "SIM 1 - Jio",
            )
            val immediate = callLogRepo.callLogsFlow.value
            assertEquals(1, immediate.size)
            assertTrue(immediate.first().isLocalOnly)
            assertEquals("SIM 1 - Jio", immediate.first().simLabel)

            // Schedule delayed post-disconnect refresh (400ms / 1500ms) while Telecom writes system row lazily
            callLogRepo.schedulePostDisconnectRefresh()
            fakeProvider.rows.add(
                ContentValues().apply {
                    put(CallLog.Calls._ID, 9001L)
                    put(CallLog.Calls.NUMBER, "09820417392")
                    put(CallLog.Calls.CACHED_NAME, "")
                    put(CallLog.Calls.TYPE, CallLog.Calls.INCOMING_TYPE)
                    put(CallLog.Calls.DATE, callStart + 2_000L)
                    put(CallLog.Calls.DURATION, 45L)
                    putNull(CallLog.Calls.CACHED_NUMBER_LABEL)
                    putNull(CallLog.Calls.GEOCODED_LOCATION)
                    putNull(CallLog.Calls.CACHED_PHOTO_URI)
                    putNull(CallLog.Calls.PHONE_ACCOUNT_ID)
                    putNull(CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME)
                }
            )

            // Wait for 400ms/1500ms delayed refresh on Dispatchers.IO to reconcile 1-to-1
            val deadline = System.currentTimeMillis() + 3_500L
            while (System.currentTimeMillis() < deadline) {
                val cur = callLogRepo.callLogsFlow.value
                if (cur.size == 1 && !cur.first().isLocalOnly) break
                Thread.sleep(50L)
            }

            val reconciled = callLogRepo.callLogsFlow.value
            assertEquals("Delayed system row must replace local row with zero duplicates", 1, reconciled.size)
            assertFalse("Expected system row to replace local row", reconciled.first().isLocalOnly)
            assertEquals(9001L, reconciled.first().id)
            assertEquals("SIM 1 - Jio", reconciled.first().simLabel)

            // Also verify ContentObserver reacts to system notifyChange when a second call arrives
            fakeProvider.rows.add(
                ContentValues().apply {
                    put(CallLog.Calls._ID, 9002L)
                    put(CallLog.Calls.NUMBER, "+14158927401")
                    put(CallLog.Calls.CACHED_NAME, "")
                    put(CallLog.Calls.TYPE, CallLog.Calls.MISSED_TYPE)
                    put(CallLog.Calls.DATE, callStart + 120_000L)
                    put(CallLog.Calls.DURATION, 0L)
                }
            )
            context.contentResolver.notifyChange(CallLog.Calls.CONTENT_URI, null)
            shadowOf(android.os.Looper.getMainLooper()).idle()
            // The observer refresh now runs debounced on a background dispatcher.
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeout(5_000L) {
                    callLogRepo.callLogsFlow.first { it.size == 2 }
                }
            }

            assertEquals(2, callLogRepo.callLogsFlow.value.size)
            assertTrue(callLogRepo.callLogsFlow.value.any { it.id == 9002L && it.type == CallDirectionType.MISSED })
        } finally {
            ShadowContentResolver.registerProviderInternal(CallLog.AUTHORITY, previousProvider)
            dbHelper.close()
            context.deleteDatabase(dbName)
            dsFile.delete()
        }
    }

    @Test
    fun `AppDatabaseHelper migrates non-destructively from v2 to v3 preserving all rows and creating spam_reputation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val upgradeDbName = "test_v2_to_v3_${System.nanoTime()}.db"
        try {
            val v2Helper = object : SQLiteOpenHelper(context, upgradeDbName, null, 2) {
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
                }

                override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }

            v2Helper.writableDatabase.use { db ->
                db.insert("block_rules", null, ContentValues().apply {
                    put("raw_pattern", "+91140*")
                    put("normalized_pattern", "+91140*")
                    put("kind", "WILDCARD")
                    put("label", "Telemarketer")
                    put("created_at_millis", 1000L)
                })
                db.insert("speed_dials", null, ContentValues().apply {
                    put("digit", 2)
                    put("phone_number", "+919876543210")
                    put("display_label", "Home")
                    put("updated_at_millis", 2000L)
                })
                db.insert("call_notes", null, ContentValues().apply {
                    put("phone_key", "+919876543210")
                    put("display_number", "+919876543210")
                    put("note_text", "Existing note")
                    put("call_timestamp_millis", 3000L)
                    put("updated_at_millis", 3000L)
                })
                db.insert("local_call_logs", null, ContentValues().apply {
                    put("number", "+919876543210")
                    put("call_type", "INCOMING")
                    put("timestamp_millis", 4000L)
                    put("duration_seconds", 60L)
                    put("sim_label", "SIM 1")
                })
            }
            v2Helper.close()

            AppDatabaseHelper(context, upgradeDbName).use { upgraded ->
                val db = upgraded.readableDatabase
                assertTrue(db.version >= 3)
                assertEquals(AppDatabaseHelper.DATABASE_VERSION, db.version)

                val tables = mutableSetOf<String>()
                db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                    while (c.moveToNext()) tables.add(c.getString(0))
                }
                assertTrue(AppDatabaseHelper.TABLE_SPAM_REPUTATION in tables)

                db.rawQuery("SELECT raw_pattern FROM block_rules", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("+91140*", c.getString(0))
                }
                db.rawQuery("SELECT phone_number, display_label FROM speed_dials WHERE digit = 2", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("+919876543210", c.getString(0))
                    assertEquals("Home", c.getString(1))
                }
                db.rawQuery("SELECT note_text FROM call_notes", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("Existing note", c.getString(0))
                }
                db.rawQuery("SELECT sim_label FROM local_call_logs", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("SIM 1", c.getString(0))
                }
            }
        } finally {
            context.deleteDatabase(upgradeDbName)
        }
    }

    @Test
    fun `SpamReputationRepository persists user spam reports and Not Spam overrides across DB reopen`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_spam_repo_${System.nanoTime()}.db"
        val dsFile = File(context.filesDir, "test_spam_repo_${System.nanoTime()}.preferences_pb")
        val dbHelper = AppDatabaseHelper(context, dbName)
        try {
            val dataStore = PreferenceDataStoreFactory.create { dsFile }
            val settingsRepo = SettingsRepository(context, dataStore)
            settingsRepo.setDefaultCountryIsoOverride("IN")
            val spamRepo = SpamReputationRepository(dbHelper, settingsRepo)

            val firstReport = spamRepo.reportSpam("+91 98765 43210", SpamCategory.LOAN_PROMO)
            assertNotNull(firstReport)
            assertEquals(SpamVerdict.USER_REPORTED_SPAM, firstReport?.verdict)
            assertEquals(1, firstReport?.reportCount)

            val secondReport = spamRepo.reportSpam("09876543210", SpamCategory.SCAM_FRAUD, "Fake KYC")
            assertEquals(2, secondReport?.reportCount)
            assertEquals(SpamCategory.SCAM_FRAUD, secondReport?.category)
            assertTrue(spamRepo.reputationFlow.value.isNotEmpty())

            // Reopen repository on same DB -> persisted
            dbHelper.close()
            val reopenedHelper = AppDatabaseHelper(context, dbName)
            try {
                val reopenedRepo = SpamReputationRepository(reopenedHelper, settingsRepo)
                val assessed = reopenedRepo.assessNumber("+919876543210")
                assertEquals(SpamVerdict.USER_REPORTED_SPAM, assessed.verdict)
                assertEquals(SpamCategory.SCAM_FRAUD, assessed.category)
                assertEquals(2, assessed.userReportCount)

                // Mark Not Spam overrides 140* heuristic permanently
                reopenedRepo.reportSpam("+911409123456", SpamCategory.TELEMARKETER)
                assertEquals(SpamVerdict.USER_REPORTED_SPAM, reopenedRepo.assessNumber("+911409123456").verdict)

                reopenedRepo.markNotSpam("+911409123456")
                val safeAssessment = reopenedRepo.assessNumber(
                    rawNumber = "+911409123456",
                    verificationStatus = Connection.VERIFICATION_STATUS_FAILED,
                )
                assertEquals(SpamVerdict.VERIFIED_SAFE, safeAssessment.verdict)
                assertTrue(safeAssessment.isVerifiedSafe)
                assertFalse(safeAssessment.isSpam)

                // Clear reputation restores heuristic assessment
                reopenedRepo.clearReputation("+911409123456")
                assertEquals(SpamVerdict.SUSPECTED_SPAM, reopenedRepo.assessNumber("+911409123456").verdict)
            } finally {
                reopenedHelper.close()
            }
        } finally {
            dbHelper.close()
            context.deleteDatabase(dbName)
            dsFile.delete()
        }
    }

    @Test
    fun `PhoneCallScreeningService, PhoneInCallService, and CallNotificationManager enforce WARN_ONLY, SILENCE_SPAM_RINGER, and AUTO_REJECT_SPAM`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val screeningService = Robolectric.buildService(PhoneCallScreeningService::class.java).create().get()
        val inCallController = Robolectric.buildService(PhoneInCallService::class.java).create()
        val inCallService = inCallController.get()

        try {
            runBlocking {
                app.container.settingsRepository.setDefaultCountryIsoOverride("IN")
                app.container.settingsRepository.setShowCallerAndSpamId(true)
                app.container.settingsRepository.setFilterSuspectedSpam(false)
                app.container.settingsRepository.setSpamProtectionMode(SpamProtectionMode.WARN_ONLY)
                app.container.settingsRepository.setStrictTelemarketerScreening(false)
            }

            // 1. WARN_ONLY -> allows 140* without silencing
            val (warnDecision, warnResp) = screeningService.screenCallValues(
                rawHandle = "+911409123456",
                isIncoming = true,
                presentation = TelecomManager.PRESENTATION_ALLOWED,
                verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
            )
            assertEquals(BlockDecision.Allowed, warnDecision)
            assertFalse(warnResp.disallowCall)
            assertFalse(warnResp.silenceCall)

            // 2. SILENCE_SPAM_RINGER -> allows call but sets silenceCall = true
            runBlocking {
                app.container.settingsRepository.setSpamProtectionMode(SpamProtectionMode.SILENCE_SPAM_RINGER)
            }
            val (silenceDecision, silenceResp) = screeningService.screenCallValues(
                rawHandle = "+911409123456",
                isIncoming = true,
                presentation = TelecomManager.PRESENTATION_ALLOWED,
                verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
            )
            assertEquals(BlockDecision.Allowed, silenceDecision)
            assertFalse(silenceResp.disallowCall)
            assertFalse(silenceResp.rejectCall)
            assertTrue(silenceResp.silenceCall)

            // Notification shows spam warning while preserving CallStyle channel & full-screen alert behavior
            val spamCallUi = ManagedCallUi(
                id = "spam-notif-1",
                number = "+911409123456",
                displayName = null,
                state = Call.STATE_RINGING,
                connectTimeMillis = 0L,
                isHoldable = false,
                isConference = false,
                verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
                spamVerdict = SpamVerdict.SUSPECTED_SPAM,
                spamCategory = SpamCategory.TELEMARKETER,
                spamReason = "TRAI 140 commercial telemarketer series",
            )
            val notif = CallNotificationManager.buildCallNotification(app, spamCallUi)
            assertEquals(CallNotificationManager.CHANNEL_INCOMING_CALL, notif.channelId)
            assertNotNull(notif.fullScreenIntent)
            assertTrue((notif.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)
            val text = notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            assertTrue("Expected spam warning in notification text, got '$text'", text.contains("Suspected spam"))
            inCallService.onCallStateUpdated(spamCallUi)
            inCallService.onAllCallsEnded()

            // 3. AUTO_REJECT_SPAM -> blocks 140* as SUSPECTED_SPAM, unless marked Not Spam
            runBlocking {
                app.container.settingsRepository.setSpamProtectionMode(SpamProtectionMode.AUTO_REJECT_SPAM)
            }
            val (rejectDecision, rejectResp) = screeningService.screenCallValues(
                rawHandle = "+911409123456",
                isIncoming = true,
                presentation = TelecomManager.PRESENTATION_ALLOWED,
                verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
            )
            assertTrue(rejectDecision is BlockDecision.Blocked)
            assertEquals(BlockReason.SUSPECTED_SPAM, (rejectDecision as BlockDecision.Blocked).reason)
            assertTrue(rejectResp.disallowCall)
            assertTrue(rejectResp.rejectCall)
            assertTrue(rejectResp.silenceCall)

            // Marked Not Spam overrides AUTO_REJECT_SPAM
            app.container.spamReputationRepository.markNotSpam("+911409123456")
            val (safeDecision, safeResp) = screeningService.screenCallValues(
                rawHandle = "+911409123456",
                isIncoming = true,
                presentation = TelecomManager.PRESENTATION_ALLOWED,
                verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
            )
            assertEquals(BlockDecision.Allowed, safeDecision)
            assertFalse(safeResp.disallowCall)
        } finally {
            app.container.spamReputationRepository.clearReputation("+911409123456")
            app.container.blockedNumbersRepository.clearBlockedLogs()
            app.container.callLogRepository.clearAll()
            runBlocking {
                app.container.settingsRepository.setDefaultCountryIsoOverride("")
                app.container.settingsRepository.setSpamProtectionMode(SpamProtectionMode.WARN_ONLY)
                app.container.settingsRepository.setFilterSuspectedSpam(false)
                app.container.settingsRepository.setStrictTelemarketerScreening(false)
            }
            inCallController.destroy()
        }
    }

    @Test
    fun `SettingsRepository persists spam and All-tab visibility settings and manifest preserves zero INTERNET and MyPhone label`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dsFile = File(context.filesDir, "test_crq_settings_${System.nanoTime()}.preferences_pb")
        try {
            val defaults = AppSettings()
            assertEquals(SpamProtectionMode.WARN_ONLY, defaults.spamProtectionMode)
            assertFalse(defaults.strictTelemarketerScreening)
            assertFalse(defaults.hideBlockedAndSpamInAllRecents)

            val ds1 = PreferenceDataStoreFactory.create { dsFile }
            val repo1 = SettingsRepository(context, ds1)
            repo1.setSpamProtectionMode(SpamProtectionMode.SILENCE_SPAM_RINGER)
            repo1.setStrictTelemarketerScreening(true)
            repo1.setHideBlockedAndSpamInAllRecents(true)

            val snap = repo1.readSnapshotBlocking()
            assertEquals(SpamProtectionMode.SILENCE_SPAM_RINGER, snap.spamProtectionMode)
            assertTrue(snap.strictTelemarketerScreening)
            assertTrue(snap.hideBlockedAndSpamInAllRecents)

            // Verify AndroidManifest has zero INTERNET permission and MyPhone label
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            }
            val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
            assertFalse("App must remain 100% offline with zero INTERNET permission", Manifest.permission.INTERNET in permissions)
            assertEquals("MyPhone", context.getString(R.string.app_name))
        } finally {
            dsFile.delete()
        }
    }
}
