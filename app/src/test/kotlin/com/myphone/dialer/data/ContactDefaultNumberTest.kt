package com.myphone.dialer.data

import android.Manifest
import android.content.Context
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.FakeContactsProvider.Companion.NAME
import com.myphone.dialer.data.FakeContactsProvider.Companion.PHONE
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.ui.components.ContactCallTarget
import com.myphone.dialer.ui.components.contactCallTarget
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Calling a contact with several numbers asks which one, unless one is the contact's default.
 * The default is Android's "super primary" phone on the contact (shared with Google Contacts).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactDefaultNumberTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var provider: FakeContactsProvider
    private lateinit var dbHelper: AppDatabaseHelper
    private val dbName = "contact_default_${System.nanoTime()}.db"
    private val contactId = 7L
    private var googleRaw = 0L
    private var whatsAppRaw = 0L
    private var googleMobileRow = 0L
    private var whatsAppMobileRow = 0L
    private var workRow = 0L

    @Before
    fun setUp() {
        provider = Robolectric.setupContentProvider(FakeContactsProvider::class.java, ContactsContract.AUTHORITY)
        shadowOf(context as android.app.Application).grantPermissions(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
        )
        dbHelper = AppDatabaseHelper(context, dbName = dbName)
        provider.addContact(contactId)
        whatsAppRaw = provider.addRawContact(contactId, "com.whatsapp")
        googleRaw = provider.addRawContact(contactId, "com.google")
        provider.addData(googleRaw, contactId, NAME, "data1" to "Zara Khan")
        whatsAppMobileRow = provider.addData(whatsAppRaw, contactId, PHONE, "data1" to "+919820011223", "data2" to 2)
        googleMobileRow = provider.addData(googleRaw, contactId, PHONE, "data1" to "+91 98200 11223", "data2" to 2)
        workRow = provider.addData(googleRaw, contactId, PHONE, "data1" to "+912226001234", "data2" to 3)
    }

    @After
    fun tearDown() {
        dbHelper.close()
        context.deleteDatabase(dbName)
    }

    private fun superPrimary(row: Long): Int =
        provider.db.rawQuery("SELECT is_super_primary FROM data WHERE _id = ?", arrayOf(row.toString())).use { c ->
            c.moveToFirst()
            c.getInt(0)
        }

    private fun load(repo: ContactsRepository): PhoneContact {
        repo.refresh()
        return repo.contactsFlow.value.single { it.id == contactId }
    }

    @Test
    fun withoutDefault_callingTheContactAsksWhichNumber() {
        val zara = load(ContactsRepository(context, dbHelper))
        assertEquals(2, zara.phones.size)
        assertNull(zara.defaultPhone)
        val target = contactCallTarget(zara)
        assertTrue(target is ContactCallTarget.Choose)
        assertEquals(2, (target as ContactCallTarget.Choose).phones.size)
    }

    @Test
    fun rememberedNumber_isMarkedOnTheGoogleCopy_andCallsGoStraightToIt() {
        val repo = ContactsRepository(context, dbHelper)
        assertTrue(repo.setDefaultNumber(load(repo), "+919820011223"))

        assertEquals(1, superPrimary(googleMobileRow))
        assertEquals(0, superPrimary(whatsAppMobileRow))
        assertEquals(0, superPrimary(workRow))
        val zara = load(repo)
        assertEquals("+919820011223", zara.defaultPhone?.number?.filter { it.isDigit() || it == '+' })
        assertEquals(ContactCallTarget.Direct(zara.defaultPhone!!.number), contactCallTarget(zara))
    }

    @Test
    fun choosingAnotherDefault_replacesThePreviousOne() {
        val repo = ContactsRepository(context, dbHelper)
        repo.setDefaultNumber(load(repo), "+919820011223")
        assertTrue(repo.setDefaultNumber(load(repo), "+912226001234"))

        assertEquals(0, superPrimary(googleMobileRow))
        assertEquals(1, superPrimary(workRow))
        assertEquals("+912226001234", load(repo).defaultPhone?.number)
    }

    @Test
    fun clearingTheDefault_asksAgain() {
        val repo = ContactsRepository(context, dbHelper)
        repo.setDefaultNumber(load(repo), "+912226001234")
        assertTrue(repo.clearDefaultNumber(load(repo)))

        assertEquals(0, superPrimary(workRow))
        val zara = load(repo)
        assertNull(zara.defaultPhone)
        assertTrue(contactCallTarget(zara) is ContactCallTarget.Choose)
    }

    @Test
    fun defaultSetInTheContactsApp_onALinkedCopy_isRespected() {
        provider.db.execSQL("UPDATE data SET is_primary = 1, is_super_primary = 1 WHERE _id = $whatsAppMobileRow")
        val zara = load(ContactsRepository(context, dbHelper))
        assertEquals(2, zara.phones.size)
        assertTrue(contactCallTarget(zara) is ContactCallTarget.Direct)
        assertEquals("+919820011223", (contactCallTarget(zara) as ContactCallTarget.Direct).number.filter { it.isDigit() || it == '+' })
    }

    @Test
    fun editingTheContactAfterChoosingADefault_keepsTheDefaultNumber() {
        val repo = ContactsRepository(context, dbHelper)
        repo.setDefaultNumber(load(repo), "+912226001234")
        val zara = load(repo)
        // The edit form shows the contact's first number (the mobile); only the name changes.
        assertTrue(repo.saveContact(displayName = "Zara Khan (school)", phoneNumber = zara.primaryNumber, existingContact = zara))

        val numbers = provider.values(contactId, PHONE, "data1").map { it.orEmpty().filter { c -> c.isDigit() || c == '+' } }
        assertTrue("the default (work) number survives the edit", "+912226001234" in numbers)
        assertEquals("nothing duplicated or lost", 3, numbers.size)
        assertEquals(1, superPrimary(workRow))
    }

    @Test
    fun changingTheShownNumber_editsThatNumber_notTheDefault() {
        val repo = ContactsRepository(context, dbHelper)
        repo.setDefaultNumber(load(repo), "+912226001234")
        val zara = load(repo)
        assertTrue(repo.saveContact(displayName = "Zara Khan", phoneNumber = "+919811100000", existingContact = zara))

        val numbers = provider.values(contactId, PHONE, "data1").map { it.orEmpty().filter { c -> c.isDigit() || c == '+' } }
        assertTrue("work number untouched", "+912226001234" in numbers)
        assertTrue("the shown mobile number changed", "+919811100000" in numbers)
    }

    @Test
    fun withoutContactsWriteAccess_nothingIsChanged() {
        shadowOf(context as android.app.Application).denyPermissions(Manifest.permission.WRITE_CONTACTS)
        val repo = ContactsRepository(context, dbHelper)
        assertFalse(repo.setDefaultNumber(load(repo), "+912226001234"))
        assertEquals(0, superPrimary(workRow))
    }

    @Test
    fun numberNotOnTheContact_isRefused() {
        val repo = ContactsRepository(context, dbHelper)
        assertFalse(repo.setDefaultNumber(load(repo), "+14155550100"))
        assertEquals(0, superPrimary(googleMobileRow) + superPrimary(workRow) + superPrimary(whatsAppMobileRow))
    }

    @Test
    fun callTarget_forOneNumber_noNumber_andRepeatedNumber() {
        assertEquals(
            ContactCallTarget.Direct("+919820011223"),
            contactCallTarget(PhoneContact(1, "One", listOf(ContactPhone("+919820011223")))),
        )
        assertEquals(ContactCallTarget.NoNumber, contactCallTarget(PhoneContact(2, "None", emptyList())))
        // The same number written two ways is one number: no question.
        assertEquals(
            ContactCallTarget.Direct("+919820011223"),
            contactCallTarget(
                PhoneContact(3, "Twice", listOf(ContactPhone("+919820011223"), ContactPhone("+91 98200-11223"))),
            ),
        )
    }
}
