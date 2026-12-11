package com.myphone.dialer.telecom

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import com.myphone.dialer.system.runCatchingLogged

/**
 * Opt-in "Resume music after calls": notes whether something was playing when the first call
 * started, and once the last call ends sends a single Play to the media app if it hasn't resumed by
 * itself. Never sends Play when nothing was playing, so it can't start music out of the blue.
 */
object MusicResumer {

    const val RESUME_DELAY_MILLIS = 1_500L

    @Volatile
    private var wasPlayingBeforeCalls = false

    internal val wasPlaying: Boolean get() = wasPlayingBeforeCalls

    /** Times Play was sent (for tests; Android doesn't report media keys back). */
    @Volatile
    internal var resumesSent = 0

    fun onCallAdded(context: Context, callCount: Int) {
        if (callCount != 1) return
        wasPlayingBeforeCalls = runCatchingLogged {
            context.getSystemService(AudioManager::class.java)?.isMusicActive == true
        }.getOrDefault(false)
    }

    fun onAllCallsEnded(context: Context, enabled: Boolean, handler: Handler = Handler(Looper.getMainLooper())) {
        val shouldResume = enabled && wasPlayingBeforeCalls
        wasPlayingBeforeCalls = false
        if (!shouldResume) return
        val appContext = context.applicationContext
        handler.postDelayed({ resumeIfStillPaused(appContext) }, RESUME_DELAY_MILLIS)
    }

    internal fun resumeIfStillPaused(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        if (audio.isMusicActive) return false
        return runCatchingLogged {
            val now = SystemClock.uptimeMillis()
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
            resumesSent++
            true
        }.getOrDefault(false)
    }

    internal fun clear() {
        wasPlayingBeforeCalls = false
        resumesSent = 0
    }
}
