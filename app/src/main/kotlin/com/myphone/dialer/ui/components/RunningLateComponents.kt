package com.myphone.dialer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.calendar.RunningLate

/** "Design review at 4:30 · Running late?" above the tabs while a meeting is about to start. */
@Composable
fun RunningLateBanner(
    title: String,
    timeLabel: String,
    onTellThem: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(SegmentedListOuterRadius),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("running_late_banner"),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.DirectionsRun, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = "$title at $timeLabel",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onTellThem, modifier = Modifier.heightIn(min = 40.dp).testTag("running_late_tell")) {
                Text("Running late?", fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("running_late_dismiss")) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Pick how late and who hears it; each gets their own SMS. */
@Composable
fun RunningLateDialog(
    meetingTitle: String,
    recipients: List<PhoneContact>,
    onSend: (numbers: List<String>, message: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutes by rememberSaveable { mutableStateOf(10) }
    var unchecked by remember { mutableStateOf(emptySet<Long>()) }
    val message = RunningLate.message(minutes, meetingTitle)
    val chosen = recipients.filter { it.id !in unchecked }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("running_late_dialog"),
        title = { Text("Running late") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RunningLate.MINUTE_OPTIONS.forEach { option ->
                        FilterChip(
                            selected = minutes == option,
                            onClick = { minutes = option },
                            label = { Text("$option min") },
                            modifier = Modifier.heightIn(min = 40.dp).testTag("running_late_${option}m"),
                        )
                    }
                }
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp).testTag("running_late_message"))
                }
                if (recipients.isEmpty()) {
                    Text(
                        "None of the attendees are in your contacts with a phone number.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    recipients.forEach { contact ->
                        val checked = contact.id !in unchecked
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(
                                    value = checked,
                                    role = Role.Checkbox,
                                    onValueChange = { on -> unchecked = if (on) unchecked - contact.id else unchecked + contact.id },
                                )
                                .testTag("running_late_recipient_${contact.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Text(contact.displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSend(chosen.map { it.primaryNumber }, message) },
                enabled = chosen.isNotEmpty(),
                modifier = Modifier.testTag("running_late_send"),
            ) { Text(if (chosen.size <= 1) "Send SMS" else "Send ${chosen.size} SMS") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
