package com.example.farmeasy.data.remote.weather

import android.content.Context
import android.location.Geocoder
import com.example.farmeasy.data.remote.KtorClientProvider
import com.example.farmeasy.domain.model.*
import io.ktor.client.call.body
import io.ktor.client.request.*
import io.ktor.client.plugins.timeout
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable

@Serializable private data class Results(val results: List<Place> = emptyList())
@Serializable private data class Place(
    val name: String, val latitude: Double, val longitude: Double,
    val admin1: String = "", val admin2: String = "", val country_code: String
)

class PlaceFinder(private val context: Context) {
    @Volatile private var lastHome: Pair<RegionContext, WeatherPlace>? = null

    private suspend fun searchOnline(query: String): List<WeatherPlace> {
        val response = KtorClientProvider.client.get("https://geocoding-api.open-meteo.com/v1/search") {
            parameter("name", query)
            parameter("countryCode", "IN")
            parameter("count", 20)
            timeout { requestTimeoutMillis = 6500 }
        }
        check(response.status.value == 200)
        return response.body<Results>().results.filter { it.country_code == "IN" }.map {
            WeatherPlace(it.name, it.admin2, it.admin1, it.latitude, it.longitude)
        }.filter { it.valid }
    }

    @Suppress("DEPRECATION")
    private suspend fun villages(query: String) = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext emptyList<WeatherPlace>()
        Geocoder(context, Locale.ENGLISH).getFromLocationName("$query, India", 8).orEmpty()
            .filter { it.countryCode == "IN" && it.hasLatitude() && it.hasLongitude() }
            .mapNotNull {
                val name = it.locality ?: it.subLocality ?: it.featureName ?: return@mapNotNull null
                WeatherPlace(name, it.subAdminArea.orEmpty(), it.adminArea.orEmpty(), it.latitude, it.longitude)
            }.filter { it.valid }
    }

    suspend fun search(query: String): List<WeatherPlace> {
        val online = runCatching { searchOnline(query.trim()) }
        currentCoroutineContext().ensureActive()
        val results = online.getOrDefault(emptyList())
        val local = if (results.none { placeKey(it.name) == placeKey(query) }) {
            runCatching { villages(query.trim()) }.getOrDefault(emptyList())
        } else emptyList()
        currentCoroutineContext().ensureActive()
        if (local.isEmpty() && online.isFailure) throw online.exceptionOrNull()!!
        return (local + results).distinctBy { it.lat to it.lng }.take(10)
    }

    suspend fun home(region: RegionContext): WeatherPlace? {
        if (region.latitude != null && region.longitude != null) {
            return WeatherPlace(region.locality, region.district, region.state, region.latitude, region.longitude)
                .takeIf { it.valid }
        }
        lastHome?.let { if (it.first == region) return it.second }
        val candidates = runCatching { searchOnline(region.locality) }.getOrDefault(emptyList())
        currentCoroutineContext().ensureActive()
        val match = chooseHome(region, candidates)
            ?: chooseHome(region, villages("${region.locality}, ${region.district}, ${region.state}"))
        if (match != null) lastHome = region to match
        return match
    }
}
