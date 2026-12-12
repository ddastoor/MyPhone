package com.myphone.dialer.telecom

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import java.util.concurrent.ConcurrentHashMap
import com.myphone.dialer.system.runCatchingLogged

data class FocusShieldReplyResult(
    val triggered: Boolean,
    val sentDirectly: Boolean,
    val postedNotification: Boolean,
    val message: String,
)

/**
 * Coordinates safe Focus Shield missed/silenced-call replies strictly for saved non-VIP, non-spam contacts.
 */
object FocusShieldReplyHelper {

    internal const val DEDUP_WINDOW_MS: Long = 120_000L
    private val recentReplyAtByKey = ConcurrentHashMap<String, Long>()

    internal fun clearRecentReplies() {
        recentReplyAtByKey.clear()
    }

    fun isEligibleForReply(
        strictFocusShieldActive: Boolean,
        autoReplyEnabled: Boolean,
        isSavedContact: Boolean,
        isSpam: Boolean,
        isVipContact: Boolean = false,
    ): Boolean {
        return strictFocusShieldActive &&
            autoReplyEnabled &&
            isSavedContact &&
            !isSpam &&
            !isVipContact
    }

    fun handleShieldedSavedContactCall(
        context: Context,
        rawNumber: String?,
        displayName: String?,
        replyMessage: String,
        strictFocusShieldActive: Boolean,
        autoReplyEnabled: Boolean,
        isSavedContact: Boolean,
        isSpam: Boolean,
        isVipContact: Boolean = false,
        defaultCountryIso: String = "US",
        directSendHook: ((number: String, message: String) -> Boolean)? = null,
        nowMillis: Long = System.currentTimeMillis(),
        // The SIM that received the call: the reply comes from the number they called.
        subscriptionId: Int? = null,
    ): FocusShieldReplyResult? {
        val number = rawNumber?.trim().orEmpty()
        if (number.isEmpty()) return null
        if (!isEligibleForReply(
                strictFocusShieldActive = strictFocusShieldActive,
                autoReplyEnabled = autoReplyEnabled,
                isSavedContact = isSavedContact,
                isSpam = isSpam,
                isVipContact = isVipContact,
            )
        ) {
            return null
        }

        val dedupKey = PhoneNumberNormalizer.normalizeLookupKey(number, defaultCountryIso)
            .ifBlank { number }
        if (directSendHook == null) {
            val previousSentAt = recentReplyAtByKey[dedupKey]
            if (previousSentAt != null && (nowMillis - previousSentAt) in 0L until DEDUP_WINDOW_MS) {
                return null
            }
        }

        val cleanMessage = replyMessage.trim()
            .ifEmpty { "In Focus Mode right now - please message me if urgent." }

        val sentDirectly = if (directSendHook != null) {
            runCatchingLogged { directSendHook(number, cleanMessage) }.getOrDefault(false)
        } else {
            val hasSendSms = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.SEND_SMS,
            ) == PackageManager.PERMISSION_GRANTED
            if (hasSendSms) {
                runCatchingLogged {
                    val baseManager = context.getSystemService(SmsManager::class.java)
                        ?: @Suppress("DEPRECATION") SmsManager.getDefault()
                    // Reply from the SIM the call came in on (Android 12+ API, older static call below).
                    val smsManager = subscriptionId?.takeIf { it >= 0 }
                        ?.let { id ->
                            runCatching {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    baseManager.createForSubscriptionId(id)
                                } else {
                                    @Suppress("DEPRECATION")
                                    SmsManager.getSmsManagerForSubscriptionId(id)
                                }
                            }.getOrNull()
                        }
                        ?: baseManager
                    // A failed send (no signal, no SMS SIM picked) posts a "tap to send" notification.
                    smsManager.sendTextMessage(
                        number,
                        null,
                        cleanMessage,
                        SmsSendReporter.sentIntent(context, number, cleanMessage),
                        null,
                    )
                    true
                }.getOrDefault(false)
            } else {
                false
            }
        }

        val postedNotification = if (!sentDirectly) {
            CallNotificationManager.showFocusShieldReplyNotification(
                context = context,
                rawNumber = number,
                displayName = displayName,
                message = cleanMessage,
                defaultCountryIso = defaultCountryIso,
            )
        } else {
            false
        }

        if (directSendHook == null && (sentDirectly || postedNotification)) {
            recentReplyAtByKey[dedupKey] = nowMillis
        }

        return FocusShieldReplyResult(
            triggered = true,
            sentDirectly = sentDirectly,
            postedNotification = postedNotification,
            message = cleanMessage,
        )
    }
}
