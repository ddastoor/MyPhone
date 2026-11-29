package com.myphone.dialer.data

import android.Manifest
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class CallLogRepository(
    private val context: Context,
    private val dbHelper: AppDatabaseHelper,
    private val contactsRepository: ContactsRepository,
    private val blockedNumbersRepository: BlockedNumbersRepository,
    private val callNotesRepository: CallNotesRepository? = null,
) {
    private val _callLogs = MutableStateFlow<List<CallLogEntry>>(emptyList())
    val callLogsFlow: StateFlow<List<CallLogEntry>> = _callLogs.asStateFlow()

    @Volatile
    private var observerRegistered = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refresh()
        }
    }

    init {
        ensureObserverRegistered()
        refresh()
    }

    private fun ensureObserverRegistered() {
        if (observerRegistered || !hasReadCallLogPermission()) return
        runCatching {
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

    fun refresh() {
        ensureObserverRegistered()
        val systemEntries = if (hasReadCallLogPermission()) querySystemCallLogs() else emptyList()
        val localEntries = readLocalCallLogs()
        val blockedEntries = blockedNumbersRepository.getBlockedLogsSnapshot().map { blocked ->
            val reasonLabel = when (blocked.reason) {
                BlockReason.WILDCARD_PATTERN ->
                    blocked.matchedPattern?.let { "Blocked by pattern $it" } ?: "Blocked by pattern"
                BlockReason.EXACT_RULE -> "Blocked number"
                BlockReason.UNKNOWN_OR_PRIVATE -> "Blocked unknown/private"
                BlockReason.SUSPECTED_SPAM -> "Blocked suspected spam"
            }
            CallLogEntry(
                id = -1_000_000L - blocked.id,
                number = blocked.rawNumber,
                cachedName = contactsRepository.lookupDisplayName(blocked.rawNumber),
                type = CallDirectionType.BLOCKED,
                timestampMillis = blocked.timestampMillis,
                durationSeconds = 0L,
                isKnownContact = false,
                blockReasonLabel = reasonLabel,
                isLocalOnly = true,
            )
        }

        // Deduplicate system BLOCKED_TYPE vs our blocked_call_logs if within 2 seconds for same number
        val filteredSystem = systemEntries.filterNot { sys ->
            sys.type == CallDirectionType.BLOCKED && blockedEntries.any { blk ->
                kotlin.math.abs(blk.timestampMillis - sys.timestampMillis) < 3_000L &&
                    blk.number.filter { it.isDigit() } == sys.number.filter { it.isDigit() }
            }
        }

        val combined = (filteredSystem + localEntries + blockedEntries)
            .sortedByDescending { it.timestampMillis }
        val notesByEntry = callNotesRepository?.resolveNotesByCallEntry(combined).orEmpty()
        _callLogs.value = if (notesByEntry.isEmpty()) {
            combined
        } else {
            combined.map { entry ->
                val noteText = notesByEntry[entry.id]?.noteText
                if (noteText != null) entry.copy(note = noteText) else entry
            }
        }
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
            runCatching {
                context.contentResolver.delete(
                    CallLog.Calls.CONTENT_URI,
                    "${CallLog.Calls._ID} = ?",
                    arrayOf(entry.id.toString()),
                )
            }
        }
        refresh()
    }

    fun clearAll() {
        dbHelper.writableDatabase.delete(AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS, null, null)
        blockedNumbersRepository.clearBlockedLogs()
        if (hasWriteCallLogPermission()) {
            runCatching {
                context.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null)
            }
        }
        refresh()
    }

    private fun querySystemCallLogs(): List<CallLogEntry> {
        return runCatching {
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
                        ?: contactsRepository.lookupDisplayName(number)
                    val rawType = cursor.getInt(3)
                    val directionType = when (rawType) {
                        CallLog.Calls.INCOMING_TYPE -> CallDirectionType.INCOMING
                        CallLog.Calls.OUTGOING_TYPE -> CallDirectionType.OUTGOING
                        CallLog.Calls.MISSED_TYPE -> CallDirectionType.MISSED
                        CallLog.Calls.REJECTED_TYPE -> CallDirectionType.REJECTED
                        CallLog.Calls.BLOCKED_TYPE -> CallDirectionType.BLOCKED
                        CallLog.Calls.VOICEMAIL_TYPE -> CallDirectionType.VOICEMAIL
                        else -> CallDirectionType.INCOMING
                    }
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
        val resolved = runCatching {
            val component = ComponentName.unflattenFromString(componentName) ?: return@runCatching null
            val handle = PhoneAccountHandle(component, accountId)
            telecomManager.getPhoneAccount(handle)?.label?.toString()?.takeIf { it.isNotBlank() }
        }.getOrNull()
        cache[key] = resolved
        return resolved
    }

    private fun readLocalCallLogs(): List<CallLogEntry> {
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
                    ?: contactsRepository.lookupDisplayName(number)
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
}
