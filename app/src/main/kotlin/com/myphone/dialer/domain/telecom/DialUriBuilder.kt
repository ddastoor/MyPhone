package com.myphone.dialer.domain.telecom

import android.net.Uri

object DialUriBuilder {

    /**
     * Builds a `tel:` URI using [Uri.fromParts] so `#` characters in USSD/MMI codes
     * (e.g. `*#06#`, `*123#`) are percent-encoded (`%23`) rather than truncated as URI fragments.
     */
    fun buildTelUri(rawNumber: String): Uri {
        val cleaned = rawNumber.trim()
        return Uri.fromParts("tel", cleaned, null)
    }

    fun isImeiCheckCode(rawNumber: String): Boolean {
        val trimmed = rawNumber.trim()
        return trimmed == "*#06#"
    }
}
