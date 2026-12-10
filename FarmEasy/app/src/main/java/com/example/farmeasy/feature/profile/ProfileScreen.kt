package com.example.farmeasy.feature.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.farmeasy.ui.components.*
import com.example.farmeasy.ui.theme.Spacing

@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    onEvent: (ProfileUiEvent) -> Unit,
    onLoggedOut: () -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.profileSaved) {
        if (uiState.profileSaved) {
            editing = false
            onEvent(ProfileUiEvent.ResetProfileStatus)
        }
    }
    val farmer = uiState.farmer
    if (editing && farmer != null) {
        Scaffold { padding ->
            Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = { editing = false }, enabled = !uiState.isSavingProfile) { Text("Back") }
                com.example.farmeasy.feature.auth.ProfileForm(farmer.phone, uiState.isSavingProfile, farmer) {
                    onEvent(ProfileUiEvent.SaveProfile(it))
                }
                uiState.profileError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        return
    }
    if (uiState.showLogoutConfirmation) {
        ConfirmationDialog(
            title = "Sign Out?",
            message = "Are you sure you want to log out from FarmEasy?",
            confirmText = "Log Out",
            onConfirm = { onEvent(ProfileUiEvent.LogoutConfirmed) },
            onDismiss = { onEvent(ProfileUiEvent.DismissLogoutDialog) }
        )
    }

    Scaffold(
        topBar = {
            FarmEasyTopBar(title = "Farmer Profile & Settings")
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(Spacing.medium)
        ) {
            // Profile Header Card
            FarmEasyCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FarmerAvatar(name = uiState.farmer?.name ?: "Kisan", size = 64.dp)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = uiState.farmer?.name ?: "Farmer",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = uiState.farmer?.phone ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${uiState.farmer?.district ?: ""}, ${uiState.farmer?.state ?: ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Preferences & Regional Languages",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            FarmEasyCard {
                Text(text = "Advisory Language", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("English", "Hindi", "Marathi").forEach { lang ->
                        FilterChip(
                            selected = uiState.preferences.selectedLanguage == lang,
                            onClick = { onEvent(ProfileUiEvent.LanguageChanged(lang)) },
                            label = { Text(lang) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(text = "Dark Theme", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(text = "High-contrast nighttime view", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                    Switch(
                        checked = uiState.preferences.isDarkMode,
                        onCheckedChange = { onEvent(ProfileUiEvent.DarkModeToggled(it)) }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(text = "Spoken Audio Readout", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(text = "Read assistant responses using Text-to-Speech", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                    Switch(
                        checked = uiState.preferences.isVoiceEnabled,
                        onCheckedChange = { onEvent(ProfileUiEvent.VoiceToggled(it)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Spacer(modifier = Modifier.height(24.dp))

            if (farmer != null && !farmer.isDemoUser) {
                OutlinedButton(onClick = {
                    onEvent(ProfileUiEvent.ResetProfileStatus)
                    editing = true
                }) { Text("Edit profile and region") }
                Spacer(modifier = Modifier.height(12.dp))
            }
            Button(
                onClick = { onEvent(ProfileUiEvent.ShowLogoutDialog) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(Spacing.cornerRadiusMedium),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(imageVector = Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign Out")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
