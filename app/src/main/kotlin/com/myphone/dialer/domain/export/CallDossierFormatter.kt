package com.myphone.dialer.domain.export

import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure formatter compiling a Contact's details, chronological call history, and
 * timestamped call notes into Markdown or HTML brief formats for Google Docs / SAF export.
 */
object CallDossierFormatter {

    private val DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

    fun suggestedMarkdownFileName(contact: PhoneContact): String {
        val slug = contact.displayName
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "contact" }
        return "dossier-$slug.md"
    }

    fun formatMarkdown(
        contact: PhoneContact,
        callLogs: List<CallLogEntry>,
        notes: List<CallNote>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val sortedLogs = callLogs.sortedBy { it.timestampMillis }
        val sortedNotes = notes.sortedBy { it.callTimestampMillis }
        return buildString {
            appendLine("# Contact Call Dossier: ${contact.displayName}")
            appendLine()
            appendLine("## Contact Details")
            contact.phones.forEach { phone ->
                appendLine("- **${phone.label}:** ${phone.number}")
            }
            if (contact.email.isNotBlank()) {
                appendLine("- **Email:** ${contact.email.trim()}")
            }
            if (!contact.postalAddress.isNullOrBlank()) {
                appendLine("- **Address:** ${contact.postalAddress.trim()}")
            }
            if (contact.notes.isNotBlank()) {
                appendLine("- **Contact Notes:** ${contact.notes.trim()}")
            }
            appendLine()

            appendLine("## Call History (${sortedLogs.size})")
            if (sortedLogs.isEmpty()) {
                appendLine("- No recorded calls.")
            } else {
                sortedLogs.forEach { entry ->
                    val ts = formatTimestamp(entry.timestampMillis, zoneId)
                    val dir = formatDirection(entry.type)
                    val dur = formatDuration(entry.durationSeconds)
                    val sim = entry.simLabel?.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                    val noteSuffix = entry.note?.takeIf { it.isNotBlank() }?.let { " — Note: $it" }.orEmpty()
                    appendLine("- **$ts** • $dir • $dur$sim$noteSuffix")
                }
            }
            appendLine()

            appendLine("## Timestamped Call Notes (${sortedNotes.size})")
            if (sortedNotes.isEmpty()) {
                appendLine("- No timestamped call notes.")
            } else {
                sortedNotes.forEach { note ->
                    val ts = formatTimestamp(note.callTimestampMillis, zoneId)
                    appendLine("- **$ts** (${note.phoneNumber}): ${note.noteText.trim()}")
                }
            }
        }
    }

    fun formatHtml(
        contact: PhoneContact,
        callLogs: List<CallLogEntry>,
        notes: List<CallNote>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val sortedLogs = callLogs.sortedBy { it.timestampMillis }
        val sortedNotes = notes.sortedBy { it.callTimestampMillis }
        return buildString {
            appendLine("<!DOCTYPE html>")
            appendLine("<html><head><meta charset=\"UTF-8\"><title>Contact Call Dossier: ${escapeHtml(contact.displayName)}</title></head><body>")
            appendLine("<h1>Contact Call Dossier: ${escapeHtml(contact.displayName)}</h1>")
            appendLine("<h2>Contact Details</h2><ul>")
            contact.phones.forEach { phone ->
                appendLine("<li><strong>${escapeHtml(phone.label)}:</strong> ${escapeHtml(phone.number)}</li>")
            }
            if (contact.email.isNotBlank()) {
                appendLine("<li><strong>Email:</strong> ${escapeHtml(contact.email.trim())}</li>")
            }
            if (!contact.postalAddress.isNullOrBlank()) {
                appendLine("<li><strong>Address:</strong> ${escapeHtml(contact.postalAddress.trim())}</li>")
            }
            if (contact.notes.isNotBlank()) {
                appendLine("<li><strong>Contact Notes:</strong> ${escapeHtml(contact.notes.trim())}</li>")
            }
            appendLine("</ul>")

            appendLine("<h2>Call History (${sortedLogs.size})</h2><ul>")
            if (sortedLogs.isEmpty()) {
                appendLine("<li>No recorded calls.</li>")
            } else {
                sortedLogs.forEach { entry ->
                    val ts = formatTimestamp(entry.timestampMillis, zoneId)
                    val dir = formatDirection(entry.type)
                    val dur = formatDuration(entry.durationSeconds)
                    val sim = entry.simLabel?.takeIf { it.isNotBlank() }?.let { " • ${escapeHtml(it)}" }.orEmpty()
                    val noteSuffix = entry.note?.takeIf { it.isNotBlank() }?.let { " — Note: ${escapeHtml(it)}" }.orEmpty()
                    appendLine("<li><strong>$ts</strong> • $dir • $dur$sim$noteSuffix</li>")
                }
            }
            appendLine("</ul>")

            appendLine("<h2>Timestamped Call Notes (${sortedNotes.size})</h2><ul>")
            if (sortedNotes.isEmpty()) {
                appendLine("<li>No timestamped call notes.</li>")
            } else {
                sortedNotes.forEach { note ->
                    val ts = formatTimestamp(note.callTimestampMillis, zoneId)
                    appendLine("<li><strong>$ts</strong> (${escapeHtml(note.phoneNumber)}): ${escapeHtml(note.noteText.trim())}</li>")
                }
            }
            appendLine("</ul></body></html>")
        }
    }

    private fun formatTimestamp(millis: Long, zoneId: ZoneId): String =
        Instant.ofEpochMilli(millis).atZone(zoneId).format(DATE_TIME_FORMATTER)

    private fun formatDirection(type: CallDirectionType): String = when (type) {
        CallDirectionType.INCOMING -> "Incoming"
        CallDirectionType.OUTGOING -> "Outgoing"
        CallDirectionType.MISSED -> "Missed"
        CallDirectionType.REJECTED -> "Rejected"
        CallDirectionType.BLOCKED -> "Blocked"
        CallDirectionType.VOICEMAIL -> "Voicemail"
    }

    private fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return "0s"
        val mins = seconds / 60L
        val secs = seconds % 60L
        return if (mins > 0L) "${mins}m ${secs}s" else "${secs}s"
    }

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
