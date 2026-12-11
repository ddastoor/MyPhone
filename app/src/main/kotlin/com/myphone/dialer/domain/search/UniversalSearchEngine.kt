package com.myphone.dialer.domain.search

import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallLogEntry
import java.util.Locale

enum class AppQuickActionId {
    GUEST_DIALER,
    PAYMENT_LEDGER,
    QUICK_SNIPPETS,
    CALL_QUEUE,
    VOICE_MEMOS,
    CALL_INSIGHTS,
    BLOCKED_NUMBERS,
    DELIVERY_PASS,
    RECEIVE_UPI_QR,
    HELPLINES_IVR,
    LENS_SCAN,
    VAULT_BACKUP,
    SETTINGS,
    CALL_HISTORY,
    DAILY_DIGEST,
    SAFE_EXIT_CALL,
    REPORT_GITHUB_ISSUE,
}

data class AppQuickAction(
    val id: AppQuickActionId,
    val title: String,
    val subtitle: String,
    val keywords: List<String>,
)

data class UniversalSearchResults(
    val actions: List<AppQuickAction> = emptyList(),
    val contacts: List<PhoneContact> = emptyList(),
    val callNotes: List<CallNote> = emptyList(),
    val voiceMemos: List<VoiceCallNote> = emptyList(),
    val recentCalls: List<CallLogEntry> = emptyList(),
    val payments: List<PaymentLedgerEntry> = emptyList(),
    /** Set when the query was read as a Recents filter ("missed yesterday"): its short description. */
    val recentCallsFilterSummary: String? = null,
) {
    val isEmpty: Boolean
        get() = actions.isEmpty() && contacts.isEmpty() && callNotes.isEmpty() &&
            voiceMemos.isEmpty() && recentCalls.isEmpty() && payments.isEmpty()

    val totalCount: Int
        get() = actions.size + contacts.size + callNotes.size + voiceMemos.size +
            recentCalls.size + payments.size
}

/**
 * Offline universal search across Quick Actions (Command Palette), Contacts, Contact Tags,
 * Call Notes, Saved Voice Memos, Recent Calls, and Vendor Payment Ledger entries.
 */
object UniversalSearchEngine {

    val allQuickActions: List<AppQuickAction> = listOf(
        AppQuickAction(
            id = AppQuickActionId.GUEST_DIALER,
            title = "Guest Dialer Mode",
            subtitle = "Hide Recents, Contacts, Notes & Ledger behind lock",
            keywords = listOf("guest", "lock", "privacy", "borrow", "hand phone", "dialer", "hide"),
        ),
        AppQuickAction(
            id = AppQuickActionId.PAYMENT_LEDGER,
            title = "Payment Ledger",
            subtitle = "Track UPI vendor payments & export CSV",
            keywords = listOf("payment", "ledger", "upi", "vendor", "paid", "expense", "money", "rupee"),
        ),
        AppQuickAction(
            id = AppQuickActionId.QUICK_SNIPPETS,
            title = "Quick Snippets",
            subtitle = "Masked GSTIN, policy #, address & IDs for calls",
            keywords = listOf("snippet", "readout", "read out", "gstin", "pan", "ifsc", "policy", "id", "card"),
        ),
        AppQuickAction(
            id = AppQuickActionId.CALL_QUEUE,
            title = "Personal Call Queue",
            subtitle = "Power-dial missed calls, contact tags, or custom list",
            keywords = listOf("queue", "power dial", "power dialer", "missed", "batch", "redial"),
        ),
        AppQuickAction(
            id = AppQuickActionId.VOICE_MEMOS,
            title = "Voice Memos",
            subtitle = "Saved post-call audio notes & recordings",
            keywords = listOf("voice", "memo", "audio", "recording", "mic"),
        ),
        AppQuickAction(
            id = AppQuickActionId.CALL_INSIGHTS,
            title = "Call Insights & Carrier Quality",
            subtitle = "Talk minutes, Dual-SIM call drops & spam trends",
            keywords = listOf("insight", "stats", "analytics", "drop", "carrier", "sim", "report", "csv", "sheets"),
        ),
        AppQuickAction(
            id = AppQuickActionId.BLOCKED_NUMBERS,
            title = "Blocked Numbers & Wildcard Rules",
            subtitle = "Manage * and ? call blocking patterns & schedules",
            keywords = listOf("block", "spam", "wildcard", "pattern", "blacklist", "telemarketer", "dnd", "140"),
        ),
        AppQuickAction(
            id = AppQuickActionId.DELIVERY_PASS,
            title = "Delivery / Ride Pass (30m)",
            subtitle = "Temporarily allow unknown delivery & ride callers",
            keywords = listOf("delivery", "ride", "pass", "swiggy", "zomato", "uber", "ola", "amazon", "courier", "unknown"),
        ),
        AppQuickAction(
            id = AppQuickActionId.RECEIVE_UPI_QR,
            title = "Receive UPI QR",
            subtitle = "Show your offline UPI QR code to receive payment",
            keywords = listOf("qr", "receive", "upi", "scan", "collect"),
        ),
        AppQuickAction(
            id = AppQuickActionId.HELPLINES_IVR,
            title = "Helplines & IVR Directory",
            subtitle = "Offline toll-free 1800 numbers & DTMF shortcuts",
            keywords = listOf("helpline", "ivr", "1800", "bank", "support", "customer care", "toll free"),
        ),
        AppQuickAction(
            id = AppQuickActionId.LENS_SCAN,
            title = "Scan with Google Lens",
            subtitle = "Scan business cards, numbers & UPI QR codes",
            keywords = listOf("lens", "scan", "camera", "ocr", "business card", "photo"),
        ),
        AppQuickAction(
            id = AppQuickActionId.VAULT_BACKUP,
            title = "Google Drive Backup & Restore",
            subtitle = "Encrypted .myphone & .json backup to Google Drive",
            keywords = listOf("vault", "backup", "export", "restore", "import", "json", "drive", "google", "myphone"),
        ),
        AppQuickAction(
            id = AppQuickActionId.SETTINGS,
            title = "Settings & Privacy",
            subtitle = "Flash alert, vibration, auto-mute, biometric lock & theme",
            keywords = listOf(
                "settings", "flash", "vibrate", "vibration", "ringtone", "biometric", "fingerprint",
                "mute", "speaker", "theme", "dark", "quiet", "work sim", "speed dial", "voicemail",
                "whisper", "my card", "vip", "calendar",
            ),
        ),
        AppQuickAction(
            id = AppQuickActionId.CALL_HISTORY,
            title = "Call History",
            subtitle = "View full recent call log",
            keywords = listOf("history", "recents", "call log"),
        ),
        AppQuickAction(
            id = AppQuickActionId.DAILY_DIGEST,
            title = "End-of-Day Follow-Up Digest",
            subtitle = "Review unreturned missed calls, due callbacks & talking points",
            keywords = listOf("digest", "summary", "end of day", "eod", "follow up", "followup", "pending", "debt"),
        ),
        AppQuickAction(
            id = AppQuickActionId.SAFE_EXIT_CALL,
            title = "Safe Exit / Fake Incoming Call",
            subtitle = "Schedule a discreet simulated incoming call in 30s, 1m, or 2m",
            keywords = listOf("safe exit", "fake call", "fake", "exit", "escape", "excuse", "simulate", "meeting exit"),
        ),
        AppQuickAction(
            id = AppQuickActionId.REPORT_GITHUB_ISSUE,
            title = "Report an Issue on GitHub",
            subtitle = "File a bug report or feature request with redacted screenshots",
            keywords = listOf("bug", "issue", "github", "report", "feedback", "crash", "feature", "screenshot"),
        ),
    )

    fun matchQuickActions(query: String, limit: Int = 6): List<AppQuickAction> {
        val trimmed = query.trim().lowercase(Locale.ROOT)
        if (trimmed.length < 2) return emptyList()
        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()

        return allQuickActions
            .mapNotNull { action ->
                val titleLower = action.title.lowercase(Locale.ROOT)
                val subtitleLower = action.subtitle.lowercase(Locale.ROOT)
                val haystack = buildString {
                    append(titleLower)
                    append(' ')
                    append(subtitleLower)
                    action.keywords.forEach { kw ->
                        append(' ')
                        append(kw.lowercase(Locale.ROOT))
                    }
                }
                val allTokensMatch = tokens.all { token -> haystack.contains(token) }
                if (!allTokensMatch) return@mapNotNull null

                // Rank exact / prefix title & keyword matches ahead of broad subtitle hits
                val score = when {
                    titleLower.startsWith(trimmed) -> 100
                    action.keywords.any { it.equals(trimmed, ignoreCase = true) } -> 90
                    action.keywords.any { it.startsWith(trimmed, ignoreCase = true) } -> 80
                    titleLower.contains(trimmed) -> 70
                    action.keywords.any { kw -> tokens.any { t -> kw.startsWith(t, ignoreCase = true) } } -> 60
                    else -> 40
                }
                action to score
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    fun search(
        query: String,
        contacts: List<PhoneContact>,
        contactTagsByPhoneKey: Map<String, Set<String>>,
        callNotes: List<CallNote>,
        voiceMemos: List<VoiceCallNote>,
        callLogs: List<CallLogEntry>,
        payments: List<PaymentLedgerEntry>,
        defaultCountryIso: String = "IN",
        nowMillis: Long = System.currentTimeMillis(),
    ): UniversalSearchResults {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return UniversalSearchResults()
        // "missed yesterday", "calls with Rahul last week", "long calls this month": a Recents filter.
        val recentsQuery = com.myphone.dialer.domain.calllog.RecentsQueryParser.parse(trimmed, nowMillis)
        // Accent-folded, so "jose" finds "José".
        val qLower = NumberSearchMatcher.foldForTextSearch(trimmed)
        val qDigits = trimmed.filter { it.isDigit() }
        fun fold(text: String): String = NumberSearchMatcher.foldForTextSearch(text)

        fun matchesNumber(raw: String): Boolean {
            if (raw.lowercase(Locale.ROOT).contains(qLower)) return true
            // Digits match with or without the country code or leading "0".
            return qDigits.length >= 3 && NumberSearchMatcher.matches(trimmed, raw)
        }

        val matchedActions = matchQuickActions(trimmed)

        val matchedContacts = contacts.filter { contact ->
            fold(contact.displayName).contains(qLower) ||
                contact.nicknames.any { fold(it).contains(qLower) } ||
                fold(contact.email).contains(qLower) ||
                fold(contact.notes).contains(qLower) ||
                fold(contact.postalAddress.orEmpty()).contains(qLower) ||
                contact.phones.any { p -> matchesNumber(p.number) } ||
                contact.phones.any { p ->
                    val pKey = PhoneNumberNormalizer.normalizeLookupKey(p.number, defaultCountryIso)
                    contactTagsByPhoneKey[pKey].orEmpty().any { fold(it).contains(qLower) }
                }
        }.take(25)

        val matchedNotes = callNotes.filter { note ->
            fold(note.noteText).contains(qLower) ||
                matchesNumber(note.phoneNumber) ||
                contacts.any { c ->
                    fold(c.displayName).contains(qLower) &&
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
            val matchesMemoKeyword = qLower.length >= 3 && (
                "voice memo".contains(qLower) || "memo".startsWith(qLower)
                )
            matchesMemoKeyword ||
                fold(resolvedName).contains(qLower) ||
                matchesNumber(memo.normalizedNumber) ||
                fold(linkedCallNote).contains(qLower)
        }.take(20)

        val matchedRecents = if (recentsQuery != null) {
            com.myphone.dialer.domain.calllog.RecentsQueryParser.filter(recentsQuery, callLogs).take(50)
        } else {
            callLogs.filter { entry ->
                fold(entry.cachedName.orEmpty()).contains(qLower) ||
                    fold(entry.note.orEmpty()).contains(qLower) ||
                    fold(entry.blockReasonLabel.orEmpty()).contains(qLower) ||
                    matchesNumber(entry.number)
            }.take(20)
        }

        val matchedPayments = payments.filter { p ->
            fold(p.displayName).contains(qLower) ||
                fold(p.note).contains(qLower) ||
                fold(p.upiAppLabel).contains(qLower) ||
                fold(p.formattedAmount()).contains(qLower) ||
                fold(p.amountText).contains(qLower) ||
                matchesNumber(p.rawNumber.ifBlank { p.phoneKey })
        }.take(20)

        return UniversalSearchResults(
            actions = matchedActions,
            contacts = matchedContacts,
            callNotes = matchedNotes,
            voiceMemos = matchedVoiceMemos,
            recentCalls = matchedRecents,
            recentCallsFilterSummary = recentsQuery?.summary,
            payments = matchedPayments,
        )
    }
}
