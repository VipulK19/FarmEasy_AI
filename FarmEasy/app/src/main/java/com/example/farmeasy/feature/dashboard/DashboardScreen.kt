package com.example.farmeasy.feature.dashboard

import com.example.farmeasy.ui.components.*

import com.example.farmeasy.ui.localized

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.farmeasy.navigation.Screen
import com.example.farmeasy.ui.components.*
import com.example.farmeasy.ui.theme.Spacing

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    unread: Int = 0,
    uiState: DashboardUiState,
    onEvent: (DashboardUiEvent) -> Unit,
    onNavigate: (String) -> Unit
) {
    Scaffold(
        topBar = {
            FarmEasyTopBar(
                title = "FarmEasy",
                actions = {
                    IconButton(onClick = { onNavigate(Screen.Notifications.route) }) {
                        BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 99) "99+" else unread.toString()) } }) {
                            Icon(imageVector = Icons.Default.Notifications, contentDescription = localized("Alerts"))
                        }
                    }
                    IconButton(onClick = { onNavigate(Screen.VoiceAssistant.route) }) {
                        Icon(imageVector = Icons.Default.Mic, contentDescription = "Voice Assistant")
                    }
                }
            )
        }
    ) { padding ->
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { if (!uiState.isRefreshing) onEvent(DashboardUiEvent.RefreshData) },
            modifier = Modifier.padding(padding)
        ) {
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(Spacing.medium)) {
                item(key = "overview") {
                    // Greeting & Farmer Avatar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = localized("Namaste, ${uiState.farmer?.name?.split(" ")?.firstOrNull() ?: "Kisan"}!"),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${uiState.farmer?.district.orEmpty()}, ${uiState.farmer?.state.orEmpty()}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FarmerAvatar(
                            name = uiState.farmer?.name ?: "Kisan",
                            size = 52.dp,
                            modifier = Modifier.clickable { onNavigate(Screen.Profile.route) }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (uiState.weather.lastUpdated > 0L) WeatherCard(
                        weather = uiState.weather,
                        onRefresh = { onEvent(DashboardUiEvent.RefreshData) },
                        onClick = { onNavigate(Screen.Weather.route) }
                    ) else if (uiState.loadingWeather) {
                        SkeletonImage(Modifier.fillMaxWidth().height(182.dp))
                    } else OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onNavigate(Screen.Weather.route) }
                    ) {
                        Icon(Icons.Default.WbSunny, null)
                        Spacer(Modifier.width(8.dp))
                        Text(localized("Check my village weather"))
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Quick Actions Section
                    Text(
                        text = localized("Smart Advisory Actions"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickActionCard(
                            title = "Detect Disease",
                            subtitle = "AI Leaf Scan",
                            icon = Icons.Default.DocumentScanner,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Screen.DiseaseDetection.route) }
                        )
                        QuickActionCard(
                            title = "Soil Health",
                            subtitle = "NPK Assessment",
                            icon = Icons.Default.Science,
                            backgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Screen.SoilAssessment.route) }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickActionCard(
                            title = "Ask AI Kisan",
                            subtitle = "Voice & Text",
                            icon = Icons.Default.Psychology,
                            backgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Screen.Chatbot.route) }
                        )
                        QuickActionCard(
                            title = "Govt Schemes",
                            subtitle = "Subsidies & Loans",
                            icon = Icons.Default.AccountBalance,
                            backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
                            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Screen.Schemes.route) }
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
                item(key = "farm-summary") {
                    if (uiState.loadingFarms) SkeletonImage(Modifier.fillMaxWidth().height(88.dp))
                    else FarmEasyCard(
                        onClick = { onNavigate(Screen.FarmList.route) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Terrain,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = localized("My Farm Parcels (${uiState.farms.size})"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Go to Farm",
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        val totalArea = uiState.farms.sumOf { it.areaInAcres }
                        Text(
                            text = localized("Total cultivated area") + " · " + "%.1f".format(totalArea) + " " + localized("Acres"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                }
                item(key = "news") { FarmNewsSection() }
                item(key = "advisory") {
                    if (uiState.recommendations.isNotEmpty()) {
                        OutlinedButton(onClick = { onNavigate(Screen.Recommendations.route) },
                            modifier = Modifier.fillMaxWidth()) {
                            Text(localized("Prioritized Field Advisory"))
                        }
                    }
                    Spacer(Modifier.height(12.dp))

                    // Legal & Agronomic disclaimer
                    Surface(
                        shape = RoundedCornerShape(Spacing.cornerRadiusSmall),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = localized("Decision-Support Notice: Predictions and advisory are generated via AI and agronomic models. Always observe certified pesticide label safety guidelines."),
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    }
            }
        }
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    backgroundColor: Color,
    iconTint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .heightIn(min = 100.dp)
            .pressFeedback().clickable { onClick() },
        shape = RoundedCornerShape(Spacing.cornerRadiusMedium),
        colors = CardDefaults.cardColors(containerColor = backgroundColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(28.dp)
            )
            Column {
                Text(
                    text = localized(title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = iconTint
                )
                Text(
                    text = localized(subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = iconTint.copy(alpha = 0.8f)
                )
            }
        }
    }
}
