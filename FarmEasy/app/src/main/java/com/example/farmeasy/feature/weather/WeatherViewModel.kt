package com.example.farmeasy.feature.weather

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.farmeasy.domain.model.*
import com.example.farmeasy.domain.repository.AuthRepository
import com.example.farmeasy.domain.usecase.GetWeatherUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WeatherUiState(
    val home: RegionContext? = null,
    val language: String = "English",
    val weather: WeatherReport = WeatherReport(lastUpdated = 0),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

sealed interface WeatherUiEvent {
    data class LocationSelected(val place: WeatherPlace) : WeatherUiEvent
    object Home : WeatherUiEvent
    object Refresh : WeatherUiEvent
    object DismissError : WeatherUiEvent
}

class WeatherViewModel(
    private val getWeatherUseCase: GetWeatherUseCase,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(WeatherUiState())
    val uiState: StateFlow<WeatherUiState> = _uiState.asStateFlow()

    private var loading: kotlinx.coroutines.Job? = null

    init {
        viewModelScope.launch {
            getWeatherUseCase().collect { report -> _uiState.update { it.copy(weather = report) } }
        }
        viewModelScope.launch {
            authRepository.getCurrentFarmer().collect { farmer ->
                _uiState.update { it.copy(home = farmer?.region, language = farmer?.preferredLanguage ?: "English") }
                refresh()
            }
        }
    }

    fun onEvent(event: WeatherUiEvent) {
        when (event) {
            is WeatherUiEvent.LocationSelected -> refresh(event.place)
            WeatherUiEvent.Home -> refresh(reset = true)
            WeatherUiEvent.Refresh -> refresh()
            WeatherUiEvent.DismissError -> _uiState.update { it.copy(errorMessage = null) }
        }
    }

    private fun refresh(place: WeatherPlace? = null, reset: Boolean = false) {
        loading?.cancel()
        loading = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = getWeatherUseCase.refresh(_uiState.value.home, place, reset)
            _uiState.update { it.copy(isLoading = false, errorMessage = result.exceptionOrNull()?.message ?: if (result.isFailure) "network" else null) }
        }
    }
}
