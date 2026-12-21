package com.example.farmeasy

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.local.PreferencesDataStore
import com.example.farmeasy.feature.profile.*
import com.example.farmeasy.ui.LocalAppLanguage
import com.example.farmeasy.ui.translateLabel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

class ProfileLanguageTest {
    @get:Rule val ui = createComposeRule()

    @Test fun schemeAndLoanTranslations() {
        val catalog = com.example.farmeasy.data.repository.FarmerCatalog
        val entries = catalog.schemes.flatMap {
            listOf(it.title, it.category, it.access, it.ministry, it.benefitSummary, it.applicationSteps, it.eligibility) + it.requiredDocuments
        } + catalog.loans.flatMap {
            listOf(it.schemeName, it.interestRate, it.maximumAmount, it.tenure, it.eligibilityCriteria)
        }
        for (label in entries) {
            check(translateLabel(label,"English") == label)
            for (language in listOf("Hindi","Marathi")) {
                check(translateLabel(label,language) != label) { "Missing $language for $label" }
            }
        }
    }

    @Test fun switchInProfile() {
        ui.setContent {
            var state by remember { mutableStateOf(ProfileUiState()) }
            CompositionLocalProvider(LocalAppLanguage provides state.preferences.selectedLanguage) {
                ProfileScreen(state, { event ->
                    if(event is ProfileUiEvent.AppLanguage) {
                        state = state.copy(preferences = state.preferences.copy(selectedLanguage = event.language))
                    }
                }, {})
            }
        }
        for ((choice,title) in listOf("हिन्दी" to "ऐप की भाषा", "मराठी" to "अ‍ॅपची भाषा", "English" to "App language")) {
            ui.onNodeWithText(choice).performClick()
            ui.onNodeWithText(title).assertIsDisplayed()
        }
    }

    @Test fun separateStoredLanguages() = runBlocking {
        // Use the test package only, never change the farmer's settings.
        val context = InstrumentationRegistry.getInstrumentation().context
        val store = PreferencesDataStore(context)
        store.setLanguage("Marathi")
        store.setChatLanguage("English")
        store.setVoiceLanguage("Hindi")
        val prefs = PreferencesDataStore(context).preferencesFlow.first()
        check(prefs.selectedLanguage == "Marathi" && prefs.chatLanguage == "English" && prefs.voiceLanguage == "Hindi")
        check(translateLabel("Shop", prefs.selectedLanguage) == "बाजार")
        check(translateLabel("Your cart", "Hindi") == "आपकी टोकरी")
        check(translateLabel("FarmEasy", "Marathi") == "FarmEasy")
    }
}
