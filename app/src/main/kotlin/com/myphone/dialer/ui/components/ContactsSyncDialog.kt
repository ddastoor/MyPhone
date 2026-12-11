package com.myphone.dialer.ui.components

import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.ContactsSyncStatus
import com.myphone.dialer.data.LocalContactsMigrationResult
import com.myphone.dialer.system.runCatchingLogged

/**
 * Dialog managing optional bidirectional sync between MyPhone's Contacts section and the phone's
 * native Contacts provider / Google Contacts (zero INTERNET permission — Android's system sync
 * adapter handles Google cloud sync when contacts are saved into a `com.google` RawContact account).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactsSyncDialog(
    syncStatus: ContactsSyncStatus,
    selectedAccountName: String,
    selectedAccountType: String,
    onToggleSync: (Boolean) -> Unit,
    onSelectAccount: (accountName: String, accountType: String) -> Unit,
    onSyncNow: () -> Unit,
    onMigrateLocalContacts: () -> LocalContactsMigrationResult,
    onDismiss: () -> Unit,
    onRequestContactsPermission: (() -> Unit)? = null,
) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        icon = {
            Icon(
                imageVector = if (syncStatus.enabled) Icons.Rounded.CloudSync else Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = if (syncStatus.enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        },
        title = { Text("Contacts sync") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleSync(!syncStatus.enabled) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Sync with Phone / Google Contacts",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (syncStatus.enabled) {
                                    "Live two-way sync via Android Contacts. Temporary (TTL) contacts always stay local."
                                } else {
                                    "Strict local isolation — Contacts, search & Caller ID only use MyPhone's local DB."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = syncStatus.enabled,
                            onCheckedChange = onToggleSync,
                            modifier = Modifier.testTag("contacts_sync_dialog_switch"),
                        )
                    }
                }

                if (syncStatus.enabled) {
                    if (!syncStatus.hasReadPermission || !syncStatus.hasWritePermission) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Contacts permission is needed to read and save contacts to Google Contacts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                if (onRequestContactsPermission != null) {
                                    OutlinedButton(onClick = onRequestContactsPermission) {
                                        Text("Grant Contacts permission")
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "Save new contacts to",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    val isAutoSelected = selectedAccountName.isBlank()
                    val isDeviceOnlySelected = selectedAccountName == ContactsRepository.DEVICE_ONLY_ACCOUNT_SENTINEL

                    AccountOptionRow(
                        label = if (syncStatus.availableAccounts.any { it.isGoogleAccount }) {
                            val primaryGoogle = syncStatus.availableAccounts.first { it.isGoogleAccount }
                            "Auto (Google · ${primaryGoogle.accountName})"
                        } else {
                            "Auto (prefer Google account when available)"
                        },
                        subtitle = "Automatically uses your primary Google Contacts account",
                        selected = isAutoSelected,
                        onClick = { onSelectAccount("", "") },
                        modifier = Modifier.testTag("contacts_sync_account_auto"),
                    )

                    syncStatus.availableAccounts.forEach { account ->
                        val isSelected = selectedAccountName == account.accountName &&
                            selectedAccountType == account.accountType
                        AccountOptionRow(
                            label = account.displayLabel,
                            subtitle = "${account.contactCount} synced contacts",
                            selected = isSelected,
                            onClick = { onSelectAccount(account.accountName, account.accountType) },
                            modifier = Modifier.testTag("contacts_sync_account_${account.accountName}"),
                        )
                    }

                    AccountOptionRow(
                        label = "Device only (no cloud sync)",
                        subtitle = "Saves to phone storage without syncing to Google cloud",
                        selected = isDeviceOnlySelected,
                        onClick = {
                            onSelectAccount(ContactsRepository.DEVICE_ONLY_ACCOUNT_SENTINEL, "")
                        },
                        modifier = Modifier.testTag("contacts_sync_account_device_only"),
                    )

                    if (syncStatus.permanentLocalCount > 0 && syncStatus.hasWritePermission) {
                        HorizontalDivider(thickness = 0.5.dp)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "${syncStatus.permanentLocalCount} local MyPhone contact(s) not yet synced",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Move permanent local contacts into ${syncStatus.activeAccountLabel}. Auto-expiring temporary contacts will stay local.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Button(
                                    onClick = {
                                        val res = onMigrateLocalContacts()
                                        val msg = when {
                                            res.migratedCount > 0 && res.skippedDuplicateCount > 0 ->
                                                "Synced ${res.migratedCount} contacts (${res.skippedDuplicateCount} already existed)"
                                            res.migratedCount > 0 ->
                                                "Synced ${res.migratedCount} local contact(s) to ${syncStatus.activeAccountLabel}"
                                            res.skippedDuplicateCount > 0 ->
                                                "All ${res.skippedDuplicateCount} contact(s) already exist in synced contacts"
                                            else ->
                                                "No local contacts could be moved right now"
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.testTag("contacts_sync_migrate_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudDone,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Move local contacts")
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AssistChip(
                            onClick = {
                                onSyncNow()
                                Toast.makeText(
                                    context,
                                    "Contacts refreshed (${syncStatus.systemContactsCount} synced)",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            label = { Text("Sync now") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("contacts_sync_now_button"),
                        )
                        AssistChip(
                            onClick = { openGoogleContactsApp(context) },
                            label = { Text("Open Google Contacts") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("contacts_sync_open_google_contacts"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("contacts_sync_dialog_done"),
            ) {
                Text("Done")
            }
        },
    )
}

@Composable
private fun AccountOptionRow(
    label: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
        )
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun openGoogleContactsApp(context: Context): Boolean {
    val googleContactsLaunch = context.packageManager
        .getLaunchIntentForPackage("com.google.android.contacts")
        ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    if (googleContactsLaunch != null && runCatchingLogged { context.startActivity(googleContactsLaunch); true }.getOrDefault(false)) {
        return true
    }
    val fallback = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatchingLogged {
        context.startActivity(fallback)
        true
    }.getOrElse {
        Toast.makeText(context, "No Contacts app found", Toast.LENGTH_SHORT).show()
        false
    }
}
