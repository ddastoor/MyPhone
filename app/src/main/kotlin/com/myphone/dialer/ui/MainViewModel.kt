package com.myphone.dialer.ui

import android.app.Application
import android.net.Uri
import android.telecom.Call
import android.telecom.Connection
import android.telecom.TelecomManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.BlockedCallLog
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.CallDurationNudgeMode
import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.CallbackReminderRecurrence
import com.myphone.dialer.data.CallbackReminderStatus
import com.myphone.dialer.data.CallerIdAnnouncerMode
import com.myphone.dialer.data.ContactCallPref
import com.myphone.dialer.data.ContactSortOrder
import com.myphone.dialer.data.ContactTagsRepository
import com.myphone.dialer.data.ContactUpiRecord
import com.myphone.dialer.data.FlashOnRingMode
import com.myphone.dialer.data.HeadsetAutoAnswerMode
import com.myphone.dialer.data.IvrShortcut
import com.myphone.dialer.data.NameDisplayFormat
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.PreferredSimRecord
import com.myphone.dialer.data.QuickSnippet
import com.myphone.dialer.data.SpeedDialEntry
import com.myphone.dialer.data.StarredCallRecord
import com.myphone.dialer.data.StarredCallsRepository
import com.myphone.dialer.data.TalkingPointItem
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.UpcomingMeetingDialIn
import com.myphone.dialer.data.VaultExportSummary
import com.myphone.dialer.data.VaultImportSummary
import com.myphone.dialer.data.VibrationPatternType
import com.myphone.dialer.data.VipUrgentRingMode
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.data.VoicemailItem
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.BlockingScheduleMode
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calendar.CalendarCallbackSuggestion
import com.myphone.dialer.domain.calendar.CalendarFreeSlotResolver
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallInsightsCalculator
import com.myphone.dialer.domain.calllog.CallInsightsReport
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.calllog.RecentsTidy
import com.myphone.dialer.domain.contacts.ContactHygieneAnalyzer
import com.myphone.dialer.domain.contacts.ContactHygieneReport
import com.myphone.dialer.domain.export.CallLogCsvExporter
import com.myphone.dialer.domain.export.CallLogExportFilter
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.domain.export.VaultBackupCategory
import com.myphone.dialer.domain.export.VaultBackupPreview
import com.myphone.dialer.domain.export.VaultDeviceCapabilities
import com.myphone.dialer.domain.export.VaultInventorySnapshot
import com.myphone.dialer.domain.search.NumberSearchMatcher
import com.myphone.dialer.domain.search.T9DialerSearchEngine
import com.myphone.dialer.domain.search.T9MatchResult
import com.myphone.dialer.domain.search.UniversalSearchEngine
import com.myphone.dialer.domain.search.UniversalSearchResults
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.domain.spam.SpamReputationRecord
import com.myphone.dialer.domain.telecom.AutoRedialController
import com.myphone.dialer.domain.telecom.AutoRedialState
import com.myphone.dialer.domain.telecom.CallQueueItemStatus
import com.myphone.dialer.domain.telecom.CallQueueReducer
import com.myphone.dialer.domain.telecom.CallQueueState
import com.myphone.dialer.domain.telecom.ParsedBusinessCard
import com.myphone.dialer.domain.telecom.SimRoutingRule
import com.myphone.dialer.system.AppShortcutsPublisher
import com.myphone.dialer.system.SpamShieldTileService
import com.myphone.dialer.system.BackgroundWork
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CallNotificationManager
import com.myphone.dialer.telecom.CallbackReminderScheduler
import com.myphone.dialer.telecom.CompletedCallFollowUp
import com.myphone.dialer.telecom.DefaultDialerHelper
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.SimAccountOption
import com.myphone.dialer.telecom.VoiceNoteRecorderController
import com.myphone.dialer.widget.FollowUpWidgetProvider
import com.myphone.dialer.widget.SpeedDialWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PhoneTab(val label: String) {
    FAVORITES("Favorites"),
    RECENTS("Recents"),
    CONTACTS("Contacts"),
    VOICEMAIL("Voicemail"),
}

enum class SubDestination {
    NONE,
    BLOCKED_NUMBERS,
    SETTINGS,
    CALL_HISTORY,
    CALL_INSIGHTS,
}

data class CallNoteSearchResult(
    val note: CallNote,
    val displayName: String?,
)

data class PendingCallLaterPrompt(
    val phoneNumber: String,
    val displayName: String = "",
    val initialNote: String = "",
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MyPhoneApplication
    private val container = app.container

    val settingsFlow: StateFlow<AppSettings> = container.settingsRepository.settingsFlow
    val contactsFlow: StateFlow<List<PhoneContact>> = container.contactsRepository.contactsFlow
    val contactsSyncStatusFlow: StateFlow<com.myphone.dialer.data.ContactsSyncStatus> =
        container.contactsRepository.syncStatusFlow
    val callLogsFlow: StateFlow<List<CallLogEntry>> = container.callLogRepository.callLogsFlow
    val voicemailsFlow: StateFlow<List<VoicemailItem>> = container.voicemailRepository.voicemailsFlow
    val blockRulesFlow: StateFlow<List<BlockRule>> = container.blockedNumbersRepository.rulesFlow
    val blockedLogsFlow: StateFlow<List<BlockedCallLog>> = container.blockedNumbersRepository.blockedLogsFlow
    val ivrShortcutsFlow: StateFlow<List<IvrShortcut>> = container.ivrShortcutsRepository.shortcutsFlow
    val callNotesFlow: StateFlow<List<CallNote>> = container.callNotesRepository.notesFlow
    val speedDialsFlow: StateFlow<Map<Int, SpeedDialEntry>> = container.speedDialRepository.speedDialsFlow
    val preferredSimsFlow: StateFlow<Map<String, PreferredSimRecord>> = container.preferredSimRepository.preferredSimsFlow
    val spamReputationsFlow: StateFlow<Map<String, SpamReputationRecord>> =
        container.spamReputationRepository.reputationFlow
    val callbackRemindersFlow: StateFlow<List<CallbackReminder>> =
        container.callbackRemindersRepository.remindersFlow
    val starredCallsFlow: StateFlow<List<StarredCallRecord>> =
        container.starredCallsRepository.starredCallsFlow
    val paymentLedgerFlow: StateFlow<List<PaymentLedgerEntry>> =
        container.paymentLedgerRepository.paymentsFlow
    val dismissedUnsavedNudgesFlow: StateFlow<Set<String>> =
        container.unsavedNudgeRepository.dismissedKeysFlow
    val autoRedialStateFlow: StateFlow<AutoRedialState?> = AutoRedialController.state
    val activeReminders: StateFlow<List<CallbackReminder>> = callbackRemindersFlow
        .map { list ->
            list.filter { it.status == CallbackReminderStatus.PENDING }
                .sortedBy { it.remindAtMillis }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val contactUpisFlow: StateFlow<Map<String, ContactUpiRecord>> =
        container.contactUpiRepository.upisFlow
    val contactTagsFlow: StateFlow<Map<String, Set<String>>> =
        container.contactTagsRepository.tagsByPhoneKeyFlow
    val voiceNotesFlow: StateFlow<List<VoiceCallNote>> =
        container.voiceNotesRepository.notesFlow

    private val voiceNoteRecorderController = VoiceNoteRecorderController(application)
    private val reminderWatcherScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val isRecordingVoiceNote: StateFlow<Boolean> = voiceNoteRecorderController.isRecordingFlow
    val recordingVoiceTargetNumber: StateFlow<String?> = voiceNoteRecorderController.recordingTargetNumberFlow
    val recordingVoiceTargetCallLogId: StateFlow<Long?> = voiceNoteRecorderController.recordingTargetCallLogIdFlow
    val recordingVoiceTargetCallTimestampMillis: StateFlow<Long?> =
        voiceNoteRecorderController.recordingTargetCallTimestampMillisFlow

    init {
        reminderWatcherScope.launch {
            activeReminders.collectLatest { list ->
                while (true) {
                    val now = System.currentTimeMillis()
                    val nextPending = list
                        .filter { it.status == CallbackReminderStatus.PENDING }
                        .sortedBy { it.remindAtMillis }
                        .firstOrNull {
                            val ageMs = now - it.remindAtMillis
                            ageMs <= CallbackReminderScheduler.DEFAULT_OVERDUE_CATCHUP_WINDOW_MS &&
                                !CallbackReminderScheduler.hasAlerted(app, it.id, it.remindAtMillis)
                        } ?: break
                    val delayMs = (nextPending.remindAtMillis - now).coerceAtLeast(0L)
                    if (delayMs > 0L) {
                        delay(delayMs + 500L)
                    }
                    val triggerNow = System.currentTimeMillis()
                    val withinWindow =
                        (triggerNow - nextPending.remindAtMillis) <=
                            CallbackReminderScheduler.DEFAULT_OVERDUE_CATCHUP_WINDOW_MS
                    if (withinWindow &&
                        !CallbackReminderScheduler.hasAlerted(app, nextPending.id, nextPending.remindAtMillis)
                    ) {
                        withContext(Dispatchers.Main.immediate) {
                            CallbackReminderScheduler.dispatchReminderAlert(app, nextPending)
                        }
                    }
                }
            }
        }
    }
    val recordingVoiceSeconds: StateFlow<Int> = voiceNoteRecorderController.recordingSecondsFlow
    val playingVoiceNoteId: StateFlow<Long?> = voiceNoteRecorderController.playingNoteIdFlow

    private val _selectedTagFilter = MutableStateFlow<String?>(null)
    val selectedTagFilter: StateFlow<String?> = _selectedTagFilter.asStateFlow()

    private val _dismissedOccasionKeys = MutableStateFlow<Set<String>>(emptySet())
    val dismissedOccasionKeysFlow: StateFlow<Set<String>> = _dismissedOccasionKeys.asStateFlow()

    val availableTagsFlow: StateFlow<List<String>> = contactTagsFlow
        .map { container.contactTagsRepository.allAvailableTags() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactTagsRepository.PREDEFINED_TAGS)

    val contactHygieneReport: StateFlow<ContactHygieneReport> = combine(
        contactsFlow,
        settingsFlow,
    ) { allContacts, _ ->
        ContactHygieneAnalyzer.analyze(
            contacts = allContacts,
            defaultCountryIso = container.settingsRepository.resolveHomeCountryIso(),
        )
    }
        // libphonenumber parsing for every contact: off the main thread.
        .flowOn(BackgroundWork.cpu)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactHygieneReport())

    val inCallState: StateFlow<InCallUiState> = CallManager.uiState
    val recentCompletedCallFollowUp: StateFlow<CompletedCallFollowUp?> = CallManager.lastCompletedCall

    private val _hasCalendarPermission = MutableStateFlow(container.calendarRepository.hasReadCalendarPermission())
    val hasCalendarPermission: StateFlow<Boolean> = _hasCalendarPermission.asStateFlow()

    private val _upcomingMeetingDialIn = MutableStateFlow<UpcomingMeetingDialIn?>(null)
    val upcomingMeetingDialIn: StateFlow<UpcomingMeetingDialIn?> = _upcomingMeetingDialIn.asStateFlow()

    private val _todayCalendarEvents = MutableStateFlow<List<CalendarEventSnapshot>>(emptyList())
    val todayCalendarEvents: StateFlow<List<CalendarEventSnapshot>> = _todayCalendarEvents.asStateFlow()

    val quickSnippetsFlow: StateFlow<List<QuickSnippet>> = container.quickSnippetsRepository.snippetsFlow
    val talkingPointsFlow: StateFlow<List<TalkingPointItem>> = container.talkingPointsRepository.talkingPointsFlow
    val contactCallPrefsFlow: StateFlow<List<ContactCallPref>> = container.contactCallPrefsRepository.prefsFlow
    val quickAliasesFlow: StateFlow<List<com.myphone.dialer.data.QuickAlias>> =
        container.quickAliasesRepository.aliasesFlow
    val dueQuickAliasesFlow: StateFlow<List<com.myphone.dialer.data.QuickAlias>> = quickAliasesFlow
        .map { list -> list.filter { it.isReminderDue() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val tempAllowlistFlow: StateFlow<List<com.myphone.dialer.data.TempAllowlistEntry>> =
        container.tempAllowlistRepository.entriesFlow

    private val _dismissedTriageUpTo = MutableStateFlow<Map<String, Long>>(emptyMap())
    val missedCallTriageItemsFlow: StateFlow<List<com.myphone.dialer.domain.telecom.MissedCallTriageItem>> = combine(
        callLogsFlow,
        _dismissedTriageUpTo,
        settingsFlow,
    ) { logs, dismissedUpTo, _ ->
        com.myphone.dialer.domain.telecom.MissedCallTriageEvaluator.evaluate(
            callLogs = logs,
            dismissedUpToByPhoneKey = dismissedUpTo,
            defaultCountryIso = resolveDefaultCountryIso(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun dismissMissedTriageItem(
        phoneKey: String,
        upToTimestampMillis: Long = System.currentTimeMillis(),
    ) {
        val current = _dismissedTriageUpTo.value
        val existing = current[phoneKey] ?: Long.MIN_VALUE
        _dismissedTriageUpTo.value = current + (phoneKey to maxOf(existing, upToTimestampMillis))
    }

    private val _pendingCallLaterPrompt = MutableStateFlow<PendingCallLaterPrompt?>(null)
    val pendingCallLaterPromptFlow: StateFlow<PendingCallLaterPrompt?> = _pendingCallLaterPrompt.asStateFlow()

    private val _openQuickAliasReviewRequested = MutableStateFlow(false)
    val openQuickAliasReviewRequestedFlow: StateFlow<Boolean> = _openQuickAliasReviewRequested.asStateFlow()

    fun presentCallLaterPrompt(phoneNumber: String, displayName: String = "", initialNote: String = "") {
        val clean = phoneNumber.trim()
        if (clean.isEmpty()) return
        _pendingCallLaterPrompt.value = PendingCallLaterPrompt(
            phoneNumber = clean,
            displayName = displayName.trim(),
            initialNote = initialNote.trim(),
        )
    }

    fun dismissCallLaterPrompt() {
        _pendingCallLaterPrompt.value = null
    }

    fun requestOpenQuickAliasReview() {
        _openQuickAliasReviewRequested.value = true
    }

    fun consumeOpenQuickAliasReviewRequest() {
        _openQuickAliasReviewRequested.value = false
    }

    private val _callQueueState = MutableStateFlow<CallQueueState?>(null)
    val callQueueStateFlow: StateFlow<CallQueueState?> = _callQueueState.asStateFlow()

    val calendarCallbackSuggestionsFlow: StateFlow<List<CalendarCallbackSuggestion>> = _todayCalendarEvents
        .map { events -> CalendarFreeSlotResolver.resolveSuggestions(events) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _pendingSharedContact = MutableStateFlow<ParsedBusinessCard?>(null)
    private val _openDriveBackupHubRequested = MutableStateFlow(false)
    val openDriveBackupHubRequestedFlow: StateFlow<Boolean> = _openDriveBackupHubRequested.asStateFlow()

    // Survives Activity recreation while SAF CreateDocument or Keyguard credential Activity is open
    private var pendingSafExportOptions: Pair<Set<VaultBackupCategory>, String?>? = null
    var pendingDeviceCredentialRequestId: String? = null
    private val _grantedDeviceCredentialRequestId = MutableStateFlow<String?>(null)
    val grantedDeviceCredentialRequestIdFlow: StateFlow<String?> = _grantedDeviceCredentialRequestId.asStateFlow()

    fun markDeviceCredentialGranted(requestId: String) {
        _grantedDeviceCredentialRequestId.value = requestId
    }

    fun consumeGrantedDeviceCredentialRequestId() {
        _grantedDeviceCredentialRequestId.value = null
    }

    fun storePendingVaultSafExport(categories: Set<VaultBackupCategory>, passphrase: String?) {
        pendingSafExportOptions = categories to passphrase
    }

    fun consumePendingVaultSafExport(): Pair<Set<VaultBackupCategory>, String?>? {
        val value = pendingSafExportOptions
        pendingSafExportOptions = null
        return value
    }

    fun requestOpenDriveBackupHub() {
        _openDriveBackupHubRequested.value = true
    }

    fun consumeOpenDriveBackupHubRequest() {
        _openDriveBackupHubRequested.value = false
    }
    val pendingSharedContact: StateFlow<ParsedBusinessCard?> = _pendingSharedContact.asStateFlow()

    private val _openVoiceMemosRequested = MutableStateFlow(false)
    val openVoiceMemosRequestedFlow: StateFlow<Boolean> = _openVoiceMemosRequested.asStateFlow()

    private var dismissedMeetingEventId: Long? = null

    private val _selectedTab = MutableStateFlow(PhoneTab.RECENTS)
    val selectedTab: StateFlow<PhoneTab> = _selectedTab.asStateFlow()

    private val _subDestination = MutableStateFlow(SubDestination.NONE)
    val subDestination: StateFlow<SubDestination> = _subDestination.asStateFlow()

    private val _recentsFilter = MutableStateFlow(RecentsFilter.ALL)
    val recentsFilter: StateFlow<RecentsFilter> = _recentsFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _dialpadOpen = MutableStateFlow(false)
    val dialpadOpen: StateFlow<Boolean> = _dialpadOpen.asStateFlow()

    private val _dialpadInput = MutableStateFlow("")
    val dialpadInput: StateFlow<String> = _dialpadInput.asStateFlow()

    private val _isDefaultDialer = MutableStateFlow(DefaultDialerHelper.isDefaultDialer(application))
    val isDefaultDialer: StateFlow<Boolean> = _isDefaultDialer.asStateFlow()

    private val _isCallScreeningHeld = MutableStateFlow(DefaultDialerHelper.isCallScreeningRoleHeld(application))
    val isCallScreeningHeld: StateFlow<Boolean> = _isCallScreeningHeld.asStateFlow()

    private val _prefillRulePattern = MutableStateFlow<String?>(null)
    val prefillRulePattern: StateFlow<String?> = _prefillRulePattern.asStateFlow()

    /** Emits today's date and again just after each local midnight, so day headers never go stale. */
    private val todayFlow: kotlinx.coroutines.flow.Flow<java.time.LocalDate> = kotlinx.coroutines.flow.flow {
        while (true) {
            val now = java.time.ZonedDateTime.now()
            emit(now.toLocalDate())
            val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            kotlinx.coroutines.delay(java.time.Duration.between(now, nextMidnight).toMillis() + 1_000L)
        }
    }

    private val _showTidiedRecents = MutableStateFlow(false)
    val showTidiedRecents: StateFlow<Boolean> = _showTidiedRecents.asStateFlow()

    fun setShowTidiedRecents(show: Boolean) {
        _showTidiedRecents.value = show
    }

    /** Recents after the filter chip and, when on, auto-tidy: the visible calls and how many were tidied. */
    private val filteredRecents: StateFlow<RecentsTidy.Result> = combine(
        callLogsFlow,
        _recentsFilter,
        settingsFlow,
        starredCallsFlow,
        _showTidiedRecents,
    ) { logs, filter, settings, starred, showTidied ->
        val iso = container.settingsRepository.resolveDefaultCountryIso()
        val isStarred = { entry: CallLogEntry ->
            starred.any { rec -> StarredCallsRepository.matchesEntry(rec, entry, iso) }
        }
        val filtered = CallLogGrouper.filterEntries(
            entries = logs,
            filter = filter,
            hideBlockedAndSpamInAll = settings.hideBlockedAndSpamInAllRecents,
            isStarred = isStarred,
        )
        if (settings.autoTidyRecentsEnabled && filter == RecentsFilter.ALL) {
            val tidied = RecentsTidy.apply(entries = filtered, defaultCountryIso = iso, isKept = isStarred)
            if (showTidied) RecentsTidy.Result(filtered, tidied.hiddenCount) else tidied
        } else {
            RecentsTidy.Result(filtered, 0)
        }
    // Same thread as before auto-tidy: a filter tap updates the list in the same frame (tidy is a
    // single pass over the call log).
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecentsTidy.Result(emptyList(), 0))

    /** One-off calls auto-tidy is hiding from All (0 when off or when they are being shown). */
    val tidiedRecentsCount: StateFlow<Int> = filteredRecents
        .map { it.hiddenCount }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val groupedCallLogs: StateFlow<List<GroupedCallLogItem>> = combine(
        filteredRecents,
        todayFlow,
    ) { result, today ->
        CallLogGrouper.group(result.visible, today = today)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val t9DialpadMatches: StateFlow<List<T9MatchResult>> = combine(
        _dialpadInput,
        contactsFlow,
        quickAliasesFlow,
    ) { digits, contacts, aliases ->
        if (digits.isBlank()) {
            emptyList()
        } else {
            val aliasSearchables = aliases.mapIndexed { idx, alias ->
                com.myphone.dialer.domain.search.SearchableContact(
                    id = -500_000L - idx,
                    displayName = "${alias.aliasName} (Alias)",
                    phoneNumbers = listOf(alias.displayNumber),
                    isFavorite = false,
                )
            }
            T9DialerSearchEngine.search(digits, contacts.map { it.toSearchable() } + aliasSearchables).take(6)
        }
    }.flowOn(BackgroundWork.cpu) // per key press over every contact: never on the main thread
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val textSearchContacts: StateFlow<List<PhoneContact>> = combine(
        _searchQuery,
        contactsFlow,
    ) { query, contacts ->
        if (query.isBlank()) emptyList()
        else {
            val matchedIds = T9DialerSearchEngine
                .filterContactsByText(query, contacts.map { it.toSearchable() })
                .map { it.id }
                .toSet()
            contacts.filter { it.id in matchedIds }
        }
    }.flowOn(BackgroundWork.cpu)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val textSearchCallNotes: StateFlow<List<CallNoteSearchResult>> = combine(
        _searchQuery,
        callNotesFlow,
        contactsFlow,
    ) { query, notes, contacts ->
        val q = query.trim()
        if (q.isEmpty()) return@combine emptyList()
        val iso = container.settingsRepository.resolveDefaultCountryIso()
        val folded = NumberSearchMatcher.foldForTextSearch(q)
        val hasDigits = q.count { it.isDigit() } >= 3
        notes.filter { note ->
            NumberSearchMatcher.foldForTextSearch(note.noteText).contains(folded) ||
                note.phoneNumber.contains(q, ignoreCase = true) ||
                (hasDigits && NumberSearchMatcher.matches(q, note.phoneNumber))
        }.map { note ->
            val matchedContact = contacts.firstOrNull { contact ->
                contact.phones.any { phone ->
                    PhoneNumberNormalizer.numbersMatch(phone.number, note.phoneNumber, iso)
                }
            }
            CallNoteSearchResult(
                note = note,
                displayName = matchedContact?.displayName,
            )
        }
    }.flowOn(BackgroundWork.cpu)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val universalSearchResults: StateFlow<UniversalSearchResults> = combine(
        _searchQuery,
        combine(contactsFlow, container.contactTagsRepository.tagsByPhoneKeyFlow, callNotesFlow) { c, t, n -> Triple(c, t, n) },
        combine(container.voiceNotesRepository.notesFlow, callLogsFlow, paymentLedgerFlow) { v, l, p -> Triple(v, l, p) },
    ) { query, first, second ->
        if (query.isBlank()) {
            UniversalSearchResults()
        } else {
            UniversalSearchEngine.search(
                query = query,
                contacts = first.first,
                contactTagsByPhoneKey = first.second,
                callNotes = first.third,
                voiceMemos = second.first,
                callLogs = second.second,
                payments = second.third,
                defaultCountryIso = container.settingsRepository.resolveDefaultCountryIso(),
            )
        }
    }.flowOn(BackgroundWork.cpu)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UniversalSearchResults())

    val frequentContacts: StateFlow<List<PhoneContact>> = combine(
        contactsFlow,
        callLogsFlow,
    ) { contacts, logs ->
        val counts = HashMap<String, Int>()
        for (log in logs) {
            if (log.type == CallDirectionType.BLOCKED) continue
            val key = log.number.filter { it.isDigit() }.takeLast(10)
            if (key.length >= 7) {
                counts[key] = (counts[key] ?: 0) + 1
            }
        }
        contacts
            .filter { !it.isFavorite }
            .mapNotNull { contact ->
                val score = contact.phones.maxOfOrNull { phone ->
                    counts[phone.number.filter { it.isDigit() }.takeLast(10)] ?: 0
                } ?: 0
                if (score > 0) contact to score else null
            }
            .sortedByDescending { it.second }
            .take(8)
            .map { it.first }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val callInsightsReport: StateFlow<CallInsightsReport> = combine(
        callLogsFlow,
        blockedLogsFlow,
        contactsFlow,
        settingsFlow,
    ) { logs, blocked, contacts, _ ->
        CallInsightsCalculator.compute(
            callLogs = logs,
            blockedLogs = blocked,
            contacts = contacts,
            defaultCountryIso = container.settingsRepository.resolveDefaultCountryIso(),
        )
    }
        .flowOn(BackgroundWork.cpu)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CallInsightsReport())

    private val refreshAllLock = Any()
    private var refreshAllRunning = false // guarded by refreshAllLock
    private var refreshAllRequestedAgain = false // guarded by refreshAllLock

    /**
     * Runs on every resume and after permission grants. Role checks and the auto-redial state machine
     * stay on the main thread; the ~20 repository reloads (call log with contact lookups, spam scoring,
     * notes, reminders...) run on IO so returning to MyPhone never janks. Overlapping requests coalesce.
     */
    fun refreshAll() {
        _isDefaultDialer.value = DefaultDialerHelper.isDefaultDialer(app)
        _isCallScreeningHeld.value = DefaultDialerHelper.isCallScreeningRoleHeld(app)
        AutoRedialController.restorePendingIfNeeded(app)
        synchronized(refreshAllLock) {
            if (refreshAllRunning) {
                refreshAllRequestedAgain = true
                return
            }
            refreshAllRunning = true
            refreshAllRequestedAgain = false
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    refreshRepositoriesBlocking()
                    // Checked and cleared under the same lock as refreshAll(), so a request that
                    // arrives as this pass finishes is never dropped.
                    val again = synchronized(refreshAllLock) {
                        val requested = refreshAllRequestedAgain
                        refreshAllRequestedAgain = false
                        if (!requested) refreshAllRunning = false
                        requested
                    }
                    if (!again) break
                }
            } catch (e: Throwable) {
                synchronized(refreshAllLock) { refreshAllRunning = false }
                throw e
            }
        }
    }

    private fun refreshRepositoriesBlocking() {
        container.contactsRepository.purgeExpiredLocalContacts()
        container.blockedNumbersRepository.refresh()
        container.ivrShortcutsRepository.refresh()
        container.callNotesRepository.refresh()
        container.speedDialRepository.refresh()
        container.preferredSimRepository.refresh()
        container.spamReputationRepository.refresh()
        container.callbackRemindersRepository.refresh()
        CallbackReminderScheduler.syncPendingReminders(app, container.callbackRemindersRepository)
        container.quickAliasesRepository.refresh()
        com.myphone.dialer.telecom.QuickAliasReminderScheduler.syncSchedule(app, container.quickAliasesRepository)
        container.tempAllowlistRepository.refresh()
        val curSettings = container.settingsRepository.readSnapshotBlocking()
        if (curSettings.dailyDigestEnabled) {
            com.myphone.dialer.telecom.DailyDigestScheduler.syncSchedule(
                context = app,
                enabled = true,
                hour = curSettings.dailyDigestHour,
                minute = curSettings.dailyDigestMinute,
            )
        }
        com.myphone.dialer.telecom.SafeExitCallScheduler.resyncIfScheduled(app)
        container.starredCallsRepository.refresh()
        container.paymentLedgerRepository.refresh()
        container.unsavedNudgeRepository.refresh()
        container.callLogRepository.refresh()
        container.voicemailRepository.refresh()
        refreshCalendarContext()
        refreshSystemSurfaces()
    }

    fun refreshCalendarContext() {
        val granted = container.calendarRepository.hasReadCalendarPermission()
        _hasCalendarPermission.value = granted
        if (!granted) {
            _upcomingMeetingDialIn.value = null
            _todayCalendarEvents.value = emptyList()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val events = runCatchingLogged {
                container.calendarRepository.queryTodayAndUpcomingEvents()
            }.getOrDefault(emptyList())
            _todayCalendarEvents.value = events
            val next = com.myphone.dialer.data.CalendarRepository.findNextMeetingDialIn(events)
            _upcomingMeetingDialIn.value = if (next != null && next.eventId == dismissedMeetingEventId) {
                null
            } else {
                next
            }
        }
    }

    fun presentSharedContactImport(card: ParsedBusinessCard) {
        _pendingSharedContact.value = card
    }

    fun dismissSharedContactImport() {
        _pendingSharedContact.value = null
    }

    /** Text shared with "Send to contact", waiting for the user to pick who gets it. */
    private val _pendingShareText = MutableStateFlow<String?>(null)
    val pendingShareText: StateFlow<String?> = _pendingShareText.asStateFlow()

    fun presentShareTextToContact(text: String) {
        _pendingShareText.value = text
    }

    fun dismissShareTextToContact() {
        _pendingShareText.value = null
    }

    /** A picture from "Use as → Contact photo", waiting for the user to pick the contact. */
    private val _pendingContactPhoto = MutableStateFlow(false)
    val pendingContactPhoto: StateFlow<Boolean> = _pendingContactPhoto.asStateFlow()

    fun presentContactPhotoPick() {
        _pendingContactPhoto.value = true
    }

    fun dismissContactPhotoPick() {
        _pendingContactPhoto.value = false
    }

    fun requestOpenVoiceMemosHub() {
        _openVoiceMemosRequested.value = true
    }

    fun consumeOpenVoiceMemosRequest() {
        _openVoiceMemosRequested.value = false
    }

    fun dismissNextMeetingCard() {
        dismissedMeetingEventId = _upcomingMeetingDialIn.value?.eventId
        _upcomingMeetingDialIn.value = null
    }

    fun dismissCompletedCallFollowUp() {
        CallManager.clearLastCompletedCall()
    }

    fun toggleStrictFocusShield(enabled: Boolean? = null) {
        viewModelScope.launch {
            val target = enabled ?: !container.settingsRepository.readSnapshotBlocking().isStrictFocusShieldActive()
            container.settingsRepository.setStrictFocusShield(
                enabled = target,
                durationMillis = SpamShieldTileService.STRICT_SHIELD_DURATION_MILLIS,
            )
            refreshSystemSurfaces()
        }
    }

    suspend fun exportTextToUri(uri: Uri, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        DocumentShareHelper.writeTextToUri(app.contentResolver, uri, content)
    }

    suspend fun exportCallLogCsvToUri(uri: Uri, filter: CallLogExportFilter): Result<Int> = withContext(Dispatchers.IO) {
        val entries = CallLogCsvExporter.filterEntries(callLogsFlow.value, filter)
        val csv = CallLogCsvExporter.exportCsv(callLogsFlow.value, filter)
        DocumentShareHelper.writeTextToUri(app.contentResolver, uri, csv).map { entries.size }
    }

    private fun refreshSystemSurfaces() {
        AppShortcutsPublisher.publish(app)
        SpeedDialWidgetProvider.updateAll(app)
        FollowUpWidgetProvider.updateAllAsync(app)
    }

    fun selectTab(tab: PhoneTab) {
        // Tabs live under the main screen; a tab switch requested from a sub-screen must show it.
        closeAllSubDestinations()
        _selectedTab.value = tab
    }

    /** Sub-screens opened from another sub-screen (Settings -> Blocked numbers) return to it on Back. */
    private val subDestinationBackStack = ArrayDeque<SubDestination>()

    fun openSubDestination(dest: SubDestination) {
        val current = _subDestination.value
        if (current != SubDestination.NONE && current != dest) {
            subDestinationBackStack.remove(dest)
            subDestinationBackStack.addLast(current)
        }
        _subDestination.value = dest
    }

    fun closeSubDestination() {
        _subDestination.value = subDestinationBackStack.removeLastOrNull() ?: SubDestination.NONE
        _prefillRulePattern.value = null
    }

    fun closeAllSubDestinations() {
        subDestinationBackStack.clear()
        _subDestination.value = SubDestination.NONE
        _prefillRulePattern.value = null
    }

    fun openBlockedRulesWithPattern(pattern: String) {
        _prefillRulePattern.value = pattern
        _subDestination.value = SubDestination.BLOCKED_NUMBERS
    }

    fun consumePrefillRulePattern() {
        _prefillRulePattern.value = null
    }

    fun setRecentsFilter(filter: RecentsFilter) {
        _recentsFilter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun openDialpad(prefillNumber: String? = null) {
        // The dialpad overlay only exists on the main screen: a tel: link or "Edit before call" from
        // Settings/Call history/Blocked numbers must not fill an invisible dialpad.
        closeAllSubDestinations()
        if (prefillNumber != null) {
            _dialpadInput.value = prefillNumber
        }
        _dialpadOpen.value = true
    }

    fun closeDialpad() {
        _dialpadOpen.value = false
    }

    fun appendDialpadChar(ch: Char) {
        _dialpadInput.value += ch
    }

    fun setDialpadInput(value: String) {
        _dialpadInput.value = value
    }

    fun backspaceDialpad() {
        val current = _dialpadInput.value
        if (current.isNotEmpty()) {
            _dialpadInput.value = current.dropLast(1)
        }
    }

    fun clearDialpad() {
        _dialpadInput.value = ""
    }

    // Contacts actions. Saves write to Android's contacts provider: run them off the main thread
    // (the screens don't wait for the result; the lists update when the write lands).
    fun saveContact(
        displayName: String,
        phoneNumber: String,
        numberType: String = "Mobile",
        isFavorite: Boolean = false,
        email: String = "",
        notes: String? = null,
        existing: PhoneContact? = null,
        expiresAtMillis: Long? = null,
        postalAddress: String = existing?.postalAddress.orEmpty(),
        birthday: String? = existing?.birthday,
        anniversary: String? = existing?.anniversary,
    ) {
        viewModelScope.launch(BackgroundWork.io) {
            runCatchingLogged {
                saveContactNow(
                    displayName, phoneNumber, numberType, isFavorite, email, notes, existing,
                    expiresAtMillis, postalAddress, birthday, anniversary,
                )
            }
        }
    }

    private fun saveContactNow(
        displayName: String,
        phoneNumber: String,
        numberType: String = "Mobile",
        isFavorite: Boolean = false,
        email: String = "",
        notes: String? = null,
        existing: PhoneContact? = null,
        expiresAtMillis: Long? = null,
        postalAddress: String = existing?.postalAddress.orEmpty(),
        birthday: String? = existing?.birthday,
        anniversary: String? = existing?.anniversary,
    ): Boolean {
        val ok = container.contactsRepository.saveContact(
            displayName = displayName,
            phoneNumber = phoneNumber,
            numberType = numberType,
            isFavorite = isFavorite,
            email = email,
            notes = notes,
            existingContact = existing,
            expiresAtMillis = expiresAtMillis,
            postalAddress = postalAddress,
            birthday = birthday,
            anniversary = anniversary,
        )
        if (ok && expiresAtMillis == null) {
            container.quickAliasesRepository.deleteAliasForNumber(phoneNumber, resolveDefaultCountryIso())
            com.myphone.dialer.telecom.QuickAliasReminderScheduler.syncSchedule(app, container.quickAliasesRepository)
        }
        container.callLogRepository.requestRefresh()
        return ok
    }

    fun saveContactWithUpi(
        displayName: String,
        phoneNumber: String,
        numberType: String = "Mobile",
        isFavorite: Boolean = false,
        email: String = "",
        notes: String? = null,
        existing: PhoneContact? = null,
        expiresAtMillis: Long? = null,
        postalAddress: String = existing?.postalAddress.orEmpty(),
        upiId: String = "",
        birthday: String? = existing?.birthday,
        anniversary: String? = existing?.anniversary,
    ) {
        viewModelScope.launch(BackgroundWork.io) {
            runCatchingLogged {
                saveContactWithUpiNow(
                    displayName, phoneNumber, numberType, isFavorite, email, notes, existing,
                    expiresAtMillis, postalAddress, upiId, birthday, anniversary,
                )
            }
        }
    }

    private fun saveContactWithUpiNow(
        displayName: String,
        phoneNumber: String,
        numberType: String,
        isFavorite: Boolean,
        email: String,
        notes: String?,
        existing: PhoneContact?,
        expiresAtMillis: Long?,
        postalAddress: String,
        upiId: String,
        birthday: String?,
        anniversary: String?,
    ) {
        val ok = saveContactNow(
            displayName = displayName,
            phoneNumber = phoneNumber,
            numberType = numberType,
            isFavorite = isFavorite,
            email = email,
            notes = notes,
            existing = existing,
            expiresAtMillis = expiresAtMillis,
            postalAddress = postalAddress,
            birthday = birthday,
            anniversary = anniversary,
        )
        if (ok && phoneNumber.isNotBlank()) {
            val iso = resolveDefaultCountryIso()
            if (upiId.isBlank()) {
                container.contactUpiRepository.deleteUpiId(phoneNumber, iso)
            } else {
                container.contactUpiRepository.setUpiId(phoneNumber, upiId, iso)
            }
        }
    }

    /**
     * Makes [phone] the contact's default number (stored on the contact, like Google Contacts does),
     * so calling the contact stops asking which number to use.
     */
    fun setDefaultNumber(contact: PhoneContact, phone: com.myphone.dialer.data.ContactPhone) {
        viewModelScope.launch(BackgroundWork.io) {
            runCatchingLogged { container.contactsRepository.setDefaultNumber(contact, phone.number) }
        }
    }

    /** Removes the contact's default number: calling the contact asks which number again. */
    fun clearDefaultNumber(contact: PhoneContact) {
        viewModelScope.launch(BackgroundWork.io) {
            runCatchingLogged { container.contactsRepository.clearDefaultNumber(contact) }
        }
    }

    fun toggleFavorite(contact: PhoneContact) {
        viewModelScope.launch(BackgroundWork.io) {
            runCatchingLogged {
                container.contactsRepository.toggleFavorite(contact)
                refreshSystemSurfaces()
            }
        }
    }

    fun deleteContact(contact: PhoneContact) {
        viewModelScope.launch(BackgroundWork.io) {
            container.contactsRepository.deleteContact(contact)
            container.callLogRepository.requestRefresh()
            withContext(Dispatchers.Main.immediate) { refreshSystemSurfaces() }
        }
    }

    // Call log actions
    fun deleteCallEntry(entry: CallLogEntry) {
        deleteCallEntries(listOf(entry))
    }

    /** One delete and one Recents reload for a whole group, off the main thread. */
    fun deleteCallEntries(entries: List<CallLogEntry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch(BackgroundWork.io) { container.callLogRepository.deleteEntries(entries) }
    }

    fun clearCallHistory() {
        viewModelScope.launch(BackgroundWork.io) { container.callLogRepository.clearAll() }
    }

    // Voicemail actions
    fun markVoicemailRead(item: VoicemailItem) {
        container.voicemailRepository.markRead(item)
    }

    fun deleteVoicemail(item: VoicemailItem) {
        container.voicemailRepository.delete(item)
    }

    // Blocking & wildcard rule actions
    /** Past-call re-marking after block-list changes: one job at a time, in the order the changes were made. */
    private val blockingHistoryQueue = BackgroundWork.serialIo()

    private fun applyBlockingChangesImmediately(
        addedOrEnabledRules: List<BlockRule> = emptyList(),
        removedOrDisabledRuleIds: List<Long> = emptyList(),
    ) {
        val iso = resolveDefaultCountryIso()
        val allowBypass = container.settingsRepository.currentSettings.allowContactsBypassPatterns
        // Re-marking past calls reads the whole call log: off the main thread, one change at a time
        // and in order (block then unblock must end unblocked).
        viewModelScope.launch(blockingHistoryQueue) {
            runCatchingLogged {
                val rawIncoming = container.callLogRepository.readRawIncomingCandidates()
                if (removedOrDisabledRuleIds.isNotEmpty()) {
                    container.blockedNumbersRepository.pruneRetroactiveBlockedLogs(
                        ruleIds = removedOrDisabledRuleIds,
                        rawIncomingCalls = rawIncoming,
                        defaultCountryIso = iso,
                    )
                }
                // Only rules that are still there and on by now (a later change may have removed them).
                val liveEnabledRuleIds = container.blockedNumbersRepository.getRulesSnapshot()
                    .filter { it.enabled }
                    .mapTo(HashSet()) { it.id }
                addedOrEnabledRules.filter { it.enabled && it.id in liveEnabledRuleIds }.forEach { rule ->
                    container.blockedNumbersRepository.applyRuleToHistoricalIncomingCalls(
                        rule = rule,
                        candidateCalls = rawIncoming,
                        defaultCountryIso = iso,
                        allowContactsBypassPatterns = allowBypass,
                    )
                }
            }
            container.callLogRepository.requestRefresh()
        }

        val followUp = CallManager.lastCompletedCall.value
        if (followUp != null) {
            val isSaved = container.contactsRepository.lookupDisplayName(followUp.number) != null
            if (evaluateTestNumber(followUp.number, isSavedContact = isSaved) is BlockDecision.Blocked) {
                CallManager.clearLastCompletedCall()
            }
        }

        val ringingCall = CallManager.uiState.value.primaryCall?.takeIf {
            it.state == Call.STATE_RINGING || it.state == Call.STATE_SIMULATED_RINGING
        }
        val appContext = getApplication<MyPhoneApplication>()
        // Never reject an emergency callback (or a call in the window after an emergency call).
        val emergencyRelated = ringingCall != null && (
            CallManager.isEmergencyRelatedCall(ringingCall.id) ||
                com.myphone.dialer.telecom.EmergencyCallGuard.shouldBypassBlocking(appContext, null, ringingCall.number)
            )
        if (ringingCall != null && !emergencyRelated) {
            val isSaved = container.contactsRepository.lookupDisplayName(ringingCall.number) != null
            if (evaluateTestNumber(ringingCall.number, isSavedContact = isSaved) is BlockDecision.Blocked) {
                // Call state is owned by the main thread (Telecom callbacks); rule imports run on IO.
                // Only reject the call that was checked, if it is still the one ringing.
                val rejectIfStillRinging = {
                    val current = CallManager.uiState.value.primaryCall
                    if (current?.id == ringingCall.id &&
                        (current.state == Call.STATE_RINGING || current.state == Call.STATE_SIMULATED_RINGING)
                    ) {
                        CallManager.rejectPrimaryCall(context = appContext)
                    }
                }
                if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                    rejectIfStillRinging()
                } else {
                    android.os.Handler(android.os.Looper.getMainLooper()).post { rejectIfStillRinging() }
                }
            }
        }
    }

    fun addBlockRule(
        rawPattern: String,
        label: String,
        expiresAtMillis: Long? = null,
    ): AddRuleResult {
        val result = container.blockedNumbersRepository.addRule(
            rawPattern = rawPattern,
            label = label,
            expiresAtMillis = expiresAtMillis,
        )
        when (result) {
            is AddRuleResult.Success ->
                applyBlockingChangesImmediately(addedOrEnabledRules = listOf(result.rule))
            is AddRuleResult.Duplicate ->
                if (result.existingRule.enabled) {
                    applyBlockingChangesImmediately(addedOrEnabledRules = listOf(result.existingRule))
                } else {
                    container.callLogRepository.requestRefresh()
                }
            is AddRuleResult.ValidationError ->
                container.callLogRepository.requestRefresh()
        }
        return result
    }

    fun updateBlockRule(
        ruleId: Long,
        rawPattern: String,
        label: String,
        enabled: Boolean,
        expiresAtMillis: Long? = null,
    ): AddRuleResult {
        val result = container.blockedNumbersRepository.updateRule(
            ruleId = ruleId,
            rawPattern = rawPattern,
            label = label,
            enabled = enabled,
            expiresAtMillis = expiresAtMillis,
        )
        if (result is AddRuleResult.Success) {
            applyBlockingChangesImmediately(
                addedOrEnabledRules = if (enabled) listOf(result.rule) else emptyList(),
                removedOrDisabledRuleIds = listOf(ruleId),
            )
        }
        return result
    }

    fun toggleBlockRule(ruleId: Long, enabled: Boolean) {
        container.blockedNumbersRepository.setRuleEnabled(ruleId, enabled)
        if (enabled) {
            val rule = container.blockedNumbersRepository.getRulesSnapshot().firstOrNull { it.id == ruleId }
            applyBlockingChangesImmediately(addedOrEnabledRules = listOfNotNull(rule))
        } else {
            applyBlockingChangesImmediately(removedOrDisabledRuleIds = listOf(ruleId))
        }
    }

    fun deleteBlockRule(ruleId: Long) {
        container.blockedNumbersRepository.deleteRule(ruleId)
        applyBlockingChangesImmediately(removedOrDisabledRuleIds = listOf(ruleId))
    }

    fun unblockNumber(number: String) {
        val removedRuleIds = container.blockedNumbersRepository.unblockExactNumber(number)
        applyBlockingChangesImmediately(removedOrDisabledRuleIds = removedRuleIds)
    }

    fun isExactNumberBlocked(number: String): Boolean =
        container.blockedNumbersRepository.isExactNumberBlocked(number)

    fun clearBlockedHistory() {
        container.blockedNumbersRepository.clearBlockedLogs()
        container.callLogRepository.requestRefresh()
    }

    fun evaluateTestNumber(rawNumber: String, isSavedContact: Boolean = false): BlockDecision {
        return container.blockedNumbersRepository.evaluateIncomingNumber(
            rawNumber = rawNumber,
            isSavedContact = isSavedContact,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        )
    }

    fun evaluateTestNumberDetailed(
        rawNumber: String,
        isSavedContact: Boolean = false,
    ): Pair<BlockDecision, SpamAssessment> {
        return container.blockedNumbersRepository.evaluateIncomingWithSpam(
            rawNumber = rawNumber,
            isSavedContact = isSavedContact,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        )
    }

    fun reportSpam(
        rawNumber: String,
        category: SpamCategory = SpamCategory.OTHER,
        alsoBlock: Boolean = false,
    ) {
        container.spamReputationRepository.reportSpam(rawNumber = rawNumber, category = category)
        if (alsoBlock) {
            val res = container.blockedNumbersRepository.addRule(
                rawPattern = rawNumber,
                label = "Spam (${category.displayName})",
            )
            val addedRule = (res as? AddRuleResult.Success)?.rule
                ?: (res as? AddRuleResult.Duplicate)?.existingRule?.takeIf { it.enabled }
            applyBlockingChangesImmediately(addedOrEnabledRules = listOfNotNull(addedRule))
        } else {
            container.callLogRepository.requestRefresh()
            val followUp = CallManager.lastCompletedCall.value
            if (followUp != null && PhoneNumberNormalizer.numbersMatch(followUp.number, rawNumber, resolveDefaultCountryIso())) {
                CallManager.clearLastCompletedCall()
            }
        }
    }

    fun markNotSpam(rawNumber: String) {
        container.spamReputationRepository.markNotSpam(rawNumber)
        container.callLogRepository.requestRefresh()
    }

    fun assessSpamForNumber(
        rawNumber: String,
        isSavedContact: Boolean = false,
    ): SpamAssessment {
        return container.spamReputationRepository.assessNumber(
            rawNumber = rawNumber,
            isSavedContact = isSavedContact,
        )
    }

    suspend fun exportRulesToUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        container.blockedNumbersRepository.exportRulesToUri(
            contentResolver = getApplication<MyPhoneApplication>().contentResolver,
            uri = uri,
        )
    }

    suspend fun importRulesFromUri(uri: Uri): Result<BlockedNumbersRepository.ImportResult> =
        withContext(Dispatchers.IO) {
            val result = container.blockedNumbersRepository.importRulesFromUri(
                contentResolver = getApplication<MyPhoneApplication>().contentResolver,
                uri = uri,
            )
            if ((result.getOrNull()?.imported ?: 0) > 0) {
                val activeRules = container.blockedNumbersRepository.getRulesSnapshot().filter { it.enabled }
                applyBlockingChangesImmediately(addedOrEnabledRules = activeRules)
            }
            result
        }

    // Settings updates
    fun setBlockUnknownPrivate(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setBlockUnknownPrivate(enabled)
    }

    fun setAllowContactsBypassPatterns(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setAllowContactsBypassPatterns(enabled)
        container.callLogRepository.requestRefresh()
    }

    fun setFilterSuspectedSpam(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setFilterSuspectedSpam(enabled)
    }

    fun setShowCallerAndSpamId(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setShowCallerAndSpamId(enabled)
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch {
        container.settingsRepository.setThemeMode(mode)
    }

    fun setDynamicColorEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setDynamicColorEnabled(enabled)
    }

    fun setContactSortOrder(order: ContactSortOrder) = viewModelScope.launch {
        container.settingsRepository.setContactSortOrder(order)
    }

    fun setNameDisplayFormat(format: NameDisplayFormat) = viewModelScope.launch {
        container.settingsRepository.setNameDisplayFormat(format)
    }

    fun setDialpadTonesEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setDialpadTonesEnabled(enabled)
    }

    fun setVibrateOnCallActions(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setVibrateOnCallActions(enabled)
    }

    fun setVoicemailNumber(number: String) = viewModelScope.launch {
        container.settingsRepository.setVoicemailNumber(number)
    }

    fun setQuickResponses(responses: List<String>) = viewModelScope.launch {
        container.settingsRepository.setQuickResponses(responses)
    }

    fun setAllowRepeatCallerBreakthrough(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setAllowRepeatCallerBreakthrough(enabled)
    }

    fun setBlockingScheduleMode(mode: BlockingScheduleMode) = viewModelScope.launch {
        container.settingsRepository.setBlockingScheduleMode(mode)
        container.blockedNumbersRepository.reconcileSystemBlockedNumbers()
    }

    fun setCustomScheduleWindow(startMinute: Int, endMinute: Int) = viewModelScope.launch {
        container.settingsRepository.setCustomScheduleWindow(startMinute, endMinute)
    }

    fun setFlipToSilenceEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setFlipToSilenceEnabled(enabled)
    }

    fun setCallerIdAnnouncerMode(mode: CallerIdAnnouncerMode) = viewModelScope.launch {
        container.settingsRepository.setCallerIdAnnouncerMode(mode)
    }

    fun setSpamProtectionMode(mode: SpamProtectionMode) = viewModelScope.launch {
        container.settingsRepository.setSpamProtectionMode(mode)
    }

    fun setStrictTelemarketerScreening(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setStrictTelemarketerScreening(enabled)
        container.callLogRepository.requestRefresh()
    }

    fun setHideBlockedAndSpamInAllRecents(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setHideBlockedAndSpamInAllRecents(enabled)
    }

    fun setWorkContactsQuietEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setWorkContactsQuietEnabled(enabled)
    }

    fun setNoSignalFallbackEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setNoSignalFallbackEnabled(enabled)
    }

    fun setResumeMusicAfterCallsEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setResumeMusicAfterCallsEnabled(enabled)
    }

    fun setClientCallCalendarLogEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setClientCallCalendarLogEnabled(enabled)
    }

    fun setOutOfOfficeAutoReplyEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setOutOfOfficeAutoReplyEnabled(enabled)
    }

    fun setDrivingAutoReplyEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setDrivingAutoReplyEnabled(enabled)
    }

    fun setAutoTidyRecentsEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setAutoTidyRecentsEnabled(enabled)
    }

    fun setDoubleCallGuardEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setDoubleCallGuardEnabled(enabled)
    }

    fun setLowBatteryCallHelperEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setLowBatteryCallHelperEnabled(enabled)
    }

    fun setHoldReminderEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setHoldReminderEnabled(enabled)
    }

    fun setAssistedDialingEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setAssistedDialingEnabled(enabled)
    }

    fun setWrongNumberCheckEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setWrongNumberCheckEnabled(enabled)
    }

    fun setVibrateOnCallConnected(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setVibrateOnCallConnected(enabled)
    }

    fun setAutoSpeakerWhenFlatEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setAutoSpeakerWhenFlatEnabled(enabled)
    }

    fun setPersonalUpi(upiId: String, name: String) = viewModelScope.launch {
        container.settingsRepository.setPersonalUpi(upiId, name)
    }

    fun setHeadsetAutoAnswerMode(mode: HeadsetAutoAnswerMode) = viewModelScope.launch {
        container.settingsRepository.setHeadsetAutoAnswerMode(mode)
    }

    fun setHeadsetAutoAnswerDelaySeconds(seconds: Int) = viewModelScope.launch {
        container.settingsRepository.setHeadsetAutoAnswerDelaySeconds(seconds)
    }

    fun setRaiseToEarSwitchEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setRaiseToEarSwitchEnabled(enabled)
    }

    fun setSimRoutingRules(rules: List<SimRoutingRule>) = viewModelScope.launch {
        container.settingsRepository.setSimRoutingRules(rules)
    }

    fun setFocusShieldAutoReplyEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setFocusShieldAutoReplyEnabled(enabled)
    }

    fun setFocusShieldAutoReplyMessage(message: String) = viewModelScope.launch {
        container.settingsRepository.setFocusShieldAutoReplyMessage(message)
    }

    fun setDeliveryPass(
        enabled: Boolean,
        durationMillis: Long = 30L * 60_000L,
    ) = viewModelScope.launch {
        container.settingsRepository.setDeliveryPass(enabled = enabled, durationMillis = durationMillis)
    }

    fun setVipUrgentRingMode(mode: VipUrgentRingMode) = viewModelScope.launch {
        container.settingsRepository.setVipUrgentRingMode(mode)
    }

    fun setAutoSilenceUnknownDuringMeetings(enabled: Boolean) = viewModelScope.launch {
        container.settingsRepository.setAutoSilenceUnknownDuringMeetings(enabled)
    }

    fun readLocalVaultInventory(): VaultInventorySnapshot =
        container.vaultBackupRepository.readLocalInventory()

    fun buildVaultBackupJson(
        selectedCategories: Set<VaultBackupCategory> = VaultBackupCategory.entries.toSet(),
    ): String {
        val json = container.vaultBackupRepository.exportVaultJson(selectedCategories = selectedCategories)
        viewModelScope.launch { container.settingsRepository.markVaultBackedUp() }
        return json
    }

    fun buildEncryptedVaultBackupJson(
        passphrase: String,
        selectedCategories: Set<VaultBackupCategory> = VaultBackupCategory.entries.toSet(),
    ): Result<String> {
        val result = container.vaultBackupRepository.exportEncryptedVaultJson(
            passphrase = passphrase,
            selectedCategories = selectedCategories,
        )
        if (result.isSuccess) {
            viewModelScope.launch { container.settingsRepository.markVaultBackedUp() }
        }
        return result
    }

    suspend fun buildVaultBackupPayloadForDrive(
        selectedCategories: Set<VaultBackupCategory> = VaultBackupCategory.entries.toSet(),
        passphrase: String? = null,
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val fileName = com.myphone.dialer.domain.export.VaultBackupCapabilityAdapter
            .buildTimestampedFilename(encrypted = !passphrase.isNullOrEmpty())
        if (!passphrase.isNullOrEmpty()) {
            container.vaultBackupRepository.exportEncryptedVaultJson(
                passphrase = passphrase,
                selectedCategories = selectedCategories,
            ).map { encrypted -> fileName to encrypted }
        } else {
            runCatchingLogged {
                fileName to container.vaultBackupRepository.exportVaultJson(selectedCategories = selectedCategories)
            }
        }
    }

    fun markVaultBackedUp() {
        viewModelScope.launch { container.settingsRepository.markVaultBackedUp() }
    }

    fun dismissVaultBackupNudge() {
        viewModelScope.launch { container.settingsRepository.dismissVaultBackupNudge() }
    }

    fun hasLocalVaultData(): Boolean =
        container.blockedNumbersRepository.getRulesSnapshot().isNotEmpty() ||
            container.callNotesRepository.getNotesSnapshot().isNotEmpty() ||
            container.paymentLedgerRepository.readAll().isNotEmpty() ||
            container.quickSnippetsRepository.getAllSnapshot().isNotEmpty() ||
            container.talkingPointsRepository.getAllSnapshot().isNotEmpty() ||
            container.callbackRemindersRepository.getAllRemindersSnapshot().isNotEmpty()

    fun dismissOccasion(dismissKey: String) {
        _dismissedOccasionKeys.value = _dismissedOccasionKeys.value + dismissKey
    }

    fun toggleVipContact(contact: PhoneContact) {
        val primary = contact.primaryNumber.trim()
        if (primary.isEmpty()) return
        val iso = resolveDefaultCountryIso()
        val currentlyVip = container.contactTagsRepository.isVipContact(contact, iso)
        contact.phones.forEach { phone ->
            if (currentlyVip) {
                container.contactTagsRepository.removeTag(phone.number, ContactTagsRepository.VIP_TAG, iso)
            }
        }
        if (!currentlyVip) {
            container.contactTagsRepository.addTag(primary, ContactTagsRepository.VIP_TAG, iso)
        }
    }

    fun sendTraiDndReport(
        smsBody: String,
        simLabel: String? = null,
    ): Boolean {
        val subId = resolveSubscriptionIdForSimLabel(simLabel)
        return com.myphone.dialer.domain.spam.TraiDndReporter.sendTraiReport(
            context = app,
            smsBody = smsBody,
            subscriptionId = subId,
        )
    }

    private fun resolveSubscriptionIdForSimLabel(simLabel: String?): Int? {
        if (simLabel.isNullOrBlank()) return null
        val match = container.preferredSimRepository.getAvailableSimOptions(app)
            .firstOrNull { it.label.equals(simLabel, ignoreCase = true) }
            ?: return null
        val parsed = match.accountId.toIntOrNull()
        if (parsed != null && parsed >= 0) return parsed
        val hasPhoneState = androidx.core.content.ContextCompat.checkSelfPermission(
            app,
            android.Manifest.permission.READ_PHONE_STATE,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return null
        return runCatchingLogged {
            val sm = app.getSystemService(android.telephony.SubscriptionManager::class.java)
            @Suppress("DEPRECATION")
            val subs = sm?.activeSubscriptionInfoList.orEmpty()
            selectSubscriptionIdForSimOption(simLabel, match, subs)
        }.getOrNull()
    }

    // Callback reminders
    fun scheduleCallbackReminder(
        phoneNumber: String,
        displayName: String,
        noteText: String,
        remindAtMillis: Long,
        recurrence: com.myphone.dialer.data.CallbackReminderRecurrence = com.myphone.dialer.data.CallbackReminderRecurrence.NONE,
    ): CallbackReminder? {
        val created = container.callbackRemindersRepository.scheduleReminder(
            phoneNumber = phoneNumber,
            displayName = displayName,
            noteText = noteText,
            remindAtMillis = remindAtMillis,
            defaultCountryIso = resolveDefaultCountryIso(),
            recurrence = recurrence,
        )
        if (created != null) {
            CallbackReminderScheduler.schedule(app, created)
        }
        refreshSystemSurfaces()
        return created
    }

    fun snoozeCallbackReminder(reminderId: Long, snoozeMinutes: Int = 15) {
        CallNotificationManager.cancelCallbackReminderNotification(app, reminderId)
        val updated = container.callbackRemindersRepository.snoozeReminder(reminderId, snoozeMinutes)
        if (updated != null) {
            CallbackReminderScheduler.schedule(app, updated)
        }
        refreshSystemSurfaces()
    }

    /**
     * [dueOccurrenceMillis] is the time of the occurrence the user is acting on (from the due-reminder
     * dialog). If a repeating reminder has already moved past it, it is not advanced a second time.
     */
    fun completeCallbackReminder(reminderId: Long, dueOccurrenceMillis: Long? = null) {
        CallNotificationManager.cancelCallbackReminderNotification(app, reminderId)
        if (isOccurrenceAlreadyAdvanced(reminderId, dueOccurrenceMillis)) {
            refreshSystemSurfaces()
            return
        }
        CallbackReminderScheduler.cancel(app, reminderId)
        val nextRecurring = container.callbackRemindersRepository.completeOrAdvanceReminder(reminderId)
        if (nextRecurring != null) {
            CallbackReminderScheduler.schedule(app, nextRecurring)
        }
        refreshSystemSurfaces()
    }

    fun dismissCallbackReminder(reminderId: Long, dueOccurrenceMillis: Long? = null) {
        CallNotificationManager.cancelCallbackReminderNotification(app, reminderId)
        if (isOccurrenceAlreadyAdvanced(reminderId, dueOccurrenceMillis)) {
            refreshSystemSurfaces()
            return
        }
        CallbackReminderScheduler.cancel(app, reminderId)
        val nextRecurring = container.callbackRemindersRepository.dismissOrAdvanceReminder(reminderId)
        if (nextRecurring != null) {
            CallbackReminderScheduler.schedule(app, nextRecurring)
        }
        refreshSystemSurfaces()
    }

    /** True while this exact occurrence of the reminder is still waiting for the user. */
    fun isStillDue(reminder: CallbackReminder): Boolean {
        val current = container.callbackRemindersRepository.getReminderById(reminder.id) ?: return false
        return current.status == CallbackReminderStatus.PENDING && current.remindAtMillis == reminder.remindAtMillis
    }

    private fun isOccurrenceAlreadyAdvanced(reminderId: Long, dueOccurrenceMillis: Long?): Boolean {
        if (dueOccurrenceMillis == null) return false
        val current = container.callbackRemindersRepository.getReminderById(reminderId) ?: return false
        return current.status == CallbackReminderStatus.PENDING &&
            current.recurrence != CallbackReminderRecurrence.NONE &&
            current.remindAtMillis != dueOccurrenceMillis
    }

    fun deleteCallbackReminder(reminderId: Long) {
        CallbackReminderScheduler.cancel(app, reminderId)
        CallNotificationManager.cancelCallbackReminderNotification(app, reminderId)
        container.callbackRemindersRepository.deleteReminder(reminderId)
        refreshSystemSurfaces()
    }


    // MyPhone Vault SAF export / import (supports encrypted .myphone, legacy .json, selective categories, preview & Merge/Replace)
    suspend fun exportVaultToUri(
        uri: Uri,
        passphrase: String? = null,
        selectedCategories: Set<VaultBackupCategory> = VaultBackupCategory.entries.toSet(),
    ): Result<VaultExportSummary> = withContext(Dispatchers.IO) {
        container.vaultBackupRepository.exportVaultToUri(
            contentResolver = app.contentResolver,
            uri = uri,
            passphrase = passphrase,
            selectedCategories = selectedCategories,
        )
    }

    suspend fun inspectVaultFromUri(
        uri: Uri,
        passphrase: String? = null,
    ): Result<VaultBackupPreview> = withContext(Dispatchers.IO) {
        val capabilities = VaultDeviceCapabilities.detect(app)
        container.vaultBackupRepository.inspectVaultFromUri(
            contentResolver = app.contentResolver,
            uri = uri,
            passphrase = passphrase,
            deviceCapabilities = capabilities,
        )
    }

    suspend fun applyVaultPreview(
        preview: VaultBackupPreview,
        selectedCategories: Set<VaultBackupCategory>,
        replaceExisting: Boolean,
    ): Result<VaultImportSummary> = withContext(Dispatchers.IO) {
        val capabilities = VaultDeviceCapabilities.detect(app)
        val result = container.vaultBackupRepository.applyVaultPreview(
            preview = preview,
            selectedCategories = selectedCategories,
            replaceExisting = replaceExisting,
            deviceCapabilities = capabilities,
        )
        if (result.isSuccess) {
            refreshAllAfterVaultRestore()
        }
        result
    }

    suspend fun importVaultFromUri(
        uri: Uri,
        passphrase: String? = null,
    ): Result<VaultImportSummary> = withContext(Dispatchers.IO) {
        val result = container.vaultBackupRepository.importVaultFromUri(
            contentResolver = app.contentResolver,
            uri = uri,
            passphrase = passphrase,
        )
        if (result.isSuccess) {
            refreshAllAfterVaultRestore()
        }
        result
    }

    private fun refreshAllAfterVaultRestore() {
        container.contactsRepository.refresh()
        container.blockedNumbersRepository.refresh()
        // Restored settings can change the blocking schedule and VIP passes: re-derive which exact
        // rules belong in Android's own blocked-number list (otherwise they stay blocked 24/7).
        container.blockedNumbersRepository.reconcileSystemBlockedNumbers()
        container.ivrShortcutsRepository.refresh()
        container.callNotesRepository.refresh()
        container.speedDialRepository.refresh()
        container.preferredSimRepository.refresh()
        container.spamReputationRepository.refresh()
        container.stayInTouchRepository.refresh()
        container.callbackRemindersRepository.refresh()
        CallbackReminderScheduler.syncPendingReminders(app, container.callbackRemindersRepository)
        container.quickAliasesRepository.refresh()
        com.myphone.dialer.telecom.QuickAliasReminderScheduler.syncSchedule(app, container.quickAliasesRepository)
        container.tempAllowlistRepository.refresh()
        val updated = container.settingsRepository.readSnapshotBlocking()
        com.myphone.dialer.telecom.DailyDigestScheduler.syncSchedule(
            context = app,
            enabled = updated.dailyDigestEnabled,
            hour = updated.dailyDigestHour,
            minute = updated.dailyDigestMinute,
        )
        container.contactUpiRepository.refresh()
        container.contactTagsRepository.refresh()
        container.starredCallsRepository.refresh()
        container.paymentLedgerRepository.refresh()
        container.quickSnippetsRepository.refresh()
        container.talkingPointsRepository.refresh()
        container.contactCallPrefsRepository.refresh()
        container.callLogRepository.refresh()
        refreshSystemSurfaces()
    }

    // IVR shortcuts
    fun saveIvrShortcut(
        phoneNumber: String,
        label: String,
        dtmfSequence: String,
        existingId: Long? = null,
    ) {
        container.ivrShortcutsRepository.saveShortcut(
            phoneNumber = phoneNumber,
            label = label,
            dtmfSequence = dtmfSequence,
            existingId = existingId,
        )
    }

    fun deleteIvrShortcut(id: Long) {
        container.ivrShortcutsRepository.deleteShortcut(id)
    }

    // Call notes
    fun saveCallLogNote(entry: CallLogEntry, noteText: String) {
        container.callNotesRepository.saveCallLogNote(entry, noteText)
        container.callLogRepository.requestRefresh()
    }

    fun deleteCallLogNote(entry: CallLogEntry) {
        val matched = container.callNotesRepository.resolveNotesByCallEntry(listOf(entry))[entry.id]
        if (matched != null) {
            container.callNotesRepository.deleteNote(matched.id)
            container.callLogRepository.requestRefresh()
        }
    }

    // Speed dial (2-9)
    fun assignSpeedDial(digit: Int, phoneNumber: String, displayLabel: String = "") {
        container.speedDialRepository.assign(digit, phoneNumber, displayLabel)
        refreshSystemSurfaces()
    }

    fun clearSpeedDial(digit: Int) {
        container.speedDialRepository.clear(digit)
        refreshSystemSurfaces()
    }

    // Dual-SIM per contact
    fun setPreferredSimForContact(contact: PhoneContact, option: SimAccountOption?) {
        val numbers = contact.phones.map { it.number }
        if (option == null) {
            container.preferredSimRepository.clearPreferredSimForNumbers(numbers, resolveDefaultCountryIso())
        } else {
            container.preferredSimRepository.setPreferredSimForNumbers(numbers, option)
        }
    }

    fun getAvailableSimOptions(): List<SimAccountOption> =
        container.preferredSimRepository.getAvailableSimOptions(app)

    fun resolveDefaultCountryIso(): String =
        container.settingsRepository.resolveDefaultCountryIso()

    // Contact UPI IDs (Feature 1)
    fun getUpiIdForNumber(rawNumber: String?): String? =
        container.contactUpiRepository.getUpiIdForNumber(rawNumber, resolveDefaultCountryIso())

    fun getUpiIdForContact(contact: PhoneContact): String? =
        container.contactUpiRepository.getUpiIdForPhones(contact.phones, resolveDefaultCountryIso())

    fun saveContactUpiId(rawNumber: String, upiId: String): Boolean =
        container.contactUpiRepository.setUpiId(rawNumber, upiId, resolveDefaultCountryIso())

    // Contact Tags & VIP priority (Feature 4)
    fun selectTagFilter(tag: String?) {
        _selectedTagFilter.value = tag
    }

    fun getTagsForContact(contact: PhoneContact): Set<String> =
        container.contactTagsRepository.getTagsForContact(contact, resolveDefaultCountryIso())

    fun toggleContactTag(rawNumber: String, tag: String): Boolean =
        container.contactTagsRepository.toggleTag(rawNumber, tag, resolveDefaultCountryIso())

    fun addCustomContactTag(rawNumber: String, tag: String): Boolean =
        container.contactTagsRepository.addTag(rawNumber, tag, resolveDefaultCountryIso())

    // Contact Hygiene cleanup (Feature 6)
    fun mergeDuplicateContacts() = viewModelScope.launch(Dispatchers.IO) {
        val report = ContactHygieneAnalyzer.analyze(
            contacts = container.contactsRepository.contactsFlow.value,
            defaultCountryIso = container.settingsRepository.resolveHomeCountryIso(),
        )
        for (group in report.duplicateGroups) {
            container.contactsRepository.mergeDuplicateGroup(
                group = group,
                contactTagsRepository = container.contactTagsRepository,
                contactUpiRepository = container.contactUpiRepository,
            )
        }
    }

    fun normalizeContactsToE164() = viewModelScope.launch(Dispatchers.IO) {
        val report = ContactHygieneAnalyzer.analyze(
            contacts = container.contactsRepository.contactsFlow.value,
            defaultCountryIso = container.settingsRepository.resolveHomeCountryIso(),
        )
        container.contactsRepository.normalizeNumbersToE164(report.unformattedNumbers)
    }

    // Voice Memos (Feature 8)
    fun toggleVoiceNoteRecording(
        rawNumber: String,
        callLogId: Long? = null,
        callTimestampMillis: Long? = null,
        onFeedback: ((String) -> Unit)? = null,
    ) {
        if (rawNumber.isBlank()) return
        val iso = resolveDefaultCountryIso()
        if (voiceNoteRecorderController.isRecordingFlow.value) {
            val targetToSave = voiceNoteRecorderController.recordingTargetNumberFlow.value
                ?.takeIf { it.isNotBlank() }
                ?: rawNumber
            val targetCallLogId = voiceNoteRecorderController.recordingTargetCallLogIdFlow.value
                ?: callLogId
            val targetCallTimestamp = voiceNoteRecorderController.recordingTargetCallTimestampMillisFlow.value
                ?: callTimestampMillis
            val result = voiceNoteRecorderController.stopRecording()
            if (result != null) {
                container.voiceNotesRepository.saveVoiceNote(
                    rawNumber = targetToSave,
                    filePath = result.first.absolutePath,
                    durationSeconds = result.second,
                    defaultCountryIso = iso,
                    callLogId = targetCallLogId,
                    callTimestampMillis = targetCallTimestamp,
                )
                onFeedback?.invoke("Saved voice memo (${result.second}s)")
            } else {
                onFeedback?.invoke("Voice memo too short to save (record at least 1s)")
            }
        } else {
            val file = container.voiceNotesRepository.allocateOutputFile(rawNumber)
            val started = voiceNoteRecorderController.startRecording(
                rawNumber = rawNumber,
                outputFile = file,
                callLogId = callLogId,
                callTimestampMillis = callTimestampMillis,
            ) { num, path, secs ->
                container.voiceNotesRepository.saveVoiceNote(
                    rawNumber = num,
                    filePath = path,
                    durationSeconds = secs,
                    defaultCountryIso = iso,
                    callLogId = callLogId,
                    callTimestampMillis = callTimestampMillis,
                )
            }
            if (started) {
                onFeedback?.invoke("Recording voice memo (max 60s) - tap Stop to save")
            } else {
                onFeedback?.invoke("Unable to start microphone recording")
            }
        }
    }

    fun togglePlayVoiceNote(
        note: VoiceCallNote,
        onFeedback: ((String) -> Unit)? = null,
    ) {
        val wasPlayingThis = voiceNoteRecorderController.playingNoteIdFlow.value == note.id
        val started = voiceNoteRecorderController.togglePlayback(note.id, note.filePath)
        if (!wasPlayingThis && !started) {
            onFeedback?.invoke("Unable to play voice memo")
        }
    }

    fun deleteVoiceNote(note: VoiceCallNote) {
        if (voiceNoteRecorderController.playingNoteIdFlow.value == note.id) {
            voiceNoteRecorderController.stopPlayback()
        }
        container.voiceNotesRepository.deleteVoiceNote(note.id)
    }

    fun toggleStarCall(entry: CallLogEntry): Boolean {
        val iso = container.settingsRepository.resolveDefaultCountryIso()
        return container.starredCallsRepository.toggleStar(entry, defaultCountryIso = iso)
    }

    fun addPaymentLedgerEntry(
        rawNumber: String,
        displayName: String,
        amountRaw: String,
        currencySymbol: String = "₹",
        note: String = "",
        upiAppLabel: String = "",
    ): PaymentLedgerEntry? {
        val iso = container.settingsRepository.resolveDefaultCountryIso()
        return container.paymentLedgerRepository.addPayment(
            rawNumber = rawNumber,
            displayName = displayName,
            amountRaw = amountRaw,
            currencySymbol = currencySymbol,
            note = note,
            upiAppLabel = upiAppLabel,
            defaultCountryIso = iso,
        )
    }

    fun deletePaymentLedgerEntry(id: Long) {
        container.paymentLedgerRepository.deletePayment(id)
    }

    fun dismissUnsavedCallerNudge(rawNumber: String) {
        val iso = container.settingsRepository.resolveDefaultCountryIso()
        container.unsavedNudgeRepository.dismiss(rawNumber, defaultCountryIso = iso)
    }

    fun startAutoRedial(
        rawNumber: String,
        displayName: String,
        maxAttempts: Int,
        intervalSeconds: Int,
        autoSpeakerOnConnect: Boolean,
        onDial: ((String) -> Unit)? = null,
    ): Boolean {
        val dialer: (String) -> Unit = onDial ?: { num ->
            com.myphone.dialer.telecom.DialerCallController.placeCall(app, num)
        }
        return AutoRedialController.start(
            rawNumber = rawNumber,
            displayName = displayName,
            maxAttempts = maxAttempts,
            intervalSeconds = intervalSeconds,
            autoSpeakerOnConnect = autoSpeakerOnConnect,
            context = app,
            onDial = dialer,
        )
    }

    fun cancelAutoRedial() {
        AutoRedialController.cancel(app)
    }

    fun setWhisperPinnedNoteOnHeadset(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setWhisperPinnedNoteOnHeadset(enabled) }
    }

    fun setCallDurationNudgeMode(mode: CallDurationNudgeMode) {
        viewModelScope.launch { container.settingsRepository.setCallDurationNudgeMode(mode) }
    }

    fun saveMyCard(
        name: String,
        phone: String,
        email: String,
        homeAddress: String,
        officeAddress: String,
        mapLink: String,
        upiId: String,
    ) {
        viewModelScope.launch {
            container.settingsRepository.setMyCard(
                name = name,
                phone = phone,
                email = email,
                homeAddress = homeAddress,
                officeAddress = officeAddress,
                mapLink = mapLink,
                upiId = upiId,
            )
        }
    }

    fun setWorkSim(accountId: String, label: String) {
        viewModelScope.launch { container.settingsRepository.setWorkSim(accountId, label) }
    }

    fun setWorkSimQuietManualEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setWorkSimQuietManualEnabled(enabled) }
    }

    fun setWorkSimQuietSchedule(enabled: Boolean, startMinute: Int, endMinute: Int, weekends: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setWorkSimQuietSchedule(enabled, startMinute, endMinute, weekends)
        }
    }

    fun addQuickSnippet(label: String, value: String, sensitive: Boolean = true) {
        container.quickSnippetsRepository.addOrUpdateSnippet(label = label, value = value, sensitive = sensitive)
    }

    fun deleteQuickSnippet(id: Long) {
        container.quickSnippetsRepository.deleteSnippet(id)
    }

    fun addTalkingPoint(rawNumber: String, text: String) {
        val iso = container.settingsRepository.resolveDefaultCountryIso()
        container.talkingPointsRepository.addItem(rawNumber = rawNumber, text = text, defaultCountryIso = iso)
    }

    fun setTalkingPointChecked(id: Long, checked: Boolean) {
        container.talkingPointsRepository.setChecked(id, checked)
    }

    fun deleteTalkingPoint(id: Long) {
        container.talkingPointsRepository.deleteItem(id)
    }

    fun saveContactCallPref(
        rawNumber: String,
        startMuted: Boolean,
        vibrationPattern: VibrationPatternType,
        ringtoneUri: String,
    ) {
        val iso = container.settingsRepository.resolveDefaultCountryIso()
        container.contactCallPrefsRepository.setNumberPref(
            rawNumber = rawNumber,
            startMuted = startMuted,
            vibrationPattern = vibrationPattern,
            ringtoneUri = ringtoneUri,
            defaultCountryIso = iso,
        )
    }

    fun setTagVibrationPattern(tagName: String, pattern: VibrationPatternType) {
        container.contactCallPrefsRepository.setTagVibrationPattern(tagName, pattern)
    }

    fun startCallQueue(title: String, targets: List<Pair<String, String>>) {
        _callQueueState.value = CallQueueReducer.start(title, targets)
    }

    fun callNextInQueue(onDial: (String) -> Boolean) {
        val state = _callQueueState.value ?: return
        val current = state.currentItem ?: return
        if (onDial(current.phoneNumber)) {
            // Call list mode: move on, and ask "How did it go?" for this call.
            _callQueueState.value = CallQueueReducer.markCalledAwaitingOutcome(state)
        }
    }

    /** Marks the current person and moves on; at the end of the list the summary stays on screen. */
    private fun advanceQueue(state: CallQueueState, status: CallQueueItemStatus): CallQueueState =
        CallQueueReducer.markCurrentAndAdvance(state, status) ?: state.copy(
            items = state.items.mapIndexed { i, item -> if (i == state.currentIndex) item.copy(status = status) else item },
            currentIndex = state.items.size,
        )

    /** "How did it go?" for the last call from the list: Done, No answer (retry later) or Call back (1h reminder). */
    fun recordQueueOutcome(outcome: com.myphone.dialer.domain.telecom.QueueOutcome, note: String) {
        val state = _callQueueState.value ?: return
        val item = state.awaitingOutcomeItem ?: return
        val cleanNote = note.trim()
        if (outcome == com.myphone.dialer.domain.telecom.QueueOutcome.CALL_BACK) {
            scheduleCallbackReminder(
                phoneNumber = item.phoneNumber,
                displayName = item.displayName,
                noteText = cleanNote.ifEmpty { "From ${state.title}" },
                remindAtMillis = System.currentTimeMillis() + 60L * 60_000L,
            )
        }
        if (cleanNote.isNotEmpty()) {
            val iso = container.settingsRepository.resolveDefaultCountryIso()
            val call = callLogsFlow.value.firstOrNull { entry ->
                entry.type == CallDirectionType.OUTGOING &&
                    entry.timestampMillis >= item.calledAtMillis - 60_000L &&
                    PhoneNumberNormalizer.numbersMatch(entry.number, item.phoneNumber, iso)
            }
            if (call != null) {
                saveCallLogNote(call, cleanNote)
            } else {
                container.callNotesRepository.saveInCallNote(
                    sessionKey = "queue_${item.phoneNumber}_${item.calledAtMillis}",
                    rawNumber = item.phoneNumber,
                    noteText = cleanNote,
                    callTimestampMillis = item.calledAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
                )
            }
        }
        _callQueueState.value = CallQueueReducer.recordOutcome(state, outcome, cleanNote)
    }

    fun skipCurrentInQueue() {
        val state = _callQueueState.value ?: return
        _callQueueState.value = advanceQueue(state, CallQueueItemStatus.SKIPPED)
    }

    fun remindCurrentInQueueOneHour() {
        val state = _callQueueState.value ?: return
        val current = state.currentItem ?: return
        scheduleCallbackReminder(
            phoneNumber = current.phoneNumber,
            displayName = current.displayName,
            noteText = "From ${state.title}",
            remindAtMillis = System.currentTimeMillis() + 60L * 60_000L,
        )
        _callQueueState.value = advanceQueue(state, CallQueueItemStatus.REMINDED)
    }

    fun markCurrentInQueueRemindedAndAdvance(): Triple<String, String, String>? {
        val state = _callQueueState.value ?: return null
        val current = state.currentItem ?: return null
        _callQueueState.value = advanceQueue(state, CallQueueItemStatus.REMINDED)
        return Triple(current.phoneNumber, current.displayName, "From ${state.title}")
    }

    fun setDefaultReminderDestination(destination: com.myphone.dialer.data.ReminderDestination) {
        viewModelScope.launch { container.settingsRepository.setDefaultReminderDestination(destination) }
    }

    fun setInternationalQuietHoursGuardEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setInternationalQuietHoursGuardEnabled(enabled) }
    }

    fun setDefaultQuickAliasCadence(cadence: com.myphone.dialer.data.QuickAliasReminderCadence) {
        viewModelScope.launch { container.settingsRepository.setDefaultQuickAliasCadence(cadence) }
    }

    fun setAccidentalDialGuardMode(mode: com.myphone.dialer.data.AccidentalDialGuardMode) {
        viewModelScope.launch { container.settingsRepository.setAccidentalDialGuardMode(mode) }
    }

    fun setPolitePingMessage(message: String) {
        viewModelScope.launch { container.settingsRepository.setPolitePingMessage(message) }
    }

    fun setKeepScreenAwakeOnKeypadOrHold(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setKeepScreenAwakeOnKeypadOrHold(enabled) }
    }

    fun setUnansweredCallSendNoteEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setUnansweredCallSendNoteEnabled(enabled) }
    }

    fun setVoiceDictationLanguageTag(languageTag: String) {
        viewModelScope.launch { container.settingsRepository.setVoiceDictationLanguageTag(languageTag) }
    }

    fun setShowCalendarContextOnInCall(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setShowCalendarContextOnInCall(enabled) }
    }

    fun setContactsSyncEnabled(enabled: Boolean) {
        container.contactsRepository.setSyncConfig(enabled = enabled)
        container.callLogRepository.requestRefresh()
        viewModelScope.launch { container.settingsRepository.setContactsSyncEnabled(enabled) }
    }

    fun setContactsSyncAccount(accountName: String, accountType: String) {
        container.contactsRepository.setSyncConfig(
            enabled = container.contactsRepository.isSyncEnabled(),
            accountName = accountName,
            accountType = accountType,
        )
        viewModelScope.launch { container.settingsRepository.setContactsSyncAccount(accountName, accountType) }
    }

    fun syncContactsNow() {
        viewModelScope.launch(BackgroundWork.io) {
            runCatchingLogged { container.contactsRepository.refresh() }
            container.callLogRepository.requestRefresh()
        }
    }

    fun migrateLocalContactsToSynced(): com.myphone.dialer.data.LocalContactsMigrationResult {
        val result = container.contactsRepository.migratePermanentLocalContactsToSystem()
        container.callLogRepository.requestRefresh()
        return result
    }

    // Feature #4: Quick Aliases + Weekly/Monthly promotion reminders
    fun saveQuickAlias(
        rawNumber: String,
        aliasName: String,
        cadence: com.myphone.dialer.data.QuickAliasReminderCadence = settingsFlow.value.defaultQuickAliasCadence,
    ): com.myphone.dialer.data.QuickAlias? {
        val saved = container.quickAliasesRepository.upsertAlias(
            rawNumber = rawNumber,
            aliasName = aliasName,
            cadence = cadence,
            defaultCountryIso = resolveDefaultCountryIso(),
        )
        com.myphone.dialer.telecom.QuickAliasReminderScheduler.syncSchedule(app, container.quickAliasesRepository)
        container.callLogRepository.requestRefresh()
        return saved
    }

    fun snoozeQuickAlias(phoneKey: String) {
        container.quickAliasesRepository.snoozeAliasReminder(phoneKey)
        com.myphone.dialer.telecom.QuickAliasReminderScheduler.syncSchedule(app, container.quickAliasesRepository)
        if (container.quickAliasesRepository.getDueAliases().isEmpty()) {
            com.myphone.dialer.telecom.QuickAliasReminderScheduler.cancelNotification(app)
        }
    }

    fun keepQuickAliasLocal(phoneKey: String) {
        container.quickAliasesRepository.keepLocalWithoutReminder(phoneKey)
        com.myphone.dialer.telecom.QuickAliasReminderScheduler.syncSchedule(app, container.quickAliasesRepository)
        if (container.quickAliasesRepository.getDueAliases().isEmpty()) {
            com.myphone.dialer.telecom.QuickAliasReminderScheduler.cancelNotification(app)
        }
    }

    fun deleteQuickAlias(phoneKey: String) {
        container.quickAliasesRepository.deleteAlias(phoneKey)
        com.myphone.dialer.telecom.QuickAliasReminderScheduler.syncSchedule(app, container.quickAliasesRepository)
        if (container.quickAliasesRepository.getDueAliases().isEmpty()) {
            com.myphone.dialer.telecom.QuickAliasReminderScheduler.cancelNotification(app)
        }
        container.callLogRepository.requestRefresh()
    }

    fun promoteQuickAliasToContact(alias: com.myphone.dialer.data.QuickAlias): Boolean {
        // The review dialog reports the outcome, so this one save waits for it.
        val ok = saveContactNow(
            displayName = alias.aliasName,
            phoneNumber = alias.displayNumber,
            expiresAtMillis = null,
        )
        if (ok) {
            container.quickAliasesRepository.deleteAlias(alias.phoneKey)
            com.myphone.dialer.telecom.QuickAliasReminderScheduler.syncSchedule(app, container.quickAliasesRepository)
            if (container.quickAliasesRepository.getDueAliases().isEmpty()) {
                com.myphone.dialer.telecom.QuickAliasReminderScheduler.cancelNotification(app)
            }
        }
        return ok
    }

    fun lookupQuickAlias(rawNumber: String): com.myphone.dialer.data.QuickAlias? =
        container.quickAliasesRepository.lookupAliasForNumber(rawNumber, resolveDefaultCountryIso())

    // Feature #5: Targeted "Expecting a Call" Temporary Allowlist VIP Pass
    fun addTempAllowlistPass(
        rawPattern: String,
        label: String,
        duration: com.myphone.dialer.data.TempAllowlistDuration,
        breakThroughSilent: Boolean = true,
    ): com.myphone.dialer.data.AddTempAllowlistResult {
        val expiresAt = duration.computeExpiresAtMillis()
        val result = container.tempAllowlistRepository.addEntry(
            rawPattern = rawPattern,
            label = label,
            breakThroughSilent = breakThroughSilent,
            expiresAtMillis = expiresAt,
        )
        if (result is com.myphone.dialer.data.AddTempAllowlistResult.Success) {
            container.blockedNumbersRepository.reconcileSystemBlockedNumbers()
        }
        return result
    }

    fun deleteTempAllowlistPass(id: Long) {
        container.tempAllowlistRepository.deleteEntry(id)
        container.blockedNumbersRepository.reconcileSystemBlockedNumbers()
    }

    fun endCallQueue() {
        _callQueueState.value = null
    }

    fun setAutoMuteConferenceBridges(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAutoMuteConferenceBridges(enabled) }
    }

    fun setAutoSpeakerHelplines(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAutoSpeakerHelplines(enabled) }
    }

    fun setFlashOnRingMode(mode: FlashOnRingMode) {
        viewModelScope.launch { container.settingsRepository.setFlashOnRingMode(mode) }
    }

    fun setRedactSensitiveSnippetsOnVaultExport(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setRedactSensitiveSnippetsOnVaultExport(enabled) }
    }

    fun setBiometricHubLocks(
        paymentLedger: Boolean? = null,
        voiceMemos: Boolean? = null,
        callInsights: Boolean? = null,
        vaultBackup: Boolean? = null,
    ) {
        viewModelScope.launch {
            container.settingsRepository.setBiometricHubLocks(
                paymentLedger = paymentLedger,
                voiceMemos = voiceMemos,
                callInsights = callInsights,
                vaultBackup = vaultBackup,
            )
        }
    }

    fun setGuestDialerModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setGuestDialerModeEnabled(enabled)
            refreshSystemSurfaces()
        }
    }

    fun setDailyDigestConfig(enabled: Boolean? = null, hour: Int? = null, minute: Int? = null) {
        viewModelScope.launch {
            container.settingsRepository.setDailyDigestConfig(enabled = enabled, hour = hour, minute = minute)
            val updated = container.settingsRepository.readSnapshotBlocking()
            com.myphone.dialer.telecom.DailyDigestScheduler.syncSchedule(
                context = getApplication(),
                enabled = updated.dailyDigestEnabled,
                hour = updated.dailyDigestHour,
                minute = updated.dailyDigestMinute,
            )
        }
    }

    fun evaluateDailyDigestNow(): com.myphone.dialer.domain.digest.DailyDigestSummary =
        com.myphone.dialer.domain.digest.DailyDigestEvaluator.evaluate(
            callLogs = callLogsFlow.value,
            talkingPoints = talkingPointsFlow.value,
            reminders = activeReminders.value,
            defaultCountryIso = container.settingsRepository.resolveDefaultCountryIso(),
        )

    fun startDailyDigestCallQueue(): Boolean {
        val iso = container.settingsRepository.resolveDefaultCountryIso()
        val summary = evaluateDailyDigestNow()
        val targets = summary.buildCallQueueTargets(iso)
        if (targets.isEmpty()) return false
        startCallQueue("Daily Follow-Ups", targets.map { (num, name) -> num to (name ?: num) })
        return true
    }

    fun setSafeExitDefaults(callerName: String? = null, delaySeconds: Int? = null) {
        viewModelScope.launch {
            container.settingsRepository.setSafeExitDefaults(
                callerName = callerName,
                delaySeconds = delaySeconds,
            )
        }
    }

    fun scheduleSafeExitCall(
        callerName: String,
        callerSubtitle: String = "Mobile",
        delaySeconds: Int,
    ): com.myphone.dialer.telecom.SafeExitScheduleState? =
        com.myphone.dialer.telecom.SafeExitCallScheduler.schedule(
            context = getApplication(),
            callerName = callerName,
            callerSubtitle = callerSubtitle,
            delaySeconds = delaySeconds,
        )

    fun cancelSafeExitCall() {
        com.myphone.dialer.telecom.SafeExitCallScheduler.cancel(getApplication())
    }

    fun getScheduledSafeExitCall(): com.myphone.dialer.telecom.SafeExitScheduleState? =
        com.myphone.dialer.telecom.SafeExitCallScheduler.getScheduledState(getApplication())

    override fun onCleared() {
        reminderWatcherScope.cancel()
        voiceNoteRecorderController.release()
        super.onCleared()
    }

    companion object {
        internal fun selectSubscriptionIdForSimOption(
            simLabel: String,
            simOption: com.myphone.dialer.telecom.SimAccountOption,
            subscriptions: List<android.telephony.SubscriptionInfo>,
        ): Int? {
            return subscriptions.firstOrNull {
                it.displayName?.toString().equals(simLabel, ignoreCase = true) ||
                    it.carrierName?.toString().equals(simLabel, ignoreCase = true) ||
                    it.simSlotIndex == simOption.index
            }?.subscriptionId
        }
    }
}
