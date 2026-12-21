package com.example.farmeasy.domain.repository

import com.example.farmeasy.domain.model.*
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    fun getCurrentFarmer(): Flow<Farmer?>
    suspend fun login(phoneOrEmail: String, password: String): Result<Farmer>
    suspend fun register(farmer: Farmer, password: String): Result<Farmer>
    suspend fun logout(): Result<Unit>
    suspend fun loginAsDemoFarmer(): Farmer
    suspend fun updateProfile(farmer: Farmer): Result<Farmer>
}

interface FarmRepository {
    fun getFarms(): Flow<List<Farm>>
    suspend fun addFarm(farm: Farm): Result<Unit>
    suspend fun updateFarm(farm: Farm): Result<Unit>
    suspend fun deleteFarm(farmId: String): Result<Unit>
    fun getCrops(farmId: String): Flow<List<Crop>>
    suspend fun addCrop(crop: Crop): Result<Unit>
    suspend fun updateCrop(crop: Crop): Result<Unit>
    suspend fun deleteCrop(cropId: String, farmId: String = ""): Result<Unit>
}

interface DiseaseRepository {
    suspend fun refreshReports(): Result<Unit>
    suspend fun photo(id: String): Result<ByteArray>
    suspend fun remove(id: String): Result<Unit>
    fun getAnalysisHistory(): Flow<List<CropDiseaseAnalysis>>
    suspend fun analyzeCrop(cropName: String, imageUriString: String?): Result<CropDiseaseAnalysis>
    suspend fun clearHistory(): Result<Unit>
}

interface SoilRepository {
    fun getAssessmentHistory(): Flow<List<SoilAssessment>>
    suspend fun assessSoil(parameters: SoilParameters): Result<SoilAssessment>
    suspend fun clearHistory(): Result<Unit>
}

interface RecommendationRepository {
    fun getRecommendations(): Flow<List<AgriculturalRecommendation>>
    suspend fun refreshRecommendations(): Result<List<AgriculturalRecommendation>>
}

interface SchemeRepository {
    fun getSchemes(): Flow<List<Scheme>>
    fun getLoans(): Flow<List<LoanInformation>>
    suspend fun searchSchemes(query: String): List<Scheme>
}

interface DealerRepository {
    suspend fun rate(id: String, stars: Int)
    suspend fun nearby(place: WeatherPlace, radius: Int): List<Dealer>
    suspend fun favourite(id: String, save: Boolean)
}

interface MarketplaceRepository {
    fun changes(): Flow<Unit> = kotlinx.coroutines.flow.emptyFlow()
    suspend fun request(data: kotlinx.serialization.json.JsonObject, image: ByteArray? = null): kotlinx.serialization.json.JsonObject
}

interface WeatherRepository {
    fun getWeather(): Flow<WeatherReport>
    suspend fun refreshWeather(region: RegionContext?, selected: WeatherPlace? = null, reset: Boolean = false): Result<WeatherReport>
}

interface ChatRepository {
    fun getMessages(): Flow<List<ChatMessage>>
    suspend fun transcribe(pcm: ByteArray): Pair<String, String>
    suspend fun sendMessage(prompt: String, language: String, voice: Boolean = false, context: String = ""): Result<ChatMessage>
    suspend fun clearChat(): Result<Unit>
}

interface NotificationRepository {
    fun getNotifications(): Flow<List<AppNotification>>
    suspend fun markAsRead(id: String)
    suspend fun clearAll()
}

interface PreferencesRepository {
    fun getPreferences(): Flow<UserPreferences>
    suspend fun updateChatLanguage(language: String)
    suspend fun updateVoiceLanguage(language: String)
    suspend fun updateLanguage(language: String)
    suspend fun updateDarkMode(isDark: Boolean)
    suspend fun updateVoiceEnabled(enabled: Boolean)
    suspend fun updateDemoMode(isDemo: Boolean)
    suspend fun updateSupabaseConfig(url: String, anonKey: String)
    suspend fun updateGroqApiKey(apiKey: String)
}
