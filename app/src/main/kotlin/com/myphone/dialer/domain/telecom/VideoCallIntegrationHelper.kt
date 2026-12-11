package com.myphone.dialer.domain.telecom

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.view.ContextThemeWrapper
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.telecom.WhatsAppAutoCallEngine
import com.myphone.dialer.telecom.WhatsAppCallAccessibilityService
import com.myphone.dialer.system.runCatchingLogged

enum class VideoCallProvider(
    val label: String,
    val testTag: String,
) {
    GOOGLE_MEET("Google Meet", "video_call_option_meet"),
    WHATSAPP_VIDEO("WhatsApp Video", "video_call_option_whatsapp"),
    WHATSAPP_BUSINESS_VIDEO("WhatsApp Business Video", "video_call_option_whatsapp_business"),
}

data class VideoCallTarget(
    val provider: VideoCallProvider,
    val packageName: String,
    val displayName: String,
    val launchIntent: Intent,
    val usesClipboardFallback: Boolean = false,
    val normalizedNumberForClipboard: String = "",
    val e164Number: String = "",
    val rawNumber: String = "",
    val contactId: Long? = null,
    val contactName: String? = null,
    val defaultCountryIso: String = "US",
    val requiresInAppCallTap: Boolean = false,
)

sealed interface VideoCallResolution {
    data object EmptyNumber : VideoCallResolution
    data object NoAppsInstalled : VideoCallResolution
    data class SingleTarget(val target: VideoCallTarget) : VideoCallResolution
    data class MultipleTargets(val targets: List<VideoCallTarget>) : VideoCallResolution
}

/**
 * Resolves installed video calling providers (Google Meet and WhatsApp / WhatsApp Business)
 * offline without ever falling back to cellular voice/video dialing.
 */
object VideoCallIntegrationHelper {

    const val GOOGLE_MEET_PACKAGE = "com.google.android.apps.tachyon"
    const val GOOGLE_MEET_MEETINGS_PACKAGE = "com.google.android.apps.meetings"
    val GOOGLE_MEET_PACKAGES = listOf(GOOGLE_MEET_PACKAGE, GOOGLE_MEET_MEETINGS_PACKAGE)
    const val ACTION_MEET_CALL = "com.google.android.apps.tachyon.action.CALL"
    const val EXTRA_MEET_IS_AUDIO_ONLY = "com.google.android.apps.tachyon.extra.IS_AUDIO_ONLY"
    const val MIME_MEET_PHONE = "vnd.android.cursor.item/com.google.android.apps.tachyon.phone"
    private const val TACHYON_MIME_PREFIX = "vnd.android.cursor.item/com.google.android.apps.tachyon"

    const val WHATSAPP_PACKAGE = "com.whatsapp"
    const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
    val WHATSAPP_PACKAGES = listOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE)
    const val MIME_WHATSAPP_VIDEO_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.video.call"
    const val MIME_WHATSAPP_BUSINESS_VIDEO_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.w4b.video.call"
    const val MIME_WHATSAPP_VOIP_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
    const val MIME_WHATSAPP_BUSINESS_VOIP_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.w4b.voip.call"
    const val MIME_WHATSAPP_PROFILE = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
    const val MIME_WHATSAPP_BUSINESS_PROFILE = "vnd.android.cursor.item/vnd.com.whatsapp.w4b.profile"

    const val REQUEST_CODE_VIDEO_CALL = 4912
    const val VIDEO_UNAVAILABLE_MESSAGE = "Install Google Meet or WhatsApp to make video calls"
    private const val EMPTY_NUMBER_MESSAGE = "Enter a valid phone number"

    private val PHONE_SUBSTRING_REGEX = Regex("""\+?\d[\d\s().\-\u00A0]{5,}\d""")

    private data class PhoneLookupInfo(
        val contactIds: List<Long>,
        val displayNames: List<String>,
    )

    private data class WhatsAppCandidateRow(
        val dataId: Long,
        val contactId: Long,
        val rawContactId: Long,
        val mimeType: String,
        val data1: String,
        val data3: String,
        val data4: String,
        val sync1: String,
        val displayName: String,
    )

    fun normalizeNumberForVideo(
        rawNumber: String,
        defaultCountryIso: String = "US",
    ): String {
        if (rawNumber.trim().isEmpty()) return ""
        return PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
    }

    fun lookupMeetDataRow(
        context: Context,
        contactId: Long?,
        rawNumber: String = "",
        defaultCountryIso: String = "US",
    ): Pair<Uri, String>? {
        if (!hasReadContactsPermission(context)) return null

        val lookupInfo = if (rawNumber.isNotBlank()) {
            collectPhoneLookupInfo(context, rawNumber, defaultCountryIso)
        } else {
            PhoneLookupInfo(emptyList(), emptyList())
        }
        val candidateIds = buildList {
            if (contactId != null && contactId > 0L) add(contactId)
            lookupInfo.contactIds.forEach { id ->
                if (id !in this) add(id)
            }
        }

        for (cid in candidateIds) {
            queryMeetDataRowByContactId(context, cid)?.let { return it }
        }
        return null
    }

    private fun queryMeetDataRowByContactId(
        context: Context,
        contactId: Long,
    ): Pair<Uri, String>? {
        return runCatchingLogged {
            val projection = arrayOf(
                ContactsContract.Data._ID,
                ContactsContract.Data.MIMETYPE,
            )
            val selection = "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} LIKE ?"
            val args = arrayOf(contactId.toString(), "$TACHYON_MIME_PREFIX%")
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
                    if (dataId > 0L && mime.startsWith(TACHYON_MIME_PREFIX)) {
                        matches.add(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId) to mime)
                    }
                }
            }
            matches.firstOrNull { it.second == MIME_MEET_PHONE } ?: matches.firstOrNull()
        }.getOrNull()
    }

    fun lookupWhatsAppVideoDataRow(
        context: Context,
        contactId: Long?,
        packageName: String = WHATSAPP_PACKAGE,
        rawNumber: String = "",
        defaultCountryIso: String = "US",
        contactName: String? = null,
    ): Pair<Uri, String>? {
        if (!hasReadContactsPermission(context)) return null

        val expectedMime = if (packageName == WHATSAPP_BUSINESS_PACKAGE) {
            MIME_WHATSAPP_BUSINESS_VIDEO_CALL
        } else {
            MIME_WHATSAPP_VIDEO_CALL
        }
        val normalized = if (rawNumber.isNotBlank()) normalizeNumberForVideo(rawNumber, defaultCountryIso) else ""
        val digitsOnly = normalized.filter { it.isDigit() }
        val tailDigits = digitsOnly.takeLast(10)

        val lookupInfo = if (rawNumber.isNotBlank()) {
            collectPhoneLookupInfo(context, rawNumber, defaultCountryIso)
        } else {
            PhoneLookupInfo(emptyList(), emptyList())
        }

        // Stage 1: Query via aggregate CONTACT_ID (preferring multi-number row match when rawNumber is known)
        val candidateIds = buildList {
            if (contactId != null && contactId > 0L) add(contactId)
            lookupInfo.contactIds.forEach { id ->
                if (id !in this) add(id)
            }
        }
        for (cid in candidateIds) {
            queryExactMimeDataRowByContactId(
                context = context,
                contactId = cid,
                expectedMime = expectedMime,
                normalizedNumber = normalized,
                digitsOnly = digitsOnly,
                tailDigits = tailDigits,
                defaultCountryIso = defaultCountryIso,
            )?.let { return it }
        }

        if (rawNumber.isBlank() && contactName.isNullOrBlank()) return null

        // Stage 2: Scan all MIMETYPE = expectedMime rows in Kotlin (formatting- & @lid-safe, no SQLite digit LIKE)
        val videoRows = queryAllWhatsAppMimeRows(context, expectedMime)
        if (videoRows.isEmpty()) return null

        if (tailDigits.length >= 7) {
            videoRows.firstOrNull { row ->
                matchesTargetPhone(row.data1, normalized, digitsOnly, tailDigits, defaultCountryIso) ||
                    matchesTargetPhone(row.data3, normalized, digitsOnly, tailDigits, defaultCountryIso) ||
                    matchesTargetPhone(row.data4, normalized, digitsOnly, tailDigits, defaultCountryIso) ||
                    matchesTargetPhone(row.sync1, normalized, digitsOnly, tailDigits, defaultCountryIso)
            }?.let { matched ->
                return ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, matched.dataId) to expectedMime
            }

            // Stage 3: Sibling RAW_CONTACT_ID / CONTACT_ID phone & profile bridge for pure @lid rows without digits
            val hasUnmatchedLidOrDigitlessRow = videoRows.any { row ->
                row.data1.trim().endsWith("@lid", ignoreCase = true) ||
                    row.data3.none { it.isDigit() }
            }
            if (hasUnmatchedLidOrDigitlessRow) {
                matchViaSiblingRawContactRows(
                    context = context,
                    videoRows = videoRows,
                    expectedMime = expectedMime,
                    packageName = packageName,
                    normalizedNumber = normalized,
                    digitsOnly = digitsOnly,
                    tailDigits = tailDigits,
                    defaultCountryIso = defaultCountryIso,
                )?.let { return it }
            }
        }

        // Stage 4: Exact DISPLAY_NAME_PRIMARY bridge for unmerged @lid WhatsApp contacts
        val candidateNames = (listOfNotNull(contactName) + lookupInfo.displayNames)
            .map { it.trim().lowercase() }
            .filter { name -> name.isNotEmpty() && name.any { ch -> ch.isLetter() } }
            .toSet()
        if (candidateNames.isNotEmpty()) {
            val nameMatches = videoRows.filter { row ->
                row.displayName.trim().lowercase() in candidateNames
            }
            if (nameMatches.distinctBy { it.rawContactId.takeIf { id -> id > 0L } ?: it.dataId }.size == 1) {
                val chosen = nameMatches.first()
                return ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, chosen.dataId) to expectedMime
            }
        }

        return null
    }

    internal fun collectPhoneLookupContactIds(
        context: Context,
        rawNumber: String,
        defaultCountryIso: String,
    ): List<Long> = collectPhoneLookupInfo(context, rawNumber, defaultCountryIso).contactIds

    private fun collectPhoneLookupInfo(
        context: Context,
        rawNumber: String,
        defaultCountryIso: String,
    ): PhoneLookupInfo {
        val queries = listOf(
            rawNumber.trim(),
            normalizeNumberForVideo(rawNumber, defaultCountryIso),
        ).filter { it.isNotEmpty() }.distinct()
        val ids = LinkedHashSet<Long>()
        val names = LinkedHashSet<String>()

        val richProjection = arrayOf(
            ContactsContract.PhoneLookup.CONTACT_ID,
            ContactsContract.PhoneLookup._ID,
            ContactsContract.PhoneLookup.LOOKUP_KEY,
            ContactsContract.PhoneLookup.DISPLAY_NAME,
        )
        val fallbackProjection = arrayOf(ContactsContract.PhoneLookup._ID)

        for (q in queries) {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(q),
            )
            val cursor = runCatchingLogged {
                context.contentResolver.query(lookupUri, richProjection, null, null, null)
            }.getOrNull() ?: runCatchingLogged {
                context.contentResolver.query(lookupUri, fallbackProjection, null, null, null)
            }.getOrNull()

            cursor?.use { c ->
                val cidIdx = c.getColumnIndex(ContactsContract.PhoneLookup.CONTACT_ID)
                val idIdx = c.getColumnIndex(ContactsContract.PhoneLookup._ID)
                val keyIdx = c.getColumnIndex(ContactsContract.PhoneLookup.LOOKUP_KEY)
                val nameIdx = c.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                while (c.moveToNext()) {
                    val contactIdVal = if (cidIdx >= 0) c.getLong(cidIdx) else 0L
                    val rowIdVal = if (idIdx >= 0) c.getLong(idIdx) else 0L
                    // Prefer CONTACT_ID (aggregate Contacts._ID) over PhoneLookup._ID
                    if (contactIdVal > 0L) ids.add(contactIdVal)
                    if (keyIdx >= 0) {
                        val lookupKey = c.getString(keyIdx)?.trim().orEmpty()
                        val baseId = contactIdVal.takeIf { it > 0L } ?: rowIdVal
                        if (lookupKey.isNotEmpty() && baseId > 0L) {
                            runCatchingLogged {
                                val lookupContactUri = ContactsContract.Contacts.getLookupUri(baseId, lookupKey)
                                ContactsContract.Contacts.lookupContact(context.contentResolver, lookupContactUri)
                                    ?.let { resolved -> ContentUris.parseId(resolved) }
                            }.getOrNull()?.takeIf { it > 0L }?.let { ids.add(it) }
                        }
                    }
                    if (rowIdVal > 0L) ids.add(rowIdVal)
                    if (nameIdx >= 0) {
                        c.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() }?.let { names.add(it) }
                    }
                }
            }
        }

        // Also check CommonDataKinds.Phone rows in case PhoneLookup missed formatting variants
        runCatchingLogged {
            val phoneProjection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                phoneProjection,
                null,
                null,
                null,
            )?.use { c ->
                val cidIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val normIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
                val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                while (c.moveToNext()) {
                    val number = if (numIdx >= 0) c.getString(numIdx).orEmpty() else ""
                    val normNum = if (normIdx >= 0) c.getString(normIdx).orEmpty() else ""
                    val matches = (normNum.isNotBlank() && PhoneNumberNormalizer.numbersMatch(normNum, rawNumber, defaultCountryIso)) ||
                        (number.isNotBlank() && PhoneNumberNormalizer.numbersMatch(number, rawNumber, defaultCountryIso))
                    if (matches) {
                        if (cidIdx >= 0) {
                            val cid = c.getLong(cidIdx)
                            if (cid > 0L) ids.add(cid)
                        }
                        if (nameIdx >= 0) {
                            c.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() }?.let { names.add(it) }
                        }
                    }
                }
            }
        }

        return PhoneLookupInfo(ids.toList(), names.toList())
    }

    private fun queryExactMimeDataRowByContactId(
        context: Context,
        contactId: Long,
        expectedMime: String,
        normalizedNumber: String = "",
        digitsOnly: String = "",
        tailDigits: String = "",
        defaultCountryIso: String = "US",
    ): Pair<Uri, String>? {
        val richProjection = arrayOf(
            ContactsContract.Data._ID,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA3,
        )
        val fallbackProjection = arrayOf(
            ContactsContract.Data._ID,
            ContactsContract.Data.MIMETYPE,
        )
        val selection = "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?"
        val args = arrayOf(contactId.toString(), expectedMime)

        val cursor = runCatchingLogged {
            context.contentResolver.query(ContactsContract.Data.CONTENT_URI, richProjection, selection, args, null)
        }.getOrNull() ?: runCatchingLogged {
            context.contentResolver.query(ContactsContract.Data.CONTENT_URI, fallbackProjection, selection, args, null)
        }.getOrNull() ?: return null

        val rows = mutableListOf<Triple<Long, String, String>>()
        cursor.use { c ->
            val idIdx = c.getColumnIndex(ContactsContract.Data._ID)
            val mimeIdx = c.getColumnIndex(ContactsContract.Data.MIMETYPE)
            val d1Idx = c.getColumnIndex(ContactsContract.Data.DATA1)
            val d3Idx = c.getColumnIndex(ContactsContract.Data.DATA3)
            while (c.moveToNext()) {
                if (idIdx < 0 || mimeIdx < 0) continue
                val dataId = c.getLong(idIdx)
                val mime = c.getString(mimeIdx).orEmpty()
                if (dataId > 0L && mime == expectedMime) {
                    val d1 = if (d1Idx >= 0) c.getString(d1Idx).orEmpty() else ""
                    val d3 = if (d3Idx >= 0) c.getString(d3Idx).orEmpty() else ""
                    rows.add(Triple(dataId, d1, d3))
                }
            }
        }
        if (rows.isEmpty()) return null

        val preferred = if (tailDigits.length >= 7) {
            rows.firstOrNull { (_, d1, d3) ->
                matchesTargetPhone(d1, normalizedNumber, digitsOnly, tailDigits, defaultCountryIso) ||
                    matchesTargetPhone(d3, normalizedNumber, digitsOnly, tailDigits, defaultCountryIso)
            }
        } else {
            null
        }
        val chosen = preferred ?: rows.first()
        return ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, chosen.first) to expectedMime
    }

    internal fun queryWhatsAppDataRowByNumber(
        context: Context,
        expectedMime: String,
        normalizedNumber: String,
        digitsOnly: String,
        tailDigits: String,
        defaultCountryIso: String,
    ): Pair<Uri, String>? {
        val rows = queryAllWhatsAppMimeRows(context, expectedMime)
        val matched = rows.firstOrNull { row ->
            matchesTargetPhone(row.data1, normalizedNumber, digitsOnly, tailDigits, defaultCountryIso) ||
                matchesTargetPhone(row.data3, normalizedNumber, digitsOnly, tailDigits, defaultCountryIso) ||
                matchesTargetPhone(row.data4, normalizedNumber, digitsOnly, tailDigits, defaultCountryIso) ||
                matchesTargetPhone(row.sync1, normalizedNumber, digitsOnly, tailDigits, defaultCountryIso)
        } ?: return null
        return ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, matched.dataId) to expectedMime
    }

    private fun queryAllWhatsAppMimeRows(
        context: Context,
        expectedMime: String,
    ): List<WhatsAppCandidateRow> {
        val selection = "${ContactsContract.Data.MIMETYPE} = ?"
        val args = arrayOf(expectedMime)
        val richProjection = arrayOf(
            ContactsContract.Data._ID,
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.RAW_CONTACT_ID,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA3,
            ContactsContract.Data.DATA4,
            ContactsContract.RawContacts.SYNC1,
            ContactsContract.Data.DISPLAY_NAME_PRIMARY,
        )
        val midProjection = arrayOf(
            ContactsContract.Data._ID,
            ContactsContract.Data.RAW_CONTACT_ID,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA3,
            ContactsContract.Data.DATA4,
        )
        val minProjection = arrayOf(
            ContactsContract.Data._ID,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA3,
        )
        val cursor = runCatchingLogged {
            context.contentResolver.query(ContactsContract.Data.CONTENT_URI, richProjection, selection, args, null)
        }.getOrNull() ?: runCatchingLogged {
            context.contentResolver.query(ContactsContract.Data.CONTENT_URI, midProjection, selection, args, null)
        }.getOrNull() ?: runCatchingLogged {
            context.contentResolver.query(ContactsContract.Data.CONTENT_URI, minProjection, selection, args, null)
        }.getOrNull() ?: return emptyList()

        val result = mutableListOf<WhatsAppCandidateRow>()
        cursor.use { c ->
            val idIdx = c.getColumnIndex(ContactsContract.Data._ID)
            val cidIdx = c.getColumnIndex(ContactsContract.Data.CONTACT_ID)
            val rawCidIdx = c.getColumnIndex(ContactsContract.Data.RAW_CONTACT_ID)
            val mimeIdx = c.getColumnIndex(ContactsContract.Data.MIMETYPE)
            val d1Idx = c.getColumnIndex(ContactsContract.Data.DATA1)
            val d3Idx = c.getColumnIndex(ContactsContract.Data.DATA3)
            val d4Idx = c.getColumnIndex(ContactsContract.Data.DATA4)
            val sync1Idx = c.getColumnIndex(ContactsContract.RawContacts.SYNC1)
            val nameIdx = c.getColumnIndex(ContactsContract.Data.DISPLAY_NAME_PRIMARY)
            while (c.moveToNext()) {
                if (idIdx < 0 || mimeIdx < 0) continue
                val dataId = c.getLong(idIdx)
                val mime = c.getString(mimeIdx).orEmpty()
                if (dataId <= 0L || mime != expectedMime) continue
                result.add(
                    WhatsAppCandidateRow(
                        dataId = dataId,
                        contactId = if (cidIdx >= 0) c.getLong(cidIdx) else 0L,
                        rawContactId = if (rawCidIdx >= 0) c.getLong(rawCidIdx) else 0L,
                        mimeType = mime,
                        data1 = if (d1Idx >= 0) c.getString(d1Idx).orEmpty() else "",
                        data3 = if (d3Idx >= 0) c.getString(d3Idx).orEmpty() else "",
                        data4 = if (d4Idx >= 0) c.getString(d4Idx).orEmpty() else "",
                        sync1 = if (sync1Idx >= 0) c.getString(sync1Idx).orEmpty() else "",
                        displayName = if (nameIdx >= 0) c.getString(nameIdx).orEmpty() else "",
                    )
                )
            }
        }
        return result
    }

    private fun matchViaSiblingRawContactRows(
        context: Context,
        videoRows: List<WhatsAppCandidateRow>,
        expectedMime: String,
        packageName: String,
        normalizedNumber: String,
        digitsOnly: String,
        tailDigits: String,
        defaultCountryIso: String,
    ): Pair<Uri, String>? {
        val rawIds = videoRows.map { it.rawContactId }.filter { it > 0L }.toSet()
        val contactIds = videoRows.map { it.contactId }.filter { it > 0L }.toSet()
        if (rawIds.isEmpty() && contactIds.isEmpty()) return null

        val profileMime = if (packageName == WHATSAPP_BUSINESS_PACKAGE) {
            MIME_WHATSAPP_BUSINESS_PROFILE
        } else {
            MIME_WHATSAPP_PROFILE
        }
        val voipMime = if (packageName == WHATSAPP_BUSINESS_PACKAGE) {
            MIME_WHATSAPP_BUSINESS_VOIP_CALL
        } else {
            MIME_WHATSAPP_VOIP_CALL
        }
        val siblingMimes = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
            profileMime,
            voipMime,
        )
        val selection = "${ContactsContract.Data.MIMETYPE} IN (?, ?, ?)"
        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.RAW_CONTACT_ID,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA3,
            ContactsContract.Data.DATA4,
        )
        val cursor = runCatchingLogged {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                selection,
                siblingMimes,
                null,
            )
        }.getOrNull() ?: return null

        cursor.use { c ->
            val cidIdx = c.getColumnIndex(ContactsContract.Data.CONTACT_ID)
            val rawCidIdx = c.getColumnIndex(ContactsContract.Data.RAW_CONTACT_ID)
            val mimeIdx = c.getColumnIndex(ContactsContract.Data.MIMETYPE)
            val d1Idx = c.getColumnIndex(ContactsContract.Data.DATA1)
            val d3Idx = c.getColumnIndex(ContactsContract.Data.DATA3)
            val d4Idx = c.getColumnIndex(ContactsContract.Data.DATA4)
            while (c.moveToNext()) {
                val mime = if (mimeIdx >= 0) c.getString(mimeIdx).orEmpty() else ""
                if (mime !in siblingMimes) continue
                val siblingRawId = if (rawCidIdx >= 0) c.getLong(rawCidIdx) else 0L
                val siblingCid = if (cidIdx >= 0) c.getLong(cidIdx) else 0L
                if (siblingRawId !in rawIds && siblingCid !in contactIds) continue

                val d1 = if (d1Idx >= 0) c.getString(d1Idx).orEmpty() else ""
                val d3 = if (d3Idx >= 0) c.getString(d3Idx).orEmpty() else ""
                val d4 = if (d4Idx >= 0) c.getString(d4Idx).orEmpty() else ""
                val matches = matchesTargetPhone(d1, normalizedNumber, digitsOnly, tailDigits, defaultCountryIso) ||
                    matchesTargetPhone(d3, normalizedNumber, digitsOnly, tailDigits, defaultCountryIso) ||
                    matchesTargetPhone(d4, normalizedNumber, digitsOnly, tailDigits, defaultCountryIso)
                if (matches) {
                    val matchedVideo = videoRows.firstOrNull {
                        (siblingRawId > 0L && it.rawContactId == siblingRawId) ||
                            (siblingCid > 0L && it.contactId == siblingCid)
                    }
                    if (matchedVideo != null) {
                        return ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, matchedVideo.dataId) to expectedMime
                    }
                }
            }
        }
        return null
    }

    internal fun matchesTargetPhone(
        candidateText: String?,
        normalizedNumber: String,
        digitsOnly: String,
        tailDigits: String,
        defaultCountryIso: String,
    ): Boolean {
        if (candidateText.isNullOrBlank()) return false
        val trimmed = candidateText.trim()
        // Never treat opaque WhatsApp @lid identifiers as phone digits
        if (trimmed.endsWith("@lid", ignoreCase = true)) return false

        val core = trimmed.substringBefore("@").trim()
        val candDigits = core.filter { it.isDigit() }
        if (candDigits.length < 7) return false
        if (digitsOnly.isNotEmpty() && candDigits == digitsOnly) return true
        if (tailDigits.length >= 10 && candDigits.length >= 10 && candDigits.takeLast(10) == tailDigits) {
            return true
        }
        for (match in PHONE_SUBSTRING_REGEX.findAll(core)) {
            if (PhoneNumberNormalizer.numbersMatch(match.value, normalizedNumber, defaultCountryIso)) {
                return true
            }
        }
        return PhoneNumberNormalizer.numbersMatch(core, normalizedNumber, defaultCountryIso)
    }

    fun buildMeetVideoIntent(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        defaultCountryIso: String = "US",
        packageName: String = GOOGLE_MEET_PACKAGE,
    ): Intent? {
        val dataRow = lookupMeetDataRow(context, contactId, rawNumber, defaultCountryIso)
        if (dataRow != null) {
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(dataRow.first, dataRow.second)
                setPackage(packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val normalized = normalizeNumberForVideo(rawNumber, defaultCountryIso)
        if (normalized.isEmpty()) return null
        return Intent(ACTION_MEET_CALL, Uri.parse("tel:$normalized")).apply {
            setPackage(packageName)
            putExtra(EXTRA_MEET_IS_AUDIO_ONLY, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildWhatsAppVideoIntent(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        defaultCountryIso: String = "US",
        packageName: String = WHATSAPP_PACKAGE,
        contactName: String? = null,
    ): Intent? {
        val dataRow = lookupWhatsAppVideoDataRow(
            context = context,
            contactId = contactId,
            packageName = packageName,
            rawNumber = rawNumber,
            defaultCountryIso = defaultCountryIso,
            contactName = contactName,
        )
        if (dataRow != null) {
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(dataRow.first, dataRow.second)
                setPackage(packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val normalized = normalizeNumberForVideo(rawNumber, defaultCountryIso)
        val digitsOnly = normalized.filter { it.isDigit() }
        if (digitsOnly.isEmpty()) return null

        val whatsappSchemeIntent = buildWhatsAppSchemeIntent(digitsOnly, packageName)
        if (isResolvable(context, whatsappSchemeIntent)) {
            return whatsappSchemeIntent
        }
        return buildWhatsAppWaMeIntent(digitsOnly, packageName)
    }

    private fun buildWhatsAppSchemeIntent(
        digitsOnly: String,
        packageName: String,
    ): Intent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$digitsOnly")).apply {
        setPackage(packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun buildWhatsAppWaMeIntent(
        digitsOnly: String,
        packageName: String,
    ): Intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digitsOnly")).apply {
        setPackage(packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun resolveAvailableVideoTargets(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        defaultCountryIso: String = "US",
        contactName: String? = null,
    ): List<VideoCallTarget> {
        val normalized = normalizeNumberForVideo(rawNumber, defaultCountryIso)
        if (normalized.isEmpty()) return emptyList()

        val targets = mutableListOf<VideoCallTarget>()
        resolveMeetTarget(
            context = context,
            rawNumber = rawNumber,
            normalized = normalized,
            contactId = contactId,
            defaultCountryIso = defaultCountryIso,
        )?.let { targets.add(it) }

        val whatsAppProviders = listOf(
            WHATSAPP_PACKAGE to VideoCallProvider.WHATSAPP_VIDEO,
            WHATSAPP_BUSINESS_PACKAGE to VideoCallProvider.WHATSAPP_BUSINESS_VIDEO,
        )
        for ((pkg, provider) in whatsAppProviders) {
            resolveWhatsAppTarget(
                context = context,
                rawNumber = rawNumber,
                normalized = normalized,
                contactId = contactId,
                defaultCountryIso = defaultCountryIso,
                packageName = pkg,
                provider = provider,
                contactName = contactName,
            )?.let { targets.add(it) }
        }
        return targets
    }

    fun resolveVideoCall(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        defaultCountryIso: String = "US",
        contactName: String? = null,
    ): VideoCallResolution {
        if (normalizeNumberForVideo(rawNumber, defaultCountryIso).isEmpty()) {
            return VideoCallResolution.EmptyNumber
        }
        val targets = resolveAvailableVideoTargets(
            context = context,
            rawNumber = rawNumber,
            contactId = contactId,
            defaultCountryIso = defaultCountryIso,
            contactName = contactName,
        )
        return when (targets.size) {
            0 -> VideoCallResolution.NoAppsInstalled
            1 -> VideoCallResolution.SingleTarget(targets.first())
            else -> VideoCallResolution.MultipleTargets(targets)
        }
    }

    fun missingDirectVideoPermissions(context: Context): Array<String> {
        return listOf(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE,
        ).filter { perm ->
            ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()
    }

    internal fun unwrapHostActivity(context: Context): Activity? {
        var current: Context? = context
        while (current != null) {
            if (current is Activity) return current
            val clsName = current.javaClass.name
            current = when {
                current is ContextThemeWrapper -> current.baseContext
                current is android.content.ContextWrapper &&
                    (clsName.contains("ContextThemeWrapper") || clsName.contains("TintContextWrapper")) ->
                    current.baseContext
                else -> null
            }
        }
        return null
    }

    internal fun startVideoIntent(
        context: Context,
        sourceIntent: Intent,
    ) {
        val hostActivity = unwrapHostActivity(context)
        val isContactsDataRow = sourceIntent.data?.scheme == "content" &&
            sourceIntent.data?.authority == ContactsContract.AUTHORITY
        if (hostActivity != null && isContactsDataRow) {
            val activityIntent = Intent(sourceIntent).apply {
                flags = (flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()) or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            hostActivity.startActivity(activityIntent)
        } else if (hostActivity != null) {
            val activityIntent = Intent(sourceIntent).apply {
                flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
            }
            hostActivity.startActivity(activityIntent)
        } else {
            context.startActivity(sourceIntent)
        }
    }

    internal fun launchWhatsAppDirectChatForCall(
        context: Context,
        digitsOnly: String,
        packageName: String,
        isVideo: Boolean = true,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val autoCallEnabled = WhatsAppCallAccessibilityService.isServiceEnabled(context)
        val targetPkg = packageName.ifBlank { WHATSAPP_PACKAGE }
        val hintMessage = when {
            autoCallEnabled && isVideo -> "Starting WhatsApp video call..."
            autoCallEnabled -> "Starting WhatsApp voice call..."
            isVideo -> "Tap the video icon at top right in WhatsApp to start video call"
            else -> "Tap the call icon at top right in WhatsApp to start voice call"
        }

        if (digitsOnly.isNotEmpty()) {
            val candidates = buildList {
                if (packageName.isNotBlank()) {
                    add(buildWhatsAppSchemeIntent(digitsOnly, packageName))
                    add(buildWhatsAppWaMeIntent(digitsOnly, packageName))
                }
                add(
                    Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$digitsOnly")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
            for (candidate in candidates) {
                if (!isResolvable(context, candidate)) continue
                if (autoCallEnabled) {
                    WhatsAppAutoCallEngine.arm(
                        packageName = candidate.`package` ?: targetPkg,
                        isVideo = isVideo,
                        rawNumber = digitsOnly,
                    )
                }
                val started = runCatchingLogged {
                    context.startActivity(candidate)
                    true
                }.getOrDefault(false)
                if (started) {
                    if (autoCallEnabled) {
                        onFeedback?.invoke(hintMessage)
                    } else {
                        emitFeedback(context, hintMessage, onFeedback)
                    }
                    return true
                }
            }
        }

        val launcherIntent = if (packageName.isNotBlank()) {
            resolveLauncherIntent(context.packageManager, packageName)
        } else {
            null
        }
        if (launcherIntent != null) {
            val started = runCatchingLogged {
                context.startActivity(launcherIntent)
                true
            }.getOrDefault(false)
            if (started) {
                emitFeedback(context, hintMessage, onFeedback)
                return true
            }
        }
        if (autoCallEnabled) {
            WhatsAppAutoCallEngine.disarm()
        }
        return false
    }

    internal fun startWhatsAppContactsDataIntentWithWatchdog(
        context: Context,
        dataIntent: Intent,
        digitsOnly: String,
        packageName: String,
        isVideo: Boolean = true,
        onFeedback: ((String) -> Unit)? = null,
    ) {
        val hostActivity = unwrapHostActivity(context)
        val lifecycleOwner = hostActivity as? LifecycleOwner
        if (hostActivity == null || lifecycleOwner == null || digitsOnly.isEmpty()) {
            startVideoIntent(context, dataIntent)
            return
        }

        val mainHandler = Handler(Looper.getMainLooper())
        val launchRealtimeMs = SystemClock.elapsedRealtime()
        var sawPause = false
        var sawStop = false
        var cleanedUp = false

        lateinit var observer: LifecycleEventObserver
        lateinit var sameFrameAbortCheck: Runnable
        lateinit var cleanupTimeout: Runnable

        fun cleanup() {
            if (cleanedUp) return
            cleanedUp = true
            mainHandler.removeCallbacks(sameFrameAbortCheck)
            mainHandler.removeCallbacks(cleanupTimeout)
            runCatchingLogged { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        fun triggerFallbackOnce() {
            if (cleanedUp) return
            cleanup()
            launchWhatsAppDirectChatForCall(
                context = hostActivity,
                digitsOnly = digitsOnly,
                packageName = packageName,
                isVideo = isVideo,
                onFeedback = onFeedback,
            )
        }

        sameFrameAbortCheck = Runnable {
            val isResumed = lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED
            val hasFocus = runCatchingLogged { hostActivity.window?.decorView?.hasWindowFocus() == true }.getOrDefault(false)
            if (!cleanedUp && !sawPause && !sawStop && !hostActivity.isFinishing && !hostActivity.isDestroyed && isResumed && hasFocus) {
                triggerFallbackOnce()
            }
        }
        cleanupTimeout = Runnable { cleanup() }

        observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> sawPause = true
                Lifecycle.Event.ON_STOP -> {
                    sawStop = true
                    cleanup()
                }
                Lifecycle.Event.ON_DESTROY -> cleanup()
                Lifecycle.Event.ON_RESUME -> {
                    val elapsed = SystemClock.elapsedRealtime() - launchRealtimeMs
                    if (sawPause && !sawStop && elapsed < 1_800L) {
                        triggerFallbackOnce()
                    }
                }
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        mainHandler.postDelayed(sameFrameAbortCheck, 450L)
        mainHandler.postDelayed(cleanupTimeout, 1_800L)

        try {
            startVideoIntent(context, dataIntent)
        } catch (t: Throwable) {
            cleanup()
            throw t
        }
    }

    fun launchVideoCallTarget(
        context: Context,
        target: VideoCallTarget,
        onFeedback: ((String) -> Unit)? = null,
        onNeedPermissions: ((Array<String>) -> Unit)? = null,
    ): Boolean {
        if (target.usesClipboardFallback && target.normalizedNumberForClipboard.isNotBlank()) {
            copyNumberToClipboard(context, target.normalizedNumberForClipboard)
        }

        var effectiveIntent = target.launchIntent
        val isWhatsApp = target.provider == VideoCallProvider.WHATSAPP_VIDEO ||
            target.provider == VideoCallProvider.WHATSAPP_BUSINESS_VIDEO
        if (isWhatsApp &&
            effectiveIntent.data?.authority != ContactsContract.AUTHORITY &&
            target.rawNumber.isNotBlank()
        ) {
            lookupWhatsAppVideoDataRow(
                context = context,
                contactId = target.contactId,
                packageName = target.packageName,
                rawNumber = target.rawNumber,
                defaultCountryIso = target.defaultCountryIso,
                contactName = target.contactName,
            )?.let { (uri, mime) ->
                val refreshed = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    setPackage(target.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (isResolvable(context, refreshed)) {
                    effectiveIntent = refreshed
                }
            }
        }

        val norm = target.e164Number
            .ifBlank { target.normalizedNumberForClipboard }
            .ifBlank { normalizeNumberForVideo(target.rawNumber, target.defaultCountryIso) }
        val digitsOnly = norm.filter { it.isDigit() }
        val autoCallEnabled = isWhatsApp && WhatsAppCallAccessibilityService.isServiceEnabled(context)

        if (autoCallEnabled) {
            if (digitsOnly.isNotEmpty() && isNonSystemDialerApp(context)) {
                val directChatIntent = when {
                    isResolvable(context, buildWhatsAppSchemeIntent(digitsOnly, target.packageName)) ->
                        buildWhatsAppSchemeIntent(digitsOnly, target.packageName)
                    isResolvable(context, buildWhatsAppWaMeIntent(digitsOnly, target.packageName)) ->
                        buildWhatsAppWaMeIntent(digitsOnly, target.packageName)
                    else -> null
                }
                if (directChatIntent != null) {
                    effectiveIntent = directChatIntent
                }
            }
            WhatsAppAutoCallEngine.arm(
                packageName = target.packageName,
                isVideo = true,
                rawNumber = norm,
                contactName = target.contactName,
            )
        }

        val isWhatsAppContactsRow = isWhatsApp && effectiveIntent.data?.authority == ContactsContract.AUTHORITY

        val launchAttempt = runCatchingLogged {
            if (isWhatsAppContactsRow) {
                startWhatsAppContactsDataIntentWithWatchdog(
                    context = context,
                    dataIntent = effectiveIntent,
                    digitsOnly = digitsOnly,
                    packageName = target.packageName,
                    isVideo = true,
                    onFeedback = onFeedback,
                )
            } else {
                startVideoIntent(context, effectiveIntent)
            }
        }
        if (launchAttempt.isSuccess) {
            if (isWhatsApp &&
                !autoCallEnabled &&
                !isWhatsAppContactsRow &&
                (effectiveIntent.data?.scheme == "whatsapp" || effectiveIntent.data?.host == "wa.me") &&
                target.requiresInAppCallTap
            ) {
                emitFeedback(context, "Contact not synced in WhatsApp Contacts — tap the video icon in chat", onFeedback)
            }
            return true
        }

        val failure = launchAttempt.exceptionOrNull()
        if (failure is SecurityException) {
            val missing = missingDirectVideoPermissions(context)
            if (missing.isNotEmpty() && onNeedPermissions != null) {
                onNeedPermissions(missing)
                return false
            }
        }

        if (target.provider == VideoCallProvider.GOOGLE_MEET || target.launchIntent.action == ACTION_MEET_CALL) {
            val launcherIntent = resolveLauncherIntent(context.packageManager, target.packageName)
            if (launcherIntent != null) {
                val numberForClipboard = target.e164Number
                    .ifBlank { target.normalizedNumberForClipboard }
                    .ifBlank { target.launchIntent.data?.schemeSpecificPart.orEmpty() }
                if (numberForClipboard.isNotBlank()) {
                    copyNumberToClipboard(context, numberForClipboard)
                }
                val fallbackLaunched = runCatchingLogged {
                    startVideoIntent(context, launcherIntent)
                    true
                }.getOrDefault(false)
                if (fallbackLaunched) return true
            }
        } else if (isWhatsApp) {
            if (digitsOnly.isNotEmpty() && effectiveIntent.data?.scheme != "whatsapp") {
                val whatsappChatIntent = buildWhatsAppSchemeIntent(digitsOnly, target.packageName)
                if (isResolvable(context, whatsappChatIntent) &&
                    runCatchingLogged {
                        startVideoIntent(context, whatsappChatIntent)
                        true
                    }.getOrDefault(false)
                ) {
                    return true
                }
            }
            if (digitsOnly.isNotEmpty() && effectiveIntent.data?.host != "wa.me") {
                val waMeFallback = buildWhatsAppWaMeIntent(digitsOnly, target.packageName)
                if (isResolvable(context, waMeFallback) &&
                    runCatchingLogged {
                        startVideoIntent(context, waMeFallback)
                        true
                    }.getOrDefault(false)
                ) {
                    return true
                }
            }
            val launcherIntent = resolveLauncherIntent(context.packageManager, target.packageName)
            if (launcherIntent != null) {
                if (norm.isNotBlank()) {
                    copyNumberToClipboard(context, norm)
                }
                if (runCatchingLogged {
                        startVideoIntent(context, launcherIntent)
                        true
                    }.getOrDefault(false)
                ) {
                    return true
                }
            }
        }

        if (autoCallEnabled) {
            WhatsAppAutoCallEngine.disarm()
        }
        emitFeedback(context, VIDEO_UNAVAILABLE_MESSAGE, onFeedback)
        return false
    }

    fun launchOrChooseVideoCall(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        defaultCountryIso: String = "US",
        contactName: String? = null,
        onChooseTargets: (List<VideoCallTarget>) -> Unit,
        onFeedback: ((String) -> Unit)? = null,
        onNeedPermissions: ((Array<String>) -> Unit)? = null,
    ): Boolean {
        return when (val resolution = resolveVideoCall(context, rawNumber, contactId, defaultCountryIso, contactName)) {
            VideoCallResolution.EmptyNumber -> {
                emitFeedback(context, EMPTY_NUMBER_MESSAGE, onFeedback)
                false
            }
            VideoCallResolution.NoAppsInstalled -> {
                emitFeedback(context, VIDEO_UNAVAILABLE_MESSAGE, onFeedback)
                false
            }
            is VideoCallResolution.SingleTarget -> {
                launchVideoCallTarget(context, resolution.target, onFeedback, onNeedPermissions)
            }
            is VideoCallResolution.MultipleTargets -> {
                onChooseTargets(resolution.targets)
                true
            }
        }
    }

    fun launchMeetVideoCall(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        defaultCountryIso: String = "US",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val normalized = normalizeNumberForVideo(rawNumber, defaultCountryIso)
        if (normalized.isEmpty()) {
            emitFeedback(context, EMPTY_NUMBER_MESSAGE, onFeedback)
            return false
        }
        val target = resolveMeetTarget(
            context = context,
            rawNumber = rawNumber,
            normalized = normalized,
            contactId = contactId,
            defaultCountryIso = defaultCountryIso,
        )
        if (target == null) {
            emitFeedback(context, VIDEO_UNAVAILABLE_MESSAGE, onFeedback)
            return false
        }
        return launchVideoCallTarget(context, target, onFeedback)
    }

    private fun resolveMeetTarget(
        context: Context,
        rawNumber: String,
        normalized: String,
        contactId: Long?,
        defaultCountryIso: String,
    ): VideoCallTarget? {
        val pm = context.packageManager
        val dataRow = lookupMeetDataRow(context, contactId, rawNumber, defaultCountryIso)
        if (dataRow != null) {
            for (pkg in GOOGLE_MEET_PACKAGES) {
                if (isPackageDisabled(pm, pkg)) continue
                val dataIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(dataRow.first, dataRow.second)
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (isResolvable(context, dataIntent)) {
                    return VideoCallTarget(
                        provider = VideoCallProvider.GOOGLE_MEET,
                        packageName = pkg,
                        displayName = VideoCallProvider.GOOGLE_MEET.label,
                        launchIntent = dataIntent,
                        e164Number = normalized,
                    )
                }
            }
        }

        for (pkg in GOOGLE_MEET_PACKAGES) {
            if (isPackageDisabled(pm, pkg)) continue
            val callIntent = Intent(ACTION_MEET_CALL, Uri.parse("tel:$normalized")).apply {
                setPackage(pkg)
                putExtra(EXTRA_MEET_IS_AUDIO_ONLY, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (isResolvable(context, callIntent)) {
                return VideoCallTarget(
                    provider = VideoCallProvider.GOOGLE_MEET,
                    packageName = pkg,
                    displayName = VideoCallProvider.GOOGLE_MEET.label,
                    launchIntent = callIntent,
                    e164Number = normalized,
                )
            }
        }

        for (pkg in GOOGLE_MEET_PACKAGES) {
            val launcherIntent = resolveLauncherIntent(pm, pkg) ?: continue
            return VideoCallTarget(
                provider = VideoCallProvider.GOOGLE_MEET,
                packageName = pkg,
                displayName = VideoCallProvider.GOOGLE_MEET.label,
                launchIntent = launcherIntent,
                usesClipboardFallback = true,
                normalizedNumberForClipboard = normalized,
                e164Number = normalized,
            )
        }

        return null
    }

    private fun resolveWhatsAppTarget(
        context: Context,
        rawNumber: String,
        normalized: String,
        contactId: Long?,
        defaultCountryIso: String,
        packageName: String,
        provider: VideoCallProvider,
        contactName: String? = null,
    ): VideoCallTarget? {
        val pm = context.packageManager
        if (isPackageDisabled(pm, packageName)) return null

        val dataRow = lookupWhatsAppVideoDataRow(
            context = context,
            contactId = contactId,
            packageName = packageName,
            rawNumber = rawNumber,
            defaultCountryIso = defaultCountryIso,
            contactName = contactName,
        )
        if (dataRow != null) {
            val dataIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(dataRow.first, dataRow.second)
                setPackage(packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (isResolvable(context, dataIntent)) {
                return VideoCallTarget(
                    provider = provider,
                    packageName = packageName,
                    displayName = provider.label,
                    launchIntent = dataIntent,
                    e164Number = normalized,
                    rawNumber = rawNumber,
                    contactId = contactId,
                    contactName = contactName,
                    defaultCountryIso = defaultCountryIso,
                    requiresInAppCallTap = false,
                )
            }
        }

        val digitsOnly = normalized.filter { it.isDigit() }
        if (digitsOnly.isNotEmpty()) {
            val whatsappSchemeIntent = buildWhatsAppSchemeIntent(digitsOnly, packageName)
            if (isResolvable(context, whatsappSchemeIntent)) {
                return VideoCallTarget(
                    provider = provider,
                    packageName = packageName,
                    displayName = provider.label,
                    launchIntent = whatsappSchemeIntent,
                    e164Number = normalized,
                    rawNumber = rawNumber,
                    contactId = contactId,
                    contactName = contactName,
                    defaultCountryIso = defaultCountryIso,
                    requiresInAppCallTap = true,
                )
            }
            val waMeIntent = buildWhatsAppWaMeIntent(digitsOnly, packageName)
            if (isResolvable(context, waMeIntent)) {
                return VideoCallTarget(
                    provider = provider,
                    packageName = packageName,
                    displayName = provider.label,
                    launchIntent = waMeIntent,
                    e164Number = normalized,
                    rawNumber = rawNumber,
                    contactId = contactId,
                    contactName = contactName,
                    defaultCountryIso = defaultCountryIso,
                    requiresInAppCallTap = true,
                )
            }
        }

        val launcherIntent = resolveLauncherIntent(pm, packageName) ?: return null
        return VideoCallTarget(
            provider = provider,
            packageName = packageName,
            displayName = provider.label,
            launchIntent = launcherIntent,
            usesClipboardFallback = true,
            normalizedNumberForClipboard = normalized,
            e164Number = normalized,
            rawNumber = rawNumber,
            contactId = contactId,
            contactName = contactName,
            defaultCountryIso = defaultCountryIso,
            requiresInAppCallTap = true,
        )
    }

    private fun resolveLauncherIntent(
        pm: PackageManager,
        packageName: String,
    ): Intent? {
        if (isPackageDisabled(pm, packageName)) return null

        val direct = runCatchingLogged { pm.getLaunchIntentForPackage(packageName) }.getOrNull()
        if (direct != null) {
            return Intent(direct).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        for (category in listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_INFO)) {
            val query = Intent(Intent.ACTION_MAIN).apply {
                addCategory(category)
                setPackage(packageName)
            }
            val match = runCatchingLogged { pm.queryIntentActivities(query, 0) }
                .getOrDefault(emptyList())
                .firstOrNull { !it.activityInfo?.name.isNullOrBlank() }
            if (match != null) {
                return Intent(Intent.ACTION_MAIN).apply {
                    addCategory(category)
                    setPackage(packageName)
                    setClassName(packageName, match.activityInfo.name)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }
        return null
    }

    internal fun isNonSystemDialerApp(context: Context): Boolean {
        val flags = context.applicationInfo?.flags ?: 0
        return (flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0
    }

    private fun isPackageDisabled(
        pm: PackageManager,
        packageName: String,
    ): Boolean {
        return runCatchingLogged {
            !pm.getApplicationInfo(packageName, 0).enabled
        }.getOrDefault(false)
    }

    private fun hasReadContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun copyNumberToClipboard(
        context: Context,
        normalizedNumber: String,
    ) {
        runCatchingLogged {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Video call number", normalizedNumber))
        }
    }

    private fun emitFeedback(
        context: Context,
        message: String,
        onFeedback: ((String) -> Unit)?,
    ) {
        onFeedback?.invoke(message) ?: Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    private fun isResolvable(
        context: Context,
        intent: Intent,
    ): Boolean {
        return runCatchingLogged {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
