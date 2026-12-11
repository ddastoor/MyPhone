package com.myphone.dialer.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import com.myphone.dialer.system.runCatchingLogged

/**
 * Reliable dialpad & keypad haptic feedback helper across Android 10–16 and OEM skins.
 *
 * Uses [VibratorManager]/[Vibrator] directly with `EFFECT_CLICK` / `EFFECT_HEAVY_CLICK`
 * (and `USAGE_HARDWARE_FEEDBACK` on API 33+) so toggling MyPhone's in-app "Haptic feedback"
 * setting delivers crisp tactile ticks even when Android's global "Touch feedback" toggle is off
 * or attenuated by an OEM skin (Samsung One UI, Xiaomi HyperOS, OnePlus OxygenOS, etc.).
 */
object DialpadHapticHelper {

    internal const val KEY_TAP_FALLBACK_MS = 18L
    internal const val LONG_PRESS_FALLBACK_MS = 32L

    fun performKeyTap(
        context: Context,
        view: View? = null,
        enabled: Boolean = true,
    ): Boolean {
        if (!enabled) return false
        val vibrated = vibrateDirectly(
            context = context,
            predefinedEffect = VibrationEffect.EFFECT_CLICK,
            fallbackDurationMs = KEY_TAP_FALLBACK_MS,
        )
        if (vibrated) return true
        return view?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) == true
    }

    fun performLongPress(
        context: Context,
        view: View? = null,
        enabled: Boolean = true,
    ): Boolean {
        if (!enabled) return false
        val vibrated = vibrateDirectly(
            context = context,
            predefinedEffect = VibrationEffect.EFFECT_HEAVY_CLICK,
            fallbackDurationMs = LONG_PRESS_FALLBACK_MS,
        )
        if (vibrated) return true
        return view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) == true
    }

    private fun vibrateDirectly(
        context: Context,
        predefinedEffect: Int,
        fallbackDurationMs: Long,
    ): Boolean {
        val vibrator = resolveVibrator(context) ?: return false
        if (!runCatchingLogged { vibrator.hasVibrator() }.getOrDefault(false)) return false

        val predefinedUnsupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            runCatchingLogged {
                vibrator.areAllEffectsSupported(predefinedEffect) == Vibrator.VIBRATION_EFFECT_SUPPORT_NO
            }.getOrDefault(false)

        val effect = if (predefinedUnsupported) {
            VibrationEffect.createOneShot(fallbackDurationMs, VibrationEffect.DEFAULT_AMPLITUDE)
        } else {
            runCatchingLogged {
                VibrationEffect.createPredefined(predefinedEffect)
            }.getOrElse {
                VibrationEffect.createOneShot(fallbackDurationMs, VibrationEffect.DEFAULT_AMPLITUDE)
            }
        }

        return runCatchingLogged {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK)
                vibrator.vibrate(effect, attrs)
            } else {
                vibrator.vibrate(effect)
            }
            true
        }.getOrDefault(false)
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        return runCatchingLogged {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
        }.getOrNull()
    }
}
