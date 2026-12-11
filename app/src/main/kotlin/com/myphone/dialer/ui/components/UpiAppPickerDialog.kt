package com.myphone.dialer.ui.components

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.AlertDialog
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import com.myphone.dialer.ui.theme.withPhoneNumerals
import com.myphone.dialer.system.runCatchingLogged

/**
 * In-app Material 3 UPI app selector shown after copying a full phone number
 * (with country code) or UPI ID to the clipboard. Always shown (even when only
 * one UPI app is installed) and launches the chosen app normally without
 * auto-paying.
 */
@Composable
fun UpiAppPickerDialog(
    request: PaymentLaunchHelper.UpiPickerRequest,
    onDismiss: () -> Unit,
    onSelectApp: (PaymentLaunchHelper.ResolvedPaymentTarget) -> Unit,
    onLogPayment: ((amount: String, note: String, appLabel: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    var logAmount by remember(request.copiedText) { mutableStateOf("") }
    var logNote by remember(request.copiedText) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = {
            Text(
                text = "Choose UPI app",
                modifier = Modifier.testTag("upi_app_picker_title"),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("upi_app_picker_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TonalSurfaceCard(
                    shape = RoundedCornerShape(14.dp),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {}
                        .testTag("upi_picker_copied_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Copied ${request.copiedText}",
                                style = MaterialTheme.typography.titleSmall.withPhoneNumerals(),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    if (!request.payeeName.isNullOrBlank()) {
                                        append(request.payeeName)
                                        append(" \u2022 ")
                                    }
                                    append("Paste in the UPI app after it opens")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (onLogPayment != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = logAmount,
                            onValueChange = { logAmount = it },
                            label = { Text("Log ₹ (opt.)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .width(116.dp)
                                .testTag("upi_picker_log_amount_input"),
                        )
                        OutlinedTextField(
                            value = logNote,
                            onValueChange = { logNote = it },
                            label = { Text("Note (opt.)") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("upi_picker_log_note_input"),
                        )
                    }
                }

                request.targets.forEach { target ->
                    val appInteraction = remember(target.packageName) { MutableInteractionSource() }
                    val appIconBitmap: ImageBitmap? = remember(target.packageName) {
                        loadAppIconBitmapSafe(context.packageManager, target.packageName)
                    }
                    val displayLabel = target.displayName.ifBlank { target.packageName }

                    TonalSurfaceCard(
                        shape = RoundedCornerShape(14.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .tactilePress(appInteraction, pressedScale = 0.98f)
                            .clip(RoundedCornerShape(14.dp))
                            .testTag("upi_picker_app_${target.packageName}")
                            .clickable(
                                interactionSource = appInteraction,
                                indication = LocalIndication.current,
                            ) {
                                if (onLogPayment != null && logAmount.isNotBlank()) {
                                    onLogPayment(logAmount, logNote, displayLabel)
                                }
                                onSelectApp(target)
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (appIconBitmap != null) {
                                Image(
                                    bitmap = appIconBitmap,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Payments,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayLabel,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Open app normally",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("upi_picker_cancel_button"),
            ) {
                Text("Cancel")
            }
        },
    )
}

private fun loadAppIconBitmapSafe(
    pm: android.content.pm.PackageManager,
    packageName: String,
): ImageBitmap? {
    return runCatchingLogged {
        val drawable: Drawable = pm.getApplicationIcon(packageName)
        val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(96) ?: return null
        val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(96) ?: return null
        drawable.toBitmap(width = width, height = height).asImageBitmap()
    }.getOrNull()
}
