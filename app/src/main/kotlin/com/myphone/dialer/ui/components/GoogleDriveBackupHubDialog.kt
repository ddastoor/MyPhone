package com.myphone.dialer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.VaultCryptoCodec
import com.myphone.dialer.domain.export.VaultBackupCategory
import com.myphone.dialer.domain.export.VaultBackupNudgeStatus
import com.myphone.dialer.domain.export.VaultBackupPreview
import com.myphone.dialer.domain.export.VaultInventorySnapshot
import com.myphone.dialer.ui.theme.NumberLabelStyle
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun GoogleDriveBackupHubDialog(
    inventory: VaultInventorySnapshot,
    backupStatus: VaultBackupNudgeStatus,
    onBackUpToGoogleDrive: (selectedCategories: Set<VaultBackupCategory>, passphrase: String?) -> Unit,
    onSaveViaSaf: (selectedCategories: Set<VaultBackupCategory>, passphrase: String?) -> Unit,
    onRestoreFromDriveOrFiles: () -> Unit,
    onDismiss: () -> Unit,
    secureWindow: Boolean = false,
) {

    var selectedCategories by remember {
        mutableStateOf(
            VaultBackupCategory.entries.filter { inventory.isAvailable(it) }.toSet(),
        )
    }
    var encryptEnabled by remember { mutableStateOf(true) }
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }

    val validationError = when {
        selectedCategories.isEmpty() -> "Select at least one category to back up"
        !encryptEnabled -> null
        passphrase.isEmpty() -> null
        passphrase.length < VaultCryptoCodec.MIN_PASSPHRASE_LENGTH ->
            "Passphrase must be at least ${VaultCryptoCodec.MIN_PASSPHRASE_LENGTH} characters"
        confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase ->
            "Passphrases do not match"
        else -> null
    }
    val canBackUp = selectedCategories.isNotEmpty() && (
        !encryptEnabled || (
            passphrase.length >= VaultCryptoCodec.MIN_PASSPHRASE_LENGTH &&
                passphrase == confirmPassphrase
            )
        )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = secureFlagPolicy(secureWindow)),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudUpload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Google Drive Backup & Restore",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${backupStatus.statusLabel} • ${inventory.totalDataItems} saved item(s)",
                        style = NumberLabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("google_drive_backup_hub_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Choose what you've built up over time to back up to Google Drive or save via Android's Drive/Files picker (100% offline, zero INTERNET permission).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = myPhoneSubtleBorder(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        VaultBackupCategory.entries.forEachIndexed { idx, category ->
                            val available = inventory.isAvailable(category)
                            val checked = available && category in selectedCategories
                            val count = inventory.countFor(category)
                            val countLabel = when {
                                !available -> "Unavailable"
                                category == VaultBackupCategory.APP_SETTINGS -> "Preferences"
                                else -> "$count item${if (count == 1) "" else "s"}"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = available) {
                                        selectedCategories = if (checked) {
                                            selectedCategories - category
                                        } else {
                                            selectedCategories + category
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    enabled = available,
                                    onCheckedChange = { isChecked ->
                                        selectedCategories = if (isChecked) {
                                            selectedCategories + category
                                        } else {
                                            selectedCategories - category
                                        }
                                    },
                                    modifier = Modifier.testTag("backup_category_checkbox_${category.name}"),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = category.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = category.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                StatusPillBadge(
                                    text = countLabel,
                                    containerColor = if (available) {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    contentColor = if (available) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            if (idx < VaultBackupCategory.entries.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = myPhoneSubtleBorder(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EnhancedEncryption,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Encrypt backup (.myphone)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = if (encryptEnabled) {
                                        "AES-256-GCM passphrase encryption before saving"
                                    } else {
                                        "Plain readable .json (unencrypted)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = encryptEnabled,
                                onCheckedChange = { encryptEnabled = it },
                                modifier = Modifier.testTag("drive_hub_encrypt_switch"),
                            )
                        }
                        if (encryptEnabled) {
                            // Read inside the dialog: the dialog has its own window and focus.
                            val focusManager = LocalFocusManager.current
                            OutlinedTextField(
                                value = passphrase,
                                onValueChange = { passphrase = it },
                                label = { Text("Passphrase (min ${VaultCryptoCodec.MIN_PASSPHRASE_LENGTH} chars)") },
                                singleLine = true,
                                visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(
                                        onClick = { showPassphrase = !showPassphrase },
                                        modifier = Modifier.testTag("drive_hub_toggle_visibility"),
                                    ) {
                                        Icon(
                                            imageVector = if (showPassphrase) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase",
                                        )
                                    }
                                },
                                // Next moves to "Confirm"; Done there closes the keyboard.
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("drive_hub_passphrase_input"),
                            )
                            OutlinedTextField(
                                value = confirmPassphrase,
                                onValueChange = { confirmPassphrase = it },
                                label = { Text("Confirm passphrase") },
                                singleLine = true,
                                visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("drive_hub_confirm_input"),
                            )
                        }
                        if (validationError != null) {
                            Text(
                                text = validationError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("drive_hub_validation_error"),
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        onBackUpToGoogleDrive(
                            selectedCategories,
                            if (encryptEnabled) passphrase else null,
                        )
                    },
                    enabled = canBackUp,
                    shape = CircleShape,
                    contentPadding = PaddingValues(vertical = 12.dp, horizontal = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("drive_hub_backup_to_drive_button"),
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (encryptEnabled) "Back up encrypted to Google Drive" else "Back up (.json) to Google Drive",
                    )
                }

                FilledTonalButton(
                    onClick = {
                        onSaveViaSaf(
                            selectedCategories,
                            if (encryptEnabled) passphrase else null,
                        )
                    },
                    enabled = canBackUp,
                    shape = CircleShape,
                    contentPadding = PaddingValues(vertical = 11.dp, horizontal = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("drive_hub_save_saf_button"),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save to Drive / Device folder (SAF)")
                }

                OutlinedButton(
                    onClick = onRestoreFromDriveOrFiles,
                    shape = CircleShape,
                    contentPadding = PaddingValues(vertical = 11.dp, horizontal = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("drive_hub_restore_button"),
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Restore from Google Drive / Files")
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(15.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Android OS Auto Backup is also configured for your Vault DB & settings. Voice Memo audio (.m4a) stays separate via Voice Memos Hub → Save to Drive so backups stay fast.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("drive_hub_close_button"),
            ) {
                Text("Close")
            }
        },
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun VaultRestorePreviewDialog(
    preview: VaultBackupPreview,
    onConfirmRestore: (selectedCategories: Set<VaultBackupCategory>, replaceExisting: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultSelection = remember(preview) {
        preview.availableCategories.filter { cat ->
            cat == VaultBackupCategory.APP_SETTINGS || (preview.countsByCategory[cat] ?: 0) > 0
        }.ifEmpty { preview.availableCategories }.toSet()
    }
    var selectedCategories by remember(preview) { mutableStateOf(defaultSelection) }
    var replaceExisting by remember { mutableStateOf(false) }

    val formattedDate = remember(preview.exportedAtMillis) {
        if (preview.exportedAtMillis > 0L) {
            SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()).format(Date(preview.exportedAtMillis))
        } else {
            "Unknown date"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Restore Preview",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "$formattedDate • ${if (preview.wasEncrypted) "Encrypted .myphone" else "Plain .json"}",
                        style = NumberLabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("vault_restore_preview_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Found ${preview.totalRecords} saved item(s). Choose which categories to restore and whether to merge or replace.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (preview.capabilityHints.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                        border = myPhoneSubtleBorder(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("restore_preview_capability_notes"),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Device compatibility notes",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            preview.capabilityHints.forEach { hint ->
                                Text(
                                    text = "• $hint",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = myPhoneSubtleBorder(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        VaultBackupCategory.entries.forEachIndexed { idx, category ->
                            val inBackup = category in preview.availableCategories
                            val count = preview.countsByCategory[category] ?: 0
                            val checked = inBackup && category in selectedCategories
                            val badgeText = when {
                                !inBackup -> "Not in file"
                                category == VaultBackupCategory.APP_SETTINGS -> "Included"
                                else -> "$count item${if (count == 1) "" else "s"}"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = inBackup) {
                                        selectedCategories = if (checked) {
                                            selectedCategories - category
                                        } else {
                                            selectedCategories + category
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    enabled = inBackup,
                                    onCheckedChange = { isChecked ->
                                        selectedCategories = if (isChecked) {
                                            selectedCategories + category
                                        } else {
                                            selectedCategories - category
                                        }
                                    },
                                    modifier = Modifier.testTag("restore_category_checkbox_${category.name}"),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = category.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = category.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                StatusPillBadge(
                                    text = badgeText,
                                    containerColor = if (inBackup) {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    contentColor = if (inBackup) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            if (idx < VaultBackupCategory.entries.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Conflict handling",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RefinedFilterChip(
                            selected = !replaceExisting,
                            onClick = { replaceExisting = false },
                            label = "Merge (Safe)",
                            modifier = Modifier.testTag("restore_mode_merge_chip"),
                        )
                        RefinedFilterChip(
                            selected = replaceExisting,
                            onClick = { replaceExisting = true },
                            label = "Replace selected",
                            modifier = Modifier.testTag("restore_mode_replace_chip"),
                        )
                    }
                    Text(
                        text = if (replaceExisting) {
                            "Clears only the checked categories on this phone before restoring from backup. Unchecked categories stay untouched."
                        } else {
                            "Keeps all existing local items and adds missing entries from the backup."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (replaceExisting) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmRestore(selectedCategories, replaceExisting) },
                enabled = selectedCategories.isNotEmpty(),
                shape = CircleShape,
                modifier = Modifier.testTag("restore_preview_confirm_button"),
            ) {
                Text("Restore selected")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
