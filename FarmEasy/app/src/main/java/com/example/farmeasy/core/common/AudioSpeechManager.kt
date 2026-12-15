package com.example.farmeasy.core.common

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

import android.os.Handler
import android.os.Looper
import android.speech.tts.UtteranceProgressListener

class AudioSpeechManager(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private val listening = MutableStateFlow(false)
    val isListening = listening.asStateFlow()
    @Volatile private var playback: String? = null
    private var onSpeechEnd: ((String?) -> Unit)? = null
    private var initialized: Boolean? = null
    private var queued: (() -> Unit)? = null
    private val engine = try {
        TextToSpeech(context.applicationContext) { status ->
            main.post {
                initialized = status == TextToSpeech.SUCCESS
                queued?.invoke()
                queued = null
            }
        }
    } catch (_: Exception) { null }

    @Volatile private var readOffset = 0
    fun pauseSpeaking(): Int {
        val position = readOffset
        stopSpeaking()
        return position
    }

    fun speak(text: String, language: String, speed: Float = 0.9f, offset: Int = 0, finished: (String?) -> Unit) {
        stopSpeaking()
        readOffset = offset
        val tts = engine
        if (tts == null || initialized == false) {
            finished("Speech playback is unavailable. Check your phone’s text-to-speech settings.")
            return
        }
        if (initialized == null) {
            queued = { speak(text, language, speed, offset, finished) }
            return
        }
        val locale = Locale.forLanguageTag(when (language.lowercase()) {
            "hi", "hindi" -> "hi-IN"
            "mr", "marathi" -> "mr-IN"
            else -> "en-IN"
        })
        val id = java.util.UUID.randomUUID().toString()
        playback = id
        onSpeechEnd = finished
        fun complete(error: String?) {
            main.post {
                if (playback == id) {
                    playback = null
                    onSpeechEnd = null
                    finished(error)
                }
            }
        }
        try {
            if (tts.setLanguage(locale) < 0) {
                complete("Install the $language voice in your phone’s text-to-speech settings.")
                return
            }
            val voice = tts.voices.orEmpty().filter {
                it.locale.language == locale.language && !it.isNetworkConnectionRequired &&
                    "notInstalled" !in it.features.orEmpty()
            }.maxWithOrNull(compareBy({ it.locale.country == "IN" }, { it.quality }, { -it.latency }))
            if (voice == null || tts.setVoice(voice) == TextToSpeech.ERROR) {
                complete("Download an offline $language voice in your phone’s text-to-speech settings.")
                return
            }
            tts.setSpeechRate(speed.coerceIn(0.65f, 1.15f))
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                    if (utteranceId == id && playback == id) readOffset = offset + start
                }
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == id) complete(null)
                }
                @Deprecated("Android callback")
                override fun onError(utteranceId: String?) {
                    if (utteranceId == id) complete("Could not read the answer aloud.")
                }
            })
            val spoken = text.replace("**", "").replace("###", "").replace("|", " ")
            if (tts.speak(spoken.drop(offset).take(TextToSpeech.getMaxSpeechInputLength()), TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.ERROR)
                complete("Speech playback failed. Try again.")
        } catch (_: Exception) { complete("Speech playback failed. Try again.") }
    }

    fun stopSpeaking() {
        queued = null
        playback = null
        onSpeechEnd?.invoke(null)
        onSpeechEnd = null
        engine?.stop()
    }

    fun startListening(languageCode: String, auto: Boolean, onError: (String) -> Unit, onResult: (String, String?) -> Unit) {
        cancelListening()
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            onError("Offline recognition is unavailable. Install phone speech languages or enable Whisper in Voice options.")
            return
        }
        try {
            val current = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            var detected: String? = null
            recognizer = current
            listening.value = true
            fun finish(): Boolean {
                if (recognizer !== current) return false
                recognizer = null
                listening.value = false
                current.destroy()
                return true
            }
            val failure = onError
            current.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onError(error: Int) {
                    if (finish()) failure(when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Allow microphone access in FarmEasy settings."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Check your internet connection and speak again."
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn’t catch that. Tap the microphone and try again."
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Install the selected speech language or choose another one."
                        else -> "Speech recognition failed. Tap the microphone to retry."
                    })
                }
                override fun onLanguageDetection(results: Bundle) {
                    if (Build.VERSION.SDK_INT >= 34 && auto &&
                        results.getInt(SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL) >= SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL_CONFIDENT)
                        detected = results.getString(SpeechRecognizer.DETECTED_LANGUAGE)
                }
                override fun onResults(results: Bundle?) {
                    if (!finish()) return
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull { it.isNotBlank() }
                    if (words == null) failure("No speech detected. Please try again.") else onResult(words.trim(), detected)
                }
            })
            current.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                if (auto && Build.VERSION.SDK_INT >= 34) {
                    val languages = arrayListOf("en-IN","hi-IN","mr-IN")
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                    putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, languages)
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                    putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, languages)
                }
            })
        } catch (_: Exception) {
            cancelListening()
            onError("Could not start speech recognition. Check microphone access.")
        }
    }

    // Stopping asks for final results. Only cancellation should discard them.
    fun stopListening() { recognizer?.stopListening() }

    fun cancelListening() {
        val old = recognizer
        recognizer = null
        listening.value = false
        old?.cancel()
        old?.destroy()
    }

    fun release() {
        cancelListening()
        stopSpeaking()
        engine?.shutdown()
    }
}
