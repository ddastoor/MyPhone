package com.myphone.dialer.ui.blocking

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.blocking.PatternValidationResult
import com.myphone.dialer.domain.blocking.SmartBlockPresetGenerator
import com.myphone.dialer.domain.blocking.SmartPresetKind
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import com.myphone.dialer.ui.theme.withTabularNumerals

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartSeriesBlockerDialog(
    rawNumber: String,
    callLogs: List<CallLogEntry>,
    contacts: List<PhoneContact>,
    defaultCountryIso: String = "US",
    onDismiss: () -> Unit,
    onSaveRule: (pattern: String, label: String) -> AddRuleResult,
    onOpenFullRules: ((String) -> Unit)? = null,
    onSaveRuleWithExpiry: ((pattern: String, label: String, expiresAtMillis: Long?) -> AddRuleResult)? = null,
) {
    val presets = remember(rawNumber, defaultCountryIso) {
        SmartBlockPresetGenerator.generatePresets(rawNumber, defaultCountryIso)
    }
    var selectedKind by remember(presets) {
        mutableStateOf(presets.firstOrNull()?.kind)
    }
    var pattern by remember(rawNumber, presets) {
        mutableStateOf(presets.firstOrNull()?.pattern ?: rawNumber)
    }
    var label by remember(rawNumber, presets) {
        mutableStateOf(presets.firstOrNull()?.defaultLabel.orEmpty())
    }
    var selectedTtlHours by remember { mutableStateOf<Int?>(null) }
    var submitError by remember { mutableStateOf<String?>(null) }

    val impact = remember(pattern, callLogs, contacts, defaultCountryIso) {
        SmartBlockPresetGenerator.evaluateImpact(
            pattern = pattern,
            callLogs = callLogs,
            contacts = contacts,
            defaultCountryIso = defaultCountryIso,
        )
    }
    val validation = impact.validation

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Smart Series Blocker") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("smart_blocker_dialog")
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (presets.isNotEmpty()) {
                    Text(
                        text = "Choose a blocking scope",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        presets.forEach { preset ->
                            val tag = when (preset.kind) {
                                SmartPresetKind.EXACT -> "smart_blocker_preset_exact"
                                SmartPresetKind.LAST_4_WILDCARD -> "smart_blocker_preset_last_4_wildcard"
                                SmartPresetKind.SERIES_PREFIX -> "smart_blocker_preset_series_prefix"
                            }
                            FilterChip(
                                selected = selectedKind == preset.kind && pattern == preset.pattern,
                                onClick = {
                                    selectedKind = preset.kind
                                    pattern = preset.pattern
                                    if (label.isBlank() || presets.any { it.defaultLabel == label }) {
                                        label = preset.defaultLabel
                                    }
                                    submitError = null
                                },
                                label = { Text("${preset.title}: ${preset.pattern}") },
                                modifier = Modifier.testTag(tag),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = pattern,
                    onValueChange = {
                        pattern = it
                        selectedKind = null
                        submitError = null
                    },
                    label = { Text("Number or * / ? pattern") },
                    singleLine = true,
                    isError = submitError != null || validation is PatternValidationResult.Invalid,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_blocker_pattern_input"),
                )

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Rule label (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_blocker_label_input"),
                )

                Text(
                    text = "Duration",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        null to ("Permanent" to "smart_blocker_ttl_permanent"),
                        1 to ("1 hour" to "smart_blocker_ttl_1h"),
                        24 to ("24 hours" to "smart_blocker_ttl_24h"),
                        168 to ("7 days" to "smart_blocker_ttl_7d"),
                    ).forEach { (hours, meta) ->
                        FilterChip(
                            selected = selectedTtlHours == hours,
                            onClick = { selectedTtlHours = hours },
                            label = { Text(meta.first) },
                            modifier = Modifier.testTag(meta.second),
                        )
                    }
                }

                if (submitError != null) {
                    Text(
                        text = submitError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (validation is PatternValidationResult.Invalid) {
                    Text(
                        text = validation.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    TonalSurfaceCard(
                        shape = RoundedCornerShape(14.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = myPhoneSubtleBorder(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("smart_blocker_impact_preview"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Live impact preview",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Matches ${impact.matchingCallCount} recent call(s)",
                                style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                modifier = Modifier.testTag("smart_blocker_call_count"),
                            )
                            Text(
                                text = "Matches ${impact.matchingContactCount} saved contact(s)",
                                style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                modifier = Modifier.testTag("smart_blocker_contact_count"),
                            )
                            if (impact.matchingContactCount > 0) {
                                Spacer(Modifier.height(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.testTag("smart_blocker_contact_warning"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    val names = impact.matchingContactNames.joinToString(", ")
                                    Text(
                                        text = "Warning: matches saved contact(s)${if (names.isNotEmpty()) " ($names)" else ""}.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }

                if (onOpenFullRules != null) {
                    TextButton(
                        onClick = { onOpenFullRules(pattern) },
                        modifier = Modifier.testTag("smart_blocker_open_full_button"),
                    ) {
                        Text("Open full rule editor")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val expiresAt = selectedTtlHours?.let { hours ->
                        System.currentTimeMillis() + hours * 3_600_000L
                    }
                    val res = if (onSaveRuleWithExpiry != null) {
                        onSaveRuleWithExpiry(pattern, label, expiresAt)
                    } else {
                        onSaveRule(pattern, label)
                    }
                    when (res) {
                        is AddRuleResult.Success -> onDismiss()
                        is AddRuleResult.Duplicate ->
                            submitError = "Rule already exists (${res.existingRule.rawPattern})"
                        is AddRuleResult.ValidationError -> submitError = res.message
                    }
                },
                enabled = validation is PatternValidationResult.Valid,
                modifier = Modifier.testTag("smart_blocker_confirm_button"),
            ) {
                Text("Block")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("smart_blocker_cancel_button"),
            ) {
                Text("Cancel")
            }
        },
    )
}
