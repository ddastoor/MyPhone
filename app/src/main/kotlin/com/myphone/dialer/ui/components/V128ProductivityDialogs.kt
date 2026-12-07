package com.myphone.dialer.ui.components

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.myphone.dialer.data.QuickAlias
import com.myphone.dialer.data.QuickAliasReminderCadence
import com.myphone.dialer.data.ReminderDestination
import com.myphone.dialer.data.TempAllowlistDuration
import com.myphone.dialer.domain.telecom.LabeledClipNumber
import com.myphone.dialer.domain.telecom.TimeZoneGuardStatus
import com.myphone.dialer.ui.theme.withTabularNumerals

/**
 * Feature #2: "Don't Wake Them Up!" International Quiet-Hours pre-dial guard dialog.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun InternationalQuietHoursDialog(
    phoneNumber: String,
    displayName: String,
    status: TimeZoneGuardStatus,
    defaultReminderDestination: ReminderDestination,
    onDismiss: () -> Unit,
    onCallAnyway: () -> Unit,
    onScheduleNineAm: () -> Unit,
    onPolitePing: (() -> Unit)? = null,
) {
    val destinationLabel = if (defaultReminderDestination == ReminderDestination.DEFAULT_CALENDAR) {
        "Add to Calendar for 9:00 AM their time"
    } else {
        "Remind at 9:00 AM their time"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("intl_quiet_hours_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.NightlightRound,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
            )
        },
        title = { Text("It's late in ${status.countryLabel}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "It is currently ${status.destinationLocalTimeLabel} in ${status.countryLabel}. " +
                        "Calling ${displayName.ifBlank { PhoneDisplayFormatter.formatNumberForDisplay(phoneNumber) }} right now might wake them up.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (defaultReminderDestination == ReminderDestination.DEFAULT_CALENDAR) {
                                Icons.Rounded.Event
                            } else {
                                Icons.Rounded.Alarm
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "9:00 AM in ${status.countryLabel} is ${status.nextNineAmLocalTimeLabel} your time.",
                            style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                Button(
                    onClick = onScheduleNineAm,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("intl_quiet_schedule_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(destinationLabel)
                }
                if (onPolitePing != null) {
                    OutlinedButton(
                        onClick = onPolitePing,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("intl_quiet_polite_ping_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Chat,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Ping: \"Free to talk?\"")
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(
                onClick = onCallAnyway,
                modifier = Modifier.testTag("intl_quiet_call_anyway_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Call,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Call anyway")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("intl_quiet_cancel_button"),
            ) {
                Text("Cancel")
            }
        },
    )
}

/**
 * Feature #3: Smart Clipboard Multi-Number Picker dialog for the Dialpad.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ClipboardMultiNumberPickerDialog(
    candidates: List<LabeledClipNumber>,
    onDismiss: () -> Unit,
    onFillDialpad: (String) -> Unit,
    onCall: (String) -> Unit,
    onCallLater: ((number: String, label: String) -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("dialpad_multi_clip_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.ContentPaste,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text("Numbers found in clipboard (${candidates.size})") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                candidates.forEachIndexed { index, item ->
                    val formatted = if (item.parsed.hasExtension) {
                        item.parsed.dialableString
                    } else {
                        PhoneDisplayFormatter.formatNumberForDisplay(item.parsed.dialableString)
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onFillDialpad(item.parsed.dialableString)
                                onDismiss()
                            }
                            .testTag("multi_clip_item_$index"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                if (item.label.isNotBlank()) {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = formatted,
                                    style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                                    color = if (item.label.isNotBlank()) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (onCallLater != null) {
                                IconButton(
                                    onClick = {
                                        onCallLater(item.parsed.dialableString, item.label)
                                        onDismiss()
                                    },
                                    modifier = Modifier.testTag("multi_clip_remind_$index"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = "Call later",
                                        tint = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    onCall(item.parsed.dialableString)
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("multi_clip_call_$index"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = "Call",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

/**
 * Feature #4: 1-Tap Quick Alias dialog with selectable Weekly / Monthly / None promotion reminder.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun QuickAliasDialog(
    phoneNumber: String,
    existingAlias: QuickAlias? = null,
    defaultCadence: QuickAliasReminderCadence = QuickAliasReminderCadence.MONTHLY,
    onDismiss: () -> Unit,
    onSave: (aliasName: String, cadence: QuickAliasReminderCadence) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var aliasName by remember(phoneNumber, existingAlias) {
        mutableStateOf(existingAlias?.aliasName.orEmpty())
    }
    var selectedCadence by remember(phoneNumber, existingAlias, defaultCadence) {
        mutableStateOf(existingAlias?.reminderCadence ?: defaultCadence)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("quick_alias_dialog"),
        title = { Text(if (existingAlias != null) "Edit Quick Alias" else "Add Quick Alias") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Label ${PhoneDisplayFormatter.formatNumberForDisplay(phoneNumber)} locally inside MyPhone without cluttering Google Contacts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = aliasName,
                    onValueChange = { aliasName = it.take(60) },
                    label = { Text("Quick alias (e.g. Plumber Ramesh)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_alias_name_input"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Remind me to save permanently in Contacts",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        QuickAliasReminderCadence.entries.forEach { cadence ->
                            RefinedFilterChip(
                                selected = selectedCadence == cadence,
                                onClick = { selectedCadence = cadence },
                                label = cadence.displayName,
                                modifier = Modifier.testTag("quick_alias_cadence_${cadence.name.lowercase()}"),
                            )
                        }
                    }
                    Text(
                        text = selectedCadence.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(aliasName.trim(), selectedCadence) },
                enabled = aliasName.isNotBlank(),
                modifier = Modifier.testTag("quick_alias_save_button"),
            ) {
                Text("Save Alias")
            }
        },
        dismissButton = {
            Row {
                if (existingAlias != null && onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("quick_alias_delete_button"),
                    ) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}

/**
 * Feature #4: Review sheet for due/saved Quick Aliases — promote to permanent Contacts, snooze, keep local, or delete.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun QuickAliasReviewDialog(
    aliases: List<QuickAlias>,
    onDismiss: () -> Unit,
    onPromoteToContact: (QuickAlias) -> Unit,
    onSnooze: (QuickAlias) -> Unit,
    onKeepLocal: (QuickAlias) -> Unit,
    onDelete: (QuickAlias) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("quick_alias_review_dialog"),
        title = { Text("Make Quick Aliases permanent?") },
        text = {
            if (aliases.isEmpty()) {
                Text(
                    text = "All caught up — no Quick Aliases are waiting for review.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Promote numbers you still need into your Contacts app, snooze for later, or keep them local-only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    aliases.forEachIndexed { index, alias ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quick_alias_review_card_$index"),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = alias.aliasName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "${PhoneDisplayFormatter.formatNumberForDisplay(alias.displayNumber)} • ${alias.reminderCadence.displayName}",
                                            style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDelete(alias) },
                                        modifier = Modifier.testTag("quick_alias_review_delete_$index"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Delete alias",
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Button(
                                        onClick = { onPromoteToContact(alias) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("quick_alias_promote_$index"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PersonAdd,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Save to Contacts", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { onSnooze(alias) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("quick_alias_snooze_$index"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Snooze,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Snooze")
                                    }
                                    OutlinedButton(
                                        onClick = { onKeepLocal(alias) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("quick_alias_keep_local_$index"),
                                    ) {
                                        Text("Keep local")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        },
    )
}

/**
 * Feature #5: Targeted "Expecting a Call" Temporary Allowlist VIP Pass dialog.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun TempAllowlistDialog(
    initialPattern: String = "",
    initialLabel: String = "",
    onDismiss: () -> Unit,
    onConfirm: (rawPattern: String, label: String, duration: TempAllowlistDuration, breakThroughSilent: Boolean) -> Unit,
) {
    var pattern by remember(initialPattern) { mutableStateOf(initialPattern) }
    var label by remember(initialLabel) { mutableStateOf(initialLabel) }
    var selectedDuration by remember { mutableStateOf(TempAllowlistDuration.TWO_HOURS) }
    var breakThroughSilent by remember { mutableStateOf(true) }
    val patternValidation = remember(pattern) {
        if (pattern.isBlank()) null
        else com.myphone.dialer.data.TempAllowlistRepository.validatePattern(pattern)
    }
    val patternError = (patternValidation as? com.myphone.dialer.domain.blocking.PatternValidationResult.Invalid)?.errorMessage
    val canActivate = patternValidation is com.myphone.dialer.domain.blocking.PatternValidationResult.Valid

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("temp_allowlist_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text("Expecting a Call (VIP Pass)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Temporarily allow a specific number or prefix wildcard (e.g. 022-6123*) through Focus Shield, Block Unknown, Work SIM Quiet, and spam filters.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = { Text("Phone number or prefix (e.g. 022-6123*)") },
                    singleLine = true,
                    isError = patternError != null,
                    supportingText = patternError?.let { err -> { Text(err) } },
                    textStyle = MaterialTheme.typography.bodyLarge.withTabularNumerals(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("temp_allowlist_pattern_input"),
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(48) },
                    label = { Text("Label (optional, e.g. Doctor / Courier)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("temp_allowlist_label_input"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Auto-expire after",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TempAllowlistDuration.entries.forEach { duration ->
                            RefinedFilterChip(
                                selected = selectedDuration == duration,
                                onClick = { selectedDuration = duration },
                                label = duration.displayName,
                                modifier = Modifier.testTag("temp_allowlist_dur_${duration.name.lowercase()}"),
                            )
                        }
                    }
                }
                HorizontalDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { breakThroughSilent = !breakThroughSilent },
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ring audibly on Silent / Vibrate",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Escalate ringer for this expected call even if phone is silent",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = breakThroughSilent,
                        onCheckedChange = { breakThroughSilent = it },
                        modifier = Modifier.testTag("temp_allowlist_silent_breakthrough_switch"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(pattern.trim(), label.trim(), selectedDuration, breakThroughSilent) },
                enabled = canActivate,
                modifier = Modifier.testTag("temp_allowlist_save_button"),
            ) {
                Text("Activate Pass")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
