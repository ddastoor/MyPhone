package com.myphone.dialer.domain.telecom

import android.content.ClipData
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.core.content.FileProvider
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.export.DocumentShareHelper
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

/**
 * Intent builders and safe launchers for Google Tasks, Google Keep, Maps (`geo:`),
 * Follow-up Email (`mailto:`), and Clock Timebox Timers (`AlarmClock.ACTION_SET_TIMER`).
 */
object WorkspaceActionsHelper {

    const val GOOGLE_TASKS_PACKAGE = "com.google.android.apps.tasks"
    const val GOOGLE_CALENDAR_PACKAGE = "com.google.android.calendar"
    const val GMAIL_PACKAGE = "com.google.android.gm"
    const val GOOGLE_CONTACTS_PACKAGE = "com.google.android.contacts"
    const val CHROME_PACKAGE = "com.android.chrome"
    val GOOGLE_KEEP_PACKAGES = listOf("com.google.android.apps.keep", "com.google.android.keep")

    fun buildGoogleTasksIntent(
        title: String,
        notes: String = "",
        packageName: String? = GOOGLE_TASKS_PACKAGE,
    ): Intent {
        val cleanTitle = title.trim()
        val cleanNotes = notes.trim()
        val body = if (cleanNotes.isNotEmpty()) "$cleanTitle\n\n$cleanNotes" else cleanTitle
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, cleanTitle)
            putExtra(Intent.EXTRA_TEXT, body)
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchGoogleTasks(
        context: Context,
        title: String,
        notes: String = "",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val targeted = buildGoogleTasksIntent(title, notes, GOOGLE_TASKS_PACKAGE)
        if (isResolvable(context, targeted)) {
            val started = runCatchingLogged {
                context.startActivity(targeted)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        val generic = buildGoogleTasksIntent(title, notes, packageName = null)
        return launchChooserFallback(
            context = context,
            intent = generic,
            chooserTitle = "Add to Tasks",
            unavailableMessage = "No Tasks or note app available",
            onFeedback = onFeedback,
        )
    }

    fun buildGoogleKeepIntent(
        subject: String,
        body: String,
        packageName: String? = GOOGLE_KEEP_PACKAGES.first(),
    ): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject.trim())
            putExtra(Intent.EXTRA_TEXT, body.trim())
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchGoogleKeep(
        context: Context,
        subject: String,
        body: String,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        for (pkg in GOOGLE_KEEP_PACKAGES) {
            val targeted = buildGoogleKeepIntent(subject, body, packageName = pkg)
            if (isResolvable(context, targeted)) {
                val started = runCatchingLogged {
                    context.startActivity(targeted)
                    true
                }.getOrDefault(false)
                if (started) return true
            }
        }
        val generic = buildGoogleKeepIntent(subject, body, packageName = null)
        return launchChooserFallback(
            context = context,
            intent = generic,
            chooserTitle = "Save to Keep",
            unavailableMessage = "Google Keep is not installed on this device",
            onFeedback = onFeedback,
        )
    }

    fun buildMapsUri(address: String): Uri =
        Uri.parse("geo:0,0?q=${Uri.encode(address.trim())}")

    fun buildMapsIntent(address: String): Intent =
        Intent(Intent.ACTION_VIEW, buildMapsUri(address)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun launchMapsNavigation(
        context: Context,
        address: String,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val clean = address.trim()
        if (clean.isEmpty()) return false
        val intent = buildMapsIntent(clean)
        val started = runCatchingLogged {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (started) return true

        val msg = "No Maps app available to navigate"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    fun buildFollowUpEmailIntent(
        email: String,
        callerLabel: String,
        latestNote: String = "",
        date: LocalDate = LocalDate.now(),
    ): Intent? {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) return null
        val subject = "Follow-up from our call ($date)"
        val cleanCaller = callerLabel.trim().ifEmpty { "there" }
        val cleanNote = latestNote.trim()
        val body = buildString {
            append("Hi ")
            append(cleanCaller)
            append(",\n\n")
            if (cleanNote.isNotEmpty()) {
                append("Notes from our call:\n")
                append(cleanNote)
                append("\n")
            }
        }
        val mailtoUri = Uri.parse(
            "mailto:${Uri.encode(cleanEmail)}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"
        )
        return Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(cleanEmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchFollowUpEmail(
        context: Context,
        email: String,
        callerLabel: String,
        latestNote: String = "",
        date: LocalDate = LocalDate.now(),
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val intent = buildFollowUpEmailIntent(email, callerLabel, latestNote, date)
        if (intent == null) {
            val msg = "No email address saved for this contact"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }
        val started = runCatchingLogged {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (started) return true

        val msg = "No email app available on this device"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    fun buildSetTimerIntent(
        minutes: Int,
        callerLabel: String,
    ): Intent {
        val cleanLabel = callerLabel.trim()
        val message = if (cleanLabel.isNotEmpty()) "Call timebox: $cleanLabel" else "Call timebox"
        return Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, minutes.coerceAtLeast(1) * 60)
            putExtra(AlarmClock.EXTRA_MESSAGE, message)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchCallTimer(
        context: Context,
        minutes: Int,
        callerLabel: String,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val intent = buildSetTimerIntent(minutes, callerLabel)
        val started = runCatchingLogged {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (started) {
            val msg = "Started ${minutes}m call timer"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return true
        }
        val msg = "No Clock app available to set timer"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    fun buildClockAlarmIntent(
        hour: Int,
        minute: Int,
        message: String,
        vibrate: Boolean = true,
        skipUi: Boolean = false,
    ): Intent {
        return Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, message.trim())
            putExtra(AlarmClock.EXTRA_VIBRATE, vibrate)
            putExtra(AlarmClock.EXTRA_SKIP_UI, skipUi)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchClockAlarm(
        context: Context,
        hour: Int,
        minute: Int,
        message: String,
        vibrate: Boolean = true,
        skipUi: Boolean = false,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val intent = buildClockAlarmIntent(
            hour = hour,
            minute = minute,
            message = message,
            vibrate = vibrate,
            skipUi = skipUi,
        )
        val started = runCatchingLogged {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (started) {
            val formatted = String.format(java.util.Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            val msg = "Alarm prepared for $formatted"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return true
        }
        val msg = "No Clock app available to set alarm"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    /**
     * Computes a sensible default follow-up calendar slot: +1 hour rounded up to the
     * next 15-minute boundary during daytime (before 17:00), or tomorrow at 10:00 AM.
     */
    fun defaultFollowUpSlotMillis(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val slot = if (nowZoned.hour >= 17) {
            nowZoned.toLocalDate().plusDays(1).atTime(10, 0).atZone(zoneId)
        } else {
            val plusOne = nowZoned.plusHours(1).withSecond(0).withNano(0)
            val mod = plusOne.minute % 15
            if (mod == 0) plusOne else plusOne.plusMinutes((15 - mod).toLong())
        }
        return slot.toInstant().toEpochMilli()
    }

    fun buildScheduleFollowUpCalendarIntent(
        callerLabel: String,
        phoneNumber: String,
        email: String = "",
        latestNote: String = "",
        startMillis: Long = defaultFollowUpSlotMillis(),
        durationMinutes: Int = 30,
        packageName: String? = GOOGLE_CALENDAR_PACKAGE,
    ): Intent {
        val who = callerLabel.trim().ifEmpty { phoneNumber.trim().ifEmpty { "Caller" } }
        val cleanPhone = phoneNumber.trim()
        val cleanNote = latestNote.trim()
        val cleanEmail = email.trim()
        val description = buildString {
            if (cleanPhone.isNotEmpty()) {
                append("Phone: ").append(cleanPhone)
            }
            if (cleanNote.isNotEmpty()) {
                if (isNotEmpty()) append("\n\n")
                append("Call notes:\n").append(cleanNote)
            }
        }
        return Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "Follow up with $who")
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(
                CalendarContract.EXTRA_EVENT_END_TIME,
                startMillis + durationMinutes.coerceAtLeast(15) * 60_000L,
            )
            if (description.isNotEmpty()) {
                putExtra(CalendarContract.Events.DESCRIPTION, description)
            }
            if (cleanEmail.isNotEmpty()) {
                putExtra(Intent.EXTRA_EMAIL, cleanEmail)
            }
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildLogCallCalendarIntent(
        callerLabel: String,
        phoneNumber: String,
        directionLabel: String,
        callStartMillis: Long,
        durationSeconds: Long,
        simLabel: String? = null,
        latestNote: String = "",
        packageName: String? = GOOGLE_CALENDAR_PACKAGE,
    ): Intent {
        val who = callerLabel.trim().ifEmpty { phoneNumber.trim().ifEmpty { "Caller" } }
        val cleanPhone = phoneNumber.trim()
        val cleanNote = latestNote.trim()
        val cleanSim = simLabel?.trim().orEmpty()
        val endMillis = callStartMillis + durationSeconds.coerceAtLeast(60L) * 1000L
        val description = buildString {
            append("Direction: ").append(directionLabel.trim().ifEmpty { "Call" })
            if (cleanPhone.isNotEmpty()) {
                append("\nPhone: ").append(cleanPhone)
            }
            append("\nDuration: ").append(formatDurationReadable(durationSeconds))
            if (cleanSim.isNotEmpty()) {
                append("\nSIM: ").append(cleanSim)
            }
            if (cleanNote.isNotEmpty()) {
                append("\n\nNotes:\n").append(cleanNote)
            }
        }
        return Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "Call: $who")
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, callStartMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchCalendarInsert(
        context: Context,
        intent: Intent,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val targeted = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!targeted.`package`.isNullOrBlank() && isResolvable(context, targeted)) {
            val started = runCatchingLogged {
                context.startActivity(targeted)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        val generic = Intent(intent).apply {
            setPackage(null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val started = runCatchingLogged {
            context.startActivity(generic)
            true
        }.getOrDefault(false)
        if (started) return true

        val msg = "No Calendar app available on this device"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    data class VoiceDictationLanguageOption(
        val tag: String,
        val displayName: String,
        val shortCode: String,
    )

    val VOICE_DICTATION_LANGUAGE_PRESETS: List<VoiceDictationLanguageOption> = listOf(
        VoiceDictationLanguageOption("en-IN", "English (India)", "EN-IN"),
        VoiceDictationLanguageOption("en-US", "English (US)", "EN-US"),
        VoiceDictationLanguageOption("en-GB", "English (UK)", "EN-GB"),
        VoiceDictationLanguageOption("hi-IN", "Hindi (India)", "HI-IN"),
        VoiceDictationLanguageOption("mr-IN", "Marathi", "MR-IN"),
        VoiceDictationLanguageOption("gu-IN", "Gujarati", "GU-IN"),
        VoiceDictationLanguageOption("ta-IN", "Tamil", "TA-IN"),
        VoiceDictationLanguageOption("te-IN", "Telugu", "TE-IN"),
        VoiceDictationLanguageOption("kn-IN", "Kannada", "KN-IN"),
        VoiceDictationLanguageOption("bn-IN", "Bengali", "BN-IN"),
        VoiceDictationLanguageOption("", "System default", "Auto"),
    )

    fun resolveVoiceDictationLanguageLabel(tag: String): String {
        val clean = tag.trim()
        val preset = VOICE_DICTATION_LANGUAGE_PRESETS.firstOrNull { it.tag.equals(clean, ignoreCase = true) }
        if (preset != null) {
            return if (preset.tag.isEmpty()) preset.displayName else "${preset.displayName} · ${preset.tag}"
        }
        return "Custom · $clean"
    }

    fun resolveVoiceDictationShortCode(tag: String): String {
        val clean = tag.trim()
        if (clean.isEmpty()) return "Auto"
        return VOICE_DICTATION_LANGUAGE_PRESETS
            .firstOrNull { it.tag.equals(clean, ignoreCase = true) }
            ?.shortCode
            ?: clean.uppercase(Locale.US).take(8)
    }

    fun isValidBcp47Tag(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.isEmpty()) return true
        return Regex("^[a-zA-Z]{2,3}(?:-[a-zA-Z0-9]{2,8}){0,2}$").matches(clean)
    }

    fun buildDictateNoteIntent(
        prompt: String = "Speak your call note",
        languageTag: String = "en-IN",
    ): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // No EXTRA_PREFER_OFFLINE: it means "offline engine only" and makes dictation fail outright
            // on phones without the language's offline pack. The recognizer uses one when installed.
            val cleanLang = languageTag.trim()
            if (cleanLang.isNotEmpty()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, cleanLang)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, cleanLang)
            }
        }

    fun extractDictatedText(resultIntent: Intent?): String? {
        val results = resultIntent?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        return results?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun appendDictatedNote(existingNote: String?, dictatedText: String): String {
        val cleanDictated = dictatedText.trim()
        val cleanExisting = existingNote?.trim().orEmpty()
        return when {
            cleanDictated.isEmpty() -> cleanExisting
            cleanExisting.isEmpty() -> cleanDictated
            else -> "$cleanExisting\n$cleanDictated"
        }
    }

    fun buildGoogleNumberSearchUri(
        rawNumber: String,
        defaultCountryIso: String = "US",
    ): Uri? {
        val normalized = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
            .ifEmpty { PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber) }
            .ifEmpty { rawNumber.trim() }
        if (normalized.isEmpty()) return null
        return Uri.Builder()
            .scheme("https")
            .authority("www.google.com")
            .path("search")
            .appendQueryParameter("q", "\"$normalized\"")
            .build()
    }

    fun buildGoogleNumberSearchIntent(
        rawNumber: String,
        defaultCountryIso: String = "US",
        packageName: String? = null,
    ): Intent? {
        val uri = buildGoogleNumberSearchUri(rawNumber, defaultCountryIso) ?: return null
        return Intent(Intent.ACTION_VIEW, uri).apply {
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchSearchNumberOnGoogle(
        context: Context,
        rawNumber: String,
        defaultCountryIso: String = "US",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val chromeIntent = buildGoogleNumberSearchIntent(rawNumber, defaultCountryIso, CHROME_PACKAGE)
            ?: return false
        if (isResolvable(context, chromeIntent)) {
            val started = runCatchingLogged {
                context.startActivity(chromeIntent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        val genericIntent = buildGoogleNumberSearchIntent(rawNumber, defaultCountryIso, packageName = null)
            ?: return false
        val started = runCatchingLogged {
            context.startActivity(genericIntent)
            true
        }.getOrDefault(false)
        if (started) return true

        val msg = "No browser available to search number"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    fun buildCallRecapBody(
        callerLabel: String,
        phoneNumber: String = "",
        callTimestampMillis: Long? = null,
        durationSeconds: Long? = null,
        simLabel: String? = null,
        latestNote: String = "",
        hasVoiceMemoAttachment: Boolean = false,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val cleanCaller = callerLabel.trim().ifEmpty { "there" }
        val cleanPhone = phoneNumber.trim()
        val cleanSim = simLabel?.trim().orEmpty()
        val cleanNote = latestNote.trim()
        val timeFmt = DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a", Locale.getDefault())
        return buildString {
            append("Hi ").append(cleanCaller).append(",\n\n")
            append("Call recap:\n")
            if (cleanPhone.isNotEmpty()) {
                append("- Number: ").append(cleanPhone).append('\n')
            }
            if (callTimestampMillis != null && callTimestampMillis > 0L) {
                val formatted = Instant.ofEpochMilli(callTimestampMillis).atZone(zoneId).format(timeFmt)
                append("- Time: ").append(formatted).append('\n')
            }
            if (durationSeconds != null && durationSeconds >= 0L) {
                append("- Duration: ").append(formatDurationReadable(durationSeconds)).append('\n')
            }
            if (cleanSim.isNotEmpty()) {
                append("- SIM: ").append(cleanSim).append('\n')
            }
            if (cleanNote.isNotEmpty()) {
                append("\nNotes:\n").append(cleanNote).append('\n')
            }
            if (hasVoiceMemoAttachment) {
                append("\nAttached: Voice memo (.m4a)\n")
            }
        }
    }

    fun launchCallRecapEmail(
        context: Context,
        email: String,
        callerLabel: String,
        phoneNumber: String = "",
        latestNote: String = "",
        voiceNote: VoiceCallNote? = null,
        callTimestampMillis: Long? = null,
        durationSeconds: Long? = null,
        simLabel: String? = null,
        date: LocalDate = LocalDate.now(),
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val cleanEmail = email.trim()
        val memoFile = voiceNote?.filePath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
        val subject = "Call recap: ${callerLabel.trim().ifEmpty { phoneNumber.trim().ifEmpty { "Call" } }} ($date)"
        val body = buildCallRecapBody(
            callerLabel = callerLabel,
            phoneNumber = phoneNumber,
            callTimestampMillis = callTimestampMillis,
            durationSeconds = durationSeconds,
            simLabel = simLabel,
            latestNote = latestNote,
            hasVoiceMemoAttachment = memoFile != null,
        )

        if (memoFile != null) {
            val streamUri = DocumentShareHelper.getVoiceNoteUri(context, memoFile)
            if (streamUri != null) {
                val buildSendIntent = { pkg: String? ->
                    Intent(Intent.ACTION_SEND).apply {
                        type = "audio/mp4"
                        if (cleanEmail.isNotEmpty()) {
                            putExtra(Intent.EXTRA_EMAIL, arrayOf(cleanEmail))
                        }
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, body)
                        putExtra(Intent.EXTRA_STREAM, streamUri)
                        clipData = ClipData.newRawUri(subject, streamUri)
                        if (!pkg.isNullOrBlank()) {
                            setPackage(pkg)
                        }
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                val gmailIntent = buildSendIntent(GMAIL_PACKAGE)
                if (isResolvable(context, gmailIntent)) {
                    val started = runCatchingLogged {
                        context.startActivity(gmailIntent)
                        true
                    }.getOrDefault(false)
                    if (started) return true
                }
                val genericSend = buildSendIntent(null)
                return launchChooserFallback(
                    context = context,
                    intent = genericSend,
                    chooserTitle = "Send call recap & voice memo",
                    unavailableMessage = "No email app available on this device",
                    onFeedback = onFeedback,
                )
            }
        }

        if (cleanEmail.isNotEmpty()) {
            val mailtoUri = Uri.parse(
                "mailto:${Uri.encode(cleanEmail)}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"
            )
            val intent = Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(cleanEmail))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatchingLogged {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }

        val textSend = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            if (cleanEmail.isNotEmpty()) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(cleanEmail))
            }
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val gmailText = Intent(textSend).setPackage(GMAIL_PACKAGE)
        if (isResolvable(context, gmailText)) {
            val started = runCatchingLogged {
                context.startActivity(gmailText)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return launchChooserFallback(
            context = context,
            intent = textSend,
            chooserTitle = "Send call recap email",
            unavailableMessage = "No email app available on this device",
            onFeedback = onFeedback,
        )
    }

    fun buildOpenInGoogleContactsIntent(
        contactId: Long,
        packageName: String? = GOOGLE_CONTACTS_PACKAGE,
    ): Intent? {
        if (contactId <= 0L) return null
        val contactUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
        return Intent(Intent.ACTION_VIEW, contactUri).apply {
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchOpenInGoogleContacts(
        context: Context,
        contactId: Long,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val targeted = buildOpenInGoogleContactsIntent(contactId, GOOGLE_CONTACTS_PACKAGE) ?: return false
        if (isResolvable(context, targeted)) {
            val started = runCatchingLogged {
                context.startActivity(targeted)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        val generic = buildOpenInGoogleContactsIntent(contactId, packageName = null) ?: return false
        val started = runCatchingLogged {
            context.startActivity(generic)
            true
        }.getOrDefault(false)
        if (started) return true

        val msg = "No Contacts app available on this device"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    fun buildMapsPinShareText(
        displayName: String,
        postalAddress: String,
    ): String {
        val cleanAddr = postalAddress.trim()
        if (cleanAddr.isEmpty()) return ""
        val cleanName = displayName.trim()
        val mapsUrl = "https://maps.google.com/?q=${Uri.encode(cleanAddr)}"
        return if (cleanName.isNotEmpty()) {
            "$cleanName — $cleanAddr\n$mapsUrl"
        } else {
            "$cleanAddr\n$mapsUrl"
        }
    }

    private fun formatDurationReadable(durationSeconds: Long): String {
        val secs = durationSeconds.coerceAtLeast(0L)
        val mins = secs / 60L
        val rem = secs % 60L
        return if (mins > 0L) "${mins}m ${rem}s" else "${rem}s"
    }

    private fun launchChooserFallback(
        context: Context,
        intent: Intent,
        chooserTitle: String,
        unavailableMessage: String,
        onFeedback: ((String) -> Unit)?,
    ): Boolean {
        val started = runCatchingLogged {
            val chooser = Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if ((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (!started) {
            onFeedback?.invoke(unavailableMessage)
                ?: Toast.makeText(context, unavailableMessage, Toast.LENGTH_SHORT).show()
        }
        return started
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return runCatchingLogged {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
