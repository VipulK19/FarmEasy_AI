package com.example.farmeasy.data.repository

import com.example.farmeasy.BuildConfig
import com.example.farmeasy.domain.model.Dealer
import com.example.farmeasy.domain.model.WeatherPlace
import com.example.farmeasy.domain.repository.DealerRepository
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.serialization.json.*
import kotlin.math.round

class DealerRepositoryImpl(private val auth: AuthRepositoryImpl, private val client: HttpClient) : DealerRepository {
    private suspend fun request(path: String, data: JsonObject?, remove: String? = null) =
        auth.authenticated { token, _ ->
            client.request("${auth.projectNamespace.trimEnd('/')}/rest/v1/$path") {
                bearerAuth(token)
                header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                timeout { requestTimeoutMillis = 15000 }
                if (remove != null) {
                    method = HttpMethod.Delete
                    parameter("dealer", "eq.$remove")
                } else {
                    method = HttpMethod.Post
                    contentType(ContentType.Application.Json)
                    setBody(requireNotNull(data))
                    if (path == "dealer_favourites") header("Prefer", "resolution=ignore-duplicates")
                }
            }.also { check(it.status.isSuccess()) { "Directory HTTP ${it.status.value}" } }
        }.getOrThrow()

    override suspend fun nearby(place: WeatherPlace, radius: Int): List<Dealer> {
        require(place.valid && radius in listOf(5,10,20,50,100))
        // PostGIS includes a 100 m margin. Apply the exact radius locally.
        val rows = request("rpc/nearby_dealers_v2", buildJsonObject {
            put("latitude", round(place.lat * 1000) / 1000)
            put("longitude", round(place.lng * 1000) / 1000)
            put("radius_km", radius)
        }).body<List<JsonObject>>()
        return rows.map { row ->
            fun field(key: String) = row[key]?.jsonPrimitive?.contentOrNull.orEmpty()
            Dealer(field("id"),field("name"),row.getValue("categories").jsonArray.map { it.jsonPrimitive.content },
                field("lat").toDouble(),field("lon").toDouble(),field("address"),field("phone"),field("hours"),
                field("image").takeIf { it.startsWith("https://") },field("rating").toDoubleOrNull(),
                field("review_count").toIntOrNull(),field("reviews_url").takeIf { it.startsWith("https://") },
                field("verified").toBoolean(),field("favourite").toBoolean(),
                businessPage = field("business_page").takeIf { it.matches(Regex("https://www[.]facebook[.]com/[0-9]+/?")) },
                communityRating = field("community_rating").toDoubleOrNull(),
                votes = field("votes").toIntOrNull() ?: 0, myStars = field("my_stars").toIntOrNull())
        }
    }

    override suspend fun rate(id: String, stars: Int) {
        require(stars in 1..5)
        request("rpc/rate_dealer", buildJsonObject { put("listing", id); put("score", stars) })
    }

    override suspend fun favourite(id: String, save: Boolean) {
        if (save) request("dealer_favourites",buildJsonObject { put("dealer",id) })
        else request("dealer_favourites",null,id)
    }
}
