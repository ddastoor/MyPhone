package com.myphone.dialer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.telecom.PreCallContextChannel
import com.myphone.dialer.domain.telecom.PreCallContextHelper

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreCallContextDialog(
    rawNumber: String,
    displayName: String,
    defaultCountryIso: String = "US",
    onDismiss: () -> Unit,
    onSendAndCall: (channel: PreCallContextChannel, formattedMessage: String, rawNumber: String) -> Unit,
) {
    var contextText by remember { mutableStateOf(PreCallContextHelper.PRESET_LABELS.first()) }
    var channel by remember { mutableStateOf(PreCallContextChannel.SMS) }

    val formattedPreview = remember(contextText) {
        PreCallContextHelper.formatHeadsUpMessage(contextText)
    }
    val targetLabel = displayName.trim().ifEmpty {
        PhoneDisplayFormatter.formatNumberForDisplay(rawNumber)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Call $targetLabel with context") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("pre_call_context_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Quick presets",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "Urgent - please pick up" to "pre_call_preset_urgent",
                        "Quick 2-min question" to "pre_call_preset_quick",
                        "At the gate / outside" to "pre_call_preset_gate",
                    ).forEach { (preset, tag) ->
                        FilterChip(
                            selected = contextText == preset,
                            onClick = { contextText = preset },
                            label = { Text(preset) },
                            modifier = Modifier.testTag(tag),
                        )
                    }
                }
                OutlinedTextField(
                    value = contextText,
                    onValueChange = { contextText = it },
                    label = { Text("Reason or note") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_call_custom_input"),
                )
                Text(
                    text = "Send heads-up via",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = channel == PreCallContextChannel.SMS,
                        onClick = { channel = PreCallContextChannel.SMS },
                        label = { Text("SMS") },
                        modifier = Modifier.testTag("pre_call_channel_sms"),
                    )
                    FilterChip(
                        selected = channel == PreCallContextChannel.WHATSAPP,
                        onClick = { channel = PreCallContextChannel.WHATSAPP },
                        label = { Text("WhatsApp") },
                        modifier = Modifier.testTag("pre_call_channel_whatsapp"),
                    )
                }
                Text(
                    text = if (channel == PreCallContextChannel.SMS) {
                        "Sends SMS automatically in the background, then dials immediately."
                    } else {
                        "Opens WhatsApp pre-filled (tap Send in WhatsApp) + posts a 1-tap Call Now banner."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("pre_call_channel_helper_text"),
                )
                Text(
                    text = "Preview: $formattedPreview",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSendAndCall(channel, formattedPreview, rawNumber)
                },
                enabled = rawNumber.isNotBlank() && contextText.isNotBlank(),
                modifier = Modifier.testTag("pre_call_send_and_dial_button"),
            ) {
                Text(if (channel == PreCallContextChannel.SMS) "Send SMS & Call" else "Open WhatsApp & Call")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
