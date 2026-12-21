package com.example.farmeasy.feature.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.farmeasy.core.common.AudioSpeechManager
import com.example.farmeasy.domain.repository.PreferencesRepository
import com.example.farmeasy.domain.usecase.SendChatMessageUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import com.example.farmeasy.core.common.VoiceCapture

data class VoiceUiState(
    val destination: String? = null,
    val isListening: Boolean = false,
    val spokenText: String = "",
    val assistantReply: String = "",
    val selectedLanguage: String = "English",
    val autoSpeak: Boolean = true,
    val replyLanguage: String = "English",
    val isProcessing: Boolean = false,
    val isSpeaking: Boolean = false,
    val handsFree: Boolean = false,
    val whisper: Boolean = false,
    val offerWhisper: Boolean = false,
    val downloadCode: String? = null,
    val autoLanguage: Boolean = true,
    val slow: Boolean = false,
    val paused: Boolean = false,
    val errorMessage: String? = null
)

sealed interface VoiceUiEvent {
    data class LanguageSelected(val language: String) : VoiceUiEvent
    data class ReadoutChanged(val enabled: Boolean) : VoiceUiEvent
    data class HandsFree(val enabled: Boolean) : VoiceUiEvent
    data class Whisper(val enabled: Boolean) : VoiceUiEvent
    data class AutoLanguage(val enabled: Boolean) : VoiceUiEvent
    data class Slow(val enabled: Boolean) : VoiceUiEvent
    object DownloadPack : VoiceUiEvent
    object OptionsOpened : VoiceUiEvent
    object Pause : VoiceUiEvent
    object Resume : VoiceUiEvent
    object Navigated : VoiceUiEvent
    object PermissionDenied : VoiceUiEvent
    object Leave : VoiceUiEvent
    object Replay : VoiceUiEvent
    object StartListening : VoiceUiEvent
    object StopListening : VoiceUiEvent
    data class SpokenResultReceived(val text: String) : VoiceUiEvent
    object StopTts : VoiceUiEvent
    object DismissError : VoiceUiEvent
}

class VoiceViewModel(
    private val audioSpeechManager: AudioSpeechManager,
    private val sendChatMessageUseCase: SendChatMessageUseCase,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(VoiceUiState())
    val uiState: StateFlow<VoiceUiState> = _uiState.asStateFlow()

    private var task: Job? = null
    private var capture: VoiceCapture? = null
    private var nextTurn: Job? = null
    private var position = 0
    private var generation = 0
    private var turns = 0
    private var lastReplyAt = 0L

    init {
        viewModelScope.launch {
            preferencesRepository.getPreferences().collect { prefs ->
                _uiState.update { it.copy(selectedLanguage = prefs.voiceLanguage, autoSpeak = prefs.isVoiceEnabled) }
            }
        }
    }

    fun onEvent(event: VoiceUiEvent) {
        when (event) {
            is VoiceUiEvent.LanguageSelected -> {
                val state = _uiState.value
                if (state.isListening || state.isProcessing || state.selectedLanguage == event.language) return
                if (state.isSpeaking) onEvent(VoiceUiEvent.StopTts)
                viewModelScope.launch { preferencesRepository.updateVoiceLanguage(event.language) }
            }
            is VoiceUiEvent.ReadoutChanged -> {
                if (!event.enabled && _uiState.value.isSpeaking) onEvent(VoiceUiEvent.StopTts)
                viewModelScope.launch { preferencesRepository.updateVoiceEnabled(event.enabled) }
            }
            is VoiceUiEvent.Whisper -> if (!_uiState.value.isListening && !_uiState.value.isProcessing)
                _uiState.update { it.copy(whisper = event.enabled, offerWhisper = false, downloadCode = null) }
            is VoiceUiEvent.AutoLanguage -> _uiState.update { it.copy(autoLanguage = event.enabled) }
            is VoiceUiEvent.Slow -> _uiState.update { it.copy(slow = event.enabled) }
            is VoiceUiEvent.HandsFree -> {
                if (!event.enabled) stopSession()
                _uiState.update { it.copy(handsFree = event.enabled) }
            }
            VoiceUiEvent.DownloadPack -> {
                val code = _uiState.value.downloadCode ?: return
                val sent = audioSpeechManager.requestOfflinePack(code)
                _uiState.update { it.copy(offerWhisper = false, downloadCode = null, errorMessage =
                    if (sent) "Download requested. Check phone notifications, then try the mic again."
                    else "Download unavailable. Choose online input in Voice options.") }
            }
            VoiceUiEvent.OptionsOpened -> nextTurn?.cancel()
            VoiceUiEvent.Navigated -> _uiState.update { it.copy(destination = null) }
            VoiceUiEvent.Leave -> {
                stopSession()
                lastReplyAt = 0L
                _uiState.update { it.copy(whisper = false, offerWhisper = false, downloadCode = null) }
            }
            VoiceUiEvent.PermissionDenied -> fail("Allow microphone access in FarmEasy settings.")
            VoiceUiEvent.Replay -> readReply()
            VoiceUiEvent.Resume -> readReply(position)
            VoiceUiEvent.Pause -> {
                nextTurn?.cancel()
                generation++
                if (_uiState.value.isSpeaking) position = audioSpeechManager.pauseSpeaking()
                _uiState.update { it.copy(isSpeaking = false, paused = true) }
            }
            VoiceUiEvent.StartListening -> {
                turns = 0
                startVoiceInput()
            }
            VoiceUiEvent.StopListening -> capture?.finish() ?: audioSpeechManager.stopListening()
            is VoiceUiEvent.SpokenResultReceived -> processSpokenQuery(event.text)
            VoiceUiEvent.StopTts -> stopSession()
            VoiceUiEvent.DismissError -> _uiState.update { it.copy(errorMessage = null, offerWhisper = false, downloadCode = null) }
        }
    }

    private fun stopSession() {
        generation++
        task?.cancel()
        nextTurn?.cancel()
        capture = null
        audioSpeechManager.cancelListening()
        audioSpeechManager.stopSpeaking()
        _uiState.update { it.copy(isSpeaking = false, isListening = false, isProcessing = false,
            paused = false, handsFree = false) }
    }

    private fun fail(message: String) {
        stopSession()
        _uiState.update { it.copy(errorMessage = message) }
    }

    private fun startVoiceInput() {
        val state = _uiState.value
        if (state.isProcessing || state.isListening) return
        nextTurn?.cancel()
        generation++
        if (state.isSpeaking) position = audioSpeechManager.pauseSpeaking()
        _uiState.update { it.copy(errorMessage = null, isSpeaking = false, isListening = true,
            paused = state.paused || state.isSpeaking) }
        if (state.whisper) {
            val mic = VoiceCapture()
            capture = mic
            task = viewModelScope.launch {
                try {
                    val bytes = mic.record()
                    capture = null
                    _uiState.update { it.copy(isProcessing = true, isListening = false) }
                    val (text, hint) = try { sendChatMessageUseCase.transcribe(bytes) } finally { bytes.fill(0) }
                    _uiState.update { it.copy(isProcessing = false) }
                    processSpokenQuery(text, hint)
                } catch (cancel: CancellationException) { throw cancel }
                catch (e: Exception) {
                    fail((e as? com.example.farmeasy.data.remote.groq.AdvisoryException)?.message
                        ?: "Could not hear you clearly. Check microphone and internet, then try again.")
                }
            }
            return
        }
        val code = when (state.selectedLanguage) {
            "Hindi" -> "hi-IN"
            "Marathi" -> "mr-IN"
            else -> "en-IN"
        }
        audioSpeechManager.startListening(code, state.autoLanguage, ::fail, { downloadable ->
            stopSession()
            _uiState.update { it.copy(offerWhisper = true, downloadCode = code.takeIf { downloadable }) }
        }, ::processSpokenQuery)
    }

    private fun processSpokenQuery(text: String, hint: String? = null) {
        val state = _uiState.value
        if (state.isProcessing) return
        if (text.isBlank()) return fail("No speech detected.")
        _uiState.update { it.copy(isListening = false) }
        val command = playbackCommand(text)
        if (command != null && command != Playback.STOP && state.assistantReply.isBlank())
            return fail("Ask a question first, then say repeat.")
        when (command) {
            Playback.REPEAT -> return readReply()
            Playback.STOP -> return stopSession()
            Playback.PAUSE -> return onEvent(VoiceUiEvent.Pause)
            Playback.RESUME -> return readReply(if (state.paused) position else 0)
            null -> Unit
        }
        val language = if (state.autoLanguage) detectedLanguage(text,hint,state.selectedLanguage) else state.selectedLanguage
        val route = voiceDestination(text)
        val context = if (lastReplyAt > 0 && android.os.SystemClock.elapsedRealtime() - lastReplyAt < 180000 &&
            state.spokenText != text && state.assistantReply.isNotBlank())
            state.spokenText.take(350) + "\n" + state.assistantReply.take(700) else ""
        _uiState.update { it.copy(spokenText = text, assistantReply = "", destination = route,
            paused = false, isProcessing = route == null, errorMessage = null) }
        if (route != null) { lastReplyAt = 0L; return }
        task = viewModelScope.launch {
            val res = sendChatMessageUseCase.send(text, language, voice = true, context = context)
            if (res.isSuccess) {
                lastReplyAt = android.os.SystemClock.elapsedRealtime()
                _uiState.update { it.copy(isProcessing = false, assistantReply = res.getOrThrow().text, replyLanguage = language) }
                if (_uiState.value.autoSpeak) readReply() else scheduleNext()
            } else fail(res.exceptionOrNull()?.message ?: "Could not answer. Please try again.")
        }
    }

    private fun scheduleNext() {
        if (!_uiState.value.handsFree) return
        if (++turns >= 5) { stopSession(); return }
        nextTurn?.cancel()
        nextTurn = viewModelScope.launch {
            delay(900)
            if (_uiState.value.handsFree) startVoiceInput()
        }
    }

    private fun readReply(offset: Int = 0) {
        val state = _uiState.value
        if (state.assistantReply.isBlank() || state.isListening || state.isProcessing) return
        nextTurn?.cancel()
        val current = ++generation
        position = offset
        _uiState.update { it.copy(isSpeaking = true, paused = false, errorMessage = null) }
        audioSpeechManager.speak(state.assistantReply, state.replyLanguage, if (state.slow) 0.73f else 0.9f, offset) { error ->
            if (generation == current) {
                _uiState.update { it.copy(isSpeaking = false, errorMessage = error) }
                if (error == null) scheduleNext() else stopSession()
            }
        }
    }

    override fun onCleared() {
        stopSession()
        super.onCleared()
    }
}
