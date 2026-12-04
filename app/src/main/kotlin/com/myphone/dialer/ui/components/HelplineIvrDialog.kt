package com.myphone.dialer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.IvrShortcut
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.ui.theme.withTabularNumerals

@Composable
fun HelplineIvrDialog(
    shortcuts: List<IvrShortcut>,
    contacts: List<PhoneContact>,
    defaultCountryIso: String = "US",
    onDismiss: () -> Unit,
    onDialHelpline: (String) -> Unit,
    onAddHelplineShortcut: ((phoneNumber: String, label: String, dtmfSequence: String) -> Unit)? = null,
) {
    var showAddForm by remember { mutableStateOf(false) }
    var newPhone by remember { mutableStateOf("") }
    var newLabel by remember { mutableStateOf("") }
    var newDtmf by remember { mutableStateOf("") }

    val grouped = remember(shortcuts, contacts, defaultCountryIso) {
        shortcuts.groupBy { shortcut ->
            PhoneNumberNormalizer.normalizeLookupKey(shortcut.phoneNumber, defaultCountryIso)
                .ifEmpty { shortcut.phoneNumber }
        }.entries.map { (_, items) ->
            val primaryNumber = items.first().phoneNumber
            val matchedName = contacts.firstOrNull { contact ->
                contact.phones.any { phone ->
                    PhoneNumberNormalizer.numbersMatch(phone.number, primaryNumber, defaultCountryIso)
                }
            }?.displayName
            Triple(matchedName ?: PhoneDisplayFormatter.formatNumberForDisplay(primaryNumber), primaryNumber, items)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Helplines & IVR shortcuts") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("ivr_helplines_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (grouped.isEmpty()) {
                    Text(
                        text = "No IVR helpline shortcuts saved yet. Save toll-free menus (e.g. ,1,,0#) for 1-tap dialing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    grouped.forEach { (title, number, items) ->
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(title, style = MaterialTheme.typography.titleSmall)
                                if (title != number) {
                                    Text(
                                        text = PhoneDisplayFormatter.formatNumberForDisplay(number),
                                        style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                items.forEach { shortcut ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(shortcut.label, style = MaterialTheme.typography.bodyMedium)
                                            Text(
                                                text = shortcut.dtmfSequence,
                                                style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                                fontFamily = FontFamily.Monospace,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        FilledTonalIconButton(
                                            onClick = {
                                                val seq = shortcut.dtmfSequence.trim()
                                                val dialString = if (seq.startsWith(",")) {
                                                    "${shortcut.phoneNumber}$seq"
                                                } else {
                                                    "${shortcut.phoneNumber},$seq"
                                                }
                                                onDialHelpline(dialString)
                                            },
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Call,
                                                contentDescription = "Dial ${shortcut.label}",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (onAddHelplineShortcut != null) {
                    if (showAddForm) {
                        HorizontalDivider()
                        OutlinedTextField(
                            value = newPhone,
                            onValueChange = { newPhone = it },
                            label = { Text("Helpline number") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = newLabel,
                            onValueChange = { newLabel = it },
                            label = { Text("Menu label (e.g. Speak to Agent)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = newDtmf,
                            onValueChange = { newDtmf = it },
                            label = { Text("DTMF sequence (e.g. ,1,,0#)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                onAddHelplineShortcut(newPhone, newLabel, newDtmf)
                                newPhone = ""
                                newLabel = ""
                                newDtmf = ""
                                showAddForm = false
                            },
                            enabled = newPhone.isNotBlank() && newLabel.isNotBlank() &&
                                newDtmf.any { it in '0'..'9' || it == '*' || it == '#' },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Save helpline shortcut")
                        }
                    } else {
                        TextButton(onClick = { showAddForm = true }) {
                            Text("Add helpline shortcut")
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
