package com.myphone.dialer.ui.tabs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContactPhone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardVoice
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhoneCallback
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ReminderDestination
import com.myphone.dialer.data.StarredCallRecord
import com.myphone.dialer.data.StarredCallsRepository
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.data.VoiceNotesRepository
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calendar.CalendarCallbackSuggestion
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.FrequentUnsavedCallerEvaluator
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.notes.SmartNoteActionExtractor
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.spam.TraiDndReporter
import com.myphone.dialer.domain.telecom.CountryTimeZoneResolver
import com.myphone.dialer.domain.telecom.DialpadNumberInspector
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.domain.telecom.GeminiPromptHelper
import com.myphone.dialer.domain.telecom.PreCallContextChannel
import com.myphone.dialer.domain.telecom.PreCallContextHelper
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.domain.telecom.VideoCallTarget
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.ui.blocking.SmartSeriesBlockerDialog
import com.myphone.dialer.ui.components.ActionPopupCardDialog
import com.myphone.dialer.ui.components.ActionPopupItem
import com.myphone.dialer.ui.components.ActionPopupQuickAction
import com.myphone.dialer.ui.components.CallbackReminderDialog
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.DirectChatChooserDialog
import com.myphone.dialer.ui.components.EmptyStatePlaceholder
import com.myphone.dialer.ui.components.NoBorder
import com.myphone.dialer.ui.components.OccasionNudgeBanner
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.PreCallContextDialog
import com.myphone.dialer.ui.components.RefinedFilterChip
import com.myphone.dialer.ui.components.SectionOverlineHeader
import com.myphone.dialer.ui.components.SegmentedListGap
import com.myphone.dialer.ui.components.SegmentedListOuterRadius
import com.myphone.dialer.ui.components.SmartNoteActionChipsRow
import com.myphone.dialer.ui.components.StatusPillBadge
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.components.VideoCallChooserDialog
import com.myphone.dialer.ui.components.rememberVideoCallUiLauncher
import com.myphone.dialer.ui.components.segmentedListShape
import com.myphone.dialer.ui.components.tactilePress
import com.myphone.dialer.ui.theme.NumberLabelStyle
import com.myphone.dialer.ui.theme.SectionOverlineStyle
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.callBlockedColor
import com.myphone.dialer.ui.theme.callIncomingColor
import com.myphone.dialer.ui.theme.callMissedColor
import com.myphone.dialer.ui.theme.callOutgoingColor
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import com.myphone.dialer.ui.theme.spamBadgeColors
import com.myphone.dialer.ui.theme.withPhoneNumerals
import com.myphone.dialer.ui.theme.withTabularNumerals
import java.time.LocalDate

@Composable
fun RecentsScreen(
    groupedCalls: List<GroupedCallLogItem>,
    activeFilter: RecentsFilter,
    onSelectFilter: (RecentsFilter) -> Unit,
    onCallNumber: (String) -> Unit,
    onMessageNumber: (String) -> Unit,
    onEditBeforeCall: (String) -> Unit,
    onCreateContact: (String) -> Unit,
    onBlockWithPattern: (String) -> Unit,
    onDeleteCallEntry: (CallLogEntry) -> Unit,
    /** Deletes a whole group at once (one reload); falls back to one-by-one when not given. */
    onDeleteCallEntries: ((List<CallLogEntry>) -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** Calls a contact (birthday banner): its default number, or asks which number when it has several. */
    onCallContact: (com.myphone.dialer.data.PhoneContact) -> Unit = { onCallNumber(it.primaryNumber) },
    allCallLogs: List<CallLogEntry> = emptyList(),
    contacts: List<PhoneContact> = emptyList(),
    defaultCountryIso: String = "US",
    onAddBlockRule: ((pattern: String, label: String) -> AddRuleResult)? = null,
    onSaveCallNote: ((CallLogEntry, String) -> Unit)? = null,
    onDeleteCallNote: ((CallLogEntry) -> Unit)? = null,
    onReportSpam: ((number: String, category: SpamCategory, alsoBlock: Boolean) -> Unit)? = null,
    onMarkNotSpam: ((number: String) -> Unit)? = null,
    onLaunchDirectChat: ((DirectChatPlatform, String) -> Unit)? = null,
    activeReminders: List<CallbackReminder> = emptyList(),
    onScheduleReminder: ((phoneNumber: String, displayName: String, noteText: String, remindAtMillis: Long) -> Unit)? = null,
    onSnoozeReminder: ((Long) -> Unit)? = null,
    onCompleteReminder: ((Long) -> Unit)? = null,
    onAddBlockRuleWithExpiry: ((pattern: String, label: String, expiresAtMillis: Long?) -> AddRuleResult)? = null,
    onMeetVideoCall: ((String) -> Unit)? = null,
    onLaunchDirectChatWithMessage: ((DirectChatPlatform, String, String) -> Unit)? = null,
    onGeminiScamCheck: ((CallLogEntry) -> Unit)? = null,
    onCallWithContext: ((number: String, channel: PreCallContextChannel, message: String) -> Unit)? = null,
    isDeliveryPassActive: Boolean = false,
    deliveryPassRemainingMinutes: Int = 0,
    onActivateDeliveryPass: ((durationMillis: Long) -> Unit)? = null,
    onCancelDeliveryPass: (() -> Unit)? = null,
    occasionToday: LocalDate = LocalDate.now(),
    dismissedOccasionKeys: Set<String> = emptySet(),
    onDismissOccasion: ((String) -> Unit)? = null,
    onSendOccasionWish: ((PhoneContact, String) -> Unit)? = null,
    onSendTraiDndReport: ((number: String, category: SpamCategory, smsBody: String, simLabel: String?) -> Unit)? = null,
    voiceNotes: List<VoiceCallNote> = emptyList(),
    playingVoiceNoteId: Long? = null,
    isRecordingVoiceNote: Boolean = false,
    recordingVoiceTargetNumber: String? = null,
    recordingVoiceTargetCallLogId: Long? = null,
    recordingVoiceSeconds: Int = 0,
    onToggleRecordVoiceNote: ((String) -> Unit)? = null,
    onToggleRecordVoiceNoteForEntry: ((CallLogEntry) -> Unit)? = null,
    onTogglePlayVoiceNote: ((VoiceCallNote) -> Unit)? = null,
    onShareVoiceNote: ((VoiceCallNote, String?) -> Unit)? = null,
    onDeleteVoiceNote: ((VoiceCallNote) -> Unit)? = null,
    onUnblockNumber: ((String) -> Unit)? = null,
    onPayNumber: ((number: String, payeeName: String?) -> Unit)? = null,
    onCalendarAction: ((CallLogEntry) -> Unit)? = null,
    onDictateNoteForEntry: ((CallLogEntry) -> Unit)? = null,
    onEmailCallRecap: ((CallLogEntry, VoiceCallNote?) -> Unit)? = null,
    onSaveVoiceNoteToDrive: ((VoiceCallNote, String?) -> Unit)? = null,
    starredCalls: List<StarredCallRecord> = emptyList(),
    onToggleStarCall: ((CallLogEntry) -> Unit)? = null,
    onRequestAutoRedial: ((number: String, displayName: String) -> Unit)? = null,
    onSendMyInfo: ((number: String, displayName: String) -> Unit)? = null,
    dismissedUnsavedNudgeKeys: Set<String> = emptySet(),
    onDismissUnsavedNudge: ((String) -> Unit)? = null,
    onOpenTalkingPoints: ((number: String, displayName: String) -> Unit)? = null,
    onStartMissedCallQueue: ((List<Pair<String, String>>) -> Unit)? = null,
    calendarSuggestions: List<CalendarCallbackSuggestion> = emptyList(),
    onAddTalkingPoint: ((rawNumber: String, text: String) -> Unit)? = null,
    onLogNotePayment: ((rawNumber: String, displayName: String, amountText: String, currencySymbol: String, noteText: String) -> Unit)? = null,
    defaultReminderDestination: ReminderDestination = ReminderDestination.IN_APP,
    onScheduleReminderWithRecurrence: ((phoneNumber: String, displayName: String, noteText: String, remindAtMillis: Long, recurrence: com.myphone.dialer.data.CallbackReminderRecurrence) -> Unit)? = null,
    dueQuickAliases: List<com.myphone.dialer.data.QuickAlias> = emptyList(),
    onOpenQuickAliasReview: (() -> Unit)? = null,
    onOpenQuickAliasForNumber: ((String) -> Unit)? = null,
    onExpectCallForNumber: ((number: String, label: String) -> Unit)? = null,
    missedTriageCount: Int = 0,
    onOpenMissedTriage: (() -> Unit)? = null,
    onPolitePing: ((number: String) -> Unit)? = null,
    onSmartCopy: ((number: String, displayName: String) -> Unit)? = null,
    onDialPrivately: ((number: String) -> Unit)? = null,
    /** Auto-tidy Recents: one-off calls hidden from All (shown again with the footer button). */
    tidiedHiddenCount: Int = 0,
    showingTidied: Boolean = false,
    onToggleShowTidied: ((Boolean) -> Unit)? = null,
    /** Long-press to select calls, then text them all at once (each gets their own SMS). */
    quickResponses: List<String> = emptyList(),
    onSendBatchText: ((numbers: List<String>, message: String) -> Unit)? = null,
    /** "Flash call": ring them briefly and hang up by itself. */
    onFlashCall: ((number: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    var selectedKeys by rememberSaveable { mutableStateOf(listOf<String>()) }
    var showBatchTextDialog by rememberSaveable { mutableStateOf(false) }
    val selectionActive = onSendBatchText != null && selectedKeys.isNotEmpty()
    // A different filter clears the selection; the first composition (also after rotation) doesn't,
    // so a restored selection and an open "Text" dialog survive.
    var selectionFilter by rememberSaveable { mutableStateOf(activeFilter.name) }
    LaunchedEffect(activeFilter) {
        if (selectionFilter != activeFilter.name) {
            selectionFilter = activeFilter.name
            selectedKeys = emptyList()
        }
    }
    // Back ends selection mode instead of leaving the app.
    androidx.activity.compose.BackHandler(enabled = selectionActive && !showBatchTextDialog) {
        selectedKeys = emptyList()
    }
    if (showBatchTextDialog && onSendBatchText != null) {
        val numbers = groupedCalls.filter { it.key in selectedKeys }
            .map { it.primaryEntry.number }
            .distinctBy { PhoneNumberNormalizer.normalizeLookupKey(it, defaultCountryIso).ifEmpty { it } }
        if (numbers.isEmpty()) {
            // Nothing selected any more (e.g. those calls were deleted): nothing to send.
            showBatchTextDialog = false
        }
        BatchTextDialog(
            recipientCount = numbers.size,
            quickResponses = quickResponses,
            onSend = { message ->
                showBatchTextDialog = false
                selectedKeys = emptyList()
                onSendBatchText(numbers, message)
            },
            onDismiss = { showBatchTextDialog = false },
        )
    }
    fun canSelect(item: GroupedCallLogItem): Boolean =
        item.primaryEntry.type != CallDirectionType.BLOCKED &&
            PhoneNumberNormalizer.sanitizeIncomingHandle(item.primaryEntry.number).any { it.isDigit() }
    fun toggleSelected(item: GroupedCallLogItem) {
        if (!canSelect(item)) return
        selectedKeys = if (item.key in selectedKeys) selectedKeys - item.key else selectedKeys + item.key
    }
    var actionModalKey by remember { mutableStateOf<String?>(null) }
    var actedNoteKeys by remember { mutableStateOf(setOf<String>()) }
    var detailsGroup by remember { mutableStateOf<GroupedCallLogItem?>(null) }
    var smartBlockerNumber by remember { mutableStateOf<String?>(null) }
    // Saved by id so a note being typed (and a photo just taken) survive rotation / theme changes.
    var editingNoteEntryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editingNoteEntry: CallLogEntry? = remember(editingNoteEntryId, groupedCalls) {
        editingNoteEntryId?.let { id -> groupedCalls.asSequence().flatMap { it.entries.asSequence() }.firstOrNull { it.id == id } }
    }
    var reportingSpamEntry by remember { mutableStateOf<CallLogEntry?>(null) }
    var showDeliveryPassDialog by remember { mutableStateOf(false) }
    var directChatNumber by remember { mutableStateOf<String?>(null) }
    var reminderEntry by remember { mutableStateOf<CallLogEntry?>(null) }
    var preCallContextTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var videoCallChooserRequest by remember { mutableStateOf<Pair<String, List<VideoCallTarget>>?>(null) }
    val videoCallLauncher = rememberVideoCallUiLauncher()
    val clipboard = LocalClipboardManager.current

    val handleVideoCall: (CallLogEntry) -> Unit = { entry ->
        if (onMeetVideoCall != null) {
            onMeetVideoCall(entry.number)
        } else {
            val matchedContact = contacts.firstOrNull { contact ->
                contact.phones.any { phone ->
                    PhoneNumberNormalizer.numbersMatch(phone.number, entry.number, defaultCountryIso)
                }
            }
            val matchedContactId = matchedContact?.takeIf { !it.isLocalOnly }?.id
            val matchedContactName = matchedContact?.displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: entry.cachedName?.trim()?.takeIf { it.isNotEmpty() }
            videoCallLauncher.launchOrChoose(
                rawNumber = entry.number,
                contactId = matchedContactId,
                defaultCountryIso = defaultCountryIso,
                contactName = matchedContactName,
                onChooseTargets = { targets ->
                    videoCallChooserRequest = entry.number to targets
                },
            )
        }
    }

    // "5m ago" labels are worked out against this time, refreshed whenever MyPhone comes back to the
    // foreground or the list changes (rows don't recompose on their own as minutes pass).
    val recentsLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var recentsResumeTick by remember { mutableStateOf(0) }
    DisposableEffect(recentsLifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) recentsResumeTick++
        }
        recentsLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { recentsLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val relativeTimeNow = remember(groupedCalls, recentsResumeTick) { System.currentTimeMillis() }
    CompositionLocalProvider(LocalRecentsNowMillis provides relativeTimeNow) {
        Column(modifier = modifier.fillMaxSize()) {
            if (selectionActive) {
                RecentsSelectionBar(
                    selectedCount = selectedKeys.size,
                    onTextSelected = { showBatchTextDialog = true },
                    onSelectAll = { selectedKeys = groupedCalls.filter(::canSelect).map { it.key } },
                    onClear = { selectedKeys = emptyList() },
                )
            } else Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("recents_filter_row"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RecentsFilter.entries.forEach { filter ->
                    val (label, chipTag) = when (filter) {
                        RecentsFilter.ALL -> "All" to "recents_filter_chip_all"
                        RecentsFilter.MISSED -> "Missed" to "recents_filter_chip_missed"
                        RecentsFilter.CONTACTS -> "Contacts" to "recents_filter_chip_contacts"
                        RecentsFilter.SPAM -> "Spam" to "recents_filter_chip_spam"
                        RecentsFilter.NON_SPAM -> "Non-spam" to "recents_filter_chip_non_spam"
                        RecentsFilter.BLOCKED -> "Blocked" to "recents_filter_chip_blocked"
                        RecentsFilter.STARRED -> "Starred" to "recents_filter_chip_starred"
                    }
                    RefinedFilterChip(
                        selected = activeFilter == filter,
                        onClick = { onSelectFilter(filter) },
                        label = label,
                        modifier = Modifier.testTag(chipTag),
                    )
                }
                if (onActivateDeliveryPass != null || onCancelDeliveryPass != null || isDeliveryPassActive) {
                    RefinedFilterChip(
                        selected = isDeliveryPassActive,
                        onClick = { showDeliveryPassDialog = true },
                        label = if (isDeliveryPassActive) {
                            "Delivery Pass (${deliveryPassRemainingMinutes}m)"
                        } else {
                            "Delivery Pass"
                        },
                        modifier = Modifier.testTag("recents_delivery_pass_chip"),
                    )
                }
            }

            if (activeFilter == RecentsFilter.MISSED && onStartMissedCallQueue != null && groupedCalls.isNotEmpty()) {
                val missedTargets = remember(groupedCalls) {
                    groupedCalls.mapNotNull { g ->
                        val num = g.primaryEntry.number.trim()
                        if (num.isEmpty()) null else num to (g.primaryEntry.cachedName?.takeIf { it.isNotBlank() } ?: num)
                    }
                }
                if (missedTargets.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onStartMissedCallQueue(missedTargets) }
                            .testTag("recents_call_all_missed_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QueuePlayNext,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Call all missed (${missedTargets.size}) — Start Call Queue",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            if (isDeliveryPassActive) {
                Surface(
                    shape = RoundedCornerShape(SegmentedListOuterRadius),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("recents_delivery_pass_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocalShipping,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Delivery / Ride Pass active ($deliveryPassRemainingMinutes min left)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = "Unknown & bridge numbers ring through automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                            )
                        }
                        if (onCancelDeliveryPass != null) {
                            TextButton(
                                onClick = onCancelDeliveryPass,
                                modifier = Modifier.testTag("recents_delivery_pass_relock"),
                            ) {
                                Text("Relock now")
                            }
                        }
                    }
                }
            }

            val upcomingOccasions = remember(contacts, occasionToday, dismissedOccasionKeys) {
                ContactOccasionEvaluator.findUpcomingOccasions(
                    contacts = contacts,
                    today = occasionToday,
                    maxDaysAhead = 1,
                    dismissedKeys = dismissedOccasionKeys,
                )
            }
            if (upcomingOccasions.isNotEmpty()) {
                OccasionNudgeBanner(
                    occasions = upcomingOccasions,
                    defaultCountryIso = defaultCountryIso,
                    onCallNumber = onCallNumber,
                    onDismissOccasion = onDismissOccasion,
                    onSendWish = onSendOccasionWish,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    onCallContact = onCallContact,
                )
            }

            if (missedTriageCount >= 2 && onOpenMissedTriage != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    border = myPhoneSubtleBorder(MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clickable { onOpenMissedTriage() }
                        .testTag("recents_missed_triage_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.CallMissed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Triage $missedTriageCount unreturned missed calls",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Call back, ping \"Just saw your call\", remind later, or clear",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(
                            onClick = { onOpenMissedTriage() },
                            modifier = Modifier.testTag("recents_missed_triage_button"),
                        ) {
                            Text("Triage")
                        }
                    }
                }
            }

            if (dueQuickAliases.isNotEmpty() && onOpenQuickAliasReview != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    border = myPhoneSubtleBorder(MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clickable { onOpenQuickAliasReview() }
                        .testTag("recents_quick_alias_review_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (dueQuickAliases.size == 1) {
                                    "Make \"${dueQuickAliases.first().aliasName}\" permanent?"
                                } else {
                                    "${dueQuickAliases.size} Quick Aliases ready to review"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Save to Contacts, snooze, or keep local-only",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(
                            onClick = { onOpenQuickAliasReview() },
                            modifier = Modifier.testTag("recents_quick_alias_review_button"),
                        ) {
                            Text("Review")
                        }
                    }
                }
            }

            if (activeReminders.isNotEmpty()) {
                ActiveRemindersSection(
                    reminders = activeReminders,
                    onCallReminder = { reminder ->
                        onCompleteReminder?.invoke(reminder.id)
                        onCallNumber(reminder.phoneNumber)
                    },
                    onSnoozeReminder = { id -> onSnoozeReminder?.invoke(id) },
                    onCompleteReminder = { id -> onCompleteReminder?.invoke(id) },
                    onAddReminderToCalendar = { reminder ->
                        val launched = com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                            context = context,
                            phoneNumber = reminder.phoneNumber,
                            displayName = reminder.displayName,
                            noteText = reminder.noteText,
                            remindAtMillis = reminder.remindAtMillis.coerceAtLeast(System.currentTimeMillis() + 60_000L),
                            recurrence = reminder.recurrence,
                        )
                        if (!launched) {
                            android.widget.Toast.makeText(
                                context,
                                "No Calendar app available on this device",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
            }

            if (groupedCalls.isEmpty()) {
                EmptyStatePlaceholder(
                    icon = when (activeFilter) {
                        RecentsFilter.BLOCKED -> Icons.Rounded.Block
                        RecentsFilter.SPAM -> Icons.Rounded.Report
                        RecentsFilter.STARRED -> Icons.Rounded.StarOutline
                        RecentsFilter.MISSED -> Icons.AutoMirrored.Rounded.CallMissed
                        else -> Icons.Rounded.History
                    },
                    title = when (activeFilter) {
                        RecentsFilter.BLOCKED -> "No blocked calls yet"
                        RecentsFilter.SPAM -> "No spam calls yet"
                        RecentsFilter.STARRED -> "No starred calls yet"
                        else -> "No recent calls"
                    },
                    subtitle = "Your recent incoming, outgoing, missed, and blocked calls appear here.",
                )
            } else {
                val todayItems = remember(groupedCalls) { groupedCalls.filter { it.dayBucket == DayBucket.TODAY } }
                val yesterdayItems = remember(groupedCalls) { groupedCalls.filter { it.dayBucket == DayBucket.YESTERDAY } }
                val olderItems = remember(groupedCalls) { groupedCalls.filter { it.dayBucket == DayBucket.OLDER } }

                val sections = listOf(
                    "Today" to todayItems,
                    "Yesterday" to yesterdayItems,
                    "Older" to olderItems,
                )

                val voiceNotesByRowKey = remember(groupedCalls, voiceNotes, defaultCountryIso) {
                    VoiceNotesRepository.resolveNotesByRecentsRow(
                        groupedCalls = groupedCalls,
                        voiceNotes = voiceNotes,
                        defaultCountryIso = defaultCountryIso,
                    )
                }
                val frequentUnsavedCounts = remember(allCallLogs, dismissedUnsavedNudgeKeys, defaultCountryIso) {
                    FrequentUnsavedCallerEvaluator.evaluateCountsByPhoneKey(
                        callLogs = allCallLogs,
                        dismissedKeys = dismissedUnsavedNudgeKeys,
                        defaultCountryIso = defaultCountryIso,
                    )
                }

                fun isRecordingForGroup(item: GroupedCallLogItem): Boolean =
                    isRecordingVoiceNote &&
                        item.primaryEntry.number.isNotBlank() &&
                        when {
                            recordingVoiceTargetCallLogId != null ->
                                item.entries.any { it.id == recordingVoiceTargetCallLogId }
                            recordingVoiceTargetNumber != null ->
                                PhoneNumberNormalizer.numbersMatch(
                                    recordingVoiceTargetNumber,
                                    item.primaryEntry.number,
                                    defaultCountryIso,
                                )
                            else -> true
                        }

                val listState = rememberLazyListState()
                val topItemKey = groupedCalls.firstOrNull()?.key
                var previousTopItemKey by remember { mutableStateOf(topItemKey) }
                LaunchedEffect(topItemKey) {
                    if (topItemKey != null && topItemKey != previousTopItemKey) {
                        if (previousTopItemKey == null || listState.firstVisibleItemIndex <= 3) {
                            listState.scrollToItem(0)
                        }
                    }
                    previousTopItemKey = topItemKey
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                ) {
                    sections.forEach { (sectionTitle, sectionItems) ->
                        if (sectionItems.isNotEmpty()) {
                            item(key = "header_$sectionTitle") { SectionHeader(sectionTitle) }
                            itemsIndexed(sectionItems, key = { _, it -> it.key }) { index, item ->
                                val rowVoiceNotes = voiceNotesByRowKey[item.key].orEmpty()
                                val isRecordingRow = isRecordingForGroup(item)
                                // Cached per row: not recomputed on every redraw while scrolling.
                                val isStarredRow = remember(starredCalls, item.entries, defaultCountryIso) {
                                    StarredCallsRepository.isAnyEntryStarred(
                                        starred = starredCalls,
                                        entries = item.entries,
                                        defaultCountryIso = defaultCountryIso,
                                    )
                                }
                                val frequentUnsavedCount = remember(frequentUnsavedCounts, item.primaryEntry, defaultCountryIso) {
                                    FrequentUnsavedCallerEvaluator.frequentCountForEntry(
                                        entry = item.primaryEntry,
                                        countsByKey = frequentUnsavedCounts,
                                        defaultCountryIso = defaultCountryIso,
                                    )
                                }
                                RecentCallRow(
                                    item = item,
                                    modifier = Modifier.animateItem(),
                                    shape = segmentedListShape(index, sectionItems.size),
                                    selected = actionModalKey == item.key,
                                    onRowClick = {
                                        if (selectionActive) toggleSelected(item) else actionModalKey = item.key
                                    },
                                    isChecked = item.key in selectedKeys,
                                    onLongPress = if (onSendBatchText != null && canSelect(item)) {
                                        { toggleSelected(item) }
                                    } else {
                                        null
                                    },
                                    onCall = { onCallNumber(item.primaryEntry.number) },
                                    rowVoiceNotes = rowVoiceNotes,
                                    playingVoiceNoteId = playingVoiceNoteId,
                                    isRecordingThisRow = isRecordingRow,
                                    // Only the row being recorded gets the ticking timer: the others don't
                                    // redraw every second.
                                    recordingVoiceSeconds = if (isRecordingRow) recordingVoiceSeconds else 0,
                                    isStarred = isStarredRow,
                                    frequentUnsavedCount = frequentUnsavedCount,
                                    onSaveFrequentUnsaved = { onCreateContact(item.primaryEntry.number) },
                                    onDismissFrequentUnsaved = onDismissUnsavedNudge?.let { cb ->
                                        { cb(item.primaryEntry.number) }
                                    },
                                    defaultCountryIso = defaultCountryIso,
                                    noteActed = "${item.primaryEntry.id}:${item.primaryEntry.note.orEmpty()}" in actedNoteKeys,
                                    onScheduleExtractedReminder = onScheduleReminder?.let { cb ->
                                        { remindAtMillis, label ->
                                            val entry = item.primaryEntry
                                            cb(entry.number, entry.cachedName.orEmpty(), entry.note.orEmpty(), remindAtMillis)
                                            actedNoteKeys = actedNoteKeys + "${entry.id}:${entry.note.orEmpty()}"
                                            android.widget.Toast.makeText(
                                                context,
                                                "Callback reminder set for $label",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                    onOpenExtractedCalendar = { startMillis, _ ->
                                        val entry = item.primaryEntry
                                        val launched = com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                                            context = context,
                                            phoneNumber = entry.number,
                                            displayName = entry.cachedName.orEmpty(),
                                            noteText = entry.note.orEmpty(),
                                            remindAtMillis = startMillis,
                                        )
                                        if (launched) {
                                            actedNoteKeys = actedNoteKeys + "${entry.id}:${entry.note.orEmpty()}"
                                        } else {
                                            android.widget.Toast.makeText(
                                                context,
                                                "No Calendar app available on this device",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                    defaultReminderDestination = defaultReminderDestination,
                                    onLogExtractedPayment = onLogNotePayment?.let { cb ->
                                        { amountText, currencySymbol, cleanedNote ->
                                            val entry = item.primaryEntry
                                            cb(entry.number, entry.cachedName.orEmpty(), amountText, currencySymbol, cleanedNote)
                                            actedNoteKeys = actedNoteKeys + "${entry.id}:${entry.note.orEmpty()}"
                                            android.widget.Toast.makeText(
                                                context,
                                                "Logged $currencySymbol$amountText in Payment Ledger",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                    onToggleRecordVoiceNote = when {
                                        item.primaryEntry.number.isBlank() -> null
                                        onToggleRecordVoiceNoteForEntry != null -> {
                                            { onToggleRecordVoiceNoteForEntry(item.primaryEntry) }
                                        }
                                        onToggleRecordVoiceNote != null -> {
                                            { onToggleRecordVoiceNote(item.primaryEntry.number) }
                                        }
                                        else -> null
                                    },
                                    onTogglePlayVoiceNote = onTogglePlayVoiceNote,
                                )
                            }
                        }
                    }
                    if (onToggleShowTidied != null && tidiedHiddenCount > 0) {
                        item(key = "recents_tidy_footer") {
                            TextButton(
                                onClick = { onToggleShowTidied(!showingTidied) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("recents_tidy_footer"),
                            ) {
                                Text(
                                    text = if (showingTidied) {
                                        "Hide $tidiedHiddenCount one-off ${if (tidiedHiddenCount == 1) "call" else "calls"} again"
                                    } else {
                                        "$tidiedHiddenCount one-off ${if (tidiedHiddenCount == 1) "call" else "calls"} tidied away · Show"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                val activeActionGroup = actionModalKey?.let { key ->
                    groupedCalls.firstOrNull { it.key == key }
                }
                if (activeActionGroup != null) {
                    val entry = activeActionGroup.primaryEntry
                    val modalVoiceNotes = voiceNotesByRowKey[activeActionGroup.key].orEmpty()
                    val isRecordingModalRow = isRecordingForGroup(activeActionGroup)
                    val modalTitle = entry.cachedName?.takeIf { it.isNotBlank() }
                        ?: PhoneDisplayFormatter.formatNumberForDisplay(entry.number)
                    val countSuffix = if (activeActionGroup.count > 1) " (${activeActionGroup.count})" else ""
                    val modalSubtitle = buildString {
                        if (!entry.cachedName.isNullOrBlank() && entry.number.isNotBlank()) {
                            append(PhoneDisplayFormatter.formatNumberForDisplay(entry.number))
                            append(" • ")
                        }
                        append(PhoneDisplayFormatter.formatDateTime(entry.timestampMillis))
                        if (!entry.simLabel.isNullOrBlank()) {
                            append(" • ")
                            append(entry.simLabel)
                        }
                    }
                    val recordVoiceAction: (() -> Unit)? = when {
                        entry.number.isBlank() -> null
                        onToggleRecordVoiceNoteForEntry != null -> {
                            { onToggleRecordVoiceNoteForEntry(entry) }
                        }
                        onToggleRecordVoiceNote != null -> {
                            { onToggleRecordVoiceNote(entry.number) }
                        }
                        else -> null
                    }
                    val hasCallableNumber = entry.number.isNotBlank()
                    val recentActions = buildList {
                        if (hasCallableNumber) {
                            add(
                                ActionPopupItem(
                                    label = "Message",
                                    icon = Icons.AutoMirrored.Rounded.Message,
                                    onClick = { onMessageNumber(entry.number) },
                                ),
                            )
                            add(
                                ActionPopupItem(
                                    label = "Call with Context",
                                    icon = Icons.Rounded.Call,
                                    onClick = {
                                        preCallContextTarget = entry.number to (entry.cachedName ?: "")
                                    },
                                    testTag = "recent_action_call_with_context",
                                ),
                            )
                            if (onFlashCall != null && entry.type != CallDirectionType.BLOCKED) {
                                add(
                                    ActionPopupItem(
                                        label = "Flash call (rings briefly)",
                                        icon = Icons.Rounded.Bolt,
                                        onClick = { onFlashCall(entry.number) },
                                        testTag = "recent_action_flash_call",
                                    ),
                                )
                            }
                            add(
                                ActionPopupItem(
                                    label = "Meet Video",
                                    icon = Icons.Rounded.Videocam,
                                    onClick = { handleVideoCall(entry) },
                                    testTag = "recent_action_meet_video_${entry.id}",
                                ),
                            )
                            add(
                                ActionPopupItem(
                                    label = "Direct Chat",
                                    icon = Icons.AutoMirrored.Rounded.Chat,
                                    onClick = { directChatNumber = entry.number },
                                    testTag = "recent_direct_chat_button",
                                ),
                            )
                        }
                        if (onPolitePing != null && hasCallableNumber) {
                            add(
                                ActionPopupItem(
                                    label = "Ping: \"Free to talk?\"",
                                    icon = Icons.AutoMirrored.Rounded.Message,
                                    onClick = { onPolitePing(entry.number) },
                                    testTag = "recent_polite_ping_button",
                                ),
                            )
                        }
                        if (onSmartCopy != null && hasCallableNumber) {
                            add(
                                ActionPopupItem(
                                    label = "Smart Copy (Forms / E.164)",
                                    icon = Icons.Rounded.ContentCopy,
                                    onClick = { onSmartCopy(entry.number, entry.cachedName.orEmpty()) },
                                    testTag = "recent_smart_copy_button",
                                ),
                            )
                        }
                        if (onDialPrivately != null &&
                            hasCallableNumber &&
                            !PhoneNumberNormalizer.isEmergencyNumber(entry.number)
                        ) {
                            add(
                                ActionPopupItem(
                                    label = "Dial Privately (No History)",
                                    icon = Icons.Rounded.Call,
                                    onClick = { onDialPrivately(entry.number) },
                                    testTag = "recent_dial_privately_button",
                                ),
                            )
                        }
                        if (onScheduleReminder != null && hasCallableNumber) {
                            add(
                                ActionPopupItem(
                                    label = "Remind",
                                    icon = Icons.Rounded.NotificationsActive,
                                    onClick = { reminderEntry = entry },
                                    testTag = "recent_remind_button",
                                ),
                            )
                        }
                        if (!entry.isKnownContact && hasCallableNumber) {
                            if (onOpenQuickAliasForNumber != null) {
                                add(
                                    ActionPopupItem(
                                        label = "Quick Alias (Local)",
                                        icon = Icons.Rounded.Edit,
                                        onClick = { onOpenQuickAliasForNumber(entry.number) },
                                        testTag = "recent_quick_alias_button",
                                    ),
                                )
                            }
                            add(
                                ActionPopupItem(
                                    label = "Add contact",
                                    icon = Icons.Rounded.PersonAdd,
                                    onClick = { onCreateContact(entry.number) },
                                ),
                            )
                        }
                        if (onExpectCallForNumber != null &&
                            hasCallableNumber &&
                            !PhoneNumberNormalizer.isEmergencyNumber(entry.number)
                        ) {
                            add(
                                ActionPopupItem(
                                    label = "Expect a Call (VIP Pass)",
                                    icon = Icons.Rounded.Shield,
                                    onClick = { onExpectCallForNumber(entry.number, entry.cachedName.orEmpty()) },
                                    testTag = "recent_temp_allowlist_button",
                                ),
                            )
                        }
                        if (onRequestAutoRedial != null &&
                            hasCallableNumber &&
                            !PhoneNumberNormalizer.isEmergencyNumber(entry.number)
                        ) {
                            add(
                                ActionPopupItem(
                                    label = "Auto-Redial",
                                    icon = Icons.Rounded.PhoneCallback,
                                    onClick = { onRequestAutoRedial(entry.number, entry.cachedName.orEmpty()) },
                                    testTag = "recent_action_auto_redial_${entry.id}",
                                ),
                            )
                        }
                        if (hasCallableNumber && entry.type == CallDirectionType.BLOCKED && onUnblockNumber != null) {
                            add(
                                ActionPopupItem(
                                    label = "Unblock",
                                    icon = Icons.Rounded.CheckCircle,
                                    onClick = { onUnblockNumber(entry.number) },
                                    testTag = "recent_action_unblock_${entry.id}",
                                ),
                            )
                        }
                        if (hasCallableNumber) {
                            add(
                                ActionPopupItem(
                                    label = "Block / Pattern",
                                    icon = Icons.Rounded.Block,
                                    onClick = {
                                        if (onAddBlockRule != null) {
                                            smartBlockerNumber = entry.number
                                        } else {
                                            onBlockWithPattern(entry.number)
                                        }
                                    },
                                ),
                            )
                            if (!entry.isSpamEntry && onReportSpam != null) {
                                add(
                                    ActionPopupItem(
                                        label = "Report spam",
                                        icon = Icons.Rounded.WarningAmber,
                                        onClick = { reportingSpamEntry = entry },
                                        testTag = "recent_action_report_spam_${entry.id}",
                                    ),
                                )
                            } else if (entry.isSpamEntry && onMarkNotSpam != null) {
                                add(
                                    ActionPopupItem(
                                        label = "Not spam",
                                        icon = Icons.Rounded.CheckCircle,
                                        onClick = { onMarkNotSpam(entry.number) },
                                        testTag = "recent_action_not_spam_${entry.id}",
                                    ),
                                )
                            }
                        }
                        if (onSaveCallNote != null) {
                            add(
                                ActionPopupItem(
                                    label = "Note & photos",
                                    icon = Icons.Rounded.Edit,
                                    onClick = { editingNoteEntryId = entry.id },
                                    testTag = "recent_action_note_${entry.id}",
                                ),
                            )
                        }
                        if (onDictateNoteForEntry != null) {
                            add(
                                ActionPopupItem(
                                    label = "Dictate",
                                    icon = Icons.Rounded.KeyboardVoice,
                                    onClick = { onDictateNoteForEntry(entry) },
                                    testTag = "recent_action_dictate_${entry.id}",
                                ),
                            )
                        }
                        if (recordVoiceAction != null) {
                            add(
                                ActionPopupItem(
                                    label = if (isRecordingModalRow) {
                                        "Stop (${recordingVoiceSeconds}s)"
                                    } else {
                                        "Voice Memo"
                                    },
                                    sortKey = "Voice Memo",
                                    icon = if (isRecordingModalRow) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    onClick = recordVoiceAction,
                                    testTag = "recent_action_voice_memo_${entry.id}",
                                    isActiveAccent = isRecordingModalRow,
                                    dismissOnClick = false,
                                ),
                            )
                        }
                        if (onCalendarAction != null) {
                            add(
                                ActionPopupItem(
                                    label = "Calendar",
                                    icon = Icons.Rounded.Event,
                                    onClick = { onCalendarAction(entry) },
                                    testTag = "recent_action_calendar_${entry.id}",
                                ),
                            )
                        }
                        if (onEmailCallRecap != null) {
                            add(
                                ActionPopupItem(
                                    label = "Email",
                                    icon = Icons.Rounded.Email,
                                    onClick = { onEmailCallRecap(entry, modalVoiceNotes.firstOrNull()) },
                                    testTag = "recent_action_email_${entry.id}",
                                ),
                            )
                        }
                        if (entry.cachedName.isNullOrBlank() && entry.number.isNotBlank()) {
                            add(
                                ActionPopupItem(
                                    label = "Search Google",
                                    icon = Icons.Rounded.Search,
                                    onClick = {
                                        WorkspaceActionsHelper.launchSearchNumberOnGoogle(
                                            context = context,
                                            rawNumber = entry.number,
                                            defaultCountryIso = defaultCountryIso,
                                        )
                                    },
                                    testTag = "recent_action_search_google_${entry.id}",
                                ),
                            )
                        }
                        val showScamCheck = entry.isSpamEntry ||
                            entry.cachedName.isNullOrBlank() ||
                            CountryTimeZoneResolver.isForeignNumber(entry.number, defaultCountryIso)
                        if (showScamCheck) {
                            add(
                                ActionPopupItem(
                                    label = "Check Scam in Gemini",
                                    icon = Icons.Rounded.AutoAwesome,
                                    onClick = {
                                        if (onGeminiScamCheck != null) {
                                            onGeminiScamCheck(entry)
                                        } else {
                                            val prompt = GeminiPromptHelper.buildSanitizedScamCheckPrompt(
                                                rawNumber = entry.number,
                                                defaultCountryIso = defaultCountryIso,
                                                spamCategory = entry.spamCategory,
                                                spamReasons = listOfNotNull(entry.blockReasonLabel),
                                            )
                                            GeminiPromptHelper.launchGeminiPrompt(context, prompt)
                                        }
                                    },
                                    testTag = "recent_action_gemini_scam_check",
                                ),
                            )
                        }
                        if (onSendMyInfo != null && entry.number.isNotBlank()) {
                            add(
                                ActionPopupItem(
                                    label = "Send My Info",
                                    icon = Icons.Rounded.ContactPhone,
                                    onClick = { onSendMyInfo(entry.number, entry.cachedName.orEmpty()) },
                                    testTag = "recent_action_send_my_info_${entry.id}",
                                ),
                            )
                        }
                        if (onOpenTalkingPoints != null && entry.number.isNotBlank()) {
                            add(
                                ActionPopupItem(
                                    label = "Talking points",
                                    icon = Icons.Rounded.CheckBox,
                                    onClick = { onOpenTalkingPoints(entry.number, entry.cachedName.orEmpty()) },
                                    testTag = "recent_action_talking_points_${entry.id}",
                                ),
                            )
                        }
                        if (onToggleStarCall != null) {
                            val isStarredModal = StarredCallsRepository.isAnyEntryStarred(
                                starred = starredCalls,
                                entries = activeActionGroup.entries,
                                defaultCountryIso = defaultCountryIso,
                            )
                            add(
                                ActionPopupItem(
                                    label = if (isStarredModal) "Unstar call" else "Star call",
                                    icon = if (isStarredModal) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                    onClick = { onToggleStarCall(entry) },
                                    testTag = "recent_action_star_${entry.id}",
                                ),
                            )
                        }
                        add(
                            ActionPopupItem(
                                label = "Details",
                                icon = Icons.Rounded.Info,
                                onClick = { detailsGroup = activeActionGroup },
                            ),
                        )
                        if (hasCallableNumber) {
                            add(
                                ActionPopupItem(
                                    label = "Copy",
                                    icon = Icons.Rounded.ContentCopy,
                                    onClick = { clipboard.setText(AnnotatedString(entry.number)) },
                                ),
                            )
                            add(
                                ActionPopupItem(
                                    label = "Edit",
                                    icon = Icons.Rounded.Edit,
                                    onClick = { onEditBeforeCall(entry.number) },
                                ),
                            )
                        }
                        add(
                            ActionPopupItem(
                                label = "Delete",
                                icon = Icons.Rounded.DeleteOutline,
                                onClick = {
                                    onDeleteCallEntries?.invoke(activeActionGroup.entries)
                                        ?: activeActionGroup.entries.forEach(onDeleteCallEntry)
                                },
                                isDestructive = true,
                            ),
                        )
                    }

                    val quickStripActions = buildList {
                        if (hasCallableNumber) {
                            add(
                                ActionPopupQuickAction(
                                    label = "Call",
                                    icon = Icons.Rounded.Call,
                                    onClick = { onCallNumber(entry.number) },
                                    testTag = "recents_quick_call_${entry.id}",
                                ),
                            )
                            add(
                                ActionPopupQuickAction(
                                    label = "Chat",
                                    icon = Icons.AutoMirrored.Rounded.Chat,
                                    onClick = { directChatNumber = entry.number },
                                    testTag = "recents_quick_chat_${entry.id}",
                                ),
                            )
                        }
                        if (onSaveCallNote != null) {
                            add(
                                ActionPopupQuickAction(
                                    label = "Add Note",
                                    icon = Icons.Rounded.Edit,
                                    onClick = { editingNoteEntryId = entry.id },
                                    testTag = "recents_quick_note_${entry.id}",
                                ),
                            )
                        }
                        if (onScheduleReminder != null && hasCallableNumber) {
                            add(
                                ActionPopupQuickAction(
                                    label = "Callback",
                                    icon = Icons.Rounded.NotificationsActive,
                                    onClick = { reminderEntry = entry },
                                    testTag = "recents_quick_remind_${entry.id}",
                                ),
                            )
                        }
                    }

                    ActionPopupCardDialog(
                        title = "$modalTitle$countSuffix",
                        subtitle = modalSubtitle,
                        items = recentActions,
                        onDismiss = { actionModalKey = null },
                        cardTestTag = "recents_actions_modal_card",
                        closeTestTag = "recents_actions_modal_close",
                        listTestTag = "recents_actions_modal_list",
                        scrollbarTestTag = "recents_actions_modal_scrollbar",
                        quickActions = quickStripActions,
                        separateDestructiveFooter = true,
                        headerExtraContent = if (modalVoiceNotes.isNotEmpty()) {
                            {
                                modalVoiceNotes.forEach { note ->
                                    val isPlaying = playingVoiceNoteId == note.id
                                    TonalSurfaceCard(
                                        shape = RoundedCornerShape(14.dp),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .semantics(mergeDescendants = true) {}
                                            .testTag("recent_voice_note_card_${note.id}"),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            IconButton(
                                                onClick = { onTogglePlayVoiceNote?.invoke(note) },
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .testTag("recent_voice_note_play_${note.id}"),
                                            ) {
                                                Icon(
                                                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                                    contentDescription = if (isPlaying) "Stop" else "Play",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Voice memo (${note.durationSeconds}s)",
                                                    style = MaterialTheme.typography.titleSmall.withPhoneNumerals(),
                                                )
                                                Text(
                                                    text = PhoneDisplayFormatter.formatDateTime(note.createdAtMillis),
                                                    style = TabularLabelStyle.withPhoneNumerals(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            if (onSaveVoiceNoteToDrive != null) {
                                                IconButton(
                                                    onClick = { onSaveVoiceNoteToDrive(note, entry.cachedName) },
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .testTag("recent_voice_note_drive_${note.id}"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.CloudUpload,
                                                        contentDescription = "Save to Google Drive",
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                            if (onShareVoiceNote != null) {
                                                IconButton(
                                                    onClick = { onShareVoiceNote(note, entry.cachedName) },
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .testTag("recent_voice_note_share_${note.id}"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Share,
                                                        contentDescription = "Share voice memo",
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                            if (onDeleteVoiceNote != null) {
                                                IconButton(
                                                    onClick = { onDeleteVoiceNote(note) },
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .testTag("recent_voice_note_delete_${note.id}"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Delete voice memo",
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    detailsGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { detailsGroup = null },
            shape = MaterialTheme.shapes.large,
            title = {
                Text(
                    group.primaryEntry.cachedName?.takeIf { it.isNotBlank() }
                        ?: PhoneDisplayFormatter.formatNumberForDisplay(group.primaryEntry.number)
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Number: ${group.primaryEntry.number}",
                        style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                    )
                    group.primaryEntry.blockReasonLabel?.let { reason ->
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    group.entries.take(8).forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${entry.type.name.lowercase().replaceFirstChar { it.uppercase() }} • ${
                                    PhoneDisplayFormatter.formatDateTime(entry.timestampMillis)
                                }",
                                style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                            )
                            Text(
                                text = PhoneDisplayFormatter.formatDuration(entry.durationSeconds),
                                style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    detailsGroup = null
                    onCallNumber(group.primaryEntry.number)
                }) {
                    Text("Call")
                }
            },
            dismissButton = {
                TextButton(onClick = { detailsGroup = null }) {
                    Text("Close")
                }
            },
        )
    }

    smartBlockerNumber?.let { targetNumber ->
        if (onAddBlockRule != null) {
            SmartSeriesBlockerDialog(
                rawNumber = targetNumber,
                callLogs = allCallLogs,
                contacts = contacts,
                defaultCountryIso = defaultCountryIso,
                onDismiss = { smartBlockerNumber = null },
                onSaveRule = { pattern, label ->
                    val res = onAddBlockRule(pattern, label)
                    if (res is AddRuleResult.Success) {
                        actionModalKey = null
                    }
                    res
                },
                onOpenFullRules = { pattern ->
                    smartBlockerNumber = null
                    onBlockWithPattern(pattern)
                },
                onSaveRuleWithExpiry = onAddBlockRuleWithExpiry?.let { callback ->
                    { pattern, label, expiresAtMillis ->
                        val res = callback(pattern, label, expiresAtMillis)
                        if (res is AddRuleResult.Success) {
                            actionModalKey = null
                        }
                        res
                    }
                },
            )
        }
    }

    directChatNumber?.let { targetNumber ->
        val matchedContact = contacts.firstOrNull { contact ->
            contact.phones.any { phone ->
                PhoneNumberNormalizer.numbersMatch(phone.number, targetNumber, defaultCountryIso)
            }
        }
        val latestNoteForNumber = allCallLogs.firstOrNull { log ->
            !log.note.isNullOrBlank() &&
                PhoneNumberNormalizer.numbersMatch(log.number, targetNumber, defaultCountryIso)
        }?.note.orEmpty()
        val resolvedPayeeName = matchedContact?.displayName?.takeIf { it.isNotBlank() }
            ?: allCallLogs.firstOrNull { log ->
                !log.cachedName.isNullOrBlank() &&
                    PhoneNumberNormalizer.numbersMatch(log.number, targetNumber, defaultCountryIso)
            }?.cachedName
        val combinedVpaHint = listOfNotNull(
            latestNoteForNumber.takeIf { it.isNotBlank() },
            matchedContact?.notes?.takeIf { it.isNotBlank() },
        ).joinToString("\n").takeIf { it.isNotBlank() }
        DirectChatChooserDialog(
            rawNumber = targetNumber,
            defaultCountryIso = defaultCountryIso,
            onDismiss = { directChatNumber = null },
            onSelectPlatform = { platform, number ->
                if (onLaunchDirectChat != null) {
                    onLaunchDirectChat(platform, number)
                } else {
                    DirectChatHelper.launchDirectChat(context, number, platform, defaultCountryIso)
                }
            },
            latestNote = latestNoteForNumber,
            contactAddress = matchedContact?.postalAddress.orEmpty(),
            onSelectPlatformWithMessage = onLaunchDirectChatWithMessage,
            onPayNumber = onPayNumber?.let { cb -> { num -> cb(num, resolvedPayeeName) } },
            payeeName = resolvedPayeeName,
            noteOrVpaHint = combinedVpaHint,
        )
    }

    reminderEntry?.let { entry ->
        if (onScheduleReminder != null) {
            CallbackReminderDialog(
                phoneNumber = entry.number,
                displayName = entry.cachedName.orEmpty(),
                initialNote = entry.note.orEmpty(),
                onDismiss = { reminderEntry = null },
                onConfirm = { noteText, remindAtMillis ->
                    onScheduleReminder(
                        entry.number,
                        entry.cachedName.orEmpty(),
                        noteText,
                        remindAtMillis,
                    )
                    reminderEntry = null
                },
                onConfirmWithRecurrence = if (onScheduleReminderWithRecurrence != null) {
                    { noteText, remindAtMillis, recurrence ->
                        onScheduleReminderWithRecurrence(
                            entry.number,
                            entry.cachedName.orEmpty(),
                            noteText,
                            remindAtMillis,
                            recurrence,
                        )
                        reminderEntry = null
                    }
                } else {
                    null
                },
                calendarSuggestions = calendarSuggestions,
                onAddTalkingPoint = onAddTalkingPoint?.let { cb ->
                    { text -> cb(entry.number, text) }
                },
                defaultDestination = defaultReminderDestination,
            )
        }
    }

    editingNoteEntry?.let { entry ->
        if (onSaveCallNote != null) {
            CallNoteEditDialog(
                initialNote = entry.note.orEmpty(),
                photoNumber = entry.number,
                photoCallTimestampMillis = entry.timestampMillis,
                onDismiss = { editingNoteEntryId = null },
                onSave = { noteText ->
                    onSaveCallNote(entry, noteText)
                    editingNoteEntryId = null
                },
                onDelete = if (!entry.note.isNullOrBlank() && onDeleteCallNote != null) {
                    {
                        onDeleteCallNote(entry)
                        editingNoteEntryId = null
                    }
                } else {
                    null
                },
                onScheduleExtractedReminder = onScheduleReminder?.let { cb ->
                    { remindAtMillis, label, draftText ->
                        cb(entry.number, entry.cachedName.orEmpty(), draftText, remindAtMillis)
                        android.widget.Toast.makeText(
                            context,
                            "Callback reminder set for $label",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onOpenExtractedCalendar = { startMillis, draftText ->
                    val launched = com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                        context = context,
                        phoneNumber = entry.number,
                        displayName = entry.cachedName.orEmpty(),
                        noteText = draftText,
                        remindAtMillis = startMillis,
                    )
                    if (!launched) {
                        android.widget.Toast.makeText(
                            context,
                            "No Calendar app available on this device",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                defaultReminderDestination = defaultReminderDestination,
                onLogExtractedPayment = onLogNotePayment?.let { cb ->
                    { amountText, currencySymbol, cleanedNote ->
                        cb(entry.number, entry.cachedName.orEmpty(), amountText, currencySymbol, cleanedNote)
                        android.widget.Toast.makeText(
                            context,
                            "Logged $currencySymbol$amountText in Payment Ledger",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
            )
        }
    }

    reportingSpamEntry?.let { entry ->
        if (onReportSpam != null) {
            ReportSpamCategoryDialog(
                number = entry.number,
                onDismiss = { reportingSpamEntry = null },
                onConfirm = { category, alsoBlock ->
                    onReportSpam(entry.number, category, alsoBlock)
                    reportingSpamEntry = null
                    actionModalKey = null
                },
                defaultCountryIso = defaultCountryIso,
                callTimestampMillis = entry.timestampMillis,
                onSendTraiDnd = { smsBody, category ->
                    if (onSendTraiDndReport != null) {
                        onSendTraiDndReport(entry.number, category, smsBody, entry.simLabel)
                    } else {
                        TraiDndReporter.sendTraiReport(context, smsBody)
                    }
                },
            )
        }
    }

    if (showDeliveryPassDialog) {
        AlertDialog(
            onDismissRequest = { showDeliveryPassDialog = false },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text("Delivery / Ride Pass") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("delivery_pass_dialog"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Temporarily let unknown numbers, bridge callers, and suspected telemarketers ring through, then auto-relock. Exact blocks and user-reported spam remain blocked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    listOf(
                        Triple(15L * 60_000L, "15 minutes", "delivery_pass_preset_15m"),
                        Triple(30L * 60_000L, "30 minutes", "delivery_pass_preset_30m"),
                        Triple(60L * 60_000L, "1 hour", "delivery_pass_preset_60m"),
                    ).forEach { (durationMs, title, tag) ->
                        OutlinedButton(
                            onClick = {
                                onActivateDeliveryPass?.invoke(durationMs)
                                showDeliveryPassDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(tag),
                        ) {
                            Text("Enable for $title")
                        }
                    }
                }
            },
            confirmButton = {
                if (isDeliveryPassActive && onCancelDeliveryPass != null) {
                    TextButton(
                        onClick = {
                            onCancelDeliveryPass()
                            showDeliveryPassDialog = false
                        },
                        modifier = Modifier.testTag("delivery_pass_dialog_relock"),
                    ) {
                        Text("Relock now")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeliveryPassDialog = false }) {
                    Text("Close")
                }
            },
        )
    }

    preCallContextTarget?.let { (targetNumber, targetName) ->
        PreCallContextDialog(
            rawNumber = targetNumber,
            displayName = targetName,
            defaultCountryIso = defaultCountryIso,
            onDismiss = { preCallContextTarget = null },
            onSendAndCall = { channel, formattedMessage, number ->
                preCallContextTarget = null
                if (onCallWithContext != null) {
                    onCallWithContext(number, channel, formattedMessage)
                } else {
                    PreCallContextHelper.dispatchAndCall(
                        context = context,
                        rawNumber = number,
                        contextText = formattedMessage,
                        channel = channel,
                        defaultCountryIso = defaultCountryIso,
                        onPlaceCall = onCallNumber,
                    )
                }
            },
        )
    }

    videoCallChooserRequest?.let { (targetNumber, targets) ->
        VideoCallChooserDialog(
            rawNumber = targetNumber,
            targets = targets,
            defaultCountryIso = defaultCountryIso,
            onDismiss = { videoCallChooserRequest = null },
            onSelectTarget = { target ->
                videoCallChooserRequest = null
                videoCallLauncher.launchTarget(target)
            },
        )
    }
}

@Composable
internal fun ReportSpamCategoryDialog(
    number: String,
    onDismiss: () -> Unit,
    onConfirm: (category: SpamCategory, alsoBlock: Boolean) -> Unit,
    defaultCountryIso: String = "US",
    callTimestampMillis: Long? = null,
    onSendTraiDnd: ((smsBody: String, category: SpamCategory) -> Unit)? = null,
) {
    var selectedCategory by remember { mutableStateOf(SpamCategory.TELEMARKETER) }
    var alsoBlock by remember { mutableStateOf(false) }
    var alsoReportTrai1909 by remember { mutableStateOf(false) }
    val traiTenDigit = remember(number, defaultCountryIso) {
        TraiDndReporter.extractIndianTenDigitNumber(number, defaultCountryIso)
    }
    val traiEligible = remember(number, callTimestampMillis, defaultCountryIso) {
        onSendTraiDnd != null && TraiDndReporter.isEligible(
            rawNumber = number,
            callTimestampMillis = callTimestampMillis,
            defaultCountryIso = defaultCountryIso,
        )
    }
    val traiPreviewSms = remember(selectedCategory, traiTenDigit, callTimestampMillis) {
        if (traiTenDigit != null) {
            TraiDndReporter.formatDndSms(
                category = selectedCategory,
                tenDigitNumber = traiTenDigit,
                callTimestampMillis = callTimestampMillis ?: System.currentTimeMillis(),
            )
        } else {
            ""
        }
    }

    val selectableCategories = remember {
        listOf(
            SpamCategory.TELEMARKETER to "report_spam_category_telemarketer",
            SpamCategory.SCAM_FRAUD to "report_spam_category_scam_fraud",
            SpamCategory.ROBOCALL to "report_spam_category_robocall",
            SpamCategory.LOAN_PROMO to "report_spam_category_loan_promo",
            SpamCategory.PHISHING to "report_spam_category_phishing",
            SpamCategory.OTHER to "report_spam_category_other",
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Report spam") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .testTag("report_spam_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = PhoneDisplayFormatter.formatNumberForDisplay(number),
                    style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    selectableCategories.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pair.forEach { (category, tag) ->
                                FilterChip(
                                    selected = selectedCategory == category,
                                    onClick = { selectedCategory = category },
                                    label = { Text(category.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag(tag),
                                )
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { alsoBlock = !alsoBlock },
                ) {
                    Checkbox(
                        checked = alsoBlock,
                        onCheckedChange = { alsoBlock = it },
                        modifier = Modifier.testTag("report_spam_also_block_checkbox"),
                    )
                    Text("Also block this number", style = MaterialTheme.typography.bodyMedium)
                }
                if (traiEligible && traiPreviewSms.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { alsoReportTrai1909 = !alsoReportTrai1909 },
                    ) {
                        Checkbox(
                            checked = alsoReportTrai1909,
                            onCheckedChange = { alsoReportTrai1909 = it },
                            modifier = Modifier.testTag("report_spam_trai_1909_checkbox"),
                        )
                        Column {
                            Text(
                                "Also report to TRAI DND (1909) via SMS",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                traiPreviewSms,
                                style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("report_spam_trai_1909_preview"),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (traiEligible && alsoReportTrai1909 && traiPreviewSms.isNotEmpty()) {
                        onSendTraiDnd?.invoke(traiPreviewSms, selectedCategory)
                    }
                    onConfirm(selectedCategory, alsoBlock)
                },
                modifier = Modifier.testTag("report_spam_confirm_button"),
            ) {
                Text("Report")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("report_spam_cancel_button"),
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
internal fun CallNoteEditDialog(
    initialNote: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onScheduleExtractedReminder: ((remindAtMillis: Long, label: String, draftText: String) -> Unit)? = null,
    onOpenExtractedCalendar: ((startMillis: Long, draftText: String) -> Unit)? = null,
    onLogExtractedPayment: ((amountText: String, currencySymbol: String, cleanedNote: String) -> Unit)? = null,
    defaultReminderDestination: ReminderDestination = ReminderDestination.IN_APP,
    onScheduleReminderWithRecurrence: ((phoneNumber: String, displayName: String, noteText: String, remindAtMillis: Long, recurrence: com.myphone.dialer.data.CallbackReminderRecurrence) -> Unit)? = null,
    dueQuickAliases: List<com.myphone.dialer.data.QuickAlias> = emptyList(),
    onOpenQuickAliasReview: (() -> Unit)? = null,
    onOpenQuickAliasForNumber: ((String) -> Unit)? = null,
    onExpectCallForNumber: ((number: String, label: String) -> Unit)? = null,
    missedTriageCount: Int = 0,
    onOpenMissedTriage: (() -> Unit)? = null,
    onPolitePing: ((number: String) -> Unit)? = null,
    onSmartCopy: ((number: String, displayName: String) -> Unit)? = null,
    onDialPrivately: ((number: String) -> Unit)? = null,
    photoNumber: String? = null,
    photoCallTimestampMillis: Long? = null,
) {
    var noteDraft by rememberSaveable(initialNote) { mutableStateOf(initialNote) }
    val extractedActions = remember(noteDraft) { SmartNoteActionExtractor.extract(noteDraft) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Call note") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .testTag("call_note_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    label = { Text("Note for this call") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("call_note_input"),
                )
                if (extractedActions.hasAny) {
                    SmartNoteActionChipsRow(
                        actions = extractedActions,
                        onScheduleReminder = onScheduleExtractedReminder?.let { cb ->
                            { ms, label -> cb(ms, label, noteDraft) }
                        },
                        onOpenCalendar = onOpenExtractedCalendar?.let { cb ->
                            { ms, _ -> cb(ms, noteDraft) }
                        },
                        onLogPayment = onLogExtractedPayment,
                        defaultReminderDestination = defaultReminderDestination,
                    )
                }
                if (!photoNumber.isNullOrBlank() && photoCallTimestampMillis != null && photoCallTimestampMillis > 0L) {
                    com.myphone.dialer.ui.components.CallPhotoNotesSection(
                        number = photoNumber,
                        callTimestampMillis = photoCallTimestampMillis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(noteDraft) },
                modifier = Modifier.testTag("call_note_save_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("call_note_delete_button"),
                    ) {
                        Text("Delete")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}

@Composable
private fun ActiveRemindersSection(
    reminders: List<CallbackReminder>,
    onCallReminder: (CallbackReminder) -> Unit,
    onSnoozeReminder: (Long) -> Unit,
    onCompleteReminder: (Long) -> Unit,
    onAddReminderToCalendar: ((CallbackReminder) -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("recents_active_reminders_section"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "Callback reminders (${reminders.size})",
            style = SectionOverlineStyle,
            color = MaterialTheme.colorScheme.primary,
        )
        reminders.take(3).forEach { reminder ->
            val who = reminder.displayName.takeIf { it.isNotBlank() }
                ?: PhoneDisplayFormatter.formatNumberForDisplay(reminder.phoneNumber)
            val isOverdue = reminder.remindAtMillis <= System.currentTimeMillis()
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("recents_reminder_item_${reminder.id}"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = if (isOverdue) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = who,
                            style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val detail = buildString {
                            if (isOverdue) {
                                append("Overdue • ")
                            }
                            append(PhoneDisplayFormatter.formatDateTime(reminder.remindAtMillis))
                            if (reminder.recurrence != com.myphone.dialer.data.CallbackReminderRecurrence.NONE) {
                                append(" • ${reminder.recurrence.displayName}")
                            }
                            if (reminder.noteText.isNotBlank()) {
                                append(" • ${reminder.noteText}")
                            }
                        }
                        Text(
                            text = detail,
                            style = NumberLabelStyle,
                            color = if (isOverdue) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = { onCallReminder(reminder) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("recents_reminder_call_${reminder.id}"),
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = "Call now", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onSnoozeReminder(reminder.id) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("recents_reminder_snooze_${reminder.id}"),
                    ) {
                        Icon(Icons.Rounded.Snooze, contentDescription = "Snooze 15m", modifier = Modifier.size(18.dp))
                    }
                    if (onAddReminderToCalendar != null) {
                        IconButton(
                            onClick = { onAddReminderToCalendar(reminder) },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("recents_reminder_calendar_${reminder.id}"),
                        ) {
                            Icon(Icons.Rounded.Event, contentDescription = "Add to Calendar", modifier = Modifier.size(18.dp))
                        }
                    }
                    IconButton(
                        onClick = { onCompleteReminder(reminder.id) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("recents_reminder_done_${reminder.id}"),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Done", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    SectionOverlineHeader(
        title = title,
        modifier = Modifier.padding(start = 28.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentCallRow(
    item: GroupedCallLogItem,
    selected: Boolean,
    modifier: Modifier = Modifier,
    isChecked: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(SegmentedListOuterRadius),
    onRowClick: () -> Unit,
    onCall: () -> Unit,
    rowVoiceNotes: List<VoiceCallNote> = emptyList(),
    playingVoiceNoteId: Long? = null,
    isRecordingThisRow: Boolean = false,
    recordingVoiceSeconds: Int = 0,
    isStarred: Boolean = false,
    frequentUnsavedCount: Int = 0,
    onSaveFrequentUnsaved: (() -> Unit)? = null,
    onDismissFrequentUnsaved: (() -> Unit)? = null,
    defaultCountryIso: String = "IN",
    noteActed: Boolean = false,
    onScheduleExtractedReminder: ((remindAtMillis: Long, label: String) -> Unit)? = null,
    onOpenExtractedCalendar: ((startMillis: Long, label: String) -> Unit)? = null,
    onLogExtractedPayment: ((amountText: String, currencySymbol: String, cleanedNote: String) -> Unit)? = null,
    defaultReminderDestination: ReminderDestination = ReminderDestination.IN_APP,
    onToggleRecordVoiceNote: (() -> Unit)? = null,
    onTogglePlayVoiceNote: ((VoiceCallNote) -> Unit)? = null,
) {
    val entry = item.primaryEntry
    val isMissed = entry.type == CallDirectionType.MISSED
    val isBlocked = entry.type == CallDirectionType.BLOCKED
    val title = entry.cachedName?.takeIf { it.isNotBlank() }
        ?: PhoneDisplayFormatter.formatNumberForDisplay(entry.number)
    val countSuffix = if (item.count > 1) " (${item.count})" else ""
    val missedColor = callMissedColor()
    val blockedColor = callBlockedColor()
    val incomingColor = callIncomingColor()
    val outgoingColor = callOutgoingColor()
    val rowInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = SegmentedListGap / 2),
    ) {
        TonalSurfaceCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recent_row_${entry.id}")
                .tactilePress(rowInteraction, pressedScale = 0.985f)
                .clip(shape)
                .combinedClickable(
                    interactionSource = rowInteraction,
                    indication = LocalIndication.current,
                    onClick = onRowClick,
                    onLongClick = onLongPress,
                ),
            containerColor = when {
                isChecked -> MaterialTheme.colorScheme.secondaryContainer
                selected -> MaterialTheme.colorScheme.surfaceContainer
                else -> null
            },
            border = if (selected) {
                myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), width = 1.dp)
            } else {
                NoBorder
            },
            shape = shape,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isChecked) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                } else {
                    ContactAvatar(
                        displayName = entry.cachedName,
                        number = entry.number,
                        isBlocked = isBlocked,
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "$title$countSuffix",
                            style = MaterialTheme.typography.titleMedium.withPhoneNumerals(),
                            fontWeight = if (isMissed) FontWeight.SemiBold else FontWeight.Medium,
                            color = when {
                                isMissed -> missedColor
                                isBlocked -> blockedColor
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isStarred) {
                            Spacer(Modifier.width(5.dp))
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = "Starred call",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("recent_starred_badge_${entry.id}"),
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val dirIcon = when (entry.type) {
                                CallDirectionType.OUTGOING -> Icons.AutoMirrored.Rounded.CallMade
                                CallDirectionType.MISSED -> Icons.AutoMirrored.Rounded.CallMissed
                                CallDirectionType.BLOCKED -> Icons.Rounded.Block
                                CallDirectionType.VOICEMAIL -> Icons.Rounded.Voicemail
                                CallDirectionType.INCOMING, CallDirectionType.REJECTED ->
                                    Icons.AutoMirrored.Rounded.CallReceived
                            }
                            val dirTint = when (entry.type) {
                                CallDirectionType.MISSED -> missedColor
                                CallDirectionType.BLOCKED -> blockedColor
                                CallDirectionType.OUTGOING -> outgoingColor
                                CallDirectionType.INCOMING -> incomingColor
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Icon(
                                imageVector = dirIcon,
                                contentDescription = entry.type.name,
                                tint = dirTint,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            // The reason / label may be cut ("Telemarketer series…"); the time never is.
                            val subtitlePrefix = buildString {
                                if (!entry.blockReasonLabel.isNullOrBlank()) {
                                    append(entry.blockReasonLabel)
                                } else if (!entry.cachedName.isNullOrBlank()) {
                                    append(entry.numberLabel?.takeIf { it.isNotBlank() } ?: "Mobile")
                                } else if (!entry.geocodedLocation.isNullOrBlank()) {
                                    append(entry.geocodedLocation)
                                } else {
                                    val offlineRegion = DialpadNumberInspector.inspect(entry.number, defaultCountryIso)?.regionLabel
                                    if (!offlineRegion.isNullOrBlank()) {
                                        append(offlineRegion)
                                        }
                                }
                            }
                            val timestampText = PhoneDisplayFormatter.formatRelativeTimestamp(
                                entry.timestampMillis,
                                is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current),
                                nowMillis = LocalRecentsNowMillis.current.takeIf { it > 0L }
                                    ?: System.currentTimeMillis(),
                            )
                            if (subtitlePrefix.isNotEmpty()) {
                                Text(
                                    text = subtitlePrefix,
                                    style = NumberLabelStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            Text(
                                // The separator travels with the time: a cut-off label drops trailing spaces.
                                text = if (subtitlePrefix.isNotEmpty()) " • $timestampText" else timestampText,
                                style = NumberLabelStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        if (entry.isSpamEntry) {
                            val highRisk = entry.spamVerdict == SpamVerdict.HIGH_CONFIDENCE_SPAM ||
                                entry.spamVerdict == SpamVerdict.USER_REPORTED_SPAM
                            val (spamBg, spamFg) = spamBadgeColors(highRisk)
                            StatusPillBadge(
                                text = when {
                                    entry.spamCategory.displayName != "None" ->
                                        "Spam • ${entry.spamCategory.displayName}"
                                    entry.spamVerdict == SpamVerdict.HIGH_CONFIDENCE_SPAM -> "High-risk spam"
                                    else -> "Suspected spam"
                                },
                                containerColor = spamBg,
                                contentColor = spamFg,
                                modifier = Modifier
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("recent_spam_badge_${entry.id}"),
                            )
                        }
                        if (!entry.simLabel.isNullOrBlank()) {
                            StatusPillBadge(
                                text = entry.simLabel,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("recent_sim_badge_${entry.id}"),
                            )
                        }
                    }
                    if (!entry.note.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = entry.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {}
                                .testTag("recent_call_note_${entry.id}"),
                        )
                        if (!noteActed && (onScheduleExtractedReminder != null || onLogExtractedPayment != null)) {
                            val rowNoteActions = remember(entry.note) {
                                SmartNoteActionExtractor.extract(entry.note)
                            }
                            if (rowNoteActions.hasAny) {
                                Spacer(Modifier.height(4.dp))
                                SmartNoteActionChipsRow(
                                    actions = rowNoteActions,
                                    onScheduleReminder = onScheduleExtractedReminder,
                                    onOpenCalendar = onOpenExtractedCalendar,
                                    onLogPayment = onLogExtractedPayment,
                                    defaultReminderDestination = defaultReminderDestination,
                                )
                            }
                        }
                    }
                    if (isRecordingThisRow && onToggleRecordVoiceNote != null) {
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onToggleRecordVoiceNote)
                                .testTag("recent_voice_recording_${entry.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "Stop recording",
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Recording memo (${recordingVoiceSeconds}s / 60s) • Tap to stop",
                                    style = TabularLabelStyle.withTabularNumerals(),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                    if (frequentUnsavedCount >= FrequentUnsavedCallerEvaluator.DEFAULT_MIN_CALLS &&
                        onSaveFrequentUnsaved != null
                    ) {
                        Spacer(Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onSaveFrequentUnsaved)
                                    .testTag("recent_frequent_unsaved_nudge_${entry.id}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonAdd,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Called ${frequentUnsavedCount}x this week • Save?",
                                        style = TabularLabelStyle.withPhoneNumerals(),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            }
                            if (onDismissFrequentUnsaved != null) {
                                IconButton(
                                    onClick = onDismissFrequentUnsaved,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .testTag("recent_frequent_unsaved_dismiss_${entry.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Dismiss save suggestion",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (rowVoiceNotes.isNotEmpty()) {
                        val latestVoice = rowVoiceNotes.first()
                        val isPlayingLatest = playingVoiceNoteId == latestVoice.id
                        val countExtra = if (rowVoiceNotes.size > 1) " (+${rowVoiceNotes.size - 1})" else ""
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = onTogglePlayVoiceNote != null) {
                                    onTogglePlayVoiceNote?.invoke(latestVoice)
                                }
                                .testTag("recent_voice_note_badge_${entry.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (isPlayingLatest) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlayingLatest) "Stop voice memo" else "Play voice memo",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isPlayingLatest) {
                                        "Playing voice memo (${latestVoice.durationSeconds}s)$countExtra"
                                    } else {
                                        "Voice memo (${latestVoice.durationSeconds}s)$countExtra"
                                    },
                                    style = TabularLabelStyle.withTabularNumerals(),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }
                androidx.compose.material3.FilledTonalIconButton(
                    onClick = onCall,
                    colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = "Call $title",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/** "Now" for relative call times in Recents ("5m ago"); 0 means read the clock. */
private val LocalRecentsNowMillis = androidx.compose.runtime.compositionLocalOf { 0L }
