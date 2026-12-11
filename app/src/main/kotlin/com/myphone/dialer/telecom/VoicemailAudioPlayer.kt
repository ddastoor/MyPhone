package com.myphone.dialer.telecom

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.myphone.dialer.system.runCatchingLogged

/**
 * Safe wrapper around [MediaPlayer] for visual voicemail playback with Speaker/Earpiece routing
 * and graceful fallback to the simulated scrubber when no playable URI exists.
 */
class VoicemailAudioPlayer(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var progressRunnable: Runnable? = null
    private var audioModeModified: Boolean = false

    fun play(
        contentUriString: String?,
        useSpeaker: Boolean,
        onProgress: (Float) -> Unit,
        onCompleted: () -> Unit,
        onFallbackToSimulated: () -> Unit,
    ) {
        stop()

        if (contentUriString.isNullOrBlank()) {
            onFallbackToSimulated()
            return
        }

        val uri = runCatchingLogged { Uri.parse(contentUriString) }.getOrNull()
        if (uri == null) {
            onFallbackToSimulated()
            return
        }

        var createdPlayer: MediaPlayer? = null
        val started = runCatchingLogged {
            val player = MediaPlayer().also { createdPlayer = it }.apply {
                // Always use USAGE_VOICE_COMMUNICATION so live Speaker <-> Earpiece switching
                // works smoothly mid-playback on Android 10–16 without restarting MediaPlayer.
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(context, uri)
                prepare()
                setOnCompletionListener {
                    stop()
                    onProgress(1f)
                    onCompleted()
                }
            }
            setSpeakerEnabled(useSpeaker)
            player.start()
            mediaPlayer = player

            val ticker = object : Runnable {
                override fun run() {
                    val active = mediaPlayer ?: return
                    val duration = runCatchingLogged { active.duration }.getOrDefault(0)
                    val position = runCatchingLogged { active.currentPosition }.getOrDefault(0)
                    if (duration > 0) {
                        onProgress((position.toFloat() / duration.toFloat()).coerceIn(0f, 1f))
                    }
                    if (runCatchingLogged { active.isPlaying }.getOrDefault(false)) {
                        handler.postDelayed(this, 150L)
                    }
                }
            }
            progressRunnable = ticker
            handler.post(ticker)
            true
        }.onFailure {
            runCatchingLogged { createdPlayer?.release() }
        }.getOrDefault(false)

        if (!started) {
            stop()
            onFallbackToSimulated()
        }
    }

    @Suppress("DEPRECATION")
    fun setSpeakerEnabled(enabled: Boolean) {
        runCatchingLogged {
            val am = context.getSystemService(AudioManager::class.java) ?: return
            am.mode = if (enabled) AudioManager.MODE_NORMAL else AudioManager.MODE_IN_COMMUNICATION
            audioModeModified = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetType = if (enabled) {
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } else {
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
                val device = am.availableCommunicationDevices.firstOrNull { it.type == targetType }
                if (device != null) {
                    am.setCommunicationDevice(device)
                } else {
                    am.clearCommunicationDevice()
                }
            }
            am.isSpeakerphoneOn = enabled
        }
    }

    @Suppress("DEPRECATION")
    fun stop() {
        progressRunnable?.let { handler.removeCallbacks(it) }
        progressRunnable = null
        val hadActivePlayer = mediaPlayer != null
        mediaPlayer?.let { player ->
            runCatchingLogged {
                if (player.isPlaying) player.stop()
            }
            runCatchingLogged { player.release() }
        }
        mediaPlayer = null
        if (hadActivePlayer || audioModeModified) {
            audioModeModified = false
            runCatchingLogged {
                val am = context.getSystemService(AudioManager::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am?.clearCommunicationDevice()
                }
                am?.isSpeakerphoneOn = false
                am?.mode = AudioManager.MODE_NORMAL
            }
        }
    }

    fun release() {
        stop()
    }
}
