package com.example.farmeasy.data.remote.supabase

import com.example.farmeasy.domain.model.Farmer
import com.example.farmeasy.domain.model.RegionContext
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.http.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
data class SupabaseUser(val id: String, val phone: String? = null, val email: String? = null)

@Serializable
data class SupabaseSession(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long,
    val user: SupabaseUser
)

internal class SupabaseRequestException(val status: Int, message: String) : IllegalStateException(message)

internal fun authFailure(status: Int, path: String, code: String?) = when {
    status == 429 -> "Too many requests. Please wait before trying again."
    code == "email_not_confirmed" -> "Open the confirmation link in your email first. You can request a new link below."
    code == "invalid_credentials" -> "Check your email and password, or request a sign-in link."
    path.startsWith("/auth/v1/otp?") -> "We couldn’t request a sign-in link. Check your email or create an account first."
    code == "weak_password" -> "Choose a stronger password with letters and numbers."
    code == "email_address_invalid" -> "We can’t send to this address. Check the spelling or contact FarmEasy."
    code == "sms_send_failed" -> "We couldn’t send an SMS to this number. Check the number or try email."
    path.endsWith("/verify") && status in 400..499 -> "That code is incorrect or expired. Try the newest SMS."
    path.contains("/signup?") || path.contains("/resend?") -> "We couldn’t request a confirmation email. Check the address or try again later."
    else -> "We couldn’t complete this request. Please try again later."
}

class SupabaseAuthService(private val client: HttpClient, url: String, private val key: String) {
    private val baseUrl = url.trimEnd('/')
    val configured = Regex("https://[A-Za-z0-9.-]+(?::[0-9]+)?").matches(baseUrl) &&
        key.isNotBlank() && !key.startsWith("sb_secret_")
    val projectNamespace get() = baseUrl

    private fun HttpRequestBuilder.headersFor(token: String?) {
        header("apikey", key)
        if (token != null) bearerAuth(token)
    }

    private suspend fun request(path: String, body: JsonObject, token: String? = null): HttpResponse {
        check(configured) { "Configure the Supabase project URL and publishable key to sign in." }
        return client.post(baseUrl + path) {
            headersFor(token)
            contentType(ContentType.Application.Json)
            setBody(body)
        }.also { response ->
            if (!response.status.isSuccess()) {
                val code = try { response.body<JsonObject>()["error_code"]?.jsonPrimitive?.contentOrNull }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { null }
                val message = authFailure(response.status.value, path, code)
                throw SupabaseRequestException(response.status.value, message)
            }
        }
    }

    suspend fun sendOtp(phone: String) {
        request("/auth/v1/otp", buildJsonObject {
            put("phone", phone)
            put("create_user", true)
            put("channel", "sms")
        })
    }

    suspend fun verify(phone: String, code: String): SupabaseSession =
        request("/auth/v1/verify", buildJsonObject {
            put("phone", phone)
            put("token", code)
            put("type", "sms")
        }).body()

    private val redirect = "https://vipulk19.github.io/FarmEasy_AI/confirmed.html".encodeURLParameter()

    suspend fun resendSignup(email: String, challenge: String) {
        request("/auth/v1/resend?redirect_to=$redirect", buildJsonObject {
            put("type", "signup")
            put("email", email)
            put("code_challenge", challenge)
            put("code_challenge_method", "s256")
        })
    }

    suspend fun signUp(email: String, password: String, challenge: String) {
        request("/auth/v1/signup?redirect_to=$redirect", buildJsonObject {
            put("email", email)
            put("password", password)
            put("code_challenge", challenge)
            put("code_challenge_method", "s256")
        })
    }

    suspend fun signInWithPassword(email: String, password: String): SupabaseSession =
        request("/auth/v1/token?grant_type=password", buildJsonObject {
            put("email", email)
            put("password", password)
        }).body()

    suspend fun sendEmailLink(email: String, challenge: String) {
        val target = "https://vipulk19.github.io/FarmEasy_AI/signin.html".encodeURLParameter()
        request("/auth/v1/otp?redirect_to=$target", buildJsonObject {
            put("email", email)
            put("create_user", false)
            put("code_challenge", challenge)
            put("code_challenge_method", "s256")
        })
    }

    suspend fun exchangeCode(code: String, verifier: String): SupabaseSession =
        request("/auth/v1/token?grant_type=pkce", buildJsonObject {
            put("auth_code", code)
            put("code_verifier", verifier)
        }).body()

    suspend fun refresh(refreshToken: String): SupabaseSession =
        request("/auth/v1/token?grant_type=refresh_token", buildJsonObject {
            put("refresh_token", refreshToken)
        }).body()

    suspend fun logout(token: String) {
        request("/auth/v1/logout?scope=local", buildJsonObject {}, token)
    }

    suspend fun profile(session: SupabaseSession): Farmer? {
        val response = client.get("$baseUrl/rest/v1/farmers") {
            headersFor(session.accessToken)
            parameter("id", "eq.${session.user.id}")
            parameter("select", "*")
        }
        if (!response.status.isSuccess()) throw SupabaseRequestException(response.status.value, "Could not load your profile.")
        return response.body<List<ProfileRow>>().singleOrNull()?.toFarmer()
    }

    suspend fun saveProfile(token: String, farmer: Farmer): Farmer {
        val region = requireNotNull(farmer.region)
        return request("/rest/v1/rpc/save_my_profile", buildJsonObject {
            put("full_name", farmer.name)
            put("home_state", region.state)
            put("home_district", region.district)
            put("home_taluka", region.taluka)
            put("home_locality", region.locality)
            put("home_pin", region.pinCode)
            put("language", farmer.preferredLanguage)
            put("home_latitude", region.latitude?.let(::JsonPrimitive) ?: JsonNull)
            put("home_longitude", region.longitude?.let(::JsonPrimitive) ?: JsonNull)
        }, token).body<ProfileRow>().toFarmer() ?: error("The saved profile is incomplete.")
    }
}

@Serializable
private data class ProfileRow(
    val id: String, val name: String, val phone: String? = null, val email: String? = null,
    val state: String?, val district: String?, val country: String?,
    val taluka: String?, val locality: String?, @SerialName("pin_code") val pinCode: String?,
    val latitude: Double?, val longitude: Double?,
    @SerialName("time_zone") val timeZone: String?,
    @SerialName("preferred_language") val language: String?
) {
    fun toFarmer(): Farmer? {
        if (listOf(state, district, country, taluka, locality, pinCode, timeZone).any { it.isNullOrBlank() }) return null
        val region = RegionContext(country.orEmpty(), state.orEmpty(), district.orEmpty(),
            taluka.orEmpty(), locality.orEmpty(), pinCode.orEmpty(), latitude, longitude, timeZone.orEmpty())
        return Farmer(id, name, phone.orEmpty(), email.orEmpty(), region.state, region.district, language ?: "English", region = region)
    }
}
