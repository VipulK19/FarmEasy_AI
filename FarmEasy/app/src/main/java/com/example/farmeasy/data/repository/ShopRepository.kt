package com.example.farmeasy.data.repository

import com.example.farmeasy.BuildConfig
import com.example.farmeasy.domain.repository.MarketplaceRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.client.plugins.timeout
import io.ktor.http.*
import kotlinx.serialization.json.*

class ShopError(message:String): Exception(message)

class ShopRepository(private val auth: AuthRepositoryImpl, private val client: HttpClient): MarketplaceRepository {
    override fun changes() = OrderUpdates.watch(auth)

    override suspend fun request(data: JsonObject, image: ByteArray?): JsonObject {
        val (token, owner) = auth.authenticated { t, u -> t to u }.getOrThrow()
        val response = client.post("${auth.projectNamespace}/functions/v1/marketplace") {
            bearerAuth(token)
            header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            timeout { requestTimeoutMillis = 38000; socketTimeoutMillis = 35000 }
            if (image == null) {
                contentType(ContentType.Application.Json)
                setBody(data.toString())
            } else {
                contentType(ContentType.Image.JPEG)
                header("X-Product", data.getValue("id").jsonPrimitive.content)
                setBody(image)
            }
        }
        check(auth.getCurrentFarmer().value?.id == owner)
        val result = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        if (!response.status.isSuccess()) throw ShopError(result["error"]?.jsonPrimitive?.content ?: "Sign in again and refresh.")
        return result
    }
}
