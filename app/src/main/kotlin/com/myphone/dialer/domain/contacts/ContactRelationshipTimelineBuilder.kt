package com.myphone.dialer.domain.contacts

import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.CallbackReminderStatus
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.TalkingPointItem
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry

enum class TimelineEventType {
    CALL,
    NOTE,
    VOICE_MEMO,
    TALKING_POINT,
    PAYMENT,
}

enum class TimelineFilter(val label: String) {
    ALL("All"),
    CALLS("Calls"),
    NOTES("Notes"),
    PAYMENTS("Payments"),
}

data class ContactTimelineEvent(
    val id: String,
    val type: TimelineEventType,
    val timestampMillis: Long,
    val title: String,
    val subtitle: String,
    val badge: String? = null,
    val voiceMemo: VoiceCallNote? = null,
    val callDirection: CallDirectionType? = null,
    val pending: Boolean = false,
)

data class FollowUpDebtSummary(
    val unreturnedMissedCalls: Int = 0,
    val pendingTalkingPoints: Int = 0,
    val dueReminders: Int = 0,
) {
    val hasDebt: Boolean
        get() = unreturnedMissedCalls > 0 || pendingTalkingPoints > 0 || dueReminders > 0

    fun summaryText(): String {
        val parts = mutableListOf<String>()
        if (pendingTalkingPoints > 0) {
            parts += if (pendingTalkingPoints == 1) "1 pending talking point" else "$pendingTalkingPoints pending talking points"
        }
        if (unreturnedMissedCalls > 0) {
            parts += if (unreturnedMissedCalls == 1) "1 unreturned missed call" else "$unreturnedMissedCalls unreturned missed calls"
        }
        if (dueReminders > 0) {
            parts += if (dueReminders == 1) "1 due callback" else "$dueReminders due callbacks"
        }
        return parts.joinToString(" • ")
    }
}

data class ContactRelationshipTimeline(
    val events: List<ContactTimelineEvent> = emptyList(),
    val debt: FollowUpDebtSummary = FollowUpDebtSummary(),
) {
    fun filtered(filter: TimelineFilter): List<ContactTimelineEvent> = when (filter) {
        TimelineFilter.ALL -> events
        TimelineFilter.CALLS -> events.filter { it.type == TimelineEventType.CALL }
        TimelineFilter.NOTES -> events.filter {
            it.type == TimelineEventType.NOTE ||
                it.type == TimelineEventType.VOICE_MEMO ||
                it.type == TimelineEventType.TALKING_POINT
        }
        TimelineFilter.PAYMENTS -> events.filter { it.type == TimelineEventType.PAYMENT }
    }
}

/**
 * Pure offline builder that merges a contact's Calls, Pinned Notes, Voice Memos, Talking Points,
 * and UPI Ledger Payments into a single reverse-chronological relationship timeline plus
 * Follow-Up Debt summary.
 */
object ContactRelationshipTimelineBuilder {

    fun build(
        contact: PhoneContact,
        callLogs: List<CallLogEntry>,
        callNotes: List<CallNote>,
        voiceMemos: List<VoiceCallNote>,
        talkingPoints: List<TalkingPointItem>,
        payments: List<PaymentLedgerEntry>,
        reminders: List<CallbackReminder>,
        nowMillis: Long = System.currentTimeMillis(),
        defaultCountryIso: String = "IN",
    ): ContactRelationshipTimeline {
        val contactNumbers = contact.phones.map { it.number }.filter { it.isNotBlank() }
        if (contactNumbers.isEmpty()) return ContactRelationshipTimeline()

        fun matchesContact(rawNumber: String): Boolean =
            rawNumber.isNotBlank() && contactNumbers.any { contactNum ->
                PhoneNumberNormalizer.numbersMatch(contactNum, rawNumber, defaultCountryIso)
            }

        val matchingCalls = callLogs.filter { matchesContact(it.number) }
        val matchingNotes = callNotes.filter { matchesContact(it.phoneNumber) }
        val matchingMemos = voiceMemos.filter { matchesContact(it.normalizedNumber) }
        val matchingPoints = talkingPoints.filter { matchesContact(it.phoneKey) }
        val matchingPayments = payments.filter { p ->
            matchesContact(p.rawNumber.ifBlank { p.phoneKey }) || matchesContact(p.phoneKey)
        }
        val matchingReminders = reminders.filter { matchesContact(it.phoneNumber) }

        val events = mutableListOf<ContactTimelineEvent>()

        matchingCalls.forEach { entry ->
            val dirLabel = when (entry.type) {
                CallDirectionType.INCOMING -> "Incoming call"
                CallDirectionType.OUTGOING -> "Outgoing call"
                CallDirectionType.MISSED -> "Missed call"
                CallDirectionType.REJECTED -> "Declined call"
                CallDirectionType.BLOCKED -> "Blocked call"
                CallDirectionType.VOICEMAIL -> "Voicemail"
            }
            val durationPart = if (entry.durationSeconds > 0L) {
                val mins = entry.durationSeconds / 60L
                val secs = entry.durationSeconds % 60L
                if (mins > 0L) "${mins}m ${secs}s" else "${secs}s"
            } else {
                ""
            }
            val subtitleParts = listOfNotNull(
                durationPart.takeIf { it.isNotBlank() },
                entry.simLabel?.takeIf { it.isNotBlank() },
                entry.note?.takeIf { it.isNotBlank() },
            )
            events += ContactTimelineEvent(
                id = "call_${entry.id}_${entry.timestampMillis}",
                type = TimelineEventType.CALL,
                timestampMillis = entry.timestampMillis,
                title = dirLabel,
                subtitle = subtitleParts.joinToString(" • ").ifBlank { entry.number },
                badge = entry.simLabel?.takeIf { it.isNotBlank() },
                callDirection = entry.type,
            )
        }

        matchingNotes.forEach { note ->
            events += ContactTimelineEvent(
                id = "note_${note.id}",
                type = TimelineEventType.NOTE,
                timestampMillis = note.updatedAtMillis,
                title = "Pinned note",
                subtitle = note.noteText,
            )
        }

        matchingMemos.forEach { memo ->
            events += ContactTimelineEvent(
                id = "memo_${memo.id}",
                type = TimelineEventType.VOICE_MEMO,
                timestampMillis = memo.createdAtMillis,
                title = "Voice memo (${memo.durationSeconds}s)",
                subtitle = "Tap to play audio note",
                voiceMemo = memo,
            )
        }

        matchingPoints.forEach { tp ->
            events += ContactTimelineEvent(
                id = "tp_${tp.id}",
                type = TimelineEventType.TALKING_POINT,
                timestampMillis = tp.createdAtMillis,
                title = if (tp.checked) "Discussed talking point" else "Pending talking point",
                subtitle = tp.text,
                badge = if (tp.checked) "Done" else "Pending",
                pending = !tp.checked,
            )
        }

        matchingPayments.forEach { pay ->
            events += ContactTimelineEvent(
                id = "pay_${pay.id}",
                type = TimelineEventType.PAYMENT,
                timestampMillis = pay.paidAtMillis,
                title = "Paid ${pay.formattedAmount()}",
                subtitle = listOf(pay.upiAppLabel, pay.note).filter { it.isNotBlank() }.joinToString(" • "),
                badge = "UPI",
            )
        }

        // Compute Follow-Up Debt for this contact
        val latestSuccessfulContactMillis = matchingCalls
            .filter {
                it.type == CallDirectionType.OUTGOING ||
                    (it.type == CallDirectionType.INCOMING && it.durationSeconds > 0L)
            }
            .maxOfOrNull { it.timestampMillis } ?: Long.MIN_VALUE

        val unreturnedMissedCount = matchingCalls.count { call ->
            call.type == CallDirectionType.MISSED &&
                call.blockReasonLabel.isNullOrBlank() &&
                !call.isSpamEntry &&
                call.timestampMillis > latestSuccessfulContactMillis
        }
        val pendingPointsCount = matchingPoints.count { !it.checked }
        val dueRemindersCount = matchingReminders.count {
            it.status == CallbackReminderStatus.PENDING && it.remindAtMillis <= nowMillis
        }

        return ContactRelationshipTimeline(
            events = events.sortedByDescending { it.timestampMillis },
            debt = FollowUpDebtSummary(
                unreturnedMissedCalls = unreturnedMissedCount,
                pendingTalkingPoints = pendingPointsCount,
                dueReminders = dueRemindersCount,
            ),
        )
    }
}
