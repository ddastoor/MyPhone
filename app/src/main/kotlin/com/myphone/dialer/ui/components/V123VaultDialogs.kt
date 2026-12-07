package com.myphone.dialer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.VaultCryptoCodec
import com.myphone.dialer.domain.export.VaultBackupNudgeStatus

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun VaultPassphraseExportDialog(
    title: String = "Encrypt MyPhone Vault",
    primaryButtonLabel: String = "Encrypt & Export (.myphone)",
    plainButtonLabel: String = "Export Unencrypted (.json)",
    onConfirmEncrypted: (passphrase: String) -> Unit,
    onConfirmUnencrypted: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }

    val validationError = when {
        passphrase.isEmpty() -> null
        passphrase.length < VaultCryptoCodec.MIN_PASSPHRASE_LENGTH ->
            "Passphrase must be at least ${VaultCryptoCodec.MIN_PASSPHRASE_LENGTH} characters"
        confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase ->
            "Passphrases do not match"
        else -> null
    }
    val canConfirm = passphrase.length >= VaultCryptoCodec.MIN_PASSPHRASE_LENGTH &&
        passphrase == confirmPassphrase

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
                Icon(
                    imageVector = Icons.Rounded.EnhancedEncryption,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(title)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("vault_passphrase_export_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Protects your rules, call notes, payment ledger, talking points, and snippets with AES-256-GCM encryption before saving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Passphrase (min ${VaultCryptoCodec.MIN_PASSPHRASE_LENGTH} chars)") },
                    singleLine = true,
                    visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(
                            onClick = { showPassphrase = !showPassphrase },
                            modifier = Modifier.testTag("vault_export_toggle_visibility"),
                        ) {
                            Icon(
                                imageVector = if (showPassphrase) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase",
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_export_passphrase_input"),
                )
                OutlinedTextField(
                    value = confirmPassphrase,
                    onValueChange = { confirmPassphrase = it },
                    label = { Text("Confirm passphrase") },
                    singleLine = true,
                    visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_export_confirm_input"),
                )
                if (validationError != null) {
                    Text(
                        text = validationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("vault_export_validation_error"),
                    )
                }
                if (onConfirmUnencrypted != null) {
                    OutlinedButton(
                        onClick = onConfirmUnencrypted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_export_plain_button"),
                    ) {
                        Text(plainButtonLabel)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmEncrypted(passphrase) },
                enabled = canConfirm,
                modifier = Modifier.testTag("vault_encrypt_confirm_button"),
            ) {
                Text(primaryButtonLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun VaultPassphraseUnlockDialog(
    errorMessage: String? = null,
    onUnlock: (passphrase: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }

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
                Icon(
                    imageVector = Icons.Rounded.LockOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Decrypt MyPhone Vault")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_passphrase_unlock_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "This Vault backup is encrypted with AES-256-GCM. Enter your passphrase to restore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Vault passphrase") },
                    singleLine = true,
                    visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassphrase = !showPassphrase }) {
                            Icon(
                                imageVector = if (showPassphrase) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase",
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_unlock_passphrase_input"),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("vault_unlock_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onUnlock(passphrase) },
                enabled = passphrase.isNotEmpty(),
                modifier = Modifier.testTag("vault_unlock_confirm_button"),
            ) {
                Text("Decrypt & Restore")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun VaultBackupNudgeCard(
    status: VaultBackupNudgeStatus,
    onBackUpNow: () -> Unit,
    onDismissNudge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("vault_backup_nudge_card"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Backup,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Backup reminder",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            Text(
                text = "${status.statusLabel}. Save an encrypted .myphone backup so your rules, notes, and ledger survive a phone upgrade.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onBackUpNow,
                    modifier = Modifier.testTag("vault_nudge_backup_now_button"),
                ) {
                    Text("Back up encrypted")
                }
                TextButton(
                    onClick = onDismissNudge,
                    modifier = Modifier.testTag("vault_nudge_dismiss_button"),
                ) {
                    Text("Dismiss 30d")
                }
            }
        }
    }
}
