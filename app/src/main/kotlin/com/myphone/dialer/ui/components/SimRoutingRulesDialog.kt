package com.myphone.dialer.ui.components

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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.telecom.SimRoutingRule
import com.myphone.dialer.telecom.SimAccountOption
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SimRoutingRulesDialog(
    rules: List<SimRoutingRule>,
    availableSims: List<SimAccountOption>,
    availableTags: List<String>,
    onDismiss: () -> Unit,
    onSaveRules: (List<SimRoutingRule>) -> Unit,
) {
    var workingRules by remember(rules) { mutableStateOf(rules) }
    var newLabel by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf<String?>(null) }
    var dialPrefix by remember { mutableStateOf("") }
    var workHoursOnly by remember { mutableStateOf(false) }
    var selectedSimSlot by remember { mutableIntStateOf(0) }

    val simSlots = remember(availableSims) {
        if (availableSims.isNotEmpty()) availableSims
        else listOf(
            SimAccountOption(index = 0, label = "SIM 1"),
            SimAccountOption(index = 1, label = "SIM 2"),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Smart dual-SIM routing") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("sim_routing_rules_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (workingRules.isEmpty()) {
                    Text(
                        text = "No routing rules yet. Add a rule below to auto-select SIM 1 or SIM 2 by tag, prefix, or work hours.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    workingRules.forEach { rule ->
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rule.label.ifBlank { "SIM ${rule.simSlotIndex + 1} rule" },
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    val summary = buildList {
                                        rule.contactTag?.takeIf { it.isNotBlank() }?.let { add("Tag: $it") }
                                        rule.dialPrefix?.takeIf { it.isNotBlank() }?.let { add("Prefix: $it") }
                                        if (rule.workHoursOnly) add("Work hours")
                                        add("SIM ${rule.simSlotIndex + 1}")
                                    }.joinToString(" • ")
                                    Text(
                                        text = summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = { checked ->
                                        workingRules = workingRules.map {
                                            if (it.id == rule.id) it.copy(enabled = checked) else it
                                        }
                                    },
                                )
                                IconButton(
                                    onClick = {
                                        workingRules = workingRules.filterNot { it.id == rule.id }
                                    },
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete rule",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text("Add routing rule", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(
                    value = newLabel,
                    onValueChange = { newLabel = it },
                    label = { Text("Rule label (e.g. Work SIM)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (availableTags.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        availableTags.forEach { tag ->
                            FilterChip(
                                selected = selectedTag == tag,
                                onClick = { selectedTag = if (selectedTag == tag) null else tag },
                                label = { Text(tag) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = dialPrefix,
                    onValueChange = { dialPrefix = it },
                    label = { Text("Dial prefix (optional, e.g. +91)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Checkbox(checked = workHoursOnly, onCheckedChange = { workHoursOnly = it })
                    Spacer(Modifier.width(4.dp))
                    Text("Work hours only (Mon-Fri 09:00-18:00)", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    simSlots.forEach { sim ->
                        FilterChip(
                            selected = selectedSimSlot == sim.index,
                            onClick = { selectedSimSlot = sim.index },
                            label = { Text(sim.label) },
                        )
                    }
                }
                Button(
                    onClick = {
                        val chosenSim = simSlots.firstOrNull { it.index == selectedSimSlot }
                        val rule = SimRoutingRule(
                            id = UUID.randomUUID().toString(),
                            label = newLabel.trim().ifEmpty {
                                listOfNotNull(selectedTag, dialPrefix.trim().takeIf { it.isNotEmpty() })
                                    .joinToString(" / ")
                                    .ifEmpty { "Work hours SIM ${selectedSimSlot + 1}" }
                            },
                            contactTag = selectedTag,
                            dialPrefix = dialPrefix.trim().takeIf { it.isNotEmpty() },
                            workHoursOnly = workHoursOnly,
                            simSlotIndex = selectedSimSlot,
                            accountId = chosenSim?.accountId.orEmpty(),
                            enabled = true,
                        )
                        workingRules = workingRules + rule
                        newLabel = ""
                        selectedTag = null
                        dialPrefix = ""
                        workHoursOnly = false
                    },
                    enabled = selectedTag != null || dialPrefix.isNotBlank() || workHoursOnly,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Add rule")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveRules(workingRules)
                    onDismiss()
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
