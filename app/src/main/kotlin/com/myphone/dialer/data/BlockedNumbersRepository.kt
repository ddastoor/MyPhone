package com.myphone.dialer.data

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.BlockedNumberContract
import android.telecom.Connection
import android.telecom.TelecomManager
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.PatternValidationResult
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.blocking.WildcardPhoneMatcher
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.spam.RecentCallSignal
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamProtectionEngine
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.telecom.DefaultDialerHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import com.myphone.dialer.system.runCatchingLogged

data class BlockedCallLog(
    val id: Long,
    val rawNumber: String,
    val normalizedNumber: String,
    val matchedRuleId: Long?,
    val matchedPattern: String?,
    val reason: BlockReason,
    val timestampMillis: Long,
)

sealed interface AddRuleResult {
    data class Success(val rule: BlockRule, val warningMessage: String? = null) : AddRuleResult
    data class ValidationError(val message: String) : AddRuleResult
    data class Duplicate(val existingRule: BlockRule) : AddRuleResult
}

@Serializable
data class ExportedRuleDto(
    val rawPattern: String,
    val label: String = "",
    val enabled: Boolean = true,
    // Kept so a "block for 1 hour" rule stays temporary after export and re-import.
    val createdAtMillis: Long? = null,
    val expiresAtMillis: Long? = null,
)

@Serializable
data class ExportedRulesPayload(
    val version: Int = 1,
    val rules: List<ExportedRuleDto>,
)

class BlockedNumbersRepository(
    private val context: Context,
    private val dbHelper: AppDatabaseHelper,
    private val settingsRepository: SettingsRepository,
    private val spamReputationRepository: SpamReputationRepository? = null,
    private val contactTagsRepository: ContactTagsRepository? = null,
    private val tempAllowlistRepository: TempAllowlistRepository? = null,
    /** True for an unsaved number written in one of today's own calendar events (an expected call). */
    private val expectedCallLookup: ((rawNumber: String?) -> Boolean)? = null,
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _rules = MutableStateFlow<List<BlockRule>>(emptyList())
    val rulesFlow: StateFlow<List<BlockRule>> = _rules.asStateFlow()

    private val _blockedLogs = MutableStateFlow<List<BlockedCallLog>>(emptyList())
    val blockedLogsFlow: StateFlow<List<BlockedCallLog>> = _blockedLogs.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _rules.value = readRulesFromDb()
        _blockedLogs.value = readBlockedLogsFromDb()
    }

    // Every write in this class ends in refresh() (batch imports refresh once at the end), so the
    // published lists are current: answering from them keeps call screening and screens that draw
    // block state off the database.
    fun getRulesSnapshot(): List<BlockRule> = _rules.value

    fun getBlockedLogsSnapshot(): List<BlockedCallLog> = _blockedLogs.value

    fun addRule(
        rawPattern: String,
        label: String = "",
        enabled: Boolean = true,
        createdAtMillis: Long = System.currentTimeMillis(),
        expiresAtMillis: Long? = null,
    ): AddRuleResult = addRuleInternal(rawPattern, label, enabled, createdAtMillis, expiresAtMillis, refreshAfter = true)

    /** [refreshAfter] = false lets bulk imports publish the rule list once at the end instead of per rule. */
    private fun addRuleInternal(
        rawPattern: String,
        label: String,
        enabled: Boolean,
        createdAtMillis: Long,
        expiresAtMillis: Long?,
        refreshAfter: Boolean,
    ): AddRuleResult {
        val validation = WildcardPhoneMatcher.validateAndNormalizePattern(rawPattern)
        if (validation is PatternValidationResult.Invalid) {
            return AddRuleResult.ValidationError(validation.errorMessage)
        }
        val valid = validation as PatternValidationResult.Valid

        val existing = findRuleByNormalizedPattern(valid.normalizedPattern)
        if (existing != null) {
            // Expiry is judged against the real clock: a Vault restore passes the backup's old createdAt.
            val isExpired = existing.expiresAtMillis != null && existing.expiresAtMillis <= System.currentTimeMillis()
            // A permanent (or longer) block requested over an active temporary one must extend it;
            // otherwise it is reported as a duplicate and calls get through once the temp rule expires.
            val extendsExpiry = existing.expiresAtMillis != null &&
                (expiresAtMillis == null || expiresAtMillis > existing.expiresAtMillis)
            if (enabled && (!existing.enabled || isExpired || extendsExpiry)) {
                val db = dbHelper.writableDatabase
                val effectiveLabel = label.trim().ifEmpty { existing.label }
                val values = ContentValues().apply {
                    put("raw_pattern", rawPattern.trim())
                    put("normalized_pattern", valid.normalizedPattern)
                    put("kind", valid.kind.name)
                    put("label", effectiveLabel)
                    put("enabled", if (enabled) 1 else 0)
                    if (expiresAtMillis != null) {
                        put("expires_at_millis", expiresAtMillis)
                    } else {
                        putNull("expires_at_millis")
                    }
                }
                db.update(
                    AppDatabaseHelper.TABLE_BLOCK_RULES,
                    values,
                    "id = ?",
                    arrayOf(existing.id.toString()),
                )
                if (valid.kind == RuleKind.EXACT) {
                    val shouldBlockInSystem = shouldSyncExactToSystem(
                        normalizedNumber = valid.normalizedPattern,
                        enabled = enabled,
                        expiresAtMillis = expiresAtMillis,
                    )
                    syncExactNumberToSystem(valid.normalizedPattern, block = shouldBlockInSystem)
                }
                if (refreshAfter) refresh()
                val reactivated = findRuleById(existing.id) ?: existing.copy(
                    rawPattern = rawPattern.trim(),
                    normalizedPattern = valid.normalizedPattern,
                    kind = valid.kind,
                    label = effectiveLabel,
                    enabled = enabled,
                    expiresAtMillis = expiresAtMillis,
                )
                return AddRuleResult.Success(reactivated, valid.warningMessage)
            }
            return AddRuleResult.Duplicate(existing)
        }

        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("raw_pattern", rawPattern.trim())
            put("normalized_pattern", valid.normalizedPattern)
            put("kind", valid.kind.name)
            put("label", label.trim())
            put("enabled", if (enabled) 1 else 0)
            put("match_count", 0)
            put("created_at_millis", createdAtMillis)
            if (expiresAtMillis != null) {
                put("expires_at_millis", expiresAtMillis)
            } else {
                putNull("expires_at_millis")
            }
        }
        val newId = db.insert(AppDatabaseHelper.TABLE_BLOCK_RULES, null, values)
        if (newId <= 0L) {
            return AddRuleResult.ValidationError("Failed to save blocking rule.")
        }

        val createdRule = BlockRule(
            id = newId,
            rawPattern = rawPattern.trim(),
            normalizedPattern = valid.normalizedPattern,
            kind = valid.kind,
            label = label.trim(),
            enabled = enabled,
            matchCount = 0,
            createdAtMillis = createdAtMillis,
            expiresAtMillis = expiresAtMillis,
        )

        if (enabled && valid.kind == RuleKind.EXACT) {
            val shouldBlockInSystem = shouldSyncExactToSystem(
                normalizedNumber = valid.normalizedPattern,
                enabled = true,
                expiresAtMillis = expiresAtMillis,
            )
            syncExactNumberToSystem(valid.normalizedPattern, block = shouldBlockInSystem)
        }

        if (refreshAfter) refresh()
        return AddRuleResult.Success(createdRule, valid.warningMessage)
    }

    fun updateRule(
        ruleId: Long,
        rawPattern: String,
        label: String,
        enabled: Boolean,
        expiresAtMillis: Long? = null,
    ): AddRuleResult {
        val validation = WildcardPhoneMatcher.validateAndNormalizePattern(rawPattern)
        if (validation is PatternValidationResult.Invalid) {
            return AddRuleResult.ValidationError(validation.errorMessage)
        }
        val valid = validation as PatternValidationResult.Valid

        val previous = findRuleById(ruleId)
        val duplicate = findRuleByNormalizedPattern(valid.normalizedPattern)
        if (duplicate != null && duplicate.id != ruleId) {
            return AddRuleResult.Duplicate(duplicate)
        }

        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("raw_pattern", rawPattern.trim())
            put("normalized_pattern", valid.normalizedPattern)
            put("kind", valid.kind.name)
            put("label", label.trim())
            put("enabled", if (enabled) 1 else 0)
            if (expiresAtMillis != null) {
                put("expires_at_millis", expiresAtMillis)
            } else {
                putNull("expires_at_millis")
            }
        }
        db.update(
            AppDatabaseHelper.TABLE_BLOCK_RULES,
            values,
            "id = ?",
            arrayOf(ruleId.toString()),
        )

        if (previous != null && previous.kind == RuleKind.EXACT) {
            val patternChanged = previous.normalizedPattern != valid.normalizedPattern || valid.kind != RuleKind.EXACT
            if (patternChanged || !enabled) {
                syncExactNumberToSystem(previous.normalizedPattern, block = false)
            }
        }
        if (valid.kind == RuleKind.EXACT) {
            val shouldBlockInSystem = shouldSyncExactToSystem(
                normalizedNumber = valid.normalizedPattern,
                enabled = enabled,
                expiresAtMillis = expiresAtMillis,
            )
            syncExactNumberToSystem(valid.normalizedPattern, block = shouldBlockInSystem)
        }

        refresh()
        val updated = findRuleById(ruleId) ?: return AddRuleResult.ValidationError("Rule not found.")
        return AddRuleResult.Success(updated, valid.warningMessage)
    }

    fun setRuleEnabled(ruleId: Long, enabled: Boolean) {
        val existing = findRuleById(ruleId) ?: return
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("enabled", if (enabled) 1 else 0)
        }
        db.update(
            AppDatabaseHelper.TABLE_BLOCK_RULES,
            values,
            "id = ?",
            arrayOf(ruleId.toString()),
        )
        if (existing.kind == RuleKind.EXACT) {
            val shouldBlockInSystem = shouldSyncExactToSystem(
                normalizedNumber = existing.normalizedPattern,
                enabled = enabled,
                expiresAtMillis = existing.expiresAtMillis,
            )
            syncExactNumberToSystem(existing.normalizedPattern, block = shouldBlockInSystem)
        }
        refresh()
    }

    fun deleteRule(ruleId: Long) {
        val existing = findRuleById(ruleId)
        val db = dbHelper.writableDatabase
        db.delete(AppDatabaseHelper.TABLE_BLOCK_RULES, "id = ?", arrayOf(ruleId.toString()))
        if (existing != null && existing.kind == RuleKind.EXACT) {
            syncExactNumberToSystem(existing.normalizedPattern, block = false)
        }
        refresh()
    }

    /** Removes every rule (and its copy in Android's block list) and publishes the change once. */
    fun deleteAllRules() {
        val rules = readRulesFromDb()
        dbHelper.writableDatabase.delete(AppDatabaseHelper.TABLE_BLOCK_RULES, null, null)
        rules.filter { it.kind == RuleKind.EXACT }.forEach { rule ->
            syncExactNumberToSystem(rule.normalizedPattern, block = false)
        }
        refresh()
    }

    fun unblockExactNumber(rawNumber: String): List<Long> {
        val normalized = PhoneNumberNormalizer.normalizeForExactComparison(rawNumber)
        val defaultCountryIso = settingsRepository.resolveDefaultCountryIso()
        if (normalized.isEmpty()) return emptyList()
        val matchingRules = getRulesSnapshot().filter { rule ->
            rule.kind == RuleKind.EXACT && (
                rule.normalizedPattern == normalized ||
                    rule.normalizedPattern.removePrefix("+") == normalized.removePrefix("+") ||
                    WildcardPhoneMatcher.matchesNormalizedPattern(
                        normalizedPattern = rule.normalizedPattern,
                        rawIncoming = rawNumber,
                        defaultCountryIso = defaultCountryIso,
                        homeCountryIso = settingsRepository.resolveSimOrOverrideCountryIso(),
                    )
                )
        }
        val db = dbHelper.writableDatabase
        matchingRules.forEach { rule ->
            db.delete(
                AppDatabaseHelper.TABLE_BLOCK_RULES,
                "id = ?",
                arrayOf(rule.id.toString()),
            )
            syncExactNumberToSystem(rule.normalizedPattern, block = false)
        }
        if (matchingRules.isEmpty()) {
            db.delete(
                AppDatabaseHelper.TABLE_BLOCK_RULES,
                "normalized_pattern = ?",
                arrayOf(normalized),
            )
            syncExactNumberToSystem(normalized, block = false)
        }
        refresh()
        return matchingRules.map { it.id }
    }

    fun isExactNumberBlocked(rawNumber: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val normalized = PhoneNumberNormalizer.normalizeForExactComparison(rawNumber)
        val defaultCountryIso = settingsRepository.resolveDefaultCountryIso()
        if (normalized.isEmpty()) return false
        return getRulesSnapshot().any {
            it.enabled && it.kind == RuleKind.EXACT &&
                (it.expiresAtMillis == null || nowMillis < it.expiresAtMillis) &&
                (it.normalizedPattern == normalized ||
                    it.normalizedPattern.removePrefix("+") == normalized.removePrefix("+") ||
                    WildcardPhoneMatcher.matchesNormalizedPattern(
                        normalizedPattern = it.normalizedPattern,
                        rawIncoming = rawNumber,
                        defaultCountryIso = defaultCountryIso,
                        homeCountryIso = settingsRepository.resolveSimOrOverrideCountryIso(),
                    ))
        }
    }

    fun findMatchingActiveRuleForCall(
        rawNumber: String?,
        isKnownContact: Boolean,
        activeRules: List<BlockRule>,
        allowContactsBypassPatterns: Boolean,
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
    ): BlockRule? {
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        if (sanitized.isEmpty() || PhoneNumberNormalizer.isEmergencyNumber(rawNumber)) return null
        val homeIso = settingsRepository.resolveSimOrOverrideCountryIso()
        for (rule in activeRules) {
            if (rule.kind == RuleKind.EXACT &&
                WildcardPhoneMatcher.matchesNormalizedPattern(rule.normalizedPattern, rawNumber, defaultCountryIso, homeIso)
            ) {
                return rule
            }
        }
        if (!(isKnownContact && allowContactsBypassPatterns)) {
            for (rule in activeRules) {
                if (rule.kind == RuleKind.WILDCARD &&
                    WildcardPhoneMatcher.matchesNormalizedPattern(rule.normalizedPattern, rawNumber, defaultCountryIso, homeIso)
                ) {
                    return rule
                }
            }
        }
        return null
    }

    /**
     * Retroactively logs existing incoming/missed/rejected/voicemail calls matching a newly added,
     * re-enabled, or updated rule into [AppDatabaseHelper.TABLE_BLOCKED_LOGS] without duplicating
     * entries or blocking outgoing calls.
     */
    fun applyRuleToHistoricalIncomingCalls(
        rule: BlockRule,
        candidateCalls: List<CallLogEntry>,
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
        allowContactsBypassPatterns: Boolean = settingsRepository.currentSettings.allowContactsBypassPatterns,
    ): Int {
        if (!rule.enabled) return 0
        val nowMillis = System.currentTimeMillis()
        if (rule.expiresAtMillis != null && rule.expiresAtMillis <= nowMillis) return 0

        val matchingEntries = candidateCalls.filter { entry ->
            entry.type in RETROACTIVE_INCOMING_TYPES &&
                findMatchingActiveRuleForCall(
                    rawNumber = entry.number,
                    isKnownContact = entry.isKnownContact,
                    activeRules = listOf(rule),
                    allowContactsBypassPatterns = allowContactsBypassPatterns,
                    defaultCountryIso = defaultCountryIso,
                ) != null
        }
        if (matchingEntries.isEmpty()) return 0

        val existingBlocked = getBlockedLogsSnapshot()
        val insertedPairs = mutableListOf<Pair<String, Long>>()
        var insertedCount = 0
        val reason = if (rule.kind == RuleKind.EXACT) BlockReason.EXACT_RULE else BlockReason.WILDCARD_PATTERN
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            for (entry in matchingEntries) {
                val alreadyLogged = existingBlocked.any { blk ->
                    kotlin.math.abs(blk.timestampMillis - entry.timestampMillis) <= 5_000L &&
                        PhoneNumberNormalizer.numbersMatch(blk.rawNumber, entry.number, defaultCountryIso)
                } || insertedPairs.any { (num, ts) ->
                    kotlin.math.abs(ts - entry.timestampMillis) <= 5_000L &&
                        PhoneNumberNormalizer.numbersMatch(num, entry.number, defaultCountryIso)
                }
                if (alreadyLogged) continue

                val displayRaw = entry.number.trim().ifEmpty { "Unknown / Private" }
                val normalized = PhoneNumberNormalizer.sanitizeIncomingHandle(entry.number)
                val values = ContentValues().apply {
                    put("raw_number", displayRaw)
                    put("normalized_number", normalized)
                    if (rule.id > 0L) {
                        put("matched_rule_id", rule.id)
                    } else {
                        putNull("matched_rule_id")
                    }
                    put("matched_pattern", rule.rawPattern)
                    put("reason", reason.name)
                    put("timestamp_millis", entry.timestampMillis)
                }
                db.insert(AppDatabaseHelper.TABLE_BLOCKED_LOGS, null, values)
                insertedPairs.add(displayRaw to entry.timestampMillis)
                insertedCount++
            }
            if (insertedCount > 0 && rule.id > 0L) {
                db.execSQL(
                    "UPDATE ${AppDatabaseHelper.TABLE_BLOCK_RULES} SET match_count = match_count + ? WHERE id = ?",
                    arrayOf<Any>(insertedCount, rule.id),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (insertedCount > 0) {
            refresh()
        }
        return insertedCount
    }

    /**
     * Removes retroactively-generated [TABLE_BLOCKED_LOGS] entries associated with disabled/deleted/
     * unblocked rules when the underlying incoming call still exists in call history.
     */
    fun pruneRetroactiveBlockedLogs(
        ruleIds: Collection<Long>,
        rawIncomingCalls: List<CallLogEntry>,
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
    ) {
        if (ruleIds.isEmpty()) return
        val ruleIdSet = ruleIds.toSet()
        val incomingCandidates = rawIncomingCalls.filter { it.type in RETROACTIVE_INCOMING_TYPES }
        if (incomingCandidates.isEmpty()) return

        val logsToDelete = getBlockedLogsSnapshot().filter { log ->
            val matchedId = log.matchedRuleId ?: return@filter false
            matchedId in ruleIdSet && incomingCandidates.any { entry ->
                kotlin.math.abs(log.timestampMillis - entry.timestampMillis) <= 5_000L &&
                    PhoneNumberNormalizer.numbersMatch(log.rawNumber, entry.number, defaultCountryIso)
            }
        }
        if (logsToDelete.isEmpty()) return

        val removedByRule = logsToDelete.groupingBy { it.matchedRuleId }.eachCount()
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            logsToDelete.forEach { log ->
                db.delete(AppDatabaseHelper.TABLE_BLOCKED_LOGS, "id = ?", arrayOf(log.id.toString()))
            }
            removedByRule.forEach { (ruleId, count) ->
                if (ruleId != null && count > 0) {
                    db.execSQL(
                        "UPDATE ${AppDatabaseHelper.TABLE_BLOCK_RULES} SET match_count = MAX(0, match_count - ?) WHERE id = ?",
                        arrayOf<Any>(count, ruleId),
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refresh()
    }

    fun recordBlockedCall(
        rawNumber: String?,
        decision: BlockDecision.Blocked,
        timestampMillis: Long = System.currentTimeMillis(),
    ) {
        val displayRaw = rawNumber?.trim().orEmpty().ifEmpty { "Unknown / Private" }
        val normalized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                put("raw_number", displayRaw)
                put("normalized_number", normalized)
                if (decision.matchedRule != null) {
                    put("matched_rule_id", decision.matchedRule.id)
                    put("matched_pattern", decision.matchedRule.rawPattern)
                } else {
                    putNull("matched_rule_id")
                    putNull("matched_pattern")
                }
                put("reason", decision.reason.name)
                put("timestamp_millis", timestampMillis)
            }
            db.insert(AppDatabaseHelper.TABLE_BLOCKED_LOGS, null, values)

            if (decision.matchedRule != null && decision.matchedRule.id > 0L) {
                db.execSQL(
                    "UPDATE ${AppDatabaseHelper.TABLE_BLOCK_RULES} SET match_count = match_count + 1 WHERE id = ?",
                    arrayOf(decision.matchedRule.id),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refresh()
    }

    fun deleteBlockedLog(logId: Long) {
        val db = dbHelper.writableDatabase
        db.delete(AppDatabaseHelper.TABLE_BLOCKED_LOGS, "id = ?", arrayOf(logId.toString()))
        refresh()
    }

    fun clearBlockedLogs() {
        val db = dbHelper.writableDatabase
        db.delete(AppDatabaseHelper.TABLE_BLOCKED_LOGS, null, null)
        refresh()
    }

    fun wasRecentlyBlocked(rawNumber: String?, windowMillis: Long = 15_000L): Boolean {
        val normalized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        val defaultCountryIso = settingsRepository.resolveDefaultCountryIso()
        val cutoff = System.currentTimeMillis() - windowMillis
        if (normalized.isEmpty()) {
            return getBlockedLogsSnapshot().any {
                it.timestampMillis >= cutoff &&
                    it.reason == BlockReason.UNKNOWN_OR_PRIVATE &&
                    it.normalizedNumber.isEmpty()
            }
        }
        return getBlockedLogsSnapshot().any {
            it.timestampMillis >= cutoff && (
                it.normalizedNumber == normalized ||
                    PhoneNumberNormalizer.numbersMatch(it.rawNumber, rawNumber, defaultCountryIso)
                )
        }
    }

    fun isRecentRepeatCaller(
        rawNumber: String?,
        nowMillis: Long = System.currentTimeMillis(),
        windowMillis: Long = CallBlockingEvaluator.REPEAT_CALLER_WINDOW_MILLIS,
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
    ): Boolean {
        val cutoff = nowMillis - windowMillis
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)

        // 1. Check blocked_call_logs (excluding EXACT_RULE)
        val recentBlockedMatch = getBlockedLogsSnapshot().any { log ->
            log.timestampMillis >= cutoff &&
                log.timestampMillis <= nowMillis &&
                log.reason != BlockReason.EXACT_RULE &&
                if (sanitized.isEmpty()) {
                    log.reason == BlockReason.UNKNOWN_OR_PRIVATE && log.normalizedNumber.isEmpty()
                } else {
                    PhoneNumberNormalizer.numbersMatch(log.rawNumber, rawNumber, defaultCountryIso) ||
                        PhoneNumberNormalizer.numbersMatch(log.normalizedNumber, sanitized, defaultCountryIso)
                }
        }
        if (recentBlockedMatch) return true

        if (sanitized.isEmpty()) return false

        // 2. Check local_call_logs (MISSED / REJECTED)
        val db = dbHelper.readableDatabase
        val localHit = runCatchingLogged {
            db.rawQuery(
                """
                SELECT number FROM ${AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS}
                WHERE timestamp_millis >= ? AND timestamp_millis <= ?
                  AND call_type IN ('MISSED', 'REJECTED')
                """.trimIndent(),
                arrayOf(cutoff.toString(), nowMillis.toString()),
            ).use { cursor ->
                var matched = false
                while (cursor.moveToNext()) {
                    if (PhoneNumberNormalizer.numbersMatch(cursor.getString(0), rawNumber, defaultCountryIso)) {
                        matched = true
                        break
                    }
                }
                matched
            }
        }.getOrDefault(false)
        if (localHit) return true

        // 3. Check system CallLog.Calls when READ_CALL_LOG is granted
        val hasReadCallLog = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CALL_LOG,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasReadCallLog) return false

        return runCatchingLogged {
            val selection = "${android.provider.CallLog.Calls.DATE} >= ? AND " +
                "${android.provider.CallLog.Calls.DATE} <= ? AND " +
                "${android.provider.CallLog.Calls.TYPE} IN (?, ?)"
            val args = arrayOf(
                cutoff.toString(),
                nowMillis.toString(),
                android.provider.CallLog.Calls.MISSED_TYPE.toString(),
                android.provider.CallLog.Calls.REJECTED_TYPE.toString(),
            )
            context.contentResolver.query(
                android.provider.CallLog.Calls.CONTENT_URI,
                arrayOf(android.provider.CallLog.Calls.NUMBER),
                selection,
                args,
                "${android.provider.CallLog.Calls.DATE} DESC",
            )?.use { cursor ->
                var matched = false
                while (cursor.moveToNext()) {
                    if (PhoneNumberNormalizer.numbersMatch(cursor.getString(0), rawNumber, defaultCountryIso)) {
                        matched = true
                        break
                    }
                }
                matched
            } ?: false
        }.getOrDefault(false)
    }

    fun evaluateIncomingNumber(
        rawNumber: String?,
        isSavedContact: Boolean = false,
        presentation: Int = TelecomManager.PRESENTATION_ALLOWED,
        verificationStatus: Int = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
        currentMinuteOfDay: Int? = null,
        nowMillis: Long = System.currentTimeMillis(),
        isVipContact: Boolean? = null,
    ): BlockDecision = evaluateIncomingWithSpam(
        rawNumber = rawNumber,
        isSavedContact = isSavedContact,
        presentation = presentation,
        verificationStatus = verificationStatus,
        defaultCountryIso = defaultCountryIso,
        currentMinuteOfDay = currentMinuteOfDay,
        nowMillis = nowMillis,
        isVipContact = isVipContact,
    ).first

    fun evaluateIncomingWithSpam(
        rawNumber: String?,
        isSavedContact: Boolean = false,
        presentation: Int = TelecomManager.PRESENTATION_ALLOWED,
        verificationStatus: Int = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        defaultCountryIso: String = settingsRepository.resolveDefaultCountryIso(),
        currentMinuteOfDay: Int? = null,
        nowMillis: Long = System.currentTimeMillis(),
        isVipContact: Boolean? = null,
    ): Pair<BlockDecision, SpamAssessment> {
        val appSettings = settingsRepository.readSnapshotBlocking()
        val blockingSettings = appSettings.toBlockingSettings(nowMillis)
        val rules = getRulesSnapshot()
        val isRepeatRecent = if (blockingSettings.allowRepeatCallerBreakthrough) {
            isRecentRepeatCaller(
                rawNumber = rawNumber,
                nowMillis = nowMillis,
                defaultCountryIso = defaultCountryIso,
            )
        } else {
            false
        }

        val reputationRecord = spamReputationRepository?.getRecordForNumber(rawNumber, defaultCountryIso)
        val rawSpamAssessment = if (appSettings.showCallerAndSpamId || reputationRecord != null) {
            val recentSignals = collectRecentCallSignals(nowMillis)
            if (appSettings.showCallerAndSpamId) {
                SpamProtectionEngine.assess(
                    rawNumber = rawNumber,
                    isSavedContact = isSavedContact,
                    presentation = presentation,
                    verificationStatus = verificationStatus,
                    defaultCountryIso = defaultCountryIso,
                    reputationRecord = reputationRecord,
                    recentCalls = recentSignals,
                    strictTelemarketerScreening = appSettings.strictTelemarketerScreening,
                    nowMillis = nowMillis,
                )
            } else if (reputationRecord?.verdict == SpamVerdict.USER_REPORTED_SPAM ||
                reputationRecord?.verdict == SpamVerdict.VERIFIED_SAFE
            ) {
                SpamProtectionEngine.assess(
                    rawNumber = rawNumber,
                    isSavedContact = isSavedContact,
                    presentation = presentation,
                    verificationStatus = verificationStatus,
                    defaultCountryIso = defaultCountryIso,
                    reputationRecord = reputationRecord,
                    strictTelemarketerScreening = appSettings.strictTelemarketerScreening,
                    nowMillis = nowMillis,
                )
            } else {
                SpamAssessment()
            }
        } else {
            SpamAssessment()
        }

        // Your own calendar says you're expecting this number today: not "suspected spam" (numbers you
        // reported yourself stay spam). Looked up only for unsaved numbers already scored as spam.
        val spamAssessment = if (rawSpamAssessment.isSpam &&
            !isSavedContact &&
            rawSpamAssessment.verdict != SpamVerdict.USER_REPORTED_SPAM &&
            // A failed carrier caller-ID check means the number may be spoofed: keep the warning.
            verificationStatus != Connection.VERIFICATION_STATUS_FAILED &&
            runCatchingLogged { expectedCallLookup?.invoke(rawNumber) == true }.getOrDefault(false)
        ) {
            SpamAssessment(reasons = listOf(EXPECTED_FROM_CALENDAR_REASON))
        } else {
            rawSpamAssessment
        }

        val resolvedVip = isVipContact ?: (contactTagsRepository?.isVipNumber(rawNumber, defaultCountryIso) == true)
        val isTempAllowlisted = tempAllowlistRepository?.findActiveMatch(
            rawNumber = rawNumber,
            defaultCountryIso = defaultCountryIso,
            nowMillis = nowMillis,
        ) != null

        val decision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = rawNumber,
                isIncoming = true,
                presentation = presentation,
                verificationStatus = verificationStatus,
                isSavedContact = isSavedContact,
                isEmergency = PhoneNumberNormalizer.isEmergencyNumber(rawNumber),
                defaultCountryIso = defaultCountryIso,
                homeCountryIso = settingsRepository.resolveSimOrOverrideCountryIso(),
                isRepeatCallerRecent = isRepeatRecent,
                spamAssessment = spamAssessment,
                isVipContact = resolvedVip,
                isTempAllowlisted = isTempAllowlisted,
            ),
            rules = rules,
            settings = blockingSettings,
            currentMinuteOfDay = currentMinuteOfDay,
            nowMillis = nowMillis,
        )
        return decision to spamAssessment
    }

    private fun collectRecentCallSignals(nowMillis: Long): List<RecentCallSignal> {
        val cutoff = nowMillis - 24L * 60L * 60L * 1000L
        val signals = mutableListOf<RecentCallSignal>()
        runCatchingLogged {
            val db = dbHelper.readableDatabase
            db.rawQuery(
                """
                SELECT number, timestamp_millis, duration_seconds, call_type
                FROM ${AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS}
                WHERE timestamp_millis >= ? AND timestamp_millis <= ?
                ORDER BY timestamp_millis DESC
                LIMIT 200
                """.trimIndent(),
                arrayOf(cutoff.toString(), nowMillis.toString()),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val callType = cursor.getString(3)
                    signals.add(
                        RecentCallSignal(
                            number = cursor.getString(0),
                            timestampMillis = cursor.getLong(1),
                            durationSeconds = cursor.getLong(2),
                            isMissedOrRejectedOrBlocked = callType in setOf("MISSED", "REJECTED", "BLOCKED"),
                        )
                    )
                }
            }
        }
        runCatchingLogged {
            for (blocked in getBlockedLogsSnapshot()) {
                if (blocked.timestampMillis in cutoff..nowMillis) {
                    signals.add(
                        RecentCallSignal(
                            number = blocked.rawNumber,
                            timestampMillis = blocked.timestampMillis,
                            durationSeconds = 0L,
                            isMissedOrRejectedOrBlocked = true,
                        )
                    )
                }
            }
        }
        return signals
    }

    private fun encodeExportPayload(rules: List<BlockRule>): String {
        val payload = ExportedRulesPayload(
            version = 1,
            rules = rules.map {
                ExportedRuleDto(
                    rawPattern = it.rawPattern,
                    label = it.label,
                    enabled = it.enabled,
                    createdAtMillis = it.createdAtMillis,
                    expiresAtMillis = it.expiresAtMillis,
                )
            },
        )
        return json.encodeToString(payload)
    }

    /** Rules worth exporting: expired temporary blocks are left out so they cannot come back. */
    private fun exportableRules(nowMillis: Long = System.currentTimeMillis()): List<BlockRule> =
        getRulesSnapshot().filter { it.expiresAtMillis == null || it.expiresAtMillis > nowMillis }

    fun exportRulesJson(): String = encodeExportPayload(exportableRules())

    fun exportRulesToStream(outputStream: OutputStream): Int {
        val rules = exportableRules()
        val encoded = encodeExportPayload(rules).toByteArray(Charsets.UTF_8)
        outputStream.write(encoded)
        outputStream.flush()
        return rules.size
    }

    fun exportRulesToFile(file: File): Result<Int> = runCatchingLogged {
        file.parentFile?.mkdirs()
        FileOutputStream(file, false).use { stream ->
            exportRulesToStream(stream)
        }
    }

    fun exportRulesToUri(contentResolver: ContentResolver, uri: Uri): Result<Int> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path ?: return Result.failure(FileNotFoundException("Invalid file URI"))
            return exportRulesToFile(File(path))
        }
        return runCatchingLogged {
            val stream = runCatchingLogged { contentResolver.openOutputStream(uri, "wt") }
                .recoverCatching { contentResolver.openOutputStream(uri, "w") }
                .recoverCatching { contentResolver.openOutputStream(uri) }
                .getOrNull()
                ?: throw IOException("Unable to open destination file for writing")
            stream.use { exportRulesToStream(it) }
        }
    }

    fun importRulesJson(jsonString: String): ImportResult {
        val payload = runCatchingLogged {
            json.decodeFromString<ExportedRulesPayload>(jsonString)
        }.getOrElse {
            return ImportResult(imported = 0, skippedDuplicates = 0, invalid = 1)
        }
        return applyImportedPayload(payload)
    }

    fun importRulesFromStream(inputStream: InputStream): Result<ImportResult> {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var totalBytes = 0
        while (true) {
            val read = inputStream.read(buffer)
            if (read < 0) break
            totalBytes += read
            if (totalBytes > MAX_IMPORT_BYTES) {
                return Result.failure(IllegalArgumentException("Selected file is too large (max 5 MB)"))
            }
            out.write(buffer, 0, read)
        }

        val text = out.toString(Charsets.UTF_8.name())
            .removePrefix("\uFEFF")
            .trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("Selected file is empty"))
        }

        val payload = runCatchingLogged {
            json.decodeFromString<ExportedRulesPayload>(text)
        }.getOrElse { e ->
            return Result.failure(IllegalArgumentException("Invalid rules file format (expected JSON)", e))
        }
        return Result.success(applyImportedPayload(payload))
    }

    fun importRulesFromFile(file: File): Result<ImportResult> {
        if (!file.exists() || !file.isFile) {
            return Result.failure(FileNotFoundException("Rules file not found"))
        }
        return runCatchingLogged {
            FileInputStream(file).use { stream ->
                importRulesFromStream(stream)
            }
        }.fold(
            onSuccess = { it },
            onFailure = { Result.failure(it) },
        )
    }

    fun importRulesFromUri(contentResolver: ContentResolver, uri: Uri): Result<ImportResult> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path ?: return Result.failure(FileNotFoundException("Invalid file URI"))
            return importRulesFromFile(File(path))
        }
        val stream = runCatchingLogged { contentResolver.openInputStream(uri) }.getOrElse {
            return Result.failure(it)
        } ?: return Result.failure(IOException("Unable to open selected file for reading"))

        return runCatchingLogged {
            stream.use { importRulesFromStream(it) }
        }.fold(
            onSuccess = { it },
            onFailure = { Result.failure(it) },
        )
    }

    fun restoreRulesFromVault(
        rules: List<VaultBlockRuleDto>,
        nowMillis: Long = System.currentTimeMillis(),
    ): ImportResult {
        var imported = 0
        var skipped = 0
        var invalid = 0
        for (dto in rules) {
            if (dto.expiresAtMillis != null && dto.expiresAtMillis <= nowMillis) {
                skipped++
                continue
            }
            when (
                addRuleInternal(
                    rawPattern = dto.rawPattern,
                    label = dto.label,
                    enabled = dto.enabled,
                    createdAtMillis = dto.createdAtMillis,
                    expiresAtMillis = dto.expiresAtMillis,
                    refreshAfter = false,
                )
            ) {
                is AddRuleResult.Success -> imported++
                is AddRuleResult.Duplicate -> skipped++
                is AddRuleResult.ValidationError -> invalid++
            }
        }
        refresh()
        return ImportResult(imported = imported, skippedDuplicates = skipped, invalid = invalid)
    }

    private fun applyImportedPayload(
        payload: ExportedRulesPayload,
        nowMillis: Long = System.currentTimeMillis(),
    ): ImportResult {
        var imported = 0
        var skipped = 0
        var invalid = 0
        for (dto in payload.rules) {
            if (dto.expiresAtMillis != null && dto.expiresAtMillis <= nowMillis) {
                skipped++
                continue
            }
            val result = addRuleInternal(
                rawPattern = dto.rawPattern,
                label = dto.label,
                enabled = dto.enabled,
                createdAtMillis = dto.createdAtMillis ?: nowMillis,
                expiresAtMillis = dto.expiresAtMillis,
                refreshAfter = false,
            )
            when (result) {
                is AddRuleResult.Success -> imported++
                is AddRuleResult.Duplicate -> skipped++
                is AddRuleResult.ValidationError -> invalid++
            }
        }
        refresh()
        return ImportResult(imported = imported, skippedDuplicates = skipped, invalid = invalid)
    }

    data class ImportResult(
        val imported: Int,
        val skippedDuplicates: Int,
        val invalid: Int,
    )

    companion object {
        const val EXPECTED_FROM_CALENDAR_REASON = "Expected: in today's calendar"
        private const val SYSTEM_BLOCKS_PREFS = "system_blocked_numbers"
        private const val KEY_SYSTEM_BLOCKS_OWNED = "added_by_myphone"
        const val DEFAULT_EXPORT_FILENAME = "myphone-block-rules.json"
        const val MAX_IMPORT_BYTES = 5 * 1024 * 1024
        private val RETROACTIVE_INCOMING_TYPES = setOf(
            CallDirectionType.INCOMING,
            CallDirectionType.MISSED,
            CallDirectionType.REJECTED,
            CallDirectionType.VOICEMAIL,
        )
    }

    /**
     * Reconciles all EXACT rules with Android's system BlockedNumberContract so temporary rules,
     * scheduled blocking modes, and active Temporary VIP Passes are never bypassed at the OS layer.
     */
    fun reconcileSystemBlockedNumbers(nowMillis: Long = System.currentTimeMillis()) {
        for (rule in readRulesFromDb()) {
            if (rule.kind != RuleKind.EXACT) continue
            val shouldBlock = shouldSyncExactToSystem(
                normalizedNumber = rule.normalizedPattern,
                enabled = rule.enabled,
                expiresAtMillis = rule.expiresAtMillis,
                nowMillis = nowMillis,
            )
            syncExactNumberToSystem(rule.normalizedPattern, block = shouldBlock)
        }
    }

    internal fun shouldSyncExactToSystem(
        normalizedNumber: String,
        enabled: Boolean,
        expiresAtMillis: Long?,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!enabled) return false
        // Temporary rules must be enforced by CallScreeningService so they stop blocking on expiry.
        if (expiresAtMillis != null) return false
        val settings = settingsRepository.settingsFlow.value
        // Scheduled blocking must be evaluated dynamically by CallScreeningService, not 24/7 in OS.
        if (settings.blockingScheduleMode != com.myphone.dialer.domain.blocking.BlockingScheduleMode.STRICTLY_ALL) return false
        val defaultCountryIso = settingsRepository.resolveDefaultCountryIso()
        if (tempAllowlistRepository?.findActiveMatch(normalizedNumber, defaultCountryIso, nowMillis) != null) {
            return false
        }
        return true
    }

    /**
     * Android's blocked-numbers list is shared with Messages and the system Settings. MyPhone adds an
     * exact rule's number there (so it's blocked even before MyPhone runs) and only ever removes the
     * numbers it added itself: a number you blocked in Messages or Settings stays blocked.
     */
    private fun syncExactNumberToSystem(normalizedNumber: String, block: Boolean) {
        runCatchingLogged {
            if (!DefaultDialerHelper.isDefaultDialer(context)) return
            if (!BlockedNumberContract.canCurrentUserBlockNumbers(context)) return
            val owned = systemBlocksOwnedByMyPhone()
            if (block) {
                if (normalizedNumber in owned) {
                    if (BlockedNumberContract.isBlocked(context, normalizedNumber)) return
                } else if (BlockedNumberContract.isBlocked(context, normalizedNumber)) {
                    return // Already on the list, put there by the user or another app: not ours to manage.
                }
                val values = ContentValues().apply {
                    put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, normalizedNumber)
                }
                context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values)
                saveSystemBlocksOwned(owned + normalizedNumber)
            } else if (normalizedNumber in owned) {
                BlockedNumberContract.unblock(context, normalizedNumber)
                saveSystemBlocksOwned(owned - normalizedNumber)
            }
        }
    }

    private val ownedPrefs by lazy { context.getSharedPreferences(SYSTEM_BLOCKS_PREFS, Context.MODE_PRIVATE) }

    /**
     * Numbers MyPhone put on Android's list. Before this was tracked MyPhone added every enabled
     * exact rule there, so the first time it is read it starts from the exact rules MyPhone has.
     */
    @Synchronized
    private fun systemBlocksOwnedByMyPhone(): Set<String> {
        ownedPrefs.getStringSet(KEY_SYSTEM_BLOCKS_OWNED, null)?.let { return it.toSet() }
        val seeded = readRulesFromDb().filter { it.kind == RuleKind.EXACT }.map { it.normalizedPattern }.toSet()
        saveSystemBlocksOwned(seeded)
        return seeded
    }

    @Synchronized
    private fun saveSystemBlocksOwned(numbers: Set<String>) {
        ownedPrefs.edit().putStringSet(KEY_SYSTEM_BLOCKS_OWNED, numbers.toSet()).apply()
    }

    private fun findRuleById(id: Long): BlockRule? =
        readRulesFromDb(where = "id = ?", args = arrayOf(id.toString())).firstOrNull()

    private fun findRuleByNormalizedPattern(normalized: String): BlockRule? =
        readRulesFromDb(where = "normalized_pattern = ?", args = arrayOf(normalized)).firstOrNull()

    private fun readRulesFromDb(where: String? = null, args: Array<String>? = null): List<BlockRule> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<BlockRule>()
        val whereClause = if (where != null) "WHERE $where" else ""
        db.rawQuery(
            """
            SELECT id, raw_pattern, normalized_pattern, kind, label, enabled, match_count, created_at_millis, expires_at_millis
            FROM ${AppDatabaseHelper.TABLE_BLOCK_RULES}
            $whereClause
            ORDER BY created_at_millis DESC, id DESC
            """.trimIndent(),
            args,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val kindName = cursor.getString(3)
                val kind = RuleKind.entries.firstOrNull { it.name == kindName } ?: RuleKind.EXACT
                list.add(
                    BlockRule(
                        id = cursor.getLong(0),
                        rawPattern = cursor.getString(1),
                        normalizedPattern = cursor.getString(2),
                        kind = kind,
                        label = cursor.getString(4) ?: "",
                        enabled = cursor.getInt(5) != 0,
                        matchCount = cursor.getInt(6),
                        createdAtMillis = cursor.getLong(7),
                        expiresAtMillis = if (cursor.isNull(8)) null else cursor.getLong(8),
                    )
                )
            }
        }
        return list
    }

    private fun readBlockedLogsFromDb(): List<BlockedCallLog> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<BlockedCallLog>()
        db.rawQuery(
            """
            SELECT id, raw_number, normalized_number, matched_rule_id, matched_pattern, reason, timestamp_millis
            FROM ${AppDatabaseHelper.TABLE_BLOCKED_LOGS}
            ORDER BY timestamp_millis DESC, id DESC
            LIMIT 500
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val reasonName = cursor.getString(5)
                val reason = BlockReason.entries.firstOrNull { it.name == reasonName }
                    ?: BlockReason.WILDCARD_PATTERN
                list.add(
                    BlockedCallLog(
                        id = cursor.getLong(0),
                        rawNumber = cursor.getString(1),
                        normalizedNumber = cursor.getString(2),
                        matchedRuleId = if (cursor.isNull(3)) null else cursor.getLong(3),
                        matchedPattern = if (cursor.isNull(4)) null else cursor.getString(4),
                        reason = reason,
                        timestampMillis = cursor.getLong(6),
                    )
                )
            }
        }
        return list
    }
}
