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
import com.myphone.dialer.telecom.WhatsAppAutoCallEngine
import com.myphone.dialer.telecom.WhatsAppCallAccessibilityService
import com.myphone.dialer.system.runCatchingLogged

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
        rawNumber: String = "",
        defaultCountryIso: String = "US",
        contactName: String? = null,
    ): Pair<Uri, String>? {
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return null

        if (preferVideo) {
            for (pkg in WHATSAPP_PACKAGES) {
                VideoCallIntegrationHelper.lookupWhatsAppVideoDataRow(
                    context = context,
                    contactId = contactId,
                    packageName = pkg,
                    rawNumber = rawNumber,
                    defaultCountryIso = defaultCountryIso,
                    contactName = contactName,
                )?.let { return it }
            }
        }

        val mimeOrder = if (preferVideo) {
            listOf(MIME_WHATSAPP_VIDEO_CALL, MIME_WHATSAPP_VOIP_CALL)
        } else {
            listOf(MIME_WHATSAPP_VOIP_CALL, MIME_WHATSAPP_VIDEO_CALL)
        }

        val candidateIds = buildList {
            if (contactId != null && contactId > 0L) add(contactId)
            if (rawNumber.isNotBlank()) {
                VideoCallIntegrationHelper.collectPhoneLookupContactIds(
                    context = context,
                    rawNumber = rawNumber,
                    defaultCountryIso = defaultCountryIso,
                ).forEach { id ->
                    if (id !in this) add(id)
                }
            }
        }

        for (cid in candidateIds) {
            queryWhatsAppRowByContactId(context, cid, mimeOrder)?.let { return it }
        }

        if (rawNumber.isNotBlank()) {
            val normalized = VideoCallIntegrationHelper.normalizeNumberForVideo(rawNumber, defaultCountryIso)
            val digitsOnly = normalized.filter { it.isDigit() }
            val tailDigits = digitsOnly.takeLast(10)
            if (tailDigits.length >= 7) {
                for (preferredMime in mimeOrder) {
                    VideoCallIntegrationHelper.queryWhatsAppDataRowByNumber(
                        context = context,
                        expectedMime = preferredMime,
                        normalizedNumber = normalized,
                        digitsOnly = digitsOnly,
                        tailDigits = tailDigits,
                        defaultCountryIso = defaultCountryIso,
                    )?.let { return it }
                }
            }
        }
        return null
    }

    private fun queryWhatsAppRowByContactId(
        context: Context,
        contactId: Long,
        mimeOrder: List<String>,
    ): Pair<Uri, String>? {
        return runCatchingLogged {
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
                matches.firstOrNull { it.second == preferred }?.let { return@runCatchingLogged it }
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
        contactName: String? = null,
    ): Intent? {
        val dataRow = lookupWhatsAppDataRow(
            context = context,
            contactId = contactId,
            preferVideo = preferVideo,
            rawNumber = rawNumber,
            defaultCountryIso = defaultCountryIso,
            contactName = contactName,
        )
        if (dataRow != null) {
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(dataRow.first, dataRow.second)
                if (!packageName.isNullOrBlank()) {
                    setPackage(packageName)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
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
        contactName: String? = null,
    ): Boolean {
        val autoCallEnabled = WhatsAppCallAccessibilityService.isServiceEnabled(context)
        val digitsOnly = DirectChatHelper.normalizeE164ForChat(rawNumber, defaultCountryIso)
            .removePrefix("+")

        if (autoCallEnabled && digitsOnly.isNotEmpty() && VideoCallIntegrationHelper.isNonSystemDialerApp(context)) {
            for (pkg in WHATSAPP_PACKAGES) {
                val chatIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$digitsOnly")).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (isResolvable(context, chatIntent)) {
                    WhatsAppAutoCallEngine.arm(
                        packageName = pkg,
                        isVideo = preferVideo,
                        rawNumber = rawNumber,
                        contactName = contactName,
                    )
                    val launched = runCatchingLogged {
                        VideoCallIntegrationHelper.startVideoIntent(context, chatIntent)
                        true
                    }.getOrDefault(false)
                    if (launched) return true
                    WhatsAppAutoCallEngine.disarm()
                }
            }
        }

        val dataRow = lookupWhatsAppDataRow(
            context = context,
            contactId = contactId,
            preferVideo = preferVideo,
            rawNumber = rawNumber,
            defaultCountryIso = defaultCountryIso,
            contactName = contactName,
        )
        if (dataRow != null) {
            for (pkg in WHATSAPP_PACKAGES) {
                val targeted = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(dataRow.first, dataRow.second)
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (isResolvable(context, targeted)) {
                    if (autoCallEnabled) {
                        WhatsAppAutoCallEngine.arm(
                            packageName = pkg,
                            isVideo = preferVideo,
                            rawNumber = rawNumber,
                            contactName = contactName,
                        )
                    }
                    val launched = runCatchingLogged {
                        VideoCallIntegrationHelper.startWhatsAppContactsDataIntentWithWatchdog(
                            context = context,
                            dataIntent = targeted,
                            digitsOnly = digitsOnly,
                            packageName = pkg,
                            isVideo = preferVideo,
                            onFeedback = onFeedback,
                        )
                        true
                    }.getOrDefault(false)
                    if (launched) return true
                    if (autoCallEnabled) WhatsAppAutoCallEngine.disarm()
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
                if (autoCallEnabled) {
                    WhatsAppAutoCallEngine.arm(
                        packageName = pkg,
                        isVideo = preferVideo,
                        rawNumber = rawNumber,
                        contactName = contactName,
                    )
                }
                val launched = runCatchingLogged {
                    VideoCallIntegrationHelper.startVideoIntent(context, chatIntent)
                    true
                }.getOrDefault(false)
                if (launched) return true
                if (autoCallEnabled) WhatsAppAutoCallEngine.disarm()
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
            if (autoCallEnabled) {
                WhatsAppAutoCallEngine.arm(
                    packageName = WHATSAPP_PACKAGE,
                    isVideo = preferVideo,
                    rawNumber = rawNumber,
                    contactName = contactName,
                )
            }
            val launched = runCatchingLogged {
                VideoCallIntegrationHelper.startVideoIntent(context, genericChat)
                true
            }.getOrDefault(false)
            if (launched) return true
            if (autoCallEnabled) WhatsAppAutoCallEngine.disarm()
        }

        val msg = "WhatsApp is not installed on this device"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return runCatchingLogged {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
