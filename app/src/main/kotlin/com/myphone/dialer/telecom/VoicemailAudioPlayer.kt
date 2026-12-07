package com.myphone.dialer.telecom

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper

/**
 * Safe wrapper around [MediaPlayer] for visual voicemail playback with Speaker/Earpiece routing
 * and graceful fallback to the simulated scrubber when no playable URI exists.
 */
class VoicemailAudioPlayer(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var progressRunnable: Runnable? = null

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

        val uri = runCatching { Uri.parse(contentUriString) }.getOrNull()
        if (uri == null) {
            onFallbackToSimulated()
            return
        }

        var createdPlayer: MediaPlayer? = null
        val started = runCatching {
            setSpeakerEnabled(useSpeaker)
            val player = MediaPlayer().also { createdPlayer = it }.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(
                            if (useSpeaker) AudioAttributes.USAGE_MEDIA
                            else AudioAttributes.USAGE_VOICE_COMMUNICATION
                        )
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
                start()
            }
            mediaPlayer = player

            val ticker = object : Runnable {
                override fun run() {
                    val active = mediaPlayer ?: return
                    val duration = runCatching { active.duration }.getOrDefault(0)
                    val position = runCatching { active.currentPosition }.getOrDefault(0)
                    if (duration > 0) {
                        onProgress((position.toFloat() / duration.toFloat()).coerceIn(0f, 1f))
                    }
                    if (runCatching { active.isPlaying }.getOrDefault(false)) {
                        handler.postDelayed(this, 150L)
                    }
                }
            }
            progressRunnable = ticker
            handler.post(ticker)
            true
        }.onFailure {
            runCatching { createdPlayer?.release() }
        }.getOrDefault(false)

        if (!started) {
            stop()
            onFallbackToSimulated()
        }
    }

    @Suppress("DEPRECATION")
    fun setSpeakerEnabled(enabled: Boolean) {
        runCatching {
            val am = context.getSystemService(AudioManager::class.java) ?: return
            am.mode = if (enabled) AudioManager.MODE_NORMAL else AudioManager.MODE_IN_COMMUNICATION
            am.isSpeakerphoneOn = enabled
        }
    }

    @Suppress("DEPRECATION")
    fun stop() {
        progressRunnable?.let { handler.removeCallbacks(it) }
        progressRunnable = null
        val hadActivePlayer = mediaPlayer != null
        mediaPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) player.stop()
            }
            runCatching { player.release() }
        }
        mediaPlayer = null
        if (hadActivePlayer) {
            runCatching {
                val am = context.getSystemService(AudioManager::class.java)
                am?.mode = AudioManager.MODE_NORMAL
                am?.isSpeakerphoneOn = false
            }
        }
    }

    fun release() {
        stop()
        runCatching {
            val am = context.getSystemService(AudioManager::class.java)
            am?.mode = AudioManager.MODE_NORMAL
        }
    }
}
