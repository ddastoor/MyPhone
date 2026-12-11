package com.myphone.dialer.telecom

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.myphone.dialer.data.FlashOnRingMode
import com.myphone.dialer.data.VibrationPatternType
import com.myphone.dialer.system.runCatchingLogged

/**
 * Controls incoming-call custom alerts safely across Android 10–16+ OEM devices:
 * - Rear camera torch blink (CameraManager.setTorchMode — requires ZERO CAMERA permission)
 * - Per-contact / per-tag tactile vibration waveforms
 * - Optional per-contact custom local ringtone playback
 *
 * Always call [stopAll] on answer, decline, flip-to-silence, volume-key silence, or call end.
 */
class IncomingAlertController(
    private val context: Context,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var torchCameraId: String? = null
    private var flashRunning = false
    private var torchOn = false
    private var customVibrating = false
    private var activeRingtone: Ringtone? = null
    private var activeCallId: String? = null

    private val flashRunnable = object : Runnable {
        override fun run() {
            if (!flashRunning) return
            val camId = torchCameraId ?: return
            torchOn = !torchOn
            setTorchSafe(camId, torchOn)
            handler.postDelayed(this, if (torchOn) 240L else 520L)
        }
    }

    fun startForIncomingCall(
        flashMode: FlashOnRingMode,
        isVip: Boolean,
        vibrationPattern: VibrationPatternType,
        customRingtoneUri: String?,
        isSilenced: Boolean,
        callId: String = "",
    ) {
        if (isSilenced) {
            stopAll()
            return
        }
        if (callId.isNotEmpty() && activeCallId == callId) {
            return
        }
        stopAll()
        if (callId.isNotEmpty()) {
            activeCallId = callId
        }

        val audioManager = context.getSystemService(AudioManager::class.java)
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

        if (shouldBlinkFlash(flashMode, ringerMode, isVip)) {
            startFlashBlink()
        }

        if (vibrationPattern != VibrationPatternType.DEFAULT &&
            ringerMode != AudioManager.RINGER_MODE_SILENT
        ) {
            startCustomVibration(vibrationPattern)
        }

        if (!customRingtoneUri.isNullOrBlank() &&
            ringerMode == AudioManager.RINGER_MODE_NORMAL
        ) {
            startCustomRingtone(customRingtoneUri)
        }
    }

    fun stopAll() {
        activeCallId = null
        stopFlashBlink()
        stopCustomVibration()
        stopCustomRingtone()
    }

    private fun startFlashBlink() {
        val camId = findRearFlashCameraId() ?: return
        torchCameraId = camId
        flashRunning = true
        torchOn = false
        handler.post(flashRunnable)
    }

    private fun stopFlashBlink() {
        flashRunning = false
        handler.removeCallbacks(flashRunnable)
        val camId = torchCameraId
        if (torchOn && camId != null) {
            setTorchSafe(camId, false)
        }
        torchOn = false
    }

    private fun findRearFlashCameraId(): String? = runCatchingLogged {
        val cm = context.getSystemService(CameraManager::class.java) ?: return null
        cm.cameraIdList.firstOrNull { id ->
            val chars = cm.getCameraCharacteristics(id)
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
            hasFlash && lensFacing == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    private fun setTorchSafe(cameraId: String, enabled: Boolean) {
        runCatchingLogged {
            val cm = context.getSystemService(CameraManager::class.java) ?: return
            cm.setTorchMode(cameraId, enabled)
        }
    }

    private fun startCustomVibration(pattern: VibrationPatternType) {
        runCatchingLogged {
            val vibrator = resolveVibrator() ?: return
            if (!vibrator.hasVibrator()) return
            val effect = VibrationEffect.createWaveform(pattern.waveformTimings, 0)
            vibrator.vibrate(effect)
            customVibrating = true
        }
    }

    private fun stopCustomVibration() {
        if (!customVibrating) return
        customVibrating = false
        runCatchingLogged {
            resolveVibrator()?.cancel()
        }
    }

    private fun resolveVibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    private fun startCustomRingtone(uriString: String) {
        runCatchingLogged {
            val uri = Uri.parse(uriString)
            val ringtone = RingtoneManager.getRingtone(context, uri) ?: return
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone.isLooping = true
            }
            ringtone.play()
            activeRingtone = ringtone
        }
    }

    private fun stopCustomRingtone() {
        runCatchingLogged {
            activeRingtone?.stop()
        }
        activeRingtone = null
    }

    companion object {
        fun shouldBlinkFlash(
            mode: FlashOnRingMode,
            ringerMode: Int,
            isVip: Boolean,
        ): Boolean = when (mode) {
            FlashOnRingMode.OFF -> false
            FlashOnRingMode.SILENT_AND_VIBRATE ->
                ringerMode == AudioManager.RINGER_MODE_SILENT ||
                    ringerMode == AudioManager.RINGER_MODE_VIBRATE
            FlashOnRingMode.VIP_ONLY -> isVip
            FlashOnRingMode.ALL_CALLS -> true
        }
    }
}
