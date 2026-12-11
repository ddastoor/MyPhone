package com.myphone.dialer.telecom

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import com.myphone.dialer.data.VipUrgentRingMode
import com.myphone.dialer.system.runCatchingLogged

/**
 * Plays an audible alarm-stream ringtone when an urgent VIP call arrives while
 * the device is on Vibrate, Silent, or low ring volume, and stops cleanly on
 * Flip-to-Silence, Volume press, Answer, or Disconnect.
 */
class VipUrgentRingerController(
    private val context: Context,
) {
    private var mediaPlayer: MediaPlayer? = null
    private var activeCallId: String? = null

    fun startIfEligible(
        callId: String,
        mode: VipUrgentRingMode,
        isVip: Boolean,
        isRepeatWithin2Min: Boolean,
    ): Boolean {
        if (activeCallId == callId && mediaPlayer != null) return true
        val am = runCatchingLogged { context.getSystemService(AudioManager::class.java) }.getOrNull()
        val ringerMode = am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        val ringVolume = runCatchingLogged { am?.getStreamVolume(AudioManager.STREAM_RING) ?: 1 }.getOrDefault(1)
        val maxRingVolume = runCatchingLogged { am?.getStreamMaxVolume(AudioManager.STREAM_RING) ?: 7 }.getOrDefault(7)

        if (!shouldTriggerUrgentRing(
                mode = mode,
                isVip = isVip,
                isRepeatWithin2Min = isRepeatWithin2Min,
                ringerMode = ringerMode,
                ringVolume = ringVolume,
                maxRingVolume = maxRingVolume,
            )
        ) {
            return false
        }

        stop()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: return false

        var createdMp: MediaPlayer? = null
        val started = runCatchingLogged {
            val mp = MediaPlayer().also { createdMp = it }.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = mp
            activeCallId = callId
            true
        }.getOrElse {
            runCatchingLogged { createdMp?.release() }
            stop()
            false
        }
        return started
    }

    fun stop() {
        activeCallId = null
        val mp = mediaPlayer ?: return
        mediaPlayer = null
        runCatchingLogged {
            if (mp.isPlaying) {
                mp.stop()
            }
        }
        runCatchingLogged { mp.release() }
    }

    companion object {
        const val VIP_REPEAT_WINDOW_MILLIS: Long = 120_000L

        fun shouldTriggerUrgentRing(
            mode: VipUrgentRingMode,
            isVip: Boolean,
            isRepeatWithin2Min: Boolean,
            ringerMode: Int,
            ringVolume: Int,
            maxRingVolume: Int,
        ): Boolean {
            if (!isVip || mode == VipUrgentRingMode.OFF) return false
            val isMutedOrLow = ringerMode != AudioManager.RINGER_MODE_NORMAL ||
                (maxRingVolume > 0 && ringVolume * 3 <= maxRingVolume)
            if (!isMutedOrLow) return false
            return when (mode) {
                VipUrgentRingMode.EVERY_VIP_CALL -> true
                VipUrgentRingMode.SECOND_CALL_WITHIN_2M -> isRepeatWithin2Min
                VipUrgentRingMode.OFF -> false
            }
        }
    }
}
