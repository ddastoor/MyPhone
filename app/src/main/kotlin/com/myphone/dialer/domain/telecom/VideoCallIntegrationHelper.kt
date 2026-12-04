package com.myphone.dialer.domain.telecom

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telecom.VideoProfile
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Inspects ContactsContract for Google Meet (`com.google.android.apps.tachyon`) MIME rows
 * and safely launches Google Meet or carrier video calls with graceful fallbacks.
 */
object VideoCallIntegrationHelper {

    const val GOOGLE_MEET_PACKAGE = "com.google.android.apps.tachyon"
    private const val TACHYON_MIME_PREFIX = "vnd.android.cursor.item/com.google.android.apps.tachyon"

    fun lookupMeetDataRow(context: Context, contactId: Long?): Pair<Uri, String>? {
        if (contactId == null || contactId <= 0L) return null
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return null

        return runCatching {
            val projection = arrayOf(
                ContactsContract.Data._ID,
                ContactsContract.Data.MIMETYPE,
            )
            val selection = "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} LIKE ?"
            val args = arrayOf(contactId.toString(), "$TACHYON_MIME_PREFIX%")
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val dataId = cursor.getLong(0)
                    val mime = cursor.getString(1).orEmpty()
                    if (dataId > 0L && mime.isNotBlank()) {
                        ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId) to mime
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    fun buildMeetVideoIntent(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
    ): Intent? {
        val dataRow = lookupMeetDataRow(context, contactId)
        if (dataRow != null) {
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(dataRow.first, dataRow.second)
                setPackage(GOOGLE_MEET_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val cleaned = rawNumber.trim()
        if (cleaned.isEmpty()) return null
        return Intent(Intent.ACTION_VIEW, DialUriBuilder.buildTelUri(cleaned)).apply {
            setPackage(GOOGLE_MEET_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchMeetVideoCall(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val meetIntent = buildMeetVideoIntent(context, rawNumber, contactId)
        if (meetIntent != null && isResolvable(context, meetIntent)) {
            val launched = runCatching {
                context.startActivity(meetIntent)
                true
            }.getOrDefault(false)
            if (launched) return true
        }

        val cleaned = rawNumber.trim()
        if (cleaned.isNotEmpty()) {
            val carrierVideoIntent = Intent(Intent.ACTION_CALL, DialUriBuilder.buildTelUri(cleaned)).apply {
                putExtra("android.telecom.extra.START_CALL_WITH_VIDEO_STATE", VideoProfile.STATE_BIDIRECTIONAL)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (isResolvable(context, carrierVideoIntent)) {
                val hasCallPhone = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CALL_PHONE,
                ) == PackageManager.PERMISSION_GRANTED
                if (hasCallPhone) {
                    val launchedCarrier = runCatching {
                        context.startActivity(carrierVideoIntent)
                        true
                    }.getOrDefault(false)
                    if (launchedCarrier) return true
                }
            }
        }

        val msg = "Google Meet is not installed on this device"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
