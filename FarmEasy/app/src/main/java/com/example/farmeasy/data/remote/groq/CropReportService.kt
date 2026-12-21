package com.example.farmeasy.data.remote.groq

import android.util.Base64
import com.example.farmeasy.BuildConfig
import com.example.farmeasy.core.ml.UnrecognizedCropImage
import com.example.farmeasy.data.remote.weather.OpenMeteoService
import com.example.farmeasy.data.repository.AuthRepositoryImpl
import com.example.farmeasy.domain.model.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
private data class ScanInput(val image: String, val language: String, val local: String?, val route: String?,
                             val region: String?, val weather: List<Double>?, val knownCrop: String?)

@Serializable
private data class Advice(val title: String, val cause: String, val damage: String, val action: String,
                          val organic: String, val prevention: String, val regional: String)

@Serializable
private data class Assessment(val status: String, val crop: String = "", val part: String = "",
                              val scene: String = "unknown", val reason: String = "", val leafAgreement: Boolean = false,
                              val condition: String = "", val observed: String = "", val advice: Advice? = null)

@Serializable
private data class HistoryRow(val id: String, val report: CropDiseaseAnalysis)

class CropRateLimit(val account: Boolean, val seconds: Int) : Exception("limit")

class CropReportService(
    private val client: HttpClient,
    private val auth: AuthRepositoryImpl,
    private val meteo: OpenMeteoService,
    private val placeFinder: com.example.farmeasy.data.remote.weather.PlaceFinder
) {
    private val base get() = auth.projectNamespace
    private val table get() = "$base/rest/v1/disease_analyses"
    private val images get() = "$base/storage/v1/object/crop-reports"

    private fun HttpRequestBuilder.authorize(token: String) {
        header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
        bearerAuth(token)
    }

    suspend fun analyze(jpeg: ByteArray, local: DiseasePrediction?, language: String, route: String?, knownCrop: String?): CropDiseaseAnalysis {
        val farmer = auth.getCurrentFarmer().value ?: error("auth")
        val region = farmer.region
        val weather = if (region != null) {
            try {
                withTimeoutOrNull(4500) {
                    val home = placeFinder.home(region) ?: return@withTimeoutOrNull null
                    val w = meteo.fetchWeather(home.lat, home.lng)
                    listOf(w.temperatureCelsius, w.humidityPercent.toDouble(), w.precipitationMm)
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        } else null
        // A closed-set maize score cannot substantiate a disease on an untrained grass.
        val outsideLeafSet = knownCrop in setOf("sugarcane", "millet", "sorghum", "rice", "wheat")
        val usableLocal = local.takeUnless { outsideLeafSet }
        val usableRoute = route.takeUnless { outsideLeafSet && it == "leaf:Corn_(maize)" }
        val payload = ScanInput(Base64.encodeToString(jpeg, Base64.NO_WRAP), language, usableLocal?.conditionName, usableRoute,
            region?.let { "${it.district}, ${it.state}" }, weather, knownCrop)
        return auth.authenticated { token, uid ->
            check(uid == farmer.id) { "auth" }
            val response = client.post("$base/functions/v1/crop-report") {
                authorize(token)
                contentType(ContentType.Application.Json)
                timeout { requestTimeoutMillis = 105000; socketTimeoutMillis = 100000 }
                header("X-FarmEasy-AI", "dual-v1")
                setBody(payload)
            }
            when (response.status.value) {
                401 -> error("auth")
                403 -> error("profile")
                429 -> {
                    val code = runCatching { response.body<JsonObject>()["error"]?.jsonPrimitive?.content }.getOrNull()
                    val seconds = response.headers["Retry-After"]?.toIntOrNull()?.coerceIn(1, 86400) ?: 60
                    throw CropRateLimit(code == "account_hourly" || code == "account_daily", seconds)
                }
                200 -> Unit
                else -> error("provider")
            }
            val a = response.body<Assessment>()
            val advice = a.advice ?: throw UnrecognizedCropImage(observation = a.observed, reasonCode = a.reason)
            if (knownCrop != null && !knownCrop.equals(a.crop, true)) throw UnrecognizedCropImage(reasonCode = "crop_mismatch")
            if (a.status !in setOf("healthy", "disease", "pest", "nutrient", "stress") ||
                listOf(a.crop, a.part, a.condition, a.observed, advice.title).any(String::isBlank) ||
                a.crop.equals(advice.title.trim(), true) || a.condition.equals(a.crop, true)) throw UnrecognizedCropImage()
            val report = CropDiseaseAnalysis(
                cropName = a.crop.replaceFirstChar { it.titlecase() }, part = a.part, status = a.status,
                condition = a.condition, language = language, scene = a.scene, farmerCrop = knownCrop,
                imageKind = when (a.part) {
                    "leaf" -> CropImageKind.LEAF
                    "plant", "stem", "sheath", "flower" -> CropImageKind.PLANT
                    else -> CropImageKind.PRODUCE
                },
                topPrediction = DiseasePrediction(
                    conditionName = advice.title, confidence = usableLocal?.confidence?.takeIf { a.leafAgreement }, rootCause = advice.cause,
                    symptoms = a.observed, damage = advice.damage, action = advice.action,
                    biologicalTreatment = advice.organic, preventiveMeasures = advice.prevention, regional = advice.regional
                )
            )
            try {
                save(token, uid, report, jpeg)
                report.copy(saved = true)
            } catch (e: CancellationException) { throw e } catch (_: Exception) { report }
        }.getOrThrow()
    }

    private suspend fun save(token: String, uid: String, report: CropDiseaseAnalysis, jpeg: ByteArray) {
        val path = "$uid/${report.id}.jpg"
        val prediction = report.topPrediction
        val row = buildJsonObject {
            put("farmer_id", uid)
            put("id", report.id)
            put("crop_name", report.cropName)
            put("image_storage_path", path)
            put("condition_name", prediction.conditionName)
            put("confidence", prediction.confidence)
            put("severity", "unassessed")
            put("root_cause", prediction.rootCause)
            put("symptoms", prediction.symptoms)
            put("biological_treatment", prediction.biologicalTreatment)
            put("preventive_measures", prediction.preventiveMeasures)
            put("report", Json.encodeToJsonElement(report))
        }
        check(client.post("$base/functions/v1/crop-report") {
            header("X-Report-Id", report.id)
            authorize(token)
            contentType(ContentType.Image.JPEG)
            setBody(jpeg)
        }.status.isSuccess())
        val response = try { client.post(table) {
            authorize(token)
            contentType(ContentType.Application.Json)
            setBody(row)
        } } catch (failure: Exception) {
            // The insert may have succeeded even if its response was lost.
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                runCatching {
                    val probe = client.get("$table?select=id&farmer_id=eq.$uid&id=eq.${report.id}") { authorize(token) }
                    if (probe.status.isSuccess() && probe.body<JsonArray>().isEmpty()) removeImage(token, uid, report.id)
                }
            }
            throw failure
        }
        if (!response.status.isSuccess()) {
            removeImage(token, uid, report.id)
            error("save")
        }
    }

    suspend fun history() = auth.authenticated { token, uid ->
        val response = client.get("$table?select=id,report&farmer_id=eq.$uid&report=not.is.null&order=created_at.desc&limit=50") {
            authorize(token)
        }
        check(response.status.isSuccess())
        response.body<List<HistoryRow>>().map { it.report.copy(id = it.id, imageUri = null, saved = true) }
    }

    suspend fun photo(id: String) = auth.authenticated { token, uid ->
        val key = java.util.UUID.fromString(id)
        val response = client.get("$images/$uid/$key.jpg") { authorize(token) }
        check(response.status.isSuccess())
        response.body<ByteArray>()
    }

    private suspend fun removeImage(token: String, uid: String, id: String) {
        val result = client.delete("$images/$uid/$id.jpg") { authorize(token) }
        check(result.status.isSuccess() || result.status.value == 404)
    }

    suspend fun remove(id: String) = auth.authenticated { token, uid ->
        val key = java.util.UUID.fromString(id).toString()
        removeImage(token, uid, key)
        check(client.delete("$table?farmer_id=eq.$uid&id=eq.$key") { authorize(token) }.status.isSuccess())
    }
}
