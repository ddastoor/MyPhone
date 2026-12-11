package com.myphone.dialer.ui.components

import android.net.Uri
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.VaultCryptoCodec
import com.myphone.dialer.system.AutoBackup
import com.myphone.dialer.system.runCatchingLogged
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date

/** One-line state for the Settings row. */
fun autoBackupSummary(context: android.content.Context, status: AutoBackup.Status = AutoBackup.status(context)): String = when {
    !status.enabled -> "Off • weekly encrypted backup to a folder you choose"
    status.lastError != null -> "Needs attention: ${status.lastError}"
    status.lastBackupAtMillis > 0L -> "On • last backup ${formatBackupTime(context, status.lastBackupAtMillis)}"
    else -> "On • first backup within a week"
}

private fun formatBackupTime(context: android.content.Context, millis: Long): String =
    DateFormat.getMediumDateFormat(context).format(Date(millis)) + ", " + DateFormat.getTimeFormat(context).format(Date(millis))

@Composable
fun AutoBackupDialog(onDismiss: () -> Unit, onChanged: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(AutoBackup.status(context)) }
    var pickedFolder by remember { mutableStateOf<Uri?>(null) }
    var passphrase by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    val folderLabel = remember(status.folderUri, pickedFolder) {
        AutoBackup.folderLabel(context, pickedFolder?.toString() ?: status.folderUri)
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) pickedFolder = uri
    }
    fun refresh() {
        status = AutoBackup.status(context)
        onChanged()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("auto_backup_dialog"),
        title = { Text("Automatic weekly backup") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Once a week, while the battery isn't low, MyPhone saves an encrypted backup (.myphone) in a folder " +
                        "you choose and keeps the newest ${AutoBackup.KEEP_COPIES}. Restore it with Google Drive Backup & " +
                        "Restore → Import, using the same passphrase.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (status.enabled) {
                    Text("Folder: ${folderLabel ?: "chosen folder"}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("auto_backup_folder"))
                    Text(
                        if (status.lastBackupAtMillis > 0L) {
                            "Last backup: ${formatBackupTime(context, status.lastBackupAtMillis)}"
                        } else {
                            "No backup yet"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("auto_backup_last"),
                    )
                    status.lastError?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("auto_backup_error"))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                working = true
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { AutoBackup.runNow(context) }
                                    working = false
                                    refresh()
                                    Toast.makeText(
                                        context,
                                        result.fold({ "Saved $it" }, { "Backup failed: ${it.message}" }),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                            enabled = !working,
                            modifier = Modifier.heightIn(min = 40.dp).testTag("auto_backup_now"),
                        ) { Text(if (working) "Backing up…" else "Back up now") }
                        OutlinedButton(
                            onClick = {
                                AutoBackup.turnOff(context)
                                refresh()
                            },
                            modifier = Modifier.heightIn(min = 40.dp).testTag("auto_backup_turn_off"),
                        ) { Text("Turn off") }
                    }
                } else {
                    OutlinedButton(
                        onClick = { runCatchingLogged { pickFolder.launch(null) } },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("auto_backup_pick_folder"),
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            if (pickedFolder == null) "Choose folder" else "Folder: ${folderLabel ?: "chosen"}",
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Backup passphrase") },
                        supportingText = { Text("At least ${VaultCryptoCodec.MIN_PASSPHRASE_LENGTH} characters. You'll need it to restore.") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().testTag("auto_backup_passphrase"),
                    )
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = { Text("Repeat passphrase") },
                        isError = confirm.isNotEmpty() && confirm != passphrase,
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().testTag("auto_backup_confirm"),
                    )
                    Text(
                        "If Google Drive isn't offered as a folder, pick one on the phone (for example Documents).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (!status.enabled) {
                val folder = pickedFolder
                Button(
                    onClick = {
                        if (folder == null) return@Button
                        working = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                AutoBackup.turnOn(context, folder, passphrase).mapCatching { AutoBackup.runNow(context).getOrThrow() }
                            }
                            working = false
                            passphrase = ""
                            confirm = ""
                            refresh()
                            Toast.makeText(
                                context,
                                result.fold({ "On. First backup saved: $it" }, { "Turned on, but the first backup failed: ${it.message}" }),
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    },
                    enabled = !working && folder != null && AutoBackup.isValidPassphrase(passphrase) && passphrase == confirm,
                    modifier = Modifier.testTag("auto_backup_turn_on"),
                ) { Text("Turn on") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("auto_backup_close")) { Text(if (status.enabled) "Done" else "Cancel") } },
    )
}
