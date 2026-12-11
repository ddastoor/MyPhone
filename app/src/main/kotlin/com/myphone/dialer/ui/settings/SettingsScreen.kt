package com.myphone.dialer.ui.settings

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import android.widget.Toast
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import com.myphone.dialer.ui.theme.isAppDarkSurface
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.data.CallDurationNudgeMode
import com.myphone.dialer.data.CallerIdAnnouncerMode
import com.myphone.dialer.data.ContactCallPref
import com.myphone.dialer.data.ContactCallPrefsRepository
import com.myphone.dialer.data.ContactSortOrder
import com.myphone.dialer.data.ContactTagsRepository
import com.myphone.dialer.data.ContactsSyncStatus
import com.myphone.dialer.data.FlashOnRingMode
import com.myphone.dialer.data.HeadsetAutoAnswerMode
import com.myphone.dialer.data.LocalContactsMigrationResult
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.QuickSnippet
import com.myphone.dialer.data.AccidentalDialGuardMode
import com.myphone.dialer.data.QuickAliasReminderCadence
import com.myphone.dialer.data.ReminderDestination
import com.myphone.dialer.data.SpeedDialEntry
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.UpcomingMeetingDialIn
import com.myphone.dialer.data.VaultBackupRepository
import com.myphone.dialer.data.VaultExportSummary
import com.myphone.dialer.data.VaultImportSummary
import com.myphone.dialer.data.VaultPassphraseRequiredException
import com.myphone.dialer.data.VibrationPatternType
import com.myphone.dialer.domain.export.VaultBackupCapabilityAdapter
import com.myphone.dialer.domain.export.VaultBackupCategory
import com.myphone.dialer.domain.export.VaultBackupNudgeEvaluator
import com.myphone.dialer.domain.export.VaultBackupPreview
import com.myphone.dialer.domain.export.VaultInventorySnapshot
import com.myphone.dialer.ui.components.GoogleDriveBackupHubDialog
import com.myphone.dialer.ui.components.VaultBackupNudgeCard
import com.myphone.dialer.ui.components.VaultPassphraseExportDialog
import com.myphone.dialer.ui.components.VaultPassphraseUnlockDialog
import com.myphone.dialer.ui.components.VaultRestorePreviewDialog
import com.myphone.dialer.data.VipUrgentRingMode
import com.myphone.dialer.domain.blocking.BlockingScheduleMode
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.contacts.ContactHygieneAnalyzer
import com.myphone.dialer.domain.contacts.ContactHygieneReport
import com.myphone.dialer.domain.export.CallLogExportFilter
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.domain.telecom.MyCardFormatter
import com.myphone.dialer.domain.telecom.SimRoutingRule
import com.myphone.dialer.domain.telecom.WorkSimQuietEvaluator
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.telecom.DefaultDialerHelper
import com.myphone.dialer.telecom.VoicemailNumberResolver
import com.myphone.dialer.telecom.SimAccountOption
import com.myphone.dialer.ui.components.CallLogCsvExportDialog
import com.myphone.dialer.ui.components.ContactCleanupDialog
import com.myphone.dialer.ui.components.ContactsSyncDialog
import com.myphone.dialer.ui.components.ReportGitHubIssueDialog
import com.myphone.dialer.ui.components.VoiceDictationLanguageDialog
import com.myphone.dialer.ui.components.MyCardEditDialog
import com.myphone.dialer.ui.components.ReceiveUpiQrDialog
import com.myphone.dialer.ui.components.SectionOverlineHeader
import com.myphone.dialer.ui.components.SimRoutingRulesDialog
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.components.tactilePress
import com.myphone.dialer.ui.dialpad.SpeedDialAssignDialog
import com.myphone.dialer.ui.theme.withPhoneNumerals
import kotlinx.coroutines.launch
import com.myphone.dialer.system.runCatchingLogged

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    isDefaultDialer: Boolean,
    isCallScreeningHeld: Boolean,
    onRequestDefaultDialer: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onOpenBlockedNumbers: () -> Unit,
    onSetFilterSpam: (Boolean) -> Unit,
    onSetCallerIdSpam: (Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetSortOrder: (ContactSortOrder) -> Unit,
    onSetDialpadTones: (Boolean) -> Unit,
    onSetVibrateActions: (Boolean) -> Unit,
    onSetVoicemailNumber: (String) -> Unit,
    onSetQuickResponses: (List<String>) -> Unit,
    onBack: () -> Unit,
    onSetRepeatCallerBreakthrough: (Boolean) -> Unit = {},
    onSetBlockingScheduleMode: (BlockingScheduleMode) -> Unit = {},
    onSetCustomScheduleWindow: (Int, Int) -> Unit = { _, _ -> },
    onSetFlipToSilence: (Boolean) -> Unit = {},
    onSetCallerIdAnnouncerMode: (CallerIdAnnouncerMode) -> Unit = {},
    speedDials: Map<Int, SpeedDialEntry> = emptyMap(),
    contacts: List<PhoneContact> = emptyList(),
    onAssignSpeedDial: ((Int, String, String) -> Unit)? = null,
    onClearSpeedDial: ((Int) -> Unit)? = null,
    onSetSpamProtectionMode: (SpamProtectionMode) -> Unit = {},
    onSetStrictTelemarketerScreening: (Boolean) -> Unit = {},
    onSetHideBlockedAndSpamInAll: (Boolean) -> Unit = {},
    onSetLowBatteryCallHelperEnabled: (Boolean) -> Unit = {},
    onSetHoldReminderEnabled: (Boolean) -> Unit = {},
    onSetAssistedDialingEnabled: (Boolean) -> Unit = {},
    onSetWrongNumberCheckEnabled: (Boolean) -> Unit = {},
    onSetVibrateOnCallConnected: (Boolean) -> Unit = {},
    onSetAutoSpeakerWhenFlat: (Boolean) -> Unit = {},
    onOpenCallInsights: (() -> Unit)? = null,
    onExportVaultToUri: (suspend (Uri) -> Result<VaultExportSummary>)? = null,
    onImportVaultFromUri: (suspend (Uri) -> Result<VaultImportSummary>)? = null,
    hasCalendarPermission: Boolean = false,
    onRequestCalendarPermission: (() -> Unit)? = null,
    upcomingMeetingDialIn: UpcomingMeetingDialIn? = null,
    todayCalendarEvents: List<CalendarEventSnapshot> = emptyList(),
    onToggleStrictFocusShield: ((Boolean) -> Unit)? = null,
    callLogs: List<CallLogEntry> = emptyList(),
    onSaveCsvToUri: (suspend (Uri, CallLogExportFilter) -> Result<Int>)? = null,
    onSetPersonalUpi: (String, String) -> Unit = { _, _ -> },
    onOpenReceiveUpiQr: (() -> Unit)? = null,
    onSetHeadsetAutoAnswerMode: (HeadsetAutoAnswerMode) -> Unit = {},
    onSetHeadsetAutoAnswerDelaySeconds: (Int) -> Unit = {},
    onSetRaiseToEarSwitchEnabled: (Boolean) -> Unit = {},
    onMergeDuplicateContacts: (() -> Unit)? = null,
    onNormalizeContactsE164: (() -> Unit)? = null,
    availableSims: List<SimAccountOption> = emptyList(),
    availableTags: List<String> = ContactTagsRepository.PREDEFINED_TAGS,
    onSetSimRoutingRules: (List<SimRoutingRule>) -> Unit = {},
    onSetFocusShieldAutoReplyEnabled: (Boolean) -> Unit = {},
    onSetFocusShieldAutoReplyMessage: (String) -> Unit = {},
    contactHygieneReport: ContactHygieneReport? = null,
    defaultCountryIso: String = "US",
    contactTagsByPhoneKey: Map<String, Set<String>> = emptyMap(),
    onSetVipUrgentRingMode: (VipUrgentRingMode) -> Unit = {},
    onToggleVipContact: ((PhoneContact) -> Unit)? = null,
    onSetAutoSilenceDuringMeetings: (Boolean) -> Unit = {},
    onSaveVaultToDrive: (() -> Unit)? = null,
    onSetWhisperPinnedNoteOnHeadset: (Boolean) -> Unit = {},
    onSetCallDurationNudgeMode: (CallDurationNudgeMode) -> Unit = {},
    onSaveMyCard: (
        name: String,
        phone: String,
        email: String,
        homeAddress: String,
        officeAddress: String,
        mapLink: String,
        upiId: String,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onSetWorkSim: (accountId: String, label: String) -> Unit = { _, _ -> },
    onSetWorkSimQuietManual: (Boolean) -> Unit = {},
    onSetWorkSimQuietSchedule: (enabled: Boolean, startMinute: Int, endMinute: Int, weekends: Boolean) -> Unit = { _, _, _, _ -> },
    quickSnippets: List<QuickSnippet> = emptyList(),
    onOpenQuickSnippets: (() -> Unit)? = null,
    onSetAutoMuteConferenceBridges: (Boolean) -> Unit = {},
    onSetAutoSpeakerHelplines: (Boolean) -> Unit = {},
    onSetFlashOnRingMode: (FlashOnRingMode) -> Unit = {},
    onSetRedactSensitiveSnippetsOnVaultExport: (Boolean) -> Unit = {},
    contactCallPrefs: List<ContactCallPref> = emptyList(),
    onSetTagVibrationPattern: (tag: String, pattern: VibrationPatternType) -> Unit = { _, _ -> },
    onSetBiometricHubLocks: (paymentLedger: Boolean?, voiceMemos: Boolean?, callInsights: Boolean?, vaultBackup: Boolean?) -> Unit = { _, _, _, _ -> },
    onEnableGuestDialerMode: (() -> Unit)? = null,
    onRequireVaultAuth: ((onUnlocked: () -> Unit) -> Unit)? = null,
    onSetDailyDigestConfig: (enabled: Boolean?, hour: Int?, minute: Int?) -> Unit = { _, _, _ -> },
    onOpenDailyDigestPreview: (() -> Unit)? = null,
    onSetSafeExitDefaults: (callerName: String?, delaySeconds: Int?) -> Unit = { _, _ -> },
    onOpenSafeExitDialog: (() -> Unit)? = null,
    onExportEncryptedVaultToUri: (suspend (Uri, String) -> Result<VaultExportSummary>)? = null,
    onImportEncryptedVaultFromUri: (suspend (Uri, String) -> Result<VaultImportSummary>)? = null,
    onSaveEncryptedVaultToDrive: ((String) -> Unit)? = null,
    hasLocalVaultData: Boolean = false,
    onDismissVaultBackupNudge: (() -> Unit)? = null,
    vaultInventory: VaultInventorySnapshot? = null,
    onSaveVaultToDriveWithOptions: ((selectedCategories: Set<VaultBackupCategory>, passphrase: String?) -> Unit)? = null,
    onExportVaultWithOptionsToUri: (suspend (Uri, Set<VaultBackupCategory>, String?) -> Result<VaultExportSummary>)? = null,
    onInspectVaultFromUri: (suspend (Uri, String?) -> Result<VaultBackupPreview>)? = null,
    onApplyVaultPreview: (suspend (VaultBackupPreview, Set<VaultBackupCategory>, Boolean) -> Result<VaultImportSummary>)? = null,
    initialOpenDriveBackupHub: Boolean = false,
    onConsumeOpenDriveBackupHub: (() -> Unit)? = null,
    onStorePendingSafExport: ((Set<VaultBackupCategory>, String?) -> Unit)? = null,
    onConsumePendingSafExport: (() -> Pair<Set<VaultBackupCategory>, String?>?)? = null,
    onSetDefaultReminderDestination: (ReminderDestination) -> Unit = {},
    onSetInternationalQuietHoursGuard: (Boolean) -> Unit = {},
    onSetDefaultQuickAliasCadence: (QuickAliasReminderCadence) -> Unit = {},
    onSetAccidentalDialGuardMode: (AccidentalDialGuardMode) -> Unit = {},
    onSetPolitePingMessage: (String) -> Unit = {},
    onSetKeepScreenAwakeOnKeypadOrHold: (Boolean) -> Unit = {},
    onSetUnansweredCallSendNoteEnabled: (Boolean) -> Unit = {},
    onSetVoiceDictationLanguageTag: (String) -> Unit = {},
    onSetShowCalendarContextOnInCall: (Boolean) -> Unit = {},
    contactsSyncStatus: ContactsSyncStatus = ContactsSyncStatus(),
    onSetContactsSyncEnabled: (Boolean) -> Unit = {},
    onSetContactsSyncAccount: (String, String) -> Unit = { _, _ -> },
    onSyncContactsNow: () -> Unit = {},
    onMigrateLocalContacts: () -> LocalContactsMigrationResult = { LocalContactsMigrationResult(0, 0, 0) },
    onRequestContactsPermission: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var showVoicemailDialog by rememberSaveable { mutableStateOf(false) }
    var showQuickResponseDialog by rememberSaveable { mutableStateOf(false) }
    var showScheduleDialog by rememberSaveable { mutableStateOf(false) }
    var showAnnouncerDialog by rememberSaveable { mutableStateOf(false) }
    var showSpamModeDialog by rememberSaveable { mutableStateOf(false) }
    var showSpeedDialManager by remember { mutableStateOf(false) }
    var editingSpeedDialDigit by remember { mutableStateOf<Int?>(null) }
    var showCsvExportDialog by rememberSaveable { mutableStateOf(false) }
    var showPersonalUpiDialog by rememberSaveable { mutableStateOf(false) }
    var showLocalReceiveQrDialog by rememberSaveable { mutableStateOf(false) }
    var showHeadsetAutoAnswerDialog by rememberSaveable { mutableStateOf(false) }
    var showContactCleanupDialog by rememberSaveable { mutableStateOf(false) }
    var showSimRoutingDialog by rememberSaveable { mutableStateOf(false) }
    var showFocusAutoReplyMessageDialog by rememberSaveable { mutableStateOf(false) }
    var showCalendarContextDialog by rememberSaveable { mutableStateOf(false) }
    var showVipUrgentRingDialog by rememberSaveable { mutableStateOf(false) }
    var showVipContactsManagerDialog by rememberSaveable { mutableStateOf(false) }
    var showCallDurationNudgeDialog by rememberSaveable { mutableStateOf(false) }
    var showMyCardDialog by rememberSaveable { mutableStateOf(false) }
    var showWorkSimQuietDialog by rememberSaveable { mutableStateOf(false) }
    var showFlashOnRingDialog by rememberSaveable { mutableStateOf(false) }
    var showReminderDestinationDialog by rememberSaveable { mutableStateOf(false) }
    var showQuickAliasCadenceDialog by rememberSaveable { mutableStateOf(false) }
    var showAccidentalDialGuardDialog by rememberSaveable { mutableStateOf(false) }
    var showPolitePingDialog by rememberSaveable { mutableStateOf(false) }
    var showContactsSyncDialog by rememberSaveable { mutableStateOf(false) }
    var showVoiceDictationLanguageDialog by rememberSaveable { mutableStateOf(false) }
    var showReportIssueDialog by rememberSaveable { mutableStateOf(false) }
    var showTagVibrationDialog by rememberSaveable { mutableStateOf(false) }
    var showVaultExportPassphraseDialog by rememberSaveable { mutableStateOf(false) }
    var showGoogleDriveBackupHub by remember { mutableStateOf(false) }
    LaunchedEffect(initialOpenDriveBackupHub) {
        if (initialOpenDriveBackupHub) {
            showGoogleDriveBackupHub = true
            onConsumeOpenDriveBackupHub?.invoke()
        }
    }
    var settingsSearchQuery by remember { mutableStateOf("") }
    var vaultExportForDrive by remember { mutableStateOf(false) }
    var pendingExportPassphrase by remember { mutableStateOf<String?>(null) }
    var pendingExportCategories by remember { mutableStateOf(VaultBackupCategory.entries.toSet()) }
    var pendingEncryptedImportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingEncryptedImportError by remember { mutableStateOf<String?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<VaultBackupPreview?>(null) }
    val resolvedVaultInventory = remember(vaultInventory) {
        vaultInventory ?: VaultInventorySnapshot(
            countsByCategory = VaultBackupCategory.entries.associateWith { cat ->
                if (cat == VaultBackupCategory.APP_SETTINGS) 1 else 0
            },
        )
    }
    val effectiveHasLocalVaultData = hasLocalVaultData || resolvedVaultInventory.totalDataItems > 0
    val vaultBackupNudge = remember(
        settings.lastVaultBackupAtMillis,
        settings.vaultBackupNudgeDismissedAtMillis,
        effectiveHasLocalVaultData,
    ) {
        VaultBackupNudgeEvaluator.evaluate(
            lastBackupAtMillis = settings.lastVaultBackupAtMillis,
            nudgeDismissedAtMillis = settings.vaultBackupNudgeDismissedAtMillis,
            hasLocalDataToProtect = effectiveHasLocalVaultData,
        )
    }
    val resolvedHygieneReport = remember(contactHygieneReport, contacts, defaultCountryIso) {
        contactHygieneReport ?: ContactHygieneAnalyzer.analyze(contacts, defaultCountryIso)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var reliabilityStatus by remember(context) {
        mutableStateOf(DefaultDialerHelper.readBackgroundReliabilityStatus(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reliabilityStatus = DefaultDialerHelper.readBackgroundReliabilityStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val exportVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val stored = onConsumePendingSafExport?.invoke()
        val categories = stored?.first ?: pendingExportCategories
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = when {
                onExportVaultWithOptionsToUri != null -> onExportVaultWithOptionsToUri(uri, categories, null)
                onExportVaultToUri != null -> onExportVaultToUri(uri)
                else -> return@launch
            }
            result.fold(
                onSuccess = { summary ->
                    snackbarHostState.showSnackbar("Saved MyPhone Vault (${summary.totalRecords} items)")
                },
                onFailure = { error ->
                    snackbarHostState.showSnackbar("Vault export failed: ${error.message ?: "Unable to write file"}")
                },
            )
        }
    }

    val exportEncryptedVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val stored = onConsumePendingSafExport?.invoke()
        val pass = stored?.second ?: pendingExportPassphrase
        val categories = stored?.first ?: pendingExportCategories
        pendingExportPassphrase = null
        if (uri == null || pass.isNullOrEmpty()) {
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val result = when {
                onExportVaultWithOptionsToUri != null -> onExportVaultWithOptionsToUri(uri, categories, pass)
                onExportEncryptedVaultToUri != null -> onExportEncryptedVaultToUri(uri, pass)
                else -> return@launch
            }
            result.fold(
                onSuccess = { summary ->
                    snackbarHostState.showSnackbar("Saved encrypted Vault (${summary.totalRecords} items)")
                },
                onFailure = { error ->
                    snackbarHostState.showSnackbar("Encrypted Vault export failed: ${error.message ?: "Unable to write file"}")
                },
            )
        }
    }

    val importVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            if (onInspectVaultFromUri != null && onApplyVaultPreview != null) {
                onInspectVaultFromUri(uri, null).fold(
                    onSuccess = { preview ->
                        pendingRestorePreview = preview
                    },
                    onFailure = { error ->
                        if (error is VaultPassphraseRequiredException) {
                            pendingEncryptedImportUri = uri
                            pendingEncryptedImportError = null
                        } else {
                            snackbarHostState.showSnackbar("Vault restore failed: ${error.message ?: "Invalid Vault file"}")
                        }
                    },
                )
            } else if (onImportVaultFromUri != null) {
                onImportVaultFromUri(uri).fold(
                    onSuccess = { summary ->
                        snackbarHostState.showSnackbar("Restored MyPhone Vault (${summary.totalRestored} items)")
                    },
                    onFailure = { error ->
                        if (error is VaultPassphraseRequiredException && onImportEncryptedVaultFromUri != null) {
                            pendingEncryptedImportUri = uri
                            pendingEncryptedImportError = null
                        } else {
                            snackbarHostState.showSnackbar("Vault import failed: ${error.message ?: "Invalid Vault file"}")
                        }
                    },
                )
            }
        }
    }

    val showScreeningSection = matchesSettingsSection(
        title = "Call screening & blocking",
        keywords = SettingsSearchKeywords.SCREENING,
        query = settingsSearchQuery,
    )
    val showDisplaySection = matchesSettingsSection(
        title = "Display options",
        keywords = SettingsSearchKeywords.DISPLAY,
        query = settingsSearchQuery,
    )
    val showSoundsSection = matchesSettingsSection(
        title = "Sounds & calling",
        keywords = SettingsSearchKeywords.SOUNDS,
        query = settingsSearchQuery,
    )
    val showDeviceSection = matchesSettingsSection(
        title = "Device & background reliability",
        keywords = SettingsSearchKeywords.DEVICE,
        query = settingsSearchQuery,
    )
    val showInsightsVaultSection = matchesSettingsSection(
        title = "Insights & Vault backup",
        keywords = SettingsSearchKeywords.INSIGHTS_VAULT,
        query = settingsSearchQuery,
    )
    val showPrivacySection = matchesSettingsSection(
        title = "Privacy & Guest Lock",
        keywords = SettingsSearchKeywords.PRIVACY,
        query = settingsSearchQuery,
    )
    val showDigestSafeExitSection = matchesSettingsSection(
        title = "Daily Digest & Safe Exit",
        keywords = SettingsSearchKeywords.DIGEST_SAFE_EXIT,
        query = settingsSearchQuery,
    )
    val showPaymentsHygieneSection = matchesSettingsSection(
        title = "Payments & contact hygiene",
        keywords = SettingsSearchKeywords.PAYMENTS_HYGIENE,
        query = settingsSearchQuery,
    )
    val showVipSection = matchesSettingsSection(
        title = "VIP & call priority",
        keywords = SettingsSearchKeywords.VIP,
        query = settingsSearchQuery,
    )
    val showAboutSection = matchesSettingsSection(
        title = "About",
        keywords = SettingsSearchKeywords.ABOUT,
        query = settingsSearchQuery,
    )
    val anySettingsMatch = showScreeningSection || showDisplaySection || showSoundsSection ||
        showDeviceSection || showInsightsVaultSection || showPrivacySection ||
        showDigestSafeExitSection || showPaymentsHygieneSection ||
        showVipSection || showAboutSection
    val isDark = isAppDarkSurface()
    // Sensor-based options say so on phones that don't have the sensor (they would do nothing).
    val deviceSensors = remember { DeviceSensors.of(context) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(46.dp),
                shape = CircleShape,
                color = if (isDark) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                },
                border = myPhoneSubtleBorder(
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.42f else 0.65f),
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = settingsSearchQuery,
                            onValueChange = { settingsSearchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_search_input"),
                            decorationBox = { innerTextField ->
                                if (settingsSearchQuery.isEmpty()) {
                                    Text(
                                        text = "Search settings (e.g. vault, spam, VIP, SIM)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            },
                        )
                    }
                    if (settingsSearchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { settingsSearchQuery = "" },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("settings_search_clear"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear settings search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!anySettingsMatch) {
                    item {
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_search_empty_state"),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "No matching settings",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Try searching for spam, vault, SIM, VIP, theme, biometric, or digest.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = { settingsSearchQuery = "" }) {
                                    Text("Clear search")
                                }
                            }
                        }
                    }
                }

                if (showScreeningSection) {
                item {
                    SettingsGroupCard(title = "Call screening & blocking", icon = Icons.Rounded.Shield) {
                    SettingsNavRow(
                        title = "Blocked numbers & wildcard rules",
                        subtitle = "Manage exact numbers and * / ? patterns",
                        onClick = onOpenBlockedNumbers,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "See caller and spam ID",
                        subtitle = "Display network verification & contact lookup info",
                        checked = settings.showCallerAndSpamId,
                        onCheckedChange = onSetCallerIdSpam,
                        switchModifier = Modifier.testTag("settings_caller_spam_id_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Filter suspected spam calls",
                        subtitle = "Auto-reject calls failing network STIR/SHAKEN verification",
                        checked = settings.filterSuspectedSpam,
                        onCheckedChange = onSetFilterSpam,
                        switchModifier = Modifier.testTag("settings_filter_spam_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Spam protection mode",
                        subtitle = settings.spamProtectionMode.displayName,
                        onClick = { showSpamModeDialog = true },
                        modifier = Modifier.testTag("settings_spam_mode_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Strict 140/1600 telemarketer screening",
                        subtitle = "Treat TRAI commercial telemarketer series as high-confidence spam",
                        checked = settings.strictTelemarketerScreening,
                        onCheckedChange = onSetStrictTelemarketerScreening,
                        switchModifier = Modifier.testTag("settings_strict_telemarketer_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Hide blocked & spam calls in All",
                        subtitle = "Keep All recents focused on normal calls (Spam & Blocked tabs stay available)",
                        checked = settings.hideBlockedAndSpamInAllRecents,
                        onCheckedChange = onSetHideBlockedAndSpamInAll,
                        switchModifier = Modifier.testTag("settings_hide_blocked_spam_all_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Repeat-caller breakthrough",
                        subtitle = "Allow 2nd call within 3 min past wildcard/unknown/spam rules",
                        checked = settings.allowRepeatCallerBreakthrough,
                        onCheckedChange = onSetRepeatCallerBreakthrough,
                        switchModifier = Modifier.testTag("settings_repeat_caller_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    val shieldActive = settings.isStrictFocusShieldActive()
                    SettingsSwitchRow(
                        title = "Strict Focus Shield (60m)",
                        subtitle = if (shieldActive) {
                            "Active — non-contacts & suspected spam blocked while contacts & verified callers ring"
                        } else {
                            "Silence/reject non-contacts for 60 minutes (also toggleable from Quick Settings)"
                        },
                        checked = shieldActive,
                        onCheckedChange = { enabled -> onToggleStrictFocusShield?.invoke(enabled) },
                        switchModifier = Modifier.testTag("strict_focus_shield_toggle"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Focus Shield saved-contact reply",
                        subtitle = "Offer or send quick SMS reply when Strict Focus Shield silences a saved contact",
                        checked = settings.focusShieldAutoReplyEnabled,
                        onCheckedChange = onSetFocusShieldAutoReplyEnabled,
                        switchModifier = Modifier.testTag("settings_focus_auto_reply_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Focus Shield reply message",
                        subtitle = settings.focusShieldAutoReplyMessage,
                        onClick = { showFocusAutoReplyMessageDialog = true },
                        modifier = Modifier.testTag("settings_focus_auto_reply_message_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Blocking schedule",
                        subtitle = settings.blockingScheduleMode.displayName,
                        onClick = { showScheduleDialog = true },
                        modifier = Modifier.testTag("settings_blocking_schedule_row"),
                    )
                    if (!isDefaultDialer) {
                        HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                        SettingsNavRow(
                            title = "Set as default phone app",
                            subtitle = "Required to manage calls and in-call UI",
                            onClick = onRequestDefaultDialer,
                        )
                    }
                    // Hidden where the phone doesn't offer the role. As the default phone app MyPhone
                    // already screens calls itself, so the role is only a backup there.
                    val callScreeningRoleAvailable = remember { DefaultDialerHelper.isCallScreeningRoleAvailable(context) }
                    if (!isCallScreeningHeld && callScreeningRoleAvailable) {
                        HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                        SettingsNavRow(
                            title = if (isDefaultDialer) "Call Screening service (optional)" else "Enable Call Screening service",
                            subtitle = if (isDefaultDialer) {
                                "MyPhone already blocks calls as your phone app; this adds a backup layer"
                            } else {
                                "Grant Caller ID & Spam role for background blocking"
                            },
                            onClick = onRequestCallScreeningRole,
                        )
                    }
                }
                }
                }

                if (showDisplaySection) {
                item {
                    SettingsGroupCard(title = "Display options", icon = Icons.Rounded.Palette) {
                    SettingsNavRow(
                        title = "Choose theme",
                        subtitle = when (settings.themeMode) {
                            ThemeMode.SYSTEM -> "System default"
                            ThemeMode.LIGHT -> "Light"
                            ThemeMode.DARK -> "Dark"
                        },
                        onClick = { showThemeDialog = true },
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                        SettingsSwitchRow(
                            title = "Dynamic color (Material You)",
                            subtitle = "Match system wallpaper palette",
                            checked = settings.dynamicColorEnabled,
                            onCheckedChange = onSetDynamicColor,
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Sort contacts by last name",
                        subtitle = if (settings.contactSortOrder == ContactSortOrder.LAST_NAME) {
                            "Currently sorted by last name"
                        } else {
                            "Currently sorted by first name"
                        },
                        checked = settings.contactSortOrder == ContactSortOrder.LAST_NAME,
                        onCheckedChange = { byLast ->
                            onSetSortOrder(
                                if (byLast) ContactSortOrder.LAST_NAME else ContactSortOrder.FIRST_NAME
                            )
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Sync with Phone / Google Contacts",
                        subtitle = if (settings.contactsSyncEnabled) {
                            "Synced with ${contactsSyncStatus.activeAccountLabel} (${contactsSyncStatus.systemContactsCount} contacts)"
                        } else {
                            "Off — Contacts tab, search & Caller ID use only MyPhone's private local contacts"
                        },
                        checked = settings.contactsSyncEnabled,
                        onCheckedChange = onSetContactsSyncEnabled,
                        modifier = Modifier.testTag("settings_contacts_sync_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Contacts sync account & tools",
                        subtitle = if (settings.contactsSyncEnabled) {
                            val localHint = if (contactsSyncStatus.permanentLocalCount > 0) {
                                " · ${contactsSyncStatus.permanentLocalCount} local ready to move"
                            } else {
                                ""
                            }
                            "Default save account: ${contactsSyncStatus.activeAccountLabel}$localHint"
                        } else {
                            "Turn on Contacts sync to pick a Google account or migrate local contacts"
                        },
                        onClick = { showContactsSyncDialog = true },
                        modifier = Modifier.testTag("settings_contacts_sync_account_row"),
                    )
                }
                }
                }

                if (showSoundsSection) {
                item {
                    SettingsGroupCard(title = "Sounds & calling", icon = Icons.AutoMirrored.Rounded.VolumeUp) {
                    SettingsSwitchRow(
                        title = "Dial pad tones",
                        subtitle = "Play DTMF tones while dialing",
                        checked = settings.dialpadTonesEnabled,
                        onCheckedChange = onSetDialpadTones,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Haptic feedback",
                        subtitle = "Vibrate on keypad press and call actions",
                        checked = settings.vibrateOnCallActions,
                        onCheckedChange = onSetVibrateActions,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Vibrate on call answer & hangup",
                        subtitle = "Pulse vibration when outgoing call connects or active call ends",
                        checked = settings.vibrateOnCallConnected,
                        onCheckedChange = onSetVibrateOnCallConnected,
                        switchModifier = Modifier.testTag("settings_vibrate_connected_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Auto-speakerphone when placed flat",
                        subtitle = "Switch to speaker when phone rests face-up on a desk during active calls",
                        checked = settings.autoSpeakerWhenFlatEnabled,
                        onCheckedChange = onSetAutoSpeakerWhenFlat,
                        switchModifier = Modifier.testTag("settings_auto_speaker_flat_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Flip to silence",
                        subtitle = if (deviceSensors.hasAccelerometer) {
                            "Place phone face-down to silence incoming ringtone"
                        } else {
                            "Not available: this phone has no motion sensor"
                        },
                        checked = settings.flipToSilenceEnabled,
                        onCheckedChange = onSetFlipToSilence,
                        switchModifier = Modifier.testTag("settings_flip_to_silence_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Wrong-number check",
                        subtitle = "Ask “Did you mean…?” when a number you type is one digit off a contact's",
                        checked = settings.wrongNumberCheckEnabled,
                        onCheckedChange = onSetWrongNumberCheckEnabled,
                        switchModifier = Modifier.testTag("settings_wrong_number_check_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Dialing help abroad",
                        subtitle = "While roaming, add your home country code to numbers saved without one",
                        checked = settings.assistedDialingEnabled,
                        onCheckedChange = onSetAssistedDialingEnabled,
                        switchModifier = Modifier.testTag("settings_assisted_dialing_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "On-hold reminder",
                        subtitle = "Buzz gently when someone has been on hold for 2 minutes",
                        checked = settings.holdReminderEnabled,
                        onCheckedChange = onSetHoldReminderEnabled,
                        switchModifier = Modifier.testTag("settings_hold_reminder_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Low-battery warning on calls",
                        subtitle = "At 5% battery, offer a one-tap “battery dying, I'll call you back” text",
                        checked = settings.lowBatteryCallHelperEnabled,
                        onCheckedChange = onSetLowBatteryCallHelperEnabled,
                        switchModifier = Modifier.testTag("settings_low_battery_call_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Caller ID announcement",
                        subtitle = when (settings.callerIdAnnouncerMode) {
                            CallerIdAnnouncerMode.NEVER -> "Never"
                            CallerIdAnnouncerMode.HEADSET_ONLY -> "Headset only"
                            CallerIdAnnouncerMode.ALWAYS -> "Always"
                        },
                        onClick = { showAnnouncerDialog = true },
                        modifier = Modifier.testTag("settings_caller_id_announcer_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Whisper pinned note on headset",
                        subtitle = "Read caller's latest call note privately on Bluetooth/wired headset only",
                        checked = settings.whisperPinnedNoteOnHeadset,
                        onCheckedChange = onSetWhisperPinnedNoteOnHeadset,
                        switchModifier = Modifier.testTag("settings_whisper_pinned_note_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Call duration haptic nudges",
                        subtitle = settings.callDurationNudgeMode.displayName,
                        onClick = { showCallDurationNudgeDialog = true },
                        modifier = Modifier.testTag("settings_call_duration_nudge_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "My Card (Send My Info)",
                        subtitle = run {
                            val fieldsCount = MyCardFormatter.availableFields(settings).size
                            if (fieldsCount == 0) "Set up Address, Email, Map Link & UPI ID for 2-tap sharing"
                            else "$fieldsCount field(s) saved for 2-tap sharing"
                        },
                        onClick = { showMyCardDialog = true },
                        modifier = Modifier.testTag("settings_my_card_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Work SIM quiet hours",
                        subtitle = when {
                            settings.workSimLabel.isBlank() && settings.workSimAccountId.isBlank() ->
                                "Select Work SIM to silence after hours & weekends"
                            settings.workSimQuietManualEnabled ->
                                "${settings.workSimLabel.ifBlank { "Work SIM" }} • Silenced manually"
                            settings.workSimQuietScheduleEnabled ->
                                "${settings.workSimLabel.ifBlank { "Work SIM" }} • ${WorkSimQuietEvaluator.formatMinuteOfDay(settings.workSimQuietStartMinute)}–${WorkSimQuietEvaluator.formatMinuteOfDay(settings.workSimQuietEndMinute)}${if (settings.workSimQuietWeekends) " + Weekends" else ""}"
                            else ->
                                "${settings.workSimLabel.ifBlank { "Work SIM" }} • Off (tile ready)"
                        },
                        onClick = { showWorkSimQuietDialog = true },
                        modifier = Modifier.testTag("settings_work_sim_quiet_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    if (onOpenQuickSnippets != null) {
                        SettingsNavRow(
                            title = "Quick Reference Snippets",
                            subtitle = if (quickSnippets.isEmpty()) {
                                "Pin GSTIN, Policy #, IFSC & Address for mid-call read-out"
                            } else {
                                "${quickSnippets.size} snippet(s) saved • Masked by default on call screen"
                            },
                            onClick = onOpenQuickSnippets,
                            modifier = Modifier.testTag("settings_quick_snippets_row"),
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        )
                    }
                    SettingsSwitchRow(
                        title = "Auto-mute on conference bridges",
                        subtitle = "Start Meet/Zoom/Teams/Webex dial-ins muted automatically on connect",
                        checked = settings.autoMuteConferenceBridges,
                        onCheckedChange = onSetAutoMuteConferenceBridges,
                        switchModifier = Modifier.testTag("settings_auto_mute_conference_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Auto-speaker on helplines",
                        subtitle = "Turn on speakerphone for 1800/1860 & saved IVR helplines (skipped if headset connected)",
                        checked = settings.autoSpeakerHelplines,
                        onCheckedChange = onSetAutoSpeakerHelplines,
                        switchModifier = Modifier.testTag("settings_auto_speaker_helplines_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Flash on incoming call",
                        subtitle = settings.flashOnRingMode.displayName,
                        onClick = { showFlashOnRingDialog = true },
                        modifier = Modifier.testTag("settings_flash_on_ring_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Tag vibration patterns",
                        subtitle = "Assign custom vibration pulses for VIP, Family & Work tags",
                        onClick = { showTagVibrationDialog = true },
                        modifier = Modifier.testTag("settings_tag_vibration_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Headset auto-answer",
                        subtitle = "${settings.headsetAutoAnswerMode.displayName} (${settings.headsetAutoAnswerDelaySeconds}s)",
                        onClick = { showHeadsetAutoAnswerDialog = true },
                        modifier = Modifier.testTag("settings_headset_auto_answer_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Raise to ear to switch from speaker",
                        subtitle = if (deviceSensors.hasAccelerometer && deviceSensors.hasProximity) {
                            "Return active speakerphone call to earpiece when lifted to your ear"
                        } else {
                            "Not available: this phone lacks the motion or proximity sensor"
                        },
                        checked = settings.raiseToEarSwitchEnabled,
                        onCheckedChange = onSetRaiseToEarSwitchEnabled,
                        switchModifier = Modifier.testTag("settings_raise_to_ear_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Smart dual-SIM routing",
                        subtitle = if (settings.simRoutingRules.isEmpty()) {
                            "Auto-select SIM by contact tag, prefix, or work hours"
                        } else {
                            "${settings.simRoutingRules.count { it.enabled }} active rule(s)"
                        },
                        onClick = { showSimRoutingDialog = true },
                        modifier = Modifier.testTag("settings_sim_routing_rules_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Speed dial (2–9)",
                        subtitle = "${speedDials.size} of 8 slots assigned",
                        onClick = { showSpeedDialManager = true },
                        modifier = Modifier.testTag("settings_speed_dial_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Quick responses",
                        subtitle = "${settings.quickResponses.size} SMS templates for declining calls",
                        onClick = { showQuickResponseDialog = true },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Voicemail number",
                        subtitle = settings.voicemailNumber.trim()
                            .takeIf { it.isNotEmpty() && it != VoicemailNumberResolver.LEGACY_DEFAULT }
                            ?: VoicemailNumberResolver.carrierVoicemailNumber(context)?.let { "From your SIM: $it" }
                            ?: settings.voicemailNumber.trim().ifEmpty { "Not provided by your carrier — tap to set" },
                        onClick = { showVoicemailDialog = true },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Calling accounts",
                        subtitle = "SIM cards, Wi-Fi calling, and call forwarding",
                        onClick = { DefaultDialerHelper.openCallingAccountsSettings(context) },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "System sound & vibration settings",
                        subtitle = "Ringtone and Do Not Disturb preferences",
                        onClick = {
                            runCatchingLogged {
                                context.startActivity(
                                    Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Calendar meeting context & dial-in",
                        subtitle = if (hasCalendarPermission) {
                            "Enabled — shows caller meeting context, busy SMS, & dial-in bridge"
                        } else {
                            "Optional — tap to grant Calendar access for meeting context"
                        },
                        onClick = {
                            if (hasCalendarPermission) {
                                showCalendarContextDialog = true
                            } else {
                                onRequestCalendarPermission?.invoke()
                            }
                        },
                        modifier = Modifier.testTag("settings_calendar_context_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Auto-silence unknown callers during meetings",
                        subtitle = "Silences unknown non-VIP callers during busy Google Calendar meetings (contacts, VIPs & Delivery Pass still ring)",
                        checked = settings.autoSilenceUnknownDuringMeetings,
                        onCheckedChange = { enabled ->
                            if (enabled && !hasCalendarPermission) {
                                onRequestCalendarPermission?.invoke()
                            }
                            onSetAutoSilenceDuringMeetings(enabled)
                        },
                        modifier = Modifier.testTag("settings_auto_silence_meetings_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Show calendar event chips on call screen",
                        subtitle = "Display exact-match Google Calendar events for the caller inside the in-call context card",
                        checked = settings.showCalendarContextOnInCall,
                        onCheckedChange = onSetShowCalendarContextOnInCall,
                        modifier = Modifier.testTag("settings_show_calendar_context_incall_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Default reminder destination",
                        subtitle = "${settings.defaultReminderDestination.displayName} — ${settings.defaultReminderDestination.description}",
                        onClick = { showReminderDestinationDialog = true },
                        modifier = Modifier.testTag("settings_reminder_destination_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "International Quiet-Hours Guard",
                        subtitle = "Warn before dialing foreign numbers between 10 PM and 8 AM their local time, with 1-tap schedule for 9:00 AM",
                        checked = settings.internationalQuietHoursGuardEnabled,
                        onCheckedChange = onSetInternationalQuietHoursGuard,
                        modifier = Modifier.testTag("settings_intl_quiet_guard_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Quick Alias promotion reminder",
                        subtitle = "${settings.defaultQuickAliasCadence.displayName} — ${settings.defaultQuickAliasCadence.description}",
                        onClick = { showQuickAliasCadenceDialog = true },
                        modifier = Modifier.testTag("settings_quick_alias_cadence_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Accidental dial guard",
                        subtitle = "${settings.accidentalDialGuardMode.displayName} — ${settings.accidentalDialGuardMode.description}",
                        onClick = { showAccidentalDialGuardDialog = true },
                        modifier = Modifier.testTag("settings_accidental_dial_guard_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "\"Free to talk?\" polite ping message",
                        subtitle = settings.politePingMessage,
                        onClick = { showPolitePingDialog = true },
                        modifier = Modifier.testTag("settings_polite_ping_message_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Keep screen awake on keypad & hold",
                        subtitle = "Prevent screen lock while using the in-call keypad or waiting on hold",
                        checked = settings.keepScreenAwakeOnKeypadOrHold,
                        onCheckedChange = onSetKeepScreenAwakeOnKeypadOrHold,
                        modifier = Modifier.testTag("settings_keep_screen_awake_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Unanswered call \"Send a note\" pill",
                        subtitle = "After an unanswered or declined call, a 2-second pill lets you record a voice note (sent as audio via WhatsApp or another app) or type one, plus an SMS",
                        checked = settings.unansweredCallSendNoteEnabled,
                        onCheckedChange = onSetUnansweredCallSendNoteEnabled,
                        modifier = Modifier.testTag("settings_unanswered_send_note_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Voice dictation language",
                        subtitle = WorkspaceActionsHelper.resolveVoiceDictationLanguageLabel(
                            settings.voiceDictationLanguageTag,
                        ),
                        onClick = { showVoiceDictationLanguageDialog = true },
                        modifier = Modifier.testTag("settings_voice_dictation_language_row"),
                    )
                }
                }
                }

                if (showDeviceSection) {
                item {
                    val batteryUnrestricted = reliabilityStatus.batteryUnrestricted
                    val backgroundRestricted = reliabilityStatus.backgroundRestricted
                    val exactAlarmsAllowed = reliabilityStatus.exactAlarmsAllowed
                    val fullScreenAllowed = reliabilityStatus.fullScreenAllowed
                    val hasOemAutoStart = reliabilityStatus.hasOemAutoStartScreen
                    SettingsGroupCard(title = "Device & background reliability", icon = Icons.Rounded.BatterySaver) {
                    SettingsNavRow(
                        title = "Background call screening & battery",
                        subtitle = when {
                            backgroundRestricted ->
                                "Background restricted by Android — tap to allow Unrestricted so call screening, Auto-Redial & reminders never stall"
                            batteryUnrestricted ->
                                "Unrestricted — call screening, Auto-Redial & reminders stay reliable in Doze"
                            else ->
                                "Battery optimization active — tap for 1-tap Unrestricted exemption (recommended on Samsung, Xiaomi, OnePlus, Vivo)"
                        },
                        onClick = { DefaultDialerHelper.requestBatteryUnrestricted(context) },
                        modifier = Modifier.testTag("settings_battery_optimization_row"),
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        )
                        SettingsNavRow(
                            title = "Exact alarms (Reminders, Safe Exit & Auto-Redial)",
                            subtitle = if (exactAlarmsAllowed) {
                                "Allowed — wakeups fire on time even during Doze"
                            } else {
                                "Restricted — tap to allow exact alarms so reminders & Auto-Redial fire on time"
                            },
                            onClick = { DefaultDialerHelper.openExactAlarmSettings(context) },
                            modifier = Modifier.testTag("settings_exact_alarms_row"),
                        )
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        )
                        SettingsNavRow(
                            title = "Full-screen incoming call alerts",
                            subtitle = if (fullScreenAllowed) {
                                "Allowed — lock-screen incoming calls show full screen"
                            } else {
                                "Restricted — tap to allow full-screen call notifications"
                            },
                            onClick = { DefaultDialerHelper.openFullScreenIntentSettings(context) },
                            modifier = Modifier.testTag("settings_fullscreen_intent_row"),
                        )
                    }
                    if (hasOemAutoStart) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        )
                        SettingsNavRow(
                            title = "OEM Auto-Start & background protection",
                            subtitle = "Stop the phone's battery manager from freezing call screening and reminders (and allow them after a restart)",
                            onClick = { DefaultDialerHelper.openOemAutoStartSettings(context) },
                            modifier = Modifier.testTag("settings_oem_autostart_row"),
                        )
                    }
                    if (DefaultDialerHelper.isXiaomiFamily()) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        )
                        SettingsNavRow(
                            title = "Pop-up & lock-screen permissions (Xiaomi)",
                            subtitle = "Turn on \"Display pop-up windows while running in the background\", \"Show on lock screen\" and \"Home screen shortcuts\" so calls open full screen",
                            onClick = { DefaultDialerHelper.openXiaomiOtherPermissions(context) },
                            modifier = Modifier.testTag("settings_xiaomi_permissions_row"),
                        )
                    }
                }
                }
                }

                if (showInsightsVaultSection) {
                item {
                    SettingsGroupCard(title = "Insights & Vault backup", icon = Icons.Rounded.Backup) {
                    SettingsNavRow(
                        title = "Call Insights & Dual-SIM stats",
                        subtitle = "Talk time per SIM, top contacts, and offline spam analytics",
                        onClick = { onOpenCallInsights?.invoke() },
                        modifier = Modifier.testTag("settings_call_insights_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Export Call Log (Sheets / CSV)",
                        subtitle = "Open RFC-4180 billing & call log CSV in Google Sheets or save to Drive",
                        onClick = { showCsvExportDialog = true },
                        modifier = Modifier.testTag("export_call_log_sheets_button"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    if (vaultBackupNudge.shouldNudge) {
                        VaultBackupNudgeCard(
                            status = vaultBackupNudge,
                            onBackUpNow = {
                                val openHub = { showGoogleDriveBackupHub = true }
                                if (settings.biometricLockVaultBackup && onRequireVaultAuth != null) {
                                    onRequireVaultAuth { openHub() }
                                } else {
                                    openHub()
                                }
                            },
                            onDismissNudge = { onDismissVaultBackupNudge?.invoke() },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    SettingsNavRow(
                        title = "Google Drive Backup & Restore",
                        subtitle = "${vaultBackupNudge.statusLabel} • ${resolvedVaultInventory.totalDataItems} saved item(s) • Encrypted .myphone or .json",
                        onClick = {
                            val openHub = { showGoogleDriveBackupHub = true }
                            if (settings.biometricLockVaultBackup && onRequireVaultAuth != null) {
                                onRequireVaultAuth { openHub() }
                            } else {
                                openHub()
                            }
                        },
                        modifier = Modifier.testTag("settings_google_drive_backup_hub_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Redact sensitive snippets on Vault export",
                        subtitle = "Mask sensitive Quick Reference Snippets (••••1234) inside exported JSON backups",
                        checked = settings.redactSensitiveSnippetsOnVaultExport,
                        onCheckedChange = onSetRedactSensitiveSnippetsOnVaultExport,
                        switchModifier = Modifier.testTag("settings_redact_snippets_vault_switch"),
                    )
                }
                }
                }

                if (showPrivacySection) {
                item {
                    SettingsGroupCard(title = "Privacy & Guest Lock", icon = Icons.Rounded.Lock) {
                    if (onEnableGuestDialerMode != null) {
                        SettingsNavRow(
                            title = "Guest Dialer Mode",
                            subtitle = "Hide Recents, Contacts, Notes & Ledger and show only a clean Dialpad until unlocked",
                            onClick = onEnableGuestDialerMode,
                            modifier = Modifier.testTag("settings_guest_dialer_mode_row"),
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        )
                    }
                    SettingsSwitchRow(
                        title = "Biometric lock: Payment Ledger",
                        subtitle = "Require fingerprint/PIN before opening Vendor Payment Ledger",
                        checked = settings.biometricLockPaymentLedger,
                        onCheckedChange = { onSetBiometricHubLocks(it, null, null, null) },
                        switchModifier = Modifier.testTag("settings_biometric_lock_ledger_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Biometric lock: Voice Memos",
                        subtitle = "Require fingerprint/PIN before opening Voice Memos Hub",
                        checked = settings.biometricLockVoiceMemos,
                        onCheckedChange = { onSetBiometricHubLocks(null, it, null, null) },
                        switchModifier = Modifier.testTag("settings_biometric_lock_memos_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Biometric lock: Call Insights",
                        subtitle = "Require fingerprint/PIN before opening Call Insights",
                        checked = settings.biometricLockCallInsights,
                        onCheckedChange = { onSetBiometricHubLocks(null, null, it, null) },
                        switchModifier = Modifier.testTag("settings_biometric_lock_insights_switch"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsSwitchRow(
                        title = "Biometric lock: Vault Backup",
                        subtitle = "Require fingerprint/PIN before exporting or restoring Vault JSON",
                        checked = settings.biometricLockVaultBackup,
                        onCheckedChange = { onSetBiometricHubLocks(null, null, null, it) },
                        switchModifier = Modifier.testTag("settings_biometric_lock_vault_switch"),
                    )
                }
                }
                }

                if (showDigestSafeExitSection) {
                item {
                    SettingsGroupCard(title = "Daily Digest & Safe Exit", icon = Icons.Rounded.NotificationsActive) {
                    SettingsSwitchRow(
                        title = "End-of-Day Follow-Up Digest",
                        subtitle = "Local daily notification at ${com.myphone.dialer.ui.components.formatDigestTimeLabel(settings.dailyDigestHour, settings.dailyDigestMinute)} (only fires when items are pending)",
                        checked = settings.dailyDigestEnabled,
                        onCheckedChange = { onSetDailyDigestConfig(it, null, null) },
                        switchModifier = Modifier.testTag("settings_daily_digest_switch"),
                    )
                    if (settings.dailyDigestEnabled) {
                        val digestPresets = listOf(
                            Triple(18, 30, "6:30 PM"),
                            Triple(19, 30, "7:30 PM"),
                            Triple(20, 30, "8:30 PM"),
                            Triple(21, 0, "9:00 PM"),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            digestPresets.forEach { (h, m, label) ->
                                FilterChip(
                                    selected = settings.dailyDigestHour == h && settings.dailyDigestMinute == m,
                                    onClick = { onSetDailyDigestConfig(null, h, m) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("settings_digest_time_${h}_${m}"),
                                )
                            }
                        }
                    }
                    if (onOpenDailyDigestPreview != null) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        )
                        SettingsNavRow(
                            title = "Preview today's follow-up digest",
                            subtitle = "See unreturned missed calls, due callbacks & pending talking points",
                            onClick = onOpenDailyDigestPreview,
                            modifier = Modifier.testTag("settings_daily_digest_preview_row"),
                        )
                    }
                    if (onOpenSafeExitDialog != null) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        )
                        SettingsNavRow(
                            title = "Safe Exit / Fake Incoming Call",
                            subtitle = "Default: ${settings.safeExitCallerName} in ${settings.safeExitDelaySeconds}s (also available as a Quick Settings tile)",
                            onClick = onOpenSafeExitDialog,
                            modifier = Modifier.testTag("settings_safe_exit_row"),
                        )
                    }
                }
                }
                }

                if (showPaymentsHygieneSection) {
                item {
                    SettingsGroupCard(title = "Payments & contact hygiene", icon = Icons.Rounded.Payments) {
                    SettingsNavRow(
                        title = "Personal UPI ID",
                        subtitle = settings.personalUpiId.ifBlank { "Set your UPI ID to show offline Receive QR" },
                        onClick = { showPersonalUpiDialog = true },
                        modifier = Modifier.testTag("settings_personal_upi_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Show Receive UPI QR",
                        subtitle = "Generate an offline UPI QR code with optional amount & note",
                        onClick = {
                            if (onOpenReceiveUpiQr != null) {
                                onOpenReceiveUpiQr()
                            } else {
                                showLocalReceiveQrDialog = true
                            }
                        },
                        modifier = Modifier.testTag("settings_receive_upi_qr_button"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Contact hygiene & cleanup",
                        subtitle = if (resolvedHygieneReport.totalIssues == 0) {
                            "No duplicates or unformatted numbers found"
                        } else {
                            "${resolvedHygieneReport.duplicateGroups.size} duplicates, ${resolvedHygieneReport.unformattedNumbers.size} unformatted"
                        },
                        onClick = { showContactCleanupDialog = true },
                        modifier = Modifier.testTag("settings_contact_cleanup_button"),
                    )
                }
                }
                }

                if (showVipSection) {
                item {
                    val vipCount = remember(contacts, contactTagsByPhoneKey, defaultCountryIso) {
                        contacts.count { c ->
                            c.phones.any { p ->
                                val key = com.myphone.dialer.domain.blocking.PhoneNumberNormalizer.normalizeLookupKey(
                                    p.number,
                                    defaultCountryIso,
                                )
                                contactTagsByPhoneKey[key]?.any {
                                    it.equals(ContactTagsRepository.VIP_TAG, ignoreCase = true)
                                } == true
                            }
                        }
                    }
                    SettingsGroupCard(title = "VIP & call priority", icon = Icons.Rounded.Star) {
                    SettingsNavRow(
                        title = "VIP urgent ring escalation",
                        subtitle = "${settings.vipUrgentRingMode.displayName} — ${settings.vipUrgentRingMode.description}",
                        onClick = { showVipUrgentRingDialog = true },
                        modifier = Modifier.testTag("settings_vip_urgent_ring_row"),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                    )
                    SettingsNavRow(
                        title = "Manage VIP contacts",
                        subtitle = if (vipCount == 0) {
                            "No VIP contacts yet — tap to mark urgent contacts"
                        } else {
                            "$vipCount VIP contact(s) — bypass Strict Focus Shield & silent mode"
                        },
                        onClick = { showVipContactsManagerDialog = true },
                        modifier = Modifier.testTag("settings_vip_contacts_row"),
                    )
                }
                }
                }

                if (showAboutSection) {
                item {
                    SettingsGroupCard(title = "About", icon = Icons.Rounded.Info) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Phone (Private Clone)", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Version v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) • Compatible with all Android 10+ phones (Pixel, Samsung, OnePlus, Xiaomi, Oppo, Vivo, Motorola, Sony, Nothing, and future Android versions) • Includes * and ? wildcard call blocking.",
                                style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        )
                        SettingsNavRow(
                            title = "Report an issue on GitHub",
                            subtitle = "Submit a bug report or feature request with optional redacted screenshots (${BuildConfig.GITHUB_REPO_URL.removePrefix("https://")})",
                            onClick = { showReportIssueDialog = true },
                            modifier = Modifier.testTag("settings_report_github_issue_row"),
                        )
                    }
                }
                }
            }
        }
    }

    if (showVaultExportPassphraseDialog) {
        VaultPassphraseExportDialog(
            title = if (vaultExportForDrive) "Save Encrypted Vault to Drive" else "Encrypt MyPhone Vault",
            primaryButtonLabel = if (vaultExportForDrive) "Encrypt & Save to Drive" else "Encrypt & Export (.myphone)",
            plainButtonLabel = if (vaultExportForDrive) "Save Unencrypted (.json)" else "Export Unencrypted (.json)",
            onConfirmEncrypted = { pass ->
                showVaultExportPassphraseDialog = false
                if (vaultExportForDrive) {
                    onSaveEncryptedVaultToDrive?.invoke(pass)
                } else {
                    pendingExportPassphrase = pass
                    pendingExportCategories = VaultBackupCategory.entries.toSet()
                    onStorePendingSafExport?.invoke(VaultBackupCategory.entries.toSet(), pass)
                    runCatchingLogged {
                        exportEncryptedVaultLauncher.launch(VaultBackupRepository.DEFAULT_ENCRYPTED_EXPORT_FILENAME)
                    }.onFailure {
                        pendingExportPassphrase = null
                        onConsumePendingSafExport?.invoke()
                        scope.launch {
                            snackbarHostState.showSnackbar("No file manager app available on this device")
                        }
                    }
                }
            },
            onConfirmUnencrypted = {
                showVaultExportPassphraseDialog = false
                if (vaultExportForDrive) {
                    onSaveVaultToDrive?.invoke()
                } else {
                    pendingExportCategories = VaultBackupCategory.entries.toSet()
                    onStorePendingSafExport?.invoke(VaultBackupCategory.entries.toSet(), null)
                    runCatchingLogged {
                        exportVaultLauncher.launch(VaultBackupRepository.DEFAULT_EXPORT_FILENAME)
                    }.onFailure {
                        onConsumePendingSafExport?.invoke()
                        scope.launch {
                            snackbarHostState.showSnackbar("No file manager app available on this device")
                        }
                    }
                }
            },
            onDismiss = { showVaultExportPassphraseDialog = false },
        )
    }

    if (showGoogleDriveBackupHub) {
        GoogleDriveBackupHubDialog(
            secureWindow = settings.biometricLockVaultBackup,
            inventory = resolvedVaultInventory,
            backupStatus = vaultBackupNudge,
            onBackUpToGoogleDrive = { categories, pass ->
                showGoogleDriveBackupHub = false
                when {
                    onSaveVaultToDriveWithOptions != null -> onSaveVaultToDriveWithOptions(categories, pass)
                    pass != null && onSaveEncryptedVaultToDrive != null -> onSaveEncryptedVaultToDrive(pass)
                    onSaveVaultToDrive != null -> onSaveVaultToDrive()
                    else -> {
                        scope.launch {
                            snackbarHostState.showSnackbar("Google Drive backup is not available on this screen")
                        }
                    }
                }
            },
            onSaveViaSaf = { categories, pass ->
                showGoogleDriveBackupHub = false
                pendingExportCategories = categories
                onStorePendingSafExport?.invoke(categories, pass)
                if (pass != null) {
                    pendingExportPassphrase = pass
                    runCatchingLogged {
                        exportEncryptedVaultLauncher.launch(
                            VaultBackupCapabilityAdapter.buildTimestampedFilename(encrypted = true),
                        )
                    }.onFailure {
                        pendingExportPassphrase = null
                        onConsumePendingSafExport?.invoke()
                        scope.launch {
                            snackbarHostState.showSnackbar("No file manager app available on this device")
                        }
                    }
                } else {
                    runCatchingLogged {
                        exportVaultLauncher.launch(
                            VaultBackupCapabilityAdapter.buildTimestampedFilename(encrypted = false),
                        )
                    }.onFailure {
                        onConsumePendingSafExport?.invoke()
                        scope.launch {
                            snackbarHostState.showSnackbar("No file manager app available on this device")
                        }
                    }
                }
            },
            onRestoreFromDriveOrFiles = {
                showGoogleDriveBackupHub = false
                runCatchingLogged {
                    importVaultLauncher.launch(
                        arrayOf(
                            "application/json",
                            "text/plain",
                            "application/octet-stream",
                            "*/*",
                        ),
                    )
                }.onFailure {
                    scope.launch {
                        snackbarHostState.showSnackbar("No file manager app available on this device")
                    }
                }
            },
            onDismiss = { showGoogleDriveBackupHub = false },
        )
    }

    pendingRestorePreview?.let { preview ->
        VaultRestorePreviewDialog(
            preview = preview,
            onConfirmRestore = { categories, replaceExisting ->
                val applier = onApplyVaultPreview ?: return@VaultRestorePreviewDialog
                pendingRestorePreview = null
                scope.launch {
                    applier(preview, categories, replaceExisting).fold(
                        onSuccess = { summary ->
                            val skippedNote = if (summary.skippedCategories.isNotEmpty()) {
                                " (skipped: ${summary.skippedCategories.joinToString()})"
                            } else {
                                ""
                            }
                            val capNote = if (summary.capabilityNotes.isNotEmpty()) {
                                " • ${summary.capabilityNotes.first()}"
                            } else {
                                ""
                            }
                            snackbarHostState.showSnackbar(
                                "Restored ${summary.totalRestored} item(s)$skippedNote$capNote",
                            )
                        },
                        onFailure = { err ->
                            snackbarHostState.showSnackbar(
                                "Restore failed: ${err.message ?: "Unable to apply backup"}",
                            )
                        },
                    )
                }
            },
            onDismiss = { pendingRestorePreview = null },
        )
    }

    pendingEncryptedImportUri?.let { encryptedUri ->
        VaultPassphraseUnlockDialog(
            errorMessage = pendingEncryptedImportError,
            onUnlock = { pass ->
                scope.launch {
                    if (onInspectVaultFromUri != null && onApplyVaultPreview != null) {
                        onInspectVaultFromUri(encryptedUri, pass).fold(
                            onSuccess = { preview ->
                                pendingEncryptedImportUri = null
                                pendingEncryptedImportError = null
                                pendingRestorePreview = preview
                            },
                            onFailure = { err ->
                                pendingEncryptedImportError = err.message ?: "Wrong passphrase or corrupted Vault file"
                            },
                        )
                    } else if (onImportEncryptedVaultFromUri != null) {
                        onImportEncryptedVaultFromUri(encryptedUri, pass).fold(
                            onSuccess = { summary ->
                                pendingEncryptedImportUri = null
                                pendingEncryptedImportError = null
                                snackbarHostState.showSnackbar("Decrypted & restored Vault (${summary.totalRestored} items)")
                            },
                            onFailure = { err ->
                                pendingEncryptedImportError = err.message ?: "Wrong passphrase or corrupted Vault file"
                            },
                        )
                    }
                }
            },
            onDismiss = {
                pendingEncryptedImportUri = null
                pendingEncryptedImportError = null
            },
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Choose theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.themeMode == mode,
                                onClick = {
                                    onSetThemeMode(mode)
                                    showThemeDialog = false
                                },
                            )
                            Text(
                                when (mode) {
                                    ThemeMode.SYSTEM -> "System default"
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.DARK -> "Dark"
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("Close") }
            },
        )
    }

    if (showVoicemailDialog) {
        var vmNum by remember { mutableStateOf(settings.voicemailNumber) }
        AlertDialog(
            onDismissRequest = { showVoicemailDialog = false },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text("Voicemail number") },
            text = {
                OutlinedTextField(
                    value = vmNum,
                    onValueChange = { vmNum = it },
                    label = { Text("Voicemail number (empty = from your SIM)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.withPhoneNumerals(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSetVoicemailNumber(vmNum)
                    showVoicemailDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showVoicemailDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showQuickResponseDialog) {
        var editedText by remember { mutableStateOf(settings.quickResponses.joinToString("\n")) }
        AlertDialog(
            onDismissRequest = { showQuickResponseDialog = false },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text("Quick responses (one per line)") },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    minLines = 4,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSetQuickResponses(editedText.lines())
                    showQuickResponseDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showQuickResponseDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showScheduleDialog) {
        var selectedMode by remember(settings.blockingScheduleMode) {
            mutableStateOf(settings.blockingScheduleMode)
        }
        var customStartHour by remember(settings.customScheduleStartMinute) {
            mutableStateOf((settings.customScheduleStartMinute / 60).coerceIn(0, 23))
        }
        var customEndHour by remember(settings.customScheduleEndMinute) {
            mutableStateOf((settings.customScheduleEndMinute / 60).coerceIn(0, 23))
        }
        AlertDialog(
            onDismissRequest = { showScheduleDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Blocking schedule") },
            text = {
                Column(
                    modifier = Modifier.testTag("settings_blocking_schedule_dialog"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BlockingScheduleMode.entries.forEach { mode ->
                        val optionTag = when (mode) {
                            BlockingScheduleMode.STRICTLY_ALL -> "settings_schedule_option_strictly_all"
                            BlockingScheduleMode.NIGHT_HOURS -> "settings_schedule_option_night_hours"
                            BlockingScheduleMode.WORK_HOURS -> "settings_schedule_option_work_hours"
                            BlockingScheduleMode.CUSTOM -> "settings_schedule_option_custom"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(optionTag)
                                .clickable {
                                    selectedMode = mode
                                    // Custom is only applied with "Save" (it needs its hours); presets apply at once.
                                    if (mode != BlockingScheduleMode.CUSTOM) {
                                        onSetBlockingScheduleMode(mode)
                                        showScheduleDialog = false
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedMode == mode,
                                onClick = {
                                    selectedMode = mode
                                    // Custom is only applied with "Save" (it needs its hours); presets apply at once.
                                    if (mode != BlockingScheduleMode.CUSTOM) {
                                        onSetBlockingScheduleMode(mode)
                                        showScheduleDialog = false
                                    }
                                },
                            )
                            Column {
                                Text(mode.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (selectedMode == BlockingScheduleMode.CUSTOM) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        Text(
                            text = "Custom active window (${String.format(java.util.Locale.US, "%02d:00", customStartHour)} – ${String.format(java.util.Locale.US, "%02d:00", customEndHour)})",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.testTag("settings_custom_schedule_summary"),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Start hour", style = MaterialTheme.typography.bodyMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = { customStartHour = (customStartHour + 23) % 24 },
                                    modifier = Modifier.testTag("settings_custom_start_minus"),
                                ) { Text("-") }
                                Text(
                                    String.format(java.util.Locale.US, "%02d:00", customStartHour),
                                    style = MaterialTheme.typography.titleSmall.withPhoneNumerals(),
                                )
                                TextButton(
                                    onClick = { customStartHour = (customStartHour + 1) % 24 },
                                    modifier = Modifier.testTag("settings_custom_start_plus"),
                                ) { Text("+") }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("End hour", style = MaterialTheme.typography.bodyMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = { customEndHour = (customEndHour + 23) % 24 },
                                    modifier = Modifier.testTag("settings_custom_end_minus"),
                                ) { Text("-") }
                                Text(
                                    String.format(java.util.Locale.US, "%02d:00", customEndHour),
                                    style = MaterialTheme.typography.titleSmall.withPhoneNumerals(),
                                )
                                TextButton(
                                    onClick = { customEndHour = (customEndHour + 1) % 24 },
                                    modifier = Modifier.testTag("settings_custom_end_plus"),
                                ) { Text("+") }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (selectedMode == BlockingScheduleMode.CUSTOM) {
                            onSetCustomScheduleWindow(customStartHour * 60, customEndHour * 60)
                            onSetBlockingScheduleMode(BlockingScheduleMode.CUSTOM)
                        }
                        showScheduleDialog = false
                    },
                    modifier = Modifier.testTag("settings_schedule_confirm_button"),
                ) { Text(if (selectedMode == BlockingScheduleMode.CUSTOM) "Save" else "Close") }
            },
        )
    }

    if (showAnnouncerDialog) {
        fun selectAnnouncerMode(mode: CallerIdAnnouncerMode) {
            onSetCallerIdAnnouncerMode(mode)
            showAnnouncerDialog = false
            if (mode != CallerIdAnnouncerMode.NEVER) {
                // Phones without a working text-to-speech voice would stay silent: say so and open
                // the voice settings.
                com.myphone.dialer.telecom.TtsAvailabilityProbe.check(context) { available ->
                    if (!available) {
                        Toast.makeText(
                            context,
                            "No text-to-speech voice is set up on this phone. Install one to hear caller names.",
                            Toast.LENGTH_LONG,
                        ).show()
                        com.myphone.dialer.telecom.TtsAvailabilityProbe.openTtsSettings(context)
                    }
                }
            }
        }
        AlertDialog(
            onDismissRequest = { showAnnouncerDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Caller ID announcement") },
            text = {
                Column(modifier = Modifier.testTag("caller_id_announcer_dialog")) {
                    CallerIdAnnouncerMode.entries.forEach { mode ->
                        val optionTag = when (mode) {
                            CallerIdAnnouncerMode.NEVER -> "caller_id_announcer_option_never"
                            CallerIdAnnouncerMode.HEADSET_ONLY -> "caller_id_announcer_option_headset_only"
                            CallerIdAnnouncerMode.ALWAYS -> "caller_id_announcer_option_always"
                        }
                        val label = when (mode) {
                            CallerIdAnnouncerMode.NEVER -> "Never"
                            CallerIdAnnouncerMode.HEADSET_ONLY -> "Headset only"
                            CallerIdAnnouncerMode.ALWAYS -> "Always"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(optionTag)
                                .clickable {
                                    selectAnnouncerMode(mode)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.callerIdAnnouncerMode == mode,
                                onClick = { selectAnnouncerMode(mode) },
                            )
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAnnouncerDialog = false }) { Text("Close") }
            },
        )
    }

    if (showSpeedDialManager) {
        AlertDialog(
            onDismissRequest = { showSpeedDialManager = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Speed dial (2–9)") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("speed_dial_manager_dialog"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (digit in 2..9) {
                        val entry = speedDials[digit]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("speed_dial_slot_$digit")
                                .clickable { editingSpeedDialDigit = digit }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Key $digit",
                                style = MaterialTheme.typography.titleSmall.withPhoneNumerals(),
                            )
                            Text(
                                text = entry?.let {
                                    if (it.displayLabel.isNotBlank()) "${it.displayLabel} (${it.phoneNumber})"
                                    else it.phoneNumber
                                } ?: "Not assigned",
                                style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (digit < 9) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedDialManager = false }) { Text("Done") }
            },
        )
    }

    editingSpeedDialDigit?.let { digit ->
        SpeedDialAssignDialog(
            digit = digit,
            existing = speedDials[digit],
            contacts = contacts,
            onDismiss = { editingSpeedDialDigit = null },
            onSave = { number, label ->
                onAssignSpeedDial?.invoke(digit, number, label)
                editingSpeedDialDigit = null
            },
            onClear = {
                onClearSpeedDial?.invoke(digit)
                editingSpeedDialDigit = null
            },
        )
    }

    if (showSpamModeDialog) {
        AlertDialog(
            onDismissRequest = { showSpamModeDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Spam protection mode") },
            text = {
                Column(modifier = Modifier.testTag("spam_protection_mode_dialog")) {
                    SpamProtectionMode.entries.forEach { mode ->
                        val optionTag = when (mode) {
                            SpamProtectionMode.WARN_ONLY -> "spam_mode_option_warn_only"
                            SpamProtectionMode.SILENCE_SPAM_RINGER -> "spam_mode_option_silence_spam_ringer"
                            SpamProtectionMode.AUTO_REJECT_SPAM -> "spam_mode_option_auto_reject_spam"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(optionTag)
                                .clickable {
                                    onSetSpamProtectionMode(mode)
                                    showSpamModeDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.spamProtectionMode == mode,
                                onClick = {
                                    onSetSpamProtectionMode(mode)
                                    showSpamModeDialog = false
                                },
                            )
                            Column {
                                Text(mode.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpamModeDialog = false }) { Text("Close") }
            },
        )
    }

    if (showCsvExportDialog) {
        CallLogCsvExportDialog(
            callLogs = callLogs,
            onDismiss = { showCsvExportDialog = false },
            onSaveCsvToUri = onSaveCsvToUri,
            onFeedback = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
        )
    }

    if (showPersonalUpiDialog) {
        var upiIdInput by remember(settings.personalUpiId) { mutableStateOf(settings.personalUpiId) }
        var upiNameInput by remember(settings.personalUpiName) { mutableStateOf(settings.personalUpiName) }
        AlertDialog(
            onDismissRequest = { showPersonalUpiDialog = false },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text("Personal UPI details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = upiIdInput,
                        onValueChange = { upiIdInput = it },
                        label = { Text("UPI ID (e.g. name@bank)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = upiNameInput,
                        onValueChange = { upiNameInput = it },
                        label = { Text("Display name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetPersonalUpi(upiIdInput, upiNameInput)
                        showPersonalUpiDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showPersonalUpiDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showLocalReceiveQrDialog) {
        ReceiveUpiQrDialog(
            personalUpiId = settings.personalUpiId,
            personalUpiName = settings.personalUpiName,
            onDismiss = { showLocalReceiveQrDialog = false },
            onConfigurePersonalUpi = onSetPersonalUpi,
        )
    }

    if (showHeadsetAutoAnswerDialog) {
        AlertDialog(
            onDismissRequest = { showHeadsetAutoAnswerDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Headset auto-answer") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HeadsetAutoAnswerMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSetHeadsetAutoAnswerMode(mode) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.headsetAutoAnswerMode == mode,
                                onClick = { onSetHeadsetAutoAnswerMode(mode) },
                            )
                            Column {
                                Text(mode.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Answer delay", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 5, 10).forEach { secs ->
                            FilterChip(
                                selected = settings.headsetAutoAnswerDelaySeconds == secs,
                                onClick = { onSetHeadsetAutoAnswerDelaySeconds(secs) },
                                label = { Text("${secs}s") },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHeadsetAutoAnswerDialog = false }) { Text("Done") }
            },
        )
    }

    if (showContactCleanupDialog) {
        ContactCleanupDialog(
            report = resolvedHygieneReport,
            onDismiss = { showContactCleanupDialog = false },
            onMergeDuplicates = {
                onMergeDuplicateContacts?.invoke()
                scope.launch { snackbarHostState.showSnackbar("Merged duplicate contacts") }
            },
            onNormalizeToE164 = {
                onNormalizeContactsE164?.invoke()
                scope.launch { snackbarHostState.showSnackbar("Formatted numbers to E.164") }
            },
        )
    }

    if (showSimRoutingDialog) {
        SimRoutingRulesDialog(
            rules = settings.simRoutingRules,
            availableSims = availableSims,
            availableTags = availableTags,
            onDismiss = { showSimRoutingDialog = false },
            onSaveRules = onSetSimRoutingRules,
        )
    }

    if (showFocusAutoReplyMessageDialog) {
        var msgInput by remember(settings.focusShieldAutoReplyMessage) {
            mutableStateOf(settings.focusShieldAutoReplyMessage)
        }
        AlertDialog(
            onDismissRequest = { showFocusAutoReplyMessageDialog = false },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text("Focus Shield reply message") },
            text = {
                OutlinedTextField(
                    value = msgInput,
                    onValueChange = { msgInput = it },
                    label = { Text("Quick SMS reply text") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetFocusShieldAutoReplyMessage(msgInput)
                        showFocusAutoReplyMessageDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showFocusAutoReplyMessageDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showCalendarContextDialog && hasCalendarPermission) {
        val activeBusyEvent = CalendarRepository.findActiveBusyEvent(todayCalendarEvents)
        AlertDialog(
            onDismissRequest = { showCalendarContextDialog = false },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.testTag("settings_calendar_context_dialog"),
            title = { Text("Calendar meeting context") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Permission: Granted (read-only Calendar access)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = if (todayCalendarEvents.isEmpty()) {
                            "Today's events: No events found in the next 24 hours"
                        } else {
                            "Today's events: ${todayCalendarEvents.size} synced"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Caller meeting context: Active — matching caller names, numbers, or emails appear during calls and in contact details.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (activeBusyEvent != null) {
                            "Busy SMS: Active — \"${CalendarRepository.buildBusySmartDeclineMessage(activeBusyEvent)}\""
                        } else {
                            "Busy SMS: Ready — suggests your meeting end time while a busy calendar event is active."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (upcomingMeetingDialIn != null) {
                            "Next dial-in bridge: ${upcomingMeetingDialIn.title} (${upcomingMeetingDialIn.bridge.dialableString})"
                        } else {
                            "Next dial-in bridge: No conference bridge detected in the next 60 minutes."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                showCalendarContextDialog = false
                                if (!launchCalendarApp(context)) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("No calendar app found on this device")
                                    }
                                }
                            },
                            modifier = Modifier.testTag("settings_calendar_open_app_button"),
                        ) {
                            Text("Open Calendar")
                        }
                        OutlinedButton(
                            onClick = {
                                showCalendarContextDialog = false
                                if (!launchAppPermissionsSettings(context)) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Unable to open app permissions")
                                    }
                                }
                            },
                            modifier = Modifier.testTag("settings_calendar_permissions_button"),
                        ) {
                            Text("App permissions")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCalendarContextDialog = false }) { Text("Done") }
            },
        )
    }

    if (showVipUrgentRingDialog) {
        AlertDialog(
            onDismissRequest = { showVipUrgentRingDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("VIP urgent ring escalation") },
            text = {
                Column(modifier = Modifier.testTag("vip_urgent_ring_dialog")) {
                    VipUrgentRingMode.entries.forEach { mode ->
                        val optionTag = when (mode) {
                            VipUrgentRingMode.SECOND_CALL_WITHIN_2M -> "vip_ring_option_second_call"
                            VipUrgentRingMode.EVERY_VIP_CALL -> "vip_ring_option_every_call"
                            VipUrgentRingMode.OFF -> "vip_ring_option_off"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(optionTag)
                                .clickable {
                                    onSetVipUrgentRingMode(mode)
                                    showVipUrgentRingDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.vipUrgentRingMode == mode,
                                onClick = {
                                    onSetVipUrgentRingMode(mode)
                                    showVipUrgentRingDialog = false
                                },
                            )
                            Column {
                                Text(mode.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVipUrgentRingDialog = false }) { Text("Close") }
            },
        )
    }

    if (showVipContactsManagerDialog) {
        var vipSearch by remember { mutableStateOf("") }
        val filtered = remember(contacts, vipSearch) {
            val q = vipSearch.trim()
            contacts.filter { c ->
                c.primaryNumber.isNotBlank() &&
                    (q.isEmpty() || c.displayName.contains(q, ignoreCase = true) || c.primaryNumber.contains(q))
            }.take(40)
        }
        AlertDialog(
            onDismissRequest = { showVipContactsManagerDialog = false },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text("Manage VIP contacts") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vip_contacts_manager_dialog"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = vipSearch,
                        onValueChange = { vipSearch = it },
                        label = { Text("Search contacts") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (filtered.isEmpty()) {
                            Text(
                                text = "No contacts with phone numbers available.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            filtered.forEach { contact ->
                                val isVip = contact.phones.any { p ->
                                    val key = com.myphone.dialer.domain.blocking.PhoneNumberNormalizer.normalizeLookupKey(
                                        p.number,
                                        defaultCountryIso,
                                    )
                                    contactTagsByPhoneKey[key]?.any {
                                        it.equals(ContactTagsRepository.VIP_TAG, ignoreCase = true)
                                    } == true
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("vip_contact_row_${contact.id}")
                                        .clickable(enabled = onToggleVipContact != null) {
                                            onToggleVipContact?.invoke(contact)
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(contact.displayName, style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            contact.primaryNumber,
                                            style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = isVip,
                                        onCheckedChange = { onToggleVipContact?.invoke(contact) },
                                        modifier = Modifier.testTag("vip_contact_switch_${contact.id}"),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVipContactsManagerDialog = false }) { Text("Done") }
            },
        )
    }

    if (showCallDurationNudgeDialog) {
        AlertDialog(
            onDismissRequest = { showCallDurationNudgeDialog = false },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            title = { Text("Call duration haptic nudges") },
            text = {
                Column(
                    modifier = Modifier.testTag("settings_call_duration_nudge_dialog"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CallDurationNudgeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetCallDurationNudgeMode(mode)
                                    showCallDurationNudgeDialog = false
                                }
                                .padding(vertical = 4.dp)
                                .testTag("duration_nudge_option_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.callDurationNudgeMode == mode,
                                onClick = {
                                    onSetCallDurationNudgeMode(mode)
                                    showCallDurationNudgeDialog = false
                                },
                            )
                            Column {
                                Text(mode.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCallDurationNudgeDialog = false }) {
                    Text("Close")
                }
            },
        )
    }

    if (showMyCardDialog) {
        MyCardEditDialog(
            settings = settings,
            onDismiss = { showMyCardDialog = false },
            onSave = onSaveMyCard,
        )
    }

    if (showWorkSimQuietDialog) {
        var manualQuiet by remember(settings) { mutableStateOf(settings.workSimQuietManualEnabled) }
        var scheduleEnabled by remember(settings) { mutableStateOf(settings.workSimQuietScheduleEnabled) }
        var weekendsEnabled by remember(settings) { mutableStateOf(settings.workSimQuietWeekends) }
        var selectedSimId by remember(settings) { mutableStateOf(settings.workSimAccountId) }
        var selectedSimLabel by remember(settings) { mutableStateOf(settings.workSimLabel) }

        AlertDialog(
            onDismissRequest = { showWorkSimQuietDialog = false },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            title = { Text("Work SIM quiet hours") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("work_sim_quiet_dialog"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Silences Work SIM ringtones (missed calls still log cleanly). Emergency, VIP, and Delivery Pass callers always ring through.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Choose Work SIM", style = MaterialTheme.typography.labelLarge)
                    val simChoices = if (availableSims.isNotEmpty()) {
                        availableSims.map { it.accountId to it.label }
                    } else {
                        listOf("sim_1" to "SIM 1", "sim_2" to "SIM 2")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        simChoices.forEach { (id, label) ->
                            FilterChip(
                                selected = selectedSimId == id || (selectedSimLabel.equals(label, ignoreCase = true) && selectedSimLabel.isNotBlank()),
                                onClick = {
                                    selectedSimId = id
                                    selectedSimLabel = label
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("work_sim_choice_$id"),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Silence Work SIM now", modifier = Modifier.weight(1f))
                        Switch(
                            checked = manualQuiet,
                            onCheckedChange = { manualQuiet = it },
                            modifier = Modifier.testTag("work_sim_manual_switch"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("After-hours schedule")
                            Text(
                                "7 PM – 9 AM",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = scheduleEnabled,
                            onCheckedChange = { scheduleEnabled = it },
                            modifier = Modifier.testTag("work_sim_schedule_switch"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Silence all day on weekends", modifier = Modifier.weight(1f))
                        Switch(
                            checked = weekendsEnabled,
                            onCheckedChange = { weekendsEnabled = it },
                            modifier = Modifier.testTag("work_sim_weekends_switch"),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSetWorkSim(selectedSimId, selectedSimLabel)
                        onSetWorkSimQuietManual(manualQuiet)
                        onSetWorkSimQuietSchedule(
                            scheduleEnabled,
                            settings.workSimQuietStartMinute,
                            settings.workSimQuietEndMinute,
                            weekendsEnabled,
                        )
                        showWorkSimQuietDialog = false
                    },
                    modifier = Modifier.testTag("work_sim_quiet_save_button"),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showWorkSimQuietDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showReminderDestinationDialog) {
        AlertDialog(
            onDismissRequest = { showReminderDestinationDialog = false },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            title = { Text("Default reminder destination") },
            text = {
                Column(
                    modifier = Modifier.testTag("settings_reminder_destination_dialog"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ReminderDestination.entries.forEach { dest ->
                        val optionTag = when (dest) {
                            ReminderDestination.IN_APP -> "settings_reminder_dest_in_app"
                            ReminderDestination.DEFAULT_CALENDAR -> "settings_reminder_dest_default_calendar"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetDefaultReminderDestination(dest)
                                    showReminderDestinationDialog = false
                                }
                                .padding(vertical = 4.dp)
                                .testTag(optionTag),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.defaultReminderDestination == dest,
                                onClick = {
                                    onSetDefaultReminderDestination(dest)
                                    showReminderDestinationDialog = false
                                },
                            )
                            Column {
                                Text(dest.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    dest.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReminderDestinationDialog = false }) { Text("Close") }
            },
        )
    }

    if (showQuickAliasCadenceDialog) {
        AlertDialog(
            onDismissRequest = { showQuickAliasCadenceDialog = false },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            title = { Text("Quick Alias promotion reminder") },
            text = {
                Column(
                    modifier = Modifier.testTag("settings_quick_alias_cadence_dialog"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QuickAliasReminderCadence.entries.forEach { cadence ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetDefaultQuickAliasCadence(cadence)
                                    showQuickAliasCadenceDialog = false
                                }
                                .padding(vertical = 4.dp)
                                .testTag("settings_quick_alias_cadence_${cadence.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.defaultQuickAliasCadence == cadence,
                                onClick = {
                                    onSetDefaultQuickAliasCadence(cadence)
                                    showQuickAliasCadenceDialog = false
                                },
                            )
                            Column {
                                Text(cadence.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    cadence.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQuickAliasCadenceDialog = false }) { Text("Close") }
            },
        )
    }

    if (showAccidentalDialGuardDialog) {
        AlertDialog(
            onDismissRequest = { showAccidentalDialGuardDialog = false },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            title = { Text("Accidental dial guard") },
            text = {
                Column(
                    modifier = Modifier.testTag("settings_accidental_dial_guard_dialog"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccidentalDialGuardMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetAccidentalDialGuardMode(mode)
                                    showAccidentalDialGuardDialog = false
                                }
                                .padding(vertical = 4.dp)
                                .testTag("settings_accidental_dial_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.accidentalDialGuardMode == mode,
                                onClick = {
                                    onSetAccidentalDialGuardMode(mode)
                                    showAccidentalDialGuardDialog = false
                                },
                            )
                            Column {
                                Text(mode.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAccidentalDialGuardDialog = false }) { Text("Close") }
            },
        )
    }

    if (showPolitePingDialog) {
        var draftPing by remember(settings.politePingMessage) { mutableStateOf(settings.politePingMessage) }
        AlertDialog(
            onDismissRequest = { showPolitePingDialog = false },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            title = { Text("Polite ping message") },
            text = {
                OutlinedTextField(
                    value = draftPing,
                    onValueChange = { draftPing = it.take(160) },
                    label = { Text("Message sent via WhatsApp / SMS") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_polite_ping_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetPolitePingMessage(draftPing)
                        showPolitePingDialog = false
                    },
                    modifier = Modifier.testTag("settings_polite_ping_save_button"),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showPolitePingDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showContactsSyncDialog) {
        ContactsSyncDialog(
            syncStatus = contactsSyncStatus,
            selectedAccountName = settings.contactsSyncAccountName,
            selectedAccountType = settings.contactsSyncAccountType,
            onToggleSync = onSetContactsSyncEnabled,
            onSelectAccount = onSetContactsSyncAccount,
            onSyncNow = onSyncContactsNow,
            onMigrateLocalContacts = onMigrateLocalContacts,
            onDismiss = { showContactsSyncDialog = false },
            onRequestContactsPermission = onRequestContactsPermission,
        )
    }

    if (showVoiceDictationLanguageDialog) {
        VoiceDictationLanguageDialog(
            currentLanguageTag = settings.voiceDictationLanguageTag,
            onSelectLanguageTag = onSetVoiceDictationLanguageTag,
            onDismiss = { showVoiceDictationLanguageDialog = false },
        )
    }

    if (showReportIssueDialog) {
        ReportGitHubIssueDialog(
            isDefaultDialer = isDefaultDialer,
            isCallScreeningHeld = isCallScreeningHeld,
            onDismiss = { showReportIssueDialog = false },
            voiceDictationLanguageTag = settings.voiceDictationLanguageTag,
        )
    }

    if (showFlashOnRingDialog) {
        AlertDialog(
            onDismissRequest = { showFlashOnRingDialog = false },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            title = { Text("Flash on incoming call") },
            text = {
                Column(
                    modifier = Modifier.testTag("settings_flash_on_ring_dialog"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FlashOnRingMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetFlashOnRingMode(mode)
                                    showFlashOnRingDialog = false
                                }
                                .padding(vertical = 4.dp)
                                .testTag("flash_mode_option_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.flashOnRingMode == mode,
                                onClick = {
                                    onSetFlashOnRingMode(mode)
                                    showFlashOnRingDialog = false
                                },
                            )
                            Column {
                                Text(mode.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFlashOnRingDialog = false }) { Text("Close") }
            },
        )
    }

    if (showTagVibrationDialog) {
        val tagsToConfigure = remember(availableTags) {
            (listOf("VIP", "Family", "Work") + availableTags).distinct()
        }
        AlertDialog(
            onDismissRequest = { showTagVibrationDialog = false },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text("Tag vibration patterns") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("settings_tag_vibration_dialog"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    tagsToConfigure.forEach { tag ->
                        val tagKey = ContactCallPrefsRepository.tagTargetKey(tag)
                        val currentPattern = contactCallPrefs.firstOrNull { it.targetKey == tagKey }?.vibrationPattern
                            ?: VibrationPatternType.DEFAULT
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("#$tag", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                VibrationPatternType.entries.forEach { pattern ->
                                    FilterChip(
                                        selected = currentPattern == pattern,
                                        onClick = { onSetTagVibrationPattern(tag, pattern) },
                                        label = { Text(pattern.displayName) },
                                        modifier = Modifier.testTag("tag_vib_${tag.lowercase()}_${pattern.name.lowercase()}"),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTagVibrationDialog = false }) { Text("Done") }
            },
        )
    }
}

/** Words each Settings section is found by: its row titles and subtitles plus extra synonyms. */
internal object SettingsSearchKeywords {
    const val SCREENING =
        "block wildcard rules spam caller id stir shaken 140 1600 telemarketer hide blocked repeat caller schedule focus shield default phone role numbers manage exact patterns display network verification contact lookup info filter suspected calls auto reject failing protection mode strict breakthrough allow 2nd within min unknown 60m saved reply message app required ui enable service grant background"
    const val DISPLAY =
        "theme dark light system dynamic color material you wallpaper sort contacts first last name sync google contacts phone account migrate local choose match palette tools"
    const val SOUNDS =
        "dialpad tones haptic vibrate connect speakerphone desk flip silence caller id announcer tts headset auto answer raise ear flash blink vibration pattern ringtone my card work sim quiet routing speed dial quick responses voicemail calling accounts sound dnd calendar meeting auto-silence duration nudge jarvis whisper conference auto mute 1800 reminder destination default international quiet hours guard timezone quick alias cadence accidental dial undo confirm polite ping free to talk keep screen awake keypad hold snippets quick reference helplines ivr unanswered call send a note voice dictate sms whatsapp language india english en-in hindi marathi gujarati tamil speech pad play dtmf while dialing feedback press actions hangup placed flat place phone face down incoming announcement pinned nudges info bridges speaker tag patterns assign custom pulses vip family tags switch smart dual number cards wi fi forwarding system settings do not disturb preferences context unknown callers during meetings show event chips promotion dictation voice message voice note audio clip recording wrong number did you mean typo abroad roaming travel country code assisted dialing on hold reminder low battery dying"
    const val DEVICE =
        "battery optimization unrestricted background call screening full screen incoming call alerts samsung xiaomi oneplus vivo exact alarm alarms autostart auto-start doze redial reminder reminders safe exit oem protection"
    const val INSIGHTS_VAULT =
        "call insights dual sim stats export csv sheets vault backup encrypt encrypted myphone json restore google drive redact snippets monthly reminder nudge talk time top contacts offline spam analytics log sensitive"
    const val PRIVACY =
        "guest dialer mode biometric lock fingerprint pin payment ledger voice memos call insights vault backup require before opening vendor hub"
    const val DIGEST_SAFE_EXIT =
        "end of day follow-up digest missed calls pending callbacks talking points preview safe exit fake incoming call ring tile today"
    const val PAYMENTS_HYGIENE =
        "personal upi id receive qr code contact hygiene cleanup duplicates unformatted e164 show generate offline optional amount note"
    const val VIP =
        "vip urgent ring escalation manage vip contacts silent vibrate bypass priority"
    const val ABOUT =
        "version build android compatibility wildcard phone clone github issue bug report feedback screenshot"
}

internal fun matchesSettingsSection(
    title: String,
    keywords: String,
    query: String,
): Boolean {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return true
    val haystack = "$title $keywords".lowercase()
    // Split on anything that isn't a letter or digit, so "dual-sim" and "dual sim" both work.
    return trimmed
        .lowercase()
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.isNotEmpty() }
        .all { token -> haystack.contains(token) }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    icon: ImageVector? = null,
    content: @Composable () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
            SectionOverlineHeader(
                title = title,
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
        }
        TonalSurfaceCard(
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tactilePress(interactionSource, pressedScale = 0.985f)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    switchModifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = switchModifier,
        )
    }
}

private fun launchCalendarApp(context: Context): Boolean {
    val primaryIntent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_APP_CALENDAR)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatchingLogged { context.startActivity(primaryIntent) }.isSuccess) {
        return true
    }
    val fallbackUri = CalendarContract.CONTENT_URI.buildUpon()
        .appendPath("time")
        .appendPath(System.currentTimeMillis().toString())
        .build()
    val fallbackIntent = Intent(Intent.ACTION_VIEW, fallbackUri)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatchingLogged { context.startActivity(fallbackIntent) }.isSuccess
}

private fun launchAppPermissionsSettings(context: Context): Boolean {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatchingLogged { context.startActivity(intent) }.isSuccess
}

private data class DeviceSensors(val hasAccelerometer: Boolean, val hasProximity: Boolean) {
    companion object {
        fun of(context: Context): DeviceSensors {
            val manager = context.getSystemService(SensorManager::class.java)
            return DeviceSensors(
                hasAccelerometer = runCatchingLogged { manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null }
                    .getOrDefault(false),
                hasProximity = runCatchingLogged { manager?.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null }
                    .getOrDefault(false),
            )
        }
    }
}
