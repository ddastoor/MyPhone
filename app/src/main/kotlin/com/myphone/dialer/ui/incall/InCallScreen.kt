package com.myphone.dialer.ui.incall

import android.media.AudioManager
import android.media.ToneGenerator
import android.telecom.Call
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddIcCall
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwapCalls
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.theme.CallAnswerGreen
import com.myphone.dialer.ui.theme.CallEndRed

private data class IvrKey(
    val digit: Char,
    val letters: String,
)

private val IVR_ROWS = listOf(
    listOf(IvrKey('1', ""), IvrKey('2', "ABC"), IvrKey('3', "DEF")),
    listOf(IvrKey('4', "GHI"), IvrKey('5', "JKL"), IvrKey('6', "MNO")),
    listOf(IvrKey('7', "PQRS"), IvrKey('8', "TUV"), IvrKey('9', "WXYZ")),
    listOf(IvrKey('*', ""), IvrKey('0', "+"), IvrKey('#', "")),
)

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
    onSendDtmfSequence: (String) -> String = { "" },
    onContinuePostDial: (Boolean) -> Unit = {},
    onKeypadVisibilityChanged: (Boolean) -> Unit = {},
    onSelectSimAccount: (index: Int, setDefault: Boolean) -> Unit = { _, _ -> },
    onCancelSimSelection: () -> Unit = {},
) {
    val primary = state.primaryCall
    var showKeypad by remember { mutableStateOf(false) }
    var dtmfSequence by remember { mutableStateOf("") }
    var showQuickReplies by remember { mutableStateOf(false) }
    var showAudioRoutes by remember { mutableStateOf(false) }

    val view = LocalView.current
    val clipboard = LocalClipboardManager.current
    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 70) }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { toneGenerator?.release() }
        }
    }

    fun setKeypadVisible(visible: Boolean) {
        showKeypad = visible
        onKeypadVisibilityChanged(visible)
    }

    fun playLocalDtmfFeedback(ch: Char) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (toneGenerator != null) {
            val tone = when (ch) {
                '0' -> ToneGenerator.TONE_DTMF_0
                '1' -> ToneGenerator.TONE_DTMF_1
                '2' -> ToneGenerator.TONE_DTMF_2
                '3' -> ToneGenerator.TONE_DTMF_3
                '4' -> ToneGenerator.TONE_DTMF_4
                '5' -> ToneGenerator.TONE_DTMF_5
                '6' -> ToneGenerator.TONE_DTMF_6
                '7' -> ToneGenerator.TONE_DTMF_7
                '8' -> ToneGenerator.TONE_DTMF_8
                '9' -> ToneGenerator.TONE_DTMF_9
                '*' -> ToneGenerator.TONE_DTMF_S
                '#' -> ToneGenerator.TONE_DTMF_P
                else -> -1
            }
            if (tone >= 0) {
                runCatching { toneGenerator.startTone(tone, 110) }
            }
        }
    }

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

        val audioIcon = when (state.audioRoute) {
            AudioRouteOption.BLUETOOTH -> Icons.Rounded.BluetoothAudio
            AudioRouteOption.WIRED_HEADSET -> Icons.Rounded.HeadsetMic
            AudioRouteOption.SPEAKER -> Icons.AutoMirrored.Rounded.VolumeUp
            AudioRouteOption.EARPIECE -> Icons.Rounded.PhoneInTalk
        }

        fun cycleOrPickAudioRoute() {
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
        }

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
                Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(if (showKeypad) 6.dp else 20.dp))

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

            if (!showKeypad) {
                Spacer(Modifier.height(16.dp))
                ContactAvatar(
                    displayName = primary.displayName,
                    number = primary.number,
                    size = 88.dp,
                )
                Spacer(Modifier.height(18.dp))
            } else {
                Spacer(Modifier.height(6.dp))
            }

            Text(
                text = primary.displayName ?: PhoneDisplayFormatter.formatNumberForDisplay(primary.number),
                color = Color.White,
                style = if (showKeypad) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )

            if (!primary.displayName.isNullOrBlank() && !showKeypad) {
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
                    Icon(Icons.AutoMirrored.Rounded.Message, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Message", color = Color.White)
                }

                Spacer(Modifier.height(20.dp))

                IncomingCallSwipeBar(
                    onAnswer = onAnswer,
                    onDecline = { onDecline(null) },
                    modifier = Modifier.padding(bottom = 12.dp),
                )

                Text(
                    text = "Swipe right to answer • Swipe left to decline",
                    color = Color.White.copy(alpha = 0.68f),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            } else {
                if (showKeypad) {
                    // IVR entered digits + Paste & Send OTP / Account helper
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = dtmfSequence.ifEmpty { "IVR Keypad" },
                            color = if (dtmfSequence.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.55f),
                            fontSize = 22.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (dtmfSequence.isNotEmpty()) {
                            TextButton(onClick = { dtmfSequence = "" }) {
                                Text("Clear", color = Color(0xFFA8C7FA))
                            }
                        }
                        val clipText = clipboard.getText()?.text.orEmpty()
                        if (clipText.any { it in '0'..'9' }) {
                            TextButton(onClick = {
                                val sent = onSendDtmfSequence(clipText)
                                if (sent.isNotEmpty()) {
                                    dtmfSequence += sent
                                }
                            }) {
                                Icon(
                                    Icons.Rounded.ContentPaste,
                                    contentDescription = "Paste and send IVR digits",
                                    tint = Color(0xFFA8C7FA),
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Paste & send", color = Color(0xFFA8C7FA))
                            }
                        }
                    }

                    InCallDtmfPad(
                        onPress = { digit ->
                            dtmfSequence += digit
                            playLocalDtmfFeedback(digit)
                            onPlayDtmf(digit)
                        },
                    )
                    Spacer(Modifier.height(14.dp))

                    // Keep Mute, Speaker/Audio, and Hide keypad immediately accessible during IVR navigation
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InCallActionButton(
                            icon = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            label = "Mute",
                            active = state.isMuted,
                            onClick = onToggleMute,
                        )
                        FloatingActionButton(
                            onClick = onHangUp,
                            containerColor = CallEndRed,
                            contentColor = Color.White,
                            shape = CircleShape,
                            modifier = Modifier.size(64.dp),
                        ) {
                            Icon(Icons.Rounded.CallEnd, contentDescription = "End call", modifier = Modifier.size(28.dp))
                        }
                        InCallActionButton(
                            icon = audioIcon,
                            label = state.audioRoute.label,
                            active = state.audioRoute == AudioRouteOption.SPEAKER,
                            onClick = ::cycleOrPickAudioRoute,
                        )
                    }
                    TextButton(onClick = { setKeypadVisible(false) }) {
                        Text("Hide keypad", color = Color.White)
                    }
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
                                onClick = { setKeypadVisible(true) },
                            )
                            InCallActionButton(
                                icon = audioIcon,
                                label = state.audioRoute.label,
                                active = state.audioRoute == AudioRouteOption.SPEAKER,
                                onClick = ::cycleOrPickAudioRoute,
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
                                    icon = Icons.AutoMirrored.Rounded.CallMerge,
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

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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

    state.pendingPostDialWait?.let { remaining ->
        AlertDialog(
            onDismissRequest = { onContinuePostDial(false) },
            title = { Text("Send IVR tones?") },
            text = {
                Text("Send extension \"$remaining\" to the call now?")
            },
            confirmButton = {
                TextButton(onClick = { onContinuePostDial(true) }) { Text("Send") }
            },
            dismissButton = {
                TextButton(onClick = { onContinuePostDial(false) }) { Text("Skip") }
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
private fun IncomingCallSwipeBar(
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val puckSize = 64.dp
    val horizontalInset = 6.dp
    val puckSizePx = with(density) { puckSize.toPx() }
    val insetPx = with(density) { horizontalInset.toPx() }

    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    val maxTravelPx = ((trackWidthPx - puckSizePx - insetPx * 2f) / 2f).coerceAtLeast(1f)
    val thresholdPx = maxTravelPx * 0.75f

    var rawDragOffsetPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    val animatedOffsetPx by animateFloatAsState(
        targetValue = if (isDragging) rawDragOffsetPx else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "incoming_swipe_offset",
    )

    val fraction = (animatedOffsetPx / maxTravelPx).coerceIn(-1f, 1f)
    val trackColor = when {
        fraction > 0f -> lerp(Color.White.copy(alpha = 0.14f), CallAnswerGreen.copy(alpha = 0.55f), fraction)
        fraction < 0f -> lerp(Color.White.copy(alpha = 0.14f), CallEndRed.copy(alpha = 0.55f), -fraction)
        else -> Color.White.copy(alpha = 0.14f)
    }

    val puckContainerColor = when {
        fraction > 0.25f -> lerp(Color.White, CallAnswerGreen, ((fraction - 0.25f) / 0.75f).coerceIn(0f, 1f))
        fraction < -0.25f -> lerp(Color.White, CallEndRed, ((-fraction - 0.25f) / 0.75f).coerceIn(0f, 1f))
        else -> Color.White
    }

    val puckIconColor = when {
        abs(fraction) > 0.5f -> Color.White
        else -> Color(0xFF0E1A2B)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(76.dp)
            .testTag("incoming_call_swipe_bar")
            .clip(RoundedCornerShape(38.dp))
            .background(trackColor)
            .onSizeChanged { trackWidthPx = it.width.toFloat() }
            .pointerInput(maxTravelPx) {
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        rawDragOffsetPx = (rawDragOffsetPx + dragAmount).coerceIn(-maxTravelPx, maxTravelPx)
                    },
                    onDragEnd = {
                        val finalOffset = rawDragOffsetPx
                        isDragging = false
                        rawDragOffsetPx = 0f
                        when {
                            finalOffset >= thresholdPx -> {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                onAnswer()
                            }
                            finalOffset <= -thresholdPx -> {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                onDecline()
                            }
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        rawDragOffsetPx = 0f
                    },
                )
            }
            .padding(horizontal = horizontalInset),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.alpha((1f - fraction.coerceAtLeast(0f) * 1.4f).coerceIn(0.15f, 1f)),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CallEnd,
                    contentDescription = null,
                    tint = Color(0xFFFFB4AB),
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Decline",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.alpha((1f - (-fraction).coerceAtLeast(0f) * 1.4f).coerceIn(0.15f, 1f)),
            ) {
                Text(
                    text = "Answer",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Color(0xFFA8F5B5),
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Draggable center puck
        Box(
            modifier = Modifier
                .offset { IntOffset(animatedOffsetPx.roundToInt(), 0) }
                .size(puckSize)
                .clip(CircleShape)
                .background(puckContainerColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (fraction < -0.25f) Icons.Rounded.CallEnd else Icons.Rounded.Call,
                contentDescription = "Swipe right to answer or left to decline",
                tint = puckIconColor,
                modifier = Modifier.size(28.dp),
            )
        }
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
        modifier = Modifier
            .width(84.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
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
                ),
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        IVR_ROWS.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                row.forEach { key ->
                    Column(
                        modifier = Modifier
                            .size(width = 88.dp, height = 52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(Color.White.copy(alpha = 0.15f))
                            .clickable { onPress(key.digit) },
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = key.digit.toString(),
                            color = Color.White,
                            fontSize = 22.sp,
                        )
                        if (key.letters.isNotEmpty()) {
                            Text(
                                text = key.letters,
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 10.sp,
                                letterSpacing = 1.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
