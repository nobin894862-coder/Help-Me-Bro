package com.example.core.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.provider.Settings
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.OverlayAgentHub
import com.example.core.service.HelpMeBroOverlayService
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.sqrt

sealed interface WakeWordListenStatus {
    data object Stopped : WakeWordListenStatus
    data object CheckingOfflinePack : WakeWordListenStatus
    data object Listening : WakeWordListenStatus
    data class WakeDetected(
        val responseText: String,
        val detectedAtMs: Long,
        val hitCount: Int
    ) : WakeWordListenStatus
    data class OfflinePackMissing(
        val message: String = AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT
    ) : WakeWordListenStatus
    data class Error(val messageBn: String) : WakeWordListenStatus
}

sealed interface OfflineAvailabilityResult {
    data object Ready : OfflineAvailabilityResult
    data class Unavailable(val message: String = AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT) : OfflineAvailabilityResult
}

data class WakeWordUiState(
    val status: WakeWordListenStatus = WakeWordListenStatus.Stopped,
    val selectedLanguage: AgentLanguage = AgentLanguage.BENGALI,
    val isServiceRunning: Boolean = false,
    val lastHeardText: String = "",
    val offlinePackAvailable: Boolean? = null,
    val hitCount: Int = 0
)

/**
 * Shared state holder for Step 1 UI & WakeWordForegroundService.
 * Strictly zero server/network audio: never transmits microphone audio off-device.
 */
object WakeWordStateHolder {
    private val _uiState = MutableStateFlow(WakeWordUiState())
    val uiState: StateFlow<WakeWordUiState> = _uiState.asStateFlow()

    fun initLanguage(context: Context) {
        val saved = AgentIdentityConfig.loadSavedLanguage(context)
        _uiState.value = _uiState.value.copy(selectedLanguage = saved)
    }

    fun setLanguage(context: Context, language: AgentLanguage) {
        AgentIdentityConfig.saveLanguage(context, language)
        val current = _uiState.value
        val updatedStatus = when (val st = current.status) {
            is WakeWordListenStatus.WakeDetected -> st.copy(
                responseText = AgentIdentityConfig.wakeResponse(language)
            )
            else -> st
        }
        _uiState.value = current.copy(selectedLanguage = language, status = updatedStatus)
    }

    fun setServiceRunning(running: Boolean) {
        _uiState.value = _uiState.value.copy(isServiceRunning = running)
    }

    fun setCheckingOfflinePack() {
        _uiState.value = _uiState.value.copy(status = WakeWordListenStatus.CheckingOfflinePack)
    }

    fun setListening() {
        _uiState.value = _uiState.value.copy(
            status = WakeWordListenStatus.Listening,
            offlinePackAvailable = true
        )
    }

    fun setOfflinePackMissing() {
        _uiState.value = _uiState.value.copy(
            status = WakeWordListenStatus.OfflinePackMissing(AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT),
            offlinePackAvailable = false,
            isServiceRunning = false
        )
    }

    fun setStopped() {
        _uiState.value = _uiState.value.copy(
            status = WakeWordListenStatus.Stopped,
            isServiceRunning = false,
            lastHeardText = ""
        )
    }

    fun setError(messageBn: String) {
        _uiState.value = _uiState.value.copy(
            status = WakeWordListenStatus.Error(messageBn),
            isServiceRunning = false
        )
    }

    fun updateOfflineAvailabilityFlag(available: Boolean) {
        _uiState.value = _uiState.value.copy(offlinePackAvailable = available)
    }

    fun onWakePhraseMatched() {
        val current = _uiState.value
        val nextCount = current.hitCount + 1
        val reply = AgentIdentityConfig.wakeResponse(current.selectedLanguage)
        _uiState.value = current.copy(
            status = WakeWordListenStatus.WakeDetected(
                responseText = reply,
                detectedAtMs = System.currentTimeMillis(),
                hitCount = nextCount
            ),
            hitCount = nextCount,
            lastHeardText = AgentIdentityConfig.WAKE_TRIGGER_PHRASE
        )
    }
}

/**
 * 100% On-Device Local Wake-Word Engine for Step 1.
 *
 * Architecture:
 * 1. Strict Offline Gate: Verifies Android 12+ on-device speech engine and en-US offline language pack.
 *    NEVER falls back to SpeechRecognizer.createSpeechRecognizer() (server/cloud).
 *    If unsupported or offline pack missing -> stops immediately and reports "অফলাইন প্যাক নেই".
 * 2. Local RMS Energy Gate via AudioRecord (16kHz PCM in RAM only; zero disk/network).
 * 3. On-Device Recognition via SpeechRecognizer.createOnDeviceSpeechRecognizer(context) ONLY.
 * 4. On "Help Me Bro" match -> plays a short chime and updates screen status ONLY.
 *    Nothing spoken after the wake word is captured, processed, or forwarded.
 */
class LocalWakeWordEngine(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var onDeviceRecognizer: SpeechRecognizer? = null

    @Volatile
    private var isRunning = false

    @Volatile
    private var isAwaitingRecognizerTurn = false

    @Volatile
    private var turnHandledWake = false

    fun hasMicrophonePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun verifyStrictOfflineAvailability(): OfflineAvailabilityResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return OfflineAvailabilityResult.Unavailable(AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT)
        }
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            return OfflineAvailabilityResult.Unavailable(AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val packInstalled = checkApi33EnglishOfflinePackInstalled()
            if (!packInstalled) {
                return OfflineAvailabilityResult.Unavailable(AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT)
            }
        }
        return OfflineAvailabilityResult.Ready
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun checkApi33EnglishOfflinePackInstalled(): Boolean {
        return withTimeoutOrNull(2000L) {
            suspendCancellableCoroutine { cont ->
                val runCheck = Runnable {
                    var checker: SpeechRecognizer? = null
                    val executor = Executors.newSingleThreadExecutor()
                    try {
                        checker = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                        }
                        checker.checkRecognitionSupport(
                            intent,
                            executor,
                            object : RecognitionSupportCallback {
                                override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                                    val installed = recognitionSupport.installedOnDeviceLanguages
                                    val hasEnglish = installed.any {
                                        it.startsWith("en", ignoreCase = true)
                                    }
                                    mainHandler.post {
                                        try { checker?.destroy() } catch (_: Exception) {}
                                    }
                                    executor.shutdown()
                                    if (cont.isActive) cont.resume(hasEnglish)
                                }

                                override fun onError(error: Int) {
                                    mainHandler.post {
                                        try { checker?.destroy() } catch (_: Exception) {}
                                    }
                                    executor.shutdown()
                                    if (cont.isActive) cont.resume(false)
                                }
                            }
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "On-device support check failed: ${e.message}")
                        try { checker?.destroy() } catch (_: Exception) {}
                        executor.shutdown()
                        if (cont.isActive) cont.resume(false)
                    }
                }
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    runCheck.run()
                } else {
                    mainHandler.post(runCheck)
                }
            }
        } ?: false
    }

    fun start(onOfflinePackMissing: () -> Unit) {
        if (isRunning) return
        if (!hasMicrophonePermission()) {
            WakeWordStateHolder.setError("মাইক্রোফোন অনুমতি দেওয়া হয়নি।")
            return
        }

        WakeWordStateHolder.setCheckingOfflinePack()
        OverlayAgentHub.setAgentStatus(AgentStatus.PROCESSING, "অফলাইন প্যাক যাচাই চলছে...")
        engineScope.launch {
            val check = verifyStrictOfflineAvailability()
            if (check is OfflineAvailabilityResult.Unavailable) {
                WakeWordStateHolder.setOfflinePackMissing()
                OverlayAgentHub.setAgentStatus(AgentStatus.IDLE, "অফলাইন প্যাক নেই — শোনা শুরু হয়নি।")
                onOfflinePackMissing()
                return@launch
            }

            isRunning = true
            WakeWordStateHolder.setListening()
            OverlayAgentHub.setAgentStatus(AgentStatus.LISTENING, "লোকাল ওয়েক-ওয়ার্ড 'Help Me Bro' শুনছে।")
            runLocalDetectionLoop(onOfflinePackMissing)
        }
    }

    private suspend fun runLocalDetectionLoop(onOfflinePackMissing: () -> Unit) {
        loopJob = engineScope.launch {
            while (isActive && isRunning) {
                // Stage 1: Local RAM-only RMS energy gate via AudioRecord.
                val speechDetectedLocally = waitForLocalSpeechEnergy()
                if (!isActive || !isRunning) break

                if (speechDetectedLocally) {
                    // Stage 2: Strictly On-Device SpeechRecognizer turn (never server).
                    OverlayAgentHub.setAgentStatus(AgentStatus.PROCESSING)
                    val outcome = runSingleOnDeviceRecognitionTurn()
                    when (outcome) {
                        TurnOutcome.WAKE_MATCHED -> {
                            playWakeChime()
                            WakeWordStateHolder.onWakePhraseMatched()
                            val lang = WakeWordStateHolder.uiState.value.selectedLanguage
                            OverlayAgentHub.setAgentStatus(
                                AgentStatus.SPEAKING,
                                AgentIdentityConfig.wakeResponse(lang)
                            )
                            if (Settings.canDrawOverlays(context)) {
                                try {
                                    HelpMeBroOverlayService.showDashboard(context)
                                } catch (_: Exception) {
                                }
                            }
                            delay(2500L)
                            if (isRunning) {
                                WakeWordStateHolder.setListening()
                                OverlayAgentHub.setAgentStatus(AgentStatus.LISTENING)
                            }
                        }
                        TurnOutcome.OFFLINE_PACK_MISSING -> {
                            isRunning = false
                            WakeWordStateHolder.setOfflinePackMissing()
                            OverlayAgentHub.setAgentStatus(AgentStatus.IDLE, "অফলাইন প্যাক নেই — বন্ধ।")
                            onOfflinePackMissing()
                            break
                        }
                        TurnOutcome.NO_MATCH -> {
                            if (isRunning) {
                                OverlayAgentHub.setAgentStatus(AgentStatus.LISTENING)
                            }
                            delay(150L)
                        }
                    }
                } else {
                    delay(120L)
                }
            }
        }
    }

    /**
     * Reads short PCM chunks into RAM, checks RMS amplitude, and immediately discards buffers.
     * Never writes audio to files and never sends audio over the network.
     */
    private suspend fun waitForLocalSpeechEnergy(): Boolean {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false

        val bufferSize = maxOf(minBuf, sampleRate / 4) // ~125-250ms buffer
        var localRecorder: AudioRecord? = null
        return try {
            localRecorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
            if (localRecorder.state != AudioRecord.STATE_INITIALIZED) {
                localRecorder.release()
                return false
            }
            audioRecord = localRecorder
            localRecorder.startRecording()

            val pcm = ShortArray(bufferSize / 2)
            while (isRunning) {
                val read = localRecorder.read(pcm, 0, pcm.size)
                if (read > 0) {
                    var sumSquares = 0.0
                    for (i in 0 until read) {
                        val sample = pcm[i].toDouble()
                        sumSquares += sample * sample
                    }
                    val rms = sqrt(sumSquares / read)
                    if (rms >= VOICE_RMS_THRESHOLD) {
                        return true
                    }
                } else if (read < 0) {
                    return false
                }
                delay(40L)
            }
            false
        } catch (se: SecurityException) {
            Log.e(TAG, "AudioRecord permission missing", se)
            false
        } catch (e: Exception) {
            Log.w(TAG, "AudioRecord energy gate error", e)
            false
        } finally {
            try {
                if (localRecorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    localRecorder.stop()
                }
            } catch (_: Exception) {}
            try {
                localRecorder?.release()
            } catch (_: Exception) {}
            audioRecord = null
        }
    }

    private enum class TurnOutcome {
        WAKE_MATCHED,
        OFFLINE_PACK_MISSING,
        NO_MATCH
    }

    private suspend fun runSingleOnDeviceRecognitionTurn(): TurnOutcome =
        suspendCancellableCoroutine { cont ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                if (cont.isActive) cont.resume(TurnOutcome.OFFLINE_PACK_MISSING)
                return@suspendCancellableCoroutine
            }

            isAwaitingRecognizerTurn = true
            turnHandledWake = false

            mainHandler.post {
                if (!isRunning) {
                    isAwaitingRecognizerTurn = false
                    if (cont.isActive) cont.resume(TurnOutcome.NO_MATCH)
                    return@post
                }

                try {
                    destroyOnDeviceRecognizerOnMain()
                    val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                    onDeviceRecognizer = recognizer
                    recognizer.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) = Unit
                        override fun onBeginningOfSpeech() = Unit
                        override fun onRmsChanged(rmsdB: Float) = Unit
                        override fun onBufferReceived(buffer: ByteArray?) = Unit
                        override fun onEndOfSpeech() = Unit
                        override fun onEvent(eventType: Int, params: Bundle?) = Unit

                        override fun onPartialResults(partialResults: Bundle?) {
                            if (turnHandledWake || !isRunning) return
                            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                            if (matches.any { StrictLocalWakeWordMatcher.matches(it) }) {
                                turnHandledWake = true
                                isAwaitingRecognizerTurn = false
                                try { recognizer.cancel() } catch (_: Exception) {}
                                destroyOnDeviceRecognizerOnMain()
                                if (cont.isActive) cont.resume(TurnOutcome.WAKE_MATCHED)
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            if (turnHandledWake) return
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                            val hit = matches.any { StrictLocalWakeWordMatcher.matches(it) }
                            turnHandledWake = hit
                            isAwaitingRecognizerTurn = false
                            destroyOnDeviceRecognizerOnMain()
                            if (cont.isActive) {
                                cont.resume(if (hit) TurnOutcome.WAKE_MATCHED else TurnOutcome.NO_MATCH)
                            }
                        }

                        override fun onError(error: Int) {
                            if (turnHandledWake) return
                            isAwaitingRecognizerTurn = false
                            destroyOnDeviceRecognizerOnMain()
                            val missingPack = isMissingOfflinePackError(error)
                            if (cont.isActive) {
                                cont.resume(if (missingPack) TurnOutcome.OFFLINE_PACK_MISSING else TurnOutcome.NO_MATCH)
                            }
                        }
                    })

                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    }
                    recognizer.startListening(intent)
                } catch (e: Exception) {
                    Log.e(TAG, "On-device SpeechRecognizer failed", e)
                    isAwaitingRecognizerTurn = false
                    destroyOnDeviceRecognizerOnMain()
                    if (cont.isActive) cont.resume(TurnOutcome.OFFLINE_PACK_MISSING)
                }
            }
        }

    private fun isMissingOfflinePackError(error: Int): Boolean {
        return error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
            error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
            error == SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT ||
            error == 15 || // ERROR_CANNOT_BIND_TO_SERVICE
            error == SpeechRecognizer.ERROR_NETWORK ||
            error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT
    }

    private fun destroyOnDeviceRecognizerOnMain() {
        try {
            onDeviceRecognizer?.destroy()
        } catch (_: Exception) {}
        onDeviceRecognizer = null
    }

    fun playWakeChime() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 260)
            mainHandler.postDelayed({
                try { tone.release() } catch (_: Exception) {}
            }, 350L)
        } catch (e: Exception) {
            Log.w(TAG, "Chime playback failed", e)
        }
    }

    fun stop() {
        isRunning = false
        isAwaitingRecognizerTurn = false
        loopJob?.cancel()
        loopJob = null
        try {
            if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                audioRecord?.stop()
            }
            audioRecord?.release()
        } catch (_: Exception) {}
        audioRecord = null

        mainHandler.post {
            try { onDeviceRecognizer?.cancel() } catch (_: Exception) {}
            destroyOnDeviceRecognizerOnMain()
        }
    }

    companion object {
        private const val TAG = "LocalWakeWordEngine"
        private const val VOICE_RMS_THRESHOLD = 420.0
    }
}
