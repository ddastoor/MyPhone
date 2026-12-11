package com.myphone.dialer.domain.telecom

import com.myphone.dialer.domain.export.VCardCodec
import java.net.URLDecoder
import com.myphone.dialer.system.runCatchingLogged

data class ParsedBusinessCard(
    val displayName: String = "",
    val primaryPhone: String = "",
    val secondaryPhones: List<String> = emptyList(),
    val email: String = "",
    val postalAddress: String = "",
    val notes: String = "",
    val upiId: String = "",
) {
    val hasUsefulData: Boolean
        get() = displayName.isNotBlank() ||
            primaryPhone.isNotBlank() ||
            email.isNotBlank() ||
            postalAddress.isNotBlank() ||
            notes.isNotBlank() ||
            upiId.isNotBlank()
}

/**
 * Pure offline parser for raw multi-line business card / OCR text blocks shared from
 * Google Lens or Circle-to-Search, UPI payment QR URIs/VPAs, as well as `.vcf` vCard
 * payloads via [VCardCodec].
 */
object BusinessCardOcrParser {

    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val URL_REGEX = Regex("""(?i)\b(?:https?://|www\.)\S+""")
    private val UPI_URI_REGEX = Regex("""(?i)\b(?:upi|tez|gpay|phonepe|paytmmp)://[^\s<>"]+""")
    private val UPI_LABEL_REGEX = Regex("""(?i)\b(?:upi(?:\s*id)?|vpa)\s*[:\-]?\s*""")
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
            val detectedUpi = PaymentLaunchHelper.extractUpiVpa(first.notes).orEmpty()
            val card = ParsedBusinessCard(
                displayName = first.displayName,
                primaryPhone = phones.firstOrNull().orEmpty(),
                secondaryPhones = phones.drop(1),
                email = first.email,
                postalAddress = first.postalAddress,
                notes = first.notes,
                upiId = detectedUpi,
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
        var upiId = ""
        var qrPayeeName = ""
        val extractedPhones = LinkedHashSet<String>()
        val addressLines = mutableListOf<String>()
        val unconsumedLines = mutableListOf<String>()
        val qrNoteLines = mutableListOf<String>()

        for (line in lines) {
            var workingLine = line

            val upiUriMatches = UPI_URI_REGEX.findAll(workingLine).toList()
            if (upiUriMatches.isNotEmpty()) {
                for (uriMatch in upiUriMatches) {
                    val params = parseQueryParams(uriMatch.value)
                    val pa = params["pa"]?.trim()?.lowercase().orEmpty()
                    if (upiId.isEmpty() && '@' in pa) {
                        upiId = pa
                    }
                    val pn = params["pn"]?.trim().orEmpty()
                    if (qrPayeeName.isEmpty() && pn.isNotBlank()) {
                        qrPayeeName = pn
                    }
                    val tn = params["tn"]?.trim().orEmpty()
                    if (tn.isNotBlank() && tn !in qrNoteLines) {
                        qrNoteLines.add(tn)
                    }
                    workingLine = workingLine.replace(uriMatch.value, " ")
                }
                workingLine = workingLine.trim()
                if (workingLine.isEmpty()) continue
            }

            val vpaMatch = PaymentLaunchHelper.extractUpiVpa(workingLine)
            if (vpaMatch != null) {
                if (upiId.isEmpty()) {
                    upiId = vpaMatch
                }
                workingLine = workingLine
                    .replace(Regex(Regex.escape(vpaMatch), RegexOption.IGNORE_CASE), " ")
                    .replace(UPI_LABEL_REGEX, " ")
                    .trim()
                if (workingLine.isEmpty()) continue
            }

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
            val looksLikeAddress = !hasPhoneLabel && isAddressLine(workingLine, allowBarePostalCode = false)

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
            qrPayeeName
        }

        val phoneList = extractedPhones.toList()
        val primaryPhone = phoneList.firstOrNull().orEmpty()
        val secondaryPhones = phoneList.drop(1)
        val postalAddress = addressLines.joinToString(", ")

        val noteLines = mutableListOf<String>()
        if (secondaryPhones.isNotEmpty()) {
            noteLines.add("Alt phones: ${secondaryPhones.joinToString(", ")}")
        }
        noteLines.addAll(qrNoteLines)
        noteLines.addAll(unconsumedLines)
        val notes = noteLines.joinToString("\n").trim()

        val result = ParsedBusinessCard(
            displayName = displayName,
            primaryPhone = primaryPhone,
            secondaryPhones = secondaryPhones,
            email = email,
            postalAddress = postalAddress,
            notes = notes,
            upiId = upiId,
        )
        return if (result.hasUsefulData) result else null
    }

    private fun parseQueryParams(uriString: String): Map<String, String> {
        val queryStart = uriString.indexOf('?')
        if (queryStart < 0 || queryStart == uriString.lastIndex) return emptyMap()
        val rawQuery = uriString.substring(queryStart + 1)
        val result = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val parts = pair.split('=', limit = 2)
            val key = decodeQueryComponent(parts[0]).lowercase()
            val value = if (parts.size > 1) decodeQueryComponent(parts[1]) else ""
            if (key.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    private fun decodeQueryComponent(raw: String): String {
        return runCatchingLogged {
            URLDecoder.decode(raw, Charsets.UTF_8.name())
        }.getOrDefault(raw)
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

    private fun isAddressLine(
        line: String,
        allowBarePostalCode: Boolean = true,
    ): Boolean {
        if (URL_REGEX.containsMatchIn(line)) return false
        val trimmed = line.trim()
        // Do not misclassify honorific/name lines like "Dr. Rajesh Sharma" or "St. Mary Clinic" (without digits) as street addresses
        val startsWithTitlePrefix = Regex("""(?i)^(?:dr|st)\.?\s+[a-z]""").containsMatchIn(trimmed)
        if (startsWithTitlePrefix && trimmed.none { it.isDigit() } && !trimmed.contains(',')) {
            return false
        }
        if (STREET_KEYWORDS_REGEX.containsMatchIn(trimmed)) return true
        if (CITY_STATE_ZIP_REGEX.containsMatchIn(trimmed)) return true
        if (allowBarePostalCode && POSTAL_CODE_LINE_REGEX.containsMatchIn(trimmed) && trimmed.any { it.isLetter() }) return true
        return false
    }

    private fun cleanAddressPrefix(line: String): String =
        line.replace(Regex("""(?i)^(?:address|addr)\s*[:\-]\s*"""), "").trim()
}
