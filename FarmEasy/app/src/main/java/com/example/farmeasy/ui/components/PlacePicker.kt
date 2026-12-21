package com.example.farmeasy.ui.components

import com.example.farmeasy.ui.localized

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.farmeasy.data.remote.weather.PlaceFinder
import com.example.farmeasy.domain.model.WeatherPlace
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.math.round

@SuppressLint("MissingPermission")
private suspend fun nearby(context: Context, label: String): WeatherPlace? = withTimeoutOrNull(12000) {
    val manager = context.getSystemService(LocationManager::class.java)
    if (!manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return@withTimeoutOrNull null
    suspendCancellableCoroutine { continuation ->
        val cancel = androidx.core.os.CancellationSignal()
        continuation.invokeOnCancellation { cancel.cancel() }
        LocationManagerCompat.getCurrentLocation(manager, LocationManager.NETWORK_PROVIDER, cancel,
            ContextCompat.getMainExecutor(context)) { point ->
            continuation.resume(point?.let {
                WeatherPlace(label, "", "", round(it.latitude * 100) / 100, round(it.longitude * 100) / 100)
            })
        }
    }
}

@Composable
fun PlacePicker(
    initial: String,
    allowNearby: Boolean = false,
    language: String = "English",
    onEdit: () -> Unit = {},
    onChoose: (WeatherPlace) -> Unit
) {
    fun t(en: String, hi: String, mr: String) = when (language) {
        "Hindi" -> hi
        "Marathi" -> mr
        else -> en
    }
    val context = LocalContext.current.applicationContext
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var query by remember(initial) { mutableStateOf(initial) }
    var choices by remember { mutableStateOf(emptyList<WeatherPlace>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val noLocation = t("Type your village or a nearby town instead.", "गाँव या पास का शहर लिखें।", "गाव किंवा जवळचे शहर लिहा.")
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) message = noLocation
        else scope.launch {
            busy = true
            choices = emptyList()
            val location = runCatching {
                nearby(context, t("Near me", "मेरे पास", "माझ्या जवळ"))
            }.getOrNull()
            ensureActive()
            busy = false
            if (location == null) message = noLocation else {
                message = ""
                onChoose(location)
            }
        }
    }
    fun search() {
        if (busy || query.trim().length < 2) return
        focus.clearFocus()
        busy = true
        message = ""
        choices = emptyList()
        scope.launch {
            val result = runCatching { PlaceFinder(context).search(query.trim()) }
            ensureActive()
            choices = result.getOrDefault(emptyList())
            busy = false
            message = when {
                result.isFailure -> t("Check your internet and try again.", "इंटरनेट जाँचें और फिर कोशिश करें।", "इंटरनेट तपासून पुन्हा प्रयत्न करा.")
                choices.isEmpty() -> t("Place not found. Try adding the district or search for a nearby town.", "जिला जोड़ें या पास का शहर खोजें।", "जिल्हा जोडा किंवा जवळचे शहर शोधा.")
                else -> t("Tap your place below", "नीचे अपनी जगह चुनें", "खाली तुमचे गाव निवडा")
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = query, singleLine = true, enabled = !busy,
            onValueChange = {
                query = it.take(100)
                choices = emptyList()
                message = ""
                onEdit()
            },
            label = { Text(t("Village or city", "गाँव या शहर", "गाव किंवा शहर")) },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() })
        )
        Button(onClick = ::search, enabled = !busy && query.trim().length >= 2, modifier = Modifier.fillMaxWidth()) {
            Text(t("Find my village or city", "गाँव या शहर खोजें", "गाव किंवा शहर शोधा"))
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotEmpty()) Text(localized(message))
        choices.forEach { place ->
            OutlinedButton(onClick = {
                query = place.name
                choices = emptyList()
                message = ""
                onChoose(place)
            }, modifier = Modifier.fillMaxWidth()) { Text(place.label) }
        }
        if (allowNearby) {
            OutlinedButton(onClick = { focus.clearFocus(); permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
                enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.MyLocation, null)
                Spacer(Modifier.width(8.dp))
                Text(t("Use my current location", "मेरी मौजूदा जगह", "माझे सध्याचे ठिकाण"))
            }
            Text(t("The weather location is remembered on this phone. Choose your village again if you travel.",
                "मौसम की जगह इस फोन पर सहेजी जाएगी। यात्रा के बाद अपना गाँव फिर चुनें।",
                "हवामानाचे ठिकाण या फोनवर जतन होईल. प्रवासानंतर पुन्हा आपले गाव निवडा."),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
