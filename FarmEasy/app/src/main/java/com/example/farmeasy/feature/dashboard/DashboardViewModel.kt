package com.example.farmeasy.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.farmeasy.domain.model.*
import com.example.farmeasy.domain.repository.AuthRepository
import com.example.farmeasy.domain.repository.FarmRepository
import com.example.farmeasy.domain.repository.RecommendationRepository
import com.example.farmeasy.domain.repository.WeatherRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DashboardUiState(
    val loadingFarms: Boolean = true,
    val loadingWeather: Boolean = true,
    val farmer: Farmer? = null,
    val weather: WeatherReport = WeatherReport(lastUpdated = 0),
    val farms: List<Farm> = emptyList(),
    val recommendations: List<AgriculturalRecommendation> = emptyList(),
    val isRefreshing: Boolean = false,
    val isDemoMode: Boolean = true
)

sealed interface DashboardUiEvent {
    object RefreshData : DashboardUiEvent
}

class DashboardViewModel(
    private val authRepository: AuthRepository,
    private val farmRepository: FarmRepository,
    private val weatherRepository: WeatherRepository,
    private val recommendationRepository: RecommendationRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        loadData()
    }

    private fun loadData() {
        viewModelScope.launch {
            authRepository.getCurrentFarmer().collect { farmer ->
                _uiState.update { it.copy(farmer = farmer, isDemoMode = farmer?.isDemoUser ?: true) }
                refreshRegionWeather(farmer?.region)
                _uiState.update { it.copy(loadingWeather = false) }
            }
        }

        viewModelScope.launch {
            weatherRepository.getWeather().collect { weather ->
                _uiState.update { it.copy(weather = weather) }
            }
        }

        viewModelScope.launch {
            farmRepository.getFarms().collect { farms ->
                _uiState.update { it.copy(loadingFarms = false, farms = farms) }
            }
        }

        viewModelScope.launch {
            recommendationRepository.getRecommendations().collect { recs ->
                _uiState.update { it.copy(recommendations = recs) }
            }
        }
    }

    fun onEvent(event: DashboardUiEvent) {
        when (event) {
            is DashboardUiEvent.RefreshData -> refresh()
        }
    }

    private suspend fun refreshRegionWeather(region: RegionContext?) {
        withContext(Dispatchers.IO) {
            weatherRepository.refreshWeather(region)
        }
    }

    private fun refresh() {
        if (_uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            try {
                refreshRegionWeather(_uiState.value.farmer?.region)
                recommendationRepository.refreshRecommendations()
            } finally {
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }
}
