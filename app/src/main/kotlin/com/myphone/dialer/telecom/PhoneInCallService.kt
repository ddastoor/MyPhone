package com.myphone.dialer.telecom

import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.InCallService
import android.telecom.TelecomManager
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.CallAudioAutomationEvaluator
import com.myphone.dialer.domain.telecom.WorkSimQuietEvaluator
import com.myphone.dialer.ui.incall.InCallActivity
import com.myphone.dialer.system.runCatchingLogged

/**
 * Default Phone App [InCallService] implementation.
 * Also performs defense-in-depth wildcard/exact call blocking on ringing calls in case
 * the OS skipped [PhoneCallScreeningService] (for example, saved contacts when configured).
 */
class PhoneInCallService : InCallService() {

    private var proximityWakeLock: PowerManager.WakeLock? = null
    private var lastAutoLaunchedKey: String? = null
    private var flipToSilenceDetector: FlipToSilenceDetector? = null
    private var callerIdAnnouncer: CallerIdAnnouncer? = null
    private var deskAutoSpeakerDetector: DeskAutoSpeakerDetector? = null
    private var headsetAutoAnswerController: HeadsetAutoAnswerController? = null
    private var raiseToEarDetector: RaiseToEarDetector? = null
    private var vipUrgentRingerController: VipUrgentRingerController? = null
    private var incomingAlertController: IncomingAlertController? = null
    private val trackedCallStates = mutableMapOf<String, Int>()
    private val focusShieldNotifiedCallIds = mutableSetOf<String>()
    private val durationNudgedMilestones = mutableSetOf<String>()
    private val audioAutomatedCallIds = mutableSetOf<String>()
    private val silencedCallIds = mutableSetOf<String>()
    private val workQuietCallIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** Per-call lookups for the ringing helpers (see handleRingingHelpers); cleared when calls end. */
    private val ringingLookups = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private object NoValue

    @Suppress("UNCHECKED_CAST")
    private fun <T> ringingMemo(callId: String, key: String, compute: () -> T): T? {
        val k = "$callId|$key"
        ringingLookups[k]?.let { return if (it === NoValue) null else it as T }
        val value = compute()
        ringingLookups[k] = value ?: NoValue
        return value
    }
    private val selfSilencedSystemRingerCallIds = mutableSetOf<String>()
    private val selfSilencingInFlightCallIds = mutableSetOf<String>()
    private val handledDisconnectedCallIds = mutableSetOf<String>()

    override fun onCreate() {
        super.onCreate()
        flipToSilenceDetector = FlipToSilenceDetector(this)
        callerIdAnnouncer = CallerIdAnnouncer(this)
        deskAutoSpeakerDetector = DeskAutoSpeakerDetector(this)
        vipUrgentRingerController = VipUrgentRingerController(this)
        incomingAlertController = IncomingAlertController(this)
        headsetAutoAnswerController = HeadsetAutoAnswerController(
            onAutoAnswer = { callId ->
                val state = CallManager.uiState.value
                val current = state.primaryCall
                val hasHeadsetRoute = state.audioRoute == AudioRouteOption.BLUETOOTH ||
                    state.audioRoute == AudioRouteOption.WIRED_HEADSET
                if (hasHeadsetRoute &&
                    current != null &&
                    state.secondaryCall == null &&
                    current.id == callId &&
                    (current.state == Call.STATE_RINGING || current.state == Call.STATE_SIMULATED_RINGING)
                ) {
                    CallManager.answerPrimaryCall(applicationContext)
                }
            },
        )
        raiseToEarDetector = RaiseToEarDetector(this)
        CallManager.attachService(this)
    }

    override fun onDestroy() {
        lastAutoLaunchedKey = null
        trackedCallStates.clear()
        focusShieldNotifiedCallIds.clear()
        audioAutomatedCallIds.clear()
        silencedCallIds.clear()
        selfSilencedSystemRingerCallIds.clear()
        selfSilencingInFlightCallIds.clear()
        handledDisconnectedCallIds.clear()
        stopRingingHelpers()
        deskAutoSpeakerDetector?.stop()
        raiseToEarDetector?.stop()
        releaseProximityWakeLock()
        CallManager.detachService(this)
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        // Must be flagged before super.onUnbind(): it synchronously marks every live call DISCONNECTED.
        CallManager.onServiceUnbinding()
        return super.onUnbind(intent)
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        MusicResumer.onCallAdded(this, calls.size)

        val incomingHandle = call.details?.handle?.schemeSpecificPart
        val inCallLayerBlock = if (call.state == Call.STATE_RINGING &&
            !EmergencyCallGuard.shouldBypassBlocking(this, call.details, incomingHandle)
        ) {
            evaluateInCallLayerBlock(call)
        } else {
            null
        }
        if (inCallLayerBlock != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                call.reject(Call.REJECT_REASON_UNWANTED)
            } else {
                @Suppress("DEPRECATION")
                call.reject(false, null)
            }
            // Bookkeeping (and the call-log refresh it triggers) only after the call is rejected.
            val app = application as? MyPhoneApplication
            if (app != null &&
                !app.container.blockedNumbersRepository.wasRecentlyBlocked(incomingHandle, windowMillis = 3_000L)
            ) {
                app.container.blockedNumbersRepository.recordBlockedCall(incomingHandle, inCallLayerBlock)
                app.container.callLogRepository.requestRefresh()
            }
            return
        }

        val callId = System.identityHashCode(call).toString()
        // A call that's already connected when it reaches MyPhone (Telecom re-attaching MyPhone after
        // Android Auto or a restart, or a merged conference) had its on-connect automation already:
        // don't switch the speaker or mute again in the middle of the call.
        if (call.state == Call.STATE_ACTIVE || call.state == Call.STATE_HOLDING) {
            audioAutomatedCallIds.add(callId)
        }
        trackedCallStates[callId] = call.state
        CallManager.onCallAdded(call, applicationContext)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        val id = System.identityHashCode(call).toString()
        handleCallDisconnected(call = call, callId = id, removedSession = null)
        CallManager.onCallRemoved(call, applicationContext)
        if (calls.isEmpty()) {
            ringingLookups.clear()
            val settings = (application as? MyPhoneApplication)?.container?.settingsRepository?.readSnapshotBlocking()
            MusicResumer.onAllCallsEnded(this, enabled = settings?.resumeMusicAfterCallsEnabled == true)
        }
    }

    internal fun handleCallDisconnected(
        call: Call,
        callId: String,
        removedSession: CallManager.CallSessionRecord?,
    ) {
        if (!handledDisconnectedCallIds.add(callId)) return
        val prevState = trackedCallStates.remove(callId)
        val app = application as? MyPhoneApplication
        val settings = app?.container?.settingsRepository?.readSnapshotBlocking()
        if (settings?.vibrateOnCallConnected != false) {
            val pulse = CallHapticTransitionEvaluator.evaluateTransition(prevState, Call.STATE_DISCONNECTED)
            if (pulse != CallHapticPulse.NONE) {
                CallHapticTransitionEvaluator.triggerPulse(this, pulse)
            }
        }
        // Auto-replies are for calls you didn't get to: not for one you declined yourself (perhaps
        // already with a quick-reply text).
        val wasUnansweredRinging = removedSession?.wasRejectedLocally != true && (
            (prevState == Call.STATE_RINGING || prevState == Call.STATE_SIMULATED_RINGING) ||
                (removedSession != null && removedSession.wasIncoming && !removedSession.wasAnswered)
            )
        val replySubscriptionId = runCatchingLogged {
            CallManager.resolveSubscriptionId(call.details?.accountHandle, this)
        }.getOrNull()
        if (wasUnansweredRinging && app != null && settings != null &&
            settings.isStrictFocusShieldActive() && !settings.isDeliveryPassActive() &&
            settings.focusShieldAutoReplyEnabled &&
            !EmergencyCallGuard.shouldBypassBlocking(
                this,
                call.details,
                removedSession?.number ?: call.details?.handle?.schemeSpecificPart,
            ) &&
            focusShieldNotifiedCallIds.add(callId)
        ) {
            val rawHandle = removedSession?.number?.takeIf { it.isNotBlank() }
                ?: call.details?.handle?.schemeSpecificPart
            val defaultIso = app.container.settingsRepository.resolveDefaultCountryIso()
            val matchedContact = app.container.contactsRepository.lookupContactByNumber(rawHandle)
            val isSaved = matchedContact != null || app.container.contactsRepository.isSavedPhoneNumber(rawHandle)
            val isVip = app.container.contactTagsRepository.isVipNumber(rawHandle, defaultIso)
            val isSpam = removedSession?.spamAssessment?.isSpam == true ||
                CallManager.isCallSpam(callId) || runCatchingLogged {
                app.container.blockedNumbersRepository.evaluateIncomingWithSpam(
                    rawNumber = rawHandle,
                    isSavedContact = isSaved,
                ).second.isSpam
            }.getOrDefault(false)
            FocusShieldReplyHelper.handleShieldedSavedContactCall(
                context = this,
                rawNumber = rawHandle,
                displayName = matchedContact?.displayName,
                replyMessage = settings.focusShieldAutoReplyMessage,
                strictFocusShieldActive = true,
                autoReplyEnabled = true,
                isSavedContact = isSaved,
                isSpam = isSpam,
                isVipContact = isVip,
                defaultCountryIso = defaultIso,
                subscriptionId = replySubscriptionId,
            )
        }
        // Out-of-office auto-reply: the calendar says you're away; a saved contact gets "I'm away until …".
        if (wasUnansweredRinging && app != null && settings != null &&
            settings.outOfOfficeAutoReplyEnabled &&
            app.container.calendarRepository.hasReadCalendarPermission() &&
            !EmergencyCallGuard.shouldBypassBlocking(
                this,
                call.details,
                removedSession?.number ?: call.details?.handle?.schemeSpecificPart,
            )
        ) {
            val away = runCatchingLogged {
                com.myphone.dialer.domain.calendar.OutOfOfficeDetector.findActiveAway(
                    app.container.calendarRepository.queryTodayAndUpcomingEvents(),
                )
            }.getOrNull()
            if (away != null && focusShieldNotifiedCallIds.add(callId)) {
                val rawHandle = removedSession?.number?.takeIf { it.isNotBlank() }
                    ?: call.details?.handle?.schemeSpecificPart
                val defaultIso = app.container.settingsRepository.resolveDefaultCountryIso()
                val matchedContact = app.container.contactsRepository.lookupContactByNumber(rawHandle)
                val isSaved = matchedContact != null || app.container.contactsRepository.isSavedPhoneNumber(rawHandle)
                FocusShieldReplyHelper.handleShieldedSavedContactCall(
                    context = this,
                    rawNumber = rawHandle,
                    displayName = matchedContact?.displayName,
                    replyMessage = com.myphone.dialer.domain.calendar.OutOfOfficeDetector.replyMessage(
                        away,
                        java.time.LocalDate.now(),
                    ),
                    strictFocusShieldActive = true,
                    autoReplyEnabled = true,
                    isSavedContact = isSaved,
                    isSpam = removedSession?.spamAssessment?.isSpam == true || CallManager.isCallSpam(callId),
                    isVipContact = false,
                    defaultCountryIso = defaultIso,
                    subscriptionId = replySubscriptionId,
                )
            }
        }
        // Driving auto-reply: a saved contact you couldn't answer gets "Driving right now..." (once).
        if (wasUnansweredRinging && app != null && settings != null &&
            settings.drivingAutoReplyEnabled &&
            !EmergencyCallGuard.shouldBypassBlocking(
                this,
                call.details,
                removedSession?.number ?: call.details?.handle?.schemeSpecificPart,
            ) &&
            DrivingDetector.isDriving(this) &&
            focusShieldNotifiedCallIds.add(callId)
        ) {
            val rawHandle = removedSession?.number?.takeIf { it.isNotBlank() }
                ?: call.details?.handle?.schemeSpecificPart
            val defaultIso = app.container.settingsRepository.resolveDefaultCountryIso()
            val matchedContact = app.container.contactsRepository.lookupContactByNumber(rawHandle)
            val isSaved = matchedContact != null || app.container.contactsRepository.isSavedPhoneNumber(rawHandle)
            val isSpam = removedSession?.spamAssessment?.isSpam == true || CallManager.isCallSpam(callId)
            FocusShieldReplyHelper.handleShieldedSavedContactCall(
                context = this,
                rawNumber = rawHandle,
                displayName = matchedContact?.displayName,
                replyMessage = DrivingDetector.AUTO_REPLY_MESSAGE,
                strictFocusShieldActive = true,
                autoReplyEnabled = true,
                isSavedContact = isSaved,
                isSpam = isSpam,
                isVipContact = false,
                defaultCountryIso = defaultIso,
                subscriptionId = replySubscriptionId,
            )
        }
        // Work quiet hours: a Work contact who rang silently and wasn't answered gets "Off work right now".
        val wasWorkQuiet = workQuietCallIds.remove(callId) ||
            (removedSession != null && workQuietCallIds.remove(removedSession.id))
        if (wasWorkQuiet && wasUnansweredRinging && app != null && settings != null &&
            settings.workContactsQuietEnabled &&
            focusShieldNotifiedCallIds.add(callId)
        ) {
            val rawHandle = removedSession?.number?.takeIf { it.isNotBlank() }
                ?: call.details?.handle?.schemeSpecificPart
            val defaultIso = app.container.settingsRepository.resolveDefaultCountryIso()
            val matchedContact = app.container.contactsRepository.lookupContactByNumber(rawHandle)
            FocusShieldReplyHelper.handleShieldedSavedContactCall(
                context = this,
                rawNumber = rawHandle,
                displayName = matchedContact?.displayName,
                replyMessage = com.myphone.dialer.domain.telecom.WorkContactQuiet.AUTO_REPLY_MESSAGE,
                strictFocusShieldActive = true,
                autoReplyEnabled = true,
                isSavedContact = true,
                isSpam = removedSession?.spamAssessment?.isSpam == true || CallManager.isCallSpam(callId),
                isVipContact = false,
                defaultCountryIso = defaultIso,
                subscriptionId = replySubscriptionId,
            )
        }
        if (CallManager.uiState.value.primaryCall?.id == callId) {
            headsetAutoAnswerController?.cancel("call_removed")
        }
        audioAutomatedCallIds.remove(callId)
        silencedCallIds.remove(callId)
        selfSilencedSystemRingerCallIds.remove(callId)
        selfSilencingInFlightCallIds.remove(callId)
        val isPrivateCall = removedSession?.isPrivateDial == true
        if (app != null && !isPrivateCall) {
            val rawHandle = removedSession?.number?.takeIf { it.isNotBlank() }
                ?: call.details?.handle?.schemeSpecificPart
            if (!rawHandle.isNullOrBlank()) {
                val defaultIso = app.container.settingsRepository.resolveDefaultCountryIso()
                val archivedSummary = app.container.talkingPointsRepository.archiveCheckedForNumber(
                    rawNumber = rawHandle,
                    defaultCountryIso = defaultIso,
                )
                if (!archivedSummary.isNullOrBlank()) {
                    val existingNote = app.container.callNotesRepository.getNotesSnapshot()
                        .firstOrNull { it.sessionKey == callId }?.noteText.orEmpty()
                    val mergedNote = if (existingNote.isBlank()) {
                        archivedSummary
                    } else if (existingNote.contains(archivedSummary)) {
                        existingNote
                    } else {
                        "$existingNote\n$archivedSummary"
                    }
                    app.container.callNotesRepository.saveInCallNote(
                        sessionKey = callId,
                        rawNumber = rawHandle,
                        noteText = mergedNote,
                        callTimestampMillis = System.currentTimeMillis(),
                    )
                    app.container.callLogRepository.requestRefresh()
                }
            }
        }
        if (app != null && settings?.clientCallCalendarLogEnabled == true && !isPrivateCall &&
            removedSession != null && !removedSession.isFlashCall
        ) {
            logClientCallToCalendar(app, callId, removedSession)
        }
    }

    /** Opt-in: a connected call with a contact tagged Client offers "Add to calendar" (worked out off the main thread). */
    private fun logClientCallToCalendar(
        app: MyPhoneApplication,
        callId: String,
        session: CallManager.CallSessionRecord,
    ) {
        val number = session.number.takeIf { it.isNotBlank() } ?: return
        val connectedAt = session.connectTimeMillis.takeIf { it > 0L } ?: session.activeEnteredAtMillis
        val endedAt = System.currentTimeMillis()
        val context = applicationContext
        Thread {
            runCatchingLogged {
                val defaultIso = app.container.settingsRepository.resolveDefaultCountryIso()
                val tags = app.container.contactTagsRepository.getTagsForNumber(number, defaultIso)
                if (!ClientCallCalendarLogger.isClient(tags)) return@runCatchingLogged
                val name = app.container.contactsRepository.lookupContactByNumber(number)?.displayName
                val notes = app.container.callNotesRepository.getNotesSnapshot()
                    .firstOrNull { it.sessionKey == callId }?.noteText
                ClientCallCalendarLogger.entryFor(name, number, session.wasIncoming, connectedAt, endedAt, notes)
                    ?.let { ClientCallCalendarLogger.notify(context, it) }
            }
        }.apply { name = "client-call-calendar" }.start()
    }

    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        if (audioState != null) {
            CallManager.onAudioStateChanged(audioState)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34CallEndpointHelper.onCallEndpointChanged(callEndpoint)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onAvailableCallEndpointsChanged(availableEndpoints: MutableList<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34CallEndpointHelper.onAvailableCallEndpointsChanged(availableEndpoints)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onMuteStateChanged(isMuted: Boolean) {
        super.onMuteStateChanged(isMuted)
        CallManager.onMuteStateChanged(isMuted)
    }

    override fun onSilenceRinger() {
        super.onSilenceRinger()
        val primaryId = CallManager.uiState.value.primaryCall?.id
        if (primaryId != null && selfSilencingInFlightCallIds.remove(primaryId)) {
            return
        }
        primaryId?.let { silencedCallIds.add(it) }
        stopRingingHelpers()
    }

    private fun stopRingingHelpers() {
        flipToSilenceDetector?.stop()
        callerIdAnnouncer?.stopAndShutdown()
        headsetAutoAnswerController?.cancel("stop_ringing_helpers")
        vipUrgentRingerController?.stop()
        incomingAlertController?.stopAll()
    }

    internal fun silenceUrgentRinger() {
        CallManager.uiState.value.primaryCall?.id?.let { silencedCallIds.add(it) }
        headsetAutoAnswerController?.cancel("silenced")
        vipUrgentRingerController?.stop()
        callerIdAnnouncer?.stopAndShutdown()
        incomingAlertController?.stopAll()
    }

    fun onAudioRouteChanged(route: AudioRouteOption) {
        updateProximityWakeLock()
        val primary = CallManager.uiState.value.primaryCall ?: return
        val isRinging = primary.state == Call.STATE_RINGING ||
            primary.state == Call.STATE_SIMULATED_RINGING
        if (!isRinging) return
        val hasHeadset = route == AudioRouteOption.BLUETOOTH || route == AudioRouteOption.WIRED_HEADSET
        if (!hasHeadset) {
            headsetAutoAnswerController?.cancel("headset_disconnected")
        } else {
            handleRingingHelpers(primary)
        }
    }

    private fun handleRingingHelpers(primaryCall: ManagedCallUi) {
        val isRinging = primaryCall.state == Call.STATE_RINGING ||
            primaryCall.state == Call.STATE_SIMULATED_RINGING
        if (!isRinging || primaryCall.id in silencedCallIds) {
            stopRingingHelpers()
            return
        }

        val app = application as? MyPhoneApplication
        val settings = app?.container?.settingsRepository?.readSnapshotBlocking()
            ?: com.myphone.dialer.data.AppSettings()
        val deliveryPassActive = settings.isDeliveryPassActive()
        val defaultIso = app?.container?.settingsRepository?.resolveDefaultCountryIso() ?: "US"
        val cid = primaryCall.id
        val tempAllowMatch = ringingMemo(cid, "allow") {
            app?.container?.tempAllowlistRepository?.findActiveMatch(
                rawNumber = primaryCall.number,
                defaultCountryIso = defaultIso,
            )
        }
        val isTempAllowlisted = tempAllowMatch != null
        val emergencyBypass = CallManager.isEmergencyRelatedCall(primaryCall.id) ||
            EmergencyCallGuard.shouldBypassBlocking(this, null, primaryCall.number)

        if (!isTempAllowlisted &&
            !emergencyBypass &&
            primaryCall.isSpam &&
            settings.spamProtectionMode == SpamProtectionMode.SILENCE_SPAM_RINGER &&
            (!deliveryPassActive || primaryCall.spamVerdict == SpamVerdict.USER_REPORTED_SPAM)
        ) {
            silenceSystemRingerSafely()
            stopRingingHelpers()
            return
        }

        // Who is calling doesn't change while the call rings: these lookups run once per call, not on
        // every state / audio-route / caller-context update.
        val matchedContact = ringingMemo(cid, "contact") {
            app?.container?.contactsRepository?.lookupContactByNumber(primaryCall.number)
        }
        val isSavedContact = matchedContact != null || ringingMemo(cid, "saved") {
            app?.container?.contactsRepository?.isSavedPhoneNumber(primaryCall.number) == true
        } == true
        val isVip = ringingMemo(cid, "vip") {
            app?.container?.contactTagsRepository?.isVipNumber(primaryCall.number, defaultIso) == true
        } == true

        val isEmergency = PhoneNumberNormalizer.isEmergencyNumber(primaryCall.number)
        val workSimSilenced = !isTempAllowlisted && WorkSimQuietEvaluator.shouldSilenceIncomingCall(
            settings = settings,
            incomingAccountId = primaryCall.accountId,
            incomingSimLabel = primaryCall.simLabel,
            isEmergencyNumber = isEmergency,
            isVipContact = isVip,
            deliveryPassActive = deliveryPassActive,
        )
        val focusShieldSilenced = !isTempAllowlisted && FocusShieldReplyHelper.isEligibleForReply(
            strictFocusShieldActive = settings.isStrictFocusShieldActive() && !deliveryPassActive,
            autoReplyEnabled = settings.focusShieldAutoReplyEnabled,
            isSavedContact = isSavedContact,
            isSpam = primaryCall.isSpam,
            isVipContact = isVip,
        )
        val busyMeetingSilenced = if (!isTempAllowlisted &&
            app != null &&
            settings.autoSilenceUnknownDuringMeetings &&
            !isSavedContact &&
            !isVip &&
            !deliveryPassActive &&
            !isEmergency &&
            app.container.calendarRepository.hasReadCalendarPermission()
        ) {
            val events = ringingMemo(cid, "events") {
                runCatchingLogged {
                    app.container.calendarRepository.queryTodayAndUpcomingEvents()
                }.getOrDefault(emptyList())
            }.orEmpty()
            // A caller your own calendar says you're expecting still rings during a meeting.
            com.myphone.dialer.domain.calendar.ExpectedCallMatcher.findEvent(primaryCall.number, events) == null &&
                com.myphone.dialer.data.CalendarRepository.shouldSilenceCallerForBusyMeeting(
                    autoSilenceEnabled = true,
                    isSavedContact = false,
                    isVipContact = false,
                    isEmergencyNumber = false,
                    deliveryPassActive = false,
                    events = events,
                )
        } else {
            false
        }
        val workContactSilenced = !isTempAllowlisted && app != null && settings.workContactsQuietEnabled &&
            com.myphone.dialer.domain.telecom.WorkContactQuiet.shouldSilence(
                settings = settings,
                callerTags = ringingMemo(cid, "tags") {
                    app.container.contactTagsRepository.getTagsForNumber(primaryCall.number, defaultIso)
                }.orEmpty(),
                isVipContact = isVip,
                isEmergencyNumber = isEmergency,
                deliveryPassActive = deliveryPassActive,
                calledWithinRepeatWindow = ringingMemo(cid, "repeat5") {
                    app.container.blockedNumbersRepository.isRecentRepeatCaller(
                        rawNumber = primaryCall.number,
                        windowMillis = com.myphone.dialer.domain.telecom.WorkContactQuiet.REPEAT_WINDOW_MILLIS,
                        defaultCountryIso = defaultIso,
                    )
                } == true,
            )
        if (workContactSilenced && !emergencyBypass) workQuietCallIds.add(primaryCall.id)
        if (!emergencyBypass && (workSimSilenced || focusShieldSilenced || busyMeetingSilenced || workContactSilenced)) {
            silencedCallIds.add(primaryCall.id)
            silenceSystemRingerSafely()
            stopRingingHelpers()
            return
        }

        if (settings.flipToSilenceEnabled) {
            flipToSilenceDetector?.start {
                silenceSystemRingerSafely()
                silenceUrgentRinger()
            }
        } else {
            flipToSilenceDetector?.stop()
        }

        // Call waiting: the user is already talking. Android plays its own call-waiting tone; MyPhone
        // must not speak the caller ID, start custom/VIP ringers or auto-answer (which would put the
        // current conversation on hold).
        if (CallManager.uiState.value.secondaryCall != null) {
            headsetAutoAnswerController?.cancel("call_waiting")
            return
        }

        // The in-call screen hides private notes while the phone is locked or in Guest Mode; the spoken
        // whisper must follow the same rule (whoever holds the phone could be wearing the headset).
        val noteMayBeSpoken = !settings.guestDialerModeEnabled && runCatchingLogged {
            getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked != true
        }.getOrDefault(false)
        // With Do Not Disturb filtering calls, Android decides whether this caller may ring; MyPhone must
        // not speak the caller's name, auto-answer, or ring by itself over that decision. VIPs and an
        // "Expecting a call" pass are the exceptions the user set up on purpose.
        val dndFiltering = runCatchingLogged {
            getSystemService(android.app.NotificationManager::class.java)?.currentInterruptionFilter
        }.getOrNull().let { it != null && it != android.app.NotificationManager.INTERRUPTION_FILTER_ALL &&
            it != android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN }
        val dndAllowsExtras = !dndFiltering || isVip || tempAllowMatch?.breakThroughSilent == true
        // Announce once the caller context (pinned note) is ready; CallManager re-runs these helpers
        // when it arrives, typically a few milliseconds after the call starts ringing.
        if (dndAllowsExtras && CallManager.isCallerContextReady(primaryCall.id)) callerIdAnnouncer?.announceIfEligible(
            callId = primaryCall.id,
            displayName = primaryCall.displayName,
            number = primaryCall.number,
            mode = settings.callerIdAnnouncerMode,
            audioRoute = CallManager.uiState.value.audioRoute,
            pinnedNote = CallManager.uiState.value.callContext?.latestNoteText?.takeIf { noteMayBeSpoken },
            whisperPinnedNoteOnHeadset = settings.whisperPinnedNoteOnHeadset,
        )

        val isRepeatWithin2Min = if (isVip) {
            ringingMemo(cid, "repeat2") {
                app?.container?.blockedNumbersRepository?.isRecentRepeatCaller(
                    rawNumber = primaryCall.number,
                    windowMillis = VipUrgentRingerController.VIP_REPEAT_WINDOW_MILLIS,
                    defaultCountryIso = defaultIso,
                ) == true
            } == true
        } else {
            false
        }
        val forceBreakthrough = tempAllowMatch?.breakThroughSilent == true
        val effectiveUrgentMode = if (forceBreakthrough) {
            com.myphone.dialer.data.VipUrgentRingMode.EVERY_VIP_CALL
        } else {
            settings.vipUrgentRingMode
        }
        vipUrgentRingerController?.startIfEligible(
            callId = primaryCall.id,
            mode = effectiveUrgentMode,
            isVip = isVip || forceBreakthrough,
            isRepeatWithin2Min = isRepeatWithin2Min || forceBreakthrough,
        )
        if (app != null) {
            val callerTags = ringingMemo(cid, "tags") {
                app.container.contactTagsRepository.getTagsForNumber(primaryCall.number, defaultIso)
            }.orEmpty()
            val vibPattern = ringingMemo(cid, "vibration") {
                app.container.contactCallPrefsRepository.resolveEffectiveVibrationPattern(
                    rawNumber = primaryCall.number,
                    contactTags = callerTags.toList(),
                    defaultCountryIso = defaultIso,
                )
            } ?: app.container.contactCallPrefsRepository.resolveEffectiveVibrationPattern(
                rawNumber = primaryCall.number,
                contactTags = callerTags.toList(),
                defaultCountryIso = defaultIso,
            )
            val customRingtoneUri = ringingMemo(cid, "ringtone") {
                app.container.contactCallPrefsRepository.resolveCustomRingtoneUri(
                    rawNumber = primaryCall.number,
                    defaultCountryIso = defaultIso,
                )
            }
            val ringerMode = runCatchingLogged {
                getSystemService(AudioManager::class.java)?.ringerMode
            }.getOrNull() ?: AudioManager.RINGER_MODE_NORMAL
            if (!dndFiltering &&
                !customRingtoneUri.isNullOrBlank() &&
                ringerMode == AudioManager.RINGER_MODE_NORMAL &&
                selfSilencedSystemRingerCallIds.add(primaryCall.id)
            ) {
                selfSilencingInFlightCallIds.add(primaryCall.id)
                silenceSystemRingerSafely()
            }
            if (!dndFiltering) {
                incomingAlertController?.startForIncomingCall(
                    callId = primaryCall.id,
                    flashMode = settings.flashOnRingMode,
                    isVip = isVip,
                    vibrationPattern = vibPattern,
                    customRingtoneUri = customRingtoneUri,
                    isSilenced = false,
                )
            }
        }
        val isFavoriteOrVip = (matchedContact?.isFavorite == true) || isVip
        if (!dndAllowsExtras) {
            headsetAutoAnswerController?.cancel("dnd")
            return
        }
        headsetAutoAnswerController?.evaluateAndSchedule(
            callId = primaryCall.id,
            mode = settings.headsetAutoAnswerMode,
            delaySeconds = settings.headsetAutoAnswerDelaySeconds,
            isIncomingRinging = isRinging,
            audioRoute = CallManager.uiState.value.audioRoute,
            isSpam = primaryCall.isSpam,
            isSavedContact = isSavedContact,
            isFavoriteOrVip = isFavoriteOrVip,
        )
    }

    fun updateProximityWakeLock() {
        val state = CallManager.uiState.value
        val callState = state.primaryCall?.state
        val isActiveEarCall = callState == Call.STATE_DIALING ||
            callState == Call.STATE_CONNECTING ||
            callState == Call.STATE_ACTIVE
        // The keypad stays covered by the proximity lock too: on an IVR call people type a digit and
        // raise the phone to listen, and the cheek must not press keys or End.
        val shouldAcquire = isActiveEarCall &&
            state.audioRoute == AudioRouteOption.EARPIECE

        if (shouldAcquire) {
            acquireProximityWakeLock()
        } else {
            releaseProximityWakeLock()
        }
        updateDeskAutoSpeaker(state.primaryCall)
    }

    private fun updateDeskAutoSpeaker(primaryCall: ManagedCallUi?) {
        val app = application as? MyPhoneApplication
        val settings = app?.container?.settingsRepository?.readSnapshotBlocking()
            ?: com.myphone.dialer.data.AppSettings()
        val state = CallManager.uiState.value
        val hasHeadsetOrBt = state.audioRoute == AudioRouteOption.BLUETOOTH ||
            state.audioRoute == AudioRouteOption.WIRED_HEADSET
        val shouldListen = settings.autoSpeakerWhenFlatEnabled &&
            primaryCall?.state == Call.STATE_ACTIVE &&
            !hasHeadsetOrBt

        if (shouldListen) {
            deskAutoSpeakerDetector?.start { suggestedRoute ->
                CallManager.setAudioRoute(suggestedRoute)
            }
        } else {
            deskAutoSpeakerDetector?.stop()
        }

        val shouldListenRaiseToEar = settings.raiseToEarSwitchEnabled &&
            primaryCall?.state == Call.STATE_ACTIVE &&
            state.audioRoute == AudioRouteOption.SPEAKER
        if (shouldListenRaiseToEar) {
            raiseToEarDetector?.start(
                currentRouteProvider = { CallManager.uiState.value.audioRoute },
                onSwitchToEarpiece = { CallManager.setAudioRoute(AudioRouteOption.EARPIECE) },
            )
        } else {
            raiseToEarDetector?.stop()
        }
    }

    private fun acquireProximityWakeLock() {
        runCatchingLogged {
            val pm = getSystemService(PowerManager::class.java) ?: return
            if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
            val wl = proximityWakeLock ?: pm.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "myphone:incall_proximity",
            ).apply {
                setReferenceCounted(false)
                proximityWakeLock = this
            }
            if (!wl.isHeld) {
                wl.acquire(4 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseProximityWakeLock() {
        runCatchingLogged {
            val wl = proximityWakeLock
            if (wl != null && wl.isHeld) {
                wl.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
            }
        }
    }

    fun onCallStateUpdated(primaryCall: ManagedCallUi) {
        val notification = CallNotificationManager.buildCallNotification(this, primaryCall)
        val startedForeground = runCatchingLogged {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    CallNotificationManager.CALL_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
                )
            } else {
                startForeground(CallNotificationManager.CALL_NOTIFICATION_ID, notification)
            }
        }.isSuccess

        if (!startedForeground) {
            runCatchingLogged {
                NotificationManagerCompat.from(this).notify(
                    CallNotificationManager.CALL_NOTIFICATION_ID,
                    notification,
                )
            }
        }

        val shouldAutoLaunch = primaryCall.state == Call.STATE_RINGING ||
            primaryCall.state == Call.STATE_SIMULATED_RINGING ||
            primaryCall.state == Call.STATE_SELECT_PHONE_ACCOUNT ||
            primaryCall.state == Call.STATE_DIALING ||
            primaryCall.state == Call.STATE_CONNECTING
        if (shouldAutoLaunch) {
            val phase = if (primaryCall.state == Call.STATE_RINGING ||
                primaryCall.state == Call.STATE_SIMULATED_RINGING
            ) "ringing" else "dialing"
            val key = "${primaryCall.id}:$phase"
            if (key != lastAutoLaunchedKey) {
                lastAutoLaunchedKey = key
                launchInCallUi()
            }
        }
        val prevState = trackedCallStates[primaryCall.id]
        trackedCallStates[primaryCall.id] = primaryCall.state
        val settings = (application as? MyPhoneApplication)?.container?.settingsRepository?.readSnapshotBlocking()
        if (settings?.vibrateOnCallConnected != false) {
            val pulse = CallHapticTransitionEvaluator.evaluateTransition(prevState, primaryCall.state)
            if (pulse != CallHapticPulse.NONE) {
                CallHapticTransitionEvaluator.triggerPulse(this, pulse)
            }
        }
        if (primaryCall.state == Call.STATE_ACTIVE && audioAutomatedCallIds.add(primaryCall.id)) {
            val app = application as? MyPhoneApplication
            if (app != null && settings != null) {
                val defaultIso = app.container.settingsRepository.resolveDefaultCountryIso()
                val contactStartMuted = app.container.contactCallPrefsRepository.shouldStartMutedForNumber(
                    rawNumber = primaryCall.number,
                    defaultCountryIso = defaultIso,
                )
                val currentRoute = CallManager.uiState.value.audioRoute
                val hasHeadsetOrBt = currentRoute == AudioRouteOption.BLUETOOTH ||
                    currentRoute == AudioRouteOption.WIRED_HEADSET
                val meetingBridges = runCatchingLogged {
                    val events = app.container.calendarRepository.queryTodayAndUpcomingEvents()
                    com.myphone.dialer.data.CalendarRepository.findNextMeetingDialIn(events)
                        ?.bridge?.phoneNumber?.let { setOf(it) }
                }.getOrNull().orEmpty()
                val helplines = app.container.ivrShortcutsRepository.getShortcutsSnapshot()
                    .map { it.phoneNumber }
                    .toSet()
                val decision = CallAudioAutomationEvaluator.evaluateOnConnect(
                    rawNumber = primaryCall.number,
                    settings = settings,
                    contactStartMuted = contactStartMuted,
                    isHeadsetOrBluetoothConnected = hasHeadsetOrBt,
                    knownMeetingBridgeNumbers = meetingBridges,
                    knownHelplineNumbers = helplines,
                    defaultCountryIso = defaultIso,
                )
                if (decision.shouldAutoMute) {
                    CallManager.setMuted(true)
                }
                if (decision.shouldAutoSpeaker) {
                    CallManager.setAudioRoute(AudioRouteOption.SPEAKER)
                }
                if (decision.muteReason != null || decision.speakerReason != null) {
                    CallManager.setAudioAutomationBanners(
                        muteBanner = decision.muteReason,
                        speakerBanner = decision.speakerReason,
                    )
                }
            }
        }

        updateProximityWakeLock()
        handleRingingHelpers(primaryCall)
    }

    fun onCallDurationTick(callId: String, elapsedSeconds: Long) {
        val settings = (application as? MyPhoneApplication)
            ?.container?.settingsRepository?.readSnapshotBlocking()
            ?: return
        val thresholds = settings.callDurationNudgeMode.thresholdsMinutes
        if (thresholds.isEmpty()) return
        thresholds.forEach { mins ->
            val milestoneSec = mins * 60L
            val key = "$callId:$mins"
            if (elapsedSeconds >= milestoneSec && durationNudgedMilestones.add(key)) {
                CallHapticTransitionEvaluator.triggerPulse(this, CallHapticPulse.CONNECTED)
            }
        }
    }

    fun onAllCallsEnded() {
        lastAutoLaunchedKey = null
        trackedCallStates.clear()
        durationNudgedMilestones.clear()
        audioAutomatedCallIds.clear()
        silencedCallIds.clear()
        selfSilencedSystemRingerCallIds.clear()
        selfSilencingInFlightCallIds.clear()
        if (handledDisconnectedCallIds.size > 64) {
            handledDisconnectedCallIds.clear()
        }
        stopRingingHelpers()
        deskAutoSpeakerDetector?.stop()
        raiseToEarDetector?.stop()
        focusShieldNotifiedCallIds.clear()
        releaseProximityWakeLock()
        runCatchingLogged {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        CallNotificationManager.cancelCallNotification(this)
    }

    private fun evaluateInCallLayerBlock(call: Call): BlockDecision.Blocked? {
        val app = application as? MyPhoneApplication ?: return null
        val details = call.details ?: return null
        val rawHandle = details.handle?.schemeSpecificPart ?: details.handle?.toString()
        val isSavedContact = app.container.contactsRepository.isSavedPhoneNumber(rawHandle)

        val decision = app.container.blockedNumbersRepository.evaluateIncomingNumber(
            rawNumber = rawHandle,
            isSavedContact = isSavedContact,
            presentation = details.handlePresentation,
            verificationStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                details.callerNumberVerificationStatus
            } else {
                android.telecom.Connection.VERIFICATION_STATUS_NOT_VERIFIED
            },
        )

        return decision as? BlockDecision.Blocked
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun silenceSystemRingerSafely() {
        try {
            @Suppress("DEPRECATION")
            getSystemService(TelecomManager::class.java)?.silenceRinger()
        } catch (_: SecurityException) {
            // Ignored on devices where non-system dialers cannot invoke TelecomManager.silenceRinger
        }
    }

    private fun launchInCallUi() {
        val intent = Intent(this, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        runCatchingLogged { startActivity(intent) }
    }
}
