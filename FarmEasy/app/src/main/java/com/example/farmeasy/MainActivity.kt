package com.example.farmeasy

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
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

    private var emailReturnCount by mutableStateOf(0)
    private var linkFailed by mutableStateOf(false)
    private var googleError by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAuthCallback(intent)
    }

    private fun handleAuthCallback(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val callback = intent.data ?: return
        if (callback.scheme != "com.example.farmeasy" || callback.host != "auth") return
        if (callback.path == "/email-confirmed") {
            intent.data = null
            linkFailed = false
            emailReturnCount++
            return
        }
        if (callback.path == "/email-login") {
            intent.data = null
            lifecycleScope.launch {
                val auth = (application as FarmEasyApplication).auth
                linkFailed = auth.finishEmailLink(callback.getQueryParameter("code")).isFailure
                if (linkFailed) emailReturnCount++
            }
            return
        }
        if (callback.path != "/google") return
        intent.data = null
        lifecycleScope.launch {
            val result = (application as FarmEasyApplication).auth.finishGoogleSignIn(callback)
            googleError = result.exceptionOrNull()?.message
        }
    }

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
                handleAuthCallback(intent)
            }
            val signedIn = farmer
            if (signedIn == null) {
                FarmEasyTheme(darkTheme = isSystemInDarkTheme()) {
                    PhoneAuthScreen(app.auth, restoring, restoreFailed, googleError, emailReturnCount, linkFailed) { uri: Uri ->
                        googleError = null
                        startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
                    }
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
