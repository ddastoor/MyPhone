package com.myphone.dialer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.calllog.CallDirectionType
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
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactsAndCallLogRepositoryTest {

    private lateinit var context: Context
    private lateinit var dbHelper: AppDatabaseHelper
    private lateinit var dsFile: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var blockedRepo: BlockedNumbersRepository
    private lateinit var contactsRepo: ContactsRepository
    private lateinit var callLogRepo: CallLogRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbHelper = AppDatabaseHelper(context, dbName = "test_contacts_${System.nanoTime()}.db")
        dsFile = File(context.filesDir, "test_contacts_settings_${System.nanoTime()}.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create { dsFile }
        settingsRepo = SettingsRepository(context, dataStore)
        blockedRepo = BlockedNumbersRepository(context, dbHelper, settingsRepo)
        contactsRepo = ContactsRepository(context, dbHelper)
        callLogRepo = CallLogRepository(context, dbHelper, contactsRepo, blockedRepo)
    }

    @After
    fun tearDown() {
        dbHelper.close()
        dsFile.delete()
    }

    @Test
    fun `contacts repository saves, looks up, toggles favorite, edits, and deletes local contacts`() {
        assertTrue(contactsRepo.saveContact("Mom", "+14155550101", isFavorite = false))
        val saved = contactsRepo.contactsFlow.value.firstOrNull { it.displayName == "Mom" }
        assertNotNull(saved)
        assertFalse(saved!!.isFavorite)

        // Normalized saved lookup works even with formatting
        assertTrue(contactsRepo.isSavedPhoneNumber("(415) 555-0101"))
        assertEquals("Mom", contactsRepo.lookupDisplayName("tel:+14155550101"))

        contactsRepo.toggleFavorite(saved)
        assertTrue(contactsRepo.contactsFlow.value.first { it.id == saved.id }.isFavorite)

        assertTrue(
            contactsRepo.saveContact(
                displayName = "Mom Mobile",
                phoneNumber = "+14155550101",
                isFavorite = true,
                existingContact = contactsRepo.contactsFlow.value.first { it.id == saved.id },
            )
        )
        assertEquals("Mom Mobile", contactsRepo.lookupDisplayName("+14155550101"))

        val toDelete = contactsRepo.contactsFlow.value.first { it.id == saved.id }
        contactsRepo.deleteContact(toDelete)
        assertNull(contactsRepo.lookupDisplayName("+14155550101"))
        assertFalse(contactsRepo.isSavedPhoneNumber("+14155550101"))
    }

    @Test
    fun `call log repository records outgoing calls and surfaces blocked calls`() {
        contactsRepo.saveContact("Alex", "+14155550202")
        callLogRepo.recordLocalCall("+14155550202", CallDirectionType.OUTGOING, durationSeconds = 42L)

        blockedRepo.addRule("1800*", "Toll free")
        val decision = blockedRepo.evaluateIncomingNumber("18005550199", defaultCountryIso = "US") as BlockDecision.Blocked
        blockedRepo.recordBlockedCall("18005550199", decision)
        callLogRepo.refresh()

        val logs = callLogRepo.callLogsFlow.value
        assertEquals(2, logs.size)
        val blockedEntry = logs.first { it.type == CallDirectionType.BLOCKED }
        assertTrue(blockedEntry.blockReasonLabel?.contains("1800*") == true)

        val outgoingEntry = logs.first { it.type == CallDirectionType.OUTGOING }
        assertEquals("Alex", outgoingEntry.cachedName)
        assertEquals(42L, outgoingEntry.durationSeconds)

        callLogRepo.deleteEntry(outgoingEntry)
        assertEquals(1, callLogRepo.callLogsFlow.value.size)

        callLogRepo.clearAll()
        assertTrue(callLogRepo.callLogsFlow.value.isEmpty())
    }
}
