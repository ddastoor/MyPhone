package com.myphone.dialer.data

import android.content.ContentResolver
import android.net.Uri
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.export.VaultBackupCapabilityAdapter
import com.myphone.dialer.domain.export.VaultBackupCategory
import com.myphone.dialer.domain.export.VaultBackupPreview
import com.myphone.dialer.domain.export.VaultDeviceCapabilities
import com.myphone.dialer.domain.export.VaultInventorySnapshot
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.SimRoutingRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import com.myphone.dialer.system.runCatchingLogged

@Serializable
data class VaultAppSettingsDto(
    val blockUnknownPrivate: Boolean = false,
    val allowContactsBypassPatterns: Boolean = true,
    val filterSuspectedSpam: Boolean = false,
    val showCallerAndSpamId: Boolean = true,
    val themeMode: String = ThemeMode.SYSTEM.name,
    val dynamicColorEnabled: Boolean = true,
    val contactSortOrder: String = ContactSortOrder.FIRST_NAME.name,
    val nameDisplayFormat: String = NameDisplayFormat.FIRST_LAST.name,
    val dialpadTonesEnabled: Boolean = true,
    val vibrateOnCallActions: Boolean = true,
    val voicemailNumber: String = "",
    val quickResponses: List<String> = AppSettings.DEFAULT_QUICK_RESPONSES,
    val defaultCountryIsoOverride: String = "",
    val allowRepeatCallerBreakthrough: Boolean = false,
    val blockingScheduleMode: String = "STRICTLY_ALL",
    val customScheduleStartMinute: Int = 22 * 60,
    val customScheduleEndMinute: Int = 7 * 60,
    val flipToSilenceEnabled: Boolean = true,
    val callerIdAnnouncerMode: String = CallerIdAnnouncerMode.NEVER.name,
    val spamProtectionMode: String = "WARN_ONLY",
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
    val headsetAutoAnswerMode: String = HeadsetAutoAnswerMode.OFF.name,
    val headsetAutoAnswerDelaySeconds: Int = 5,
    val raiseToEarSwitchEnabled: Boolean = false,
    val simRoutingRules: List<SimRoutingRule> = emptyList(),
    val focusShieldAutoReplyEnabled: Boolean = false,
    val focusShieldAutoReplyMessage: String = AppSettings.DEFAULT_FOCUS_SHIELD_AUTO_REPLY_MESSAGE,
    val deliveryPassEnabled: Boolean = false,
    val deliveryPassUntilMillis: Long = 0L,
    val vipUrgentRingMode: String = VipUrgentRingMode.SECOND_CALL_WITHIN_2M.name,
    val autoSilenceUnknownDuringMeetings: Boolean = false,
    val whisperPinnedNoteOnHeadset: Boolean = false,
    val callDurationNudgeMode: String = CallDurationNudgeMode.THIRTY_AND_FIFTY_FIVE.name,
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
    val flashOnRingMode: String = FlashOnRingMode.OFF.name,
    val redactSensitiveSnippetsOnVaultExport: Boolean = false,
    val biometricLockPaymentLedger: Boolean = false,
    val biometricLockVoiceMemos: Boolean = false,
    val biometricLockCallInsights: Boolean = false,
    val biometricLockVaultBackup: Boolean = false,
    val dailyDigestEnabled: Boolean = false,
    val dailyDigestHour: Int = 19,
    val dailyDigestMinute: Int = 30,
    val safeExitCallerName: String = "Office",
    val safeExitDelaySeconds: Int = 30,
    val defaultReminderDestination: String = ReminderDestination.IN_APP.name,
    val internationalQuietHoursGuardEnabled: Boolean = true,
    val defaultQuickAliasCadence: String = QuickAliasReminderCadence.MONTHLY.name,
    val accidentalDialGuardMode: String = AccidentalDialGuardMode.UNDO_2S.name,
    val politePingMessage: String = AppSettings.DEFAULT_POLITE_PING_MESSAGE,
    val keepScreenAwakeOnKeypadOrHold: Boolean = true,
    val unansweredCallSendNoteEnabled: Boolean = true,
    val voiceDictationLanguageTag: String = AppSettings.DEFAULT_VOICE_DICTATION_LANGUAGE,
    val showCalendarContextOnInCall: Boolean = true,
    val contactsSyncEnabled: Boolean = true,
    val contactsSyncAccountName: String = "",
    val contactsSyncAccountType: String = "",
)

@Serializable
data class VaultBlockRuleDto(
    val rawPattern: String,
    val label: String = "",
    val enabled: Boolean = true,
    val createdAtMillis: Long = 0L,
    val expiresAtMillis: Long? = null,
)

@Serializable
data class VaultIvrShortcutDto(
    val phoneNumber: String,
    val label: String,
    val dtmfSequence: String,
    val createdAtMillis: Long = 0L,
)

@Serializable
data class VaultCallNoteDto(
    val callLogId: Long? = null,
    val sessionKey: String? = null,
    val phoneNumber: String,
    val noteText: String,
    val callTimestampMillis: Long,
    val updatedAtMillis: Long,
)

@Serializable
data class VaultSpeedDialDto(
    val digit: Int,
    val phoneNumber: String,
    val displayLabel: String = "",
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class VaultPreferredSimDto(
    val phoneKey: String = "",
    val phoneNumber: String,
    val accountId: String,
    val componentName: String,
    val simLabel: String,
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class VaultSpamReputationDto(
    val phoneKey: String = "",
    val displayNumber: String,
    val verdict: String,
    val category: String = SpamCategory.NONE.name,
    val reason: String = "",
    val reportCount: Int = 1,
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class VaultStayInTouchDto(
    val contactKey: String,
    val displayName: String = "",
    val phoneNumber: String = "",
    val cadenceDays: Int,
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class VaultCallbackReminderDto(
    val phoneKey: String = "",
    val phoneNumber: String,
    val displayName: String = "",
    val noteText: String = "",
    val remindAtMillis: Long,
    val status: String = CallbackReminderStatus.PENDING.name,
    val recurrence: String = CallbackReminderRecurrence.NONE.name,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class VaultLocalContactDto(
    val displayName: String,
    val phoneNumber: String,
    val numberType: String = "Mobile",
    val isFavorite: Boolean = false,
    val email: String = "",
    val notes: String = "",
    val expiresAtMillis: Long? = null,
    val postalAddress: String? = null,
    val birthday: String? = null,
    val anniversary: String? = null,
)

@Serializable
data class VaultContactUpiDto(
    val phoneKey: String = "",
    val rawNumber: String,
    val upiId: String,
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class VaultContactTagDto(
    val phoneKey: String = "",
    val rawNumber: String,
    val tag: String,
    val createdAtMillis: Long = 0L,
)

@Serializable
data class VaultStarredCallDto(
    val callLogId: Long? = null,
    val normalizedNumber: String,
    val callTimestampMillis: Long,
    val createdAtMillis: Long = 0L,
)

@Serializable
data class VaultPaymentLedgerDto(
    val phoneKey: String = "",
    val displayName: String = "",
    val rawNumber: String = "",
    val amountText: String,
    val currencySymbol: String = "₹",
    val note: String = "",
    val upiAppLabel: String = "",
    val paidAtMillis: Long = 0L,
)

@Serializable
data class VaultQuickSnippetDto(
    val label: String,
    val value: String,
    val sensitive: Boolean = true,
    val sortOrder: Int = 0,
    val updatedAtMillis: Long = 0L,
    /** True when [value] was masked on export ("Redact sensitive snippets"), so it is not the real value. */
    val redacted: Boolean = false,
) {
    /** Older backups have no [redacted] flag: their masked values look like "••••1234". */
    fun isMaskedValue(): Boolean =
        redacted || (sensitive && MASKED_SNIPPET_VALUE_REGEX.matches(value.trim()))
}

private val MASKED_SNIPPET_VALUE_REGEX = Regex("^••••.{0,4}$")

@Serializable
data class VaultTalkingPointDto(
    val phoneKey: String,
    val text: String,
    val checked: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class VaultContactCallPrefDto(
    val targetKey: String,
    val startMuted: Boolean = false,
    val vibrationPattern: String = VibrationPatternType.DEFAULT.name,
    val ringtoneUri: String = "",
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class VaultQuickAliasDto(
    val phoneKey: String = "",
    val displayNumber: String,
    val aliasName: String,
    val reminderCadence: String = QuickAliasReminderCadence.MONTHLY.name,
    val nextRemindAtMillis: Long? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class VaultTempAllowlistDto(
    val rawPattern: String,
    val label: String = "",
    val breakThroughSilent: Boolean = true,
    val expiresAtMillis: Long,
    val createdAtMillis: Long = 0L,
)

@Serializable
data class MyPhoneVaultPayload(
    val version: Int,
    val exportedAtMillis: Long,
    val settings: VaultAppSettingsDto = VaultAppSettingsDto(),
    val blockRules: List<VaultBlockRuleDto> = emptyList(),
    val ivrShortcuts: List<VaultIvrShortcutDto> = emptyList(),
    val callNotes: List<VaultCallNoteDto> = emptyList(),
    val speedDials: List<VaultSpeedDialDto> = emptyList(),
    val preferredSims: List<VaultPreferredSimDto> = emptyList(),
    val spamReputations: List<VaultSpamReputationDto> = emptyList(),
    val stayInTouchCadences: List<VaultStayInTouchDto> = emptyList(),
    val callbackReminders: List<VaultCallbackReminderDto> = emptyList(),
    val localContacts: List<VaultLocalContactDto> = emptyList(),
    val contactUpiIds: List<VaultContactUpiDto> = emptyList(),
    val contactTags: List<VaultContactTagDto> = emptyList(),
    val starredCalls: List<VaultStarredCallDto> = emptyList(),
    val paymentLedger: List<VaultPaymentLedgerDto> = emptyList(),
    val quickSnippets: List<VaultQuickSnippetDto> = emptyList(),
    val talkingPoints: List<VaultTalkingPointDto> = emptyList(),
    val contactCallPrefs: List<VaultContactCallPrefDto> = emptyList(),
    val quickAliases: List<VaultQuickAliasDto> = emptyList(),
    val tempAllowlist: List<VaultTempAllowlistDto> = emptyList(),
    val includedCategories: List<String> = emptyList(),
    /**
     * Parts that couldn't be read when the backup was made (named like the fields above, or
     * "settings"). Restoring leaves these alone on the phone, even with "Replace selected".
     */
    val unreadableSections: List<String> = emptyList(),
)

data class VaultExportSummary(
    val blockRulesCount: Int,
    val ivrShortcutsCount: Int,
    val callNotesCount: Int,
    val speedDialsCount: Int,
    val preferredSimsCount: Int,
    val spamReputationsCount: Int,
    val stayInTouchCount: Int,
    val callbackRemindersCount: Int,
    val localContactsCount: Int,
    val contactUpiIdsCount: Int = 0,
    val contactTagsCount: Int = 0,
    val starredCallsCount: Int = 0,
    val paymentLedgerCount: Int = 0,
    val quickSnippetsCount: Int = 0,
    val talkingPointsCount: Int = 0,
    val contactCallPrefsCount: Int = 0,
    val quickAliasesCount: Int = 0,
    val tempAllowlistCount: Int = 0,
) {
    val totalRecords: Int
        get() = blockRulesCount + ivrShortcutsCount + callNotesCount + speedDialsCount +
            preferredSimsCount + spamReputationsCount + stayInTouchCount +
            callbackRemindersCount + localContactsCount + contactUpiIdsCount + contactTagsCount +
            starredCallsCount + paymentLedgerCount + quickSnippetsCount + talkingPointsCount +
            contactCallPrefsCount + quickAliasesCount + tempAllowlistCount
}

data class VaultImportSummary(
    val blockRulesRestored: Int,
    val ivrShortcutsRestored: Int,
    val callNotesRestored: Int,
    val speedDialsRestored: Int,
    val preferredSimsRestored: Int,
    val spamReputationsRestored: Int,
    val stayInTouchRestored: Int,
    val callbackRemindersRestored: Int,
    val localContactsRestored: Int,
    val contactUpiIdsRestored: Int = 0,
    val contactTagsRestored: Int = 0,
    val starredCallsRestored: Int = 0,
    val paymentLedgerRestored: Int = 0,
    val quickSnippetsRestored: Int = 0,
    val talkingPointsRestored: Int = 0,
    val contactCallPrefsRestored: Int = 0,
    val quickAliasesRestored: Int = 0,
    val tempAllowlistRestored: Int = 0,
    val settingsRestored: Boolean = false,
    val skippedCategories: List<String> = emptyList(),
    val capabilityNotes: List<String> = emptyList(),
) {
    val totalRestored: Int
        get() = blockRulesRestored + ivrShortcutsRestored + callNotesRestored + speedDialsRestored +
            preferredSimsRestored + spamReputationsRestored + stayInTouchRestored +
            callbackRemindersRestored + localContactsRestored + contactUpiIdsRestored + contactTagsRestored +
            starredCallsRestored + paymentLedgerRestored + quickSnippetsRestored + talkingPointsRestored +
            contactCallPrefsRestored + quickAliasesRestored + tempAllowlistRestored
}

class VaultBackupRepository(
    private val settingsRepository: SettingsRepository,
    private val blockedNumbersRepository: BlockedNumbersRepository,
    private val ivrShortcutsRepository: IvrShortcutsRepository,
    private val callNotesRepository: CallNotesRepository,
    private val speedDialRepository: SpeedDialRepository,
    private val preferredSimRepository: PreferredSimRepository,
    private val spamReputationRepository: SpamReputationRepository,
    private val stayInTouchRepository: StayInTouchRepository,
    private val callbackRemindersRepository: CallbackRemindersRepository,
    private val contactsRepository: ContactsRepository,
    private val contactUpiRepository: ContactUpiRepository? = null,
    private val contactTagsRepository: ContactTagsRepository? = null,
    private val starredCallsRepository: StarredCallsRepository? = null,
    private val paymentLedgerRepository: PaymentLedgerRepository? = null,
    private val quickSnippetsRepository: QuickSnippetsRepository? = null,
    private val talkingPointsRepository: TalkingPointsRepository? = null,
    private val contactCallPrefsRepository: ContactCallPrefsRepository? = null,
    private val dbHelper: AppDatabaseHelper? = null,
    private val quickAliasesRepository: QuickAliasesRepository? = null,
    private val tempAllowlistRepository: TempAllowlistRepository? = null,
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun readLocalInventory(nowMillis: Long = System.currentTimeMillis()): VaultInventorySnapshot {
        val unavailable = mutableSetOf<VaultBackupCategory>()

        val blockRulesRes = runCatchingLogged { blockedNumbersRepository.getRulesSnapshot().size }
        val spamRes = runCatchingLogged { spamReputationRepository.getAllRecordsSnapshot().size }
        val tempAllowRes = runCatchingLogged { tempAllowlistRepository?.getAllActiveSnapshot(nowMillis)?.size ?: 0 }
        if (blockRulesRes.isFailure && spamRes.isFailure) {
            unavailable.add(VaultBackupCategory.BLOCKING_AND_SPAM)
        }
        val blockingCount = blockRulesRes.getOrDefault(0) + spamRes.getOrDefault(0) + tempAllowRes.getOrDefault(0)

        val tagsRes = runCatchingLogged { contactTagsRepository?.snapshot()?.size ?: 0 }
        val speedDialsRes = runCatchingLogged { speedDialRepository.getSpeedDialsSnapshot().size }
        val simsRes = runCatchingLogged { preferredSimRepository.getAllRecordsSnapshot().size }
        val callPrefsRes = runCatchingLogged { contactCallPrefsRepository?.getAllSnapshot()?.size ?: 0 }
        val sitRes = runCatchingLogged { stayInTouchRepository.getAllRecordsSnapshot().size }
        val localContactsRes = runCatchingLogged {
            contactsRepository.getLocalContactsSnapshot(includeExpired = false, nowMillis = nowMillis).size
        }
        val quickAliasesRes = runCatchingLogged { quickAliasesRepository?.getAllAliasesSnapshot()?.size ?: 0 }
        val contactsResults = listOf(tagsRes, speedDialsRes, simsRes, callPrefsRes, sitRes, localContactsRes, quickAliasesRes)
        if (contactsResults.all { it.isFailure }) {
            unavailable.add(VaultBackupCategory.CONTACTS_AND_ORGANIZATION)
        }
        val contactsCount = contactsResults.sumOf { it.getOrDefault(0) }

        val notesRes = runCatchingLogged { callNotesRepository.getNotesSnapshot().size }
        val starredRes = runCatchingLogged { starredCallsRepository?.readAll()?.size ?: 0 }
        val talkingRes = runCatchingLogged { talkingPointsRepository?.getAllSnapshot()?.size ?: 0 }
        val remindersRes = runCatchingLogged { callbackRemindersRepository.getAllRemindersSnapshot().size }
        val memoryResults = listOf(notesRes, starredRes, talkingRes, remindersRes)
        if (memoryResults.all { it.isFailure }) {
            unavailable.add(VaultBackupCategory.CALL_MEMORY_AND_REMINDERS)
        }
        val memoryCount = memoryResults.sumOf { it.getOrDefault(0) }

        val ledgerRes = runCatchingLogged { paymentLedgerRepository?.readAll()?.size ?: 0 }
        val upiRes = runCatchingLogged { contactUpiRepository?.snapshot()?.size ?: 0 }
        val snippetsRes = runCatchingLogged { quickSnippetsRepository?.getAllSnapshot()?.size ?: 0 }
        val ivrRes = runCatchingLogged { ivrShortcutsRepository.getShortcutsSnapshot().size }
        val prodResults = listOf(ledgerRes, upiRes, snippetsRes, ivrRes)
        if (prodResults.all { it.isFailure }) {
            unavailable.add(VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS)
        }
        val prodCount = prodResults.sumOf { it.getOrDefault(0) }

        val settingsOk = runCatchingLogged { settingsRepository.readSnapshotBlocking() }.isSuccess
        if (!settingsOk) {
            unavailable.add(VaultBackupCategory.APP_SETTINGS)
        }

        return VaultInventorySnapshot(
            countsByCategory = mapOf(
                VaultBackupCategory.BLOCKING_AND_SPAM to blockingCount,
                VaultBackupCategory.CONTACTS_AND_ORGANIZATION to contactsCount,
                VaultBackupCategory.CALL_MEMORY_AND_REMINDERS to memoryCount,
                VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS to prodCount,
                VaultBackupCategory.APP_SETTINGS to if (settingsOk) 1 else 0,
            ),
            unavailableCategories = unavailable,
        )
    }

    fun exportVaultJson(
        nowMillis: Long = System.currentTimeMillis(),
        selectedCategories: Set<VaultBackupCategory> = VaultBackupCategory.entries.toSet(),
    ): String {
        val includeBlocking = VaultBackupCategory.BLOCKING_AND_SPAM in selectedCategories
        val includeContacts = VaultBackupCategory.CONTACTS_AND_ORGANIZATION in selectedCategories
        val includeMemory = VaultBackupCategory.CALL_MEMORY_AND_REMINDERS in selectedCategories
        val includeProd = VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS in selectedCategories
        val includeSettings = VaultBackupCategory.APP_SETTINGS in selectedCategories

        // A part that can't be read is recorded as unreadable, not saved as empty (or as default
        // settings): restoring with "Replace selected" would otherwise wipe that data on the phone.
        val unreadableSections = mutableListOf<String>()
        val settingsRead = runCatchingLogged { settingsRepository.readSnapshotBlocking() }
        if (includeSettings && settingsRead.isFailure) unreadableSections += SECTION_SETTINGS
        val currentSettings = settingsRead.getOrDefault(AppSettings())
        fun <T> exportSection(section: String, read: () -> List<T>): List<T> =
            runCatchingLogged(read).getOrElse {
                unreadableSections += section
                emptyList()
            }
        val payload = MyPhoneVaultPayload(
            version = CURRENT_VAULT_VERSION,
            exportedAtMillis = nowMillis,
            settings = if (includeSettings) currentSettings.toVaultDto() else VaultAppSettingsDto(),
            blockRules = if (includeBlocking) {
                exportSection("blockRules") {
                    blockedNumbersRepository.getRulesSnapshot().map { rule ->
                        VaultBlockRuleDto(
                            rawPattern = rule.rawPattern,
                            label = rule.label,
                            enabled = rule.enabled,
                            createdAtMillis = rule.createdAtMillis,
                            expiresAtMillis = rule.expiresAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            ivrShortcuts = if (includeProd) {
                exportSection("ivrShortcuts") {
                    ivrShortcutsRepository.getShortcutsSnapshot().map { shortcut ->
                        VaultIvrShortcutDto(
                            phoneNumber = shortcut.phoneNumber,
                            label = shortcut.label,
                            dtmfSequence = shortcut.dtmfSequence,
                            createdAtMillis = shortcut.createdAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            callNotes = if (includeMemory) {
                exportSection("callNotes") {
                    callNotesRepository.getNotesSnapshot().map { note ->
                        VaultCallNoteDto(
                            callLogId = note.callLogId,
                            sessionKey = note.sessionKey,
                            phoneNumber = note.phoneNumber,
                            noteText = note.noteText,
                            callTimestampMillis = note.callTimestampMillis,
                            updatedAtMillis = note.updatedAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            speedDials = if (includeContacts) {
                exportSection("speedDials") {
                    speedDialRepository.getSpeedDialsSnapshot().values.map { sd ->
                        VaultSpeedDialDto(
                            digit = sd.digit,
                            phoneNumber = sd.phoneNumber,
                            displayLabel = sd.displayLabel,
                            updatedAtMillis = sd.updatedAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            preferredSims = if (includeContacts) {
                exportSection("preferredSims") {
                    preferredSimRepository.getAllRecordsSnapshot().map { pref ->
                        VaultPreferredSimDto(
                            phoneKey = pref.phoneKey,
                            phoneNumber = pref.phoneNumber,
                            accountId = pref.accountId,
                            componentName = pref.componentName,
                            simLabel = pref.simLabel,
                            updatedAtMillis = pref.updatedAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            spamReputations = if (includeBlocking) {
                exportSection("spamReputations") {
                    spamReputationRepository.getAllRecordsSnapshot().map { rep ->
                        VaultSpamReputationDto(
                            phoneKey = rep.phoneKey,
                            displayNumber = rep.displayNumber,
                            verdict = rep.verdict.name,
                            category = rep.category.name,
                            reason = rep.reason,
                            reportCount = rep.reportCount,
                            updatedAtMillis = rep.updatedAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            stayInTouchCadences = if (includeContacts) {
                exportSection("stayInTouchCadences") {
                    stayInTouchRepository.getAllRecordsSnapshot().map { sit ->
                        VaultStayInTouchDto(
                            contactKey = sit.contactKey,
                            displayName = sit.displayName,
                            phoneNumber = sit.phoneNumber,
                            cadenceDays = sit.cadenceDays,
                            updatedAtMillis = sit.updatedAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            callbackReminders = if (includeMemory) {
                exportSection("callbackReminders") {
                    callbackRemindersRepository.getAllRemindersSnapshot().map { rem ->
                        VaultCallbackReminderDto(
                            phoneKey = rem.phoneKey,
                            phoneNumber = rem.phoneNumber,
                            displayName = rem.displayName,
                            noteText = rem.noteText,
                            remindAtMillis = rem.remindAtMillis,
                            status = rem.status.name,
                            recurrence = rem.recurrence.name,
                            createdAtMillis = rem.createdAtMillis,
                            updatedAtMillis = rem.updatedAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            localContacts = if (includeContacts) {
                exportSection("localContacts") {
                    contactsRepository.getLocalContactsSnapshot(
                        includeExpired = false,
                        nowMillis = nowMillis,
                    ).map { c ->
                        VaultLocalContactDto(
                            displayName = c.displayName,
                            phoneNumber = c.primaryNumber,
                            numberType = c.phones.firstOrNull()?.label ?: "Mobile",
                            isFavorite = c.isFavorite,
                            email = c.email,
                            notes = c.notes,
                            expiresAtMillis = c.expiresAtMillis,
                            postalAddress = c.postalAddress,
                            birthday = c.birthday,
                            anniversary = c.anniversary,
                        )
                    }
                }
            } else {
                emptyList()
            },
            contactUpiIds = if (includeProd) {
                exportSection("contactUpiIds") {
                    contactUpiRepository?.snapshot().orEmpty().map { rec ->
                        VaultContactUpiDto(
                            phoneKey = rec.phoneKey,
                            rawNumber = rec.rawNumber,
                            upiId = rec.upiId,
                            updatedAtMillis = rec.updatedAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            contactTags = if (includeContacts) {
                exportSection("contactTags") {
                    contactTagsRepository?.snapshot().orEmpty().map { rec ->
                        VaultContactTagDto(
                            phoneKey = rec.phoneKey,
                            rawNumber = rec.rawNumber,
                            tag = rec.tag,
                            createdAtMillis = rec.createdAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            starredCalls = if (includeMemory) {
                exportSection("starredCalls") {
                    starredCallsRepository?.readAll().orEmpty().map { rec ->
                        VaultStarredCallDto(
                            callLogId = rec.callLogId,
                            normalizedNumber = rec.normalizedNumber,
                            callTimestampMillis = rec.callTimestampMillis,
                            createdAtMillis = rec.createdAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            paymentLedger = if (includeProd) {
                exportSection("paymentLedger") {
                    paymentLedgerRepository?.readAll().orEmpty().map { rec ->
                        VaultPaymentLedgerDto(
                            phoneKey = rec.phoneKey,
                            displayName = rec.displayName,
                            rawNumber = rec.rawNumber,
                            amountText = rec.amountText,
                            currencySymbol = rec.currencySymbol,
                            note = rec.note,
                            upiAppLabel = rec.upiAppLabel,
                            paidAtMillis = rec.paidAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            quickSnippets = if (includeProd) {
                exportSection("quickSnippets") {
                    quickSnippetsRepository?.getAllSnapshot().orEmpty().map { snippet ->
                        val redact = currentSettings.redactSensitiveSnippetsOnVaultExport && snippet.sensitive
                        VaultQuickSnippetDto(
                            label = snippet.label,
                            value = if (redact) snippet.maskedValue() else snippet.value,
                            sensitive = snippet.sensitive,
                            sortOrder = snippet.sortOrder,
                            updatedAtMillis = snippet.updatedAtMillis,
                            redacted = redact,
                        )
                    }
                }
            } else {
                emptyList()
            },
            talkingPoints = if (includeMemory) {
                exportSection("talkingPoints") {
                    talkingPointsRepository?.getAllSnapshot().orEmpty().map { item ->
                        VaultTalkingPointDto(
                            phoneKey = item.phoneKey,
                            text = item.text,
                            checked = item.checked,
                            createdAtMillis = item.createdAtMillis,
                            updatedAtMillis = item.updatedAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            contactCallPrefs = if (includeContacts) {
                exportSection("contactCallPrefs") {
                    contactCallPrefsRepository?.getAllSnapshot().orEmpty().map { pref ->
                        VaultContactCallPrefDto(
                            targetKey = pref.targetKey,
                            startMuted = pref.startMuted,
                            vibrationPattern = pref.vibrationPattern.name,
                            ringtoneUri = pref.ringtoneUri,
                            updatedAtMillis = pref.updatedAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            quickAliases = if (includeContacts) {
                exportSection("quickAliases") {
                    quickAliasesRepository?.getAllAliasesSnapshot().orEmpty().map { alias ->
                        VaultQuickAliasDto(
                            phoneKey = alias.phoneKey,
                            displayNumber = alias.displayNumber,
                            aliasName = alias.aliasName,
                            reminderCadence = alias.reminderCadence.name,
                            nextRemindAtMillis = alias.nextRemindAtMillis,
                            createdAtMillis = alias.createdAtMillis,
                            updatedAtMillis = alias.updatedAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            tempAllowlist = if (includeBlocking) {
                exportSection("tempAllowlist") {
                    tempAllowlistRepository?.getAllActiveSnapshot(nowMillis).orEmpty().map { entry ->
                        VaultTempAllowlistDto(
                            rawPattern = entry.rawPattern,
                            label = entry.label,
                            breakThroughSilent = entry.breakThroughSilent,
                            expiresAtMillis = entry.expiresAtMillis,
                            createdAtMillis = entry.createdAtMillis,
                        )
                    }
                }
            } else {
                emptyList()
            },
            includedCategories = selectedCategories.map { it.name },
            unreadableSections = unreadableSections,
        )
        return json.encodeToString(payload)
    }

    fun exportEncryptedVaultJson(
        passphrase: String,
        nowMillis: Long = System.currentTimeMillis(),
        selectedCategories: Set<VaultBackupCategory> = VaultBackupCategory.entries.toSet(),
    ): Result<String> {
        val plain = exportVaultJson(nowMillis, selectedCategories)
        return VaultCryptoCodec.encrypt(plain, passphrase)
    }

    fun exportVaultToStream(
        outputStream: OutputStream,
        passphrase: String? = null,
        selectedCategories: Set<VaultBackupCategory> = VaultBackupCategory.entries.toSet(),
    ): VaultExportSummary {
        val nowMillis = System.currentTimeMillis()
        val payloadText = if (passphrase != null) {
            exportEncryptedVaultJson(passphrase, nowMillis, selectedCategories).getOrThrow()
        } else {
            exportVaultJson(nowMillis, selectedCategories)
        }
        val encoded = payloadText.toByteArray(Charsets.UTF_8)
        outputStream.write(encoded)
        outputStream.flush()
        runCatchingLogged {
            runBlocking(Dispatchers.IO) {
                settingsRepository.markVaultBackedUp(nowMillis)
            }
        }
        val includeBlocking = VaultBackupCategory.BLOCKING_AND_SPAM in selectedCategories
        val includeContacts = VaultBackupCategory.CONTACTS_AND_ORGANIZATION in selectedCategories
        val includeMemory = VaultBackupCategory.CALL_MEMORY_AND_REMINDERS in selectedCategories
        val includeProd = VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS in selectedCategories
        return VaultExportSummary(
            blockRulesCount = if (includeBlocking) runCatchingLogged { blockedNumbersRepository.getRulesSnapshot().size }.getOrDefault(0) else 0,
            ivrShortcutsCount = if (includeProd) runCatchingLogged { ivrShortcutsRepository.getShortcutsSnapshot().size }.getOrDefault(0) else 0,
            callNotesCount = if (includeMemory) runCatchingLogged { callNotesRepository.getNotesSnapshot().size }.getOrDefault(0) else 0,
            speedDialsCount = if (includeContacts) runCatchingLogged { speedDialRepository.getSpeedDialsSnapshot().size }.getOrDefault(0) else 0,
            preferredSimsCount = if (includeContacts) runCatchingLogged { preferredSimRepository.getAllRecordsSnapshot().size }.getOrDefault(0) else 0,
            spamReputationsCount = if (includeBlocking) runCatchingLogged { spamReputationRepository.getAllRecordsSnapshot().size }.getOrDefault(0) else 0,
            stayInTouchCount = if (includeContacts) runCatchingLogged { stayInTouchRepository.getAllRecordsSnapshot().size }.getOrDefault(0) else 0,
            callbackRemindersCount = if (includeMemory) runCatchingLogged { callbackRemindersRepository.getAllRemindersSnapshot().size }.getOrDefault(0) else 0,
            localContactsCount = if (includeContacts) {
                runCatchingLogged {
                    contactsRepository.getLocalContactsSnapshot(
                        includeExpired = false,
                        nowMillis = nowMillis,
                    ).size
                }.getOrDefault(0)
            } else {
                0
            },
            contactUpiIdsCount = if (includeProd) runCatchingLogged { contactUpiRepository?.snapshot()?.size ?: 0 }.getOrDefault(0) else 0,
            contactTagsCount = if (includeContacts) runCatchingLogged { contactTagsRepository?.snapshot()?.size ?: 0 }.getOrDefault(0) else 0,
            starredCallsCount = if (includeMemory) runCatchingLogged { starredCallsRepository?.readAll()?.size ?: 0 }.getOrDefault(0) else 0,
            paymentLedgerCount = if (includeProd) runCatchingLogged { paymentLedgerRepository?.readAll()?.size ?: 0 }.getOrDefault(0) else 0,
            quickSnippetsCount = if (includeProd) runCatchingLogged { quickSnippetsRepository?.getAllSnapshot()?.size ?: 0 }.getOrDefault(0) else 0,
            talkingPointsCount = if (includeMemory) runCatchingLogged { talkingPointsRepository?.getAllSnapshot()?.size ?: 0 }.getOrDefault(0) else 0,
            contactCallPrefsCount = if (includeContacts) runCatchingLogged { contactCallPrefsRepository?.getAllSnapshot()?.size ?: 0 }.getOrDefault(0) else 0,
            quickAliasesCount = if (includeContacts) runCatchingLogged { quickAliasesRepository?.getAllAliasesSnapshot()?.size ?: 0 }.getOrDefault(0) else 0,
            tempAllowlistCount = if (includeBlocking) runCatchingLogged { tempAllowlistRepository?.getAllActiveSnapshot(nowMillis)?.size ?: 0 }.getOrDefault(0) else 0,
        )
    }

    fun exportVaultToFile(
        file: File,
        passphrase: String? = null,
        selectedCategories: Set<VaultBackupCategory> = VaultBackupCategory.entries.toSet(),
    ): Result<VaultExportSummary> = runCatchingLogged {
        file.parentFile?.mkdirs()
        FileOutputStream(file, false).use { stream ->
            exportVaultToStream(stream, passphrase, selectedCategories)
        }
    }

    fun exportVaultToUri(
        contentResolver: ContentResolver,
        uri: Uri,
        passphrase: String? = null,
        selectedCategories: Set<VaultBackupCategory> = VaultBackupCategory.entries.toSet(),
    ): Result<VaultExportSummary> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path ?: return Result.failure(FileNotFoundException("Invalid file URI"))
            return exportVaultToFile(File(path), passphrase, selectedCategories)
        }
        return runCatchingLogged {
            val stream = runCatchingLogged { contentResolver.openOutputStream(uri, "wt") }
                .recoverCatching { contentResolver.openOutputStream(uri, "w") }
                .recoverCatching { contentResolver.openOutputStream(uri) }
                .getOrNull()
                ?: throw IOException("Unable to open destination file for writing")
            stream.use { exportVaultToStream(it, passphrase, selectedCategories) }
        }
    }

    fun inspectVaultJson(
        jsonString: String,
        passphrase: String? = null,
        deviceCapabilities: VaultDeviceCapabilities = VaultDeviceCapabilities(),
    ): Result<VaultBackupPreview> {
        val rawCleaned = jsonString.removePrefix("\uFEFF").trim()
        if (rawCleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Vault backup is empty"))
        }
        val wasEncrypted = VaultCryptoCodec.isEncryptedEnvelope(rawCleaned)
        val cleaned = if (wasEncrypted) {
            if (passphrase == null) {
                return Result.failure(VaultPassphraseRequiredException())
            }
            VaultCryptoCodec.decrypt(rawCleaned, passphrase).getOrElse { err ->
                return Result.failure(err)
            }
        } else {
            rawCleaned
        }
        val payload = runCatchingLogged {
            json.decodeFromString<MyPhoneVaultPayload>(cleaned)
        }.getOrElse { e ->
            return Result.failure(IllegalArgumentException("Invalid MyPhone Vault JSON format", e))
        }
        if (payload.version !in 1..CURRENT_VAULT_VERSION) {
            return Result.failure(
                IllegalArgumentException("Unsupported Vault backup version: ${payload.version}")
            )
        }

        val blockingCount = payload.blockRules.size + payload.spamReputations.size + payload.tempAllowlist.size
        val contactsCount = payload.contactTags.size + payload.speedDials.size +
            payload.preferredSims.size + payload.contactCallPrefs.size +
            payload.stayInTouchCadences.size + payload.localContacts.size + payload.quickAliases.size
        val memoryCount = payload.callNotes.size + payload.starredCalls.size +
            payload.talkingPoints.size + payload.callbackReminders.size
        val prodCount = payload.paymentLedger.size + payload.contactUpiIds.size +
            payload.quickSnippets.size + payload.ivrShortcuts.size

        val declaredCategories = payload.includedCategories
            .mapNotNull { name -> VaultBackupCategory.entries.firstOrNull { it.name == name } }
            .toSet()

        val availableCategories = if (declaredCategories.isNotEmpty()) {
            declaredCategories
        } else {
            // Legacy v1-v2 backup without includedCategories metadata -> all categories available
            VaultBackupCategory.entries.toSet()
        }

        val counts = mapOf(
            VaultBackupCategory.BLOCKING_AND_SPAM to blockingCount,
            VaultBackupCategory.CONTACTS_AND_ORGANIZATION to contactsCount,
            VaultBackupCategory.CALL_MEMORY_AND_REMINDERS to memoryCount,
            VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS to prodCount,
            VaultBackupCategory.APP_SETTINGS to if (VaultBackupCategory.APP_SETTINGS in availableCategories) 1 else 0,
        )
        val totalRecords = blockingCount + contactsCount + memoryCount + prodCount
        val hints = if (VaultBackupCategory.APP_SETTINGS in availableCategories || payload.preferredSims.isNotEmpty()) {
            VaultBackupCapabilityAdapter.collectPreviewHints(payload, deviceCapabilities)
        } else {
            emptyList()
        }

        return Result.success(
            VaultBackupPreview(
                version = payload.version,
                exportedAtMillis = payload.exportedAtMillis,
                wasEncrypted = wasEncrypted,
                payload = payload,
                countsByCategory = counts,
                availableCategories = availableCategories,
                totalRecords = totalRecords,
                capabilityHints = hints,
            ),
        )
    }

    fun applyVaultPreview(
        preview: VaultBackupPreview,
        selectedCategories: Set<VaultBackupCategory> = preview.availableCategories,
        replaceExisting: Boolean = false,
        deviceCapabilities: VaultDeviceCapabilities = VaultDeviceCapabilities(),
    ): Result<VaultImportSummary> = runCatchingLogged {
        val payload = preview.payload
        // Parts the backup couldn't read: never cleared or replaced on the phone.
        val unreadable = payload.unreadableSections.toSet()
        val nowMillis = System.currentTimeMillis()
        val skipped = mutableListOf<String>()
        val capabilityNotes = mutableListOf<String>()

        var settingsRestored = false
        if (VaultBackupCategory.APP_SETTINGS in selectedCategories && SECTION_SETTINGS in unreadable) {
            skipped.add(VaultBackupCategory.APP_SETTINGS.title)
        } else if (VaultBackupCategory.APP_SETTINGS in selectedCategories) {
            runCatchingLogged {
                val (adaptedSettings, notes) = VaultBackupCapabilityAdapter.adaptSettingsForDevice(
                    settings = payload.settings,
                    capabilities = deviceCapabilities,
                )
                capabilityNotes.addAll(notes)
                runBlocking(Dispatchers.IO) {
                    settingsRepository.applyVaultSettings(adaptedSettings)
                }
                settingsRestored = true
            }.onFailure {
                skipped.add(VaultBackupCategory.APP_SETTINGS.title)
            }
        }

        var blockRulesRestored = 0
        var spamReputationsRestored = 0
        var tempAllowlistRestored = 0
        if (VaultBackupCategory.BLOCKING_AND_SPAM in selectedCategories) {
            if (replaceExisting) {
                if ("blockRules" !in unreadable) runCatchingLogged { blockedNumbersRepository.deleteAllRules() }
                clearSectionsSafely(
                    unreadable,
                    "blockRules" to AppDatabaseHelper.TABLE_BLOCK_RULES,
                    "spamReputations" to AppDatabaseHelper.TABLE_SPAM_REPUTATION,
                    "tempAllowlist" to AppDatabaseHelper.TABLE_TEMP_ALLOWLIST,
                )
            }
            runCatchingLogged {
                blockRulesRestored = blockedNumbersRepository.restoreRulesFromVault(payload.blockRules, nowMillis).imported
            }.onFailure {
                skipped.add("Blocked rules")
            }
            runCatchingLogged {
                spamReputationsRestored = spamReputationRepository.restoreReputations(
                    payload.spamReputations.map { dto ->
                        val verdict = SpamVerdict.entries.firstOrNull { it.name == dto.verdict } ?: SpamVerdict.NONE
                        val category = SpamCategory.entries.firstOrNull { it.name == dto.category } ?: SpamCategory.NONE
                        com.myphone.dialer.domain.spam.SpamReputationRecord(
                            phoneKey = dto.phoneKey,
                            displayNumber = dto.displayNumber,
                            verdict = verdict,
                            category = category,
                            reason = dto.reason,
                            reportCount = dto.reportCount,
                            updatedAtMillis = dto.updatedAtMillis,
                        )
                    }
                )
            }.onFailure {
                skipped.add("Spam reputation")
            }
            runCatchingLogged {
                val repo = tempAllowlistRepository
                if (repo != null && payload.tempAllowlist.isNotEmpty()) {
                    tempAllowlistRestored = repo.restoreEntries(
                        payload.tempAllowlist.map { dto ->
                            TempAllowlistEntry(
                                rawPattern = dto.rawPattern,
                                normalizedPattern = "",
                                kind = com.myphone.dialer.domain.blocking.RuleKind.EXACT,
                                label = dto.label,
                                breakThroughSilent = dto.breakThroughSilent,
                                expiresAtMillis = dto.expiresAtMillis,
                                createdAtMillis = dto.createdAtMillis.takeIf { it > 0L } ?: nowMillis,
                            )
                        },
                        nowMillis = nowMillis,
                    )
                }
            }.onFailure {
                skipped.add("Temporary VIP allowlist")
            }
            runCatchingLogged { blockedNumbersRepository.refresh() }
            runCatchingLogged { spamReputationRepository.refresh() }
            runCatchingLogged { tempAllowlistRepository?.refresh(nowMillis) }
        }

        var speedDialsRestored = 0
        var preferredSimsRestored = 0
        var stayInTouchRestored = 0
        var localContactsRestored = 0
        var contactTagsRestored = 0
        var contactCallPrefsRestored = 0
        var quickAliasesRestored = 0
        if (VaultBackupCategory.CONTACTS_AND_ORGANIZATION in selectedCategories) {
            if (replaceExisting) {
                clearSectionsSafely(
                    unreadable,
                    "speedDials" to AppDatabaseHelper.TABLE_SPEED_DIALS,
                    "preferredSims" to AppDatabaseHelper.TABLE_PREFERRED_SIMS,
                    "stayInTouchCadences" to AppDatabaseHelper.TABLE_STAY_IN_TOUCH_CADENCES,
                    "localContacts" to AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                    "contactTags" to AppDatabaseHelper.TABLE_CONTACT_TAGS,
                    "contactCallPrefs" to AppDatabaseHelper.TABLE_CONTACT_CALL_PREFS,
                    "quickAliases" to AppDatabaseHelper.TABLE_QUICK_ALIASES,
                )
            }
            runCatchingLogged {
                speedDialsRestored = speedDialRepository.restoreSpeedDials(
                    payload.speedDials.map {
                        SpeedDialEntry(
                            digit = it.digit,
                            phoneNumber = it.phoneNumber,
                            displayLabel = it.displayLabel,
                            updatedAtMillis = it.updatedAtMillis,
                        )
                    }
                )
            }.onFailure { skipped.add("Speed dials") }
            runCatchingLogged {
                preferredSimsRestored = preferredSimRepository.restorePreferredSims(
                    payload.preferredSims.map {
                        PreferredSimRecord(
                            phoneKey = it.phoneKey,
                            phoneNumber = it.phoneNumber,
                            accountId = it.accountId,
                            componentName = it.componentName,
                            simLabel = it.simLabel,
                            updatedAtMillis = it.updatedAtMillis,
                        )
                    }
                )
                if (!deviceCapabilities.hasDualSim && preferredSimsRestored > 0) {
                    capabilityNotes.add("Single-SIM device: $preferredSimsRestored preferred SIM mapping(s) stored safely as fallback.")
                }
            }.onFailure { skipped.add("Preferred SIMs") }
            runCatchingLogged {
                val sitRecords = payload.stayInTouchCadences.map {
                    StayInTouchRecord(
                        contactKey = it.contactKey,
                        displayName = it.displayName,
                        phoneNumber = it.phoneNumber,
                        cadenceDays = it.cadenceDays,
                        updatedAtMillis = it.updatedAtMillis,
                    )
                }
                stayInTouchRepository.restoreRecords(sitRecords)
                stayInTouchRestored = sitRecords.count { it.contactKey.isNotBlank() && it.cadenceDays > 0 }
            }.onFailure { skipped.add("Stay-in-Touch cadences") }
            runCatchingLogged {
                localContactsRestored = contactsRepository.restoreLocalContacts(
                    payload.localContacts.map { dto ->
                        PhoneContact(
                            id = 0L,
                            displayName = dto.displayName,
                            phones = listOf(ContactPhone(dto.phoneNumber, dto.numberType)),
                            isFavorite = dto.isFavorite,
                            email = dto.email,
                            notes = dto.notes,
                            isLocalOnly = true,
                            expiresAtMillis = dto.expiresAtMillis,
                            postalAddress = dto.postalAddress,
                            birthday = dto.birthday,
                            anniversary = dto.anniversary,
                        )
                    },
                    nowMillis = nowMillis,
                )
            }.onFailure { skipped.add("Local contacts") }
            runCatchingLogged {
                contactTagsRestored = contactTagsRepository?.restoreRecords(
                    payload.contactTags.map { dto ->
                        ContactTagRecord(
                            phoneKey = dto.phoneKey,
                            rawNumber = dto.rawNumber,
                            tag = dto.tag,
                            createdAtMillis = dto.createdAtMillis,
                        )
                    }
                ) ?: 0
            }.onFailure { skipped.add("VIP & contact tags") }
            runCatchingLogged {
                contactCallPrefsRestored = contactCallPrefsRepository?.importPrefs(
                    payload.contactCallPrefs.map { dto ->
                        val pattern = VibrationPatternType.entries.firstOrNull { it.name == dto.vibrationPattern }
                            ?: VibrationPatternType.DEFAULT
                        ContactCallPref(
                            targetKey = dto.targetKey,
                            startMuted = dto.startMuted,
                            vibrationPattern = pattern,
                            ringtoneUri = dto.ringtoneUri,
                            updatedAtMillis = dto.updatedAtMillis.takeIf { it > 0L } ?: nowMillis,
                        )
                    },
                ) ?: 0
            }.onFailure { skipped.add("Contact call prefs") }
            runCatchingLogged {
                val repo = quickAliasesRepository
                if (repo != null && payload.quickAliases.isNotEmpty()) {
                    quickAliasesRestored = repo.restoreAliases(
                        payload.quickAliases.map { dto ->
                            val cadence = QuickAliasReminderCadence.entries.firstOrNull { it.name == dto.reminderCadence }
                                ?: QuickAliasReminderCadence.MONTHLY
                            QuickAlias(
                                phoneKey = dto.phoneKey,
                                displayNumber = dto.displayNumber,
                                aliasName = dto.aliasName,
                                reminderCadence = cadence,
                                nextRemindAtMillis = dto.nextRemindAtMillis,
                                createdAtMillis = dto.createdAtMillis.takeIf { it > 0L } ?: nowMillis,
                                updatedAtMillis = dto.updatedAtMillis.takeIf { it > 0L } ?: nowMillis,
                            )
                        },
                    )
                }
            }.onFailure { skipped.add("Quick aliases") }
            runCatchingLogged { speedDialRepository.refresh() }
            runCatchingLogged { preferredSimRepository.refresh() }
            runCatchingLogged { stayInTouchRepository.refresh() }
            runCatchingLogged { contactsRepository.refresh() }
            runCatchingLogged { contactTagsRepository?.refresh() }
            runCatchingLogged { contactCallPrefsRepository?.refresh() }
            runCatchingLogged { quickAliasesRepository?.refresh() }
        }

        var callNotesRestored = 0
        var callbackRemindersRestored = 0
        var starredCallsRestored = 0
        var talkingPointsRestored = 0
        if (VaultBackupCategory.CALL_MEMORY_AND_REMINDERS in selectedCategories) {
            if (replaceExisting) {
                clearSectionsSafely(
                    unreadable,
                    "callNotes" to AppDatabaseHelper.TABLE_CALL_NOTES,
                    "callbackReminders" to AppDatabaseHelper.TABLE_CALLBACK_REMINDERS,
                    "talkingPoints" to AppDatabaseHelper.TABLE_TALKING_POINTS,
                )
            }
            runCatchingLogged {
                callNotesRestored = callNotesRepository.restoreNotes(
                    payload.callNotes.map {
                        CallNote(
                            id = 0L,
                            // Clear device-specific callLogId so cross-device restores bind by number + timestamp
                            callLogId = null,
                            phoneNumber = it.phoneNumber,
                            noteText = it.noteText,
                            callTimestampMillis = it.callTimestampMillis,
                            updatedAtMillis = it.updatedAtMillis,
                            sessionKey = it.sessionKey,
                        )
                    }
                )
            }.onFailure { skipped.add("Call notes") }
            runCatchingLogged {
                val remModels = payload.callbackReminders.map { dto ->
                    val status = CallbackReminderStatus.entries
                        .firstOrNull { it.name == dto.status } ?: CallbackReminderStatus.PENDING
                    val recurrence = CallbackReminderRecurrence.entries
                        .firstOrNull { it.name == dto.recurrence } ?: CallbackReminderRecurrence.NONE
                    CallbackReminder(
                        id = 0L,
                        phoneKey = dto.phoneKey,
                        phoneNumber = dto.phoneNumber,
                        displayName = dto.displayName,
                        noteText = dto.noteText,
                        remindAtMillis = dto.remindAtMillis,
                        status = status,
                        recurrence = recurrence,
                        createdAtMillis = dto.createdAtMillis,
                        updatedAtMillis = dto.updatedAtMillis,
                    )
                }
                val beforeCount = callbackRemindersRepository.getAllRemindersSnapshot().size
                callbackRemindersRepository.restoreReminders(remModels)
                val afterCount = callbackRemindersRepository.getAllRemindersSnapshot().size
                callbackRemindersRestored = (afterCount - beforeCount).coerceAtLeast(0)
            }.onFailure { skipped.add("Callback reminders") }
            runCatchingLogged {
                starredCallsRestored = starredCallsRepository?.restoreRecords(
                    records = payload.starredCalls.mapNotNull { dto ->
                        if (dto.normalizedNumber.isBlank()) {
                            null
                        } else {
                            StarredCallRecord(
                                id = 0L,
                                callLogId = null,
                                normalizedNumber = dto.normalizedNumber,
                                callTimestampMillis = dto.callTimestampMillis,
                                createdAtMillis = dto.createdAtMillis.takeIf { it > 0L } ?: nowMillis,
                            )
                        }
                    },
                    replaceExisting = replaceExisting && "starredCalls" !in unreadable,
                ) ?: 0
            }.onFailure { skipped.add("Starred calls") }
            runCatchingLogged {
                talkingPointsRestored = talkingPointsRepository?.importItems(
                    payload.talkingPoints.map { dto ->
                        TalkingPointItem(
                            id = 0L,
                            phoneKey = dto.phoneKey,
                            text = dto.text,
                            checked = dto.checked,
                            createdAtMillis = dto.createdAtMillis.takeIf { it > 0L } ?: nowMillis,
                            updatedAtMillis = dto.updatedAtMillis.takeIf { it > 0L } ?: nowMillis,
                        )
                    },
                    replaceExisting = replaceExisting && "talkingPoints" !in unreadable,
                ) ?: 0
            }.onFailure { skipped.add("Talking points") }
            runCatchingLogged { callNotesRepository.refresh() }
            runCatchingLogged { callbackRemindersRepository.refresh() }
            runCatchingLogged { starredCallsRepository?.refresh() }
            runCatchingLogged { talkingPointsRepository?.refresh() }
        }

        var ivrShortcutsRestored = 0
        var contactUpiIdsRestored = 0
        var paymentLedgerRestored = 0
        var quickSnippetsRestored = 0
        if (VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS in selectedCategories) {
            if (replaceExisting) {
                clearSectionsSafely(
                    unreadable,
                    "ivrShortcuts" to AppDatabaseHelper.TABLE_IVR_SHORTCUTS,
                    "contactUpiIds" to AppDatabaseHelper.TABLE_CONTACT_UPI_IDS,
                    "quickSnippets" to AppDatabaseHelper.TABLE_QUICK_SNIPPETS,
                )
            }
            runCatchingLogged {
                ivrShortcutsRestored = ivrShortcutsRepository.restoreShortcuts(
                    payload.ivrShortcuts.map {
                        IvrShortcut(
                            id = 0L,
                            phoneNumber = it.phoneNumber,
                            label = it.label,
                            dtmfSequence = it.dtmfSequence,
                            createdAtMillis = it.createdAtMillis,
                        )
                    }
                )
            }.onFailure { skipped.add("IVR shortcuts") }
            runCatchingLogged {
                contactUpiIdsRestored = contactUpiRepository?.restoreRecords(
                    payload.contactUpiIds.map { dto ->
                        ContactUpiRecord(
                            phoneKey = dto.phoneKey,
                            rawNumber = dto.rawNumber,
                            upiId = dto.upiId,
                            updatedAtMillis = dto.updatedAtMillis,
                        )
                    }
                ) ?: 0
            }.onFailure { skipped.add("Contact UPI IDs") }
            runCatchingLogged {
                paymentLedgerRepository?.let { repo ->
                    val defaultIso = settingsRepository.resolveDefaultCountryIso()
                    paymentLedgerRestored = repo.restorePayments(
                        entries = payload.paymentLedger.map { dto ->
                            PaymentLedgerEntry(
                                id = 0L,
                                phoneKey = dto.phoneKey,
                                displayName = dto.displayName,
                                rawNumber = dto.rawNumber.ifBlank { dto.phoneKey },
                                amountText = dto.amountText,
                                amountValue = 0.0,
                                currencySymbol = dto.currencySymbol,
                                note = dto.note,
                                upiAppLabel = dto.upiAppLabel,
                                paidAtMillis = dto.paidAtMillis.takeIf { it > 0L } ?: nowMillis,
                            )
                        },
                        replaceExisting = replaceExisting && "paymentLedger" !in unreadable,
                        defaultCountryIso = defaultIso,
                    )
                }
            }.onFailure { skipped.add("Payment ledger") }
            runCatchingLogged {
                val repo = quickSnippetsRepository
                if (repo != null) {
                    // A masked value ("••••1234") must never replace or sit next to the real one:
                    // keep the phone's value for that label, or leave the snippet out.
                    val localValueByLabel = repo.getAllSnapshot()
                        .associate { it.label.trim().lowercase(Locale.ROOT) to it.value }
                    quickSnippetsRestored = repo.importSnippets(
                        payload.quickSnippets.mapNotNull { dto ->
                            val value = if (dto.isMaskedValue()) {
                                localValueByLabel[dto.label.trim().lowercase(Locale.ROOT)] ?: return@mapNotNull null
                            } else {
                                dto.value
                            }
                            QuickSnippet(
                                id = 0L,
                                label = dto.label,
                                value = value,
                                sensitive = dto.sensitive,
                                sortOrder = dto.sortOrder,
                                updatedAtMillis = dto.updatedAtMillis.takeIf { it > 0L } ?: nowMillis,
                            )
                        },
                        replaceExisting = replaceExisting && "quickSnippets" !in unreadable,
                    )
                }
            }.onFailure { skipped.add("Quick snippets") }
            runCatchingLogged { ivrShortcutsRepository.refresh() }
            runCatchingLogged { contactUpiRepository?.refresh() }
            runCatchingLogged { paymentLedgerRepository?.refresh() }
            runCatchingLogged { quickSnippetsRepository?.refresh() }
        }

        VaultImportSummary(
            blockRulesRestored = blockRulesRestored,
            ivrShortcutsRestored = ivrShortcutsRestored,
            callNotesRestored = callNotesRestored,
            speedDialsRestored = speedDialsRestored,
            preferredSimsRestored = preferredSimsRestored,
            spamReputationsRestored = spamReputationsRestored,
            stayInTouchRestored = stayInTouchRestored,
            callbackRemindersRestored = callbackRemindersRestored,
            localContactsRestored = localContactsRestored,
            contactUpiIdsRestored = contactUpiIdsRestored,
            contactTagsRestored = contactTagsRestored,
            starredCallsRestored = starredCallsRestored,
            paymentLedgerRestored = paymentLedgerRestored,
            quickSnippetsRestored = quickSnippetsRestored,
            talkingPointsRestored = talkingPointsRestored,
            contactCallPrefsRestored = contactCallPrefsRestored,
            quickAliasesRestored = quickAliasesRestored,
            tempAllowlistRestored = tempAllowlistRestored,
            settingsRestored = settingsRestored,
            skippedCategories = skipped.distinct(),
            capabilityNotes = capabilityNotes.distinct(),
        )
    }

    /** Clears each table for "Replace selected", except those whose part the backup couldn't read. */
    private fun clearSectionsSafely(unreadable: Set<String>, vararg sectionTables: Pair<String, String>) {
        clearTablesSafely(*sectionTables.filter { (section, _) -> section !in unreadable }.map { it.second }.toTypedArray())
    }

    private fun clearTablesSafely(vararg tableNames: String) {
        val helper = dbHelper ?: return
        val db = runCatchingLogged { helper.writableDatabase }.getOrNull() ?: return
        tableNames.forEach { table ->
            runCatchingLogged { db.delete(table, null, null) }
        }
    }

    fun importVaultJson(
        jsonString: String,
        passphrase: String? = null,
    ): Result<VaultImportSummary> {
        val preview = inspectVaultJson(jsonString, passphrase).getOrElse { return Result.failure(it) }
        return applyVaultPreview(preview, selectedCategories = preview.availableCategories, replaceExisting = false)
    }

    fun readRawVaultFromStream(inputStream: InputStream): Result<String> {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var totalBytes = 0
        while (true) {
            val read = inputStream.read(buffer)
            if (read < 0) break
            totalBytes += read
            if (totalBytes > MAX_IMPORT_BYTES) {
                return Result.failure(IllegalArgumentException("Selected Vault file is too large (max 5 MB)"))
            }
            out.write(buffer, 0, read)
        }
        val text = out.toString(Charsets.UTF_8.name())
            .removePrefix("\uFEFF")
            .trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("Selected Vault file is empty"))
        }
        return Result.success(text)
    }

    fun readRawVaultFromUri(contentResolver: ContentResolver, uri: Uri): Result<String> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path ?: return Result.failure(FileNotFoundException("Invalid file URI"))
            val file = File(path)
            if (!file.exists() || !file.isFile) {
                return Result.failure(FileNotFoundException("Vault backup file not found"))
            }
            return runCatchingLogged {
                FileInputStream(file).use { readRawVaultFromStream(it) }
            }.fold(onSuccess = { it }, onFailure = { Result.failure(it) })
        }
        val stream = runCatchingLogged { contentResolver.openInputStream(uri) }.getOrElse {
            return Result.failure(it)
        } ?: return Result.failure(IOException("Unable to open selected Vault file"))

        return runCatchingLogged {
            stream.use { readRawVaultFromStream(it) }
        }.fold(onSuccess = { it }, onFailure = { Result.failure(it) })
    }

    fun inspectVaultFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
        passphrase: String? = null,
        deviceCapabilities: VaultDeviceCapabilities = VaultDeviceCapabilities(),
    ): Result<VaultBackupPreview> {
        val raw = readRawVaultFromUri(contentResolver, uri).getOrElse { return Result.failure(it) }
        return inspectVaultJson(raw, passphrase, deviceCapabilities)
    }

    fun importVaultFromStream(
        inputStream: InputStream,
        passphrase: String? = null,
    ): Result<VaultImportSummary> {
        val text = readRawVaultFromStream(inputStream).getOrElse { return Result.failure(it) }
        return importVaultJson(text, passphrase)
    }

    fun importVaultFromFile(
        file: File,
        passphrase: String? = null,
    ): Result<VaultImportSummary> {
        if (!file.exists() || !file.isFile) {
            return Result.failure(FileNotFoundException("Vault backup file not found"))
        }
        return runCatchingLogged {
            FileInputStream(file).use { stream ->
                importVaultFromStream(stream, passphrase)
            }
        }.fold(
            onSuccess = { it },
            onFailure = { Result.failure(it) },
        )
    }

    fun importVaultFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
        passphrase: String? = null,
    ): Result<VaultImportSummary> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path ?: return Result.failure(FileNotFoundException("Invalid file URI"))
            return importVaultFromFile(File(path), passphrase)
        }
        val stream = runCatchingLogged { contentResolver.openInputStream(uri) }.getOrElse {
            return Result.failure(it)
        } ?: return Result.failure(IOException("Unable to open selected Vault file"))

        return runCatchingLogged {
            stream.use { importVaultFromStream(it, passphrase) }
        }.fold(
            onSuccess = { it },
            onFailure = { Result.failure(it) },
        )
    }

    private fun AppSettings.toVaultDto(): VaultAppSettingsDto = VaultAppSettingsDto(
        blockUnknownPrivate = blockUnknownPrivate,
        allowContactsBypassPatterns = allowContactsBypassPatterns,
        filterSuspectedSpam = filterSuspectedSpam,
        showCallerAndSpamId = showCallerAndSpamId,
        themeMode = themeMode.name,
        dynamicColorEnabled = dynamicColorEnabled,
        contactSortOrder = contactSortOrder.name,
        nameDisplayFormat = nameDisplayFormat.name,
        dialpadTonesEnabled = dialpadTonesEnabled,
        vibrateOnCallActions = vibrateOnCallActions,
        voicemailNumber = voicemailNumber,
        quickResponses = quickResponses,
        defaultCountryIsoOverride = defaultCountryIsoOverride,
        allowRepeatCallerBreakthrough = allowRepeatCallerBreakthrough,
        blockingScheduleMode = blockingScheduleMode.name,
        customScheduleStartMinute = customScheduleStartMinute,
        customScheduleEndMinute = customScheduleEndMinute,
        flipToSilenceEnabled = flipToSilenceEnabled,
        callerIdAnnouncerMode = callerIdAnnouncerMode.name,
        spamProtectionMode = spamProtectionMode.name,
        strictTelemarketerScreening = strictTelemarketerScreening,
        hideBlockedAndSpamInAllRecents = hideBlockedAndSpamInAllRecents,
        workContactsQuietEnabled = workContactsQuietEnabled,
        noSignalFallbackEnabled = noSignalFallbackEnabled,
        resumeMusicAfterCallsEnabled = resumeMusicAfterCallsEnabled,
        clientCallCalendarLogEnabled = clientCallCalendarLogEnabled,
        outOfOfficeAutoReplyEnabled = outOfOfficeAutoReplyEnabled,
        drivingAutoReplyEnabled = drivingAutoReplyEnabled,
        autoTidyRecentsEnabled = autoTidyRecentsEnabled,
        doubleCallGuardEnabled = doubleCallGuardEnabled,
        lowBatteryCallHelperEnabled = lowBatteryCallHelperEnabled,
        holdReminderEnabled = holdReminderEnabled,
        assistedDialingEnabled = assistedDialingEnabled,
        wrongNumberCheckEnabled = wrongNumberCheckEnabled,
        vibrateOnCallConnected = vibrateOnCallConnected,
        autoSpeakerWhenFlatEnabled = autoSpeakerWhenFlatEnabled,
        strictFocusShieldEnabled = strictFocusShieldEnabled,
        strictFocusShieldUntilMillis = strictFocusShieldUntilMillis,
        personalUpiId = personalUpiId,
        personalUpiName = personalUpiName,
        headsetAutoAnswerMode = headsetAutoAnswerMode.name,
        headsetAutoAnswerDelaySeconds = headsetAutoAnswerDelaySeconds,
        raiseToEarSwitchEnabled = raiseToEarSwitchEnabled,
        simRoutingRules = simRoutingRules,
        focusShieldAutoReplyEnabled = focusShieldAutoReplyEnabled,
        focusShieldAutoReplyMessage = focusShieldAutoReplyMessage,
        deliveryPassEnabled = deliveryPassEnabled,
        deliveryPassUntilMillis = deliveryPassUntilMillis,
        vipUrgentRingMode = vipUrgentRingMode.name,
        autoSilenceUnknownDuringMeetings = autoSilenceUnknownDuringMeetings,
        whisperPinnedNoteOnHeadset = whisperPinnedNoteOnHeadset,
        callDurationNudgeMode = callDurationNudgeMode.name,
        myCardPhone = myCardPhone,
        myCardEmail = myCardEmail,
        myCardHomeAddress = myCardHomeAddress,
        myCardOfficeAddress = myCardOfficeAddress,
        myCardMapLink = myCardMapLink,
        workSimAccountId = workSimAccountId,
        workSimLabel = workSimLabel,
        workSimQuietManualEnabled = workSimQuietManualEnabled,
        workSimQuietScheduleEnabled = workSimQuietScheduleEnabled,
        workSimQuietStartMinute = workSimQuietStartMinute,
        workSimQuietEndMinute = workSimQuietEndMinute,
        workSimQuietWeekends = workSimQuietWeekends,
        autoMuteConferenceBridges = autoMuteConferenceBridges,
        autoSpeakerHelplines = autoSpeakerHelplines,
        flashOnRingMode = flashOnRingMode.name,
        redactSensitiveSnippetsOnVaultExport = redactSensitiveSnippetsOnVaultExport,
        biometricLockPaymentLedger = biometricLockPaymentLedger,
        biometricLockVoiceMemos = biometricLockVoiceMemos,
        biometricLockCallInsights = biometricLockCallInsights,
        biometricLockVaultBackup = biometricLockVaultBackup,
        dailyDigestEnabled = dailyDigestEnabled,
        dailyDigestHour = dailyDigestHour,
        dailyDigestMinute = dailyDigestMinute,
        safeExitCallerName = safeExitCallerName,
        safeExitDelaySeconds = safeExitDelaySeconds,
        defaultReminderDestination = defaultReminderDestination.name,
        internationalQuietHoursGuardEnabled = internationalQuietHoursGuardEnabled,
        defaultQuickAliasCadence = defaultQuickAliasCadence.name,
        accidentalDialGuardMode = accidentalDialGuardMode.name,
        politePingMessage = politePingMessage,
        keepScreenAwakeOnKeypadOrHold = keepScreenAwakeOnKeypadOrHold,
        unansweredCallSendNoteEnabled = unansweredCallSendNoteEnabled,
        voiceDictationLanguageTag = voiceDictationLanguageTag,
        showCalendarContextOnInCall = showCalendarContextOnInCall,
        contactsSyncEnabled = contactsSyncEnabled,
        contactsSyncAccountName = contactsSyncAccountName,
        contactsSyncAccountType = contactsSyncAccountType,
    )

    companion object {
        const val CURRENT_VAULT_VERSION = 1
        const val DEFAULT_EXPORT_FILENAME = "myphone-vault-backup.json"
        const val DEFAULT_ENCRYPTED_EXPORT_FILENAME = "myphone-vault-backup.myphone"
        const val MAX_IMPORT_BYTES = 5 * 1024 * 1024
        /** [MyPhoneVaultPayload.unreadableSections] entry for the app settings. */
        const val SECTION_SETTINGS = "settings"
    }
}

class VaultPassphraseRequiredException : IllegalStateException("Vault backup is encrypted and requires a passphrase")
