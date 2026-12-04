package com.myphone.dialer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.contacts.ContactHygieneReport

@Composable
fun ContactCleanupDialog(
    report: ContactHygieneReport,
    onDismiss: () -> Unit,
    onMergeDuplicates: () -> Unit,
    onNormalizeToE164: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Contact hygiene & cleanup") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("contact_cleanup_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (report.totalIssues == 0) {
                    Text(
                        text = "Your contacts look clean: no duplicates or unformatted numbers found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "Duplicate groups (${report.duplicateGroups.size})",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (report.duplicateGroups.isEmpty()) {
                        Text(
                            text = "No duplicate contacts detected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        report.duplicateGroups.take(6).forEach { group ->
                            TonalSurfaceCard(
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = group.primaryContact.displayName,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    Text(
                                        text = "${group.reason} • ${group.allContacts.size} entries",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = onMergeDuplicates,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("contact_cleanup_merge_button"),
                        ) {
                            Text("Merge duplicates (${report.duplicateGroups.size})")
                        }
                    }

                    Text(
                        text = "Unformatted numbers (${report.unformattedNumbers.size})",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (report.unformattedNumbers.isEmpty()) {
                        Text(
                            text = "All numbers already match E.164 format.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        report.unformattedNumbers.take(6).forEach { item ->
                            TonalSurfaceCard(
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = item.contact.displayName,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    Text(
                                        text = "${item.originalNumber} -> ${item.e164Number}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = onNormalizeToE164,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("contact_cleanup_format_e164_button"),
                        ) {
                            Text("Format to E.164 (${report.unformattedNumbers.size})")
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
