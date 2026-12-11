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
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.withTabularNumerals

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun VoiceMemosDialog(
    voiceNotes: List<VoiceCallNote>,
    contacts: List<PhoneContact>,
    playingVoiceNoteId: Long?,
    defaultCountryIso: String = "US",
    onDismiss: () -> Unit,
    onTogglePlayVoiceNote: (VoiceCallNote) -> Unit,
    onShareVoiceNote: (VoiceCallNote, String?) -> Unit,
    onCallNumber: (String) -> Unit,
    onDeleteVoiceNote: (VoiceCallNote) -> Unit,
    onSaveToDrive: ((VoiceCallNote, String?) -> Unit)? = null,
    onPinHubToHome: (() -> Unit)? = null,
    secureWindow: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = secureFlagPolicy(secureWindow)),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Voice memos")
                if (onPinHubToHome != null) {
                    IconButton(
                        onClick = onPinHubToHome,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("hub_pin_voice_memos_home"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.AddToHomeScreen,
                            contentDescription = "Pin Voice Memos to Home screen",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("voice_memos_hub_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Saved offline in private app storage (files/voice_notes/*.m4a). Tap Share on any memo to save a copy to Files, Google Drive, Keep, or WhatsApp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }

                if (voiceNotes.isEmpty()) {
                    EmptyStatePlaceholder(
                        icon = Icons.Rounded.Mic,
                        title = "No voice memos recorded yet",
                        subtitle = "Tap Voice Memo on a post-call card, expanded Recent call, or Contact sheet to record up to 60 seconds.",
                        modifier = Modifier.testTag("voice_memos_empty_state"),
                    )
                } else {
                    voiceNotes.forEach { note ->
                        val matchedContact = contacts.firstOrNull { contact ->
                            contact.phones.any { phone ->
                                PhoneNumberNormalizer.numbersMatch(
                                    phone.number,
                                    note.normalizedNumber,
                                    defaultCountryIso,
                                )
                            }
                        }
                        val who = matchedContact?.displayName?.takeIf { it.isNotBlank() }
                            ?: PhoneDisplayFormatter.formatNumberForDisplay(note.normalizedNumber)
                        val isPlaying = playingVoiceNoteId == note.id
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(16.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hub_voice_note_card_${note.id}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = { onTogglePlayVoiceNote(note) },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("hub_voice_note_play_${note.id}"),
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "Stop voice memo" else "Play voice memo",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 4.dp),
                                ) {
                                    Text(
                                        text = who,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${note.durationSeconds}s • ${PhoneDisplayFormatter.formatDateTime(note.createdAtMillis)}",
                                        style = TabularLabelStyle.withTabularNumerals(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (onSaveToDrive != null) {
                                    IconButton(
                                        onClick = { onSaveToDrive(note, matchedContact?.displayName) },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .testTag("hub_voice_note_drive_${note.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CloudUpload,
                                            contentDescription = "Save to Google Drive",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onShareVoiceNote(note, matchedContact?.displayName) },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("hub_voice_note_share_${note.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = "Share voice memo",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onDismiss()
                                        onCallNumber(note.normalizedNumber)
                                    },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("hub_voice_note_call_${note.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Call,
                                        contentDescription = "Call back",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteVoiceNote(note) },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("hub_voice_note_delete_${note.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete voice memo",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}
