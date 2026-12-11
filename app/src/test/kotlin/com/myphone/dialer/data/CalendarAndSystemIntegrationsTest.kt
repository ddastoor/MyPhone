package com.myphone.dialer.data

import android.Manifest
import android.app.Application
import android.app.role.RoleManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.Connection
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.ProcessTextDialActivity
import com.myphone.dialer.R
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.system.AppShortcutsPublisher
import com.myphone.dialer.system.SpamShieldTileService
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.PhoneInCallService
import com.myphone.dialer.ui.MainViewModel
import com.myphone.dialer.widget.FollowUpWidgetProvider
import com.myphone.dialer.widget.SpeedDialWidgetProvider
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
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.lang.reflect.Proxy
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarAndSystemIntegrationsTest {

    private class FakeCalendarProvider : ContentProvider() {
        val events = CopyOnWriteArrayList<ContentValues>()
        val attendees = CopyOnWriteArrayList<ContentValues>()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val uriStr = uri.toString()
            return when {
                uriStr.startsWith(CalendarContract.Instances.CONTENT_URI.toString()) -> {
                    val cols = projection ?: arrayOf(
                        CalendarContract.Instances.EVENT_ID,
                        CalendarContract.Instances.TITLE,
                        CalendarContract.Instances.BEGIN,
                        CalendarContract.Instances.END,
                        CalendarContract.Instances.AVAILABILITY,
                        CalendarContract.Instances.EVENT_LOCATION,
                        CalendarContract.Instances.DESCRIPTION,
                        CalendarContract.Instances.ALL_DAY,
                    )
                    val cursor = MatrixCursor(cols)
                    events.sortedBy { it.getAsLong(CalendarContract.Instances.BEGIN) ?: 0L }.forEach { row ->
                        cursor.addRow(cols.map { col -> row.get(col) }.toTypedArray())
                    }
                    cursor
                }
                uriStr.startsWith(CalendarContract.Attendees.CONTENT_URI.toString()) -> {
                    val cols = projection ?: arrayOf(
                        CalendarContract.Attendees.ATTENDEE_NAME,
                        CalendarContract.Attendees.ATTENDEE_EMAIL,
                    )
                    val targetEventId = selectionArgs?.firstOrNull()?.toLongOrNull()
                    val cursor = MatrixCursor(cols)
                    attendees
                        .filter { targetEventId == null || it.getAsLong(CalendarContract.Attendees.EVENT_ID) == targetEventId }
                        .forEach { row ->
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

    private class FakeSystemContactsProvider : ContentProvider() {
        val phones = CopyOnWriteArrayList<ContentValues>()
        val postals = CopyOnWriteArrayList<ContentValues>()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            return when (uri) {
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI -> {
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
                ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_URI -> {
                    val cols = projection ?: arrayOf(
                        ContactsContract.CommonDataKinds.StructuredPostal.CONTACT_ID,
                        ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS,
                    )
                    val cursor = MatrixCursor(cols)
                    postals.forEach { row ->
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

    private fun buildDetails(
        telecomCallId: String,
        state: Int,
        number: String,
        direction: Int,
        creationTimeMillis: Long,
        connectTimeMillis: Long = 0L,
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
        ReflectionHelpers.setField(details, "mCallerNumberVerificationStatus", Connection.VERIFICATION_STATUS_NOT_VERIFIED)
        ReflectionHelpers.setField(details, "mDisconnectCause", disconnectCause)
        return details
    }

    private fun buildTelecomCall(
        service: PhoneInCallService,
        telecomCallId: String,
        state: Int,
        details: Call.Details,
    ): Call {
        val phone = ReflectionHelpers.getField<Any>(service, "mPhone")
        val iInCallAdapterClass = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val proxy = Proxy.newProxyInstance(
            iInCallAdapterClass.classLoader,
            arrayOf(iInCallAdapterClass),
        ) { _, _, _ -> null }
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
    fun `Item 1 CalendarRepository queries Instances and Attendees, matches callers, builds busy decline SMS, and degrades safely without READ_CALENDAR`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context as Application
        val fakeCalendar = FakeCalendarProvider()
        val previousProvider = ShadowContentResolver.getProvider(CalendarContract.Instances.CONTENT_URI)
        val repo = CalendarRepository(context)
        val zone = ZoneId.of("UTC")
        val nowMillis = Instant.parse("2026-12-04T14:30:00Z").toEpochMilli()

        try {
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, fakeCalendar)

            // Without READ_CALENDAR -> safe empty degradation
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR)
            assertFalse(repo.hasReadCalendarPermission())
            assertTrue(repo.queryTodayAndUpcomingEvents(nowMillis).isEmpty())

            // Grant READ_CALENDAR and populate events
            shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
            assertTrue(repo.hasReadCalendarPermission())

            // 1. All-day busy event (must be ignored by active busy & dial-in)
            fakeCalendar.events += ContentValues().apply {
                put(CalendarContract.Instances.EVENT_ID, 1L)
                put(CalendarContract.Instances.TITLE, "Company Holiday")
                put(CalendarContract.Instances.BEGIN, nowMillis - 3_600_000L)
                put(CalendarContract.Instances.END, nowMillis + 8 * 3_600_000L)
                put(CalendarContract.Instances.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
                put(CalendarContract.Instances.EVENT_LOCATION, "")
                put(CalendarContract.Instances.DESCRIPTION, "")
                put(CalendarContract.Instances.ALL_DAY, 1)
            }
            // 2. Active busy event ending in 30 mins
            fakeCalendar.events += ContentValues().apply {
                put(CalendarContract.Instances.EVENT_ID, 2L)
                put(CalendarContract.Instances.TITLE, "Q4 Architecture Review")
                put(CalendarContract.Instances.BEGIN, nowMillis - 15 * 60_000L)
                put(CalendarContract.Instances.END, nowMillis + 30 * 60_000L)
                put(CalendarContract.Instances.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
                put(CalendarContract.Instances.EVENT_LOCATION, "Room 4A")
                put(CalendarContract.Instances.DESCRIPTION, "Discussing roadmap with Priya")
                put(CalendarContract.Instances.ALL_DAY, 0)
            }
            fakeCalendar.attendees += ContentValues().apply {
                put(CalendarContract.Attendees.EVENT_ID, 2L)
                put(CalendarContract.Attendees.ATTENDEE_NAME, "Priya Sharma")
                put(CalendarContract.Attendees.ATTENDEE_EMAIL, "priya@acme.com")
            }
            // 3. Upcoming Google Meet dial-in event in 25 minutes
            fakeCalendar.events += ContentValues().apply {
                put(CalendarContract.Instances.EVENT_ID, 3L)
                put(CalendarContract.Instances.TITLE, "Client Sync")
                put(CalendarContract.Instances.BEGIN, nowMillis + 25 * 60_000L)
                put(CalendarContract.Instances.END, nowMillis + 55 * 60_000L)
                put(CalendarContract.Instances.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
                put(CalendarContract.Instances.EVENT_LOCATION, "https://meet.google.com/abc-defg-hij")
                put(CalendarContract.Instances.DESCRIPTION, "Dial-in: +1 650-555-0199\nPIN: 123 456 789#")
                put(CalendarContract.Instances.ALL_DAY, 0)
            }
            // 4. Far future meeting (> 60 minutes) -> excluded from 60m dial-in card
            fakeCalendar.events += ContentValues().apply {
                put(CalendarContract.Instances.EVENT_ID, 4L)
                put(CalendarContract.Instances.TITLE, "Later Sync")
                put(CalendarContract.Instances.BEGIN, nowMillis + 120 * 60_000L)
                put(CalendarContract.Instances.END, nowMillis + 150 * 60_000L)
                put(CalendarContract.Instances.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
                put(CalendarContract.Instances.EVENT_LOCATION, "https://zoom.us/j/111222333")
                put(CalendarContract.Instances.DESCRIPTION, "One tap mobile\n+16505550199,,111222333#")
                put(CalendarContract.Instances.ALL_DAY, 0)
            }

            val loaded = repo.queryTodayAndUpcomingEvents(nowMillis)
            assertEquals(4, loaded.size)
            val review = loaded.first { it.eventId == 2L }
            assertEquals(listOf("Priya Sharma"), review.attendeeNames)
            assertEquals(listOf("priya@acme.com"), review.attendeeEmails)

            // Match by email / name
            val byEmail = CalendarRepository.findMatchingCallerEvent(
                events = loaded,
                callerName = null,
                callerNumber = "+919876543210",
                callerEmail = "priya@acme.com",
                nowMillis = nowMillis,
            )
            assertEquals(2L, byEmail?.eventId)
            val label = CalendarRepository.formatEventContextLabel(byEmail!!, zone, nowMillis)
            assertTrue(label.startsWith("Today "))
            assertTrue(label.endsWith("• Q4 Architecture Review"))

            // Active busy event & smart decline SMS
            val busy = CalendarRepository.findActiveBusyEvent(loaded, nowMillis)
            assertEquals(2L, busy?.eventId)
            val declineSms = CalendarRepository.buildBusySmartDeclineMessage(busy!!, zone)
            assertTrue(declineSms.startsWith("In a meeting until "))
            assertTrue(declineSms.endsWith("— I'll call you right back."))

            // Next meeting dial-in within 60 minutes
            val nextDialIn = CalendarRepository.findNextMeetingDialIn(loaded, nowMillis)
            assertNotNull(nextDialIn)
            assertEquals(3L, nextDialIn!!.eventId)
            assertEquals("Client Sync", nextDialIn.title)
            assertEquals("+16505550199,123456789#", nextDialIn.bridge.dialableString)

            // No upcoming meetings within 60m when only >60m event remains
            assertNull(CalendarRepository.findNextMeetingDialIn(loaded.filter { it.eventId == 4L }, nowMillis))
        } finally {
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR)
        }
    }

    @Test
    fun `Items 1, 3, 7 PhoneInCallService and CallManager populate calendarContext, contactAddress, busyDeclineMessage, and preserve lastCompletedCall after detach`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val fakeCalendar = FakeCalendarProvider()
        val previousCalendarProvider = ShadowContentResolver.getProvider(CalendarContract.Instances.CONTENT_URI)
        val serviceController = Robolectric.buildService(PhoneInCallService::class.java).create()
        val service = serviceController.get()

        try {
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, fakeCalendar)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)

            app.container.contactsRepository.saveContact(
                displayName = "Priya Sharma",
                phoneNumber = "+919876543210",
                email = "priya@acme.com",
                postalAddress = "221B Baker St, London",
            )
            val now = System.currentTimeMillis()
            fakeCalendar.events += ContentValues().apply {
                put(CalendarContract.Instances.EVENT_ID, 51L)
                put(CalendarContract.Instances.TITLE, "Design Handoff")
                put(CalendarContract.Instances.BEGIN, now - 10 * 60_000L)
                put(CalendarContract.Instances.END, now + 20 * 60_000L)
                put(CalendarContract.Instances.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
                put(CalendarContract.Instances.EVENT_LOCATION, "")
                put(CalendarContract.Instances.DESCRIPTION, "")
                put(CalendarContract.Instances.ALL_DAY, 0)
            }
            fakeCalendar.attendees += ContentValues().apply {
                put(CalendarContract.Attendees.EVENT_ID, 51L)
                put(CalendarContract.Attendees.ATTENDEE_NAME, "Priya Sharma")
                put(CalendarContract.Attendees.ATTENDEE_EMAIL, "priya@acme.com")
            }

            val ringingDetails = buildDetails(
                telecomCallId = "tc-cal-1",
                state = Call.STATE_RINGING,
                number = "+919876543210",
                direction = Call.Details.DIRECTION_INCOMING,
                creationTimeMillis = now - 2_000L,
            )
            val call = buildTelecomCall(service, "tc-cal-1", Call.STATE_RINGING, ringingDetails)
            service.onCallAdded(call)
            // Caller context is now computed off the main thread and published back on main.
            val deadline = System.currentTimeMillis() + 15_000L
            while (CallManager.uiState.value.callContext == null && System.currentTimeMillis() < deadline) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                Thread.sleep(20L)
            }

            val uiState = CallManager.uiState.value
            assertNotNull(uiState.primaryCall)
            assertEquals("221B Baker St, London", uiState.callContext?.contactAddress)
            assertTrue(uiState.callContext?.calendarContext?.contains("Design Handoff") == true)
            assertTrue(uiState.busyDeclineMessage?.startsWith("In a meeting until ") == true)

            // Save in-call note for session
            val sessionId = uiState.primaryCall!!.id
            app.container.callNotesRepository.saveInCallNote(
                sessionKey = sessionId,
                rawNumber = "+919876543210",
                noteText = "Send updated wireframe",
                callTimestampMillis = now,
            )

            // Answer -> Active -> Disconnected -> Detach service
            val connectAt = now - 1_000L
            dispatchStateChange(
                call,
                Call.STATE_ACTIVE,
                buildDetails("tc-cal-1", Call.STATE_ACTIVE, "+919876543210", Call.Details.DIRECTION_INCOMING, now - 2_000L, connectAt),
            )
            dispatchStateChange(
                call,
                Call.STATE_DISCONNECTED,
                buildDetails(
                    "tc-cal-1",
                    Call.STATE_DISCONNECTED,
                    "+919876543210",
                    Call.Details.DIRECTION_INCOMING,
                    now - 2_000L,
                    connectAt,
                    DisconnectCause(DisconnectCause.LOCAL),
                ),
            )
            serviceController.destroy()

            val followUp = CallManager.lastCompletedCall.value
            assertNotNull("lastCompletedCall must survive InCallService detach", followUp)
            assertEquals("+919876543210", followUp!!.number)
            assertEquals("Priya Sharma", followUp.displayName)
            assertEquals("Send updated wireframe", followUp.latestNote)
            assertEquals("priya@acme.com", followUp.contactEmail)
        } finally {
            CallManager.clearLastCompletedCall()
            runCatching { serviceController.destroy() }
            app.container.contactsRepository.contactsFlow.value
                .filter { it.isLocalOnly && it.displayName == "Priya Sharma" }
                .forEach { app.container.contactsRepository.deleteContact(it) }
            app.container.callLogRepository.clearAll()
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, previousCalendarProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR)
        }
    }

    @Test
    fun `Item 7 ContactsRepository loads StructuredPostal FORMATTED_ADDRESS and persists local postalAddress on DB v4`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context as Application
        val dbName = "test_postal_${System.nanoTime()}.db"
        val dbHelper = AppDatabaseHelper(context, dbName)
        val fakeContacts = FakeSystemContactsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.CommonDataKinds.Phone.CONTENT_URI)

        try {
            assertTrue(AppDatabaseHelper.DATABASE_VERSION >= 4)
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeContacts)

            fakeContacts.phones += ContentValues().apply {
                put(ContactsContract.CommonDataKinds.Phone.CONTACT_ID, 101L)
                put(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY, "Alice System")
                put(ContactsContract.CommonDataKinds.Phone.NUMBER, "+14155550101")
                put(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                putNull(ContactsContract.CommonDataKinds.Phone.LABEL)
                put(ContactsContract.CommonDataKinds.Phone.STARRED, 1)
                putNull(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                put(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY, "k-101")
            }
            fakeContacts.postals += ContentValues().apply {
                put(ContactsContract.CommonDataKinds.StructuredPostal.CONTACT_ID, 101L)
                put(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS, "1600 Amphitheatre Pkwy, Mountain View, CA")
            }

            // Without READ_CONTACTS -> local only, no crash
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
            val contactsRepo = ContactsRepository(context, dbHelper)
            assertTrue(contactsRepo.contactsFlow.value.isEmpty())

            // Save local contact with postalAddress
            assertTrue(
                contactsRepo.saveContact(
                    displayName = "Bob Local",
                    phoneNumber = "+14155550202",
                    postalAddress = "742 Evergreen Terrace",
                )
            )
            val localMatch = contactsRepo.lookupContactByNumber("+14155550202")
            assertEquals("742 Evergreen Terrace", localMatch?.postalAddress)

            // With READ_CONTACTS -> system postal address populated
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
            contactsRepo.refresh()
            val systemMatch = contactsRepo.lookupContactByNumber("+14155550101")
            assertNotNull(systemMatch)
            assertEquals("1600 Amphitheatre Pkwy, Mountain View, CA", systemMatch!!.postalAddress)
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
            dbHelper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `Item 11 SettingsRepository Strict Focus Shield, BlockedNumbersRepository evaluation, and VaultBackupRepository compatibility`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_shield_vault_${System.nanoTime()}.db"
        val dsFile = File(context.filesDir, "test_shield_vault_${System.nanoTime()}.preferences_pb")
        val dbHelper = AppDatabaseHelper(context, dbName)
        try {
            val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create { dsFile }
            val settingsRepo = SettingsRepository(context, dataStore)
            val spamRepo = SpamReputationRepository(dbHelper, settingsRepo)
            val blockedRepo = BlockedNumbersRepository(context, dbHelper, settingsRepo, spamRepo)
            val contactsRepo = ContactsRepository(context, dbHelper)
            val vaultRepo = VaultBackupRepository(
                settingsRepository = settingsRepo,
                blockedNumbersRepository = blockedRepo,
                ivrShortcutsRepository = IvrShortcutsRepository(dbHelper),
                callNotesRepository = CallNotesRepository(dbHelper),
                speedDialRepository = SpeedDialRepository(dbHelper),
                preferredSimRepository = PreferredSimRepository(dbHelper),
                spamReputationRepository = spamRepo,
                stayInTouchRepository = StayInTouchRepository(dbHelper),
                callbackRemindersRepository = CallbackRemindersRepository(dbHelper),
                contactsRepository = contactsRepo,
            )

            val t0 = 1_700_000_000_000L
            settingsRepo.setStrictFocusShield(enabled = true, durationMillis = 3_600_000L, nowMillis = t0)
            assertTrue(settingsRepo.readSnapshotBlocking().isStrictFocusShieldActive(t0 + 10_000L))
            assertFalse(settingsRepo.readSnapshotBlocking().isStrictFocusShieldActive(t0 + 3_600_000L))

            // BlockedNumbersRepository honors active shield vs expired shield
            val blockedDecision = blockedRepo.evaluateIncomingNumber(
                rawNumber = "+14155550999",
                isSavedContact = false,
                nowMillis = t0 + 10_000L,
            )
            assertEquals(BlockDecision.Blocked(BlockReason.UNKNOWN_OR_PRIVATE), blockedDecision)

            val expiredDecision = blockedRepo.evaluateIncomingNumber(
                rawNumber = "+14155550999",
                isSavedContact = false,
                nowMillis = t0 + 3_600_001L,
            )
            assertEquals(BlockDecision.Allowed, expiredDecision)

            // Backward-compatible legacy Vault JSON (without strictFocusShield* or postalAddress)
            val legacyJson = """
                {
                  "version": 1,
                  "exportedAtMillis": 1700000000000,
                  "settings": { "blockUnknownPrivate": true },
                  "localContacts": [
                    { "displayName": "Legacy Contact", "phoneNumber": "+14155550155" }
                  ]
                }
            """.trimIndent()
            val legacyImport = vaultRepo.importVaultJson(legacyJson)
            assertTrue(legacyImport.isSuccess)
            val afterLegacy = settingsRepo.readSnapshotBlocking()
            assertTrue(afterLegacy.blockUnknownPrivate)
            assertFalse(afterLegacy.strictFocusShieldEnabled)
            assertEquals(0L, afterLegacy.strictFocusShieldUntilMillis)
            assertNull(contactsRepo.lookupContactByNumber("+14155550155")?.postalAddress)

            // Round-trip export/import preserves strictFocusShield* and postalAddress
            settingsRepo.setStrictFocusShield(enabled = true, durationMillis = 3_600_000L, nowMillis = t0)
            contactsRepo.saveContact("Modern Contact", "+14155550166", postalAddress = "500 Terry Francois Blvd")
            val exported = vaultRepo.exportVaultJson(t0)

            settingsRepo.setStrictFocusShield(enabled = false)
            contactsRepo.contactsFlow.value.forEach { contactsRepo.deleteContact(it) }

            val roundTripImport = vaultRepo.importVaultJson(exported)
            assertTrue(roundTripImport.isSuccess)
            val restoredSettings = settingsRepo.readSnapshotBlocking()
            assertTrue(restoredSettings.strictFocusShieldEnabled)
            assertEquals(t0 + 3_600_000L, restoredSettings.strictFocusShieldUntilMillis)
            assertEquals("500 Terry Francois Blvd", contactsRepo.lookupContactByNumber("+14155550166")?.postalAddress)
        } finally {
            dbHelper.close()
            context.deleteDatabase(dbName)
            dsFile.delete()
        }
    }

    @Test
    fun `Item 6 ProcessTextDialActivity parses selected text to MainActivity Dialpad and handles non-numbers safely`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val roleManager = app.getSystemService(RoleManager::class.java)
        shadowOf(roleManager).addAvailableRole(RoleManager.ROLE_DIALER)
        shadowOf(roleManager).addHeldRole(RoleManager.ROLE_DIALER)

        // Drain any prior started activities
        while (shadowOf(app).nextStartedActivity != null) { /* drain */ }

        val validIntent = Intent(app, ProcessTextDialActivity::class.java).apply {
            action = Intent.ACTION_PROCESS_TEXT
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "Call office +1 800-555-0199 ext 42")
        }
        val controller = Robolectric.buildActivity(ProcessTextDialActivity::class.java, validIntent).create()
        val activity = controller.get()
        assertTrue(activity.isFinishing)
        val forwarded = shadowOf(activity).nextStartedActivity
        assertNotNull(forwarded)
        assertEquals(MainActivity.ACTION_PROCESS_TEXT_DIAL, forwarded!!.action)
        assertEquals("+18005550199;42", forwarded.getStringExtra(MainActivity.EXTRA_DIAL_NUMBER))
        controller.destroy()

        // MainActivity handles ACTION_PROCESS_TEXT_DIAL by opening Dialpad with number prefilled
        val mainController = Robolectric.buildActivity(MainActivity::class.java, forwarded).setup()
        try {
            shadowOf(Looper.getMainLooper()).idle()
            val mainAct = mainController.get()
            val vm = ViewModelProvider(mainAct)[MainViewModel::class.java]
            assertTrue(vm.dialpadOpen.value)
            assertEquals("+18005550199;42", vm.dialpadInput.value)
        } finally {
            mainController.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
            shadowOf(Looper.getMainLooper()).idleFor(100L, java.util.concurrent.TimeUnit.MILLISECONDS)
        }

        // Non-dialable text -> Toast without launching MainActivity or crashing
        val invalidIntent = Intent(app, ProcessTextDialActivity::class.java).apply {
            action = Intent.ACTION_PROCESS_TEXT
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "Hello world no digits")
        }
        val invalidController = Robolectric.buildActivity(ProcessTextDialActivity::class.java, invalidIntent).create()
        val invalidActivity = invalidController.get()
        assertTrue(invalidActivity.isFinishing)
        assertNull(shadowOf(invalidActivity).nextStartedActivity)
        assertEquals("No phone number found in selected text", ShadowToast.getTextOfLatestToast())
        invalidController.destroy()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `Item 11 SpamShieldTileService, AppShortcutsPublisher, SpeedDialWidgetProvider, and FollowUpWidgetProvider operate cleanly`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val tileController = Robolectric.buildService(SpamShieldTileService::class.java).create()
        val tileService = tileController.get()

        try {
            runBlocking { app.container.settingsRepository.setStrictFocusShield(false) }

            // TileService toggles Strict Focus Shield safely even when qsTile is null in Robolectric
            tileService.onStartListening()
            assertFalse(app.container.settingsRepository.readSnapshotBlocking().isStrictFocusShieldActive())

            tileService.onClick()
            assertTrue(app.container.settingsRepository.readSnapshotBlocking().isStrictFocusShieldActive())

            tileService.onClick()
            assertFalse(app.container.settingsRepository.readSnapshotBlocking().isStrictFocusShieldActive())

            SpamShieldTileService.updateTileStateForContext(app, null, true)

            // Dynamic Launcher Shortcuts (<= 4 shortcuts: Dialpad, Spam Shield, up to 2 Speed-Dials/Favorites)
            app.container.speedDialRepository.assign(2, "+14155550102", "Office")
            app.container.contactsRepository.saveContact("Fav Contact", "+14155550103", isFavorite = true)
            assertTrue(AppShortcutsPublisher.publish(app))
            val shortcuts = ShortcutManagerCompat.getDynamicShortcuts(app).sortedBy { it.rank }
            assertTrue(shortcuts.size in 3..AppShortcutsPublisher.MAX_SHORTCUTS)
            assertEquals("shortcut_dialpad", shortcuts[0].id)
            assertEquals("shortcut_spam_shield", shortcuts[1].id)

            // SpeedDialWidgetProvider RemoteViews inflation (empty & populated)
            val speedWidget = SpeedDialWidgetProvider()
            speedWidget.onUpdate(app, AppWidgetManager.getInstance(app), intArrayOf(101))
            val speedViews = SpeedDialWidgetProvider.buildRemoteViews(app)
            val speedRoot = speedViews.apply(app, FrameLayout(app))
            val slot1 = speedRoot.findViewById<TextView>(R.id.widget_speed_dial_slot_1)
            assertEquals(View.VISIBLE, slot1.visibility)
            assertTrue(slot1.text.toString().contains("Office"))

            // FollowUpWidgetProvider RemoteViews inflation (with pending reminder + overdue stay-in-touch)
            app.container.callbackRemindersRepository.scheduleReminder(
                phoneNumber = "+14155550104",
                displayName = "Vendor",
                noteText = "Call back",
                remindAtMillis = System.currentTimeMillis() + 600_000L,
            )
            val followWidget = FollowUpWidgetProvider()
            followWidget.onUpdate(app, AppWidgetManager.getInstance(app), intArrayOf(202))
            val followViews = FollowUpWidgetProvider.buildRemoteViews(app)
            val followRoot = followViews.apply(app, FrameLayout(app))
            val summaryText = followRoot.findViewById<TextView>(R.id.widget_followup_summary).text.toString()
            val detailText = followRoot.findViewById<TextView>(R.id.widget_followup_detail).text.toString()
            assertTrue(summaryText.startsWith("1 reminders"))
            assertEquals("Next: Vendor", detailText)
        } finally {
            runBlocking { app.container.settingsRepository.setStrictFocusShield(false) }
            app.container.speedDialRepository.clear(2)
            app.container.callbackRemindersRepository.getAllRemindersSnapshot().forEach {
                app.container.callbackRemindersRepository.deleteReminder(it.id)
            }
            app.container.contactsRepository.contactsFlow.value
                .filter { it.isLocalOnly && it.displayName == "Fav Contact" }
                .forEach { app.container.contactsRepository.deleteContact(it) }
            tileController.destroy()
        }
    }
}
