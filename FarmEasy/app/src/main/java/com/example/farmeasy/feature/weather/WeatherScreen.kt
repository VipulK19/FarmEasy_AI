package com.example.farmeasy.feature.weather

import com.example.farmeasy.ui.components.*

import com.example.farmeasy.ui.localized

import com.example.farmeasy.ui.components.WrappingCardRow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.farmeasy.ui.components.FarmEasyCard
import com.example.farmeasy.ui.components.WeatherCard
import com.example.farmeasy.ui.components.WeatherTrendChart
import com.example.farmeasy.ui.theme.Spacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherScreen(
    uiState: WeatherUiState,
    onEvent: (WeatherUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val appLanguage = com.example.farmeasy.ui.LocalAppLanguage.current
    fun t(en: String, hi: String, mr: String) = when (appLanguage) {
        "Hindi" -> hi
        "Marathi" -> mr
        else -> en
    }
    var changing by remember { mutableStateOf(false) }
    val timeFormat = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
    val formattedTime = timeFormat.format(Date(uiState.weather.lastUpdated))

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("Local weather", "स्थानीय मौसम", "स्थानिक हवामान"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { onEvent(WeatherUiEvent.Refresh) }) {
                        Icon(imageVector = Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = Spacing.medium),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(vertical = 12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (uiState.isLoading) {
                        Text(t("Getting your forecast…", "मौसम देख रहे हैं…", "हवामान शोधत आहोत…"))
                        if(uiState.weather.lastUpdated == 0L) FeatureSkeleton(Skeleton.Weather) else LoadingOverlay()
                    }
                    if (uiState.errorMessage != null) {
                        Text(if (uiState.errorMessage == "choose")
                            t("Choose your village or a nearby town.", "गाँव या पास का शहर चुनें।", "गाव किंवा जवळचे शहर निवडा.")
                        else t("Could not update the forecast. Check your connection.", "मौसम नहीं मिला। इंटरनेट जाँचें।", "हवामान मिळाले नाही. इंटरनेट तपासा."))
                    }
                    if (uiState.weather.lastUpdated > 0L) {
                        OutlinedButton(onClick = { changing = !changing }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (changing) t("Close", "बंद करें", "बंद करा") else t("Change village or city", "गाँव या शहर बदलें", "गाव किंवा शहर बदला"))
                        }
                    }
                    if (changing || (!uiState.isLoading && uiState.weather.lastUpdated == 0L)) {
                        com.example.farmeasy.ui.components.PlacePicker(
                            initial = uiState.home?.locality.orEmpty(), allowNearby = true, language = appLanguage
                        ) {
                            changing = false
                            onEvent(WeatherUiEvent.LocationSelected(it))
                        }
                        uiState.home?.let { home ->
                            TextButton(onClick = { changing = false; onEvent(WeatherUiEvent.Home) }) {
                                Text(t("Use profile village", "प्रोफ़ाइल का गाँव", "प्रोफाइलमधील गाव") + " · " + home.locality)
                            }
                        }
                    }
                }
            }
            if (uiState.weather.lastUpdated > 0L) {
            // Main Weather Card
            item {
                Box(Modifier.revealContent()) { WeatherCard(
                    weather = uiState.weather,
                    onRefresh = { onEvent(WeatherUiEvent.Refresh) }
                ) }
            }

            // Cached timestamp info
            item {
                WrappingCardRow {
                    Text(
                        text = localized(if (uiState.weather.isCached) "Cached forecast" else "Open-Meteo forecast"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = localized("Updated: $formattedTime"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            // Spray Window Card
            item {
                FarmEasyCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.WaterDrop,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = localized("Agrochemical Spray Window Advisory"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = localized(if (uiState.weather.precipitationMm > 2.0 || uiState.weather.windSpeedKmh > 18.0)
                            "UNFAVORABLE: High wind or rain forecasted. Spraying now may cause chemical runoff or drift loss."
                        else
                            "Current readings show limited rain and wind. Check the hourly forecast, product label and local agricultural guidance before spraying."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            }

            // Compose Canvas Temperature Chart
            if (uiState.weather.forecast.isNotEmpty()) {
                item {
                    FarmEasyCard {
                        WeatherTrendChart(forecast = uiState.weather.forecast)
                    }
                }
            }

            // Daily Forecast Items
            if (uiState.weather.forecast.isNotEmpty()) {
                item {
                    Text(
                        text = localized("Daily Forecast (Next 7 Days)"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(uiState.weather.forecast) { item ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = localized(item.dayOfWeek),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(60.dp)
                            )
                            Text(
                                text = localized(item.weatherCondition),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${item.maxTemp.toInt()}° / ${item.minTemp.toInt()}°C",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
