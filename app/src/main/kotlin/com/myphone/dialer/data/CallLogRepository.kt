package com.myphone.dialer.data

import android.Manifest
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.telecom.Connection
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.spam.RecentCallSignal
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamProtectionEngine
import com.myphone.dialer.domain.spam.SpamVerdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.myphone.dialer.system.runCatchingLogged

class CallLogRepository(
    private val context: Context,
    private val dbHelper: AppDatabaseHelper,
    private val contactsRepository: ContactsRepository,
    private val blockedNumbersRepository: BlockedNumbersRepository,
    private val callNotesRepository: CallNotesRepository? = null,
    private val spamReputationRepository: SpamReputationRepository? = null,
    private val settingsRepository: SettingsRepository? = null,
    private val quickAliasesRepository: QuickAliasesRepository? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var postDisconnectRefreshJob: Job? = null

    private val _callLogs = MutableStateFlow<List<CallLogEntry>>(emptyList())
    val callLogsFlow: StateFlow<List<CallLogEntry>> = _callLogs.asStateFlow()

    @Volatile
    private var observerRegistered = false

    private var observerRefreshJob: Job? = null

    companion object {
        private const val OBSERVER_REFRESH_DEBOUNCE_MILLIS = 250L
        private val UNANSWERED_TYPES = setOf(CallDirectionType.MISSED, CallDirectionType.REJECTED, CallDirectionType.BLOCKED)

    }

    private val refreshRequested = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Reloads Recents in the background. For callers on the main thread (Telecom callbacks, button
     * taps): they must never wait for a reload, which can take a while with a long call log, or for
     * one already running. Requests made while one is queued are merged.
     */
    fun requestRefresh() {
        if (com.myphone.dialer.system.BackgroundWork.runInline) {
            runCatchingLogged { refresh() }
            return
        }
        if (!refreshRequested.compareAndSet(false, true)) return
        scope.launch {
            refreshRequested.set(false)
            runCatchingLogged { refresh() }
        }
    }

    /**
     * Every call end writes call-log rows; a full refresh (contact lookups, spam scoring, note
     * matching for up to 300 rows) must not run on the main thread, and bursts are coalesced.
     */
    private val observerJobLock = Any()

    private fun scheduleObserverRefresh() {
        // Separate from refresh()'s monitor: the main thread must never wait for a running refresh.
        synchronized(observerJobLock) {
            observerRefreshJob?.cancel()
            observerRefreshJob = scope.launch {
                delay(OBSERVER_REFRESH_DEBOUNCE_MILLIS)
                runCatchingLogged { refresh() }
            }
        }
    }

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleObserverRefresh()
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleObserverRefresh()
        }
    }

    init {
        ensureObserverRegistered()
        // Loads in the background: app start-up (also for an incoming call) must not wait for it.
        if (com.myphone.dialer.system.BackgroundWork.runInline) refresh() else scope.launch { runCatchingLogged { ensureLoaded() } }
    }

    @Volatile
    private var loadedOnce = false

    /** Loads Recents now if it hasn't been loaded yet (call from a background thread). */
    fun ensureLoaded() {
        if (loadedOnce) return
        synchronized(this) { if (!loadedOnce) refresh() }
    }

    private fun ensureObserverRegistered() {
        if (observerRegistered || !hasReadCallLogPermission()) return
        runCatchingLogged {
            context.contentResolver.registerContentObserver(
                CallLog.Calls.CONTENT_URI,
                true,
                observer,
            )
            observerRegistered = true
        }
    }

    fun hasReadCallLogPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    fun hasWriteCallLogPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    @Synchronized
    fun refresh() {
        ensureObserverRegistered()
        val defaultCountryIso = settingsRepository?.resolveDefaultCountryIso() ?: "US"
        // One indexed, memoized name lookup for the whole reload (not a provider query per row).
        val nameOf = contactsRepository.displayNameResolver()
        val systemEntries = if (hasReadCallLogPermission()) querySystemCallLogs(nameOf) else emptyList()
        val localEntries = readLocalCallLogs(nameOf)
        val blockedEntries = blockedNumbersRepository.getBlockedLogsSnapshot().map { blocked ->
            val reasonLabel = when (blocked.reason) {
                BlockReason.WILDCARD_PATTERN ->
                    blocked.matchedPattern?.let { "Blocked by pattern $it" } ?: "Blocked by pattern"
                BlockReason.EXACT_RULE -> "Blocked number"
                BlockReason.UNKNOWN_OR_PRIVATE -> "Blocked unknown/private"
                BlockReason.SUSPECTED_SPAM -> "Blocked suspected spam"
            }
            val resolvedName = nameOf(blocked.rawNumber)
            CallLogEntry(
                id = -1_000_000L - blocked.id,
                number = blocked.rawNumber,
                cachedName = resolvedName,
                type = CallDirectionType.BLOCKED,
                timestampMillis = blocked.timestampMillis,
                durationSeconds = 0L,
                isKnownContact = !resolvedName.isNullOrBlank(),
                blockReasonLabel = reasonLabel,
                isLocalOnly = true,
            )
        }

        // Deduplicate system BLOCKED_TYPE vs our blocked_call_logs if within 3 seconds for same number
        val filteredSystem = systemEntries.filterNot { sys ->
            sys.type == CallDirectionType.BLOCKED && blockedEntries.any { blk ->
                kotlin.math.abs(blk.timestampMillis - sys.timestampMillis) < 3_000L &&
                    (PhoneNumberNormalizer.numbersMatch(blk.number, sys.number, defaultCountryIso) ||
                        (blk.number.any { it.isDigit() } &&
                            blk.number.filter { it.isDigit() } == sys.number.filter { it.isDigit() }))
            }
        }

        val baseEntries = deduplicateSystemAndLocal(
            systemEntries = filteredSystem,
            localEntries = localEntries,
            defaultCountryIso = defaultCountryIso,
        )

        val nowMillis = System.currentTimeMillis()
        val activeRules = blockedNumbersRepository.getRulesSnapshot().filter {
            it.enabled && (it.expiresAtMillis == null || nowMillis < it.expiresAtMillis)
        }
        val allowContactsBypass = settingsRepository?.currentSettings?.allowContactsBypassPatterns ?: true

        // Retroactively reclassify incoming/missed/rejected/voicemail calls matching active rules so
        // blocking a number routes its existing entries to the Blocked/Spam section immediately.
        val reclassifiedBase = if (activeRules.isEmpty()) {
            baseEntries
        } else {
            baseEntries.map { entry ->
                if (entry.type == CallDirectionType.OUTGOING || entry.type == CallDirectionType.BLOCKED) {
                    entry
                } else {
                    val matchedRule = blockedNumbersRepository.findMatchingActiveRuleForCall(
                        rawNumber = entry.number,
                        isKnownContact = entry.isKnownContact,
                        activeRules = activeRules,
                        allowContactsBypassPatterns = allowContactsBypass,
                        defaultCountryIso = defaultCountryIso,
                    )
                    if (matchedRule != null) {
                        val hasSpamLabel = matchedRule.label.contains("spam", ignoreCase = true)
                        val reasonLabel = when (matchedRule.kind) {
                            RuleKind.EXACT ->
                                if (hasSpamLabel) "Blocked (${matchedRule.label})" else "Blocked number"
                            RuleKind.WILDCARD ->
                                if (hasSpamLabel) {
                                    "Blocked by spam pattern ${matchedRule.rawPattern}"
                                } else {
                                    "Blocked by pattern ${matchedRule.rawPattern}"
                                }
                        }
                        entry.copy(
                            type = CallDirectionType.BLOCKED,
                            blockReasonLabel = reasonLabel,
                            reclassifiedFromType = entry.type,
                        )
                    } else {
                        entry
                    }
                }
            }
        }

        val dedupedBlockedEntries = blockedEntries.filterNot { blk ->
            reclassifiedBase.any { base ->
                base.type == CallDirectionType.BLOCKED &&
                    kotlin.math.abs(blk.timestampMillis - base.timestampMillis) <= 5_000L &&
                    (PhoneNumberNormalizer.numbersMatch(blk.number, base.number, defaultCountryIso) ||
                        (blk.number.any { it.isDigit() } &&
                            blk.number.filter { it.isDigit() } == base.number.filter { it.isDigit() }))
            }
        }

        val combined = (reclassifiedBase + dedupedBlockedEntries)
            .sortedByDescending { it.timestampMillis }
        val notesByEntry = callNotesRepository?.resolveNotesByCallEntry(combined, defaultCountryIso).orEmpty()
        val withNotes = if (notesByEntry.isEmpty()) {
            combined
        } else {
            combined.map { entry ->
                val noteText = notesByEntry[entry.id]?.noteText
                if (noteText != null) entry.copy(note = noteText) else entry
            }
        }
        val withAliases = if (quickAliasesRepository == null) {
            withNotes
        } else {
            withNotes.map { entry ->
                if (entry.cachedName.isNullOrBlank()) {
                    val alias = quickAliasesRepository.lookupAliasForNumber(entry.number, defaultCountryIso)
                    if (alias != null) entry.copy(cachedName = alias.aliasName) else entry
                } else {
                    entry
                }
            }
        }
        _callLogs.value = enrichWithSpam(withAliases, defaultCountryIso)
        loadedOnce = true
    }

    fun readRawIncomingCandidates(): List<CallLogEntry> {
        val defaultCountryIso = settingsRepository?.resolveDefaultCountryIso() ?: "US"
        // One indexed, memoized name lookup for the whole reload (not a provider query per row).
        val nameOf = contactsRepository.displayNameResolver()
        val systemEntries = if (hasReadCallLogPermission()) querySystemCallLogs(nameOf) else emptyList()
        val localEntries = readLocalCallLogs(nameOf)
        val deduped = deduplicateSystemAndLocal(
            systemEntries = systemEntries,
            localEntries = localEntries,
            defaultCountryIso = defaultCountryIso,
        )
        return deduped.filter {
            it.type == CallDirectionType.INCOMING ||
                it.type == CallDirectionType.MISSED ||
                it.type == CallDirectionType.REJECTED ||
                it.type == CallDirectionType.VOICEMAIL
        }
    }

    private fun deduplicateSystemAndLocal(
        systemEntries: List<CallLogEntry>,
        localEntries: List<CallLogEntry>,
        defaultCountryIso: String,
    ): List<CallLogEntry> {
        // Bidirectional 1-to-1 deduplication between local_call_logs and system CallLog.Calls
        val mutableSystem = systemEntries.toMutableList()
        val matchedSystemIndices = HashSet<Int>()
        val remainingLocal = mutableListOf<CallLogEntry>()
        val incomingCompatTypes = setOf(
            CallDirectionType.INCOMING,
            CallDirectionType.MISSED,
            CallDirectionType.REJECTED,
        )

        for (local in localEntries) {
            var bestIdx = -1
            var bestDiff = Long.MAX_VALUE
            for (idx in mutableSystem.indices) {
                if (idx in matchedSystemIndices) continue
                val sys = mutableSystem[idx]
                val diff = kotlin.math.abs(sys.timestampMillis - local.timestampMillis)
                if (diff > 30_000L) continue
                val directionCompatible = sys.type == local.type ||
                    (sys.type in incomingCompatTypes && local.type in incomingCompatTypes)
                if (!directionCompatible) continue
                val numberCompatible = PhoneNumberNormalizer.numbersMatch(
                    sys.number,
                    local.number,
                    defaultCountryIso,
                ) || (isUnknownOrPrivateHandle(sys.number) && isUnknownOrPrivateHandle(local.number))
                if (!numberCompatible) continue
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestIdx = idx
                }
            }
            if (bestIdx >= 0) {
                matchedSystemIndices.add(bestIdx)
                val sys = mutableSystem[bestIdx]
                if (sys.simLabel.isNullOrBlank() && !local.simLabel.isNullOrBlank()) {
                    mutableSystem[bestIdx] = sys.copy(simLabel = local.simLabel)
                }
            } else {
                remainingLocal.add(local)
            }
        }
        return mutableSystem + remainingLocal
    }

    fun recordCompletedCall(
        number: String,
        type: CallDirectionType,
        durationSeconds: Long,
        timestampMillis: Long = System.currentTimeMillis(),
        simLabel: String? = null,
    ) {
        val cleanNumber = number.trim().ifEmpty { "Unknown" }
        val cachedName = contactsRepository.lookupDisplayName(cleanNumber)
        val defaultCountryIso = settingsRepository?.resolveDefaultCountryIso() ?: "US"
        val db = dbHelper.writableDatabase

        if (type == CallDirectionType.OUTGOING) {
            val cutoff = timestampMillis - 90_000L
            var matchedLocalId: Long? = null
            db.rawQuery(
                """
                SELECT id, number
                FROM ${AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS}
                WHERE call_type = 'OUTGOING'
                  AND duration_seconds = 0
                  AND timestamp_millis >= ?
                ORDER BY timestamp_millis DESC
                LIMIT 10
                """.trimIndent(),
                arrayOf(cutoff.toString()),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val rowId = cursor.getLong(0)
                    val rowNumber = cursor.getString(1)
                    if (PhoneNumberNormalizer.numbersMatch(rowNumber, cleanNumber, defaultCountryIso)) {
                        matchedLocalId = rowId
                        break
                    }
                }
            }
            if (matchedLocalId != null) {
                val updateValues = ContentValues().apply {
                    put("duration_seconds", durationSeconds.coerceAtLeast(0L))
                    if (!cachedName.isNullOrBlank()) put("cached_name", cachedName)
                    if (!simLabel.isNullOrBlank()) put("sim_label", simLabel)
                }
                db.update(
                    AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS,
                    updateValues,
                    "id = ?",
                    arrayOf(matchedLocalId.toString()),
                )
                refresh()
                return
            }
        }

        val values = ContentValues().apply {
            put("number", cleanNumber)
            put("cached_name", cachedName)
            put("call_type", type.name)
            put("timestamp_millis", timestampMillis)
            put("duration_seconds", durationSeconds.coerceAtLeast(0L))
            if (!simLabel.isNullOrBlank()) put("sim_label", simLabel)
        }
        db.insert(AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS, null, values)
        refresh()
    }

    fun schedulePostDisconnectRefresh() {
        requestRefresh()
        if (!hasReadCallLogPermission()) return
        postDisconnectRefreshJob?.cancel()
        postDisconnectRefreshJob = scope.launch {
            delay(400L)
            runCatchingLogged { refresh() }
            delay(1_100L)
            runCatchingLogged { refresh() }
        }
    }

    private fun enrichWithSpam(
        entries: List<CallLogEntry>,
        defaultCountryIso: String,
    ): List<CallLogEntry> {
        if (entries.isEmpty()) return entries
        val nowMillis = System.currentTimeMillis()
        val cutoff24h = nowMillis - 24L * 60L * 60L * 1000L
        val recentSignals = entries
            .filter { it.timestampMillis >= cutoff24h }
            .map {
                RecentCallSignal(
                    number = it.number,
                    timestampMillis = it.timestampMillis,
                    durationSeconds = it.durationSeconds,
                    isMissedOrRejectedOrBlocked = it.type == CallDirectionType.MISSED ||
                        it.type == CallDirectionType.REJECTED ||
                        it.type == CallDirectionType.BLOCKED,
                )
            }

        val appSettings = settingsRepository?.currentSettings
        val showCallerAndSpamId = appSettings?.showCallerAndSpamId ?: true
        val strictTelemarketer = appSettings?.strictTelemarketerScreening ?: false

        return entries.map { entry ->
            val reputationRecord = spamReputationRepository?.getRecordForNumber(
                rawNumber = entry.number,
                defaultCountryIso = defaultCountryIso,
            )
            if (entry.type == CallDirectionType.BLOCKED &&
                entry.blockReasonLabel?.contains("spam", ignoreCase = true) == true
            ) {
                when (reputationRecord?.verdict) {
                    SpamVerdict.USER_REPORTED_SPAM -> entry.copy(
                        spamVerdict = SpamVerdict.USER_REPORTED_SPAM,
                        spamCategory = reputationRecord.category,
                        spamReason = reputationRecord.reason.ifBlank { entry.blockReasonLabel },
                    )
                    SpamVerdict.VERIFIED_SAFE -> entry.copy(
                        spamVerdict = SpamVerdict.VERIFIED_SAFE,
                        spamCategory = SpamCategory.NONE,
                        spamReason = reputationRecord.reason.ifBlank { "Marked not spam" },
                    )
                    else -> entry.copy(
                        spamVerdict = SpamVerdict.SUSPECTED_SPAM,
                        spamCategory = SpamCategory.SCAM_FRAUD,
                        spamReason = entry.blockReasonLabel,
                    )
                }
            } else {
                val assessment: SpamAssessment = when {
                    // Numbers the user dialed are not spam by heuristics; only an explicit report/whitelist applies.
                    entry.type == CallDirectionType.OUTGOING &&
                        reputationRecord?.verdict != SpamVerdict.USER_REPORTED_SPAM &&
                        reputationRecord?.verdict != SpamVerdict.VERIFIED_SAFE -> SpamAssessment()
                    showCallerAndSpamId -> SpamProtectionEngine.assess(
                        rawNumber = entry.number,
                        isSavedContact = entry.isKnownContact,
                        verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
                        defaultCountryIso = defaultCountryIso,
                        reputationRecord = reputationRecord,
                        recentCalls = recentSignals,
                        strictTelemarketerScreening = strictTelemarketer,
                        nowMillis = nowMillis,
                    )
                    reputationRecord?.verdict == SpamVerdict.USER_REPORTED_SPAM ||
                        reputationRecord?.verdict == SpamVerdict.VERIFIED_SAFE ->
                        SpamProtectionEngine.assess(
                            rawNumber = entry.number,
                            isSavedContact = entry.isKnownContact,
                            defaultCountryIso = defaultCountryIso,
                            reputationRecord = reputationRecord,
                            strictTelemarketerScreening = strictTelemarketer,
                            nowMillis = nowMillis,
                        )
                    else -> SpamAssessment()
                }
                if (assessment.verdict != SpamVerdict.NONE || entry.spamVerdict != SpamVerdict.NONE) {
                    entry.copy(
                        spamVerdict = assessment.verdict,
                        spamCategory = assessment.category,
                        spamReason = assessment.primaryReason,
                    )
                } else {
                    entry
                }
            }
        }
    }

    private fun isUnknownOrPrivateHandle(rawNumber: String): Boolean {
        val trimmed = rawNumber.trim()
        return trimmed.equals("Unknown", ignoreCase = true) ||
            trimmed.equals("Private number", ignoreCase = true) ||
            PhoneNumberNormalizer.sanitizeIncomingHandle(trimmed).isEmpty()
    }

    fun recordLocalCall(
        number: String,
        type: CallDirectionType,
        durationSeconds: Long = 0L,
        timestampMillis: Long = System.currentTimeMillis(),
        blockReasonLabel: String? = null,
        simLabel: String? = null,
    ) {
        val cachedName = contactsRepository.lookupDisplayName(number)
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("number", number)
            put("cached_name", cachedName)
            put("call_type", type.name)
            put("timestamp_millis", timestampMillis)
            put("duration_seconds", durationSeconds)
            if (blockReasonLabel != null) put("block_reason_label", blockReasonLabel)
            if (!simLabel.isNullOrBlank()) put("sim_label", simLabel)
        }
        db.insert(AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS, null, values)
        refresh()
    }

    fun deleteEntry(entry: CallLogEntry) {
        deleteEntries(listOf(entry))
    }

    fun deleteEntries(entries: List<CallLogEntry>) {
        if (entries.isEmpty()) return
        entries.forEach { entry ->
            runCatchingLogged { PhotoNotesStore.deleteFor(context, entry.number, entry.timestampMillis) }
        }
        val defaultCountryIso = settingsRepository?.resolveDefaultCountryIso() ?: "US"
        for (entry in entries) {
            // 1. Delete the primary row in its own backing store
            if (entry.id <= -1_000_000L) {
                val blockedId = -(entry.id + 1_000_000L)
                blockedNumbersRepository.deleteBlockedLog(blockedId)
            } else if (entry.isLocalOnly) {
                val localId = -entry.id
                dbHelper.writableDatabase.delete(
                    AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS,
                    "id = ?",
                    arrayOf(localId.toString()),
                )
            } else if (hasWriteCallLogPermission()) {
                runCatchingLogged {
                    context.contentResolver.delete(
                        CallLog.Calls.CONTENT_URI,
                        "${CallLog.Calls._ID} = ?",
                        arrayOf(entry.id.toString()),
                    )
                }
            }

            // 2. Purge any deduplicated twin in local_call_logs (±30s, matching deduplicateSystemAndLocal)
            runCatchingLogged {
                val minTs = (entry.timestampMillis - 30_000L).coerceAtLeast(0L)
                val maxTs = entry.timestampMillis + 30_000L
                val matchingLocalIds = mutableListOf<Long>()
                dbHelper.readableDatabase.rawQuery(
                    """
                    SELECT id, number, call_type, timestamp_millis
                    FROM ${AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS}
                    WHERE timestamp_millis BETWEEN ? AND ?
                    ORDER BY ABS(timestamp_millis - ?) ASC
                    """.trimIndent(),
                    arrayOf(minTs.toString(), maxTs.toString(), entry.timestampMillis.toString()),
                ).use { cursor ->
                    // Closest matching row only: another call from the same number seconds later
                    // is a different call and must stay.
                    while (matchingLocalIds.isEmpty() && cursor.moveToNext()) {
                        val localId = cursor.getLong(0)
                        val localNum = cursor.getString(1) ?: ""
                        val localType = CallDirectionType.entries.firstOrNull {
                            it.name == cursor.getString(2)
                        } ?: CallDirectionType.INCOMING
                        if (!isTwinDirection(localType, entry.type)) continue
                        val numCompatible = PhoneNumberNormalizer.numbersMatch(
                            localNum,
                            entry.number,
                            defaultCountryIso,
                        ) || (isUnknownOrPrivateHandle(localNum) && isUnknownOrPrivateHandle(entry.number))
                        if (numCompatible) {
                            matchingLocalIds.add(localId)
                        }
                    }
                }
                for (id in matchingLocalIds) {
                    dbHelper.writableDatabase.delete(
                        AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS,
                        "id = ?",
                        arrayOf(id.toString()),
                    )
                }
            }

            // 3. Purge any deduplicated twin in OS CallLog.Calls when deleting a local/blocked entry
            if ((entry.isLocalOnly || entry.id <= -1_000_000L) && hasWriteCallLogPermission()) {
                runCatchingLogged {
                    val minTs = (entry.timestampMillis - 30_000L).coerceAtLeast(0L)
                    val maxTs = entry.timestampMillis + 30_000L
                    val matchingSysIds = mutableListOf<Long>()
                    var bestDistance = Long.MAX_VALUE
                    context.contentResolver.query(
                        CallLog.Calls.CONTENT_URI,
                        arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE),
                        "${CallLog.Calls.DATE} BETWEEN ? AND ?",
                        arrayOf(minTs.toString(), maxTs.toString()),
                        null,
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val sysId = cursor.getLong(0)
                            val sysNum = cursor.getString(1) ?: ""
                            val sysType = mapSystemType(cursor.getInt(2))
                            if (!isTwinDirection(sysType, entry.type)) continue
                            val numCompatible = PhoneNumberNormalizer.numbersMatch(
                                sysNum,
                                entry.number,
                                defaultCountryIso,
                            ) || (isUnknownOrPrivateHandle(sysNum) && isUnknownOrPrivateHandle(entry.number))
                            // Only the one closest call is this entry's twin; another call from the
                            // same number seconds later is a different call and must stay.
                            val distance = kotlin.math.abs(cursor.getLong(3) - entry.timestampMillis)
                            if (numCompatible && distance < bestDistance) {
                                bestDistance = distance
                                matchingSysIds.clear()
                                matchingSysIds.add(sysId)
                            }
                        }
                    }
                    for (sysId in matchingSysIds) {
                        context.contentResolver.delete(
                            CallLog.Calls.CONTENT_URI,
                            "${CallLog.Calls._ID} = ?",
                            arrayOf(sysId.toString()),
                        )
                    }
                }
            }

            // 4. Purge the deduplicated twin in blocked_call_logs (±5s): only for a call that wasn't
            // answered (an outgoing or answered call is never a blocked call's twin), closest one only.
            if (entry.id > -1_000_000L && entry.type in UNANSWERED_TYPES) {
                runCatchingLogged {
                    blockedNumbersRepository.getBlockedLogsSnapshot()
                        .filter { blk ->
                            kotlin.math.abs(blk.timestampMillis - entry.timestampMillis) <= 5_000L &&
                                (PhoneNumberNormalizer.numbersMatch(
                                    blk.rawNumber,
                                    entry.number,
                                    defaultCountryIso,
                                ) || (blk.rawNumber.any { it.isDigit() } &&
                                    blk.rawNumber.filter { it.isDigit() } == entry.number.filter { it.isDigit() }) ||
                                    (isUnknownOrPrivateHandle(blk.rawNumber) && isUnknownOrPrivateHandle(entry.number)))
                        }
                        .minByOrNull { blk -> kotlin.math.abs(blk.timestampMillis - entry.timestampMillis) }
                        ?.let { blk -> blockedNumbersRepository.deleteBlockedLog(blk.id) }
                }
            }
        }
        refresh()
    }

    /**
     * Whether a row in another store can be the same call: the same direction, or two kinds of
     * unanswered incoming call (missed / rejected / blocked are recorded differently by Android and
     * MyPhone). An answered call is never the twin of an unanswered one.
     */
    private fun isTwinDirection(a: CallDirectionType, b: CallDirectionType): Boolean =
        a == b || (a in UNANSWERED_TYPES && b in UNANSWERED_TYPES)

    fun deleteRecentCallsForNumber(
        rawNumber: String,
        sinceMillis: Long,
        defaultCountryIso: String = settingsRepository?.resolveDefaultCountryIso() ?: "US",
    ): Int {
        val clean = rawNumber.trim()
        if (clean.isEmpty()) return 0
        val cutoff = (sinceMillis - 2_000L).coerceAtLeast(0L)
        var deleted = 0

        // 1. Delete matching outgoing local call log rows
        val localIds = mutableListOf<Long>()
        runCatchingLogged {
            dbHelper.readableDatabase.rawQuery(
                "SELECT id, number FROM ${AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS} WHERE timestamp_millis >= ? AND call_type = ?",
                arrayOf(cutoff.toString(), CallDirectionType.OUTGOING.name),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val num = cursor.getString(1) ?: ""
                    if (PhoneNumberNormalizer.numbersMatch(num, clean, defaultCountryIso)) {
                        localIds.add(id)
                    }
                }
            }
            for (id in localIds) {
                deleted += dbHelper.writableDatabase.delete(
                    AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS,
                    "id = ?",
                    arrayOf(id.toString()),
                )
            }
        }

        // 2. Delete matching outgoing system CallLog.Calls rows when WRITE_CALL_LOG is granted
        if (hasWriteCallLogPermission()) {
            runCatchingLogged {
                val sysIds = mutableListOf<Long>()
                context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER),
                    "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.TYPE} = ?",
                    arrayOf(cutoff.toString(), CallLog.Calls.OUTGOING_TYPE.toString()),
                    "${CallLog.Calls.DATE} DESC",
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        val num = cursor.getString(1) ?: ""
                        if (PhoneNumberNormalizer.numbersMatch(num, clean, defaultCountryIso)) {
                            sysIds.add(id)
                        }
                    }
                }
                for (id in sysIds) {
                    deleted += context.contentResolver.delete(
                        CallLog.Calls.CONTENT_URI,
                        "${CallLog.Calls._ID} = ?",
                        arrayOf(id.toString()),
                    )
                }
            }
        }

        refresh()
        return deleted
    }

    fun schedulePrivateCallPurge(
        rawNumber: String,
        sinceMillis: Long,
        defaultCountryIso: String = settingsRepository?.resolveDefaultCountryIso() ?: "US",
    ) {
        deleteRecentCallsForNumber(rawNumber, sinceMillis, defaultCountryIso)
        scope.launch {
            delay(1_800L)
            runCatchingLogged { deleteRecentCallsForNumber(rawNumber, sinceMillis, defaultCountryIso) }
            delay(2_200L)
            runCatchingLogged { deleteRecentCallsForNumber(rawNumber, sinceMillis, defaultCountryIso) }
        }
    }

    fun clearAll() {
        runCatchingLogged { PhotoNotesStore.deleteAll(context) }
        dbHelper.writableDatabase.delete(AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS, null, null)
        blockedNumbersRepository.clearBlockedLogs()
        if (hasWriteCallLogPermission()) {
            runCatchingLogged {
                context.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null)
            }
        }
        refresh()
    }

    private fun querySystemCallLogs(nameOf: (String?) -> String?): List<CallLogEntry> {
        return runCatchingLogged {
            val list = mutableListOf<CallLogEntry>()
            val telecomManager = context.getSystemService(TelecomManager::class.java)
            val simLabelCache = HashMap<String, String?>()
            val projection = arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
                CallLog.Calls.CACHED_NUMBER_LABEL,
                CallLog.Calls.GEOCODED_LOCATION,
                CallLog.Calls.CACHED_PHOTO_URI,
                CallLog.Calls.PHONE_ACCOUNT_ID,
                CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
            )
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC",
            )?.use { cursor ->
                var count = 0
                while (cursor.moveToNext() && count < 300) {
                    count++
                    val id = cursor.getLong(0)
                    val number = cursor.getString(1)?.trim().orEmpty().ifEmpty { "Unknown" }
                    val cachedName = cursor.getString(2)?.takeIf { it.isNotBlank() }
                        ?: nameOf(number)
                    val rawType = cursor.getInt(3)
                    val directionType = mapSystemType(rawType)
                    val date = cursor.getLong(4)
                    val duration = cursor.getLong(5)
                    val numberLabel = cursor.getString(6)
                    val geo = cursor.getString(7)
                    val photoUri = cursor.getString(8)
                    val accountId = cursor.getString(9)?.takeIf { it.isNotBlank() }
                    val accountComponent = cursor.getString(10)?.takeIf { it.isNotBlank() }
                    val simLabel = resolveSimLabel(
                        telecomManager = telecomManager,
                        accountId = accountId,
                        componentName = accountComponent,
                        cache = simLabelCache,
                    )

                    list.add(
                        CallLogEntry(
                            id = id,
                            number = number,
                            cachedName = cachedName,
                            type = directionType,
                            timestampMillis = date,
                            durationSeconds = duration,
                            numberLabel = numberLabel,
                            geocodedLocation = geo,
                            photoUri = photoUri,
                            isKnownContact = !cachedName.isNullOrBlank(),
                            isLocalOnly = false,
                            simLabel = simLabel,
                        )
                    )
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun resolveSimLabel(
        telecomManager: TelecomManager?,
        accountId: String?,
        componentName: String?,
        cache: MutableMap<String, String?>,
    ): String? {
        if (telecomManager == null || accountId.isNullOrBlank() || componentName.isNullOrBlank()) return null
        val key = "$componentName|$accountId"
        if (cache.containsKey(key)) return cache[key]
        val resolved = runCatchingLogged {
            val component = ComponentName.unflattenFromString(componentName) ?: return@runCatchingLogged null
            val handle = PhoneAccountHandle(component, accountId)
            telecomManager.getPhoneAccount(handle)?.label?.toString()?.takeIf { it.isNotBlank() }
        }.getOrNull()
        cache[key] = resolved
        return resolved
    }

    private fun readLocalCallLogs(nameOf: (String?) -> String?): List<CallLogEntry> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<CallLogEntry>()
        db.rawQuery(
            """
            SELECT id, number, cached_name, call_type, timestamp_millis, duration_seconds, block_reason_label, sim_label
            FROM ${AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS}
            ORDER BY timestamp_millis DESC
            LIMIT 200
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val number = cursor.getString(1)
                val typeName = cursor.getString(3)
                val type = CallDirectionType.entries.firstOrNull { it.name == typeName }
                    ?: CallDirectionType.OUTGOING
                val cachedName = cursor.getString(2)?.takeIf { it.isNotBlank() }
                    ?: nameOf(number)
                list.add(
                    CallLogEntry(
                        id = -id,
                        number = number,
                        cachedName = cachedName,
                        type = type,
                        timestampMillis = cursor.getLong(4),
                        durationSeconds = cursor.getLong(5),
                        isKnownContact = !cachedName.isNullOrBlank(),
                        blockReasonLabel = cursor.getString(6),
                        isLocalOnly = true,
                        simLabel = cursor.getString(7)?.takeIf { it.isNotBlank() },
                    )
                )
            }
        }
        return list
    }

    private fun mapSystemType(rawType: Int): CallDirectionType = when (rawType) {
        CallLog.Calls.INCOMING_TYPE -> CallDirectionType.INCOMING
        CallLog.Calls.OUTGOING_TYPE -> CallDirectionType.OUTGOING
        CallLog.Calls.MISSED_TYPE -> CallDirectionType.MISSED
        CallLog.Calls.REJECTED_TYPE -> CallDirectionType.REJECTED
        CallLog.Calls.BLOCKED_TYPE -> CallDirectionType.BLOCKED
        CallLog.Calls.VOICEMAIL_TYPE -> CallDirectionType.VOICEMAIL
        else -> CallDirectionType.INCOMING
    }
}
