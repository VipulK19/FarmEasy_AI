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
    private val reports: com.example.farmeasy.data.remote.groq.CropReportService,
    private val preferences: PreferencesDataStore
) : DiseaseRepository {
    private val cloud = MutableStateFlow<List<CropDiseaseAnalysis>>(emptyList())
    private val scanLock = kotlinx.coroutines.sync.Mutex()
    private var lastDigest: ByteArray? = null
    private var lastReportId: String? = null
    private var lastScanTime = 0L

    override fun getAnalysisHistory() = kotlinx.coroutines.flow.combine(cloud, diseaseDao.historyFlow) { recent, legacy ->
        recent + legacy.filter { it.cropName != it.topPrediction.conditionName }
    }

    override suspend fun refreshReports() = reports.history().map { cloud.value = it }
    override suspend fun photo(id: String) = reports.photo(id)
    override suspend fun remove(id: String) = reports.remove(id).map {
        cloud.value = cloud.value.filterNot { row -> row.id == id }
    }

    override suspend fun analyzeCrop(cropName: String, imageUriString: String?): Result<CropDiseaseAnalysis> {
        return try {
            val (jpeg, local, route) = classifier.prepare(requireNotNull(imageUriString))
            val language = preferences.preferencesFlow.first().selectedLanguage
            val knownCrop = cropName.trim().lowercase().takeUnless { it.isBlank() || it == "auto-detect" }
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(jpeg)
            scanLock.withLock {
                // Reopening the last saved scan should not spend another request.
                val previous = cloud.value.firstOrNull { it.id == lastReportId && it.language == language && it.farmerCrop == knownCrop }
                if (previous != null && digest.contentEquals(lastDigest) &&
                    android.os.SystemClock.elapsedRealtime() - lastScanTime < 600_000L) {
                    return@withLock Result.success(previous)
                }
                val analysis = reports.analyze(jpeg, local, language, route, knownCrop)
                if (analysis.saved) {
                    cloud.value = listOf(analysis) + cloud.value.take(49)
                    lastDigest = digest
                    lastReportId = analysis.id
                    lastScanTime = android.os.SystemClock.elapsedRealtime()
                }
                Result.success(analysis)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { Result.failure(e) }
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
                val prompt = "Give three short seasonal suggestions for Indian farmers. Use one line each with exactly five fields " +
                    "Category|Title|Action|Rationale|Safety. No heading, table, numbering, products or chemical doses."
                val response = groqService.getAgriculturalAdvice(
                    prompt = prompt, feature = "recommendations",
                    language = prefs.selectedLanguage
                )
                if (response.text.isNotBlank() && !response.isDemoResponse) {
                    val lines = response.text.lines().filter { line ->
                        val fields = line.split("|")
                        fields.size == 5 && fields.none { it.isBlank() } && !line.startsWith("Category|", true)
                    }
                    val newRecs = lines.mapIndexed { idx, line ->
                        val parts = line.split("|").map { it.trim() }
                        AgriculturalRecommendation(
                            id = "ai_rec_${idx}_${System.currentTimeMillis()}",
                            category = parts[0],
                            title = parts[1],
                            actionSuggested = parts[2],
                            rationale = parts[3],
                            safetyPrecautions = parts[4]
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
    private val schemesFlow = MutableStateFlow(FarmerCatalog.schemes)
    private val loansFlow = MutableStateFlow(FarmerCatalog.loans)

    override fun getSchemes(): Flow<List<Scheme>> = schemesFlow
    override fun getLoans(): Flow<List<LoanInformation>> = loansFlow

    override suspend fun searchSchemes(query: String): List<Scheme> {
        return schemesFlow.value.filter { it.matches(query) }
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
    private val service: OpenMeteoService,
    private val finder: com.example.farmeasy.data.remote.weather.PlaceFinder,
    private val preferences: android.content.SharedPreferences
) : WeatherRepository {
    private val empty = WeatherReport(locationName = "", lastUpdated = 0)
    private val weatherFlow = MutableStateFlow(empty)
    private val weatherLock = kotlinx.coroutines.sync.Mutex()
    private val cache = mutableMapOf<WeatherPlace, WeatherReport>()
    private val json = kotlinx.serialization.json.Json
    private var lastRegion: RegionContext? = null
    private var resolved: WeatherPlace? = null

    override fun getWeather(): Flow<WeatherReport> = weatherFlow

    override suspend fun refreshWeather(region: RegionContext?, selected: WeatherPlace?, reset: Boolean): Result<WeatherReport> {
        return weatherLock.withLock {
            try {
                if (reset || lastRegion != region) {
                    resolved = null
                    lastRegion = region
                    weatherFlow.value = empty
                }
                val key = listOf(region?.locality, region?.district, region?.state, region?.pinCode).joinToString("|")
                if (reset) preferences.edit().remove("place").apply()
                if (selected != null) {
                    require(selected.valid)
                    preferences.edit().putString("region", key)
                        .putString("place", json.encodeToString(WeatherPlace.serializer(), selected)).apply()
                    resolved = selected
                }
                if (resolved == null && preferences.getString("region", null) == key) {
                    resolved = preferences.getString("place", null)?.let {
                        runCatching { json.decodeFromString(WeatherPlace.serializer(), it) }.getOrNull()?.takeIf { p -> p.valid }
                    }
                }
                val location = resolved ?: region?.let { finder.home(it) } ?: error("choose")
                resolved = location
                weatherFlow.value = cache[location]?.copy(isCached = true) ?: empty.copy(locationName = location.label)
                val fresh = service.fetchWeather(location.lat, location.lng).copy(locationName = location.label)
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

    override suspend fun transcribe(pcm: ByteArray) = groqService.transcribe(pcm).let { it.text to it.language }

    override suspend fun sendMessage(prompt: String, language: String, voice: Boolean, context: String): Result<ChatMessage> {
        val userMsg = ChatMessage(
            sender = MessageSender.USER,
            text = prompt,
            language = language,
            isDemoResponse = false
        )
        return try {
            chatDao.insert(userMsg)
            val previous = if (context.isBlank()) "" else "Previous exchange for context only: ${context.take(1100)}\n"
            val instructions = previous + "Answer in simple $language for a farmer listening on a phone. " +
                "Use plain text, no Markdown or tables. Start with the main answer. " +
                "Keep it under 100 words unless more detail is requested.\nQuestion: "
            val response = groqService.getAgriculturalAdvice(
                if (instructions.length + prompt.length <= 3000) instructions + prompt else prompt,
                language, if (voice) "voice" else "chat"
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
        groqService.clearCache()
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
