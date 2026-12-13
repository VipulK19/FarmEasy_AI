package com.example.farmeasy.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

object KtorClientProvider {
    val client: HttpClient by lazy {
        HttpClient(Android) {
            install(io.ktor.client.plugins.HttpTimeout)
            install(ContentNegotiation) {
                json(Json {
                    prettyPrint = true
                    isLenient = true
                    ignoreUnknownKeys = true
                })
            }
            engine {
                connectTimeout = 15_000
                socketTimeout = 15_000
            }
        }
    }
}
