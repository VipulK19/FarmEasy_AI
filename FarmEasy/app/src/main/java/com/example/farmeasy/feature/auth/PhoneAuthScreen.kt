package com.example.farmeasy.feature.auth

import android.os.SystemClock
import android.net.Uri
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.farmeasy.data.repository.AuthRepositoryImpl
import com.example.farmeasy.domain.model.Farmer
import com.example.farmeasy.domain.model.RegionContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PhoneAuthScreen(
    auth: AuthRepositoryImpl,
    restoring: Boolean,
    restoreFailed: Boolean,
    googleError: String?,
    emailReturnCount: Int,
    openBrowser: (Uri) -> Unit
) {
    val identity by auth.signedInIdentity.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var emailMode by rememberSaveable { mutableStateOf(false) }
    var registering by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(googleError) { if (googleError != null) error = googleError }
    var phone by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(false) }
    var resendAt by rememberSaveable { mutableLongStateOf(0) }
    var seconds by remember { mutableIntStateOf(0) }
    var retryRestore by remember { mutableStateOf(restoreFailed) }
    var emailRetryAt by rememberSaveable { mutableLongStateOf(0) }
    var emailSeconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(emailRetryAt) {
        do {
            emailSeconds = ((emailRetryAt - SystemClock.elapsedRealtime() + 999) / 1000).coerceIn(0, 60).toInt()
            if (emailSeconds > 0) delay(1000)
        } while (emailSeconds > 0)
    }
    LaunchedEffect(emailReturnCount) {
        if (emailReturnCount > 0) {
            password = ""
            emailMode = true
            registering = false
            sent = false
            code = ""
            error = null
            notice = "Sign in with your email and password to continue."
        }
    }

    LaunchedEffect(restoreFailed) { retryRestore = restoreFailed }
    LaunchedEffect(resendAt) {
        do {
            seconds = ((resendAt - SystemClock.elapsedRealtime() + 999) / 1000).coerceIn(0, 60).toInt()
            if (seconds > 0) delay(1000)
        } while (seconds > 0)
    }
    fun run(action: suspend () -> Result<*>) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                error = action().exceptionOrNull()?.let {
                    if (it is IllegalArgumentException || it is IllegalStateException) it.message
                    else "The service could not be reached. Check your connection and try again."
                }
            } finally { busy = false }
        }
    }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("FarmEasy", style = MaterialTheme.typography.headlineLarge)
            when {
                restoring -> CircularProgressIndicator()
                identity != null -> ProfileForm(identity?.phone.orEmpty(), busy, email = identity?.email.orEmpty()) { profile ->
                    run { auth.updateProfile(profile) }
                }
                !auth.configured -> {
                    Text("This build needs Supabase configuration for mobile sign-in.")
                    if (com.example.farmeasy.BuildConfig.DEBUG) {
                        Button(onClick = { run { Result.success(auth.loginAsDemoFarmer()) } }) { Text("Open local demo") }
                    }
                }
                else -> {
                    if (retryRestore) {
                        Text("Could not restore your session.")
                        TextButton(onClick = {
                            run { auth.restore().onSuccess { retryRestore = false } }
                        }, enabled = !busy) { Text("Retry session restore") }
                    }
                    if (!sent) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = !emailMode, onClick = { emailMode = false; error = null },
                                label = { Text("Mobile") }, enabled = !busy)
                            FilterChip(selected = emailMode, onClick = { emailMode = true; error = null },
                                label = { Text("Email") }, enabled = !busy)
                        }
                        OutlinedButton(enabled = !busy, onClick = {
                            run { auth.startGoogleSignIn().mapCatching(openBrowser) }
                        }) { Text("Continue with Google") }
                    }
                    if (emailMode && !sent) {
                        Text(if (registering) "Create account" else "Sign in with email", style = MaterialTheme.typography.titleLarge)
                        OutlinedTextField(email, { email = it; notice = null }, Modifier.fillMaxWidth()
                            .semantics { contentType = ContentType.EmailAddress }, label = { Text("Email address") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                            singleLine = true, enabled = !busy)
                        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth().semantics {
                            contentType = if (registering) ContentType.NewPassword else ContentType.Password
                        }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true, enabled = !busy)
                        fun sendConfirmation() {
                            run {
                                auth.registerEmail(email, password).onSuccess {
                                    notice = "Check your inbox at ${email.trim()}. Open the newest confirmation link on any device, then return here to sign in."
                                    registering = false
                                    password = ""
                                    emailRetryAt = SystemClock.elapsedRealtime() + 60_000
                                    emailSeconds = 60
                                }
                            }
                        }
                        notice?.let {
                            Card(Modifier.fillMaxWidth()) { Text(it, Modifier.padding(16.dp)) }
                        }
                        Button(enabled = !busy && email.isNotBlank() && password.isNotEmpty() && (!registering || emailSeconds == 0), onClick = {
                            if (registering) sendConfirmation() else run { auth.signInEmail(email, password) }
                        }) { Text(if (registering) "Create account" else "Sign in") }
                        if (!registering) {
                            TextButton(enabled = !busy && emailSeconds == 0, onClick = {
                                registering = true
                                notice = "Enter your registration email and password to request another link. If the address is new, this will create an account."
                                error = null
                            }) { Text(if (emailSeconds > 0) "New link available in ${emailSeconds}s" else "Need a new confirmation link?") }
                        }
                        TextButton(enabled = !busy, onClick = {
                            registering = !registering; error = null; notice = null; password = ""
                        }) { Text(if (registering) "Already registered? Sign in" else "Create an account") }
                    } else {
                        Text(if (sent) "Verify SMS code" else "Sign in with your mobile number",
                            style = MaterialTheme.typography.titleLarge)
                        OutlinedTextField(
                            value = phone, onValueChange = { phone = it.take(22) },
                            modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.PhoneNumber },
                            label = { Text("Indian mobile number") }, placeholder = { Text("+91") },
                            enabled = !busy && !sent, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                        )
                        if (sent) {
                            OutlinedTextField(
                                value = code, onValueChange = { code = it.filter { c -> c in '0'..'9' }.take(6) },
                                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.SmsOtpCode },
                                label = { Text("Six-digit code") }, enabled = !busy, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                            )
                            Button(onClick = { run { auth.verify(phone, code) } }, enabled = !busy && code.length == 6) {
                                Text("Verify code")
                            }
                            TextButton(enabled = !busy && seconds == 0, onClick = { sent = false; code = "" }) {
                                Text("Change number")
                            }
                        }
                        Button(enabled = !busy && seconds == 0, onClick = {
                            run {
                                auth.sendCode(phone).onSuccess {
                                    sent = true
                                    code = ""
                                    resendAt = SystemClock.elapsedRealtime() + 60_000
                                    seconds = 60
                                }
                            }
                        }) {
                            Text(when {
                                seconds > 0 -> "Resend in ${seconds}s"
                                sent -> "Resend code"
                                else -> "Send SMS code"
                            })
                        }
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
internal fun ProfileForm(phone: String, busy: Boolean, initial: Farmer? = null, email: String = initial?.email.orEmpty(), onSave: (Farmer) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var state by rememberSaveable { mutableStateOf(initial?.region?.state.orEmpty()) }
    var district by rememberSaveable { mutableStateOf(initial?.region?.district.orEmpty()) }
    var taluka by rememberSaveable { mutableStateOf(initial?.region?.taluka.orEmpty()) }
    var locality by rememberSaveable { mutableStateOf(initial?.region?.locality.orEmpty()) }
    var pin by rememberSaveable { mutableStateOf(initial?.region?.pinCode.orEmpty()) }
    var lat by rememberSaveable { mutableStateOf(initial?.region?.latitude?.toString().orEmpty()) }
    var lng by rememberSaveable { mutableStateOf(initial?.region?.longitude?.toString().orEmpty()) }
    var language by rememberSaveable { mutableStateOf(initial?.preferredLanguage ?: "English") }
    Text(if (initial == null) "Complete your profile" else "Edit profile and region", style = MaterialTheme.typography.titleLarge)
    if (phone.isNotBlank()) Text("Mobile â€¢ $phone")
    if (email.isNotBlank()) Text("Email â€¢ $email")
    OnboardingField("Full name", name, 100) { name = it }
    OnboardingField("State", state, 80) { state = it }
    OnboardingField("District", district, 80) { district = it }
    OnboardingField("Taluka or tehsil", taluka, 80) { taluka = it }
    OnboardingField("Village or city", locality, 120) { locality = it }
    OnboardingField("PIN code", pin, 6) { pin = it.filter { c -> c in '0'..'9' } }
    OnboardingField("Latitude (optional)", lat, 16) { lat = it }
    OnboardingField("Longitude (optional)", lng, 16) { lng = it }
    Text("Preferred language")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("English", "Hindi", "Marathi").forEach { option ->
            FilterChip(language == option, { language = option }, label = { Text(option) }, enabled = !busy)
        }
    }
    val coordinatesValid = (lat.isBlank() && lng.isBlank()) ||
        (lat.toDoubleOrNull()?.let { it in -90.0..90.0 } == true &&
            lng.toDoubleOrNull()?.let { it in -180.0..180.0 } == true)
    val ready = coordinatesValid && name.trim().length >= 2 && listOf(state, district, taluka, locality).all { it.isNotBlank() } &&
        Regex("[1-9][0-9]{5}").matches(pin)
    Button(enabled = ready && !busy, onClick = {
        val region = RegionContext("India", state.trim(), district.trim(), taluka.trim(), locality.trim(),
            pin, lat.toDoubleOrNull(), lng.toDoubleOrNull(), "Asia/Kolkata")
        onSave((initial ?: Farmer(name = "", phone = phone, email = email)).copy(name = name.trim(), phone = phone, state = region.state,
            district = region.district, preferredLanguage = language, region = region))
    }) { Text("Save profile") }
}

@Composable
private fun OnboardingField(label: String, value: String, limit: Int, changed: (String) -> Unit) {
    OutlinedTextField(value, { changed(it.take(limit)) }, Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true)
}
