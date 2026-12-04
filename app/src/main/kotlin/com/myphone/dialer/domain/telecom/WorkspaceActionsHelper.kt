package com.myphone.dialer.domain.telecom

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.widget.Toast
import java.time.LocalDate

/**
 * Intent builders and safe launchers for Google Tasks, Google Keep, Maps (`geo:`),
 * Follow-up Email (`mailto:`), and Clock Timebox Timers (`AlarmClock.ACTION_SET_TIMER`).
 */
object WorkspaceActionsHelper {

    const val GOOGLE_TASKS_PACKAGE = "com.google.android.apps.tasks"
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
            val started = runCatching {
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
                val started = runCatching {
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
        val started = runCatching {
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
        val started = runCatching {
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
        val started = runCatching {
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
        val started = runCatching {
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

    private fun launchChooserFallback(
        context: Context,
        intent: Intent,
        chooserTitle: String,
        unavailableMessage: String,
        onFeedback: ((String) -> Unit)?,
    ): Boolean {
        val started = runCatching {
            val chooser = Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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
        return runCatching {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
