package com.example.farmeasy.feature.chatbot

import com.example.farmeasy.ui.localized

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.farmeasy.domain.model.ChatMessage
import com.example.farmeasy.domain.model.MessageSender
import com.example.farmeasy.ui.components.ConfirmationDialog
import com.example.farmeasy.ui.components.FarmEasyTopBar
import com.example.farmeasy.ui.theme.Spacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    uiState: ChatUiState,
    onEvent: (ChatUiEvent) -> Unit
) {
    val t = com.example.farmeasy.ui.components.AdvisorText(com.example.farmeasy.ui.LocalAppLanguage.current)
    val responseText = remember(uiState.selectedLanguage) { com.example.farmeasy.ui.components.AdvisorText(uiState.selectedLanguage) }
    val suggestedQuestions = remember(responseText) {
        listOf(
            responseText("Why are my tomato leaves turning yellow?",
                "मेरे टमाटर के पौधों की पत्तियाँ पीली क्यों पड़ रही हैं?",
                "माझ्या टोमॅटोची पाने पिवळी का पडत आहेत?"),
            responseText("How much fertilizer should I use when wheat starts tillering?",
                "गेहूँ में कल्ले निकलते समय कितनी खाद डालूँ?",
                "गव्हाला फुटवे येताना किती खत द्यावे?"),
            responseText("How can I protect cotton from pink bollworm organically?",
                "कपास को गुलाबी सुंडी से जैविक तरीकों से कैसे बचाऊँ?",
                "कपाशीवरील गुलाबी बोंडअळीचे जैविक नियंत्रण कसे करावे?"),
            responseText("How do I apply for PM-KISAN?",
                "पीएम किसान योजना के लिए आवेदन कैसे करूँ?",
                "पीएम किसान योजनेसाठी अर्ज कसा करावा?")
        )
    }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val typing = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    fun send() {
        if (uiState.inputPrompt.isBlank() || uiState.isLoading) return
        focus.clearFocus(force = true)
        keyboard?.hide()
        onEvent(ChatUiEvent.SendMessage)
    }
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.messages.size, uiState.isLoading, typing) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(if (uiState.isLoading) uiState.messages.size else uiState.messages.lastIndex)
        }
    }

    if (uiState.showClearConfirmation) {
        ConfirmationDialog(
            title = "Clear Conversation?",
            message = "This will erase all agricultural advisory messages from this device.",
            confirmText = "Clear All",
            onConfirm = { onEvent(ChatUiEvent.ClearChatConfirmed) },
            onDismiss = { onEvent(ChatUiEvent.HideClearDialog) }
        )
    }

    Scaffold(
        topBar = {
            if (!typing) FarmEasyTopBar(
                title = "AI Kisan Advisor",
                actions = {
                    if (uiState.isSpeaking) {
                        TextButton(onClick = { onEvent(ChatUiEvent.StopSpeaking) }) { Text(localized("Stop")) }
                    }
                    IconButton(enabled = !uiState.isLoading, onClick = { onEvent(ChatUiEvent.ShowClearDialog) }) {
                        Icon(imageVector = Icons.Default.DeleteOutline, contentDescription = "Clear Chat")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
        ) {
            if (!typing) {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text(t("Response language", "जवाब की भाषा", "उत्तराची भाषा"), style = MaterialTheme.typography.labelLarge)
                        com.example.farmeasy.ui.components.LanguageChoices(uiState.selectedLanguage) {
                            onEvent(ChatUiEvent.LanguageSelected(it))
                        }
                        Text(com.example.farmeasy.ui.privacyReminder(),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            // Message list
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.medium),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                if (uiState.messages.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Psychology,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = t("Ask about crops, fertilizer, pests or weather.", "फसल, खाद, कीट या मौसम के बारे में पूछें।", "पीक, खत, कीड किंवा हवामानाबद्दल विचारा."),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!typing) items(suggestedQuestions) { prompt ->
                        OutlinedButton(
                            enabled = !uiState.isLoading,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(16.dp),
                            onClick = { onEvent(ChatUiEvent.SuggestionClicked(prompt)) }
                        ) {
                            Text(prompt, Modifier.weight(1f))
                            Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                        }
                    }
                }

                items(uiState.messages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        onSpeak = { onEvent(ChatUiEvent.SpeakMessage(msg.text, msg.language)) }
                    )
                }

                if (uiState.isLoading) {
                    item {
                        TypingIndicatorBubble()
                    }
                }
            }

            uiState.errorMessage?.let { message ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(localized(message), Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { onEvent(ChatUiEvent.DismissError) }) { Text(localized("Dismiss")) }
                }
            }
            // Input Bar
            Surface(
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (typing) {
                        IconButton(onClick = {
                            focus.clearFocus(force = true)
                            keyboard?.hide()
                        }) {
                            Icon(Icons.Default.KeyboardHide, contentDescription = "Hide keyboard")
                        }
                    }
                    OutlinedTextField(
                        value = uiState.inputPrompt,
                        onValueChange = { onEvent(ChatUiEvent.InputChanged(it)) },
                        placeholder = { Text(t("Ask a question…", "अपना सवाल पूछें…", "तुमचा प्रश्न विचारा…"), maxLines = 1) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(24.dp),
                        maxLines = if (typing) 2 else 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send() })
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    IconButton(
                        onClick = ::send,
                        enabled = uiState.inputPrompt.isNotBlank() && !uiState.isLoading,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (uiState.inputPrompt.isNotBlank() && !uiState.isLoading)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.surfaceVariant
                            )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = if (uiState.inputPrompt.isNotBlank() && !uiState.isLoading)
                                MaterialTheme.colorScheme.onPrimary
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TypingIndicatorBubble() {
    val infiniteTransition = rememberInfiniteTransition(label = "typing_dots")
    val dot1Alpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot1"
    )
    val dot2Alpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, delayMillis = 200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot2"
    )
    val dot3Alpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, delayMillis = 400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot3"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 2.dp, bottomEnd = 16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 1.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = localized("AI Kisan Advisor is formulating response"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(4.dp))
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = dot1Alpha)))
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = dot2Alpha)))
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = dot3Alpha)))
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    onSpeak: () -> Unit
) {
    val isUser = message.sender == MessageSender.USER
    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    val formattedTime = timeFormat.format(Date(message.timestamp))

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(0.9f),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = if (isUser) 16.dp else 2.dp,
                    bottomEnd = if (isUser) 2.dp else 16.dp
                ),
                color = if (isUser)
                    MaterialTheme.colorScheme.primary
                else
                    MaterialTheme.colorScheme.surfaceVariant,
                tonalElevation = 1.dp
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (!isUser) {
                        TextButton(onClick = onSpeak) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(localized("Read aloud"))
                        }
                    }
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isUser)
                            MaterialTheme.colorScheme.onPrimary
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = if (isUser)
                                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    }
}
