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
    val errorMessage: String? = null
)

sealed interface VoiceUiEvent {
    data class LanguageSelected(val language: String) : VoiceUiEvent
    data class ReadoutChanged(val enabled: Boolean) : VoiceUiEvent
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

    init {
        viewModelScope.launch {
            audioSpeechManager.isListening.collect { listening ->
                _uiState.update { it.copy(isListening = listening) }
            }
        }

        viewModelScope.launch {
            preferencesRepository.getPreferences().collect { prefs ->
                _uiState.update { it.copy(selectedLanguage = prefs.selectedLanguage, autoSpeak = prefs.isVoiceEnabled) }
            }
        }
    }

    fun onEvent(event: VoiceUiEvent) {
        when (event) {
            is VoiceUiEvent.LanguageSelected -> {
                val state = _uiState.value
                if (state.isListening || state.isProcessing || state.selectedLanguage == event.language) return
                if (state.isSpeaking) onEvent(VoiceUiEvent.StopTts)
                viewModelScope.launch { preferencesRepository.updateLanguage(event.language) }
            }
            is VoiceUiEvent.ReadoutChanged -> {
                if (!event.enabled && _uiState.value.isSpeaking) onEvent(VoiceUiEvent.StopTts)
                viewModelScope.launch { preferencesRepository.updateVoiceEnabled(event.enabled) }
            }
            VoiceUiEvent.Navigated -> _uiState.update { it.copy(destination = null) }
            VoiceUiEvent.Leave -> {
                audioSpeechManager.cancelListening()
                audioSpeechManager.stopSpeaking()
                _uiState.update { it.copy(isSpeaking = false) }
            }
            VoiceUiEvent.PermissionDenied -> _uiState.update { it.copy(errorMessage = "Allow microphone access in Settings → Apps → FarmEasy → Permissions.") }
            VoiceUiEvent.Replay -> readReply()
            is VoiceUiEvent.StartListening -> startVoiceInput()
            is VoiceUiEvent.StopListening -> audioSpeechManager.stopListening()
            is VoiceUiEvent.SpokenResultReceived -> processSpokenQuery(event.text)
            is VoiceUiEvent.StopTts -> {
                audioSpeechManager.stopSpeaking()
                _uiState.update { it.copy(isSpeaking = false) }
            }
            is VoiceUiEvent.DismissError -> _uiState.update { it.copy(errorMessage = null) }
        }
    }

    private fun startVoiceInput() {
        if (_uiState.value.isProcessing) return
        _uiState.update { it.copy(errorMessage = null, isSpeaking = false) }
        val langCode = when (_uiState.value.selectedLanguage.lowercase()) {
            "hindi" -> "hi-IN"
            "marathi" -> "mr-IN"
            else -> "en-IN"
        }
        audioSpeechManager.stopSpeaking()
        audioSpeechManager.startListening(langCode, { reason ->
            _uiState.update { it.copy(errorMessage = reason) }
        }) { recognized ->
            processSpokenQuery(recognized)
        }
    }

    private fun processSpokenQuery(text: String) {
        if (text.isBlank() || _uiState.value.isProcessing) return
        val language = _uiState.value.selectedLanguage
        val route = voiceDestination(text)
        _uiState.update { it.copy(spokenText = text, assistantReply = "", destination = route,
            isProcessing = route == null, errorMessage = null) }
        if (route != null) return
        viewModelScope.launch {
            val res = sendChatMessageUseCase.send(text, language)
            if (res.isSuccess) {
                val reply = res.getOrNull()?.text ?: ""
                _uiState.update { it.copy(isProcessing = false, assistantReply = reply, replyLanguage = language) }
                if (_uiState.value.autoSpeak) readReply()
            } else {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = res.exceptionOrNull()?.message ?: "Could not answer. Please try again."
                    )
                }
            }
        }
    }

    private fun readReply() {
        val state = _uiState.value
        if (state.assistantReply.isBlank() || state.isListening) return
        _uiState.update { it.copy(isSpeaking = true, errorMessage = null) }
        audioSpeechManager.speak(state.assistantReply, state.replyLanguage) { reason ->
            _uiState.update { it.copy(isSpeaking = false, errorMessage = reason) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioSpeechManager.stopSpeaking()
        audioSpeechManager.cancelListening()
    }
}
