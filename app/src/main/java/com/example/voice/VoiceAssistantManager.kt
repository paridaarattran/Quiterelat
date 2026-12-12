package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.data.AssistantLanguage
import com.example.data.VoiceOptionItem
import com.example.data.VoiceStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceAssistantManager"

class VoiceAssistantManager(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: PendingSpeech? = null

    private var speechRecognizer: SpeechRecognizer? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOptionItem>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOptionItem>> = _availableVoices.asStateFlow()

    private val utteranceCallbacks = java.util.concurrent.ConcurrentHashMap<String, () -> Unit>()

    private data class PendingSpeech(
        val text: String,
        val language: AssistantLanguage,
        val voiceStyle: VoiceStyle,
        val preferredVoiceName: String,
        val forPhoneCall: Boolean,
        val onComplete: (() -> Unit)?
    )

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                            utteranceId?.let { utteranceCallbacks.remove(it)?.invoke() }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                            utteranceId?.let { utteranceCallbacks.remove(it)?.invoke() }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _isSpeaking.value = false
                            utteranceId?.let { utteranceCallbacks.remove(it)?.invoke() }
                        }
                    })
                    refreshVoicesForLanguage(AssistantLanguage.AUTO_DETECT)
                    pendingSpeech?.let { req ->
                        pendingSpeech = null
                        speak(
                            text = req.text,
                            language = req.language,
                            voiceStyle = req.voiceStyle,
                            preferredVoiceName = req.preferredVoiceName,
                            forPhoneCall = req.forPhoneCall,
                            onComplete = req.onComplete
                        )
                    }
                } else {
                    Log.e(TAG, "TextToSpeech initialization failed with status: $status")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to create TextToSpeech engine", e)
        }
    }

    fun refreshVoicesForLanguage(language: AssistantLanguage) {
        mainHandler.post {
            val engine = tts ?: return@post
            if (!ttsReady) return@post
            try {
                val allVoices = engine.voices.orEmpty()
                val targetLangCode = if (language == AssistantLanguage.AUTO_DETECT) {
                    Locale.getDefault().language
                } else {
                    Locale.forLanguageTag(language.bcp47Tag).language
                }
                val matching = allVoices
                    .filter { it.locale?.language.equals(targetLangCode, ignoreCase = true) }
                    .sortedWith(compareBy<Voice> { it.isNetworkConnectionRequired }.thenByDescending { it.quality }.thenBy { it.name })
                    .take(8)
                    .mapIndexed { idx, voice ->
                        val qualityTag = if (voice.quality >= Voice.QUALITY_HIGH) "HD" else "Std"
                        val region = voice.locale?.country?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                        VoiceOptionItem(
                            voiceName = voice.name,
                            displayLabel = "Voice ${idx + 1}$region • $qualityTag",
                            localeTag = voice.locale?.toLanguageTag().orEmpty()
                        )
                    }
                _availableVoices.value = matching
            } catch (e: Exception) {
                Log.w(TAG, "Unable to enumerate TTS voices", e)
                _availableVoices.value = emptyList()
            }
        }
    }

    fun speak(
        text: String,
        language: AssistantLanguage,
        voiceStyle: VoiceStyle,
        preferredVoiceName: String = "",
        forPhoneCall: Boolean = false,
        onComplete: (() -> Unit)? = null
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onComplete?.invoke()
            return
        }

        if (!ttsReady || tts == null) {
            pendingSpeech = PendingSpeech(cleanText, language, voiceStyle, preferredVoiceName, forPhoneCall, onComplete)
            if (tts == null) initTts()
            return
        }

        mainHandler.post {
            val engine = tts ?: return@post
            val targetLocale = if (language == AssistantLanguage.AUTO_DETECT) {
                Locale.getDefault()
            } else {
                Locale.forLanguageTag(language.bcp47Tag)
            }

            try {
                // During an active cellular call (MODE_IN_CALL), third-party apps using
                // STREAM_VOICE_CALL are frequently muted by OEM audio policy. Playing via
                // USAGE_MEDIA / STREAM_MUSIC while speakerphone is ON plays loudly through the
                // bottom loudspeaker so the microphone transmits the AI voice to the caller.
                val usage = if (forPhoneCall) {
                    android.media.AudioAttributes.USAGE_MEDIA
                } else {
                    android.media.AudioAttributes.USAGE_ASSISTANT
                }
                engine.setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
            } catch (e: Exception) {
                Log.w(TAG, "Could not set TTS AudioAttributes", e)
            }

            var appliedCustomVoice = false
            if (preferredVoiceName.isNotBlank()) {
                val chosen = try {
                    engine.voices?.firstOrNull { it.name == preferredVoiceName }
                } catch (_: Exception) {
                    null
                }
                if (chosen != null &&
                    (language == AssistantLanguage.AUTO_DETECT ||
                        chosen.locale?.language.equals(targetLocale.language, ignoreCase = true))
                ) {
                    engine.voice = chosen
                    appliedCustomVoice = true
                }
            }

            if (!appliedCustomVoice) {
                val result = engine.setLanguage(targetLocale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.w(TAG, "TTS locale ${targetLocale.toLanguageTag()} unavailable (code=$result); falling back to device default.")
                    val defaultResult = engine.setLanguage(Locale.getDefault())
                    if (defaultResult == TextToSpeech.LANG_MISSING_DATA || defaultResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale.US)
                    }
                }
            }

            engine.setSpeechRate(voiceStyle.speechRate)
            engine.setPitch(voiceStyle.pitch)
            val utteranceId = UUID.randomUUID().toString()
            if (onComplete != null) {
                utteranceCallbacks[utteranceId] = onComplete
            }
            val params = Bundle().apply {
                putInt(
                    TextToSpeech.Engine.KEY_PARAM_STREAM,
                    android.media.AudioManager.STREAM_MUSIC
                )
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            val speakResult = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (speakResult == TextToSpeech.ERROR) {
                Log.e(TAG, "TextToSpeech.speak returned ERROR for utterance $utteranceId")
                _isSpeaking.value = false
                utteranceCallbacks.remove(utteranceId)?.invoke()
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            utteranceCallbacks.clear()
            tts?.stop()
            _isSpeaking.value = false
        }
    }

    fun startListening(
        language: AssistantLanguage,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        stopSpeaking()
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                onError("On-device speech recognition is unavailable on this device. You can also type or tap a voice command below.")
                return@post
            }

            try {
                speechRecognizer?.destroy()
                val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                speechRecognizer = recognizer

                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                        _partialTranscript.value = ""
                        _audioLevel.value = 0.25f
                    }

                    override fun onBeginningOfSpeech() {
                        _audioLevel.value = 0.45f
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.12f, 1f)
                        _audioLevel.value = normalized
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        _isListening.value = false
                        _audioLevel.value = 0f
                    }

                    override fun onError(error: Int) {
                        _isListening.value = false
                        _audioLevel.value = 0f
                        val message = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — try speaking clearly."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic and speak."
                            SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Speech recognition network error."
                            else -> "Voice input stopped (code $error)."
                        }
                        onError(message)
                    }

                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        _audioLevel.value = 0f
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val spoken = matches?.firstOrNull()?.trim().orEmpty()
                        _partialTranscript.value = spoken
                        if (spoken.isNotBlank()) {
                            onFinalResult(spoken)
                        } else {
                            onError("Didn't catch any words. Try again.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            _partialTranscript.value = partial
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    val tag = if (language == AssistantLanguage.AUTO_DETECT) {
                        Locale.getDefault().toLanguageTag()
                    } else {
                        language.bcp47Tag
                    }
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                recognizer.startListening(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start SpeechRecognizer", e)
                _isListening.value = false
                onError(e.localizedMessage ?: "Unable to start microphone listening.")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            _isListening.value = false
            _audioLevel.value = 0f
        }
    }

    fun release() {
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (_: Exception) {
            }
            try {
                tts?.stop()
                tts?.shutdown()
                tts = null
            } catch (_: Exception) {
            }
        }
    }
}
