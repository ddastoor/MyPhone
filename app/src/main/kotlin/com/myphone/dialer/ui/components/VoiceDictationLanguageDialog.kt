package com.myphone.dialer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper

/**
 * Reusable picker for voice dictation input language (default: English (India) `en-IN`),
 * supporting curated presets, System default, and custom BCP-47 tags.
 */
@Composable
fun VoiceDictationLanguageDialog(
    currentLanguageTag: String,
    onSelectLanguageTag: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val cleanCurrent = currentLanguageTag.trim()
    val isPreset = remember(cleanCurrent) {
        WorkspaceActionsHelper.VOICE_DICTATION_LANGUAGE_PRESETS.any {
            it.tag.equals(cleanCurrent, ignoreCase = true)
        }
    }
    var customInput by remember(cleanCurrent) {
        mutableStateOf(if (isPreset) "" else cleanCurrent)
    }
    var customError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        icon = {
            Icon(
                imageVector = Icons.Rounded.Translate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text("Voice dictation language") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Used by Google Voice Typing across Send a Note, In-Call Scratchpad, and Call Notes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )

                WorkspaceActionsHelper.VOICE_DICTATION_LANGUAGE_PRESETS.forEach { preset ->
                    val selected = preset.tag.equals(cleanCurrent, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onSelectLanguageTag(preset.tag)
                                onDismiss()
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag(
                                "voice_lang_option_${preset.tag.ifEmpty { "system" }.lowercase()}",
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = {
                                onSelectLanguageTag(preset.tag)
                                onDismiss()
                            },
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            if (preset.tag.isNotEmpty()) {
                                Text(
                                    text = preset.tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    thickness = 0.5.dp,
                )

                Text(
                    text = "Custom BCP-47 language code",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                OutlinedTextField(
                    value = customInput,
                    onValueChange = {
                        customInput = it
                        customError = null
                    },
                    placeholder = { Text("e.g. pa-IN, ml-IN, fr-FR") },
                    singleLine = true,
                    isError = customError != null,
                    supportingText = customError?.let { err -> { Text(err) } },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voice_lang_custom_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            val trimmed = customInput.trim()
                            if (trimmed.isEmpty() || !WorkspaceActionsHelper.isValidBcp47Tag(trimmed)) {
                                customError = "Enter a valid code like en-IN, ml-IN, or fr-FR"
                            } else {
                                onSelectLanguageTag(trimmed)
                                onDismiss()
                            }
                        },
                        enabled = customInput.trim().isNotEmpty(),
                        modifier = Modifier.testTag("voice_lang_custom_apply"),
                    ) {
                        Text("Use custom code")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("voice_lang_dialog_close"),
            ) {
                Text("Close")
            }
        },
    )
}
