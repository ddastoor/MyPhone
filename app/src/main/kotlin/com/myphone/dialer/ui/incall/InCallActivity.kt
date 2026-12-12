package com.myphone.dialer.ui.incall

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.telecom.Call
import android.telecom.TelecomManager
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calendar.CalendarFreeSlotResolver
import com.myphone.dialer.domain.calllog.CallContextSummarizer
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.UnansweredCallNoteDispatcher
import com.myphone.dialer.domain.telecom.UnansweredCallNoteFormatter
import com.myphone.dialer.domain.telecom.VoiceMessageSender
import com.myphone.dialer.telecom.VoiceNoteRecorderController
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CallbackReminderScheduler
import com.myphone.dialer.telecom.UnansweredOutgoingNotePrompt
import com.myphone.dialer.ui.theme.MyPhoneTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myphone.dialer.system.runCatchingLogged

class InCallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.light(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT,
            ),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.decorView.isForceDarkAllowed = false
        }
        window.setBackgroundDrawable(ColorDrawable(AndroidColor.WHITE))

        val app = application as MyPhoneApplication

        setContent {
            val settings by app.container.settingsRepository.settingsFlow.collectAsStateWithLifecycle()
            val callState by CallManager.uiState.collectAsStateWithLifecycle()
            val scheduledHangUp by com.myphone.dialer.telecom.CallConvenienceTimers.scheduledHangUp
                .collectAsStateWithLifecycle()
            val holdReminder by com.myphone.dialer.telecom.CallConvenienceTimers.holdReminder
                .collectAsStateWithLifecycle()
            val rawUnansweredPrompt by CallManager.unansweredOutgoingNotePrompt.collectAsStateWithLifecycle()
            val activeUnansweredPrompt = rawUnansweredPrompt?.takeIf {
                settings.unansweredCallSendNoteEnabled && !settings.guestDialerModeEnabled
            }
            val allShortcuts by app.container.ivrShortcutsRepository.shortcutsFlow.collectAsStateWithLifecycle()
            val allNotes by app.container.callNotesRepository.notesFlow.collectAsStateWithLifecycle()
            val allCallLogs by app.container.callLogRepository.callLogsFlow.collectAsStateWithLifecycle()
            val contactTags by app.container.contactTagsRepository.tagsByPhoneKeyFlow.collectAsStateWithLifecycle()
            val allSnippets by app.container.quickSnippetsRepository.snippetsFlow.collectAsStateWithLifecycle()
            val allTalkingPoints by app.container.talkingPointsRepository.talkingPointsFlow.collectAsStateWithLifecycle()

            val primaryCall = callState.primaryCall
            val keyguardManager = remember { getSystemService(KeyguardManager::class.java) }
            val activityLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            var isKeyguardLocked by remember {
                mutableStateOf(keyguardManager?.isKeyguardLocked == true)
            }
            DisposableEffect(activityLifecycleOwner, keyguardManager) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        isKeyguardLocked = keyguardManager?.isKeyguardLocked == true
                    }
                }
                activityLifecycleOwner.lifecycle.addObserver(observer)
                val unlockReceiver = object : android.content.BroadcastReceiver() {
                    override fun onReceive(ctx: android.content.Context?, intent: Intent?) {
                        isKeyguardLocked = keyguardManager?.isKeyguardLocked == true
                    }
                }
                val filter = android.content.IntentFilter(Intent.ACTION_USER_PRESENT)
                runCatchingLogged {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        registerReceiver(unlockReceiver, filter, RECEIVER_NOT_EXPORTED)
                    } else {
                        @Suppress("DEPRECATION")
                        registerReceiver(unlockReceiver, filter)
                    }
                }
                onDispose {
                    activityLifecycleOwner.lifecycle.removeObserver(observer)
                    runCatchingLogged { unregisterReceiver(unlockReceiver) }
                }
            }
            val redactPrivateContext = settings.guestDialerModeEnabled || isKeyguardLocked
            var lastKnownCallMeta by remember { mutableStateOf<Triple<String, String, Long>?>(null) }
            LaunchedEffect(primaryCall?.id, primaryCall?.number, primaryCall?.addedAtMillis) {
                val p = primaryCall
                if (p != null && p.number.isNotBlank()) {
                    lastKnownCallMeta = Triple(p.id, p.number, p.addedAtMillis)
                }
            }
            val defaultIso = remember(settings.defaultCountryIsoOverride) {
                app.container.settingsRepository.resolveDefaultCountryIso()
            }
            val isVipCaller = remember(primaryCall?.number, contactTags, defaultIso) {
                val number = primaryCall?.number
                !number.isNullOrBlank() && app.container.contactTagsRepository.isVipNumber(number, defaultIso)
            }
            // Contact and calendar lookups hit providers and the database: keep them off the main
            // thread so the incoming-call screen draws at once. Keyed on the call and its number only.
            val matchedContact by produceState<PhoneContact?>(null, primaryCall?.id, primaryCall?.number) {
                // A new caller (e.g. a waiting call becoming primary) must not show the last caller's
                // contact while the lookup runs.
                value = null
                val number = primaryCall?.number
                value = if (number.isNullOrBlank()) {
                    null
                } else {
                    withContext(Dispatchers.IO) {
                        runCatchingLogged {
                            app.container.contactsRepository.lookupContactByNumber(number)
                        }.getOrNull()
                    }
                }
            }
            val matchedContactId = remember(matchedContact) {
                matchedContact?.takeIf { !it.isLocalOnly }?.id
            }
            val resolvedCallContext = remember(
                primaryCall,
                matchedContact,
                allCallLogs,
                allNotes,
                defaultIso,
                callState.callContext,
                settings.showCalendarContextOnInCall,
            ) {
                val p = primaryCall ?: return@remember null
                val occasionLabel = callState.callContext?.occasionLabel
                    ?: ContactOccasionEvaluator.evaluateContact(matchedContact)?.label
                val summarized = CallContextSummarizer.summarize(
                    rawNumber = p.number,
                    callLogs = allCallLogs,
                    notes = allNotes,
                    defaultCountryIso = defaultIso,
                    excludeSessionKey = p.id,
                    excludeCallStartedAtMillis = p.addedAtMillis,
                    occasionLabel = occasionLabel,
                )
                val calCtx = if (settings.showCalendarContextOnInCall) {
                    callState.callContext?.calendarContext
                } else {
                    null
                }
                val addr = callState.callContext?.contactAddress
                if (summarized != null) {
                    val merged = summarized.copy(
                        calendarContext = if (settings.showCalendarContextOnInCall) {
                            summarized.calendarContext ?: calCtx
                        } else {
                            null
                        },
                        contactAddress = summarized.contactAddress ?: addr,
                        occasionLabel = summarized.occasionLabel ?: occasionLabel,
                    )
                    if (merged.hasContent) merged else null
                } else {
                    val base = callState.callContext?.let {
                        if (settings.showCalendarContextOnInCall) it else it.copy(calendarContext = null)
                    }
                    base?.takeIf { it.hasContent }
                }
            }
            val matchingShortcuts = remember(allShortcuts, primaryCall?.number, defaultIso) {
                val number = primaryCall?.number
                if (number.isNullOrBlank()) emptyList()
                else allShortcuts.filter {
                    PhoneNumberNormalizer.numbersMatch(it.phoneNumber, number, defaultIso)
                }
            }
            val currentSessionNote = remember(allNotes, primaryCall?.id) {
                val p = primaryCall ?: return@remember ""
                allNotes.firstOrNull { it.sessionKey == p.id }?.noteText.orEmpty()
            }
            val matchingTalkingPoints = remember(allTalkingPoints, primaryCall?.number, defaultIso) {
                val number = primaryCall?.number
                if (number.isNullOrBlank()) emptyList()
                else allTalkingPoints.filter {
                    PhoneNumberNormalizer.numbersMatch(it.phoneKey, number, defaultIso)
                }
            }
            val calendarSuggestions by produceState(
                initialValue = emptyList<com.myphone.dialer.domain.calendar.CalendarCallbackSuggestion>(),
                primaryCall?.id,
            ) {
                value = withContext(Dispatchers.IO) {
                    runCatchingLogged {
                        if (app.container.calendarRepository.hasReadCalendarPermission()) {
                            val events = app.container.calendarRepository.queryTodayAndUpcomingEvents()
                            CalendarFreeSlotResolver.resolveSuggestions(events)
                        } else {
                            emptyList()
                        }
                    }.getOrDefault(emptyList())
                }
            }

            var unansweredNotePhase by rememberSaveable(activeUnansweredPrompt?.sessionId) {
                mutableStateOf(UnansweredNoteFlowPhase.PILL_COUNTDOWN)
            }
            var unansweredNoteDraft by rememberSaveable(activeUnansweredPrompt?.sessionId) {
                mutableStateOf("")
            }
            var unansweredSendSms by rememberSaveable(activeUnansweredPrompt?.sessionId) {
                mutableStateOf(true)
            }
            var unansweredSendWhatsApp by rememberSaveable(activeUnansweredPrompt?.sessionId) {
                mutableStateOf(false)
            }
            var smsPermissionRequestedForNote by rememberSaveable(activeUnansweredPrompt?.sessionId) {
                mutableStateOf(false)
            }

            // Voice note: recorded in MyPhone and sent as the exact audio clip, with an SMS heads-up.
            val voiceRecorder = remember { VoiceNoteRecorderController.forVoiceMessages(applicationContext) }
            val isVoiceRecording by voiceRecorder.isRecordingFlow.collectAsStateWithLifecycle()
            val voiceRecordingSeconds by voiceRecorder.recordingSecondsFlow.collectAsStateWithLifecycle()
            val voicePlayingId by voiceRecorder.playingNoteIdFlow.collectAsStateWithLifecycle()
            var voiceLevel by remember { mutableStateOf(0f) }
            var voiceClipPath by rememberSaveable(activeUnansweredPrompt?.sessionId) { mutableStateOf<String?>(null) }
            var voiceClipSeconds by rememberSaveable(activeUnansweredPrompt?.sessionId) { mutableStateOf(0) }
            var voiceAudioRoute by rememberSaveable(activeUnansweredPrompt?.sessionId) {
                mutableStateOf(VoiceMessageSender.AudioRoute.NONE)
            }
            val whatsAppAvailable = remember { VoiceMessageSender.isWhatsAppInstalled(this@InCallActivity) }
            LaunchedEffect(isVoiceRecording) {
                while (isVoiceRecording) {
                    voiceLevel = (voiceRecorder.currentAmplitude() / VOICE_LEVEL_FULL_SCALE).coerceIn(0f, 1f)
                    kotlinx.coroutines.delay(100L)
                }
                voiceLevel = 0f
            }

            fun discardVoiceClip() {
                voiceRecorder.stopPlayback()
                voiceClipPath?.let { path -> runCatchingLogged { java.io.File(path).delete() } }
                voiceClipPath = null
                voiceClipSeconds = 0
            }

            /** Stops a recording in progress and throws it away. */
            fun abandonVoiceRecording() {
                if (voiceRecorder.isRecordingFlow.value) {
                    voiceRecorder.stopRecording()?.first?.let { runCatchingLogged { it.delete() } }
                }
            }

            fun onVoiceRecorded(path: String, seconds: Int) {
                voiceClipPath = path
                voiceClipSeconds = seconds
                voiceAudioRoute = if (whatsAppAvailable) {
                    VoiceMessageSender.AudioRoute.WHATSAPP
                } else {
                    VoiceMessageSender.AudioRoute.OTHER_APP
                }
                unansweredNotePhase = UnansweredNoteFlowPhase.EDIT_NOTE
            }

            fun startVoiceRecording(prompt: UnansweredOutgoingNotePrompt) {
                discardVoiceClip()
                val file = app.container.voiceNotesRepository.allocateOutputFile(prompt.number)
                val started = voiceRecorder.startRecording(
                    rawNumber = prompt.number,
                    outputFile = file,
                    callTimestampMillis = prompt.callStartedAtMillis,
                    onAutoCompleted = { _, path, seconds -> onVoiceRecorded(path, seconds) },
                )
                if (started) {
                    unansweredNotePhase = UnansweredNoteFlowPhase.RECORDING
                } else {
                    Toast.makeText(
                        this@InCallActivity,
                        "Couldn't start recording. Type your note or use voice typing.",
                        Toast.LENGTH_SHORT,
                    ).show()
                    unansweredNotePhase = UnansweredNoteFlowPhase.EDIT_NOTE
                }
            }

            fun stopVoiceRecording() {
                val recorded = voiceRecorder.stopRecording()
                if (recorded != null) {
                    onVoiceRecorded(recorded.first.absolutePath, recorded.second)
                } else {
                    Toast.makeText(this@InCallActivity, "Nothing was recorded", Toast.LENGTH_SHORT).show()
                    unansweredNotePhase = UnansweredNoteFlowPhase.EDIT_NOTE
                }
            }

            val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                val prompt = activeUnansweredPrompt
                when {
                    prompt == null -> Unit
                    granted -> startVoiceRecording(prompt)
                    else -> {
                        Toast.makeText(
                            this@InCallActivity,
                            "Microphone not allowed. Type your note instead.",
                            Toast.LENGTH_SHORT,
                        ).show()
                        unansweredNotePhase = UnansweredNoteFlowPhase.EDIT_NOTE
                    }
                }
            }

            fun requestVoiceRecording(prompt: UnansweredOutgoingNotePrompt) {
                val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
                    this@InCallActivity,
                    Manifest.permission.RECORD_AUDIO,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    startVoiceRecording(prompt)
                } else {
                    unansweredNotePhase = UnansweredNoteFlowPhase.DICTATING
                    recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            // After the screen is recreated mid-recording the recorder is gone: show the note editor.
            LaunchedEffect(unansweredNotePhase) {
                if (unansweredNotePhase == UnansweredNoteFlowPhase.RECORDING && !voiceRecorder.isRecordingFlow.value) {
                    unansweredNotePhase = UnansweredNoteFlowPhase.EDIT_NOTE
                }
            }
            DisposableEffect(voiceRecorder) {
                onDispose {
                    abandonVoiceRecording()
                    voiceRecorder.release()
                }
            }

            fun cancelUnansweredNoteFlow(keepVoiceClip: Boolean = false) {
                abandonVoiceRecording()
                if (keepVoiceClip) {
                    voiceRecorder.stopPlayback()
                    voiceClipPath = null
                } else {
                    discardVoiceClip()
                }
                CallManager.clearUnansweredOutgoingNotePrompt()
                if (!CallManager.uiState.value.hasActiveOrRingingCall) {
                    finish()
                }
            }

            fun dispatchVoiceMessage(prompt: UnansweredOutgoingNotePrompt, recorded: java.io.File) {
                val typed = unansweredNoteDraft.trim()
                val route = voiceAudioRoute
                val targetName = prompt.displayName?.takeIf { it.isNotBlank() } ?: prompt.number
                // The attachment is named "Voicemail for my call at <date time>.m4a".
                val clip = VoiceMessageSender.renameForSending(recorded, prompt.callStartedAtMillis)
                voiceClipPath = clip.absolutePath
                val caption = VoiceMessageSender.caption(typed, prompt.callStartedAtMillis)
                // Keep the clip in Voice Memos for this call (and so WhatsApp can still read it).
                runCatchingLogged {
                    app.container.voiceNotesRepository.saveVoiceNote(
                        rawNumber = prompt.number,
                        filePath = clip.absolutePath,
                        durationSeconds = voiceClipSeconds,
                        defaultCountryIso = defaultIso,
                        callTimestampMillis = prompt.callStartedAtMillis,
                    )
                    if (typed.isNotEmpty()) {
                        app.container.callNotesRepository.saveInCallNote(
                            sessionKey = prompt.sessionId,
                            rawNumber = prompt.number,
                            noteText = typed,
                            callTimestampMillis = prompt.callStartedAtMillis,
                        )
                    }
                    app.container.callLogRepository.requestRefresh()
                }
                val smsText = VoiceMessageSender.smsText(typed, route, prompt.callStartedAtMillis)
                val smsFeedback = if (unansweredSendSms && smsText.isNotBlank()) {
                    val smsResult = UnansweredCallNoteDispatcher.sendSmsSmart(
                        context = this@InCallActivity,
                        rawNumber = prompt.number,
                        fullMessage = smsText,
                        defaultCountryIso = defaultIso,
                        subscriptionId = prompt.subscriptionId,
                    )
                    when {
                        smsResult.sentDirectly -> "Sending SMS…"
                        smsResult.openedComposerFallback -> "SMS composer opened"
                        else -> "Could not send SMS"
                    }
                } else {
                    null
                }
                var waitingForRecordingStep = false
                val audioFeedback = when (route) {
                    // WhatsApp drops captions on audio, so the "Voicemail for my call at <date time>" text
                    // goes first as its own message (you tap Send), then the recording (step 2).
                    VoiceMessageSender.AudioRoute.WHATSAPP -> when {
                        UnansweredCallNoteDispatcher.launchWhatsAppPrefilled(
                            context = this@InCallActivity,
                            rawNumber = prompt.number,
                            fullMessage = caption,
                            defaultCountryIso = defaultIso,
                        ) -> {
                            SendVoicemailAudioActivity.postNotification(
                                context = this@InCallActivity,
                                audioFile = clip,
                                number = prompt.number,
                                countryIso = defaultIso,
                                recipientLabel = targetName,
                            )
                            waitingForRecordingStep = true
                            "Step 1 of 2: tap Send in WhatsApp"
                        }
                        VoiceMessageSender.openWhatsAppWithAudio(
                            context = this@InCallActivity,
                            rawNumber = prompt.number,
                            audioFile = clip,
                            defaultCountryIso = defaultIso,
                        ) -> "Voice note ready in WhatsApp, tap Send"
                        else -> "WhatsApp unavailable"
                    }
                    VoiceMessageSender.AudioRoute.OTHER_APP ->
                        if (VoiceMessageSender.shareAudio(this@InCallActivity, clip, targetName, caption)) null else "No app to share with"
                    VoiceMessageSender.AudioRoute.NONE -> "Voice note saved"
                }
                val toastText = listOfNotNull(smsFeedback, audioFeedback).joinToString(" · ")
                if (toastText.isNotEmpty()) {
                    Toast.makeText(this@InCallActivity, "$toastText ($targetName)", Toast.LENGTH_SHORT).show()
                }
                if (waitingForRecordingStep) {
                    unansweredNotePhase = UnansweredNoteFlowPhase.WHATSAPP_RECORDING_STEP
                } else {
                    cancelUnansweredNoteFlow(keepVoiceClip = true)
                }
            }

            fun dispatchUnansweredNote(prompt: UnansweredOutgoingNotePrompt) {
                val voiceClip = voiceClipPath?.let { java.io.File(it) }?.takeIf { it.exists() && it.length() > 0L }
                if (voiceClip != null) {
                    dispatchVoiceMessage(prompt, voiceClip)
                    return
                }
                val trimmedBody = unansweredNoteDraft.trim()
                if (trimmedBody.isEmpty() || (!unansweredSendSms && !unansweredSendWhatsApp)) {
                    cancelUnansweredNoteFlow()
                    return
                }
                val fullMessage = UnansweredCallNoteFormatter.formatOutgoingNote(
                    noteBody = trimmedBody,
                    callStartedAtMillis = prompt.callStartedAtMillis,
                )
                var smsSentDirectly = false
                var smsParts = 0
                var smsOpenedComposer = false
                if (unansweredSendSms) {
                    val smsResult = UnansweredCallNoteDispatcher.sendSmsSmart(
                        context = this@InCallActivity,
                        rawNumber = prompt.number,
                        fullMessage = fullMessage,
                        defaultCountryIso = defaultIso,
                        subscriptionId = prompt.subscriptionId,
                    )
                    smsSentDirectly = smsResult.sentDirectly
                    smsParts = smsResult.partsSent
                    smsOpenedComposer = smsResult.openedComposerFallback
                }

                // Log note cleanly in MyPhone's Call Notes for this call
                runCatchingLogged {
                    app.container.callNotesRepository.saveInCallNote(
                        sessionKey = prompt.sessionId,
                        rawNumber = prompt.number,
                        noteText = trimmedBody,
                        callTimestampMillis = prompt.callStartedAtMillis,
                    )
                    app.container.callLogRepository.requestRefresh()
                }

                var whatsAppOpened = false
                if (unansweredSendWhatsApp) {
                    whatsAppOpened = UnansweredCallNoteDispatcher.launchWhatsAppPrefilled(
                        context = this@InCallActivity,
                        rawNumber = prompt.number,
                        fullMessage = fullMessage,
                        defaultCountryIso = defaultIso,
                    )
                }

                val targetName = prompt.displayName?.takeIf { it.isNotBlank() } ?: prompt.number
                val smsFeedback = when {
                    !unansweredSendSms -> null
                    // "Sending": Android confirms delivery later; a failure posts a "tap to send" notification.
                    smsSentDirectly && smsParts > 1 -> "Sending SMS ($smsParts parts)…"
                    smsSentDirectly -> "Sending SMS…"
                    smsOpenedComposer -> "SMS composer opened"
                    else -> "Could not send SMS"
                }
                val waFeedback = when {
                    !unansweredSendWhatsApp -> null
                    whatsAppOpened -> "WhatsApp pre-filled"
                    else -> "WhatsApp unavailable"
                }
                val toastText = listOfNotNull(smsFeedback, waFeedback)
                    .joinToString(" · ")
                    .let { if (it.isNotEmpty()) "$it ($targetName)" else "Note saved" }
                Toast.makeText(this@InCallActivity, toastText, Toast.LENGTH_SHORT).show()
                cancelUnansweredNoteFlow()
            }

            val voiceDictationLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult(),
            ) { result ->
                val spoken = WorkspaceActionsHelper.extractDictatedText(result.data)
                if (!spoken.isNullOrBlank()) {
                    // Replace current draft on initial dictation or Re-dictate
                    unansweredNoteDraft = spoken
                }
                unansweredNotePhase = UnansweredNoteFlowPhase.EDIT_NOTE
            }

            val sendSmsPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { _ ->
                activeUnansweredPrompt?.let { dispatchUnansweredNote(it) } ?: cancelUnansweredNoteFlow()
            }

            val activityScope = rememberCoroutineScope()

            fun launchVoiceDictationForPrompt(prompt: UnansweredOutgoingNotePrompt) {
                val targetName = prompt.displayName?.takeIf { it.isNotBlank() } ?: prompt.number
                unansweredNotePhase = UnansweredNoteFlowPhase.DICTATING
                val speechIntent = WorkspaceActionsHelper.buildDictateNoteIntent(
                    prompt = "Dictate note for $targetName",
                    languageTag = settings.voiceDictationLanguageTag,
                )
                val launched = runCatchingLogged {
                    voiceDictationLauncher.launch(speechIntent)
                    true
                }.getOrDefault(false)
                if (!launched) {
                    Toast.makeText(
                        this@InCallActivity,
                        "Voice typing unavailable — type your note",
                        Toast.LENGTH_SHORT,
                    ).show()
                    unansweredNotePhase = UnansweredNoteFlowPhase.EDIT_NOTE
                }
            }

            LaunchedEffect(callState.hasActiveOrRingingCall, activeUnansweredPrompt) {
                if (!callState.hasActiveOrRingingCall && activeUnansweredPrompt == null) {
                    // Telecom reports "disconnected" a moment before the call is removed and the
                    // "no answer" prompt is published: wait briefly so the screen doesn't close just
                    // before the prompt would appear. A change to either key cancels this wait.
                    kotlinx.coroutines.delay(CALL_END_GRACE_MILLIS)
                    finish()
                }
            }

            // Back on the incoming-call screen does nothing (like the stock dialer): it must not hide
            // a ringing call.
            val primaryIsRinging = primaryCall?.state == Call.STATE_RINGING ||
                primaryCall?.state == Call.STATE_SIMULATED_RINGING
            BackHandler(enabled = primaryIsRinging) { }

            // Feature #5: Keep Screen Awake automatically when In-Call keypad is open or call is on Hold
            val shouldKeepScreenAwake = settings.keepScreenAwakeOnKeypadOrHold &&
                (callState.isInCallKeypadOpen || primaryCall?.state == Call.STATE_HOLDING)
            DisposableEffect(shouldKeepScreenAwake) {
                if (shouldKeepScreenAwake) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            MyPhoneTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                if (!callState.hasActiveOrRingingCall && activeUnansweredPrompt != null) {
                    UnansweredCallNoteOverlay(
                        prompt = activeUnansweredPrompt,
                        phase = unansweredNotePhase,
                        draftText = unansweredNoteDraft,
                        sendSms = unansweredSendSms,
                        sendWhatsApp = unansweredSendWhatsApp,
                        defaultCountryIso = defaultIso,
                        onDraftTextChange = { unansweredNoteDraft = it },
                        onSendSmsChange = { unansweredSendSms = it },
                        onSendWhatsAppChange = { unansweredSendWhatsApp = it },
                        onTapSendNotePill = {
                            if (keyguardManager?.isKeyguardLocked == true) {
                                unansweredNotePhase = UnansweredNoteFlowPhase.DICTATING
                                keyguardManager.requestDismissKeyguard(
                                    this@InCallActivity,
                                    object : KeyguardManager.KeyguardDismissCallback() {
                                        override fun onDismissSucceeded() {
                                            isKeyguardLocked = false
                                            requestVoiceRecording(activeUnansweredPrompt)
                                        }

                                        override fun onDismissCancelled() {
                                            cancelUnansweredNoteFlow()
                                        }

                                        override fun onDismissError() {
                                            cancelUnansweredNoteFlow()
                                        }
                                    },
                                )
                            } else {
                                requestVoiceRecording(activeUnansweredPrompt)
                            }
                        },
                        onRedictate = { launchVoiceDictationForPrompt(activeUnansweredPrompt) },
                        onProceedToChannels = {
                            if (unansweredNoteDraft.trim().isNotEmpty() || voiceClipPath != null) {
                                unansweredNotePhase = UnansweredNoteFlowPhase.CHOOSE_CHANNEL
                            }
                        },
                        onBackToEdit = {
                            unansweredNotePhase = UnansweredNoteFlowPhase.EDIT_NOTE
                        },
                        onConfirmSend = {
                            if (unansweredSendSms &&
                                !UnansweredCallNoteDispatcher.hasSendSmsPermission(this@InCallActivity) &&
                                !smsPermissionRequestedForNote
                            ) {
                                smsPermissionRequestedForNote = true
                                sendSmsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                            } else {
                                dispatchUnansweredNote(activeUnansweredPrompt)
                            }
                        },
                        onCancelAll = { cancelUnansweredNoteFlow() },
                        voiceDictationLanguageTag = settings.voiceDictationLanguageTag,
                        onSelectVoiceDictationLanguage = { newTag ->
                            activityScope.launch {
                                app.container.settingsRepository.setVoiceDictationLanguageTag(newTag)
                            }
                        },
                        voiceMessage = voiceClipPath?.let {
                            VoiceMessageDraft(
                                durationSeconds = voiceClipSeconds,
                                isPlaying = voicePlayingId == VOICE_CLIP_PLAYBACK_ID,
                            )
                        },
                        recordingSeconds = voiceRecordingSeconds,
                        recordingLevel = voiceLevel,
                        maxRecordingSeconds = VoiceNoteRecorderController.VOICE_MESSAGE_MAX_SECONDS,
                        audioRoute = voiceAudioRoute,
                        whatsAppAvailable = whatsAppAvailable,
                        onAudioRouteChange = { voiceAudioRoute = it },
                        onStopRecording = { stopVoiceRecording() },
                        onTypeInstead = {
                            abandonVoiceRecording()
                            discardVoiceClip()
                            unansweredNotePhase = UnansweredNoteFlowPhase.EDIT_NOTE
                        },
                        onTogglePlayVoiceMessage = {
                            voiceClipPath?.let { voiceRecorder.togglePlayback(VOICE_CLIP_PLAYBACK_ID, it) }
                        },
                        onReRecordVoiceMessage = { requestVoiceRecording(activeUnansweredPrompt) },
                        onDeleteVoiceMessage = { discardVoiceClip() },
                        onSendRecordingInWhatsApp = {
                            SendVoicemailAudioActivity.cancelNotification(this@InCallActivity)
                            val clip = voiceClipPath?.let { java.io.File(it) }
                            val opened = clip != null && VoiceMessageSender.openWhatsAppWithAudio(
                                context = this@InCallActivity,
                                rawNumber = activeUnansweredPrompt.number,
                                audioFile = clip,
                                defaultCountryIso = defaultIso,
                            )
                            if (!opened) {
                                Toast.makeText(
                                    this@InCallActivity,
                                    "Couldn't open WhatsApp. The recording is in Voice Memos.",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            cancelUnansweredNoteFlow(keepVoiceClip = true)
                        },
                        onFinishVoiceMessage = { cancelUnansweredNoteFlow(keepVoiceClip = true) },
                    )
                } else {
                InCallScreen(
                    // The next meeting's title is private: hidden on the lock screen and in Guest mode.
                    state = if (redactPrivateContext) callState.copy(nextMeetingWarning = null) else callState,
                    quickResponses = settings.quickResponses,
                    onAnswer = { CallManager.answerPrimaryCall() },
                    onDecline = { message -> CallManager.rejectPrimaryCall(message) },
                    onHangUp = { CallManager.disconnectPrimaryCall() },
                    onToggleMute = { CallManager.toggleMute() },
                    onSelectAudioRoute = { route -> CallManager.setAudioRoute(route) },
                    onToggleHold = { CallManager.toggleHoldPrimaryCall() },
                    onSwapCalls = { CallManager.swapCalls() },
                    onMergeCalls = { CallManager.mergeCalls() },
                    onAddCall = {
                        val intent = Intent(this@InCallActivity, MainActivity::class.java).apply {
                            action = MainActivity.ACTION_OPEN_DIALPAD
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        startActivity(intent)
                    },
                    onPlayDtmf = { digit -> CallManager.playDtmf(digit) },
                    onSendDtmfSequence = { seq -> CallManager.sendDtmfSequence(seq) },
                    onContinuePostDial = { proceed -> CallManager.continuePostDial(proceed) },
                    onKeypadVisibilityChanged = { open -> CallManager.setKeypadOpen(open) },
                    onSelectSimAccount = { idx, setDefault ->
                        CallManager.selectSimAccount(idx, setDefault)
                    },
                    onCancelSimSelection = { CallManager.cancelSimSelection() },
                    ivrShortcuts = if (redactPrivateContext) emptyList() else matchingShortcuts,
                    currentNote = if (redactPrivateContext) "" else currentSessionNote,
                    isPrivateContextRedacted = redactPrivateContext,
                    onSaveNote = { text ->
                        if (redactPrivateContext) return@InCallScreen
                        val p = primaryCall
                        val sessionKey = p?.id ?: lastKnownCallMeta?.first ?: return@InCallScreen
                        val number = p?.number?.takeIf { it.isNotBlank() }
                            ?: lastKnownCallMeta?.second
                            ?: return@InCallScreen
                        val startedAt = p?.addedAtMillis ?: lastKnownCallMeta?.third ?: System.currentTimeMillis()
                        app.container.callNotesRepository.saveInCallNote(
                            sessionKey = sessionKey,
                            rawNumber = number,
                            noteText = text,
                            callTimestampMillis = startedAt,
                        )
                        // Re-reading the call log is slow: keep it off the main thread while typing.
                        activityScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            app.container.callLogRepository.requestRefresh()
                        }
                    },
                    callContext = if (redactPrivateContext) null else resolvedCallContext,
                    defaultCountryIso = defaultIso,
                    contactId = matchedContactId,
                    isDeliveryPassActive = settings.isDeliveryPassActive(),
                    isVipCaller = isVipCaller,
                    scheduledHangUpAtMillis = scheduledHangUp
                        ?.takeIf { it.callId == primaryCall?.id }
                        ?.endAtMillis,
                    onScheduleHangUp = { minutes ->
                        primaryCall?.id?.let { callId ->
                            com.myphone.dialer.telecom.CallConvenienceTimers.scheduleHangUp(
                                context = this@InCallActivity,
                                callId = callId,
                                minutes = minutes,
                            )
                        }
                    },
                    onCancelScheduledHangUp = { com.myphone.dialer.telecom.CallConvenienceTimers.cancelHangUp() },
                    holdReminder = holdReminder,
                    onDismissHoldReminder = { com.myphone.dialer.telecom.CallConvenienceTimers.dismissHoldReminder() },
                    lowBatteryHelperEnabled = settings.lowBatteryCallHelperEnabled && !redactPrivateContext,
                    onSendLowBatteryText = { number, message ->
                        val sent = com.myphone.dialer.domain.telecom.PreCallContextHelper.sendDirectSms(
                            context = this@InCallActivity,
                            rawNumber = number,
                            message = message,
                            defaultCountryIso = defaultIso,
                        )
                        if (sent) {
                            android.widget.Toast.makeText(this@InCallActivity, "Sending…", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            com.myphone.dialer.domain.telecom.PreCallContextHelper
                                .buildSmsIntent(number, message, defaultIso)
                                ?.let { intent ->
                                    runCatchingLogged {
                                        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                        }
                    },
                    onStartTimer = { minutes ->
                        val p = primaryCall
                        val label = p?.displayName?.takeIf { it.isNotBlank() } ?: p?.number.orEmpty()
                        WorkspaceActionsHelper.launchCallTimer(
                            context = this@InCallActivity,
                            minutes = minutes,
                            callerLabel = label,
                        )
                    },
                    onNavigateToAddress = { address ->
                        WorkspaceActionsHelper.launchMapsNavigation(
                            context = this@InCallActivity,
                            address = address,
                        )
                    },
                    onDeclineViaWhatsApp = { message ->
                        val number = primaryCall?.number.orEmpty()
                        CallManager.rejectPrimaryCall(null)
                        if (number.isNotBlank()) {
                            DirectChatHelper.launchWhatsAppWithMessage(
                                context = this@InCallActivity,
                                rawNumber = number,
                                message = message,
                                defaultCountryIso = defaultIso,
                            )
                        }
                    },
                    onDeclineAndRemind = { delayMinutes, message, viaWhatsApp ->
                        val number = primaryCall?.number.orEmpty()
                        val callerName = primaryCall?.displayName.orEmpty()
                        if (number.isNotBlank()) {
                            val remindAt = System.currentTimeMillis() + delayMinutes * 60_000L
                            val saved = app.container.callbackRemindersRepository.scheduleReminder(
                                phoneNumber = number,
                                displayName = callerName,
                                noteText = "Promised callback (${delayMinutes}m)",
                                remindAtMillis = remindAt,
                                defaultCountryIso = defaultIso,
                            )
                            if (saved != null) {
                                CallbackReminderScheduler.schedule(this@InCallActivity, saved)
                            }
                        }
                        if (viaWhatsApp) {
                            CallManager.rejectPrimaryCall(null)
                            if (number.isNotBlank()) {
                                DirectChatHelper.launchWhatsAppWithMessage(
                                    context = this@InCallActivity,
                                    rawNumber = number,
                                    message = message,
                                    defaultCountryIso = defaultIso,
                                )
                            }
                        } else {
                            CallManager.rejectPrimaryCall(message)
                        }
                    },
                    onDeclineAndRemindAt = { remindAtMillis, message, viaWhatsApp ->
                        val number = primaryCall?.number.orEmpty()
                        val callerName = primaryCall?.displayName.orEmpty()
                        if (number.isNotBlank()) {
                            val saved = app.container.callbackRemindersRepository.scheduleReminder(
                                phoneNumber = number,
                                displayName = callerName,
                                noteText = "Callback when free",
                                remindAtMillis = remindAtMillis,
                                defaultCountryIso = defaultIso,
                            )
                            if (saved != null) {
                                CallbackReminderScheduler.schedule(this@InCallActivity, saved)
                            }
                        }
                        if (viaWhatsApp) {
                            CallManager.rejectPrimaryCall(null)
                            if (number.isNotBlank()) {
                                DirectChatHelper.launchWhatsAppWithMessage(
                                    context = this@InCallActivity,
                                    rawNumber = number,
                                    message = message,
                                    defaultCountryIso = defaultIso,
                                )
                            }
                        } else {
                            CallManager.rejectPrimaryCall(message)
                        }
                    },
                    onDeclineAndAddCalendar = { delayMinutes, message, viaWhatsApp ->
                        val number = primaryCall?.number.orEmpty()
                        val callerName = primaryCall?.displayName.orEmpty()
                        val remindAt = System.currentTimeMillis() + delayMinutes * 60_000L
                        val noteText = "Promised callback (${delayMinutes}m)"
                        if (viaWhatsApp) {
                            CallManager.rejectPrimaryCall(null)
                            if (number.isNotBlank()) {
                                DirectChatHelper.launchWhatsAppWithMessage(
                                    context = this@InCallActivity,
                                    rawNumber = number,
                                    message = message,
                                    defaultCountryIso = defaultIso,
                                )
                            }
                        } else {
                            CallManager.rejectPrimaryCall(message)
                        }
                        if (number.isNotBlank() && !settings.guestDialerModeEnabled) {
                            val isLocked = keyguardManager?.isKeyguardLocked == true
                            val launchedCalendar = if (!isLocked) {
                                com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                                    context = this@InCallActivity,
                                    phoneNumber = number,
                                    displayName = callerName,
                                    noteText = noteText,
                                    remindAtMillis = remindAt,
                                )
                            } else {
                                false
                            }
                            if (!launchedCalendar) {
                                val saved = app.container.callbackRemindersRepository.scheduleReminder(
                                    phoneNumber = number,
                                    displayName = callerName,
                                    noteText = noteText,
                                    remindAtMillis = remindAt,
                                    defaultCountryIso = defaultIso,
                                )
                                if (saved != null) {
                                    CallbackReminderScheduler.schedule(this@InCallActivity, saved)
                                }
                                android.widget.Toast.makeText(
                                    this@InCallActivity,
                                    if (isLocked) {
                                        "Screen locked — saved callback reminder in Phone"
                                    } else {
                                        "No Calendar app found — saved callback reminder in Phone"
                                    },
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                    onDeclineAndAddCalendarAt = { remindAtMillis, message, viaWhatsApp ->
                        val number = primaryCall?.number.orEmpty()
                        val callerName = primaryCall?.displayName.orEmpty()
                        val noteText = "Callback when free"
                        if (viaWhatsApp) {
                            CallManager.rejectPrimaryCall(null)
                            if (number.isNotBlank()) {
                                DirectChatHelper.launchWhatsAppWithMessage(
                                    context = this@InCallActivity,
                                    rawNumber = number,
                                    message = message,
                                    defaultCountryIso = defaultIso,
                                )
                            }
                        } else {
                            CallManager.rejectPrimaryCall(message)
                        }
                        if (number.isNotBlank() && !settings.guestDialerModeEnabled) {
                            val isLocked = keyguardManager?.isKeyguardLocked == true
                            val launchedCalendar = if (!isLocked) {
                                com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                                    context = this@InCallActivity,
                                    phoneNumber = number,
                                    displayName = callerName,
                                    noteText = noteText,
                                    remindAtMillis = remindAtMillis,
                                )
                            } else {
                                false
                            }
                            if (!launchedCalendar) {
                                val saved = app.container.callbackRemindersRepository.scheduleReminder(
                                    phoneNumber = number,
                                    displayName = callerName,
                                    noteText = noteText,
                                    remindAtMillis = remindAtMillis,
                                    defaultCountryIso = defaultIso,
                                )
                                if (saved != null) {
                                    CallbackReminderScheduler.schedule(this@InCallActivity, saved)
                                }
                                android.widget.Toast.makeText(
                                    this@InCallActivity,
                                    if (isLocked) {
                                        "Screen locked — saved callback reminder in Phone"
                                    } else {
                                        "No Calendar app found — saved callback reminder in Phone"
                                    },
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                    defaultReminderDestination = settings.defaultReminderDestination,
                    calendarCallbackSuggestions = if (redactPrivateContext) emptyList() else calendarSuggestions,
                    quickSnippets = if (redactPrivateContext) emptyList() else allSnippets,
                    talkingPoints = if (redactPrivateContext) emptyList() else matchingTalkingPoints,
                    onToggleTalkingPoint = { id, checked ->
                        if (!redactPrivateContext) {
                            app.container.talkingPointsRepository.setChecked(id, checked)
                        }
                    },
                    onAddTalkingPoint = { text ->
                        if (redactPrivateContext) return@InCallScreen
                        val number = primaryCall?.number.orEmpty()
                        if (number.isNotBlank()) {
                            app.container.talkingPointsRepository.addItem(
                                rawNumber = number,
                                text = text,
                                defaultCountryIso = defaultIso,
                            )
                        }
                    },
                    onScheduleNoteReminder = if (redactPrivateContext) {
                        null
                    } else {
                        { remindAtMillis, noteText ->
                            val number = primaryCall?.number.orEmpty()
                            val callerName = primaryCall?.displayName.orEmpty()
                            if (number.isNotBlank()) {
                                val saved = app.container.callbackRemindersRepository.scheduleReminder(
                                    phoneNumber = number,
                                    displayName = callerName,
                                    noteText = noteText.take(80),
                                    remindAtMillis = remindAtMillis,
                                    defaultCountryIso = defaultIso,
                                )
                                if (saved != null) {
                                    CallbackReminderScheduler.schedule(this@InCallActivity, saved)
                                }
                            }
                        }
                    },
                    onAddNoteReminderToCalendar = if (redactPrivateContext) {
                        null
                    } else {
                        { remindAtMillis, noteText ->
                            val number = primaryCall?.number.orEmpty()
                            val callerName = primaryCall?.displayName.orEmpty()
                            if (number.isNotBlank()) {
                                val launched = com.myphone.dialer.ui.components.CallbackPresetCalculator.launchCalendarReminder(
                                    context = this@InCallActivity,
                                    phoneNumber = number,
                                    displayName = callerName,
                                    noteText = noteText.take(80),
                                    remindAtMillis = remindAtMillis,
                                )
                                if (!launched) {
                                    val saved = app.container.callbackRemindersRepository.scheduleReminder(
                                        phoneNumber = number,
                                        displayName = callerName,
                                        noteText = noteText.take(80),
                                        remindAtMillis = remindAtMillis,
                                        defaultCountryIso = defaultIso,
                                    )
                                    if (saved != null) {
                                        CallbackReminderScheduler.schedule(this@InCallActivity, saved)
                                    }
                                    android.widget.Toast.makeText(
                                        this@InCallActivity,
                                        "No Calendar app found — saved as in-app reminder",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }
                    },
                    onLogNotePayment = if (redactPrivateContext) {
                        null
                    } else {
                        { amountText, currencySymbol, noteText ->
                            val number = primaryCall?.number.orEmpty()
                            val callerName = primaryCall?.displayName.orEmpty()
                            if (number.isNotBlank()) {
                                app.container.paymentLedgerRepository.addPayment(
                                    rawNumber = number,
                                    displayName = callerName,
                                    amountRaw = amountText,
                                    note = noteText,
                                    currencySymbol = currencySymbol,
                                    defaultCountryIso = defaultIso,
                                )
                            }
                        }
                    },
                    vibrateEnabled = settings.vibrateOnCallActions,
                    tonesEnabled = settings.dialpadTonesEnabled,
                    voiceDictationLanguageTag = settings.voiceDictationLanguageTag,
                )
                }
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            CallManager.clearUnansweredOutgoingNotePrompt()
            // The keypad closes with the screen; a stale "open" flag would keep the screen awake.
            CallManager.setKeypadOpen(false)
        }
        super.onDestroy()
    }

    @android.annotation.SuppressLint("MissingPermission")
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val state = CallManager.uiState.value.primaryCall?.state
        val isRinging = state == Call.STATE_RINGING || state == Call.STATE_SIMULATED_RINGING
        if (isRinging && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            CallManager.silenceUrgentRinger()
            try {
                @Suppress("DEPRECATION")
                getSystemService(TelecomManager::class.java)?.silenceRinger()
            } catch (_: SecurityException) {
                // Ignored on devices restricting silenceRinger
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

/** How long the call screen stays after the last call ends, so a "no answer" prompt can arrive. */
private const val CALL_END_GRACE_MILLIS = 900L

/** Player id for the voice note being reviewed (saved memos use their database ids, all positive). */
private const val VOICE_CLIP_PLAYBACK_ID = -42L

/** Microphone amplitude shown as a full level bar (normal speech peaks around here). */
private const val VOICE_LEVEL_FULL_SCALE = 12_000f
