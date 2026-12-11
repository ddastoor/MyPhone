package com.myphone.dialer.ui.tabs

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myphone.dialer.data.VoicemailItem
import com.myphone.dialer.domain.telecom.GeminiPromptHelper
import com.myphone.dialer.telecom.VoicemailAudioPlayer
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.EmptyStatePlaceholder
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.components.tactilePress
import com.myphone.dialer.ui.theme.SectionOverlineStyle
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import com.myphone.dialer.ui.theme.withTabularNumerals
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
    onGeminiSummarizeVoicemail: ((VoicemailItem) -> Unit)? = null,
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

    LaunchedEffect(voicemails, playingId) {
        if (playingId != null && voicemails.none { it.id == playingId }) {
            player.stop()
            playingId = null
            progress = 0f
            useSimulatedFallback = false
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
        EmptyStatePlaceholder(
            icon = Icons.Rounded.Voicemail,
            title = "No voicemails",
            subtitle = if (voicemailNumber.isBlank()) {
                "Visual voicemails and carrier voicemail access are available here."
            } else {
                "Visual voicemails and carrier voicemail access ($voicemailNumber) are available here."
            },
            actionLabel = "Call Voicemail",
            actionIcon = Icons.Rounded.Call,
            onAction = onCallVoicemail,
            modifier = modifier,
        )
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
                        style = SectionOverlineStyle,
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
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("voicemail_audio_route_toggle"),
                        ) {
                            Icon(
                                imageVector = if (useSpeaker) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.PhoneInTalk,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (useSpeaker) "Speaker" else "Earpiece")
                        }
                        Button(
                            onClick = onCallVoicemail,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (voicemailNumber.isBlank()) "Dial voicemail" else "Dial $voicemailNumber",
                                style = MaterialTheme.typography.labelLarge.withTabularNumerals(),
                            )
                        }
                    }
                }
            }

            items(voicemails, key = { it.id }) { vm ->
                val isPlaying = playingId == vm.id
                val vmInteraction = remember { MutableInteractionSource() }
                TonalSurfaceCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePress(vmInteraction, pressedScale = 0.985f)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(
                            interactionSource = vmInteraction,
                            indication = LocalIndication.current,
                        ) { onMarkRead(vm) },
                    shape = RoundedCornerShape(20.dp),
                    border = if (!vm.isRead) {
                        myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), width = 1.dp)
                    } else {
                        null
                    },
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ContactAvatar(displayName = vm.senderName, number = vm.number)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!vm.isRead) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = vm.senderName ?: PhoneDisplayFormatter.formatNumberForDisplay(vm.number),
                                        style = MaterialTheme.typography.titleMedium.withTabularNumerals(),
                                        fontWeight = if (!vm.isRead) FontWeight.Bold else FontWeight.Medium,
                                    )
                                }
                                Text(
                                    text = "${PhoneDisplayFormatter.formatDateTime(vm.timestampMillis)} • ${
                                        PhoneDisplayFormatter.formatDuration(vm.durationSeconds)
                                    }",
                                    style = TabularLabelStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            FilledTonalIconButton(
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
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("voicemail_play_button_${vm.id}"),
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
                            IconButton(
                                onClick = {
                                    if (isPlaying) {
                                        player.stop()
                                        playingId = null
                                        progress = 0f
                                        useSimulatedFallback = false
                                    }
                                    onDeleteVoicemail(vm)
                                },
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete voicemail")
                            }
                        }

                        if (isPlaying) {
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                strokeCap = StrokeCap.Round,
                                drawStopIndicator = {},
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("voicemail_progress_${vm.id}"),
                            )
                        }

                        if (vm.transcription.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = vm.transcription,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (onGeminiSummarizeVoicemail != null) {
                                        onGeminiSummarizeVoicemail(vm)
                                    } else {
                                        val prompt = GeminiPromptHelper.buildFollowUpDraftPrompt(
                                            contactName = vm.senderName,
                                            phoneNumber = vm.number,
                                            voicemailTranscript = vm.transcription,
                                        )
                                        GeminiPromptHelper.launchGeminiPrompt(context, prompt)
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("voicemail_action_gemini_summary"),
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Draft with Gemini")
                            }
                        }
                    }
                }
            }
        }
    }
}
