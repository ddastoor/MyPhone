package com.myphone.dialer.ui.tabs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.myphone.dialer.data.VoicemailItem
import com.myphone.dialer.telecom.VoicemailAudioPlayer
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import kotlinx.coroutines.delay

@Composable
fun VoicemailScreen(
    voicemails: List<VoicemailItem>,
    voicemailNumber: String,
    onCallVoicemail: () -> Unit,
    onCallNumber: (String) -> Unit,
    onMarkRead: (VoicemailItem) -> Unit,
    onDeleteVoicemail: (VoicemailItem) -> Unit,
    modifier: Modifier = Modifier,
    audioPlayer: VoicemailAudioPlayer? = null,
) {
    val context = LocalContext.current
    val player = audioPlayer ?: remember(context) { VoicemailAudioPlayer(context) }

    var playingId by remember { mutableStateOf<Long?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var useSpeaker by remember { mutableStateOf(true) }
    var useSimulatedFallback by remember { mutableStateOf(false) }

    DisposableEffect(player) {
        onDispose {
            player.release()
        }
    }

    LaunchedEffect(playingId, useSimulatedFallback) {
        if (playingId != null && useSimulatedFallback) {
            progress = 0f
            while (progress < 1f && playingId != null && useSimulatedFallback) {
                delay(150L)
                progress = (progress + 0.05f).coerceAtMost(1f)
            }
            if (useSimulatedFallback) {
                playingId = null
                progress = 0f
                useSimulatedFallback = false
            }
        }
    }

    if (voicemails.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize().padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.Voicemail,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "No voicemails",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Visual voicemails and carrier voicemail access ($voicemailNumber) are available here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onCallVoicemail) {
                    Icon(Icons.Rounded.Call, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Call Voicemail")
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Voicemails",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                useSpeaker = !useSpeaker
                                player.setSpeakerEnabled(useSpeaker)
                            },
                            modifier = Modifier.testTag("voicemail_audio_route_toggle"),
                        ) {
                            Icon(
                                imageVector = if (useSpeaker) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.PhoneInTalk,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (useSpeaker) "Speaker" else "Earpiece")
                        }
                        Button(onClick = onCallVoicemail) {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Dial $voicemailNumber")
                        }
                    }
                }
            }

            items(voicemails, key = { it.id }) { vm ->
                val isPlaying = playingId == vm.id
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onMarkRead(vm) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ContactAvatar(displayName = vm.senderName, number = vm.number)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = vm.senderName ?: PhoneDisplayFormatter.formatNumberForDisplay(vm.number),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (!vm.isRead) FontWeight.Bold else FontWeight.Medium,
                                )
                                Text(
                                    text = "${PhoneDisplayFormatter.formatDateTime(vm.timestampMillis)} • ${
                                        PhoneDisplayFormatter.formatDuration(vm.durationSeconds)
                                    }",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (isPlaying) {
                                        player.stop()
                                        playingId = null
                                        useSimulatedFallback = false
                                        progress = 0f
                                    } else {
                                        onMarkRead(vm)
                                        playingId = vm.id
                                        progress = 0f
                                        useSimulatedFallback = false
                                        player.play(
                                            contentUriString = vm.contentUriString,
                                            useSpeaker = useSpeaker,
                                            onProgress = { p -> progress = p },
                                            onCompleted = {
                                                playingId = null
                                                progress = 0f
                                            },
                                            onFallbackToSimulated = {
                                                useSimulatedFallback = true
                                            },
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("voicemail_play_button_${vm.id}"),
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            IconButton(onClick = { onCallNumber(vm.number) }) {
                                Icon(Icons.Rounded.Call, contentDescription = "Call back")
                            }
                            IconButton(onClick = { onDeleteVoicemail(vm) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete voicemail")
                            }
                        }

                        if (isPlaying) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("voicemail_progress_${vm.id}"),
                            )
                        }

                        if (vm.transcription.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = vm.transcription,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
