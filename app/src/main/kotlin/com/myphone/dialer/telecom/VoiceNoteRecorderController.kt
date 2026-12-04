package com.myphone.dialer.telecom

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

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
    private var recordingStartedMillis: Long = 0L
    private var recordingTickerJob: Job? = null
    private var onAutoStopCallback: ((number: String, filePath: String, durationSeconds: Int) -> Unit)? = null

    private val _isRecording = MutableStateFlow(false)
    val isRecordingFlow: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0)
    val recordingSecondsFlow: StateFlow<Int> = _recordingSeconds.asStateFlow()

    private val _playingNoteId = MutableStateFlow<Long?>(null)
    val playingNoteIdFlow: StateFlow<Long?> = _playingNoteId.asStateFlow()

    fun startRecording(
        rawNumber: String,
        outputFile: File,
        onAutoCompleted: ((number: String, filePath: String, durationSeconds: Int) -> Unit)? = null,
    ): Boolean {
        if (_isRecording.value) return false
        stopPlayback()
        runCatching { outputFile.parentFile?.mkdirs() }

        val backend = runCatching { recorderFactory() }.getOrNull() ?: return false
        val started = runCatching { backend.start(outputFile) }.getOrDefault(false)
        if (!started) {
            runCatching { backend.release() }
            return false
        }

        recorderBackend = backend
        currentOutputFile = outputFile
        currentTargetNumber = rawNumber
        recordingStartedMillis = nowProvider()
        onAutoStopCallback = onAutoCompleted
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
        _isRecording.value = false
        _recordingSeconds.value = 0

        if (backend != null) {
            runCatching { backend.stop() }
            runCatching { backend.release() }
        }
        return file?.let { it to elapsed }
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
        val backend = runCatching { playerFactory() }.getOrNull() ?: return false
        val started = runCatching {
            backend.start(filePath) {
                if (_playingNoteId.value == noteId) {
                    _playingNoteId.value = null
                    runCatching { playerBackend?.release() }
                    playerBackend = null
                }
            }
        }.getOrDefault(false)
        if (!started) {
            runCatching { backend.release() }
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
            runCatching { backend.stop() }
            runCatching { backend.release() }
        }
    }

    fun release() {
        if (_isRecording.value) {
            stopRecording()
        }
        stopPlayback()
    }

    private class AndroidMediaRecorderBackend(
        private val context: Context,
    ) : VoiceRecorderBackend {
        private var recorder: MediaRecorder? = null

        override fun start(outputFile: File): Boolean {
            return runCatching {
                val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                mr.setAudioSource(MediaRecorder.AudioSource.MIC)
                mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                mr.setMaxDuration(MAX_DURATION_SECONDS * 1000)
                mr.setOutputFile(outputFile.absolutePath)
                mr.prepare()
                mr.start()
                recorder = mr
                true
            }.getOrDefault(false)
        }

        override fun stop(): Boolean {
            return runCatching {
                recorder?.stop()
                true
            }.getOrDefault(false)
        }

        override fun release() {
            runCatching { recorder?.release() }
            recorder = null
        }
    }

    private class AndroidMediaPlayerBackend : VoicePlayerBackend {
        private var player: MediaPlayer? = null

        override fun start(filePath: String, onCompletion: () -> Unit): Boolean {
            return runCatching {
                val mp = MediaPlayer()
                mp.setDataSource(filePath)
                mp.setOnCompletionListener { onCompletion() }
                mp.prepare()
                mp.start()
                player = mp
                true
            }.getOrDefault(false)
        }

        override fun stop() {
            runCatching { player?.stop() }
        }

        override fun release() {
            runCatching { player?.release() }
            player = null
        }
    }

    companion object {
        const val MAX_DURATION_SECONDS = 60
    }
}
