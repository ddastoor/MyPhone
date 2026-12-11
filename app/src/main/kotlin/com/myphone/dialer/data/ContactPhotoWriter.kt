package com.myphone.dialer.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.myphone.dialer.system.runCatchingLogged
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * "Use as contact photo": an image shared from Gallery or Google Photos is cropped to a centred
 * square, shrunk to [EDGE_PX] and saved as the contact's photo in Android's contacts (your contacts
 * app or Google syncs it from there; MyPhone itself stays offline).
 */
object ContactPhotoWriter {

    const val EDGE_PX = 720
    const val PENDING_FILE = "contact_photo_pending.jpg"

    fun pendingFile(context: Context): File = File(context.cacheDir, PENDING_FILE)

    /** Square-crops and shrinks [source] into the pending file. False if it isn't a readable image. */
    fun preparePending(context: Context, source: Uri): Boolean = runCatchingLogged {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        (context.contentResolver.openInputStream(source) ?: return@runCatchingLogged false).use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatchingLogged false
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= EDGE_PX) sample *= 2
        val decoded = context.contentResolver.openInputStream(source)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return@runCatchingLogged false
        val square = squareCrop(decoded, EDGE_PX)
        pendingFile(context).outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        true
    }.getOrDefault(false)

    internal fun squareCrop(bitmap: Bitmap, edge: Int): Bitmap {
        val side = minOf(bitmap.width, bitmap.height)
        val left = (bitmap.width - side) / 2
        val top = (bitmap.height - side) / 2
        val cropped = Bitmap.createBitmap(bitmap, left, top, side, side)
        return if (side > edge) Bitmap.createScaledBitmap(cropped, edge, edge, true) else cropped
    }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Saves the pending photo on [contactId]'s first editable raw contact. */
    fun apply(context: Context, contactId: Long, photo: File = pendingFile(context)): Boolean {
        if (!hasPermission(context) || !photo.exists()) return false
        return runCatchingLogged {
            val rawId = context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(contactId.toString()),
                null,
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: return@runCatchingLogged false
            val target = Uri.withAppendedPath(
                ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, rawId),
                ContactsContract.RawContacts.DisplayPhoto.CONTENT_DIRECTORY,
            )
            val bytes = ByteArrayOutputStream().also { out -> photo.inputStream().use { it.copyTo(out) } }.toByteArray()
            context.contentResolver.openAssetFileDescriptor(target, "rw")?.use { fd ->
                fd.createOutputStream().use { it.write(bytes) }
            } ?: return@runCatchingLogged false
            photo.delete()
            true
        }.getOrDefault(false)
    }
}
