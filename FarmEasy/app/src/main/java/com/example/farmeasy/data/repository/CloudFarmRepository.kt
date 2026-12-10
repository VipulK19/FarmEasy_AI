package com.example.farmeasy.data.repository

import com.example.farmeasy.domain.model.Crop
import com.example.farmeasy.domain.model.Farm
import com.example.farmeasy.domain.repository.FarmRepository
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.http.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.json.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

class CloudFarmRepository(
    private val auth: AuthRepositoryImpl,
    private val client: HttpClient,
    private val url: String,
    private val key: String
) : FarmRepository {
    private val farms = MutableStateFlow<List<Farm>>(emptyList())
    private val crops = ConcurrentHashMap<String, MutableStateFlow<List<Crop>>>()

    private fun cropsFor(id: String) = crops.getOrPut(id) { MutableStateFlow(emptyList()) }

    private suspend fun request(
        token: String, table: String, method: HttpMethod = HttpMethod.Get,
        filters: Map<String, String> = emptyMap(), payload: JsonObject? = null
    ): HttpResponse = client.request("$url/rest/v1/$table") {
        this.method = method
        header("apikey", key)
        bearerAuth(token)
        filters.forEach { (name, value) -> parameter(name, value) }
        if (method != HttpMethod.Get) header("Prefer", "return=representation")
        if (payload != null) {
            contentType(ContentType.Application.Json)
            setBody(payload)
        }
    }.also {
        check(it.status.isSuccess()) { "Farm data could not be synchronized (HTTP ${it.status.value})." }
    }

    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.optional(key: String) = get(key)?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun dateFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
        isLenient = false
    }

    private suspend fun fetchFarms(token: String) {
        val rows = request(token, "farms", filters = mapOf("order" to "created_at.desc")).body<List<JsonObject>>()
        farms.value = rows.map { row ->
            Farm(row.string("id"), row.string("name"), row.string("area_in_acres").toDouble(),
                row.string("soil_type"), row.string("location_name"), row.string("latitude").toDouble(),
                row.string("longitude").toDouble())
        }
    }

    private suspend fun fetchCrops(token: String, id: String) {
        val rows = request(token, "crops", filters = mapOf("farm_id" to "eq.$id", "order" to "sowing_date.desc"))
            .body<List<JsonObject>>()
        val date = dateFormat()
        cropsFor(id).value = rows.map { row ->
            Crop(row.string("id"), id, row.string("crop_name"), row.optional("variety"),
                date.parse(row.string("sowing_date"))!!.time,
                row.optional("expected_harvest_date").takeIf(String::isNotBlank)?.let { date.parse(it)?.time } ?: 0,
                row.string("growth_stage"), row.optional("notes"))
        }
    }

    override fun getFarms() = farms.onStart { auth.authenticated { token, _ -> fetchFarms(token) } }
    override fun getCrops(farmId: String) = cropsFor(farmId).onStart {
        auth.authenticated { token, _ -> fetchCrops(token, farmId) }
    }

    private suspend fun writeFarm(farm: Farm, method: HttpMethod) = auth.authenticated { token, uid ->
        val payload = buildJsonObject {
            if (method == HttpMethod.Post) {
                put("id", farm.id)
                put("farmer_id", uid)
            }
            put("name", farm.name)
            put("area_in_acres", farm.areaInAcres)
            put("soil_type", farm.soilType)
            put("location_name", farm.locationName)
            put("latitude", farm.latitude)
            put("longitude", farm.longitude)
        }
        val filters = if (method == HttpMethod.Patch) mapOf("id" to "eq.${farm.id}") else emptyMap()
        requireChanged(request(token, "farms", method, filters, payload))
        if (method == HttpMethod.Post) farms.value = listOf(farm) + farms.value.filterNot { it.id == farm.id }
        else farms.value = farms.value.map { if (it.id == farm.id) farm else it }
    }

    override suspend fun addFarm(farm: Farm) = writeFarm(farm, HttpMethod.Post)
    override suspend fun updateFarm(farm: Farm) = writeFarm(farm, HttpMethod.Patch)
    override suspend fun deleteFarm(farmId: String) = auth.authenticated { token, _ ->
        requireChanged(request(token, "farms", HttpMethod.Delete, mapOf("id" to "eq.$farmId")))
        farms.value = farms.value.filterNot { it.id == farmId }
        cropsFor(farmId).value = emptyList()
    }

    private suspend fun writeCrop(crop: Crop, method: HttpMethod) = auth.authenticated { token, _ ->
        val date = dateFormat()
        val payload = buildJsonObject {
            if (method == HttpMethod.Post) {
                put("id", crop.id)
                put("farm_id", crop.farmId)
            }
            put("crop_name", crop.cropName)
            put("variety", crop.variety)
            put("sowing_date", date.format(Date(crop.sowingDate)))
            val harvest = if (crop.expectedHarvestDate > 0) JsonPrimitive(date.format(Date(crop.expectedHarvestDate))) else JsonNull
            put("expected_harvest_date", harvest)
            put("growth_stage", crop.growthStage)
            put("notes", crop.notes)
        }
        val filters = if (method == HttpMethod.Patch)
            mapOf("id" to "eq.${crop.id}", "farm_id" to "eq.${crop.farmId}") else emptyMap()
        requireChanged(request(token, "crops", method, filters, payload))
        val flow = cropsFor(crop.farmId)
        if (method == HttpMethod.Post) flow.value = listOf(crop) + flow.value.filterNot { it.id == crop.id }
        else flow.value = flow.value.map { if (it.id == crop.id) crop else it }
    }

    override suspend fun addCrop(crop: Crop) = writeCrop(crop, HttpMethod.Post)
    override suspend fun updateCrop(crop: Crop) = writeCrop(crop, HttpMethod.Patch)
    override suspend fun deleteCrop(cropId: String, farmId: String) = auth.authenticated { token, _ ->
        val filters = buildMap {
            put("id", "eq.$cropId")
            if (farmId.isNotBlank()) put("farm_id", "eq.$farmId")
        }
        requireChanged(request(token, "crops", HttpMethod.Delete, filters))
        crops.values.forEach { flow -> flow.value = flow.value.filterNot { it.id == cropId } }
    }

    private suspend fun requireChanged(response: HttpResponse) {
        check(response.body<List<JsonObject>>().size == 1) { "The record is unavailable or has already changed." }
    }
}
