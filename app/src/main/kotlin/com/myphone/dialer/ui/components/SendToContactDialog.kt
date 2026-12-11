package com.myphone.dialer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.search.NumberSearchMatcher
import com.myphone.dialer.ui.theme.withPhoneNumerals

/** "Send to contact": pick who gets the shared text, by SMS or WhatsApp (you tap Send there). */
@Composable
fun SendToContactDialog(
    text: String,
    contacts: List<PhoneContact>,
    onSendSms: (number: String) -> Unit,
    onSendWhatsApp: (number: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(query, contacts) {
        val q = NumberSearchMatcher.foldForTextSearch(query.trim())
        contacts
            .filter { it.primaryNumber.isNotBlank() }
            .filter { c ->
                q.isEmpty() ||
                    NumberSearchMatcher.foldForTextSearch(c.displayName).contains(q) ||
                    c.nicknames.any { NumberSearchMatcher.foldForTextSearch(it).contains(q) } ||
                    (query.count { it.isDigit() } >= 3 && c.phones.any { NumberSearchMatcher.matches(query, it.number) })
            }
            .sortedBy { it.displayName.lowercase() }
            .take(MAX_ROWS)
    }
    val typedNumber = query.trim().takeIf { q -> q.count { it.isDigit() } >= 6 && q.all { it.isDigit() || it in "+ -()" } }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("send_to_contact_dialog"),
        title = { Text("Send to…") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(12.dp)
                            .testTag("send_to_contact_preview"),
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Name or number") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("send_to_contact_search"),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                ) {
                    if (typedNumber != null) {
                        item(key = "typed") {
                            RecipientRow(
                                name = "Send to ${typedNumber.trim()}",
                                number = typedNumber,
                                onSms = { onSendSms(typedNumber) },
                                onWhatsApp = { onSendWhatsApp(typedNumber) },
                                tag = "send_to_contact_typed",
                            )
                        }
                    }
                    items(matches, key = { it.id }) { contact ->
                        RecipientRow(
                            name = contact.displayName,
                            number = contact.primaryNumber,
                            onSms = { onSendSms(contact.primaryNumber) },
                            onWhatsApp = { onSendWhatsApp(contact.primaryNumber) },
                            tag = "send_to_contact_${contact.id}",
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("send_to_contact_cancel")) { Text("Cancel") }
        },
    )
}

private const val MAX_ROWS = 60

@Composable
private fun RecipientRow(
    name: String,
    number: String,
    onSms: () -> Unit,
    onWhatsApp: () -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ContactAvatar(displayName = name, number = number)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                PhoneDisplayFormatter.formatNumberForDisplay(number),
                style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Two lines at large font sizes rather than cutting digits off a number.
                maxLines = 2,
            )
        }
        FilledTonalIconButton(onClick = onSms, modifier = Modifier.testTag("${tag}_sms")) {
            Icon(Icons.AutoMirrored.Rounded.Message, contentDescription = "Send by SMS to $name")
        }
        Spacer(Modifier.width(6.dp))
        FilledTonalIconButton(onClick = onWhatsApp, modifier = Modifier.testTag("${tag}_whatsapp")) {
            Icon(
                Icons.AutoMirrored.Rounded.Chat,
                contentDescription = "Send on WhatsApp to $name",
                tint = Color(0xFF1E8E3E),
            )
        }
    }
}
