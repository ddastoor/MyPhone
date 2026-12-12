package com.myphone.dialer.ui

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ContentProvider
import android.content.ContentUris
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
import android.telephony.SubscriptionInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.ShareImportActivity
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallbackReminderStatus
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.blocking.WildcardPhoneMatcher
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.contacts.DuplicateContactGroup
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CallbackReminderReceiver
import com.myphone.dialer.telecom.CallbackReminderScheduler
import com.myphone.dialer.telecom.PhoneCallScreeningService
import com.myphone.dialer.telecom.PhoneInCallService
import com.myphone.dialer.telecom.SimAccountOption
import com.myphone.dialer.ui.tabs.CreateEditContactDialog
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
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
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * Spec-anchored regression suite covering every bug uncovered during the v1.16.2 sweep
 * plus end-to-end feature requirements from README.md / SPEC.md.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class SpecBugHuntRegressionSuiteTest {

    @get:Rule
    val composeRule = createComposeRule()

    // -------------------------------------------------------------------------
    // In-memory ContactsContract ContentProvider for full Contacts CRUD tests
    // -------------------------------------------------------------------------
    private class FakeFullContactsProvider : ContentProvider() {
        private val nextContactId = AtomicLong(100L)
        private val nextRawId = AtomicLong(1000L)

        data class ContactRecord(
            val contactId: Long,
            val rawContactId: Long,
            var displayName: String,
            var starred: Int,
            var phoneNumber: String,
            var phoneType: Int,
            var phoneLabel: String?,
            var email: String? = null,
            var postalAddress: String? = null,
            var notes: String? = null,
            var birthday: String? = null,
            var anniversary: String? = null,
        )

        val records = CopyOnWriteArrayList<ContactRecord>()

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
                    records.sortedBy { it.displayName.lowercase(Locale.ROOT) }.forEach { r ->
                        cursor.addRow(cols.map { col ->
                            when (col) {
                                ContactsContract.CommonDataKinds.Phone.CONTACT_ID -> r.contactId
                                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY -> r.displayName
                                ContactsContract.CommonDataKinds.Phone.NUMBER -> r.phoneNumber
                                ContactsContract.CommonDataKinds.Phone.TYPE -> r.phoneType
                                ContactsContract.CommonDataKinds.Phone.LABEL -> r.phoneLabel
                                ContactsContract.CommonDataKinds.Phone.STARRED -> r.starred
                                ContactsContract.CommonDataKinds.Phone.PHOTO_URI -> null
                                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY -> "lk-${r.contactId}"
                                else -> null
                            }
                        }.toTypedArray<Any?>())
                    }
                    cursor
                }

                uri == ContactsContract.CommonDataKinds.Email.CONTENT_URI -> {
                    val cols = projection ?: arrayOf(
                        ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Email.ADDRESS,
                    )
                    val cursor = MatrixCursor(cols)
                    records.filter { !it.email.isNullOrBlank() }.forEach { r ->
                        cursor.addRow(cols.map { col ->
                            when (col) {
                                ContactsContract.CommonDataKinds.Email.CONTACT_ID -> r.contactId
                                ContactsContract.CommonDataKinds.Email.ADDRESS -> r.email
                                else -> null
                            }
                        }.toTypedArray<Any?>())
                    }
                    cursor
                }

                uri == ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_URI -> {
                    val cols = projection ?: arrayOf(
                        ContactsContract.CommonDataKinds.StructuredPostal.CONTACT_ID,
                        ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS,
                    )
                    val cursor = MatrixCursor(cols)
                    records.filter { !it.postalAddress.isNullOrBlank() }.forEach { r ->
                        cursor.addRow(cols.map { col ->
                            when (col) {
                                ContactsContract.CommonDataKinds.StructuredPostal.CONTACT_ID -> r.contactId
                                ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS -> r.postalAddress
                                else -> null
                            }
                        }.toTypedArray<Any?>())
                    }
                    cursor
                }

                uri == ContactsContract.RawContacts.CONTENT_URI -> {
                    val cols = projection ?: arrayOf(ContactsContract.RawContacts._ID)
                    val targetContactId = selectionArgs?.firstOrNull()?.toLongOrNull()
                    val cursor = MatrixCursor(cols)
                    records.filter { targetContactId == null || it.contactId == targetContactId }.forEach { r ->
                        cursor.addRow(cols.map { col ->
                            if (col == ContactsContract.RawContacts._ID) r.rawContactId else r.contactId
                        }.toTypedArray<Any?>())
                    }
                    cursor
                }

                uri == ContactsContract.Data.CONTENT_URI -> {
                    val cols = projection ?: arrayOf(ContactsContract.Data.CONTACT_ID)
                    val mimeType = selectionArgs?.firstOrNull()
                    val cursor = MatrixCursor(cols)
                    when (mimeType) {
                        ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> {
                            records.filter { !it.notes.isNullOrBlank() }.forEach { r ->
                                cursor.addRow(cols.map { col ->
                                    when (col) {
                                        ContactsContract.CommonDataKinds.Note.CONTACT_ID -> r.contactId
                                        ContactsContract.CommonDataKinds.Note.NOTE -> r.notes
                                        else -> null
                                    }
                                }.toTypedArray<Any?>())
                            }
                        }

                        ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE -> {
                            records.forEach { r ->
                                if (!r.birthday.isNullOrBlank()) {
                                    cursor.addRow(cols.map { col ->
                                        when (col) {
                                            ContactsContract.CommonDataKinds.Event.CONTACT_ID -> r.contactId
                                            ContactsContract.CommonDataKinds.Event.START_DATE -> r.birthday
                                            ContactsContract.CommonDataKinds.Event.TYPE -> ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY
                                            else -> null
                                        }
                                    }.toTypedArray<Any?>())
                                }
                                if (!r.anniversary.isNullOrBlank()) {
                                    cursor.addRow(cols.map { col ->
                                        when (col) {
                                            ContactsContract.CommonDataKinds.Event.CONTACT_ID -> r.contactId
                                            ContactsContract.CommonDataKinds.Event.START_DATE -> r.anniversary
                                            ContactsContract.CommonDataKinds.Event.TYPE -> ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY
                                            else -> null
                                        }
                                    }.toTypedArray<Any?>())
                                }
                            }
                        }
                    }
                    cursor
                }

                else -> MatrixCursor(projection ?: emptyArray())
            }
        }

        private var batchDraft: ContactRecord? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri? {
            if (values == null) return null
            if (uri == ContactsContract.RawContacts.CONTENT_URI) {
                val cid = nextContactId.incrementAndGet()
                val rid = nextRawId.incrementAndGet()
                val record = ContactRecord(
                    contactId = cid,
                    rawContactId = rid,
                    displayName = "",
                    starred = values.getAsInteger(ContactsContract.RawContacts.STARRED) ?: 0,
                    phoneNumber = "",
                    phoneType = ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
                    phoneLabel = null,
                )
                records.add(record)
                batchDraft = record
                return ContentUris.withAppendedId(uri, rid)
            }
            if (uri == ContactsContract.Data.CONTENT_URI) {
                val rawId = values.getAsLong(ContactsContract.Data.RAW_CONTACT_ID)
                val target = records.firstOrNull { it.rawContactId == rawId } ?: batchDraft ?: return null
                when (values.getAsString(ContactsContract.Data.MIMETYPE)) {
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE -> {
                        target.displayName = values.getAsString(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME).orEmpty()
                    }
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                        target.phoneNumber = values.getAsString(ContactsContract.CommonDataKinds.Phone.NUMBER).orEmpty()
                        target.phoneType = values.getAsInteger(ContactsContract.CommonDataKinds.Phone.TYPE)
                            ?: ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                        target.phoneLabel = values.getAsString(ContactsContract.CommonDataKinds.Phone.LABEL)
                    }
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> {
                        target.email = values.getAsString(ContactsContract.CommonDataKinds.Email.ADDRESS)
                    }
                    ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> {
                        target.postalAddress = values.getAsString(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS)
                    }
                    ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> {
                        target.notes = values.getAsString(ContactsContract.CommonDataKinds.Note.NOTE)
                    }
                    ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE -> {
                        val date = values.getAsString(ContactsContract.CommonDataKinds.Event.START_DATE)
                        when (values.getAsInteger(ContactsContract.CommonDataKinds.Event.TYPE)) {
                            ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY -> target.birthday = date
                            ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY -> target.anniversary = date
                        }
                    }
                }
                return ContentUris.withAppendedId(uri, target.rawContactId)
            }
            return null
        }

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            if (values == null) return 0
            if (uri.toString().startsWith(ContactsContract.Contacts.CONTENT_URI.toString())) {
                val cid = ContentUris.parseId(uri)
                val target = records.firstOrNull { it.contactId == cid } ?: return 0
                if (values.containsKey(ContactsContract.Contacts.STARRED)) {
                    target.starred = values.getAsInteger(ContactsContract.Contacts.STARRED) ?: 0
                }
                return 1
            }
            if (uri == ContactsContract.Data.CONTENT_URI) {
                val cid = selectionArgs?.getOrNull(0)?.toLongOrNull() ?: return 0
                val mime = selectionArgs.getOrNull(1) ?: return 0
                val target = records.firstOrNull { it.contactId == cid } ?: return 0
                return when (mime) {
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE -> {
                        target.displayName = values.getAsString(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME).orEmpty()
                        1
                    }
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                        target.phoneNumber = values.getAsString(ContactsContract.CommonDataKinds.Phone.NUMBER).orEmpty()
                        values.getAsInteger(ContactsContract.CommonDataKinds.Phone.TYPE)?.let { target.phoneType = it }
                        target.phoneLabel = values.getAsString(ContactsContract.CommonDataKinds.Phone.LABEL)
                        1
                    }
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> {
                        if (target.email == null) return 0
                        target.email = values.getAsString(ContactsContract.CommonDataKinds.Email.ADDRESS)
                        1
                    }
                    ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> {
                        if (target.postalAddress == null) return 0
                        target.postalAddress = values.getAsString(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS)
                        1
                    }
                    ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> {
                        if (target.notes == null) return 0
                        target.notes = values.getAsString(ContactsContract.CommonDataKinds.Note.NOTE)
                        1
                    }
                    ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE -> {
                        val evType = selectionArgs.getOrNull(2)?.toIntOrNull()
                        val date = values.getAsString(ContactsContract.CommonDataKinds.Event.START_DATE)
                        when (evType) {
                            ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY -> if (target.birthday != null) {
                                target.birthday = date; 1
                            } else 0
                            ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY -> if (target.anniversary != null) {
                                target.anniversary = date; 1
                            } else 0
                            else -> 0
                        }
                    }
                    else -> 0
                }
            }
            return 0
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            if (uri.toString().startsWith(ContactsContract.Contacts.CONTENT_URI.toString())) {
                val cid = runCatching { ContentUris.parseId(uri) }.getOrNull() ?: return 0
                return if (records.removeIf { it.contactId == cid }) 1 else 0
            }
            if (uri == ContactsContract.Data.CONTENT_URI) {
                val cid = selectionArgs?.getOrNull(0)?.toLongOrNull() ?: return 0
                val mime = selectionArgs.getOrNull(1) ?: return 0
                val target = records.firstOrNull { it.contactId == cid } ?: return 0
                when (mime) {
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> target.email = null
                    ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> target.postalAddress = null
                    ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> target.notes = null
                    ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE -> {
                        when (selectionArgs.getOrNull(2)?.toIntOrNull()) {
                            ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY -> target.birthday = null
                            ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY -> target.anniversary = null
                        }
                    }
                }
                return 1
            }
            return 0
        }

        override fun getType(uri: Uri): String? = null
    }

    // -------------------------------------------------------------------------
    // 1. Bug 1a: National wildcard 140* / 1600* vs +91 E.164 under US/empty SIM ISO
    // -------------------------------------------------------------------------
    @Test
    fun `Bug1a national wildcard rules block E164 telemarketer numbers even when SIM country ISO is US or blank and support 85 plus calling codes`() {
        val supportedCallingCodes = Locale.getISOCountries()
            .mapNotNull { PhoneNumberNormalizer.callingCodeForCountry(it) }
            .distinct()
        assertTrue(
            "README promises 85+ calling codes, found ${supportedCallingCodes.size}",
            supportedCallingCodes.size >= 85,
        )

        // Core regression: pattern "140*" / "0140*" / "1600*" must match +911409998888 under US, GB, or blank SIM ISO
        listOf("US", "GB", "").forEach { simIso ->
            assertTrue("140* failed under $simIso", WildcardPhoneMatcher.matchesPhoneNumber("140*", "+911409998888", simIso))
            assertTrue("0140* failed under $simIso", WildcardPhoneMatcher.matchesPhoneNumber("0140*", "+911409998888", simIso))
            assertTrue("1600* failed under $simIso", WildcardPhoneMatcher.matchesPhoneNumber("1600*", "+911600123456", simIso))
            assertTrue("50* failed under $simIso", WildcardPhoneMatcher.matchesPhoneNumber("50*", "+971501234567", simIso))
        }

        // Guardrail: explicit "+1800*" must STILL never bleed into "+4418005551234"
        assertFalse(WildcardPhoneMatcher.matchesPhoneNumber("+1800*", "+4418005551234", "US"))
        // Guardrail: numbersMatch must NOT equate +18005551234 and +448005551234
        assertFalse(PhoneNumberNormalizer.numbersMatch("+18005551234", "+448005551234", "US"))
        // And E.164 vs national same number still matches
        assertTrue(PhoneNumberNormalizer.numbersMatch("+919811122233", "9811122233", "US"))

        // End-to-end PhoneCallScreeningService on US-default emulator
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val service = Robolectric.buildService(PhoneCallScreeningService::class.java).create().get()
        app.container.blockedNumbersRepository.getRulesSnapshot().forEach {
            app.container.blockedNumbersRepository.deleteRule(it.id)
        }
        app.container.blockedNumbersRepository.clearBlockedLogs()
        runBlocking {
            app.container.settingsRepository.setDefaultCountryIsoOverride("US")
            app.container.settingsRepository.setDeliveryPass(enabled = false)
        }

        val added = app.container.blockedNumbersRepository.addRule("140*", "TRAI Telemarketer")
        assertTrue(added is AddRuleResult.Success)

        val (decision, response) = service.screenCallValues(
            rawHandle = "tel:+911409998888",
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        )
        assertTrue("Expected Blocked decision, got $decision", decision is BlockDecision.Blocked)
        assertEquals(BlockReason.WILDCARD_PATTERN, (decision as BlockDecision.Blocked).reason)
        assertTrue(response.disallowCall)
        assertTrue(response.rejectCall)
        assertTrue(response.skipNotification)
        assertTrue(app.container.blockedNumbersRepository.wasRecentlyBlocked("tel:+911409998888"))

        app.container.blockedNumbersRepository.getRulesSnapshot().forEach {
            app.container.blockedNumbersRepository.deleteRule(it.id)
        }
        app.container.blockedNumbersRepository.clearBlockedLogs()
    }

    // -------------------------------------------------------------------------
    // 2. Bug 1b: CallManager must suppress Follow-Up card on Spam / Blocked / Rejected calls
    //    and show Follow-Up card with email + note on legitimate answered calls
    // -------------------------------------------------------------------------
    @Test
    fun `Bug1b CallManager suppresses post-call follow-up card for spam or rejected calls and shows it for legitimate answered calls`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val serviceController = Robolectric.buildService(PhoneInCallService::class.java).create()
        val service = serviceController.get()

        try {
            CallManager.clearLastCompletedCall()
            runBlocking {
                app.container.settingsRepository.setDefaultCountryIsoOverride("IN")
                app.container.settingsRepository.setShowCallerAndSpamId(true)
            }

            // 2A. Incoming telemarketer/spam call (+911409998888) missed -> NO Follow-up card
            val now = System.currentTimeMillis()
            val spamDetails = buildDetails("tc-spam-1", Call.STATE_RINGING, "+911409998888", Call.Details.DIRECTION_INCOMING, now - 2_000L)
            val spamCall = buildTelecomCall(service, "tc-spam-1", Call.STATE_RINGING, spamDetails)
            service.onCallAdded(spamCall)
            dispatchStateChange(
                spamCall,
                Call.STATE_DISCONNECTED,
                buildDetails(
                    "tc-spam-1",
                    Call.STATE_DISCONNECTED,
                    "+911409998888",
                    Call.Details.DIRECTION_INCOMING,
                    now - 2_000L,
                    connectTimeMillis = 0L,
                    disconnectCause = DisconnectCause(DisconnectCause.MISSED),
                ),
            )
            assertNull("Spam call must NOT emit post-call follow-up card", CallManager.lastCompletedCall.value)

            // 2B. Incoming normal caller locally rejected -> NO Follow-up card
            val rejDetails = buildDetails("tc-rej-1", Call.STATE_RINGING, "+919820011223", Call.Details.DIRECTION_INCOMING, now - 1_500L)
            val rejCall = buildTelecomCall(service, "tc-rej-1", Call.STATE_RINGING, rejDetails)
            service.onCallAdded(rejCall)
            dispatchStateChange(
                rejCall,
                Call.STATE_DISCONNECTED,
                buildDetails(
                    "tc-rej-1",
                    Call.STATE_DISCONNECTED,
                    "+919820011223",
                    Call.Details.DIRECTION_INCOMING,
                    now - 1_500L,
                    connectTimeMillis = 0L,
                    disconnectCause = DisconnectCause(DisconnectCause.REJECTED),
                ),
            )
            assertNull("Rejected call must NOT emit post-call follow-up card", CallManager.lastCompletedCall.value)

            // 2C. Legitimate answered call from saved contact with email -> Follow-up card emitted
            app.container.contactsRepository.saveContact(
                displayName = "Aarav FollowUp",
                phoneNumber = "+919822233344",
                email = "aarav.followup@acme.in",
                postalAddress = "10 MG Road",
            )
            val okDetails = buildDetails("tc-ok-1", Call.STATE_RINGING, "+919822233344", Call.Details.DIRECTION_INCOMING, now - 1_000L)
            val okCall = buildTelecomCall(service, "tc-ok-1", Call.STATE_RINGING, okDetails)
            service.onCallAdded(okCall)
            val connectAt = now - 500L
            dispatchStateChange(
                okCall,
                Call.STATE_ACTIVE,
                buildDetails("tc-ok-1", Call.STATE_ACTIVE, "+919822233344", Call.Details.DIRECTION_INCOMING, now - 1_000L, connectAt),
            )
            dispatchStateChange(
                okCall,
                Call.STATE_DISCONNECTED,
                buildDetails(
                    "tc-ok-1",
                    Call.STATE_DISCONNECTED,
                    "+919822233344",
                    Call.Details.DIRECTION_INCOMING,
                    now - 1_000L,
                    connectAt,
                    DisconnectCause(DisconnectCause.LOCAL),
                ),
            )
            val followUp = CallManager.lastCompletedCall.value
            assertNotNull("Legitimate answered call should show follow-up card", followUp)
            assertEquals("Aarav FollowUp", followUp!!.displayName)
            assertEquals("aarav.followup@acme.in", followUp.contactEmail)
        } finally {
            CallManager.clearLastCompletedCall()
            runCatching { serviceController.destroy() }
            app.container.contactsRepository.contactsFlow.value
                .filter { it.isLocalOnly && it.displayName == "Aarav FollowUp" }
                .forEach { app.container.contactsRepository.deleteContact(it) }
            app.container.callLogRepository.clearAll()
        }
    }

    // -------------------------------------------------------------------------
    // 3. Bug 2 & Bug 3: System ContactsContract create/read/edit/merge & CreateEditContactDialog
    // -------------------------------------------------------------------------
    @Test
    fun `Bug2 system ContactsContract read, update, and merge preserve email, notes, postalAddress, label, birthday, and anniversary`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context as Application
        val dbName = "test_sys_contacts_${System.nanoTime()}.db"
        val dbHelper = AppDatabaseHelper(context, dbName)
        val fakeProvider = FakeFullContactsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.CommonDataKinds.Phone.CONTENT_URI)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
            val repo = ContactsRepository(context, dbHelper)

            // 1. Insert system contact with all fields
            val created = repo.saveContact(
                displayName = "Meera Patel",
                phoneNumber = "+919811100022",
                numberType = "Work",
                isFavorite = true,
                email = "meera@studio.in",
                notes = "Likes evening calls",
                postalAddress = "22 Linking Rd, Mumbai",
                birthday = "--12-05",
                anniversary = "2020-02-14",
            )
            assertTrue(created)

            val afterInsert = repo.lookupContactByNumber("+919811100022")
            assertNotNull(afterInsert)
            assertFalse("Must be stored via system provider, not local-only", afterInsert!!.isLocalOnly)
            assertEquals("Meera Patel", afterInsert.displayName)
            assertEquals("Work", afterInsert.phones.first().label)
            assertEquals("meera@studio.in", afterInsert.email)
            assertEquals("Likes evening calls", afterInsert.notes)
            assertEquals("22 Linking Rd, Mumbai", afterInsert.postalAddress)
            assertEquals("--12-05", afterInsert.birthday)
            assertEquals("2020-02-14", afterInsert.anniversary)

            // 2. Update system contact -> change phone label, email, notes, address, birthday
            val updated = repo.saveContact(
                displayName = "Meera Shah",
                phoneNumber = "+919811100022",
                numberType = "VIP Desk",
                isFavorite = true,
                email = "meera.shah@studio.in",
                notes = "Updated project lead note",
                existingContact = afterInsert,
                postalAddress = "99 Bandra West, Mumbai",
                birthday = "--12-06",
                anniversary = "2020-02-14",
            )
            assertTrue(updated)

            val afterUpdate = repo.lookupContactByNumber("+919811100022")!!
            assertEquals("Meera Shah", afterUpdate.displayName)
            assertEquals("VIP Desk", afterUpdate.phones.first().label)
            assertEquals("meera.shah@studio.in", afterUpdate.email)
            assertEquals("Updated project lead note", afterUpdate.notes)
            assertEquals("99 Bandra West, Mumbai", afterUpdate.postalAddress)
            assertEquals("--12-06", afterUpdate.birthday)

            // 3. Merge duplicate system contact -> merged fields survive
            fakeProvider.records.add(
                FakeFullContactsProvider.ContactRecord(
                    contactId = 777L,
                    rawContactId = 7777L,
                    displayName = "Meera Work",
                    starred = 0,
                    phoneNumber = "9811100022",
                    phoneType = ContactsContract.CommonDataKinds.Phone.TYPE_WORK,
                    phoneLabel = null,
                    email = "",
                    postalAddress = null,
                    notes = "Secondary merge note",
                )
            )
            repo.refresh()
            val primaryForMerge = repo.contactsFlow.value.first { it.id == afterUpdate.id }
            val dupForMerge = repo.contactsFlow.value.first { it.id == 777L }
            val merged = runBlocking {
                repo.mergeDuplicateGroup(
                    DuplicateContactGroup(
                        matchKey = "meera",
                        reason = "Matching phone",
                        primaryContact = primaryForMerge,
                        duplicateContacts = listOf(dupForMerge),
                    )
                )
            }
            assertTrue(merged)
            val afterMerge = repo.lookupContactByNumber("+919811100022")!!
            assertEquals("meera.shah@studio.in", afterMerge.email)
            assertTrue(afterMerge.notes.contains("Secondary merge note"))
            assertEquals("99 Bandra West, Mumbai", afterMerge.postalAddress)
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
            dbHelper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `Bug3 CreateEditContactDialog displays and preserves postalAddress and notes when editing an existing contact`() {
        val existing = PhoneContact(
            id = 55L,
            displayName = "Karan Verma",
            phones = listOf(ContactPhone("+919811223344", "Work")),
            isFavorite = false,
            email = "karan@firm.in",
            notes = "Prefer afternoon callbacks",
            postalAddress = "Plot 12, Cyber City",
            birthday = "--12-05",
        )
        var capturedAddress: String? = null
        var capturedNotes: String? = null
        var capturedEmail: String? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                CreateEditContactDialog(
                    existingContact = existing,
                    onDismiss = {},
                    onSave = { _, _, _, _, _ -> },
                    onSaveFull = { _, _, _, _, email, _, _, _, _, postalAddress, notes ->
                        capturedEmail = email
                        capturedAddress = postalAddress
                        capturedNotes = notes
                    },
                )
            }
        }

        composeRule.onNodeWithTag("contact_edit_address_input").assertIsDisplayed()
        composeRule.onNodeWithTag("contact_edit_notes_input").performScrollToAndClick()
        composeRule.onNodeWithTag("contact_edit_notes_input").performTextReplacement("Prefer WhatsApp before calling")
        assertNoEmojisInSemanticsTree()

        composeRule.onNodeWithText("Save").performClick()
        assertEquals("karan@firm.in", capturedEmail)
        assertEquals("Plot 12, Cyber City", capturedAddress)
        assertEquals("Prefer WhatsApp before calling", capturedNotes)
    }

    // -------------------------------------------------------------------------
    // 4. Bug 4: Dual-SIM 0-based simSlotIndex routing for TRAI 1909 DND SMS
    // -------------------------------------------------------------------------
    @Test
    fun `Bug4 resolveSubscriptionId matches 0-based SimAccountOption index to 0-based SubscriptionInfo simSlotIndex without off-by-one`() {
        val sim1 = buildSubscriptionInfo(id = 101, simSlotIndex = 0, displayName = "Jio 4G")
        val sim2 = buildSubscriptionInfo(id = 202, simSlotIndex = 1, displayName = "Airtel")

        val optionSlot0 = SimAccountOption(index = 0, label = "SIM 1", description = "", accountId = "uuid-0", componentName = "comp")
        val optionSlot1 = SimAccountOption(index = 1, label = "SIM 2", description = "", accountId = "uuid-1", componentName = "comp")

        assertEquals(
            101,
            MainViewModel.selectSubscriptionIdForSimOption("SIM 1", optionSlot0, listOf(sim1, sim2)),
        )
        assertEquals(
            202,
            MainViewModel.selectSubscriptionIdForSimOption("SIM 2", optionSlot1, listOf(sim1, sim2)),
        )
    }

    private fun buildSubscriptionInfo(id: Int, simSlotIndex: Int, displayName: String): SubscriptionInfo {
        val info = Shadow.newInstanceOf(SubscriptionInfo::class.java)
        ReflectionHelpers.setField(info, "mId", id)
        ReflectionHelpers.setField(info, "mSimSlotIndex", simSlotIndex)
        ReflectionHelpers.setField(info, "mDisplayName", displayName)
        ReflectionHelpers.setField(info, "mCarrierName", displayName)
        return info
    }

    // -------------------------------------------------------------------------
    // 5. Bug 5 & Bug 6: SubDestination.CALL_HISTORY Delivery Pass + GooglePhoneSearchBar hint
    // -------------------------------------------------------------------------
    @Test
    fun `Bug5 and Bug6 MainPhoneScreen exposes Search placeholder in decorationBox and keeps Delivery Pass wired in Call History`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val roleManager = app.getSystemService(RoleManager::class.java)
        shadowOf(roleManager).addAvailableRole(RoleManager.ROLE_DIALER)
        shadowOf(roleManager).addHeldRole(RoleManager.ROLE_DIALER)

        val viewModel = MainViewModel(app)
        try {
            runBlocking {
                viewModel.setDeliveryPass(enabled = true, durationMillis = 15L * 60_000L)
            }
            app.container.contactsRepository.saveContact(
                displayName = "Zara TestContact",
                phoneNumber = "+919833344455",
            )

            composeRule.setContent {
                MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = viewModel,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }

            composeRule.waitForIdle()
            // Bug 6: Placeholder must be visible inside decorationBox (unoccluded) and search input must work
            composeRule.onNodeWithText("Search all & actions").assertIsDisplayed()
            assertNoEmojisInSemanticsTree()

            composeRule.onNodeWithTag("main_search_input").performTextInput("Zara")
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Zara TestContact").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Clear search").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Search all & actions").assertIsDisplayed()

            // Bug 5: SubDestination.CALL_HISTORY must display Delivery Pass banner & Relock button
            viewModel.openSubDestination(SubDestination.CALL_HISTORY)
            composeRule.waitForIdle()
            // The pass is saved through DataStore (asynchronous): wait for the banner, don't race it.
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodes(hasTestTag("recents_delivery_pass_banner")).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("recents_delivery_pass_banner").assertIsDisplayed()
            composeRule.onNodeWithTag("recents_delivery_pass_relock").assertIsDisplayed()
            composeRule.onNodeWithTag("recents_delivery_pass_relock").performClick()
            composeRule.waitForIdle()
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                composeRule.onAllNodes(hasTestTag("recents_delivery_pass_banner")).fetchSemanticsNodes().isEmpty()
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onNodeWithTag("recents_delivery_pass_banner").assertDoesNotExist()
            assertNoEmojisInSemanticsTree()
        } finally {
            runBlocking { viewModel.setDeliveryPass(enabled = false) }
            viewModel.closeSubDestination()
            shadowOf(Looper.getMainLooper()).idle()
            app.container.contactsRepository.contactsFlow.value
                .filter { it.isLocalOnly && it.displayName == "Zara TestContact" }
                .forEach { app.container.contactsRepository.deleteContact(it) }
        }
    }

    // -------------------------------------------------------------------------
    // 6. Spec Coverage: Callback Reminder alerts WITHOUT Calendar + ShareImportActivity OCR/vCard
    // -------------------------------------------------------------------------
    @Test
    fun `CallbackReminder schedules real alarm and posts actionable notification without touching Calendar provider`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val alarmManager = app.getSystemService(AlarmManager::class.java)
        val notificationManager = app.getSystemService(NotificationManager::class.java)
        var calendarWriteAttempted = false

        val calendarProbeProvider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) =
                MatrixCursor(p ?: emptyArray())
            override fun getType(uri: Uri): String? = null
            override fun insert(uri: Uri, values: ContentValues?): Uri? {
                calendarWriteAttempted = true
                return null
            }
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
        }
        val prevCalendar = ShadowContentResolver.getProvider(CalendarContract.Events.CONTENT_URI)
        val repo = app.container.callbackRemindersRepository

        try {
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, calendarProbeProvider)
            val created = repo.scheduleReminder(
                phoneNumber = "+919823456789",
                displayName = "Rohan Callback",
                noteText = "Send invoice",
                remindAtMillis = System.currentTimeMillis() + 600_000L,
            )
            assertNotNull(created)
            val scheduled = CallbackReminderScheduler.schedule(app, created!!)
            assertTrue(scheduled)
            assertFalse("Scheduling callback reminder must NOT write to Calendar", calendarWriteAttempted)
            assertTrue(shadowOf(alarmManager).scheduledAlarms.isNotEmpty())

            // Fire CallbackReminderReceiver -> posts Notification with Call Now / Snooze 15m / Dismiss
            val receiver = CallbackReminderReceiver()
            receiver.onReceive(
                app,
                Intent(app, CallbackReminderReceiver::class.java).apply {
                    action = CallbackReminderReceiver.ACTION_TRIGGER_REMINDER
                    putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, created.id)
                },
            )
            val posted = shadowOf(notificationManager).allNotifications
                .firstOrNull { it.extras.getString(Notification.EXTRA_TITLE)?.contains("Rohan Callback") == true }
            assertNotNull("Expected high-priority callback notification to be posted", posted)
            val actionTitles = posted!!.actions.orEmpty().map { it.title.toString() }
            assertTrue(actionTitles.any { it.equals("Call now", ignoreCase = true) })
            assertTrue(actionTitles.any { it.contains("Snooze", ignoreCase = true) })

            // Dismiss -> marks status DISMISSED and clears notification
            receiver.onReceive(
                app,
                Intent(app, CallbackReminderReceiver::class.java).apply {
                    action = CallbackReminderReceiver.ACTION_DISMISS
                    putExtra(CallbackReminderReceiver.EXTRA_REMINDER_ID, created.id)
                },
            )
            val reloaded = repo.getReminderById(created.id)
            assertEquals(CallbackReminderStatus.DISMISSED, reloaded?.status)
        } finally {
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, prevCalendar)
            repo.getAllRemindersSnapshot().forEach { repo.deleteReminder(it.id) }
        }
    }

    @Test
    fun `ShareImportActivity extracts name, phone, email, address, notes, and UPI from shared Lens OCR and vCard intents`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val ocrIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Rohan Desai\nMobile: +91 98234 56789\nEmail: rohan@acme.in\n14 Park Street, Pune 411001\nUPI: rohan@okicici",
            )
        }
        val parsed = ShareImportActivity.extractImportCardFromIntent(context, ocrIntent)
        assertNotNull(parsed)
        assertEquals("Rohan Desai", parsed!!.displayName)
        assertEquals("+919823456789", parsed.primaryPhone)
        assertEquals("rohan@acme.in", parsed.email)
        assertTrue(parsed.postalAddress.contains("14 Park Street"))
        assertEquals("rohan@okicici", parsed.upiId)
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performScrollToAndClick() {
        try {
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("contact_edit_notes_input"))
        } catch (_: Throwable) {
            // Best effort if already visible
        }
        performClick()
    }

    private fun assertNoEmojisInSemanticsTree() {
        val roots = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes()
        val texts = mutableListOf<String>()
        fun collect(node: androidx.compose.ui.semantics.SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { texts.add(it.text) }
            node.config.getOrNull(SemanticsProperties.EditableText)?.let { texts.add(it.text) }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { texts.add(it) }
            node.children.forEach { collect(it) }
        }
        roots.forEach { collect(it) }
        val emojiFound = texts.firstOrNull { s ->
            s.codePoints().anyMatch { cp ->
                (cp in 0x1F300..0x1FAFF) || (cp in 0x2600..0x27BF)
            }
        }
        assertNull("Forbidden emoji found in UI text: $emojiFound", emojiFound)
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
}
