package com.myphone.dialer.ui.components

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.ContactCallPref
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.QuickSnippet
import com.myphone.dialer.data.ReminderDestination
import com.myphone.dialer.data.TalkingPointItem
import com.myphone.dialer.data.VibrationPatternType
import com.myphone.dialer.domain.notes.ExtractedNoteActions
import com.myphone.dialer.domain.telecom.CallQueueState
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.ui.theme.NumberLabelStyle
import com.myphone.dialer.ui.theme.withPhoneNumerals

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun QuickSnippetsDialog(
    snippets: List<QuickSnippet>,
    onDismiss: () -> Unit,
    onAddSnippet: (label: String, value: String, sensitive: Boolean) -> Unit,
    onDeleteSnippet: (Long) -> Unit,
) {
    val context = LocalContext.current
    var label by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var sensitive by remember { mutableStateOf(true) }
    var revealedIds by remember { mutableStateOf(setOf<Long>()) }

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
                Icon(Icons.Rounded.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Quick Reference Snippets")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("quick_snippets_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Pin GSTIN, Policy #, IFSC, Address, or Flight PNR to read out mid-call without switching apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (e.g. GSTIN, Policy #)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("snippet_label_input"),
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Value") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("snippet_value_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { sensitive = !sensitive },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Mask by default (••••1234)",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = sensitive,
                        onCheckedChange = { sensitive = it },
                        modifier = Modifier.testTag("snippet_sensitive_switch"),
                    )
                }
                Button(
                    onClick = {
                        if (label.isNotBlank() && value.isNotBlank()) {
                            onAddSnippet(label, value, sensitive)
                            label = ""
                            value = ""
                        }
                    },
                    enabled = label.isNotBlank() && value.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("snippet_add_button"),
                ) {
                    Text("Save Snippet")
                }

                HorizontalDivider()

                if (snippets.isEmpty()) {
                    Text(
                        text = "No snippets saved yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("snippets_empty_state"),
                    )
                } else {
                    snippets.forEach { snippet ->
                        val isRevealed = !snippet.sensitive || snippet.id in revealedIds
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(12.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("snippet_item_${snippet.id}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = snippet.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = if (isRevealed) snippet.value else snippet.maskedValue(),
                                        style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (snippet.sensitive) {
                                    IconButton(
                                        onClick = {
                                            revealedIds = if (snippet.id in revealedIds) {
                                                revealedIds - snippet.id
                                            } else {
                                                revealedIds + snippet.id
                                            }
                                        },
                                        modifier = Modifier.testTag("snippet_reveal_${snippet.id}"),
                                    ) {
                                        Icon(
                                            imageVector = if (isRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (isRevealed) "Hide" else "Reveal",
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        com.myphone.dialer.system.SensitiveClipboard.copy(context, snippet.label, snippet.value)
                                        Toast.makeText(context, "Copied ${snippet.label}", Toast.LENGTH_SHORT).show()
                                    },
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                                }
                                IconButton(
                                    onClick = { onDeleteSnippet(snippet.id) },
                                    modifier = Modifier.testTag("snippet_delete_${snippet.id}"),
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TalkingPointsDialog(
    targetLabel: String,
    items: List<TalkingPointItem>,
    onDismiss: () -> Unit,
    onAddItem: (String) -> Unit,
    onToggleChecked: (Long, Boolean) -> Unit,
    onDeleteItem: (Long) -> Unit,
) {
    var draft by remember { mutableStateOf("") }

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
                Icon(Icons.Rounded.CheckBox, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Talking Points")
                    if (targetLabel.isNotBlank()) {
                        Text(
                            text = targetLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("talking_points_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Shows interactively on the call screen. Checked items archive into your call note; unchecked items stay queued for follow-up.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = { Text("Add talking point") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("talking_point_input"),
                    )
                    Button(
                        onClick = {
                            if (draft.isNotBlank()) {
                                onAddItem(draft.trim())
                                draft = ""
                            }
                        },
                        enabled = draft.isNotBlank(),
                        modifier = Modifier.testTag("talking_point_add_button"),
                    ) {
                        Text("Add")
                    }
                }
                if (items.isEmpty()) {
                    Text(
                        text = "No talking points yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    items.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleChecked(item.id, !item.checked) }
                                .testTag("talking_point_row_${item.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = item.checked,
                                onCheckedChange = { onToggleChecked(item.id, it) },
                            )
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (item.checked) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { onDeleteItem(item.id) }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete talking point",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
fun CallQueueBuilderDialog(
    missedTargets: List<Pair<String, String>>,
    availableTags: List<String>,
    contacts: List<PhoneContact>,
    onResolveTagTargets: (String) -> List<Pair<String, String>>,
    onStartQueue: (title: String, targets: List<Pair<String, String>>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedContactIds by remember { mutableStateOf(setOf<Long>()) }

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
                Icon(Icons.Rounded.QueuePlayNext, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Personal Call Queue")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("call_queue_builder_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Call through a shortlist one by one with manual [Call Next] controls after each call.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (missedTargets.isNotEmpty()) {
                    Button(
                        onClick = {
                            onStartQueue("Missed Calls (${missedTargets.size})", missedTargets)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("call_queue_start_missed"),
                    ) {
                        Text("Call all recent missed (${missedTargets.size})")
                    }
                }
                if (availableTags.isNotEmpty()) {
                    Text("Or start from a Contact Tag", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        availableTags.forEach { tag ->
                            val targets = remember(tag, contacts) { onResolveTagTargets(tag) }
                            if (targets.isNotEmpty()) {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onStartQueue("#$tag Queue", targets)
                                        onDismiss()
                                    },
                                    label = { Text("#$tag (${targets.size})") },
                                    modifier = Modifier.testTag("call_queue_tag_${tag.lowercase()}"),
                                )
                            }
                        }
                    }
                }
                HorizontalDivider()
                Text("Or pick contacts (${selectedContactIds.size} selected)", style = MaterialTheme.typography.labelLarge)
                val visibleContacts = remember(contacts) {
                    contacts.filter { it.primaryNumber.isNotBlank() }.take(25)
                }
                visibleContacts.forEach { contact ->
                    val num = contact.primaryNumber
                    val checked = contact.id in selectedContactIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedContactIds = if (checked) selectedContactIds - contact.id else selectedContactIds + contact.id
                            }
                            .testTag("call_queue_contact_${contact.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedContactIds = if (isChecked) selectedContactIds + contact.id else selectedContactIds - contact.id
                            },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(contact.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                PhoneDisplayFormatter.formatNumberForDisplay(num),
                                style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val chosen = contacts
                        .filter { it.id in selectedContactIds && it.primaryNumber.isNotBlank() }
                        .map { it.primaryNumber to it.displayName }
                    if (chosen.isNotEmpty()) {
                        onStartQueue("Custom Queue", chosen)
                        onDismiss()
                    }
                },
                enabled = selectedContactIds.isNotEmpty(),
                modifier = Modifier.testTag("call_queue_start_custom"),
            ) {
                Text("Start Queue (${selectedContactIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun CallQueueBanner(
    state: CallQueueState,
    onCallNext: () -> Unit,
    onSkip: () -> Unit,
    onRemindOneHour: () -> Unit,
    onEndQueue: () -> Unit,
    modifier: Modifier = Modifier,
    defaultReminderDestination: ReminderDestination = ReminderDestination.IN_APP,
    onRemindOneHourCalendar: (() -> Unit)? = null,
    /** Call list mode: "How did it go?" after each call, with an optional note. */
    onRecordOutcome: ((com.myphone.dialer.domain.telecom.QueueOutcome, String) -> Unit)? = null,
    onShareSummary: ((String) -> Unit)? = null,
) {
    val current = state.currentItem
    val awaiting = state.awaitingOutcomeItem?.takeIf { onRecordOutcome != null }
    if (current == null && awaiting == null && !state.isComplete) return
    TonalSurfaceCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("call_queue_active_banner"),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (awaiting != null && onRecordOutcome != null) {
                QueueOutcomeSection(item = awaiting, onRecordOutcome = onRecordOutcome)
            }
            if (current == null) {
                if (state.isComplete) {
                    QueueSummarySection(state = state, onShareSummary = onShareSummary, onClose = onEndQueue)
                }
                return@Column
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.QueuePlayNext,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${state.positionLabel()} • Next: ${current.displayName}",
                        style = MaterialTheme.typography.labelLarge.withPhoneNumerals(),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${state.title} • ${PhoneDisplayFormatter.formatNumberForDisplay(current.phoneNumber)}",
                        style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onEndQueue,
                    modifier = Modifier.size(40.dp).testTag("call_queue_end_button"),
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "End queue",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onCallNext,
                    modifier = Modifier.testTag("call_queue_call_next_button"),
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Call Next")
                }
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier.testTag("call_queue_skip_button"),
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Skip")
                }
                if (defaultReminderDestination == ReminderDestination.DEFAULT_CALENDAR && onRemindOneHourCalendar != null) {
                    OutlinedButton(
                        onClick = onRemindOneHourCalendar,
                        modifier = Modifier.testTag("call_queue_remind_button"),
                    ) {
                        Icon(Icons.Rounded.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Calendar 1h")
                    }
                    OutlinedButton(
                        onClick = onRemindOneHour,
                        modifier = Modifier.testTag("call_queue_remind_in_app_button"),
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("In-app 1h")
                    }
                } else {
                    OutlinedButton(
                        onClick = onRemindOneHour,
                        modifier = Modifier.testTag("call_queue_remind_button"),
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remind 1h")
                    }
                    if (onRemindOneHourCalendar != null) {
                        OutlinedButton(
                            onClick = onRemindOneHourCalendar,
                            modifier = Modifier.testTag("call_queue_remind_calendar_button"),
                        ) {
                            Icon(Icons.Rounded.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Calendar 1h")
                        }
                    }
                }
            }
        }
    }
}

/** "How did it go with Aarav?" Done / No answer / Call back, and a note. */
@Composable
private fun QueueOutcomeSection(
    item: com.myphone.dialer.domain.telecom.CallQueueItem,
    onRecordOutcome: (com.myphone.dialer.domain.telecom.QueueOutcome, String) -> Unit,
) {
    var note by rememberSaveable(item.phoneNumber, item.calledAtMillis) { mutableStateOf("") }
    var showNote by rememberSaveable(item.phoneNumber, item.calledAtMillis) { mutableStateOf(false) }
    Column(
        modifier = Modifier.testTag("call_queue_outcome"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "How did it go with ${item.displayName}?",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            com.myphone.dialer.domain.telecom.QueueOutcome.entries.forEach { outcome ->
                FilledTonalButton(
                    onClick = { onRecordOutcome(outcome, note) },
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("call_queue_outcome_${outcome.name.lowercase()}"),
                ) {
                    Text(outcome.label, maxLines = 1)
                }
            }
            TextButton(
                onClick = { showNote = !showNote },
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("call_queue_outcome_note_toggle"),
            ) {
                Text(if (showNote) "Hide note" else "Add note", maxLines = 1)
            }
        }
        if (showNote) {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text("What was agreed?") },
                minLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("call_queue_outcome_note"),
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.12f))
    }
}

/** The list is done: "5 done · 2 to call back · 1 no answer", Share and Close. */
@Composable
private fun QueueSummarySection(
    state: CallQueueState,
    onShareSummary: ((String) -> Unit)?,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier.testTag("call_queue_summary"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "${state.title} finished",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Text(
            text = state.summaryLine(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onShareSummary != null) {
                FilledTonalButton(
                    onClick = { onShareSummary(state.shareableSummary()) },
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("call_queue_summary_share"),
                ) {
                    Text("Share summary", maxLines = 1)
                }
            }
            TextButton(
                onClick = onClose,
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("call_queue_summary_close"),
            ) {
                Text("Close", maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ContactCallPrefsDialog(
    contactLabel: String,
    currentPref: ContactCallPref?,
    onDismiss: () -> Unit,
    onSave: (startMuted: Boolean, pattern: VibrationPatternType, ringtoneUri: String) -> Unit,
) {
    val context = LocalContext.current
    var startMuted by remember(currentPref) { mutableStateOf(currentPref?.startMuted ?: false) }
    var selectedPattern by remember(currentPref) {
        mutableStateOf(currentPref?.vibrationPattern ?: VibrationPatternType.DEFAULT)
    }
    var ringtoneUri by remember(currentPref) { mutableStateOf(currentPref?.ringtoneUri.orEmpty()) }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            ringtoneUri = picked?.toString().orEmpty()
        }
    }

    val ringtoneTitle = remember(ringtoneUri) {
        if (ringtoneUri.isBlank()) {
            "System default"
        } else {
            runCatchingLogged {
                RingtoneManager.getRingtone(context, Uri.parse(ringtoneUri))?.getTitle(context)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Custom ringtone"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Call Alerts & Audio • $contactLabel") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("contact_call_prefs_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { startMuted = !startMuted },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Start muted on answer", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Automatically mute microphone when calls with this contact connect",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = startMuted,
                        onCheckedChange = { startMuted = it },
                        modifier = Modifier.testTag("contact_pref_start_muted_switch"),
                    )
                }

                HorizontalDivider()
                Text("Custom vibration pattern", style = MaterialTheme.typography.labelLarge)
                VibrationPatternType.entries.forEach { pattern ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedPattern = pattern }
                            .testTag("contact_pref_vib_${pattern.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedPattern == pattern,
                            onClick = { selectedPattern = pattern },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pattern.displayName, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                pattern.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                HorizontalDivider()
                Text("Custom ringtone", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = ringtoneTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                if (ringtoneUri.isNotBlank()) {
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(ringtoneUri))
                                }
                            }
                            runCatchingLogged { ringtonePickerLauncher.launch(intent) }
                                .onFailure {
                                    Toast.makeText(context, "Ringtone picker unavailable", Toast.LENGTH_SHORT).show()
                                }
                        },
                        modifier = Modifier.testTag("contact_pref_pick_ringtone"),
                    ) {
                        Text("Pick")
                    }
                    if (ringtoneUri.isNotBlank()) {
                        TextButton(onClick = { ringtoneUri = "" }) { Text("Reset") }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(startMuted, selectedPattern, ringtoneUri)
                    onDismiss()
                },
                modifier = Modifier.testTag("contact_pref_save_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun SmartNoteActionChipsRow(
    actions: ExtractedNoteActions,
    onScheduleReminder: ((remindAtMillis: Long, label: String) -> Unit)? = null,
    onOpenCalendar: ((startMillis: Long, label: String) -> Unit)? = null,
    onLogPayment: ((amountText: String, currencySymbol: String, cleanedNote: String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    defaultReminderDestination: ReminderDestination = ReminderDestination.IN_APP,
) {
    if (!actions.hasAny) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("smart_note_actions_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        actions.reminderAction?.let { rem ->
            val renderRemindChip = @Composable {
                if (onScheduleReminder != null) {
                    FilterChip(
                        selected = false,
                        onClick = { onScheduleReminder(rem.triggerAtMillis, rem.displayLabel) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Alarm,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text("Remind ${rem.displayLabel}") },
                        modifier = Modifier.testTag("smart_note_action_remind"),
                    )
                }
            }
            val renderCalendarChip = @Composable {
                if (onOpenCalendar != null) {
                    FilterChip(
                        selected = false,
                        onClick = { onOpenCalendar(rem.triggerAtMillis, rem.displayLabel) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Event,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text("Calendar ${rem.displayLabel}") },
                        modifier = Modifier.testTag("smart_note_action_calendar"),
                    )
                }
            }
            if (defaultReminderDestination == ReminderDestination.DEFAULT_CALENDAR) {
                renderCalendarChip()
                renderRemindChip()
            } else {
                renderRemindChip()
                renderCalendarChip()
            }
        }
        actions.paymentAction?.let { pay ->
            if (onLogPayment != null) {
                FilterChip(
                    selected = false,
                    onClick = { onLogPayment(pay.amountText, pay.currencySymbol, pay.cleanedNote) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.AccountBalanceWallet,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text("Log ${pay.displayLabel} in Ledger") },
                    modifier = Modifier.testTag("smart_note_action_payment"),
                )
            }
        }
        val chipContext = androidx.compose.ui.platform.LocalContext.current
        actions.referenceCodes.forEachIndexed { idx, ref ->
            FilterChip(
                selected = false,
                onClick = {
                    val cm = chipContext.getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText(ref.label, ref.code))
                    android.widget.Toast.makeText(
                        chipContext,
                        "Copied ${ref.label}: ${ref.code}",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                },
                label = { Text("Copy ${ref.label} ${ref.code}") },
                modifier = Modifier.testTag("smart_note_action_ref_$idx"),
            )
        }
        actions.phoneNumbers.forEachIndexed { idx, ph ->
            FilterChip(
                selected = false,
                onClick = {
                    val cm = chipContext.getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Phone", ph.dialableNumber))
                    android.widget.Toast.makeText(
                        chipContext,
                        "Copied ${ph.dialableNumber}",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                },
                label = { Text("Copy ${ph.dialableNumber}") },
                modifier = Modifier.testTag("smart_note_action_phone_$idx"),
            )
        }
        actions.emails.forEachIndexed { idx, em ->
            FilterChip(
                selected = false,
                onClick = {
                    val cm = chipContext.getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Email", em.email))
                    android.widget.Toast.makeText(
                        chipContext,
                        "Copied ${em.email}",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                },
                label = { Text("Copy ${em.email}") },
                modifier = Modifier.testTag("smart_note_action_email_$idx"),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GuestDialerOverlayScreen(
    onPlaceCall: (String) -> Unit,
    onRequestUnlock: () -> Unit,
) {
    var digits by remember { mutableStateOf("") }
    val rows = remember {
        listOf(
            listOf("1" to "", "2" to "ABC", "3" to "DEF"),
            listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
            listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
            listOf("*" to "", "0" to "+", "#" to ""),
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("guest_dialer_overlay"),
        color = MaterialTheme.colorScheme.background,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            val compact = maxHeight < 680.dp
            val keySize = if (compact) 58.dp else 68.dp
            val rowVerticalPadding = if (compact) 4.dp else 6.dp
            val callButtonSize = if (compact) 58.dp else 64.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = if (compact) 10.dp else 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TonalSurfaceCard(
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Guest Dialer Mode",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Recents, Contacts, Notes & Ledger are hidden",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                            )
                        }
                        TextButton(
                            onClick = onRequestUnlock,
                            modifier = Modifier.testTag("guest_dialer_unlock_button"),
                        ) {
                            Text("Unlock")
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = if (digits.isEmpty()) "Enter number" else digits,
                        style = MaterialTheme.typography.headlineMedium.withPhoneNumerals(),
                        color = if (digits.isEmpty()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).testTag("guest_dialer_digits"),
                    )
                    if (digits.isNotEmpty()) {
                        IconButton(
                            onClick = { digits = digits.dropLast(1) },
                            modifier = Modifier.testTag("guest_dialer_backspace"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete digit")
                        }
                    }
                }

                Spacer(Modifier.height(if (compact) 12.dp else 20.dp))

                rows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = rowVerticalPadding),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        row.forEach { (key, letters) ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .size(keySize)
                                    .combinedClickable(
                                        onClick = { digits += key },
                                        onLongClick = {
                                            if (key == "0") {
                                                digits += "+"
                                            }
                                        },
                                    )
                                    .testTag("guest_dialer_key_$key"),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = key,
                                        style = MaterialTheme.typography.headlineSmall.withPhoneNumerals(),
                                        fontWeight = FontWeight.Medium,
                                    )
                                    if (letters.isNotEmpty()) {
                                        Text(
                                            text = letters,
                                            style = NumberLabelStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(if (compact) 12.dp else 16.dp))

                FloatingActionButton(
                    onClick = {
                        if (digits.isNotBlank()) {
                            onPlaceCall(digits)
                        }
                    },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(callButtonSize).testTag("guest_dialer_call_button"),
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = "Call", modifier = Modifier.size(28.dp))
                }

                Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
            }
        }
    }
}
