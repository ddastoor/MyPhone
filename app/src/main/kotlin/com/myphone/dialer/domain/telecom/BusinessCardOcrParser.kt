package com.myphone.dialer.domain.telecom

import com.myphone.dialer.domain.export.VCardCodec

data class ParsedBusinessCard(
    val displayName: String = "",
    val primaryPhone: String = "",
    val secondaryPhones: List<String> = emptyList(),
    val email: String = "",
    val postalAddress: String = "",
    val notes: String = "",
) {
    val hasUsefulData: Boolean
        get() = displayName.isNotBlank() ||
            primaryPhone.isNotBlank() ||
            email.isNotBlank() ||
            postalAddress.isNotBlank() ||
            notes.isNotBlank()
}

/**
 * Pure offline parser for raw multi-line business card / OCR text blocks shared from
 * Google Lens or Circle-to-Search, as well as `.vcf` vCard payloads via [VCardCodec].
 */
object BusinessCardOcrParser {

    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val URL_REGEX = Regex("""(?i)\b(?:https?://|www\.)\S+""")
    private val PHONE_LABEL_REGEX = Regex("""(?i)\b(?:tel|phone|mob|mobile|cell|fax|office|work|direct|call|ph)\b|[MTPOF]\s*:""")
    private val STREET_KEYWORDS_REGEX = Regex(
        """(?i)\b(?:street|st\.?|avenue|ave\.?|boulevard|blvd\.?|road|rd\.?|drive|dr\.?|lane|ln\.?|way|court|ct\.?|parkway|pkwy\.?|plaza|suite|ste\.?|floor|fl\.?|bldg|building|p\.?o\.?\s*box)\b"""
    )
    private val CITY_STATE_ZIP_REGEX = Regex("""(?i)^[A-Za-z.\s\-]+,\s*[A-Z]{2}\s+\d{5}(?:-\d{4})?\b.*""")
    private val POSTAL_CODE_LINE_REGEX = Regex("""(?i)\b(?:[A-Z]{1,2}\d[A-Z\d]?\s*\d[A-Z]{2}|[A-Z]\d[A-Z]\s*\d[A-Z]\d|\d{5}(?:-\d{4})?)\b""")
    private val SEGMENT_SPLIT_REGEX = Regex("""[|•]""")
    private val PHONE_SEGMENT_CANDIDATE_REGEX = Regex(
        """(\+?\d[\d\s().\-]{4,}\d(?:\s*(?:[,;]|\b(?:ext(?:ension)?\.?|x|pin|code)\s*[:#\-]?)\s*[0-9*#,;]+)?)"""
    )

    fun parseSharedPayload(rawText: String?): ParsedBusinessCard? {
        if (rawText.isNullOrBlank()) return null
        if (rawText.contains("BEGIN:VCARD", ignoreCase = true)) {
            val first = VCardCodec.parseVCards(rawText).firstOrNull() ?: return null
            val phones = first.phones.map { it.number.trim() }.filter { it.isNotEmpty() }
            val card = ParsedBusinessCard(
                displayName = first.displayName,
                primaryPhone = phones.firstOrNull().orEmpty(),
                secondaryPhones = phones.drop(1),
                email = first.email,
                postalAddress = first.postalAddress,
                notes = first.notes,
            )
            return if (card.hasUsefulData) card else null
        }
        return parse(rawText)
    }

    fun parse(rawText: String?): ParsedBusinessCard? {
        if (rawText.isNullOrBlank()) return null
        val lines = rawText.replace("\r\n", "\n").replace('\r', '\n')
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        var email = ""
        val extractedPhones = LinkedHashSet<String>()
        val addressLines = mutableListOf<String>()
        val unconsumedLines = mutableListOf<String>()

        for (line in lines) {
            var workingLine = line

            val emailMatch = EMAIL_REGEX.find(workingLine)
            if (emailMatch != null) {
                if (email.isEmpty()) {
                    email = emailMatch.value
                }
                workingLine = workingLine.replace(emailMatch.value, " ")
                    .replace(Regex("""(?i)\b(?:email|e-mail)\s*[:\-]?\s*"""), " ")
                    .trim()
                if (workingLine.isEmpty()) continue
            }

            val hasPhoneLabel = PHONE_LABEL_REGEX.containsMatchIn(workingLine)
            val looksLikeAddress = !hasPhoneLabel && isAddressLine(workingLine)

            if (looksLikeAddress) {
                addressLines.add(cleanAddressPrefix(workingLine))
                continue
            }

            val phonesOnLine = extractPhonesFromLine(workingLine, hasPhoneLabel)
            if (phonesOnLine.isNotEmpty()) {
                extractedPhones.addAll(phonesOnLine)
                var leftover = workingLine
                for (match in PHONE_SEGMENT_CANDIDATE_REGEX.findAll(workingLine)) {
                    leftover = leftover.replace(match.value, " ")
                }
                leftover = leftover
                    .replace(PHONE_LABEL_REGEX, " ")
                    .replace(Regex("""[|:;,/\-]+"""), " ")
                    .trim()
                if (leftover.isNotEmpty()) {
                    if (isAddressLine(leftover)) {
                        addressLines.add(cleanAddressPrefix(leftover))
                    } else {
                        unconsumedLines.add(leftover)
                    }
                }
                continue
            }

            if (isAddressLine(workingLine)) {
                addressLines.add(cleanAddressPrefix(workingLine))
            } else {
                unconsumedLines.add(workingLine)
            }
        }

        val nameCandidateIndex = unconsumedLines.indexOfFirst { candidate ->
            !URL_REGEX.containsMatchIn(candidate) && candidate.any { it.isLetter() }
        }
        val displayName = if (nameCandidateIndex >= 0) {
            unconsumedLines.removeAt(nameCandidateIndex)
                .replace(Regex("""(?i)^name\s*[:\-]\s*"""), "")
                .trim()
        } else {
            ""
        }

        val phoneList = extractedPhones.toList()
        val primaryPhone = phoneList.firstOrNull().orEmpty()
        val secondaryPhones = phoneList.drop(1)
        val postalAddress = addressLines.joinToString(", ")

        val noteLines = mutableListOf<String>()
        if (secondaryPhones.isNotEmpty()) {
            noteLines.add("Alt phones: ${secondaryPhones.joinToString(", ")}")
        }
        noteLines.addAll(unconsumedLines)
        val notes = noteLines.joinToString("\n").trim()

        val result = ParsedBusinessCard(
            displayName = displayName,
            primaryPhone = primaryPhone,
            secondaryPhones = secondaryPhones,
            email = email,
            postalAddress = postalAddress,
            notes = notes,
        )
        return if (result.hasUsefulData) result else null
    }

    private fun extractPhonesFromLine(line: String, hasPhoneLabel: Boolean): List<String> {
        val out = mutableListOf<String>()
        val segments = line.split(SEGMENT_SPLIT_REGEX)
        for (segment in segments) {
            val trimmedSeg = segment.trim()
            if (trimmedSeg.isEmpty()) continue
            val segHasLabel = hasPhoneLabel || PHONE_LABEL_REGEX.containsMatchIn(trimmedSeg)
            val matches = PHONE_SEGMENT_CANDIDATE_REGEX.findAll(trimmedSeg).toList()
            if (matches.isEmpty()) {
                val parsed = SmartDialClipParser.parse(trimmedSeg)
                if (parsed != null && isValidPhoneCandidate(parsed, trimmedSeg, segHasLabel)) {
                    out.add(parsed.dialableString)
                }
                continue
            }
            for (match in matches) {
                val candidateText = match.value.trim()
                val parsed = SmartDialClipParser.parse(candidateText) ?: continue
                if (isValidPhoneCandidate(parsed, candidateText, segHasLabel)) {
                    out.add(parsed.dialableString)
                }
            }
        }
        return out
    }

    private fun isValidPhoneCandidate(
        parsed: ParsedDialClip,
        rawCandidate: String,
        hasPhoneLabel: Boolean,
    ): Boolean {
        val baseDigits = parsed.baseNumber.count { it in '0'..'9' }
        val startsWithPlus = parsed.baseNumber.startsWith("+")
        if (startsWithPlus && baseDigits >= 6) return true
        if (parsed.hasExtension && baseDigits >= 4) return true
        if (baseDigits >= 7 && baseDigits <= 15) return true
        if (hasPhoneLabel && baseDigits >= 5 && rawCandidate.any { !it.isDigit() }) return true
        return false
    }

    private fun isAddressLine(line: String): Boolean {
        if (URL_REGEX.containsMatchIn(line)) return false
        if (STREET_KEYWORDS_REGEX.containsMatchIn(line)) return true
        if (CITY_STATE_ZIP_REGEX.containsMatchIn(line)) return true
        if (POSTAL_CODE_LINE_REGEX.containsMatchIn(line) && line.any { it.isLetter() }) return true
        return false
    }

    private fun cleanAddressPrefix(line: String): String =
        line.replace(Regex("""(?i)^(?:address|addr)\s*[:\-]\s*"""), "").trim()
}
