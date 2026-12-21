package com.example.farmeasy

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.farmeasy.feature.chatbot.*
import com.example.farmeasy.feature.voice.*
import org.junit.Rule
import org.junit.Test

class AdvisorLanguageTest {
    @get:Rule val ui = createComposeRule()

    @Test fun missingInputPackOffersExplicitChoices() {
        var state by mutableStateOf(VoiceUiState(selectedLanguage = "Hindi", offerWhisper = true, downloadCode = "hi-IN"))
        var event: VoiceUiEvent? = null
        ui.setContent {
            CompositionLocalProvider(com.example.farmeasy.ui.LocalAppLanguage provides state.selectedLanguage) {
                VoiceAssistantScreen(state, { event = it }, {}, {})
            }
        }
        ui.onNodeWithText("ऑफलाइन भाषा डाउनलोड करें").performClick()
        ui.runOnIdle {
            check(event == VoiceUiEvent.DownloadPack)
            state = state.copy(selectedLanguage = "Marathi", downloadCode = null)
        }
        ui.onNodeWithText("ऑफलाइन भाषा डाउनलोड करा").assertDoesNotExist()
        ui.onNodeWithText("आता बोला").assertIsDisplayed()
        ui.onNodeWithText("रद्द करा").performClick()
        ui.runOnIdle { check(event == VoiceUiEvent.DismissError) }
    }

    @Test fun suggestionMatchesCurrentLanguage() {
        var sent = ""
        ui.setContent {
            var language by remember { mutableStateOf("English") }
            ChatScreen(ChatUiState(selectedLanguage = language)) {
                when (it) {
                    is ChatUiEvent.LanguageSelected -> language = it.language
                    is ChatUiEvent.SuggestionClicked -> sent = it.prompt
                    else -> Unit
                }
            }
        }
        for ((language, question) in listOf(
            "Hindi" to "मेरे टमाटर के पौधों की पत्तियाँ पीली क्यों पड़ रही हैं?",
            "Marathi" to "माझ्या टोमॅटोची पाने पिवळी का पडत आहेत?",
            "English" to "Why are my tomato leaves turning yellow?"
        )) {
            ui.onNodeWithText(language).performClick()
            ui.onNodeWithText(question).performScrollTo().performClick()
            ui.runOnIdle { check(sent == question) }
        }
    }

    @Test fun voiceControlsAboveMicrophone() {
        ui.setContent {
            var state by remember { mutableStateOf(VoiceUiState()) }
            VoiceAssistantScreen(state, {
                when (it) {
                    is VoiceUiEvent.LanguageSelected -> state = state.copy(selectedLanguage = it.language)
                    is VoiceUiEvent.ReadoutChanged -> state = state.copy(autoSpeak = it.enabled)
                    else -> Unit
                }
            }, {}, {})
        }
        ui.onNodeWithText("Marathi").performClick()
        val toggle = ui.onNodeWithText("Read replies aloud automatically")
        toggle.assertIsOn().performClick().assertIsOff()
        val mic = ui.onNodeWithContentDescription("Microphone").assertIsDisplayed()
        check(toggle.getUnclippedBoundsInRoot().bottom <= mic.getUnclippedBoundsInRoot().top)
        ui.onNodeWithText("Hindi").performClick()
        ui.onNodeWithText("Read replies aloud automatically").assertIsOff()
    }

    @Test fun voiceOptionsRequireExplicitCloudChoice() {
        ui.setContent {
            var state by remember { mutableStateOf(VoiceUiState()) }
            VoiceAssistantScreen(state, {
                when (it) {
                    is VoiceUiEvent.Whisper -> state = state.copy(whisper = it.enabled)
                    is VoiceUiEvent.HandsFree -> state = state.copy(handsFree = it.enabled)
                    is VoiceUiEvent.Slow -> state = state.copy(slow = it.enabled)
                    else -> Unit
                }
            }, {}, {})
        }
        ui.onNodeWithText("Voice options · Phone").performClick()
        ui.onNodeWithText("Slower readout").assertIsOff().performClick().assertIsOn()
        ui.onNodeWithText("Hands-free conversation").assertIsOff().performClick().assertIsOn()
        ui.onNodeWithText("Use online voice input").performScrollTo().assertIsOff().performClick().assertIsOn()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithText("Voice options · Online").assertIsDisplayed()
        ui.onNodeWithText("End hands-free mode").performClick().assertDoesNotExist()
    }
}
