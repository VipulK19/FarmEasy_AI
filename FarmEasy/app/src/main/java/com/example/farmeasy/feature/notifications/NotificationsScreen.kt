package com.example.farmeasy.feature.notifications

import com.example.farmeasy.ui.components.*

import com.example.farmeasy.ui.localized

import com.example.farmeasy.ui.components.WrappingCardRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.example.farmeasy.ui.LocalAppLanguage
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.farmeasy.domain.model.AppNotification
import com.example.farmeasy.ui.components.FarmEasyCard
import com.example.farmeasy.ui.theme.Spacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    uiState: NotificationUiState,
    onEvent: (NotificationUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onMarket: () -> Unit,
    onTip: (String) -> Unit,
    onWeather: () -> Unit
) {
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    val language = LocalAppLanguage.current
    fun label(en:String,hi:String,mr:String) = when(language) {
        "Hindi" -> hi
        "Marathi" -> mr
        else -> en
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(label("Notifications","सूचनाएँ","सूचना"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val settings = if (android.os.Build.VERSION.SDK_INT >= 26)
                            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName)
                        else android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:${context.packageName}"))
                        runCatching { context.startActivity(settings) }
                    }) { Icon(Icons.Default.Settings,label("Notification settings","सूचना सेटिंग","सूचना सेटिंग्ज")) }
                    if (uiState.notifications.isNotEmpty()) {
                        IconButton(onClick = {
                            androidx.core.app.NotificationManagerCompat.from(context).cancelAll()
                            onEvent(NotificationUiEvent.ClearAll)
                        }) {
                            Icon(imageVector = Icons.Default.ClearAll, contentDescription = "Clear All")
                        }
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
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                if (uiState.notifications.isEmpty()) item {
                    AnimatedEmptyState(localized("No New Alerts"))
                }
                items(uiState.notifications, key = { it.id }) { notif ->
                    NotificationCard(
                        notification = notif,
                        onClick = {
                            onEvent(NotificationUiEvent.MarkAsRead(notif.id))
                            androidx.core.app.NotificationManagerCompat.from(context)
                                .cancel(alertTag(notif), 73)
                            when {
                                notif.id.startsWith("tip:article:https://") -> runCatching {
                                    browser.openUri(notif.id.removePrefix("tip:article:"))
                                }
                                notif.id.startsWith("tip:") -> onTip(notif.id.substringAfter(':').substringBefore(':'))
                                notif.id.startsWith("order:") -> onMarket()
                                notif.id.startsWith("weather:") -> onWeather()
                                notif.id.startsWith("news:https://") -> runCatching { browser.openUri(notif.id.removePrefix("news:")) }
                            }
                        }
                    )
                }
            }
    }
}

@Composable
private fun NotificationCard(
    notification: AppNotification,
    onClick: () -> Unit
) {
    val timeFormat = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
    val formattedTime = timeFormat.format(Date(notification.timestamp))

    FarmEasyCard(onClick = onClick) {
        WrappingCardRow {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (!notification.isRead) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = notification.category.uppercase(),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (!notification.isRead) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = formattedTime,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = notification.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (!notification.isRead) FontWeight.Bold else FontWeight.Normal
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = notification.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
