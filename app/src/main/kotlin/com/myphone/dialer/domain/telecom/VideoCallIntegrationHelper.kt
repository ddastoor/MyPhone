package com.myphone.dialer.domain.telecom

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.view.ContextThemeWrapper
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer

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

    const val REQUEST_CODE_VIDEO_CALL = 4912
    const val VIDEO_UNAVAILABLE_MESSAGE = "Install Google Meet or WhatsApp to make video calls"
    private const val EMPTY_NUMBER_MESSAGE = "Enter a valid phone number"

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

        val candidateIds = buildList {
            if (contactId != null && contactId > 0L) add(contactId)
            if (rawNumber.isNotBlank()) {
                collectPhoneLookupContactIds(context, rawNumber, defaultCountryIso).forEach { id ->
                    if (id !in this) add(id)
                }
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
        return runCatching {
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
    ): Pair<Uri, String>? {
        if (!hasReadContactsPermission(context)) return null

        val expectedMime = if (packageName == WHATSAPP_BUSINESS_PACKAGE) {
            MIME_WHATSAPP_BUSINESS_VIDEO_CALL
        } else {
            MIME_WHATSAPP_VIDEO_CALL
        }

        // Step A: Direct CONTACT_ID query, then Step B: PhoneLookup matching contact IDs
        val candidateIds = buildList {
            if (contactId != null && contactId > 0L) add(contactId)
            if (rawNumber.isNotBlank()) {
                collectPhoneLookupContactIds(context, rawNumber, defaultCountryIso).forEach { id ->
                    if (id !in this) add(id)
                }
            }
        }
        for (cid in candidateIds) {
            queryExactMimeDataRowByContactId(context, cid, expectedMime)?.let { return it }
        }

        // Step C: Search unmerged ContactsContract.Data rows matching JID (DATA1 = "<digits>@s.whatsapp.net") or DATA3
        if (rawNumber.isNotBlank()) {
            val normalized = normalizeNumberForVideo(rawNumber, defaultCountryIso)
            val digitsOnly = normalized.filter { it.isDigit() }
            val tailDigits = digitsOnly.takeLast(10)
            if (tailDigits.length >= 7) {
                queryWhatsAppDataRowByNumber(
                    context = context,
                    expectedMime = expectedMime,
                    normalizedNumber = normalized,
                    digitsOnly = digitsOnly,
                    tailDigits = tailDigits,
                    defaultCountryIso = defaultCountryIso,
                )?.let { return it }
            }
        }
        return null
    }

    internal fun collectPhoneLookupContactIds(
        context: Context,
        rawNumber: String,
        defaultCountryIso: String,
    ): List<Long> {
        val queries = listOf(
            rawNumber.trim(),
            normalizeNumberForVideo(rawNumber, defaultCountryIso),
        ).filter { it.isNotEmpty() }.distinct()
        val ids = LinkedHashSet<Long>()
        for (q in queries) {
            runCatching {
                val lookupUri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(q),
                )
                context.contentResolver.query(
                    lookupUri,
                    arrayOf(ContactsContract.PhoneLookup._ID),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        if (id > 0L) ids.add(id)
                    }
                }
            }
        }
        return ids.toList()
    }

    private fun queryExactMimeDataRowByContactId(
        context: Context,
        contactId: Long,
        expectedMime: String,
    ): Pair<Uri, String>? {
        return runCatching {
            val projection = arrayOf(
                ContactsContract.Data._ID,
                ContactsContract.Data.MIMETYPE,
            )
            val selection = "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?"
            val args = arrayOf(contactId.toString(), expectedMime)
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
                    if (dataId > 0L && mime == expectedMime) {
                        return@runCatching ContentUris.withAppendedId(
                            ContactsContract.Data.CONTENT_URI,
                            dataId,
                        ) to mime
                    }
                }
                null
            }
        }.getOrNull()
    }

    internal fun queryWhatsAppDataRowByNumber(
        context: Context,
        expectedMime: String,
        normalizedNumber: String,
        digitsOnly: String,
        tailDigits: String,
        defaultCountryIso: String,
    ): Pair<Uri, String>? {
        return runCatching {
            val projection = arrayOf(
                ContactsContract.Data._ID,
                ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1,
                ContactsContract.Data.DATA3,
            )
            val selection = "${ContactsContract.Data.MIMETYPE} = ? AND " +
                "(${ContactsContract.Data.DATA1} LIKE ? OR ${ContactsContract.Data.DATA1} LIKE ? OR ${ContactsContract.Data.DATA3} LIKE ?)"
            val args = arrayOf(expectedMime, "$digitsOnly@%", "%$tailDigits%", "%$tailDigits%")
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Data._ID)
                val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
                val d1Idx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
                val d3Idx = cursor.getColumnIndex(ContactsContract.Data.DATA3)
                while (cursor.moveToNext()) {
                    if (idIdx < 0 || mimeIdx < 0) continue
                    val dataId = cursor.getLong(idIdx)
                    val mime = cursor.getString(mimeIdx).orEmpty()
                    val data1 = if (d1Idx >= 0) cursor.getString(d1Idx).orEmpty() else ""
                    val data3 = if (d3Idx >= 0) cursor.getString(d3Idx).orEmpty() else ""
                    if (dataId <= 0L || mime != expectedMime) continue
                    if (data1.isBlank() && data3.isBlank()) continue
                    val matches = data1.startsWith("$digitsOnly@") ||
                        (data1.isNotBlank() && PhoneNumberNormalizer.numbersMatch(
                            data1.substringBefore("@"),
                            normalizedNumber,
                            defaultCountryIso,
                        )) ||
                        (data3.isNotBlank() && PhoneNumberNormalizer.numbersMatch(
                            data3,
                            normalizedNumber,
                            defaultCountryIso,
                        ))
                    if (matches) {
                        return@runCatching ContentUris.withAppendedId(
                            ContactsContract.Data.CONTENT_URI,
                            dataId,
                        ) to mime
                    }
                }
                null
            }
        }.getOrNull()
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
    ): Intent? {
        val dataRow = lookupWhatsAppVideoDataRow(
            context = context,
            contactId = contactId,
            packageName = packageName,
            rawNumber = rawNumber,
            defaultCountryIso = defaultCountryIso,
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
            )?.let { targets.add(it) }
        }
        return targets
    }

    fun resolveVideoCall(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        defaultCountryIso: String = "US",
    ): VideoCallResolution {
        if (normalizeNumberForVideo(rawNumber, defaultCountryIso).isEmpty()) {
            return VideoCallResolution.EmptyNumber
        }
        val targets = resolveAvailableVideoTargets(
            context = context,
            rawNumber = rawNumber,
            contactId = contactId,
            defaultCountryIso = defaultCountryIso,
        )
        return when (targets.size) {
            0 -> VideoCallResolution.NoAppsInstalled
            1 -> VideoCallResolution.SingleTarget(targets.first())
            else -> VideoCallResolution.MultipleTargets(targets)
        }
    }

    internal fun unwrapHostActivity(context: Context): Activity? {
        var current: Context? = context
        while (current != null) {
            if (current is Activity) return current
            current = if (current is ContextThemeWrapper) current.baseContext else null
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
                addCategory(Intent.CATEGORY_DEFAULT)
                putExtra(Intent.EXTRA_REFERRER, Uri.parse("android-app://${context.packageName}"))
            }
            hostActivity.startActivityForResult(activityIntent, REQUEST_CODE_VIDEO_CALL)
        } else if (hostActivity != null) {
            val activityIntent = Intent(sourceIntent).apply {
                flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
            }
            hostActivity.startActivity(activityIntent)
        } else {
            context.startActivity(sourceIntent)
        }
    }

    fun launchVideoCallTarget(
        context: Context,
        target: VideoCallTarget,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        if (target.usesClipboardFallback && target.normalizedNumberForClipboard.isNotBlank()) {
            copyNumberToClipboard(context, target.normalizedNumberForClipboard)
        }
        val launched = runCatching {
            startVideoIntent(context, target.launchIntent)
            true
        }.getOrDefault(false)
        if (launched) return true

        if (target.provider == VideoCallProvider.GOOGLE_MEET || target.launchIntent.action == ACTION_MEET_CALL) {
            val launcherIntent = resolveLauncherIntent(context.packageManager, target.packageName)
            if (launcherIntent != null) {
                val numberForClipboard = target.e164Number
                    .ifBlank { target.normalizedNumberForClipboard }
                    .ifBlank { target.launchIntent.data?.schemeSpecificPart.orEmpty() }
                if (numberForClipboard.isNotBlank()) {
                    copyNumberToClipboard(context, numberForClipboard)
                }
                val fallbackLaunched = runCatching {
                    startVideoIntent(context, launcherIntent)
                    true
                }.getOrDefault(false)
                if (fallbackLaunched) return true
            }
        } else if (target.provider == VideoCallProvider.WHATSAPP_VIDEO ||
            target.provider == VideoCallProvider.WHATSAPP_BUSINESS_VIDEO
        ) {
            val norm = target.e164Number.ifBlank { target.normalizedNumberForClipboard }
            val digitsOnly = norm.filter { it.isDigit() }
            if (digitsOnly.isNotEmpty() && target.launchIntent.data?.scheme != "whatsapp") {
                val whatsappChatIntent = buildWhatsAppSchemeIntent(digitsOnly, target.packageName)
                if (isResolvable(context, whatsappChatIntent) &&
                    runCatching {
                        startVideoIntent(context, whatsappChatIntent)
                        true
                    }.getOrDefault(false)
                ) {
                    return true
                }
            }
            if (digitsOnly.isNotEmpty() && target.launchIntent.data?.host != "wa.me") {
                val waMeFallback = buildWhatsAppWaMeIntent(digitsOnly, target.packageName)
                if (isResolvable(context, waMeFallback) &&
                    runCatching {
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
                if (runCatching {
                        startVideoIntent(context, launcherIntent)
                        true
                    }.getOrDefault(false)
                ) {
                    return true
                }
            }
        }

        emitFeedback(context, VIDEO_UNAVAILABLE_MESSAGE, onFeedback)
        return false
    }

    fun launchOrChooseVideoCall(
        context: Context,
        rawNumber: String,
        contactId: Long? = null,
        defaultCountryIso: String = "US",
        onChooseTargets: (List<VideoCallTarget>) -> Unit,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        return when (val resolution = resolveVideoCall(context, rawNumber, contactId, defaultCountryIso)) {
            VideoCallResolution.EmptyNumber -> {
                emitFeedback(context, EMPTY_NUMBER_MESSAGE, onFeedback)
                false
            }
            VideoCallResolution.NoAppsInstalled -> {
                emitFeedback(context, VIDEO_UNAVAILABLE_MESSAGE, onFeedback)
                false
            }
            is VideoCallResolution.SingleTarget -> {
                launchVideoCallTarget(context, resolution.target, onFeedback)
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
    ): VideoCallTarget? {
        val pm = context.packageManager
        if (isPackageDisabled(pm, packageName)) return null

        val dataRow = lookupWhatsAppVideoDataRow(
            context = context,
            contactId = contactId,
            packageName = packageName,
            rawNumber = rawNumber,
            defaultCountryIso = defaultCountryIso,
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
        )
    }

    private fun resolveLauncherIntent(
        pm: PackageManager,
        packageName: String,
    ): Intent? {
        if (isPackageDisabled(pm, packageName)) return null

        val direct = runCatching { pm.getLaunchIntentForPackage(packageName) }.getOrNull()
        if (direct != null) {
            return Intent(direct).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        for (category in listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_INFO)) {
            val query = Intent(Intent.ACTION_MAIN).apply {
                addCategory(category)
                setPackage(packageName)
            }
            val match = runCatching { pm.queryIntentActivities(query, 0) }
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

    private fun isPackageDisabled(
        pm: PackageManager,
        packageName: String,
    ): Boolean {
        return runCatching {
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
        runCatching {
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
        return runCatching {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
