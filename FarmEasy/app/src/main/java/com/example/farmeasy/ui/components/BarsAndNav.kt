package com.example.farmeasy.ui.components

import com.example.farmeasy.ui.localized

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.farmeasy.navigation.Screen
import com.example.farmeasy.ui.theme.StatusWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FarmEasyTopBar(
    title: String,
    canNavigateBack: Boolean = false,
    onNavigateBack: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Text(
                text = localized(title),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        navigationIcon = {
            if (canNavigateBack) {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Default.Agriculture,
                    contentDescription = "FarmEasy Logo",
                    modifier = Modifier.padding(start = 16.dp, end = 8.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.primary
        )
    )
}

data class BottomNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

@Composable
fun FarmEasyBottomNavigation(
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    val items = listOf(
        BottomNavItem(Screen.Home.route, "Home", Icons.Default.Home),
        BottomNavItem(Screen.Marketplace.route, "Shop", Icons.Default.ShoppingBag),
        BottomNavItem(Screen.FarmList.route, "Farm", Icons.Default.Terrain),
        BottomNavItem(Screen.Services.route, "Services", Icons.Default.GridView),
        BottomNavItem(Screen.Profile.route, "Profile", Icons.Default.Person)
    )

    if (WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0) {
        Surface(tonalElevation = 4.dp) {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().selectableGroup()) {
                items.forEach { item ->
                    val selected = currentRoute == item.route
                    Box(
                        Modifier.weight(1f).height(48.dp).testTag("tab-${item.label}").selectable(
                            selected = selected, role = Role.Tab, onClick = { onNavigate(item.route) }
                        ), contentAlignment = Alignment.Center
                    ) {
                        Icon(item.icon, item.label, Modifier.selectedMotion(selected), tint = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        return
    }

    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        items.forEach { item ->
            val isSelected = currentRoute == item.route
            NavigationBarItem(
                modifier = Modifier.testTag("tab-${item.label}"),
                selected = isSelected,
                onClick = { onNavigate(item.route) },
                icon = {
                    Icon(
                        imageVector = item.icon,
                        modifier = Modifier.selectedMotion(isSelected),
                        contentDescription = item.label
                    )
                },
                label = {
                    Text(
                        text = localized(item.label),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 11.sp
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

@Composable
fun NetworkStatusIndicator(isOnline: Boolean) {
    AnimatedVisibility(
        visible = !isOnline,
        enter = expandVertically(),
        exit = shrinkVertically()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(StatusWarning)
                .padding(vertical = 4.dp, horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.WifiOff,
                    contentDescription = "Offline",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = localized("Offline Mode — Operating from local cache"),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
fun LanguageChoices(selected: String, enabled: Boolean = true, nativeNames: Boolean = false, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        listOf("English", "Hindi", "Marathi").forEach { language ->
            FilterChip(
                selected = selected == language,
                enabled = enabled,
                onClick = { onSelect(language) },
                label = { Text(if (nativeNames) when(language) { "Hindi" -> "हिन्दी"; "Marathi" -> "मराठी"; else -> language } else language, maxLines = 1, softWrap = false) }
            )
        }
    }
}

internal class AdvisorText(private val language: String) {
    operator fun invoke(en: String, hi: String, mr: String) = when (language) {
        "Hindi" -> hi
        "Marathi" -> mr
        else -> en
    }
}
