package com.myphone.dialer.ui.incall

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
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calendar.CalendarFreeSlotResolver
import com.myphone.dialer.domain.calllog.CallContextSummarizer
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CallbackReminderScheduler
import com.myphone.dialer.ui.theme.MyPhoneTheme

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
            val settings by app.container.settingsRepository.settingsFlow.collectAsState()
            val callState by CallManager.uiState.collectAsState()
            val allShortcuts by app.container.ivrShortcutsRepository.shortcutsFlow.collectAsState()
            val allNotes by app.container.callNotesRepository.notesFlow.collectAsState()
            val allCallLogs by app.container.callLogRepository.callLogsFlow.collectAsState()
            val contactTags by app.container.contactTagsRepository.tagsByPhoneKeyFlow.collectAsState()
            val allSnippets by app.container.quickSnippetsRepository.snippetsFlow.collectAsState()
            val allTalkingPoints by app.container.talkingPointsRepository.talkingPointsFlow.collectAsState()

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
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        registerReceiver(unlockReceiver, filter, RECEIVER_NOT_EXPORTED)
                    } else {
                        @Suppress("DEPRECATION")
                        registerReceiver(unlockReceiver, filter)
                    }
                }
                onDispose {
                    activityLifecycleOwner.lifecycle.removeObserver(observer)
                    runCatching { unregisterReceiver(unlockReceiver) }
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
            val matchedContact = remember(primaryCall) {
                val p = primaryCall ?: return@remember null
                runCatching {
                    app.container.contactsRepository.lookupContactByNumber(p.number)
                }.getOrNull()
            }
            val matchedContactId = remember(matchedContact) {
                matchedContact?.takeIf { !it.isLocalOnly }?.id
            }
            val resolvedCallContext = remember(primaryCall, matchedContact, allCallLogs, allNotes, defaultIso, callState.callContext) {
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
                val calCtx = callState.callContext?.calendarContext
                val addr = callState.callContext?.contactAddress
                if (summarized != null) {
                    val merged = summarized.copy(
                        calendarContext = summarized.calendarContext ?: calCtx,
                        contactAddress = summarized.contactAddress ?: addr,
                        occasionLabel = summarized.occasionLabel ?: occasionLabel,
                    )
                    if (merged.hasContent) merged else null
                } else {
                    callState.callContext?.takeIf { it.hasContent }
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
            val calendarSuggestions = remember(primaryCall?.id) {
                runCatching {
                    if (app.container.calendarRepository.hasReadCalendarPermission()) {
                        val events = app.container.calendarRepository.queryTodayAndUpcomingEvents()
                        CalendarFreeSlotResolver.resolveSuggestions(events)
                    } else {
                        emptyList()
                    }
                }.getOrDefault(emptyList())
            }

            LaunchedEffect(callState.hasActiveOrRingingCall) {
                if (!callState.hasActiveOrRingingCall) {
                    finish()
                }
            }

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
                InCallScreen(
                    state = callState,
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
                        app.container.callLogRepository.refresh()
                    },
                    callContext = if (redactPrivateContext) null else resolvedCallContext,
                    defaultCountryIso = defaultIso,
                    contactId = matchedContactId,
                    isDeliveryPassActive = settings.isDeliveryPassActive(),
                    isVipCaller = isVipCaller,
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
                )
            }
        }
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
