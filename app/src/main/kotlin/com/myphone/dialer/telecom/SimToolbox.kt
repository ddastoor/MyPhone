package com.myphone.dialer.telecom

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.myphone.dialer.domain.sim.SimCheck
import com.myphone.dialer.domain.sim.SimUssdCodes
import com.myphone.dialer.system.runCatchingLogged

/** One SIM in the toolbox. */
data class SimInfo(
    val subscriptionId: Int,
    val label: String,
    val carrierName: String,
    val slotIndex: Int,
    /** The SIM's own number when Android knows it (often empty: then use "My number"). */
    val phoneNumber: String = "",
)

/**
 * SIM toolbox: lists the SIMs and runs a carrier USSD code on a chosen SIM (balance, data, own
 * number), showing the carrier's reply in MyPhone. No internet: USSD goes over the mobile network.
 */
object SimToolbox {

    private const val PREFS = "sim_toolbox_codes"

    fun hasPhoneStatePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    fun canRunUssd(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    fun listSims(context: Context): List<SimInfo> {
        if (!hasPhoneStatePermission(context)) return emptyList()
        return runCatchingLogged {
            val sm = context.getSystemService(SubscriptionManager::class.java) ?: return@runCatchingLogged emptyList()
            @Suppress("MissingPermission")
            val subs = sm.activeSubscriptionInfoList.orEmpty()
            subs.sortedBy { it.simSlotIndex }.map { info ->
                val number = readOwnNumber(context, sm, info.subscriptionId)
                    ?: @Suppress("DEPRECATION") info.number.orEmpty()
                SimInfo(
                    subscriptionId = info.subscriptionId,
                    label = info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${info.simSlotIndex + 1}",
                    carrierName = info.carrierName?.toString().orEmpty(),
                    slotIndex = info.simSlotIndex,
                    phoneNumber = number,
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun readOwnNumber(context: Context, sm: SubscriptionManager, subId: Int): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_NUMBERS) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed) return null
        return runCatchingLogged { sm.getPhoneNumber(subId) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** The code for [check] on this SIM: your edit if you made one, else the carrier default. */
    fun codeFor(context: Context, sim: SimInfo, check: SimCheck): String {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key(sim, check), null)
        return saved ?: SimUssdCodes.defaultsFor(sim.carrierName.ifBlank { sim.label })[check].orEmpty()
    }

    fun saveCode(context: Context, sim: SimInfo, check: SimCheck, code: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key(sim, check), code.trim())
            .apply()
    }

    private fun key(sim: SimInfo, check: SimCheck) = "${sim.carrierName.ifBlank { sim.label }}_${sim.slotIndex}_${check.name}"

    /**
     * Sends [code] as a USSD request on [sim] and reports the carrier's reply (or why it failed) on
     * the main thread. Single-reply codes only: menus that wait for an answer show their first screen.
     */
    fun runUssd(context: Context, sim: SimInfo, code: String, onResult: (success: Boolean, message: String) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        if (!SimUssdCodes.isValidCode(code)) {
            onResult(false, "That isn't a USSD code (it should look like *123#)")
            return
        }
        if (!canRunUssd(context)) {
            onResult(false, "Allow MyPhone to make calls to run SIM codes")
            return
        }
        val started = runCatchingLogged {
            val tm = context.getSystemService(TelephonyManager::class.java)?.createForSubscriptionId(sim.subscriptionId)
                ?: return@runCatchingLogged false
            @Suppress("MissingPermission")
            tm.sendUssdRequest(
                code.trim(),
                object : TelephonyManager.UssdResponseCallback() {
                    override fun onReceiveUssdResponse(telephonyManager: TelephonyManager, request: String, response: CharSequence) {
                        onResult(true, response.toString().trim())
                    }

                    override fun onReceiveUssdResponseFailed(telephonyManager: TelephonyManager, request: String, failureCode: Int) {
                        onResult(false, "The carrier didn't answer (code $failureCode). Try again, or check the code.")
                    }
                },
                main,
            )
            true
        }.getOrDefault(false)
        if (!started) onResult(false, "This phone couldn't send the code")
    }
}
