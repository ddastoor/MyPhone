package com.myphone.dialer.telecom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.dialing.AssistedDialing
import com.myphone.dialer.domain.telecom.DialUriBuilder
import com.myphone.dialer.domain.telecom.PrivateDialSessionTracker
import com.myphone.dialer.domain.telecom.SimRoutingEvaluator
import com.myphone.dialer.system.runCatchingLogged

object DialerCallController {

    fun placeCall(
        context: Context,
        rawNumber: String,
        onShowDeviceInfoDialog: ((String) -> Unit)? = null,
        isPrivateDial: Boolean = false,
        // From a notification action or alarm (no activity in front): Android blocks starting the
        // dialer screen there, so the fallback must report "not placed" instead of pretending.
        fromBackground: Boolean = false,
    ): Boolean {
        val original = rawNumber.trim()
        if (original.isEmpty()) return false

        if (DialUriBuilder.isImeiCheckCode(original)) {
            onShowDeviceInfoDialog?.invoke(
                "USSD / Device Info code ($original) entered.\nDial via carrier or check Settings > About phone for IMEI."
            )
            return true
        }

        val app = context.applicationContext as? MyPhoneApplication
        val isEmergency = isEmergencyDialNumber(context, original)
        val number = if (isEmergency) original else assistedDialingNumber(context, app, original) ?: original

        val uri = DialUriBuilder.buildTelUri(number)
        val hasCallPhone = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE,
        ) == PackageManager.PERMISSION_GRANTED

        val telecomManager = context.getSystemService(TelecomManager::class.java)
        val defaultIso = app?.container?.settingsRepository?.resolveDefaultCountryIso() ?: "US"
        val markedPrivate = PrivateDialSessionTracker.isMarkedPrivate(number, defaultIso) ||
            (number != original && PrivateDialSessionTracker.isMarkedPrivate(original, defaultIso))
        val effectivePrivateDial = !isEmergency && (isPrivateDial || markedPrivate)
        if (effectivePrivateDial && number != original) {
            // Dialing help abroad changed the number: keep the private mark on the number actually
            // dialled, which is what the call log and CallManager see.
            val markedAt = PrivateDialSessionTracker.consumeIfPrivate(original, defaultIso)
            PrivateDialSessionTracker.markNextCallPrivate(number, defaultIso, markedAt ?: System.currentTimeMillis())
        }
        val preferredHandle = if (isEmergency) {
            null
        } else {
            app?.container?.preferredSimRepository?.resolvePreferredPhoneAccountHandle(
                context = context,
                rawNumber = number,
                defaultCountryIso = defaultIso,
            ) ?: resolveRoutedPhoneAccountHandle(context, telecomManager, app, number, defaultIso)
        }
        val preferredSimLabel = if (preferredHandle != null && telecomManager != null) {
            runCatchingLogged {
                telecomManager.getPhoneAccount(preferredHandle)?.label?.toString()?.takeIf { it.isNotBlank() }
            }.getOrNull()
        } else {
            null
        }

        if (hasCallPhone && telecomManager != null) {
            val extras = Bundle().apply {
                if (preferredHandle != null) {
                    putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, preferredHandle)
                }
            }
            val placed = runCatchingLogged {
                telecomManager.placeCall(uri, extras)
                true
            }.getOrDefault(false)

            if (placed) {
                val isDefaultDialer = DefaultDialerHelper.isDefaultDialer(context)
                if (effectivePrivateDial) {
                    if (!isDefaultDialer) {
                        val markedAt = PrivateDialSessionTracker.consumeIfPrivate(number, defaultIso)
                            ?: System.currentTimeMillis()
                        app?.container?.callLogRepository?.schedulePrivateCallPurge(
                            rawNumber = number,
                            sinceMillis = markedAt,
                            defaultCountryIso = defaultIso,
                        )
                    }
                } else {
                    val hasReadLog = app?.container?.callLogRepository?.hasReadCallLogPermission() == true
                    if (!isDefaultDialer || !hasReadLog) {
                        app?.container?.callLogRepository?.recordLocalCall(
                            number = number,
                            type = CallDirectionType.OUTGOING,
                            durationSeconds = 0L,
                            simLabel = preferredSimLabel,
                        )
                    }
                }
                return true
            }
        }

        if (effectivePrivateDial) {
            PrivateDialSessionTracker.consumeIfPrivate(number, defaultIso)
        }

        if (isEmergency) {
            val emergencyIntent = Intent("android.intent.action.CALL_EMERGENCY", uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val emergencyLaunched = runCatchingLogged {
                context.startActivity(emergencyIntent)
                true
            }.getOrDefault(false)
            if (emergencyLaunched) return true
        }

        if (fromBackground) return false
        val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return runCatchingLogged {
            context.startActivity(dialIntent)
            true
        }.getOrElse {
            Toast.makeText(context, "Unable to place call to $number", Toast.LENGTH_SHORT).show()
            false
        }
    }

    /**
     * Dialing help abroad: while roaming, a saved contact's number without a country code gets the
     * home country code, so "98204 17392" still reaches India from Dubai. Null when nothing changes.
     */
    private fun assistedDialingNumber(context: Context, app: MyPhoneApplication?, number: String): String? {
        val container = app?.container ?: return null
        if (!container.settingsRepository.currentSettings.assistedDialingEnabled) return null
        val tm = runCatchingLogged { context.getSystemService(TelephonyManager::class.java) }.getOrNull()
            ?: return null
        val networkIso = runCatchingLogged { tm.networkCountryIso }.getOrNull()
        val homeIso = container.settingsRepository.resolveSimOrOverrideCountryIso()
        val rewritten = AssistedDialing.homeNumberAbroad(number, homeIso, networkIso) ?: return null
        val isSavedContact = runCatchingLogged { container.contactsRepository.isSavedPhoneNumber(number) }
            .getOrDefault(false)
        if (!isSavedContact) return null
        runCatchingLogged {
            Toast.makeText(
                context,
                "You're abroad, so calling $rewritten (added your home country code)",
                Toast.LENGTH_LONG,
            ).show()
        }
        return rewritten
    }

    internal fun isEmergencyDialNumber(context: Context, number: String): Boolean {
        if (PhoneNumberNormalizer.isEmergencyNumber(number)) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val tm = runCatchingLogged { context.getSystemService(TelephonyManager::class.java) }.getOrNull()
            if (tm != null && runCatchingLogged { tm.isEmergencyNumber(number) }.getOrDefault(false)) {
                return true
            }
        }
        return false
    }

    fun openSms(context: Context, rawNumber: String) {
        val clean = rawNumber.trim()
        if (clean.isEmpty()) return
        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", clean, null)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatchingLogged {
            context.startActivity(smsIntent)
        }.onFailure {
            Toast.makeText(context, "No messaging app available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun resolveRoutedPhoneAccountHandle(
        context: Context,
        telecomManager: TelecomManager?,
        app: MyPhoneApplication?,
        rawNumber: String,
        defaultCountryIso: String,
    ): PhoneAccountHandle? {
        if (telecomManager == null || app == null) return null
        val rules = app.container.settingsRepository.readSnapshotBlocking().simRoutingRules
        if (rules.isEmpty()) return null
        val availableSims = app.container.preferredSimRepository.getAvailableSimOptions(context)
        if (availableSims.isEmpty()) return null
        val tags = app.container.contactTagsRepository.getTagsForNumber(rawNumber, defaultCountryIso)
        val selected = SimRoutingEvaluator.selectTargetSim(
            rawNumber = rawNumber,
            contactTags = tags,
            rules = rules,
            availableSims = availableSims,
            defaultCountryIso = defaultCountryIso,
        ) ?: return null
        val handles = try {
            telecomManager.callCapablePhoneAccounts.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        return handles.firstOrNull { handle ->
            handle.id == selected.accountId &&
                handle.componentName.flattenToString() == selected.componentName
        } ?: handles.getOrNull(selected.index)
    }
}
