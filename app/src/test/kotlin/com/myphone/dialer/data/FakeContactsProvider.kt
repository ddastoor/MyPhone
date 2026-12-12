package com.myphone.dialer.data

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.ContactsContract

/**
 * A tiny stand-in for Android's contacts provider (Robolectric has none), backed by an in-memory
 * SQLite database with the real column names, so selection/projection strings run as written.
 * Supports contacts/{id}, raw_contacts and data, which is what editing a contact touches.
 */
class FakeContactsProvider : ContentProvider() {

    lateinit var db: SQLiteDatabase

    override fun onCreate(): Boolean {
        db = SQLiteDatabase.create(null)
        db.execSQL("CREATE TABLE contacts (_id INTEGER PRIMARY KEY, starred INTEGER DEFAULT 0)")
        db.execSQL(
            "CREATE TABLE raw_contacts (_id INTEGER PRIMARY KEY AUTOINCREMENT, contact_id INTEGER, " +
                "account_type TEXT, account_name TEXT, deleted INTEGER DEFAULT 0)",
        )
        val dataCols = (1..15).joinToString(", ") { "data$it TEXT" }
        db.execSQL(
            "CREATE TABLE data (_id INTEGER PRIMARY KEY AUTOINCREMENT, raw_contact_id INTEGER, contact_id INTEGER, " +
                "mimetype TEXT, is_primary INTEGER DEFAULT 0, is_super_primary INTEGER DEFAULT 0, $dataCols)",
        )
        // data/phones, emails, postals: one kind of row, with the contact's name and star like the real views.
        for ((view, mime) in listOf("phones" to PHONE, "emails" to EMAIL, "postals" to POSTAL)) {
            db.execSQL(
                "CREATE VIEW $view AS SELECT d.*, " +
                    "(SELECT n.data1 FROM data n WHERE n.contact_id = d.contact_id AND n.mimetype = '$NAME' ORDER BY n._id LIMIT 1) AS display_name, " +
                    "c.starred AS starred, NULL AS photo_uri, CAST(d.contact_id AS TEXT) AS lookup " +
                    "FROM data d LEFT JOIN contacts c ON c._id = d.contact_id WHERE d.mimetype = '$mime'",
            )
        }
        return true
    }

    private fun table(uri: Uri): String = when (uri.pathSegments.firstOrNull()) {
        "contacts" -> "contacts"
        "raw_contacts" -> "raw_contacts"
        "data" -> when (uri.pathSegments.getOrNull(1)) {
            "phones", "emails", "postals" -> uri.pathSegments[1]
            else -> "data"
        }
        else -> error("Unsupported $uri")
    }

    private fun idClause(uri: Uri, selection: String?, args: Array<String>?): Pair<String?, Array<String>?> {
        val id = if (uri.pathSegments.size >= 2) uri.lastPathSegment?.toLongOrNull() else null
        if (id == null) return selection to args
        val sel = if (selection.isNullOrBlank()) "_id = ?" else "($selection) AND _id = ?"
        return sel to ((args ?: emptyArray()) + id.toString())
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? {
        val t = runCatching { table(uri) }.getOrNull() ?: return null
        val (sel, args) = idClause(uri, selection, selectionArgs)
        return db.query(t, projection, sel, args, null, null, sortOrder)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        val t = table(uri)
        val v = ContentValues(values)
        if (t == "data" && !v.containsKey("contact_id")) {
            val raw = v.getAsLong("raw_contact_id")
            db.rawQuery("SELECT contact_id FROM raw_contacts WHERE _id = ?", arrayOf(raw.toString())).use { c ->
                if (c.moveToFirst()) v.put("contact_id", c.getLong(0))
            }
        }
        val id = db.insert(t, null, v)
        return ContentUris.withAppendedId(uri, id)
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int {
        val (sel, args) = idClause(uri, selection, selectionArgs)
        return db.update(table(uri), values, sel, args)
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int {
        val (sel, args) = idClause(uri, selection, selectionArgs)
        return db.delete(table(uri), sel, args)
    }

    override fun getType(uri: Uri): String? = null

    // Test helpers ---------------------------------------------------------------------------------

    fun addContact(contactId: Long) {
        db.insert("contacts", null, ContentValues().apply { put("_id", contactId) })
    }

    fun addRawContact(contactId: Long, accountType: String?): Long =
        db.insert("raw_contacts", null, ContentValues().apply {
            put("contact_id", contactId)
            put("account_type", accountType)
        })

    fun addData(rawId: Long, contactId: Long, mimeType: String, vararg columns: Pair<String, Any?>): Long =
        db.insert("data", null, ContentValues().apply {
            put("raw_contact_id", rawId)
            put("contact_id", contactId)
            put("mimetype", mimeType)
            columns.forEach { (k, v) -> if (v == null) putNull(k) else put(k, v.toString()) }
        })

    fun values(contactId: Long, mimeType: String, column: String): List<String?> =
        db.rawQuery("SELECT $column FROM data WHERE contact_id = ? AND mimetype = ? ORDER BY _id", arrayOf(contactId.toString(), mimeType)).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    fun valuesForRaw(rawId: Long, mimeType: String, column: String): List<String?> =
        db.rawQuery("SELECT $column FROM data WHERE raw_contact_id = ? AND mimetype = ? ORDER BY _id", arrayOf(rawId.toString(), mimeType)).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    companion object {
        val EMAIL = ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
        val NAME = ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
        val PHONE = ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
        val NOTE = ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE
        val POSTAL = ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE
    }
}
