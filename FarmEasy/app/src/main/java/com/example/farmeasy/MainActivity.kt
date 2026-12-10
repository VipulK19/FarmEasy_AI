package com.example.farmeasy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.farmeasy.feature.auth.PhoneAuthScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.farmeasy.navigation.FarmEasyNavGraph
import com.example.farmeasy.ui.theme.FarmEasyTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as FarmEasyApplication

        setContent {
            val farmer by app.auth.getCurrentFarmer().collectAsStateWithLifecycle()
            var restoring by remember { mutableStateOf(true) }
            var restoreFailed by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                restoreFailed = app.auth.restore().isFailure
                restoring = false
            }
            val signedIn = farmer
            if (signedIn == null) {
                FarmEasyTheme(darkTheme = isSystemInDarkTheme()) {
                    PhoneAuthScreen(app.auth, restoring, restoreFailed)
                }
                return@setContent
            }
            key(signedIn.id) {
                val container = remember(signedIn.id) { app.containerFor(signedIn) }
                val preferences by container.preferencesRepository.getPreferences().collectAsStateWithLifecycle(
                    initialValue = com.example.farmeasy.domain.model.UserPreferences()
                )
                val useDarkTheme = preferences.isDarkMode || isSystemInDarkTheme()
                FarmEasyTheme(darkTheme = useDarkTheme) {
                    FarmEasyNavGraph(appContainer = container)
                }
            }
        }
    }
}