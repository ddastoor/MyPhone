package com.myphone.dialer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.SignalCellularConnectedNoInternet0Bar
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/** No mobile network: call anyway (Wi‑Fi calling may work) or switch to WhatsApp or Meet. */
@Composable
fun NoSignalCallDialog(
    callee: String,
    onCallAnyway: () -> Unit,
    onWhatsApp: () -> Unit,
    onMeet: () -> Unit,
    onDontAskAgain: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("no_signal_dialog"),
        icon = { Icon(Icons.Rounded.SignalCellularConnectedNoInternet0Bar, contentDescription = null) },
        title = { Text("No mobile signal") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Calling $callee may fail unless Wi‑Fi calling is on. You can call over the internet instead.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = onCallAnyway, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("no_signal_call_anyway")) {
                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Call anyway", modifier = Modifier.padding(start = 8.dp))
                }
                FilledTonalButton(onClick = onWhatsApp, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("no_signal_whatsapp")) {
                    Icon(Icons.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("WhatsApp call", modifier = Modifier.padding(start = 8.dp))
                }
                FilledTonalButton(onClick = onMeet, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("no_signal_meet")) {
                    Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Google Meet", modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("no_signal_cancel")) { Text("Cancel") }
        },
        dismissButton = {
            TextButton(onClick = onDontAskAgain, modifier = Modifier.testTag("no_signal_dont_ask")) { Text("Don't ask again") }
        },
    )
}
