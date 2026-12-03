package com.myphone.dialer.domain.telecom

data class ParsedDialClip(
    val baseNumber: String,
    val extensionSequence: String? = null,
    val separator: Char? = null,
    val dialableString: String,
    val hasExtension: Boolean,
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
                val extSeq = sanitizeExtension(sepMatch.groupValues[2])
                if (extSeq.isNotEmpty()) {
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
