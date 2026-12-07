package com.myphone.dialer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.telecom.ParsedBusinessCard
import com.myphone.dialer.ui.theme.withTabularNumerals

@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun SharedContactImportDialog(
    initialCard: ParsedBusinessCard,
    defaultCountryIso: String = "US",
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String, email: String, address: String, notes: String, expiresAtMillis: Long?) -> Unit,
    onDial: (String) -> Unit,
    onWhatsApp: (String) -> Unit,
    onSaveWithUpi: ((name: String, phone: String, email: String, address: String, notes: String, upiId: String, expiresAtMillis: Long?) -> Unit)? = null,
    onPayUpi: ((upiId: String, phone: String, name: String) -> Unit)? = null,
    onCallLater: ((phone: String, name: String, notes: String) -> Unit)? = null,
) {
    var name by remember(initialCard) { mutableStateOf(initialCard.displayName) }
    var phone by remember(initialCard) { mutableStateOf(initialCard.primaryPhone) }
    var email by remember(initialCard) { mutableStateOf(initialCard.email) }
    var address by remember(initialCard) { mutableStateOf(initialCard.postalAddress) }
    var notes by remember(initialCard) { mutableStateOf(initialCard.notes) }
    var upiId by remember(initialCard) { mutableStateOf(initialCard.upiId) }
    var selectedTtlHours by remember(initialCard) { mutableStateOf<Int?>(null) }

    val ttlOptions = remember {
        listOf(
            null to ("Permanent" to "shared_import_ttl_permanent"),
            24 to ("24 hours" to "shared_import_ttl_24h"),
            72 to ("3 days" to "shared_import_ttl_3d"),
            168 to ("7 days" to "shared_import_ttl_7d"),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Import Scanned Contact") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("shared_contact_import_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shared_import_name_input"),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone number") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.withTabularNumerals(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shared_import_phone_input"),
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shared_import_email_input"),
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address (optional)") },
                    minLines = 1,
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shared_import_address_input"),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    minLines = 1,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shared_import_notes_input"),
                )
                OutlinedTextField(
                    value = upiId,
                    onValueChange = { upiId = it },
                    label = { Text("UPI ID (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shared_import_upi_input"),
                )
                Text(
                    text = "Keep contact",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ttlOptions.forEach { (hours, meta) ->
                        FilterChip(
                            selected = selectedTtlHours == hours,
                            onClick = { selectedTtlHours = hours },
                            label = { Text(meta.first) },
                            modifier = Modifier.testTag(meta.second),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onDial(phone.trim()) },
                        enabled = phone.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("shared_import_dial_button"),
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Dial")
                    }
                    OutlinedButton(
                        onClick = { onWhatsApp(phone.trim()) },
                        enabled = phone.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("shared_import_whatsapp_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("WhatsApp")
                    }
                }
                if (onCallLater != null) {
                    OutlinedButton(
                        onClick = { onCallLater(phone.trim(), name.trim(), notes.trim()) },
                        enabled = phone.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("shared_import_call_later_button"),
                    ) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Call Later (Remind without saving)")
                    }
                }
                if (onPayUpi != null) {
                    OutlinedButton(
                        onClick = { onPayUpi(upiId.trim(), phone.trim(), name.trim()) },
                        enabled = upiId.isNotBlank() || phone.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("shared_import_pay_upi_button"),
                    ) {
                        Icon(Icons.Rounded.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pay UPI")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val expiresAt = selectedTtlHours?.let { hours ->
                        System.currentTimeMillis() + hours * 3_600_000L
                    }
                    val resolvedName = name.trim().ifEmpty { phone.trim() }
                    if (onSaveWithUpi != null) {
                        onSaveWithUpi(
                            resolvedName,
                            phone.trim(),
                            email.trim(),
                            address.trim(),
                            notes.trim(),
                            upiId.trim(),
                            expiresAt,
                        )
                    } else {
                        onSave(
                            resolvedName,
                            phone.trim(),
                            email.trim(),
                            address.trim(),
                            notes.trim(),
                            expiresAt,
                        )
                    }
                },
                enabled = phone.isNotBlank() && (name.isNotBlank() || phone.isNotBlank()),
                modifier = Modifier.testTag("shared_import_save_button"),
            ) {
                Text("Save Contact")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
