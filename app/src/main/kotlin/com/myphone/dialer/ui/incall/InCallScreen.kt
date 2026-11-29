package com.myphone.dialer.ui.incall

import android.telecom.Call
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddIcCall
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwapCalls
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.theme.CallAnswerGreen
import com.myphone.dialer.ui.theme.CallEndRed

@Composable
fun InCallScreen(
    state: InCallUiState,
    quickResponses: List<String>,
    onAnswer: () -> Unit,
    onDecline: (String?) -> Unit,
    onHangUp: () -> Unit,
    onToggleMute: () -> Unit,
    onSelectAudioRoute: (AudioRouteOption) -> Unit,
    onToggleHold: () -> Unit,
    onSwapCalls: () -> Unit,
    onMergeCalls: () -> Unit,
    onAddCall: () -> Unit,
    onPlayDtmf: (Char) -> Unit,
    onSelectSimAccount: (index: Int, setDefault: Boolean) -> Unit = { _, _ -> },
    onCancelSimSelection: () -> Unit = {},
) {
    val primary = state.primaryCall
    var showKeypad by remember { mutableStateOf(false) }
    var dtmfSequence by remember { mutableStateOf("") }
    var showQuickReplies by remember { mutableStateOf(false) }
    var showAudioRoutes by remember { mutableStateOf(false) }

    val bgBrush = Brush.verticalGradient(
        listOf(
            Color(0xFF0E1A2B),
            Color(0xFF15253B),
            Color(0xFF0D141F),
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        if (primary == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Call ended", color = Color.White, style = MaterialTheme.typography.headlineMedium)
            }
            return@Box
        }

        val isIncoming = primary.state == Call.STATE_RINGING ||
            primary.state == Call.STATE_SIMULATED_RINGING

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Secondary held call pill if present
            state.secondaryCall?.let { sec ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onSwapCalls),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "On hold: ${sec.displayName ?: sec.number}",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Swap",
                            color = Color(0xFFA8C7FA),
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = when (primary.state) {
                    Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> "Incoming call"
                    Call.STATE_DIALING, Call.STATE_CONNECTING -> "Calling..."
                    Call.STATE_HOLDING -> "On hold"
                    Call.STATE_ACTIVE -> PhoneDisplayFormatter.formatDuration(state.elapsedSeconds)
                    else -> ""
                },
                color = Color(0xFFA8C7FA),
                style = MaterialTheme.typography.titleMedium,
            )

            Spacer(Modifier.height(16.dp))

            ContactAvatar(
                displayName = primary.displayName,
                number = primary.number,
                size = 88.dp,
            )

            Spacer(Modifier.height(18.dp))

            Text(
                text = primary.displayName ?: PhoneDisplayFormatter.formatNumberForDisplay(primary.number),
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )

            if (!primary.displayName.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = PhoneDisplayFormatter.formatNumberForDisplay(primary.number),
                    color = Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }

            Spacer(Modifier.weight(1f))

            if (isIncoming) {
                TextButton(onClick = { showQuickReplies = true }) {
                    Icon(Icons.Rounded.Message, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Message", color = Color.White)
                }

                Spacer(Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FloatingActionButton(
                            onClick = { onDecline(null) },
                            containerColor = CallEndRed,
                            contentColor = Color.White,
                            shape = CircleShape,
                            modifier = Modifier.size(68.dp),
                        ) {
                            Icon(Icons.Rounded.CallEnd, contentDescription = "Decline", modifier = Modifier.size(30.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Decline", color = Color.White.copy(alpha = 0.85f))
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FloatingActionButton(
                            onClick = onAnswer,
                            containerColor = CallAnswerGreen,
                            contentColor = Color.White,
                            shape = CircleShape,
                            modifier = Modifier.size(68.dp),
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = "Answer", modifier = Modifier.size(30.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Answer", color = Color.White.copy(alpha = 0.85f))
                    }
                }
            } else {
                if (showKeypad) {
                    if (dtmfSequence.isNotEmpty()) {
                        Text(
                            text = dtmfSequence,
                            color = Color.White,
                            fontSize = 24.sp,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    InCallDtmfPad(
                        onPress = { digit ->
                            dtmfSequence += digit
                            onPlayDtmf(digit)
                        },
                    )
                    Spacer(Modifier.height(16.dp))
                } else {
                    // Clean 2-row Google Phone active-call action grid
                    Column(
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            InCallActionButton(
                                icon = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                label = "Mute",
                                active = state.isMuted,
                                onClick = onToggleMute,
                            )
                            InCallActionButton(
                                icon = Icons.Rounded.Dialpad,
                                label = "Keypad",
                                active = showKeypad,
                                onClick = { showKeypad = !showKeypad },
                            )
                            val audioIcon = when (state.audioRoute) {
                                AudioRouteOption.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                                AudioRouteOption.WIRED_HEADSET -> Icons.Rounded.HeadsetMic
                                AudioRouteOption.SPEAKER -> Icons.Rounded.VolumeUp
                                AudioRouteOption.EARPIECE -> Icons.Rounded.PhoneInTalk
                            }
                            InCallActionButton(
                                icon = audioIcon,
                                label = state.audioRoute.label,
                                active = state.audioRoute == AudioRouteOption.SPEAKER,
                                onClick = {
                                    if (state.availableRoutes.size > 2) {
                                        showAudioRoutes = true
                                    } else {
                                        val next = if (state.audioRoute == AudioRouteOption.SPEAKER) {
                                            AudioRouteOption.EARPIECE
                                        } else {
                                            AudioRouteOption.SPEAKER
                                        }
                                        onSelectAudioRoute(next)
                                    }
                                },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            InCallActionButton(
                                icon = Icons.Rounded.AddIcCall,
                                label = "Add call",
                                active = false,
                                enabled = state.canAddCall,
                                onClick = onAddCall,
                            )
                            InCallActionButton(
                                icon = if (primary.state == Call.STATE_HOLDING) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                label = if (primary.state == Call.STATE_HOLDING) "Resume" else "Hold",
                                active = primary.state == Call.STATE_HOLDING,
                                enabled = primary.isHoldable,
                                onClick = onToggleHold,
                            )
                            if (state.canMergeConference) {
                                InCallActionButton(
                                    icon = Icons.Rounded.CallMerge,
                                    label = "Merge",
                                    active = false,
                                    onClick = onMergeCalls,
                                )
                            } else if (state.secondaryCall != null) {
                                InCallActionButton(
                                    icon = Icons.Rounded.SwapCalls,
                                    label = "Swap",
                                    active = false,
                                    onClick = onSwapCalls,
                                )
                            } else {
                                Spacer(Modifier.size(72.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showKeypad) {
                        TextButton(onClick = { showKeypad = false }) {
                            Text("Hide keypad", color = Color.White)
                        }
                        Spacer(Modifier.width(24.dp))
                    }
                    FloatingActionButton(
                        onClick = onHangUp,
                        containerColor = CallEndRed,
                        contentColor = Color.White,
                        shape = CircleShape,
                        modifier = Modifier.size(68.dp),
                    ) {
                        Icon(Icons.Rounded.CallEnd, contentDescription = "End call", modifier = Modifier.size(30.dp))
                    }
                }
            }
        }
    }

    if (showQuickReplies) {
        AlertDialog(
            onDismissRequest = { showQuickReplies = false },
            title = { Text("Decline with message") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quickResponses.forEach { reply ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showQuickReplies = false
                                    onDecline(reply)
                                },
                        ) {
                            Text(
                                text = reply,
                                modifier = Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQuickReplies = false }) { Text("Cancel") }
            },
        )
    }

    if (showAudioRoutes) {
        AlertDialog(
            onDismissRequest = { showAudioRoutes = false },
            title = { Text("Select audio output") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.availableRoutes.forEach { route ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (state.audioRoute == route) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectAudioRoute(route)
                                    showAudioRoutes = false
                                },
                        ) {
                            Text(
                                text = route.label,
                                modifier = Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAudioRoutes = false }) { Text("Close") }
            },
        )
    }

    if (state.pendingSimAccounts.isNotEmpty()) {
        var setAsDefault by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onCancelSimSelection,
            title = { Text("Choose SIM for this call") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.pendingSimAccounts.forEach { option ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSimAccount(option.index, setAsDefault) },
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                if (option.description.isNotBlank()) {
                                    Text(
                                        text = option.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { setAsDefault = !setAsDefault },
                    ) {
                        Checkbox(
                            checked = setAsDefault,
                            onCheckedChange = { setAsDefault = it },
                        )
                        Text(
                            text = "Set as default for calls",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onCancelSimSelection) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun InCallActionButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(80.dp),
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(
                    when {
                        !enabled -> Color.White.copy(alpha = 0.06f)
                        active -> Color.White
                        else -> Color.White.copy(alpha = 0.16f)
                    }
                )
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    !enabled -> Color.White.copy(alpha = 0.35f)
                    active -> Color(0xFF0E1A2B)
                    else -> Color.White
                },
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = if (enabled) Color.White.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.4f),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun InCallDtmfPad(onPress: (Char) -> Unit) {
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
        listOf('*', '0', '#'),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                row.forEach { digit ->
                    Box(
                        modifier = Modifier
                            .size(width = 84.dp, height = 52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(Color.White.copy(alpha = 0.15f))
                            .clickable { onPress(digit) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = digit.toString(),
                            color = Color.White,
                            fontSize = 22.sp,
                        )
                    }
                }
            }
        }
    }
}
