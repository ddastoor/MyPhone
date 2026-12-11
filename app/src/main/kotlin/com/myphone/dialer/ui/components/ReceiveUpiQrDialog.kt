package com.myphone.dialer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.qr.QrCodeGenerator
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import com.myphone.dialer.system.runCatchingLogged

@Composable
fun ReceiveUpiQrDialog(
    personalUpiId: String,
    personalUpiName: String,
    onDismiss: () -> Unit,
    onConfigurePersonalUpi: ((upiId: String, name: String) -> Unit)? = null,
) {
    var editedUpiId by remember(personalUpiId) { mutableStateOf(personalUpiId) }
    var editedUpiName by remember(personalUpiName) { mutableStateOf(personalUpiName) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var editingProfile by remember(personalUpiId) { mutableStateOf(personalUpiId.isBlank()) }

    val activeUpiId = personalUpiId.trim()
    val activeUpiName = personalUpiName.trim()
    val receiveUri = remember(activeUpiId, activeUpiName, amount, note) {
        PaymentLaunchHelper.buildPersonalReceiveUpiUri(
            personalUpiId = activeUpiId,
            personalUpiName = activeUpiName,
            amount = amount,
            note = note,
        )
    }
    val qrMatrix = remember(receiveUri) {
        receiveUri?.toString()?.let { uriStr ->
            runCatchingLogged { QrCodeGenerator.encode(uriStr) }.getOrNull()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Receive via UPI QR") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("receive_upi_qr_dialog"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (editingProfile || activeUpiId.isEmpty()) {
                    OutlinedTextField(
                        value = editedUpiId,
                        onValueChange = { editedUpiId = it },
                        label = { Text("Your UPI ID (e.g. name@bank)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = editedUpiName,
                        onValueChange = { editedUpiName = it },
                        label = { Text("Payee display name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (onConfigurePersonalUpi != null) {
                        Button(
                            onClick = {
                                onConfigurePersonalUpi(editedUpiId.trim(), editedUpiName.trim())
                                if (editedUpiId.trim().contains('@')) {
                                    editingProfile = false
                                }
                            },
                            enabled = editedUpiId.trim().contains('@'),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Save Personal UPI")
                        }
                    }
                } else {
                    Text(
                        text = if (activeUpiName.isNotBlank()) "$activeUpiName ($activeUpiId)" else activeUpiId,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (onConfigurePersonalUpi != null) {
                        TextButton(onClick = { editingProfile = true }) {
                            Text("Edit UPI ID")
                        }
                    }
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it.filter { ch -> ch in '0'..'9' || ch == '.' } },
                        label = { Text("Amount (INR, optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("receive_upi_amount_input"),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(80) },
                        label = { Text("Note (optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("receive_upi_note_input"),
                    )
                    if (qrMatrix != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            modifier = Modifier.padding(4.dp),
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .size(210.dp)
                                    .padding(12.dp)
                                    .testTag("receive_upi_qr_canvas"),
                            ) {
                                drawRect(Color.White)
                                val modulePx = size.width / qrMatrix.size.toFloat()
                                for (y in 0 until qrMatrix.size) {
                                    for (x in 0 until qrMatrix.size) {
                                        if (qrMatrix.get(x, y)) {
                                            drawRect(
                                                color = Color.Black,
                                                topLeft = Offset(x * modulePx, y * modulePx),
                                                size = Size(modulePx + 0.5f, modulePx + 0.5f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = "Scan with any UPI app offline",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
