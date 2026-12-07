package com.myphone.dialer.domain.telecom

/**
 * Extracts 4 to 8 digit OTP / PIN / access codes from copied strings or SMS notifications
 * for one-tap in-call DTMF submission without false positives on dates, amounts, or masked accounts.
 */
object ClipboardOtpExtractor {

    private val PURE_DIGITS_REGEX = Regex("""^\d{4,8}$""")
    private val KEYWORD_REGEX = Regex(
        """(?i)\b(?:otp|pin|code|passcode|verification|mpin|tpin|one-time|one time)\b"""
    )
    private val TOKEN_REGEX = Regex("""\b(\d{4,8})\b""")
    private val CURRENCY_BEFORE_REGEX = Regex("""(?i)(?:rs\.?|inr|usd|amt|amount|₹|\$)\s*$""")
    private val MASKED_BEFORE_REGEX = Regex("""(?i)(?:x{2,}|\*{2,}|ending(?:\s+in)?|a/c(?:\s+no\.?)?)\s*$""")

    fun extractOtp(rawText: String?): String? {
        val text = rawText?.trim().orEmpty()
        if (text.isEmpty() || text.length > 400) return null
        if (PURE_DIGITS_REGEX.matches(text)) return text

        val firstKeyword = KEYWORD_REGEX.find(text) ?: return null
        val keywordPos = firstKeyword.range.first

        val candidates = TOKEN_REGEX.findAll(text).mapNotNull { match ->
            val start = match.range.first
            val end = match.range.last + 1
            if (isDateOrTimeToken(text, start, end)) return@mapNotNull null

            val beforeWindow = text.substring((start - 18).coerceAtLeast(0), start)
            if (CURRENCY_BEFORE_REGEX.containsMatchIn(beforeWindow)) return@mapNotNull null
            if (MASKED_BEFORE_REGEX.containsMatchIn(beforeWindow)) return@mapNotNull null

            val distance = kotlin.math.abs(start - keywordPos)
            // Apply a small bounded directional bias (12 chars) for codes following the keyword,
            // so leading Indian bank formats ("849201 is your OTP... SMS BLOCK to 56767") still pick 849201.
            val weightedScore = if (start >= firstKeyword.range.last) distance else distance + 12
            Pair(weightedScore, match.groupValues[1])
        }.toList()

        return candidates.minByOrNull { it.first }?.second
    }

    private fun isDateOrTimeToken(
        text: String,
        start: Int,
        end: Int,
    ): Boolean {
        val prev = if (start > 0) text[start - 1] else null
        val next = if (end < text.length) text[end] else null
        return prev == '/' || next == '/' || prev == ':' || next == ':' ||
            (prev == '-' && start > 1 && text[start - 2].isDigit()) ||
            (next == '-' && end + 1 < text.length && text[end + 1].isDigit())
    }
}
