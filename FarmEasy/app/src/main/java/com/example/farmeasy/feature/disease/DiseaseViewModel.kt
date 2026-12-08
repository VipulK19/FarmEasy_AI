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
    data class LowConfidence(val message: String) : AnalysisState
    data class Error(val message: String) : AnalysisState
}

data class DiseaseUiState(
    val imageUriString: String? = null,
    val isAnalyzing: Boolean = false,
    val currentAnalysis: CropDiseaseAnalysis? = null,
    val analysisState: AnalysisState = AnalysisState.Idle,
    val history: List<CropDiseaseAnalysis> = emptyList(),
    val errorMessage: String? = null
)

sealed interface DiseaseUiEvent {
    data class ImageSelected(val uriString: String?) : DiseaseUiEvent
    object CameraUnavailable : DiseaseUiEvent
    object AnalyzeClicked : DiseaseUiEvent
    object ClearCurrentResult : DiseaseUiEvent
    object ClearHistory : DiseaseUiEvent
    object DismissError : DiseaseUiEvent
}

class DiseaseViewModel(
    private val analyzeDiseaseUseCase: AnalyzeDiseaseUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiseaseUiState())
    val uiState: StateFlow<DiseaseUiState> = _uiState.asStateFlow()

    init {
        loadHistory()
    }

    private fun loadHistory() {
        viewModelScope.launch {
            analyzeDiseaseUseCase.getHistory().collect { list ->
                _uiState.update { it.copy(history = list) }
            }
        }
    }

    fun onEvent(event: DiseaseUiEvent) {
        when (event) {
            is DiseaseUiEvent.ImageSelected -> _uiState.update {
                it.copy(
                    imageUriString = event.uriString,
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
                    imageUriString = null,
                    analysisState = AnalysisState.Idle
                )
            }
            is DiseaseUiEvent.ClearHistory -> viewModelScope.launch { analyzeDiseaseUseCase.clearHistory() }
            is DiseaseUiEvent.DismissError -> _uiState.update { it.copy(errorMessage = null) }
        }
    }

    private fun analyze() {
        val s = _uiState.value
        if (s.isAnalyzing) return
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
            val result = analyzeDiseaseUseCase.analyze("Auto-Detect", s.imageUriString)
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
                val errMessage = result.exceptionOrNull()?.message ?: "Analysis could not be completed."
                val isLowConf = result.exceptionOrNull() is UnrecognizedCropImage
                val state = if (isLowConf) AnalysisState.LowConfidence(errMessage) else AnalysisState.Error(errMessage)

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
