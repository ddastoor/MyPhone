package com.myphone.dialer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.sim.SimCheck
import com.myphone.dialer.domain.sim.SimUssdCodes
import com.myphone.dialer.telecom.SimInfo
import com.myphone.dialer.ui.theme.withPhoneNumerals

/** The carrier's reply to a SIM check, or why it failed. */
data class SimCheckResult(val success: Boolean, val message: String)

/**
 * SIM toolbox: for each SIM, its number (when Android knows it) and one tap to ask the carrier for
 * balance & validity, data left or the SIM's own number. Codes can be edited per SIM.
 */
@Composable
fun SimToolboxDialog(
    sims: List<SimInfo>,
    hasPhoneStatePermission: Boolean,
    codeFor: (SimInfo, SimCheck) -> String,
    running: Set<Pair<Int, SimCheck>>,
    results: Map<Int, SimCheckResult>,
    onRun: (SimInfo, SimCheck) -> Unit,
    onSaveCodes: (SimInfo, Map<SimCheck, String>) -> Unit,
    onRequestPermission: () -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by remember { mutableStateOf<SimInfo?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("sim_toolbox_dialog"),
        icon = { Icon(Icons.Rounded.SimCard, contentDescription = null) },
        title = { Text("SIM toolbox") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    !hasPhoneStatePermission -> {
                        Text(
                            "MyPhone needs the Phone permission to see your SIMs.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = onRequestPermission,
                            modifier = Modifier.testTag("sim_toolbox_grant"),
                        ) { Text("Allow") }
                    }
                    sims.isEmpty() -> Text("No SIM card found.", style = MaterialTheme.typography.bodyMedium)
                    else -> sims.forEach { sim ->
                        SimCard(
                            sim = sim,
                            codeFor = codeFor,
                            running = running,
                            result = results[sim.subscriptionId],
                            onRun = onRun,
                            onEdit = { editing = sim },
                        )
                    }
                }
                Text(
                    "Codes go to your carrier over the mobile network (no internet). Carriers change them; tap Edit codes if one stops working.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("sim_toolbox_close")) { Text("Close") }
        },
    )
    editing?.let { sim ->
        SimCodesEditDialog(
            sim = sim,
            initial = SimCheck.entries.associateWith { codeFor(sim, it) },
            onSave = { codes ->
                onSaveCodes(sim, codes)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun SimCard(
    sim: SimInfo,
    codeFor: (SimInfo, SimCheck) -> String,
    running: Set<Pair<Int, SimCheck>>,
    result: SimCheckResult?,
    onRun: (SimInfo, SimCheck) -> Unit,
    onEdit: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sim_toolbox_sim_${sim.slotIndex}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "SIM ${sim.slotIndex + 1} · ${sim.carrierName.ifBlank { sim.label }}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (sim.phoneNumber.isNotBlank()) {
                Text(
                    text = PhoneDisplayFormatter.formatNumberForDisplay(sim.phoneNumber),
                    style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SimCheck.entries.forEach { check ->
                    val code = codeFor(sim, check)
                    val isRunning = (sim.subscriptionId to check) in running
                    FilledTonalButton(
                        onClick = { if (code.isNotBlank()) onRun(sim, check) else onEdit() },
                        enabled = !isRunning,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("sim_toolbox_${sim.slotIndex}_${check.name.lowercase()}"),
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text(if (code.isBlank()) "${check.label}: set code" else check.label)
                        }
                    }
                }
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("sim_toolbox_${sim.slotIndex}_edit"),
                ) { Text("Edit codes", maxLines = 1) }
            }
            if (result != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (result.success) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sim_toolbox_${sim.slotIndex}_result"),
                ) {
                    Text(
                        text = result.message,
                        style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SimCodesEditDialog(
    sim: SimInfo,
    initial: Map<SimCheck, String>,
    onSave: (Map<SimCheck, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var codes by remember(sim.subscriptionId) { mutableStateOf(initial) }
    val allValid = codes.values.all { it.isBlank() || SimUssdCodes.isValidCode(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("sim_toolbox_edit_dialog"),
        title = { Text("Codes for ${sim.carrierName.ifBlank { sim.label }}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SimCheck.entries.forEach { check ->
                    val value = codes[check].orEmpty()
                    OutlinedTextField(
                        value = value,
                        onValueChange = { new -> codes = codes + (check to new.filter { it.isDigit() || it == '*' || it == '#' }) },
                        label = { Text(check.label) },
                        placeholder = { Text("*123#") },
                        isError = value.isNotBlank() && !SimUssdCodes.isValidCode(value),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sim_toolbox_code_${check.name.lowercase()}"),
                    )
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = { onSave(codes) },
                    enabled = allValid,
                    modifier = Modifier.testTag("sim_toolbox_codes_save"),
                ) { Text("Save") }
            }
        },
    )
}
