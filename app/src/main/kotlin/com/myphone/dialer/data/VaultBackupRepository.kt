package com.myphone.dialer.data

import android.content.ContentResolver
import android.net.Uri
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
    val voicemailNumber: String = "*86",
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
    val vibrateOnCallConnected: Boolean = true,
    val autoSpeakerWhenFlatEnabled: Boolean = false,
    val strictFocusShieldEnabled: Boolean = false,
    val strictFocusShieldUntilMillis: Long = 0L,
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
) {
    val totalRecords: Int
        get() = blockRulesCount + ivrShortcutsCount + callNotesCount + speedDialsCount +
            preferredSimsCount + spamReputationsCount + stayInTouchCount +
            callbackRemindersCount + localContactsCount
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
) {
    val totalRestored: Int
        get() = blockRulesRestored + ivrShortcutsRestored + callNotesRestored + speedDialsRestored +
            preferredSimsRestored + spamReputationsRestored + stayInTouchRestored +
            callbackRemindersRestored + localContactsRestored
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
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportVaultJson(nowMillis: Long = System.currentTimeMillis()): String {
        val currentSettings = settingsRepository.readSnapshotBlocking()
        val payload = MyPhoneVaultPayload(
            version = CURRENT_VAULT_VERSION,
            exportedAtMillis = nowMillis,
            settings = currentSettings.toVaultDto(),
            blockRules = blockedNumbersRepository.getRulesSnapshot().map { rule ->
                VaultBlockRuleDto(
                    rawPattern = rule.rawPattern,
                    label = rule.label,
                    enabled = rule.enabled,
                    createdAtMillis = rule.createdAtMillis,
                    expiresAtMillis = rule.expiresAtMillis,
                )
            },
            ivrShortcuts = ivrShortcutsRepository.getShortcutsSnapshot().map { shortcut ->
                VaultIvrShortcutDto(
                    phoneNumber = shortcut.phoneNumber,
                    label = shortcut.label,
                    dtmfSequence = shortcut.dtmfSequence,
                    createdAtMillis = shortcut.createdAtMillis,
                )
            },
            callNotes = callNotesRepository.getNotesSnapshot().map { note ->
                VaultCallNoteDto(
                    callLogId = note.callLogId,
                    sessionKey = note.sessionKey,
                    phoneNumber = note.phoneNumber,
                    noteText = note.noteText,
                    callTimestampMillis = note.callTimestampMillis,
                    updatedAtMillis = note.updatedAtMillis,
                )
            },
            speedDials = speedDialRepository.getSpeedDialsSnapshot().values.map { sd ->
                VaultSpeedDialDto(
                    digit = sd.digit,
                    phoneNumber = sd.phoneNumber,
                    displayLabel = sd.displayLabel,
                    updatedAtMillis = sd.updatedAtMillis,
                )
            },
            preferredSims = preferredSimRepository.getAllRecordsSnapshot().map { pref ->
                VaultPreferredSimDto(
                    phoneKey = pref.phoneKey,
                    phoneNumber = pref.phoneNumber,
                    accountId = pref.accountId,
                    componentName = pref.componentName,
                    simLabel = pref.simLabel,
                    updatedAtMillis = pref.updatedAtMillis,
                )
            },
            spamReputations = spamReputationRepository.getAllRecordsSnapshot().map { rep ->
                VaultSpamReputationDto(
                    phoneKey = rep.phoneKey,
                    displayNumber = rep.displayNumber,
                    verdict = rep.verdict.name,
                    category = rep.category.name,
                    reason = rep.reason,
                    reportCount = rep.reportCount,
                    updatedAtMillis = rep.updatedAtMillis,
                )
            },
            stayInTouchCadences = stayInTouchRepository.getAllRecordsSnapshot().map { sit ->
                VaultStayInTouchDto(
                    contactKey = sit.contactKey,
                    displayName = sit.displayName,
                    phoneNumber = sit.phoneNumber,
                    cadenceDays = sit.cadenceDays,
                    updatedAtMillis = sit.updatedAtMillis,
                )
            },
            callbackReminders = callbackRemindersRepository.getAllRemindersSnapshot().map { rem ->
                VaultCallbackReminderDto(
                    phoneKey = rem.phoneKey,
                    phoneNumber = rem.phoneNumber,
                    displayName = rem.displayName,
                    noteText = rem.noteText,
                    remindAtMillis = rem.remindAtMillis,
                    status = rem.status.name,
                    createdAtMillis = rem.createdAtMillis,
                    updatedAtMillis = rem.updatedAtMillis,
                )
            },
            localContacts = contactsRepository.getLocalContactsSnapshot(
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
                )
            },
        )
        return json.encodeToString(payload)
    }

    fun exportVaultToStream(outputStream: OutputStream): VaultExportSummary {
        val nowMillis = System.currentTimeMillis()
        val encoded = exportVaultJson(nowMillis).toByteArray(Charsets.UTF_8)
        outputStream.write(encoded)
        outputStream.flush()
        return VaultExportSummary(
            blockRulesCount = blockedNumbersRepository.getRulesSnapshot().size,
            ivrShortcutsCount = ivrShortcutsRepository.getShortcutsSnapshot().size,
            callNotesCount = callNotesRepository.getNotesSnapshot().size,
            speedDialsCount = speedDialRepository.getSpeedDialsSnapshot().size,
            preferredSimsCount = preferredSimRepository.getAllRecordsSnapshot().size,
            spamReputationsCount = spamReputationRepository.getAllRecordsSnapshot().size,
            stayInTouchCount = stayInTouchRepository.getAllRecordsSnapshot().size,
            callbackRemindersCount = callbackRemindersRepository.getAllRemindersSnapshot().size,
            localContactsCount = contactsRepository.getLocalContactsSnapshot(
                includeExpired = false,
                nowMillis = nowMillis,
            ).size,
        )
    }

    fun exportVaultToFile(file: File): Result<VaultExportSummary> = runCatching {
        file.parentFile?.mkdirs()
        FileOutputStream(file, false).use { stream ->
            exportVaultToStream(stream)
        }
    }

    fun exportVaultToUri(contentResolver: ContentResolver, uri: Uri): Result<VaultExportSummary> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path ?: return Result.failure(FileNotFoundException("Invalid file URI"))
            return exportVaultToFile(File(path))
        }
        return runCatching {
            val stream = runCatching { contentResolver.openOutputStream(uri, "wt") }
                .recoverCatching { contentResolver.openOutputStream(uri, "w") }
                .recoverCatching { contentResolver.openOutputStream(uri) }
                .getOrNull()
                ?: throw IOException("Unable to open destination file for writing")
            stream.use { exportVaultToStream(it) }
        }
    }

    fun importVaultJson(jsonString: String): Result<VaultImportSummary> {
        val cleaned = jsonString.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Vault backup is empty"))
        }
        val payload = runCatching {
            json.decodeFromString<MyPhoneVaultPayload>(cleaned)
        }.getOrElse { e ->
            return Result.failure(IllegalArgumentException("Invalid MyPhone Vault JSON format", e))
        }
        if (payload.version !in 1..CURRENT_VAULT_VERSION) {
            return Result.failure(
                IllegalArgumentException("Unsupported Vault backup version: ${payload.version}")
            )
        }

        return runCatching {
            val nowMillis = System.currentTimeMillis()
            runBlocking(Dispatchers.IO) {
                settingsRepository.applyVaultSettings(payload.settings)
            }
            val rulesRes = blockedNumbersRepository.restoreRulesFromVault(payload.blockRules, nowMillis)
            val ivrCount = ivrShortcutsRepository.restoreShortcuts(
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
            val notesCount = callNotesRepository.restoreNotes(
                payload.callNotes.map {
                    CallNote(
                        id = 0L,
                        callLogId = it.callLogId,
                        phoneNumber = it.phoneNumber,
                        noteText = it.noteText,
                        callTimestampMillis = it.callTimestampMillis,
                        updatedAtMillis = it.updatedAtMillis,
                        sessionKey = it.sessionKey,
                    )
                }
            )
            val speedDialCount = speedDialRepository.restoreSpeedDials(
                payload.speedDials.map {
                    SpeedDialEntry(
                        digit = it.digit,
                        phoneNumber = it.phoneNumber,
                        displayLabel = it.displayLabel,
                        updatedAtMillis = it.updatedAtMillis,
                    )
                }
            )
            val prefSimCount = preferredSimRepository.restorePreferredSims(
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
            val spamCount = spamReputationRepository.restoreReputations(
                payload.spamReputations.map { dto ->
                    val verdict = com.myphone.dialer.domain.spam.SpamVerdict.entries
                        .firstOrNull { it.name == dto.verdict } ?: SpamVerdict.NONE
                    val category = SpamCategory.entries
                        .firstOrNull { it.name == dto.category } ?: SpamCategory.NONE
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
            val remModels = payload.callbackReminders.map { dto ->
                val status = CallbackReminderStatus.entries
                    .firstOrNull { it.name == dto.status } ?: CallbackReminderStatus.PENDING
                CallbackReminder(
                    id = 0L,
                    phoneKey = dto.phoneKey,
                    phoneNumber = dto.phoneNumber,
                    displayName = dto.displayName,
                    noteText = dto.noteText,
                    remindAtMillis = dto.remindAtMillis,
                    status = status,
                    createdAtMillis = dto.createdAtMillis,
                    updatedAtMillis = dto.updatedAtMillis,
                )
            }
            callbackRemindersRepository.restoreReminders(remModels)
            val localContactsCount = contactsRepository.restoreLocalContacts(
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
                    )
                },
                nowMillis = nowMillis,
            )

            VaultImportSummary(
                blockRulesRestored = rulesRes.imported,
                ivrShortcutsRestored = ivrCount,
                callNotesRestored = notesCount,
                speedDialsRestored = speedDialCount,
                preferredSimsRestored = prefSimCount,
                spamReputationsRestored = spamCount,
                stayInTouchRestored = sitRecords.count { it.contactKey.isNotBlank() && it.cadenceDays > 0 },
                callbackRemindersRestored = remModels.count { it.phoneNumber.isNotBlank() },
                localContactsRestored = localContactsCount,
            )
        }
    }

    fun importVaultFromStream(inputStream: InputStream): Result<VaultImportSummary> {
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
        return importVaultJson(text)
    }

    fun importVaultFromFile(file: File): Result<VaultImportSummary> {
        if (!file.exists() || !file.isFile) {
            return Result.failure(FileNotFoundException("Vault backup file not found"))
        }
        return runCatching {
            FileInputStream(file).use { stream ->
                importVaultFromStream(stream)
            }
        }.fold(
            onSuccess = { it },
            onFailure = { Result.failure(it) },
        )
    }

    fun importVaultFromUri(contentResolver: ContentResolver, uri: Uri): Result<VaultImportSummary> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path ?: return Result.failure(FileNotFoundException("Invalid file URI"))
            return importVaultFromFile(File(path))
        }
        val stream = runCatching { contentResolver.openInputStream(uri) }.getOrElse {
            return Result.failure(it)
        } ?: return Result.failure(IOException("Unable to open selected Vault file"))

        return runCatching {
            stream.use { importVaultFromStream(it) }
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
        vibrateOnCallConnected = vibrateOnCallConnected,
        autoSpeakerWhenFlatEnabled = autoSpeakerWhenFlatEnabled,
        strictFocusShieldEnabled = strictFocusShieldEnabled,
        strictFocusShieldUntilMillis = strictFocusShieldUntilMillis,
    )

    companion object {
        const val CURRENT_VAULT_VERSION = 1
        const val DEFAULT_EXPORT_FILENAME = "myphone-vault-backup.json"
        const val MAX_IMPORT_BYTES = 5 * 1024 * 1024
    }
}
