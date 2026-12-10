package com.example.farmeasy.feature.farm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.farmeasy.domain.model.Crop
import com.example.farmeasy.domain.model.Farm
import com.example.farmeasy.domain.usecase.ManageFarmUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class FarmUiState(
    val farms: List<Farm> = emptyList(),
    val selectedFarm: Farm? = null,
    val cropsForSelectedFarm: List<Crop> = emptyList(),
    // Form fields for Add/Edit Farm
    val farmNameInput: String = "",
    val farmAreaInput: String = "",
    val soilTypeInput: String = "Medium Black Soil",
    val locationNameInput: String = "",
    val latitudeInput: String = "",
    val longitudeInput: String = "",
    val isSaveSuccess: Boolean = false,
    // Add Crop Modal
    val showAddCropDialog: Boolean = false,
    val cropNameInput: String = "Soybean",
    val cropVarietyInput: String = "JS 335",
    val cropStageInput: String = "Vegetative",
    val cropNotesInput: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val farmToDelete: Farm? = null,
    val cropToDelete: Crop? = null
)

sealed interface FarmUiEvent {
    data class FarmSelected(val farm: Farm) : FarmUiEvent
    data class FarmNameChanged(val name: String) : FarmUiEvent
    data class FarmAreaChanged(val area: String) : FarmUiEvent
    data class SoilTypeChanged(val type: String) : FarmUiEvent
    data class LocationChanged(val location: String) : FarmUiEvent
    data class LatitudeChanged(val value: String) : FarmUiEvent
    data class LongitudeChanged(val value: String) : FarmUiEvent
    object SaveFarm : FarmUiEvent
    object ResetSaveState : FarmUiEvent
    data class ConfirmDeleteFarm(val farm: Farm) : FarmUiEvent
    object DismissDeleteFarm : FarmUiEvent
    object DeleteFarmConfirmed : FarmUiEvent

    object ShowAddCropModal : FarmUiEvent
    object DismissAddCropModal : FarmUiEvent
    data class CropNameChanged(val name: String) : FarmUiEvent
    data class CropVarietyChanged(val variety: String) : FarmUiEvent
    data class CropStageChanged(val stage: String) : FarmUiEvent
    data class CropNotesChanged(val notes: String) : FarmUiEvent
    object SaveCrop : FarmUiEvent
    data class ConfirmDeleteCrop(val crop: Crop) : FarmUiEvent
    object DismissDeleteCrop : FarmUiEvent
    object DeleteCropConfirmed : FarmUiEvent
    object DismissError : FarmUiEvent
}

class FarmViewModel(
    private val manageFarmUseCase: ManageFarmUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(FarmUiState())
    val uiState: StateFlow<FarmUiState> = _uiState.asStateFlow()

    private var cropCollection: Job? = null
    private var observedFarmId: String? = null

    init {
        loadFarms()
    }

    private fun loadFarms() {
        viewModelScope.launch {
            manageFarmUseCase.getFarms().collect { farms ->
                _uiState.update {
                    it.copy(
                        farms = farms,
                        selectedFarm = farms.firstOrNull { farm -> farm.id == it.selectedFarm?.id } ?: farms.firstOrNull()
                    )
                }
                loadCropsForFarm(_uiState.value.selectedFarm?.id)
            }
        }
    }

    private fun loadCropsForFarm(farmId: String?) {
        if (observedFarmId == farmId) return
        observedFarmId = farmId
        cropCollection?.cancel()
        _uiState.update { it.copy(cropsForSelectedFarm = emptyList()) }
        if (farmId == null) return
        cropCollection = viewModelScope.launch {
            manageFarmUseCase.getCrops(farmId).collect { crops ->
                _uiState.update { it.copy(cropsForSelectedFarm = crops) }
            }
        }
    }

    fun onEvent(event: FarmUiEvent) {
        when (event) {
            is FarmUiEvent.FarmSelected -> {
                _uiState.update { it.copy(selectedFarm = event.farm) }
                loadCropsForFarm(event.farm.id)
            }
            is FarmUiEvent.FarmNameChanged -> _uiState.update { it.copy(farmNameInput = event.name, errorMessage = null) }
            is FarmUiEvent.FarmAreaChanged -> _uiState.update { it.copy(farmAreaInput = event.area, errorMessage = null) }
            is FarmUiEvent.SoilTypeChanged -> _uiState.update { it.copy(soilTypeInput = event.type) }
            is FarmUiEvent.LocationChanged -> _uiState.update { it.copy(locationNameInput = event.location) }

            is FarmUiEvent.LatitudeChanged -> _uiState.update { it.copy(latitudeInput = event.value, errorMessage = null) }
            is FarmUiEvent.LongitudeChanged -> _uiState.update { it.copy(longitudeInput = event.value, errorMessage = null) }
            is FarmUiEvent.SaveFarm -> saveFarm()
            is FarmUiEvent.ResetSaveState -> _uiState.update { it.copy(isSaveSuccess = false) }
            is FarmUiEvent.ConfirmDeleteFarm -> _uiState.update { it.copy(farmToDelete = event.farm) }
            is FarmUiEvent.DismissDeleteFarm -> _uiState.update { it.copy(farmToDelete = null) }
            is FarmUiEvent.DeleteFarmConfirmed -> deleteFarm()

            is FarmUiEvent.ShowAddCropModal -> _uiState.update { it.copy(showAddCropDialog = true) }
            is FarmUiEvent.DismissAddCropModal -> _uiState.update { it.copy(showAddCropDialog = false) }
            is FarmUiEvent.CropNameChanged -> _uiState.update { it.copy(cropNameInput = event.name, errorMessage = null) }
            is FarmUiEvent.CropVarietyChanged -> _uiState.update { it.copy(cropVarietyInput = event.variety) }
            is FarmUiEvent.CropStageChanged -> _uiState.update { it.copy(cropStageInput = event.stage) }
            is FarmUiEvent.CropNotesChanged -> _uiState.update { it.copy(cropNotesInput = event.notes) }
            is FarmUiEvent.SaveCrop -> saveCrop()
            is FarmUiEvent.ConfirmDeleteCrop -> _uiState.update { it.copy(cropToDelete = event.crop) }
            is FarmUiEvent.DismissDeleteCrop -> _uiState.update { it.copy(cropToDelete = null) }
            is FarmUiEvent.DeleteCropConfirmed -> deleteCrop()

            is FarmUiEvent.DismissError -> _uiState.update { it.copy(errorMessage = null) }
        }
    }

    private fun saveFarm() {
        val s = _uiState.value
        val area = s.farmAreaInput.toDoubleOrNull()
        if (s.farmNameInput.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Farm name cannot be empty.") }
            return
        }
        if (area == null || !area.isFinite() || area <= 0.0 || area > 9999.99) {
            _uiState.update { it.copy(errorMessage = "Enter acreage between 0.01 and 9999.99 acres.") }
            return
        }

        val latitude = s.latitudeInput.toDoubleOrNull()
        val longitude = s.longitudeInput.toDoubleOrNull()
        if (s.locationNameInput.isBlank() || latitude == null || longitude == null ||
            latitude !in -90.0..90.0 || longitude !in -180.0..180.0
        ) {
            _uiState.update { it.copy(errorMessage = "Enter a location name and valid farm coordinates.") }
            return
        }

        val farm = Farm(
            name = s.farmNameInput.trim(),
            areaInAcres = area,
            soilType = s.soilTypeInput,
            locationName = s.locationNameInput.trim(),
            latitude = latitude, longitude = longitude
        )

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val res = manageFarmUseCase.saveFarm(farm)
            if (res.isSuccess) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isSaveSuccess = true,
                        farmNameInput = "",
                        selectedFarm = farm
                    )
                }
            } else {
                _uiState.update { it.copy(isLoading = false, errorMessage = res.exceptionOrNull()?.message) }
            }
        }
    }

    private fun deleteFarm() {
        val farm = _uiState.value.farmToDelete ?: return
        viewModelScope.launch {
            val result = manageFarmUseCase.deleteFarm(farm.id)
            _uiState.update { it.copy(farmToDelete = null, errorMessage = result.exceptionOrNull()?.message) }
        }
    }

    private fun saveCrop() {
        val s = _uiState.value
        val currentFarm = s.selectedFarm ?: return
        if (s.cropNameInput.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Crop name is required.") }
            return
        }

        val crop = Crop(
            farmId = currentFarm.id,
            cropName = s.cropNameInput.trim(),
            variety = s.cropVarietyInput.trim(),
            growthStage = s.cropStageInput,
            notes = s.cropNotesInput.trim()
        )

        viewModelScope.launch {
            val result = manageFarmUseCase.saveCrop(crop)
            if (result.isFailure) {
                _uiState.update { it.copy(errorMessage = result.exceptionOrNull()?.message) }
                return@launch
            }
            _uiState.update {
                it.copy(
                    showAddCropDialog = false,
                    cropNameInput = "Soybean",
                    cropVarietyInput = "",
                    cropNotesInput = ""
                )
            }
        }
    }

    private fun deleteCrop() {
        val crop = _uiState.value.cropToDelete ?: return
        viewModelScope.launch {
            manageFarmUseCase.deleteCrop(crop.id, crop.farmId)
            _uiState.update { it.copy(cropToDelete = null) }
        }
    }
}
