package com.myphone.dialer.domain.telecom

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Inspects ContactsContract for WhatsApp / WhatsApp Business VoIP & Video MIME rows
 * (`READ_CONTACTS`-guarded) and safely launches WhatsApp calls or chat fallbacks.
 */
object WhatsAppIntegrationHelper {

    const val WHATSAPP_PACKAGE = "com.whatsapp"
    const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
    val WHATSAPP_PACKAGES = listOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE)
    const val MIME_WHATSAPP_VOIP_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
    const val MIME_WHATSAPP_VIDEO_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.video.call"

    fun lookupWhatsAppDataRow(
        context: Context,
        contactId: Long?,
        preferVideo: Boolean = false,
    ): Pair<Uri, String>? {
        if (contactId == null || contactId <= 0L) return null
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return null

        val mimeOrder = if (preferVideo) {
            listOf(MIME_WHATSAPP_VIDEO_CALL, MIME_WHATSAPP_VOIP_CALL)
        } else {
            listOf(MIME_WHATSAPP_VOIP_CALL, MIME_WHATSAPP_VIDEO_CALL)
        }

        return runCatching {
            val projection = arrayOf(
                ContactsContract.Data._ID,
                ContactsContract.Data.MIMETYPE,
            )
            val selection = "${ContactsContract.Data.CONTACT_ID} = ? AND (${ContactsContract.Data.MIMETYPE} = ? OR ${ContactsContract.Data.MIMETYPE} = ?)"
            val args = arrayOf(contactId.toString(), MIME_WHATSAPP_VOIP_CALL, MIME_WHATSAPP_VIDEO_CALL)
            val matches = mutableListOf<Pair<Uri, String>>()
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val dataId = cursor.getLong(0)
                    val mime = cursor.getString(1).orEmpty()
                    if (dataId > 0L && mime.isNotBlank()) {
                        matches.add(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId) to mime)
                    }
                }
            }
            for (preferred in mimeOrder) {
                matches.firstOrNull { it.second == preferred }?.let { return@runCatching it }
            }
            matches.firstOrNull()
        }.getOrNull()
    }

    fun buildWhatsAppCallIntent(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        preferVideo: Boolean = false,
        defaultCountryIso: String = "US",
        packageName: String? = WHATSAPP_PACKAGE,
    ): Intent? {
        val dataRow = lookupWhatsAppDataRow(context, contactId, preferVideo)
        if (dataRow != null) {
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(dataRow.first, dataRow.second)
                if (!packageName.isNullOrBlank()) {
                    setPackage(packageName)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val normalized = DirectChatHelper.normalizeE164ForChat(rawNumber, defaultCountryIso)
        if (normalized.isEmpty()) return null
        val digitsOnly = normalized.removePrefix("+")
        if (digitsOnly.isEmpty()) return null
        return Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$digitsOnly")).apply {
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchWhatsAppCall(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        preferVideo: Boolean = false,
        defaultCountryIso: String = "US",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val dataRow = lookupWhatsAppDataRow(context, contactId, preferVideo)
        if (dataRow != null) {
            for (pkg in WHATSAPP_PACKAGES) {
                val targeted = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(dataRow.first, dataRow.second)
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (isResolvable(context, targeted)) {
                    val launched = runCatching {
                        context.startActivity(targeted)
                        true
                    }.getOrDefault(false)
                    if (launched) return true
                }
            }
        }

        for (pkg in WHATSAPP_PACKAGES) {
            val chatIntent = buildWhatsAppCallIntent(
                context = context,
                rawNumber = rawNumber,
                contactId = null,
                preferVideo = preferVideo,
                defaultCountryIso = defaultCountryIso,
                packageName = pkg,
            ) ?: continue
            if (isResolvable(context, chatIntent)) {
                val launched = runCatching {
                    context.startActivity(chatIntent)
                    true
                }.getOrDefault(false)
                if (launched) return true
            }
        }

        val genericChat = buildWhatsAppCallIntent(
            context = context,
            rawNumber = rawNumber,
            contactId = null,
            preferVideo = preferVideo,
            defaultCountryIso = defaultCountryIso,
            packageName = null,
        )
        if (genericChat != null) {
            val launched = runCatching {
                context.startActivity(genericChat)
                true
            }.getOrDefault(false)
            if (launched) return true
        }

        val msg = "WhatsApp is not installed on this device"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
