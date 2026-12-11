package com.myphone.dialer.ui.components

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.telecom.BusinessCardOcrParser
import com.myphone.dialer.domain.telecom.ParsedBusinessCard
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import com.myphone.dialer.ui.theme.withTabularNumerals

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun GoogleLensScanDialog(
    detectedClipCard: ParsedBusinessCard?,
    forContactForm: Boolean = false,
    onDismiss: () -> Unit,
    onOpenLiveLens: () -> Unit,
    onPickImageForLens: () -> Unit,
    onTakePhotoForLens: () -> Unit,
    onImportParsedCard: (ParsedBusinessCard) -> Unit,
    onQuickDial: ((String) -> Unit)? = null,
    onQuickPayUpi: ((upiId: String, phone: String, name: String) -> Unit)? = null,
) {
    var rawInput by remember { mutableStateOf("") }
    var parseError by remember { mutableStateOf(false) }
    val lensContext = androidx.compose.ui.platform.LocalContext.current
    // Without Google Lens the image tiles hand the picture to the phone's own scanner app instead.
    val lensAvailable = remember {
        com.myphone.dialer.domain.telecom.GoogleLensHelper.isLensAvailable(lensContext)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Google Lens Scan & Import") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("google_lens_hub_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Send an image or launch Google Lens camera, then copy any number, business card, or UPI QR (or share to Phone) to auto-import when you return.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (detectedClipCard != null && detectedClipCard.hasUsefulData) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lens_hub_detected_clip_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Ready from clipboard",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            if (detectedClipCard.displayName.isNotBlank()) {
                                Text(
                                    text = detectedClipCard.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            if (detectedClipCard.primaryPhone.isNotBlank()) {
                                Text(
                                    text = detectedClipCard.primaryPhone,
                                    style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            if (detectedClipCard.upiId.isNotBlank()) {
                                Text(
                                    text = "UPI: ${detectedClipCard.upiId}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            if (detectedClipCard.email.isNotBlank()) {
                                Text(
                                    text = detectedClipCard.email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { onImportParsedCard(detectedClipCard) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("lens_hub_use_clip_button"),
                                ) {
                                    Text(if (forContactForm) "Fill Contact Fields" else "Review & Import")
                                }
                                if (!forContactForm && detectedClipCard.primaryPhone.isNotBlank() && onQuickDial != null) {
                                    OutlinedButton(
                                        onClick = { onQuickDial(detectedClipCard.primaryPhone) },
                                        modifier = Modifier.testTag("lens_hub_quick_dial_button"),
                                    ) {
                                        Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Dial")
                                    }
                                }
                                if (!forContactForm && detectedClipCard.upiId.isNotBlank() && onQuickPayUpi != null) {
                                    OutlinedButton(
                                        onClick = {
                                            onQuickPayUpi(
                                                detectedClipCard.upiId,
                                                detectedClipCard.primaryPhone,
                                                detectedClipCard.displayName,
                                            )
                                        },
                                        modifier = Modifier.testTag("lens_hub_quick_upi_button"),
                                    ) {
                                        Icon(Icons.Rounded.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Pay")
                                    }
                                }
                            }
                        }
                    }
                }

                LensHubActionTile(
                    icon = Icons.Rounded.Image,
                    title = if (lensAvailable) "Scan Screenshot or Photo in Lens" else "Scan Screenshot or Photo",
                    subtitle = if (lensAvailable) {
                        "Send a card, signboard, or QR image directly to Google Lens"
                    } else {
                        "Send a card or QR image to your phone's scanner app (Google Lens isn't installed)"
                    },
                    testTag = "lens_hub_pick_image_button",
                    onClick = onPickImageForLens,
                )
                LensHubActionTile(
                    icon = Icons.Rounded.CameraAlt,
                    title = if (lensAvailable) "Take Photo for Google Lens" else "Take Photo to Scan",
                    subtitle = if (lensAvailable) {
                        "Snap a photo with Camera and analyze it in Google Lens"
                    } else {
                        "Snap a photo, then pick your phone's scanner app"
                    },
                    testTag = "lens_hub_take_photo_button",
                    onClick = onTakePhotoForLens,
                )
                LensHubActionTile(
                    icon = Icons.Rounded.CenterFocusStrong,
                    title = if (lensAvailable) "Open Google Lens Camera" else "Open Camera to Scan",
                    subtitle = "Scan live and auto-import copied text when you return",
                    testTag = "lens_hub_open_live_button",
                    onClick = onOpenLiveLens,
                )

                HorizontalDivider()

                OutlinedTextField(
                    value = rawInput,
                    onValueChange = {
                        rawInput = it
                        if (parseError) parseError = false
                    },
                    label = { Text("Paste scanned text, card, or UPI QR") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lens_hub_paste_input"),
                )
                if (parseError) {
                    Text(
                        text = "No phone number, contact details, or UPI ID found",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("lens_hub_parse_error"),
                    )
                }
                Button(
                    onClick = {
                        val parsed = BusinessCardOcrParser.parseSharedPayload(rawInput)
                        if (parsed != null && parsed.hasUsefulData) {
                            onImportParsedCard(parsed)
                        } else {
                            parseError = true
                        }
                    },
                    enabled = rawInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lens_hub_parse_button"),
                ) {
                    Text(if (forContactForm) "Extract into Contact" else "Extract & Import")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@Composable
private fun LensHubActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 1.dp,
        border = myPhoneSubtleBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
