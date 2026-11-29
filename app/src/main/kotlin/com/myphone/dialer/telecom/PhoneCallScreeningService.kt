package com.myphone.dialer.telecom

import android.telecom.Call
import android.telecom.CallScreeningService
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator

/**
 * Screens incoming calls against exact numbers, `*` and `?` wildcard rules,
 * unknown/private number settings, and network verification status.
 */
class PhoneCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val rawHandle = callDetails.handle?.schemeSpecificPart ?: callDetails.handle?.toString()
        val isIncoming = CallBlockingEvaluator.isIncomingDirection(callDetails.callDirection)
        val (_, response) = screenCallValues(
            rawHandle = rawHandle,
            isIncoming = isIncoming,
            presentation = callDetails.handlePresentation,
            verificationStatus = callDetails.callerNumberVerificationStatus,
        )
        respondToCall(callDetails, response)
    }

    internal fun screenCallValues(
        rawHandle: String?,
        isIncoming: Boolean,
        presentation: Int,
        verificationStatus: Int,
    ): Pair<BlockDecision, CallResponse> {
        if (!isIncoming) {
            return BlockDecision.Allowed to allowResponse()
        }

        val app = application as? MyPhoneApplication
            ?: return BlockDecision.Allowed to allowResponse()

        val container = app.container
        val isSavedContact = container.contactsRepository.isSavedPhoneNumber(rawHandle)

        val decision = container.blockedNumbersRepository.evaluateIncomingNumber(
            rawNumber = rawHandle,
            isSavedContact = isSavedContact,
            presentation = presentation,
            verificationStatus = verificationStatus,
        )

        return when (decision) {
            is BlockDecision.Blocked -> {
                if (!container.blockedNumbersRepository.wasRecentlyBlocked(rawHandle)) {
                    container.blockedNumbersRepository.recordBlockedCall(rawHandle, decision)
                    container.callLogRepository.refresh()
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
                decision to allowResponse()
            }
        }
    }

    private fun allowResponse(): CallResponse =
        CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSilenceCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
}
