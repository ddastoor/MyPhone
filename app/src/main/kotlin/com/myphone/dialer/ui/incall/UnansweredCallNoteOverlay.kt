package com.myphone.dialer.ui.incall

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.domain.telecom.SmartSmsLengthAnalyzer
import com.myphone.dialer.domain.telecom.UnansweredCallNoteFormatter
import com.myphone.dialer.domain.telecom.UnansweredOutgoingNotePolicy
import com.myphone.dialer.domain.telecom.VoiceMessageSender
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.telecom.UnansweredOutgoingNotePrompt
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.VoiceDictationLanguageDialog
import kotlinx.coroutines.delay

enum class UnansweredNoteFlowPhase {
    PILL_COUNTDOWN,
    /** Recording a voice note inside MyPhone (no Google speech dialog). */
    RECORDING,
    DICTATING,
    EDIT_NOTE,
    CHOOSE_CHANNEL,
    /** WhatsApp voicemail, step 2: the text went first; now attach the recording under it. */
    WHATSAPP_RECORDING_STEP,
}

/** A recorded voice note waiting to be sent. */
data class VoiceMessageDraft(
    val durationSeconds: Int,
    val isPlaying: Boolean = false,
)

/**
 * Pure-white post-call overlay shown briefly (2 seconds) after an unanswered/rejected outgoing call,
 * displaying the "Send a note" pill and hosting the sequential Edit -> Choose Channel dialogs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnansweredCallNoteOverlay(
    prompt: UnansweredOutgoingNotePrompt,
    phase: UnansweredNoteFlowPhase,
    draftText: String,
    sendSms: Boolean,
    sendWhatsApp: Boolean,
    defaultCountryIso: String,
    onDraftTextChange: (String) -> Unit,
    onSendSmsChange: (Boolean) -> Unit,
    onSendWhatsAppChange: (Boolean) -> Unit,
    onTapSendNotePill: () -> Unit,
    onRedictate: () -> Unit,
    onProceedToChannels: () -> Unit,
    onBackToEdit: () -> Unit,
    onConfirmSend: () -> Unit,
    onCancelAll: () -> Unit,
    modifier: Modifier = Modifier,
    voiceDictationLanguageTag: String = AppSettings.DEFAULT_VOICE_DICTATION_LANGUAGE,
    onSelectVoiceDictationLanguage: ((String) -> Unit)? = null,
    /** The recorded voice note, if any: it is sent as an audio clip with the note. */
    voiceMessage: VoiceMessageDraft? = null,
    recordingSeconds: Int = 0,
    /** Microphone level while recording, 0 to 1. */
    recordingLevel: Float = 0f,
    maxRecordingSeconds: Int = 120,
    audioRoute: VoiceMessageSender.AudioRoute = VoiceMessageSender.AudioRoute.NONE,
    whatsAppAvailable: Boolean = true,
    onAudioRouteChange: (VoiceMessageSender.AudioRoute) -> Unit = {},
    onStopRecording: () -> Unit = {},
    onTypeInstead: () -> Unit = {},
    onTogglePlayVoiceMessage: () -> Unit = {},
    onReRecordVoiceMessage: () -> Unit = {},
    onDeleteVoiceMessage: () -> Unit = {},
    onSendRecordingInWhatsApp: () -> Unit = {},
    /** Closes the flow keeping the recording (in Voice Memos). */
    onFinishVoiceMessage: () -> Unit = onCancelAll,
) {
    var showLanguagePicker by remember { mutableStateOf(false) }
    val calleeLabel = remember(prompt.displayName, prompt.number) {
        prompt.displayName?.takeIf { it.isNotBlank() }
            ?: PhoneDisplayFormatter.formatNumberForDisplay(prompt.number)
    }
    val hasVoiceMessage = voiceMessage != null
    val notePrefix = remember(prompt.callStartedAtMillis, hasVoiceMessage) {
        if (hasVoiceMessage) {
            VoiceMessageSender.voicemailLabel(prompt.callStartedAtMillis)
        } else {
            UnansweredCallNoteFormatter.formatPrefix(prompt.callStartedAtMillis)
        }
    }
    // With a voice note the SMS starts "Voicemail for my call at <date time>" and says where it is.
    val fullOutgoingMessage = remember(draftText, prompt.callStartedAtMillis, hasVoiceMessage, audioRoute) {
        if (hasVoiceMessage) {
            VoiceMessageSender.smsText(draftText, audioRoute, prompt.callStartedAtMillis)
        } else {
            UnansweredCallNoteFormatter.formatOutgoingNote(
                noteBody = draftText,
                callStartedAtMillis = prompt.callStartedAtMillis,
            )
        }
    }
    val smsAnalysis = remember(fullOutgoingMessage, notePrefix) {
        SmartSmsLengthAnalyzer.analyze(
            if (fullOutgoingMessage.isNotEmpty()) fullOutgoingMessage else notePrefix,
        )
    }

    var startCountdownAnim by remember(prompt.sessionId) { mutableStateOf(false) }
    val countdownProgress by animateFloatAsState(
        targetValue = if (startCountdownAnim) 0f else 1f,
        animationSpec = tween(
            durationMillis = UnansweredOutgoingNotePolicy.PILL_TIMEOUT_MILLIS.toInt(),
            easing = LinearEasing,
        ),
        label = "sendNotePillCountdown",
    )

    val latestPhase by rememberUpdatedState(phase)
    val latestOnCancelAll by rememberUpdatedState(onCancelAll)
    LaunchedEffect(prompt.sessionId, phase) {
        if (phase == UnansweredNoteFlowPhase.PILL_COUNTDOWN) {
            startCountdownAnim = true
            delay(UnansweredOutgoingNotePolicy.PILL_TIMEOUT_MILLIS)
            // A tap landing in the same frame as the timeout wins over the auto-dismiss.
            if (latestPhase == UnansweredNoteFlowPhase.PILL_COUNTDOWN) {
                latestOnCancelAll()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("unanswered_note_overlay"),
    ) {
        // Clean "Call ended / No answer" header matching InCallScreen aesthetic
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 64.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ContactAvatar(
                displayName = prompt.displayName,
                number = prompt.number,
                size = 84.dp,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = calleeLabel,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color(0xFF1F1F1F),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = prompt.statusLabel,
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFF5F6368),
            )
        }

        if (phase == UnansweredNoteFlowPhase.PILL_COUNTDOWN) {
            // 2-second floating "Send a note" pill at the bottom
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = 40.dp)
                    .testTag("unanswered_send_note_pill"),
                shape = RoundedCornerShape(999.dp),
                color = Color(0xFF0B57D0),
                shadowElevation = 6.dp,
            ) {
                Column(
                    modifier = Modifier.clip(RoundedCornerShape(999.dp)),
                ) {
                    Row(
                        modifier = Modifier
                            .clickable(onClick = onTapSendNotePill)
                            .padding(start = 20.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Send a note",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                        )
                        Spacer(Modifier.width(10.dp))
                        IconButton(
                            onClick = onCancelAll,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f))
                                .testTag("unanswered_send_note_dismiss"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { countdownProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                        color = Color.White.copy(alpha = 0.90f),
                        trackColor = Color.White.copy(alpha = 0.22f),
                    )
                }
            }
        }
    }

    if (phase == UnansweredNoteFlowPhase.RECORDING) {
        VoiceNoteRecordingDialog(
            calleeLabel = calleeLabel,
            recordingSeconds = recordingSeconds,
            maxRecordingSeconds = maxRecordingSeconds,
            level = recordingLevel,
            onStop = onStopRecording,
            onTypeInstead = onTypeInstead,
            onCancel = onCancelAll,
        )
    }

    if (phase == UnansweredNoteFlowPhase.WHATSAPP_RECORDING_STEP) {
        WhatsAppRecordingStepDialog(
            calleeLabel = calleeLabel,
            voicemailLabel = VoiceMessageSender.voicemailLabel(prompt.callStartedAtMillis),
            onSendRecording = onSendRecordingInWhatsApp,
            onDone = onFinishVoiceMessage,
        )
    }

    if (phase == UnansweredNoteFlowPhase.EDIT_NOTE) {
        val languageShortCode = remember(voiceDictationLanguageTag) {
            WorkspaceActionsHelper.resolveVoiceDictationShortCode(voiceDictationLanguageTag)
        }
        AlertDialog(
            onDismissRequest = onCancelAll,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .semantics { testTagsAsResourceId = true },
            icon = {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
            },
            title = {
                Text(
                    text = if (voiceMessage != null) "Voice note for $calleeLabel" else "Note for $calleeLabel",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = notePrefix.trimEnd(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (voiceMessage != null) {
                        VoiceMessageClipRow(
                            draft = voiceMessage,
                            onTogglePlay = onTogglePlayVoiceMessage,
                            onReRecord = onReRecordVoiceMessage,
                            onDelete = onDeleteVoiceMessage,
                        )
                    }
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = onDraftTextChange,
                        label = { Text(if (voiceMessage != null) "Add a text (optional)" else "Your note") },
                        placeholder = {
                            Text(
                                if (voiceMessage != null) {
                                    "Goes by SMS with the voice note"
                                } else {
                                    "Dictate or type your message..."
                                },
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("unanswered_note_edit_input"),
                    )
                    // Dedicated metadata row: SMS length badge + compact language chip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (draftText.isBlank()) {
                                "Includes prefix (${smsAnalysis.codeUnitCount} chars)"
                            } else {
                                smsAnalysis.summaryBadge
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (smsAnalysis.isLongSms && draftText.isNotBlank()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("unanswered_note_sms_counter"),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .then(
                                    if (onSelectVoiceDictationLanguage != null) {
                                        Modifier.clickable { showLanguagePicker = true }
                                    } else {
                                        Modifier
                                    },
                                )
                                .testTag("unanswered_note_language_chip"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Translate,
                                    contentDescription = "Voice dictation language",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = languageShortCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                    if (smsAnalysis.normalizedPunctuationCount > 0 && draftText.isNotBlank()) {
                        Text(
                            text = "Smart punctuation auto-optimized for GSM-7 SMS length",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    // Dedicated full-width horizontal action row: Clear + prominent Re-dictate pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { onDraftTextChange("") },
                            enabled = draftText.isNotEmpty(),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("unanswered_note_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Clear",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false,
                            )
                        }
                        FilledTonalButton(
                            onClick = onRedictate,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("unanswered_note_redictate_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Re-dictate",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false,
                            )
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onCancelAll,
                    modifier = Modifier.testTag("unanswered_note_edit_cancel"),
                ) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(
                    onClick = onProceedToChannels,
                    enabled = draftText.trim().isNotEmpty() || voiceMessage != null,
                    modifier = Modifier.testTag("unanswered_note_edit_next"),
                ) {
                    Text("Next")
                }
            },
        )
    }

    if (showLanguagePicker && onSelectVoiceDictationLanguage != null) {
        VoiceDictationLanguageDialog(
            currentLanguageTag = voiceDictationLanguageTag,
            onSelectLanguageTag = onSelectVoiceDictationLanguage,
            onDismiss = { showLanguagePicker = false },
        )
    }

    if (phase == UnansweredNoteFlowPhase.CHOOSE_CHANNEL) {
        val simTag = prompt.simLabel?.takeIf { it.isNotBlank() }?.let { " via $it" }.orEmpty()
        AlertDialog(
            onDismissRequest = onCancelAll,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .semantics { testTagsAsResourceId = true },
            title = {
                Text(
                    text = "How should this be sent?",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Exact outgoing message preview (with timestamp prefix)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = fullOutgoingMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(12.dp)
                                .testTag("unanswered_note_preview_text"),
                        )
                    }

                    if (voiceMessage != null) {
                        VoiceMessageRoutePicker(
                            durationSeconds = voiceMessage.durationSeconds,
                            selected = audioRoute,
                            whatsAppAvailable = whatsAppAvailable,
                            onSelect = onAudioRouteChange,
                        )
                    }

                    // SMS option (checked by default)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (sendSms) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSendSmsChange(!sendSms) }
                            .testTag("unanswered_note_channel_sms"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = sendSms,
                                onCheckedChange = onSendSmsChange,
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Message,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "SMS",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Sends immediately$simTag · ${smsAnalysis.summaryBadge}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // WhatsApp text option (unchecked by default); with a voice note, WhatsApp is
                    // picked above as where the clip goes.
                    if (voiceMessage == null) Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (sendWhatsApp) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSendWhatsAppChange(!sendWhatsApp) }
                            .testTag("unanswered_note_channel_whatsapp"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = sendWhatsApp,
                                onCheckedChange = onSendWhatsAppChange,
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Chat,
                                contentDescription = null,
                                tint = Color(0xFF1E8E3E),
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "WhatsApp",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Opens chat pre-filled (tap Send manually)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Intelligent Long-SMS nudge (> 4 SMS parts)
                    if (sendSms && smsAnalysis.isLongSms && voiceMessage == null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("unanswered_note_long_sms_warning"),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Long SMS (${smsAnalysis.partsCount} parts · ${smsAnalysis.encoding.label})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Text(
                                    text = "OK will send all ${smsAnalysis.partsCount} multipart SMS segments, or you can switch to WhatsApp or trim to 1 SMS:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    AssistChip(
                                        onClick = {
                                            onSendSmsChange(false)
                                            onSendWhatsAppChange(true)
                                        },
                                        label = { Text("Switch to WhatsApp") },
                                        modifier = Modifier.testTag("unanswered_note_switch_whatsapp"),
                                    )
                                    AssistChip(
                                        onClick = {
                                            val trimmedFull = SmartSmsLengthAnalyzer.trimToSingleSms(fullOutgoingMessage)
                                            val bodyOnly = trimmedFull.removePrefix(notePrefix).trim()
                                            onDraftTextChange(bodyOnly)
                                        },
                                        label = { Text("Trim to 1 SMS") },
                                        modifier = Modifier.testTag("unanswered_note_trim_sms"),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onBackToEdit,
                        modifier = Modifier.testTag("unanswered_note_channel_back"),
                    ) {
                        Text("Back")
                    }
                    TextButton(
                        onClick = onCancelAll,
                        modifier = Modifier.testTag("unanswered_note_channel_cancel"),
                    ) {
                        Text("Cancel")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmSend,
                    enabled = if (voiceMessage != null) {
                        audioRoute != VoiceMessageSender.AudioRoute.NONE || (sendSms && fullOutgoingMessage.isNotBlank())
                    } else {
                        (sendSms || sendWhatsApp) && draftText.trim().isNotEmpty()
                    },
                    modifier = Modifier.testTag("unanswered_note_channel_ok"),
                ) {
                    Text(if (voiceMessage != null) "Send" else "OK")
                }
            },
        )
    }
}
