package com.myphone.dialer.data

import android.Manifest
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.CallLog
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Android's call log, as far as deleting from Recents uses it (in-memory SQLite). */
class FakeCallLogProvider : ContentProvider() {
    lateinit var db: SQLiteDatabase
    override fun onCreate(): Boolean {
        db = SQLiteDatabase.create(null)
        db.execSQL(
            "CREATE TABLE calls (_id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT, type INTEGER, date INTEGER, " +
                "duration INTEGER DEFAULT 0, name TEXT, presentation INTEGER DEFAULT 1)",
        )
        return true
    }
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? =
        db.query("calls", p?.filter { it in COLUMNS }?.toTypedArray(), s, a, null, null, o)
    override fun insert(uri: Uri, values: ContentValues?): Uri = ContentUris.withAppendedId(uri, db.insert("calls", null, values))
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = db.update("calls", values, s, a)
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = db.delete("calls", s, a)
    override fun getType(uri: Uri): String? = null
    fun add(number: String, type: Int, date: Long): Long =
        db.insert("calls", null, ContentValues().apply { put("number", number); put("type", type); put("date", date) })
    fun types(): List<Int> = db.rawQuery("SELECT type FROM calls ORDER BY date", null).use { c ->
        buildList { while (c.moveToNext()) add(c.getInt(0)) }
    }
    companion object {
        val COLUMNS = setOf("_id", "number", "type", "date", "duration", "name", "presentation")
    }
}

/**
 * Regression: deleting a Recents entry also deleted other calls within 30 seconds from the same
 * number, e.g. the answered redial right after a blocked call.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecentsDeleteSafetyTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var callLog: FakeCallLogProvider
    private lateinit var dbHelper: AppDatabaseHelper
    private lateinit var dsFile: File
    private val dbName = "recents_delete_${System.nanoTime()}.db"

    @Before
    fun setUp() {
        callLog = Robolectric.setupContentProvider(FakeCallLogProvider::class.java, CallLog.AUTHORITY)
        shadowOf(context as android.app.Application).grantPermissions(Manifest.permission.WRITE_CALL_LOG)
        dbHelper = AppDatabaseHelper(context, dbName = dbName)
        dsFile = File(context.filesDir, "recents_delete_${System.nanoTime()}.preferences_pb")
    }

    @After
    fun tearDown() {
        dbHelper.close()
        context.deleteDatabase(dbName)
        dsFile.delete()
    }

    @Test
    fun `deleting a blocked call keeps the answered redial 20 seconds later`() {
        val settings = SettingsRepository(context, PreferenceDataStoreFactory.create { dsFile })
        val blocked = BlockedNumbersRepository(context, dbHelper, settings)
        val repo = CallLogRepository(context, dbHelper, ContactsRepository(context, dbHelper), blocked)
        val number = "+919820011223"
        val t = 1_765_000_000_000L
        callLog.add(number, CallLog.Calls.BLOCKED_TYPE, t)
        callLog.add(number, CallLog.Calls.INCOMING_TYPE, t + 20_000L)
        blocked.recordBlockedCall(number, BlockDecision.Blocked(BlockReason.SUSPECTED_SPAM), timestampMillis = t)
        val blockedLog = blocked.getBlockedLogsSnapshot().single()

        repo.deleteEntry(
            CallLogEntry(
                id = -(1_000_000L + blockedLog.id),
                number = number,
                cachedName = null,
                type = CallDirectionType.BLOCKED,
                timestampMillis = t,
            ),
        )

        assertEquals(listOf(CallLog.Calls.INCOMING_TYPE), callLog.types())
        assertEquals(0, blocked.getBlockedLogsSnapshot().size)
    }

    @Test
    fun `deleting an outgoing call never removes a blocked call from the same moment`() {
        val settings = SettingsRepository(context, PreferenceDataStoreFactory.create { dsFile })
        val blocked = BlockedNumbersRepository(context, dbHelper, settings)
        val repo = CallLogRepository(context, dbHelper, ContactsRepository(context, dbHelper), blocked)
        val number = "+919820011223"
        val t = 1_765_000_000_000L
        val outgoingId = callLog.add(number, CallLog.Calls.OUTGOING_TYPE, t)
        blocked.recordBlockedCall(number, BlockDecision.Blocked(BlockReason.SUSPECTED_SPAM), timestampMillis = t + 3_000L)

        repo.deleteEntry(CallLogEntry(id = outgoingId, number = number, cachedName = null, type = CallDirectionType.OUTGOING, timestampMillis = t))

        assertEquals(emptyList<Int>(), callLog.types())
        assertEquals(1, blocked.getBlockedLogsSnapshot().size)
    }
}
