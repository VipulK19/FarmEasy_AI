package com.example.farmeasy.feature.voice

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.farmeasy.ui.components.FarmEasyCard
import com.example.farmeasy.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceAssistantScreen(
    uiState: VoiceUiState,
    onEvent: (VoiceUiEvent) -> Unit,
    onNavigate: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val t = remember(uiState.selectedLanguage) { com.example.farmeasy.ui.components.AdvisorText(uiState.selectedLanguage) }
    val currentEvent by rememberUpdatedState(onEvent)
    DisposableEffect(Unit) { onDispose { currentEvent(VoiceUiEvent.Leave) } }
    LaunchedEffect(uiState.destination) {
        uiState.destination?.let {
            onEvent(VoiceUiEvent.Navigated)
            onNavigate(it)
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            onEvent(VoiceUiEvent.StartListening)
        } else onEvent(VoiceUiEvent.PermissionDenied)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Voice Kisan Assistant", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(Spacing.medium)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            Text(
                t("Ask a farming question or say “open weather”.", "खेती का सवाल पूछें या “मौसम खोलो” बोलें।", "शेतीचा प्रश्न विचारा किंवा “हवामान उघडा” म्हणा."),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(12.dp))
            FarmEasyCard {
                Text(t("Language for speaking and replies", "बोलने और जवाब की भाषा", "बोलण्याची आणि उत्तराची भाषा"),
                    style = MaterialTheme.typography.titleSmall)
                com.example.farmeasy.ui.components.LanguageChoices(
                    uiState.selectedLanguage, enabled = !uiState.isListening && !uiState.isProcessing
                ) { onEvent(VoiceUiEvent.LanguageSelected(it)) }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                        value = uiState.autoSpeak, role = Role.Switch,
                        onValueChange = { onEvent(VoiceUiEvent.ReadoutChanged(it)) }
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(t("Read replies aloud automatically", "जवाब अपने आप पढ़कर सुनाएँ", "उत्तर आपोआप वाचून दाखवा"),
                        Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = uiState.autoSpeak, onCheckedChange = null)
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(t("NVIDIA or Groq receives the text of your farming question.",
                "आपका सवाल लिखित रूप में NVIDIA या Groq को भेजा जाता है।",
                "तुमचा प्रश्न मजकूर स्वरूपात NVIDIA किंवा Groq कडे पाठवला जातो."),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)

            // Animated Mic Button
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(160.dp)
            ) {
                if (uiState.isListening) {
                    Box(
                        modifier = Modifier
                            .size(140.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (uiState.isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !uiState.isProcessing) {
                            if (uiState.isListening) {
                                onEvent(VoiceUiEvent.StopListening)
                            } else {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                    shadowElevation = 6.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (uiState.isListening) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = "Microphone",
                            tint = Color.White,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }
            }

            Text(
                text = when {
                    uiState.isListening -> t("Listening… Tap to finish", "सुन रहे हैं… रोकने के लिए दबाएँ", "ऐकत आहोत… थांबवण्यासाठी दाबा")
                    uiState.isProcessing -> t("Getting your answer…", "जवाब तैयार हो रहा है…", "उत्तर तयार होत आहे…")
                    else -> t("Tap the microphone to speak", "बोलने के लिए माइक दबाएँ", "बोलण्यासाठी माइक दाबा")
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (uiState.isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(24.dp))

            uiState.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            // Transcription & Reply Card
            if (uiState.spokenText.isNotBlank()) {
                FarmEasyCard {
                    Text(
                        text = t("Your question", "आपका सवाल", "तुमचा प्रश्न"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Text(
                        text = "\"${uiState.spokenText}\"",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    if (uiState.isProcessing) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(t("Please wait…", "थोड़ा रुकें…", "थोडे थांबा…"), style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    if (uiState.assistantReply.isNotBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        TextButton(
                            onClick = { onEvent(if (uiState.isSpeaking) VoiceUiEvent.StopTts else VoiceUiEvent.Replay) },
                            enabled = !uiState.isListening,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(if (uiState.isSpeaking) t("Stop reading", "रोकें", "थांबवा") else t("Read aloud", "सुनें", "ऐका"))
                        }
                        Text(uiState.assistantReply, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
