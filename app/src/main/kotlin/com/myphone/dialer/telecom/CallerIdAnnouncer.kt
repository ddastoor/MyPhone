package com.myphone.dialer.telecom

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.myphone.dialer.data.CallerIdAnnouncerMode
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

interface TtsBackend {
    fun speak(text: String)
    fun stop()
    fun shutdown()
}

/**
 * Offline on-device caller ID announcer using Android [TextToSpeech] with zero network requests.
 */
class CallerIdAnnouncer(
    private val context: Context,
    private val backendFactory: ((Context, () -> Unit) -> TtsBackend)? = null,
) {
    private var backend: TtsBackend? = null
    private var pendingText: String? = null
    private var isReady: Boolean = false
    private var announcedCallId: String? = null

    fun announceIfEligible(
        callId: String,
        displayName: String?,
        number: String?,
        mode: CallerIdAnnouncerMode,
        audioRoute: AudioRouteOption,
        pinnedNote: String? = null,
        whisperPinnedNoteOnHeadset: Boolean = false,
    ) {
        if (mode == CallerIdAnnouncerMode.NEVER) return
        if (announcedCallId == callId) return

        val audioManager = context.getSystemService(AudioManager::class.java)
        val ringerMode = runCatchingLogged { audioManager?.ringerMode }.getOrNull() ?: AudioManager.RINGER_MODE_NORMAL
        val hasHeadset = hasConnectedHeadset(audioManager, audioRoute)

        if (!shouldAnnounce(mode, ringerMode, audioRoute, hasHeadset)) {
            return
        }

        announcedCallId = callId
        val text = buildAnnouncementText(
            displayName = displayName,
            number = number,
            pinnedNote = pinnedNote,
            whisperPinnedNoteOnHeadset = whisperPinnedNoteOnHeadset,
            hasHeadsetConnected = hasHeadset,
        )

        val currentBackend = backend
        if (currentBackend != null) {
            if (isReady) {
                runCatchingLogged { currentBackend.speak(text) }
            } else {
                pendingText = text
            }
            return
        }

        pendingText = text
        isReady = false
        val created = runCatchingLogged {
            val factory = backendFactory ?: { ctx, onReady -> AndroidTtsBackend(ctx, onReady) }
            factory(context) {
                isReady = true
                val queued = pendingText
                pendingText = null
                if (!queued.isNullOrBlank()) {
                    runCatchingLogged { backend?.speak(queued) }
                }
            }
        }.getOrNull()

        backend = created
        if (isReady) {
            val queued = pendingText
            pendingText = null
            if (!queued.isNullOrBlank()) {
                runCatchingLogged { created?.speak(queued) }
            }
        }
    }

    fun stopAndShutdown() {
        announcedCallId = null
        pendingText = null
        isReady = false
        val current = backend
        backend = null
        if (current != null) {
            runCatchingLogged { current.stop() }
            runCatchingLogged { current.shutdown() }
        }
    }

    private fun hasConnectedHeadset(
        audioManager: AudioManager?,
        audioRoute: AudioRouteOption,
    ): Boolean {
        if (audioRoute == AudioRouteOption.BLUETOOTH || audioRoute == AudioRouteOption.WIRED_HEADSET) {
            return true
        }
        val devices = runCatchingLogged { audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
            ?: return false
        return devices.any { info -> isHeadsetDeviceType(info.type) }
    }

    private class AndroidTtsBackend(
        context: Context,
        private val onReady: () -> Unit,
    ) : TtsBackend {
        private var tts: TextToSpeech? = null

        init {
            runCatchingLogged {
                tts = TextToSpeech(context.applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        configureOfflineLocale()
                        onReady()
                    }
                }
            }
        }

        private fun configureOfflineLocale() {
            val engine = tts ?: return
            runCatchingLogged {
                val indiaLocale = Locale("en", "IN")
                val res = engine.setLanguage(indiaLocale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    val defaultRes = engine.setLanguage(Locale.getDefault())
                    if (defaultRes == TextToSpeech.LANG_MISSING_DATA || defaultRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale.US)
                    }
                }
            }
        }

        override fun speak(text: String) {
            val engine = tts ?: return
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "false")
            }
            runCatchingLogged {
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, "caller_id_announce")
            }
        }

        override fun stop() {
            runCatchingLogged { tts?.stop() }
        }

        override fun shutdown() {
            runCatchingLogged { tts?.shutdown() }
            tts = null
        }
    }

    companion object {
        private const val TYPE_HEARING_AID_CODE = 23
        private const val TYPE_BLE_HEADSET_CODE = 26

        internal fun isHeadsetDeviceType(deviceType: Int): Boolean = when (deviceType) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            TYPE_HEARING_AID_CODE,
            TYPE_BLE_HEADSET_CODE -> true
            else -> false
        }

        fun shouldAnnounce(
            mode: CallerIdAnnouncerMode,
            ringerMode: Int,
            audioRoute: AudioRouteOption,
            hasHeadsetConnected: Boolean,
        ): Boolean {
            if (mode == CallerIdAnnouncerMode.NEVER) return false
            if (ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
            return when (mode) {
                CallerIdAnnouncerMode.NEVER -> false
                CallerIdAnnouncerMode.HEADSET_ONLY ->
                    audioRoute == AudioRouteOption.BLUETOOTH ||
                        audioRoute == AudioRouteOption.WIRED_HEADSET ||
                        hasHeadsetConnected
                CallerIdAnnouncerMode.ALWAYS -> true
            }
        }

        const val MAX_WHISPER_NOTE_CHARS = 120

        fun buildAnnouncementText(
            displayName: String?,
            number: String?,
            pinnedNote: String? = null,
            whisperPinnedNoteOnHeadset: Boolean = false,
            hasHeadsetConnected: Boolean = false,
        ): String {
            val target = displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: number?.trim()?.takeIf { it.isNotEmpty() }
                ?: "unknown caller"
            val base = "Incoming call from $target"
            if (!whisperPinnedNoteOnHeadset || !hasHeadsetConnected) {
                return base
            }
            val cleanNote = pinnedNote
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return base
            val truncated = if (cleanNote.length > MAX_WHISPER_NOTE_CHARS) {
                cleanNote.take(MAX_WHISPER_NOTE_CHARS).trimEnd()
            } else {
                cleanNote
            }
            return "$base. Note: $truncated"
        }
    }
}

/**
 * Some phones ship without a working text-to-speech voice (or without one for any of our languages),
 * so "announce caller" would stay silent. Checked when the user turns announcements on.
 */
object TtsAvailabilityProbe {

    fun check(context: Context, onResult: (Boolean) -> Unit) {
        val appContext = context.applicationContext
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val holder = arrayOfNulls<TextToSpeech>(1)
        val created = runCatchingLogged {
            holder[0] = TextToSpeech(appContext) { status ->
                val engine = holder[0]
                val ok = status == TextToSpeech.SUCCESS && engine != null &&
                    listOf(Locale("en", "IN"), Locale.getDefault(), Locale.US).any { locale ->
                        runCatchingLogged { engine.isLanguageAvailable(locale) }
                            .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE
                    }
                runCatchingLogged { engine?.shutdown() }
                mainHandler.post { onResult(ok) }
            }
        }.isSuccess
        if (!created) mainHandler.post { onResult(false) }
    }

    /** Opens the phone's text-to-speech settings (or the voice-data installer). */
    fun openTtsSettings(context: Context) {
        val candidates = listOf(
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
            Intent(android.provider.Settings.ACTION_SETTINGS),
        )
        for (intent in candidates) {
            val started = runCatchingLogged {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (started) return
        }
    }
}
