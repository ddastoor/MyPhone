package com.myphone.dialer.ui.incall

import android.app.Activity
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.telecom.Call
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddIcCall
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapCalls
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.myphone.dialer.data.IvrShortcut
import com.myphone.dialer.data.QuickSnippet
import com.myphone.dialer.data.ReminderDestination
import com.myphone.dialer.data.TalkingPointItem
import com.myphone.dialer.domain.calendar.CalendarCallbackSuggestion
import com.myphone.dialer.domain.calllog.CallContextSummary
import com.myphone.dialer.domain.notes.SmartNoteActionExtractor
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.ClipboardOtpExtractor
import com.myphone.dialer.domain.telecom.DialpadNumberInspector
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.NumberRiskLevel
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.domain.telecom.VideoCallTarget
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.VideoCallChooserDialog
import com.myphone.dialer.ui.components.rememberVideoCallUiLauncher
import com.myphone.dialer.ui.components.tactilePress
import com.myphone.dialer.ui.theme.CallAnswerGreen
import com.myphone.dialer.ui.theme.CallEndRed
import com.myphone.dialer.ui.theme.DialKeySublabelStyle
import com.myphone.dialer.ui.theme.GoogleBlueOnPrimaryContainerLight
import com.myphone.dialer.ui.theme.GoogleBluePrimaryContainerLight
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerLowLight
import com.myphone.dialer.ui.theme.InCallBackgroundTop
import com.myphone.dialer.ui.theme.InCallBannerContainer
import com.myphone.dialer.ui.theme.InCallButtonActiveContainer
import com.myphone.dialer.ui.theme.InCallButtonActiveContent
import com.myphone.dialer.ui.theme.InCallButtonContainer
import com.myphone.dialer.ui.theme.InCallButtonDisabledContainer
import com.myphone.dialer.ui.theme.InCallButtonDisabledContent
import com.myphone.dialer.ui.theme.InCallKeypadKeyContainer
import com.myphone.dialer.ui.theme.InCallOnBackground
import com.myphone.dialer.ui.theme.InCallOnBackgroundSecondary
import com.myphone.dialer.ui.theme.InCallStatusAccent
import com.myphone.dialer.ui.theme.InCallSwipeAnswerTrackTint
import com.myphone.dialer.ui.theme.InCallSwipeDeclineTrackTint
import com.myphone.dialer.ui.theme.InCallSwipePuckContainer
import com.myphone.dialer.ui.theme.InCallSwipeTrackContainer
import com.myphone.dialer.ui.theme.NumberLabelStyle
import com.myphone.dialer.ui.theme.SpamHighContainer
import com.myphone.dialer.ui.theme.SpamHighOnContainer
import com.myphone.dialer.ui.theme.SpamWarningContainer
import com.myphone.dialer.ui.theme.SpamWarningOnContainer
import com.myphone.dialer.ui.theme.TabularDialKeyStyle
import com.myphone.dialer.ui.theme.myPhoneCardBorder
import com.myphone.dialer.ui.theme.withPhoneNumerals
import com.myphone.dialer.ui.theme.withTabularNumerals
import kotlin.math.abs
import kotlin.math.roundToInt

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

@OptIn(ExperimentalComposeUiApi::class)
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
    ivrShortcuts: List<IvrShortcut> = emptyList(),
    currentNote: String = "",
    onSaveNote: (String) -> Unit = {},
    callContext: CallContextSummary? = state.callContext,
    onEscalateToMeet: (() -> Unit)? = null,
    onStartTimer: ((Int) -> Unit)? = null,
    onNavigateToAddress: ((String) -> Unit)? = null,
    onDeclineViaWhatsApp: ((String) -> Unit)? = null,
    onDeclineAndRemind: ((delayMinutes: Int, message: String, viaWhatsApp: Boolean) -> Unit)? = null,
    onDeclineAndRemindAt: ((remindAtMillis: Long, message: String, viaWhatsApp: Boolean) -> Unit)? = null,
    onDeclineAndAddCalendar: ((delayMinutes: Int, message: String, viaWhatsApp: Boolean) -> Unit)? = null,
    onDeclineAndAddCalendarAt: ((remindAtMillis: Long, message: String, viaWhatsApp: Boolean) -> Unit)? = null,
    calendarCallbackSuggestions: List<CalendarCallbackSuggestion> = emptyList(),
    quickSnippets: List<QuickSnippet> = emptyList(),
    talkingPoints: List<TalkingPointItem> = emptyList(),
    onToggleTalkingPoint: ((id: Long, checked: Boolean) -> Unit)? = null,
    onAddTalkingPoint: ((text: String) -> Unit)? = null,
    onScheduleNoteReminder: ((remindAtMillis: Long, noteText: String) -> Unit)? = null,
    onAddNoteReminderToCalendar: ((remindAtMillis: Long, noteText: String) -> Unit)? = null,
    onLogNotePayment: ((amountText: String, currencySymbol: String, noteText: String) -> Unit)? = null,
    defaultReminderDestination: ReminderDestination = ReminderDestination.IN_APP,
    defaultCountryIso: String = "US",
    contactId: Long? = null,
    isDeliveryPassActive: Boolean = false,
    isVipCaller: Boolean = false,
    vibrateEnabled: Boolean = true,
    tonesEnabled: Boolean = true,
    isPrivateContextRedacted: Boolean = false,
    voiceDictationLanguageTag: String = com.myphone.dialer.data.AppSettings.DEFAULT_VOICE_DICTATION_LANGUAGE,
    /** When the "Hang up in…" timer ends the call; null when none is set. */
    scheduledHangUpAtMillis: Long? = null,
    onScheduleHangUp: ((minutes: Int) -> Unit)? = null,
    onCancelScheduledHangUp: () -> Unit = {},
    holdReminder: com.myphone.dialer.telecom.HoldReminder? = null,
    onDismissHoldReminder: () -> Unit = {},
    lowBatteryHelperEnabled: Boolean = false,
    onSendLowBatteryText: ((number: String, message: String) -> Unit)? = null,
    /** Tests only: a fixed battery reading instead of the phone's. */
    batteryStatusOverride: BatteryStatus? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val primary = state.primaryCall
    var showKeypad by remember(state.isInCallKeypadOpen) { mutableStateOf(state.isInCallKeypadOpen) }
    var dtmfSequence by remember(primary?.id) { mutableStateOf("") }
    var showQuickReplies by remember(primary?.id) { mutableStateOf(false) }
    var showAudioRoutes by remember { mutableStateOf(false) }
    var showNoteDialog by androidx.compose.runtime.saveable.rememberSaveable(primary?.id) { mutableStateOf(false) }
    var privacyDropActive by androidx.compose.runtime.saveable.rememberSaveable(primary?.id) { mutableStateOf(false) }
    var wasMutedBeforePrivacyDrop by androidx.compose.runtime.saveable.rememberSaveable(primary?.id) { mutableStateOf(false) }
    var privacyDropLeftSpeaker by remember(primary?.id, privacyDropActive) { mutableStateOf(false) }
    LaunchedEffect(state.audioRoute, privacyDropActive) {
        if (privacyDropActive) {
            if (state.audioRoute != AudioRouteOption.SPEAKER) {
                privacyDropLeftSpeaker = true
            } else if (privacyDropLeftSpeaker) {
                privacyDropActive = false
                wasMutedBeforePrivacyDrop = false
            }
        }
    }
    var showSnippetsDialog by remember { mutableStateOf(false) }
    var showAddTalkingPointDialog by remember { mutableStateOf(false) }
    var showTimerDialog by remember { mutableStateOf(false) }
    var showHangUpTimerDialog by remember { mutableStateOf(false) }
    var lowBatteryOfferDismissed by remember(primary?.id) { mutableStateOf(false) }
    val liveBatteryStatus = if (batteryStatusOverride == null && lowBatteryHelperEnabled) rememberBatteryStatus() else null
    val batteryStatus = batteryStatusOverride ?: liveBatteryStatus
    var dismissedOtpCode by remember { mutableStateOf<String?>(null) }
    var clipboardRefreshTick by remember { mutableIntStateOf(0) }
    var videoCallChooserTargets by remember { mutableStateOf<List<VideoCallTarget>?>(null) }
    val videoCallLauncher = rememberVideoCallUiLauncher()
    val isCompactHeight = LocalConfiguration.current.screenHeightDp < 680
    val isUltraCompactHeight = LocalConfiguration.current.screenHeightDp < 540

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                clipboardRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hostView = LocalView.current
    SideEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hostView.isForceDarkAllowed = false
        }
    }
    val clipboard = LocalClipboardManager.current
    val toneGenerator = remember {
        runCatchingLogged { ToneGenerator(AudioManager.STREAM_DTMF, 70) }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatchingLogged { toneGenerator?.release() }
        }
    }

    fun setKeypadVisible(visible: Boolean) {
        showKeypad = visible
        onKeypadVisibilityChanged(visible)
    }
    // Back closes the keypad instead of leaving the call screen with the keypad still marked open.
    BackHandler(enabled = showKeypad) { setKeypadVisible(false) }

    fun playLocalDtmfFeedback(ch: Char) {
        com.myphone.dialer.ui.components.DialpadHapticHelper.performKeyTap(
            context = context,
            view = hostView,
            enabled = vibrateEnabled,
        )
        if (tonesEnabled && toneGenerator != null) {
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
                runCatchingLogged { toneGenerator.startTone(tone, 110) }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true }
            .testTag("incall_screen_root")
            .background(InCallBackgroundTop)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(
                horizontal = 24.dp,
                vertical = if (isUltraCompactHeight) 8.dp else 20.dp,
            ),
    ) {
        CompositionLocalProvider(LocalContentColor provides InCallOnBackground) {
            if (primary == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("incall_ended_container"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Call ended",
                        color = InCallOnBackground,
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.testTag("incall_call_ended_text"),
                    )
                }
            } else {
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
                            state.availableRoutes.firstOrNull { it != AudioRouteOption.SPEAKER }
                                ?: AudioRouteOption.EARPIECE
                        } else {
                            AudioRouteOption.SPEAKER
                        }
                        onSelectAudioRoute(next)
                    }
                }

                val upperScrollState = rememberScrollState()
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Upper/middle content scrolls cleanly when Context Card + Talking Points + banners
                    // grow tall, while pinning the bottom call controls & Red Hang-Up button permanently.
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(upperScrollState)
                            .testTag("incall_scrollable_content"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                    // Second call pill. During call waiting the other call is still live (not on hold),
                    // so it is labelled by its real state and Swap is offered only for a held call.
                    state.secondaryCall?.let { sec ->
                        val secondaryHeld = sec.state == Call.STATE_HOLDING
                        val primaryRinging = primary.state == Call.STATE_RINGING ||
                            primary.state == Call.STATE_SIMULATED_RINGING
                        val canSwap = secondaryHeld && !primaryRinging
                        val secondaryLabel = when {
                            secondaryHeld -> "On hold"
                            sec.state == Call.STATE_ACTIVE -> "On call"
                            else -> "Connecting"
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = InCallBannerContainer,
                            border = myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.08f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("incall_held_banner")
                                .then(if (canSwap) Modifier.clickable(onClick = onSwapCalls) else Modifier),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "$secondaryLabel: ${sec.displayName ?: sec.number}",
                                    color = InCallOnBackground,
                                    style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                                )
                                if (canSwap) {
                                    Text(
                                        text = "Swap",
                                        color = InCallStatusAccent,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    Spacer(Modifier.height(if (showKeypad) 6.dp else if (isUltraCompactHeight) 2.dp else if (isCompactHeight) 8.dp else 20.dp))

                    if (primary.isSpam) {
                        val highRisk = primary.spamVerdict == SpamVerdict.HIGH_CONFIDENCE_SPAM ||
                            primary.spamVerdict == SpamVerdict.USER_REPORTED_SPAM
                        val bannerBg = if (highRisk) SpamHighContainer else SpamWarningContainer
                        val bannerFg = if (highRisk) SpamHighOnContainer else SpamWarningOnContainer
                        val title = when (primary.spamVerdict) {
                            SpamVerdict.USER_REPORTED_SPAM -> "Reported spam"
                            SpamVerdict.HIGH_CONFIDENCE_SPAM -> "High-risk spam"
                            else -> "Suspected spam"
                        }
                        val detail = primary.spamReason?.takeIf { it.isNotBlank() }
                            ?: primary.spamCategory.displayName
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = bannerBg,
                            border = myPhoneCardBorder(bannerFg.copy(alpha = 0.18f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .testTag("incall_spam_warning_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = "Spam warning",
                                    tint = bannerFg,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        color = bannerFg,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (detail.isNotBlank() && detail != "None") {
                                        Text(
                                            text = detail,
                                            color = bannerFg,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = when (primary.state) {
                                Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> "Incoming call"
                                Call.STATE_DIALING, Call.STATE_CONNECTING -> "Calling..."
                                Call.STATE_HOLDING -> "On hold"
                                Call.STATE_ACTIVE -> PhoneDisplayFormatter.formatDuration(state.elapsedSeconds)
                                else -> ""
                            },
                            color = InCallStatusAccent,
                            style = MaterialTheme.typography.titleMedium.withTabularNumerals(),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("incall_status_label"),
                        )
                        if (!primary.simLabel.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = InCallBannerContainer,
                                border = myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.10f)),
                                modifier = Modifier.testTag("incall_sim_badge"),
                            ) {
                                Text(
                                    text = primary.simLabel,
                                    color = InCallOnBackground,
                                    style = NumberLabelStyle,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        if (isVipCaller) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = GoogleBluePrimaryContainerLight,
                                border = myPhoneCardBorder(InCallStatusAccent.copy(alpha = 0.25f)),
                                modifier = Modifier.testTag("incall_vip_badge"),
                            ) {
                                Text(
                                    text = "VIP",
                                    color = GoogleBlueOnPrimaryContainerLight,
                                    style = NumberLabelStyle,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    state.nextMeetingWarning?.takeIf { it.isNotBlank() }?.let { meetingWarning ->
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFFFF3E0),
                            border = myPhoneCardBorder(Color(0xFFEF6C00).copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("incall_next_meeting_warning_pill"),
                        ) {
                            Text(
                                text = meetingWarning,
                                color = Color(0xFFE65100),
                                style = NumberLabelStyle,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (!state.autoMuteBannerText.isNullOrBlank() || !state.autoSpeakerBannerText.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            state.autoMuteBannerText?.takeIf { it.isNotBlank() }?.let { muteText ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = GoogleBluePrimaryContainerLight,
                                    border = myPhoneCardBorder(InCallStatusAccent.copy(alpha = 0.25f)),
                                    modifier = Modifier.testTag("incall_auto_mute_chip"),
                                ) {
                                    Text(
                                        text = muteText,
                                        color = GoogleBlueOnPrimaryContainerLight,
                                        style = NumberLabelStyle,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            state.autoSpeakerBannerText?.takeIf { it.isNotBlank() }?.let { speakerText ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = GoogleBluePrimaryContainerLight,
                                    border = myPhoneCardBorder(InCallStatusAccent.copy(alpha = 0.25f)),
                                    modifier = Modifier.testTag("incall_auto_speaker_chip"),
                                ) {
                                    Text(
                                        text = speakerText,
                                        color = GoogleBlueOnPrimaryContainerLight,
                                        style = NumberLabelStyle,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (scheduledHangUpAtMillis != null && !isIncoming) {
                        HangUpTimerBanner(
                            endAtMillis = scheduledHangUpAtMillis,
                            onCancel = onCancelScheduledHangUp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    holdReminder?.let { reminder ->
                        val heldCall = listOfNotNull(primary, state.secondaryCall).firstOrNull { it.id == reminder.callId }
                        if (heldCall != null && heldCall.state == Call.STATE_HOLDING) {
                            val who = heldCall.displayName?.takeIf { it.isNotBlank() }?.substringBefore(' ')
                                ?: PhoneDisplayFormatter.formatNumberForDisplay(heldCall.number)
                            val twoCalls = state.secondaryCall != null
                            HoldReminderBanner(
                                who = who,
                                heldSinceMillis = reminder.heldSinceMillis,
                                actionLabel = if (twoCalls) "Switch" else "Resume",
                                onAction = {
                                    onDismissHoldReminder()
                                    if (twoCalls) onSwapCalls() else onToggleHold()
                                },
                                onDismiss = onDismissHoldReminder,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                    val lowBattery = batteryStatus
                    if (lowBatteryHelperEnabled &&
                        onSendLowBatteryText != null &&
                        !lowBatteryOfferDismissed &&
                        primary.state == Call.STATE_ACTIVE &&
                        lowBattery != null &&
                        lowBattery.percent <= LOW_BATTERY_CALL_PERCENT &&
                        !lowBattery.isCharging &&
                        primary.number.isNotBlank() &&
                        primary.number != "Unknown"
                    ) {
                        val who = primary.displayName?.takeIf { it.isNotBlank() }
                            ?.substringBefore(' ')
                            ?: PhoneDisplayFormatter.formatNumberForDisplay(primary.number)
                        LowBatteryCallBanner(
                            who = who,
                            batteryPercent = lowBattery.percent,
                            onSendText = {
                                lowBatteryOfferDismissed = true
                                onSendLowBatteryText(primary.number, LOW_BATTERY_TEXT_MESSAGE)
                            },
                            onDismiss = { lowBatteryOfferDismissed = true },
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    if (isIncoming && isDeliveryPassActive && !primary.isSpam) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = InCallBannerContainer,
                            border = myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.08f)),
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .testTag("incall_delivery_pass_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalShipping,
                                    contentDescription = null,
                                    tint = InCallStatusAccent,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Allowed by Delivery / Ride Pass",
                                    color = InCallOnBackground,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }

                    if (!showKeypad) {
                        Spacer(Modifier.height(if (isUltraCompactHeight) 2.dp else if (isCompactHeight) 6.dp else 14.dp))
                        ContactAvatar(
                            displayName = primary.displayName,
                            number = primary.number,
                            size = if (isUltraCompactHeight) 40.dp else if (isCompactHeight) 64.dp else 84.dp,
                            showHaloRing = true,
                            modifier = Modifier.testTag("incall_contact_avatar"),
                        )
                        Spacer(Modifier.height(if (isUltraCompactHeight) 2.dp else if (isCompactHeight) 8.dp else 16.dp))
                    } else {
                        Spacer(Modifier.height(6.dp))
                    }

                    Text(
                        text = primary.displayName ?: PhoneDisplayFormatter.formatNumberForDisplay(primary.number),
                        color = InCallOnBackground,
                        style = if (showKeypad) {
                            MaterialTheme.typography.titleLarge.withPhoneNumerals()
                        } else {
                            MaterialTheme.typography.headlineMedium.withPhoneNumerals()
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("incall_caller_title"),
                    )

                    if (!primary.displayName.isNullOrBlank() && !showKeypad) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = PhoneDisplayFormatter.formatNumberForDisplay(primary.number),
                            color = InCallOnBackgroundSecondary,
                            style = MaterialTheme.typography.bodyLarge.withPhoneNumerals(),
                            modifier = Modifier.testTag("incall_caller_subtitle"),
                        )
                    } else if (primary.displayName.isNullOrBlank() && !showKeypad) {
                        val regionInspection = remember(primary.number, defaultCountryIso) {
                            DialpadNumberInspector.inspect(primary.number, defaultCountryIso)
                        }
                        if (regionInspection != null) {
                            Spacer(Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (regionInspection.riskLevel == NumberRiskLevel.HIGH_RISK_PREMIUM) {
                                    Color(0xFFFDECEA)
                                } else {
                                    InCallBannerContainer
                                },
                                border = myPhoneCardBorder(
                                    if (regionInspection.riskLevel == NumberRiskLevel.HIGH_RISK_PREMIUM) {
                                        CallEndRed.copy(alpha = 0.35f)
                                    } else {
                                        InCallOnBackground.copy(alpha = 0.08f)
                                    },
                                ),
                                modifier = Modifier.testTag("incall_region_badge"),
                            ) {
                                Text(
                                    text = regionInspection.summaryText(),
                                    color = if (regionInspection.riskLevel == NumberRiskLevel.HIGH_RISK_PREMIUM) {
                                        CallEndRed
                                    } else {
                                        InCallOnBackgroundSecondary
                                    },
                                    style = NumberLabelStyle,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    if (!showKeypad) {
                        Spacer(Modifier.height(if (isUltraCompactHeight) 2.dp else if (isCompactHeight) 6.dp else 10.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!isIncoming && (state.audioRoute == AudioRouteOption.SPEAKER || privacyDropActive)) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (privacyDropActive) InCallButtonActiveContainer else Color(0xFFFCE8E6),
                                    border = if (privacyDropActive) null else myPhoneCardBorder(Color(0xFFC5221F).copy(alpha = 0.22f)),
                                    modifier = Modifier
                                        .heightIn(min = 34.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            if (!privacyDropActive) {
                                                wasMutedBeforePrivacyDrop = state.isMuted
                                                if (!state.isMuted) onToggleMute()
                                                val targetNonSpeaker = state.availableRoutes.firstOrNull {
                                                    it != AudioRouteOption.SPEAKER
                                                } ?: AudioRouteOption.EARPIECE
                                                onSelectAudioRoute(targetNonSpeaker)
                                                privacyDropActive = true
                                            } else {
                                                if (state.isMuted && !wasMutedBeforePrivacyDrop) onToggleMute()
                                                onSelectAudioRoute(AudioRouteOption.SPEAKER)
                                                privacyDropActive = false
                                                wasMutedBeforePrivacyDrop = false
                                            }
                                        }
                                        .testTag("incall_privacy_drop_button"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = if (privacyDropActive) {
                                                Icons.AutoMirrored.Rounded.VolumeUp
                                            } else {
                                                Icons.Rounded.MicOff
                                            },
                                            contentDescription = if (privacyDropActive) "Restore speaker" else "Privacy drop: mute and switch to earpiece",
                                            tint = if (privacyDropActive) InCallButtonActiveContent else Color(0xFFC5221F),
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = if (privacyDropActive) "Restore Speaker" else "Privacy",
                                            color = if (privacyDropActive) InCallButtonActiveContent else Color(0xFFC5221F),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                            if (!isPrivateContextRedacted) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (currentNote.isNotBlank()) InCallButtonActiveContainer else InCallButtonContainer,
                                border = if (currentNote.isNotBlank()) null else myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.08f)),
                                modifier = Modifier
                                    .heightIn(min = 34.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { showNoteDialog = true }
                                    .testTag("incall_action_note"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Call note",
                                        tint = if (currentNote.isNotBlank()) InCallButtonActiveContent else InCallOnBackground,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (currentNote.isNotBlank()) "Note saved" else "Note",
                                        color = if (currentNote.isNotBlank()) InCallButtonActiveContent else InCallOnBackground,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                            }
                            if (quickSnippets.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = InCallButtonContainer,
                                    border = myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.08f)),
                                    modifier = Modifier
                                        .heightIn(min = 34.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { showSnippetsDialog = true }
                                        .testTag("incall_action_snippets"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Badge,
                                            contentDescription = "Quick reference snippets",
                                            tint = InCallOnBackground,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Snippets",
                                            color = InCallOnBackground,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                            if (!isIncoming) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = InCallButtonContainer,
                                    border = myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.08f)),
                                    modifier = Modifier
                                        .heightIn(min = 34.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            if (onEscalateToMeet != null) {
                                                onEscalateToMeet()
                                            } else if (primary.number.isNotBlank()) {
                                                videoCallLauncher.launchOrChoose(
                                                    rawNumber = primary.number,
                                                    contactId = contactId,
                                                    defaultCountryIso = defaultCountryIso,
                                                    contactName = primary.displayName,
                                                    onChooseTargets = { targets ->
                                                        videoCallChooserTargets = targets
                                                    },
                                                )
                                            }
                                        }
                                        .testTag("incall_action_meet_video"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Videocam,
                                            contentDescription = "Meet / Video",
                                            tint = InCallOnBackground,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Meet",
                                            color = InCallOnBackground,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = InCallButtonContainer,
                                    border = myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.08f)),
                                    modifier = Modifier
                                        .heightIn(min = 34.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { showTimerDialog = true }
                                        .testTag("incall_action_set_timer"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Timer,
                                            contentDescription = "Set timer",
                                            tint = InCallOnBackground,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Timer",
                                            color = InCallOnBackground,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                                if (onScheduleHangUp != null && primary.state == Call.STATE_ACTIVE) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (scheduledHangUpAtMillis != null) GoogleBluePrimaryContainerLight else InCallButtonContainer,
                                        border = myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.08f)),
                                        modifier = Modifier
                                            .heightIn(min = 34.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { showHangUpTimerDialog = true }
                                            .testTag("incall_action_hangup_timer"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CallEnd,
                                                contentDescription = null,
                                                tint = InCallOnBackground,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = "Hang up in…",
                                                color = InCallOnBackground,
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (callContext != null && callContext.hasContent && !showKeypad) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = InCallBannerContainer,
                            border = myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.08f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (isCompactHeight) 6.dp else 10.dp)
                                .testTag("incall_context_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(
                                    horizontal = 14.dp,
                                    vertical = if (isCompactHeight) 8.dp else 10.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 3.dp else 4.dp),
                            ) {
                                if (!callContext.calendarContext.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.testTag("incall_calendar_context_chip"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Event,
                                            contentDescription = null,
                                            tint = InCallStatusAccent,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = callContext.calendarContext,
                                            color = InCallStatusAccent,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (!callContext.occasionLabel.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.testTag("incall_occasion_badge"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            tint = InCallStatusAccent,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = callContext.occasionLabel,
                                            color = InCallStatusAccent,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (!callContext.contactAddress.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                val addr = callContext.contactAddress
                                                if (onNavigateToAddress != null) {
                                                    onNavigateToAddress(addr)
                                                } else {
                                                    WorkspaceActionsHelper.launchMapsNavigation(context, addr)
                                                }
                                            }
                                            .testTag("incall_address_navigate_chip"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.LocationOn,
                                            contentDescription = "Navigate to address",
                                            tint = InCallOnBackground,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = callContext.contactAddress,
                                            color = InCallOnBackground,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (!callContext.latestNoteText.isNullOrBlank()) {
                                    Text(
                                        text = "Note: ${callContext.latestNoteText}",
                                        color = InCallOnBackground,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("incall_context_note"),
                                    )
                                }
                                val historyLine = buildString {
                                    if (!callContext.lastCallSummary.isNullOrBlank()) {
                                        append(callContext.lastCallSummary)
                                    }
                                    if (callContext.missedTodayCount > 0) {
                                        if (isNotEmpty()) append(" • ")
                                        append("${callContext.missedTodayCount} missed today")
                                    }
                                }
                                if (historyLine.isNotEmpty()) {
                                    Text(
                                        text = historyLine,
                                        color = InCallOnBackgroundSecondary,
                                        style = NumberLabelStyle,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("incall_context_last_call"),
                                    )
                                }
                            }
                        }
                    }

                    if (!showKeypad && talkingPoints.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = GoogleSurfaceContainerLowLight,
                            border = myPhoneCardBorder(InCallStatusAccent.copy(alpha = 0.22f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("incall_talking_points_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.Checklist,
                                            contentDescription = null,
                                            tint = InCallStatusAccent,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Talking points (${talkingPoints.count { it.checked }}/${talkingPoints.size})",
                                            color = InCallOnBackground,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    if (onAddTalkingPoint != null) {
                                        TextButton(
                                            onClick = { showAddTalkingPointDialog = true },
                                            contentPadding = PaddingValues(horizontal = 8.dp),
                                            modifier = Modifier.testTag("incall_talking_point_add_trigger"),
                                        ) {
                                            Text(
                                                text = "+ Add",
                                                color = InCallStatusAccent,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }
                                talkingPoints.forEach { point ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onToggleTalkingPoint?.invoke(point.id, !point.checked)
                                            }
                                            .testTag("incall_talking_point_${point.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = point.checked,
                                            onCheckedChange = { checked ->
                                                onToggleTalkingPoint?.invoke(point.id, checked)
                                            },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = InCallStatusAccent,
                                                checkmarkColor = Color.White,
                                                uncheckedColor = InCallOnBackgroundSecondary,
                                            ),
                                            modifier = Modifier.size(28.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = point.text,
                                            color = if (point.checked) InCallOnBackgroundSecondary else InCallOnBackground,
                                            style = MaterialTheme.typography.bodySmall,
                                            textDecoration = if (point.checked) TextDecoration.LineThrough else null,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!isIncoming && ivrShortcuts.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .testTag("incall_ivr_shortcuts_row"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        ) {
                            ivrShortcuts.forEach { shortcut ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = GoogleSurfaceContainerLowLight,
                                    border = myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.10f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            val sent = onSendDtmfSequence(shortcut.dtmfSequence)
                                            if (sent.isNotEmpty()) {
                                                dtmfSequence += sent
                                            }
                                        }
                                        .testTag("incall_ivr_pill_${shortcut.id}"),
                                ) {
                                    Text(
                                        text = shortcut.label,
                                        color = InCallOnBackground,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (!isIncoming && !showKeypad) {
                        clipboardRefreshTick
                        val clipRaw = clipboard.getText()?.text.orEmpty()
                        val extractedOtp = ClipboardOtpExtractor.extractOtp(clipRaw)
                        if (extractedOtp != null && extractedOtp != dismissedOtpCode) {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = InCallBannerContainer,
                                border = myPhoneCardBorder(InCallStatusAccent.copy(alpha = 0.20f), width = 0.75.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("incall_clipboard_otp_pill"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(InCallStatusAccent.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentPaste,
                                            contentDescription = null,
                                            tint = InCallStatusAccent,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            val sent = onSendDtmfSequence(extractedOtp)
                                            if (sent.isNotEmpty()) dtmfSequence += sent
                                            dismissedOtpCode = extractedOtp
                                        },
                                        modifier = Modifier.testTag("incall_otp_send_digits"),
                                    ) {
                                        Text(
                                            text = "Send $extractedOtp",
                                            color = InCallStatusAccent,
                                            style = MaterialTheme.typography.labelLarge.withPhoneNumerals(),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Surface(
                                        shape = CircleShape,
                                        color = InCallStatusAccent.copy(alpha = 0.10f),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                val seq = "$extractedOtp#"
                                                val sent = onSendDtmfSequence(seq)
                                                if (sent.isNotEmpty()) dtmfSequence += sent
                                                dismissedOtpCode = extractedOtp
                                            }
                                            .testTag("incall_otp_send_with_hash"),
                                    ) {
                                        Text(
                                            text = "+ #",
                                            color = InCallStatusAccent,
                                            style = MaterialTheme.typography.labelLarge.withPhoneNumerals(),
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { dismissedOtpCode = extractedOtp },
                                        modifier = Modifier
                                            .size(30.dp)
                                            .testTag("incall_otp_dismiss"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Dismiss copied code",
                                            tint = InCallOnBackgroundSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    }
                    // More below: fade the bottom edge instead of cutting cards off flat.
                    if (upperScrollState.canScrollForward) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(28.dp)
                                .background(
                                    Brush.verticalGradient(listOf(Color.Transparent, InCallBackgroundTop)),
                                ),
                        )
                    }
                    }

                    if (upperScrollState.canScrollForward || upperScrollState.canScrollBackward) {
                        HorizontalDivider(
                            thickness = 0.75.dp,
                            color = InCallOnBackground.copy(alpha = 0.14f),
                        )
                    }

                    Spacer(Modifier.height(if (isUltraCompactHeight) 2.dp else if (isCompactHeight) 6.dp else 10.dp))

                    if (isIncoming) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TextButton(
                                onClick = { showQuickReplies = true },
                                modifier = Modifier.testTag("incall_quick_reply_button"),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Message,
                                    contentDescription = null,
                                    tint = InCallOnBackgroundSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Message", color = InCallOnBackground)
                            }
                            // One tap: decline, text "I'll call you back in 30 mins" and set the reminder.
                            if (onDeclineAndRemind != null) {
                                TextButton(
                                    onClick = {
                                        onDeclineAndRemind(
                                            ONE_TAP_CALLBACK_MINUTES,
                                            "Can't talk right now, I'll call you back in 30 mins.",
                                            false,
                                        )
                                    },
                                    modifier = Modifier.testTag("incall_one_tap_callback_button"),
                                ) {
                                    Icon(
                                        Icons.Rounded.Alarm,
                                        contentDescription = null,
                                        tint = InCallOnBackgroundSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Call back in 30m", color = InCallOnBackground)
                                }
                            }
                        }

                        Spacer(Modifier.height(20.dp))

                        IncomingCallSwipeBar(
                            onAnswer = onAnswer,
                            onDecline = { onDecline(null) },
                            modifier = Modifier.padding(bottom = 12.dp),
                        )

                        Text(
                            text = "Swipe right to answer • Swipe left to decline",
                            color = InCallOnBackgroundSecondary,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(bottom = 16.dp)
                                .testTag("incall_swipe_hint"),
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
                                if (dtmfSequence.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = InCallBannerContainer,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = dtmfSequence,
                                            color = InCallOnBackground,
                                            style = MaterialTheme.typography.titleLarge.withPhoneNumerals(),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "IVR Keypad",
                                        color = InCallOnBackgroundSecondary,
                                        style = MaterialTheme.typography.titleLarge.withPhoneNumerals(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (dtmfSequence.isNotEmpty()) {
                                    TextButton(onClick = { dtmfSequence = "" }) {
                                        Text("Clear", color = InCallStatusAccent)
                                    }
                                }
                                val clipText = clipboard.getText()?.text.orEmpty()
                                val otpDigits = ClipboardOtpExtractor.extractOtp(clipText)
                                if (clipText.any { it in '0'..'9' }) {
                                    TextButton(onClick = {
                                        val sent = onSendDtmfSequence(otpDigits ?: clipText)
                                        if (sent.isNotEmpty()) {
                                            dtmfSequence += sent
                                        }
                                    }) {
                                        Icon(
                                            Icons.Rounded.ContentPaste,
                                            contentDescription = "Paste and send IVR digits",
                                            tint = InCallStatusAccent,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Paste & send", color = InCallStatusAccent)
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
                                    testTag = "incall_action_mute",
                                    onClick = onToggleMute,
                                )
                                FloatingActionButton(
                                    onClick = onHangUp,
                                    containerColor = CallEndRed,
                                    contentColor = Color.White,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .testTag("incall_end_call_button"),
                                ) {
                                    Icon(Icons.Rounded.CallEnd, contentDescription = "End call", modifier = Modifier.size(28.dp))
                                }
                                InCallActionButton(
                                    icon = audioIcon,
                                    label = state.audioRoute.label,
                                    active = state.audioRoute == AudioRouteOption.SPEAKER,
                                    testTag = "incall_action_audio",
                                    onClick = ::cycleOrPickAudioRoute,
                                )
                            }
                            TextButton(
                                onClick = { setKeypadVisible(false) },
                                modifier = Modifier.testTag("incall_hide_keypad_button"),
                            ) {
                                Text("Hide keypad", color = InCallStatusAccent)
                            }
                        } else {
                            // Clean 2-row Google Phone active-call action grid
                            Column(
                                verticalArrangement = Arrangement.spacedBy(if (isUltraCompactHeight) 4.dp else if (isCompactHeight) 10.dp else 18.dp),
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
                                        compact = isUltraCompactHeight,
                                        testTag = "incall_action_mute",
                                        onClick = onToggleMute,
                                    )
                                    InCallActionButton(
                                        icon = Icons.Rounded.Dialpad,
                                        label = "Keypad",
                                        active = showKeypad,
                                        compact = isUltraCompactHeight,
                                        testTag = "incall_action_keypad",
                                        onClick = { setKeypadVisible(true) },
                                    )
                                    InCallActionButton(
                                        icon = audioIcon,
                                        label = state.audioRoute.label,
                                        active = state.audioRoute == AudioRouteOption.SPEAKER,
                                        compact = isUltraCompactHeight,
                                        testTag = "incall_action_audio",
                                        onClick = ::cycleOrPickAudioRoute,
                                    )
                                }

                                val hasThirdSecondaryAction = state.canMergeConference || state.secondaryCall != null
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (hasThirdSecondaryAction) {
                                        Arrangement.SpaceEvenly
                                    } else {
                                        Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally)
                                    },
                                ) {
                                    InCallActionButton(
                                        icon = Icons.Rounded.AddIcCall,
                                        label = "Add call",
                                        active = false,
                                        enabled = state.canAddCall,
                                        compact = isUltraCompactHeight,
                                        testTag = "incall_action_add_call",
                                        onClick = onAddCall,
                                    )
                                    InCallActionButton(
                                        icon = if (primary.state == Call.STATE_HOLDING) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                        label = if (primary.state == Call.STATE_HOLDING) "Resume" else "Hold",
                                        active = primary.state == Call.STATE_HOLDING,
                                        enabled = primary.isHoldable,
                                        compact = isUltraCompactHeight,
                                        testTag = "incall_action_hold",
                                        onClick = onToggleHold,
                                    )
                                    if (state.canMergeConference) {
                                        InCallActionButton(
                                            icon = Icons.AutoMirrored.Rounded.CallMerge,
                                            label = "Merge",
                                            active = false,
                                            compact = isUltraCompactHeight,
                                            testTag = "incall_action_merge",
                                            onClick = onMergeCalls,
                                        )
                                    } else if (state.secondaryCall != null) {
                                        InCallActionButton(
                                            icon = Icons.Rounded.SwapCalls,
                                            label = "Swap",
                                            active = false,
                                            compact = isUltraCompactHeight,
                                            testTag = "incall_action_swap",
                                            onClick = onSwapCalls,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(if (isUltraCompactHeight) 4.dp else if (isCompactHeight) 12.dp else 28.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = if (isUltraCompactHeight) 0.dp else if (isCompactHeight) 4.dp else 16.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FloatingActionButton(
                                    onClick = onHangUp,
                                    containerColor = CallEndRed,
                                    contentColor = Color.White,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .width(84.dp)
                                        .height(64.dp)
                                        .testTag("incall_end_call_button"),
                                ) {
                                    Icon(Icons.Rounded.CallEnd, contentDescription = "End call", modifier = Modifier.size(30.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val isPrimaryIncoming = primary?.state == Call.STATE_RINGING ||
        primary?.state == Call.STATE_SIMULATED_RINGING
    if (showQuickReplies && isPrimaryIncoming) {
        var sendViaWhatsApp by remember { mutableStateOf(false) }
        fun dispatchQuickDecline(reply: String) {
            showQuickReplies = false
            if (sendViaWhatsApp) {
                if (onDeclineViaWhatsApp != null) {
                    onDeclineViaWhatsApp(reply)
                } else {
                    onDecline(null)
                    val callerNumber = primary?.number.orEmpty()
                    if (callerNumber.isNotBlank()) {
                        DirectChatHelper.launchWhatsAppWithMessage(context, callerNumber, reply)
                    }
                }
            } else {
                onDecline(reply)
            }
        }
        AlertDialog(
            onDismissRequest = { showQuickReplies = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            containerColor = Color.White,
            titleContentColor = InCallOnBackground,
            textContentColor = InCallOnBackground,
            title = { Text("Decline with message", color = InCallOnBackground) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { sendViaWhatsApp = !sendViaWhatsApp },
                    ) {
                        Text(
                            text = "Send via WhatsApp",
                            color = InCallOnBackground,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = sendViaWhatsApp,
                            onCheckedChange = { sendViaWhatsApp = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = InCallStatusAccent,
                                uncheckedThumbColor = InCallOnBackgroundSecondary,
                                uncheckedTrackColor = GoogleSurfaceContainerLowLight,
                                uncheckedBorderColor = InCallOnBackgroundSecondary,
                            ),
                            modifier = Modifier.testTag("incall_decline_via_whatsapp_switch"),
                        )
                    }
                    if (onDeclineAndRemind != null) {
                        var declineUseCalendar by remember(showQuickReplies, defaultReminderDestination) {
                            mutableStateOf(defaultReminderDestination == ReminderDestination.DEFAULT_CALENDAR)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("incall_decline_and_remind_section"),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (declineUseCalendar) {
                                        "Decline & add to Calendar"
                                    } else {
                                        "Decline & set callback reminder"
                                    },
                                    color = InCallOnBackgroundSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                if (onDeclineAndAddCalendar != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .clickable { declineUseCalendar = !declineUseCalendar }
                                            .testTag("incall_decline_use_calendar_toggle"),
                                    ) {
                                        Text(
                                            text = "Calendar",
                                            color = if (declineUseCalendar) GoogleBlueOnPrimaryContainerLight else InCallOnBackgroundSecondary,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Switch(
                                            checked = declineUseCalendar,
                                            onCheckedChange = { declineUseCalendar = it },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = Color(0xFF0B57D0),
                                                uncheckedThumbColor = InCallOnBackgroundSecondary,
                                                uncheckedTrackColor = GoogleSurfaceContainerLowLight,
                                                uncheckedBorderColor = InCallOnBackgroundSecondary,
                                            ),
                                            modifier = Modifier.testTag("incall_decline_use_calendar_switch"),
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    Triple(15, "15m", "Can't talk right now, I'll call you back in 15 mins."),
                                    Triple(30, "30m", "Can't talk right now, I'll call you back in 30 mins."),
                                    Triple(60, "1h", "Can't talk right now, I'll call you back in 1 hour."),
                                ).forEach { (mins, chipLabel, msg) ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = GoogleBluePrimaryContainerLight,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                showQuickReplies = false
                                                if (declineUseCalendar && onDeclineAndAddCalendar != null) {
                                                    onDeclineAndAddCalendar(mins, msg, sendViaWhatsApp)
                                                } else {
                                                    onDeclineAndRemind(mins, msg, sendViaWhatsApp)
                                                }
                                            }
                                            .testTag("incall_decline_remind_${mins}m"),
                                    ) {
                                        Text(
                                            text = chipLabel,
                                            color = GoogleBlueOnPrimaryContainerLight,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 10.dp),
                                        )
                                    }
                                }
                            }
                            if (calendarCallbackSuggestions.isNotEmpty()) {
                                calendarCallbackSuggestions.forEach { suggestion ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFFE8F0FE),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                showQuickReplies = false
                                                val msg = "In a meeting right now, I'll call you back (${suggestion.label})."
                                                if (declineUseCalendar && onDeclineAndAddCalendarAt != null) {
                                                    onDeclineAndAddCalendarAt(suggestion.remindAtMillis, msg, sendViaWhatsApp)
                                                } else if (declineUseCalendar && onDeclineAndAddCalendar != null) {
                                                    val mins = ((suggestion.remindAtMillis - System.currentTimeMillis()) / 60_000L)
                                                        .coerceAtLeast(1L).toInt()
                                                    onDeclineAndAddCalendar(mins, msg, sendViaWhatsApp)
                                                } else if (onDeclineAndRemindAt != null) {
                                                    onDeclineAndRemindAt(suggestion.remindAtMillis, msg, sendViaWhatsApp)
                                                } else {
                                                    val mins = ((suggestion.remindAtMillis - System.currentTimeMillis()) / 60_000L)
                                                        .coerceAtLeast(1L).toInt()
                                                    onDeclineAndRemind(mins, msg, sendViaWhatsApp)
                                                }
                                            }
                                            .testTag("incall_decline_remind_cal_${suggestion.id}"),
                                    ) {
                                        Text(
                                            text = suggestion.label,
                                            color = GoogleBlueOnPrimaryContainerLight,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    state.busyDeclineMessage?.takeIf { it.isNotBlank() }?.let { busyReply ->
                        val busyUntil = state.busyUntilMillis
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = GoogleBluePrimaryContainerLight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    // "In a meeting until 4:30": also remind me to call back when it ends.
                                    if (busyUntil != null && onDeclineAndRemindAt != null) {
                                        showQuickReplies = false
                                        onDeclineAndRemindAt(busyUntil + MEETING_END_CALLBACK_GRACE_MILLIS, busyReply, sendViaWhatsApp)
                                    } else {
                                        dispatchQuickDecline(busyReply)
                                    }
                                }
                                .testTag("incall_busy_decline_option"),
                        ) {
                            Text(
                                text = busyReply,
                                color = GoogleBlueOnPrimaryContainerLight,
                                modifier = Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    quickResponses.forEach { reply ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = GoogleSurfaceContainerLowLight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { dispatchQuickDecline(reply) },
                        ) {
                            Text(
                                text = reply,
                                color = InCallOnBackground,
                                modifier = Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQuickReplies = false }) {
                    Text("Cancel", color = InCallStatusAccent)
                }
            },
        )
    }

    if (showAudioRoutes) {
        AlertDialog(
            onDismissRequest = { showAudioRoutes = false },
            containerColor = Color.White,
            titleContentColor = InCallOnBackground,
            textContentColor = InCallOnBackground,
            title = { Text("Select audio output", color = InCallOnBackground) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.availableRoutes.forEach { route ->
                        val selected = state.audioRoute == route
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) {
                                GoogleBluePrimaryContainerLight
                            } else {
                                GoogleSurfaceContainerLowLight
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
                                color = if (selected) {
                                    GoogleBlueOnPrimaryContainerLight
                                } else {
                                    InCallOnBackground
                                },
                                modifier = Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAudioRoutes = false }) {
                    Text("Close", color = InCallStatusAccent)
                }
            },
        )
    }

    state.pendingPostDialWait?.let { remaining ->
        AlertDialog(
            onDismissRequest = { onContinuePostDial(false) },
            containerColor = Color.White,
            titleContentColor = InCallOnBackground,
            textContentColor = InCallOnBackground,
            title = { Text("Send IVR tones?", color = InCallOnBackground) },
            text = {
                Text(
                    text = "Send extension \"$remaining\" to the call now?",
                    color = InCallOnBackground,
                )
            },
            confirmButton = {
                TextButton(onClick = { onContinuePostDial(true) }) {
                    Text("Send", color = InCallStatusAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { onContinuePostDial(false) }) {
                    Text("Skip", color = InCallStatusAccent)
                }
            },
        )
    }

    if (state.pendingSimAccounts.isNotEmpty()) {
        var setAsDefault by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onCancelSimSelection,
            containerColor = Color.White,
            titleContentColor = InCallOnBackground,
            textContentColor = InCallOnBackground,
            title = { Text("Choose SIM for this call", color = InCallOnBackground) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.pendingSimAccounts.forEach { option ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = GoogleSurfaceContainerLowLight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSimAccount(option.index, setAsDefault) },
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = option.label,
                                    color = InCallOnBackground,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                if (option.description.isNotBlank()) {
                                    Text(
                                        text = option.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InCallOnBackgroundSecondary,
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
                            colors = CheckboxDefaults.colors(
                                checkedColor = InCallStatusAccent,
                                checkmarkColor = Color.White,
                                uncheckedColor = InCallOnBackgroundSecondary,
                            ),
                        )
                        Text(
                            text = "Set as default for calls",
                            color = InCallOnBackground,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onCancelSimSelection) {
                    Text("Cancel", color = InCallStatusAccent)
                }
            },
        )
    }

    if (showNoteDialog && !isPrivateContextRedacted) {
        // Keyed on the call only: the saved note is trimmed, and re-keying on it would reset the draft
        // mid-typing and drop a trailing space ("Call back " + "tomorrow" -> "Call backtomorrow").
        var noteDraft by androidx.compose.runtime.saveable.rememberSaveable(primary?.id) {
            mutableStateOf(currentNote)
        }
        var lastPersistedDraft by remember(primary?.id) { mutableStateOf(currentNote) }
        var userCancelledNote by remember(primary?.id) { mutableStateOf(false) }
        val latestDraftState = androidx.compose.runtime.rememberUpdatedState(noteDraft)
        val latestPersistedState = androidx.compose.runtime.rememberUpdatedState(lastPersistedDraft)
        val latestCancelledState = androidx.compose.runtime.rememberUpdatedState(userCancelledNote)

        LaunchedEffect(noteDraft) {
            if (noteDraft.isNotBlank() && noteDraft.trim() != lastPersistedDraft.trim()) {
                kotlinx.coroutines.delay(500L)
                if (!userCancelledNote && noteDraft.trim() != lastPersistedDraft.trim()) {
                    onSaveNote(noteDraft)
                    lastPersistedDraft = noteDraft
                }
            }
        }
        DisposableEffect(Unit) {
            onDispose {
                val pending = latestDraftState.value
                if (!latestCancelledState.value && pending.isNotBlank() &&
                    pending.trim() != latestPersistedState.value.trim()
                ) {
                    onSaveNote(pending)
                }
            }
        }
        val inCallDictateLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val spoken = WorkspaceActionsHelper.extractDictatedText(result.data)
                if (!spoken.isNullOrBlank()) {
                    noteDraft = WorkspaceActionsHelper.appendDictatedNote(noteDraft, spoken)
                }
            }
        }
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            containerColor = Color.White,
            titleContentColor = InCallOnBackground,
            textContentColor = InCallOnBackground,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Call note", color = InCallOnBackground)
                    TextButton(
                        onClick = {
                            runCatchingLogged {
                                inCallDictateLauncher.launch(
                                    WorkspaceActionsHelper.buildDictateNoteIntent(
                                        prompt = "Speak your call note",
                                        languageTag = voiceDictationLanguageTag,
                                    ),
                                )
                            }.onFailure {
                                Toast.makeText(
                                    context,
                                    "Speech recognition is not available on this device",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        modifier = Modifier.testTag("incall_note_dictate_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = "Dictate note",
                            tint = InCallStatusAccent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Dictate", color = InCallStatusAccent)
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.testTag("incall_note_dialog"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        label = { Text("Quick scratchpad note", color = InCallOnBackgroundSecondary) },
                        minLines = 3,
                        maxLines = 5,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = InCallOnBackground,
                            unfocusedTextColor = InCallOnBackground,
                            focusedBorderColor = InCallStatusAccent,
                            unfocusedBorderColor = InCallOnBackgroundSecondary,
                            cursorColor = InCallStatusAccent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("incall_note_input"),
                    )
                    val extractedNoteActions = remember(noteDraft) {
                        SmartNoteActionExtractor.extract(noteDraft)
                    }
                    if (!extractedNoteActions.hasAny) {
                        Text(
                            text = "Tip: Type a time (tomorrow 4pm), Ticket #1234, email, phone, or ₹500 for instant 1-tap actions.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InCallOnBackgroundSecondary,
                            modifier = Modifier.testTag("incall_note_smart_hint"),
                        )
                    }
                    if (extractedNoteActions.hasAny) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            extractedNoteActions.reminderAction?.let { rem ->
                                val renderInCallRemindChip = @Composable {
                                    if (onScheduleNoteReminder != null) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = GoogleBluePrimaryContainerLight,
                                            modifier = Modifier
                                                .clickable {
                                                    onScheduleNoteReminder(rem.triggerAtMillis, noteDraft)
                                                    Toast.makeText(
                                                        context,
                                                        "Callback reminder set for ${rem.displayLabel}",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                                .testTag("incall_note_action_remind"),
                                        ) {
                                            Text(
                                                text = "Remind ${rem.displayLabel}",
                                                color = GoogleBlueOnPrimaryContainerLight,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                                val renderInCallCalendarChip = @Composable {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFFE8F0FE),
                                        modifier = Modifier
                                            .clickable {
                                                if (onAddNoteReminderToCalendar != null) {
                                                    onAddNoteReminderToCalendar(rem.triggerAtMillis, noteDraft)
                                                } else {
                                                    val launched = com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                                                        context = context,
                                                        phoneNumber = primary?.number.orEmpty(),
                                                        displayName = primary?.displayName.orEmpty(),
                                                        noteText = noteDraft,
                                                        remindAtMillis = rem.triggerAtMillis,
                                                    )
                                                    if (!launched && onScheduleNoteReminder != null) {
                                                        onScheduleNoteReminder(rem.triggerAtMillis, noteDraft)
                                                        Toast.makeText(
                                                            context,
                                                            "No Calendar app found — saved as in-app reminder",
                                                            Toast.LENGTH_SHORT,
                                                        ).show()
                                                    }
                                                }
                                            }
                                            .testTag("incall_note_action_calendar"),
                                    ) {
                                        Text(
                                            text = "Calendar ${rem.displayLabel}",
                                            color = GoogleBlueOnPrimaryContainerLight,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                                if (defaultReminderDestination == ReminderDestination.DEFAULT_CALENDAR) {
                                    renderInCallCalendarChip()
                                    renderInCallRemindChip()
                                } else {
                                    renderInCallRemindChip()
                                    renderInCallCalendarChip()
                                }
                            }
                            extractedNoteActions.paymentAction?.let { pay ->
                                if (onLogNotePayment != null) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFFE6F4EA),
                                        modifier = Modifier
                                            .clickable {
                                                onLogNotePayment(pay.amountText, pay.currencySymbol, pay.cleanedNote)
                                                Toast.makeText(
                                                    context,
                                                    "Logged ${pay.displayLabel} in Payment Ledger",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                            .testTag("incall_note_action_payment"),
                                    ) {
                                        Text(
                                            text = "Log ${pay.displayLabel}",
                                            color = Color(0xFF137333),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                            extractedNoteActions.referenceCodes.forEachIndexed { idx, ref ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFFFEF7E0),
                                    modifier = Modifier
                                        .clickable {
                                            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                            cm?.setPrimaryClip(android.content.ClipData.newPlainText(ref.label, ref.code))
                                            Toast.makeText(
                                                context,
                                                "Copied ${ref.label}: ${ref.code}",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                        .testTag("incall_note_action_ref_$idx"),
                                ) {
                                    Text(
                                        text = "Copy ${ref.label} ${ref.code}",
                                        color = Color(0xFF7A4F01),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                            extractedNoteActions.phoneNumbers.forEachIndexed { idx, ph ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFFF1F3F4),
                                    modifier = Modifier
                                        .clickable {
                                            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("Phone", ph.dialableNumber))
                                            Toast.makeText(
                                                context,
                                                "Copied ${ph.dialableNumber}",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                        .testTag("incall_note_action_phone_$idx"),
                                ) {
                                    Text(
                                        text = "Copy ${ph.dialableNumber}",
                                        color = InCallOnBackground,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                            extractedNoteActions.emails.forEachIndexed { idx, em ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFFF3E8FD),
                                    modifier = Modifier
                                        .clickable {
                                            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("Email", em.email))
                                            Toast.makeText(
                                                context,
                                                "Copied ${em.email}",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                        .testTag("incall_note_action_email_$idx"),
                                ) {
                                    Text(
                                        text = "Copy ${em.email}",
                                        color = Color(0xFF5E2B97),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        userCancelledNote = false
                        onSaveNote(noteDraft)
                        lastPersistedDraft = noteDraft
                        showNoteDialog = false
                    },
                    modifier = Modifier.testTag("incall_note_save_button"),
                ) {
                    Text("Save", color = InCallStatusAccent)
                }
            },
            dismissButton = {
                Row {
                    if (currentNote.isNotBlank() || noteDraft.isNotBlank()) {
                        TextButton(
                            onClick = {
                                userCancelledNote = true
                                onSaveNote("")
                                lastPersistedDraft = ""
                                showNoteDialog = false
                            },
                            modifier = Modifier.testTag("incall_note_clear_button"),
                        ) {
                            Text("Clear", color = CallEndRed)
                        }
                    }
                    TextButton(
                        onClick = {
                            userCancelledNote = true
                            showNoteDialog = false
                        },
                        modifier = Modifier.testTag("incall_note_cancel_button"),
                    ) {
                        Text("Cancel", color = InCallStatusAccent)
                    }
                }
            },
        )
    }

    if (showSnippetsDialog) {
        var revealedIds by remember { mutableStateOf(setOf<Long>()) }
        AlertDialog(
            onDismissRequest = { showSnippetsDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            containerColor = Color.White,
            titleContentColor = InCallOnBackground,
            textContentColor = InCallOnBackground,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Badge,
                        contentDescription = null,
                        tint = InCallStatusAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Quick Reference Snippets", color = InCallOnBackground)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("incall_snippets_dialog"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (quickSnippets.isEmpty()) {
                        Text(
                            text = "No snippets saved yet. Add GSTIN, Policy #, IFSC, or Address in Settings -> Quick Snippets.",
                            color = InCallOnBackgroundSecondary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        quickSnippets.forEach { snippet ->
                            val isRevealed = !snippet.sensitive || snippet.id in revealedIds
                            val displayed = if (isRevealed) snippet.value else snippet.maskedValue()
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = GoogleSurfaceContainerLowLight,
                                border = myPhoneCardBorder(InCallOnBackground.copy(alpha = 0.08f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (snippet.sensitive) {
                                            revealedIds = if (snippet.id in revealedIds) {
                                                revealedIds - snippet.id
                                            } else {
                                                revealedIds + snippet.id
                                            }
                                        }
                                    }
                                    .testTag("incall_snippet_row_${snippet.id}"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = snippet.label,
                                            color = InCallOnBackgroundSecondary,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = displayed,
                                            color = InCallOnBackground,
                                            style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    if (snippet.sensitive) {
                                        IconButton(
                                            onClick = {
                                                revealedIds = if (snippet.id in revealedIds) {
                                                    revealedIds - snippet.id
                                                } else {
                                                    revealedIds + snippet.id
                                                }
                                            },
                                            modifier = Modifier
                                                .size(34.dp)
                                                .testTag("incall_snippet_reveal_${snippet.id}"),
                                        ) {
                                            Icon(
                                                imageVector = if (isRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = if (isRevealed) "Hide value" else "Reveal value",
                                                tint = InCallStatusAccent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            com.myphone.dialer.system.SensitiveClipboard.copy(context, snippet.label, snippet.value)
                                            Toast.makeText(context, "Copied ${snippet.label}", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .testTag("incall_snippet_copy_${snippet.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy ${snippet.label}",
                                            tint = InCallOnBackgroundSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSnippetsDialog = false }) {
                    Text("Close", color = InCallStatusAccent)
                }
            },
        )
    }

    if (showAddTalkingPointDialog && onAddTalkingPoint != null) {
        var newPointDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddTalkingPointDialog = false },
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            containerColor = Color.White,
            titleContentColor = InCallOnBackground,
            textContentColor = InCallOnBackground,
            title = { Text("Add talking point", color = InCallOnBackground) },
            text = {
                OutlinedTextField(
                    value = newPointDraft,
                    onValueChange = { newPointDraft = it },
                    label = { Text("Don't forget to ask...", color = InCallOnBackgroundSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = InCallOnBackground,
                        unfocusedTextColor = InCallOnBackground,
                        focusedBorderColor = InCallStatusAccent,
                        unfocusedBorderColor = InCallOnBackgroundSecondary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("incall_add_talking_point_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newPointDraft.isNotBlank()) {
                            onAddTalkingPoint(newPointDraft.trim())
                        }
                        showAddTalkingPointDialog = false
                    },
                    modifier = Modifier.testTag("incall_add_talking_point_save"),
                ) {
                    Text("Add", color = InCallStatusAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddTalkingPointDialog = false }) {
                    Text("Cancel", color = InCallOnBackgroundSecondary)
                }
            },
        )
    }

    if (showHangUpTimerDialog && onScheduleHangUp != null) {
        HangUpTimerDialog(
            isScheduled = scheduledHangUpAtMillis != null,
            onPick = { minutes ->
                showHangUpTimerDialog = false
                onScheduleHangUp(minutes)
            },
            onCancelTimer = {
                showHangUpTimerDialog = false
                onCancelScheduledHangUp()
            },
            onDismiss = { showHangUpTimerDialog = false },
        )
    }

    if (showTimerDialog) {
        val presets = listOf(
            5 to "incall_timer_preset_5m",
            10 to "incall_timer_preset_10m",
            15 to "incall_timer_preset_15m",
            30 to "incall_timer_preset_30m",
        )
        AlertDialog(
            onDismissRequest = { showTimerDialog = false },
            containerColor = Color.White,
            titleContentColor = InCallOnBackground,
            textContentColor = InCallOnBackground,
            title = { Text("Start call timebox timer", color = InCallOnBackground) },
            text = {
                Column(
                    modifier = Modifier.testTag("incall_timer_dialog"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    presets.forEach { (minutes, tag) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = GoogleSurfaceContainerLowLight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showTimerDialog = false
                                    if (onStartTimer != null) {
                                        onStartTimer(minutes)
                                    } else {
                                        val label = primary?.displayName?.takeIf { it.isNotBlank() }
                                            ?: primary?.number.orEmpty()
                                        WorkspaceActionsHelper.launchCallTimer(context, minutes, label)
                                    }
                                }
                                .testTag(tag),
                        ) {
                            Text(
                                text = "$minutes min",
                                color = InCallOnBackground,
                                style = MaterialTheme.typography.bodyLarge.withPhoneNumerals(),
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTimerDialog = false }) {
                    Text("Cancel", color = InCallStatusAccent)
                }
            },
        )
    }

    videoCallChooserTargets?.let { targets ->
        val targetNumber = primary?.number.orEmpty()
        VideoCallChooserDialog(
            rawNumber = targetNumber,
            targets = targets,
            defaultCountryIso = defaultCountryIso,
            lightSurfaceOnly = true,
            onDismiss = { videoCallChooserTargets = null },
            onSelectTarget = { target ->
                videoCallChooserTargets = null
                videoCallLauncher.launchTarget(target)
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
        fraction > 0f -> lerp(InCallSwipeTrackContainer, InCallSwipeAnswerTrackTint, fraction)
        fraction < 0f -> lerp(InCallSwipeTrackContainer, InCallSwipeDeclineTrackTint, -fraction)
        else -> InCallSwipeTrackContainer
    }

    val puckContainerColor = when {
        fraction > 0.25f -> lerp(InCallSwipePuckContainer, CallAnswerGreen, ((fraction - 0.25f) / 0.75f).coerceIn(0f, 1f))
        fraction < -0.25f -> lerp(InCallSwipePuckContainer, CallEndRed, ((-fraction - 0.25f) / 0.75f).coerceIn(0f, 1f))
        else -> InCallSwipePuckContainer
    }

    val puckIconColor = when {
        abs(fraction) > 0.5f -> Color.White
        else -> InCallStatusAccent
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(76.dp)
            .testTag("incoming_call_swipe_bar")
            .clip(RoundedCornerShape(38.dp))
            .background(trackColor)
            .border(1.dp, InCallOnBackground.copy(alpha = 0.08f), RoundedCornerShape(38.dp))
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
                    tint = CallEndRed,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Decline",
                    color = InCallOnBackground,
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.alpha((1f - (-fraction).coerceAtLeast(0f) * 1.4f).coerceIn(0.15f, 1f)),
            ) {
                Text(
                    text = "Answer",
                    color = InCallOnBackground,
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = CallAnswerGreen,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Draggable center puck
        Box(
            modifier = Modifier
                .offset { IntOffset(animatedOffsetPx.roundToInt(), 0) }
                .size(puckSize)
                .shadow(elevation = 4.dp, shape = CircleShape)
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
    compact: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit,
) {
    val containerShape = RoundedCornerShape(if (compact) 18.dp else 24.dp)
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(84.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .then(if (enabled) Modifier.tactilePress(interactionSource, pressedScale = 0.94f) else Modifier)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(vertical = if (compact) 2.dp else 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 46.dp else 62.dp)
                .clip(containerShape)
                .background(
                    when {
                        !enabled -> InCallButtonDisabledContainer
                        active -> InCallButtonActiveContainer
                        else -> InCallButtonContainer
                    }
                )
                .then(
                    if (enabled && !active) {
                        Modifier.border(1.dp, InCallOnBackground.copy(alpha = 0.08f), containerShape)
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    !enabled -> InCallButtonDisabledContent
                    active -> InCallButtonActiveContent
                    else -> InCallOnBackground
                },
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = if (enabled) InCallOnBackground else InCallButtonDisabledContent,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun InCallDtmfPad(onPress: (Char) -> Unit) {
    // Fixed-size keys: text follows the system font size up to 130% so nothing gets squeezed out.
    CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides com.myphone.dialer.ui.dialpad.rememberCappedFontDensity(),
    ) { InCallDtmfPadContent(onPress) }
}

@Composable
private fun InCallDtmfPadContent(onPress: (Char) -> Unit) {
    Column(
        modifier = Modifier.testTag("incall_ivr_keypad"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IVR_ROWS.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                row.forEach { key ->
                    val keyShape = RoundedCornerShape(24.dp)
                    val keyInteraction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .size(width = 88.dp, height = 52.dp)
                            .testTag("incall_ivr_key_${key.digit}")
                            .tactilePress(keyInteraction, pressedScale = 0.95f)
                            .clip(keyShape)
                            .background(InCallKeypadKeyContainer)
                            .border(1.dp, InCallOnBackground.copy(alpha = 0.08f), keyShape)
                            .clickable(
                                interactionSource = keyInteraction,
                                indication = LocalIndication.current,
                            ) { onPress(key.digit) },
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = key.digit.toString(),
                            color = InCallOnBackground,
                            style = TabularDialKeyStyle.copy(fontSize = 22.sp, lineHeight = 26.sp),
                        )
                        if (key.letters.isNotEmpty()) {
                            Text(
                                text = key.letters,
                                color = InCallOnBackgroundSecondary,
                                style = DialKeySublabelStyle,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "Call back in 30m" on the incoming-call screen. */
private const val ONE_TAP_CALLBACK_MINUTES = 30

/** The reminder after declining "in a meeting" comes a couple of minutes after it ends. */
private const val MEETING_END_CALLBACK_GRACE_MILLIS = 2 * 60_000L
