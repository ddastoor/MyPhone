package com.myphone.dialer.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.myphone.dialer.system.runCatchingLogged
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Photos attached to a call (a whiteboard, a receipt, a parcel label), kept privately in
 * files/photo_notes. The file name carries the call (number digits + call time), so no database
 * table is needed: `<digits>_<callTimestamp>_<addedAt>.jpg`. Photos are shrunk to at most
 * [MAX_EDGE_PX] on the long edge and turned upright.
 */
object PhotoNotesStore {

    const val DIR_NAME = "photo_notes"
    const val MAX_EDGE_PX = 2048
    const val THUMB_EDGE_PX = 256
    private const val JPEG_QUALITY = 85

    fun dir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    internal fun keyFor(number: String, callTimestampMillis: Long): String {
        val digits = number.filter { it.isDigit() }.takeLast(15).ifEmpty { "unknown" }
        return "${digits}_$callTimestampMillis"
    }

    fun photosFor(context: Context, number: String, callTimestampMillis: Long): List<File> {
        val prefix = keyFor(number, callTimestampMillis) + "_"
        return dir(context).listFiles { f -> f.isFile && f.name.startsWith(prefix) && f.name.endsWith(".jpg") && f.length() > 0 }
            ?.sortedBy { it.name }
            .orEmpty()
    }

    /** Every call that has photos, as "digits_callTimestamp" keys with their photo counts. */
    fun countsByCall(context: Context): Map<String, Int> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(".jpg") }
            .orEmpty()
            .mapNotNull { f -> f.name.substringBeforeLast('_').takeIf { it.count { c -> c == '_' } == 1 } }
            .groupingBy { it }
            .eachCount()

    fun newPhotoFile(context: Context, number: String, callTimestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): File {
        var stamp = nowMillis
        var file: File
        do {
            file = File(dir(context), "${keyFor(number, callTimestampMillis)}_$stamp.jpg")
            stamp++
        } while (file.exists())
        return file
    }

    /** Copies a picked image in, shrunk and upright. Returns the new file, or null if it can't be read. */
    fun importFrom(context: Context, uri: Uri, number: String, callTimestampMillis: Long): File? {
        val target = newPhotoFile(context, number, callTimestampMillis)
        val ok = runCatchingLogged {
            val bitmap = decodeUpright({ context.contentResolver.openInputStream(uri) }, MAX_EDGE_PX) ?: return@runCatchingLogged false
            writeJpeg(bitmap, target)
        }.getOrDefault(false)
        if (!ok) target.delete()
        return target.takeIf { ok }
    }

    /** After the camera app wrote [file]: shrink and turn upright in place. Removes an empty file. */
    fun finishCapture(file: File): Boolean {
        if (!file.exists() || file.length() == 0L) {
            file.delete()
            return false
        }
        return runCatchingLogged {
            val bitmap = decodeUpright({ file.inputStream() }, MAX_EDGE_PX) ?: return@runCatchingLogged true
            val tmp = File(file.parentFile, file.name + ".tmp")
            if (writeJpeg(bitmap, tmp)) tmp.renameTo(file) else tmp.delete()
            true
        }.getOrDefault(true)
    }

    fun thumbnail(file: File, edgePx: Int = THUMB_EDGE_PX): Bitmap? =
        runCatchingLogged { decodeUpright({ file.inputStream() }, edgePx) }.getOrNull()

    fun delete(file: File): Boolean = file.parentFile?.name == DIR_NAME && file.delete()

    /** The call was deleted from Recents: its photos go too. */
    fun deleteFor(context: Context, number: String, callTimestampMillis: Long): Int =
        photosFor(context, number, callTimestampMillis).count { it.delete() }

    /** Call history cleared: every call photo goes. */
    fun deleteAll(context: Context): Int =
        dir(context).listFiles { f -> f.isFile }.orEmpty().count { it.delete() }

    private fun decodeUpright(open: () -> InputStream?, maxEdge: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // Reading just the size returns no bitmap by design; only the stream itself can be missing.
        (open() ?: return null).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        val decoded = open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: return null
        val rotation = runCatching {
            open()?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)
        val longEdge = maxOf(decoded.width, decoded.height)
        val scale = if (longEdge > maxEdge) maxEdge.toFloat() / longEdge else 1f
        if (rotation == 0f && scale == 1f) return decoded
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotation)
        }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    private fun writeJpeg(bitmap: Bitmap, file: File): Boolean =
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
}
