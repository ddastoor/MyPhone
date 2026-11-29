package com.myphone.dialer.ui.tabs

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.ui.blocking.SmartSeriesBlockerDialog
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.theme.BlockedAmber
import com.myphone.dialer.ui.theme.MissedCallRed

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
) {
    var expandedKey by remember { mutableStateOf<String?>(null) }
    var detailsGroup by remember { mutableStateOf<GroupedCallLogItem?>(null) }
    var smartBlockerNumber by remember { mutableStateOf<String?>(null) }
    var editingNoteEntry by remember { mutableStateOf<CallLogEntry?>(null) }
    val clipboard = LocalClipboardManager.current

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecentsFilter.entries.forEach { filter ->
                val label = when (filter) {
                    RecentsFilter.ALL -> "All"
                    RecentsFilter.MISSED -> "Missed"
                    RecentsFilter.CONTACTS -> "Contacts"
                    RecentsFilter.BLOCKED -> "Blocked"
                }
                FilterChip(
                    selected = activeFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    label = { Text(label) },
                )
            }
        }

        if (groupedCalls.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(64.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (activeFilter == RecentsFilter.BLOCKED) {
                            "No blocked calls yet"
                        } else {
                            "No recent calls"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(6.dp))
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
                            onCopy = { clipboard.setText(AnnotatedString(item.primaryEntry.number)) },
                            onEditBeforeCall = { onEditBeforeCall(item.primaryEntry.number) },
                            onShowDetails = { detailsGroup = item },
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
                            onCopy = { clipboard.setText(AnnotatedString(item.primaryEntry.number)) },
                            onEditBeforeCall = { onEditBeforeCall(item.primaryEntry.number) },
                            onShowDetails = { detailsGroup = item },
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
                            onCopy = { clipboard.setText(AnnotatedString(item.primaryEntry.number)) },
                            onEditBeforeCall = { onEditBeforeCall(item.primaryEntry.number) },
                            onShowDetails = { detailsGroup = item },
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
                        style = MaterialTheme.typography.bodyMedium,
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
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = PhoneDisplayFormatter.formatDuration(entry.durationSeconds),
                                style = MaterialTheme.typography.bodySmall,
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
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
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
    onCopy: () -> Unit,
    onEditBeforeCall: () -> Unit,
    onShowDetails: () -> Unit,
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
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onToggleExpand),
            color = if (expanded) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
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
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isMissed) FontWeight.SemiBold else FontWeight.Normal,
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
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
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
                                        style = MaterialTheme.typography.labelSmall,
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
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                AnimatedVisibility(visible = expanded) {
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
                            if (entry.cachedName.isNullOrBlank()) {
                                ActionChip(Icons.Rounded.PersonAdd, "Add contact", onCreateContact)
                            }
                            ActionChip(Icons.Rounded.Block, "Block / Pattern", onBlockPattern)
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
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = modifier,
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
