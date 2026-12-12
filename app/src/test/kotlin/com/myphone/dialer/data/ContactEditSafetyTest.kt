package com.myphone.dialer.data

import android.Manifest
import android.content.Context
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.FakeContactsProvider.Companion.EMAIL
import com.myphone.dialer.data.FakeContactsProvider.Companion.NAME
import com.myphone.dialer.data.FakeContactsProvider.Companion.NOTE
import com.myphone.dialer.data.FakeContactsProvider.Companion.PHONE
import com.myphone.dialer.data.FakeContactsProvider.Companion.POSTAL
import com.myphone.dialer.data.db.AppDatabaseHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Regression: editing a contact used to overwrite every email, note and address of the contact
 * (and the names on WhatsApp/Telegram copies) with the one value the editor showed, and clearing a
 * field deleted all of them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactEditSafetyTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var provider: FakeContactsProvider
    private lateinit var dbHelper: AppDatabaseHelper
    private val dbName = "contact_edit_${System.nanoTime()}.db"
    private val contactId = 42L
    private var googleRaw = 0L
    private var whatsAppRaw = 0L

    @Before
    fun setUp() {
        provider = Robolectric.setupContentProvider(FakeContactsProvider::class.java, ContactsContract.AUTHORITY)
        shadowOf(context as android.app.Application).grantPermissions(Manifest.permission.WRITE_CONTACTS)
        dbHelper = AppDatabaseHelper(context, dbName = dbName)
        provider.addContact(contactId)
        whatsAppRaw = provider.addRawContact(contactId, "com.whatsapp")
        googleRaw = provider.addRawContact(contactId, "com.google")
        provider.addData(whatsAppRaw, contactId, NAME, "data1" to "Aarav (WhatsApp)")
        provider.addData(whatsAppRaw, contactId, PHONE, "data1" to "+919820011223", "data2" to 2)
        provider.addData(googleRaw, contactId, NAME, "data1" to "Aarav Shah", "data2" to "Aarav", "data3" to "Shah")
        provider.addData(googleRaw, contactId, PHONE, "data1" to "+919820011223", "data2" to 2)
        provider.addData(googleRaw, contactId, EMAIL, "data1" to "home@example.com")
        provider.addData(googleRaw, contactId, EMAIL, "data1" to "work@example.com")
        provider.addData(googleRaw, contactId, NOTE, "data1" to "Prefers mornings")
        provider.addData(googleRaw, contactId, NOTE, "data1" to "Has two kids")
        provider.addData(googleRaw, contactId, POSTAL, "data1" to "1 Old Road, Pune", "data4" to "1 Old Road", "data7" to "Pune")
        provider.addData(googleRaw, contactId, POSTAL, "data1" to "Office Tower, Mumbai")
    }

    @After
    fun tearDown() {
        dbHelper.close()
        context.deleteDatabase(dbName)
    }

    private val existing get() = PhoneContact(
        id = contactId,
        displayName = "Aarav Shah",
        phones = listOf(ContactPhone("+919820011223")),
        email = "home@example.com",
        notes = "Prefers mornings",
        postalAddress = "1 Old Road, Pune",
    )

    private fun save(name: String = "Aarav Shah", email: String = "home@example.com", notes: String = "Prefers mornings", address: String = "1 Old Road, Pune") {
        ContactsRepository(context, dbHelper).saveContact(
            displayName = name,
            phoneNumber = "+919820011223",
            email = email,
            notes = notes,
            existingContact = existing,
            postalAddress = address,
        )
    }

    @Test
    fun `renaming only touches the contact's own name, not WhatsApp's copy, and resets the name parts`() {
        save(name = "Aarav S. Shah")
        assertEquals(listOf("Aarav S. Shah"), provider.valuesForRaw(googleRaw, NAME, "data1"))
        assertEquals(listOf<String?>(null), provider.valuesForRaw(googleRaw, NAME, "data2"))
        assertEquals(listOf("Aarav (WhatsApp)"), provider.valuesForRaw(whatsAppRaw, NAME, "data1"))
    }

    @Test
    fun `changing the shown email keeps the other email`() {
        save(email = "new@example.com")
        assertEquals(listOf("new@example.com", "work@example.com"), provider.values(contactId, EMAIL, "data1"))
    }

    @Test
    fun `clearing the shown note removes only that note`() {
        save(notes = "")
        assertEquals(listOf("Has two kids"), provider.values(contactId, NOTE, "data1"))
    }

    @Test
    fun `a new address replaces the shown one, clears its old street and city, keeps the other address`() {
        save(address = "7 New Lane, Pune")
        assertEquals(listOf("7 New Lane, Pune", "Office Tower, Mumbai"), provider.values(contactId, POSTAL, "data1"))
        assertEquals(listOf<String?>(null, null), provider.values(contactId, POSTAL, "data4"))
    }

    @Test
    fun `saving without changes writes nothing`() {
        save()
        assertEquals(listOf("home@example.com", "work@example.com"), provider.values(contactId, EMAIL, "data1"))
        assertEquals(listOf("Prefers mornings", "Has two kids"), provider.values(contactId, NOTE, "data1"))
        assertEquals(listOf("Aarav", null), provider.values(contactId, NAME, "data2").sortedBy { it ?: "" }.reversed())
    }

    @Test
    fun `a field the contact didn't have goes on the Google copy, never WhatsApp's`() {
        provider.db.delete("data", "mimetype = ?", arrayOf(EMAIL))
        save(email = "only@example.com")
        assertEquals(listOf("only@example.com"), provider.valuesForRaw(googleRaw, EMAIL, "data1"))
        assertEquals(emptyList<String?>(), provider.valuesForRaw(whatsAppRaw, EMAIL, "data1"))
    }
}
