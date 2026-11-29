package com.myphone.dialer.ui.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.ContactSortOrder
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.telecom.DefaultDialerHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    isDefaultDialer: Boolean,
    isCallScreeningHeld: Boolean,
    onRequestDefaultDialer: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onOpenBlockedNumbers: () -> Unit,
    onSetFilterSpam: (Boolean) -> Unit,
    onSetCallerIdSpam: (Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetSortOrder: (ContactSortOrder) -> Unit,
    onSetDialpadTones: (Boolean) -> Unit,
    onSetVibrateActions: (Boolean) -> Unit,
    onSetVoicemailNumber: (String) -> Unit,
    onSetQuickResponses: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var showThemeDialog by remember { mutableStateOf(false) }
    var showVoicemailDialog by remember { mutableStateOf(false) }
    var showQuickResponseDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SettingsGroupCard(title = "Call screening & blocking") {
                    SettingsNavRow(
                        title = "Blocked numbers & wildcard rules",
                        subtitle = "Manage exact numbers and * / ? patterns",
                        onClick = onOpenBlockedNumbers,
                    )
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "See caller and spam ID",
                        subtitle = "Display network verification & contact lookup info",
                        checked = settings.showCallerAndSpamId,
                        onCheckedChange = onSetCallerIdSpam,
                    )
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Filter suspected spam calls",
                        subtitle = "Auto-reject calls failing network STIR/SHAKEN verification",
                        checked = settings.filterSuspectedSpam,
                        onCheckedChange = onSetFilterSpam,
                    )
                    if (!isDefaultDialer) {
                        HorizontalDivider()
                        SettingsNavRow(
                            title = "Set as default phone app",
                            subtitle = "Required to manage calls and in-call UI",
                            onClick = onRequestDefaultDialer,
                        )
                    }
                    if (!isCallScreeningHeld) {
                        HorizontalDivider()
                        SettingsNavRow(
                            title = "Enable Call Screening service",
                            subtitle = "Grant Caller ID & Spam role for background blocking",
                            onClick = onRequestCallScreeningRole,
                        )
                    }
                }
            }

            item {
                SettingsGroupCard(title = "Display options") {
                    SettingsNavRow(
                        title = "Choose theme",
                        subtitle = when (settings.themeMode) {
                            ThemeMode.SYSTEM -> "System default"
                            ThemeMode.LIGHT -> "Light"
                            ThemeMode.DARK -> "Dark"
                        },
                        onClick = { showThemeDialog = true },
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        HorizontalDivider()
                        SettingsSwitchRow(
                            title = "Dynamic color (Material You)",
                            subtitle = "Match system wallpaper palette",
                            checked = settings.dynamicColorEnabled,
                            onCheckedChange = onSetDynamicColor,
                        )
                    }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Sort contacts by last name",
                        subtitle = if (settings.contactSortOrder == ContactSortOrder.LAST_NAME) {
                            "Currently sorted by last name"
                        } else {
                            "Currently sorted by first name"
                        },
                        checked = settings.contactSortOrder == ContactSortOrder.LAST_NAME,
                        onCheckedChange = { byLast ->
                            onSetSortOrder(
                                if (byLast) ContactSortOrder.LAST_NAME else ContactSortOrder.FIRST_NAME
                            )
                        },
                    )
                }
            }

            item {
                SettingsGroupCard(title = "Sounds & calling") {
                    SettingsSwitchRow(
                        title = "Dial pad tones",
                        subtitle = "Play DTMF tones while dialing",
                        checked = settings.dialpadTonesEnabled,
                        onCheckedChange = onSetDialpadTones,
                    )
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Haptic feedback",
                        subtitle = "Vibrate on keypad press and call actions",
                        checked = settings.vibrateOnCallActions,
                        onCheckedChange = onSetVibrateActions,
                    )
                    HorizontalDivider()
                    SettingsNavRow(
                        title = "Quick responses",
                        subtitle = "${settings.quickResponses.size} SMS templates for declining calls",
                        onClick = { showQuickResponseDialog = true },
                    )
                    HorizontalDivider()
                    SettingsNavRow(
                        title = "Voicemail number",
                        subtitle = settings.voicemailNumber,
                        onClick = { showVoicemailDialog = true },
                    )
                    HorizontalDivider()
                    SettingsNavRow(
                        title = "Calling accounts",
                        subtitle = "SIM cards, Wi-Fi calling, and call forwarding",
                        onClick = { DefaultDialerHelper.openCallingAccountsSettings(context) },
                    )
                    HorizontalDivider()
                    SettingsNavRow(
                        title = "System sound & vibration settings",
                        subtitle = "Ringtone and Do Not Disturb preferences",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                    )
                }
            }

            item {
                val batteryUnrestricted = DefaultDialerHelper.isIgnoringBatteryOptimizations(context)
                val fullScreenAllowed = DefaultDialerHelper.canUseFullScreenIntent(context)
                SettingsGroupCard(title = "Device & background reliability") {
                    SettingsNavRow(
                        title = "Background call screening",
                        subtitle = if (batteryUnrestricted) {
                            "Unrestricted — call screening stays active on all OEMs"
                        } else {
                            "Battery optimization active — tap to set Unrestricted (recommended on Samsung, Xiaomi, OnePlus, Vivo)"
                        },
                        onClick = { DefaultDialerHelper.openBatteryOptimizationSettings(context) },
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        HorizontalDivider()
                        SettingsNavRow(
                            title = "Full-screen incoming call alerts",
                            subtitle = if (fullScreenAllowed) {
                                "Allowed — lock-screen incoming calls show full screen"
                            } else {
                                "Restricted — tap to allow full-screen call notifications"
                            },
                            onClick = { DefaultDialerHelper.openFullScreenIntentSettings(context) },
                        )
                    }
                }
            }

            item {
                SettingsGroupCard(title = "About") {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Phone (Private Clone)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Version v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) • Compatible with all Android 10+ phones (Pixel, Samsung, OnePlus, Xiaomi, Oppo, Vivo, Motorola, Sony, Nothing, and future Android versions) • Includes * and ? wildcard call blocking.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Choose theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.themeMode == mode,
                                onClick = {
                                    onSetThemeMode(mode)
                                    showThemeDialog = false
                                },
                            )
                            Text(
                                when (mode) {
                                    ThemeMode.SYSTEM -> "System default"
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.DARK -> "Dark"
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("Close") }
            },
        )
    }

    if (showVoicemailDialog) {
        var vmNum by remember { mutableStateOf(settings.voicemailNumber) }
        AlertDialog(
            onDismissRequest = { showVoicemailDialog = false },
            title = { Text("Voicemail number") },
            text = {
                OutlinedTextField(
                    value = vmNum,
                    onValueChange = { vmNum = it },
                    label = { Text("Speed-dial voicemail number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSetVoicemailNumber(vmNum)
                    showVoicemailDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showVoicemailDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showQuickResponseDialog) {
        var editedText by remember { mutableStateOf(settings.quickResponses.joinToString("\n")) }
        AlertDialog(
            onDismissRequest = { showQuickResponseDialog = false },
            title = { Text("Quick responses (one per line)") },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    minLines = 4,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSetQuickResponses(editedText.lines())
                    showQuickResponseDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showQuickResponseDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(2.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
