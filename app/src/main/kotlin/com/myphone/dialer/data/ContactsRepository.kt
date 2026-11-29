package com.myphone.dialer.data

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.search.SearchableContact
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class ContactPhone(
    val number: String,
    val label: String = "Mobile",
)

data class PhoneContact(
    val id: Long,
    val displayName: String,
    val phones: List<ContactPhone>,
    val isFavorite: Boolean = false,
    val photoUri: String? = null,
    val lookupKey: String? = null,
    val email: String = "",
    val notes: String = "",
    val isLocalOnly: Boolean = false,
    val preferredSimId: String? = null,
    val preferredSimLabel: String? = null,
) {
    val primaryNumber: String
        get() = phones.firstOrNull()?.number.orEmpty()

    fun toSearchable(): SearchableContact = SearchableContact(
        id = id,
        displayName = displayName,
        phoneNumbers = phones.map { it.number },
        isFavorite = isFavorite,
        photoUri = photoUri,
        lookupKey = lookupKey,
    )
}

class ContactsRepository(
    private val context: Context,
    private val dbHelper: AppDatabaseHelper,
) {
    private val _contacts = MutableStateFlow<List<PhoneContact>>(emptyList())
    val contactsFlow: StateFlow<List<PhoneContact>> = _contacts.asStateFlow()

    @Volatile
    private var observerRegistered = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refresh()
        }
    }

    init {
        ensureObserverRegistered()
        refresh()
    }

    private fun ensureObserverRegistered() {
        if (observerRegistered || !hasReadContactsPermission()) return
        runCatching {
            context.contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI,
                true,
                observer,
            )
            observerRegistered = true
        }
    }

    fun hasReadContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasWriteContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun refresh() {
        ensureObserverRegistered()
        val systemContacts = if (hasReadContactsPermission()) querySystemContacts() else emptyList()
        val localContacts = readLocalContacts()
        _contacts.value = (systemContacts + localContacts).sortedBy {
            it.displayName.lowercase(Locale.ROOT)
        }
    }

    fun isSavedPhoneNumber(rawNumber: String?): Boolean {
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        if (sanitized.isEmpty()) return false

        val queryCandidates = PhoneNumberNormalizer.expandMatchCandidates(
            raw = sanitized,
            patternStartsWithPlus = false,
        ).toSet()

        if (readLocalContacts().any { contact ->
                contact.phones.any { phone ->
                    val phoneCandidates = PhoneNumberNormalizer.expandMatchCandidates(
                        raw = phone.number,
                        patternStartsWithPlus = false,
                    )
                    phoneCandidates.any { it in queryCandidates }
                }
            }
        ) {
            return true
        }

        // 2. Check Android ContactsContract PhoneLookup
        if (!hasReadContactsPermission()) return false
        return runCatching {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(sanitized),
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null,
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        }.getOrDefault(false)
    }

    fun lookupDisplayName(rawNumber: String?): String? {
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        if (sanitized.isEmpty()) return null
        val queryCandidates = PhoneNumberNormalizer.expandMatchCandidates(
            raw = sanitized,
            patternStartsWithPlus = false,
        ).toSet()

        val cachedMatch = _contacts.value.firstOrNull { contact ->
            contact.phones.any { phone ->
                val phoneCandidates = PhoneNumberNormalizer.expandMatchCandidates(
                    raw = phone.number,
                    patternStartsWithPlus = false,
                )
                phoneCandidates.any { it in queryCandidates }
            }
        }
        if (cachedMatch != null) return cachedMatch.displayName

        if (!hasReadContactsPermission()) return null
        return runCatching {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(sanitized),
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    fun saveContact(
        displayName: String,
        phoneNumber: String,
        numberType: String = "Mobile",
        isFavorite: Boolean = false,
        email: String = "",
        notes: String = "",
        existingContact: PhoneContact? = null,
    ): Boolean {
        val cleanName = displayName.trim()
        val cleanPhone = phoneNumber.trim()
        if (cleanName.isEmpty() || cleanPhone.isEmpty()) return false

        if (existingContact != null && !existingContact.isLocalOnly && hasWriteContactsPermission()) {
            val updated = updateSystemContact(existingContact.id, cleanName, cleanPhone, isFavorite)
            if (updated) {
                refresh()
                return true
            }
        }

        if (existingContact == null && hasWriteContactsPermission()) {
            val inserted = insertSystemContact(cleanName, cleanPhone, email.trim(), isFavorite)
            if (inserted) {
                refresh()
                return true
            }
        }

        // Local SQLite fallback (used when editing local contacts or when ContactsProvider is unavailable)
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("display_name", cleanName)
            put("phone_number", cleanPhone)
            put("number_type", numberType.trim().ifEmpty { "Mobile" })
            put("is_favorite", if (isFavorite) 1 else 0)
            put("email", email.trim())
            put("notes", notes.trim())
            put("created_at_millis", System.currentTimeMillis())
        }
        if (existingContact != null && existingContact.isLocalOnly) {
            val localId = -existingContact.id
            db.update(
                AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                values,
                "id = ?",
                arrayOf(localId.toString()),
            )
        } else {
            db.insert(AppDatabaseHelper.TABLE_LOCAL_CONTACTS, null, values)
        }
        refresh()
        return true
    }

    fun toggleFavorite(contact: PhoneContact) {
        val targetFav = !contact.isFavorite
        if (contact.isLocalOnly) {
            val localId = -contact.id
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put("is_favorite", if (targetFav) 1 else 0)
            }
            db.update(
                AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                values,
                "id = ?",
                arrayOf(localId.toString()),
            )
        } else if (hasWriteContactsPermission()) {
            runCatching {
                val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.id)
                val values = ContentValues().apply {
                    put(ContactsContract.Contacts.STARRED, if (targetFav) 1 else 0)
                }
                context.contentResolver.update(uri, values, null, null)
            }
        }
        refresh()
    }

    fun deleteContact(contact: PhoneContact) {
        if (contact.isLocalOnly) {
            val localId = -contact.id
            dbHelper.writableDatabase.delete(
                AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                "id = ?",
                arrayOf(localId.toString()),
            )
        } else if (hasWriteContactsPermission()) {
            runCatching {
                val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.id)
                context.contentResolver.delete(uri, null, null)
            }
        }
        refresh()
    }

    private fun querySystemContacts(): List<PhoneContact> {
        return runCatching {
            val map = LinkedHashMap<Long, MutableContactBuilder>()
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
                ContactsContract.CommonDataKinds.Phone.STARRED,
                ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val contactId = cursor.getLong(0)
                    val displayName = cursor.getString(1)?.trim().orEmpty()
                    val number = cursor.getString(2)?.trim().orEmpty()
                    if (number.isEmpty()) continue
                    val typeInt = cursor.getInt(3)
                    val customLabel = cursor.getString(4)
                    val label = ContactsContract.CommonDataKinds.Phone
                        .getTypeLabel(context.resources, typeInt, customLabel)
                        .toString()
                    val starred = cursor.getInt(5) != 0
                    val photoUri = cursor.getString(6)
                    val lookupKey = cursor.getString(7)

                    val builder = map.getOrPut(contactId) {
                        MutableContactBuilder(
                            id = contactId,
                            displayName = displayName.ifEmpty { number },
                            isFavorite = starred,
                            photoUri = photoUri,
                            lookupKey = lookupKey,
                        )
                    }
                    val normNew = PhoneNumberNormalizer.sanitizeIncomingHandle(number)
                    if (builder.phones.none {
                            PhoneNumberNormalizer.sanitizeIncomingHandle(it.number) == normNew
                        }
                    ) {
                        builder.phones.add(ContactPhone(number = number, label = label))
                    }
                }
            }
            map.values.map { it.build() }
        }.getOrDefault(emptyList())
    }

    private fun insertSystemContact(
        name: String,
        phone: String,
        email: String,
        isFavorite: Boolean,
    ): Boolean {
        return runCatching {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                    .withValue(ContactsContract.RawContacts.STARRED, if (isFavorite) 1 else 0)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                    )
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                    .withValue(
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
                    )
                    .build()
            )
            if (email.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                        )
                        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email)
                        .withValue(
                            ContactsContract.CommonDataKinds.Email.TYPE,
                            ContactsContract.CommonDataKinds.Email.TYPE_HOME,
                        )
                        .build()
                )
            }
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        }.getOrDefault(false)
    }

    private fun updateSystemContact(
        contactId: Long,
        name: String,
        phone: String,
        isFavorite: Boolean,
    ): Boolean {
        return runCatching {
            val contactUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            context.contentResolver.update(
                contactUri,
                ContentValues().apply {
                    put(ContactsContract.Contacts.STARRED, if (isFavorite) 1 else 0)
                },
                null,
                null,
            )
            context.contentResolver.update(
                ContactsContract.Data.CONTENT_URI,
                ContentValues().apply {
                    put(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                },
                "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(
                    contactId.toString(),
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                ),
            )
            context.contentResolver.update(
                ContactsContract.Data.CONTENT_URI,
                ContentValues().apply {
                    put(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                },
                "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(
                    contactId.toString(),
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                ),
            )
            true
        }.getOrDefault(false)
    }

    private fun readLocalContacts(): List<PhoneContact> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<PhoneContact>()
        db.rawQuery(
            """
            SELECT id, display_name, phone_number, number_type, is_favorite, email, notes
            FROM ${AppDatabaseHelper.TABLE_LOCAL_CONTACTS}
            ORDER BY display_name COLLATE NOCASE ASC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                list.add(
                    PhoneContact(
                        id = -id, // Negative ID space prevents collisions with ContactsContract IDs
                        displayName = cursor.getString(1),
                        phones = listOf(
                            ContactPhone(
                                number = cursor.getString(2),
                                label = cursor.getString(3) ?: "Mobile",
                            )
                        ),
                        isFavorite = cursor.getInt(4) != 0,
                        email = cursor.getString(5) ?: "",
                        notes = cursor.getString(6) ?: "",
                        isLocalOnly = true,
                    )
                )
            }
        }
        return list
    }

    private class MutableContactBuilder(
        val id: Long,
        val displayName: String,
        val isFavorite: Boolean,
        val photoUri: String?,
        val lookupKey: String?,
        val phones: MutableList<ContactPhone> = mutableListOf(),
    ) {
        fun build() = PhoneContact(
            id = id,
            displayName = displayName,
            phones = phones.toList(),
            isFavorite = isFavorite,
            photoUri = photoUri,
            lookupKey = lookupKey,
            isLocalOnly = false,
        )
    }
}
