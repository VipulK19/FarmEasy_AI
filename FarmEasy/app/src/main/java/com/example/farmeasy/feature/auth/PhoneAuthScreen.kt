package com.example.farmeasy.feature.auth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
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
    linkFailed: Boolean,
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
    var visible by remember { mutableStateOf(false) }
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
            visible = false
            emailMode = true
            registering = false
            sent = false
            code = ""
            error = null
            notice = if (linkFailed) "This link couldn’t sign you in. Request a new link and open it on this phone."
                else "Your next step is to sign in with your password or request a sign-in link."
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
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().verticalScroll(rememberScrollState())
                .padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FarmHeader()
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                restoring -> CircularProgressIndicator()
                identity != null -> {
                    ProfileForm(identity?.phone.orEmpty(), busy, email = identity?.email.orEmpty()) { profile ->
                        run { auth.updateProfile(profile) }
                    }
                    error?.let { HelpPanel(it, true) }
                    TextButton(onClick = { run { auth.logout() } }, enabled = !busy) { Text("Use another account") }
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
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Mobile", "Email").forEachIndexed { i, label ->
                                val active = emailMode == (i == 1)
                                OutlinedButton(
                                    onClick = {
                                        emailMode = i == 1
                                        error = null
                                        password = ""
                                        visible = false
                                    }, enabled = !busy, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                        contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                ) { Text(label, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                    if (emailMode && !sent) {
                        Text(if (registering) "Create account" else "Sign in with email", style = MaterialTheme.typography.titleLarge)
                        if (registering) Text("Use an email you can open. You’ll need it to confirm your account.")
                        OutlinedTextField(email, { email = it; notice = null; error = null }, Modifier.fillMaxWidth()
                            .semantics { contentType = ContentType.EmailAddress }, label = { Text("Email address") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                            singleLine = true, enabled = !busy)
                        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth().semantics {
                            contentType = if (registering) ContentType.NewPassword else ContentType.Password
                        }, label = { Text("Password") }, visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Hide" else "Show") } },
                            supportingText = if (registering) ({ Text("Use at least 8 characters") }) else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true, enabled = !busy)
                        fun checkInbox() {
                            notice = "New account? Check your inbox and Spam for a confirmation link. Already registered? Use your password or request a sign-in link."
                            registering = false
                            password = ""
                            visible = false
                            emailRetryAt = SystemClock.elapsedRealtime() + 60_000
                            emailSeconds = 60
                        }
                        error?.let { HelpPanel(it, true) } ?: notice?.let { HelpPanel(it) }
                        Button(modifier = actionSize, enabled = !busy && email.isNotBlank() && password.isNotEmpty() && (!registering || emailSeconds == 0), onClick = {
                            run {
                                if (registering) auth.registerEmail(email, password).onSuccess { checkInbox() }
                                else auth.signInEmail(email, password)
                            }
                        }) { Text(if (registering) "Create account" else "Sign in with password") }
                        if (!registering) {
                            OutlinedButton(modifier = actionSize, enabled = !busy && emailSeconds == 0, onClick = {
                                run {
                                    auth.requestEmailLink(email).onSuccess {
                                        password = ""
                                        visible = false
                                        notice = "Open the latest email for ${email.trim()} on this phone and tap the sign-in link. Check Spam if needed."
                                        emailRetryAt = SystemClock.elapsedRealtime() + 60_000
                                        emailSeconds = 60
                                    }
                                }
                            }) { Text(if (emailSeconds > 0) "Request another link in ${emailSeconds}s" else "Email me a sign-in link") }
                        }
                        OutlinedButton(modifier = actionSize, enabled = !busy, onClick = {
                            registering = !registering
                            error = null
                            notice = null
                            password = ""
                            visible = false
                        }) { Text(if (registering) "Already registered? Sign in" else "Create an account") }
                        if (!registering && emailSeconds == 0) {
                            TextButton(modifier = actionSize, enabled = !busy && emailSeconds == 0, onClick = {
                                run { auth.resendSignup(email).onSuccess { checkInbox() } }
                            }) { Text("Resend first-time verification") }
                        }
                    } else {
                        Text(if (sent) "Verify SMS code" else "Sign in or register",
                            style = MaterialTheme.typography.titleLarge)
                        if (!sent) Text("Enter your 10-digit mobile number. We’ll send a code by SMS.")
                        OutlinedTextField(
                            value = phone, onValueChange = { phone = it.take(22) },
                            modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.PhoneNumber },
                            label = { Text("Indian mobile number") }, placeholder = { Text("+91") },
                            enabled = !busy && !sent, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                        )
                        error?.let { HelpPanel(it, true) }
                        if (sent) {
                            OutlinedTextField(
                                value = code, onValueChange = { code = it.filter { c -> c in '0'..'9' }.take(6) },
                                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.SmsOtpCode },
                                label = { Text("Six-digit code") }, enabled = !busy, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                            )
                            Button(modifier = actionSize, onClick = { run { auth.verify(phone, code) } }, enabled = !busy && code.length == 6) {
                                Text("Verify code")
                            }
                            TextButton(enabled = !busy, onClick = { sent = false; code = ""; error = null }) {
                                Text("Change number")
                            }
                        }
                        Button(modifier = actionSize, enabled = !busy && seconds == 0 && phone.isNotBlank(), onClick = {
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
                                seconds > 0 -> "Wait ${seconds}s"
                                sent -> "Resend code"
                                else -> "Send SMS code"
                            })
                        }
                    }
                    if (!sent) {
                        HorizontalDivider()
                        OutlinedButton(modifier = actionSize, enabled = !busy, onClick = {
                            run { auth.startGoogleSignIn().mapCatching(openBrowser) }
                        }) { Text("Continue with Google") }
                    }
                }
            }
        }
    }
}

private val actionSize = Modifier.fillMaxWidth().heightIn(min = 54.dp)

@Composable
private fun HelpPanel(message: String, failure: Boolean = false) {
    Surface(shape = RoundedCornerShape(16.dp), color = if (failure) MaterialTheme.colorScheme.errorContainer
        else MaterialTheme.colorScheme.primaryContainer) {
        Text(message, Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun FarmHeader() {
    Surface(shape = RoundedCornerShape(24.dp), color = Color(0xFF123F32)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 112.dp)) {
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                drawCircle(Color(0xFFFFD57D), minOf(w * .064f, h * .19f), Offset(w * .83f, h * .34f))
                fun hill(start: Float, peak: Float, end: Float, color: Color) {
                    drawPath(Path().apply {
                        moveTo(0f, h * start)
                        quadraticTo(w * .58f, h * peak, w, h * end)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }, color)
                }
                hill(1.6f, .55f, .46f, Color(0xFF8BC978))
                hill(.77f, .53f, 1.1f, Color(0xFF40875A))
                hill(1.3f, .81f, .73f, Color(0xFF25654D))
            }
            Text("FarmEasy", Modifier.padding(20.dp), color = Color.White,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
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
    var locationStep by rememberSaveable { mutableStateOf(false) }
    var showCoordinates by rememberSaveable { mutableStateOf(lat.isNotEmpty() || lng.isNotEmpty()) }
    androidx.activity.compose.BackHandler(enabled = locationStep && !busy) { locationStep = false }
    Text(if (locationStep) "Step 2 of 2" else "Step 1 of 2", color = MaterialTheme.colorScheme.primary)
    LinearProgressIndicator(progress = { if (locationStep) 1f else .5f }, modifier = Modifier.fillMaxWidth())
    if (!locationStep) {
        Text("About you", style = MaterialTheme.typography.headlineSmall)
        Text(email.ifBlank { phone }, style = MaterialTheme.typography.bodyMedium)
        OnboardingField("Full name", name, 100) { name = it }
        Text("Preferred language", style = MaterialTheme.typography.titleMedium)
        listOf("English" to "English", "Hindi" to "हिन्दी", "Marathi" to "मराठी").forEach { (option, label) ->
            FilterChip(language == option, { language = option }, label = {
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }, modifier = actionSize, enabled = !busy,
                leadingIcon = { RadioButton(selected = language == option, onClick = null) })
        }
        Button(onClick = { locationStep = true }, modifier = actionSize, enabled = !busy && name.trim().length >= 2) {
            Text("Next · Farm location")
        }
        return
    }
    Text("Where is your farm?", style = MaterialTheme.typography.headlineSmall)
    Text("Your location helps us show local weather and market prices.")
    OnboardingField("State", state, 80) { state = it }
    OnboardingField("District", district, 80) { district = it }
    OnboardingField("Taluka or tehsil", taluka, 80) { taluka = it }
    OnboardingField("Village or city", locality, 120) { locality = it }
    OnboardingField("6-digit PIN code", pin, 6, KeyboardType.Number) { pin = it.filter { c -> c in '0'..'9' } }
    if (pin.isNotEmpty() && !Regex("[1-9][0-9]{5}").matches(pin)) Text("Enter a 6-digit PIN starting with 1 to 9.")
    if (showCoordinates) {
        OnboardingField("Latitude (optional)", lat, 16) { lat = it }
        OnboardingField("Longitude (optional)", lng, 16) { lng = it }
    } else {
        TextButton(onClick = { showCoordinates = true }) { Text("Add GPS coordinates (optional)") }
    }
    val coordinatesValid = (lat.isBlank() && lng.isBlank()) ||
        (lat.toDoubleOrNull()?.let { it in -90.0..90.0 } == true &&
            lng.toDoubleOrNull()?.let { it in -180.0..180.0 } == true)
    val ready = coordinatesValid && name.trim().length >= 2 && listOf(state, district, taluka, locality).all { it.isNotBlank() } &&
        Regex("[1-9][0-9]{5}").matches(pin)
    if (!coordinatesValid) HelpPanel("Enter both coordinates or leave both blank.", true)
    Button(modifier = actionSize, enabled = ready && !busy, onClick = {
        val region = RegionContext("India", state.trim(), district.trim(), taluka.trim(), locality.trim(),
            pin, lat.toDoubleOrNull(), lng.toDoubleOrNull(), "Asia/Kolkata")
        onSave((initial ?: Farmer(name = "", phone = phone, email = email)).copy(name = name.trim(), phone = phone, state = region.state,
            district = region.district, preferredLanguage = language, region = region))
    }) { Text("Save profile") }
    TextButton(modifier = actionSize, enabled = !busy, onClick = { locationStep = false }) { Text("Back to your details") }
}

@Composable
private fun OnboardingField(label: String, value: String, limit: Int, keyboard: KeyboardType = KeyboardType.Text, changed: (String) -> Unit) {
    OutlinedTextField(value, { changed(it.take(limit)) }, Modifier.fillMaxWidth(),
        label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = keyboard), singleLine = true)
}
