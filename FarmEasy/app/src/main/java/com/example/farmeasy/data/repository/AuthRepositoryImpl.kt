package com.example.farmeasy.data.repository

import android.os.SystemClock
import com.example.farmeasy.data.remote.supabase.*
import com.example.farmeasy.data.sample.SampleData
import com.example.farmeasy.domain.model.Farmer
import com.example.farmeasy.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException

internal fun indianMobileNumber(input: String): String? {
    val stripped = input.trim().replace(Regex("[ ()-]"), "")
    return Regex("(?:\\+91|91)?([6-9][0-9]{9})").matchEntire(stripped)
        ?.groupValues?.get(1)?.let { "+91$it" }
}

class AuthRepositoryImpl(private val service: SupabaseAuthService, private val store: SecureSessionStore) : AuthRepository {
    val configured get() = service.configured
    val projectNamespace get() = service.projectNamespace
    private val lock = Mutex()
    private var session: SupabaseSession? = null
    private var expiration = 0L
    private val farmer = MutableStateFlow<Farmer?>(null)
    private val mobile = MutableStateFlow<String?>(null)
    val verifiedPhone = mobile.asStateFlow()

    override fun getCurrentFarmer() = farmer.asStateFlow()

    private suspend fun <T> action(block: suspend () -> T): Result<T> = withContext(Dispatchers.IO) {
        lock.withLock {
            try { Result.success(block()) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { Result.failure(error) }
        }
    }

    private fun remember(value: SupabaseSession) {
        store.write(value.refreshToken, projectNamespace)
        session = value
        expiration = SystemClock.elapsedRealtime() + value.expiresIn * 1000
    }

    private suspend fun loadProfile(value: SupabaseSession) {
        val profile = service.profile(value)
        mobile.value = "+" + value.user.phone.trimStart('+')
        farmer.value = profile
    }

    suspend fun restore() = action {
        if (!configured || farmer.value?.isDemoUser == true) return@action
        val refresh = try { session?.refreshToken ?: store.read(projectNamespace) }
        catch (_: GeneralSecurityException) {
            store.clear()
            null
        } ?: return@action
        val refreshed = try { service.refresh(refresh) }
        catch (e: SupabaseRequestException) {
            if (e.status !in listOf(400, 401, 403)) throw e
            store.clear()
            session = null
            mobile.value = null
            farmer.value = null
            return@action
        }
        remember(refreshed)
        loadProfile(refreshed)
    }

    suspend fun sendCode(input: String) = action {
        val phone = requireNotNull(indianMobileNumber(input)) { "Enter a valid Indian mobile number." }
        service.sendOtp(phone)
    }

    suspend fun verify(input: String, token: String) = action {
        val phone = requireNotNull(indianMobileNumber(input)) { "Enter a valid Indian mobile number." }
        require(Regex("[0-9]{6}").matches(token)) { "Enter the six-digit SMS code." }
        val value = service.verify(phone, token)
        remember(value)
        loadProfile(value)
    }

    private suspend fun accessToken(): String {
        val active = checkNotNull(session) { "Sign in again to continue." }
        if (SystemClock.elapsedRealtime() + 30_000 >= expiration) remember(service.refresh(active.refreshToken))
        return checkNotNull(session).accessToken
    }

    internal suspend fun <T> authenticated(block: suspend (String, String) -> T): Result<T> =
        action { block(accessToken(), checkNotNull(session).user.id) }

    override suspend fun updateProfile(farmer: Farmer) = action {
        service.saveProfile(accessToken(), farmer).also { this.farmer.value = it }
    }

    override suspend fun logout(): Result<Unit> = action {
        val active = session
        store.clear()
        session = null
        mobile.value = null
        farmer.value = null
        if (active != null) service.logout(active.accessToken)
    }

    override suspend fun loginAsDemoFarmer(): Farmer {
        check(!configured) { "Use mobile sign-in for this environment." }
        return SampleData.sampleFarmer.also { farmer.value = it }
    }

    override suspend fun login(phoneOrEmail: String, password: String): Result<Farmer> =
        Result.failure(UnsupportedOperationException("Sign in with an SMS code."))

    override suspend fun register(farmer: Farmer, password: String): Result<Farmer> =
        Result.failure(UnsupportedOperationException("Verify the mobile number before onboarding."))
}
