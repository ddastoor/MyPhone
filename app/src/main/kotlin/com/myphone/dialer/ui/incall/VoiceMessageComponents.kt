package com.myphone.dialer.ui.incall

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.telecom.VoiceMessageSender
import com.myphone.dialer.ui.theme.withTabularNumerals

internal fun formatVoiceSeconds(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** Recording a voice note after an unanswered call: timer, level meter, Stop. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun VoiceNoteRecordingDialog(
    calleeLabel: String,
    recordingSeconds: Int,
    maxRecordingSeconds: Int,
    level: Float,
    onStop: () -> Unit,
    onTypeInstead: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .semantics { testTagsAsResourceId = true }
            .testTag("unanswered_voice_recording_dialog"),
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(26.dp),
                )
            }
        },
        title = {
            Text(
                text = "Voice note for $calleeLabel",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "${formatVoiceSeconds(recordingSeconds)} / ${formatVoiceSeconds(maxRecordingSeconds)}",
                    style = MaterialTheme.typography.headlineMedium.withTabularNumerals(),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("unanswered_voice_timer"),
                )
                LinearProgressIndicator(
                    progress = { level.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTag("unanswered_voice_level"),
                    color = MaterialTheme.colorScheme.error,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Text(
                    text = "Speak now. Your exact recording is sent, with a short SMS so they know to look.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onStop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("unanswered_voice_stop"),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Stop", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onTypeInstead,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("unanswered_voice_type_instead"),
                ) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Type instead", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("unanswered_voice_cancel"),
            ) {
                Text("Cancel", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
    )
}

/** The recorded clip: play / pause, length, re-record and delete. */
@Composable
internal fun VoiceMessageClipRow(
    draft: VoiceMessageDraft,
    onTogglePlay: () -> Unit,
    onReRecord: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("unanswered_voice_clip"),
    ) {
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier.testTag("unanswered_voice_play"),
            ) {
                Icon(
                    imageVector = if (draft.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (draft.isPlaying) "Pause voice note" else "Play voice note",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = "Voice note · ${formatVoiceSeconds(draft.durationSeconds)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onReRecord,
                modifier = Modifier.testTag("unanswered_voice_rerecord"),
            ) {
                Text("Re-record", maxLines = 1)
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("unanswered_voice_delete"),
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete voice note")
            }
        }
    }
}

/** Where the voice clip goes: their WhatsApp chat, another app, or nowhere (kept in MyPhone). */
@Composable
internal fun VoiceMessageRoutePicker(
    durationSeconds: Int,
    selected: VoiceMessageSender.AudioRoute,
    whatsAppAvailable: Boolean,
    onSelect: (VoiceMessageSender.AudioRoute) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "Voice note (${formatVoiceSeconds(durationSeconds)})",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        RouteOption(
            icon = Icons.AutoMirrored.Rounded.Chat,
            iconTint = Color(0xFF1E8E3E),
            title = "WhatsApp",
            subtitle = if (whatsAppAvailable) {
                "Their chat opens with \"Voicemail for my call at …\", then the recording. You tap Send each time."
            } else {
                "WhatsApp isn't installed"
            },
            selected = selected == VoiceMessageSender.AudioRoute.WHATSAPP,
            enabled = whatsAppAvailable,
            onClick = { onSelect(VoiceMessageSender.AudioRoute.WHATSAPP) },
            tag = "unanswered_voice_route_whatsapp",
        )
        RouteOption(
            icon = Icons.Rounded.Share,
            iconTint = MaterialTheme.colorScheme.primary,
            title = "Another app",
            subtitle = "Telegram, Signal, Gmail and more, from the share sheet",
            selected = selected == VoiceMessageSender.AudioRoute.OTHER_APP,
            enabled = true,
            onClick = { onSelect(VoiceMessageSender.AudioRoute.OTHER_APP) },
            tag = "unanswered_voice_route_other",
        )
        RouteOption(
            icon = Icons.Rounded.Lock,
            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
            title = "Don't send the recording",
            subtitle = "Keep it in your voice memos",
            selected = selected == VoiceMessageSender.AudioRoute.NONE,
            enabled = true,
            onClick = { onSelect(VoiceMessageSender.AudioRoute.NONE) },
            tag = "unanswered_voice_route_none",
        )
    }
}

@Composable
private fun RouteOption(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) iconTint else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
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

/**
 * WhatsApp voicemail, step 2: after sending the "Voicemail for my call at …" text, attach the
 * recording so it lands right under it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun WhatsAppRecordingStepDialog(
    calleeLabel: String,
    voicemailLabel: String,
    onSendRecording: () -> Unit,
    onDone: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDone,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .semantics { testTagsAsResourceId = true }
            .testTag("unanswered_voice_whatsapp_step2"),
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E8E3E).copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Chat,
                    contentDescription = null,
                    tint = Color(0xFF1E8E3E),
                    modifier = Modifier.size(24.dp),
                )
            }
        },
        title = {
            Text(
                text = "Now send the recording",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "1. In WhatsApp, tap Send on \"$voicemailLabel\".",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "2. Then attach the recording, so $calleeLabel gets it right under that text. " +
                        "You can also tap the notification from WhatsApp.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onSendRecording,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("unanswered_voice_send_recording"),
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Attach recording in WhatsApp", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDone,
                modifier = Modifier.testTag("unanswered_voice_step2_done"),
            ) {
                Text("Done", maxLines = 1)
            }
        },
    )
}
