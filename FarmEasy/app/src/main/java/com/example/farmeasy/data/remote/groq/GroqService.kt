package com.example.farmeasy.data.remote.groq

import com.example.farmeasy.data.repository.AuthRepositoryImpl
import com.example.farmeasy.domain.model.ChatMessage
import com.example.farmeasy.domain.model.MessageSender
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.*
import io.ktor.client.plugins.timeout
import io.ktor.http.*
import kotlinx.serialization.Serializable

@Serializable
private data class AdvisoryRequest(val prompt: String, val language: String)

@Serializable
private data class AdvisoryResponse(val answer: String)

class AdvisoryException(message: String) : IllegalStateException(message)

class GroqService(private val client: HttpClient, private val auth: AuthRepositoryImpl) {
    suspend fun getAgriculturalAdvice(prompt: String, language: String): ChatMessage {
        val result = auth.authenticated { token, _ ->
            val response = client.post("${auth.projectNamespace}/functions/v1/groq-advisory") {
                header("apikey", com.example.farmeasy.BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                bearerAuth(token)
                header("X-FarmEasy-AI", "dual-v1")
                timeout { requestTimeoutMillis = 50000; socketTimeoutMillis = 47000 }
                contentType(ContentType.Application.Json)
                setBody(AdvisoryRequest(prompt, language))
            }
            if (!response.status.isSuccess()) {
                throw AdvisoryException(when (response.status.value) {
                    401, 403 -> "Please sign in again to use the advisor."
                    429 -> "You’ve reached the hourly question limit. Try again later."
                    400, 413 -> "Try a shorter question in English, Hindi or Marathi."
                    else -> "The advisor is temporarily unavailable. Try again later."
                })
            }
            response.body<AdvisoryResponse>().answer
        }
        return ChatMessage(sender = MessageSender.ASSISTANT, text = result.getOrThrow(), language = language)
    }
}
