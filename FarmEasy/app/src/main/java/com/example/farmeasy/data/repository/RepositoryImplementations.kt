package com.example.farmeasy.data.repository

import com.example.farmeasy.core.ml.CropDiseaseClassifier
import com.example.farmeasy.core.ml.SoilRecommendationEngine
import com.example.farmeasy.data.local.PreferencesDataStore
import com.example.farmeasy.data.local.dao.*
import com.example.farmeasy.data.remote.groq.GroqService
import com.example.farmeasy.data.remote.groq.AdvisoryException
import com.example.farmeasy.data.remote.weather.OpenMeteoService
import com.example.farmeasy.data.sample.SampleData
import com.example.farmeasy.domain.model.*
import com.example.farmeasy.domain.repository.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlin.math.*
import kotlinx.coroutines.sync.withLock

class FarmRepositoryImpl(
    private val farmDao: FarmDao,
    private val cropDao: CropDao
) : FarmRepository {

    suspend fun seedSampleDataIfEmpty() {
        val currentFarms = farmDao.farmsFlow.first()
        if (currentFarms.isEmpty()) {
            for (farm in SampleData.sampleFarms) {
                farmDao.insertOrUpdate(farm)
            }
            for (crop in SampleData.sampleCrops) {
                cropDao.insertOrUpdate(crop)
            }
        }
    }

    override fun getFarms(): Flow<List<Farm>> = farmDao.farmsFlow

    override suspend fun addFarm(farm: Farm): Result<Unit> {
        farmDao.insertOrUpdate(farm)
        return Result.success(Unit)
    }

    override suspend fun updateFarm(farm: Farm): Result<Unit> {
        farmDao.insertOrUpdate(farm)
        return Result.success(Unit)
    }

    override suspend fun deleteFarm(farmId: String): Result<Unit> {
        farmDao.delete(farmId)
        return Result.success(Unit)
    }

    override fun getCrops(farmId: String): Flow<List<Crop>> {
        return cropDao.getCropsForFarmFlow(farmId)
    }

    override suspend fun addCrop(crop: Crop): Result<Unit> {
        cropDao.insertOrUpdate(crop)
        return Result.success(Unit)
    }

    override suspend fun updateCrop(crop: Crop): Result<Unit> {
        cropDao.insertOrUpdate(crop)
        return Result.success(Unit)
    }

    override suspend fun deleteCrop(cropId: String, farmId: String): Result<Unit> {
        cropDao.delete(cropId, farmId)
        return Result.success(Unit)
    }
}

class DiseaseRepositoryImpl(
    private val classifier: CropDiseaseClassifier,
    private val diseaseDao: DiseaseDao,
    private val groqService: GroqService? = null,
    private val preferencesDataStore: PreferencesDataStore? = null
) : DiseaseRepository {

    override fun getAnalysisHistory(): Flow<List<CropDiseaseAnalysis>> = diseaseDao.historyFlow

    override suspend fun analyzeCrop(cropName: String, imageUriString: String?): Result<CropDiseaseAnalysis> {
        return try {
            val baseAnalysis = classifier.classifyImage(imageUriString)
            if (baseAnalysis.imageKind == CropImageKind.PRODUCE) return Result.success(baseAnalysis)

            var finalAnalysis = baseAnalysis
            if (!baseAnalysis.topPrediction.conditionName.endsWith(" - healthy", ignoreCase = true) &&
                groqService != null && preferencesDataStore != null
            ) {
                try {
                    val prefs = preferencesDataStore.preferencesFlow.first()
                    val detectedName = baseAnalysis.topPrediction.conditionName
                    val confidencePct = (baseAnalysis.topPrediction.confidence * 100).toInt()

                    val prompt = """
                        A crop leaf classifier suggested "$detectedName" with a model score of $confidencePct%.

                        Provide general agronomic guidance for this predicted condition in five sections using the exact English headings below, with the content in the requested language. Treat the prediction as tentative and ask the grower to confirm it before applying treatments.
                        CAUSE: <likely cause category and agent, including water mold or pest where appropriate>
                        SYMPTOMS: <specific visible signs the farmer can check on the plant>
                        BIOLOGICAL: <condition-specific organic management including when there is no cure>
                        CHEMICAL: <when to consult local agricultural extension about registered products and follow label directions>
                        PREVENTIVE: <cultural practices, irrigation management, and crop sanitation>
                    """.trimIndent()

                    val aiResponse = groqService.getAgriculturalAdvice(
                        prompt = prompt,
                        language = prefs.selectedLanguage
                    )

                    val text = aiResponse.text
                    if (text.isNotBlank() && !aiResponse.isDemoResponse) {
                        val bioAdvice = extractSection(text, "BIOLOGICAL:") ?: baseAnalysis.topPrediction.biologicalTreatment
                        val chemAdvice = extractSection(text, "CHEMICAL:") ?: baseAnalysis.topPrediction.chemicalTreatment
                        val prevAdvice = extractSection(text, "PREVENTIVE:") ?: baseAnalysis.topPrediction.preventiveMeasures

                        val updatedPrediction = baseAnalysis.topPrediction.copy(
                            rootCause = extractSection(text, "CAUSE:") ?: baseAnalysis.topPrediction.rootCause,
                            symptoms = extractSection(text, "SYMPTOMS:") ?: baseAnalysis.topPrediction.symptoms,
                            biologicalTreatment = bioAdvice.ifBlank { baseAnalysis.topPrediction.biologicalTreatment },
                            chemicalTreatment = chemAdvice.ifBlank { baseAnalysis.topPrediction.chemicalTreatment },
                            preventiveMeasures = prevAdvice.ifBlank { baseAnalysis.topPrediction.preventiveMeasures }
                        )
                        finalAnalysis = baseAnalysis.copy(topPrediction = updatedPrediction)
                    }
                } catch (_: Exception) {}
            }

            diseaseDao.insert(finalAnalysis)
            Result.success(finalAnalysis)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun extractSection(fullText: String, header: String): String? {
        val headings = Regex("(?im)^\\s*(CAUSE|SYMPTOMS|BIOLOGICAL|CHEMICAL|PREVENTIVE):")
            .findAll(fullText).toList()
        val index = headings.indexOfFirst { it.groupValues[1].equals(header.removeSuffix(":"), ignoreCase = true) }
        if (index < 0) return null
        val end = headings.getOrNull(index + 1)?.range?.first ?: fullText.length
        return fullText.substring(headings[index].range.last + 1, end).trim().ifBlank { null }
    }

    override suspend fun clearHistory(): Result<Unit> {
        diseaseDao.clear()
        return Result.success(Unit)
    }
}

class SoilRepositoryImpl(
    private val engine: SoilRecommendationEngine,
    private val soilDao: SoilDao
) : SoilRepository {

    override fun getAssessmentHistory(): Flow<List<SoilAssessment>> = soilDao.historyFlow

    override suspend fun assessSoil(parameters: SoilParameters): Result<SoilAssessment> {
        return try {
            val result = engine.assess(parameters)
            soilDao.insert(result)
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun clearHistory(): Result<Unit> {
        soilDao.clear()
        return Result.success(Unit)
    }
}

class RecommendationRepositoryImpl(
    private val groqService: GroqService? = null,
    private val preferencesDataStore: PreferencesDataStore? = null
) : RecommendationRepository {
    private val _recommendationsFlow = MutableStateFlow(SampleData.sampleRecommendations)

    override fun getRecommendations(): Flow<List<AgriculturalRecommendation>> = _recommendationsFlow

    override suspend fun refreshRecommendations(): Result<List<AgriculturalRecommendation>> {
        if (groqService != null && preferencesDataStore != null) {
            try {
                val prefs = preferencesDataStore.preferencesFlow.first()
                val prompt = "Provide 3 short prioritized seasonal agricultural field advisory recommendations for Indian farmers in format Category|Title|Action|Rationale|Safety. Example: Disease|Leaf Spot|Spray Hexaconazole|Moist weather|Wear gloves"
                val response = groqService.getAgriculturalAdvice(
                    prompt = prompt,
                    language = prefs.selectedLanguage
                )
                if (response.text.isNotBlank() && !response.isDemoResponse) {
                    val lines = response.text.lines().filter { it.contains("|") }
                    val newRecs = lines.mapIndexed { idx, line ->
                        val parts = line.split("|").map { it.trim() }
                        AgriculturalRecommendation(
                            id = "ai_rec_${idx}_${System.currentTimeMillis()}",
                            category = parts.getOrNull(0) ?: "General",
                            title = parts.getOrNull(1) ?: "Seasonal Field Advisory",
                            actionSuggested = parts.getOrNull(2) ?: response.text.take(80),
                            rationale = parts.getOrNull(3) ?: "Generated via Groq AI advisory engine",
                            safetyPrecautions = parts.getOrNull(4) ?: "Observe certified label safety guidelines",
                            confidenceScore = 0.94f
                        )
                    }
                    if (newRecs.isNotEmpty()) {
                        _recommendationsFlow.value = newRecs
                    }
                }
            } catch (_: Exception) {}
        }
        return Result.success(_recommendationsFlow.value)
    }
}

class SchemeRepositoryImpl : SchemeRepository {
    private val schemesFlow = MutableStateFlow(SampleData.sampleSchemes)
    private val loansFlow = MutableStateFlow(SampleData.sampleLoans)

    override fun getSchemes(): Flow<List<Scheme>> = schemesFlow
    override fun getLoans(): Flow<List<LoanInformation>> = loansFlow

    override suspend fun searchSchemes(query: String): List<Scheme> {
        if (query.isBlank()) return schemesFlow.value
        val q = query.lowercase().trim()
        return schemesFlow.value.filter {
            it.title.lowercase().contains(q) ||
                    it.category.lowercase().contains(q) ||
                    it.benefitSummary.lowercase().contains(q)
        }
    }
}

class DealerRepositoryImpl : DealerRepository {
    private val dealersFlow = MutableStateFlow(SampleData.sampleDealers)

    override fun getNearbyDealers(latitude: Double, longitude: Double): Flow<List<Dealer>> {
        val updated = dealersFlow.value.map { dealer ->
            val dist = calculateDistanceKm(latitude, longitude, dealer.latitude, dealer.longitude)
            dealer.copy(distanceKm = (dist * 10).roundToInt() / 10.0)
        }.sortedBy { it.distanceKm }
        dealersFlow.value = updated
        return dealersFlow
    }

    override suspend fun searchDealers(query: String): List<Dealer> {
        if (query.isBlank()) return dealersFlow.value
        val q = query.lowercase().trim()
        return dealersFlow.value.filter {
            it.businessName.lowercase().contains(q) ||
                    it.dealerType.lowercase().contains(q) ||
                    it.address.lowercase().contains(q)
        }
    }

    private fun calculateDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0 // Radius of earth in km
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }
}

class MarketplaceRepositoryImpl(
    private val cartDao: CartDao
) : MarketplaceRepository {
    private val productsFlow = MutableStateFlow(SampleData.sampleProducts)
    private val ordersFlow = MutableStateFlow<List<Order>>(emptyList())

    override fun getProducts(category: String?): Flow<List<MarketplaceProduct>> {
        if (category == null || category == "All") return productsFlow
        val filtered = SampleData.sampleProducts.filter { it.category == category }
        return MutableStateFlow(filtered)
    }

    override fun getCart(): Flow<List<CartItem>> = cartDao.cartFlow

    override suspend fun addToCart(product: MarketplaceProduct, quantity: Int) {
        val current = cartDao.cartFlow.first()
        val existing = current.find { it.product.id == product.id }
        if (existing != null) {
            cartDao.insertOrUpdate(existing.copy(quantity = existing.quantity + quantity))
        } else {
            cartDao.insertOrUpdate(CartItem(product = product, quantity = quantity))
        }
    }

    override suspend fun updateQuantity(productId: String, quantity: Int) {
        if (quantity <= 0) {
            cartDao.delete(productId)
        } else {
            val current = cartDao.cartFlow.first()
            val existing = current.find { it.product.id == productId }
            if (existing != null) {
                cartDao.insertOrUpdate(existing.copy(quantity = quantity))
            }
        }
    }

    override suspend fun removeFromCart(productId: String) {
        cartDao.delete(productId)
    }

    override suspend fun clearCart() {
        cartDao.clear()
    }

    override fun getOrders(): Flow<List<Order>> = ordersFlow

    override suspend fun placeOrder(deliveryAddress: String): Result<Order> =
        Result.failure(IllegalStateException("Online checkout is unavailable until seller fulfillment and payment verification are configured."))

}

class WeatherRepositoryImpl(
    private val openMeteoService: OpenMeteoService
) : WeatherRepository {
    private val weatherFlow = MutableStateFlow(WeatherReport(locationName = "", lastUpdated = 0))
    private val weatherLock = kotlinx.coroutines.sync.Mutex()
    private val cache = mutableMapOf<Pair<Double, Double>, WeatherReport>()

    override fun getWeather(): Flow<WeatherReport> = weatherFlow

    override suspend fun refreshWeather(latitude: Double, longitude: Double): Result<WeatherReport> {
        return weatherLock.withLock {
            val location = latitude to longitude
            weatherFlow.value = cache[location]?.copy(isCached = true)
                ?: WeatherReport(locationName = "", lastUpdated = 0)
            try {
                val fresh = openMeteoService.fetchWeather(latitude, longitude)
                cache[location] = fresh
                weatherFlow.value = fresh
                Result.success(fresh)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }
    }
}

class ChatRepositoryImpl(
    private val groqService: GroqService,
    private val chatDao: ChatDao,
    private val preferencesDataStore: PreferencesDataStore
) : ChatRepository {

    override fun getMessages(): Flow<List<ChatMessage>> = chatDao.messagesFlow

    override suspend fun sendMessage(prompt: String, language: String): Result<ChatMessage> {
        val userMsg = ChatMessage(
            sender = MessageSender.USER,
            text = prompt,
            language = language,
            isDemoResponse = false
        )
        return try {
            chatDao.insert(userMsg)
            val instructions = "Answer in simple $language for a farmer listening on a phone. " +
                "Use plain text, no Markdown or tables. Start with the main answer. " +
                "Keep it under 100 words unless more detail is requested.\nQuestion: "
            val response = groqService.getAgriculturalAdvice(
                if (instructions.length + prompt.length <= 3000) instructions + prompt else prompt,
                language
            )
            chatDao.insert(response)
            Result.success(response)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(if (error is AdvisoryException) error else
                IllegalStateException("Could not get an answer. Check your connection and retry.", error))
        }
    }

    override suspend fun clearChat(): Result<Unit> {
        chatDao.clear()
        return Result.success(Unit)
    }
}

class NotificationRepositoryImpl(
    private val notificationDao: NotificationDao
) : NotificationRepository {

    suspend fun seedSampleIfEmpty() {
        val current = notificationDao.notificationsFlow.first()
        if (current.isEmpty()) {
            for (notif in SampleData.sampleNotifications) {
                notificationDao.insert(notif)
            }
        }
    }

    override fun getNotifications(): Flow<List<AppNotification>> = notificationDao.notificationsFlow

    override suspend fun markAsRead(id: String) {
        notificationDao.markAsRead(id)
    }

    override suspend fun clearAll() {
        notificationDao.clear()
    }
}

class PreferencesRepositoryImpl(
    private val preferencesDataStore: PreferencesDataStore
) : PreferencesRepository {
    override fun getPreferences(): Flow<UserPreferences> = preferencesDataStore.preferencesFlow
    override suspend fun updateLanguage(language: String) = preferencesDataStore.setLanguage(language)
    override suspend fun updateDarkMode(isDark: Boolean) = preferencesDataStore.setDarkMode(isDark)
    override suspend fun updateVoiceEnabled(enabled: Boolean) = preferencesDataStore.setVoiceEnabled(enabled)
    override suspend fun updateDemoMode(isDemo: Boolean) = preferencesDataStore.setDemoMode(isDemo)
    override suspend fun updateSupabaseConfig(url: String, anonKey: String) = preferencesDataStore.setSupabaseConfig(url, anonKey)
    override suspend fun updateGroqApiKey(apiKey: String) = preferencesDataStore.setGroqApiKey(apiKey)
}
