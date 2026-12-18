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
private data class AdvisoryRequest(val prompt: String, val language: String, val feature: String)

@Serializable
private data class AdvisoryResponse(val answer: String)

@Serializable
data class Transcript(val text: String, val language: String)

class AdvisoryException(message: String) : IllegalStateException(message)

class GroqService(private val client: HttpClient, private val auth: AuthRepositoryImpl) {
    private val cache = AnswerCache()
    fun clearCache() { cache.clear() }

    private suspend fun request(payload: Any): io.ktor.client.statement.HttpResponse {
        return auth.authenticated { token, _ ->
            val response = client.post("${auth.projectNamespace}/functions/v1/groq-advisory") {
                header("apikey", com.example.farmeasy.BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                bearerAuth(token)
                header("X-FarmEasy-AI", "dual-v1")
                timeout { requestTimeoutMillis = 50000; socketTimeoutMillis = 47000 }
                when (payload) {
                    is ByteArray -> {
                        header("X-FarmEasy-Speech", "whisper-opt-in-v1")
                        contentType(ContentType.Application.OctetStream)
                        setBody(payload)
                    }
                    is AdvisoryRequest -> {
                        contentType(ContentType.Application.Json)
                        setBody(payload)
                    }
                    else -> error("Unsupported request")
                }
            }
            if (!response.status.isSuccess()) {
                val minutes = ((response.headers["Retry-After"]?.toIntOrNull() ?: 60) + 59) / 60
                throw AdvisoryException(when (response.status.value) {
                    401, 403 -> "Please sign in again and complete your profile."
                    429 -> "This limit resets in about $minutes min. Saved answers still work."
                    422 -> "No clear speech detected. Try again closer to the microphone."
                    else -> if (payload is ByteArray) "Online voice input unavailable. Try phone recognition." else
                        "The advisor is temporarily unavailable. Try again later."
                })
            }
            response
        }.getOrThrow()
    }

    suspend fun transcribe(pcm: ByteArray): Transcript = request(pcm).body()

    suspend fun getAgriculturalAdvice(prompt: String, language: String, feature: String = "chat"): ChatMessage {
        val owner = auth.getCurrentFarmer().value?.id ?: throw AdvisoryException("Please sign in.")
        val answer = cache.answer(owner, language, feature, prompt) {
            request(AdvisoryRequest(prompt, language, feature)).body<AdvisoryResponse>().answer
        }
        return ChatMessage(sender = MessageSender.ASSISTANT, text = answer, language = language)
    }
}
