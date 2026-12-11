package com.myphone.dialer.telecom

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.telephony.TelephonyManager
import com.myphone.dialer.system.runCatchingLogged

/**
 * The number long-press 1 and "Call voicemail" dial: the user's own number if they set one,
 * otherwise the voicemail number the carrier put on the SIM (works on Jio, Airtel, Vodafone...).
 */
object VoicemailNumberResolver {

    /** MyPhone's old built-in default (Verizon's access code): treated as "not set" when the SIM has one. */
    const val LEGACY_DEFAULT = "*86"

    fun resolve(context: Context, configured: String): String? {
        val custom = configured.trim()
        if (custom.isNotEmpty() && custom != LEGACY_DEFAULT) return custom
        val carrier = carrierVoicemailNumber(context)
        if (!carrier.isNullOrEmpty()) return carrier
        return custom.ifEmpty { null }
    }

    fun carrierVoicemailNumber(context: Context): String? {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        return runCatchingLogged {
            context.getSystemService(TelephonyManager::class.java)?.voiceMailNumber?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }
}
