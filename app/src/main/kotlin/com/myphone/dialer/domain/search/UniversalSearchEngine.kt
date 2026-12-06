package com.myphone.dialer.domain.search

import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.ContactTagRecord
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallLogEntry
import java.util.Locale

data class UniversalSearchResults(
    val contacts: List<PhoneContact> = emptyList(),
    val callNotes: List<CallNote> = emptyList(),
    val voiceMemos: List<VoiceCallNote> = emptyList(),
    val recentCalls: List<CallLogEntry> = emptyList(),
    val payments: List<PaymentLedgerEntry> = emptyList(),
) {
    val isEmpty: Boolean
        get() = contacts.isEmpty() && callNotes.isEmpty() && voiceMemos.isEmpty() &&
            recentCalls.isEmpty() && payments.isEmpty()

    val totalCount: Int
        get() = contacts.size + callNotes.size + voiceMemos.size + recentCalls.size + payments.size
}

/**
 * Offline universal search across Contacts, Contact Tags, Call Notes, Saved Voice Memos,
 * Recent Calls, and Vendor Payment Ledger entries.
 */
object UniversalSearchEngine {
    fun search(
        query: String,
        contacts: List<PhoneContact>,
        contactTagsByPhoneKey: Map<String, Set<String>>,
        callNotes: List<CallNote>,
        voiceMemos: List<VoiceCallNote>,
        callLogs: List<CallLogEntry>,
        payments: List<PaymentLedgerEntry>,
        defaultCountryIso: String = "IN",
    ): UniversalSearchResults {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return UniversalSearchResults()
        val qLower = trimmed.lowercase(Locale.ROOT)
        val qDigits = trimmed.filter { it.isDigit() }

        fun matchesNumber(raw: String): Boolean {
            if (raw.lowercase(Locale.ROOT).contains(qLower)) return true
            if (qDigits.length >= 3) {
                val digits = raw.filter { it.isDigit() }
                if (digits.contains(qDigits)) return true
            }
            return false
        }

        val matchedContacts = contacts.filter { contact ->
            contact.displayName.lowercase(Locale.ROOT).contains(qLower) ||
                contact.email.lowercase(Locale.ROOT).contains(qLower) ||
                contact.notes.lowercase(Locale.ROOT).contains(qLower) ||
                contact.postalAddress.orEmpty().lowercase(Locale.ROOT).contains(qLower) ||
                contact.phones.any { p -> matchesNumber(p.number) } ||
                contact.phones.any { p ->
                    val pKey = PhoneNumberNormalizer.normalizeLookupKey(p.number, defaultCountryIso)
                    contactTagsByPhoneKey[pKey].orEmpty().any { it.lowercase(Locale.ROOT).contains(qLower) }
                }
        }.take(25)

        val matchedNotes = callNotes.filter { note ->
            note.noteText.lowercase(Locale.ROOT).contains(qLower) ||
                matchesNumber(note.phoneNumber) ||
                contacts.any { c ->
                    c.displayName.lowercase(Locale.ROOT).contains(qLower) &&
                        c.phones.any { p -> PhoneNumberNormalizer.numbersMatch(p.number, note.phoneNumber, defaultCountryIso) }
                }
        }.take(20)

        val matchedVoiceMemos = voiceMemos.filter { memo ->
            val resolvedName = contacts.firstOrNull { c ->
                c.phones.any { p -> PhoneNumberNormalizer.numbersMatch(p.number, memo.normalizedNumber, defaultCountryIso) }
            }?.displayName.orEmpty()
            val linkedCallNote = callLogs.firstOrNull { log ->
                memo.callLogId != null && log.id == memo.callLogId
            }?.note.orEmpty()
            "voice memo".contains(qLower) ||
                resolvedName.lowercase(Locale.ROOT).contains(qLower) ||
                matchesNumber(memo.normalizedNumber) ||
                linkedCallNote.lowercase(Locale.ROOT).contains(qLower)
        }.take(20)

        val matchedRecents = callLogs.filter { entry ->
            entry.cachedName.orEmpty().lowercase(Locale.ROOT).contains(qLower) ||
                entry.note.orEmpty().lowercase(Locale.ROOT).contains(qLower) ||
                entry.blockReasonLabel.orEmpty().lowercase(Locale.ROOT).contains(qLower) ||
                matchesNumber(entry.number)
        }.take(20)

        val matchedPayments = payments.filter { p ->
            p.displayName.lowercase(Locale.ROOT).contains(qLower) ||
                p.note.lowercase(Locale.ROOT).contains(qLower) ||
                p.upiAppLabel.lowercase(Locale.ROOT).contains(qLower) ||
                p.formattedAmount().lowercase(Locale.ROOT).contains(qLower) ||
                p.amountText.lowercase(Locale.ROOT).contains(qLower) ||
                matchesNumber(p.rawNumber.ifBlank { p.phoneKey })
        }.take(20)

        return UniversalSearchResults(
            contacts = matchedContacts,
            callNotes = matchedNotes,
            voiceMemos = matchedVoiceMemos,
            recentCalls = matchedRecents,
            payments = matchedPayments,
        )
    }
}
