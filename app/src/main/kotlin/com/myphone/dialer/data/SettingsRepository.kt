package com.myphone.dialer.data

import android.content.Context
import android.telephony.TelephonyManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.myphone.dialer.domain.blocking.BlockingScheduleMode
import com.myphone.dialer.domain.blocking.BlockingSettings
import com.myphone.dialer.domain.spam.SpamProtectionMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

private val Context.myPhoneDataStore: DataStore<Preferences> by preferencesDataStore(name = "myphone_settings")

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class ContactSortOrder {
    FIRST_NAME,
    LAST_NAME,
}

enum class NameDisplayFormat {
    FIRST_LAST,
    LAST_FIRST,
}

enum class CallerIdAnnouncerMode {
    NEVER,
    HEADSET_ONLY,
    ALWAYS,
}

data class AppSettings(
    val blockUnknownPrivate: Boolean = false,
    val allowContactsBypassPatterns: Boolean = true,
    val filterSuspectedSpam: Boolean = false,
    val showCallerAndSpamId: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = true,
    val contactSortOrder: ContactSortOrder = ContactSortOrder.FIRST_NAME,
    val nameDisplayFormat: NameDisplayFormat = NameDisplayFormat.FIRST_LAST,
    val dialpadTonesEnabled: Boolean = true,
    val vibrateOnCallActions: Boolean = true,
    val voicemailNumber: String = "*86",
    val quickResponses: List<String> = DEFAULT_QUICK_RESPONSES,
    val defaultCountryIsoOverride: String = "",
    val allowRepeatCallerBreakthrough: Boolean = false,
    val blockingScheduleMode: BlockingScheduleMode = BlockingScheduleMode.STRICTLY_ALL,
    val customScheduleStartMinute: Int = 22 * 60,
    val customScheduleEndMinute: Int = 7 * 60,
    val flipToSilenceEnabled: Boolean = true,
    val callerIdAnnouncerMode: CallerIdAnnouncerMode = CallerIdAnnouncerMode.NEVER,
    val spamProtectionMode: SpamProtectionMode = SpamProtectionMode.WARN_ONLY,
    val strictTelemarketerScreening: Boolean = false,
    val hideBlockedAndSpamInAllRecents: Boolean = false,
    val vibrateOnCallConnected: Boolean = true,
    val autoSpeakerWhenFlatEnabled: Boolean = false,
    val strictFocusShieldEnabled: Boolean = false,
    val strictFocusShieldUntilMillis: Long = 0L,
) {
    fun isStrictFocusShieldActive(nowMillis: Long = System.currentTimeMillis()): Boolean =
        strictFocusShieldEnabled && (strictFocusShieldUntilMillis == 0L || nowMillis < strictFocusShieldUntilMillis)

    fun toBlockingSettings(nowMillis: Long = System.currentTimeMillis()): BlockingSettings = BlockingSettings(
        blockUnknownPrivate = blockUnknownPrivate,
        allowContactsBypassPatterns = allowContactsBypassPatterns,
        filterSuspectedSpam = filterSuspectedSpam,
        allowRepeatCallerBreakthrough = allowRepeatCallerBreakthrough,
        blockingScheduleMode = blockingScheduleMode,
        customScheduleStartMinute = customScheduleStartMinute,
        customScheduleEndMinute = customScheduleEndMinute,
        spamProtectionMode = spamProtectionMode,
        strictTelemarketerScreening = strictTelemarketerScreening,
        strictFocusShieldActive = isStrictFocusShieldActive(nowMillis),
    )

    companion object {
        val DEFAULT_QUICK_RESPONSES = listOf(
            "Can't talk now. What's up?",
            "I'll call you right back.",
            "I'm in a meeting. Call you later.",
            "Can't talk now. Call me later?",
        )
    }
}

class SettingsRepository(
    private val context: Context,
    private val dataStore: DataStore<Preferences> = context.myPhoneDataStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val _settings = MutableStateFlow(AppSettings())
    val settingsFlow: StateFlow<AppSettings> = _settings.asStateFlow()

    val currentSettings: AppSettings
        get() = _settings.value

    init {
        scope.launch {
            dataStore.data
                .map(::mapPreferences)
                .collect { mapped ->
                    _settings.value = mapped
                }
        }
    }

    /**
     * Synchronous snapshot helper for system service callbacks (`CallScreeningService` / `InCallService`).
     */
    fun readSnapshotBlocking(): AppSettings {
        return runCatching {
            runBlocking(Dispatchers.IO) {
                mapPreferences(dataStore.data.first()).also { _settings.value = it }
            }
        }.getOrDefault(_settings.value)
    }

    fun resolveDefaultCountryIso(): String {
        val override = _settings.value.defaultCountryIsoOverride.trim().uppercase(Locale.ROOT)
        if (override.length == 2) return override
        val tm = context.getSystemService(TelephonyManager::class.java)
        val networkIso = tm?.networkCountryIso?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (networkIso.length == 2) return networkIso
        val simIso = tm?.simCountryIso?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (simIso.length == 2) return simIso
        val localeIso = Locale.getDefault().country.trim().uppercase(Locale.ROOT)
        return if (localeIso.length == 2) localeIso else "US"
    }

    suspend fun setBlockUnknownPrivate(enabled: Boolean) {
        updatePreference { it[KEY_BLOCK_UNKNOWN_PRIVATE] = enabled }
    }

    suspend fun setAllowContactsBypassPatterns(enabled: Boolean) {
        updatePreference { it[KEY_ALLOW_CONTACTS_BYPASS] = enabled }
    }

    suspend fun setFilterSuspectedSpam(enabled: Boolean) {
        updatePreference { it[KEY_FILTER_SPAM] = enabled }
    }

    suspend fun setShowCallerAndSpamId(enabled: Boolean) {
        updatePreference { it[KEY_CALLER_ID_SPAM] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        updatePreference { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        updatePreference { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setContactSortOrder(order: ContactSortOrder) {
        updatePreference { it[KEY_SORT_ORDER] = order.name }
    }

    suspend fun setNameDisplayFormat(format: NameDisplayFormat) {
        updatePreference { it[KEY_NAME_FORMAT] = format.name }
    }

    suspend fun setDialpadTonesEnabled(enabled: Boolean) {
        updatePreference { it[KEY_DIALPAD_TONES] = enabled }
    }

    suspend fun setVibrateOnCallActions(enabled: Boolean) {
        updatePreference { it[KEY_VIBRATE_ACTIONS] = enabled }
    }

    suspend fun setVoicemailNumber(number: String) {
        updatePreference { it[KEY_VOICEMAIL_NUMBER] = number.trim().ifEmpty { "*86" } }
    }

    suspend fun setQuickResponses(responses: List<String>) {
        val cleaned = responses.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { AppSettings.DEFAULT_QUICK_RESPONSES }
        updatePreference { it[KEY_QUICK_RESPONSES] = json.encodeToString(cleaned) }
    }

    suspend fun setDefaultCountryIsoOverride(iso: String) {
        updatePreference { it[KEY_COUNTRY_ISO_OVERRIDE] = iso.trim().uppercase(Locale.ROOT) }
    }

    suspend fun setAllowRepeatCallerBreakthrough(enabled: Boolean) {
        updatePreference { it[KEY_ALLOW_REPEAT_CALLER] = enabled }
    }

    suspend fun setBlockingScheduleMode(mode: BlockingScheduleMode) {
        updatePreference { it[KEY_BLOCKING_SCHEDULE_MODE] = mode.name }
    }

    suspend fun setCustomScheduleWindow(startMinute: Int, endMinute: Int) {
        val normStart = ((startMinute % 1440) + 1440) % 1440
        val normEnd = ((endMinute % 1440) + 1440) % 1440
        updatePreference {
            it[KEY_CUSTOM_SCHEDULE_START] = normStart
            it[KEY_CUSTOM_SCHEDULE_END] = normEnd
        }
    }

    suspend fun setFlipToSilenceEnabled(enabled: Boolean) {
        updatePreference { it[KEY_FLIP_TO_SILENCE] = enabled }
    }

    suspend fun setCallerIdAnnouncerMode(mode: CallerIdAnnouncerMode) {
        updatePreference { it[KEY_CALLER_ID_ANNOUNCER_MODE] = mode.name }
    }

    suspend fun setSpamProtectionMode(mode: SpamProtectionMode) {
        updatePreference { it[KEY_SPAM_PROTECTION_MODE] = mode.name }
    }

    suspend fun setStrictTelemarketerScreening(enabled: Boolean) {
        updatePreference { it[KEY_STRICT_TELEMARKETER_SCREENING] = enabled }
    }

    suspend fun setHideBlockedAndSpamInAllRecents(enabled: Boolean) {
        updatePreference { it[KEY_HIDE_BLOCKED_SPAM_IN_ALL] = enabled }
    }

    suspend fun setVibrateOnCallConnected(enabled: Boolean) {
        updatePreference { it[KEY_VIBRATE_ON_CALL_CONNECTED] = enabled }
    }

    suspend fun setAutoSpeakerWhenFlatEnabled(enabled: Boolean) {
        updatePreference { it[KEY_AUTO_SPEAKER_WHEN_FLAT] = enabled }
    }

    suspend fun setStrictFocusShield(
        enabled: Boolean,
        durationMillis: Long = 60L * 60_000L,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val until = if (enabled && durationMillis > 0L) nowMillis + durationMillis else 0L
        updatePreference { prefs ->
            prefs[KEY_STRICT_FOCUS_SHIELD_ENABLED] = enabled
            prefs[KEY_STRICT_FOCUS_SHIELD_UNTIL] = until
        }
    }

    suspend fun applyVaultSettings(dto: VaultAppSettingsDto) {
        val normStart = ((dto.customScheduleStartMinute % 1440) + 1440) % 1440
        val normEnd = ((dto.customScheduleEndMinute % 1440) + 1440) % 1440
        val cleanedQuickResponses = dto.quickResponses.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { AppSettings.DEFAULT_QUICK_RESPONSES }
        val theme = ThemeMode.entries.firstOrNull { it.name == dto.themeMode } ?: ThemeMode.SYSTEM
        val sort = ContactSortOrder.entries.firstOrNull { it.name == dto.contactSortOrder }
            ?: ContactSortOrder.FIRST_NAME
        val nameFormat = NameDisplayFormat.entries.firstOrNull { it.name == dto.nameDisplayFormat }
            ?: NameDisplayFormat.FIRST_LAST
        val schedule = BlockingScheduleMode.entries.firstOrNull { it.name == dto.blockingScheduleMode }
            ?: BlockingScheduleMode.STRICTLY_ALL
        val announcer = CallerIdAnnouncerMode.entries.firstOrNull { it.name == dto.callerIdAnnouncerMode }
            ?: CallerIdAnnouncerMode.NEVER
        val spamMode = SpamProtectionMode.entries.firstOrNull { it.name == dto.spamProtectionMode }
            ?: SpamProtectionMode.WARN_ONLY

        updatePreference { prefs ->
            prefs[KEY_BLOCK_UNKNOWN_PRIVATE] = dto.blockUnknownPrivate
            prefs[KEY_ALLOW_CONTACTS_BYPASS] = dto.allowContactsBypassPatterns
            prefs[KEY_FILTER_SPAM] = dto.filterSuspectedSpam
            prefs[KEY_CALLER_ID_SPAM] = dto.showCallerAndSpamId
            prefs[KEY_THEME_MODE] = theme.name
            prefs[KEY_DYNAMIC_COLOR] = dto.dynamicColorEnabled
            prefs[KEY_SORT_ORDER] = sort.name
            prefs[KEY_NAME_FORMAT] = nameFormat.name
            prefs[KEY_DIALPAD_TONES] = dto.dialpadTonesEnabled
            prefs[KEY_VIBRATE_ACTIONS] = dto.vibrateOnCallActions
            prefs[KEY_VOICEMAIL_NUMBER] = dto.voicemailNumber.trim().ifEmpty { "*86" }
            prefs[KEY_QUICK_RESPONSES] = json.encodeToString(cleanedQuickResponses)
            prefs[KEY_COUNTRY_ISO_OVERRIDE] = dto.defaultCountryIsoOverride.trim().uppercase(Locale.ROOT)
            prefs[KEY_ALLOW_REPEAT_CALLER] = dto.allowRepeatCallerBreakthrough
            prefs[KEY_BLOCKING_SCHEDULE_MODE] = schedule.name
            prefs[KEY_CUSTOM_SCHEDULE_START] = normStart
            prefs[KEY_CUSTOM_SCHEDULE_END] = normEnd
            prefs[KEY_FLIP_TO_SILENCE] = dto.flipToSilenceEnabled
            prefs[KEY_CALLER_ID_ANNOUNCER_MODE] = announcer.name
            prefs[KEY_SPAM_PROTECTION_MODE] = spamMode.name
            prefs[KEY_STRICT_TELEMARKETER_SCREENING] = dto.strictTelemarketerScreening
            prefs[KEY_HIDE_BLOCKED_SPAM_IN_ALL] = dto.hideBlockedAndSpamInAllRecents
            prefs[KEY_VIBRATE_ON_CALL_CONNECTED] = dto.vibrateOnCallConnected
            prefs[KEY_AUTO_SPEAKER_WHEN_FLAT] = dto.autoSpeakerWhenFlatEnabled
            prefs[KEY_STRICT_FOCUS_SHIELD_ENABLED] = dto.strictFocusShieldEnabled
            prefs[KEY_STRICT_FOCUS_SHIELD_UNTIL] = dto.strictFocusShieldUntilMillis
        }
    }

    private suspend fun updatePreference(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        val updated = dataStore.edit(block)
        _settings.value = mapPreferences(updated)
    }

    private fun mapPreferences(prefs: Preferences): AppSettings {
        val quickResponses = prefs[KEY_QUICK_RESPONSES]?.let { raw ->
            runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull()
        }?.takeIf { it.isNotEmpty() } ?: AppSettings.DEFAULT_QUICK_RESPONSES

        val themeMode = prefs[KEY_THEME_MODE]?.let { name ->
            ThemeMode.entries.firstOrNull { it.name == name }
        } ?: ThemeMode.SYSTEM

        val sortOrder = prefs[KEY_SORT_ORDER]?.let { name ->
            ContactSortOrder.entries.firstOrNull { it.name == name }
        } ?: ContactSortOrder.FIRST_NAME

        val nameFormat = prefs[KEY_NAME_FORMAT]?.let { name ->
            NameDisplayFormat.entries.firstOrNull { it.name == name }
        } ?: NameDisplayFormat.FIRST_LAST

        val scheduleMode = prefs[KEY_BLOCKING_SCHEDULE_MODE]?.let { name ->
            BlockingScheduleMode.entries.firstOrNull { it.name == name }
        } ?: BlockingScheduleMode.STRICTLY_ALL

        val announcerMode = prefs[KEY_CALLER_ID_ANNOUNCER_MODE]?.let { name ->
            CallerIdAnnouncerMode.entries.firstOrNull { it.name == name }
        } ?: CallerIdAnnouncerMode.NEVER

        val spamMode = prefs[KEY_SPAM_PROTECTION_MODE]?.let { name ->
            SpamProtectionMode.entries.firstOrNull { it.name == name }
        } ?: SpamProtectionMode.WARN_ONLY

        return AppSettings(
            blockUnknownPrivate = prefs[KEY_BLOCK_UNKNOWN_PRIVATE] ?: false,
            allowContactsBypassPatterns = prefs[KEY_ALLOW_CONTACTS_BYPASS] ?: true,
            filterSuspectedSpam = prefs[KEY_FILTER_SPAM] ?: false,
            showCallerAndSpamId = prefs[KEY_CALLER_ID_SPAM] ?: true,
            themeMode = themeMode,
            dynamicColorEnabled = prefs[KEY_DYNAMIC_COLOR] ?: true,
            contactSortOrder = sortOrder,
            nameDisplayFormat = nameFormat,
            dialpadTonesEnabled = prefs[KEY_DIALPAD_TONES] ?: true,
            vibrateOnCallActions = prefs[KEY_VIBRATE_ACTIONS] ?: true,
            voicemailNumber = prefs[KEY_VOICEMAIL_NUMBER] ?: "*86",
            quickResponses = quickResponses,
            defaultCountryIsoOverride = prefs[KEY_COUNTRY_ISO_OVERRIDE] ?: "",
            allowRepeatCallerBreakthrough = prefs[KEY_ALLOW_REPEAT_CALLER] ?: false,
            blockingScheduleMode = scheduleMode,
            customScheduleStartMinute = prefs[KEY_CUSTOM_SCHEDULE_START] ?: (22 * 60),
            customScheduleEndMinute = prefs[KEY_CUSTOM_SCHEDULE_END] ?: (7 * 60),
            flipToSilenceEnabled = prefs[KEY_FLIP_TO_SILENCE] ?: true,
            callerIdAnnouncerMode = announcerMode,
            spamProtectionMode = spamMode,
            strictTelemarketerScreening = prefs[KEY_STRICT_TELEMARKETER_SCREENING] ?: false,
            hideBlockedAndSpamInAllRecents = prefs[KEY_HIDE_BLOCKED_SPAM_IN_ALL] ?: false,
            vibrateOnCallConnected = prefs[KEY_VIBRATE_ON_CALL_CONNECTED] ?: true,
            autoSpeakerWhenFlatEnabled = prefs[KEY_AUTO_SPEAKER_WHEN_FLAT] ?: false,
            strictFocusShieldEnabled = prefs[KEY_STRICT_FOCUS_SHIELD_ENABLED] ?: false,
            strictFocusShieldUntilMillis = prefs[KEY_STRICT_FOCUS_SHIELD_UNTIL] ?: 0L,
        )
    }

    companion object {
        private val KEY_BLOCK_UNKNOWN_PRIVATE = booleanPreferencesKey("block_unknown_private")
        private val KEY_ALLOW_CONTACTS_BYPASS = booleanPreferencesKey("allow_contacts_bypass_patterns")
        private val KEY_FILTER_SPAM = booleanPreferencesKey("filter_suspected_spam")
        private val KEY_CALLER_ID_SPAM = booleanPreferencesKey("show_caller_and_spam_id")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_enabled")
        private val KEY_SORT_ORDER = stringPreferencesKey("contact_sort_order")
        private val KEY_NAME_FORMAT = stringPreferencesKey("name_display_format")
        private val KEY_DIALPAD_TONES = booleanPreferencesKey("dialpad_tones_enabled")
        private val KEY_VIBRATE_ACTIONS = booleanPreferencesKey("vibrate_on_call_actions")
        private val KEY_VOICEMAIL_NUMBER = stringPreferencesKey("voicemail_number")
        private val KEY_QUICK_RESPONSES = stringPreferencesKey("quick_responses_json")
        private val KEY_COUNTRY_ISO_OVERRIDE = stringPreferencesKey("default_country_iso_override")
        private val KEY_ALLOW_REPEAT_CALLER = booleanPreferencesKey("allow_repeat_caller_breakthrough")
        private val KEY_BLOCKING_SCHEDULE_MODE = stringPreferencesKey("blocking_schedule_mode")
        private val KEY_CUSTOM_SCHEDULE_START = intPreferencesKey("custom_schedule_start_minute")
        private val KEY_CUSTOM_SCHEDULE_END = intPreferencesKey("custom_schedule_end_minute")
        private val KEY_FLIP_TO_SILENCE = booleanPreferencesKey("flip_to_silence_enabled")
        private val KEY_CALLER_ID_ANNOUNCER_MODE = stringPreferencesKey("caller_id_announcer_mode")
        private val KEY_SPAM_PROTECTION_MODE = stringPreferencesKey("spam_protection_mode")
        private val KEY_STRICT_TELEMARKETER_SCREENING = booleanPreferencesKey("strict_telemarketer_screening")
        private val KEY_HIDE_BLOCKED_SPAM_IN_ALL = booleanPreferencesKey("hide_blocked_and_spam_in_all_recents")
        private val KEY_VIBRATE_ON_CALL_CONNECTED = booleanPreferencesKey("vibrate_on_call_connected")
        private val KEY_AUTO_SPEAKER_WHEN_FLAT = booleanPreferencesKey("auto_speaker_when_flat_enabled")
        private val KEY_STRICT_FOCUS_SHIELD_ENABLED = booleanPreferencesKey("strict_focus_shield_enabled")
        private val KEY_STRICT_FOCUS_SHIELD_UNTIL = longPreferencesKey("strict_focus_shield_until_millis")
    }
}
