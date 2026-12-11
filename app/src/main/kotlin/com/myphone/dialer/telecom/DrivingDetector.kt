package com.myphone.dialer.telecom

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.myphone.dialer.system.runCatchingLogged
import java.util.Locale

/**
 * "Am I driving?" for the driving auto-reply, with no location and no internet: Android Auto (or
 * car mode) is on, or the phone is connected to a Bluetooth audio device whose name looks like a car.
 */
object DrivingDetector {

    const val AUTO_REPLY_MESSAGE = "Driving right now. I'll call you back when I stop."

    /** Words car stereos and car-makers' Bluetooth names usually contain. */
    private val CAR_NAME_HINTS = listOf(
        "car", "auto", "uconnect", "sync", "mylink", "mbux", "bmw", "audi", "mercedes", "toyota", "honda",
        "hyundai", "kia", "maruti", "suzuki", "tata", "mahindra", "ford", "volkswagen", "vw ", "skoda",
        "renault", "nissan", "jeep", "volvo", "lexus", "tesla", "mg ", "porsche", "subaru", "mazda",
        "peugeot", "citroen", "chevrolet", "opel", "seat", "cupra", "byd", "polestar",
    )

    fun isDriving(context: Context): Boolean = isCarMode(context) || hasCarBluetooth(context)

    fun isCarMode(context: Context): Boolean = runCatchingLogged {
        context.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_CAR
    }.getOrDefault(false)

    private fun hasCarBluetooth(context: Context): Boolean = runCatchingLogged {
        val audio = context.getSystemService(AudioManager::class.java) ?: return@runCatchingLogged false
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
            (device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) &&
                looksLikeCar(device.productName?.toString())
        }
    }.getOrDefault(false)

    internal fun looksLikeCar(deviceName: String?): Boolean {
        val name = " " + (deviceName ?: return false).lowercase(Locale.ROOT) + " "
        return CAR_NAME_HINTS.any { hint ->
            if (hint.endsWith(" ")) name.contains(" $hint") else Regex("\\b${Regex.escape(hint)}\\b").containsMatchIn(name)
        }
    }
}
