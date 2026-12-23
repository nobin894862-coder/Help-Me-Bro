package com.example.core.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.core.agent.VoiceInputProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

enum class VoiceStatus(val labelBn: String) {
    IDLE("মাইক প্রস্তুত"),
    LISTENING("শুনছি... কথা বলুন"),
    SPEAKING("উত্তর বলছে..."),
    ERROR("ভয়েস ত্রুটি")
}

data class VoiceUiState(
    val status: VoiceStatus = VoiceStatus.IDLE,
    val partialTranscript: String = "",
    val errorMessageBn: String? = null,
    val isTtsReady: Boolean = false,
    val selectedLanguageTag: String = "bn-BD",
    val speakRepliesEnabled: Boolean = true
)

/**
 * Phase 3 live Voice Engine implementing the existing VoiceInputProvider contract.
 * Uses Android's on-device SpeechRecognizer for input and TextToSpeech for spoken Bengali replies.
 * No background covert recording: microphone activates only on explicit user interaction.
 */
class AndroidVoiceManager(private val context: Context) : VoiceInputProvider {

    override val isAvailableInCurrentVersion: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    override val statusDescriptionBn: String
        get() = if (isAvailableInCurrentVersion) {
            "লাইভ ভয়েস ও 'Help Me Bro' ওয়েক-ওয়ার্ড সক্রিয়"
        } else {
            "এই ডিভাইসে Speech Recognition সার্ভিস পাওয়া যায়নি"
        }

    private val _transcripts = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override fun observeTranscripts(): Flow<String> = _transcripts.asSharedFlow()

    private val _uiState = MutableStateFlow(VoiceUiState())
    val uiState: StateFlow<VoiceUiState> = _uiState.asStateFlow()

    private val _voiceAmplitude = MutableStateFlow(0f)
    val voiceAmplitude: StateFlow<Float> = _voiceAmplitude.asStateFlow()

    private var onAmplitudeChanged: ((Float) -> Unit)? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var onBargeInSpeechDetected: (() -> Unit)? = null
    private var onBargeInResult: ((String) -> Unit)? = null
    private var onTtsStartedCallback: (() -> Unit)? = null
    private var onTtsCompletedCallback: (() -> Unit)? = null
    private var ttsStartedAtMs: Long = 0L
    private var autoBargeInEnabled: Boolean = false
    private var onAutoBargeInTriggered: (() -> Unit)? = null

    init {
        initTts()
    }

    private fun initTts() {
        try {
            textToSpeech = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    applyTtsLocale(_uiState.value.selectedLanguageTag)
                    textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            ttsStartedAtMs = System.currentTimeMillis()
                            _uiState.value = _uiState.value.copy(status = VoiceStatus.SPEAKING)
                            onTtsStartedCallback?.invoke()
                        }

                        override fun onDone(utteranceId: String?) {
                            _uiState.value = _uiState.value.copy(status = VoiceStatus.IDLE)
                            onTtsCompletedCallback?.invoke()
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _uiState.value = _uiState.value.copy(status = VoiceStatus.IDLE)
                            onTtsCompletedCallback?.invoke()
                        }
                    })
                    _uiState.value = _uiState.value.copy(isTtsReady = true)
                } else {
                    Log.w(TAG, "TextToSpeech init failed with status=$status")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "TextToSpeech unavailable", e)
        }
    }

    private fun applyTtsLocale(languageTag: String) {
        val tts = textToSpeech ?: return
        val primary = Locale.forLanguageTag(languageTag)
        val res = tts.setLanguage(primary)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            val bnFallback = Locale.forLanguageTag("bn-IN")
            val fbRes = tts.setLanguage(bnFallback)
            if (fbRes == TextToSpeech.LANG_MISSING_DATA || fbRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.US)
            }
        }
    }

    fun setLanguageTag(tag: String) {
        _uiState.value = _uiState.value.copy(selectedLanguageTag = tag)
        applyTtsLocale(tag)
    }

    fun setSpeakRepliesEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(speakRepliesEnabled = enabled)
        if (!enabled) stopSpeaking()
    }

    fun startListening() {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _uiState.value = _uiState.value.copy(
                status = VoiceStatus.ERROR,
                errorMessageBn = "এই ডিভাইসে ভয়েস রেকগনিশন চালু নেই।"
            )
            return
        }

        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(createListener())
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, _uiState.value.selectedLanguageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            }
            _uiState.value = _uiState.value.copy(
                status = VoiceStatus.LISTENING,
                partialTranscript = "",
                errorMessageBn = null
            )
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start SpeechRecognizer", e)
            _uiState.value = _uiState.value.copy(
                status = VoiceStatus.ERROR,
                errorMessageBn = "মাইক শুরু করা যায়নি: ${e.localizedMessage ?: "ত্রুটি"}"
            )
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        publishAmplitude(0f)
        if (_uiState.value.status == VoiceStatus.LISTENING) {
            _uiState.value = _uiState.value.copy(status = VoiceStatus.IDLE, partialTranscript = "")
        }
    }

    fun setOnAmplitudeChangedListener(listener: ((Float) -> Unit)?) {
        onAmplitudeChanged = listener
    }

    private fun publishAmplitude(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        _voiceAmplitude.value = clamped
        onAmplitudeChanged?.invoke(clamped)
    }

    fun startBargeInListening(
        onSpeechDetected: () -> Unit,
        onCorrectionTranscript: (String) -> Unit
    ) {
        onBargeInSpeechDetected = onSpeechDetected
        onBargeInResult = onCorrectionTranscript
        startListening()
    }

    fun setOnTtsStartedListener(listener: (() -> Unit)?) {
        onTtsStartedCallback = listener
    }

    fun setOnTtsCompletedListener(listener: (() -> Unit)?) {
        onTtsCompletedCallback = listener
    }

    fun configureAutoBargeIn(enabled: Boolean, onTriggered: (() -> Unit)?) {
        autoBargeInEnabled = enabled
        onAutoBargeInTriggered = onTriggered
    }

    fun speak(text: String, force: Boolean = false) {
        if ((!_uiState.value.speakRepliesEnabled && !force) || !_uiState.value.isTtsReady) return
        val cleanText = text
            .replace(Regex("[*_`#]+"), "")
            .take(500)
            .trim()
        if (cleanText.isBlank()) return
        try {
            val id = UUID.randomUUID().toString()
            textToSpeech?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, id)
        } catch (e: Exception) {
            Log.e(TAG, "TTS speak failed", e)
        }
    }

    fun stopSpeaking() {
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
        }
        if (_uiState.value.status == VoiceStatus.SPEAKING) {
            _uiState.value = _uiState.value.copy(status = VoiceStatus.IDLE)
        }
    }

    fun haltAll() {
        stopListening()
        stopSpeaking()
    }

    fun release() {
        haltAll()
        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (_: Exception) {
        }
        try {
            textToSpeech?.shutdown()
            textToSpeech = null
        } catch (_: Exception) {
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _uiState.value = _uiState.value.copy(status = VoiceStatus.LISTENING, errorMessageBn = null)
        }

        override fun onBeginningOfSpeech() {
            onBargeInSpeechDetected?.invoke()
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Normalize typical Android SpeechRecognizer RMS (-2..12 dB) into 0..1 for reactive orb waveform
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            publishAmplitude(normalized)
            // Live Barge-In onset check during TTS playback (ignores first 650ms echo window)
            if (
                autoBargeInEnabled &&
                _uiState.value.status == VoiceStatus.SPEAKING &&
                System.currentTimeMillis() - ttsStartedAtMs > 650L &&
                rmsdB >= 8.5f
            ) {
                stopSpeaking()
                onAutoBargeInTriggered?.invoke()
            }
        }
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            publishAmplitude(0f)
            if (_uiState.value.status == VoiceStatus.LISTENING) {
                _uiState.value = _uiState.value.copy(status = VoiceStatus.IDLE)
            }
        }

        override fun onError(error: Int) {
            publishAmplitude(0f)
            val msg = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "অডিও ইনপুট পাওয়া যায়নি।"
                SpeechRecognizer.ERROR_NO_MATCH -> "কথা স্পষ্ট বোঝা যায়নি — আবার চেষ্টা করুন।"
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "কোনো কথা শোনা যায়নি।"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "মাইক্রোফোন অনুমতি দেওয়া হয়নি।"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "নেটওয়ার্ক সমস্যায় ভয়েস পড়া যায়নি।"
                else -> "ভয়েস ইনপুট সাময়িকভাবে ব্যর্থ হয়েছে।"
            }
            onBargeInSpeechDetected = null
            onBargeInResult = null
            _uiState.value = _uiState.value.copy(
                status = VoiceStatus.ERROR,
                partialTranscript = "",
                errorMessageBn = msg
            )
        }

        override fun onResults(results: Bundle?) {
            publishAmplitude(0f)
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            _uiState.value = _uiState.value.copy(status = VoiceStatus.IDLE, partialTranscript = "")
            val bargeInHandler = onBargeInResult
            onBargeInSpeechDetected = null
            onBargeInResult = null
            if (text.isNotBlank()) {
                if (bargeInHandler != null) {
                    bargeInHandler(text)
                } else {
                    _transcripts.tryEmit(text)
                }
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotBlank()) {
                onBargeInSpeechDetected?.invoke()
                _uiState.value = _uiState.value.copy(partialTranscript = partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    companion object {
        private const val TAG = "AndroidVoiceManager"
    }
}
