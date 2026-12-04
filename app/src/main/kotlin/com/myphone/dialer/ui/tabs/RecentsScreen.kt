package com.myphone.dialer.ui.tabs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Snooze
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
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.ui.blocking.SmartSeriesBlockerDialog
import com.myphone.dialer.ui.components.CallbackReminderDialog
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.DirectChatChooserDialog
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.theme.BlockedAmber
import com.myphone.dialer.ui.theme.MissedCallRed
import com.myphone.dialer.ui.theme.SectionOverlineStyle
import com.myphone.dialer.ui.theme.SpamHighContainer
import com.myphone.dialer.ui.theme.SpamHighOnContainer
import com.myphone.dialer.ui.theme.SpamWarningContainer
import com.myphone.dialer.ui.theme.SpamWarningOnContainer
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.myPhoneCardBorder
import com.myphone.dialer.ui.theme.withTabularNumerals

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
) {
    val context = LocalContext.current
    var expandedKey by remember { mutableStateOf<String?>(null) }
    var detailsGroup by remember { mutableStateOf<GroupedCallLogItem?>(null) }
    var smartBlockerNumber by remember { mutableStateOf<String?>(null) }
    var editingNoteEntry by remember { mutableStateOf<CallLogEntry?>(null) }
    var reportingSpamNumber by remember { mutableStateOf<String?>(null) }
    var directChatNumber by remember { mutableStateOf<String?>(null) }
    var reminderEntry by remember { mutableStateOf<CallLogEntry?>(null) }
    val clipboard = LocalClipboardManager.current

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
                FilterChip(
                    selected = activeFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    label = { Text(label) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag(chipTag),
                )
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
            )
        }

        if (groupedCalls.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = when (activeFilter) {
                            RecentsFilter.BLOCKED -> "No blocked calls yet"
                            RecentsFilter.SPAM -> "No spam calls yet"
                            else -> "No recent calls"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Your recent incoming, outgoing, missed, and blocked calls appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            val todayItems = remember(groupedCalls) { groupedCalls.filter { it.dayBucket == DayBucket.TODAY } }
            val yesterdayItems = remember(groupedCalls) { groupedCalls.filter { it.dayBucket == DayBucket.YESTERDAY } }
            val olderItems = remember(groupedCalls) { groupedCalls.filter { it.dayBucket == DayBucket.OLDER } }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp),
            ) {
                if (todayItems.isNotEmpty()) {
                    item { SectionHeader("Today") }
                    items(todayItems, key = { it.key }) { item ->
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
                                { reportingSpamNumber = item.primaryEntry.number }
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
                            onMeetVideo = {
                                if (onMeetVideoCall != null) {
                                    onMeetVideoCall(item.primaryEntry.number)
                                } else {
                                    VideoCallIntegrationHelper.launchMeetVideoCall(context, item.primaryEntry.number)
                                }
                            },
                            onDelete = {
                                item.entries.forEach(onDeleteCallEntry)
                                expandedKey = null
                            },
                        )
                    }
                }

                if (yesterdayItems.isNotEmpty()) {
                    item { SectionHeader("Yesterday") }
                    items(yesterdayItems, key = { it.key }) { item ->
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
                                { reportingSpamNumber = item.primaryEntry.number }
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
                            onMeetVideo = {
                                if (onMeetVideoCall != null) {
                                    onMeetVideoCall(item.primaryEntry.number)
                                } else {
                                    VideoCallIntegrationHelper.launchMeetVideoCall(context, item.primaryEntry.number)
                                }
                            },
                            onDelete = {
                                item.entries.forEach(onDeleteCallEntry)
                                expandedKey = null
                            },
                        )
                    }
                }

                if (olderItems.isNotEmpty()) {
                    item { SectionHeader("Older") }
                    items(olderItems, key = { it.key }) { item ->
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
                                { reportingSpamNumber = item.primaryEntry.number }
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
                            onMeetVideo = {
                                if (onMeetVideoCall != null) {
                                    onMeetVideoCall(item.primaryEntry.number)
                                } else {
                                    VideoCallIntegrationHelper.launchMeetVideoCall(context, item.primaryEntry.number)
                                }
                            },
                            onDelete = {
                                item.entries.forEach(onDeleteCallEntry)
                                expandedKey = null
                            },
                        )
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
                onSaveRule = onAddBlockRule,
                onOpenFullRules = { pattern ->
                    smartBlockerNumber = null
                    onBlockWithPattern(pattern)
                },
                onSaveRuleWithExpiry = onAddBlockRuleWithExpiry,
            )
        }
    }

    directChatNumber?.let { targetNumber ->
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

    reportingSpamNumber?.let { targetNumber ->
        if (onReportSpam != null) {
            ReportSpamCategoryDialog(
                number = targetNumber,
                onDismiss = { reportingSpamNumber = null },
                onConfirm = { category, alsoBlock ->
                    onReportSpam(targetNumber, category, alsoBlock)
                    reportingSpamNumber = null
                },
            )
        }
    }
}

@Composable
internal fun ReportSpamCategoryDialog(
    number: String,
    onDismiss: () -> Unit,
    onConfirm: (category: SpamCategory, alsoBlock: Boolean) -> Unit,
) {
    var selectedCategory by remember { mutableStateOf(SpamCategory.TELEMARKETER) }
    var alsoBlock by remember { mutableStateOf(false) }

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
                modifier = Modifier.testTag("report_spam_dialog"),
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
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selectedCategory, alsoBlock) },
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
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = myPhoneCardBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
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
                        tint = MaterialTheme.colorScheme.primary,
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
                            append(PhoneDisplayFormatter.formatDateTime(reminder.remindAtMillis))
                            if (reminder.noteText.isNotBlank()) {
                                append(" • ${reminder.noteText}")
                            }
                        }
                        Text(
                            text = detail,
                            style = TabularLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    Text(
        text = title,
        style = SectionOverlineStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    onDelete: () -> Unit,
) {
    val entry = item.primaryEntry
    val isMissed = entry.type == CallDirectionType.MISSED
    val isBlocked = entry.type == CallDirectionType.BLOCKED
    val title = entry.cachedName?.takeIf { it.isNotBlank() }
        ?: PhoneDisplayFormatter.formatNumberForDisplay(entry.number)
    val countSuffix = if (item.count > 1) " (${item.count})" else ""

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onToggleExpand),
            color = if (expanded) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            border = if (expanded) {
                myPhoneCardBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            } else {
                myPhoneCardBorder(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f))
            },
            shape = RoundedCornerShape(18.dp),
        ) {
            Column {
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
                                isMissed -> MissedCallRed
                                isBlocked -> MaterialTheme.colorScheme.error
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
                                CallDirectionType.MISSED -> MissedCallRed
                                CallDirectionType.BLOCKED -> BlockedAmber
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
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (highRisk) SpamHighContainer else SpamWarningContainer,
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) {}
                                        .testTag("recent_spam_badge_${entry.id}"),
                                ) {
                                    Text(
                                        text = when {
                                            entry.spamCategory.displayName != "None" ->
                                                "Spam • ${entry.spamCategory.displayName}"
                                            entry.spamVerdict == SpamVerdict.HIGH_CONFIDENCE_SPAM -> "High-risk spam"
                                            else -> "Suspected spam"
                                        },
                                        style = TabularLabelStyle,
                                        color = if (highRisk) SpamHighOnContainer else SpamWarningOnContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                            if (!entry.simLabel.isNullOrBlank()) {
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) {}
                                        .testTag("recent_sim_badge_${entry.id}"),
                                ) {
                                    Text(
                                        text = entry.simLabel,
                                        style = TabularLabelStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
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
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            ActionChip(Icons.Rounded.Message, "Message", onMessage)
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
                            ActionChip(Icons.Rounded.Info, "Details", onShowDetails)
                            ActionChip(Icons.Rounded.ContentCopy, "Copy", onCopy)
                            ActionChip(Icons.Rounded.Edit, "Edit", onEditBeforeCall)
                            ActionChip(Icons.Rounded.DeleteOutline, "Delete", onDelete)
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
