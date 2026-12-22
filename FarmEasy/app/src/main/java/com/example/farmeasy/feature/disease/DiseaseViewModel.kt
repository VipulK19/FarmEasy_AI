package com.example.farmeasy.feature.disease

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.farmeasy.core.ml.UnrecognizedCropImage
import com.example.farmeasy.domain.model.CropDiseaseAnalysis
import com.example.farmeasy.domain.usecase.AnalyzeDiseaseUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AnalysisState {
    object Idle : AnalysisState
    object Loading : AnalysisState
    data class Success(val analysis: CropDiseaseAnalysis) : AnalysisState
    data class LowConfidence(val observation: String, val reasonCode: String) : AnalysisState
    data class Error(val message: String) : AnalysisState
}

data class DiseaseUiState(
    val language: String = "English",
    val knownCrop: String? = null,
    val photo: ByteArray? = null,
    val retrySeconds: Int = 0,
    val accountLimit: Boolean = false,
    val historyError: Boolean = false,
    val imageUriString: String? = null,
    val isAnalyzing: Boolean = false,
    val currentAnalysis: CropDiseaseAnalysis? = null,
    val analysisState: AnalysisState = AnalysisState.Idle,
    val loadingHistory: Boolean = true,
    val history: List<CropDiseaseAnalysis> = emptyList(),
    val errorMessage: String? = null
)

sealed interface DiseaseUiEvent {
    data class CropSelected(val name: String?) : DiseaseUiEvent
    data class ImageSelected(val uriString: String?) : DiseaseUiEvent
    data class Open(val report: CropDiseaseAnalysis) : DiseaseUiEvent
    data class Delete(val id: String) : DiseaseUiEvent
    object CameraUnavailable : DiseaseUiEvent
    object AnalyzeClicked : DiseaseUiEvent
    object ClearCurrentResult : DiseaseUiEvent
    object ClearHistory : DiseaseUiEvent
    object DismissError : DiseaseUiEvent
}

class DiseaseViewModel(
    private val analyzeDiseaseUseCase: AnalyzeDiseaseUseCase,
    preferences: com.example.farmeasy.domain.repository.PreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiseaseUiState())
    val uiState: StateFlow<DiseaseUiState> = _uiState.asStateFlow()

    init {
        loadHistory()
        viewModelScope.launch {
            preferences.getPreferences().collect { prefs -> _uiState.update { it.copy(language = prefs.selectedLanguage) } }
        }
        viewModelScope.launch {
            val failed = analyzeDiseaseUseCase.refreshReports().isFailure
            _uiState.update { it.copy(historyError = failed) }
        }
    }

    private fun loadHistory() {
        viewModelScope.launch {
            analyzeDiseaseUseCase.getHistory().collect { list ->
                _uiState.update { it.copy(loadingHistory = false, history = list) }
            }
        }
    }

    fun onEvent(event: DiseaseUiEvent) {
        if (_uiState.value.isAnalyzing) return
        when (event) {
            is DiseaseUiEvent.CropSelected -> _uiState.update {
                it.copy(knownCrop = event.name, currentAnalysis = null, errorMessage = null, analysisState = AnalysisState.Idle)
            }
            is DiseaseUiEvent.Open -> {
                val report = event.report
                _uiState.update { it.copy(currentAnalysis = report, imageUriString = null, photo = null,
                    analysisState = AnalysisState.Success(report), errorMessage = null) }
                if (report.saved) viewModelScope.launch {
                    val photo = analyzeDiseaseUseCase.photo(report.id).getOrNull()
                    _uiState.update { if (it.currentAnalysis?.id == report.id) it.copy(photo = photo,
                        errorMessage = if (photo == null) "photo" else null) else it }
                }
            }
            is DiseaseUiEvent.Delete -> viewModelScope.launch {
                if (analyzeDiseaseUseCase.remove(event.id).isSuccess) {
                    if (_uiState.value.currentAnalysis?.id == event.id) onEvent(DiseaseUiEvent.ClearCurrentResult)
                } else _uiState.update { it.copy(errorMessage = "delete") }
            }
            is DiseaseUiEvent.ImageSelected -> _uiState.update {
                it.copy(
                    imageUriString = event.uriString, photo = null, knownCrop = null,
                    errorMessage = null,
                    analysisState = AnalysisState.Idle,
                    currentAnalysis = null
                )
            }
            DiseaseUiEvent.CameraUnavailable -> _uiState.update { it.copy(errorMessage = "Camera unavailable. Choose a gallery photo or try again.") }
            is DiseaseUiEvent.AnalyzeClicked -> analyze()
            is DiseaseUiEvent.ClearCurrentResult -> _uiState.update {
                it.copy(
                    currentAnalysis = null,
                    imageUriString = null, photo = null, errorMessage = null,
                    analysisState = AnalysisState.Idle
                )
            }
            is DiseaseUiEvent.ClearHistory -> viewModelScope.launch { analyzeDiseaseUseCase.clearHistory() }
            is DiseaseUiEvent.DismissError -> _uiState.update { it.copy(errorMessage = null) }
        }
    }

    private fun analyze() {
        val s = _uiState.value
        if (s.isAnalyzing || s.retrySeconds > 0) return
        if (s.imageUriString.isNullOrBlank()) {
            val msg = "Please select an image to identify."
            _uiState.update {
                it.copy(
                    errorMessage = msg,
                    analysisState = AnalysisState.Error(msg)
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isAnalyzing = true,
                errorMessage = null,
                currentAnalysis = null,
                analysisState = AnalysisState.Loading
            )
        }
        viewModelScope.launch {
            val result = analyzeDiseaseUseCase.analyze(s.knownCrop ?: "Auto-Detect", s.imageUriString)
            if (result.isSuccess) {
                val analysis = result.getOrNull()!!
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        currentAnalysis = analysis,
                        analysisState = AnalysisState.Success(analysis)
                    )
                }
            } else {
                val limit = result.exceptionOrNull() as? com.example.farmeasy.data.remote.groq.CropRateLimit
                if (limit != null) {
                    val until = android.os.SystemClock.elapsedRealtime() + limit.seconds * 1000L
                    _uiState.update { it.copy(isAnalyzing = false, errorMessage = null,
                        retrySeconds = limit.seconds, accountLimit = limit.account, analysisState = AnalysisState.Idle) }
                    while (_uiState.value.retrySeconds > 0) {
                        kotlinx.coroutines.delay(1000)
                        val left = (until - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0)
                        _uiState.update { it.copy(retrySeconds = ((left + 999) / 1000).toInt()) }
                    }
                    return@launch
                }
                val errMessage = result.exceptionOrNull()?.message ?: "Analysis could not be completed."
                val uncertain = result.exceptionOrNull() as? UnrecognizedCropImage
                val state = if (uncertain != null) AnalysisState.LowConfidence(uncertain.observation, uncertain.reasonCode)
                    else AnalysisState.Error(errMessage)

                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        errorMessage = errMessage,
                        analysisState = state
                    )
                }
            }
        }
    }
}
