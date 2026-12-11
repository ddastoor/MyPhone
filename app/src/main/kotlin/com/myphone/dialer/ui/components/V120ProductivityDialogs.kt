package com.myphone.dialer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.automirrored.rounded.PhoneCallback
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.PaymentLedgerRepository
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.telecom.MyCardField
import com.myphone.dialer.domain.telecom.MyCardFormatter
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.withPhoneNumerals

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AutoRedialDialog(
    targetNumber: String,
    displayName: String,
    onDismiss: () -> Unit,
    onStart: (maxAttempts: Int, intervalSeconds: Int, autoSpeaker: Boolean) -> Unit,
) {
    val isEmergency = PhoneNumberNormalizer.isEmergencyNumber(targetNumber)
    var attempts by remember { mutableIntStateOf(5) }
    var intervalSec by remember { mutableIntStateOf(20) }
    var autoSpeaker by remember { mutableStateOf(true) }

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
                Icon(Icons.AutoMirrored.Rounded.PhoneCallback, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Auto-Redial")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("auto_redial_dialog"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (displayName.isNotBlank() && displayName != targetNumber) {
                        "$displayName (${PhoneDisplayFormatter.formatNumberForDisplay(targetNumber)})"
                    } else {
                        PhoneDisplayFormatter.formatNumberForDisplay(targetNumber)
                    },
                    style = MaterialTheme.typography.titleSmall.withPhoneNumerals(),
                )
                if (isEmergency) {
                    Text(
                        text = "Auto-Redial is disabled for emergency numbers for safety. Dial directly instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("auto_redial_emergency_blocked"),
                    )
                } else {
                    Text(
                        text = "Automatically retries until the call connects, then stops immediately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Maximum attempts", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 5, 10).forEach { count ->
                            FilterChip(
                                selected = attempts == count,
                                onClick = { attempts = count },
                                label = { Text("${count}x") },
                                modifier = Modifier.testTag("auto_redial_attempts_$count"),
                            )
                        }
                    }
                    Text("Retry interval", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 20, 30).forEach { secs ->
                            FilterChip(
                                selected = intervalSec == secs,
                                onClick = { intervalSec = secs },
                                label = { Text("${secs}s") },
                                modifier = Modifier.testTag("auto_redial_interval_$secs"),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { autoSpeaker = !autoSpeaker },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-speakerphone on connect", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Turn on speaker automatically when answered",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = autoSpeaker,
                            onCheckedChange = { autoSpeaker = it },
                            modifier = Modifier.testTag("auto_redial_speaker_switch"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!isEmergency) {
                Button(
                    onClick = { onStart(attempts, intervalSec, autoSpeaker) },
                    modifier = Modifier.testTag("auto_redial_start_button"),
                ) {
                    Text("Start Redial")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SendMyInfoDialog(
    recipientLabel: String,
    recipientNumber: String,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSendWhatsApp: (String) -> Unit,
    onSendSms: (String) -> Unit,
    onCopy: (String) -> Unit,
    onOpenMyCardEditor: () -> Unit,
) {
    val available = remember(settings) { MyCardFormatter.availableFields(settings) }
    var selected by remember(available) { mutableStateOf(available.toSet()) }
    val previewText = remember(settings, selected) {
        MyCardFormatter.formatShareText(settings, selected)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = {
            Text(
                text = "Send My Info",
                modifier = Modifier.testTag("send_my_info_title"),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("send_my_info_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (recipientLabel.isNotBlank() || recipientNumber.isNotBlank()) {
                    Text(
                        text = "To: ${recipientLabel.ifBlank { PhoneDisplayFormatter.formatNumberForDisplay(recipientNumber) }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (available.isEmpty()) {
                    Text(
                        text = "Your My Card is empty. Add your Home/Office Address, Email, Phone, Map Link, or UPI ID once to share in 2 taps.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("send_my_info_empty"),
                    )
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenMyCardEditor()
                        },
                        modifier = Modifier.testTag("send_my_info_setup_button"),
                    ) {
                        Text("Set up My Card")
                    }
                } else {
                    available.forEach { field ->
                        val checked = field in selected
                        val fieldVal = MyCardFormatter.fieldValue(settings, field)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (checked) selected - field else selected + field
                                }
                                .padding(vertical = 2.dp)
                                .testTag("my_card_field_${field.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selected = if (isChecked) selected + field else selected - field
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(field.label, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = fieldVal,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (previewText.isNotBlank()) {
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(12.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("send_my_info_preview"),
                        ) {
                            Text(
                                text = previewText,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                if (previewText.isNotBlank()) {
                                    onSendWhatsApp(previewText)
                                    onDismiss()
                                }
                            },
                            enabled = previewText.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("send_my_info_whatsapp"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("WhatsApp", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                if (previewText.isNotBlank()) {
                                    onSendSms(previewText)
                                    onDismiss()
                                }
                            },
                            enabled = previewText.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("send_my_info_sms"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Message, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("SMS", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            if (previewText.isNotBlank()) {
                                onCopy(previewText)
                                onDismiss()
                            }
                        },
                        enabled = previewText.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("send_my_info_copy"),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy to clipboard")
                    }
                }
            }
        },
        confirmButton = {
            if (available.isNotEmpty()) {
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenMyCardEditor()
                    },
                    modifier = Modifier.testTag("send_my_info_edit_card"),
                ) {
                    Text("Edit My Card")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MyCardEditDialog(
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        phone: String,
        email: String,
        homeAddress: String,
        officeAddress: String,
        mapLink: String,
        upiId: String,
    ) -> Unit,
) {
    var name by remember(settings.personalUpiName) { mutableStateOf(settings.personalUpiName) }
    var phone by remember(settings.myCardPhone) { mutableStateOf(settings.myCardPhone) }
    var email by remember(settings.myCardEmail) { mutableStateOf(settings.myCardEmail) }
    var homeAddress by remember(settings.myCardHomeAddress) { mutableStateOf(settings.myCardHomeAddress) }
    var officeAddress by remember(settings.myCardOfficeAddress) { mutableStateOf(settings.myCardOfficeAddress) }
    var mapLink by remember(settings.myCardMapLink) { mutableStateOf(settings.myCardMapLink) }
    var upiId by remember(settings.personalUpiId) { mutableStateOf(settings.personalUpiId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("My Card (Send My Info)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("my_card_edit_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Your name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("my_card_name_input"),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone / Alt number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("my_card_phone_input"),
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("my_card_email_input"),
                )
                OutlinedTextField(
                    value = homeAddress,
                    onValueChange = { homeAddress = it },
                    label = { Text("Home address") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("my_card_home_input"),
                )
                OutlinedTextField(
                    value = officeAddress,
                    onValueChange = { officeAddress = it },
                    label = { Text("Office address") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("my_card_office_input"),
                )
                OutlinedTextField(
                    value = mapLink,
                    onValueChange = { mapLink = it },
                    label = { Text("Google Maps location link") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("my_card_map_input"),
                )
                OutlinedTextField(
                    value = upiId,
                    onValueChange = { upiId = it },
                    label = { Text("Personal UPI ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("my_card_upi_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(name, phone, email, homeAddress, officeAddress, mapLink, upiId)
                    onDismiss()
                },
                modifier = Modifier.testTag("my_card_save_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PaymentLedgerDialog(
    entries: List<PaymentLedgerEntry>,
    onDismiss: () -> Unit,
    onAddPayment: (payeeName: String, phone: String, amount: String, note: String) -> Unit,
    onDeletePayment: (Long) -> Unit,
    onExportCsv: (List<PaymentLedgerEntry>) -> Unit,
    prefillPayeeName: String = "",
    prefillPhone: String = "",
    secureWindow: Boolean = false,
) {
    var payeeName by remember(prefillPayeeName) { mutableStateOf(prefillPayeeName) }
    var phone by remember(prefillPhone) { mutableStateOf(prefillPhone) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = secureFlagPolicy(secureWindow)),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Payments, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Vendor Payment Ledger")
                    if (entries.isNotEmpty()) {
                        Text(
                            text = "${entries.size} entries • Total ${PaymentLedgerRepository.formatTotal(entries)}",
                            style = TabularLabelStyle.withPhoneNumerals(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    .testTag("payment_ledger_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Log a payment", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = payeeName,
                        onValueChange = { payeeName = it },
                        label = { Text("Payee") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("ledger_payee_input"),
                    )
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("₹ Amount") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.width(110.dp).testTag("ledger_amount_input"),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Phone") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.weight(1f).testTag("ledger_phone_input"),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("ledger_note_input"),
                    )
                }
                Button(
                    onClick = {
                        if (amount.isNotBlank() && (phone.isNotBlank() || payeeName.isNotBlank())) {
                            onAddPayment(payeeName, phone.ifBlank { payeeName }, amount, note)
                            amount = ""
                            note = ""
                        }
                    },
                    enabled = PaymentLedgerRepository.parseAmount(amount) != null &&
                        (phone.isNotBlank() || payeeName.isNotBlank()),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ledger_add_button"),
                ) {
                    Text("Log Payment")
                }

                HorizontalDivider()

                if (entries.isEmpty()) {
                    Text(
                        text = "No payments logged yet. Log amounts inline from the UPI picker or above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("ledger_empty_state"),
                    )
                } else {
                    entries.forEach { entry ->
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(12.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ledger_entry_${entry.id}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${entry.formattedAmount()} • ${entry.displayName.ifBlank { entry.rawNumber }}",
                                        style = MaterialTheme.typography.titleSmall.withPhoneNumerals(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = buildString {
                                        append(PhoneDisplayFormatter.formatDateTime(entry.paidAtMillis))
                                        if (entry.upiAppLabel.isNotBlank()) {
                                            append(" • ")
                                            append(entry.upiAppLabel)
                                        }
                                        if (entry.note.isNotBlank()) {
                                            append(" • ")
                                            append(entry.note)
                                        }
                                    }
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { onDeletePayment(entry.id) },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("ledger_delete_${entry.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete payment",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (entries.isNotEmpty()) {
                OutlinedButton(
                    onClick = { onExportCsv(entries) },
                    modifier = Modifier.testTag("ledger_export_csv_button"),
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export CSV")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}
