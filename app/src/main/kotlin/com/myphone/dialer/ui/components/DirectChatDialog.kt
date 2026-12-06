package com.myphone.dialer.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import com.myphone.dialer.ui.theme.withTabularNumerals

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DirectChatChooserDialog(
    rawNumber: String,
    defaultCountryIso: String = "US",
    onDismiss: () -> Unit,
    onSelectPlatform: (DirectChatPlatform, String) -> Unit,
    onPayNumber: ((String) -> Unit)? = null,
    latestNote: String = "",
    contactAddress: String = "",
    onSelectPlatformWithMessage: ((DirectChatPlatform, String, String) -> Unit)? = null,
    payeeName: String? = null,
    noteOrVpaHint: String? = null,
) {
    val context = LocalContext.current
    val normalized = DirectChatHelper.normalizeE164ForChat(rawNumber, defaultCountryIso)
        .ifEmpty { rawNumber.trim() }
    var draftMessage by remember(rawNumber) { mutableStateOf("") }
    var pendingUpiPicker by remember(rawNumber) { mutableStateOf<PaymentLaunchHelper.UpiPickerRequest?>(null) }

    pendingUpiPicker?.let { pickerRequest ->
        UpiAppPickerDialog(
            request = pickerRequest,
            onDismiss = {
                pendingUpiPicker = null
                onDismiss()
            },
            onSelectApp = { target ->
                pendingUpiPicker = null
                PaymentLaunchHelper.launchUpiAppNormally(
                    context = context,
                    target = target,
                    copiedText = pickerRequest.copiedText,
                )
                onDismiss()
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Direct chat") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("direct_chat_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = PhoneDisplayFormatter.formatNumberForDisplay(normalized),
                    style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val callBackText = "Tried calling you just now — please call back when free."
                    FilterChip(
                        selected = draftMessage == callBackText,
                        onClick = { draftMessage = callBackText },
                        label = { Text("Call back") },
                        modifier = Modifier.testTag("direct_chat_template_call_back"),
                    )
                    if (latestNote.isNotBlank()) {
                        val trimmedNote = latestNote.trim()
                        FilterChip(
                            selected = draftMessage == trimmedNote,
                            onClick = { draftMessage = trimmedNote },
                            label = { Text("Latest note") },
                            modifier = Modifier.testTag("direct_chat_template_note"),
                        )
                    }
                    if (contactAddress.isNotBlank()) {
                        val addrText = "Address: ${contactAddress.trim()}"
                        FilterChip(
                            selected = draftMessage == addrText,
                            onClick = { draftMessage = addrText },
                            label = { Text("Address") },
                            modifier = Modifier.testTag("direct_chat_template_address"),
                        )
                    }
                }
                OutlinedTextField(
                    value = draftMessage,
                    onValueChange = { draftMessage = it },
                    label = { Text("Message draft (optional)") },
                    minLines = 1,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("direct_chat_message_input"),
                )
                DirectChatPlatform.entries.forEach { platform ->
                    val optionInteraction = remember { MutableInteractionSource() }
                    TonalSurfaceCard(
                        shape = RoundedCornerShape(14.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .tactilePress(optionInteraction, pressedScale = 0.98f)
                            .clip(RoundedCornerShape(14.dp))
                            .testTag(platform.testTag)
                            .clickable(
                                interactionSource = optionInteraction,
                                indication = LocalIndication.current,
                            ) {
                                val cleanMsg = draftMessage.trim()
                                if (cleanMsg.isNotEmpty() && onSelectPlatformWithMessage != null) {
                                    onSelectPlatformWithMessage(platform, rawNumber, cleanMsg)
                                } else if (cleanMsg.isNotEmpty()) {
                                    DirectChatHelper.launchDirectChat(
                                        context = context,
                                        rawNumber = rawNumber,
                                        platform = platform,
                                        defaultCountryIso = defaultCountryIso,
                                        initialMessage = cleanMsg,
                                    )
                                } else {
                                    onSelectPlatform(platform, rawNumber)
                                }
                                onDismiss()
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (platform == DirectChatPlatform.SMS) {
                                    Icons.Rounded.Sms
                                } else {
                                    Icons.AutoMirrored.Rounded.Chat
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Open in ${platform.label}",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = if (platform == DirectChatPlatform.SMS) {
                                        "Send a text message without saving"
                                    } else {
                                        "Start chat via ${platform.label} without saving contact"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                val payInteraction = remember { MutableInteractionSource() }
                TonalSurfaceCard(
                    shape = RoundedCornerShape(14.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePress(payInteraction, pressedScale = 0.98f)
                        .clip(RoundedCornerShape(14.dp))
                        .testTag("action_pay_number")
                        .clickable(
                            interactionSource = payInteraction,
                            indication = LocalIndication.current,
                        ) {
                            if (onPayNumber != null) {
                                onPayNumber(rawNumber)
                                onDismiss()
                            } else {
                                val req = PaymentLaunchHelper.preparePayNumber(
                                    context = context,
                                    rawNumber = rawNumber,
                                    defaultCountryIso = defaultCountryIso,
                                    payeeName = payeeName?.takeIf { it.isNotBlank() },
                                )
                                if (req != null) {
                                    pendingUpiPicker = req
                                } else {
                                    onDismiss()
                                }
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Payments,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pay Number",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = "Copy number & choose a UPI app to open",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
