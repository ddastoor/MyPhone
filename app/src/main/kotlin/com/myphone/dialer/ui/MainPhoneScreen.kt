package com.myphone.dialer.ui

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.PhoneCallback
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContactPhone
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.KeyboardVoice
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.PaymentLedgerRepository
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.VaultBackupRepository
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.data.VoiceNotesRepository
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.contacts.ContactRelationshipTimelineBuilder
import com.myphone.dialer.domain.export.CallDossierFormatter
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.domain.export.VaultInventorySnapshot
import com.myphone.dialer.domain.notes.SmartNoteActionExtractor
import com.myphone.dialer.domain.search.AppQuickActionId
import com.myphone.dialer.domain.search.UniversalSearchResults
import com.myphone.dialer.domain.sim.SimCheck
import com.myphone.dialer.domain.telecom.BusinessCardOcrParser
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.domain.telecom.GeminiPromptHelper
import com.myphone.dialer.domain.telecom.GoogleLensHelper
import com.myphone.dialer.domain.telecom.ParsedBusinessCard
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import com.myphone.dialer.domain.telecom.PreCallContextChannel
import com.myphone.dialer.domain.telecom.PreCallContextHelper
import com.myphone.dialer.domain.telecom.WhatsAppIntegrationHelper
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.system.AppShortcutsPublisher
import com.myphone.dialer.system.BiometricHub
import com.myphone.dialer.system.BiometricPrivacyHelper
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.telecom.CallbackReminderScheduler
import com.myphone.dialer.telecom.DailyDigestScheduler
import com.myphone.dialer.telecom.DialerCallController
import com.myphone.dialer.telecom.SafeExitCallScheduler
import com.myphone.dialer.telecom.SimToolbox
import com.myphone.dialer.ui.blocking.BlockedNumbersScreen
import com.myphone.dialer.ui.components.ActionPopupCardDialog
import com.myphone.dialer.ui.components.ActionPopupItem
import com.myphone.dialer.ui.components.AutoRedialDialog
import com.myphone.dialer.ui.components.BestTimeFollowUpRow
import com.myphone.dialer.ui.components.CallCalendarActionDialog
import com.myphone.dialer.ui.components.CallCalendarActionRequest
import com.myphone.dialer.ui.components.CallQueueBanner
import com.myphone.dialer.ui.components.CallQueueBuilderDialog
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.ContactCallPrefsDialog
import com.myphone.dialer.ui.components.DailyDigestPreviewDialog
import com.myphone.dialer.ui.components.EmptyStatePlaceholder
import com.myphone.dialer.ui.components.GoogleLensScanDialog
import com.myphone.dialer.ui.components.GuestDialerOverlayScreen
import com.myphone.dialer.ui.components.HelplineIvrDialog
import com.myphone.dialer.ui.components.MyCardEditDialog
import com.myphone.dialer.ui.components.PaymentLedgerDialog
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.QuickSnippetsDialog
import com.myphone.dialer.ui.components.ReceiveUpiQrDialog
import com.myphone.dialer.ui.components.SafeExitCallDialog
import com.myphone.dialer.ui.components.SectionOverlineHeader
import com.myphone.dialer.ui.components.SecureWindowEffect
import com.myphone.dialer.ui.components.SendMyInfoDialog
import com.myphone.dialer.ui.components.SharedContactImportDialog
import com.myphone.dialer.ui.components.SimCheckResult
import com.myphone.dialer.ui.components.SimToolboxDialog
import com.myphone.dialer.ui.components.SmartNoteActionChipsRow
import com.myphone.dialer.ui.components.StatusPillBadge
import com.myphone.dialer.ui.components.TalkingPointsDialog
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.components.UpiAppPickerDialog
import com.myphone.dialer.ui.components.VoiceMemosDialog
import com.myphone.dialer.ui.components.findHostActivity
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallActivity
import com.myphone.dialer.ui.insights.CallInsightsScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.ContactsScreen
import com.myphone.dialer.ui.tabs.CreateEditContactDialog
import com.myphone.dialer.ui.tabs.FavoritesScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.tabs.VoicemailScreen
import com.myphone.dialer.ui.theme.CallAnswerGreen
import com.myphone.dialer.ui.theme.NumberLabelStyle
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.TabularNumeralStyle
import com.myphone.dialer.ui.theme.isAppDarkSurface
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import com.myphone.dialer.ui.theme.withPhoneNumerals
import com.myphone.dialer.ui.theme.withTabularNumerals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

private data class PendingUndoDialState(
    val token: Long,
    val phoneNumber: String,
    val callerLabel: String,
)

private data class PendingIntlQuietGuardState(
    val number: String,
    val displayName: String,
    val status: com.myphone.dialer.domain.telecom.TimeZoneGuardStatus,
    val dialPrivately: Boolean = false,
    val preCallContext: Pair<PreCallContextChannel, String>? = null,
    val onCallDispatched: (() -> Unit)? = null,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun MainPhoneScreen(
    viewModel: MainViewModel,
    onRequestDefaultDialer: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val mainLifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settingsFlow.collectAsStateWithLifecycle()
    val contacts by viewModel.contactsFlow.collectAsStateWithLifecycle()
    val contactsSyncStatus by viewModel.contactsSyncStatusFlow.collectAsStateWithLifecycle()
    val callLogs by viewModel.callLogsFlow.collectAsStateWithLifecycle()
    val tidiedRecentsCount by viewModel.tidiedRecentsCount.collectAsStateWithLifecycle()
    val showTidiedRecents by viewModel.showTidiedRecents.collectAsStateWithLifecycle()
    val callNotes by viewModel.callNotesFlow.collectAsStateWithLifecycle()
    val groupedCalls by viewModel.groupedCallLogs.collectAsStateWithLifecycle()
    val voicemails by viewModel.voicemailsFlow.collectAsStateWithLifecycle()
    val blockRules by viewModel.blockRulesFlow.collectAsStateWithLifecycle()
    val blockedLogs by viewModel.blockedLogsFlow.collectAsStateWithLifecycle()
    val inCallState by viewModel.inCallState.collectAsStateWithLifecycle()
    val hasCalendarPermission by viewModel.hasCalendarPermission.collectAsStateWithLifecycle()
    val upcomingMeetingDialIn by viewModel.upcomingMeetingDialIn.collectAsStateWithLifecycle()
    val todayCalendarEvents by viewModel.todayCalendarEvents.collectAsStateWithLifecycle()
    val recentCompletedCallFollowUp by viewModel.recentCompletedCallFollowUp.collectAsStateWithLifecycle()
    val pendingSharedContact by viewModel.pendingSharedContact.collectAsStateWithLifecycle()
    val pendingShareText by viewModel.pendingShareText.collectAsStateWithLifecycle()
    val pendingContactPhoto by viewModel.pendingContactPhoto.collectAsStateWithLifecycle()

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshCalendarContext()
    }
    val contactsSyncPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        viewModel.syncContactsNow()
        val activity = context.findHostActivity()
        // Denied without a dialog (permanently denied): the button would otherwise do nothing.
        val permanentlyDenied = grants.any { (permission, granted) ->
            !granted && activity != null && !activity.shouldShowRequestPermissionRationale(permission)
        }
        if (permanentlyDenied) {
            com.myphone.dialer.system.SettingsFallback.openAppPermissionSettings(
                context,
                "Allow Contacts under Permissions",
            )
        }
    }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val subDestination by viewModel.subDestination.collectAsStateWithLifecycle()
    // SIM list for Settings: several Telecom calls, so read once per screen visit, not per redraw.
    val settingsSimOptions = remember(subDestination) { viewModel.getAvailableSimOptions() }
    val recentsFilter by viewModel.recentsFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val dialpadOpen by viewModel.dialpadOpen.collectAsStateWithLifecycle()
    val dialpadInput by viewModel.dialpadInput.collectAsStateWithLifecycle()
    val t9Matches by viewModel.t9DialpadMatches.collectAsStateWithLifecycle()
    val searchMatches by viewModel.textSearchContacts.collectAsStateWithLifecycle()
    val searchCallNotes by viewModel.textSearchCallNotes.collectAsStateWithLifecycle()
    val universalSearch by viewModel.universalSearchResults.collectAsStateWithLifecycle()
    val starredCalls by viewModel.starredCallsFlow.collectAsStateWithLifecycle()
    val paymentLedger by viewModel.paymentLedgerFlow.collectAsStateWithLifecycle()
    val dismissedUnsavedNudges by viewModel.dismissedUnsavedNudgesFlow.collectAsStateWithLifecycle()
    val autoRedialState by viewModel.autoRedialStateFlow.collectAsStateWithLifecycle()
    val quickSnippets by viewModel.quickSnippetsFlow.collectAsStateWithLifecycle()
    val talkingPoints by viewModel.talkingPointsFlow.collectAsStateWithLifecycle()
    val contactCallPrefs by viewModel.contactCallPrefsFlow.collectAsStateWithLifecycle()
    val callQueueState by viewModel.callQueueStateFlow.collectAsStateWithLifecycle()
    val calendarSuggestions by viewModel.calendarCallbackSuggestionsFlow.collectAsStateWithLifecycle()
    val frequentContacts by viewModel.frequentContacts.collectAsStateWithLifecycle()
    val ivrShortcuts by viewModel.ivrShortcutsFlow.collectAsStateWithLifecycle()
    val speedDials by viewModel.speedDialsFlow.collectAsStateWithLifecycle()
    val preferredSims by viewModel.preferredSimsFlow.collectAsStateWithLifecycle()
    val spamReputations by viewModel.spamReputationsFlow.collectAsStateWithLifecycle()
    val activeReminders by viewModel.activeReminders.collectAsStateWithLifecycle()
    val allCallbackReminders by viewModel.callbackRemindersFlow.collectAsStateWithLifecycle()
    val openDriveBackupHubRequested by viewModel.openDriveBackupHubRequestedFlow.collectAsStateWithLifecycle()
    val contactUpis by viewModel.contactUpisFlow.collectAsStateWithLifecycle()
    val contactTags by viewModel.contactTagsFlow.collectAsStateWithLifecycle()
    val dismissedOccasionKeys by viewModel.dismissedOccasionKeysFlow.collectAsStateWithLifecycle()
    val voiceNotes by viewModel.voiceNotesFlow.collectAsStateWithLifecycle()
    val selectedTagFilter by viewModel.selectedTagFilter.collectAsStateWithLifecycle()
    val availableTags by viewModel.availableTagsFlow.collectAsStateWithLifecycle()
    val isRecordingVoiceNote by viewModel.isRecordingVoiceNote.collectAsStateWithLifecycle()
    val recordingVoiceTargetNumber by viewModel.recordingVoiceTargetNumber.collectAsStateWithLifecycle()
    val recordingVoiceTargetCallLogId by viewModel.recordingVoiceTargetCallLogId.collectAsStateWithLifecycle()
    val recordingVoiceTargetCallTimestamp by viewModel.recordingVoiceTargetCallTimestampMillis.collectAsStateWithLifecycle()
    val recordingVoiceSeconds by viewModel.recordingVoiceSeconds.collectAsStateWithLifecycle()
    val playingVoiceNoteId by viewModel.playingVoiceNoteId.collectAsStateWithLifecycle()
    val isDefaultDialer by viewModel.isDefaultDialer.collectAsStateWithLifecycle()
    val isCallScreeningHeld by viewModel.isCallScreeningHeld.collectAsStateWithLifecycle()
    val prefillRulePattern by viewModel.prefillRulePattern.collectAsStateWithLifecycle()
    val openVoiceMemosRequested by viewModel.openVoiceMemosRequestedFlow.collectAsStateWithLifecycle()
    val quickAliases by viewModel.quickAliasesFlow.collectAsStateWithLifecycle()
    val dueQuickAliases by viewModel.dueQuickAliasesFlow.collectAsStateWithLifecycle()
    val tempAllowlistEntries by viewModel.tempAllowlistFlow.collectAsStateWithLifecycle()
    val missedTriageItems by viewModel.missedCallTriageItemsFlow.collectAsStateWithLifecycle()
    val pendingCallLaterPrompt by viewModel.pendingCallLaterPromptFlow.collectAsStateWithLifecycle()
    val openQuickAliasReviewRequested by viewModel.openQuickAliasReviewRequestedFlow.collectAsStateWithLifecycle()
    val defaultCountryIso = remember(settings.defaultCountryIsoOverride) {
        viewModel.resolveDefaultCountryIso()
    }
    // "Usually around now" on Favorites: worked out in the background while that tab is open.
    val favoritesSuggestions by produceState(
        initialValue = emptyList<com.myphone.dialer.domain.calllog.CallSuggestion>(),
        callLogs,
        defaultCountryIso,
        selectedTab,
    ) {
        value = if (selectedTab == PhoneTab.FAVORITES) {
            withContext(Dispatchers.Default) {
                com.myphone.dialer.domain.calllog.CallSuggestionEngine.suggest(
                    entries = callLogs,
                    defaultCountryIso = defaultCountryIso,
                )
            }
        } else {
            emptyList()
        }
    }

    // Recents multi-select: text everyone selected (each gets their own SMS).
    var pendingBatchText by remember { mutableStateOf<Pair<List<String>, String>?>(null) }
    fun sendBatchText(numbers: List<String>, message: String) {
        val sent = numbers.count { number ->
            com.myphone.dialer.domain.telecom.PreCallContextHelper.sendDirectSms(
                context = context,
                rawNumber = number,
                message = message,
                defaultCountryIso = defaultCountryIso,
            )
        }
        val text = when {
            sent == numbers.size && sent == 1 -> "Sending SMS…"
            sent == numbers.size -> "Sending SMS to $sent people…"
            sent > 0 -> "Sending to $sent of ${numbers.size}; the rest couldn't be sent"
            else -> "Couldn't send. Check that MyPhone may send SMS."
        }
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
    val batchSmsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = pendingBatchText
        pendingBatchText = null
        if (pending != null) {
            if (granted) {
                sendBatchText(pending.first, pending.second)
            } else {
                Toast.makeText(context, "Allow SMS so MyPhone can text several people at once", Toast.LENGTH_LONG).show()
            }
        }
    }

    // The user's voicemail number, or the one the carrier put on the SIM.
    val effectiveVoicemailNumber = remember(settings.voicemailNumber) {
        com.myphone.dialer.telecom.VoicemailNumberResolver.resolve(context, settings.voicemailNumber).orEmpty()
    }
    // The open contact sheet survives rotation / theme changes: its id is saved, the contact is
    // looked up again (the object itself is kept while the screen lives, for contacts not in the list).
    var selectedContactForDetailObject by remember { mutableStateOf<PhoneContact?>(null) }
    var selectedContactForDetailId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedContactForDetail: PhoneContact? = selectedContactForDetailObject
        ?: selectedContactForDetailId?.let { id -> contacts.firstOrNull { it.id == id } }
    fun selectContactForDetail(contact: PhoneContact?) {
        selectedContactForDetailObject = contact
        selectedContactForDetailId = contact?.id
    }
    var showCreateContactDialog by rememberSaveable { mutableStateOf(false) }
    var createContactInitialNumber by rememberSaveable { mutableStateOf("") }
    var editingContactState by remember { mutableStateOf<PhoneContact?>(null) }
    // Which contact is being edited survives rotation / process death; without it the restored
    // dialog would come back as "Create contact" and Save would add a duplicate.
    var editingContactKey by rememberSaveable { mutableStateOf<String?>(null) }
    fun setEditingContact(contact: PhoneContact?) {
        editingContactState = contact
        editingContactKey = contact?.let { (if (it.isLocalOnly) "L:" else "S:") + it.id }
    }
    var deviceInfoDialogMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var showReceiveUpiQrDialog by rememberSaveable { mutableStateOf(false) }
    var showHelplinesDialog by rememberSaveable { mutableStateOf(false) }
    var showVoiceMemosDialog by remember { mutableStateOf(false) }
    var autoRedialTarget by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    var sendMyInfoTarget by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    var showMyCardEditorDialog by rememberSaveable { mutableStateOf(false) }
    var paymentLedgerDialogPrefill by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showPaymentLedgerDialog by remember { mutableStateOf(false) }
    var showQuickSnippetsDialog by rememberSaveable { mutableStateOf(false) }
    var showCallQueueBuilderDialog by rememberSaveable { mutableStateOf(false) }
    var showDailyDigestDialog by rememberSaveable { mutableStateOf(false) }
    var showSafeExitDialog by rememberSaveable { mutableStateOf(false) }
    var showReportIssueDialog by rememberSaveable { mutableStateOf(false) }
    var talkingPointsTarget by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    var contactCallPrefsTarget by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    var pendingIntlQuietGuard by remember { mutableStateOf<PendingIntlQuietGuardState?>(null) }
    var quickAliasTargetNumber by rememberSaveable { mutableStateOf<String?>(null) }
    var showQuickAliasReviewDialog by rememberSaveable { mutableStateOf(false) }
    var quickAliasReviewOnlyDue by rememberSaveable { mutableStateOf(false) }
    var showMissedTriageDialog by rememberSaveable { mutableStateOf(false) }
    var pendingTriageDismissOnReminder by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var smartCopyTarget by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    var undoDialTokenSeq by remember { mutableStateOf(0L) }
    var pendingAccidentalDialUndo by remember { mutableStateOf<PendingUndoDialState?>(null) }
    var pendingAccidentalDialConfirm by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    /** Double-call guard: the call waiting for "Call again?" (number, private, message). */
    var pendingDoubleCall by remember { mutableStateOf<PendingDoubleCallState?>(null) }
    var pendingNoSignalCall by remember { mutableStateOf<PendingDoubleCallState?>(null) }
    var showSimToolbox by rememberSaveable { mutableStateOf(false) }
    var showRunningLateDialog by rememberSaveable { mutableStateOf(false) }
    var dismissedRunningLateEventId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Re-checked each minute so the banner appears 30 minutes before a meeting and goes after it starts.
    val runningLateNow by produceState(System.currentTimeMillis()) {
        while (true) {
            kotlinx.coroutines.delay(60_000L)
            value = System.currentTimeMillis()
        }
    }
    val runningLateMeeting = remember(todayCalendarEvents, runningLateNow) {
        com.myphone.dialer.domain.calendar.RunningLate.findSoonMeeting(todayCalendarEvents, runningLateNow)
    }
    var simToolboxRunning by remember { mutableStateOf(emptySet<Pair<Int, SimCheck>>()) }
    var simToolboxResults by remember { mutableStateOf(emptyMap<Int, SimCheckResult>()) }
    var simToolboxCodesVersion by remember { mutableStateOf(0) }
    var simToolboxPermissionTick by remember { mutableStateOf(0) }
    val simToolboxSims = remember(showSimToolbox, simToolboxPermissionTick, simToolboxCodesVersion) {
        if (showSimToolbox) SimToolbox.listSims(context) else emptyList()
    }
    val simToolboxPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { simToolboxPermissionTick++ }
    var tempAllowlistTarget by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    var unlockedBiometricHubs by remember { mutableStateOf(setOf<BiometricHub>()) }
    var isAuthenticatingBiometric by remember { mutableStateOf(false) }
    var pendingLocalDeviceCredentialAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val grantedDeviceCredentialRequestId by viewModel.grantedDeviceCredentialRequestIdFlow.collectAsStateWithLifecycle()
    val deviceCredentialFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        isAuthenticatingBiometric = false
        val requestId = viewModel.pendingDeviceCredentialRequestId
        viewModel.pendingDeviceCredentialRequestId = null
        val localAction = pendingLocalDeviceCredentialAction
        pendingLocalDeviceCredentialAction = null
        if (result.resultCode == Activity.RESULT_OK) {
            if (localAction != null) {
                localAction.invoke()
            } else if (!requestId.isNullOrBlank()) {
                viewModel.markDeviceCredentialGranted(requestId)
            }
        } else {
            Toast.makeText(context, "Authentication cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(grantedDeviceCredentialRequestId) {
        val requestId = grantedDeviceCredentialRequestId ?: return@LaunchedEffect
        viewModel.consumeGrantedDeviceCredentialRequestId()
        when (requestId) {
            "UNLOCK_GUEST" -> viewModel.setGuestDialerModeEnabled(false)
            BiometricHub.VOICE_MEMOS.name -> {
                unlockedBiometricHubs = unlockedBiometricHubs + BiometricHub.VOICE_MEMOS
                showVoiceMemosDialog = true
            }
            BiometricHub.PAYMENT_LEDGER.name -> {
                unlockedBiometricHubs = unlockedBiometricHubs + BiometricHub.PAYMENT_LEDGER
                showPaymentLedgerDialog = true
            }
            BiometricHub.CALL_INSIGHTS.name -> {
                unlockedBiometricHubs = unlockedBiometricHubs + BiometricHub.CALL_INSIGHTS
                viewModel.openSubDestination(SubDestination.CALL_INSIGHTS)
            }
            BiometricHub.VAULT_BACKUP.name -> {
                unlockedBiometricHubs = unlockedBiometricHubs + BiometricHub.VAULT_BACKUP
                viewModel.requestOpenDriveBackupHub()
                viewModel.openSubDestination(SubDestination.SETTINGS)
            }
        }
    }

    // Registered once per lifecycle owner: re-adding the observer on every settings change would
    // replay ON_RESUME and wrongly consume an in-flight picker / biometric launch.
    val latestSettingsForRelock by rememberUpdatedState(settings)
    val latestSubDestinationForRelock by rememberUpdatedState(subDestination)
    DisposableEffect(mainLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                pendingAccidentalDialUndo = null
            }
            val relockProtectedHubs = {
                val settings = latestSettingsForRelock
                val subDestination = latestSubDestinationForRelock
                unlockedBiometricHubs = emptySet()
                if (settings.biometricLockPaymentLedger) {
                    showPaymentLedgerDialog = false
                }
                if (settings.biometricLockVoiceMemos) {
                    showVoiceMemosDialog = false
                }
                if (settings.biometricLockCallInsights && subDestination == SubDestination.CALL_INSIGHTS) {
                    viewModel.closeAllSubDestinations()
                }
                if (settings.biometricLockVaultBackup && subDestination == SubDestination.SETTINGS) {
                    viewModel.closeAllSubDestinations()
                }
            }
            // A picker/camera/settings screen that MyPhone opened for a result is not "leaving the app":
            // re-locking there would discard the flow it belongs to (e.g. Vault restore).
            if (event == Lifecycle.Event.ON_STOP &&
                !isAuthenticatingBiometric &&
                !ExternalActivityLaunchTracker.isLaunchInFlight()
            ) {
                relockProtectedHubs()
            }
            if (event == Lifecycle.Event.ON_RESUME && ExternalActivityLaunchTracker.consumeOnReturn()) {
                relockProtectedHubs()
            }
        }
        mainLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { mainLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(openQuickAliasReviewRequested) {
        if (openQuickAliasReviewRequested) {
            quickAliasReviewOnlyDue = true
            showQuickAliasReviewDialog = true
            viewModel.consumeOpenQuickAliasReviewRequest()
        }
    }
    var followUpActedNoteKey by remember { mutableStateOf<String?>(null) }
    var pendingCalendarAction by remember { mutableStateOf<CallCalendarActionRequest?>(null) }

    fun authenticateWithFallback(
        title: String,
        subtitle: String,
        requestId: String = "",
        onVerified: () -> Unit,
    ) {
        if (!BiometricPrivacyHelper.isDeviceAuthenticationAvailable(context)) {
            onVerified()
            Toast.makeText(
                context,
                "No device lock screen set — unlocked automatically",
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        isAuthenticatingBiometric = true
        BiometricPrivacyHelper.authenticate(
            context = context,
            title = title,
            subtitle = subtitle,
            onSuccess = {
                isAuthenticatingBiometric = false
                onVerified()
            },
            onLaunchDeviceCredentialFallback = { fallbackIntent ->
                pendingLocalDeviceCredentialAction = onVerified
                viewModel.pendingDeviceCredentialRequestId = requestId.ifBlank { null }
                runCatchingLogged {
                    deviceCredentialFallbackLauncher.launch(fallbackIntent)
                }.onFailure {
                    isAuthenticatingBiometric = false
                    pendingLocalDeviceCredentialAction = null
                    viewModel.pendingDeviceCredentialRequestId = null
                    Toast.makeText(
                        context,
                        "Unable to open device lock screen verification",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onFailure = { msg ->
                isAuthenticatingBiometric = false
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            },
        )
    }

    fun openProtectedHub(
        hub: BiometricHub,
        isLocked: Boolean,
        title: String,
        onAllowed: () -> Unit,
    ) {
        if (!isLocked || hub in unlockedBiometricHubs) {
            onAllowed()
            return
        }
        authenticateWithFallback(
            title = title,
            subtitle = "Verify fingerprint or device PIN to continue",
            requestId = hub.name,
            onVerified = {
                unlockedBiometricHubs = unlockedBiometricHubs + hub
                onAllowed()
            },
        )
    }
    var pendingDictateEntry by remember { mutableStateOf<com.myphone.dialer.domain.calllog.CallLogEntry?>(null) }
    var pendingDictateFollowUp by remember { mutableStateOf<com.myphone.dialer.telecom.CompletedCallFollowUp?>(null) }

    LaunchedEffect(openVoiceMemosRequested, settings.guestDialerModeEnabled) {
        if (openVoiceMemosRequested) {
            viewModel.consumeOpenVoiceMemosRequest()
            if (!settings.guestDialerModeEnabled) {
                openProtectedHub(
                    hub = BiometricHub.VOICE_MEMOS,
                    isLocked = settings.biometricLockVoiceMemos,
                    title = "Unlock Voice Memos",
                ) {
                    showVoiceMemosDialog = true
                }
            }
        }
    }
    var pendingVoiceNoteTarget by remember { mutableStateOf<Triple<String, Long?, Long?>?>(null) }
    var pendingPreCallSms by remember { mutableStateOf<Triple<String, String?, String>?>(null) }
    var dueReminderAlert by remember { mutableStateOf<CallbackReminder?>(null) }
    var showLensHubDialog by rememberSaveable { mutableStateOf(false) }
    var lensForContactForm by rememberSaveable { mutableStateOf(false) }
    var createContactScannedCard by remember { mutableStateOf<ParsedBusinessCard?>(null) }
    var awaitingLensClipboardReturn by remember { mutableStateOf(false) }
    var lensBaselineClipText by remember { mutableStateOf("") }
    var currentClipboardText by remember { mutableStateOf("") }
    var pendingCameraScanUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    val hostView = LocalView.current

    fun readCurrentClipboardText(): String = com.myphone.dialer.system.ClipboardReader.text(context)

    fun deliverScannedCard(card: ParsedBusinessCard) {
        showLensHubDialog = false
        awaitingLensClipboardReturn = false
        if (lensForContactForm && showCreateContactDialog) {
            createContactScannedCard = card
        } else {
            viewModel.presentSharedContactImport(card)
        }
    }

    fun armLensReturnSession() {
        lensBaselineClipText = readCurrentClipboardText()
        awaitingLensClipboardReturn = true
        showLensHubDialog = false
    }

    fun openLensHub(forContactForm: Boolean) {
        lensForContactForm = forContactForm
        currentClipboardText = readCurrentClipboardText()
        showLensHubDialog = true
    }

    fun checkLensClipboardOnReturn() {
        // Only while a Lens scan is pending or its dialog is open: reading the clipboard on every
        // resume makes Android say "MyPhone pasted from your clipboard" again and again.
        if (!awaitingLensClipboardReturn && !showLensHubDialog) return
        val latest = readCurrentClipboardText()
        currentClipboardText = latest
        if (awaitingLensClipboardReturn && latest.isNotBlank() && latest != lensBaselineClipText) {
            val parsed = BusinessCardOcrParser.parseSharedPayload(latest)
            if (parsed != null && parsed.hasUsefulData) {
                deliverScannedCard(parsed)
            }
        }
    }

    var pendingUpiPicker by remember { mutableStateOf<PaymentLaunchHelper.UpiPickerRequest?>(null) }

    LaunchedEffect(settings.guestDialerModeEnabled) {
        if (settings.guestDialerModeEnabled) {
            unlockedBiometricHubs = emptySet()
            selectContactForDetail(null)
            showCreateContactDialog = false
            setEditingContact(null)
            deviceInfoDialogMessage = null
            showReceiveUpiQrDialog = false
            showHelplinesDialog = false
            showVoiceMemosDialog = false
            autoRedialTarget = null
            sendMyInfoTarget = null
            showMyCardEditorDialog = false
            paymentLedgerDialogPrefill = null
            showPaymentLedgerDialog = false
            showQuickSnippetsDialog = false
            showCallQueueBuilderDialog = false
            showDailyDigestDialog = false
            showSafeExitDialog = false
            showReportIssueDialog = false
            talkingPointsTarget = null
            contactCallPrefsTarget = null
            pendingIntlQuietGuard = null
            quickAliasTargetNumber = null
            showQuickAliasReviewDialog = false
            quickAliasReviewOnlyDue = false
            showMissedTriageDialog = false
            pendingTriageDismissOnReminder = null
            smartCopyTarget = null
            pendingAccidentalDialUndo = null
            pendingAccidentalDialConfirm = null
            tempAllowlistTarget = null
            pendingCalendarAction = null
            pendingUpiPicker = null
            dueReminderAlert = null
            showLensHubDialog = false
            viewModel.dismissCallLaterPrompt()
            viewModel.dismissSharedContactImport()
            viewModel.closeDialpad()
            viewModel.setSearchQuery("")
        }
    }

    fun requestPayNumber(rawNumber: String, payeeName: String? = null) {
        pendingUpiPicker = PaymentLaunchHelper.preparePayNumber(
            context = context,
            rawNumber = rawNumber,
            defaultCountryIso = defaultCountryIso,
            payeeName = payeeName?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    fun triggerPayUpi(upiId: String, phone: String, name: String) {
        val cleanName = name.trim().takeIf { it.isNotEmpty() }
        pendingUpiPicker = if (upiId.isNotBlank()) {
            PaymentLaunchHelper.preparePayUpiAddress(
                context = context,
                upiAddress = upiId,
                payeeName = cleanName,
                payeePhone = phone.trim().takeIf { it.isNotEmpty() },
            )
        } else {
            PaymentLaunchHelper.preparePayNumber(
                context = context,
                rawNumber = phone,
                defaultCountryIso = defaultCountryIso,
                payeeName = cleanName,
            )
        }
    }

    DisposableEffect(lifecycleOwner, hostView) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                checkLensClipboardOnReturn()
            }
        }
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) {
                checkLensClipboardOnReturn()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        hostView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            if (hostView.viewTreeObserver.isAlive) {
                hostView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
            }
        }
    }

    val lensPickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { pickedUri ->
        if (pickedUri != null) {
            armLensReturnSession()
            if (!GoogleLensHelper.launchGoogleLensWithImage(context, pickedUri)) {
                awaitingLensClipboardReturn = false
            }
        } else {
            awaitingLensClipboardReturn = false
        }
    }

    val lensTakePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val capturedUri = pendingCameraScanUri
        pendingCameraScanUri = null
        if (success && capturedUri != null) {
            armLensReturnSession()
            if (!GoogleLensHelper.launchGoogleLensWithImage(context, capturedUri)) {
                awaitingLensClipboardReturn = false
            }
        } else {
            awaitingLensClipboardReturn = false
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {}

    LaunchedEffect(Unit) {
        CallbackReminderScheduler.dueReminderEvents.collect { reminder ->
            // Only an occurrence that is still pending (not handled, snoozed or deleted) and not
            // already shown here: the event is replayed whenever this screen is recreated.
            if (CallbackReminderScheduler.wasSeenInApp(reminder)) return@collect
            val stillDue = withContext(com.myphone.dialer.system.BackgroundWork.io) { viewModel.isStillDue(reminder) }
            if (stillDue) dueReminderAlert = reminder
        }
    }
    // Dismissed (any way: a button, Back, tapping outside): don't show this occurrence again when the
    // replayed event arrives after a rotation or relaunch.
    var lastShownReminder by remember { mutableStateOf<CallbackReminder?>(null) }
    LaunchedEffect(dueReminderAlert) {
        val shown = dueReminderAlert
        if (shown == null) lastShownReminder?.let { CallbackReminderScheduler.markSeenInApp(it) }
        lastShownReminder = shown
    }

    fun scheduleReminderWithPermissionCheck(
        num: String,
        name: String,
        note: String,
        atMillis: Long,
        recurrence: com.myphone.dialer.data.CallbackReminderRecurrence =
            com.myphone.dialer.data.CallbackReminderRecurrence.NONE,
    ) {
        viewModel.scheduleCallbackReminder(num, name, note, atMillis, recurrence)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatchingLogged {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val target = pendingVoiceNoteTarget
        pendingVoiceNoteTarget = null
        if (granted && target != null && target.first.isNotBlank()) {
            viewModel.toggleVoiceNoteRecording(
                rawNumber = target.first,
                callLogId = target.second,
                callTimestampMillis = target.third,
            ) { msg ->
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            }
        } else if (!granted) {
            android.widget.Toast.makeText(
                context,
                "Microphone permission is required for voice memos",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun handleVoiceNoteTap(
        rawNumber: String,
        callLogId: Long? = null,
        callTimestampMillis: Long? = null,
    ) {
        if (rawNumber.isBlank()) return
        if (isRecordingVoiceNote ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.toggleVoiceNoteRecording(
                rawNumber = rawNumber,
                callLogId = callLogId,
                callTimestampMillis = callTimestampMillis,
            ) { msg ->
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            }
        } else {
            pendingVoiceNoteTarget = Triple(rawNumber, callLogId, callTimestampMillis)
            runCatchingLogged {
                recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    fun playVoiceNoteWithFeedback(note: VoiceCallNote) {
        viewModel.togglePlayVoiceNote(note) { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun shareVoiceNote(note: VoiceCallNote, labelHint: String? = null) {
        val matchedName = labelHint?.takeIf { it.isNotBlank() } ?: contacts.firstOrNull { c ->
            c.phones.any { p -> PhoneNumberNormalizer.numbersMatch(p.number, note.normalizedNumber, defaultCountryIso) }
        }?.displayName
        DocumentShareHelper.launchShareVoiceNote(
            context = context,
            note = note,
            callerLabel = matchedName,
        )
    }

    fun saveVoiceNoteToDrive(note: VoiceCallNote, labelHint: String? = null) {
        val matchedName = labelHint?.takeIf { it.isNotBlank() } ?: contacts.firstOrNull { c ->
            c.phones.any { p -> PhoneNumberNormalizer.numbersMatch(p.number, note.normalizedNumber, defaultCountryIso) }
        }?.displayName
        DocumentShareHelper.launchSaveVoiceNoteToDrive(
            context = context,
            note = note,
            callerLabel = matchedName,
        )
    }

    val dictateNoteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val entryTarget = pendingDictateEntry
        val followUpTarget = pendingDictateFollowUp
        pendingDictateEntry = null
        pendingDictateFollowUp = null
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = WorkspaceActionsHelper.extractDictatedText(result.data)
            if (!spoken.isNullOrBlank()) {
                when {
                    entryTarget != null -> {
                        val merged = WorkspaceActionsHelper.appendDictatedNote(entryTarget.note, spoken)
                        viewModel.saveCallLogNote(entryTarget, merged)
                        android.widget.Toast.makeText(context, "Saved dictated note", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    followUpTarget != null -> {
                        val matchedEntry = callLogs
                            .filter { e ->
                                PhoneNumberNormalizer.numbersMatch(e.number, followUpTarget.number, defaultCountryIso) &&
                                    abs(e.timestampMillis - followUpTarget.endedAtMillis) <= 10 * 60 * 1000L
                            }
                            .minByOrNull { abs(it.timestampMillis - followUpTarget.endedAtMillis) }
                        if (matchedEntry != null) {
                            val merged = WorkspaceActionsHelper.appendDictatedNote(
                                matchedEntry.note ?: followUpTarget.latestNote,
                                spoken,
                            )
                            viewModel.saveCallLogNote(matchedEntry, merged)
                        } else {
                            val synthetic = com.myphone.dialer.domain.calllog.CallLogEntry(
                                id = -followUpTarget.endedAtMillis,
                                number = followUpTarget.number,
                                cachedName = followUpTarget.displayName,
                                type = followUpTarget.direction,
                                timestampMillis = followUpTarget.endedAtMillis,
                                durationSeconds = followUpTarget.durationSeconds,
                                note = followUpTarget.latestNote,
                            )
                            val merged = WorkspaceActionsHelper.appendDictatedNote(followUpTarget.latestNote, spoken)
                            viewModel.saveCallLogNote(synthetic, merged)
                        }
                        android.widget.Toast.makeText(context, "Saved dictated note", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun startDictateForEntry(entry: com.myphone.dialer.domain.calllog.CallLogEntry) {
        pendingDictateFollowUp = null
        pendingDictateEntry = entry
        runCatchingLogged {
            dictateNoteLauncher.launch(
                WorkspaceActionsHelper.buildDictateNoteIntent(
                    prompt = "Speak your call note",
                    languageTag = settings.voiceDictationLanguageTag,
                ),
            )
        }.onFailure {
            pendingDictateEntry = null
            android.widget.Toast.makeText(
                context,
                "Speech recognition is not available on this device",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun startDictateForFollowUp(followUp: com.myphone.dialer.telecom.CompletedCallFollowUp) {
        pendingDictateEntry = null
        pendingDictateFollowUp = followUp
        runCatchingLogged {
            dictateNoteLauncher.launch(
                WorkspaceActionsHelper.buildDictateNoteIntent(
                    prompt = "Speak your follow-up note",
                    languageTag = settings.voiceDictationLanguageTag,
                ),
            )
        }.onFailure {
            pendingDictateFollowUp = null
            android.widget.Toast.makeText(
                context,
                "Speech recognition is not available on this device",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun openCalendarForEntry(entry: com.myphone.dialer.domain.calllog.CallLogEntry) {
        val matchedContact = contacts.firstOrNull { c ->
            c.phones.any { p -> PhoneNumberNormalizer.numbersMatch(p.number, entry.number, defaultCountryIso) }
        }
        val who = entry.cachedName?.takeIf { it.isNotBlank() }
            ?: matchedContact?.displayName?.takeIf { it.isNotBlank() }
            ?: PhoneDisplayFormatter.formatNumberForDisplay(entry.number)
        pendingCalendarAction = CallCalendarActionRequest(
            callerLabel = who,
            phoneNumber = entry.number,
            email = matchedContact?.email.orEmpty(),
            directionLabel = entry.type.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() },
            callStartMillis = entry.timestampMillis,
            durationSeconds = entry.durationSeconds,
            simLabel = entry.simLabel,
            latestNote = entry.note.orEmpty(),
        )
    }

    fun emailCallRecapForEntry(
        entry: com.myphone.dialer.domain.calllog.CallLogEntry,
        voiceNote: VoiceCallNote?,
    ) {
        val matchedContact = contacts.firstOrNull { c ->
            c.phones.any { p -> PhoneNumberNormalizer.numbersMatch(p.number, entry.number, defaultCountryIso) }
        }
        val who = entry.cachedName?.takeIf { it.isNotBlank() }
            ?: matchedContact?.displayName?.takeIf { it.isNotBlank() }
            ?: PhoneDisplayFormatter.formatNumberForDisplay(entry.number)
        WorkspaceActionsHelper.launchCallRecapEmail(
            context = context,
            email = matchedContact?.email.orEmpty(),
            callerLabel = who,
            phoneNumber = entry.number,
            latestNote = entry.note.orEmpty(),
            voiceNote = voiceNote,
            callTimestampMillis = entry.timestampMillis,
            durationSeconds = entry.durationSeconds,
            simLabel = entry.simLabel,
        )
    }

    fun placeCallDirect(
        number: String,
        dialPrivately: Boolean = false,
    ): Boolean {
        if (dialPrivately && number.isNotBlank()) {
            com.myphone.dialer.domain.telecom.PrivateDialSessionTracker.markNextCallPrivate(
                rawNumber = number,
                defaultCountryIso = defaultCountryIso,
            )
            Toast.makeText(context, "Dialing privately (won't save to history)", Toast.LENGTH_SHORT).show()
        }
        val placed = DialerCallController.placeCall(
            context = context,
            rawNumber = number,
            onShowDeviceInfoDialog = { msg -> deviceInfoDialogMessage = msg },
            isPrivateDial = dialPrivately,
        )
        if (placed) com.myphone.dialer.domain.dialing.DoubleCallGuard.recordPlaced(number, defaultCountryIso)
        return placed
    }

    fun resolveCallerDisplayLabel(number: String): String {
        return contacts.firstOrNull { c ->
            c.phones.any { p -> PhoneNumberNormalizer.numbersMatch(p.number, number, defaultCountryIso) }
        }?.displayName
            ?: viewModel.lookupQuickAlias(number)?.aliasName
            ?: PhoneDisplayFormatter.formatNumberForDisplay(number)
    }

    fun placeCallWithOptions(
        number: String,
        dialPrivately: Boolean = false,
        onDispatched: (() -> Unit)? = null,
        skipDoubleCallGuard: Boolean = false,
    ): Boolean {
        if (!skipDoubleCallGuard && settings.doubleCallGuardEnabled) {
            val warning = com.myphone.dialer.domain.dialing.DoubleCallGuard.check(number, callLogs, defaultCountryIso)
            if (warning != null) {
                pendingDoubleCall = PendingDoubleCallState(
                    number = number,
                    dialPrivately = dialPrivately,
                    message = com.myphone.dialer.domain.dialing.DoubleCallGuard.message(
                        warning,
                        resolveCallerDisplayLabel(number),
                    ),
                    onDispatched = onDispatched,
                )
                return false
            }
        }
        if (settings.internationalQuietHoursGuardEnabled &&
            !PhoneNumberNormalizer.isEmergencyNumber(number)
        ) {
            val tzStatus = com.myphone.dialer.domain.telecom.CountryTimeZoneResolver.evaluateForNumber(
                rawNumber = number,
                defaultCountryIso = defaultCountryIso,
            )
            if (tzStatus != null && tzStatus.isForeignZone && tzStatus.isOffHours) {
                val matchedName = contacts.firstOrNull { c ->
                    c.phones.any { p -> PhoneNumberNormalizer.numbersMatch(p.number, number, defaultCountryIso) }
                }?.displayName
                    ?: viewModel.lookupQuickAlias(number)?.aliasName
                    ?: ""
                pendingIntlQuietGuard = PendingIntlQuietGuardState(
                    number = number,
                    displayName = matchedName,
                    status = tzStatus,
                    dialPrivately = dialPrivately,
                    onCallDispatched = onDispatched,
                )
                return false
            }
        }
        if (settings.noSignalFallbackEnabled &&
            !PhoneNumberNormalizer.isEmergencyNumber(number) &&
            !number.trim().startsWith("*") && !number.trim().startsWith("#") &&
            com.myphone.dialer.telecom.SignalCheck.hasNoMobileService(context)
        ) {
            pendingNoSignalCall = PendingDoubleCallState(
                number = number,
                dialPrivately = dialPrivately,
                message = resolveCallerDisplayLabel(number),
                onDispatched = onDispatched,
            )
            return false
        }
        val placed = placeCallDirect(number, dialPrivately = dialPrivately)
        if (placed) onDispatched?.invoke()
        return placed
    }

    fun placeCall(number: String) {
        placeCallWithOptions(number)
    }

    fun placeCallGuarded(number: String) {
        if (PhoneNumberNormalizer.isEmergencyNumber(number) ||
            settings.accidentalDialGuardMode == com.myphone.dialer.data.AccidentalDialGuardMode.OFF
        ) {
            placeCall(number)
            return
        }
        val label = resolveCallerDisplayLabel(number)
        when (settings.accidentalDialGuardMode) {
            com.myphone.dialer.data.AccidentalDialGuardMode.UNDO_2S -> {
                undoDialTokenSeq += 1L
                pendingAccidentalDialUndo = PendingUndoDialState(
                    token = undoDialTokenSeq,
                    phoneNumber = number,
                    callerLabel = label,
                )
            }
            com.myphone.dialer.data.AccidentalDialGuardMode.CONFIRM_DIALOG -> {
                pendingAccidentalDialConfirm = number to label
            }
            com.myphone.dialer.data.AccidentalDialGuardMode.OFF -> placeCall(number)
        }
    }

    // Calling a contact with several numbers asks which one (unless one is the contact's default).
    // Kept by id so the question survives rotation.
    var chooseNumberForId by rememberSaveable { mutableStateOf<Long?>(null) }
    var chooseNumberForObject by remember { mutableStateOf<PhoneContact?>(null) }
    // Setting or clearing a contact's default number writes to the contact: ask for contacts write
    // access first when it's missing, then run the step with the answer.
    var afterContactsWriteAccess by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val contactsWriteAccessLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val next = afterContactsWriteAccess
        afterContactsWriteAccess = null
        next?.invoke(granted)
    }

    fun withContactsWriteAccess(action: (granted: Boolean) -> Unit) {
        val hasAccess = androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (hasAccess) {
            action(true)
        } else {
            afterContactsWriteAccess = action
            contactsWriteAccessLauncher.launch(Manifest.permission.WRITE_CONTACTS)
        }
    }

    /** Saves [phone] as the contact's default number; [callAfter]: it was picked to place a call (placed either way). */
    fun saveDefaultNumber(contact: PhoneContact, phone: com.myphone.dialer.data.ContactPhone, callAfter: Boolean) {
        withContactsWriteAccess { granted ->
            if (granted) {
                viewModel.setDefaultNumber(contact, phone)
            } else {
                Toast.makeText(context, "Couldn't save the default number: MyPhone needs contacts access", Toast.LENGTH_LONG).show()
            }
            if (callAfter) placeCall(phone.number)
        }
    }

    fun clearDefaultNumber(contact: PhoneContact) {
        withContactsWriteAccess { granted ->
            if (granted) {
                viewModel.clearDefaultNumber(contact)
            } else {
                Toast.makeText(context, "Couldn't clear the default number: MyPhone needs contacts access", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun callContact(contact: PhoneContact) {
        when (val target = com.myphone.dialer.ui.components.contactCallTarget(contact)) {
            is com.myphone.dialer.ui.components.ContactCallTarget.Direct -> placeCallGuarded(target.number)
            is com.myphone.dialer.ui.components.ContactCallTarget.Choose -> {
                chooseNumberForObject = contact
                chooseNumberForId = contact.id
            }
            com.myphone.dialer.ui.components.ContactCallTarget.NoNumber -> Unit
        }
    }

    /** A number picked in "Choose number": the pick itself confirms the call (no accidental-dial guard). */
    fun callChosenNumber(contact: PhoneContact, phone: com.myphone.dialer.data.ContactPhone, rememberChoice: Boolean) {
        chooseNumberForId = null
        if (!rememberChoice || contact.isLocalOnly) {
            placeCall(phone.number)
        } else {
            // Without contacts write access, ask first; the call follows the answer either way.
            saveDefaultNumber(contact, phone, callAfter = true)
        }
    }

    /** Flash call: rings them briefly and hangs up by itself (a "give me a missed call"). */
    fun flashCall(number: String) {
        if (number.isBlank() || PhoneNumberNormalizer.isEmergencyNumber(number)) return
        com.myphone.dialer.telecom.FlashCallController.markNext(number, defaultCountryIso)
        if (placeCallWithOptions(number, skipDoubleCallGuard = true)) {
            Toast.makeText(context, "Flash call: rings briefly, then hangs up", Toast.LENGTH_SHORT).show()
        } else {
            com.myphone.dialer.telecom.FlashCallController.clear()
        }
    }

    fun dialPrivately(number: String) {
        if (number.isBlank()) return
        placeCallWithOptions(number, dialPrivately = true)
    }

    fun sendPolitePing(number: String, customMessage: String = settings.politePingMessage) {
        val ok = com.myphone.dialer.domain.telecom.PolitePingHelper.sendPing(
            context = context,
            rawNumber = number,
            message = customMessage,
            defaultCountryIso = defaultCountryIso,
        )
        if (!ok) {
            Toast.makeText(context, "No messaging app found to send ping", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(pendingAccidentalDialUndo?.token) {
        val pending = pendingAccidentalDialUndo ?: return@LaunchedEffect
        kotlinx.coroutines.delay(2_000L)
        if (pendingAccidentalDialUndo?.token == pending.token) {
            pendingAccidentalDialUndo = null
            placeCall(pending.phoneNumber)
        }
    }

    val sendSmsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        val pending = pendingPreCallSms
        pendingPreCallSms = null
        if (pending != null) {
            PreCallContextHelper.dispatchAndCall(
                context = context,
                rawNumber = pending.first,
                contextText = pending.third,
                channel = PreCallContextChannel.SMS,
                defaultCountryIso = defaultCountryIso,
                onPlaceCall = { placeCallDirect(it) },
                displayName = pending.second,
            )
        }
    }

    val focusSmsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {}

    fun dispatchPreCallContextNow(
        number: String,
        displayName: String?,
        channel: PreCallContextChannel,
        message: String,
    ) {
        if (channel == PreCallContextChannel.SMS && !PreCallContextHelper.hasSendSmsPermission(context)) {
            pendingPreCallSms = Triple(number, displayName, message)
            runCatchingLogged {
                sendSmsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
            }.onFailure {
                pendingPreCallSms = null
                PreCallContextHelper.dispatchAndCall(
                    context = context,
                    rawNumber = number,
                    contextText = message,
                    channel = PreCallContextChannel.SMS,
                    defaultCountryIso = defaultCountryIso,
                    onPlaceCall = { placeCallDirect(it) },
                    displayName = displayName,
                )
            }
        } else {
            PreCallContextHelper.dispatchAndCall(
                context = context,
                rawNumber = number,
                contextText = message,
                channel = channel,
                defaultCountryIso = defaultCountryIso,
                onPlaceCall = { placeCallDirect(it) },
                displayName = displayName,
            )
        }
    }

    fun handleCallWithContext(
        number: String,
        displayName: String?,
        channel: PreCallContextChannel,
        message: String,
    ) {
        if (settings.internationalQuietHoursGuardEnabled &&
            !PhoneNumberNormalizer.isEmergencyNumber(number)
        ) {
            val tzStatus = com.myphone.dialer.domain.telecom.CountryTimeZoneResolver.evaluateForNumber(
                rawNumber = number,
                defaultCountryIso = defaultCountryIso,
            )
            if (tzStatus != null && tzStatus.isForeignZone && tzStatus.isOffHours) {
                pendingIntlQuietGuard = PendingIntlQuietGuardState(
                    number = number,
                    displayName = displayName?.takeIf { it.isNotBlank() } ?: resolveCallerDisplayLabel(number),
                    status = tzStatus,
                    preCallContext = channel to message,
                )
                return
            }
        }
        dispatchPreCallContextNow(number, displayName, channel, message)
    }

    BackHandler(enabled = !settings.guestDialerModeEnabled && (subDestination != SubDestination.NONE || dialpadOpen || searchQuery.isNotEmpty())) {
        when {
            subDestination != SubDestination.NONE -> viewModel.closeSubDestination()
            dialpadOpen -> viewModel.closeDialpad()
            searchQuery.isNotEmpty() -> {
                focusManager.clearFocus()
                keyboardController?.hide()
                viewModel.setSearchQuery("")
            }
        }
    }

    if (settings.guestDialerModeEnabled) {
        Box(modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
            GuestDialerOverlayScreen(
                onPlaceCall = { num -> placeCallDirect(num) },
                onRequestUnlock = {
                    authenticateWithFallback(
                        title = "Unlock MyPhone",
                        subtitle = "Exit Guest Dialer Mode",
                        requestId = "UNLOCK_GUEST",
                        onVerified = { viewModel.setGuestDialerModeEnabled(false) },
                    )
                },
            )
            deviceInfoDialogMessage?.let { msg ->
                AlertDialog(
                    onDismissRequest = { deviceInfoDialogMessage = null },
                    title = { Text("Device Info Code") },
                    text = { Text(msg) },
                    confirmButton = {
                        TextButton(onClick = { deviceInfoDialogMessage = null }) { Text("OK") }
                    },
                )
            }
        }
        return
    }

    val isGlobalVoiceMemosLocked = settings.biometricLockVoiceMemos &&
        BiometricHub.VOICE_MEMOS !in unlockedBiometricHubs
    val visibleVoiceNotes = if (isGlobalVoiceMemosLocked) emptyList() else voiceNotes

    if (pendingContactPhoto) {
        val photoFile = remember { com.myphone.dialer.data.ContactPhotoWriter.pendingFile(context) }
        var contactAwaitingPermission by remember { mutableStateOf<PhoneContact?>(null) }
        val savePhoto: (PhoneContact) -> Unit = { contact ->
            coroutineScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    com.myphone.dialer.data.ContactPhotoWriter.apply(context, contact.id, photoFile)
                }
                viewModel.dismissContactPhotoPick()
                if (saved) viewModel.syncContactsNow()
                Toast.makeText(
                    context,
                    if (saved) "Photo set for ${contact.displayName}" else "Couldn't save the photo for ${contact.displayName}",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
        val contactsWritePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val contact = contactAwaitingPermission
            contactAwaitingPermission = null
            if (granted && contact != null) {
                savePhoto(contact)
            } else if (!granted) {
                Toast.makeText(context, "MyPhone needs contacts access to save the photo", Toast.LENGTH_LONG).show()
            }
        }
        com.myphone.dialer.ui.components.ContactPhotoPickDialog(
            photo = photoFile,
            contacts = contacts,
            onPick = { contact ->
                if (com.myphone.dialer.data.ContactPhotoWriter.hasPermission(context)) {
                    savePhoto(contact)
                } else {
                    contactAwaitingPermission = contact
                    contactsWritePermission.launch(Manifest.permission.WRITE_CONTACTS)
                }
            },
            onDismiss = {
                viewModel.dismissContactPhotoPick()
                photoFile.delete()
            },
        )
    }

    pendingShareText?.let { sharedText ->
        com.myphone.dialer.ui.components.SendToContactDialog(
            text = sharedText,
            contacts = contacts,
            onSendSms = { number ->
                viewModel.dismissShareTextToContact()
                com.myphone.dialer.domain.telecom.DirectChatHelper
                    .buildSmsWithBodyIntent(rawNumber = number, message = sharedText, defaultCountryIso = defaultCountryIso)
                    ?.let { sms -> runCatching { context.startActivity(sms) } }
            },
            onSendWhatsApp = { number ->
                viewModel.dismissShareTextToContact()
                com.myphone.dialer.domain.telecom.DirectChatHelper.launchWhatsAppWithMessage(
                    context = context,
                    rawNumber = number,
                    message = sharedText,
                    defaultCountryIso = defaultCountryIso,
                )
            },
            onDismiss = viewModel::dismissShareTextToContact,
        )
    }

    if (showRunningLateDialog) {
        val meeting = runningLateMeeting
        if (meeting == null) {
            showRunningLateDialog = false
        } else {
            com.myphone.dialer.ui.components.RunningLateDialog(
                meetingTitle = meeting.title,
                recipients = remember(meeting, contacts) {
                    com.myphone.dialer.domain.calendar.RunningLate.recipients(meeting, contacts)
                },
                onSend = { numbers, message ->
                    showRunningLateDialog = false
                    dismissedRunningLateEventId = meeting.eventId
                    val canSend = androidx.core.content.ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.SEND_SMS,
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (canSend) {
                        sendBatchText(numbers, message)
                    } else {
                        pendingBatchText = numbers to message
                        batchSmsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                    }
                },
                onDismiss = { showRunningLateDialog = false },
            )
        }
    }

    if (showSimToolbox) {
        SimToolboxDialog(
            sims = simToolboxSims,
            hasPhoneStatePermission = SimToolbox.hasPhoneStatePermission(context),
            codeFor = { sim, check -> SimToolbox.codeFor(context, sim, check) },
            running = simToolboxRunning,
            results = simToolboxResults,
            onRun = { sim, check ->
                val key = sim.subscriptionId to check
                simToolboxRunning = simToolboxRunning + key
                SimToolbox.runUssd(context, sim, SimToolbox.codeFor(context, sim, check)) { ok, message ->
                    simToolboxRunning = simToolboxRunning - key
                    simToolboxResults = simToolboxResults + (sim.subscriptionId to SimCheckResult(ok, message))
                }
            },
            onSaveCodes = { sim, codes ->
                codes.forEach { (check, code) -> SimToolbox.saveCode(context, sim, check, code) }
                simToolboxCodesVersion++
            },
            onRequestPermission = {
                simToolboxPermissionLauncher.launch(
                    arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE),
                )
            },
            onDismiss = { showSimToolbox = false },
        )
    }

    // Looking at Recents counts as seeing the missed calls: clear the notification and Android's count.
    val missedClearLifecycle = LocalLifecycleOwner.current
    DisposableEffect(missedClearLifecycle, selectedTab) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && selectedTab == PhoneTab.RECENTS) {
                com.myphone.dialer.telecom.MissedCallNotifier.clear(context)
            }
        }
        missedClearLifecycle.lifecycle.addObserver(observer)
        onDispose { missedClearLifecycle.lifecycle.removeObserver(observer) }
    }

    // Latest copy from the contacts list; the tapped contact if it isn't there (or after rotation, by id).
    chooseNumberForId?.let { id ->
        contacts.firstOrNull { it.id == id } ?: chooseNumberForObject?.takeIf { it.id == id }
    }?.let { contact ->
        com.myphone.dialer.ui.components.ChooseNumberDialog(
            contact = contact,
            onCall = { phone, rememberChoice -> callChosenNumber(contact, phone, rememberChoice) },
            onDismiss = { chooseNumberForId = null },
        )
    }

    pendingNoSignalCall?.let { pending ->
        com.myphone.dialer.ui.components.NoSignalCallDialog(
            callee = pending.message,
            onCallAnyway = {
                pendingNoSignalCall = null
                if (placeCallDirect(pending.number, dialPrivately = pending.dialPrivately)) pending.onDispatched?.invoke()
            },
            onWhatsApp = {
                pendingNoSignalCall = null
                com.myphone.dialer.domain.telecom.WhatsAppIntegrationHelper.launchWhatsAppCall(
                    context = context,
                    rawNumber = pending.number,
                    defaultCountryIso = defaultCountryIso,
                    onFeedback = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
                )
            },
            onMeet = {
                pendingNoSignalCall = null
                com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper.launchMeetVideoCall(
                    context = context,
                    rawNumber = pending.number,
                    defaultCountryIso = defaultCountryIso,
                    onFeedback = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
                )
            },
            onDontAskAgain = {
                pendingNoSignalCall = null
                viewModel.setNoSignalFallbackEnabled(false)
                if (placeCallDirect(pending.number, dialPrivately = pending.dialPrivately)) pending.onDispatched?.invoke()
            },
            onDismiss = { pendingNoSignalCall = null },
        )
    }

    pendingDoubleCall?.let { pending ->
        AlertDialog(
            onDismissRequest = { pendingDoubleCall = null },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.testTag("double_call_guard_dialog"),
            title = { Text("Call again?") },
            text = { Text(pending.message, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDoubleCall = null
                        placeCallWithOptions(
                            number = pending.number,
                            dialPrivately = pending.dialPrivately,
                            onDispatched = pending.onDispatched,
                            skipDoubleCallGuard = true,
                        )
                    },
                    modifier = Modifier.testTag("double_call_guard_call_again"),
                ) {
                    Text("Call again")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDoubleCall = null },
                    modifier = Modifier.testTag("double_call_guard_cancel"),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    Box(modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
    AnimatedContent(
        targetState = subDestination,
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
        label = "sub_destination",
        modifier = Modifier.fillMaxSize(),
    ) { dest ->
        when (dest) {
            SubDestination.BLOCKED_NUMBERS -> {
                BlockedNumbersScreen(
                    rules = blockRules,
                    blockedLogs = blockedLogs,
                    settings = settings,
                    isDefaultDialer = isDefaultDialer,
                    isCallScreeningHeld = isCallScreeningHeld,
                    prefillPattern = prefillRulePattern,
                    onConsumePrefillPattern = viewModel::consumePrefillRulePattern,
                    onRequestDefaultDialer = onRequestDefaultDialer,
                    onRequestCallScreeningRole = onRequestCallScreeningRole,
                    onToggleBlockUnknown = viewModel::setBlockUnknownPrivate,
                    onToggleAllowContactsBypass = viewModel::setAllowContactsBypassPatterns,
                    onAddRule = viewModel::addBlockRule,
                    onUpdateRule = viewModel::updateBlockRule,
                    onToggleRule = viewModel::toggleBlockRule,
                    onDeleteRule = viewModel::deleteBlockRule,
                    onClearBlockedHistory = viewModel::clearBlockedHistory,
                    onEvaluateTestNumber = viewModel::evaluateTestNumber,
                    onExportRulesToUri = viewModel::exportRulesToUri,
                    onImportRulesFromUri = viewModel::importRulesFromUri,
                    onBack = viewModel::closeSubDestination,
                    onToggleRepeatCallerBreakthrough = viewModel::setAllowRepeatCallerBreakthrough,
                    onSelectBlockingScheduleMode = viewModel::setBlockingScheduleMode,
                    onSetCustomScheduleWindow = viewModel::setCustomScheduleWindow,
                    onSelectSpamProtectionMode = viewModel::setSpamProtectionMode,
                    onToggleStrictTelemarketerScreening = viewModel::setStrictTelemarketerScreening,
                    onToggleHideBlockedAndSpamInAll = viewModel::setHideBlockedAndSpamInAllRecents,
                    onEvaluateTestSpam = { num, isContact ->
                        viewModel.evaluateTestNumberDetailed(num, isContact).second
                    },
                    onAddRuleWithExpiry = viewModel::addBlockRule,
                    onUpdateRuleWithExpiry = viewModel::updateBlockRule,
                    onToggleStrictFocusShield = { enabled -> viewModel.toggleStrictFocusShield(enabled) },
                    onToggleDeliveryPass = { enabled ->
                        viewModel.setDeliveryPass(enabled = enabled, durationMillis = 30L * 60_000L)
                    },
                    tempAllowlistEntries = tempAllowlistEntries,
                    onAddTempAllowlistPass = viewModel::addTempAllowlistPass,
                    onDeleteTempAllowlistPass = viewModel::deleteTempAllowlistPass,
                )
            }

            SubDestination.SETTINGS -> {
                // Collected only while Settings is open: the cleanup report re-parses every contact.
                val contactHygieneReport by viewModel.contactHygieneReport.collectAsStateWithLifecycle()
                SettingsScreen(
                    settings = settings,
                    isDefaultDialer = isDefaultDialer,
                    isCallScreeningHeld = isCallScreeningHeld,
                    onRequestDefaultDialer = onRequestDefaultDialer,
                    onRequestCallScreeningRole = onRequestCallScreeningRole,
                    onOpenBlockedNumbers = { viewModel.openSubDestination(SubDestination.BLOCKED_NUMBERS) },
                    onSetFilterSpam = viewModel::setFilterSuspectedSpam,
                    onSetCallerIdSpam = viewModel::setShowCallerAndSpamId,
                    onSetThemeMode = viewModel::setThemeMode,
                    onSetDynamicColor = viewModel::setDynamicColorEnabled,
                    onSetSortOrder = viewModel::setContactSortOrder,
                    onSetDialpadTones = viewModel::setDialpadTonesEnabled,
                    onSetVibrateActions = viewModel::setVibrateOnCallActions,
                    onSetVoicemailNumber = viewModel::setVoicemailNumber,
                    onSetQuickResponses = viewModel::setQuickResponses,
                    onBack = viewModel::closeSubDestination,
                    onSetRepeatCallerBreakthrough = viewModel::setAllowRepeatCallerBreakthrough,
                    onSetBlockingScheduleMode = viewModel::setBlockingScheduleMode,
                    onSetCustomScheduleWindow = viewModel::setCustomScheduleWindow,
                    onSetFlipToSilence = viewModel::setFlipToSilenceEnabled,
                    onSetCallerIdAnnouncerMode = viewModel::setCallerIdAnnouncerMode,
                    speedDials = speedDials,
                    contacts = contacts,
                    onAssignSpeedDial = viewModel::assignSpeedDial,
                    onClearSpeedDial = viewModel::clearSpeedDial,
                    onSetSpamProtectionMode = viewModel::setSpamProtectionMode,
                    onSetStrictTelemarketerScreening = viewModel::setStrictTelemarketerScreening,
                    onSetHideBlockedAndSpamInAll = viewModel::setHideBlockedAndSpamInAllRecents,
                    onSetWorkContactsQuietEnabled = viewModel::setWorkContactsQuietEnabled,
                    onSetNoSignalFallbackEnabled = viewModel::setNoSignalFallbackEnabled,
                    onSetResumeMusicAfterCallsEnabled = viewModel::setResumeMusicAfterCallsEnabled,
                    onSetClientCallCalendarLogEnabled = viewModel::setClientCallCalendarLogEnabled,
                    onSetOutOfOfficeAutoReplyEnabled = viewModel::setOutOfOfficeAutoReplyEnabled,
                    onSetDrivingAutoReplyEnabled = viewModel::setDrivingAutoReplyEnabled,
                    onSetAutoTidyRecentsEnabled = viewModel::setAutoTidyRecentsEnabled,
                    onSetDoubleCallGuardEnabled = viewModel::setDoubleCallGuardEnabled,
                    onSetLowBatteryCallHelperEnabled = viewModel::setLowBatteryCallHelperEnabled,
                    onSetHoldReminderEnabled = viewModel::setHoldReminderEnabled,
                    onSetAssistedDialingEnabled = viewModel::setAssistedDialingEnabled,
                    onSetWrongNumberCheckEnabled = viewModel::setWrongNumberCheckEnabled,
                    onSetVibrateOnCallConnected = viewModel::setVibrateOnCallConnected,
                    onSetAutoSpeakerWhenFlat = viewModel::setAutoSpeakerWhenFlatEnabled,
                    onOpenCallInsights = {
                        openProtectedHub(
                            hub = BiometricHub.CALL_INSIGHTS,
                            isLocked = settings.biometricLockCallInsights,
                            title = "Unlock Call Insights",
                        ) {
                            viewModel.openSubDestination(SubDestination.CALL_INSIGHTS)
                        }
                    },
                    onExportVaultToUri = viewModel::exportVaultToUri,
                    onImportVaultFromUri = viewModel::importVaultFromUri,
                    hasCalendarPermission = hasCalendarPermission,
                    onRequestCalendarPermission = {
                        runCatchingLogged {
                            calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                        }
                    },
                    upcomingMeetingDialIn = upcomingMeetingDialIn,
                    todayCalendarEvents = todayCalendarEvents,
                    onToggleStrictFocusShield = { enabled -> viewModel.toggleStrictFocusShield(enabled) },
                    callLogs = callLogs,
                    onSaveCsvToUri = viewModel::exportCallLogCsvToUri,
                    onSetPersonalUpi = viewModel::setPersonalUpi,
                    onOpenReceiveUpiQr = { showReceiveUpiQrDialog = true },
                    onSetHeadsetAutoAnswerMode = viewModel::setHeadsetAutoAnswerMode,
                    onSetHeadsetAutoAnswerDelaySeconds = viewModel::setHeadsetAutoAnswerDelaySeconds,
                    onSetRaiseToEarSwitchEnabled = viewModel::setRaiseToEarSwitchEnabled,
                    onMergeDuplicateContacts = viewModel::mergeDuplicateContacts,
                    onNormalizeContactsE164 = viewModel::normalizeContactsToE164,
                    availableSims = settingsSimOptions,
                    availableTags = availableTags,
                    onSetSimRoutingRules = viewModel::setSimRoutingRules,
                    onSetFocusShieldAutoReplyEnabled = { enabled ->
                        viewModel.setFocusShieldAutoReplyEnabled(enabled)
                        if (enabled && !PreCallContextHelper.hasSendSmsPermission(context)) {
                            runCatchingLogged {
                                focusSmsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                            }
                        }
                    },
                    onSetFocusShieldAutoReplyMessage = viewModel::setFocusShieldAutoReplyMessage,
                    contactHygieneReport = contactHygieneReport,
                    defaultCountryIso = defaultCountryIso,
                    contactTagsByPhoneKey = contactTags,
                    onSetVipUrgentRingMode = viewModel::setVipUrgentRingMode,
                    onToggleVipContact = viewModel::toggleVipContact,
                    onSetAutoSilenceDuringMeetings = viewModel::setAutoSilenceUnknownDuringMeetings,
                    onSaveVaultToDrive = {
                        coroutineScope.launch {
                            viewModel.buildVaultBackupPayloadForDrive().fold(
                                onSuccess = { (fileName, payload) ->
                                    if (DocumentShareHelper.launchSaveVaultToDrive(context, payload, fileName)) {
                                        viewModel.markVaultBackedUp()
                                    }
                                },
                                onFailure = { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: "Unable to prepare Vault backup",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                            )
                        }
                    },
                    onSetWhisperPinnedNoteOnHeadset = viewModel::setWhisperPinnedNoteOnHeadset,
                    onSetCallDurationNudgeMode = viewModel::setCallDurationNudgeMode,
                    onSaveMyCard = viewModel::saveMyCard,
                    onSetWorkSim = viewModel::setWorkSim,
                    onSetWorkSimQuietManual = viewModel::setWorkSimQuietManualEnabled,
                    onSetWorkSimQuietSchedule = viewModel::setWorkSimQuietSchedule,
                    quickSnippets = quickSnippets,
                    onOpenQuickSnippets = { showQuickSnippetsDialog = true },
                    onSetAutoMuteConferenceBridges = viewModel::setAutoMuteConferenceBridges,
                    onSetAutoSpeakerHelplines = viewModel::setAutoSpeakerHelplines,
                    onSetFlashOnRingMode = viewModel::setFlashOnRingMode,
                    onSetRedactSensitiveSnippetsOnVaultExport = viewModel::setRedactSensitiveSnippetsOnVaultExport,
                    contactCallPrefs = contactCallPrefs,
                    onSetTagVibrationPattern = viewModel::setTagVibrationPattern,
                    onSetBiometricHubLocks = { paymentLedgerLock, voiceMemosLock, callInsightsLock, vaultBackupLock ->
                        val disablingExistingLock =
                            (paymentLedgerLock == false && settings.biometricLockPaymentLedger) ||
                                (voiceMemosLock == false && settings.biometricLockVoiceMemos) ||
                                (callInsightsLock == false && settings.biometricLockCallInsights) ||
                                (vaultBackupLock == false && settings.biometricLockVaultBackup)
                        val applyLockChanges: () -> Unit = {
                            if (paymentLedgerLock == true) unlockedBiometricHubs = unlockedBiometricHubs - BiometricHub.PAYMENT_LEDGER
                            if (voiceMemosLock == true) unlockedBiometricHubs = unlockedBiometricHubs - BiometricHub.VOICE_MEMOS
                            if (callInsightsLock == true) unlockedBiometricHubs = unlockedBiometricHubs - BiometricHub.CALL_INSIGHTS
                            if (vaultBackupLock == true) unlockedBiometricHubs = unlockedBiometricHubs - BiometricHub.VAULT_BACKUP
                            viewModel.setBiometricHubLocks(
                                paymentLedger = paymentLedgerLock,
                                voiceMemos = voiceMemosLock,
                                callInsights = callInsightsLock,
                                vaultBackup = vaultBackupLock,
                            )
                        }
                        if (disablingExistingLock) {
                            authenticateWithFallback(
                                title = "Verify to disable privacy lock",
                                subtitle = "Confirm fingerprint or device PIN",
                                onVerified = applyLockChanges,
                            )
                        } else {
                            applyLockChanges()
                        }
                    },
                    onEnableGuestDialerMode = {
                        viewModel.closeSubDestination()
                        viewModel.setGuestDialerModeEnabled(true)
                    },
                    onRequireVaultAuth = { onUnlocked ->
                        openProtectedHub(
                            hub = BiometricHub.VAULT_BACKUP,
                            isLocked = settings.biometricLockVaultBackup,
                            title = "Unlock Vault Backup",
                            onAllowed = onUnlocked,
                        )
                    },
                    onSetDailyDigestConfig = viewModel::setDailyDigestConfig,
                    onOpenDailyDigestPreview = { showDailyDigestDialog = true },
                    onSetSafeExitDefaults = viewModel::setSafeExitDefaults,
                    onOpenSafeExitDialog = { showSafeExitDialog = true },
                    onExportEncryptedVaultToUri = { uri, passphrase ->
                        viewModel.exportVaultToUri(uri, passphrase)
                    },
                    onImportEncryptedVaultFromUri = { uri, passphrase ->
                        viewModel.importVaultFromUri(uri, passphrase)
                    },
                    onSaveEncryptedVaultToDrive = { passphrase ->
                        coroutineScope.launch {
                            viewModel.buildVaultBackupPayloadForDrive(passphrase = passphrase).fold(
                                onSuccess = { (fileName, encrypted) ->
                                    if (DocumentShareHelper.launchSaveVaultToDrive(
                                            context = context,
                                            jsonContent = encrypted,
                                            fileName = fileName,
                                        )
                                    ) {
                                        viewModel.markVaultBackedUp()
                                    }
                                },
                                onFailure = { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: "Unable to encrypt Vault backup",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                            )
                        }
                    },
                    hasLocalVaultData = remember(
                        blockRules,
                        callNotes,
                        paymentLedger,
                        quickSnippets,
                        talkingPoints,
                        activeReminders,
                    ) {
                        blockRules.isNotEmpty() ||
                            callNotes.isNotEmpty() ||
                            paymentLedger.isNotEmpty() ||
                            quickSnippets.isNotEmpty() ||
                            talkingPoints.isNotEmpty() ||
                            activeReminders.isNotEmpty()
                    },
                    onDismissVaultBackupNudge = viewModel::dismissVaultBackupNudge,
                    vaultInventory = produceState<VaultInventorySnapshot?>(
                        null,
                        blockRules,
                        callNotes,
                        paymentLedger,
                        quickSnippets,
                        talkingPoints,
                        activeReminders,
                        allCallbackReminders,
                        speedDials,
                        contacts,
                        contactTags,
                        contactCallPrefs,
                        spamReputations,
                        preferredSims,
                        starredCalls,
                        contactUpis,
                        ivrShortcuts,
                        quickAliases,
                        tempAllowlistEntries,
                    ) {
                        // About 20 database counts: read them off the main thread.
                        value = withContext(Dispatchers.IO) { viewModel.readLocalVaultInventory() }
                    }.value,
                    onSaveVaultToDriveWithOptions = { categories, passphrase ->
                        coroutineScope.launch {
                            viewModel.buildVaultBackupPayloadForDrive(
                                selectedCategories = categories,
                                passphrase = passphrase,
                            ).fold(
                                onSuccess = { (fileName, payload) ->
                                    if (DocumentShareHelper.launchSaveVaultToDrive(
                                            context = context,
                                            jsonContent = payload,
                                            fileName = fileName,
                                        )
                                    ) {
                                        viewModel.markVaultBackedUp()
                                    }
                                },
                                onFailure = { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: "Unable to prepare Vault backup",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                            )
                        }
                    },
                    onExportVaultWithOptionsToUri = { uri, categories, passphrase ->
                        viewModel.exportVaultToUri(uri, passphrase, categories)
                    },
                    onInspectVaultFromUri = { uri, passphrase ->
                        viewModel.inspectVaultFromUri(uri, passphrase)
                    },
                    onApplyVaultPreview = { preview, categories, replaceExisting ->
                        viewModel.applyVaultPreview(preview, categories, replaceExisting)
                    },
                    initialOpenDriveBackupHub = openDriveBackupHubRequested,
                    onConsumeOpenDriveBackupHub = viewModel::consumeOpenDriveBackupHubRequest,
                    onStorePendingSafExport = viewModel::storePendingVaultSafExport,
                    onConsumePendingSafExport = viewModel::consumePendingVaultSafExport,
                    onSetDefaultReminderDestination = viewModel::setDefaultReminderDestination,
                    onSetInternationalQuietHoursGuard = viewModel::setInternationalQuietHoursGuardEnabled,
                    onSetDefaultQuickAliasCadence = viewModel::setDefaultQuickAliasCadence,
                    onSetAccidentalDialGuardMode = viewModel::setAccidentalDialGuardMode,
                    onSetPolitePingMessage = viewModel::setPolitePingMessage,
                    onSetKeepScreenAwakeOnKeypadOrHold = viewModel::setKeepScreenAwakeOnKeypadOrHold,
                    onSetUnansweredCallSendNoteEnabled = viewModel::setUnansweredCallSendNoteEnabled,
                    onSetVoiceDictationLanguageTag = viewModel::setVoiceDictationLanguageTag,
                    onSetShowCalendarContextOnInCall = viewModel::setShowCalendarContextOnInCall,
                    contactsSyncStatus = contactsSyncStatus,
                    onSetContactsSyncEnabled = viewModel::setContactsSyncEnabled,
                    onSetContactsSyncAccount = viewModel::setContactsSyncAccount,
                    onSyncContactsNow = viewModel::syncContactsNow,
                    onMigrateLocalContacts = viewModel::migrateLocalContactsToSynced,
                    onRequestContactsPermission = {
                        runCatchingLogged {
                            contactsSyncPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CONTACTS,
                                    Manifest.permission.WRITE_CONTACTS,
                                ),
                            )
                        }
                    },
                )
            }

            SubDestination.CALL_INSIGHTS -> {
                SecureWindowEffect(enabled = settings.biometricLockCallInsights)
                // Collected only while Call insights is open: it recomputes on every call-log change.
                val callInsightsReport by viewModel.callInsightsReport.collectAsStateWithLifecycle()
                CallInsightsScreen(
                    report = callInsightsReport,
                    onCallNumber = ::placeCallGuarded,
                    onBack = viewModel::closeSubDestination,
                    callLogs = callLogs,
                    onSaveCsvToUri = viewModel::exportCallLogCsvToUri,
                )
            }

            SubDestination.CALL_HISTORY -> {
                var confirmClearAll by remember { mutableStateOf(false) }
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Call history") },
                            navigationIcon = {
                                IconButton(onClick = viewModel::closeSubDestination) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                                }
                            },
                            actions = {
                                if (groupedCalls.isNotEmpty()) {
                                    TextButton(onClick = { confirmClearAll = true }) {
                                        Text("Clear history")
                                    }
                                }
                            },
                        )
                    },
                ) { padding ->
                    RecentsScreen(
                        groupedCalls = groupedCalls,
                        activeFilter = recentsFilter,
                        onSelectFilter = viewModel::setRecentsFilter,
                        onCallNumber = ::placeCallGuarded,
                        onCallContact = ::callContact,
                        onMessageNumber = { DialerCallController.openSms(context, it) },
                        onEditBeforeCall = { viewModel.openDialpad(it) },
                        onCreateContact = { num ->
                            createContactInitialNumber = num
                            setEditingContact(null)
                            showCreateContactDialog = true
                        },
                        onBlockWithPattern = viewModel::openBlockedRulesWithPattern,
                        onDeleteCallEntry = viewModel::deleteCallEntry,
                        onDeleteCallEntries = viewModel::deleteCallEntries,
                        modifier = Modifier.padding(padding),
                        allCallLogs = callLogs,
                        contacts = contacts,
                        defaultCountryIso = defaultCountryIso,
                        onAddBlockRule = viewModel::addBlockRule,
                        onUnblockNumber = viewModel::unblockNumber,
                        onSaveCallNote = viewModel::saveCallLogNote,
                        onDeleteCallNote = viewModel::deleteCallLogNote,
                        onReportSpam = viewModel::reportSpam,
                        onMarkNotSpam = viewModel::markNotSpam,
                        onLaunchDirectChat = { platform, number ->
                            DirectChatHelper.launchDirectChat(context, number, platform, defaultCountryIso)
                        },
                        activeReminders = activeReminders,
                        onScheduleReminder = { num, name, note, atMillis ->
                            scheduleReminderWithPermissionCheck(num, name, note, atMillis)
                        },
                        onSnoozeReminder = { id -> viewModel.snoozeCallbackReminder(id) },
                        onCompleteReminder = viewModel::completeCallbackReminder,
                        onAddBlockRuleWithExpiry = viewModel::addBlockRule,
                        onLaunchDirectChatWithMessage = { platform, number, message ->
                            DirectChatHelper.launchDirectChat(
                                context = context,
                                rawNumber = number,
                                platform = platform,
                                defaultCountryIso = defaultCountryIso,
                                initialMessage = message,
                            )
                        },
                        onGeminiScamCheck = { entry ->
                            val prompt = GeminiPromptHelper.buildSanitizedScamCheckPrompt(
                                rawNumber = entry.number,
                                defaultCountryIso = defaultCountryIso,
                                spamCategory = entry.spamCategory,
                                spamReasons = listOfNotNull(entry.blockReasonLabel),
                            )
                            GeminiPromptHelper.launchGeminiPrompt(context, prompt)
                        },
                        onCallWithContext = { number, channel, message ->
                            val matchedName = contacts.firstOrNull { c ->
                                c.phones.any { p -> PhoneNumberNormalizer.numbersMatch(p.number, number, defaultCountryIso) }
                            }?.displayName
                            handleCallWithContext(
                                number = number,
                                displayName = matchedName,
                                channel = channel,
                                message = message,
                            )
                        },
                        onSendTraiDndReport = { _, _, smsBody, simLabel ->
                            viewModel.sendTraiDndReport(smsBody, simLabel)
                        },
                        isDeliveryPassActive = settings.isDeliveryPassActive(),
                        deliveryPassRemainingMinutes = settings.deliveryPassRemainingMinutes(),
                        onActivateDeliveryPass = { durationMs ->
                            viewModel.setDeliveryPass(enabled = true, durationMillis = durationMs)
                        },
                        onCancelDeliveryPass = { viewModel.setDeliveryPass(enabled = false) },
                        dismissedOccasionKeys = dismissedOccasionKeys,
                        onDismissOccasion = viewModel::dismissOccasion,
                        voiceNotes = visibleVoiceNotes,
                        playingVoiceNoteId = playingVoiceNoteId,
                        isRecordingVoiceNote = isRecordingVoiceNote,
                        recordingVoiceTargetNumber = recordingVoiceTargetNumber,
                        recordingVoiceTargetCallLogId = recordingVoiceTargetCallLogId,
                        recordingVoiceSeconds = recordingVoiceSeconds,
                        onToggleRecordVoiceNoteForEntry = { entry ->
                            handleVoiceNoteTap(
                                rawNumber = entry.number,
                                callLogId = entry.id,
                                callTimestampMillis = entry.timestampMillis,
                            )
                        },
                        onTogglePlayVoiceNote = ::playVoiceNoteWithFeedback,
                        onShareVoiceNote = ::shareVoiceNote,
                        onSaveVoiceNoteToDrive = ::saveVoiceNoteToDrive,
                        onDeleteVoiceNote = viewModel::deleteVoiceNote,
                        onPayNumber = ::requestPayNumber,
                        onCalendarAction = ::openCalendarForEntry,
                        onDictateNoteForEntry = ::startDictateForEntry,
                        onEmailCallRecap = ::emailCallRecapForEntry,
                        starredCalls = starredCalls,
                        onToggleStarCall = { entry -> viewModel.toggleStarCall(entry) },
                        onRequestAutoRedial = { number, name ->
                            autoRedialTarget = number to name
                        },
                        onSendMyInfo = { number, name ->
                            sendMyInfoTarget = number to name
                        },
                        dismissedUnsavedNudgeKeys = dismissedUnsavedNudges,
                        onDismissUnsavedNudge = viewModel::dismissUnsavedCallerNudge,
                        onOpenTalkingPoints = { number, name ->
                            talkingPointsTarget = number to name
                        },
                        onStartMissedCallQueue = { targets ->
                            viewModel.startCallQueue("Missed Calls", targets)
                        },
                        calendarSuggestions = calendarSuggestions,
                        onAddTalkingPoint = viewModel::addTalkingPoint,
                        onLogNotePayment = { number, name, amountText, currencySymbol, noteText ->
                            viewModel.addPaymentLedgerEntry(
                                rawNumber = number,
                                displayName = name,
                                amountRaw = amountText,
                                currencySymbol = currencySymbol,
                                note = noteText,
                            )
                        },
                        defaultReminderDestination = settings.defaultReminderDestination,
                        onScheduleReminderWithRecurrence = { number, name, note, remindAt, recurrence ->
                            scheduleReminderWithPermissionCheck(number, name, note, remindAt, recurrence)
                        },
                        dueQuickAliases = dueQuickAliases,
                        onOpenQuickAliasReview = {
                            quickAliasReviewOnlyDue = true
                            showQuickAliasReviewDialog = true
                        },
                        onOpenQuickAliasForNumber = { num -> quickAliasTargetNumber = num },
                        onExpectCallForNumber = { num, name -> tempAllowlistTarget = num to name },
                        missedTriageCount = missedTriageItems.size,
                        onOpenMissedTriage = { showMissedTriageDialog = true },
                        onPolitePing = { num -> sendPolitePing(num) },
                        onSmartCopy = { num, name -> smartCopyTarget = num to name },
                        onDialPrivately = ::dialPrivately,
                    )
                }
                if (confirmClearAll) {
                    AlertDialog(
                        onDismissRequest = { confirmClearAll = false },
                        title = { Text("Clear call history?") },
                        text = { Text("All local and call history entries will be permanently removed.") },
                        confirmButton = {
                            TextButton(onClick = {
                                viewModel.clearCallHistory()
                                confirmClearAll = false
                            }) { Text("Clear") }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmClearAll = false }) { Text("Cancel") }
                        },
                    )
                }
            }

            SubDestination.NONE -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        topBar = {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(top = 8.dp, bottom = 4.dp),
                            ) {
                                GooglePhoneSearchBar(
                                    query = searchQuery,
                                    onQueryChange = viewModel::setSearchQuery,
                                    onOpenCallHistory = { viewModel.openSubDestination(SubDestination.CALL_HISTORY) },
                                    onOpenCallInsights = {
                                        openProtectedHub(
                                            hub = BiometricHub.CALL_INSIGHTS,
                                            isLocked = settings.biometricLockCallInsights,
                                            title = "Unlock Call Insights",
                                            onAllowed = { viewModel.openSubDestination(SubDestination.CALL_INSIGHTS) },
                                        )
                                    },
                                    onOpenBlockedNumbers = { viewModel.openSubDestination(SubDestination.BLOCKED_NUMBERS) },
                                    onOpenSettings = { viewModel.openSubDestination(SubDestination.SETTINGS) },
                                    onScanWithLens = { openLensHub(forContactForm = false) },
                                    onOpenReceiveUpiQr = { showReceiveUpiQrDialog = true },
                                    onOpenHelplines = { showHelplinesDialog = true },
                                    onOpenSimToolbox = { showSimToolbox = true },
                                    onOpenVoiceMemos = {
                                        openProtectedHub(
                                            hub = BiometricHub.VOICE_MEMOS,
                                            isLocked = settings.biometricLockVoiceMemos,
                                            title = "Unlock Voice Memos",
                                            onAllowed = { showVoiceMemosDialog = true },
                                        )
                                    },
                                    onOpenPaymentLedger = {
                                        openProtectedHub(
                                            hub = BiometricHub.PAYMENT_LEDGER,
                                            isLocked = settings.biometricLockPaymentLedger,
                                            title = "Unlock Payment Ledger",
                                            onAllowed = {
                                                paymentLedgerDialogPrefill = null
                                                showPaymentLedgerDialog = true
                                            },
                                        )
                                    },
                                    onOpenQuickSnippets = { showQuickSnippetsDialog = true },
                                    onOpenCallQueue = { showCallQueueBuilderDialog = true },
                                    onOpenSafeExitCall = { showSafeExitDialog = true },
                                    onOpenReportIssue = { showReportIssueDialog = true },
                                    onEnableGuestDialerMode = { viewModel.setGuestDialerModeEnabled(true) },
                                )

                                // Stays up after the last call for its outcome and the summary, until closed.
                                callQueueState?.takeIf { it.active }?.let { queueState ->
                                    CallQueueBanner(
                                        state = queueState,
                                        onCallNext = {
                                            viewModel.callNextInQueue { num -> placeCallWithOptions(num) }
                                        },
                                        onSkip = viewModel::skipCurrentInQueue,
                                        onRemindOneHour = {
                                            viewModel.remindCurrentInQueueOneHour()
                                            Toast.makeText(context, "Scheduled 1h reminder & moved to next", Toast.LENGTH_SHORT).show()
                                        },
                                        onEndQueue = viewModel::endCallQueue,
                                        onRecordOutcome = viewModel::recordQueueOutcome,
                                        onShareSummary = { summary ->
                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, summary)
                                            }
                                            runCatching {
                                                context.startActivity(Intent.createChooser(share, "Share call list summary"))
                                            }
                                        },
                                        defaultReminderDestination = settings.defaultReminderDestination,
                                        onRemindOneHourCalendar = {
                                            val target = viewModel.markCurrentInQueueRemindedAndAdvance()
                                            if (target != null) {
                                                val (phone, displayName, note) = target
                                                val remindAt = System.currentTimeMillis() + 60L * 60_000L
                                                val launched = com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                                                    context = context,
                                                    phoneNumber = phone,
                                                    displayName = displayName,
                                                    noteText = note,
                                                    remindAtMillis = remindAt,
                                                )
                                                if (!launched) {
                                                    viewModel.scheduleCallbackReminder(
                                                        phoneNumber = phone,
                                                        displayName = displayName,
                                                        noteText = note,
                                                        remindAtMillis = remindAt,
                                                    )
                                                    Toast.makeText(
                                                        context,
                                                        "No Calendar app found — saved 1h reminder in Phone",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            }
                                        },
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                    )
                                }

                                autoRedialState?.let { redial ->
                                    TonalSurfaceCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                            .testTag("auto_redial_active_banner"),
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        shape = RoundedCornerShape(18.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.PhoneCallback,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Auto-Redial: ${redial.displayName} (${redial.currentAttempt}/${redial.maxAttempts})",
                                                    style = MaterialTheme.typography.titleSmall.withPhoneNumerals(),
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = if (redial.isDialing) {
                                                        "Dialing now..."
                                                    } else {
                                                        "Next retry in ${redial.secondsUntilNextAttempt}s"
                                                    },
                                                    style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                                                )
                                            }
                                            TextButton(
                                                onClick = viewModel::cancelAutoRedial,
                                                modifier = Modifier.testTag("auto_redial_cancel_button"),
                                            ) {
                                                Text("Stop", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }

                                if (inCallState.hasActiveOrRingingCall) {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                            .clip(RoundedCornerShape(18.dp))
                                            .clickable {
                                                context.startActivity(
                                                    Intent(context, InCallActivity::class.java).apply {
                                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                                    }
                                                )
                                            },
                                        color = CallAnswerGreen,
                                        shape = RoundedCornerShape(18.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.White.copy(alpha = 0.22f)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PhoneInTalk,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = "Tap to return to active call • ${
                                                    inCallState.primaryCall?.displayName ?: inCallState.primaryCall?.number.orEmpty()
                                                }",
                                                color = Color.White,
                                                style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }

                                if (!isDefaultDialer) {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(18.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "Set Phone as default to handle calls & pattern blocking",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Button(
                                                onClick = onRequestDefaultDialer,
                                                shape = RoundedCornerShape(14.dp),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                            ) {
                                                Text("Set default", style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                    }
                                }

                                runningLateMeeting?.takeIf { it.eventId != dismissedRunningLateEventId }?.let { meeting ->
                                    com.myphone.dialer.ui.components.RunningLateBanner(
                                        title = meeting.title.ifBlank { "Meeting" },
                                        timeLabel = android.text.format.DateFormat.getTimeFormat(context)
                                            .format(java.util.Date(meeting.beginMillis)),
                                        onTellThem = { showRunningLateDialog = true },
                                        onDismiss = { dismissedRunningLateEventId = meeting.eventId },
                                    )
                                }

                                upcomingMeetingDialIn?.let { meeting ->
                                    TonalSurfaceCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                            .testTag("next_meeting_dialin_card"),
                                        border = myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                                        shape = RoundedCornerShape(18.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Event,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Next meeting: ${meeting.title}",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = meeting.bridge.dialableString,
                                                    style = NumberLabelStyle,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            TextButton(
                                                onClick = {
                                                    val prompt = GeminiPromptHelper.buildPreCallPrepPrompt(
                                                        contactName = null,
                                                        phoneNumber = meeting.bridge.dialableString,
                                                        upcomingMeetingTitle = meeting.title,
                                                    )
                                                    GeminiPromptHelper.launchGeminiPrompt(context, prompt)
                                                },
                                                modifier = Modifier.testTag("meeting_dialin_gemini_prep"),
                                            ) {
                                                Text("Prep")
                                            }
                                            TextButton(
                                                onClick = { placeCall(meeting.bridge.dialableString) },
                                                modifier = Modifier.testTag("next_meeting_dialin_join_button"),
                                            ) {
                                                Text("Join")
                                            }
                                            IconButton(
                                                onClick = viewModel::dismissNextMeetingCard,
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .testTag("next_meeting_dialin_dismiss_button"),
                                            ) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }

                                recentCompletedCallFollowUp?.let { followUp ->
                                    val who = followUp.displayName?.takeIf { it.isNotBlank() }
                                        ?: PhoneDisplayFormatter.formatNumberForDisplay(followUp.number)
                                    val matchedFollowUpEntry = remember(callLogs, followUp.number, followUp.endedAtMillis, defaultCountryIso) {
                                        callLogs
                                            .filter { entry ->
                                                PhoneNumberNormalizer.numbersMatch(
                                                    entry.number,
                                                    followUp.number,
                                                    defaultCountryIso,
                                                ) && abs(entry.timestampMillis - followUp.endedAtMillis) <= 10 * 60 * 1000L
                                            }
                                            .minByOrNull { abs(it.timestampMillis - followUp.endedAtMillis) }
                                    }
                                    val followUpCallTs = matchedFollowUpEntry?.timestampMillis ?: followUp.endedAtMillis
                                    val isRecordingForFollowUp = isRecordingVoiceNote &&
                                        when {
                                            recordingVoiceTargetCallLogId != null ->
                                                matchedFollowUpEntry != null &&
                                                    recordingVoiceTargetCallLogId == matchedFollowUpEntry.id
                                            recordingVoiceTargetCallTimestamp != null ->
                                                recordingVoiceTargetCallTimestamp == followUpCallTs
                                            recordingVoiceTargetNumber != null ->
                                                PhoneNumberNormalizer.numbersMatch(
                                                    recordingVoiceTargetNumber,
                                                    followUp.number,
                                                    defaultCountryIso,
                                                )
                                            else -> true
                                        }
                                    val followUpVoiceNotes = remember(
                                        visibleVoiceNotes,
                                        followUp.number,
                                        matchedFollowUpEntry?.id,
                                        followUp.endedAtMillis,
                                        defaultCountryIso,
                                    ) {
                                        VoiceNotesRepository.resolveNotesForFollowUp(
                                            voiceNotes = visibleVoiceNotes,
                                            followUpNumber = followUp.number,
                                            matchedCallLogId = matchedFollowUpEntry?.id,
                                            followUpEndedAtMillis = followUp.endedAtMillis,
                                            defaultCountryIso = defaultCountryIso,
                                        )
                                    }
                                    var followUpActionsOpen by remember(followUp.number, followUp.endedAtMillis) {
                                        mutableStateOf(false)
                                    }
                                    TonalSurfaceCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                            .testTag("post_call_followup_card"),
                                        border = myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                                        shape = RoundedCornerShape(18.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable { followUpActionsOpen = true },
                                                ) {
                                                    Text(
                                                        text = "Follow up with $who",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    if (!followUp.latestNote.isNullOrBlank()) {
                                                        Text(
                                                            text = followUp.latestNote,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                                if (followUp.holdDurationSeconds > 0L) {
                                                    Spacer(Modifier.width(6.dp))
                                                    val mins = followUp.holdDurationSeconds / 60L
                                                    val secs = followUp.holdDurationSeconds % 60L
                                                    StatusPillBadge(
                                                        text = String.format(Locale.US, "Hold %02d:%02d", mins, secs),
                                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.testTag("followup_hold_duration_badge"),
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        followUpActionsOpen = false
                                                        viewModel.dismissCompletedCallFollowUp()
                                                    },
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .testTag("post_call_followup_dismiss"),
                                                ) {
                                                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                                                }
                                            }
                                            if (followUp.direction == CallDirectionType.OUTGOING && followUp.durationSeconds == 0L) {
                                                val bestWindow by produceState<com.myphone.dialer.domain.calllog.BestTimeToReach.Window?>(
                                                    initialValue = null,
                                                    callLogs,
                                                    followUp.number,
                                                    defaultCountryIso,
                                                ) {
                                                    value = withContext(Dispatchers.Default) {
                                                        com.myphone.dialer.domain.calllog.BestTimeToReach.analyze(
                                                            entries = callLogs,
                                                            number = followUp.number,
                                                            defaultCountryIso = defaultCountryIso,
                                                        )
                                                    }
                                                }
                                                bestWindow?.let { window ->
                                                    BestTimeFollowUpRow(
                                                        who = who,
                                                        window = window,
                                                        onRemind = { remindAtMillis, label ->
                                                            viewModel.scheduleCallbackReminder(
                                                                phoneNumber = followUp.number,
                                                                displayName = who,
                                                                noteText = "Usually picks up ${window.description}",
                                                                remindAtMillis = remindAtMillis,
                                                            )
                                                            Toast.makeText(context, "Reminder set for $label", Toast.LENGTH_SHORT).show()
                                                        },
                                                    )
                                                }
                                            }
                                            val pendingFollowUpTalkingPoints = remember(talkingPoints, followUp.number, defaultCountryIso) {
                                                talkingPoints.filter {
                                                    !it.checked && PhoneNumberNormalizer.numbersMatch(it.phoneKey, followUp.number, defaultCountryIso)
                                                }
                                            }
                                            if (pendingFollowUpTalkingPoints.isNotEmpty()) {
                                                Text(
                                                    text = "Still pending (${pendingFollowUpTalkingPoints.size}): " +
                                                        pendingFollowUpTalkingPoints.take(2).joinToString(" • ") { it.text },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.tertiary,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .clickable { talkingPointsTarget = followUp.number to who }
                                                        .testTag("followup_pending_talking_points"),
                                                )
                                            }
                                            val followUpNoteText = followUp.latestNote.orEmpty()
                                            val followUpKey = "${followUp.number}:$followUpNoteText"
                                            if (followUpNoteText.isNotBlank() && followUpActedNoteKey != followUpKey) {
                                                val followUpNoteActions = remember(followUpNoteText) {
                                                    SmartNoteActionExtractor.extract(followUpNoteText)
                                                }
                                                if (followUpNoteActions.hasAny) {
                                                    SmartNoteActionChipsRow(
                                                        actions = followUpNoteActions,
                                                        onScheduleReminder = { remindAtMillis, label ->
                                                            viewModel.scheduleCallbackReminder(
                                                                phoneNumber = followUp.number,
                                                                displayName = who,
                                                                noteText = followUpNoteText,
                                                                remindAtMillis = remindAtMillis,
                                                            )
                                                            followUpActedNoteKey = followUpKey
                                                            Toast.makeText(context, "Callback reminder set for $label", Toast.LENGTH_SHORT).show()
                                                        },
                                                        onOpenCalendar = { startMillis, _ ->
                                                            val launched = com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                                                                context = context,
                                                                phoneNumber = followUp.number,
                                                                displayName = who,
                                                                noteText = followUpNoteText,
                                                                remindAtMillis = startMillis,
                                                            )
                                                            if (launched) {
                                                                followUpActedNoteKey = followUpKey
                                                            } else {
                                                                Toast.makeText(
                                                                    context,
                                                                    "No Calendar app available on this device",
                                                                    Toast.LENGTH_SHORT,
                                                                ).show()
                                                            }
                                                        },
                                                        defaultReminderDestination = settings.defaultReminderDestination,
                                                        onLogPayment = { amountText, currencySymbol, cleanedNote ->
                                                            viewModel.addPaymentLedgerEntry(
                                                                rawNumber = followUp.number,
                                                                displayName = who,
                                                                amountRaw = amountText,
                                                                currencySymbol = currencySymbol,
                                                                note = cleanedNote,
                                                            )
                                                            followUpActedNoteKey = followUpKey
                                                            Toast.makeText(context, "Logged $currencySymbol$amountText in Payment Ledger", Toast.LENGTH_SHORT).show()
                                                        },
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { followUpActionsOpen = true }
                                                    .padding(vertical = 2.dp)
                                                    .testTag("post_call_followup_open_actions"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = if (isRecordingForFollowUp) {
                                                        "Recording memo (${recordingVoiceSeconds}s) • Tap to stop or pick action"
                                                    } else {
                                                        "Tap for follow-up actions"
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (isRecordingForFollowUp) {
                                                        MaterialTheme.colorScheme.error
                                                    } else {
                                                        MaterialTheme.colorScheme.primary
                                                    },
                                                )
                                                Icon(
                                                    imageVector = Icons.Rounded.ChevronRight,
                                                    contentDescription = null,
                                                    tint = if (isRecordingForFollowUp) {
                                                        MaterialTheme.colorScheme.error
                                                    } else {
                                                        MaterialTheme.colorScheme.primary
                                                    },
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            if (followUpActionsOpen) {
                                                val followUpSubtitle = buildString {
                                                    append(PhoneDisplayFormatter.formatNumberForDisplay(followUp.number))
                                                    append(" • ")
                                                    append(PhoneDisplayFormatter.formatDateTime(followUpCallTs))
                                                }
                                                val followUpActions = buildList {
                                                    add(
                                                        ActionPopupItem(
                                                            label = "Add to Tasks",
                                                            icon = Icons.Rounded.TaskAlt,
                                                            onClick = {
                                                                WorkspaceActionsHelper.launchGoogleTasks(
                                                                    context = context,
                                                                    title = "Follow up with $who",
                                                                    notes = followUp.latestNote.orEmpty(),
                                                                )
                                                            },
                                                            testTag = "followup_action_google_tasks",
                                                        ),
                                                    )
                                                    add(
                                                        ActionPopupItem(
                                                            label = "Save to Keep",
                                                            icon = Icons.AutoMirrored.Rounded.NoteAdd,
                                                            onClick = {
                                                                WorkspaceActionsHelper.launchGoogleKeep(
                                                                    context = context,
                                                                    subject = "Call follow-up: $who",
                                                                    body = followUp.latestNote?.takeIf { it.isNotBlank() }
                                                                        ?: "Follow up with $who (${followUp.number})",
                                                                )
                                                            },
                                                            testTag = "followup_action_google_keep",
                                                        ),
                                                    )
                                                    add(
                                                        ActionPopupItem(
                                                            label = "Calendar",
                                                            icon = Icons.Rounded.Event,
                                                            onClick = {
                                                                pendingCalendarAction = CallCalendarActionRequest(
                                                                    callerLabel = who,
                                                                    phoneNumber = followUp.number,
                                                                    email = followUp.contactEmail.orEmpty(),
                                                                    directionLabel = followUp.direction.name.lowercase(Locale.ROOT)
                                                                        .replaceFirstChar { it.uppercase() },
                                                                    callStartMillis = matchedFollowUpEntry?.timestampMillis
                                                                        ?: (followUp.endedAtMillis - followUp.durationSeconds * 1000L),
                                                                    durationSeconds = followUp.durationSeconds,
                                                                    simLabel = matchedFollowUpEntry?.simLabel,
                                                                    latestNote = followUp.latestNote.orEmpty(),
                                                                )
                                                            },
                                                            testTag = "followup_action_calendar",
                                                        ),
                                                    )
                                                    add(
                                                        ActionPopupItem(
                                                            label = "Dictate",
                                                            icon = Icons.Rounded.KeyboardVoice,
                                                            onClick = { startDictateForFollowUp(followUp) },
                                                            testTag = "followup_action_dictate",
                                                        ),
                                                    )
                                                    if (!followUp.contactEmail.isNullOrBlank() || followUpVoiceNotes.isNotEmpty()) {
                                                        add(
                                                            ActionPopupItem(
                                                                label = "Email",
                                                                icon = Icons.Rounded.Email,
                                                                onClick = {
                                                                    WorkspaceActionsHelper.launchCallRecapEmail(
                                                                        context = context,
                                                                        email = followUp.contactEmail.orEmpty(),
                                                                        callerLabel = who,
                                                                        phoneNumber = followUp.number,
                                                                        latestNote = followUp.latestNote.orEmpty(),
                                                                        voiceNote = followUpVoiceNotes.firstOrNull(),
                                                                        callTimestampMillis = followUpCallTs,
                                                                        durationSeconds = followUp.durationSeconds,
                                                                        simLabel = matchedFollowUpEntry?.simLabel,
                                                                    )
                                                                },
                                                                testTag = "followup_action_email",
                                                            ),
                                                        )
                                                    }
                                                    add(
                                                        ActionPopupItem(
                                                            label = "Pay Number",
                                                            icon = Icons.Rounded.Payments,
                                                            onClick = {
                                                                val matchedContact = contacts.firstOrNull { contact ->
                                                                    contact.phones.any { phone ->
                                                                        PhoneNumberNormalizer.numbersMatch(
                                                                            phone.number,
                                                                            followUp.number,
                                                                            defaultCountryIso,
                                                                        )
                                                                    }
                                                                }
                                                                val resolvedPayeeName = followUp.displayName?.takeIf { it.isNotBlank() }
                                                                    ?: matchedContact?.displayName?.takeIf { it.isNotBlank() }
                                                                requestPayNumber(
                                                                    rawNumber = followUp.number,
                                                                    payeeName = resolvedPayeeName,
                                                                )
                                                            },
                                                            testTag = "action_pay_number",
                                                        ),
                                                    )
                                                    add(
                                                        ActionPopupItem(
                                                            label = if (isRecordingForFollowUp) {
                                                                "Stop (${recordingVoiceSeconds}s)"
                                                            } else {
                                                                "Voice Memo"
                                                            },
                                                            sortKey = "Voice Memo",
                                                            icon = if (isRecordingForFollowUp) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                                            onClick = {
                                                                handleVoiceNoteTap(
                                                                    rawNumber = followUp.number,
                                                                    callLogId = matchedFollowUpEntry?.id,
                                                                    callTimestampMillis = followUpCallTs,
                                                                )
                                                            },
                                                            testTag = "followup_action_voice_note",
                                                            isActiveAccent = isRecordingForFollowUp,
                                                            dismissOnClick = false,
                                                        ),
                                                    )
                                                    add(
                                                        ActionPopupItem(
                                                            label = "Try on WhatsApp",
                                                            icon = Icons.AutoMirrored.Rounded.Chat,
                                                            onClick = {
                                                                val msg = followUp.latestNote?.takeIf { it.isNotBlank() }
                                                                    ?: "Hi $who, tried reaching you by phone — let's connect on WhatsApp when free."
                                                                DirectChatHelper.launchWhatsAppWithMessage(
                                                                    context = context,
                                                                    rawNumber = followUp.number,
                                                                    message = msg,
                                                                    defaultCountryIso = defaultCountryIso,
                                                                )
                                                            },
                                                            testTag = "followup_action_try_whatsapp",
                                                        ),
                                                    )
                                                    add(
                                                        ActionPopupItem(
                                                            label = "Send My Info",
                                                            icon = Icons.Rounded.ContactPhone,
                                                            onClick = {
                                                                sendMyInfoTarget = followUp.number to who
                                                            },
                                                            testTag = "followup_action_send_my_info",
                                                        ),
                                                    )
                                                    add(
                                                        ActionPopupItem(
                                                            label = "Draft with Gemini",
                                                            icon = Icons.Rounded.AutoAwesome,
                                                            onClick = {
                                                                val prompt = GeminiPromptHelper.buildFollowUpDraftPrompt(
                                                                    contactName = followUp.displayName,
                                                                    phoneNumber = followUp.number,
                                                                    callNotes = listOfNotNull(followUp.latestNote?.takeIf { it.isNotBlank() }),
                                                                )
                                                                GeminiPromptHelper.launchGeminiPrompt(context, prompt)
                                                            },
                                                            testTag = "followup_action_gemini",
                                                        ),
                                                    )
                                                }
                                                ActionPopupCardDialog(
                                                    title = "Follow up with $who",
                                                    subtitle = followUpSubtitle,
                                                    items = followUpActions,
                                                    onDismiss = { followUpActionsOpen = false },
                                                    cardTestTag = "followup_actions_modal_card",
                                                    closeTestTag = "followup_actions_modal_close",
                                                    listTestTag = "followup_actions_modal_list",
                                                    scrollbarTestTag = "followup_actions_modal_scrollbar",
                                                )
                                            }
                                            followUpVoiceNotes.forEach { note ->
                                                val isPlaying = playingVoiceNoteId == note.id
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("followup_voice_note_row_${note.id}"),
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        IconButton(
                                                            onClick = { playVoiceNoteWithFeedback(note) },
                                                            modifier = Modifier
                                                                .size(30.dp)
                                                                .testTag("followup_voice_note_play_${note.id}"),
                                                        ) {
                                                            Icon(
                                                                imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                                                contentDescription = if (isPlaying) "Stop" else "Play",
                                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                                modifier = Modifier.size(18.dp),
                                                            )
                                                        }
                                                        Text(
                                                            text = "Voice memo (${note.durationSeconds}s)",
                                                            style = TabularLabelStyle.withPhoneNumerals(),
                                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            modifier = Modifier.weight(1f),
                                                        )
                                                        IconButton(
                                                            onClick = { shareVoiceNote(note, followUp.displayName) },
                                                            modifier = Modifier
                                                                .size(30.dp)
                                                                .testTag("followup_voice_note_share_${note.id}"),
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Share,
                                                                contentDescription = "Share voice memo",
                                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                                modifier = Modifier.size(16.dp),
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = { viewModel.deleteVoiceNote(note) },
                                                            modifier = Modifier
                                                                .size(30.dp)
                                                                .testTag("followup_voice_note_delete_${note.id}"),
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.DeleteOutline,
                                                                contentDescription = "Delete voice memo",
                                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                                modifier = Modifier.size(16.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        bottomBar = {
                            if (!dialpadOpen) {
                                Column {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                                    NavigationBar(
                                        containerColor = if (isAppDarkSurface()) {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLowest
                                        },
                                    ) {
                                        PhoneTab.entries.forEach { tab ->
                                            val selected = selectedTab == tab
                                            val icon = when (tab) {
                                                PhoneTab.FAVORITES -> if (selected) Icons.Rounded.Star else Icons.Rounded.StarOutline
                                                // Filled when selected, outlined otherwise, like Favorites' star.
                                                PhoneTab.RECENTS -> if (selected) Icons.Rounded.WatchLater else Icons.Outlined.Schedule
                                                PhoneTab.CONTACTS -> if (selected) Icons.Rounded.Contacts else Icons.Outlined.Contacts
                                                PhoneTab.VOICEMAIL -> Icons.Rounded.Voicemail
                                            }
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { viewModel.selectTab(tab) },
                                                icon = { Icon(icon, contentDescription = tab.label) },
                                                label = {
                                                    Text(
                                                        text = tab.label,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                    )
                                                },
                                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase(Locale.ROOT)}"),
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        floatingActionButton = {
                            if (!dialpadOpen && searchQuery.isEmpty()) {
                                FloatingActionButton(
                                    onClick = { viewModel.openDialpad() },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.testTag("main_dialpad_fab"),
                                ) {
                                    Icon(Icons.Rounded.Dialpad, contentDescription = "Open dialpad")
                                }
                            }
                        },
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            if (searchQuery.isNotBlank()) {
                                val isPaymentSearchLocked = settings.biometricLockPaymentLedger &&
                                    BiometricHub.PAYMENT_LEDGER !in unlockedBiometricHubs
                                val isVoiceMemoSearchLocked = settings.biometricLockVoiceMemos &&
                                    BiometricHub.VOICE_MEMOS !in unlockedBiometricHubs
                                SearchResultsOverlay(
                                    query = searchQuery,
                                    matches = universalSearch.contacts.ifEmpty { searchMatches },
                                    noteMatches = searchCallNotes,
                                    universalResults = universalSearch,
                                    contacts = contacts,
                                    playingVoiceNoteId = playingVoiceNoteId,
                                    isVoiceMemosLocked = isVoiceMemoSearchLocked,
                                    isPaymentLedgerLocked = isPaymentSearchLocked,
                                    // Search rows are tapped to read them; route through the accidental-dial guard.
                                    onCallNumber = ::placeCallGuarded,
                                    onCallContact = ::callContact,
                                    onOpenContact = { selectContactForDetail(it) },
                                    onTogglePlayVoiceNote = { memo ->
                                        openProtectedHub(
                                            hub = BiometricHub.VOICE_MEMOS,
                                            isLocked = settings.biometricLockVoiceMemos,
                                            title = "Unlock Voice Memos",
                                            onAllowed = { playVoiceNoteWithFeedback(memo) },
                                        )
                                    },
                                    onUnlockVoiceMemos = {
                                        openProtectedHub(
                                            hub = BiometricHub.VOICE_MEMOS,
                                            isLocked = settings.biometricLockVoiceMemos,
                                            title = "Unlock Voice Memos",
                                            onAllowed = {},
                                        )
                                    },
                                    onOpenPaymentLedger = {
                                        openProtectedHub(
                                            hub = BiometricHub.PAYMENT_LEDGER,
                                            isLocked = settings.biometricLockPaymentLedger,
                                            title = "Unlock Payment Ledger",
                                            onAllowed = {
                                                paymentLedgerDialogPrefill = null
                                                showPaymentLedgerDialog = true
                                            },
                                        )
                                    },
                                    onExecuteQuickAction = { actionId ->
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                        viewModel.setSearchQuery("")
                                        when (actionId) {
                                            AppQuickActionId.GUEST_DIALER ->
                                                viewModel.setGuestDialerModeEnabled(true)
                                            AppQuickActionId.PAYMENT_LEDGER ->
                                                openProtectedHub(
                                                    hub = BiometricHub.PAYMENT_LEDGER,
                                                    isLocked = settings.biometricLockPaymentLedger,
                                                    title = "Unlock Payment Ledger",
                                                    onAllowed = {
                                                        paymentLedgerDialogPrefill = null
                                                        showPaymentLedgerDialog = true
                                                    },
                                                )
                                            AppQuickActionId.QUICK_SNIPPETS ->
                                                showQuickSnippetsDialog = true
                                            AppQuickActionId.CALL_QUEUE ->
                                                showCallQueueBuilderDialog = true
                                            AppQuickActionId.VOICE_MEMOS ->
                                                openProtectedHub(
                                                    hub = BiometricHub.VOICE_MEMOS,
                                                    isLocked = settings.biometricLockVoiceMemos,
                                                    title = "Unlock Voice Memos",
                                                    onAllowed = { showVoiceMemosDialog = true },
                                                )
                                            AppQuickActionId.CALL_INSIGHTS ->
                                                openProtectedHub(
                                                    hub = BiometricHub.CALL_INSIGHTS,
                                                    isLocked = settings.biometricLockCallInsights,
                                                    title = "Unlock Call Insights",
                                                    onAllowed = { viewModel.openSubDestination(SubDestination.CALL_INSIGHTS) },
                                                )
                                            AppQuickActionId.BLOCKED_NUMBERS ->
                                                viewModel.openSubDestination(SubDestination.BLOCKED_NUMBERS)
                                            AppQuickActionId.DELIVERY_PASS -> {
                                                viewModel.setDeliveryPass(enabled = true, durationMillis = 30L * 60_000L)
                                                Toast.makeText(
                                                    context,
                                                    "Delivery / Ride Pass active for 30 min",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                            AppQuickActionId.RECEIVE_UPI_QR ->
                                                showReceiveUpiQrDialog = true
                                            AppQuickActionId.HELPLINES_IVR ->
                                                showHelplinesDialog = true
                                            AppQuickActionId.LENS_SCAN ->
                                                openLensHub(forContactForm = false)
                                            AppQuickActionId.VAULT_BACKUP ->
                                                openProtectedHub(
                                                    hub = BiometricHub.VAULT_BACKUP,
                                                    isLocked = settings.biometricLockVaultBackup,
                                                    title = "Unlock Vault Backup",
                                                    onAllowed = {
                                                        viewModel.requestOpenDriveBackupHub()
                                                        viewModel.openSubDestination(SubDestination.SETTINGS)
                                                    },
                                                )
                                            AppQuickActionId.SETTINGS ->
                                                viewModel.openSubDestination(SubDestination.SETTINGS)
                                            AppQuickActionId.CALL_HISTORY ->
                                                viewModel.openSubDestination(SubDestination.CALL_HISTORY)
                                            AppQuickActionId.DAILY_DIGEST ->
                                                showDailyDigestDialog = true
                                            AppQuickActionId.SAFE_EXIT_CALL ->
                                                showSafeExitDialog = true
                                            AppQuickActionId.REPORT_GITHUB_ISSUE ->
                                                showReportIssueDialog = true
                                        }
                                    },
                                )
                            } else {
                                val tabStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                                Crossfade(
                                    targetState = selectedTab,
                                    animationSpec = tween(durationMillis = 150),
                                    label = "main_tab",
                                ) { tab ->
                                    // Each tab keeps its saved state (scroll position, expanded rows) while
                                    // another tab is shown, like the stock dialer.
                                    tabStateHolder.SaveableStateProvider(tab.name) {
                                    when (tab) {
                                        PhoneTab.FAVORITES -> FavoritesScreen(
                                            callSuggestions = favoritesSuggestions,
                                            contacts = contacts,
                                            frequentContacts = frequentContacts,
                                            onCallNumber = ::placeCallGuarded,
                                            onCallContact = ::callContact,
                                            onToggleFavorite = viewModel::toggleFavorite,
                                            onOpenContactDetail = { selectContactForDetail(it) },
                                            defaultCountryIso = defaultCountryIso,
                                            dismissedOccasionKeys = dismissedOccasionKeys,
                                            onDismissOccasion = viewModel::dismissOccasion,
                                        )

                                        PhoneTab.RECENTS -> RecentsScreen(
                                            groupedCalls = groupedCalls,
                                            onFlashCall = ::flashCall,
                                            quickResponses = settings.quickResponses,
                                            onSendBatchText = { numbers, message ->
                                                val canSend = androidx.core.content.ContextCompat.checkSelfPermission(
                                                    context,
                                                    Manifest.permission.SEND_SMS,
                                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                                if (canSend) {
                                                    sendBatchText(numbers, message)
                                                } else {
                                                    pendingBatchText = numbers to message
                                                    batchSmsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                                                }
                                            },
                                            tidiedHiddenCount = tidiedRecentsCount,
                                            showingTidied = showTidiedRecents,
                                            onToggleShowTidied = viewModel::setShowTidiedRecents,
                                            activeFilter = recentsFilter,
                                            onSelectFilter = viewModel::setRecentsFilter,
                                            onCallNumber = ::placeCallGuarded,
                                            onCallContact = ::callContact,
                                            onMessageNumber = { DialerCallController.openSms(context, it) },
                                            onEditBeforeCall = { viewModel.openDialpad(it) },
                                            onCreateContact = { num ->
                                                createContactInitialNumber = num
                                                setEditingContact(null)
                                                showCreateContactDialog = true
                                            },
                                            onBlockWithPattern = viewModel::openBlockedRulesWithPattern,
                                            onDeleteCallEntry = viewModel::deleteCallEntry,
                        onDeleteCallEntries = viewModel::deleteCallEntries,
                                            allCallLogs = callLogs,
                                            contacts = contacts,
                                            defaultCountryIso = defaultCountryIso,
                                            onAddBlockRule = viewModel::addBlockRule,
                                            onUnblockNumber = viewModel::unblockNumber,
                                            onSaveCallNote = viewModel::saveCallLogNote,
                                            onDeleteCallNote = viewModel::deleteCallLogNote,
                                            onReportSpam = viewModel::reportSpam,
                                            onMarkNotSpam = viewModel::markNotSpam,
                                            onLaunchDirectChat = { platform, number ->
                                                DirectChatHelper.launchDirectChat(context, number, platform, defaultCountryIso)
                                            },
                                            activeReminders = activeReminders,
                                            onScheduleReminder = { num, name, note, atMillis ->
                                                scheduleReminderWithPermissionCheck(num, name, note, atMillis)
                                            },
                                            onSnoozeReminder = { id -> viewModel.snoozeCallbackReminder(id) },
                                            onCompleteReminder = viewModel::completeCallbackReminder,
                                            onAddBlockRuleWithExpiry = viewModel::addBlockRule,
                                            onLaunchDirectChatWithMessage = { platform, number, message ->
                                                DirectChatHelper.launchDirectChat(
                                                    context = context,
                                                    rawNumber = number,
                                                    platform = platform,
                                                    defaultCountryIso = defaultCountryIso,
                                                    initialMessage = message,
                                                )
                                            },
                                            onGeminiScamCheck = { entry ->
                                                val prompt = GeminiPromptHelper.buildSanitizedScamCheckPrompt(
                                                    rawNumber = entry.number,
                                                    defaultCountryIso = defaultCountryIso,
                                                    spamCategory = entry.spamCategory,
                                                    spamReasons = listOfNotNull(entry.blockReasonLabel),
                                                )
                                                GeminiPromptHelper.launchGeminiPrompt(context, prompt)
                                            },
                                            onCallWithContext = { number, channel, message ->
                                                val matchedName = contacts.firstOrNull { c ->
                                                    c.phones.any { p -> PhoneNumberNormalizer.numbersMatch(p.number, number, defaultCountryIso) }
                                                }?.displayName
                                                handleCallWithContext(
                                                    number = number,
                                                    displayName = matchedName,
                                                    channel = channel,
                                                    message = message,
                                                )
                                            },
                                            isDeliveryPassActive = settings.isDeliveryPassActive(),
                                            deliveryPassRemainingMinutes = settings.deliveryPassRemainingMinutes(),
                                            onActivateDeliveryPass = { durationMs ->
                                                viewModel.setDeliveryPass(enabled = true, durationMillis = durationMs)
                                            },
                                            onCancelDeliveryPass = { viewModel.setDeliveryPass(enabled = false) },
                                            dismissedOccasionKeys = dismissedOccasionKeys,
                                            onDismissOccasion = viewModel::dismissOccasion,
                                            onSendTraiDndReport = { _, _, smsBody, simLabel ->
                                                viewModel.sendTraiDndReport(smsBody, simLabel)
                                            },
                                            voiceNotes = visibleVoiceNotes,
                                            playingVoiceNoteId = playingVoiceNoteId,
                                            isRecordingVoiceNote = isRecordingVoiceNote,
                                            recordingVoiceTargetNumber = recordingVoiceTargetNumber,
                                            recordingVoiceTargetCallLogId = recordingVoiceTargetCallLogId,
                                            recordingVoiceSeconds = recordingVoiceSeconds,
                                            onToggleRecordVoiceNoteForEntry = { entry ->
                                                handleVoiceNoteTap(
                                                    rawNumber = entry.number,
                                                    callLogId = entry.id,
                                                    callTimestampMillis = entry.timestampMillis,
                                                )
                                            },
                                            onTogglePlayVoiceNote = ::playVoiceNoteWithFeedback,
                                            onShareVoiceNote = ::shareVoiceNote,
                                            onSaveVoiceNoteToDrive = ::saveVoiceNoteToDrive,
                                            onDeleteVoiceNote = viewModel::deleteVoiceNote,
                                            onPayNumber = ::requestPayNumber,
                                            onCalendarAction = ::openCalendarForEntry,
                                            onDictateNoteForEntry = ::startDictateForEntry,
                                            onEmailCallRecap = ::emailCallRecapForEntry,
                                            starredCalls = starredCalls,
                                            onToggleStarCall = { entry -> viewModel.toggleStarCall(entry) },
                                            onRequestAutoRedial = { number, name ->
                                                autoRedialTarget = number to name
                                            },
                                            onSendMyInfo = { number, name ->
                                                sendMyInfoTarget = number to name
                                            },
                                            dismissedUnsavedNudgeKeys = dismissedUnsavedNudges,
                                            onDismissUnsavedNudge = viewModel::dismissUnsavedCallerNudge,
                                            onOpenTalkingPoints = { number, name ->
                                                talkingPointsTarget = number to name
                                            },
                                            onStartMissedCallQueue = { targets ->
                                                viewModel.startCallQueue("Missed Calls", targets)
                                            },
                                            calendarSuggestions = calendarSuggestions,
                                            onAddTalkingPoint = viewModel::addTalkingPoint,
                                            onLogNotePayment = { number, name, amountText, currencySymbol, noteText ->
                                                viewModel.addPaymentLedgerEntry(
                                                    rawNumber = number,
                                                    displayName = name,
                                                    amountRaw = amountText,
                                                    currencySymbol = currencySymbol,
                                                    note = noteText,
                                                )
                                            },
                                            defaultReminderDestination = settings.defaultReminderDestination,
                                            onScheduleReminderWithRecurrence = { number, name, note, remindAt, recurrence ->
                                                scheduleReminderWithPermissionCheck(number, name, note, remindAt, recurrence)
                                            },
                                            dueQuickAliases = dueQuickAliases,
                                            onOpenQuickAliasReview = {
                                                quickAliasReviewOnlyDue = true
                                                showQuickAliasReviewDialog = true
                                            },
                                            onOpenQuickAliasForNumber = { num -> quickAliasTargetNumber = num },
                                            onExpectCallForNumber = { num, name -> tempAllowlistTarget = num to name },
                                            missedTriageCount = missedTriageItems.size,
                                            onOpenMissedTriage = { showMissedTriageDialog = true },
                                            onPolitePing = { num -> sendPolitePing(num) },
                                            onSmartCopy = { num, name -> smartCopyTarget = num to name },
                                            onDialPrivately = ::dialPrivately,
                                        )

                                        PhoneTab.CONTACTS -> ContactsScreen(
                                            contacts = contacts,
                                            sortOrder = settings.contactSortOrder,
                                            onCreateContact = {
                                                createContactInitialNumber = ""
                                                setEditingContact(null)
                                                showCreateContactDialog = true
                                            },
                                            onOpenContactDetail = { selectContactForDetail(it) },
                                            onCallNumber = ::placeCallGuarded,
                                            onCallContact = ::callContact,
                                            contactTagsByPhoneKey = contactTags,
                                            availableTags = availableTags,
                                            selectedTagFilter = selectedTagFilter,
                                            onSelectTagFilter = viewModel::selectTagFilter,
                                            defaultCountryIso = defaultCountryIso,
                                            contactsSyncStatus = contactsSyncStatus,
                                            selectedSyncAccountName = settings.contactsSyncAccountName,
                                            selectedSyncAccountType = settings.contactsSyncAccountType,
                                            onSetContactsSyncEnabled = viewModel::setContactsSyncEnabled,
                                            onSetContactsSyncAccount = viewModel::setContactsSyncAccount,
                                            onSyncContactsNow = viewModel::syncContactsNow,
                                            onMigrateLocalContacts = viewModel::migrateLocalContactsToSynced,
                                            onRequestContactsPermission = {
                                                runCatchingLogged {
                                                    contactsSyncPermissionLauncher.launch(
                                                        arrayOf(
                                                            Manifest.permission.READ_CONTACTS,
                                                            Manifest.permission.WRITE_CONTACTS,
                                                        ),
                                                    )
                                                }
                                            },
                                        )

                                        PhoneTab.VOICEMAIL -> VoicemailScreen(
                                            voicemails = voicemails,
                                            voicemailNumber = effectiveVoicemailNumber,
                                            onCallVoicemail = {
                                                if (effectiveVoicemailNumber.isBlank()) {
                                                    Toast.makeText(context, NO_VOICEMAIL_NUMBER_HINT, Toast.LENGTH_LONG).show()
                                                } else {
                                                    placeCall(effectiveVoicemailNumber)
                                                }
                                            },
                                            onCallNumber = ::placeCall,
                                            onMarkRead = viewModel::markVoicemailRead,
                                            onDeleteVoicemail = viewModel::deleteVoicemail,
                                            onGeminiSummarizeVoicemail = { vm ->
                                                val prompt = GeminiPromptHelper.buildFollowUpDraftPrompt(
                                                    contactName = vm.senderName,
                                                    phoneNumber = vm.number,
                                                    voicemailTranscript = vm.transcription,
                                                )
                                                GeminiPromptHelper.launchGeminiPrompt(context, prompt)
                                            },
                                        )
                                    }
                                    }
                                }
                            }
                        }
                    }

                    // Slide-up Dialpad overlay
                    AnimatedVisibility(
                        visible = dialpadOpen,
                        enter = slideInVertically(initialOffsetY = { it }),
                        exit = slideOutVertically(targetOffsetY = { it }),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        val lastOutgoing = remember(callLogs) {
                            callLogs.firstOrNull { it.type == CallDirectionType.OUTGOING }?.number
                        }
                        // "Usually around now": worked out in the background each time the dialpad opens.
                        val callSuggestions by produceState(
                            initialValue = emptyList<com.myphone.dialer.domain.calllog.CallSuggestion>(),
                            callLogs,
                            defaultCountryIso,
                        ) {
                            value = withContext(Dispatchers.Default) {
                                com.myphone.dialer.domain.calllog.CallSuggestionEngine.suggest(
                                    entries = callLogs,
                                    defaultCountryIso = defaultCountryIso,
                                )
                            }
                        }
                        DialpadSheet(
                            input = dialpadInput,
                            t9Matches = t9Matches,
                            tonesEnabled = settings.dialpadTonesEnabled,
                            vibrateEnabled = settings.vibrateOnCallActions,
                            voicemailNumber = effectiveVoicemailNumber,
                            onDigitClick = viewModel::appendDialpadChar,
                            onBackspace = viewModel::backspaceDialpad,
                            onClearAll = viewModel::clearDialpad,
                            onCall = { number ->
                                placeCall(number)
                                viewModel.closeDialpad()
                            },
                            wrongNumberCheckEnabled = settings.wrongNumberCheckEnabled,
                            isKnownNumber = { typed ->
                                callLogs.any { entry ->
                                    PhoneNumberNormalizer.numbersMatch(entry.number, typed, defaultCountryIso)
                                }
                            },
                            onCreateContact = { num ->
                                createContactInitialNumber = num
                                setEditingContact(null)
                                showCreateContactDialog = true
                            },
                            onDismiss = viewModel::closeDialpad,
                            lastOutgoingNumber = lastOutgoing,
                            onPopulateInput = viewModel::setDialpadInput,
                            speedDials = speedDials,
                            callSuggestions = callSuggestions,
                            contacts = contacts,
                            onAssignSpeedDial = viewModel::assignSpeedDial,
                            onClearSpeedDial = viewModel::clearSpeedDial,
                            defaultCountryIso = defaultCountryIso,
                            onLaunchDirectChat = { platform, number ->
                                DirectChatHelper.launchDirectChat(context, number, platform, defaultCountryIso)
                            },
                            upcomingMeetingDialIn = upcomingMeetingDialIn,
                            onJoinMeetingDialIn = { meeting ->
                                placeCall(meeting.bridge.dialableString)
                                viewModel.closeDialpad()
                            },
                            onSetMorningAlarm = { hour, minute, label ->
                                WorkspaceActionsHelper.launchClockAlarm(
                                    context = context,
                                    hour = hour,
                                    minute = minute,
                                    message = label,
                                )
                            },
                            onLaunchDirectChatWithMessage = { platform, number, message ->
                                DirectChatHelper.launchDirectChat(
                                    context = context,
                                    rawNumber = number,
                                    platform = platform,
                                    defaultCountryIso = defaultCountryIso,
                                    initialMessage = message,
                                )
                            },
                            onOpenHelplines = { showHelplinesDialog = true },
                            onPayNumber = ::requestPayNumber,
                            onRequestAutoRedial = { num ->
                                viewModel.closeDialpad()
                                autoRedialTarget = num to ""
                            },
                            onScheduleCallback = { num, label ->
                                viewModel.closeDialpad()
                                viewModel.presentCallLaterPrompt(
                                    phoneNumber = num,
                                    displayName = label,
                                )
                            },
                            onDialPrivately = { num ->
                                viewModel.closeDialpad()
                                dialPrivately(num)
                            },
                            onSmartCopy = { num ->
                                smartCopyTarget = num to ""
                            },
                        )
                    }
                }
            }
        }
    }

        pendingAccidentalDialUndo?.let { pendingUndo ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .fillMaxWidth()
                    .testTag("accidental_dial_undo_bar"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Calling ${pendingUndo.callerLabel} in 2s…",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { pendingAccidentalDialUndo = null },
                        modifier = Modifier.testTag("accidental_dial_undo_cancel"),
                    ) {
                        Text("Cancel", color = MaterialTheme.colorScheme.inversePrimary)
                    }
                    TextButton(
                        onClick = {
                            pendingAccidentalDialUndo = null
                            placeCall(pendingUndo.phoneNumber)
                        },
                        modifier = Modifier.testTag("accidental_dial_undo_call_now"),
                    ) {
                        Text("Call now", color = MaterialTheme.colorScheme.inversePrimary)
                    }
                }
            }
        }
    }

    selectedContactForDetail?.let { contact ->
        val freshContact = contacts.firstOrNull { it.id == contact.id } ?: contact
        val isContactVoiceMemosLocked = settings.biometricLockVoiceMemos &&
            BiometricHub.VOICE_MEMOS !in unlockedBiometricHubs
        val isContactPaymentsLocked = settings.biometricLockPaymentLedger &&
            BiometricHub.PAYMENT_LEDGER !in unlockedBiometricHubs
        val contactCalls = remember(callLogs, freshContact, defaultCountryIso) {
            callLogs.filter { call ->
                freshContact.phones.any { phone ->
                    PhoneNumberNormalizer.numbersMatch(call.number, phone.number, defaultCountryIso)
                }
            }
        }
        // Worked out when the contact or the rules change, not on every redraw (it asks Android's
        // blocked-number list for each number).
        val isBlocked = remember(freshContact, blockRules) {
            freshContact.phones.any { viewModel.isExactNumberBlocked(it.number) }
        }
        val contactShortcuts = remember(ivrShortcuts, freshContact, defaultCountryIso) {
            ivrShortcuts.filter { shortcut ->
                freshContact.phones.any { phone ->
                    PhoneNumberNormalizer.numbersMatch(shortcut.phoneNumber, phone.number, defaultCountryIso)
                }
            }
        }
        val availableSimOptions = remember(freshContact.id) {
            viewModel.getAvailableSimOptions()
        }
        val preferredSimLabel = remember(preferredSims, freshContact, defaultCountryIso) {
            freshContact.phones.firstNotNullOfOrNull { phone ->
                val key = PhoneNumberNormalizer.normalizeLookupKey(phone.number, defaultCountryIso)
                preferredSims[key]?.simLabel ?: preferredSims.values.firstOrNull {
                    PhoneNumberNormalizer.numbersMatch(it.phoneNumber, phone.number, defaultCountryIso)
                }?.simLabel
            }
        }

        val contactSpamAssessment = remember(spamReputations, freshContact.primaryNumber) {
            if (freshContact.primaryNumber.isBlank()) null
            else viewModel.assessSpamForNumber(freshContact.primaryNumber, isSavedContact = true)
        }
        val contactNotes = remember(callNotes, freshContact, defaultCountryIso) {
            callNotes.filter { note ->
                freshContact.phones.any { phone ->
                    PhoneNumberNormalizer.numbersMatch(phone.number, note.phoneNumber, defaultCountryIso)
                }
            }
        }
        val matchedMeetingTitle = remember(todayCalendarEvents, freshContact) {
            CalendarRepository.findMatchingCallerEvent(
                events = todayCalendarEvents,
                callerName = freshContact.displayName,
                callerNumber = freshContact.primaryNumber,
                callerEmail = freshContact.email,
            )?.title
        }
        val contactUpiId = remember(contactUpis, freshContact, defaultCountryIso) {
            viewModel.getUpiIdForContact(freshContact).orEmpty()
        }
        val resolvedContactTags = remember(contactTags, freshContact, defaultCountryIso) {
            viewModel.getTagsForContact(freshContact)
        }
        val contactVoiceNotes = remember(voiceNotes, freshContact, defaultCountryIso, isContactVoiceMemosLocked) {
            if (isContactVoiceMemosLocked) {
                emptyList()
            } else {
                voiceNotes.filter { note ->
                    freshContact.phones.any { phone ->
                        PhoneNumberNormalizer.numbersMatch(note.normalizedNumber, phone.number, defaultCountryIso)
                    }
                }
            }
        }

        ContactDetailSheet(
            contact = freshContact,
            recentCalls = contactCalls,
            isBlocked = isBlocked,
            onDismiss = { selectContactForDetail(null) },
            onToggleFavorite = { viewModel.toggleFavorite(freshContact) },
            onCallNumber = { num ->
                selectContactForDetail(null)
                placeCall(num)
            },
            onMessageNumber = { num -> DialerCallController.openSms(context, num) },
            onEdit = {
                setEditingContact(freshContact)
                createContactInitialNumber = freshContact.primaryNumber
                selectContactForDetail(null)
                showCreateContactDialog = true
            },
            onBlockOrUnblock = {
                val phones = freshContact.phones.map { it.number.trim() }.filter { it.isNotEmpty() }.distinct()
                if (isBlocked) {
                    phones.forEach { viewModel.unblockNumber(it) }
                } else {
                    phones.forEach { viewModel.addBlockRule(it, freshContact.displayName) }
                }
            },
            onDelete = {
                viewModel.deleteContact(freshContact)
                selectContactForDetail(null)
            },
            // The default number is stored on the Android contact; on-device-only contacts have one number.
            onSetDefaultNumber = if (freshContact.isLocalOnly) {
                null
            } else {
                { phone -> saveDefaultNumber(freshContact, phone, callAfter = false) }
            },
            onClearDefaultNumber = if (freshContact.isLocalOnly) null else { { clearDefaultNumber(freshContact) } },
            ivrShortcuts = contactShortcuts,
            onSaveIvrShortcut = viewModel::saveIvrShortcut,
            onDeleteIvrShortcut = viewModel::deleteIvrShortcut,
            onSaveCallNote = viewModel::saveCallLogNote,
            onDeleteCallNote = viewModel::deleteCallLogNote,
            availableSimOptions = availableSimOptions,
            preferredSimLabel = preferredSimLabel,
            onSelectPreferredSim = { option ->
                viewModel.setPreferredSimForContact(freshContact, option)
            },
            spamAssessment = contactSpamAssessment,
            onReportSpam = viewModel::reportSpam,
            onMarkNotSpam = viewModel::markNotSpam,
            onScheduleReminder = { num, name, note, atMillis ->
                scheduleReminderWithPermissionCheck(num, name, note, atMillis)
            },
            onScheduleReminderWithRecurrence = { num, name, note, atMillis, recurrence ->
                scheduleReminderWithPermissionCheck(num, name, note, atMillis, recurrence)
            },
            contactCallNotes = contactNotes,
            onAddGoogleTask = { c ->
                val latest = contactCalls.firstOrNull { !it.note.isNullOrBlank() }?.note
                    ?: contactNotes.firstOrNull { it.noteText.isNotBlank() }?.noteText.orEmpty()
                WorkspaceActionsHelper.launchGoogleTasks(
                    context = context,
                    title = "Follow up with ${c.displayName}",
                    notes = latest,
                )
            },
            onSaveGoogleKeep = { c ->
                val latest = contactCalls.firstOrNull { !it.note.isNullOrBlank() }?.note
                    ?: contactNotes.firstOrNull { it.noteText.isNotBlank() }?.noteText.orEmpty()
                WorkspaceActionsHelper.launchGoogleKeep(
                    context = context,
                    subject = "Call note: ${c.displayName}",
                    body = latest.ifBlank { "Follow up with ${c.displayName} (${c.primaryNumber})" },
                )
            },
            onExportDossierDocs = { c, markdown ->
                DocumentShareHelper.launchOpenInDocs(
                    context = context,
                    fileName = CallDossierFormatter.suggestedMarkdownFileName(c),
                    content = markdown,
                    title = "Contact Call Dossier: ${c.displayName}",
                )
            },
            onSaveDossierMarkdownToUri = { uri, markdown ->
                viewModel.exportTextToUri(uri, markdown)
            },
            onNavigateAddress = { addr ->
                WorkspaceActionsHelper.launchMapsNavigation(context, addr)
            },
            onFollowUpEmail = { c, note ->
                WorkspaceActionsHelper.launchCallRecapEmail(
                    context = context,
                    email = c.email,
                    callerLabel = c.displayName,
                    phoneNumber = c.primaryNumber,
                    latestNote = note,
                    voiceNote = contactVoiceNotes.firstOrNull(),
                    callTimestampMillis = contactCalls.firstOrNull()?.timestampMillis,
                    durationSeconds = contactCalls.firstOrNull()?.durationSeconds,
                    simLabel = contactCalls.firstOrNull()?.simLabel,
                )
            },
            onPayNumber = { number ->
                requestPayNumber(
                    rawNumber = number,
                    payeeName = freshContact.displayName.takeIf { it.isNotBlank() },
                )
            },
            defaultCountryIso = defaultCountryIso,
            upcomingMeetingTitle = matchedMeetingTitle,
            onWhatsAppCall = { c ->
                WhatsAppIntegrationHelper.launchWhatsAppCall(
                    context = context,
                    rawNumber = c.primaryNumber,
                    contactId = if (c.isLocalOnly) null else c.id,
                    defaultCountryIso = defaultCountryIso,
                    contactName = c.displayName,
                )
            },
            onShareVCard = { c ->
                DocumentShareHelper.launchShareVCard(context, c)
            },
            onGeminiDraftFollowUp = { c ->
                val notesList = buildList {
                    if (c.notes.isNotBlank()) add(c.notes)
                    contactNotes.map { it.noteText.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                    contactCalls.mapNotNull { it.note?.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                }.distinct()
                val dossier = CallDossierFormatter.formatMarkdown(c, contactCalls, contactNotes)
                val prompt = GeminiPromptHelper.buildFollowUpDraftPrompt(
                    contactName = c.displayName,
                    phoneNumber = c.primaryNumber,
                    callNotes = notesList,
                    dossierSummary = dossier.take(800),
                )
                GeminiPromptHelper.launchGeminiPrompt(context, prompt)
            },
            onGeminiPrepCall = { c ->
                val pinned = buildList {
                    if (c.notes.isNotBlank()) add(c.notes)
                    contactNotes.map { it.noteText.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                }.distinct()
                val lastCall = contactCalls.firstOrNull()?.let {
                    "${it.type.name.lowercase().replaceFirstChar { ch -> ch.uppercase() }} (${PhoneDisplayFormatter.formatDuration(it.durationSeconds)})"
                }
                val prompt = GeminiPromptHelper.buildPreCallPrepPrompt(
                    contactName = c.displayName,
                    phoneNumber = c.primaryNumber,
                    pinnedNotes = pinned,
                    lastCallSummary = lastCall,
                    upcomingMeetingTitle = matchedMeetingTitle,
                )
                GeminiPromptHelper.launchGeminiPrompt(context, prompt)
            },
            onSetMorningAlarm = { hour, minute, label ->
                WorkspaceActionsHelper.launchClockAlarm(
                    context = context,
                    hour = hour,
                    minute = minute,
                    message = label,
                )
            },
            contactUpiId = contactUpiId,
            onSaveContactUpiId = { upi ->
                if (freshContact.primaryNumber.isNotBlank()) {
                    viewModel.saveContactUpiId(freshContact.primaryNumber, upi)
                }
            },
            onCallWithContext = { c, channel, message ->
                selectContactForDetail(null)
                handleCallWithContext(
                    number = c.primaryNumber,
                    displayName = c.displayName,
                    channel = channel,
                    message = message,
                )
            },
            contactTags = resolvedContactTags,
            availableTags = availableTags,
            onToggleTag = { tag ->
                if (freshContact.primaryNumber.isNotBlank()) {
                    viewModel.toggleContactTag(freshContact.primaryNumber, tag)
                }
            },
            onAddCustomTag = { tag ->
                if (freshContact.primaryNumber.isNotBlank()) {
                    viewModel.addCustomContactTag(freshContact.primaryNumber, tag)
                }
            },
            voiceNotes = contactVoiceNotes,
            playingVoiceNoteId = playingVoiceNoteId,
            isRecordingVoiceNote = isRecordingVoiceNote &&
                (recordingVoiceTargetCallLogId == VoiceNotesRepository.CONTACT_SCOPED_CALL_LOG_ID ||
                    recordingVoiceTargetCallLogId == null) &&
                (recordingVoiceTargetNumber == null ||
                    freshContact.phones.any { p ->
                        PhoneNumberNormalizer.numbersMatch(p.number, recordingVoiceTargetNumber, defaultCountryIso)
                    }),
            recordingVoiceSeconds = recordingVoiceSeconds,
            onStartStopVoiceNote = {
                handleVoiceNoteTap(
                    rawNumber = freshContact.primaryNumber,
                    callLogId = VoiceNotesRepository.CONTACT_SCOPED_CALL_LOG_ID,
                )
            },
            onTogglePlayVoiceNote = ::playVoiceNoteWithFeedback,
            onShareVoiceNote = { note -> shareVoiceNote(note, freshContact.displayName) },
            onSaveVoiceNoteToDrive = { note -> saveVoiceNoteToDrive(note, freshContact.displayName) },
            onDeleteVoiceNote = viewModel::deleteVoiceNote,
            onSendMapPin = { c, pinText ->
                if (c.primaryNumber.isNotBlank()) {
                    DirectChatHelper.launchDirectChat(
                        context = context,
                        rawNumber = c.primaryNumber,
                        platform = DirectChatPlatform.WHATSAPP,
                        defaultCountryIso = defaultCountryIso,
                        initialMessage = pinText,
                    )
                }
            },
            onSendMyInfo = { c ->
                sendMyInfoTarget = c.primaryNumber to c.displayName
            },
            contactPayments = remember(paymentLedger, freshContact, defaultCountryIso, isContactPaymentsLocked) {
                if (isContactPaymentsLocked) {
                    emptyList()
                } else {
                    paymentLedger.filter { pay ->
                        freshContact.phones.any { p ->
                            PhoneNumberNormalizer.numbersMatch(pay.phoneKey, p.number, defaultCountryIso) ||
                                PhoneNumberNormalizer.numbersMatch(pay.rawNumber, p.number, defaultCountryIso)
                        }
                    }
                }
            },
            onOpenContactPayments = { c ->
                openProtectedHub(
                    hub = BiometricHub.PAYMENT_LEDGER,
                    isLocked = settings.biometricLockPaymentLedger,
                    title = "Unlock Payment Ledger",
                    onAllowed = {
                        paymentLedgerDialogPrefill = c.displayName to c.primaryNumber
                        showPaymentLedgerDialog = true
                    },
                )
            },
            talkingPointsCount = remember(talkingPoints, freshContact, defaultCountryIso) {
                talkingPoints.count { tp ->
                    !tp.checked && freshContact.phones.any { p ->
                        PhoneNumberNormalizer.numbersMatch(tp.phoneKey, p.number, defaultCountryIso)
                    }
                }
            },
            onOpenTalkingPoints = { c ->
                talkingPointsTarget = c.primaryNumber to c.displayName
            },
            onOpenCallPrefs = { c ->
                contactCallPrefsTarget = c.primaryNumber to c.displayName
            },
            calendarSuggestions = calendarSuggestions,
            onAddTalkingPoint = { text ->
                if (freshContact.primaryNumber.isNotBlank()) {
                    viewModel.addTalkingPoint(freshContact.primaryNumber, text)
                }
            },
            relationshipTimeline = remember(
                freshContact,
                callLogs,
                callNotes,
                voiceNotes,
                talkingPoints,
                paymentLedger,
                activeReminders,
                defaultCountryIso,
                isContactVoiceMemosLocked,
                isContactPaymentsLocked,
            ) {
                ContactRelationshipTimelineBuilder.build(
                    contact = freshContact,
                    callLogs = callLogs,
                    callNotes = callNotes,
                    voiceMemos = if (isContactVoiceMemosLocked) emptyList() else voiceNotes,
                    talkingPoints = talkingPoints,
                    payments = if (isContactPaymentsLocked) emptyList() else paymentLedger,
                    reminders = activeReminders,
                    defaultCountryIso = defaultCountryIso,
                )
            },
            defaultReminderDestination = settings.defaultReminderDestination,
            onPolitePing = { c ->
                selectContactForDetail(null)
                sendPolitePing(c.primaryNumber)
            },
            onSmartCopy = { c ->
                smartCopyTarget = c.primaryNumber to c.displayName
            },
        )
    }

    val editingContact = editingContactState ?: editingContactKey?.let { key ->
        contacts.firstOrNull { (if (it.isLocalOnly) "L:" else "S:") + it.id == key }
    }
    // While a restored edit's contact is still loading, wait rather than show an empty "Create" form.
    if (showCreateContactDialog && (editingContactKey == null || editingContact != null)) {
        val initialUpi = remember(editingContact, contactUpis) {
            editingContact?.let { viewModel.getUpiIdForContact(it) }.orEmpty()
        }
        CreateEditContactDialog(
            initialNumber = createContactInitialNumber,
            existingContact = editingContact,
            onDismiss = {
                showCreateContactDialog = false
                setEditingContact(null)
                createContactScannedCard = null
            },
            onSave = { name, phone, label, isFav, email ->
                viewModel.saveContact(
                    displayName = name,
                    phoneNumber = phone,
                    numberType = label,
                    isFavorite = isFav,
                    email = email,
                    existing = editingContact,
                )
                showCreateContactDialog = false
                setEditingContact(null)
                createContactScannedCard = null
            },
            onSaveWithExpiry = { name, phone, label, isFav, email, expiresAtMillis ->
                viewModel.saveContact(
                    displayName = name,
                    phoneNumber = phone,
                    numberType = label,
                    isFavorite = isFav,
                    email = email,
                    existing = editingContact,
                    expiresAtMillis = expiresAtMillis,
                )
                showCreateContactDialog = false
                setEditingContact(null)
                createContactScannedCard = null
            },
            onScanWithLens = { openLensHub(forContactForm = true) },
            initialUpiId = initialUpi,
            onSaveWithUpi = { name, phone, label, isFav, email, upiId, expiresAtMillis ->
                viewModel.saveContactWithUpi(
                    displayName = name,
                    phoneNumber = phone,
                    numberType = label,
                    isFavorite = isFav,
                    email = email,
                    existing = editingContact,
                    expiresAtMillis = expiresAtMillis,
                    upiId = upiId,
                )
                showCreateContactDialog = false
                setEditingContact(null)
                createContactScannedCard = null
            },
            scannedCard = createContactScannedCard,
            onSaveWithOccasions = { name, phone, label, isFav, email, upiId, expiresAtMillis, birthday, anniversary ->
                viewModel.saveContactWithUpi(
                    displayName = name,
                    phoneNumber = phone,
                    numberType = label,
                    isFavorite = isFav,
                    email = email,
                    existing = editingContact,
                    expiresAtMillis = expiresAtMillis,
                    upiId = upiId,
                    birthday = birthday,
                    anniversary = anniversary,
                )
                showCreateContactDialog = false
                setEditingContact(null)
                createContactScannedCard = null
            },
            onSaveFull = { name, phone, label, isFav, email, upiId, expiresAtMillis, birthday, anniversary, postalAddress, notes ->
                viewModel.saveContactWithUpi(
                    displayName = name,
                    phoneNumber = phone,
                    numberType = label,
                    isFavorite = isFav,
                    email = email,
                    notes = notes,
                    existing = editingContact,
                    expiresAtMillis = expiresAtMillis,
                    postalAddress = postalAddress,
                    upiId = upiId,
                    birthday = birthday,
                    anniversary = anniversary,
                )
                showCreateContactDialog = false
                setEditingContact(null)
                createContactScannedCard = null
            },
        )
    }

    pendingSharedContact?.let { sharedCard ->
        SharedContactImportDialog(
            initialCard = sharedCard,
            defaultCountryIso = defaultCountryIso,
            onDismiss = viewModel::dismissSharedContactImport,
            onSave = { name, phone, email, address, notes, expiresAtMillis ->
                viewModel.saveContact(
                    displayName = name,
                    phoneNumber = phone,
                    email = email,
                    notes = notes,
                    expiresAtMillis = expiresAtMillis,
                    postalAddress = address,
                )
                viewModel.dismissSharedContactImport()
            },
            onDial = { number ->
                viewModel.dismissSharedContactImport()
                placeCall(number)
            },
            onWhatsApp = { number ->
                viewModel.dismissSharedContactImport()
                DirectChatHelper.launchWhatsAppWithMessage(
                    context = context,
                    rawNumber = number,
                    message = "",
                    defaultCountryIso = defaultCountryIso,
                )
            },
            onSaveWithUpi = { name, phone, email, address, notes, upiId, expiresAtMillis ->
                viewModel.saveContactWithUpi(
                    displayName = name,
                    phoneNumber = phone,
                    email = email,
                    notes = notes,
                    expiresAtMillis = expiresAtMillis,
                    postalAddress = address,
                    upiId = upiId,
                )
                viewModel.dismissSharedContactImport()
            },
            onPayUpi = { upiId, phone, name ->
                viewModel.dismissSharedContactImport()
                triggerPayUpi(upiId, phone, name)
            },
            onCallLater = { phone, name, notes ->
                viewModel.dismissSharedContactImport()
                viewModel.presentCallLaterPrompt(
                    phoneNumber = phone,
                    displayName = name,
                    initialNote = notes,
                )
            },
        )
    }

    if (showLensHubDialog) {
        val detectedClipCard = remember(showLensHubDialog, currentClipboardText) {
            currentClipboardText.takeIf { it.isNotBlank() }?.let { raw ->
                BusinessCardOcrParser.parseSharedPayload(raw)?.takeIf { card ->
                    card.primaryPhone.isNotBlank() ||
                        card.upiId.isNotBlank() ||
                        card.email.isNotBlank() ||
                        raw.contains("BEGIN:VCARD", ignoreCase = true)
                }
            }
        }
        GoogleLensScanDialog(
            detectedClipCard = detectedClipCard,
            forContactForm = lensForContactForm,
            onDismiss = { showLensHubDialog = false },
            onOpenLiveLens = {
                armLensReturnSession()
                if (!GoogleLensHelper.launchGoogleLens(context)) {
                    awaitingLensClipboardReturn = false
                }
            },
            onPickImageForLens = {
                armLensReturnSession()
                val launched = runCatchingLogged {
                    lensPickImageLauncher.launch("image/*")
                    true
                }.getOrDefault(false)
                if (!launched) {
                    awaitingLensClipboardReturn = false
                }
            },
            onTakePhotoForLens = {
                val captureUri = GoogleLensHelper.createCameraCaptureUri(context)
                if (captureUri != null) {
                    pendingCameraScanUri = captureUri
                    armLensReturnSession()
                    val launched = runCatchingLogged {
                        lensTakePictureLauncher.launch(captureUri)
                        true
                    }.getOrDefault(false)
                    if (!launched) {
                        pendingCameraScanUri = null
                        awaitingLensClipboardReturn = false
                    }
                } else {
                    armLensReturnSession()
                    if (!GoogleLensHelper.launchGoogleLens(context)) {
                        awaitingLensClipboardReturn = false
                    }
                }
            },
            onImportParsedCard = { parsed -> deliverScannedCard(parsed) },
            onQuickDial = { number ->
                showLensHubDialog = false
                placeCall(number)
            },
            onQuickPayUpi = { upiId, phone, name ->
                showLensHubDialog = false
                triggerPayUpi(upiId, phone, name)
            },
        )
    }

    pendingUpiPicker?.let { request ->
        UpiAppPickerDialog(
            request = request,
            onDismiss = { pendingUpiPicker = null },
            onSelectApp = { target ->
                pendingUpiPicker = null
                PaymentLaunchHelper.launchUpiAppNormally(
                    context = context,
                    target = target,
                    copiedText = request.copiedText,
                )
            },
            onLogPayment = { amount, note, appLabel ->
                viewModel.addPaymentLedgerEntry(
                    rawNumber = request.payeePhone?.takeIf { it.isNotBlank() } ?: request.copiedText,
                    displayName = request.payeeName.orEmpty(),
                    amountRaw = amount,
                    note = note,
                    upiAppLabel = appLabel,
                )
            },
        )
    }

    autoRedialTarget?.let { (number, name) ->
        AutoRedialDialog(
            targetNumber = number,
            displayName = name,
            onDismiss = { autoRedialTarget = null },
            onStart = { maxAttempts, intervalSeconds, autoSpeaker ->
                autoRedialTarget = null
                viewModel.startAutoRedial(
                    rawNumber = number,
                    displayName = name,
                    maxAttempts = maxAttempts,
                    intervalSeconds = intervalSeconds,
                    autoSpeakerOnConnect = autoSpeaker,
                )
            },
        )
    }

    sendMyInfoTarget?.let { (number, label) ->
        SendMyInfoDialog(
            recipientLabel = label,
            recipientNumber = number,
            settings = settings,
            onDismiss = { sendMyInfoTarget = null },
            onSendWhatsApp = { text ->
                if (number.isNotBlank()) {
                    DirectChatHelper.launchWhatsAppWithMessage(
                        context = context,
                        rawNumber = number,
                        message = text,
                        defaultCountryIso = defaultCountryIso,
                    )
                }
            },
            onSendSms = { text ->
                if (number.isNotBlank()) {
                    DirectChatHelper.launchDirectChat(
                        context = context,
                        rawNumber = number,
                        platform = DirectChatPlatform.SMS,
                        defaultCountryIso = defaultCountryIso,
                        initialMessage = text,
                    )
                }
            },
            onCopy = { text ->
                val cm = context.getSystemService(ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("My Card", text))
            },
            onOpenMyCardEditor = { showMyCardEditorDialog = true },
        )
    }

    if (showMyCardEditorDialog) {
        MyCardEditDialog(
            settings = settings,
            onDismiss = { showMyCardEditorDialog = false },
            onSave = viewModel::saveMyCard,
        )
    }

    if (showPaymentLedgerDialog) {
        val prefill = paymentLedgerDialogPrefill
        val filteredEntries = remember(paymentLedger, prefill, defaultCountryIso) {
            if (prefill == null || prefill.second.isBlank()) {
                paymentLedger
            } else {
                paymentLedger.filter { pay ->
                    PhoneNumberNormalizer.numbersMatch(pay.phoneKey, prefill.second, defaultCountryIso) ||
                        PhoneNumberNormalizer.numbersMatch(pay.rawNumber, prefill.second, defaultCountryIso)
                }
            }
        }
        PaymentLedgerDialog(
            secureWindow = settings.biometricLockPaymentLedger,
            entries = filteredEntries,
            prefillPayeeName = prefill?.first.orEmpty(),
            prefillPhone = prefill?.second.orEmpty(),
            onDismiss = {
                showPaymentLedgerDialog = false
                paymentLedgerDialogPrefill = null
            },
            onAddPayment = { payee, phone, amount, note ->
                viewModel.addPaymentLedgerEntry(
                    rawNumber = phone,
                    displayName = payee,
                    amountRaw = amount,
                    note = note,
                )
            },
            onDeletePayment = viewModel::deletePaymentLedgerEntry,
            onExportCsv = { list ->
                val csv = PaymentLedgerRepository.exportToCsv(list)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_SUBJECT, "MyPhone Vendor Payment Ledger")
                    putExtra(Intent.EXTRA_TEXT, csv)
                }
                runCatchingLogged {
                    context.startActivity(Intent.createChooser(shareIntent, "Export Payment Ledger CSV"))
                }
            },
        )
    }

    if (showDailyDigestDialog) {
        val digestSummary = remember(callLogs, talkingPoints, activeReminders, defaultCountryIso) {
            viewModel.evaluateDailyDigestNow()
        }
        DailyDigestPreviewDialog(
            summary = digestSummary,
            digestEnabled = settings.dailyDigestEnabled,
            digestHour = settings.dailyDigestHour,
            digestMinute = settings.dailyDigestMinute,
            onStartCallQueue = {
                val started = viewModel.startDailyDigestCallQueue()
                showDailyDigestDialog = false
                if (started) {
                    viewModel.closeSubDestination()
                    viewModel.selectTab(PhoneTab.RECENTS)
                    Toast.makeText(context, "Daily Follow-Up Call Queue started", Toast.LENGTH_SHORT).show()
                }
            },
            onSendTestNotification = {
                val sent = DailyDigestScheduler.showDigestNotificationIfNeeded(context, digestSummary)
                Toast.makeText(
                    context,
                    if (sent) "Digest notification sent" else "No pending items to notify",
                    Toast.LENGTH_SHORT,
                ).show()
            },
            onOpenSettings = {
                showDailyDigestDialog = false
                viewModel.openSubDestination(SubDestination.SETTINGS)
            },
            onDismiss = { showDailyDigestDialog = false },
        )
    }

    if (showSafeExitDialog) {
        var armedSchedule by remember(showSafeExitDialog) {
            mutableStateOf(viewModel.getScheduledSafeExitCall())
        }
        SafeExitCallDialog(
            defaultCallerName = settings.safeExitCallerName,
            defaultDelaySeconds = settings.safeExitDelaySeconds,
            activeSchedule = armedSchedule,
            onSchedule = { name, subtitle, delaySec ->
                viewModel.setSafeExitDefaults(callerName = name, delaySeconds = delaySec)
                val scheduled = viewModel.scheduleSafeExitCall(name, subtitle, delaySec)
                armedSchedule = scheduled
                showSafeExitDialog = false
            showReportIssueDialog = false
                Toast.makeText(
                    context,
                    if (scheduled != null) "Safe Exit call from $name armed in ${delaySec}s"
                    else "Unable to schedule Safe Exit call",
                    Toast.LENGTH_SHORT,
                ).show()
            },
            onRingNow = { name, subtitle ->
                viewModel.setSafeExitDefaults(callerName = name)
                showSafeExitDialog = false
            showReportIssueDialog = false
                SafeExitCallScheduler.launchFakeIncomingCall(context, name, subtitle)
            },
            onCancelScheduled = {
                viewModel.cancelSafeExitCall()
                armedSchedule = null
                Toast.makeText(context, "Safe Exit call cancelled", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showSafeExitDialog = false },
        )
    }

    if (showQuickSnippetsDialog) {
        QuickSnippetsDialog(
            snippets = quickSnippets,
            onDismiss = { showQuickSnippetsDialog = false },
            onAddSnippet = { label, value, sensitive ->
                viewModel.addQuickSnippet(label, value, sensitive)
            },
            onDeleteSnippet = viewModel::deleteQuickSnippet,
        )
    }

    talkingPointsTarget?.let { (number, label) ->
        val filteredPoints = remember(talkingPoints, number, defaultCountryIso) {
            talkingPoints.filter {
                PhoneNumberNormalizer.numbersMatch(it.phoneKey, number, defaultCountryIso)
            }
        }
        TalkingPointsDialog(
            targetLabel = label.ifBlank { number },
            items = filteredPoints,
            onDismiss = { talkingPointsTarget = null },
            onAddItem = { text -> viewModel.addTalkingPoint(number, text) },
            onToggleChecked = viewModel::setTalkingPointChecked,
            onDeleteItem = viewModel::deleteTalkingPoint,
        )
    }

    contactCallPrefsTarget?.let { (number, label) ->
        val currentPref = remember(contactCallPrefs, number, defaultCountryIso) {
            contactCallPrefs.firstOrNull { pref ->
                pref.targetKey.startsWith(com.myphone.dialer.data.ContactCallPrefsRepository.PREFIX_NUM) &&
                    PhoneNumberNormalizer.numbersMatch(
                        pref.targetKey.removePrefix(com.myphone.dialer.data.ContactCallPrefsRepository.PREFIX_NUM),
                        number,
                        defaultCountryIso,
                    )
            }
        }
        ContactCallPrefsDialog(
            contactLabel = label.ifBlank { number },
            currentPref = currentPref,
            onDismiss = { contactCallPrefsTarget = null },
            onSave = { startMuted, pattern, ringtoneUri ->
                viewModel.saveContactCallPref(
                    rawNumber = number,
                    startMuted = startMuted,
                    vibrationPattern = pattern,
                    ringtoneUri = ringtoneUri,
                )
            },
        )
    }

    if (showCallQueueBuilderDialog) {
        val missedTargets = remember(callLogs) {
            callLogs
                .filter { it.type == CallDirectionType.MISSED && it.number.isNotBlank() }
                .map { it.number to (it.cachedName?.takeIf { n -> n.isNotBlank() } ?: it.number) }
                .distinctBy { it.first.filter { ch -> ch.isDigit() }.takeLast(10) }
                .take(15)
        }
        CallQueueBuilderDialog(
            missedTargets = missedTargets,
            availableTags = availableTags,
            contacts = contacts,
            onResolveTagTargets = { tag ->
                contacts.filter { c ->
                    c.phones.any { p ->
                        val key = PhoneNumberNormalizer.normalizeLookupKey(p.number, defaultCountryIso)
                        contactTags[key]?.any { it.equals(tag, ignoreCase = true) } == true
                    }
                }.map { it.primaryNumber to it.displayName }
            },
            onStartQueue = { title, targets ->
                viewModel.startCallQueue(title, targets)
            },
            onDismiss = { showCallQueueBuilderDialog = false },
        )
    }

    deviceInfoDialogMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { deviceInfoDialogMessage = null },
            title = { Text("Device code") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { deviceInfoDialogMessage = null }) { Text("OK") }
            },
        )
    }

    if (showReceiveUpiQrDialog) {
        ReceiveUpiQrDialog(
            personalUpiId = settings.personalUpiId,
            personalUpiName = settings.personalUpiName,
            onDismiss = { showReceiveUpiQrDialog = false },
            onConfigurePersonalUpi = viewModel::setPersonalUpi,
        )
    }

    if (showHelplinesDialog) {
        HelplineIvrDialog(
            shortcuts = ivrShortcuts,
            contacts = contacts,
            defaultCountryIso = defaultCountryIso,
            onDismiss = { showHelplinesDialog = false },
            onDialHelpline = { dialString ->
                showHelplinesDialog = false
                placeCall(dialString)
            },
            onAddHelplineShortcut = { phone, label, dtmf ->
                viewModel.saveIvrShortcut(phone, label, dtmf)
            },
        )
    }

    if (showVoiceMemosDialog) {
        VoiceMemosDialog(
            secureWindow = settings.biometricLockVoiceMemos,
            voiceNotes = voiceNotes,
            contacts = contacts,
            playingVoiceNoteId = playingVoiceNoteId,
            defaultCountryIso = defaultCountryIso,
            onDismiss = { showVoiceMemosDialog = false },
            onTogglePlayVoiceNote = ::playVoiceNoteWithFeedback,
            onShareVoiceNote = ::shareVoiceNote,
            onCallNumber = ::placeCall,
            onDeleteVoiceNote = viewModel::deleteVoiceNote,
            onSaveToDrive = ::saveVoiceNoteToDrive,
            onPinHubToHome = { AppShortcutsPublisher.pinVoiceMemosHubToHomeScreen(context) },
        )
    }

    pendingCalendarAction?.let { calRequest ->
        CallCalendarActionDialog(
            request = calRequest,
            onDismiss = { pendingCalendarAction = null },
            onScheduleFollowUp = {
                val intent = WorkspaceActionsHelper.buildScheduleFollowUpCalendarIntent(
                    callerLabel = calRequest.callerLabel,
                    phoneNumber = calRequest.phoneNumber,
                    email = calRequest.email,
                    latestNote = calRequest.latestNote,
                )
                WorkspaceActionsHelper.launchCalendarInsert(context, intent)
            },
            onLogCallTimeBlock = {
                val intent = WorkspaceActionsHelper.buildLogCallCalendarIntent(
                    callerLabel = calRequest.callerLabel,
                    phoneNumber = calRequest.phoneNumber,
                    directionLabel = calRequest.directionLabel,
                    callStartMillis = calRequest.callStartMillis,
                    durationSeconds = calRequest.durationSeconds,
                    simLabel = calRequest.simLabel,
                    latestNote = calRequest.latestNote,
                )
                WorkspaceActionsHelper.launchCalendarInsert(context, intent)
            },
        )
    }

    dueReminderAlert?.let { reminder ->
        val who = reminder.displayName.takeIf { it.isNotBlank() }
            ?: PhoneDisplayFormatter.formatNumberForDisplay(reminder.phoneNumber)
        AlertDialog(
            onDismissRequest = { dueReminderAlert = null },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.testTag("callback_reminder_due_dialog"),
            title = { Text("Callback reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Call back $who",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Scheduled for ${PhoneDisplayFormatter.formatDateTime(reminder.remindAtMillis)}",
                        style = NumberLabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (reminder.noteText.isNotBlank()) {
                        Text(
                            text = reminder.noteText,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    TextButton(
                        onClick = {
                            val launched = com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                                context = context,
                                phoneNumber = reminder.phoneNumber,
                                displayName = reminder.displayName,
                                noteText = reminder.noteText,
                                remindAtMillis = reminder.remindAtMillis.coerceAtLeast(System.currentTimeMillis() + 60_000L),
                                recurrence = reminder.recurrence,
                            )
                            if (launched) {
                                dueReminderAlert = null
                            } else {
                                Toast.makeText(
                                    context,
                                    "No Calendar app available on this device",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        modifier = Modifier.testTag("callback_due_calendar_button"),
                    ) {
                        Icon(Icons.Rounded.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add to Calendar instead")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        dueReminderAlert = null
                        viewModel.completeCallbackReminder(reminder.id, dueOccurrenceMillis = reminder.remindAtMillis)
                        placeCall(reminder.phoneNumber)
                    },
                    modifier = Modifier.testTag("callback_due_call_button"),
                ) {
                    Text("Call now")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            dueReminderAlert = null
                            viewModel.snoozeCallbackReminder(reminder.id, 15)
                        },
                        modifier = Modifier.testTag("callback_due_snooze_button"),
                    ) {
                        Text("Snooze 15m")
                    }
                    TextButton(
                        onClick = {
                            dueReminderAlert = null
                            viewModel.completeCallbackReminder(reminder.id, dueOccurrenceMillis = reminder.remindAtMillis)
                        },
                        modifier = Modifier.testTag("callback_due_done_button"),
                    ) {
                        Text("Done")
                    }
                }
            },
        )
    }

    MainPhoneV128V130Dialogs(
        context = context,
        settings = settings,
        defaultCountryIso = defaultCountryIso,
        quickAliases = quickAliases,
        dueQuickAliases = dueQuickAliases,
        missedTriageItems = missedTriageItems,
        calendarSuggestions = calendarSuggestions,
        pendingIntlQuietGuard = pendingIntlQuietGuard,
        onClearIntlQuietGuard = { pendingIntlQuietGuard = null },
        dispatchPreCallContextNow = ::dispatchPreCallContextNow,
        placeCallDirect = ::placeCallDirect,
        placeCallWithOptions = ::placeCallWithOptions,
        placeCall = ::placeCall,
        sendPolitePing = ::sendPolitePing,
        scheduleReminderWithPermissionCheck = ::scheduleReminderWithPermissionCheck,
        pendingAccidentalDialConfirm = pendingAccidentalDialConfirm,
        onClearAccidentalDialConfirm = { pendingAccidentalDialConfirm = null },
        showMissedTriageDialog = showMissedTriageDialog,
        onDismissMissedTriageDialog = { showMissedTriageDialog = false },
        pendingTriageDismissOnReminder = pendingTriageDismissOnReminder,
        onSetPendingTriageDismissOnReminder = { pendingTriageDismissOnReminder = it },
        onDismissMissedTriageItem = viewModel::dismissMissedTriageItem,
        onPresentCallLaterPrompt = viewModel::presentCallLaterPrompt,
        onDismissCallLaterPrompt = viewModel::dismissCallLaterPrompt,
        onAddTalkingPoint = viewModel::addTalkingPoint,
        onLookupQuickAlias = viewModel::lookupQuickAlias,
        onSaveQuickAlias = viewModel::saveQuickAlias,
        onDeleteQuickAlias = viewModel::deleteQuickAlias,
        onPromoteQuickAliasToContact = viewModel::promoteQuickAliasToContact,
        onSnoozeQuickAlias = viewModel::snoozeQuickAlias,
        onKeepQuickAliasLocal = viewModel::keepQuickAliasLocal,
        onAddTempAllowlistPass = viewModel::addTempAllowlistPass,
        smartCopyTarget = smartCopyTarget,
        onClearSmartCopyTarget = { smartCopyTarget = null },
        quickAliasTargetNumber = quickAliasTargetNumber,
        onClearQuickAliasTargetNumber = { quickAliasTargetNumber = null },
        showQuickAliasReviewDialog = showQuickAliasReviewDialog,
        quickAliasReviewOnlyDue = quickAliasReviewOnlyDue,
        onDismissQuickAliasReviewDialog = {
            showQuickAliasReviewDialog = false
            quickAliasReviewOnlyDue = false
        },
        tempAllowlistTarget = tempAllowlistTarget,
        onClearTempAllowlistTarget = { tempAllowlistTarget = null },
        pendingCallLaterPrompt = pendingCallLaterPrompt,
        showReportIssueDialog = showReportIssueDialog,
        onDismissReportIssueDialog = { showReportIssueDialog = false },
        isDefaultDialer = isDefaultDialer,
        isCallScreeningHeld = isCallScreeningHeld,
    )
}

@Composable
private fun MainPhoneV128V130Dialogs(
    context: android.content.Context,
    settings: com.myphone.dialer.data.AppSettings,
    defaultCountryIso: String,
    quickAliases: List<com.myphone.dialer.data.QuickAlias>,
    dueQuickAliases: List<com.myphone.dialer.data.QuickAlias>,
    missedTriageItems: List<com.myphone.dialer.domain.telecom.MissedCallTriageItem>,
    calendarSuggestions: List<com.myphone.dialer.domain.calendar.CalendarCallbackSuggestion>,
    pendingIntlQuietGuard: PendingIntlQuietGuardState?,
    onClearIntlQuietGuard: () -> Unit,
    dispatchPreCallContextNow: (String, String?, PreCallContextChannel, String) -> Unit,
    placeCallDirect: (String, Boolean) -> Boolean,
    placeCallWithOptions: (String, Boolean, (() -> Unit)?) -> Boolean,
    placeCall: (String) -> Unit,
    sendPolitePing: (String, String) -> Unit,
    scheduleReminderWithPermissionCheck: (String, String, String, Long, com.myphone.dialer.data.CallbackReminderRecurrence) -> Unit,
    pendingAccidentalDialConfirm: Pair<String, String>?,
    onClearAccidentalDialConfirm: () -> Unit,
    showMissedTriageDialog: Boolean,
    onDismissMissedTriageDialog: () -> Unit,
    pendingTriageDismissOnReminder: Pair<String, Long>?,
    onSetPendingTriageDismissOnReminder: (Pair<String, Long>?) -> Unit,
    onDismissMissedTriageItem: (String, Long) -> Unit,
    onPresentCallLaterPrompt: (String, String, String) -> Unit,
    onDismissCallLaterPrompt: () -> Unit,
    onAddTalkingPoint: (String, String) -> Unit,
    onLookupQuickAlias: (String) -> com.myphone.dialer.data.QuickAlias?,
    onSaveQuickAlias: (String, String, com.myphone.dialer.data.QuickAliasReminderCadence) -> com.myphone.dialer.data.QuickAlias?,
    onDeleteQuickAlias: (String) -> Unit,
    onPromoteQuickAliasToContact: (com.myphone.dialer.data.QuickAlias) -> Boolean,
    onSnoozeQuickAlias: (String) -> Unit,
    onKeepQuickAliasLocal: (String) -> Unit,
    onAddTempAllowlistPass: (String, String, com.myphone.dialer.data.TempAllowlistDuration, Boolean) -> com.myphone.dialer.data.AddTempAllowlistResult,
    smartCopyTarget: Pair<String, String>?,
    onClearSmartCopyTarget: () -> Unit,
    quickAliasTargetNumber: String?,
    onClearQuickAliasTargetNumber: () -> Unit,
    showQuickAliasReviewDialog: Boolean,
    quickAliasReviewOnlyDue: Boolean,
    onDismissQuickAliasReviewDialog: () -> Unit,
    tempAllowlistTarget: Pair<String, String>?,
    onClearTempAllowlistTarget: () -> Unit,
    pendingCallLaterPrompt: PendingCallLaterPrompt?,
    showReportIssueDialog: Boolean,
    onDismissReportIssueDialog: () -> Unit,
    isDefaultDialer: Boolean,
    isCallScreeningHeld: Boolean,
) {
    pendingIntlQuietGuard?.let { guard ->
        val numberToCall = guard.number
        val displayName = guard.displayName
        val tzStatus = guard.status
        com.myphone.dialer.ui.components.InternationalQuietHoursDialog(
            phoneNumber = numberToCall,
            displayName = displayName,
            status = tzStatus,
            defaultReminderDestination = settings.defaultReminderDestination,
            onDismiss = onClearIntlQuietGuard,
            onCallAnyway = {
                onClearIntlQuietGuard()
                val preContext = guard.preCallContext
                if (preContext != null) {
                    dispatchPreCallContextNow(
                        numberToCall,
                        displayName,
                        preContext.first,
                        preContext.second,
                    )
                    guard.onCallDispatched?.invoke()
                } else {
                    val placed = placeCallDirect(numberToCall, guard.dialPrivately)
                    if (placed) guard.onCallDispatched?.invoke()
                }
            },
            onScheduleNineAm = {
                onClearIntlQuietGuard()
                val targetMillis = tzStatus.nextNineAmMillis.takeIf { it > System.currentTimeMillis() }
                    ?: com.myphone.dialer.domain.telecom.CountryTimeZoneResolver.computeNextNineAmMillis(tzStatus.destinationZoneId)
                val note = "9:00 AM in ${tzStatus.countryLabel}"
                if (settings.defaultReminderDestination == com.myphone.dialer.data.ReminderDestination.DEFAULT_CALENDAR) {
                    val launched = com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                        context = context,
                        phoneNumber = numberToCall,
                        displayName = displayName,
                        noteText = note,
                        remindAtMillis = targetMillis,
                    )
                    if (!launched) {
                        scheduleReminderWithPermissionCheck(
                            numberToCall,
                            displayName,
                            note,
                            targetMillis,
                            com.myphone.dialer.data.CallbackReminderRecurrence.NONE,
                        )
                        Toast.makeText(
                            context,
                            "No Calendar app found — reminder set for ${tzStatus.nextNineAmLocalTimeLabel}",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                } else {
                    scheduleReminderWithPermissionCheck(
                        numberToCall,
                        displayName,
                        note,
                        targetMillis,
                        com.myphone.dialer.data.CallbackReminderRecurrence.NONE,
                    )
                    Toast.makeText(
                        context,
                        "Callback reminder set for ${tzStatus.nextNineAmLocalTimeLabel} (9 AM in ${tzStatus.countryLabel})",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onPolitePing = {
                onClearIntlQuietGuard()
                sendPolitePing(numberToCall, settings.politePingMessage)
            },
        )
    }

    pendingAccidentalDialConfirm?.let { (numToCall, callerLabel) ->
        AlertDialog(
            onDismissRequest = onClearAccidentalDialConfirm,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.testTag("accidental_dial_confirm_dialog"),
            title = { Text("Place call?") },
            text = {
                Text(
                    text = "Call $callerLabel (${PhoneDisplayFormatter.formatNumberForDisplay(numToCall)})?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAccidentalDialConfirm()
                        placeCall(numToCall)
                    },
                    modifier = Modifier.testTag("accidental_dial_confirm_call"),
                ) {
                    Text("Call")
                }
            },
            dismissButton = {
                TextButton(onClick = onClearAccidentalDialConfirm) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showMissedTriageDialog) {
        com.myphone.dialer.ui.components.MissedCallTriageDialog(
            items = missedTriageItems,
            onDismiss = onDismissMissedTriageDialog,
            onCallBack = { item ->
                onDismissMissedTriageDialog()
                placeCallWithOptions(item.phoneNumber, false) {
                    onDismissMissedTriageItem(item.phoneKey, item.latestTimestampMillis)
                }
            },
            onPolitePing = { item ->
                onDismissMissedTriageItem(item.phoneKey, item.latestTimestampMillis)
                sendPolitePing(
                    item.phoneNumber,
                    com.myphone.dialer.domain.telecom.PolitePingHelper.MISSED_CALL_PING_MESSAGE,
                )
            },
            onRemindLater = { item ->
                onDismissMissedTriageDialog()
                onSetPendingTriageDismissOnReminder(item.phoneKey to item.latestTimestampMillis)
                onPresentCallLaterPrompt(item.phoneNumber, item.displayName, "Missed call follow-up")
            },
            onMarkHandled = { item ->
                onDismissMissedTriageItem(item.phoneKey, item.latestTimestampMillis)
            },
        )
    }

    smartCopyTarget?.let { (rawNum, name) ->
        com.myphone.dialer.ui.components.SmartCopyDialog(
            rawNumber = rawNum,
            displayName = name,
            defaultCountryIso = defaultCountryIso,
            onDismiss = onClearSmartCopyTarget,
            onCopyOption = { label, value ->
                com.myphone.dialer.domain.telecom.SmartCopyFormatter.copyToClipboard(context, label, value)
                Toast.makeText(context, "Copied: $value", Toast.LENGTH_SHORT).show()
            },
        )
    }

    quickAliasTargetNumber?.let { targetNum ->
        val existingAlias = remember(targetNum, quickAliases) {
            onLookupQuickAlias(targetNum)
        }
        com.myphone.dialer.ui.components.QuickAliasDialog(
            phoneNumber = targetNum,
            existingAlias = existingAlias,
            defaultCadence = settings.defaultQuickAliasCadence,
            onDismiss = onClearQuickAliasTargetNumber,
            onSave = { aliasName, cadence ->
                onSaveQuickAlias(targetNum, aliasName, cadence)
                onClearQuickAliasTargetNumber()
                Toast.makeText(
                    context,
                    "Quick Alias saved ($aliasName)",
                    Toast.LENGTH_SHORT,
                ).show()
            },
            onDelete = if (existingAlias != null) {
                {
                    onDeleteQuickAlias(existingAlias.phoneKey)
                    onClearQuickAliasTargetNumber()
                    Toast.makeText(context, "Quick Alias removed", Toast.LENGTH_SHORT).show()
                }
            } else {
                null
            },
        )
    }

    if (showQuickAliasReviewDialog) {
        val reviewList = if (quickAliasReviewOnlyDue) dueQuickAliases else quickAliases
        com.myphone.dialer.ui.components.QuickAliasReviewDialog(
            aliases = reviewList,
            onDismiss = onDismissQuickAliasReviewDialog,
            onPromoteToContact = { alias ->
                val ok = onPromoteQuickAliasToContact(alias)
                Toast.makeText(
                    context,
                    if (ok) "Saved ${alias.aliasName} permanently to Contacts" else "Unable to save contact",
                    Toast.LENGTH_SHORT,
                ).show()
            },
            onSnooze = { alias ->
                onSnoozeQuickAlias(alias.phoneKey)
                Toast.makeText(
                    context,
                    "Snoozed reminder for ${alias.aliasName}",
                    Toast.LENGTH_SHORT,
                ).show()
            },
            onKeepLocal = { alias ->
                onKeepQuickAliasLocal(alias.phoneKey)
                Toast.makeText(
                    context,
                    "Kept ${alias.aliasName} local-only",
                    Toast.LENGTH_SHORT,
                ).show()
            },
            onDelete = { alias ->
                onDeleteQuickAlias(alias.phoneKey)
                Toast.makeText(context, "Deleted ${alias.aliasName}", Toast.LENGTH_SHORT).show()
            },
        )
    }

    tempAllowlistTarget?.let { (num, label) ->
        com.myphone.dialer.ui.components.TempAllowlistDialog(
            initialPattern = num,
            initialLabel = label,
            onDismiss = onClearTempAllowlistTarget,
            onConfirm = { rawPattern, passLabel, duration, breakThroughSilent ->
                when (val result = onAddTempAllowlistPass(rawPattern, passLabel, duration, breakThroughSilent)) {
                    is com.myphone.dialer.data.AddTempAllowlistResult.Success -> {
                        onClearTempAllowlistTarget()
                        Toast.makeText(
                            context,
                            "VIP Pass active for ${result.entry.rawPattern} (${duration.displayName})",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    is com.myphone.dialer.data.AddTempAllowlistResult.ValidationError -> {
                        Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                    }
                }
            },
        )
    }

    pendingCallLaterPrompt?.let { prompt ->
        com.myphone.dialer.ui.components.CallbackReminderDialog(
            phoneNumber = prompt.phoneNumber,
            displayName = prompt.displayName,
            initialNote = prompt.initialNote,
            onDismiss = {
                onSetPendingTriageDismissOnReminder(null)
                onDismissCallLaterPrompt()
            },
            onConfirm = { noteText, remindAtMillis ->
                scheduleReminderWithPermissionCheck(
                    prompt.phoneNumber,
                    prompt.displayName,
                    noteText,
                    remindAtMillis,
                    com.myphone.dialer.data.CallbackReminderRecurrence.NONE,
                )
                pendingTriageDismissOnReminder?.let { (key, ts) ->
                    onDismissMissedTriageItem(key, ts)
                    onSetPendingTriageDismissOnReminder(null)
                }
                onDismissCallLaterPrompt()
                Toast.makeText(context, "Callback reminder saved", Toast.LENGTH_SHORT).show()
            },
            onConfirmWithRecurrence = { noteText, remindAtMillis, recurrence ->
                scheduleReminderWithPermissionCheck(
                    prompt.phoneNumber,
                    prompt.displayName,
                    noteText,
                    remindAtMillis,
                    recurrence,
                )
                pendingTriageDismissOnReminder?.let { (key, ts) ->
                    onDismissMissedTriageItem(key, ts)
                    onSetPendingTriageDismissOnReminder(null)
                }
                onDismissCallLaterPrompt()
                Toast.makeText(context, "Callback reminder saved", Toast.LENGTH_SHORT).show()
            },
            calendarSuggestions = calendarSuggestions,
            onAddTalkingPoint = { text -> onAddTalkingPoint(prompt.phoneNumber, text) },
            defaultDestination = settings.defaultReminderDestination,
        )
    }

    if (showReportIssueDialog) {
        com.myphone.dialer.ui.components.ReportGitHubIssueDialog(
            isDefaultDialer = isDefaultDialer,
            isCallScreeningHeld = isCallScreeningHeld,
            onDismiss = onDismissReportIssueDialog,
            voiceDictationLanguageTag = settings.voiceDictationLanguageTag,
        )
    }
}

@Composable
internal fun GooglePhoneSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onOpenCallHistory: () -> Unit,
    onOpenCallInsights: () -> Unit,
    onOpenBlockedNumbers: () -> Unit,
    onOpenSettings: () -> Unit,
    onScanWithLens: (() -> Unit)? = null,
    onOpenReceiveUpiQr: (() -> Unit)? = null,
    onOpenHelplines: (() -> Unit)? = null,
    onOpenVoiceMemos: (() -> Unit)? = null,
    onOpenSimToolbox: (() -> Unit)? = null,
    onOpenPaymentLedger: (() -> Unit)? = null,
    onOpenQuickSnippets: (() -> Unit)? = null,
    onOpenCallQueue: (() -> Unit)? = null,
    onOpenSafeExitCall: (() -> Unit)? = null,
    onOpenReportIssue: (() -> Unit)? = null,
    onEnableGuestDialerMode: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val mainLifecycleOwner = LocalLifecycleOwner.current
    var menuExpanded by remember { mutableStateOf(false) }

    val dark = isAppDarkSurface()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .height(54.dp),
        shape = CircleShape,
        color = if (dark) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        border = myPhoneSubtleBorder(
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (dark) 0.42f else 0.65f),
        ),
        shadowElevation = if (dark) 0.dp else 2.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search",
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        },
                    ),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("main_search_input"),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "Search all & actions",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        onQueryChange("")
                    },
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                }
            } else {
                // Small pill, but a full-height touch area around it (opens Settings).
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenSettings),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        border = myPhoneSubtleBorder(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = NumberLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.width(2.dp))
                IconButton(
                    onClick = {
                        if (onScanWithLens != null) {
                            onScanWithLens()
                        } else {
                            GoogleLensHelper.launchGoogleLens(context)
                        }
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("search_bar_lens_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CameraAlt,
                        contentDescription = "Scan with Google Lens",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "More options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.semantics { testTagsAsResourceId = true },
                ) {
                    // Settings first: on small phones with large fonts the long menu scrolls, and the
                    // most-used entry must never be the one below the fold.
                    DropdownMenuItem(
                        text = { Text("Settings") },
                        leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenSettings()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Call history") },
                        leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenCallHistory()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Call insights") },
                        leadingIcon = { Icon(Icons.Rounded.Insights, contentDescription = null) },
                        modifier = Modifier.testTag("menu_call_insights"),
                        onClick = {
                            menuExpanded = false
                            onOpenCallInsights()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Blocked numbers & patterns") },
                        leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenBlockedNumbers()
                        },
                    )
                    if (onOpenReceiveUpiQr != null) {
                        DropdownMenuItem(
                            text = { Text("Receive UPI QR") },
                            leadingIcon = { Icon(Icons.Rounded.QrCode2, contentDescription = null) },
                            modifier = Modifier.testTag("overflow_receive_upi_qr"),
                            onClick = {
                                menuExpanded = false
                                onOpenReceiveUpiQr()
                            },
                        )
                    }
                    if (onOpenHelplines != null) {
                        DropdownMenuItem(
                            text = { Text("Helplines & IVR") },
                            leadingIcon = { Icon(Icons.Rounded.SupportAgent, contentDescription = null) },
                            modifier = Modifier.testTag("overflow_ivr_helplines"),
                            onClick = {
                                menuExpanded = false
                                onOpenHelplines()
                            },
                        )
                    }
                    if (onOpenSimToolbox != null) {
                        DropdownMenuItem(
                            text = { Text("SIM toolbox") },
                            leadingIcon = { Icon(Icons.Rounded.SimCard, contentDescription = null) },
                            modifier = Modifier.testTag("overflow_sim_toolbox"),
                            onClick = {
                                menuExpanded = false
                                onOpenSimToolbox()
                            },
                        )
                    }
                    if (onOpenVoiceMemos != null) {
                        DropdownMenuItem(
                            text = { Text("Voice memos") },
                            leadingIcon = { Icon(Icons.Rounded.Mic, contentDescription = null) },
                            modifier = Modifier.testTag("overflow_voice_memos"),
                            onClick = {
                                menuExpanded = false
                                onOpenVoiceMemos()
                            },
                        )
                    }
                    if (onOpenPaymentLedger != null) {
                        DropdownMenuItem(
                            text = { Text("Payment ledger") },
                            leadingIcon = { Icon(Icons.Rounded.Payments, contentDescription = null) },
                            modifier = Modifier.testTag("overflow_payment_ledger"),
                            onClick = {
                                menuExpanded = false
                                onOpenPaymentLedger()
                            },
                        )
                    }
                    if (onOpenQuickSnippets != null) {
                        DropdownMenuItem(
                            text = { Text("Quick snippets") },
                            leadingIcon = { Icon(Icons.Rounded.Badge, contentDescription = null) },
                            modifier = Modifier.testTag("overflow_quick_snippets"),
                            onClick = {
                                menuExpanded = false
                                onOpenQuickSnippets()
                            },
                        )
                    }
                    if (onOpenCallQueue != null) {
                        DropdownMenuItem(
                            text = { Text("Call queue") },
                            leadingIcon = { Icon(Icons.Rounded.QueuePlayNext, contentDescription = null) },
                            modifier = Modifier.testTag("overflow_call_queue"),
                            onClick = {
                                menuExpanded = false
                                onOpenCallQueue()
                            },
                        )
                    }
                    if (onOpenSafeExitCall != null) {
                        DropdownMenuItem(
                            text = { Text("Safe exit call") },
                            leadingIcon = { Icon(Icons.Rounded.RingVolume, contentDescription = null) },
                            modifier = Modifier.testTag("overflow_safe_exit_call"),
                            onClick = {
                                menuExpanded = false
                                onOpenSafeExitCall()
                            },
                        )
                    }
                    if (onOpenReportIssue != null) {
                        DropdownMenuItem(
                            text = { Text("Report an issue") },
                            leadingIcon = { Icon(Icons.Rounded.BugReport, contentDescription = null) },
                            modifier = Modifier.testTag("overflow_report_issue"),
                            onClick = {
                                menuExpanded = false
                                onOpenReportIssue()
                            },
                        )
                    }
                    if (onEnableGuestDialerMode != null) {
                        DropdownMenuItem(
                            text = { Text("Guest dialer mode") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            modifier = Modifier.testTag("overflow_guest_dialer_mode"),
                            onClick = {
                                menuExpanded = false
                                onEnableGuestDialerMode()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchResultsOverlay(
    query: String,
    matches: List<PhoneContact>,
    noteMatches: List<CallNoteSearchResult> = emptyList(),
    universalResults: UniversalSearchResults = UniversalSearchResults(),
    contacts: List<PhoneContact> = emptyList(),
    playingVoiceNoteId: Long? = null,
    isVoiceMemosLocked: Boolean = false,
    isPaymentLedgerLocked: Boolean = false,
    onCallNumber: (String) -> Unit,
    onOpenContact: (PhoneContact) -> Unit,
    /** Calls the contact: its default number, or asks which number when it has several. */
    onCallContact: (PhoneContact) -> Unit = { onCallNumber(it.primaryNumber) },
    onTogglePlayVoiceNote: ((VoiceCallNote) -> Unit)? = null,
    onUnlockVoiceMemos: (() -> Unit)? = null,
    onOpenPaymentLedger: (() -> Unit)? = null,
    onExecuteQuickAction: ((AppQuickActionId) -> Unit)? = null,
) {
    val hasAnyResults = (universalResults.actions.isNotEmpty() && onExecuteQuickAction != null) ||
        matches.isNotEmpty() ||
        noteMatches.isNotEmpty() ||
        universalResults.voiceMemos.isNotEmpty() ||
        universalResults.recentCalls.isNotEmpty() ||
        universalResults.payments.isNotEmpty()
    val recentsFilterSummary = universalResults.recentCallsFilterSummary
    if (!hasAnyResults && recentsFilterSummary != null) {
        EmptyStatePlaceholder(
            icon = Icons.Rounded.Search,
            title = "No matching calls",
            subtitle = "Nothing in Recents for: $recentsFilterSummary",
        )
    } else if (!hasAnyResults && query.none { it.isDigit() }) {
        EmptyStatePlaceholder(
            icon = Icons.Rounded.Search,
            title = "No matching results",
            subtitle = "No actions, contacts, notes, voice memos, recents, or payments matched \"$query\".",
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (query.any { it.isDigit() }) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onCallNumber(query) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(
                                text = "Call $query",
                                style = MaterialTheme.typography.titleMedium.withPhoneNumerals(),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            if (universalResults.actions.isNotEmpty() && onExecuteQuickAction != null) {
                item {
                    SectionOverlineHeader(
                        title = "Quick actions",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("search_actions_section"),
                    )
                }
                items(universalResults.actions, key = { "action_${it.id.name}" }) { action ->
                    val icon = when (action.id) {
                        AppQuickActionId.GUEST_DIALER -> Icons.Rounded.Lock
                        AppQuickActionId.PAYMENT_LEDGER -> Icons.Rounded.Payments
                        AppQuickActionId.QUICK_SNIPPETS -> Icons.Rounded.Badge
                        AppQuickActionId.CALL_QUEUE -> Icons.Rounded.QueuePlayNext
                        AppQuickActionId.VOICE_MEMOS -> Icons.Rounded.Mic
                        AppQuickActionId.CALL_INSIGHTS -> Icons.Rounded.Insights
                        AppQuickActionId.BLOCKED_NUMBERS -> Icons.Rounded.Block
                        AppQuickActionId.DELIVERY_PASS -> Icons.Rounded.LocalShipping
                        AppQuickActionId.RECEIVE_UPI_QR -> Icons.Rounded.QrCode2
                        AppQuickActionId.HELPLINES_IVR -> Icons.Rounded.SupportAgent
                        AppQuickActionId.LENS_SCAN -> Icons.Rounded.CameraAlt
                        AppQuickActionId.VAULT_BACKUP -> Icons.Rounded.Backup
                        AppQuickActionId.SETTINGS -> Icons.Rounded.Settings
                        AppQuickActionId.CALL_HISTORY -> Icons.Rounded.History
                        AppQuickActionId.DAILY_DIGEST -> Icons.Rounded.NotificationsActive
                        AppQuickActionId.SAFE_EXIT_CALL -> Icons.Rounded.RingVolume
                        AppQuickActionId.REPORT_GITHUB_ISSUE -> Icons.Rounded.BugReport
                    }
                    TonalSurfaceCard(
                        shape = RoundedCornerShape(18.dp),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onExecuteQuickAction(action.id) }
                            .testTag("search_action_${action.id.name.lowercase()}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = action.title,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = action.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            items(matches, key = { it.id }) { contact ->
                TonalSurfaceCard(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onOpenContact(contact) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ContactAvatar(
                            displayName = contact.displayName,
                            number = contact.primaryNumber,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(contact.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                PhoneDisplayFormatter.formatNumberForDisplay(contact.primaryNumber),
                                style = TabularNumeralStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                // Typed digits that match one of the contact's numbers call that number.
                                val typedDigits = query.filter(Char::isDigit)
                                val typedPhone = if (typedDigits.length >= 3) {
                                    contact.phones.firstOrNull { it.number.filter(Char::isDigit).contains(typedDigits) }
                                } else {
                                    null
                                }
                                if (typedPhone != null) onCallNumber(typedPhone.number) else onCallContact(contact)
                            },
                        ) {
                            Icon(
                                Icons.Rounded.Call,
                                contentDescription = "Call ${contact.displayName}",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            if (noteMatches.isNotEmpty()) {
                item {
                    SectionOverlineHeader(
                        title = "Call notes",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("search_call_notes_section"),
                    )
                }
                items(noteMatches, key = { "note_${it.note.id}" }) { result ->
                    TonalSurfaceCard(
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onCallNumber(result.note.phoneNumber) }
                            .testTag("search_call_note_${result.note.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = result.displayName
                                        ?: PhoneDisplayFormatter.formatNumberForDisplay(result.note.phoneNumber),
                                    style = MaterialTheme.typography.titleMedium.withPhoneNumerals(),
                                )
                                Text(
                                    text = result.note.noteText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { onCallNumber(result.note.phoneNumber) }) {
                                Icon(
                                    Icons.Rounded.Call,
                                    contentDescription = "Call",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
            if (universalResults.voiceMemos.isNotEmpty()) {
                item {
                    SectionOverlineHeader(
                        title = "Voice memos",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("search_voice_memos_section"),
                    )
                }
                if (isVoiceMemosLocked) {
                    item(key = "vm_locked_card") {
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onUnlockVoiceMemos?.invoke() }
                                .testTag("search_voice_memos_locked"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Locked",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Voice memos locked",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "Tap to authenticate and view matching memos",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(universalResults.voiceMemos, key = { "vm_${it.id}" }) { memo ->
                        val isPlaying = playingVoiceNoteId == memo.id
                        val ownerName = contacts.firstOrNull { c ->
                            c.phones.any { it.number.filter { ch -> ch.isDigit() }.takeLast(10) == memo.normalizedNumber.filter { ch -> ch.isDigit() }.takeLast(10) }
                        }?.displayName
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onTogglePlayVoiceNote?.invoke(memo) }
                                .testTag("search_voice_memo_${memo.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Stop" else "Play",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ownerName ?: PhoneDisplayFormatter.formatNumberForDisplay(memo.normalizedNumber),
                                        style = MaterialTheme.typography.titleMedium.withPhoneNumerals(),
                                    )
                                    Text(
                                        text = "Voice memo (${memo.durationSeconds}s) • ${PhoneDisplayFormatter.formatDateTime(memo.createdAtMillis)}",
                                        style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (universalResults.payments.isNotEmpty()) {
                item {
                    SectionOverlineHeader(
                        title = "Vendor payments",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("search_payments_section"),
                    )
                }
                if (isPaymentLedgerLocked) {
                    item(key = "pay_locked_card") {
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onOpenPaymentLedger?.invoke() }
                                .testTag("search_payments_locked"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Locked",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Vendor payments locked",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "Tap to authenticate and view Payment Ledger",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(universalResults.payments, key = { "pay_${it.id}" }) { payment ->
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onOpenPaymentLedger?.invoke() }
                                .testTag("search_payment_${payment.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Payments,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${payment.formattedAmount()} • ${payment.displayName.ifBlank { payment.rawNumber }}",
                                        style = MaterialTheme.typography.titleMedium.withPhoneNumerals(),
                                    )
                                    Text(
                                        text = listOf(
                                            PhoneDisplayFormatter.formatDateTime(payment.paidAtMillis),
                                            payment.note,
                                        ).filter { it.isNotBlank() }.joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (universalResults.recentCalls.isNotEmpty() || universalResults.recentCallsFilterSummary != null) {
                item {
                    SectionOverlineHeader(
                        title = universalResults.recentCallsFilterSummary
                            ?.let { "Recent calls · $it (${universalResults.recentCalls.size})" }
                            ?: "Recent calls",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("search_recent_calls_section"),
                    )
                }
                items(universalResults.recentCalls, key = { "rec_${it.id}_${it.timestampMillis}" }) { call ->
                    TonalSurfaceCard(
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onCallNumber(call.number) }
                            .testTag("search_recent_call_${call.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = call.cachedName?.takeIf { it.isNotBlank() }
                                        ?: PhoneDisplayFormatter.formatNumberForDisplay(call.number),
                                    style = MaterialTheme.typography.titleMedium.withPhoneNumerals(),
                                )
                                Text(
                                    text = PhoneDisplayFormatter.formatDateTime(call.timestampMillis),
                                    style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onCallNumber(call.number) }) {
                                Icon(Icons.Rounded.Call, contentDescription = "Call", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

internal const val NO_VOICEMAIL_NUMBER_HINT =
    "Your carrier didn't provide a voicemail number. Set one in Settings > Sounds & calling > Voicemail number."

/** A call held back by the double-call guard until the user confirms "Call again". */
private class PendingDoubleCallState(
    val number: String,
    val dialPrivately: Boolean,
    val message: String,
    val onDispatched: (() -> Unit)?,
)
