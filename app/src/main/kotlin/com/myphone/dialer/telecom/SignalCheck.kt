package com.myphone.dialer.telecom

import android.annotation.SuppressLint
import android.content.Context
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.annotation.VisibleForTesting
import com.myphone.dialer.system.runCatchingLogged

/** "No mobile signal" = every SIM reports no service. Unknown (no permission, no SIM info) counts as fine. */
object SignalCheck {

    @VisibleForTesting
    internal var override: Boolean? = null

    @SuppressLint("MissingPermission") // Guarded: any SecurityException means "unknown", so no prompt.
    fun hasNoMobileService(context: Context): Boolean {
        override?.let { return it }
        return runCatchingLogged {
            val telephony = context.getSystemService(TelephonyManager::class.java) ?: return@runCatchingLogged false
            val subscriptions = context.getSystemService(SubscriptionManager::class.java)
                ?.activeSubscriptionInfoList
                .orEmpty()
            val states = if (subscriptions.isEmpty()) {
                listOfNotNull(telephony.serviceState?.state)
            } else {
                subscriptions.mapNotNull { telephony.createForSubscriptionId(it.subscriptionId).serviceState?.state }
            }
            noServiceIn(states)
        }.getOrDefault(false)
    }

    internal fun noServiceIn(states: List<Int>): Boolean =
        states.isNotEmpty() && states.none { it == ServiceState.STATE_IN_SERVICE }
}
