package com.myphone.dialer.domain.export

import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import java.util.Locale

data class ParsedVCardContact(
    val displayName: String,
    val phones: List<ContactPhone> = emptyList(),
    val email: String = "",
    val postalAddress: String = "",
    val notes: String = "",
)

/**
 * Pure offline RFC 2426 vCard 3.0 encoder and decoder supporting
 * FN, N, TEL (with TYPE labels), EMAIL, ADR, NOTE, line unfolding, and backslash escaping.
 */
object VCardCodec {

    fun suggestedVcfFileName(contact: PhoneContact): String {
        val slug = contact.displayName
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "contact" }
        return "$slug.vcf"
    }

    fun exportVCard(contact: PhoneContact): String {
        val cleanName = contact.displayName.trim().ifEmpty {
            contact.primaryNumber.trim().ifEmpty { "Contact" }
        }
        val escapedName = escapeVCardValue(cleanName)
        val nameParts = cleanName.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val structuredN = if (nameParts.size >= 2) {
            val family = escapeVCardValue(nameParts.last())
            val given = escapeVCardValue(nameParts.dropLast(1).joinToString(" "))
            "$family;$given;;;"
        } else {
            "$escapedName;;;;"
        }

        return buildString {
            append("BEGIN:VCARD\r\n")
            append("VERSION:3.0\r\n")
            append("FN:").append(escapedName).append("\r\n")
            append("N:").append(structuredN).append("\r\n")
            for (phone in contact.phones) {
                val number = phone.number.trim()
                if (number.isEmpty()) continue
                val typeToken = phone.label
                    .trim()
                    .uppercase(Locale.ROOT)
                    .replace(Regex("[^A-Z0-9]"), "")
                    .ifEmpty { "CELL" }
                append("TEL;TYPE=").append(typeToken).append(':').append(number).append("\r\n")
            }
            val cleanEmail = contact.email.trim()
            if (cleanEmail.isNotEmpty()) {
                append("EMAIL;TYPE=INTERNET:").append(escapeVCardValue(cleanEmail)).append("\r\n")
            }
            val cleanAddress = contact.postalAddress?.trim().orEmpty()
            if (cleanAddress.isNotEmpty()) {
                append("ADR;TYPE=HOME:;;").append(escapeVCardValue(cleanAddress)).append(";;;;\r\n")
            }
            val cleanNotes = contact.notes.trim()
            if (cleanNotes.isNotEmpty()) {
                append("NOTE:").append(escapeVCardValue(cleanNotes)).append("\r\n")
            }
            append("END:VCARD\r\n")
        }
    }

    fun parseVCards(rawVCard: String?): List<ParsedVCardContact> {
        if (rawVCard.isNullOrBlank()) return emptyList()
        val unfoldedLines = unfoldLines(rawVCard)
        val results = mutableListOf<ParsedVCardContact>()

        var inCard = false
        var fn = ""
        var fallbackN = ""
        val phones = mutableListOf<ContactPhone>()
        var email = ""
        var postalAddress = ""
        var notes = ""

        fun flushCard() {
            val resolvedName = fn.ifBlank { fallbackN }
                .ifBlank { phones.firstOrNull()?.number.orEmpty() }
            if (resolvedName.isNotBlank() || phones.isNotEmpty() || email.isNotBlank() || postalAddress.isNotBlank() || notes.isNotBlank()) {
                results.add(
                    ParsedVCardContact(
                        displayName = resolvedName,
                        phones = phones.toList(),
                        email = email,
                        postalAddress = postalAddress,
                        notes = notes,
                    )
                )
            }
            fn = ""
            fallbackN = ""
            phones.clear()
            email = ""
            postalAddress = ""
            notes = ""
        }

        for (line in unfoldedLines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.equals("BEGIN:VCARD", ignoreCase = true)) {
                inCard = true
                fn = ""
                fallbackN = ""
                phones.clear()
                email = ""
                postalAddress = ""
                notes = ""
                continue
            }
            if (trimmed.equals("END:VCARD", ignoreCase = true)) {
                if (inCard) {
                    flushCard()
                    inCard = false
                }
                continue
            }
            if (!inCard) continue

            val colonIdx = trimmed.indexOf(':')
            if (colonIdx <= 0) continue
            val header = trimmed.substring(0, colonIdx)
            val rawValue = trimmed.substring(colonIdx + 1)

            val headerParts = header.split(';')
            val propName = headerParts.first().substringAfterLast('.').uppercase(Locale.ROOT)
            val params = headerParts.drop(1)

            when (propName) {
                "FN" -> {
                    val decoded = unescapeVCardValue(rawValue).trim()
                    if (decoded.isNotEmpty()) fn = decoded
                }
                "N" -> {
                    if (fallbackN.isEmpty()) {
                        val nParts = splitUnescapedSemicolons(rawValue)
                        val family = nParts.getOrNull(0)?.let(::unescapeVCardValue)?.trim().orEmpty()
                        val given = nParts.getOrNull(1)?.let(::unescapeVCardValue)?.trim().orEmpty()
                        val middle = nParts.getOrNull(2)?.let(::unescapeVCardValue)?.trim().orEmpty()
                        val combined = listOf(given, middle, family).filter { it.isNotEmpty() }.joinToString(" ")
                        if (combined.isNotEmpty()) fallbackN = combined
                    }
                }
                "TEL" -> {
                    val number = unescapeVCardValue(rawValue).trim()
                    if (number.isNotEmpty()) {
                        val label = resolvePhoneLabel(params)
                        if (phones.none { it.number == number }) {
                            phones.add(ContactPhone(number = number, label = label))
                        }
                    }
                }
                "EMAIL" -> {
                    if (email.isEmpty()) {
                        val decoded = unescapeVCardValue(rawValue).trim()
                        if (decoded.isNotEmpty()) email = decoded
                    }
                }
                "ADR" -> {
                    if (postalAddress.isEmpty()) {
                        val adrParts = splitUnescapedSemicolons(rawValue)
                            .map { unescapeVCardValue(it).trim() }
                            .filter { it.isNotEmpty() }
                        val joined = adrParts.joinToString(", ")
                        if (joined.isNotEmpty()) postalAddress = joined
                    }
                }
                "NOTE" -> {
                    val decoded = unescapeVCardValue(rawValue).trim()
                    if (decoded.isNotEmpty()) {
                        notes = if (notes.isEmpty()) decoded else "$notes\n$decoded"
                    }
                }
            }
        }
        return results
    }

    private fun resolvePhoneLabel(params: List<String>): String {
        val tokens = mutableListOf<String>()
        for (param in params) {
            val eqIdx = param.indexOf('=')
            val value = if (eqIdx >= 0) param.substring(eqIdx + 1) else param
            for (token in value.split(',')) {
                val upper = token.trim().uppercase(Locale.ROOT)
                if (upper.isNotEmpty() && upper != "VOICE" && upper != "PREF" && upper != "TYPE") {
                    tokens.add(upper)
                }
            }
        }
        return when {
            "CELL" in tokens || "MOBILE" in tokens -> "Mobile"
            "WORK" in tokens -> "Work"
            "HOME" in tokens -> "Home"
            "FAX" in tokens -> "Fax"
            tokens.isNotEmpty() -> tokens.first().lowercase(Locale.ROOT)
                .replaceFirstChar { it.titlecase(Locale.ROOT) }
            else -> "Mobile"
        }
    }

    private fun unfoldLines(raw: String): List<String> {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        val rawLines = normalized.split('\n')
        val out = ArrayList<String>(rawLines.size)
        for (line in rawLines) {
            if ((line.startsWith(" ") || line.startsWith("\t")) && out.isNotEmpty()) {
                out[out.lastIndex] = out.last() + line.drop(1)
            } else {
                out.add(line)
            }
        }
        return out
    }

    private fun splitUnescapedSemicolons(raw: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                current.append(ch).append(raw[i + 1])
                i += 2
            } else if (ch == ';') {
                parts.add(current.toString())
                current.setLength(0)
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        parts.add(current.toString())
        return parts
    }

    private fun escapeVCardValue(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")
            .replace(",", "\\,")
            .replace(";", "\\;")

    private fun unescapeVCardValue(value: String): String {
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (val next = value[i + 1]) {
                    'n', 'N' -> sb.append('\n')
                    '\\', ',', ';', ':' -> sb.append(next)
                    else -> sb.append(next)
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }
}
