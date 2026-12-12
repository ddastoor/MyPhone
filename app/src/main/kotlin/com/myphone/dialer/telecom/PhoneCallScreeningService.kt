package com.myphone.dialer.telecom

import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.WorkSimQuietEvaluator
import com.myphone.dialer.system.runCatchingLogged

/**
 * Screens incoming calls against exact numbers, `*` and `?` wildcard rules,
 * unknown/private number settings, and network verification status.
 */
class PhoneCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val rawHandle = callDetails.handle?.schemeSpecificPart ?: callDetails.handle?.toString()
        val isIncoming = CallBlockingEvaluator.isIncomingDirection(callDetails.callDirection)
        if (isIncoming && EmergencyCallGuard.shouldBypassBlocking(this, callDetails, rawHandle)) {
            respondToCall(callDetails, allowResponse())
            return
        }
        val accountHandle = runCatchingLogged { callDetails.accountHandle }.getOrNull()
        val accountId = accountHandle?.id
        val incomingSimLabel = if (accountHandle != null) {
            runCatchingLogged {
                getSystemService(TelecomManager::class.java)
                    ?.getPhoneAccount(accountHandle)
                    ?.label
                    ?.toString()
                    ?.takeIf { it.isNotBlank() }
            }.getOrNull()
        } else {
            null
        }
        // Any failure while deciding lets the call ring: a missed block is better than a call Telecom
        // never hears back about (or a crash that also tears down a call in progress).
        val screened = runCatchingLogged {
            screenCallValues(
            rawHandle = rawHandle,
            recordBlockedCall = false,
            isIncoming = isIncoming,
            presentation = callDetails.handlePresentation,
            verificationStatus = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                callDetails.callerNumberVerificationStatus
            } else {
                android.telecom.Connection.VERIFICATION_STATUS_NOT_VERIFIED
            },
            incomingAccountId = accountId,
            incomingSimLabel = incomingSimLabel,
            )
        }.getOrNull()
        if (screened == null) {
            runCatchingLogged { respondToCall(callDetails, allowResponse()) }
            return
        }
        val (decision, response) = screened
        // Answer Telecom first (it only waits a few seconds before letting the call ring), then do the
        // audit-log bookkeeping, which refreshes the whole call log: off the main thread.
        respondToCall(callDetails, response)
        if (decision is BlockDecision.Blocked) {
            (application as? MyPhoneApplication)?.container?.let { container ->
                Thread {
                    runCatchingLogged { recordBlockedCallOnce(container, rawHandle, decision) }
                }.apply { name = "screening-log" }.start()
            }
        }
    }

    private fun recordBlockedCallOnce(
        container: com.myphone.dialer.AppContainer,
        rawHandle: String?,
        decision: BlockDecision.Blocked,
    ) {
        if (!container.blockedNumbersRepository.wasRecentlyBlocked(rawHandle, windowMillis = 3_000L)) {
            container.blockedNumbersRepository.recordBlockedCall(rawHandle, decision)
            container.callLogRepository.refresh()
        }
    }

    internal fun screenCallValues(
        rawHandle: String?,
        isIncoming: Boolean,
        recordBlockedCall: Boolean = true,
        presentation: Int,
        verificationStatus: Int,
        incomingAccountId: String? = null,
        incomingSimLabel: String? = null,
    ): Pair<BlockDecision, CallResponse> {
        if (!isIncoming) {
            return BlockDecision.Allowed to allowResponse()
        }

        val app = application as? MyPhoneApplication
            ?: return BlockDecision.Allowed to allowResponse()

        val container = app.container
        val isSavedContact = container.contactsRepository.isSavedPhoneNumber(rawHandle)

        val (decision, spamAssessment) = container.blockedNumbersRepository.evaluateIncomingWithSpam(
            rawNumber = rawHandle,
            isSavedContact = isSavedContact,
            presentation = presentation,
            verificationStatus = verificationStatus,
        )

        return when (decision) {
            is BlockDecision.Blocked -> {
                if (recordBlockedCall) {
                    recordBlockedCallOnce(container, rawHandle, decision)
                }
                val rejectResponse = CallResponse.Builder()
                    .setDisallowCall(true)
                    .setRejectCall(true)
                    .setSilenceCall(true)
                    .setSkipCallLog(false)
                    .setSkipNotification(true)
                    .build()
                decision to rejectResponse
            }
            BlockDecision.Allowed -> {
                val settings = container.settingsRepository.readSnapshotBlocking()
                val deliveryPassActive = settings.isDeliveryPassActive()
                val defaultIso = container.settingsRepository.resolveDefaultCountryIso()
                val isTempAllowlisted = container.tempAllowlistRepository.findActiveMatch(
                    rawNumber = rawHandle,
                    defaultCountryIso = defaultIso,
                ) != null
                if (isTempAllowlisted) {
                    return decision to allowResponse(silenceCall = false)
                }
                val isVip = container.contactTagsRepository.isVipNumber(rawHandle, defaultIso)
                val shieldSilenced = FocusShieldReplyHelper.isEligibleForReply(
                    strictFocusShieldActive = settings.isStrictFocusShieldActive() && !deliveryPassActive,
                    autoReplyEnabled = settings.focusShieldAutoReplyEnabled,
                    isSavedContact = isSavedContact,
                    isSpam = spamAssessment.isSpam,
                    isVipContact = isVip,
                )
                // When we are NOT the default dialer, PhoneInCallService won't run, so handle the
                // Focus Shield reply here; when we ARE default dialer, PhoneInCallService sends it
                // once on unanswered disconnect so answered calls never trigger a premature SMS.
                if (shieldSilenced && !DefaultDialerHelper.isDefaultDialer(this)) {
                    val displayName = container.contactsRepository.lookupDisplayName(rawHandle)
                    FocusShieldReplyHelper.handleShieldedSavedContactCall(
                        context = this,
                        rawNumber = rawHandle,
                        displayName = displayName,
                        replyMessage = settings.focusShieldAutoReplyMessage,
                        strictFocusShieldActive = true,
                        autoReplyEnabled = true,
                        isSavedContact = true,
                        isSpam = false,
                        isVipContact = false,
                        defaultCountryIso = defaultIso,
                    )
                }
                val silenceSpam = spamAssessment.isSpam &&
                    settings.spamProtectionMode == SpamProtectionMode.SILENCE_SPAM_RINGER &&
                    (!deliveryPassActive || spamAssessment.verdict == SpamVerdict.USER_REPORTED_SPAM)
                val meetingSilenced = if (settings.autoSilenceUnknownDuringMeetings &&
                    !isSavedContact &&
                    !isVip &&
                    !deliveryPassActive &&
                    !PhoneNumberNormalizer.isEmergencyNumber(rawHandle)
                ) {
                    val events = container.calendarRepository.queryTodayAndUpcomingEvents()
                    // A caller your own calendar says you're expecting still rings during a meeting.
                    com.myphone.dialer.domain.calendar.ExpectedCallMatcher.findEvent(rawHandle, events) == null &&
                        CalendarRepository.shouldSilenceCallerForBusyMeeting(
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
                val workSimQuietSilenced = WorkSimQuietEvaluator.shouldSilenceIncomingCall(
                    settings = settings,
                    incomingAccountId = incomingAccountId,
                    incomingSimLabel = incomingSimLabel,
                    isEmergencyNumber = PhoneNumberNormalizer.isEmergencyNumber(rawHandle),
                    isVipContact = isVip,
                    deliveryPassActive = deliveryPassActive,
                )
                val workContactSilenced = settings.workContactsQuietEnabled &&
                    com.myphone.dialer.domain.telecom.WorkContactQuiet.shouldSilence(
                        settings = settings,
                        callerTags = container.contactTagsRepository.getTagsForNumber(rawHandle, defaultIso),
                        isVipContact = isVip,
                        isEmergencyNumber = PhoneNumberNormalizer.isEmergencyNumber(rawHandle),
                        deliveryPassActive = deliveryPassActive,
                        calledWithinRepeatWindow = container.blockedNumbersRepository.isRecentRepeatCaller(
                            rawNumber = rawHandle,
                            windowMillis = com.myphone.dialer.domain.telecom.WorkContactQuiet.REPEAT_WINDOW_MILLIS,
                            defaultCountryIso = defaultIso,
                        ),
                    )
                decision to allowResponse(
                    silenceCall = silenceSpam || shieldSilenced || meetingSilenced || workSimQuietSilenced || workContactSilenced,
                )
            }
        }
    }

    private fun allowResponse(silenceCall: Boolean = false): CallResponse =
        CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSilenceCall(silenceCall)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
}
