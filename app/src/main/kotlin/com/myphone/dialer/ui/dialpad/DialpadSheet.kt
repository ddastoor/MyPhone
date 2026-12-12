package com.myphone.dialer.ui.dialpad

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhoneCallback
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.SpeedDialEntry
import com.myphone.dialer.data.UpcomingMeetingDialIn
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.dialing.WrongNumberCheck
import com.myphone.dialer.domain.search.T9MatchResult
import com.myphone.dialer.domain.telecom.CountryTimeZoneResolver
import com.myphone.dialer.domain.telecom.DialpadNumberInspector
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.domain.telecom.NumberRiskLevel
import com.myphone.dialer.domain.telecom.SmartDialClipParser
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.ui.components.ClipboardMultiNumberPickerDialog
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.DialpadHapticHelper
import com.myphone.dialer.ui.components.DirectChatChooserDialog
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.components.tactilePress
import com.myphone.dialer.ui.theme.CallAnswerGreen
import com.myphone.dialer.ui.theme.DialKeySublabelStyle
import com.myphone.dialer.ui.theme.TabularDialKeyStyle
import com.myphone.dialer.ui.theme.TabularDisplayStyle
import com.myphone.dialer.ui.theme.NumberLabelStyle
import com.myphone.dialer.ui.theme.isAppDarkSurface
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import com.myphone.dialer.ui.theme.withPhoneNumerals
import java.time.ZoneId
import com.myphone.dialer.system.runCatchingLogged

private data class DialKey(
    val digit: Char,
    val letters: String,
)

private val DIAL_ROWS = listOf(
    listOf(DialKey('1', ""), DialKey('2', "ABC"), DialKey('3', "DEF")),
    listOf(DialKey('4', "GHI"), DialKey('5', "JKL"), DialKey('6', "MNO")),
    listOf(DialKey('7', "PQRS"), DialKey('8', "TUV"), DialKey('9', "WXYZ")),
    listOf(DialKey('*', ","), DialKey('0', "+"), DialKey('#', ";")),
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun DialpadSheet(
    input: String,
    t9Matches: List<T9MatchResult>,
    tonesEnabled: Boolean,
    vibrateEnabled: Boolean,
    voicemailNumber: String,
    onDigitClick: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClearAll: () -> Unit,
    onCall: (String) -> Unit,
    onCreateContact: (String) -> Unit,
    onDismiss: () -> Unit,
    lastOutgoingNumber: String? = null,
    onPopulateInput: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    speedDials: Map<Int, SpeedDialEntry> = emptyMap(),
    /** "Who you usually call now", from your call history (shown on the empty dialpad). */
    callSuggestions: List<com.myphone.dialer.domain.calllog.CallSuggestion> = emptyList(),
    contacts: List<PhoneContact> = emptyList(),
    onAssignSpeedDial: ((Int, String, String) -> Unit)? = null,
    onClearSpeedDial: ((Int) -> Unit)? = null,
    defaultCountryIso: String = "US",
    onLaunchDirectChat: ((DirectChatPlatform, String) -> Unit)? = null,
    upcomingMeetingDialIn: UpcomingMeetingDialIn? = null,
    onJoinMeetingDialIn: ((UpcomingMeetingDialIn) -> Unit)? = null,
    nowMillisProvider: () -> Long = { System.currentTimeMillis() },
    userZoneId: ZoneId = ZoneId.systemDefault(),
    onSetMorningAlarm: ((hour: Int, minute: Int, label: String) -> Unit)? = null,
    onLaunchDirectChatWithMessage: ((DirectChatPlatform, String, String) -> Unit)? = null,
    onOpenHelplines: (() -> Unit)? = null,
    onPayNumber: ((number: String, payeeName: String?) -> Unit)? = null,
    onRequestAutoRedial: ((number: String) -> Unit)? = null,
    onScheduleCallback: ((number: String, label: String) -> Unit)? = null,
    onDialPrivately: ((number: String) -> Unit)? = null,
    onSmartCopy: ((number: String) -> Unit)? = null,
    /** Ask "Did you mean …?" when a typed number is one slip away from a contact's number. */
    wrongNumberCheckEnabled: Boolean = false,
    /** True when the number is already in the call history (a real number, not a typo). */
    isKnownNumber: (String) -> Boolean = { false },
) {
    val context = LocalContext.current
    val view = LocalView.current
    val clipboard = LocalClipboardManager.current
    val screenConfig = LocalConfiguration.current
    val screenHeightDp = screenConfig.screenHeightDp
    val isCompactHeight = screenHeightDp < 680
    val isCompactWidth = screenConfig.screenWidthDp < 380
    val keyHeight = if (isCompactHeight) 50.dp else 62.dp
    val callButtonHeight = if (isCompactHeight) 48.dp else 56.dp
    val darkSurface = isAppDarkSurface()
    var assigningDigit by remember { mutableStateOf<Int?>(null) }
    var showSpeedDialDirectory by remember { mutableStateOf(false) }
    var showDirectChatDialog by remember { mutableStateOf(false) }
    var showMultiClipPicker by remember { mutableStateOf(false) }
    var pendingPremiumCallNumber by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }
    var pendingWrongNumber by remember {
        mutableStateOf<Triple<String, WrongNumberCheck.Suggestion, Boolean>?>(null)
    }
    fun callTypedNumber(number: String, isPrivate: Boolean) {
        val suggestion = if (wrongNumberCheckEnabled) {
            WrongNumberCheck.findLikelyIntended(number, contacts, defaultCountryIso, isKnownNumber)
        } else {
            null
        }
        when {
            suggestion != null -> pendingWrongNumber = Triple(number, suggestion, isPrivate)
            isPrivate -> onDialPrivately?.invoke(number)
            else -> onCall(number)
        }
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var clipboardRefreshTick by remember { mutableStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                clipboardRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Paste suggestions only show while nothing is typed: read then, and only new clipboard content
    // (not on every key press, which made Android repeat "pasted from your clipboard").
    val clipContext = androidx.compose.ui.platform.LocalContext.current
    val clipText = remember(clipboardRefreshTick, input.isEmpty()) {
        if (input.isNotEmpty()) "" else com.myphone.dialer.system.ClipboardReader.text(clipContext)
    }
    val parsedClip = remember(clipText) { SmartDialClipParser.parse(clipText) }
    val parsedClips = remember(clipText) { SmartDialClipParser.parseAll(clipText) }
    // Recomputed when the minute changes, not on every recomposition.
    val nowMinute = nowMillisProvider() / 60_000L
    val numberInspection = remember(input, defaultCountryIso, nowMinute) {
        if (input.isBlank()) null
        else DialpadNumberInspector.inspect(
            rawNumber = input,
            defaultCountryIso = defaultCountryIso,
            nowMillis = nowMillisProvider(),
        )
    }
    val tzGuard = remember(input, defaultCountryIso, userZoneId, nowMinute) {
        CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = input,
            defaultCountryIso = defaultCountryIso,
            nowMillis = nowMillisProvider(),
            userZoneId = userZoneId,
        )
    }
    val toneGenerator = remember {
        runCatchingLogged { ToneGenerator(AudioManager.STREAM_DTMF, 65) }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatchingLogged { toneGenerator?.release() }
        }
    }

    fun playFeedback(ch: Char) {
        if (vibrateEnabled) {
            DialpadHapticHelper.performKeyTap(context, view, enabled = true)
        }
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

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Short screens (landscape, large fonts): scroll instead of squeezing the Call row.
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = if (isCompactHeight) 8.dp else 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!isCompactHeight) {
                Box(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                )
            }
            // T9 suggestions list above keypad
            if (t9Matches.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((t9Matches.size.coerceAtMost(3) * 58).dp),
                ) {
                    items(t9Matches.take(3), key = { it.contact.id }) { match ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onCall(match.matchedNumber) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ContactAvatar(
                                displayName = match.contact.displayName,
                                number = match.matchedNumber,
                                size = 38.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = match.contact.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = PhoneDisplayFormatter.formatNumberForDisplay(match.matchedNumber, defaultCountryIso),
                                    style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = "Call",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            } else if (input.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onCreateContact(input) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PersonAdd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Create new contact",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            } else if (input.isEmpty() && parsedClips.size >= 2) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    border = myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .heightIn(max = 34.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { showMultiClipPicker = true }
                        .testTag("dialpad_multi_clip_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Paste (${parsedClips.size} numbers)",
                            style = NumberLabelStyle,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            } else if (input.isEmpty() && parsedClip != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .heightIn(max = 34.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onPopulateInput(parsedClip.dialableString) }
                        .testTag("dialpad_smart_paste_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (parsedClip.hasExtension) {
                                "Paste ${parsedClip.dialableString}"
                            } else {
                                "Paste ${PhoneDisplayFormatter.formatNumberForDisplay(parsedClip.dialableString, defaultCountryIso)}"
                            },
                            style = NumberLabelStyle,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            } else if (input.isEmpty() && upcomingMeetingDialIn != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    border = myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .heightIn(max = 34.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            if (onJoinMeetingDialIn != null) {
                                onJoinMeetingDialIn(upcomingMeetingDialIn)
                            } else {
                                onCall(upcomingMeetingDialIn.bridge.dialableString)
                            }
                        }
                        .testTag("dialpad_meeting_dialin_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Event,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Join ${upcomingMeetingDialIn.title}",
                            style = NumberLabelStyle,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            if (numberInspection != null) {
                val isHighRisk = numberInspection.riskLevel == NumberRiskLevel.HIGH_RISK_PREMIUM
                val isTelemarketer = numberInspection.riskLevel == NumberRiskLevel.TELEMARKETER
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        isHighRisk -> MaterialTheme.colorScheme.errorContainer
                        isTelemarketer -> MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .testTag("dialpad_inspector_chip"),
                ) {
                    Text(
                        text = numberInspection.summaryText(),
                        style = NumberLabelStyle,
                        color = when {
                            isHighRisk -> MaterialTheme.colorScheme.onErrorContainer
                            isTelemarketer -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            if (tzGuard != null && tzGuard.isForeignZone && tzGuard.isOffHours) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    border = myPhoneSubtleBorder(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)),
                    // No height cap: at large font sizes the banner grows instead of cutting its text.
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialpad_timezone_guard_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${tzGuard.countryLabel} ${tzGuard.destinationLocalTimeLabel} (off-hours)",
                            style = NumberLabelStyle,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                val alarmLabel = "Call ${tzGuard.countryLabel} (${PhoneDisplayFormatter.formatNumberForDisplay(input, defaultCountryIso)})"
                                if (onSetMorningAlarm != null) {
                                    onSetMorningAlarm(tzGuard.nextNineAmLocalHour, tzGuard.nextNineAmLocalMinute, alarmLabel)
                                } else {
                                    WorkspaceActionsHelper.launchClockAlarm(
                                        context = context,
                                        hour = tzGuard.nextNineAmLocalHour,
                                        minute = tzGuard.nextNineAmLocalMinute,
                                        message = alarmLabel,
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            // Grows with large font sizes instead of cutting the label off.
                            modifier = Modifier
                                .heightIn(min = 30.dp)
                                .testTag("timezone_set_morning_alarm_button"),
                        ) {
                            Text(
                                text = "Set 9 AM Alarm",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(if (isCompactHeight) 2.dp else 4.dp))
            }

            // Number display row
            val formattedDisplay = if (input.isEmpty()) "" else PhoneDisplayFormatter.formatNumberForDisplay(input, defaultCountryIso)
            val displayFontSize = when {
                isCompactWidth && formattedDisplay.length > 16 -> 22.sp
                isCompactWidth && formattedDisplay.length > 11 -> 25.sp
                isCompactWidth -> 32.sp
                formattedDisplay.length > 17 -> 24.sp
                formattedDisplay.length > 13 -> 28.sp
                else -> 34.sp
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (isCompactHeight) 4.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Hide dialpad",
                    )
                }
                Text(
                    text = formattedDisplay,
                    style = TabularDisplayStyle.copy(fontSize = displayFontSize),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dialpad_number_display")
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                if (input.isNotBlank() && onSmartCopy != null) {
                                    onSmartCopy(input)
                                }
                            },
                        ),
                )
                val pasteable = parsedClip?.dialableString
                    ?: clipText.filter { it in '0'..'9' || it in "+*#,;" }
                if (input.isEmpty() && pasteable.isNotEmpty()) {
                    IconButton(onClick = { onPopulateInput(pasteable) }) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = "Paste number",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = {
                                    DialpadHapticHelper.performKeyTap(context, view, enabled = vibrateEnabled)
                                    onBackspace()
                                },
                                onLongClick = {
                                    DialpadHapticHelper.performLongPress(context, view, enabled = vibrateEnabled)
                                    onClearAll()
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Backspace,
                            contentDescription = "Backspace",
                            tint = if (input.isNotEmpty()) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            if (input.isEmpty() && callSuggestions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Usually around now",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (isCompactHeight) 4.dp else 8.dp)
                        .testTag("dialpad_suggested_now"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(callSuggestions, key = { it.number }) { suggestion ->
                        val label = suggestion.displayName
                            ?: PhoneDisplayFormatter.formatNumberForDisplay(suggestion.number, defaultCountryIso)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onCall(suggestion.number) }
                                .semantics { contentDescription = "Call $label" }
                                .testTag("dialpad_suggested_${suggestion.number}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge.withPhoneNumerals(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 160.dp),
                                )
                            }
                        }
                    }
                }
            }

            val assignedSpeedDials = remember(speedDials) {
                (2..9).mapNotNull { digit ->
                    speedDials[digit]?.takeIf { it.phoneNumber.isNotBlank() }?.let { digit to it }
                }
            }
            if (input.isEmpty() && assignedSpeedDials.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (isCompactHeight) 4.dp else 6.dp)
                        .testTag("dialpad_speed_dial_strip"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(assignedSpeedDials, key = { it.first }) { (digit, entry) ->
                        val pillLabel = entry.displayLabel.trim()
                            .ifEmpty { PhoneDisplayFormatter.formatNumberForDisplay(entry.phoneNumber) }
                        val digitChar = ('0' + digit)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (darkSurface) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            },
                            border = myPhoneSubtleBorder(
                                MaterialTheme.colorScheme.primary.copy(alpha = if (darkSurface) 0.34f else 0.24f),
                            ),
                            modifier = Modifier
                                .heightIn(max = 32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .combinedClickable(
                                    onClick = {
                                        playFeedback(digitChar)
                                        onCall(entry.phoneNumber)
                                    },
                                    onLongClick = {
                                        if (onAssignSpeedDial != null) {
                                            playFeedback(digitChar)
                                            assigningDigit = digit
                                        }
                                    },
                                )
                                .testTag("dialpad_speed_dial_pill_$digit"),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = digit.toString(),
                                        style = MaterialTheme.typography.labelSmall.withPhoneNumerals(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                Text(
                                    text = pillLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 112.dp),
                                )
                            }
                        }
                    }
                    item(key = "speed_dial_manage") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .heightIn(max = 32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { showSpeedDialDirectory = true }
                                .testTag("dialpad_speed_dial_manage_chip"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "View and manage speed dials 2 to 9",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "2–9",
                                    style = MaterialTheme.typography.labelMedium.withPhoneNumerals(),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            // 3x4 keypad. Fixed-size keys: their text follows the system font size up to 130%
            // (like the stock dialer) so letters never get squeezed out at 200%.
            CompositionLocalProvider(LocalDensity provides rememberCappedFontDensity()) {
                DIAL_ROWS.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = if (isCompactHeight) 3.dp else 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        row.forEach { key ->
                            val speedDialDigit = if (key.digit in '2'..'9') key.digit - '0' else null
                            val speedDialEntry = speedDialDigit?.let { speedDials[it] }
                            val keyShape = RoundedCornerShape(if (isCompactHeight) 24.dp else 28.dp)
                            val keyInteraction = remember { MutableInteractionSource() }
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(keyHeight)
                                    .testTag("dialpad_key_${key.digit}")
                                    .tactilePress(keyInteraction)
                                    .clip(keyShape)
                                    .combinedClickable(
                                        interactionSource = keyInteraction,
                                        indication = LocalIndication.current,
                                        onClick = {
                                            playFeedback(key.digit)
                                            onDigitClick(key.digit)
                                        },
                                        onLongClick = {
                                            when (key.digit) {
                                                '0' -> {
                                                    playFeedback('0')
                                                    onDigitClick('+')
                                                }
                                                // Voicemail / speed dial only from an empty dialpad (as in AOSP);
                                                // mid-number a long press just types the digit instead of calling.
                                                '1' -> if (input.isEmpty()) {
                                                    playFeedback('1')
                                                    if (voicemailNumber.isBlank()) {
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            com.myphone.dialer.ui.NO_VOICEMAIL_NUMBER_HINT,
                                                            android.widget.Toast.LENGTH_LONG,
                                                        ).show()
                                                    } else {
                                                        onCall(voicemailNumber)
                                                    }
                                                } else {
                                                    playFeedback('1')
                                                    onDigitClick('1')
                                                }
                                                '*' -> {
                                                    playFeedback('*')
                                                    onDigitClick(',')
                                                }
                                                '#' -> {
                                                    playFeedback('#')
                                                    onDigitClick(';')
                                                }
                                                in '2'..'9' -> {
                                                    val digit = key.digit - '0'
                                                    val assigned = speedDials[digit]
                                                    if (input.isNotEmpty()) {
                                                        playFeedback(key.digit)
                                                        onDigitClick(key.digit)
                                                    } else if (assigned != null && assigned.phoneNumber.isNotBlank()) {
                                                        playFeedback(key.digit)
                                                        onCall(assigned.phoneNumber)
                                                    } else if (onAssignSpeedDial != null) {
                                                        playFeedback(key.digit)
                                                        assigningDigit = digit
                                                    }
                                                }
                                            }
                                        },
                                    ),
                                color = if (darkSurface) {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                },
                                border = myPhoneSubtleBorder(
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (darkSurface) 0.36f else 0.55f),
                                ),
                                shape = keyShape,
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = key.digit.toString(),
                                        style = TabularDialKeyStyle.copy(
                                            fontSize = if (isCompactHeight) 24.sp else 27.sp,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (key.digit == '1') {
                                        Icon(
                                            imageVector = Icons.Rounded.Voicemail,
                                            contentDescription = "Voicemail",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(13.dp),
                                        )
                                    } else if (key.letters.isNotEmpty()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Text(
                                                text = key.letters,
                                                style = DialKeySublabelStyle,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            if (speedDialEntry != null) {
                                                Text(
                                                    text = "•",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier
                                                        .semantics(mergeDescendants = true) {}
                                                        .testTag("dialpad_speed_dial_badge_${key.digit}"),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Green Google Phone Call button (also supports 2-tap redial when input is empty)
            val canTapCall = input.isNotBlank() || !lastOutgoingNumber.isNullOrBlank()
            val callBtnShape = RoundedCornerShape(32.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = callBtnShape,
                    color = if (canTapCall) CallAnswerGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    contentColor = if (canTapCall) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    modifier = Modifier
                        .width(128.dp)
                        .height(callButtonHeight)
                        .clip(callBtnShape)
                        .testTag("dialpad_call_button")
                        .combinedClickable(
                            enabled = canTapCall,
                            onClick = {
                                if (input.isNotBlank()) {
                                    if (numberInspection?.requiresPremiumConfirmation == true) {
                                        pendingPremiumCallNumber = Triple(
                                            input,
                                            numberInspection.warningReason ?: numberInspection.summaryText(),
                                            false,
                                        )
                                    } else {
                                        callTypedNumber(input, isPrivate = false)
                                    }
                                } else if (!lastOutgoingNumber.isNullOrBlank()) {
                                    onPopulateInput(lastOutgoingNumber)
                                }
                            },
                            onLongClick = {
                                if (input.isNotBlank() &&
                                    onDialPrivately != null &&
                                    !PhoneNumberNormalizer.isEmergencyNumber(input)
                                ) {
                                    DialpadHapticHelper.performLongPress(context, view, enabled = vibrateEnabled)
                                    if (numberInspection?.requiresPremiumConfirmation == true) {
                                        pendingPremiumCallNumber = Triple(
                                            input,
                                            numberInspection.warningReason ?: numberInspection.summaryText(),
                                            true,
                                        )
                                    } else {
                                        callTypedNumber(input, isPrivate = true)
                                    }
                                }
                            },
                        ),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = "Call")
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Call",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (input.isNotBlank()) {
                    FilledTonalIconButton(
                        onClick = { showDirectChatDialog = true },
                        shape = CircleShape,
                        modifier = Modifier
                            .size(callButtonHeight)
                            .testTag("dialpad_direct_chat_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Chat,
                            contentDescription = "Direct chat",
                        )
                    }
                }
                if (input.isNotBlank() &&
                    onRequestAutoRedial != null &&
                    !PhoneNumberNormalizer.isEmergencyNumber(input)
                ) {
                    FilledTonalIconButton(
                        onClick = { onRequestAutoRedial(input) },
                        shape = CircleShape,
                        modifier = Modifier
                            .size(callButtonHeight)
                            .testTag("dialpad_auto_redial_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneCallback,
                            contentDescription = "Auto-Redial",
                        )
                    }
                }
                if (onOpenHelplines != null) {
                    FilledTonalIconButton(
                        onClick = onOpenHelplines,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(callButtonHeight)
                            .testTag("dialpad_helplines_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SupportAgent,
                            contentDescription = "Helplines & IVR",
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }

    if (showDirectChatDialog && input.isNotBlank()) {
        val matchedContact = contacts.firstOrNull { contact ->
            contact.phones.any { phone ->
                PhoneNumberNormalizer.numbersMatch(phone.number, input, defaultCountryIso)
            }
        }
        DirectChatChooserDialog(
            rawNumber = input,
            defaultCountryIso = defaultCountryIso,
            onDismiss = { showDirectChatDialog = false },
            onSelectPlatform = { platform, number ->
                if (onLaunchDirectChat != null) {
                    onLaunchDirectChat(platform, number)
                } else {
                    DirectChatHelper.launchDirectChat(context, number, platform, defaultCountryIso)
                }
            },
            onSelectPlatformWithMessage = onLaunchDirectChatWithMessage,
            onPayNumber = onPayNumber?.let { cb ->
                { num -> cb(num, matchedContact?.displayName?.takeIf { it.isNotBlank() }) }
            },
            payeeName = matchedContact?.displayName?.takeIf { it.isNotBlank() },
            noteOrVpaHint = matchedContact?.notes?.takeIf { it.isNotBlank() },
        )
    }

    pendingPremiumCallNumber?.let { (numberToCall, warningMsg, isPrivate) ->
        AlertDialog(
            onDismissRequest = { pendingPremiumCallNumber = null },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            title = { Text("Premium / Wangiri prefix warning") },
            text = {
                Text(
                    text = warningMsg,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("dialpad_premium_warning_dialog"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingPremiumCallNumber = null
                        if (isPrivate && onDialPrivately != null) {
                            onDialPrivately(numberToCall)
                        } else {
                            onCall(numberToCall)
                        }
                    },
                    modifier = Modifier.testTag("dialpad_premium_call_anyway"),
                ) {
                    Text(
                        if (isPrivate) "Dial privately anyway" else "Call anyway",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingPremiumCallNumber = null },
                    modifier = Modifier.testTag("dialpad_premium_cancel"),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    pendingWrongNumber?.let { (typedNumber, suggestion, isPrivate) ->
        fun dial(number: String) {
            pendingWrongNumber = null
            if (isPrivate && onDialPrivately != null) onDialPrivately(number) else onCall(number)
        }
        WrongNumberDialog(
            typedNumber = typedNumber,
            suggestion = suggestion,
            onCallSuggestion = { dial(suggestion.contactNumber) },
            onCallTyped = { dial(typedNumber) },
            onDismiss = { pendingWrongNumber = null },
        )
    }

    if (showMultiClipPicker && parsedClips.size >= 2) {
        ClipboardMultiNumberPickerDialog(
            candidates = parsedClips,
            onDismiss = { showMultiClipPicker = false },
            onFillDialpad = { number -> onPopulateInput(number) },
            onCall = { number -> onCall(number) },
            onCallLater = onScheduleCallback,
        )
    }

    if (showSpeedDialDirectory) {
        SpeedDialDirectoryDialog(
            speedDials = speedDials,
            canEdit = onAssignSpeedDial != null,
            onDismiss = { showSpeedDialDirectory = false },
            onCall = { number ->
                showSpeedDialDirectory = false
                onCall(number)
            },
            onEditSlot = { digit ->
                showSpeedDialDirectory = false
                assigningDigit = digit
            },
        )
    }

    assigningDigit?.let { digit ->
        SpeedDialAssignDialog(
            digit = digit,
            existing = speedDials[digit],
            contacts = contacts,
            onDismiss = { assigningDigit = null },
            onSave = { number, label ->
                onAssignSpeedDial?.invoke(digit, number, label)
                assigningDigit = null
            },
            onClear = {
                onClearSpeedDial?.invoke(digit)
                assigningDigit = null
            },
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SpeedDialDirectoryDialog(
    speedDials: Map<Int, SpeedDialEntry>,
    canEdit: Boolean,
    onDismiss: () -> Unit,
    onCall: (String) -> Unit,
    onEditSlot: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("speed_dial_directory_dialog"),
        title = { Text("Speed dials (2–9)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (digit in 2..9) {
                    val entry = speedDials[digit]?.takeIf { it.phoneNumber.isNotBlank() }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (entry != null) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = entry != null || canEdit) {
                                if (entry != null) {
                                    onCall(entry.phoneNumber)
                                } else if (canEdit) {
                                    onEditSlot(digit)
                                }
                            }
                            .testTag("speed_dial_dir_slot_$digit"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (entry != null) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = digit.toString(),
                                    style = MaterialTheme.typography.labelLarge.withPhoneNumerals(),
                                    fontWeight = FontWeight.Bold,
                                    color = if (entry != null) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                if (entry != null) {
                                    val nameText = entry.displayLabel.trim()
                                        .ifEmpty { PhoneDisplayFormatter.formatNumberForDisplay(entry.phoneNumber) }
                                    Text(
                                        text = nameText,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = PhoneDisplayFormatter.formatNumberForDisplay(entry.phoneNumber),
                                        style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else {
                                    Text(
                                        text = if (canEdit) "Tap to assign" else "Not assigned",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (entry != null) {
                                if (canEdit) {
                                    IconButton(
                                        onClick = { onEditSlot(digit) },
                                        modifier = Modifier.testTag("speed_dial_dir_edit_$digit"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Edit speed dial $digit",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onCall(entry.phoneNumber) },
                                    modifier = Modifier.testTag("speed_dial_dir_call_$digit"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Call,
                                        contentDescription = "Call speed dial $digit",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@Composable
internal fun SpeedDialAssignDialog(
    digit: Int,
    existing: SpeedDialEntry?,
    contacts: List<PhoneContact> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (phoneNumber: String, displayLabel: String) -> Unit,
    onClear: () -> Unit,
) {
    var phoneNumber by remember(digit, existing) { mutableStateOf(existing?.phoneNumber.orEmpty()) }
    var displayLabel by remember(digit, existing) { mutableStateOf(existing?.displayLabel.orEmpty()) }
    var showContactPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Speed dial $digit") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("speed_dial_assign_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("Phone number") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.withPhoneNumerals(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("speed_dial_number_input"),
                )
                OutlinedTextField(
                    value = displayLabel,
                    onValueChange = { displayLabel = it },
                    label = { Text("Label (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("speed_dial_label_input"),
                )
                OutlinedButton(
                    onClick = { showContactPicker = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("speed_dial_select_contact_button"),
                ) {
                    Icon(Icons.Rounded.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Select from contacts")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(phoneNumber.trim(), displayLabel.trim()) },
                enabled = phoneNumber.isNotBlank(),
                modifier = Modifier.testTag("speed_dial_save_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (existing != null) {
                    TextButton(
                        onClick = onClear,
                        modifier = Modifier.testTag("speed_dial_clear_button"),
                    ) {
                        Text("Clear")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )

    if (showContactPicker) {
        SpeedDialContactPickerDialog(
            contacts = contacts,
            onSelectNumber = { chosenNumber, chosenLabel ->
                phoneNumber = chosenNumber
                displayLabel = chosenLabel
                showContactPicker = false
            },
            onDismiss = { showContactPicker = false },
        )
    }
}

@Composable
internal fun SpeedDialContactPickerDialog(
    contacts: List<PhoneContact>,
    onSelectNumber: (phoneNumber: String, displayLabel: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var multiNumberContact by remember { mutableStateOf<PhoneContact?>(null) }

    val filteredContacts = remember(contacts, searchQuery) {
        val q = searchQuery.trim()
        val qDigits = q.filter { it.isDigit() }
        contacts.filter { contact ->
            val callablePhones = contact.phones.filter { it.number.isNotBlank() }
            if (callablePhones.isEmpty()) return@filter false
            if (q.isEmpty()) return@filter true
            contact.displayName.contains(q, ignoreCase = true) ||
                callablePhones.any { phone ->
                    phone.number.contains(q, ignoreCase = true) ||
                        (qDigits.isNotEmpty() && phone.number.filter { it.isDigit() }.contains(qDigits))
                }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Select contact") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("speed_dial_contact_picker_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search contacts") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("speed_dial_contact_search_input"),
                )
                if (filteredContacts.isEmpty()) {
                    Text(
                        text = if (contacts.isEmpty()) "No contacts available" else "No matching contacts",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                    ) {
                        items(filteredContacts, key = { it.id }) { contact ->
                            val callablePhones = contact.phones.filter { it.number.isNotBlank() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("speed_dial_picker_contact_${contact.id}")
                                    .clickable {
                                        if (callablePhones.size <= 1) {
                                            val chosen = callablePhones.firstOrNull()?.number ?: contact.primaryNumber
                                            if (chosen.isNotBlank()) {
                                                onSelectNumber(chosen, contact.displayName)
                                            }
                                        } else {
                                            multiNumberContact = contact
                                        }
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ContactAvatar(
                                    displayName = contact.displayName,
                                    number = contact.primaryNumber,
                                    size = 36.dp,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = contact.displayName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (callablePhones.size > 1) {
                                            "${callablePhones.size} numbers"
                                        } else {
                                            PhoneDisplayFormatter.formatNumberForDisplay(contact.primaryNumber)
                                        },
                                        style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("speed_dial_contact_picker_cancel_button"),
            ) {
                Text("Cancel")
            }
        },
    )

    multiNumberContact?.let { contact ->
        val callablePhones = contact.phones.filter { it.number.isNotBlank() }
        AlertDialog(
            onDismissRequest = { multiNumberContact = null },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text("Choose number for ${contact.displayName}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("speed_dial_contact_number_dialog"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    callablePhones.forEachIndexed { index, phone ->
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(14.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .testTag("speed_dial_picker_phone_${contact.id}_$index")
                                .clickable {
                                    multiNumberContact = null
                                    onSelectNumber(phone.number, contact.displayName)
                                },
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = PhoneDisplayFormatter.formatNumberForDisplay(phone.number),
                                    style = MaterialTheme.typography.bodyLarge.withPhoneNumerals(),
                                )
                                Text(
                                    text = phone.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { multiNumberContact = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

/** Font scaling capped at 130% for fixed-size controls such as dial keys. */
@Composable
internal fun rememberCappedFontDensity(maxFontScale: Float = 1.3f): Density {
    val current = LocalDensity.current
    return remember(current, maxFontScale) {
        if (current.fontScale <= maxFontScale) current else Density(current.density, maxFontScale)
    }
}
