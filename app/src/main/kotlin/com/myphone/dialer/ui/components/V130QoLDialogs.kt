package com.myphone.dialer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.telecom.MissedCallTriageItem
import com.myphone.dialer.domain.telecom.SmartCopyFormatter
import com.myphone.dialer.ui.theme.withTabularNumerals

/**
 * Feature #2: "Just Came Out of a Meeting" Missed-Call Batch Triage dialog.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MissedCallTriageDialog(
    items: List<MissedCallTriageItem>,
    onDismiss: () -> Unit,
    onCallBack: (MissedCallTriageItem) -> Unit,
    onPolitePing: (MissedCallTriageItem) -> Unit,
    onRemindLater: (MissedCallTriageItem) -> Unit,
    onMarkHandled: (MissedCallTriageItem) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("missed_call_triage_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = { Text("Triage missed calls (${items.size})") },
        text = {
            if (items.isEmpty()) {
                Text(
                    text = "All caught up — no unreturned missed calls left.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 390.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Quickly call back, send a \"Just saw your call\" ping, schedule a reminder, or mark handled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    items.forEachIndexed { idx, item ->
                        val title = item.displayName.ifBlank {
                            PhoneDisplayFormatter.formatNumberForDisplay(item.phoneNumber)
                        }
                        val countSuffix = if (item.missedCount > 1) " (${item.missedCount}×)" else ""
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("missed_triage_card_$idx"),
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
                                            text = "$title$countSuffix",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = PhoneDisplayFormatter.formatDateTime(item.latestTimestampMillis),
                                            style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(
                                        onClick = { onMarkHandled(item) },
                                        modifier = Modifier.testTag("missed_triage_done_$idx"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Mark handled",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    val compactBtnPadding = androidx.compose.foundation.layout.PaddingValues(
                                        horizontal = 8.dp,
                                        vertical = 6.dp,
                                    )
                                    Button(
                                        onClick = { onCallBack(item) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = compactBtnPadding,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("missed_triage_call_$idx"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Call,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            "Call",
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onPolitePing(item) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = compactBtnPadding,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("missed_triage_ping_$idx"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Chat,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            "Ping",
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onRemindLater(item) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = compactBtnPadding,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("missed_triage_remind_$idx"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Schedule,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            "Later",
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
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
                Text("Close")
            }
        },
    )
}

/**
 * Feature #6: Smart Copy Micro-Menu dialog (Name + Number, 10-Digit Clean for forms, International E.164).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SmartCopyDialog(
    rawNumber: String,
    displayName: String = "",
    defaultCountryIso: String = "US",
    onDismiss: () -> Unit,
    onCopyOption: (label: String, value: String) -> Unit,
) {
    val options = SmartCopyFormatter.buildOptions(
        rawNumber = rawNumber,
        displayName = displayName,
        defaultCountryIso = defaultCountryIso,
    )
    val rows = listOf(
        Triple("Name + Number", options.nameAndNumber, "smart_copy_name_number"),
        Triple("Clean Digits (for forms)", options.cleanDigitsForForms, "smart_copy_digits_clean"),
        Triple("International (E.164)", options.e164International, "smart_copy_e164"),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("smart_copy_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text("Smart Copy") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rows.forEach { (title, value, tag) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onCopyOption(title, value)
                                onDismiss()
                            }
                            .testTag(tag),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy $title",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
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
