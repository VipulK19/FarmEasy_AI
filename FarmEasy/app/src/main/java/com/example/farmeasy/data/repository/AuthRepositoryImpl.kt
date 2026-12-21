package com.example.farmeasy.data.repository

import android.os.SystemClock
import android.net.Uri
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.io.encoding.Base64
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

internal const val GOOGLE_REDIRECT = "com.example.farmeasy://auth/google"
private val secureRandom = SecureRandom()

internal fun pkceChallenge(verifier: String): String =
    Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        .encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

private fun newVerifier(): String = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
    .encode(ByteArray(32).also(secureRandom::nextBytes))

class AuthRepositoryImpl(private val service: SupabaseAuthService, private val store: SecureSessionStore) : AuthRepository {
    val configured get() = service.configured
    val projectNamespace get() = service.projectNamespace
    private val lock = Mutex()
    private val revocationWarning = MutableStateFlow(false)
    val logoutUnconfirmed = revocationWarning.asStateFlow()
    fun dismissLogoutWarning() { revocationWarning.value = false }
    private var session: SupabaseSession? = null
    private var expiration = 0L
    private val farmer = MutableStateFlow<Farmer?>(null)
    private val identity = MutableStateFlow<SupabaseUser?>(null)
    val signedInIdentity = identity.asStateFlow()
    private val pendingGoogle = store.googleStore()
    private val googleNamespace get() = "$projectNamespace/google"
    private val emailLink = store.emailLinkStore()
    private val linkNamespace get() = "$projectNamespace/email-link"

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
        revocationWarning.value = false
        session = value
        expiration = SystemClock.elapsedRealtime() + value.expiresIn * 1000
    }

    private suspend fun loadProfile(value: SupabaseSession) {
        val profile = service.profile(value)
        identity.value = value.user
        farmer.value = profile
    }

    suspend fun restore() = action {
        if (!configured || farmer.value != null) return@action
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
            identity.value = null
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
        signIn(value)
    }

    suspend fun registerEmail(email: String, password: String) = action {
        require(android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) { "Enter a valid email address." }
        require(password.length >= 8) { "Use at least eight characters for the password." }
        // Confirmation verifies the address. The user then signs in with their password.
        service.signUp(email.trim(), password, pkceChallenge(newVerifier()))
    }

    suspend fun resendSignup(email: String) = action {
        require(android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) { "Enter your registration email." }
        service.resendSignup(email.trim(), pkceChallenge(newVerifier()))
    }

    suspend fun signInEmail(email: String, password: String) = action {
        require(android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() && password.isNotEmpty()) {
            "Enter your email and password."
        }
        signIn(service.signInWithPassword(email.trim(), password))
    }

    suspend fun requestEmailLink(email: String) = action {
        val address = email.trim()
        require(android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()) { "Enter your email address first." }
        val verifier = newVerifier()
        service.sendEmailLink(address, pkceChallenge(verifier))
        emailLink.write(verifier, linkNamespace)
    }

    suspend fun finishEmailLink(code: String?) = action {
        check(session == null) { "You are already signed in." }
        val verifier = emailLink.read(linkNamespace)
        check(!verifier.isNullOrBlank() && !code.isNullOrBlank()) {
            "Request a new sign-in link on this phone."
        }
        signIn(service.exchangeCode(code, verifier))
    }

    suspend fun startGoogleSignIn() = action {
        check(configured)
        val verifier = newVerifier()
        pendingGoogle.write("${System.currentTimeMillis()}:$verifier", googleNamespace)
        Uri.parse("$projectNamespace/auth/v1/authorize").buildUpon()
            .appendQueryParameter("provider", "google")
            .appendQueryParameter("redirect_to", GOOGLE_REDIRECT)
            .appendQueryParameter("code_challenge", pkceChallenge(verifier))
            .appendQueryParameter("code_challenge_method", "s256")
            .build()
    }

    suspend fun finishGoogleSignIn(callback: Uri) = action {
        check(callback.scheme == "com.example.farmeasy" && callback.host == "auth" && callback.path == "/google") {
            "Unrecognized sign-in callback."
        }
        check(session == null) { "You are already signed in." }
        val pending = checkNotNull(pendingGoogle.read(googleNamespace)) { "Start Google sign-in again." }
        val issued = pending.substringBefore(':').toLongOrNull() ?: 0L
        val verifier = pending.substringAfter(':')
        val code = callback.getQueryParameter("code")
        check(!code.isNullOrBlank() && System.currentTimeMillis() - issued in 0L until 600_000L) {
            "Google sign-in did not finish. Try again."
        }
        signIn(service.exchangeCode(code, verifier))
    }

    private suspend fun signIn(value: SupabaseSession) {
        emailLink.clear()
        pendingGoogle.clear()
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
        emailLink.clear()
        val active = session
        store.clear()
        session = null
        pendingGoogle.clear()
        identity.value = null
        // The screen's scope is cancelled on sign-out. Finish bounded revocation independently.
        withContext(kotlinx.coroutines.NonCancellable) {
            revocationWarning.value = active != null
            farmer.value = null
            if (active != null) {
                val confirmed = kotlinx.coroutines.withTimeoutOrNull(6000) {
                    service.logout(active.accessToken)
                    true
                } == true
                check(confirmed) { "Remote sign-out could not be confirmed." }
                revocationWarning.value = false
            }
        }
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
