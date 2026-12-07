package com.myphone.dialer.domain.telecom

data class ParsedDialClip(
    val baseNumber: String,
    val extensionSequence: String? = null,
    val separator: Char? = null,
    val dialableString: String,
    val hasExtension: Boolean,
)

data class LabeledClipNumber(
    val label: String,
    val parsed: ParsedDialClip,
)

/**
 * Parses copied calendar invites, business cards, and conference strings into clean
 * base numbers plus `;` (post-dial wait) or `,` (2-second DTMF pause) suffixes.
 */
object SmartDialClipParser {

    private val PIN_OR_CONF_REGEX = Regex(
        pattern = """(?i)^(?:,\s*|;\s*)?(?:pin|passcode|code|conf(?:erence)?|access(?:\s+code)?)\s*[:#-]?\s*([0-9*#,;]+)""",
    )

    private val EXT_REGEX = Regex(
        pattern = """(?i)^(?:,\s*|;\s*)?(?:ext(?:ension)?\.?|x)\s*[:#-]?\s*([0-9*#,;]+)""",
    )

    private val EXPLICIT_SEP_REGEX = Regex(
        pattern = """^\s*([,;])\s*([0-9*#,;]+)""",
    )

    private val PHONE_CANDIDATE_REGEX = Regex(
        pattern = """(\+?\d[\d\s().-]{2,}\d|\*[0-9*#]+#|#[0-9*#]+#)""",
    )

    fun parse(rawClipboard: String?): ParsedDialClip? {
        if (rawClipboard.isNullOrBlank()) return null
        val trimmed = rawClipboard.trim()
        val candidateMatch = PHONE_CANDIDATE_REGEX.find(trimmed) ?: return null
        val rawBase = candidateMatch.value
        val baseNumber = normalizeBaseNumber(rawBase)
        if (baseNumber.isEmpty()) return null
        val digitCount = baseNumber.count { it in '0'..'9' }
        val isUssd = baseNumber.startsWith("*") || baseNumber.startsWith("#")
        if (!isUssd && digitCount < 3) return null

        val remainder = trimmed.substring(candidateMatch.range.last + 1).trimStart()
        if (remainder.isNotEmpty()) {
            val pinMatch = PIN_OR_CONF_REGEX.find(remainder)
            if (pinMatch != null) {
                val explicitSep = when {
                    remainder.startsWith(";") -> ';'
                    remainder.startsWith(",") -> ','
                    else -> ','
                }
                val extSeq = sanitizeExtension(pinMatch.groupValues[1])
                if (extSeq.isNotEmpty()) {
                    return ParsedDialClip(
                        baseNumber = baseNumber,
                        extensionSequence = extSeq,
                        separator = explicitSep,
                        dialableString = "$baseNumber$explicitSep$extSeq",
                        hasExtension = true,
                    )
                }
            }

            val extMatch = EXT_REGEX.find(remainder)
            if (extMatch != null) {
                val explicitSep = when {
                    remainder.startsWith(",") -> ','
                    else -> ';'
                }
                val extSeq = sanitizeExtension(extMatch.groupValues[1])
                if (extSeq.isNotEmpty()) {
                    return ParsedDialClip(
                        baseNumber = baseNumber,
                        extensionSequence = extSeq,
                        separator = explicitSep,
                        dialableString = "$baseNumber$explicitSep$extSeq",
                        hasExtension = true,
                    )
                }
            }

            val sepMatch = EXPLICIT_SEP_REGEX.find(remainder)
            if (sepMatch != null) {
                val sep = sepMatch.groupValues[1].first()
                val trimmedRemainder = remainder.trimStart()
                val hasSpaceAfterComma = sep == ',' &&
                    trimmedRemainder.startsWith(",") &&
                    trimmedRemainder.drop(1).firstOrNull()?.isWhitespace() == true
                val extSeq = sanitizeExtension(sepMatch.groupValues[2])
                val looksLikeSeparatePhoneNumber = hasSpaceAfterComma &&
                    extSeq.all { it in '0'..'9' } &&
                    extSeq.length >= 7
                if (extSeq.isNotEmpty() && !looksLikeSeparatePhoneNumber) {
                    return ParsedDialClip(
                        baseNumber = baseNumber,
                        extensionSequence = extSeq,
                        separator = sep,
                        dialableString = "$baseNumber$sep$extSeq",
                        hasExtension = true,
                    )
                }
            }
        }

        return ParsedDialClip(
            baseNumber = baseNumber,
            extensionSequence = null,
            separator = null,
            dialableString = baseNumber,
            hasExtension = false,
        )
    }

    /**
     * Extracts all distinct phone numbers from multi-line or multi-number clipboard text
     * alongside concise nearby labels (e.g. "Rajesh • 98200 11223", "Office: 022-2411 8899").
     */
    fun parseAll(rawClipboard: String?): List<LabeledClipNumber> {
        if (rawClipboard.isNullOrBlank()) return emptyList()
        val results = mutableListOf<LabeledClipNumber>()
        val seenKeys = mutableSetOf<String>()
        val text = rawClipboard.trim()

        val matches = PHONE_CANDIDATE_REGEX.findAll(text).toList()
        var lastConsumedEnd = 0

        for (match in matches) {
            if (match.range.first < lastConsumedEnd) continue
            val rawBase = match.value
            val baseNumber = normalizeBaseNumber(rawBase)
            val isUssd = baseNumber.startsWith("*") || baseNumber.startsWith("#")
            val digitCount = baseNumber.count { it in '0'..'9' }
            // Avoid grabbing years (2026), short dates, or 4-digit PINs as standalone numbers
            if (!isUssd && digitCount < 7) continue
            if (digitCount > 18) continue

            val segmentAfter = text.substring(match.range.last + 1)
            val lineEndOffset = segmentAfter.indexOf('\n').let { if (it >= 0) it else segmentAfter.length }
            val sameLineRemainder = segmentAfter.substring(0, lineEndOffset)
            val parsed = parse("$rawBase$sameLineRemainder") ?: continue
            val dedupKey = parsed.dialableString.filter { it in '0'..'9' || it == '*' || it == '#' }
            if (dedupKey.isEmpty() || !seenKeys.add(dedupKey)) continue

            // Consume any attached extension digits so they aren't re-parsed as another phone number
            if (parsed.hasExtension && !parsed.extensionSequence.isNullOrEmpty()) {
                val extEndInLine = sameLineRemainder.indexOf(parsed.extensionSequence)
                    .takeIf { it >= 0 }
                    ?.let { it + parsed.extensionSequence.length }
                    ?: 0
                lastConsumedEnd = match.range.last + 1 + extEndInLine
            } else {
                lastConsumedEnd = match.range.last + 1
            }

            val label = extractNearbyLabel(
                fullText = text,
                matchStart = match.range.first,
                previousBoundary = results.lastOrNull()?.let { match.range.first } ?: 0,
            )
            results.add(LabeledClipNumber(label = label, parsed = parsed))
        }
        return results
    }

    private fun extractNearbyLabel(
        fullText: String,
        matchStart: Int,
        previousBoundary: Int,
    ): String {
        val lineStart = fullText.lastIndexOf('\n', (matchStart - 1).coerceAtLeast(0))
            .let { if (it < 0) 0 else it + 1 }
        val rawBefore = fullText.substring(lineStart, matchStart)
        // Take the clause closest to the number (after /, |, ;, or a prior phone number)
        val clause = rawBefore
            .substringAfterLast('/')
            .substringAfterLast('|')
            .substringAfterLast(';')
            .substringAfterLast(',')
            .replace(Regex("""\+?\d[\d\s().-]{5,}\d"""), " ")
            .trim()
            .trimEnd(':', '-', '–', '—', '•', '.', '(', '[')
            .trimStart('•', '-', '–', '*', '(', '[')
            .trim()
        val stripped = clause
            .replace(
                Regex("""(?i)\b(?:phone|ph|tel|mob|mobile|cell|call|contact|number|no\.?)\b[:.\-\s]*$"""),
                "",
            )
            .trim()
            .trimEnd(':', '-', '–', '—', '•', '.')
            .trim()
        val candidate = stripped.ifBlank { clause }
        if (candidate.isBlank() || candidate.all { it.isDigit() || it in "+-(). " }) {
            return ""
        }
        return candidate.take(28)
    }

    private fun normalizeBaseNumber(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when {
                ch == '+' && sb.isEmpty() -> sb.append(ch)
                ch in '0'..'9' || ch == '*' || ch == '#' -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun sanitizeExtension(raw: String): String {
        return raw.filter { it in '0'..'9' || it == '*' || it == '#' || it == ',' || it == ';' }
    }
}
