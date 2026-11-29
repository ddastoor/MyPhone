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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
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
) {
    var expandedKey by remember { mutableStateOf<String?>(null) }
    var detailsGroup by remember { mutableStateOf<GroupedCallLogItem?>(null) }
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
                            onBlockPattern = { onBlockWithPattern(item.primaryEntry.number) },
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
                            onBlockPattern = { onBlockWithPattern(item.primaryEntry.number) },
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
                            onBlockPattern = { onBlockWithPattern(item.primaryEntry.number) },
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
) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
