package com.myphone.dialer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PhoneMissed
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.contacts.ContactRelationshipTimeline
import com.myphone.dialer.domain.contacts.TimelineEventType
import com.myphone.dialer.domain.contacts.TimelineFilter
import com.myphone.dialer.domain.digest.DailyDigestSummary
import com.myphone.dialer.telecom.SafeExitScheduleState
import com.myphone.dialer.ui.theme.NumberLabelStyle
import com.myphone.dialer.ui.theme.withPhoneNumerals
import com.myphone.dialer.ui.theme.withTabularNumerals

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DailyDigestPreviewDialog(
    summary: DailyDigestSummary,
    digestEnabled: Boolean,
    digestHour: Int,
    digestMinute: Int,
    onStartCallQueue: () -> Unit,
    onSendTestNotification: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val timeLabel = formatDigestTimeLabel(digestHour, digestMinute)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("End-of-Day Follow-Up Digest")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("daily_digest_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (digestEnabled) {
                        "Scheduled daily at $timeLabel (fires only when items are pending)."
                    } else {
                        "Daily notification is off (enable in Settings for automatic $timeLabel alerts)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (!summary.hasPendingItems) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("daily_digest_empty_state"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "All caught up today",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "No unreturned missed calls, due callbacks, or unchecked talking points.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    if (summary.unreturnedMissedCalls.isNotEmpty()) {
                        Text(
                            text = "Unreturned missed calls (${summary.unreturnedMissedCalls.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        summary.unreturnedMissedCalls.take(5).forEach { missed ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneMissed,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = missed.displayName ?: PhoneDisplayFormatter.formatNumberForDisplay(missed.number),
                                    style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (missed.missedCount > 1) {
                                    Text(
                                        text = "${missed.missedCount}x",
                                        style = NumberLabelStyle,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }

                    if (summary.dueReminders.isNotEmpty()) {
                        HorizontalDivider()
                        Text(
                            text = "Due callback reminders (${summary.dueReminders.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        summary.dueReminders.take(5).forEach { rem ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Alarm,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = (rem.displayName?.takeIf { it.isNotBlank() }
                                        ?: PhoneDisplayFormatter.formatNumberForDisplay(rem.phoneNumber)) +
                                        rem.noteText.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (summary.pendingTalkingPoints.isNotEmpty()) {
                        HorizontalDivider()
                        Text(
                            text = "Pending talking points (${summary.pendingTalkingPoints.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        summary.pendingTalkingPoints.take(5).forEach { tp ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckBox,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = tp.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (summary.buildCallQueueTargets().isNotEmpty()) {
                        Button(
                            onClick = onStartCallQueue,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("daily_digest_start_queue_button"),
                        ) {
                            Icon(Icons.Rounded.QueuePlayNext, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Start Call Queue (${summary.buildCallQueueTargets().size})")
                        }
                    }
                    if (onSendTestNotification != null) {
                        OutlinedButton(
                            onClick = onSendTestNotification,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("daily_digest_test_notify_button"),
                        ) {
                            Text("Send digest notification now")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (onOpenSettings != null) {
                TextButton(onClick = onOpenSettings) {
                    Text("Digest settings")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
fun SafeExitCallDialog(
    defaultCallerName: String,
    defaultDelaySeconds: Int,
    activeSchedule: SafeExitScheduleState?,
    onSchedule: (callerName: String, callerSubtitle: String, delaySeconds: Int) -> Unit,
    onRingNow: (callerName: String, callerSubtitle: String) -> Unit,
    onCancelScheduled: () -> Unit,
    onDismiss: () -> Unit,
) {
    var callerName by remember(defaultCallerName) { mutableStateOf(defaultCallerName.ifBlank { "Office" }) }
    var callerSubtitle by remember { mutableStateOf("Mobile") }
    var delaySeconds by remember(defaultDelaySeconds) { mutableIntStateOf(defaultDelaySeconds.coerceIn(5, 600)) }

    val presets = listOf("Office", "Mom", "Home", "Boss")
    val delays = listOf(30 to "30 sec", 60 to "1 min", 120 to "2 min")

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.RingVolume,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Safe Exit Call")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("safe_exit_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Trigger a realistic simulated incoming call on-device to step out of awkward situations. Never touches cellular networks or your real call log.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (activeSchedule != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("safe_exit_active_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Armed: ${activeSchedule.callerName}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                                Text(
                                    text = "Rings in ~${activeSchedule.remainingSeconds()}s",
                                    style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                            TextButton(
                                onClick = onCancelScheduled,
                                modifier = Modifier.testTag("safe_exit_cancel_armed_button"),
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                }

                Text(
                    text = "Caller name",
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = callerName.equals(preset, ignoreCase = true),
                            onClick = { callerName = preset },
                            label = { Text(preset) },
                            modifier = Modifier.testTag("safe_exit_preset_${preset.lowercase()}"),
                        )
                    }
                }

                OutlinedTextField(
                    value = callerName,
                    onValueChange = { callerName = it },
                    label = { Text("Custom caller name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("safe_exit_caller_input"),
                )

                OutlinedTextField(
                    value = callerSubtitle,
                    onValueChange = { callerSubtitle = it },
                    label = { Text("Label or number") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("safe_exit_subtitle_input"),
                )

                Text(
                    text = "Ring delay",
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    delays.forEach { (sec, label) ->
                        FilterChip(
                            selected = delaySeconds == sec,
                            onClick = { delaySeconds = sec },
                            label = { Text(label) },
                            modifier = Modifier.testTag("safe_exit_delay_$sec"),
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        onRingNow(callerName.trim().ifBlank { "Office" }, callerSubtitle.trim().ifBlank { "Mobile" })
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("safe_exit_ring_now_button"),
                ) {
                    Text("Ring immediately (preview)")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSchedule(
                        callerName.trim().ifBlank { "Office" },
                        callerSubtitle.trim().ifBlank { "Mobile" },
                        delaySeconds,
                    )
                },
                modifier = Modifier.testTag("safe_exit_schedule_button"),
            ) {
                Text("Schedule (${delaySeconds}s)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
fun ContactRelationshipTimelineSection(
    timeline: ContactRelationshipTimeline,
    playingVoiceNoteId: Long?,
    onTogglePlayVoiceNote: ((VoiceCallNote) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var activeFilter by remember { mutableStateOf(TimelineFilter.ALL) }
    val visibleEvents = remember(timeline, activeFilter) {
        timeline.filtered(activeFilter).take(15)
    }

    TonalSurfaceCard(
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("contact_relationship_timeline_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Timeline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Relationship Timeline",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Text(
                    text = "${timeline.events.size} events",
                    style = NumberLabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (timeline.debt.hasDebt) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_followup_debt_badge"),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = "Follow-Up Debt",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = timeline.debt.summaryText(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TimelineFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("timeline_filter_${filter.name.lowercase()}"),
                    )
                }
            }

            if (visibleEvents.isEmpty()) {
                Text(
                    text = "No matching timeline items yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("contact_timeline_empty"),
                )
            } else {
                visibleEvents.forEachIndexed { idx, event ->
                    val isPlayingMemo = event.voiceMemo != null && playingVoiceNoteId == event.voiceMemo.id
                    val icon = when (event.type) {
                        TimelineEventType.CALL -> Icons.Rounded.Call
                        TimelineEventType.NOTE -> Icons.Rounded.StickyNote2
                        TimelineEventType.VOICE_MEMO -> if (isPlayingMemo) Icons.Rounded.Stop else Icons.Rounded.PlayArrow
                        TimelineEventType.TALKING_POINT -> Icons.Rounded.CheckBox
                        TimelineEventType.PAYMENT -> Icons.Rounded.Payments
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .let { base ->
                                if (event.voiceMemo != null && onTogglePlayVoiceNote != null) {
                                    base.clickable { onTogglePlayVoiceNote(event.voiceMemo) }
                                } else {
                                    base
                                }
                            }
                            .padding(vertical = 4.dp)
                            .testTag("timeline_event_${event.id}"),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (event.pending) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = event.title,
                                    style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = PhoneDisplayFormatter.formatDateTime(event.timestampMillis),
                                    style = NumberLabelStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (event.subtitle.isNotBlank()) {
                                Text(
                                    text = event.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (idx < visibleEvents.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                }
            }
        }
    }
}

fun formatDigestTimeLabel(hour: Int, minute: Int): String {
    val h = hour.coerceIn(0, 23)
    val m = minute.coerceIn(0, 59)
    val amPm = if (h >= 12) "PM" else "AM"
    val h12 = when {
        h == 0 -> 12
        h > 12 -> h - 12
        else -> h
    }
    return String.format(java.util.Locale.US, "%d:%02d %s", h12, m, amPm)
}
