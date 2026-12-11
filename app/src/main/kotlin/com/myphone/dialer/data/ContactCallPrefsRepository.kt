package com.myphone.dialer.data

import android.content.ContentValues
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

enum class VibrationPatternType(
    val displayName: String,
    val description: String,
    val waveformTimings: LongArray,
) {
    DEFAULT(
        "Default",
        "Standard system call vibration",
        longArrayOf(0L, 400L, 600L),
    ),
    DOUBLE_PULSE(
        "Double Pulse",
        "Crisp two-tap pulse (great for Work/Family)",
        longArrayOf(0L, 140L, 110L, 140L, 700L),
    ),
    HEARTBEAT(
        "Heartbeat",
        "Distinctive lub-dub rhythm",
        longArrayOf(0L, 120L, 90L, 260L, 750L),
    ),
    STACCATO(
        "Staccato",
        "Three quick bursts",
        longArrayOf(0L, 90L, 80L, 90L, 80L, 90L, 650L),
    ),
    LONG_URGENT(
        "Long Urgent",
        "Sustained VIP urgent pulse",
        longArrayOf(0L, 650L, 200L, 650L, 450L),
    ),
}

data class ContactCallPref(
    val targetKey: String,
    val startMuted: Boolean = false,
    val vibrationPattern: VibrationPatternType = VibrationPatternType.DEFAULT,
    val ringtoneUri: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

/**
 * Stores per-contact and per-tag calling preferences:
 * - Start Muted on connect (per contact)
 * - Custom Vibration Pattern (per contact OR per tag like Family / VIP / Work)
 * - Custom local Ringtone URI (per contact via RingtoneManager)
 */
class ContactCallPrefsRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _prefs = MutableStateFlow<List<ContactCallPref>>(emptyList())
    val prefsFlow: StateFlow<List<ContactCallPref>> = _prefs.asStateFlow()

    init {
        refresh()
    }

    @Synchronized
    fun refresh() {
        _prefs.value = queryAll()
    }

    fun getAllSnapshot(): List<ContactCallPref> = queryAll()

    fun getForNumber(rawNumber: String, defaultCountryIso: String = "IN"): ContactCallPref? {
        val key = numberTargetKey(rawNumber, defaultCountryIso) ?: return null
        val all = queryAll()
        return all.firstOrNull { it.targetKey == key }
            ?: all.firstOrNull { pref ->
                pref.targetKey.startsWith(PREFIX_NUM) &&
                    PhoneNumberNormalizer.numbersMatch(
                        pref.targetKey.removePrefix(PREFIX_NUM),
                        rawNumber,
                        defaultCountryIso,
                    )
            }
    }

    fun getForTag(tagName: String): ContactCallPref? {
        val key = tagTargetKey(tagName) ?: return null
        return queryAll().firstOrNull { it.targetKey == key }
    }

    /**
     * Resolves effective vibration pattern: explicit per-contact pattern wins over per-tag pattern.
     */
    fun resolveEffectiveVibrationPattern(
        rawNumber: String?,
        contactTags: List<String>,
        defaultCountryIso: String = "IN",
    ): VibrationPatternType {
        if (!rawNumber.isNullOrBlank()) {
            val direct = getForNumber(rawNumber, defaultCountryIso)
            if (direct != null && direct.vibrationPattern != VibrationPatternType.DEFAULT) {
                return direct.vibrationPattern
            }
        }
        for (tag in contactTags) {
            val tagPref = getForTag(tag)
            if (tagPref != null && tagPref.vibrationPattern != VibrationPatternType.DEFAULT) {
                return tagPref.vibrationPattern
            }
        }
        return VibrationPatternType.DEFAULT
    }

    fun shouldStartMutedForNumber(rawNumber: String?, defaultCountryIso: String = "IN"): Boolean {
        if (rawNumber.isNullOrBlank()) return false
        return getForNumber(rawNumber, defaultCountryIso)?.startMuted == true
    }

    fun resolveCustomRingtoneUri(rawNumber: String?, defaultCountryIso: String = "IN"): String? {
        if (rawNumber.isNullOrBlank()) return null
        return getForNumber(rawNumber, defaultCountryIso)?.ringtoneUri?.takeIf { it.isNotBlank() }
    }

    fun setNumberPref(
        rawNumber: String,
        startMuted: Boolean? = null,
        vibrationPattern: VibrationPatternType? = null,
        ringtoneUri: String? = null,
        defaultCountryIso: String = "IN",
    ) {
        val key = numberTargetKey(rawNumber, defaultCountryIso) ?: return
        val existing = getForNumber(rawNumber, defaultCountryIso)
        val merged = ContactCallPref(
            targetKey = existing?.targetKey ?: key,
            startMuted = startMuted ?: existing?.startMuted ?: false,
            vibrationPattern = vibrationPattern ?: existing?.vibrationPattern ?: VibrationPatternType.DEFAULT,
            ringtoneUri = ringtoneUri ?: existing?.ringtoneUri ?: "",
            updatedAtMillis = System.currentTimeMillis(),
        )
        upsertOrDeleteIfDefault(merged)
    }

    fun setTagVibrationPattern(tagName: String, pattern: VibrationPatternType) {
        val key = tagTargetKey(tagName) ?: return
        val merged = ContactCallPref(
            targetKey = key,
            startMuted = false,
            vibrationPattern = pattern,
            ringtoneUri = "",
            updatedAtMillis = System.currentTimeMillis(),
        )
        upsertOrDeleteIfDefault(merged)
    }

    fun importPrefs(items: List<ContactCallPref>, replaceExisting: Boolean = false): Int {
        val db = dbHelper.writableDatabase
        if (replaceExisting) {
            db.delete(AppDatabaseHelper.TABLE_CONTACT_CALL_PREFS, null, null)
        }
        var imported = 0
        items.forEach { item ->
            if (item.targetKey.isBlank()) return@forEach
            val values = ContentValues().apply {
                put("target_key", item.targetKey)
                put("start_muted", if (item.startMuted) 1 else 0)
                put("vibration_pattern", item.vibrationPattern.name)
                put("ringtone_uri", item.ringtoneUri)
                put("updated_at_millis", item.updatedAtMillis)
            }
            db.insertWithOnConflict(
                AppDatabaseHelper.TABLE_CONTACT_CALL_PREFS,
                null,
                values,
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
            )
            imported++
        }
        refresh()
        return imported
    }

    private fun upsertOrDeleteIfDefault(pref: ContactCallPref) {
        val db = dbHelper.writableDatabase
        if (!pref.startMuted &&
            pref.vibrationPattern == VibrationPatternType.DEFAULT &&
            pref.ringtoneUri.isBlank()
        ) {
            db.delete(
                AppDatabaseHelper.TABLE_CONTACT_CALL_PREFS,
                "target_key = ?",
                arrayOf(pref.targetKey),
            )
        } else {
            val values = ContentValues().apply {
                put("target_key", pref.targetKey)
                put("start_muted", if (pref.startMuted) 1 else 0)
                put("vibration_pattern", pref.vibrationPattern.name)
                put("ringtone_uri", pref.ringtoneUri)
                put("updated_at_millis", pref.updatedAtMillis)
            }
            db.insertWithOnConflict(
                AppDatabaseHelper.TABLE_CONTACT_CALL_PREFS,
                null,
                values,
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
            )
        }
        refresh()
    }

    private fun queryAll(): List<ContactCallPref> {
        val result = mutableListOf<ContactCallPref>()
        dbHelper.readableDatabase.query(
            AppDatabaseHelper.TABLE_CONTACT_CALL_PREFS,
            arrayOf("target_key", "start_muted", "vibration_pattern", "ringtone_uri", "updated_at_millis"),
            null,
            null,
            null,
            null,
            "updated_at_millis DESC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val pattern = runCatchingLogged {
                    VibrationPatternType.valueOf(cursor.getString(2).orEmpty())
                }.getOrDefault(VibrationPatternType.DEFAULT)
                result.add(
                    ContactCallPref(
                        targetKey = cursor.getString(0).orEmpty(),
                        startMuted = cursor.getInt(1) != 0,
                        vibrationPattern = pattern,
                        ringtoneUri = cursor.getString(3).orEmpty(),
                        updatedAtMillis = cursor.getLong(4),
                    ),
                )
            }
        }
        return result
    }

    companion object {
        const val PREFIX_NUM = "num:"
        const val PREFIX_TAG = "tag:"

        fun numberTargetKey(rawNumber: String, defaultCountryIso: String = "IN"): String? {
            val normalized = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
                .ifBlank { rawNumber.filter { it.isDigit() } }
            return normalized.takeIf { it.isNotBlank() }?.let { "$PREFIX_NUM$it" }
        }

        fun tagTargetKey(tagName: String): String? {
            val clean = tagName.trim().lowercase(Locale.ROOT)
            return clean.takeIf { it.isNotBlank() }?.let { "$PREFIX_TAG$it" }
        }
    }
}
