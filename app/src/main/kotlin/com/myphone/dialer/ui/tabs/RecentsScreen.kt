package com.myphone.dialer.ui.tabs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Snooze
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.data.VoiceNotesRepository
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.spam.TraiDndReporter
import com.myphone.dialer.domain.telecom.CountryTimeZoneResolver
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.domain.telecom.GeminiPromptHelper
import com.myphone.dialer.domain.telecom.PreCallContextChannel
import com.myphone.dialer.domain.telecom.PreCallContextHelper
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.domain.telecom.VideoCallTarget
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.ui.blocking.SmartSeriesBlockerDialog
import com.myphone.dialer.ui.components.CallbackReminderDialog
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.DirectChatChooserDialog
import com.myphone.dialer.ui.components.EmptyStatePlaceholder
import com.myphone.dialer.ui.components.OccasionNudgeBanner
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.PreCallContextDialog
import com.myphone.dialer.ui.components.RefinedFilterChip
import com.myphone.dialer.ui.components.SectionOverlineHeader
import com.myphone.dialer.ui.components.StatusPillBadge
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.components.VideoCallChooserDialog
import com.myphone.dialer.ui.components.rememberVideoCallUiLauncher
import com.myphone.dialer.ui.components.tactilePress
import com.myphone.dialer.ui.theme.SectionOverlineStyle
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.callBlockedColor
import com.myphone.dialer.ui.theme.callIncomingColor
import com.myphone.dialer.ui.theme.callMissedColor
import com.myphone.dialer.ui.theme.callOutgoingColor
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import com.myphone.dialer.ui.theme.spamBadgeColors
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
    modifier: Modifier = Modifier,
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
) {
    val context = LocalContext.current
    var expandedKey by remember { mutableStateOf<String?>(null) }
    var detailsGroup by remember { mutableStateOf<GroupedCallLogItem?>(null) }
    var smartBlockerNumber by remember { mutableStateOf<String?>(null) }
    var editingNoteEntry by remember { mutableStateOf<CallLogEntry?>(null) }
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

    Column(modifier = modifier.fillMaxSize()) {
        Row(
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

        if (isDeliveryPassActive) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                border = myPhoneSubtleBorder(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("recents_delivery_pass_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalShipping,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Delivery / Ride Pass active ($deliveryPassRemainingMinutes min left)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Text(
                            text = "Unknown & bridge numbers ring through automatically",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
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
            )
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
            )
        }

        if (groupedCalls.isEmpty()) {
            EmptyStatePlaceholder(
                icon = Icons.Rounded.History,
                title = when (activeFilter) {
                    RecentsFilter.BLOCKED -> "No blocked calls yet"
                    RecentsFilter.SPAM -> "No spam calls yet"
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

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp),
            ) {
                sections.forEach { (sectionTitle, sectionItems) ->
                    if (sectionItems.isNotEmpty()) {
                        item(key = "header_$sectionTitle") { SectionHeader(sectionTitle) }
                        items(sectionItems, key = { it.key }) { item ->
                            val rowVoiceNotes = voiceNotesByRowKey[item.key].orEmpty()
                            val isRecordingRow = isRecordingVoiceNote &&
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
                            RecentCallRow(
                                item = item,
                                expanded = expandedKey == item.key,
                                onToggleExpand = {
                                    expandedKey = if (expandedKey == item.key) null else item.key
                                },
                                onCall = { onCallNumber(item.primaryEntry.number) },
                                onMessage = { onMessageNumber(item.primaryEntry.number) },
                                onCreateContact = { onCreateContact(item.primaryEntry.number) },
                                onBlockPattern = {
                                    if (onAddBlockRule != null) {
                                        smartBlockerNumber = item.primaryEntry.number
                                    } else {
                                        onBlockWithPattern(item.primaryEntry.number)
                                    }
                                },
                                onEditNote = if (onSaveCallNote != null) {
                                    { editingNoteEntry = item.primaryEntry }
                                } else {
                                    null
                                },
                                onReportSpam = if (onReportSpam != null) {
                                    { reportingSpamEntry = item.primaryEntry }
                                } else {
                                    null
                                },
                                onMarkNotSpam = if (onMarkNotSpam != null) {
                                    { onMarkNotSpam(item.primaryEntry.number) }
                                } else {
                                    null
                                },
                                onCopy = { clipboard.setText(AnnotatedString(item.primaryEntry.number)) },
                                onEditBeforeCall = { onEditBeforeCall(item.primaryEntry.number) },
                                onShowDetails = { detailsGroup = item },
                                onDirectChat = { directChatNumber = item.primaryEntry.number },
                                onRemind = if (onScheduleReminder != null) {
                                    { reminderEntry = item.primaryEntry }
                                } else {
                                    null
                                },
                                onMeetVideo = { handleVideoCall(item.primaryEntry) },
                                defaultCountryIso = defaultCountryIso,
                                onGeminiScamCheck = {
                                    if (onGeminiScamCheck != null) {
                                        onGeminiScamCheck(item.primaryEntry)
                                    } else {
                                        val prompt = GeminiPromptHelper.buildSanitizedScamCheckPrompt(
                                            rawNumber = item.primaryEntry.number,
                                            defaultCountryIso = defaultCountryIso,
                                            spamCategory = item.primaryEntry.spamCategory,
                                            spamReasons = listOfNotNull(item.primaryEntry.blockReasonLabel),
                                        )
                                        GeminiPromptHelper.launchGeminiPrompt(context, prompt)
                                    }
                                },
                                onCallWithContext = if (item.primaryEntry.number.isNotBlank()) {
                                    {
                                        preCallContextTarget = item.primaryEntry.number to (item.primaryEntry.cachedName ?: "")
                                    }
                                } else {
                                    null
                                },
                                rowVoiceNotes = rowVoiceNotes,
                                playingVoiceNoteId = playingVoiceNoteId,
                                isRecordingThisRow = isRecordingRow,
                                recordingVoiceSeconds = recordingVoiceSeconds,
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
                                onShareVoiceNote = onShareVoiceNote?.let { cb ->
                                    { note -> cb(note, item.primaryEntry.cachedName) }
                                },
                                onSaveVoiceNoteToDrive = onSaveVoiceNoteToDrive?.let { cb ->
                                    { note -> cb(note, item.primaryEntry.cachedName) }
                                },
                                onCalendarAction = onCalendarAction?.let { cb ->
                                    { cb(item.primaryEntry) }
                                },
                                onDictateNote = onDictateNoteForEntry?.let { cb ->
                                    { cb(item.primaryEntry) }
                                },
                                onEmailCallRecap = onEmailCallRecap?.let { cb ->
                                    { cb(item.primaryEntry, rowVoiceNotes.firstOrNull()) }
                                },
                                onDeleteVoiceNote = onDeleteVoiceNote,
                                onDelete = {
                                    item.entries.forEach(onDeleteCallEntry)
                                    expandedKey = null
                                },
                                onUnblock = if (item.primaryEntry.type == CallDirectionType.BLOCKED && onUnblockNumber != null) {
                                    {
                                        onUnblockNumber(item.primaryEntry.number)
                                        expandedKey = null
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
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
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Number: ${group.primaryEntry.number}",
                        style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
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
                                style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                            )
                            Text(
                                text = PhoneDisplayFormatter.formatDuration(entry.durationSeconds),
                                style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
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
                        expandedKey = null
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
                            expandedKey = null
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
            )
        }
    }

    editingNoteEntry?.let { entry ->
        if (onSaveCallNote != null) {
            CallNoteEditDialog(
                initialNote = entry.note.orEmpty(),
                onDismiss = { editingNoteEntry = null },
                onSave = { noteText ->
                    onSaveCallNote(entry, noteText)
                    editingNoteEntry = null
                },
                onDelete = if (!entry.note.isNullOrBlank() && onDeleteCallNote != null) {
                    {
                        onDeleteCallNote(entry)
                        editingNoteEntry = null
                    }
                } else {
                    null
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
                    expandedKey = null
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
                    style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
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
                                    label = { Text(category.displayName, maxLines = 1) },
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
                                style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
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
) {
    var noteDraft by remember(initialNote) { mutableStateOf(initialNote) }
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
                modifier = Modifier.testTag("call_note_dialog"),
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
                            style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val detail = buildString {
                            if (isOverdue) {
                                append("Overdue • ")
                            }
                            append(PhoneDisplayFormatter.formatDateTime(reminder.remindAtMillis))
                            if (reminder.noteText.isNotBlank()) {
                                append(" • ${reminder.noteText}")
                            }
                        }
                        Text(
                            text = detail,
                            style = TabularLabelStyle,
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
                            .size(34.dp)
                            .testTag("recents_reminder_call_${reminder.id}"),
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = "Call now", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onSnoozeReminder(reminder.id) },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("recents_reminder_snooze_${reminder.id}"),
                    ) {
                        Icon(Icons.Rounded.Snooze, contentDescription = "Snooze 15m", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onCompleteReminder(reminder.id) },
                        modifier = Modifier
                            .size(34.dp)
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
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

@Composable
private fun RecentCallRow(
    item: GroupedCallLogItem,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onCall: () -> Unit,
    onMessage: () -> Unit,
    onCreateContact: () -> Unit,
    onBlockPattern: () -> Unit,
    onEditNote: (() -> Unit)?,
    onReportSpam: (() -> Unit)?,
    onMarkNotSpam: (() -> Unit)?,
    onCopy: () -> Unit,
    onEditBeforeCall: () -> Unit,
    onShowDetails: () -> Unit,
    onDirectChat: (() -> Unit)? = null,
    onRemind: (() -> Unit)? = null,
    onMeetVideo: (() -> Unit)? = null,
    defaultCountryIso: String = "US",
    onGeminiScamCheck: (() -> Unit)? = null,
    onCallWithContext: (() -> Unit)? = null,
    rowVoiceNotes: List<VoiceCallNote> = emptyList(),
    playingVoiceNoteId: Long? = null,
    isRecordingThisRow: Boolean = false,
    recordingVoiceSeconds: Int = 0,
    onToggleRecordVoiceNote: (() -> Unit)? = null,
    onTogglePlayVoiceNote: ((VoiceCallNote) -> Unit)? = null,
    onShareVoiceNote: ((VoiceCallNote) -> Unit)? = null,
    onSaveVoiceNoteToDrive: ((VoiceCallNote) -> Unit)? = null,
    onDeleteVoiceNote: ((VoiceCallNote) -> Unit)? = null,
    onCalendarAction: (() -> Unit)? = null,
    onDictateNote: (() -> Unit)? = null,
    onEmailCallRecap: (() -> Unit)? = null,
    onDelete: () -> Unit,
    onUnblock: (() -> Unit)? = null,
) {
    val context = LocalContext.current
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp),
    ) {
        TonalSurfaceCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recent_row_${entry.id}")
                .tactilePress(rowInteraction, pressedScale = 0.985f)
                .clip(RoundedCornerShape(18.dp))
                .clickable(
                    interactionSource = rowInteraction,
                    indication = LocalIndication.current,
                    onClick = onToggleExpand,
                ),
            containerColor = if (expanded) MaterialTheme.colorScheme.surfaceContainer else null,
            border = if (expanded) {
                myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), width = 1.dp)
            } else {
                null
            },
            shape = RoundedCornerShape(18.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ContactAvatar(
                    displayName = entry.cachedName,
                    number = entry.number,
                    isBlocked = isBlocked,
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$title$countSuffix",
                        style = MaterialTheme.typography.titleMedium.withTabularNumerals(),
                        fontWeight = if (isMissed) FontWeight.SemiBold else FontWeight.Medium,
                        color = when {
                            isMissed -> missedColor
                            isBlocked -> blockedColor
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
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
                        val subtitle = buildString {
                            if (!entry.blockReasonLabel.isNullOrBlank()) {
                                append(entry.blockReasonLabel)
                                append(" • ")
                            } else if (!entry.cachedName.isNullOrBlank()) {
                                append(entry.numberLabel ?: "Mobile")
                                append(" • ")
                            } else if (!entry.geocodedLocation.isNullOrBlank()) {
                                append(entry.geocodedLocation)
                                append(" • ")
                            }
                            append(PhoneDisplayFormatter.formatRelativeTimestamp(entry.timestampMillis))
                        }
                        Text(
                            text = subtitle,
                            style = TabularLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (entry.isSpamEntry) {
                            Spacer(Modifier.width(6.dp))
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
                            Spacer(Modifier.width(6.dp))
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
                IconButton(onClick = onCall) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = "Call $title",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ActionChip(Icons.AutoMirrored.Rounded.Message, "Message", onMessage)
                            if (onCallWithContext != null) {
                                ActionChip(
                                    icon = Icons.Rounded.Call,
                                    label = "Call with Context",
                                    onClick = onCallWithContext,
                                    modifier = Modifier.testTag("recent_action_call_with_context"),
                                )
                            }
                            if (onMeetVideo != null) {
                                ActionChip(
                                    icon = Icons.Rounded.Videocam,
                                    label = "Meet Video",
                                    onClick = onMeetVideo,
                                    modifier = Modifier.testTag("recent_action_meet_video_${entry.id}"),
                                )
                            }
                            if (onDirectChat != null) {
                                ActionChip(
                                    icon = Icons.AutoMirrored.Rounded.Chat,
                                    label = "Direct Chat",
                                    onClick = onDirectChat,
                                    modifier = Modifier.testTag("recent_direct_chat_button"),
                                )
                            }
                            if (onRemind != null) {
                                ActionChip(
                                    icon = Icons.Rounded.NotificationsActive,
                                    label = "Remind",
                                    onClick = onRemind,
                                    modifier = Modifier.testTag("recent_remind_button"),
                                )
                            }
                            if (entry.cachedName.isNullOrBlank()) {
                                ActionChip(Icons.Rounded.PersonAdd, "Add contact", onCreateContact)
                            }
                            if (onUnblock != null) {
                                ActionChip(
                                    icon = Icons.Rounded.CheckCircle,
                                    label = "Unblock",
                                    onClick = onUnblock,
                                    modifier = Modifier.testTag("recent_action_unblock_${entry.id}"),
                                )
                            }
                            ActionChip(Icons.Rounded.Block, "Block / Pattern", onBlockPattern)
                            if (!entry.isSpamEntry && onReportSpam != null) {
                                ActionChip(
                                    icon = Icons.Rounded.WarningAmber,
                                    label = "Report spam",
                                    onClick = onReportSpam,
                                    modifier = Modifier.testTag("recent_action_report_spam_${entry.id}"),
                                )
                            } else if (entry.isSpamEntry && onMarkNotSpam != null) {
                                ActionChip(
                                    icon = Icons.Rounded.CheckCircle,
                                    label = "Not spam",
                                    onClick = onMarkNotSpam,
                                    modifier = Modifier.testTag("recent_action_not_spam_${entry.id}"),
                                )
                            }
                            if (onEditNote != null) {
                                ActionChip(
                                    icon = Icons.Rounded.Edit,
                                    label = "Note",
                                    onClick = onEditNote,
                                    modifier = Modifier.testTag("recent_action_note_${entry.id}"),
                                )
                            }
                            if (onDictateNote != null) {
                                ActionChip(
                                    icon = Icons.Rounded.KeyboardVoice,
                                    label = "Dictate",
                                    onClick = onDictateNote,
                                    modifier = Modifier.testTag("recent_action_dictate_${entry.id}"),
                                )
                            }
                            if (onToggleRecordVoiceNote != null) {
                                ActionChip(
                                    icon = if (isRecordingThisRow) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    label = if (isRecordingThisRow) "Stop (${recordingVoiceSeconds}s)" else "Voice Memo",
                                    onClick = onToggleRecordVoiceNote,
                                    modifier = Modifier.testTag("recent_action_voice_memo_${entry.id}"),
                                )
                            }
                            if (onCalendarAction != null) {
                                ActionChip(
                                    icon = Icons.Rounded.Event,
                                    label = "Calendar",
                                    onClick = onCalendarAction,
                                    modifier = Modifier.testTag("recent_action_calendar_${entry.id}"),
                                )
                            }
                            if (onEmailCallRecap != null) {
                                ActionChip(
                                    icon = Icons.Rounded.Email,
                                    label = "Email",
                                    onClick = onEmailCallRecap,
                                    modifier = Modifier.testTag("recent_action_email_${entry.id}"),
                                )
                            }
                            if (entry.cachedName.isNullOrBlank() && entry.number.isNotBlank()) {
                                ActionChip(
                                    icon = Icons.Rounded.Search,
                                    label = "Search Google",
                                    onClick = {
                                        WorkspaceActionsHelper.launchSearchNumberOnGoogle(
                                            context = context,
                                            rawNumber = entry.number,
                                            defaultCountryIso = defaultCountryIso,
                                        )
                                    },
                                    modifier = Modifier.testTag("recent_action_search_google_${entry.id}"),
                                )
                            }
                            val showScamCheck = entry.isSpamEntry ||
                                entry.cachedName.isNullOrBlank() ||
                                CountryTimeZoneResolver.isForeignNumber(entry.number, defaultCountryIso)
                            if (showScamCheck) {
                                ActionChip(
                                    icon = Icons.Rounded.AutoAwesome,
                                    label = "Check Scam in Gemini",
                                    onClick = {
                                        if (onGeminiScamCheck != null) {
                                            onGeminiScamCheck()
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
                                    modifier = Modifier.testTag("recent_action_gemini_scam_check"),
                                )
                            }
                            ActionChip(Icons.Rounded.Info, "Details", onShowDetails)
                            ActionChip(Icons.Rounded.ContentCopy, "Copy", onCopy)
                            ActionChip(Icons.Rounded.Edit, "Edit", onEditBeforeCall)
                            ActionChip(Icons.Rounded.DeleteOutline, "Delete", onDelete)
                    }
                    if (rowVoiceNotes.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rowVoiceNotes.forEach { note ->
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
                                                style = MaterialTheme.typography.titleSmall.withTabularNumerals(),
                                            )
                                            Text(
                                                text = PhoneDisplayFormatter.formatDateTime(note.createdAtMillis),
                                                style = TabularLabelStyle.withTabularNumerals(),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (onSaveVoiceNoteToDrive != null) {
                                            IconButton(
                                                onClick = { onSaveVoiceNoteToDrive(note) },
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
                                                onClick = { onShareVoiceNote(note) },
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
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = modifier,
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
