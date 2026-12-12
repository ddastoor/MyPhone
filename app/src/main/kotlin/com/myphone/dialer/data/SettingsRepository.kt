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
import com.myphone.dialer.domain.telecom.SimRoutingRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

// A damaged settings file is replaced with defaults instead of crashing MyPhone on every start.
private val Context.myPhoneDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "myphone_settings",
    corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler {
        androidx.datastore.preferences.core.emptyPreferences()
    },
)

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

enum class HeadsetAutoAnswerMode(
    val displayName: String,
    val description: String,
) {
    OFF("Off", "Never auto-answer incoming calls"),
    FAVORITES_AND_VIP("Favorites & VIP", "Auto-answer starred or VIP contacts on headset"),
    CONTACTS_ONLY("Saved contacts", "Auto-answer any saved contact on headset"),
    ALL_NON_SPAM("All non-spam calls", "Auto-answer incoming non-spam calls on headset"),
}

enum class VipUrgentRingMode(
    val displayName: String,
    val description: String,
) {
    SECOND_CALL_WITHIN_2M(
        "2nd call within 2 min",
        "Ring audibly on a VIP's 2nd call within 2 minutes even on Vibrate or Silent",
    ),
    EVERY_VIP_CALL(
        "Every VIP call",
        "Ring audibly on every incoming VIP call even on Vibrate or Silent",
    ),
    OFF("Off", "Follow normal phone ringer and vibrate mode for VIP calls"),
}

enum class CallDurationNudgeMode(
    val displayName: String,
    val description: String,
    val thresholdsMinutes: List<Int>,
) {
    OFF(
        "Off",
        "Never vibrate at call-duration milestones",
        emptyList(),
    ),
    THIRTY_AND_FIFTY_FIVE(
        "30m & 55m",
        "Gentle single pulse at 30 minutes and 55 minutes",
        listOf(30, 55),
    ),
    FIFTEEN_THIRTY_FIFTY_FIVE(
        "15m, 30m & 55m",
        "Gentle single pulse at 15, 30, and 55 minutes",
        listOf(15, 30, 55),
    ),
}

enum class FlashOnRingMode(
    val displayName: String,
    val description: String,
) {
    OFF("Off", "Never blink the camera torch on incoming calls"),
    SILENT_AND_VIBRATE("Silent & Vibrate only", "Blink camera torch only when ringer is silent or vibrate"),
    VIP_ONLY("VIP callers only", "Blink camera torch only for VIP-tagged callers"),
    ALL_CALLS("All incoming calls", "Blink camera torch on every allowed incoming call"),
}

enum class ReminderDestination(
    val displayName: String,
    val description: String,
) {
    IN_APP("In-app reminder", "Save inside Phone with local notification alerts"),
    DEFAULT_CALENDAR("Default Calendar app", "Open pre-filled event in your default Calendar app"),
}

enum class AccidentalDialGuardMode(
    val displayName: String,
    val description: String,
) {
    OFF("Off", "Dial immediately on tap everywhere"),
    UNDO_2S("2-second undo bar", "Show a 2-second Cancel / Call now bar when dialing from Recents or Contacts"),
    CONFIRM_DIALOG("Confirm dialog", "Ask for confirmation before dialing from Recents or Contacts"),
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
    /** Empty: use the voicemail number from the SIM (see VoicemailNumberResolver). */
    val voicemailNumber: String = "",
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
    val workContactsQuietEnabled: Boolean = false,
    val noSignalFallbackEnabled: Boolean = true,
    val resumeMusicAfterCallsEnabled: Boolean = false,
    val clientCallCalendarLogEnabled: Boolean = false,
    val outOfOfficeAutoReplyEnabled: Boolean = false,
    val drivingAutoReplyEnabled: Boolean = false,
    val autoTidyRecentsEnabled: Boolean = false,
    val doubleCallGuardEnabled: Boolean = true,
    val lowBatteryCallHelperEnabled: Boolean = true,
    val holdReminderEnabled: Boolean = true,
    val assistedDialingEnabled: Boolean = true,
    val wrongNumberCheckEnabled: Boolean = true,
    val vibrateOnCallConnected: Boolean = true,
    val autoSpeakerWhenFlatEnabled: Boolean = false,
    val strictFocusShieldEnabled: Boolean = false,
    val strictFocusShieldUntilMillis: Long = 0L,
    val personalUpiId: String = "",
    val personalUpiName: String = "",
    val headsetAutoAnswerMode: HeadsetAutoAnswerMode = HeadsetAutoAnswerMode.OFF,
    val headsetAutoAnswerDelaySeconds: Int = 5,
    val raiseToEarSwitchEnabled: Boolean = false,
    val simRoutingRules: List<SimRoutingRule> = emptyList(),
    val focusShieldAutoReplyEnabled: Boolean = false,
    val focusShieldAutoReplyMessage: String = DEFAULT_FOCUS_SHIELD_AUTO_REPLY_MESSAGE,
    val deliveryPassEnabled: Boolean = false,
    val deliveryPassUntilMillis: Long = 0L,
    val vipUrgentRingMode: VipUrgentRingMode = VipUrgentRingMode.SECOND_CALL_WITHIN_2M,
    val autoSilenceUnknownDuringMeetings: Boolean = false,
    val whisperPinnedNoteOnHeadset: Boolean = false,
    val callDurationNudgeMode: CallDurationNudgeMode = CallDurationNudgeMode.THIRTY_AND_FIFTY_FIVE,
    val myCardPhone: String = "",
    val myCardEmail: String = "",
    val myCardHomeAddress: String = "",
    val myCardOfficeAddress: String = "",
    val myCardMapLink: String = "",
    val workSimAccountId: String = "",
    val workSimLabel: String = "",
    val workSimQuietManualEnabled: Boolean = false,
    val workSimQuietScheduleEnabled: Boolean = false,
    val workSimQuietStartMinute: Int = 19 * 60,
    val workSimQuietEndMinute: Int = 9 * 60,
    val workSimQuietWeekends: Boolean = true,
    val autoMuteConferenceBridges: Boolean = false,
    val autoSpeakerHelplines: Boolean = false,
    val flashOnRingMode: FlashOnRingMode = FlashOnRingMode.OFF,
    val redactSensitiveSnippetsOnVaultExport: Boolean = false,
    val biometricLockPaymentLedger: Boolean = false,
    val biometricLockVoiceMemos: Boolean = false,
    val biometricLockCallInsights: Boolean = false,
    val biometricLockVaultBackup: Boolean = false,
    val guestDialerModeEnabled: Boolean = false,
    val dailyDigestEnabled: Boolean = false,
    val dailyDigestHour: Int = 19,
    val dailyDigestMinute: Int = 30,
    val safeExitCallerName: String = "Office",
    val safeExitDelaySeconds: Int = 30,
    val defaultReminderDestination: ReminderDestination = ReminderDestination.IN_APP,
    val internationalQuietHoursGuardEnabled: Boolean = true,
    val defaultQuickAliasCadence: QuickAliasReminderCadence = QuickAliasReminderCadence.MONTHLY,
    val accidentalDialGuardMode: AccidentalDialGuardMode = AccidentalDialGuardMode.UNDO_2S,
    val politePingMessage: String = DEFAULT_POLITE_PING_MESSAGE,
    val keepScreenAwakeOnKeypadOrHold: Boolean = true,
    val unansweredCallSendNoteEnabled: Boolean = true,
    val voiceDictationLanguageTag: String = DEFAULT_VOICE_DICTATION_LANGUAGE,
    val showCalendarContextOnInCall: Boolean = true,
    val contactsSyncEnabled: Boolean = true,
    val contactsSyncAccountName: String = "",
    val contactsSyncAccountType: String = "",
    val lastVaultBackupAtMillis: Long = 0L,
    val vaultBackupNudgeDismissedAtMillis: Long = 0L,
) {
    fun isStrictFocusShieldActive(nowMillis: Long = System.currentTimeMillis()): Boolean =
        strictFocusShieldEnabled && (strictFocusShieldUntilMillis == 0L || nowMillis < strictFocusShieldUntilMillis)

    fun isDeliveryPassActive(nowMillis: Long = System.currentTimeMillis()): Boolean =
        deliveryPassEnabled && deliveryPassUntilMillis > nowMillis

    fun deliveryPassRemainingMinutes(nowMillis: Long = System.currentTimeMillis()): Int {
        if (!isDeliveryPassActive(nowMillis)) return 0
        return (((deliveryPassUntilMillis - nowMillis) + 59_999L) / 60_000L)
            .toInt()
            .coerceAtLeast(1)
    }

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
        deliveryPassActive = isDeliveryPassActive(nowMillis),
    )

    companion object {
        const val DEFAULT_VOICE_DICTATION_LANGUAGE = "en-IN"
        const val DEFAULT_POLITE_PING_MESSAGE = "Hey! Free for a quick call?"
        const val DEFAULT_FOCUS_SHIELD_AUTO_REPLY_MESSAGE =
            "In Focus Mode right now - please message me if urgent."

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

    @Volatile
    private var loadedFromDisk = false

    init {
        scope.launch {
            dataStore.data
                // An unreadable file (I/O error) means defaults, never a crash.
                .catch { e ->
                    if (e is java.io.IOException) {
                        com.myphone.dialer.system.AppLog.record(e)
                        emit(androidx.datastore.preferences.core.emptyPreferences())
                    } else {
                        throw e
                    }
                }
                .map(::mapPreferences)
                .collect { mapped ->
                    _settings.value = mapped
                    loadedFromDisk = true
                }
        }
    }

    /**
     * Synchronous snapshot helper for system service callbacks (`CallScreeningService` / `InCallService`).
     */
    fun readSnapshotBlocking(): AppSettings {
        // After the first DataStore emission the in-memory copy is authoritative (every write goes
        // through updatePreference), so system callbacks never block the main thread again.
        if (loadedFromDisk) return _settings.value
        return runCatchingLogged {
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

    /** The user's override or the SIM's country; null when neither is known (no SIM, emulator). */
    fun resolveSimOrOverrideCountryIso(): String? {
        val override = _settings.value.defaultCountryIsoOverride.trim().uppercase(Locale.ROOT)
        if (override.length == 2) return override
        val tm = context.getSystemService(TelephonyManager::class.java)
        val simIso = tm?.simCountryIso?.trim()?.uppercase(Locale.ROOT).orEmpty()
        return simIso.takeIf { it.length == 2 }
    }

    /**
     * Country of the user's own SIM (or explicit override) for numbers that will be STORED, e.g.
     * rewriting contacts to E.164. Unlike [resolveDefaultCountryIso] it never follows the roaming
     * network, so formatting contacts abroad cannot prefix them with the visited country's code.
     */
    fun resolveHomeCountryIso(): String {
        val override = _settings.value.defaultCountryIsoOverride.trim().uppercase(Locale.ROOT)
        if (override.length == 2) return override
        val tm = context.getSystemService(TelephonyManager::class.java)
        val simIso = tm?.simCountryIso?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (simIso.length == 2) return simIso
        return resolveDefaultCountryIso()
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
        updatePreference { it[KEY_VOICEMAIL_NUMBER] = number.trim() }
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

    suspend fun setWorkContactsQuietEnabled(enabled: Boolean) {
        updatePreference { it[KEY_WORK_CONTACTS_QUIET] = enabled }
    }

    suspend fun setNoSignalFallbackEnabled(enabled: Boolean) {
        updatePreference { it[KEY_NO_SIGNAL_FALLBACK] = enabled }
    }

    suspend fun setResumeMusicAfterCallsEnabled(enabled: Boolean) {
        updatePreference { it[KEY_RESUME_MUSIC_AFTER_CALLS] = enabled }
    }

    suspend fun setClientCallCalendarLogEnabled(enabled: Boolean) {
        updatePreference { it[KEY_CLIENT_CALL_CALENDAR_LOG] = enabled }
    }

    suspend fun setOutOfOfficeAutoReplyEnabled(enabled: Boolean) {
        updatePreference { it[KEY_OUT_OF_OFFICE_AUTO_REPLY] = enabled }
    }

    suspend fun setDrivingAutoReplyEnabled(enabled: Boolean) {
        updatePreference { it[KEY_DRIVING_AUTO_REPLY] = enabled }
    }

    suspend fun setAutoTidyRecentsEnabled(enabled: Boolean) {
        updatePreference { it[KEY_AUTO_TIDY_RECENTS] = enabled }
    }

    suspend fun setDoubleCallGuardEnabled(enabled: Boolean) {
        updatePreference { it[KEY_DOUBLE_CALL_GUARD] = enabled }
    }

    suspend fun setLowBatteryCallHelperEnabled(enabled: Boolean) {
        updatePreference { it[KEY_LOW_BATTERY_CALL_HELPER] = enabled }
    }

    suspend fun setHoldReminderEnabled(enabled: Boolean) {
        updatePreference { it[KEY_HOLD_REMINDER] = enabled }
    }

    suspend fun setAssistedDialingEnabled(enabled: Boolean) {
        updatePreference { it[KEY_ASSISTED_DIALING] = enabled }
    }

    suspend fun setWrongNumberCheckEnabled(enabled: Boolean) {
        updatePreference { it[KEY_WRONG_NUMBER_CHECK] = enabled }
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

    suspend fun setPersonalUpi(upiId: String, name: String) {
        updatePreference { prefs ->
            prefs[KEY_PERSONAL_UPI_ID] = upiId.trim()
            prefs[KEY_PERSONAL_UPI_NAME] = name.trim()
        }
    }

    suspend fun setHeadsetAutoAnswerMode(mode: HeadsetAutoAnswerMode) {
        updatePreference { it[KEY_HEADSET_AUTO_ANSWER_MODE] = mode.name }
    }

    suspend fun setHeadsetAutoAnswerDelaySeconds(seconds: Int) {
        updatePreference { it[KEY_HEADSET_AUTO_ANSWER_DELAY_SECONDS] = seconds.coerceIn(1, 30) }
    }

    suspend fun setRaiseToEarSwitchEnabled(enabled: Boolean) {
        updatePreference { it[KEY_RAISE_TO_EAR_SWITCH] = enabled }
    }

    suspend fun setSimRoutingRules(rules: List<SimRoutingRule>) {
        updatePreference { it[KEY_SIM_ROUTING_RULES] = json.encodeToString(rules) }
    }

    suspend fun setFocusShieldAutoReplyEnabled(enabled: Boolean) {
        updatePreference { it[KEY_FOCUS_SHIELD_AUTO_REPLY_ENABLED] = enabled }
    }

    suspend fun setFocusShieldAutoReplyMessage(message: String) {
        val clean = message.trim().ifEmpty { AppSettings.DEFAULT_FOCUS_SHIELD_AUTO_REPLY_MESSAGE }
        updatePreference { it[KEY_FOCUS_SHIELD_AUTO_REPLY_MESSAGE] = clean }
    }

    suspend fun setDeliveryPass(
        enabled: Boolean,
        durationMillis: Long = 30L * 60_000L,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val effectiveDuration = durationMillis.coerceAtLeast(60_000L)
        val until = if (enabled) nowMillis + effectiveDuration else 0L
        updatePreference { prefs ->
            prefs[KEY_DELIVERY_PASS_ENABLED] = enabled
            prefs[KEY_DELIVERY_PASS_UNTIL] = until
        }
    }

    suspend fun setVipUrgentRingMode(mode: VipUrgentRingMode) {
        updatePreference { it[KEY_VIP_URGENT_RING_MODE] = mode.name }
    }

    suspend fun setAutoSilenceUnknownDuringMeetings(enabled: Boolean) {
        updatePreference { it[KEY_AUTO_SILENCE_DURING_MEETINGS] = enabled }
    }

    suspend fun setWhisperPinnedNoteOnHeadset(enabled: Boolean) {
        updatePreference { it[KEY_WHISPER_PINNED_NOTE_HEADSET] = enabled }
    }

    suspend fun setCallDurationNudgeMode(mode: CallDurationNudgeMode) {
        updatePreference { it[KEY_CALL_DURATION_NUDGE_MODE] = mode.name }
    }

    suspend fun setMyCard(
        name: String,
        phone: String,
        email: String,
        homeAddress: String,
        officeAddress: String,
        mapLink: String,
        upiId: String,
    ) {
        updatePreference { prefs ->
            prefs[KEY_PERSONAL_UPI_NAME] = name.trim()
            prefs[KEY_MY_CARD_PHONE] = phone.trim()
            prefs[KEY_MY_CARD_EMAIL] = email.trim()
            prefs[KEY_MY_CARD_HOME_ADDRESS] = homeAddress.trim()
            prefs[KEY_MY_CARD_OFFICE_ADDRESS] = officeAddress.trim()
            prefs[KEY_MY_CARD_MAP_LINK] = mapLink.trim()
            prefs[KEY_PERSONAL_UPI_ID] = upiId.trim()
        }
    }

    suspend fun setWorkSim(accountId: String, label: String) {
        updatePreference { prefs ->
            prefs[KEY_WORK_SIM_ACCOUNT_ID] = accountId.trim()
            prefs[KEY_WORK_SIM_LABEL] = label.trim()
        }
    }

    suspend fun setWorkSimQuietManualEnabled(enabled: Boolean) {
        updatePreference { it[KEY_WORK_SIM_QUIET_MANUAL] = enabled }
    }

    suspend fun setWorkSimQuietSchedule(
        enabled: Boolean,
        startMinute: Int,
        endMinute: Int,
        weekends: Boolean,
    ) {
        val normStart = ((startMinute % 1440) + 1440) % 1440
        val normEnd = ((endMinute % 1440) + 1440) % 1440
        updatePreference { prefs ->
            prefs[KEY_WORK_SIM_QUIET_SCHEDULE] = enabled
            prefs[KEY_WORK_SIM_QUIET_START] = normStart
            prefs[KEY_WORK_SIM_QUIET_END] = normEnd
            prefs[KEY_WORK_SIM_QUIET_WEEKENDS] = weekends
        }
    }

    suspend fun setAutoMuteConferenceBridges(enabled: Boolean) = updatePreference {
        it[KEY_AUTO_MUTE_CONFERENCE_BRIDGES] = enabled
    }

    suspend fun setAutoSpeakerHelplines(enabled: Boolean) = updatePreference {
        it[KEY_AUTO_SPEAKER_HELPLINES] = enabled
    }

    suspend fun setFlashOnRingMode(mode: FlashOnRingMode) = updatePreference {
        it[KEY_FLASH_ON_RING_MODE] = mode.name
    }

    suspend fun setRedactSensitiveSnippetsOnVaultExport(enabled: Boolean) = updatePreference {
        it[KEY_REDACT_SENSITIVE_SNIPPETS_VAULT] = enabled
    }

    suspend fun setBiometricHubLocks(
        paymentLedger: Boolean? = null,
        voiceMemos: Boolean? = null,
        callInsights: Boolean? = null,
        vaultBackup: Boolean? = null,
    ) = updatePreference { prefs ->
        paymentLedger?.let { prefs[KEY_BIOMETRIC_LOCK_PAYMENT_LEDGER] = it }
        voiceMemos?.let { prefs[KEY_BIOMETRIC_LOCK_VOICE_MEMOS] = it }
        callInsights?.let { prefs[KEY_BIOMETRIC_LOCK_CALL_INSIGHTS] = it }
        vaultBackup?.let { prefs[KEY_BIOMETRIC_LOCK_VAULT_BACKUP] = it }
    }

    suspend fun setGuestDialerModeEnabled(enabled: Boolean) = updatePreference {
        it[KEY_GUEST_DIALER_MODE_ENABLED] = enabled
    }

    suspend fun setDailyDigestConfig(
        enabled: Boolean? = null,
        hour: Int? = null,
        minute: Int? = null,
    ) = updatePreference { prefs ->
        enabled?.let { prefs[KEY_DAILY_DIGEST_ENABLED] = it }
        hour?.let { prefs[KEY_DAILY_DIGEST_HOUR] = it.coerceIn(0, 23) }
        minute?.let { prefs[KEY_DAILY_DIGEST_MINUTE] = it.coerceIn(0, 59) }
    }

    suspend fun setSafeExitDefaults(
        callerName: String? = null,
        delaySeconds: Int? = null,
    ) = updatePreference { prefs ->
        callerName?.let { prefs[KEY_SAFE_EXIT_CALLER_NAME] = it.trim().ifBlank { "Office" } }
        delaySeconds?.let { prefs[KEY_SAFE_EXIT_DELAY_SECONDS] = it.coerceIn(5, 600) }
    }

    suspend fun setDefaultReminderDestination(destination: ReminderDestination) = updatePreference { prefs ->
        prefs[KEY_DEFAULT_REMINDER_DESTINATION] = destination.name
    }

    suspend fun setInternationalQuietHoursGuardEnabled(enabled: Boolean) = updatePreference { prefs ->
        prefs[KEY_INTL_QUIET_HOURS_GUARD] = enabled
    }

    suspend fun setDefaultQuickAliasCadence(cadence: QuickAliasReminderCadence) = updatePreference { prefs ->
        prefs[KEY_DEFAULT_QUICK_ALIAS_CADENCE] = cadence.name
    }

    suspend fun setAccidentalDialGuardMode(mode: AccidentalDialGuardMode) = updatePreference { prefs ->
        prefs[KEY_ACCIDENTAL_DIAL_GUARD_MODE] = mode.name
    }

    suspend fun setPolitePingMessage(message: String) = updatePreference { prefs ->
        prefs[KEY_POLITE_PING_MESSAGE] = message.trim().ifBlank { AppSettings.DEFAULT_POLITE_PING_MESSAGE }
    }

    suspend fun setKeepScreenAwakeOnKeypadOrHold(enabled: Boolean) = updatePreference { prefs ->
        prefs[KEY_KEEP_SCREEN_AWAKE_KEYPAD_HOLD] = enabled
    }

    suspend fun setUnansweredCallSendNoteEnabled(enabled: Boolean) = updatePreference { prefs ->
        prefs[KEY_UNANSWERED_CALL_SEND_NOTE_ENABLED] = enabled
    }

    suspend fun setVoiceDictationLanguageTag(languageTag: String) = updatePreference { prefs ->
        prefs[KEY_VOICE_DICTATION_LANGUAGE_TAG] = languageTag.trim()
    }

    suspend fun setShowCalendarContextOnInCall(enabled: Boolean) = updatePreference { prefs ->
        prefs[KEY_SHOW_CALENDAR_CONTEXT_ON_INCALL] = enabled
    }

    suspend fun setContactsSyncEnabled(enabled: Boolean) = updatePreference { prefs ->
        prefs[KEY_CONTACTS_SYNC_ENABLED] = enabled
    }

    suspend fun setContactsSyncAccount(accountName: String, accountType: String) = updatePreference { prefs ->
        prefs[KEY_CONTACTS_SYNC_ACCOUNT_NAME] = accountName.trim()
        prefs[KEY_CONTACTS_SYNC_ACCOUNT_TYPE] = accountType.trim()
    }

    suspend fun markVaultBackedUp(timestampMillis: Long = System.currentTimeMillis()) = updatePreference { prefs ->
        prefs[KEY_LAST_VAULT_BACKUP_AT] = timestampMillis
    }

    suspend fun dismissVaultBackupNudge(timestampMillis: Long = System.currentTimeMillis()) = updatePreference { prefs ->
        prefs[KEY_VAULT_BACKUP_NUDGE_DISMISSED_AT] = timestampMillis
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
        val headsetMode = HeadsetAutoAnswerMode.entries.firstOrNull { it.name == dto.headsetAutoAnswerMode }
            ?: HeadsetAutoAnswerMode.OFF
        val cleanAutoReply = dto.focusShieldAutoReplyMessage.trim()
            .ifEmpty { AppSettings.DEFAULT_FOCUS_SHIELD_AUTO_REPLY_MESSAGE }
        val vipUrgentMode = VipUrgentRingMode.entries.firstOrNull { it.name == dto.vipUrgentRingMode }
            ?: VipUrgentRingMode.SECOND_CALL_WITHIN_2M
        val durationNudgeMode = CallDurationNudgeMode.entries.firstOrNull { it.name == dto.callDurationNudgeMode }
            ?: CallDurationNudgeMode.THIRTY_AND_FIFTY_FIVE
        val flashMode = FlashOnRingMode.entries.firstOrNull { it.name == dto.flashOnRingMode }
            ?: FlashOnRingMode.OFF
        val reminderDest = ReminderDestination.entries.firstOrNull { it.name == dto.defaultReminderDestination }
            ?: ReminderDestination.IN_APP
        val quickAliasCadence = QuickAliasReminderCadence.entries.firstOrNull { it.name == dto.defaultQuickAliasCadence }
            ?: QuickAliasReminderCadence.MONTHLY
        val accidentalGuard = AccidentalDialGuardMode.entries.firstOrNull { it.name == dto.accidentalDialGuardMode }
            ?: AccidentalDialGuardMode.UNDO_2S
        val cleanPingMsg = dto.politePingMessage.trim().ifBlank { AppSettings.DEFAULT_POLITE_PING_MESSAGE }
        val normWorkStart = ((dto.workSimQuietStartMinute % 1440) + 1440) % 1440
        val normWorkEnd = ((dto.workSimQuietEndMinute % 1440) + 1440) % 1440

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
            prefs[KEY_VOICEMAIL_NUMBER] = dto.voicemailNumber.trim()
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
            prefs[KEY_WORK_CONTACTS_QUIET] = dto.workContactsQuietEnabled
            prefs[KEY_NO_SIGNAL_FALLBACK] = dto.noSignalFallbackEnabled
            prefs[KEY_RESUME_MUSIC_AFTER_CALLS] = dto.resumeMusicAfterCallsEnabled
            prefs[KEY_CLIENT_CALL_CALENDAR_LOG] = dto.clientCallCalendarLogEnabled
            prefs[KEY_OUT_OF_OFFICE_AUTO_REPLY] = dto.outOfOfficeAutoReplyEnabled
            prefs[KEY_DRIVING_AUTO_REPLY] = dto.drivingAutoReplyEnabled
            prefs[KEY_AUTO_TIDY_RECENTS] = dto.autoTidyRecentsEnabled
            prefs[KEY_DOUBLE_CALL_GUARD] = dto.doubleCallGuardEnabled
            prefs[KEY_LOW_BATTERY_CALL_HELPER] = dto.lowBatteryCallHelperEnabled
            prefs[KEY_HOLD_REMINDER] = dto.holdReminderEnabled
            prefs[KEY_ASSISTED_DIALING] = dto.assistedDialingEnabled
            prefs[KEY_WRONG_NUMBER_CHECK] = dto.wrongNumberCheckEnabled
            prefs[KEY_VIBRATE_ON_CALL_CONNECTED] = dto.vibrateOnCallConnected
            prefs[KEY_AUTO_SPEAKER_WHEN_FLAT] = dto.autoSpeakerWhenFlatEnabled
            prefs[KEY_STRICT_FOCUS_SHIELD_ENABLED] = dto.strictFocusShieldEnabled
            prefs[KEY_STRICT_FOCUS_SHIELD_UNTIL] = dto.strictFocusShieldUntilMillis
            prefs[KEY_PERSONAL_UPI_ID] = dto.personalUpiId.trim()
            prefs[KEY_PERSONAL_UPI_NAME] = dto.personalUpiName.trim()
            prefs[KEY_HEADSET_AUTO_ANSWER_MODE] = headsetMode.name
            prefs[KEY_HEADSET_AUTO_ANSWER_DELAY_SECONDS] = dto.headsetAutoAnswerDelaySeconds.coerceIn(1, 30)
            prefs[KEY_RAISE_TO_EAR_SWITCH] = dto.raiseToEarSwitchEnabled
            prefs[KEY_SIM_ROUTING_RULES] = json.encodeToString(dto.simRoutingRules)
            prefs[KEY_FOCUS_SHIELD_AUTO_REPLY_ENABLED] = dto.focusShieldAutoReplyEnabled
            prefs[KEY_FOCUS_SHIELD_AUTO_REPLY_MESSAGE] = cleanAutoReply
            prefs[KEY_DELIVERY_PASS_ENABLED] = dto.deliveryPassEnabled
            prefs[KEY_DELIVERY_PASS_UNTIL] = dto.deliveryPassUntilMillis
            prefs[KEY_VIP_URGENT_RING_MODE] = vipUrgentMode.name
            prefs[KEY_AUTO_SILENCE_DURING_MEETINGS] = dto.autoSilenceUnknownDuringMeetings
            prefs[KEY_WHISPER_PINNED_NOTE_HEADSET] = dto.whisperPinnedNoteOnHeadset
            prefs[KEY_CALL_DURATION_NUDGE_MODE] = durationNudgeMode.name
            prefs[KEY_MY_CARD_PHONE] = dto.myCardPhone.trim()
            prefs[KEY_MY_CARD_EMAIL] = dto.myCardEmail.trim()
            prefs[KEY_MY_CARD_HOME_ADDRESS] = dto.myCardHomeAddress.trim()
            prefs[KEY_MY_CARD_OFFICE_ADDRESS] = dto.myCardOfficeAddress.trim()
            prefs[KEY_MY_CARD_MAP_LINK] = dto.myCardMapLink.trim()
            prefs[KEY_WORK_SIM_ACCOUNT_ID] = dto.workSimAccountId.trim()
            prefs[KEY_WORK_SIM_LABEL] = dto.workSimLabel.trim()
            prefs[KEY_WORK_SIM_QUIET_MANUAL] = dto.workSimQuietManualEnabled
            prefs[KEY_WORK_SIM_QUIET_SCHEDULE] = dto.workSimQuietScheduleEnabled
            prefs[KEY_WORK_SIM_QUIET_START] = normWorkStart
            prefs[KEY_WORK_SIM_QUIET_END] = normWorkEnd
            prefs[KEY_WORK_SIM_QUIET_WEEKENDS] = dto.workSimQuietWeekends
            prefs[KEY_AUTO_MUTE_CONFERENCE_BRIDGES] = dto.autoMuteConferenceBridges
            prefs[KEY_AUTO_SPEAKER_HELPLINES] = dto.autoSpeakerHelplines
            prefs[KEY_FLASH_ON_RING_MODE] = flashMode.name
            prefs[KEY_REDACT_SENSITIVE_SNIPPETS_VAULT] = dto.redactSensitiveSnippetsOnVaultExport
            prefs[KEY_BIOMETRIC_LOCK_PAYMENT_LEDGER] = dto.biometricLockPaymentLedger
            prefs[KEY_BIOMETRIC_LOCK_VOICE_MEMOS] = dto.biometricLockVoiceMemos
            prefs[KEY_BIOMETRIC_LOCK_CALL_INSIGHTS] = dto.biometricLockCallInsights
            prefs[KEY_BIOMETRIC_LOCK_VAULT_BACKUP] = dto.biometricLockVaultBackup
            prefs[KEY_DAILY_DIGEST_ENABLED] = dto.dailyDigestEnabled
            prefs[KEY_DAILY_DIGEST_HOUR] = dto.dailyDigestHour.coerceIn(0, 23)
            prefs[KEY_DAILY_DIGEST_MINUTE] = dto.dailyDigestMinute.coerceIn(0, 59)
            prefs[KEY_SAFE_EXIT_CALLER_NAME] = dto.safeExitCallerName.trim().ifBlank { "Office" }
            prefs[KEY_SAFE_EXIT_DELAY_SECONDS] = dto.safeExitDelaySeconds.coerceIn(5, 600)
            prefs[KEY_DEFAULT_REMINDER_DESTINATION] = reminderDest.name
            prefs[KEY_INTL_QUIET_HOURS_GUARD] = dto.internationalQuietHoursGuardEnabled
            prefs[KEY_DEFAULT_QUICK_ALIAS_CADENCE] = quickAliasCadence.name
            prefs[KEY_ACCIDENTAL_DIAL_GUARD_MODE] = accidentalGuard.name
            prefs[KEY_POLITE_PING_MESSAGE] = cleanPingMsg
            prefs[KEY_KEEP_SCREEN_AWAKE_KEYPAD_HOLD] = dto.keepScreenAwakeOnKeypadOrHold
            prefs[KEY_UNANSWERED_CALL_SEND_NOTE_ENABLED] = dto.unansweredCallSendNoteEnabled
            prefs[KEY_VOICE_DICTATION_LANGUAGE_TAG] = dto.voiceDictationLanguageTag.trim()
            prefs[KEY_SHOW_CALENDAR_CONTEXT_ON_INCALL] = dto.showCalendarContextOnInCall
            prefs[KEY_CONTACTS_SYNC_ENABLED] = dto.contactsSyncEnabled
            prefs[KEY_CONTACTS_SYNC_ACCOUNT_NAME] = dto.contactsSyncAccountName.trim()
            prefs[KEY_CONTACTS_SYNC_ACCOUNT_TYPE] = dto.contactsSyncAccountType.trim()
        }
    }

    private suspend fun updatePreference(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        // A failed write (disk full, I/O error) keeps the previous settings instead of crashing the
        // screen that changed them.
        val updated = try {
            dataStore.edit(block)
        } catch (e: java.io.IOException) {
            com.myphone.dialer.system.AppLog.record(e)
            return
        }
        _settings.value = mapPreferences(updated)
        loadedFromDisk = true
    }

    private fun mapPreferences(prefs: Preferences): AppSettings {
        val quickResponses = prefs[KEY_QUICK_RESPONSES]?.let { raw ->
            runCatchingLogged { json.decodeFromString<List<String>>(raw) }.getOrNull()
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

        val headsetMode = prefs[KEY_HEADSET_AUTO_ANSWER_MODE]?.let { name ->
            HeadsetAutoAnswerMode.entries.firstOrNull { it.name == name }
        } ?: HeadsetAutoAnswerMode.OFF

        val simRules = prefs[KEY_SIM_ROUTING_RULES]?.let { raw ->
            runCatchingLogged { json.decodeFromString<List<SimRoutingRule>>(raw) }.getOrNull()
        } ?: emptyList()

        val vipUrgentMode = prefs[KEY_VIP_URGENT_RING_MODE]?.let { name ->
            VipUrgentRingMode.entries.firstOrNull { it.name == name }
        } ?: VipUrgentRingMode.SECOND_CALL_WITHIN_2M

        val durationNudgeMode = prefs[KEY_CALL_DURATION_NUDGE_MODE]?.let { name ->
            CallDurationNudgeMode.entries.firstOrNull { it.name == name }
        } ?: CallDurationNudgeMode.THIRTY_AND_FIFTY_FIVE

        val flashOnRingMode = prefs[KEY_FLASH_ON_RING_MODE]?.let { name ->
            FlashOnRingMode.entries.firstOrNull { it.name == name }
        } ?: FlashOnRingMode.OFF

        val defaultReminderDest = prefs[KEY_DEFAULT_REMINDER_DESTINATION]?.let { name ->
            ReminderDestination.entries.firstOrNull { it.name == name }
        } ?: ReminderDestination.IN_APP

        val defaultQuickAliasCadence = prefs[KEY_DEFAULT_QUICK_ALIAS_CADENCE]?.let { name ->
            QuickAliasReminderCadence.entries.firstOrNull { it.name == name }
        } ?: QuickAliasReminderCadence.MONTHLY

        val accidentalDialGuard = prefs[KEY_ACCIDENTAL_DIAL_GUARD_MODE]?.let { name ->
            AccidentalDialGuardMode.entries.firstOrNull { it.name == name }
        } ?: AccidentalDialGuardMode.UNDO_2S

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
            voicemailNumber = prefs[KEY_VOICEMAIL_NUMBER] ?: "",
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
            workContactsQuietEnabled = prefs[KEY_WORK_CONTACTS_QUIET] ?: false,
            noSignalFallbackEnabled = prefs[KEY_NO_SIGNAL_FALLBACK] ?: true,
            resumeMusicAfterCallsEnabled = prefs[KEY_RESUME_MUSIC_AFTER_CALLS] ?: false,
            clientCallCalendarLogEnabled = prefs[KEY_CLIENT_CALL_CALENDAR_LOG] ?: false,
            outOfOfficeAutoReplyEnabled = prefs[KEY_OUT_OF_OFFICE_AUTO_REPLY] ?: false,
            drivingAutoReplyEnabled = prefs[KEY_DRIVING_AUTO_REPLY] ?: false,
            autoTidyRecentsEnabled = prefs[KEY_AUTO_TIDY_RECENTS] ?: false,
            doubleCallGuardEnabled = prefs[KEY_DOUBLE_CALL_GUARD] ?: true,
            lowBatteryCallHelperEnabled = prefs[KEY_LOW_BATTERY_CALL_HELPER] ?: true,
            holdReminderEnabled = prefs[KEY_HOLD_REMINDER] ?: true,
            assistedDialingEnabled = prefs[KEY_ASSISTED_DIALING] ?: true,
            wrongNumberCheckEnabled = prefs[KEY_WRONG_NUMBER_CHECK] ?: true,
            vibrateOnCallConnected = prefs[KEY_VIBRATE_ON_CALL_CONNECTED] ?: true,
            autoSpeakerWhenFlatEnabled = prefs[KEY_AUTO_SPEAKER_WHEN_FLAT] ?: false,
            strictFocusShieldEnabled = prefs[KEY_STRICT_FOCUS_SHIELD_ENABLED] ?: false,
            strictFocusShieldUntilMillis = prefs[KEY_STRICT_FOCUS_SHIELD_UNTIL] ?: 0L,
            personalUpiId = prefs[KEY_PERSONAL_UPI_ID] ?: "",
            personalUpiName = prefs[KEY_PERSONAL_UPI_NAME] ?: "",
            headsetAutoAnswerMode = headsetMode,
            headsetAutoAnswerDelaySeconds = (prefs[KEY_HEADSET_AUTO_ANSWER_DELAY_SECONDS] ?: 5).coerceIn(1, 30),
            raiseToEarSwitchEnabled = prefs[KEY_RAISE_TO_EAR_SWITCH] ?: false,
            simRoutingRules = simRules,
            focusShieldAutoReplyEnabled = prefs[KEY_FOCUS_SHIELD_AUTO_REPLY_ENABLED] ?: false,
            focusShieldAutoReplyMessage = prefs[KEY_FOCUS_SHIELD_AUTO_REPLY_MESSAGE]
                ?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_FOCUS_SHIELD_AUTO_REPLY_MESSAGE,
            deliveryPassEnabled = prefs[KEY_DELIVERY_PASS_ENABLED] ?: false,
            deliveryPassUntilMillis = prefs[KEY_DELIVERY_PASS_UNTIL] ?: 0L,
            vipUrgentRingMode = vipUrgentMode,
            autoSilenceUnknownDuringMeetings = prefs[KEY_AUTO_SILENCE_DURING_MEETINGS] ?: false,
            whisperPinnedNoteOnHeadset = prefs[KEY_WHISPER_PINNED_NOTE_HEADSET] ?: false,
            callDurationNudgeMode = durationNudgeMode,
            myCardPhone = prefs[KEY_MY_CARD_PHONE] ?: "",
            myCardEmail = prefs[KEY_MY_CARD_EMAIL] ?: "",
            myCardHomeAddress = prefs[KEY_MY_CARD_HOME_ADDRESS] ?: "",
            myCardOfficeAddress = prefs[KEY_MY_CARD_OFFICE_ADDRESS] ?: "",
            myCardMapLink = prefs[KEY_MY_CARD_MAP_LINK] ?: "",
            workSimAccountId = prefs[KEY_WORK_SIM_ACCOUNT_ID] ?: "",
            workSimLabel = prefs[KEY_WORK_SIM_LABEL] ?: "",
            workSimQuietManualEnabled = prefs[KEY_WORK_SIM_QUIET_MANUAL] ?: false,
            workSimQuietScheduleEnabled = prefs[KEY_WORK_SIM_QUIET_SCHEDULE] ?: false,
            workSimQuietStartMinute = prefs[KEY_WORK_SIM_QUIET_START] ?: (19 * 60),
            workSimQuietEndMinute = prefs[KEY_WORK_SIM_QUIET_END] ?: (9 * 60),
            workSimQuietWeekends = prefs[KEY_WORK_SIM_QUIET_WEEKENDS] ?: true,
            autoMuteConferenceBridges = prefs[KEY_AUTO_MUTE_CONFERENCE_BRIDGES] ?: false,
            autoSpeakerHelplines = prefs[KEY_AUTO_SPEAKER_HELPLINES] ?: false,
            flashOnRingMode = flashOnRingMode,
            redactSensitiveSnippetsOnVaultExport = prefs[KEY_REDACT_SENSITIVE_SNIPPETS_VAULT] ?: false,
            biometricLockPaymentLedger = prefs[KEY_BIOMETRIC_LOCK_PAYMENT_LEDGER] ?: false,
            biometricLockVoiceMemos = prefs[KEY_BIOMETRIC_LOCK_VOICE_MEMOS] ?: false,
            biometricLockCallInsights = prefs[KEY_BIOMETRIC_LOCK_CALL_INSIGHTS] ?: false,
            biometricLockVaultBackup = prefs[KEY_BIOMETRIC_LOCK_VAULT_BACKUP] ?: false,
            guestDialerModeEnabled = prefs[KEY_GUEST_DIALER_MODE_ENABLED] ?: false,
            dailyDigestEnabled = prefs[KEY_DAILY_DIGEST_ENABLED] ?: false,
            dailyDigestHour = (prefs[KEY_DAILY_DIGEST_HOUR] ?: 19).coerceIn(0, 23),
            dailyDigestMinute = (prefs[KEY_DAILY_DIGEST_MINUTE] ?: 30).coerceIn(0, 59),
            safeExitCallerName = (prefs[KEY_SAFE_EXIT_CALLER_NAME] ?: "Office").ifBlank { "Office" },
            safeExitDelaySeconds = (prefs[KEY_SAFE_EXIT_DELAY_SECONDS] ?: 30).coerceIn(5, 600),
            defaultReminderDestination = defaultReminderDest,
            internationalQuietHoursGuardEnabled = prefs[KEY_INTL_QUIET_HOURS_GUARD] ?: true,
            defaultQuickAliasCadence = defaultQuickAliasCadence,
            accidentalDialGuardMode = accidentalDialGuard,
            politePingMessage = prefs[KEY_POLITE_PING_MESSAGE]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_POLITE_PING_MESSAGE,
            keepScreenAwakeOnKeypadOrHold = prefs[KEY_KEEP_SCREEN_AWAKE_KEYPAD_HOLD] ?: true,
            unansweredCallSendNoteEnabled = prefs[KEY_UNANSWERED_CALL_SEND_NOTE_ENABLED] ?: true,
            voiceDictationLanguageTag = prefs[KEY_VOICE_DICTATION_LANGUAGE_TAG]
                ?: AppSettings.DEFAULT_VOICE_DICTATION_LANGUAGE,
            showCalendarContextOnInCall = prefs[KEY_SHOW_CALENDAR_CONTEXT_ON_INCALL] ?: true,
            contactsSyncEnabled = prefs[KEY_CONTACTS_SYNC_ENABLED] ?: true,
            contactsSyncAccountName = prefs[KEY_CONTACTS_SYNC_ACCOUNT_NAME] ?: "",
            contactsSyncAccountType = prefs[KEY_CONTACTS_SYNC_ACCOUNT_TYPE] ?: "",
            lastVaultBackupAtMillis = prefs[KEY_LAST_VAULT_BACKUP_AT] ?: 0L,
            vaultBackupNudgeDismissedAtMillis = prefs[KEY_VAULT_BACKUP_NUDGE_DISMISSED_AT] ?: 0L,
        )
    }

    companion object {
        /** Wipes the shared settings store (tests: settings written by one test must not leak). */
        @androidx.annotation.VisibleForTesting
        fun clearAllForTest(context: Context) {
            kotlinx.coroutines.runBlocking {
                context.applicationContext.myPhoneDataStore.edit { it.clear() }
            }
        }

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
        private val KEY_WORK_CONTACTS_QUIET = booleanPreferencesKey("work_contacts_quiet_enabled")
        private val KEY_NO_SIGNAL_FALLBACK = booleanPreferencesKey("no_signal_fallback_enabled")
        private val KEY_RESUME_MUSIC_AFTER_CALLS = booleanPreferencesKey("resume_music_after_calls_enabled")
        private val KEY_CLIENT_CALL_CALENDAR_LOG = booleanPreferencesKey("client_call_calendar_log_enabled")
        private val KEY_OUT_OF_OFFICE_AUTO_REPLY = booleanPreferencesKey("out_of_office_auto_reply_enabled")
        private val KEY_DRIVING_AUTO_REPLY = booleanPreferencesKey("driving_auto_reply_enabled")
        private val KEY_AUTO_TIDY_RECENTS = booleanPreferencesKey("auto_tidy_recents_enabled")
        private val KEY_DOUBLE_CALL_GUARD = booleanPreferencesKey("double_call_guard_enabled")
        private val KEY_LOW_BATTERY_CALL_HELPER = booleanPreferencesKey("low_battery_call_helper_enabled")
        private val KEY_HOLD_REMINDER = booleanPreferencesKey("hold_reminder_enabled")
        private val KEY_ASSISTED_DIALING = booleanPreferencesKey("assisted_dialing_enabled")
        private val KEY_WRONG_NUMBER_CHECK = booleanPreferencesKey("wrong_number_check_enabled")
        private val KEY_VIBRATE_ON_CALL_CONNECTED = booleanPreferencesKey("vibrate_on_call_connected")
        private val KEY_AUTO_SPEAKER_WHEN_FLAT = booleanPreferencesKey("auto_speaker_when_flat_enabled")
        private val KEY_STRICT_FOCUS_SHIELD_ENABLED = booleanPreferencesKey("strict_focus_shield_enabled")
        private val KEY_STRICT_FOCUS_SHIELD_UNTIL = longPreferencesKey("strict_focus_shield_until_millis")
        private val KEY_PERSONAL_UPI_ID = stringPreferencesKey("personal_upi_id")
        private val KEY_PERSONAL_UPI_NAME = stringPreferencesKey("personal_upi_name")
        private val KEY_HEADSET_AUTO_ANSWER_MODE = stringPreferencesKey("headset_auto_answer_mode")
        private val KEY_HEADSET_AUTO_ANSWER_DELAY_SECONDS = intPreferencesKey("headset_auto_answer_delay_seconds")
        private val KEY_RAISE_TO_EAR_SWITCH = booleanPreferencesKey("raise_to_ear_switch_enabled")
        private val KEY_SIM_ROUTING_RULES = stringPreferencesKey("sim_routing_rules_json")
        private val KEY_FOCUS_SHIELD_AUTO_REPLY_ENABLED = booleanPreferencesKey("focus_shield_auto_reply_enabled")
        private val KEY_FOCUS_SHIELD_AUTO_REPLY_MESSAGE = stringPreferencesKey("focus_shield_auto_reply_message")
        private val KEY_DELIVERY_PASS_ENABLED = booleanPreferencesKey("delivery_pass_enabled")
        private val KEY_DELIVERY_PASS_UNTIL = longPreferencesKey("delivery_pass_until_millis")
        private val KEY_VIP_URGENT_RING_MODE = stringPreferencesKey("vip_urgent_ring_mode")
        private val KEY_AUTO_SILENCE_DURING_MEETINGS = booleanPreferencesKey("auto_silence_unknown_during_meetings")
        private val KEY_WHISPER_PINNED_NOTE_HEADSET = booleanPreferencesKey("whisper_pinned_note_on_headset")
        private val KEY_CALL_DURATION_NUDGE_MODE = stringPreferencesKey("call_duration_nudge_mode")
        private val KEY_MY_CARD_PHONE = stringPreferencesKey("my_card_phone")
        private val KEY_MY_CARD_EMAIL = stringPreferencesKey("my_card_email")
        private val KEY_MY_CARD_HOME_ADDRESS = stringPreferencesKey("my_card_home_address")
        private val KEY_MY_CARD_OFFICE_ADDRESS = stringPreferencesKey("my_card_office_address")
        private val KEY_MY_CARD_MAP_LINK = stringPreferencesKey("my_card_map_link")
        private val KEY_WORK_SIM_ACCOUNT_ID = stringPreferencesKey("work_sim_account_id")
        private val KEY_WORK_SIM_LABEL = stringPreferencesKey("work_sim_label")
        private val KEY_WORK_SIM_QUIET_MANUAL = booleanPreferencesKey("work_sim_quiet_manual_enabled")
        private val KEY_WORK_SIM_QUIET_SCHEDULE = booleanPreferencesKey("work_sim_quiet_schedule_enabled")
        private val KEY_WORK_SIM_QUIET_START = intPreferencesKey("work_sim_quiet_start_minute")
        private val KEY_WORK_SIM_QUIET_END = intPreferencesKey("work_sim_quiet_end_minute")
        private val KEY_WORK_SIM_QUIET_WEEKENDS = booleanPreferencesKey("work_sim_quiet_weekends")
        private val KEY_AUTO_MUTE_CONFERENCE_BRIDGES = booleanPreferencesKey("auto_mute_conference_bridges")
        private val KEY_AUTO_SPEAKER_HELPLINES = booleanPreferencesKey("auto_speaker_helplines")
        private val KEY_FLASH_ON_RING_MODE = stringPreferencesKey("flash_on_ring_mode")
        private val KEY_REDACT_SENSITIVE_SNIPPETS_VAULT = booleanPreferencesKey("redact_sensitive_snippets_vault")
        private val KEY_BIOMETRIC_LOCK_PAYMENT_LEDGER = booleanPreferencesKey("biometric_lock_payment_ledger")
        private val KEY_BIOMETRIC_LOCK_VOICE_MEMOS = booleanPreferencesKey("biometric_lock_voice_memos")
        private val KEY_BIOMETRIC_LOCK_CALL_INSIGHTS = booleanPreferencesKey("biometric_lock_call_insights")
        private val KEY_BIOMETRIC_LOCK_VAULT_BACKUP = booleanPreferencesKey("biometric_lock_vault_backup")
        private val KEY_GUEST_DIALER_MODE_ENABLED = booleanPreferencesKey("guest_dialer_mode_enabled")
        private val KEY_DAILY_DIGEST_ENABLED = booleanPreferencesKey("daily_digest_enabled")
        private val KEY_DAILY_DIGEST_HOUR = intPreferencesKey("daily_digest_hour")
        private val KEY_DAILY_DIGEST_MINUTE = intPreferencesKey("daily_digest_minute")
        private val KEY_SAFE_EXIT_CALLER_NAME = stringPreferencesKey("safe_exit_caller_name")
        private val KEY_SAFE_EXIT_DELAY_SECONDS = intPreferencesKey("safe_exit_delay_seconds")
        private val KEY_DEFAULT_REMINDER_DESTINATION = stringPreferencesKey("default_reminder_destination")
        private val KEY_INTL_QUIET_HOURS_GUARD = booleanPreferencesKey("international_quiet_hours_guard_enabled")
        private val KEY_DEFAULT_QUICK_ALIAS_CADENCE = stringPreferencesKey("default_quick_alias_cadence")
        private val KEY_ACCIDENTAL_DIAL_GUARD_MODE = stringPreferencesKey("accidental_dial_guard_mode")
        private val KEY_POLITE_PING_MESSAGE = stringPreferencesKey("polite_ping_message")
        private val KEY_KEEP_SCREEN_AWAKE_KEYPAD_HOLD = booleanPreferencesKey("keep_screen_awake_keypad_hold")
        private val KEY_UNANSWERED_CALL_SEND_NOTE_ENABLED = booleanPreferencesKey("unanswered_call_send_note_enabled")
        private val KEY_VOICE_DICTATION_LANGUAGE_TAG = stringPreferencesKey("voice_dictation_language_tag")
        private val KEY_SHOW_CALENDAR_CONTEXT_ON_INCALL = booleanPreferencesKey("show_calendar_context_on_incall")
        private val KEY_CONTACTS_SYNC_ENABLED = booleanPreferencesKey("contacts_sync_enabled")
        private val KEY_CONTACTS_SYNC_ACCOUNT_NAME = stringPreferencesKey("contacts_sync_account_name")
        private val KEY_CONTACTS_SYNC_ACCOUNT_TYPE = stringPreferencesKey("contacts_sync_account_type")
        private val KEY_LAST_VAULT_BACKUP_AT = longPreferencesKey("last_vault_backup_at_millis")
        private val KEY_VAULT_BACKUP_NUDGE_DISMISSED_AT = longPreferencesKey("vault_backup_nudge_dismissed_at_millis")
    }
}
