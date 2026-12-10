package com.example.farmeasy.data.remote.groq

import com.example.farmeasy.data.repository.AuthRepositoryImpl
import com.example.farmeasy.domain.model.ChatMessage
import com.example.farmeasy.domain.model.MessageSender
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.serialization.Serializable

@Serializable
private data class AdvisoryRequest(val prompt: String, val language: String)

@Serializable
private data class AdvisoryResponse(val answer: String)

class GroqService(private val client: HttpClient, private val auth: AuthRepositoryImpl) {
    suspend fun getAgriculturalAdvice(prompt: String, language: String): ChatMessage {
        val result = auth.authenticated { token, _ ->
            val response = client.post("${auth.projectNamespace}/functions/v1/groq-advisory") {
                header("apikey", com.example.farmeasy.BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(AdvisoryRequest(prompt, language))
            }
            check(response.status.isSuccess()) {
                if (response.status.value == 429) "Advisory limit reached. Try again later."
                else "AI guidance is currently unavailable."
            }
            response.body<AdvisoryResponse>().answer
        }
        return ChatMessage(sender = MessageSender.ASSISTANT, text = result.getOrThrow(), language = language)
    }
}
