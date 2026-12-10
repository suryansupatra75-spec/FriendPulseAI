package com.friendpulse.ai.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.content.ContextCompat
import com.friendpulse.ai.ai.ElevenLabsTtsClient
import com.friendpulse.ai.ai.VoiceCommandHelper
import com.friendpulse.ai.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class VoiceState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

/**
 * Coordinates hands-free continuous SpeechRecognizer listening and TextToSpeech playback
 * on the Android main Looper, supporting voice stop commands and automatic loop restart.
 */
class VoiceFriendController(
    context: Context,
    private val settingsStore: SettingsStore
) {

    private val appContext: Context = context.applicationContext ?: context
    private val mainHandler = Handler(Looper.getMainLooper())
    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _voiceState = MutableStateFlow(VoiceState.IDLE)
    val voiceState: StateFlow<VoiceState> = _voiceState.asStateFlow()

    private val _continuousMode = MutableStateFlow(false)
    val continuousMode: StateFlow<Boolean> = _continuousMode.asStateFlow()

    private val _lastHeardText = MutableStateFlow("")
    val lastHeardText: StateFlow<String> = _lastHeardText.asStateFlow()

    private val _statusNote = MutableStateFlow<String?>(null)
    val statusNote: StateFlow<String?> = _statusNote.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _callStartedAtMs = MutableStateFlow<Long?>(null)
    val callStartedAtMs: StateFlow<Long?> = _callStartedAtMs.asStateFlow()

    private val _currentSpokenText = MutableStateFlow("")
    val currentSpokenText: StateFlow<String> = _currentSpokenText.asStateFlow()

    private val elevenLabsClient = ElevenLabsTtsClient()
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var speechToken = 0L

    private data class QueuedSpeech(
        val rawText: String,
        val spokenText: String,
        val languageTag: String,
        val token: Long,
        val onComplete: (() -> Unit)?
    )

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeTempAudioFile: File? = null
    private var activeMediaCompletion: (() -> Unit)? = null
    private var ttsSynthesisJob: Job? = null
    private var ttsInitializing = false
    private var ttsReady = false
    private var ttsFailed = false

    private var sessionToken = 0L
    private var recognizerAttemptId = 0L
    private var utteranceCounter = 0L
    private var activeUtteranceId: String? = null
    private var activeUtteranceCallback: (() -> Unit)? = null
    private var pendingQueuedSpeech: QueuedSpeech? = null

    private var activeTranscriptHandler: (suspend (String) -> String)? = null
    private var transcriptJob: Job? = null
    private var pendingRestartRunnable: Runnable? = null

    private var consecutiveRecoverableErrors = 0
    private var consecutiveHardErrors = 0
    private var fastCallVoiceMode = false

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startCallSession(
        spokenCallMode: Boolean = true,
        onTranscript: suspend (String) -> String
    ) {
        runOnMain {
            _isMuted.value = false
            _callStartedAtMs.value = System.currentTimeMillis()
        }
        startContinuousVoice(spokenCallMode = spokenCallMode, onTranscript = onTranscript)
    }

    fun endCallSession() {
        runOnMain {
            _callStartedAtMs.value = null
            _isMuted.value = false
            fastCallVoiceMode = false
        }
        stopVoice(speakGoodbye = false)
    }

    fun toggleMute(): Boolean {
        val nextMuted = !_isMuted.value
        runOnMain {
            _isMuted.value = nextMuted
            if (nextMuted) {
                cancelScheduledRestart()
                destroyRecognizer()
                if (_voiceState.value == VoiceState.LISTENING) {
                    _voiceState.value = VoiceState.IDLE
                }
                if (_continuousMode.value) {
                    _statusNote.value = "Mic Muted"
                }
            } else if (_continuousMode.value) {
                _statusNote.value = "Listening... (say 'stop' to end)"
                if (_voiceState.value == VoiceState.IDLE &&
                    transcriptJob?.isActive != true &&
                    ttsSynthesisJob?.isActive != true &&
                    activeUtteranceId == null &&
                    mediaPlayer == null
                ) {
                    startListeningCycle(sessionToken)
                }
            }
        }
        return nextMuted
    }

    fun startContinuousVoice(
        spokenCallMode: Boolean = false,
        onTranscript: suspend (String) -> String
    ) {
        runOnMain {
            ttsFailed = false
            if (!hasRecordAudioPermission()) {
                _continuousMode.value = false
                _callStartedAtMs.value = null
                _isMuted.value = false
                fastCallVoiceMode = false
                _voiceState.value = VoiceState.IDLE
                _statusNote.value = "Grant Mic permission in FriendPulse AI"
                return@runOnMain
            }
            if (!isSpeechRecognitionAvailable()) {
                _continuousMode.value = false
                _callStartedAtMs.value = null
                _isMuted.value = false
                fastCallVoiceMode = false
                _voiceState.value = VoiceState.IDLE
                _statusNote.value = "Speech recognition service is unavailable on this device"
                return@runOnMain
            }

            sessionToken++
            val myToken = sessionToken
            cancelScheduledRestart()
            transcriptJob?.cancel()
            transcriptJob = null
            destroyRecognizer()
            stopSpeakingInternal()

            fastCallVoiceMode = spokenCallMode
            activeTranscriptHandler = onTranscript
            consecutiveRecoverableErrors = 0
            consecutiveHardErrors = 0
            _lastHeardText.value = ""
            _continuousMode.value = true
            _statusNote.value = if (_isMuted.value) "Mic Muted" else "Listening... (say 'stop' to end)"

            ensureTtsInitialized()
            startListeningCycle(myToken)
        }
    }

    fun speakText(text: String, onComplete: (() -> Unit)? = null) {
        runOnMain {
            val myToken = sessionToken
            if (_continuousMode.value) {
                cancelScheduledRestart()
                destroyRecognizer()
            } else {
                _statusNote.value = null
            }
            speakInternal(text, myToken) {
                if (isActiveSession(myToken) && transcriptJob?.isActive != true) {
                    scheduleRestartListening(myToken, POST_TTS_RESTART_DELAY_MS)
                } else if (!_continuousMode.value && sessionToken == myToken) {
                    _voiceState.value = VoiceState.IDLE
                    abandonTransientAudioFocus()
                }
                onComplete?.invoke()
            }
        }
    }

    fun stopSpeaking() {
        runOnMain {
            stopSpeakingInternal()
            if (_continuousMode.value) {
                scheduleRestartListening(sessionToken, POST_TTS_RESTART_DELAY_MS)
            } else {
                if (_voiceState.value == VoiceState.SPEAKING) {
                    _voiceState.value = VoiceState.IDLE
                }
                abandonTransientAudioFocus()
            }
        }
    }

    fun stopVoice(speakGoodbye: Boolean = false) {
        runOnMain {
            _continuousMode.value = false
            _callStartedAtMs.value = null
            _isMuted.value = false
            fastCallVoiceMode = false
            sessionToken++
            recognizerAttemptId++
            val stopToken = sessionToken
            cancelScheduledRestart()
            transcriptJob?.cancel()
            transcriptJob = null
            activeTranscriptHandler = null
            destroyRecognizer()
            consecutiveRecoverableErrors = 0
            consecutiveHardErrors = 0

            if (speakGoodbye) {
                _statusNote.value = "Voice mode off"
                speakInternal("Okay, voice mode off", stopToken) {
                    if (!_continuousMode.value && sessionToken == stopToken) {
                        _voiceState.value = VoiceState.IDLE
                        _statusNote.value = null
                        abandonTransientAudioFocus()
                    }
                }
            } else {
                stopSpeakingInternal()
                abandonTransientAudioFocus()
                _voiceState.value = VoiceState.IDLE
                _statusNote.value = null
            }
        }
    }

    fun release() {
        runOnMain {
            _continuousMode.value = false
            _callStartedAtMs.value = null
            _isMuted.value = false
            fastCallVoiceMode = false
            ttsFailed = false
            sessionToken++
            cancelScheduledRestart()
            transcriptJob?.cancel()
            transcriptJob = null
            activeTranscriptHandler = null
            destroyRecognizer()
            stopSpeakingInternal()
            abandonTransientAudioFocus()
            try {
                textToSpeech?.shutdown()
            } catch (_: Throwable) {
                // Ignore shutdown failure
            }
            textToSpeech = null
            ttsInitializing = false
            ttsReady = false
            _voiceState.value = VoiceState.IDLE
            controllerScope.cancel()
        }
    }

    private fun startListeningCycle(myToken: Long) {
        if (!_continuousMode.value || myToken != sessionToken) return
        if (_isMuted.value) {
            if (_voiceState.value == VoiceState.LISTENING) {
                _voiceState.value = VoiceState.IDLE
            }
            _statusNote.value = "Mic Muted"
            return
        }
        if (!hasRecordAudioPermission()) {
            _statusNote.value = "Grant Mic permission in FriendPulse AI"
            stopVoice(speakGoodbye = false)
            return
        }

        cancelScheduledRestart()
        destroyRecognizer()
        requestTransientAudioFocus()
        val myAttemptId = ++recognizerAttemptId

        try {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(createRecognitionListener(myToken, myAttemptId))

            val langTag = settingsStore.currentSettings().voiceLanguageTag.ifBlank { "en-IN" }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    850L
                )
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    650L
                )
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                    300L
                )
            }
            _voiceState.value = VoiceState.LISTENING
            recognizer.startListening(intent)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start SpeechRecognizer", t)
            consecutiveHardErrors++
            if (_continuousMode.value && myToken == sessionToken && consecutiveHardErrors < MAX_HARD_ERRORS) {
                scheduleRestartListening(myToken, HARD_ERROR_RESTART_DELAY_MS)
            } else {
                _statusNote.value = "Could not start voice recognition"
                stopVoice(speakGoodbye = false)
            }
        }
    }

    private fun createRecognitionListener(
        myToken: Long,
        myAttemptId: Long
    ): RecognitionListener =
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (!isActiveAttempt(myToken, myAttemptId)) return
                _voiceState.value = VoiceState.LISTENING
                _statusNote.value = "Listening... (say 'stop' to end)"
            }

            override fun onBeginningOfSpeech() {
                if (!isActiveAttempt(myToken, myAttemptId)) return
                consecutiveRecoverableErrors = 0
                consecutiveHardErrors = 0
            }

            override fun onRmsChanged(rmsdB: Float) {
                // No-op
            }

            override fun onBufferReceived(buffer: ByteArray?) {
                // No-op
            }

            override fun onEndOfSpeech() {
                // Wait for onResults or onError
            }

            override fun onError(error: Int) {
                if (!isActiveAttempt(myToken, myAttemptId) ||
                    _voiceState.value != VoiceState.LISTENING
                ) {
                    if (!_continuousMode.value && _voiceState.value == VoiceState.LISTENING) {
                        _voiceState.value = VoiceState.IDLE
                    }
                    return
                }

                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        _statusNote.value = "Grant Mic permission in FriendPulse AI"
                        stopVoice(speakGoodbye = false)
                    }

                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    SpeechRecognizer.ERROR_CLIENT,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        consecutiveRecoverableErrors++
                        if (consecutiveRecoverableErrors <= MAX_RECOVERABLE_ERRORS) {
                            _statusNote.value = "Listening... (say 'stop' to end)"
                            scheduleRestartListening(myToken, RECOVERABLE_RESTART_DELAY_MS)
                        } else {
                            _statusNote.value = "Paused after silence"
                            stopVoice(speakGoodbye = false)
                        }
                    }

                    else -> {
                        consecutiveHardErrors++
                        if (consecutiveHardErrors < MAX_HARD_ERRORS) {
                            _statusNote.value = "Reconnecting voice..."
                            scheduleRestartListening(myToken, HARD_ERROR_RESTART_DELAY_MS)
                        } else {
                            _statusNote.value = "Voice stopped (speech error $error)"
                            stopVoice(speakGoodbye = false)
                        }
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                if (!isActiveAttempt(myToken, myAttemptId)) return
                consecutiveRecoverableErrors = 0
                consecutiveHardErrors = 0

                val heard = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()

                if (heard.isEmpty()) {
                    scheduleRestartListening(myToken, POST_TTS_RESTART_DELAY_MS)
                    return
                }

                _lastHeardText.value = heard
                if (VoiceCommandHelper.isStopVoiceCommand(heard)) {
                    stopVoice(speakGoodbye = true)
                    return
                }

                val handler = activeTranscriptHandler
                if (handler == null) {
                    stopVoice(speakGoodbye = false)
                    return
                }

                destroyRecognizer()
                _voiceState.value = VoiceState.THINKING
                _statusNote.value = "Thinking..."

                transcriptJob?.cancel()
                transcriptJob = controllerScope.launch {
                    val reply = try {
                        withContext(Dispatchers.IO) {
                            handler.invoke(heard)
                        }
                    } catch (t: Throwable) {
                        Log.e(TAG, "Error handling voice transcript", t)
                        "Sorry, I hit a snag handling that. Try saying it again."
                    }

                    if (!isActiveSession(myToken)) return@launch

                    if (reply.isBlank()) {
                        scheduleRestartListening(myToken, POST_TTS_RESTART_DELAY_MS)
                    } else {
                        speakInternal(reply, myToken) {
                            if (isActiveSession(myToken)) {
                                scheduleRestartListening(myToken, POST_TTS_RESTART_DELAY_MS)
                            } else if (!_continuousMode.value) {
                                _voiceState.value = VoiceState.IDLE
                            }
                        }
                    }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!isActiveAttempt(myToken, myAttemptId)) return
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _lastHeardText.value = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {
                // No-op
            }
        }

    private fun scheduleRestartListening(myToken: Long, delayMs: Long) {
        cancelScheduledRestart()
        if (!isActiveSession(myToken)) return
        if (_isMuted.value) {
            _voiceState.value = VoiceState.IDLE
            _statusNote.value = "Mic Muted"
            return
        }
        val runnable = Runnable {
            pendingRestartRunnable = null
            if (isActiveSession(myToken)) {
                startListeningCycle(myToken)
            }
        }
        pendingRestartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelScheduledRestart() {
        pendingRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRestartRunnable = null
    }

    private fun destroyRecognizer() {
        recognizerAttemptId++
        val existing = speechRecognizer ?: return
        speechRecognizer = null
        try {
            existing.cancel()
        } catch (_: Throwable) {
            // Safe no-op
        }
        try {
            existing.destroy()
        } catch (_: Throwable) {
            // Safe no-op
        }
    }

    private fun ensureTtsInitialized() {
        if (ttsReady || ttsInitializing || ttsFailed) return
        ttsInitializing = true
        try {
            textToSpeech = TextToSpeech(appContext) { status ->
                runOnMain {
                    ttsInitializing = false
                    if (status == TextToSpeech.SUCCESS) {
                        ttsReady = true
                        ttsFailed = false
                        attachUtteranceListener()
                        val queued = pendingQueuedSpeech
                        pendingQueuedSpeech = null
                        if (queued != null && queued.token == sessionToken) {
                            speakWithReadyTts(queued)
                        }
                    } else {
                        Log.w(TAG, "TextToSpeech init failed with status=$status")
                        ttsReady = false
                        ttsFailed = true
                        val queued = pendingQueuedSpeech
                        pendingQueuedSpeech = null
                        if (queued != null && queued.token == sessionToken) {
                            queued.onComplete?.invoke()
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to instantiate TextToSpeech", t)
            ttsInitializing = false
            ttsFailed = true
            val queued = pendingQueuedSpeech
            pendingQueuedSpeech = null
            if (queued != null && queued.token == sessionToken) {
                queued.onComplete?.invoke()
            }
        }
    }

    private fun attachUtteranceListener() {
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                runOnMain {
                    if (utteranceId != null && utteranceId == activeUtteranceId) {
                        _voiceState.value = VoiceState.SPEAKING
                        if (_continuousMode.value) {
                            _statusNote.value = "Speaking..."
                        }
                    }
                }
            }

            override fun onDone(utteranceId: String?) {
                runOnMain {
                    completeUtteranceIfMatching(utteranceId)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                runOnMain {
                    completeUtteranceIfMatching(utteranceId)
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                runOnMain {
                    completeUtteranceIfMatching(utteranceId)
                }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                runOnMain {
                    completeUtteranceIfMatching(utteranceId)
                }
            }
        })
    }

    private fun completeUtteranceIfMatching(utteranceId: String?) {
        if (utteranceId == null || utteranceId != activeUtteranceId) return
        val callback = activeUtteranceCallback
        activeUtteranceId = null
        activeUtteranceCallback = null
        _currentSpokenText.value = ""
        callback?.invoke()
    }

    private fun speakInternal(
        rawText: String,
        token: Long,
        onComplete: (() -> Unit)?
    ) {
        cancelScheduledRestart()
        stopSpeakingInternal()
        val mySpeechToken = ++speechToken
        requestTransientAudioFocus()

        val spokenText = VoiceCommandHelper.sanitizeForSpeech(rawText)
        if (spokenText.isEmpty()) {
            _currentSpokenText.value = ""
            onComplete?.invoke()
            return
        }

        _currentSpokenText.value = spokenText
        val settings = settingsStore.currentSettings()
        val useElevenLabs = settings.elevenLabsEnabled &&
            settings.elevenLabsApiKey.isNotBlank() &&
            settings.elevenLabsVoiceId.isNotBlank()

        if (useElevenLabs) {
            _voiceState.value = VoiceState.SPEAKING
            if (_continuousMode.value) {
                _statusNote.value = "Speaking (ElevenLabs)..."
            }
            ttsSynthesisJob = controllerScope.launch {
                var createdTempFile: File? = null
                try {
                    val mp3Result = withContext(Dispatchers.IO) {
                        val bytesResult = elevenLabsClient.synthesizeSpeechMp3(
                            apiKey = settings.elevenLabsApiKey,
                            voiceId = settings.elevenLabsVoiceId,
                            text = spokenText,
                            modelId = settings.elevenLabsModelId.ifBlank { "eleven_multilingual_v2" },
                            useFastModel = fastCallVoiceMode
                        )
                        bytesResult.mapCatching { bytes ->
                            val tempFile = File(
                                appContext.cacheDir,
                                "fp_tts_${System.currentTimeMillis()}.mp3"
                            )
                            tempFile.writeBytes(bytes)
                            createdTempFile = tempFile
                            tempFile
                        }
                    }

                    val file = mp3Result.getOrNull()
                    if (token != sessionToken || mySpeechToken != speechToken) {
                        return@launch
                    }

                    if (file != null) {
                        createdTempFile = null
                        playMp3WithMediaPlayer(
                            mp3File = file,
                            rawText = rawText,
                            spokenText = spokenText,
                            token = token,
                            mySpeechToken = mySpeechToken,
                            onComplete = onComplete
                        )
                    } else {
                        Log.w(
                            TAG,
                            "ElevenLabs synthesis failed; falling back to device TTS: ${mp3Result.exceptionOrNull()?.message}"
                        )
                        speakWithAndroidTts(rawText, spokenText, token, onComplete)
                    }
                } finally {
                    val leftover = createdTempFile
                    if (leftover != null) {
                        runCatching { if (leftover.exists()) leftover.delete() }
                    }
                }
            }
            return
        }

        speakWithAndroidTts(rawText, spokenText, token, onComplete)
    }

    private fun speakWithAndroidTts(
        rawText: String,
        spokenText: String,
        token: Long,
        onComplete: (() -> Unit)?
    ) {
        val configuredTag = settingsStore.currentSettings().voiceLanguageTag
        val preferredTag = VoiceCommandHelper.preferredTtsLanguageTag(rawText, configuredTag)
        val request = QueuedSpeech(
            rawText = rawText,
            spokenText = spokenText,
            languageTag = preferredTag,
            token = token,
            onComplete = onComplete
        )

        if (ttsFailed) {
            _currentSpokenText.value = ""
            onComplete?.invoke()
            return
        }

        if (!ttsReady) {
            pendingQueuedSpeech = request
            _voiceState.value = VoiceState.SPEAKING
            ensureTtsInitialized()
            return
        }

        speakWithReadyTts(request)
    }

    private fun playMp3WithMediaPlayer(
        mp3File: File,
        rawText: String,
        spokenText: String,
        token: Long,
        mySpeechToken: Long,
        onComplete: (() -> Unit)?
    ) {
        stopMediaPlayerAndTempFile()
        activeTempAudioFile = mp3File
        activeMediaCompletion = onComplete

        val player = MediaPlayer()
        mediaPlayer = player
        var finished = false

        fun finishPlayback() {
            if (finished) return
            finished = true
            if (mediaPlayer === player) {
                mediaPlayer = null
            }
            releaseMediaPlayerAndFile(player, mp3File)
            val cb = activeMediaCompletion
            activeMediaCompletion = null
            _currentSpokenText.value = ""
            if (token == sessionToken && mySpeechToken == speechToken) {
                cb?.invoke()
            }
        }

        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            player.setDataSource(mp3File.absolutePath)
            player.setOnPreparedListener { preparedPlayer ->
                if (finished || token != sessionToken || mySpeechToken != speechToken) {
                    finishPlayback()
                    return@setOnPreparedListener
                }
                _voiceState.value = VoiceState.SPEAKING
                if (_continuousMode.value) {
                    _statusNote.value = "Speaking (ElevenLabs)..."
                }
                try {
                    preparedPlayer.start()
                } catch (t: Throwable) {
                    Log.w(TAG, "MediaPlayer start failed; falling back to device TTS", t)
                    if (!finished) {
                        finished = true
                        if (mediaPlayer === player) mediaPlayer = null
                        releaseMediaPlayerAndFile(player, mp3File)
                        activeMediaCompletion = null
                        if (token == sessionToken && mySpeechToken == speechToken) {
                            speakWithAndroidTts(rawText, spokenText, token, onComplete)
                        }
                    }
                }
            }
            player.setOnCompletionListener {
                runOnMain { finishPlayback() }
            }
            player.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "MediaPlayer error what=$what extra=$extra; falling back to device TTS")
                runOnMain {
                    if (!finished) {
                        finished = true
                        if (mediaPlayer === player) mediaPlayer = null
                        releaseMediaPlayerAndFile(player, mp3File)
                        activeMediaCompletion = null
                        if (token == sessionToken && mySpeechToken == speechToken) {
                            speakWithAndroidTts(rawText, spokenText, token, onComplete)
                        }
                    }
                }
                true
            }
            player.prepareAsync()
        } catch (t: Throwable) {
            Log.w(TAG, "MediaPlayer setup failed; falling back to device TTS", t)
            finished = true
            if (mediaPlayer === player) mediaPlayer = null
            releaseMediaPlayerAndFile(player, mp3File)
            activeMediaCompletion = null
            if (token == sessionToken && mySpeechToken == speechToken) {
                speakWithAndroidTts(rawText, spokenText, token, onComplete)
            }
        }
    }

    private fun speakWithReadyTts(request: QueuedSpeech) {
        val tts = textToSpeech
        if (tts == null || !ttsReady) {
            request.onComplete?.invoke()
            return
        }

        var chosenLocale = Locale.forLanguageTag(request.languageTag)
        try {
            val availability = tts.isLanguageAvailable(chosenLocale)
            if (availability >= TextToSpeech.LANG_AVAILABLE) {
                tts.language = chosenLocale
            } else {
                chosenLocale = Locale.forLanguageTag("en-IN")
                if (tts.isLanguageAvailable(chosenLocale) >= TextToSpeech.LANG_AVAILABLE) {
                    tts.language = chosenLocale
                }
            }
            applyWarmFemaleVoice(tts, chosenLocale)
        } catch (_: Throwable) {
            // Keep default TTS locale if OEM throws on locale check
        }

        val utteranceId = "fp_utt_${++utteranceCounter}"
        activeUtteranceId = utteranceId
        activeUtteranceCallback = request.onComplete
        _voiceState.value = VoiceState.SPEAKING
        if (_continuousMode.value) {
            _statusNote.value = "Speaking..."
        }

        val result = try {
            tts.speak(request.spokenText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } catch (t: Throwable) {
            Log.e(TAG, "TTS speak failed", t)
            TextToSpeech.ERROR
        }
        if (result == TextToSpeech.ERROR) {
            completeUtteranceIfMatching(utteranceId)
        }
    }

    private fun applyWarmFemaleVoice(tts: TextToSpeech, targetLocale: Locale) {
        var matchedFemaleVoice = false
        try {
            val voices = tts.voices
            if (!voices.isNullOrEmpty()) {
                val langMatches = voices.filter { v ->
                    v.locale != null &&
                        v.locale.language.equals(targetLocale.language, ignoreCase = true)
                }
                val sortedMatches = langMatches.sortedWith(
                    compareByDescending<android.speech.tts.Voice> {
                        it.locale?.country.equals(targetLocale.country, ignoreCase = true)
                    }.thenBy { it.isNetworkConnectionRequired }
                )
                val femaleVoice = sortedMatches.firstOrNull { v ->
                    val name = v.name.lowercase(Locale.ROOT)
                    val features = v.features?.joinToString(" ")?.lowercase(Locale.ROOT).orEmpty()
                    name.contains("female") ||
                        name.contains("woman") ||
                        name.contains("girl") ||
                        name.contains("-sfg") ||
                        name.contains("-iob") ||
                        name.contains("-inb") ||
                        name.contains("-enc") ||
                        name.contains("-ene") ||
                        features.contains("female")
                }
                if (femaleVoice != null) {
                    tts.voice = femaleVoice
                    matchedFemaleVoice = true
                }
            }
        } catch (_: Throwable) {
            // Some OEM TTS engines throw when inspecting voices
        }
        try {
            tts.setPitch(if (matchedFemaleVoice) 1.0f else 1.05f)
        } catch (_: Throwable) {
            // Ignore pitch unsupported
        }
    }

    private fun stopSpeakingInternal() {
        speechToken++
        _currentSpokenText.value = ""
        ttsSynthesisJob?.cancel()
        ttsSynthesisJob = null
        stopMediaPlayerAndTempFile()
        stopTtsPlaybackOnly()
    }

    private fun requestTransientAudioFocus() {
        val manager = audioManager ?: return
        if (audioFocusRequest != null) return
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener { }
                .build()
            audioFocusRequest = req
            manager.requestAudioFocus(req)
        } catch (_: Throwable) {
            // Safe no-op on OEM audio focus restrictions
        }
    }

    private fun abandonTransientAudioFocus() {
        val manager = audioManager ?: return
        val req = audioFocusRequest ?: return
        audioFocusRequest = null
        try {
            manager.abandonAudioFocusRequest(req)
        } catch (_: Throwable) {
            // Safe no-op
        }
    }

    private fun stopMediaPlayerAndTempFile() {
        activeMediaCompletion = null
        val player = mediaPlayer
        mediaPlayer = null
        val file = activeTempAudioFile
        activeTempAudioFile = null
        if (player != null) {
            releaseMediaPlayerAndFile(player, file)
        } else if (file != null) {
            runCatching { if (file.exists()) file.delete() }
        }
    }

    private fun releaseMediaPlayerAndFile(player: MediaPlayer, file: File?) {
        try {
            if (player.isPlaying) {
                player.stop()
            }
        } catch (_: Throwable) {
            // Safe no-op
        }
        try {
            player.reset()
        } catch (_: Throwable) {
            // Safe no-op
        }
        try {
            player.release()
        } catch (_: Throwable) {
            // Safe no-op
        }
        if (activeTempAudioFile == file) {
            activeTempAudioFile = null
        }
        if (file != null) {
            runCatching { if (file.exists()) file.delete() }
        }
    }

    private fun stopTtsPlaybackOnly() {
        pendingQueuedSpeech = null
        activeUtteranceId = null
        activeUtteranceCallback = null
        try {
            textToSpeech?.stop()
        } catch (_: Throwable) {
            // Safe no-op
        }
    }

    private fun isActiveSession(myToken: Long): Boolean =
        _continuousMode.value && myToken == sessionToken

    private fun isActiveAttempt(myToken: Long, myAttemptId: Long): Boolean =
        isActiveSession(myToken) && myAttemptId == recognizerAttemptId

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val TAG = "VoiceFriendController"
        private const val POST_TTS_RESTART_DELAY_MS = 120L
        private const val RECOVERABLE_RESTART_DELAY_MS = 500L
        private const val HARD_ERROR_RESTART_DELAY_MS = 1_200L
        private const val MAX_RECOVERABLE_ERRORS = 12
        private const val MAX_HARD_ERRORS = 3
    }
}
