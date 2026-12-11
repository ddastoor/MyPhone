package com.myphone.dialer.domain.contacts

import android.telephony.PhoneNumberUtils
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

data class DuplicateContactGroup(
    val matchKey: String,
    val reason: String,
    val primaryContact: PhoneContact,
    val duplicateContacts: List<PhoneContact>,
) {
    val allContacts: List<PhoneContact>
        get() = listOf(primaryContact) + duplicateContacts
}

data class UnformattedNumberItem(
    val contact: PhoneContact,
    val originalNumber: String,
    val e164Number: String,
)

data class ContactHygieneReport(
    val duplicateGroups: List<DuplicateContactGroup> = emptyList(),
    val unformattedNumbers: List<UnformattedNumberItem> = emptyList(),
) {
    val totalIssues: Int
        get() = duplicateGroups.size + unformattedNumbers.size
}

/**
 * Pure offline analyzer detecting duplicate contacts and unformatted numbers normalizable to E.164.
 */
object ContactHygieneAnalyzer {

    fun toE164IfPossible(
        rawNumber: String,
        defaultCountryIso: String = "US",
    ): String? {
        val trimmed = rawNumber.trim()
        if (trimmed.isEmpty()) return null
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(trimmed)
        if (sanitized.isEmpty() || '*' in sanitized || '#' in sanitized) return null

        if (sanitized.startsWith("+")) {
            val digits = sanitized.drop(1)
            return if (digits.length in 7..15 && digits.all { it in '0'..'9' }) {
                "+$digits"
            } else {
                null
            }
        }

        val digitsOnly = sanitized.filter { it in '0'..'9' }
        if (digitsOnly.length < 7 || digitsOnly.length > 15) return null
        // These numbers are written back into the user's contacts, so only accept a result that the
        // platform's libphonenumber validates for that country (keeps Italian leading zeros, handles
        // trunk prefixes such as Russia's 8 and international 011/00 dialing, rejects guesses).
        val normalized = runCatchingLogged {
            PhoneNumberUtils.formatNumberToE164(trimmed, defaultCountryIso.trim().uppercase(Locale.ROOT))
        }.getOrNull() ?: return null
        return if (normalized.startsWith("+") && normalized.drop(1).length in 7..15) {
            normalized
        } else {
            null
        }
    }

    fun analyze(
        contacts: List<PhoneContact>,
        defaultCountryIso: String = "US",
    ): ContactHygieneReport {
        if (contacts.isEmpty()) return ContactHygieneReport()

        val parent = IntArray(contacts.size) { it }
        fun find(x: Int): Int {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]]
                cur = parent[cur]
            }
            return cur
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) {
                parent[rb] = ra
            }
        }

        val reasonByPair = mutableMapOf<Int, String>()
        val byPhoneKey = LinkedHashMap<String, MutableList<Int>>()
        val byNameKey = LinkedHashMap<String, MutableList<Int>>()

        contacts.forEachIndexed { idx, contact ->
            val nameKey = contact.displayName.trim().lowercase(Locale.ROOT)
            if (nameKey.isNotEmpty()) {
                byNameKey.getOrPut(nameKey) { mutableListOf() }.add(idx)
            }
            contact.phones.forEach { phone ->
                val key = PhoneNumberNormalizer.normalizeLookupKey(phone.number, defaultCountryIso)
                if (key.isNotEmpty()) {
                    byPhoneKey.getOrPut(key) { mutableListOf() }.add(idx)
                }
            }
        }

        byPhoneKey.forEach { (_, indices) ->
            if (indices.size > 1) {
                val first = indices.first()
                for (i in 1 until indices.size) {
                    union(first, indices[i])
                    reasonByPair[find(first)] = "Same phone number"
                }
            }
        }
        byNameKey.forEach { (_, indices) ->
            if (indices.size > 1) {
                val first = indices.first()
                for (i in 1 until indices.size) {
                    val rootBefore = find(first)
                    val existingReason = reasonByPair[rootBefore]
                    union(first, indices[i])
                    val rootAfter = find(first)
                    reasonByPair[rootAfter] = existingReason ?: "Same contact name"
                }
            }
        }

        val clusters = LinkedHashMap<Int, MutableList<PhoneContact>>()
        contacts.forEachIndexed { idx, contact ->
            clusters.getOrPut(find(idx)) { mutableListOf() }.add(contact)
        }

        val duplicateGroups = clusters.entries
            .filter { it.value.size > 1 }
            .map { (root, members) ->
                val sortedMembers = members.sortedWith(
                    compareByDescending<PhoneContact> { !it.isLocalOnly }
                        .thenByDescending { it.isFavorite }
                        .thenByDescending { it.phones.size }
                        .thenBy { it.id }
                )
                val primary = sortedMembers.first()
                DuplicateContactGroup(
                    matchKey = "dup_${primary.id}",
                    reason = reasonByPair[root] ?: "Duplicate contact",
                    primaryContact = primary,
                    duplicateContacts = sortedMembers.drop(1),
                )
            }

        val unformatted = mutableListOf<UnformattedNumberItem>()
        contacts.forEach { contact ->
            contact.phones.forEach { phone ->
                val trimmed = phone.number.trim()
                val e164 = toE164IfPossible(trimmed, defaultCountryIso)
                if (e164 != null && trimmed != e164) {
                    unformatted.add(
                        UnformattedNumberItem(
                            contact = contact,
                            originalNumber = trimmed,
                            e164Number = e164,
                        )
                    )
                }
            }
        }

        return ContactHygieneReport(
            duplicateGroups = duplicateGroups,
            unformattedNumbers = unformatted,
        )
    }
}
