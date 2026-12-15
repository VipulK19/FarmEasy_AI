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
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) currentEvent(VoiceUiEvent.Leave)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); currentEvent(VoiceUiEvent.Leave) }
    }
    var options by remember { mutableStateOf(false) }
    if (options) {
        AlertDialog(
            onDismissRequest = { options = false },
            title = { Text(t("Voice options", "आवाज़ के विकल्प", "आवाजाचे पर्याय")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Option(t("Detect reply language", "जवाब की भाषा पहचानें", "उत्तराची भाषा ओळखा"), uiState.autoLanguage) {
                        onEvent(VoiceUiEvent.AutoLanguage(it))
                    }
                    Text(t("Select the language you speak above the mic. Detection uses recognized words.",
                        "माइक के ऊपर बोलने की भाषा चुनें। जवाब की भाषा शब्दों से पहचानी जाती है।",
                        "माइकच्या वर बोलण्याची भाषा निवडा. उत्तराची भाषा शब्दांवरून ओळखली जाते."), style = MaterialTheme.typography.bodySmall)
                    Option(t("Slower readout", "धीरे पढ़ें", "हळू वाचा"), uiState.slow) { onEvent(VoiceUiEvent.Slow(it)) }
                    HorizontalDivider()
                    Option(t("Hands-free conversation", "बिना छुए बातचीत", "हात न लावता संवाद"), uiState.handsFree) {
                        onEvent(VoiceUiEvent.HandsFree(it))
                    }
                    Text(t("Tap the mic once. It listens again after each reply, up to five turns. Say “stop” to finish.",
                        "एक बार माइक दबाएँ। हर जवाब के बाद फिर सुनेगा, अधिकतम पाँच बार। बंद करने के लिए “रुको” बोलें।",
                        "एकदा माइक दाबा. प्रत्येक उत्तरानंतर पुन्हा ऐकेल, जास्तीत जास्त पाच वेळा. थांबण्यासाठी “थांबा” म्हणा."), style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    Text(t("Phone recognition keeps audio on this device. Whisper sends each recording (up to 15 seconds) through Supabase to Groq for transcription. This includes hands-free turns. FarmEasy does not save the audio.",
                        "फोन पर आवाज़ यहीं रहती है। Whisper हर रिकॉर्डिंग (१५ सेकंड तक) Supabase से Groq को लिखने के लिए भेजता है, बिना छुए बातचीत में भी। FarmEasy आवाज़ सेव नहीं करता।",
                        "फोनवर आवाज इथेच राहतो. Whisper प्रत्येक ध्वनिमुद्रण (१५ सेकंदांपर्यंत) Supabase मार्फत Groq कडे मजकुरासाठी पाठवते. हे हात न लावता संवादासाठीही लागू आहे. FarmEasy आवाज साठवत नाही."), style = MaterialTheme.typography.bodySmall)
                    Option(t("Allow Whisper this session", "इस बार Whisper की अनुमति दें", "या वेळी Whisper ला परवानगी द्या"), uiState.whisper) {
                        onEvent(VoiceUiEvent.Whisper(it))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { options = false }) { Text(t("Done", "ठीक है", "झाले")) } }
        )
    }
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

    if (uiState.offerWhisper) {
        val dismiss = { onEvent(VoiceUiEvent.DismissError) }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(t("Use online voice input?", "ऑनलाइन बोलकर पूछें?", "ऑनलाइन बोलून विचारायचे?")) },
            text = {
                Text(t("Your phone can’t hear this language offline. Tap Speak now and repeat your question. For this session, each recording (up to 15 seconds) goes through Supabase to Groq Whisper. FarmEasy does not save audio.",
                    "फ़ोन इस भाषा को ऑफलाइन नहीं समझ पा रहा है। अभी बोलें दबाकर सवाल दोहराएँ। इस बार हर रिकॉर्डिंग (१५ सेकंड तक) Supabase के ज़रिए Groq Whisper को भेजी जाएगी। FarmEasy आवाज़ सेव नहीं करता।",
                    "फोनला ही भाषा ऑफलाइन समजत नाही. आता बोला दाबून प्रश्न पुन्हा विचारा. या सत्रातील प्रत्येक ध्वनिमुद्रण (१५ सेकंदांपर्यंत) Supabase मार्फत Groq Whisper कडे पाठवले जाईल. FarmEasy आवाज साठवत नाही."))
            },
            confirmButton = {
                Button(onClick = {
                    onEvent(VoiceUiEvent.Whisper(true))
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text(t("Speak now", "अभी बोलें", "आता बोला")) }
            },
            dismissButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (uiState.downloadCode != null) {
                        TextButton(onClick = { onEvent(VoiceUiEvent.DownloadPack) }) {
                            Text(t("Download offline language", "ऑफलाइन भाषा डाउनलोड करें", "ऑफलाइन भाषा डाउनलोड करा"))
                        }
                    }
                    TextButton(onClick = dismiss) { Text(t("Cancel", "रद्द करें", "रद्द करा")) }
                }
            }
        )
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
                Text(if (uiState.autoLanguage) t("Speaking language • Auto reply", "बोलने की भाषा • जवाब अपने आप", "बोलण्याची भाषा • उत्तर आपोआप")
                    else t("Language for speaking and replies", "बोलने और जवाब की भाषा", "बोलण्याची आणि उत्तराची भाषा"),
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

            TextButton(enabled = !uiState.isListening && !uiState.isProcessing && !uiState.isSpeaking,
                onClick = { onEvent(VoiceUiEvent.OptionsOpened); options = true }) {
                Icon(Icons.Default.Settings, null)
                Spacer(Modifier.width(6.dp))
                Text(t("Voice options", "आवाज़ के विकल्प", "आवाजाचे पर्याय") + " · " +
                    if (uiState.whisper) "Whisper" else t("Phone", "फोन", "फोन"))
            }
            if (uiState.handsFree) OutlinedButton(onClick = { onEvent(VoiceUiEvent.HandsFree(false)) }) {
                Text(t("End hands-free mode", "बातचीत बंद करें", "संवाद थांबवा"))
            }
            Text(t("NVIDIA or Groq receives your question and recent voice context.",
                "आपका सवाल और पिछला संवाद लिखित रूप में NVIDIA या Groq को भेजा जाता है।",
                "तुमचा प्रश्न व मागील संवाद मजकूर स्वरूपात NVIDIA किंवा Groq कडे पाठवला जातो."),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)

            // Animated Mic Button
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(140.dp)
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

            if (uiState.isSpeaking || uiState.paused) {
                Row {
                    TextButton(onClick = { onEvent(if (uiState.paused) VoiceUiEvent.Resume else VoiceUiEvent.Pause) }) {
                        Text(if (uiState.paused) t("Resume","जारी रखें","पुढे वाचा") else t("Pause","रोकें","थांबवा"))
                    }
                    TextButton(onClick = { onEvent(VoiceUiEvent.StopTts) }) {
                        Text(t("Stop", "बंद करें", "बंद करा"))
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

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
                            enabled = !uiState.isListening && !uiState.isProcessing,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(if (uiState.isSpeaking) t("Stop reading", "रोकें", "थांबवा") else t("Read aloud", "सुनें", "ऐका"))
                        }
                        Text(uiState.replyLanguage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(uiState.assistantReply, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Option(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked, onCheckedChange = null)
    }
}
