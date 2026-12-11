package com.myphone.dialer.telecom

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import com.myphone.dialer.system.runCatchingLogged

interface VoiceRecorderBackend {
    fun start(outputFile: File): Boolean
    fun stop(): Boolean
    fun release()
}

interface VoicePlayerBackend {
    fun start(filePath: String, onCompletion: () -> Unit): Boolean
    fun stop()
    fun release()
}

/**
 * Offline voice memo recorder and player controller with injectable backends and a hard 60s cap.
 * Avoids throwing on devices without audio hardware or missing permissions.
 */
class VoiceNoteRecorderController(
    private val context: Context,
    private val recorderFactory: () -> VoiceRecorderBackend = { AndroidMediaRecorderBackend(context) },
    private val playerFactory: () -> VoicePlayerBackend = { AndroidMediaPlayerBackend() },
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var recorderBackend: VoiceRecorderBackend? = null
    private var playerBackend: VoicePlayerBackend? = null
    private var currentOutputFile: File? = null
    private var currentTargetNumber: String = ""
    private var currentTargetCallLogId: Long? = null
    private var currentTargetCallTimestampMillis: Long? = null
    private var recordingStartedMillis: Long = 0L
    private var recordingTickerJob: Job? = null
    private var onAutoStopCallback: ((number: String, filePath: String, durationSeconds: Int) -> Unit)? = null

    private val _isRecording = MutableStateFlow(false)
    val isRecordingFlow: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingTargetNumber = MutableStateFlow<String?>(null)
    val recordingTargetNumberFlow: StateFlow<String?> = _recordingTargetNumber.asStateFlow()

    private val _recordingTargetCallLogId = MutableStateFlow<Long?>(null)
    val recordingTargetCallLogIdFlow: StateFlow<Long?> = _recordingTargetCallLogId.asStateFlow()

    private val _recordingTargetCallTimestampMillis = MutableStateFlow<Long?>(null)
    val recordingTargetCallTimestampMillisFlow: StateFlow<Long?> = _recordingTargetCallTimestampMillis.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0)
    val recordingSecondsFlow: StateFlow<Int> = _recordingSeconds.asStateFlow()

    private val _playingNoteId = MutableStateFlow<Long?>(null)
    val playingNoteIdFlow: StateFlow<Long?> = _playingNoteId.asStateFlow()

    fun startRecording(
        rawNumber: String,
        outputFile: File,
        callLogId: Long? = null,
        callTimestampMillis: Long? = null,
        onAutoCompleted: ((number: String, filePath: String, durationSeconds: Int) -> Unit)? = null,
    ): Boolean {
        if (_isRecording.value) return false
        stopPlayback()
        runCatchingLogged { outputFile.parentFile?.mkdirs() }

        val backend = runCatchingLogged { recorderFactory() }.getOrNull() ?: return false
        val started = runCatchingLogged { backend.start(outputFile) }.getOrDefault(false)
        if (!started) {
            runCatchingLogged { backend.release() }
            return false
        }

        recorderBackend = backend
        currentOutputFile = outputFile
        currentTargetNumber = rawNumber
        currentTargetCallLogId = callLogId
        currentTargetCallTimestampMillis = callTimestampMillis
        recordingStartedMillis = nowProvider()
        onAutoStopCallback = onAutoCompleted
        _recordingTargetNumber.value = rawNumber
        _recordingTargetCallLogId.value = callLogId
        _recordingTargetCallTimestampMillis.value = callTimestampMillis
        _isRecording.value = true
        _recordingSeconds.value = 0

        recordingTickerJob?.cancel()
        recordingTickerJob = scope.launch {
            while (isActive && _isRecording.value) {
                delay(1000L)
                val elapsed = ((nowProvider() - recordingStartedMillis) / 1000L).toInt()
                    .coerceIn(0, MAX_DURATION_SECONDS)
                _recordingSeconds.value = elapsed
                if (elapsed >= MAX_DURATION_SECONDS) {
                    val saved = stopRecording()
                    if (saved != null) {
                        onAutoStopCallback?.invoke(currentTargetNumber, saved.first.absolutePath, saved.second)
                    }
                    break
                }
            }
        }
        return true
    }

    fun stopRecording(): Pair<File, Int>? {
        if (!_isRecording.value) return null
        recordingTickerJob?.cancel()
        recordingTickerJob = null

        val elapsed = ((nowProvider() - recordingStartedMillis) / 1000L).toInt()
            .coerceIn(1, MAX_DURATION_SECONDS)
        val file = currentOutputFile
        val backend = recorderBackend

        recorderBackend = null
        currentOutputFile = null
        currentTargetCallLogId = null
        currentTargetCallTimestampMillis = null
        _recordingTargetNumber.value = null
        _recordingTargetCallLogId.value = null
        _recordingTargetCallTimestampMillis.value = null
        _isRecording.value = false
        _recordingSeconds.value = 0

        val stoppedOk = if (backend != null) {
            runCatchingLogged { backend.stop() }.getOrDefault(false)
        } else {
            true
        }
        if (backend != null) {
            runCatchingLogged { backend.release() }
        }
        if (!stoppedOk || file == null || !file.exists() || file.length() <= 0L) {
            runCatchingLogged { file?.delete() }
            return null
        }
        return file to elapsed
    }

    fun togglePlayback(
        noteId: Long,
        filePath: String,
    ): Boolean {
        if (_playingNoteId.value == noteId) {
            stopPlayback()
            return false
        }
        stopPlayback()
        val backend = runCatchingLogged { playerFactory() }.getOrNull() ?: return false
        val started = runCatchingLogged {
            backend.start(filePath) {
                if (_playingNoteId.value == noteId) {
                    _playingNoteId.value = null
                    runCatchingLogged { playerBackend?.release() }
                    playerBackend = null
                }
            }
        }.getOrDefault(false)
        if (!started) {
            runCatchingLogged { backend.release() }
            return false
        }
        playerBackend = backend
        _playingNoteId.value = noteId
        return true
    }

    fun stopPlayback() {
        _playingNoteId.value = null
        val backend = playerBackend
        playerBackend = null
        if (backend != null) {
            runCatchingLogged { backend.stop() }
            runCatchingLogged { backend.release() }
        }
    }

    fun release() {
        if (_isRecording.value) {
            stopRecording()
        }
        stopPlayback()
        recordingTickerJob?.cancel()
        recordingTickerJob = null
        scope.cancel()
    }

    private class AndroidMediaRecorderBackend(
        private val context: Context,
    ) : VoiceRecorderBackend {
        private var recorder: MediaRecorder? = null

        override fun start(outputFile: File): Boolean {
            var mr: MediaRecorder? = null
            return runCatchingLogged {
                val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                mr = created
                created.setAudioSource(MediaRecorder.AudioSource.MIC)
                created.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                created.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                runCatchingLogged {
                    created.setAudioSamplingRate(44_100)
                    created.setAudioEncodingBitRate(96_000)
                }
                // Give MediaRecorder a 2s buffer beyond the coroutine auto-stop ticker so
                // recorder.stop() finishes cleanly at 60s instead of throwing after internal auto-stop.
                created.setMaxDuration(MAX_DURATION_SECONDS * 1000 + 2_000)
                created.setOutputFile(outputFile.absolutePath)
                created.prepare()
                created.start()
                recorder = created
                true
            }.onFailure {
                runCatchingLogged { mr?.release() }
                runCatchingLogged { outputFile.delete() }
            }.getOrDefault(false)
        }

        override fun stop(): Boolean {
            return runCatchingLogged {
                recorder?.stop()
                true
            }.getOrDefault(false)
        }

        override fun release() {
            runCatchingLogged { recorder?.release() }
            recorder = null
        }
    }

    private class AndroidMediaPlayerBackend : VoicePlayerBackend {
        private var player: MediaPlayer? = null

        override fun start(filePath: String, onCompletion: () -> Unit): Boolean {
            val file = File(filePath)
            if (!file.exists() || file.length() <= 0L) return false
            var createdMp: MediaPlayer? = null
            return runCatchingLogged {
                val mp = MediaPlayer().also { createdMp = it }
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                mp.setDataSource(filePath)
                mp.setOnCompletionListener { onCompletion() }
                mp.prepare()
                mp.start()
                player = mp
                true
            }.onFailure {
                runCatchingLogged { createdMp?.release() }
            }.getOrDefault(false)
        }

        override fun stop() {
            runCatchingLogged { player?.stop() }
        }

        override fun release() {
            runCatchingLogged { player?.release() }
            player = null
        }
    }

    companion object {
        const val MAX_DURATION_SECONDS = 60
    }
}
